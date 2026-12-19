import { officeAnswer, headlines, publicLookup, newsQuery } from './live.ts';
import { officeFor, language, needsLive, privateText, searchTopic } from '../_shared/publicQuestions.ts';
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
  for (const mode of ['wiki', 'web','live']) {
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
        if (req.url === 'https://www.usa.gov/presidents')
          return new Response('The current president of the United States is Alex D. Sample. List of former presidents');
        if (req.url === 'https://www.whitehouse.gov/') return new Response('President Alex Sample First Lady');
        if (req.url.startsWith('https://en.wikipedia.org/wiki/')) return new Response('Incumbent Alex Sample since May 1, 2024');
        if (path === '/w/api.php') {
          check(new URL(req.url).searchParams.get('gsrsearch') === 'jensen huang');
          check(!req.headers.has('Authorization'));
          return Response.json({query:{pages:[
            {index:1, title:'Unrelated story', extract:'An unrelated headline.'},
            {index:2, title:'Jensen Huang', extract:'Jensen Huang is a co-founder of Nvidia.'},
          ]}});
        }
        if (path === '/auth/v1/user') return Response.json({ id, email: 'demo@example.test' });
        if (path.endsWith('/ai_conversations')) return Response.json({id});
        if (path.endsWith('/ai_messages')) return Response.json([
          {role:'assistant',content:'Previous answer'},
          {role:'user',content:'who is president of USA?'},
        ]);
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
          if (body.tools) {
            check(body.tools.length===1 && body.tools[0].type==='browser_search' && body.tool_choice==='required');
            check(body.stream===false && body.messages.length===2 && body.messages[1].content==='Jensen Huang this week');
            return Response.json({ choices:[{finish_reason:'stop',message:{content:'A recent announcement.',executed_tools:[
              {type:'browser_search', browser_results:[{url:'https://example.org/article',title:'News article'}]}
            ]}}], usage:{prompt_tokens:2050,completion_tokens:240} });
          }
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
      check((await send({ prompt: 'Who is USA president?' })).status === 429);
    check((await send({ prompt: 'my bank account',lookup:'live' })).status === 400);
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
      const current = await send({ prompt:'so who is the president od USA',lookup:'wiki' });
      const body = await current.text();
      check(body.includes('Alex D. Sample is the current President') && body.includes('USA.gov'),body);
      check(saved[1].p_input===0 && saved[1].p_output===0);
      const example = 'so you cnat do the web search on jensen huang';
      const start = calls.length;
      const resultPage = await send({prompt:example, lookup:'live', chatId:id});
      const response = await resultPage.text();
      check(response.includes('co-founder of Nvidia') && response.includes('wiki/Jensen_Huang'),response);
      check(!response.includes('Unrelated') && !calls.slice(start).includes('/openai/v1/chat/completions'));
      check(saved[2].p_question===example && saved[2].p_input===0);
      for(const request of [
        {prompt:'so who is the president od USA',lookup:'live'},
        {prompt:'What?',chatId:id},
        {prompt:'Who is US president?'},
      ]){
        const res=await send(request);
        const reply=await res.text();
        check(reply.includes('Alex D. Sample is the current President'),reply);
      }
      Deno.env.delete('GROQ_FREE_SEARCH_CONFIRMED');
      check((await send({prompt:'Search for my salary',lookup:'web'})).status===400);
      const web = await send({prompt:'Jensen Huang this week',lookup:'web',chatId:id});
      const webResult=await web.text();
      check(webResult.includes('A recent announcement.') && webResult.includes('https://example.org/article'),webResult);
      check(saved.at(-1)?.p_input===2050 && saved.at(-1)?.p_output===240);
    } finally {
      globalThis.fetch = original;
      for (const [key, value] of previous)
        if (value === undefined) Deno.env.delete(key);
        else Deno.env.set(key, value);
    }
  },
);

Deno.test('Routing and language respect the current question',()=>{
  for(const text of ['Who is USA president?', 'so who is the president od USA', 'Who is the U.S. president?', 'USA ka president kaun hai']) {
    check(officeFor(text)==='usPresident',text);
    check(needsLive(text));
  }
  check(officeFor('Who is the PM of India?')==='indiaPM');
  check(officeFor('भारत के राष्ट्रपति कौन हैं?')==='indiaPresident');
  for (const q of ['Who was president of the USA in 1997?', 'What does the president of the USA do?', 'Who is US vice president?','Who is the president of France?'])
    check(!officeFor(q),q);
  check(language('Who is the president of the USA?')==='English');
  check(language('USA ka president kaun hai?')==='Hinglish');
  check(language('भारत के राष्ट्रपति कौन हैं?')==='Hindi');
  check(prepare('Who is leading?',[],'live','headline').messages[0].content.includes('Answer in English'));
  check(privateText('check my expenses') && privateText('https://private.test'));
});

Deno.test('No guessing when the sources disagree or fail',async()=>{
  const original=globalThis.fetch;
  try {
    for (const down of [false,true]){
      globalThis.fetch = async input=>down ? new Response('',{status:503}) :
        new Response(String(input).includes('whitehouse') ? 'President Alex Sample First Lady' : 'Incumbent Another Person since January 2024');
      let rejected=false;
      try {await officeAnswer('usPresident','who is US president',new AbortController().signal)} catch{rejected=true}
      check(rejected);
    }
  } finally {globalThis.fetch=original}
});

