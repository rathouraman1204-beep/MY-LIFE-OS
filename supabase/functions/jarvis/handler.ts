import { corsHeaders, errorResponse, jsonResponse, requireAuth } from '../_shared/http.ts';
import {
  askGroq,
  ChatError,
  models,
  prepare,
  readReply,
  uuid,
  wiki,
  type Message,
  type Source,
} from './groq.ts';

import { officeFor, privateText, searchTopic } from '../_shared/publicQuestions.ts';
import { officeAnswer, publicLookup, type Evidence } from './live.ts';

const problem = (status: number, message: string) =>
  errorResponse(status, 'JARVIS', message, crypto.randomUUID());
const failure = (err: unknown) =>
  err instanceof ChatError
    ? err
    : new ChatError(503, 'Connection interrupted. Check your network or use Device.');
const quota: Record<string, string> = {
  minute: 'Short-term allowance reached. Wait a minute or start a shorter chat.',
  daily: 'Rolling 24-hour allowance reached. Device commands are still available.',
  disabled: 'Cloud AI is paused in your account.',
  duplicate: 'This request was already submitted. Check your saved chats.',
};

export async function handler(req: Request) {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: corsHeaders });
  if (req.method !== 'POST') return problem(405, 'Use POST.');
  try {
    const auth = await requireAuth(req);
    if (auth instanceof Response) return auth;
    const { userId, userClient, adminClient } = auth;
    if (Number(req.headers.get('content-length')) > 16000) return problem(413, 'Use a shorter message.');
    const body = await req.json().catch(() => null);
    // The original V2 staging secret was saved with mixed casing.
    const key = Deno.env.get('GROQ_API_KEY')?.trim() || Deno.env.get('Groq_api_key')?.trim();
    const webEnabled = Deno.env.get('GROQ_FREE_SEARCH_CONFIRMED') !== 'false';
    if (body?.op === 'status') {
      const [usage, settings] = await Promise.all([
        userClient
          .from('ai_usage_ledger')
          .select('model_id,input_tokens,output_tokens,status')
          .eq('user_id', userId)
          .eq('provider', 'groq')
          .gte('created_at', new Date(Date.now() - 86400000).toISOString()),
        userClient.from('ai_budget_config').select('emergency_disable').eq('user_id', userId).maybeSingle(),
      ]);
      if (usage.error || settings.error) return problem(503, 'Usage is unavailable.');
      return jsonResponse(
        200,
        {
          ready: Boolean(key),
          webEnabled,
          liveEnabled: true,
          paused: !!settings.data?.emergency_disable,
          models: models.map((model) => {
            const rows = usage.data.filter((r) => r.model_id === model);
            return {
              model,
              requests: rows.length,
              tokens: rows.reduce((n, r) => n + r.input_tokens + r.output_tokens, 0),
            };
          }),
        },
        { 'Cache-Control': 'no-store' },
      );
    }
    if (!key) return problem(503, 'The Groq key is missing on the V2 server.');
    const { model, chatId = null, requestId, lookup = '' } = body ?? {};
    const prompt = typeof body?.prompt === 'string' ? body.prompt.trim() : '';
    if (
      !prompt ||
      prompt.length > 2000 ||
      !uuid(requestId) ||
      !models.includes(model) ||
      !['', 'wiki', 'live', 'web'].includes(lookup) ||
      (chatId !== null && !uuid(chatId))
    )
      return problem(400, 'Check the message and model.');
    if (lookup === 'web' && !webEnabled)
      return problem(403, 'Groq Browser Search is disabled for this server. Try Wiki.');
    if (lookup && !searchTopic(prompt)) return problem(400,'Include a public name or topic to search for.');
    if (lookup && (prompt.length > 180 || privateText(prompt)))
      return problem(400,'Enter a short public topic without personal details or links.');
    let office = officeFor(prompt);
    let history: Message[] = [];
    if (chatId) {
      const chat = await userClient
        .from('ai_conversations')
        .select('id')
        .eq('user_id', userId)
        .eq('id', chatId)
        .maybeSingle();
      if (chat.error || !chat.data) return problem(404, 'Chat unavailable. Start a new one.');
      if (!lookup && !office) {
        const past = await userClient
          .from('ai_messages')
          .select('role,content')
          .eq('user_id', userId)
          .eq('conversation_id', chatId)
          .eq('provider', 'groq')
          .order('created_at', { ascending: false })
          .limit(8);
        if (past.error) return problem(503, 'Could not load the previous messages.');
        history = past.data.reverse() as Message[];
        // A clarification can repeat a fixed public lookup, never export past text.
        if (/^(?:what|what do you mean|really|are you sure|check again|who|source)[?!. ]*$/i.test(prompt)) {
          const prev = history.at(-2);
          if (prev?.role === 'user') office = officeFor(prev.content);
        }
      }
    }
    const mode = office ? 'live' : lookup;
    let prepared = prepare(prompt, history, mode);
    const reserve = await adminClient.rpc('jarvis_reserve', {
      p_owner: userId,
      p_request: requestId,
      p_model: model,
      p_estimate: office ? 1 : prepared.estimate + (mode === 'web' ? 2048 : mode ? 2400 : 0),
    });
    if (reserve.error) return problem(503, 'Cannot check the allowance. No AI request sent.');
    if (reserve.data !== 'ok')
      return problem(reserve.data === 'disabled' ? 403 : 429, quota[reserve.data] ?? 'Request declined.');
    const abort = new AbortController();
    const timeout = setTimeout(() => abort.abort(), 45000);
    const signal = AbortSignal.any([abort.signal, req.signal]);
    const release = async () => {
      await adminClient
        .from('ai_usage_ledger')
        .update({
          status: 'failed',
          input_tokens: 0,
          output_tokens: 0,
          reconciled_at: new Date().toISOString(),
        })
        .eq('user_id', userId)
        .eq('request_id', requestId)
        .eq('provider', 'groq')
        .eq('status', 'reserved');
    };
    let response: Response | undefined;
    let browsed: Awaited<ReturnType<typeof readReply>> | undefined;
    let answer: string | undefined;
    let sources: Source[] = [];
    try {
      let page: Evidence | undefined;
      if (mode === 'web') {
        try {
          const searchSignal = AbortSignal.any([signal, AbortSignal.timeout(32000)]);
          const result = await askGroq(key, model, prepared.messages, true, searchSignal);
          browsed = await readReply(result, true, () => {});
          sources = browsed.sources;
        } catch (err) {
          // Never answer a failed live search from training data or run a second model request.
          if (signal.aborted) throw err;
          if (err instanceof ChatError && err.status === 429) throw err;
          const backup = await publicLookup(prompt, signal).catch(() => undefined);
          if (!backup?.answer || !backup.sources.length)
            throw new ChatError(502, 'I couldn’t verify this on the web. Try a shorter search or open it in your browser.');
          answer = 'Limited results · ' + backup.answer;
          sources = backup.sources;
        }
      }
      else if (office) page = await officeAnswer(office, prompt, signal);
      else if (mode === 'live') page = await publicLookup(prompt,signal);
      else if (mode === 'wiki') page = await wiki(prompt,signal);
      if (page) {
        sources = page.sources;
        answer = page.answer;
        if (!answer) prepared = prepare(prompt, [], mode, page.reference);
      }
      if (!answer && !browsed) response = await askGroq(key, model, prepared.messages, false, signal);
    } catch (err) {
      clearTimeout(timeout);
      await release();
      throw err;
    }
    const encoder = new TextEncoder();
    const stream = new ReadableStream({
      async start(controller) {
        const emit = (value: unknown) =>
          controller.enqueue(encoder.encode('data: ' + JSON.stringify(value) + '\n\n'));
        try {
          const result = browsed ?? (answer
            ? {answer, sources, input:0, output:0}
            : await readReply(response!, false, (part) => emit({ part })));
          if (signal.aborted) throw new Error();
          const checkedAt = sources.length ? new Date().toISOString() : null;
          const done = await adminClient.rpc('jarvis_finish', {
            p_owner: userId,
            p_request: requestId,
            p_chat: chatId,
            p_question: prompt,
            p_answer: result.answer,
            p_input: result.input,
            p_output: result.output,
            p_sources: { sources, checkedAt },
          });
          if (done.error || !done.data)
            throw new ChatError(503, 'Could not save the reply. Check your history before retrying.');
          emit({ done: true, chatId: done.data, answer: result.answer, model, sources, checkedAt });
        } catch (err) {
          // After a stream starts, preserve the token hold if no final usage was received.
          await adminClient
            .from('ai_usage_ledger')
            .update({ status: 'failed', reconciled_at: new Date().toISOString() })
            .eq('user_id', userId)
            .eq('request_id', requestId)
            .eq('provider', 'groq')
            .eq('status', 'reserved');
          if (!req.signal.aborted)
            try {
              emit({ error: failure(err).message });
            } catch {
              /* disconnected */
            }
        } finally {
          clearTimeout(timeout);
          try {
            controller.close();
          } catch {
            /* disconnected */
          }
        }
      },
      cancel() {
        abort.abort();
      },
    });
    return new Response(stream, {
      headers: {
        ...corsHeaders,
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-store, no-transform',
      },
    });
  } catch (err) {
    const problemInfo = failure(err);
    return problem(problemInfo.status, problemInfo.message);
  }
}
