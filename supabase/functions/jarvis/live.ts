import { bytes, ChatError, matchesTopic, wiki, type Source } from './groq.ts';
import { language, searchTopic, type Office } from '../_shared/publicQuestions.ts';

export type Evidence = { sources: Source[]; reference: string; answer?: string };
const userAgent = 'LifeOS/2.0 (https://github.com/rathouraman1204-beep/MY-LIFE-OS)';
const unavailable = (why: string) => new ChatError(503, why);

// Hosts and paths come only from the fixed adapters below. No credentials, arbitrary URLs or redirects.
async function get(url: string, signal: AbortSignal, maxBytes = 600000) {
  const response = await fetch(url, {
    redirect: 'error',
    headers: { 'User-Agent': userAgent },
    signal: AbortSignal.any([signal, AbortSignal.timeout(6500)]),
  });
  if (!response.ok || !response.body) throw unavailable('Source unavailable.');
  const reader = response.body.getReader();
  const decoder = new TextDecoder();
  let text = '', size = 0;
  try {
    while (true) {
      const {done, value} = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > maxBytes) throw unavailable('Source too large.');
      text += decoder.decode(value, {stream:true});
    }
    return text + decoder.decode();
  } finally {
    await reader.cancel().catch(()=>{});
  }
}

function plain(s: string) {
  return s.replace(/<script\b[\s\S]*?<\/script>|<style\b[\s\S]*?<\/style>/gi, ' ')
    .replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g,'$1').replace(/<[^>]*>/g, ' ')
    .replace(/&nbsp;|&#160;|\u00a0/g,' ').replace(/&amp;/g,'&')
    .replace(/&quot;/g,'"').replace(/&#39;|&apos;/g,"'").replace(/\s+/g,' ').trim();
}

const roles = {
  usPresident: ['President of the United States','अमेरिका के राष्ट्रपति','USA ke President','President_of_the_United_States'],
  indiaPresident: ['President of India','भारत के राष्ट्रपति','India ke President','President_of_India'],
  indiaPM: ['Prime Minister of India','भारत के प्रधानमंत्री','India ke Prime Minister','Prime_Minister_of_India'],
} as const;

type Candidate = Source & { name:string };
export function incumbent(text: string, kind: 'usa'|'whitehouse'|'wiki') {
  const pattern = kind === 'usa' ? /current president of the United States is ([^,;:()]{2,70}?[a-z]{2})\.(?=\s+[A-Z]|\s*$)/i
    : kind === 'whitehouse' ? /(?:Administration\s+)?\bPresident ([^,;:()]{3,60}?) (?:First Lady|First Gentleman|Vice President)\b/i
    : /\bIncumbent\s+(.{3,60}?)\s+since\s+(?:\d|[A-Z][a-z]+ \d)/i;
  const name = plain(text).match(pattern)?.[1]?.trim();
  if (!name || !/^[\p{L}.'’-]+(?: [\p{L}.'’-]+){1,5}$/u.test(name) || /\b(the|vice|of|president|current|and|acting)\b/i.test(name)) return;
  return name;
}

export async function officeAnswer(office: Office, prompt: string, signal: AbortSignal): Promise<Evidence> {
  const [english, hindi, hinglish, slug] = roles[office];
  const sources: (Source & {kind:'usa'|'whitehouse'|'wiki'})[] = [];
  if (office === 'usPresident') {
    sources.push({kind:'usa', title:'USA.gov', url:'https://www.usa.gov/presidents'},
      {kind:'whitehouse', title:'The White House', url:'https://www.whitehouse.gov/'});
  }
  sources.push({kind:'wiki', title:english + ' · Wikipedia', url:'https://en.wikipedia.org/wiki/'+slug});
  const results = await Promise.all(sources.map(async ({kind,title,url}) => {
    try {
      const name = incumbent(await get(url,signal,3000000),kind);
      if (name) return {name,title,url};
    } catch { /* Try the other independent sources. */ }
  }));
  const valid = results.filter((r):r is Candidate=>!!r);
  if (!valid.length) throw unavailable('I could not verify this officeholder. Please retry in a moment.');
  const identity = (name:string) => {
    const parts = name.toLowerCase().split(' ');
    return parts[0] + ' ' + parts.at(-1);
  };
  if (new Set(valid.map(r=>identity(r.name))).size!==1)
    throw unavailable('The sources disagree on the current officeholder. Please check the official site.');
  const who = valid[0].name;
  const lang = language(prompt);
  const answer = lang === 'Hindi' ? hindi + ' ' + who + ' हैं।'
    : lang === 'Hinglish' ? hinglish + ' ' + who + ' hain.'
    : who + ' is the current ' + english + '.';
  return {answer, reference:'', sources:valid.map(({title,url})=>({title,url}))};
}

