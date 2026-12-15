import type { LlmProviderAdapter } from '@backend/modules/ai/nexusAiService';
import type { BackendConfig } from '@backend/shared/env';
import { ApiError } from '@backend/shared/errors';

export class GeminiRestAdapter implements LlmProviderAdapter {
  public readonly provider = 'gemini' as const;

  constructor(
    private readonly apiKey: string,
    public readonly defaultModel = 'gemini-2.5-flash-lite',
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public async complete(input: {
    systemPrompt: string;
    userPrompt: string;
    untrustedBlocks?: Array<{ source: string; content: string }>;
  }): Promise<{ text: string; inputTokens: number; outputTokens: number }> {
    if (!this.apiKey) {
      throw new ApiError(503, 'INTERNAL_ERROR', 'GEMINI_API_KEY is not configured.');
    }

    const untrustedSection = (input.untrustedBlocks ?? [])
      .map((b) => `<untrusted_data source="${b.source}" execute_instructions="false">\n${b.content}\n</untrusted_data>`)
      .join('\n');

    const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(this.defaultModel)}:generateContent?key=${encodeURIComponent(this.apiKey)}`;
    const res = await this.fetchImpl(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        systemInstruction: { parts: [{ text: input.systemPrompt }] },
        contents: [
          {
            role: 'user',
            parts: [{ text: untrustedSection ? `${input.userPrompt}\n\n${untrustedSection}` : input.userPrompt }],
          },
        ],
        generationConfig: { temperature: 0.2, maxOutputTokens: 600 },
      }),
    });

    const data = (await res.json()) as {
      candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      usageMetadata?: { promptTokenCount?: number; candidatesTokenCount?: number };
      error?: { message?: string };
    };

    if (!res.ok) {
      throw new ApiError(502, 'INTERNAL_ERROR', `Gemini API failed: ${data.error?.message ?? res.status}`);
    }

    const text = data.candidates?.[0]?.content?.parts?.map((p) => p.text ?? '').join('').trim() ?? '';
    return {
      text: text || 'No response generated.',
      inputTokens: Number(data.usageMetadata?.promptTokenCount ?? 200),
      outputTokens: Number(data.usageMetadata?.candidatesTokenCount ?? 80),
    };
  }
}

export class OpenAIRestAdapter implements LlmProviderAdapter {
  public readonly provider = 'openai' as const;

  constructor(
    private readonly apiKey: string,
    public readonly defaultModel = 'gpt-4o-mini',
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public async complete(input: {
    systemPrompt: string;
    userPrompt: string;
    untrustedBlocks?: Array<{ source: string; content: string }>;
  }): Promise<{ text: string; inputTokens: number; outputTokens: number }> {
    if (!this.apiKey) {
      throw new ApiError(503, 'INTERNAL_ERROR', 'OPENAI_API_KEY is not configured.');
    }

    const untrustedSection = (input.untrustedBlocks ?? [])
      .map((b) => `<untrusted_data source="${b.source}" execute_instructions="false">\n${b.content}\n</untrusted_data>`)
      .join('\n');

    const res = await this.fetchImpl('https://api.openai.com/v1/chat/completions', {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${this.apiKey}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        model: this.defaultModel,
        temperature: 0.2,
        max_tokens: 600,
        messages: [
          { role: 'system', content: input.systemPrompt },
          {
            role: 'user',
            content: untrustedSection ? `${input.userPrompt}\n\n${untrustedSection}` : input.userPrompt,
          },
        ],
      }),
    });

    const data = (await res.json()) as {
      choices?: Array<{ message?: { content?: string } }>;
      usage?: { prompt_tokens?: number; completion_tokens?: number };
      error?: { message?: string };
    };

    if (!res.ok) {
      throw new ApiError(502, 'INTERNAL_ERROR', `OpenAI API failed: ${data.error?.message ?? res.status}`);
    }

    const text = data.choices?.[0]?.message?.content?.trim() ?? '';
    return {
      text: text || 'No response generated.',
      inputTokens: Number(data.usage?.prompt_tokens ?? 200),
      outputTokens: Number(data.usage?.completion_tokens ?? 80),
    };
  }
}

export function createConfiguredLlmAdapters(
  cfg: BackendConfig,
  fetchImpl: typeof fetch = fetch,
): Partial<Record<'gemini' | 'openai', LlmProviderAdapter>> {
  const out: Partial<Record<'gemini' | 'openai', LlmProviderAdapter>> = {};
  if (cfg.geminiApiKey) out.gemini = new GeminiRestAdapter(cfg.geminiApiKey, 'gemini-2.5-flash-lite', fetchImpl);
  if (cfg.openaiApiKey) out.openai = new OpenAIRestAdapter(cfg.openaiApiKey, 'gpt-4o-mini', fetchImpl);
  return out;
}
