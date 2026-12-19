import { ChatError, limit, type Message } from '../jarvis/groq.ts';

export const modelId = 'gpt-6-luna';

export async function askOpenAI(key: string, messages: Message[], signal: AbortSignal) {
  const response = await fetch('https://api.openai.com/v1/responses', {
    method: 'POST',
    redirect: 'error',
    signal,
    headers: { Authorization: 'Bearer ' + key, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      model: modelId,
      store: false,
      stream: true,
      max_output_tokens: limit,
      instructions: messages[0].content,
      input: messages.slice(1),
    }),
  });
  if (!response.ok || !response.body) {
    await response.body?.cancel();
    if (response.status === 401) throw new ChatError(503, 'Check the OpenAI key in your V2 server secrets.');
    if (response.status === 429)
      throw new ChatError(429, 'Check your OpenAI credits or wait before retrying.');
    if ([403, 404].includes(response.status))
      throw new ChatError(503, 'Check GPT-6 Luna access for this OpenAI project.');
    throw new ChatError(503, 'OpenAI could not complete the request.');
  }
  return response;
}

export async function readResponse(response: Response, emit: (text: string) => void) {
  const reader = response.body!.pipeThrough(new TextDecoderStream()).getReader();
  let pending = '',
    answer = '';
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) break;
      pending += value;
      const lines = pending.split('\n');
      pending = lines.pop()!;
      for (const line of lines) {
        if (!line.startsWith('data:')) continue;
        const event = JSON.parse(line.slice(5));
        if (event.type === 'response.output_text.delta' || event.type === 'response.refusal.delta') {
          if (typeof event.delta !== 'string') throw new Error();
          answer += event.delta;
          emit(event.delta);
        } else if (event.type === 'response.completed') {
          const usage = event.response?.usage;
          if (
            !answer.trim() ||
            !Number.isSafeInteger(usage?.input_tokens) ||
            !Number.isSafeInteger(usage?.output_tokens)
          )
            throw new Error();
          return { answer, input: usage.input_tokens, output: usage.output_tokens };
        } else if (['response.failed', 'error', 'response.incomplete'].includes(event.type))
          throw new ChatError(503, 'Incomplete OpenAI reply. Try a shorter question.');
      }
    }
    throw new ChatError(503, 'OpenAI response interrupted.');
  } finally {
    await reader.cancel().catch(() => {});
  }
}