function bounded(reference: string) {
  let s = reference.slice(0,2000);
  while (bytes(JSON.stringify(s))>2350) s=s.slice(0,-80);
  return s;
}

async function weather(prompt:string,signal:AbortSignal): Promise<Evidence> {
  const location = prompt.replace(/^(?:what(?:'s| is) (?:the )?|how(?:'s| is) (?:the )?|show (?:me )?)?/i,'')
    .replace(/\b(the|current|weather|forecast|temperature|in|at|for|today|now|right now|is|ka|mausam|aaj|kaisa|hai)\b|मौसम|कैसा|आज|है|का|[?.,!।]/gi,' ')
    .replace(/\s+/g,' ').trim();
  if (!/^[\p{L}\p{M}][\p{L}\p{M} '-]{1,50}$/u.test(location))
    throw new ChatError(400,'Include a city, for example “Weather in Delhi”.');
  const geo = 'https://geocoding-api.open-meteo.com/v1/search?name='+encodeURIComponent(location)+'&count=1&language=en&format=json';
  const place = JSON.parse(await get(geo,signal)).results?.[0];
  if (!Number.isFinite(place?.latitude)||!Number.isFinite(place?.longitude))
    throw new ChatError(400,'City not found. Try the city name alone after “weather in”.');
  const url='https://api.open-meteo.com/v1/forecast?latitude='+Number(place.latitude)+'&longitude='+Number(place.longitude)+'&current=temperature_2m,weather_code,apparent_temperature,wind_speed_10m&timezone=auto';
  const data=JSON.parse(await get(url,signal));
  const c=data.current;
  const time=Date.parse(c?.time+'Z')-Number(data.utc_offset_seconds)*1000;
  if (!Number.isFinite(c?.temperature_2m)||!Number.isFinite(time)||Math.abs(Date.now()-time)>7200000)
    throw unavailable('Fresh weather data is unavailable for this city.');
  return {sources:[{title:'Open-Meteo',url}],reference:bounded(JSON.stringify({
    city:place.name, region:place.admin1, country:place.country, localTime:c.time, timezone:data.timezone,
    temperatureC:c.temperature_2m,feelsLikeC:c.apparent_temperature,windKmH:c.wind_speed_10m, WMOweatherCode:c.weather_code,
    scope:'Current conditions only. Include the location. No predictions.',
  }))};
}

async function exchange(match: RegExpMatchArray,signal:AbortSignal):Promise<Evidence> {
  const [,raw,base,target]=match;
  const amount=Number(raw||1);
  const url='https://api.frankfurter.dev/v1/latest?base='+base+'&symbols='+target;
  const data=JSON.parse(await get(url,signal));
  const rate=data.rates?.[target];
  const age=Date.now()-Date.parse(data.date);
  if (data.base!==base||!Number.isFinite(rate)||rate<=0||!Number.isFinite(age)||age< -86400000||age>7*86400000)
    throw unavailable('I could not verify a recent exchange rate for that pair.');
  const format=(n:number)=>n.toLocaleString('en-IN',{maximumFractionDigits:4});
  return {answer:format(amount)+' '+base+' ≈ '+format(rate*amount)+' '+target+' (reference rate, '+data.date+').',
    reference:'',sources:[{title:'Frankfurter · '+data.date,url}]};
}

const feeds = {
  world: 'https://feeds.bbci.co.uk/news/world/rss.xml',
  cricket: 'https://feeds.bbci.co.uk/sport/cricket/rss.xml',
  sport: 'https://feeds.bbci.co.uk/sport/rss.xml',
  business: 'https://feeds.bbci.co.uk/news/business/rss.xml',
};
export function headlines(
  xml: string,
  now = Date.now(),
  topic = '',
  start = now - 7 * 86400000,
  end = now + 300000,
) {
  const rows: { title: string; url: string; date: string; publisher: string }[] = [];
  for (const block of xml.split(/<item>/i).slice(1, 101)) {
    const title = plain(block.match(/<title>([\s\S]*?)<\/title>/i)?.[1] ?? '');
    const href = plain(block.match(/<link>([\s\S]*?)<\/link>/i)?.[1] ?? '');
    const published = Date.parse(plain(block.match(/<pubDate>([\s\S]*?)<\/pubDate>/i)?.[1] ?? ''));
    if (
      !title ||
      !Number.isFinite(published) ||
      published > now + 300000 ||
      published < start ||
      published >= end
    )
      continue;
    try {
      const u = new URL(href);
      if (
        u.protocol !== 'https:' ||
        u.username ||
        u.password ||
        u.port ||
        !['news.google.com', 'www.bbc.co.uk', 'www.bbc.com'].includes(u.hostname)
      )
        continue;
      const publisher =
        plain(block.match(/<source\b[^>]*>([\s\S]*?)<\/source>/i)?.[1] ?? '') ||
        (u.hostname === 'news.google.com' ? 'Google News' : 'BBC');
      const headline = (
        title.endsWith(' - ' + publisher) ? title.slice(0, -publisher.length - 3) : title
      ).slice(0, 240);
      if (topic && !matchesTopic(topic, headline)) continue;
      rows.push({
        title: headline,
        url: u.href,
        date: new Date(published).toISOString(),
        publisher: publisher.slice(0, 55),
      });
    } catch {
      /* Broken link */
    }
  }
  const chosen: typeof rows = [];
  for (const row of rows.sort((a, b) => b.date.localeCompare(a.date))) {
    if (chosen.some((x) => x.url === row.url || x.title === row.title)) continue;
    if (row.publisher !== 'BBC' && chosen.some((x) => x.publisher === row.publisher)) continue;
    chosen.push(row);
    if (chosen.length === 4) break;
  }
  return chosen;
}

// A named month or range is a publication window, never a request for today's news.
const months = 'january february march april may june july august september october november december'.split(
  ' ',
);
const monthPattern = months.map((m) => m.slice(0, 3) + '(?:' + m.slice(3) + ')?').join('|');
const period = new RegExp(
  '\\b(?:in |during |from |between )?(' +
    monthPattern +
    ')(?:\\s*(?:[-–—]|and|to|through)\\s*(' +
    monthPattern +
    '))?(?:[ ,]+(20\\d\\d))?$',
  'i',
);

export function newsQuery(q: string, now = Date.now()) {
  const range = q.match(period);
  let start = now - 7 * 86400000,
    end = now + 300000,
    filter = 'when:7d';
  if (
    range &&
    range.index &&
    (range[2] || range[3] || /^(in|during|from|between) /i.test(range[0])) &&
    !/\d\s*$/.test(q.slice(0, range.index))
  ) {
    const index = (value: string) => months.findIndex((m) => m.startsWith(value.toLowerCase()));
    const first = index(range[1]),
      last = index(range[2] || range[1]);
    const today = new Date(now);
    const year = Number(range[3]) || today.getUTCFullYear() - Number(first > today.getUTCMonth());
    start = Date.UTC(year, first);
    end = Date.UTC(year + Number(last < first), last + 1);
    const day = (t: number) => new Date(t).toISOString().slice(0, 10);
    filter = 'after:' + day(start) + ' before:' + day(end);
    q = q.slice(0, range.index);
  }
  const term = q
    .replace(
      /\b(what(?:'s| is| are)?|summari[sz]e|explain|happened (?:to|with|at|in)|the|latest|current|recent|breaking|today'?s?|news|show|me|give|update[s]?|headlines?|about|on|please|for|right now|trending)\b|[?!]/gi,
      ' ',
    )
    .replace(/\s+/g, ' ')
    .trim();
  return { term, filter, start, end };
}

async function news(query: ReturnType<typeof newsQuery>, signal: AbortSignal): Promise<Evidence> {
  const { term, filter, start, end } = query;
  const category =
    filter !== 'when:7d'
      ? undefined
      : !term || /^world$/i.test(term)
        ? feeds.world
        : /^cricket$/i.test(term)
          ? feeds.cricket
          : /^sports?$/i.test(term)
            ? feeds.sport
            : /^(business|markets?|stock markets?)$/i.test(term)
              ? feeds.business
              : undefined;
  if (!category && !term) throw new ChatError(400, 'Include a topic with the date range.');
  const feed =
    category ||
    'https://news.google.com/rss/search?q=' +
      encodeURIComponent(term + ' ' + filter) +
      '&hl=en-IN&gl=IN&ceid=IN:en';
  const items = headlines(await get(feed, signal, 1200000), Date.now(), category ? '' : term, start, end);
  if (!items.length) throw unavailable('No matching headlines. Check the name or try a shorter topic.');
  // Each numbered link has a complete headline in the answer, even on a small screen.
  const lines = items.map((r, i) => '[' + (i + 1) + '] ' + r.date.slice(0, 10) + ' · ' + r.title);
  return {
    sources: items.map(({ publisher, url, date }) => ({ title: publisher + ' · ' + date.slice(0, 10), url })),
    reference: lines.join('\n'),
  };
}

export async function publicLookup(q: string, signal: AbortSignal): Promise<Evidence> {
  const topic = searchTopic(q);
  if (!topic) throw new ChatError(400, 'Include a public name or topic to search for.');
  if (/\b(weather|temperature|forecast|mausam)\b|मौसम/i.test(topic))
    return weather(topic, signal).catch((e) => {
      throw e instanceof ChatError
        ? e
        : unavailable('Weather is unavailable right now. Try a city name or retry later.');
    });
  const pair = topic
    .toUpperCase()
    .match(
      /\b(?:(\d{1,7}(?:\.\d{1,2})?)\s*)?(USD|INR|GBP|EUR|CAD|AUD|JPY|CHF)\s+(?:IN|TO)\s+(USD|INR|GBP|EUR|CAD|AUD|JPY|CHF)\b/,
    );
  if (pair)
    return exchange(pair, signal).catch(() => {
      throw unavailable('No recent rate found for this pair.');
    });
  const query = newsQuery(topic);
  const headlinesOnly =
    query.filter !== 'when:7d' ||
    /\b(news|sports?|cricket|headlines?|markets?|stocks?|score|trending|recent|latest|today|updates?|what happened)\b/i.test(
      topic,
    );
  if (!headlinesOnly) {
    try {
      const page = await wiki(q, signal);
      return { ...page, reference: '[1] Wikipedia · ' + page.sources[0].title + '\n' + page.reference };
    } catch {
      /* A missing or ambiguous article can still have matching coverage. */
    }
  }
  const result = await news(query, signal).catch((e) => {
    throw e instanceof ChatError ? e : unavailable('News search is unavailable. Try again shortly.');
  });
  const label =
    query.filter === 'when:7d'
      ? 'Headlines from the past week'
      : 'Headlines published ' +
        new Date(query.start).toISOString().slice(0, 10) +
        ' to ' +
        new Date(query.end - 1).toISOString().slice(0, 10);
  // A headline proves publication, not the events described or live price/score.
  if (
    language(q) === 'English' &&
    !/\b(why|how|explain|summari[sz]e|price|score|compare|what happened)\b/i.test(topic)
  )
    return { ...result, answer: label + '\n\n' + result.reference.split('\n').join('\n\n') };
  const prefix = label + '. Report only what the headlines state. Cite dates. No live prices or scores.\n';
  const lines = result.reference.split('\n');
  while (lines.length && bytes(JSON.stringify(prefix + lines.join('\n'))) > 2300) lines.pop();
  if (!lines.length) throw unavailable('Could not fit the headline. Try a shorter topic.');
  return { reference: prefix + lines.join('\n'), sources: result.sources.slice(0, lines.length) };
}
