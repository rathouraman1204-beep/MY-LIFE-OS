import { askOpenAI, readResponse } from './responses.ts';
Deno.test(
  'GPT-6 text only, no persistence or tools, usage counted and private reasoning ignored',
  async () => {
    const orig = globalThis.fetch;
    globalThis.fetch = async (url, opts) => {
      const body = JSON.parse(String(opts?.body));
      if (
        url !== 'https://api.openai.com/v1/responses' ||
        body.model !== 'gpt-6-luna' ||
        body.store !== false ||
        body.tools ||
        !body.stream
      )
        throw Error('provider');
      const data = [
        { type: 'response.reasoning_text.delta', delta: 'hidden' },
        { type: 'response.output_text.delta', delta: '₹150' },
        { type: 'response.completed', response: { usage: { input_tokens: 97, output_tokens: 52 } } },
      ];
      const bytes = new TextEncoder().encode(
        data.map((d) => 'data: ' + JSON.stringify(d) + '\r\n\r\n').join(''),
      );
      return new Response(
        new ReadableStream({
          start(c) {
            for (const b of bytes) c.enqueue(new Uint8Array([b]));
            c.close();
          },
        }),
      );
    };
    try {
      const r = await askOpenAI(
        'mock',
        [
          { role: 'system', content: 'QA' },
          { role: 'user', content: 'Test' },
        ],
        new AbortController().signal,
      );
      let out = '';
      const result = await readResponse(r, (s) => (out += s));
      if (out !== '₹150' || result.answer !== out || result.input !== 97 || result.output !== 52)
        throw Error('stream');
    } finally {
      globalThis.fetch = orig;
    }
  },
);
Deno.test('incomplete stream fails without committing a partial answer', async () => {
  try {
    await readResponse(new Response('data: {"type":"response.incomplete"}\n\n'), () => {});
  } catch {
    return;
  }
  throw Error('unexpected success');
});