Deno.test('Only recent headlines, permitted hosts and distinct sources',()=>{
  const now=Date.now();
  const item=(url:string,t:number)=>'<item><title>Headline</title><pubDate>'+new Date(t).toUTCString()+'</pubDate><link>'+url+'</link></item>';
  const rows=headlines(item('https://bad.test/',now)+item('https://www.bbc.com/old',now-864000000)+item('https://www.bbc.com/today',now));
  check(rows.length===1 && rows[0].url==='https://www.bbc.com/today');
});

Deno.test('Exchange totals are computed from the source rate',async()=>{
  const original=globalThis.fetch;
  try{
    globalThis.fetch=async()=>Response.json({date:new Date().toISOString().slice(0,10),base:'USD',rates:{INR:80}});
    const out=await publicLookup('2 USD to INR',new AbortController().signal);
    check(out.answer?.includes('160 INR') && out.sources.length===1);
  }finally{globalThis.fetch=original}
});

Deno.test('Public search uses only the requested subject and preserves language and privacy', () => {
  for (const q of [
    'so you cnat do the web search on jensen huang',
    'search the web for jensen huang?',
    'please look up jensen huang',
    'who is jensen huang?',
    'web search on jensen huang in Hindi',
  ]) {
    check(needsLive(q) && searchTopic(q) === 'jensen huang', q);
  }
  check(!searchTopic('Can you search the web for him?'));
  check(!needsLive('Explain binary search'));
  check(privateText('Search the web for my salary'));
  const p = prepare('web search on jensen huang in Hindi', [], 'live', '[1] News');
  check(p.messages[0].content.includes('Answer in Hindi'));
  check(JSON.parse(p.messages[1].content).question === 'jensen huang');
});

Deno.test('Match both names in the headline before sorting, limiting and deduplicating', async () => {
  const original = globalThis.fetch;
  const item = (i: number, title: string, publisher: string) =>
    '<item><title>' +
    title +
    ' - ' +
    publisher +
    '</title><pubDate>' +
    new Date(Date.now() - 1000 * i).toUTCString() +
    '</pubDate><link>https://news.google.com/rss/articles/' +
    i +
    '</link><source>' +
    publisher +
    '</source></item>';
  const unrelated =
    Array.from({ length: 8 }, (_, i) => item(i, 'Jensen visits Singapore', 'Paper ' + i)).join('') +
    item(9, 'Other headlines', 'Jensen Huang');
  try {
    let xml = unrelated + item(10, 'Chipmaker CEO Jensen Huang speaks at conference', 'Paper 0');
    globalThis.fetch = async (input) => {
      check(new URL(String(input)).searchParams.get('q') === 'Jensen Huang when:7d');
      return new Response(xml);
    };
    const query = () => publicLookup('latest news on Jensen Huang', new AbortController().signal);
    const found = await query();
    check(found.sources.length === 1 && found.sources[0].url.endsWith('/10'));
    check(found.answer?.includes('CEO Jensen Huang') && !found.answer.includes('Singapore'));
    xml = unrelated;
    const rejected = await query().then(
      () => false,
      (e) => e.message.includes('No matching headlines'),
    );
    check(rejected);
  } finally {
    globalThis.fetch = original;
  }
});

Deno.test('Named publication windows exclude recent but out-of-range reports', () => {
  const now = Date.UTC(2026, 11, 16);
  const dates = newsQuery('what happened to Jensen Huang in October–November', now);
  check(dates.term === 'Jensen Huang' && dates.filter === 'after:2026-10-01 before:2026-12-01');
  check(newsQuery('Jensen Huang in November 2025', now).filter === 'after:2025-11-01 before:2025-12-01');
  check(newsQuery('Theresa May', now).term === 'Theresa May');
  const items = ['2026-12-14', '2026-11-30', '2026-09-30']
    .map(
      (date) =>
        '<item><title>Jensen Huang ' +
        date +
        '</title><link>https://www.bbc.com/' +
        date +
        '</link><pubDate>' +
        date +
        '</pubDate></item>',
    )
    .join('');
  const hits = headlines(items, now, dates.term, dates.start, dates.end);
  check(hits.length === 1 && hits[0].date.startsWith('2026-11-30'));
});

Deno.test('Groq browser pages take priority over snippets and unsafe or repeated URLs are excluded', async()=>{
  const msg = {
    executed_tools: [
      {browser_results:[{url:'https://www.example.org/report',title:'Primary report',content:'untrusted'}]},
      {browser_results:[{url:'https://www.example.org/report'},{url:'javascript:alert(0)'},{url:'https://user:pass@example.org'}]},
      {search_results:{results:[{url:'https://example.org/secondary',title:'Secondary'}]}}
    ],
    content: 'The current report confirms it 【2†L119-L124】.',
    reasoning: 'hidden'
  };
  const answer = await readReply(Response.json({choices:[{finish_reason:'stop',message:msg}],usage:{prompt_tokens:1520,completion_tokens:40}}),true,()=>{});
  check(answer.sources.length===2 && answer.sources[0].title==='Primary report');
  check(answer.answer==='The current report confirms it.' && answer.input===1520);
  check(!JSON.stringify(answer).includes('hidden') && !JSON.stringify(answer).includes('untrusted'));
  let rejected=false;
  try {await readReply(Response.json({choices:[{finish_reason:'stop',message:{content:'I checked the web.'}}]}),true,()=>{});}
  catch{rejected=true;}
  check(rejected);
});
