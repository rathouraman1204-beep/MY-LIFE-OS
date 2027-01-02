const cors = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, apikey, content-type',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
};

type Turn = { role: string; content: string };

function json(status: number, body: unknown) {
  return new Response(JSON.stringify(body), { status, headers: { ...cors, 'Content-Type': 'application/json' } });
}

function sourcesFrom(message: Record<string, unknown>) {
  const links: { url: string; title: string }[] = [];
  const add = (raw: unknown, label?: unknown) => {
    if (typeof raw !== 'string' || links.length >= 5) return;
    try {
      const url = new URL(raw);
      if (url.protocol !== 'https:' || links.some((item) => item.url === url.href)) return;
      links.push({ url: url.href, title: typeof label === 'string' && label.trim() ? label.trim().slice(0, 86) : url.hostname });
    } catch {
      /* ignore */
    }
  };
  if (Array.isArray(message.executed_tools)) {
    for (const tool of message.executed_tools as Record<string, unknown>[]) {
      if (Array.isArray(tool?.browser_results)) {
        for (const page of tool.browser_results as Record<string, unknown>[]) add(page?.url, page?.title);
      }
    }
  }
  if (Array.isArray(message.annotations)) {
    for (const annotation of message.annotations as Record<string, unknown>[]) {
      const citation = annotation?.url_citation as Record<string, unknown> | undefined;
      add(citation?.url, citation?.title);
    }
  }
  return links;
}

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response(null, { status: 204, headers: cors });
  if (req.method !== 'POST') return json(405, { error: 'Use POST.' });
  const auth = req.headers.get('Authorization') ?? '';
  const token = auth.replace(/^Bearer\s+/i, '');
  const supabaseUrl = Deno.env.get('SUPABASE_URL') ?? '';
  const anon = Deno.env.get('SUPABASE_ANON_KEY') ?? '';
  if (!token || !supabaseUrl || !anon) return json(401, { error: 'Sign in to use JARVIS.' });

  const owner = await fetch(supabaseUrl + '/rest/v1/rpc/is_allowed_owner', {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + token, apikey: anon, 'Content-Type': 'application/json' },
    body: '{}',
  });
  if (!owner.ok || (await owner.text()).trim() !== 'true') return json(403, { error: 'This account cannot use JARVIS.' });

  const key = Deno.env.get('GROQ_API_KEY')?.trim() || Deno.env.get('Groq_api_key')?.trim();
  if (!key) return json(503, { error: 'The AI key is not configured on the server.' });

  const body = await req.json().catch(() => null);
  const prompt = typeof body?.prompt === 'string' ? body.prompt.trim() : '';
  const lookup = body?.lookup === 'web' ? 'web' : '';
  if (!prompt || prompt.length > 2000) return json(400, { error: 'Send a shorter question.' });
  if (lookup === 'web' && Deno.env.get('GROQ_FREE_SEARCH_CONFIRMED') === 'false') {
    return json(503, { error: 'Web search is disabled on the server.' });
  }

  const history = Array.isArray(body?.history) ? (body.history as Turn[]).slice(-8) : [];
  const messages = [
    {
      role: 'system',
      content: lookup
        ? 'You are JARVIS in AMAX. Search the web now. Answer briefly with facts you can support. If search fails or evidence is missing, say what you could not verify. Do not invent links.'
        : 'You are JARVIS in AMAX. Answer the current question. Use the recent conversation only as context. You cannot change AMAX records. Do not invent current news.',
    },
    ...(lookup ? [] : history.filter((turn) => turn?.role === 'user' || turn?.role === 'assistant').map((turn) => ({
      role: turn.role,
      content: String(turn.content ?? '').slice(0, 500),
    }))),
    { role: 'user', content: prompt },
  ];

  const groq = await fetch('https://api.groq.com/openai/v1/chat/completions', {
    method: 'POST',
    headers: { Authorization: 'Bearer ' + key, 'Content-Type': 'application/json' },
    body: JSON.stringify({
      model: 'openai/gpt-oss-20b',
      messages,
      reasoning_effort: 'low',
      max_completion_tokens: lookup ? 1200 : 700,
      ...(lookup ? { tool_choice: 'required', tools: [{ type: 'browser_search' }] } : {}),
    }),
  });
  if (!groq.ok) {
    return json(groq.status === 429 ? 429 : 502, {
      error: lookup ? 'Web search failed. No answer was invented.' : 'The AI service could not answer.',
    });
  }
  const payload = await groq.json();
  const message = payload?.choices?.[0]?.message ?? {};
  const answer = typeof message.content === 'string' ? message.content.trim() : '';
  const sources = lookup ? sourcesFrom(message) : [];
  if (!answer) return json(502, { error: lookup ? 'Web search failed. No answer was invented.' : 'The AI service returned an empty answer.' });
  if (lookup && sources.length === 0) return json(502, { error: 'Web search returned no usable sources. No answer was invented.' });
  return json(200, { answer, sources });
});
