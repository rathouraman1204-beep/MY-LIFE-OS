import { handler } from './handler.ts';
import { modelId } from './responses.ts';
function check(ok: boolean) {
  if (!ok) throw Error('Unexpected chat behavior');
}
Deno.test(
  'Only the owner can spend, a missing key never falls back, and one completed reply is saved',
  async () => {
    const original = globalThis.fetch;
    const env = {
      SUPABASE_URL: 'https://unit.invalid',
      SUPABASE_ANON_KEY: 'anon',
      SUPABASE_SERVICE_ROLE_KEY: 'admin',
      OPENAI_API_KEY: '',
    };
    const previous = Object.keys(env).map((k) => [k, Deno.env.get(k)] as const);
    const id = crypto.randomUUID();
    const send = (model = modelId) =>
      handler(
        new Request('https://unit.invalid/jarvis-openai', {
          method: 'POST',
          headers: {
            Authorization: 'Bearer test.' + btoa(JSON.stringify({ session_id: id })) + '.test',
            'Content-Type': 'application/json',
          },
          body: JSON.stringify({ model, prompt: 'Hello', requestId: crypto.randomUUID() }),
        }),
      );
    let owner = false,
      reserve = 'daily',
      calls = 0,
      saved = 0;
    try {
      for (const [k, v] of Object.entries(env)) Deno.env.set(k, v);
      globalThis.fetch = async (input, init) => {
        const req = new Request(input, init);
        const path = new URL(req.url).pathname;
        if (path === '/auth/v1/user') return Response.json({ id });
        if (path.endsWith('/rpc/is_allowed_owner')) return Response.json(owner);
        if (path.endsWith('/rpc/jarvis_openai_reserve')) return Response.json(reserve);
        if (path.endsWith('/rpc/jarvis_openai_finish')) {
          const body = await req.json();
          check(
            body.p_input === 11 && body.p_output === 4 && body.p_answer === 'Hello' && body.p_owner === id,
          );
          saved++;
          return Response.json(id);
        }
        if (req.url === 'https://api.openai.com/v1/responses') {
          calls++;
          check(req.headers.get('Authorization') === 'Bearer mock-key');
          return new Response(
            'data: {"type":"response.output_text.delta","delta":"Hello"}\n\ndata: {"type":"response.completed","response":{"usage":{"input_tokens":11,"output_tokens":4}}}\n\n',
          );
        }
        throw Error('Unexpected destination');
      };
      check((await send()).status === 403);
      owner = true;
      check((await send()).status === 503);
      Deno.env.set('OPENAI_API_KEY', 'mock-key');
      check((await send('other')).status === 400);
      check((await send()).status === 429);
      check(calls === 0);
      reserve = 'ok';
      const answer = await (await send()).text();
      check(calls === 1 && saved === 1 && answer.includes('"done":true') && !answer.includes('mock-key'));
    } finally {
      globalThis.fetch = original;
      for (const [k, v] of previous)
        if (v === undefined) Deno.env.delete(k);
        else Deno.env.set(k, v);
    }
  },
);
