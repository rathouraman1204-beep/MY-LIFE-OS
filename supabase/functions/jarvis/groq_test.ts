import { handler } from './handler.ts';
import { models, prepare, readReply, webSources } from './groq.ts';

function check(condition: unknown, message = 'Assertion failed'): asserts condition {
  if (!condition) throw new Error(message);
}

Deno.test('Public topic lookups omit all private history, filter sources and respect byte limits', () => {
  const history = [
    { role: 'user', content: 'private' },
    { role: 'assistant', content: 'details' },
  ] as const;
  check(prepare('topic', [...history], '').messages.length === 4);
  for (const mode of ['wiki', 'web']) {
    const messages = prepare('topic', [...history], mode).messages;
    check(messages.length === 2 && !JSON.stringify(messages).includes('private details'));
    check(!messages.some((m) => m.content === 'private'));
  }
  check(
    prepare('topic', [{ role: 'user', content: 'अ'.repeat(2000) }, history[1]], '').messages.length === 2,
  );
  const urls = [
    'javascript:void(0)',
    'http://insecure.test',
    'https://a:b@x.test',
    'https://example.test',
    'https://example.test',
  ];
  const sources = webSources({ annotations: urls.map((url) => ({ url_citation: { url } })) });
  check(sources.length === 1 && sources[0].title === 'example.test');
});

Deno.test('Groq stream rejects truncation', async () => {
  let error;
  try {
    await readReply(
      new Response('data: {"choices":[{"delta":{"content":"half"},"finish_reason":"length"}]}\n\n'),
      false,
      () => {},
    );
  } catch (e) {
    error = e;
  }
  check(error instanceof Error && error.message.includes('incomplete'));
});

Deno.test(
  'Authenticated chat verifies owner and quota before calling the model, settles once and never exposes the key',
  async () => {
    const original = globalThis.fetch;
    const env = {
      SUPABASE_URL: 'https://unit.invalid',
      SUPABASE_ANON_KEY: 'anon',
      SUPABASE_SERVICE_ROLE_KEY: 'admin',
      GROQ_API_KEY: 'mock-server-secret',
      GROQ_FREE_SEARCH_CONFIRMED: 'false',
    };
    const previous = Object.keys(env).map((key) => [key, Deno.env.get(key)] as const);
    for (const [key, value] of Object.entries(env)) Deno.env.set(key, value);
    try {
      const id = crypto.randomUUID();
      const token = 'test.' + btoa(JSON.stringify({ session_id: id })) + '.test';
      const send = (overrides: Record<string, unknown> = {}) =>
        handler(
          new Request('https://unit.invalid/jarvis', {
            method: 'POST',
            headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
            body: JSON.stringify({
              model: models[0],
              prompt: 'Hello',
              requestId: crypto.randomUUID(),
              ...overrides,
            }),
          }),
        );
      let owner = false,
        reserve = 'daily',
        provider = 200;
      const calls: string[] = [];
      const saved: Record<string, unknown>[] = [];
      globalThis.fetch = async (input, init) => {
        const req = new Request(input, init);
        const path = new URL(req.url).pathname;
        calls.push(path);
        if (path === '/auth/v1/user') return Response.json({ id, email: 'demo@example.test' });
        if (path.endsWith('/rpc/is_allowed_owner')) return Response.json(owner);
        if (path.endsWith('/rpc/jarvis_reserve')) return Response.json(reserve);
        if (path.endsWith('/rpc/jarvis_finish')) {
          saved.push(await req.json());
          return Response.json(id);
        }
        if (path.endsWith('/ai_usage_ledger') && req.method === 'PATCH')
          return new Response(null, { status: 204 });
        if (path.endsWith('/chat/completions')) {
          check(req.headers.get('Authorization') === 'Bearer mock-server-secret');
          const body = await req.json();
          check(!body.tools && body.stream && body.messages.length === 2 && body.model === models[0]);
          if (provider !== 200)
            return new Response('raw-provider-error', { status: provider, headers: { 'retry-after': '12' } });
          const data = {
            choices: [{ delta: { reasoning: 'hidden', content: 'Namaste' }, finish_reason: 'stop' }],
            x_groq: { usage: { prompt_tokens: 15, completion_tokens: 3 } },
          };
          return new Response('data: ' + JSON.stringify(data) + '\n\ndata: [DONE]\n\n');
        }
        throw Error('Unexpected request ' + path);
      };
      check((await handler(new Request('https://unit.invalid/jarvis', { method: 'POST' }))).status === 401);
      check((await send()).status === 403);
      owner = true;
      check((await send({ model: 'other' })).status === 400);
      check((await send({ lookup: 'web' })).status === 403);
      check((await send({ prompt: 'Who is USA president?' })).status === 409);
      check((await send()).status === 429);
      reserve = 'disabled';
      check((await send()).status === 403);
      check(!calls.some((path) => path.endsWith('/chat/completions')));
      reserve = 'ok';
      provider = 429;
      const blocked = await send();
      check(blocked.status === 429 && (await blocked.text()).includes('12 seconds'));
      provider = 401;
      const denied = await send();
      check(denied.status === 503 && !(await denied.text()).includes('raw-provider-error'));
      provider = 200;
      const result = await send();
      const text = await result.text();
      check(result.status === 200 && text.includes('"part":"Namaste"') && text.includes('"done":true'), text);
      check(!text.includes('hidden') && !text.includes(env.GROQ_API_KEY));
      check(
        saved.length === 1 &&
          saved[0].p_owner === id &&
          saved[0].p_input === 15 &&
          saved[0].p_output === 3 &&
          saved[0].p_answer === 'Namaste',
      );
    } finally {
      globalThis.fetch = original;
      for (const [key, value] of previous)
        if (value === undefined) Deno.env.delete(key);
        else Deno.env.set(key, value);
    }
  },
);
