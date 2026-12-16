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
    const webEnabled = Deno.env.get('GROQ_FREE_SEARCH_CONFIRMED') === 'true';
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
      !['', 'wiki', 'web'].includes(lookup) ||
      (chatId !== null && !uuid(chatId))
    )
      return problem(400, 'Check the message and model.');
    if (lookup === 'web' && !webEnabled)
      return problem(403, 'Browser Search is off until free access is confirmed.');
    if (lookup === 'wiki' && prompt.length > 180)
      return problem(400, 'Enter a public topic under 180 characters.');
    if (
      !lookup &&
      /\b(current|latest|right now|today.s|live prices?|president|prime minister|aaj ka rate|abhi ka)\b/i.test(
        prompt,
      ) &&
      /\b(president|minister|price|rate|news|weather|stocks?|score|election|version|ceo)\b/i.test(prompt)
    ) {
      return problem(
        409,
        webEnabled
          ? 'Select Web to verify current information.'
          : 'I can’t verify current facts in chat. Try a public topic in Wiki or check an official source.',
      );
    }
    let history: Message[] = [];
    if (chatId) {
      const chat = await userClient
        .from('ai_conversations')
        .select('id')
        .eq('user_id', userId)
        .eq('id', chatId)
        .maybeSingle();
      if (chat.error || !chat.data) return problem(404, 'Chat unavailable. Start a new one.');
      if (!lookup) {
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
      }
    }
    let prepared = prepare(prompt, history, lookup);
    const reserve = await adminClient.rpc('jarvis_reserve', {
      p_owner: userId,
      p_request: requestId,
      p_model: model,
      p_estimate: lookup === 'web' ? 7000 : prepared.estimate + (lookup === 'wiki' ? 2400 : 0),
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
    let response: Response;
    let sources: Source[] = [];
    try {
      if (lookup === 'wiki') {
        const page = await wiki(prompt, signal);
        sources = page.sources;
        prepared = prepare(prompt, [], lookup, page.reference);
      }
      response = await askGroq(key, model, prepared.messages, lookup === 'web', signal);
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
          const result = await readReply(response, lookup === 'web', (part) => emit({ part }));
          if (signal.aborted) throw new Error();
          if (lookup === 'web') sources = result.sources;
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
