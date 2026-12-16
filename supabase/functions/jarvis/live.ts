import { bytes, ChatError, wiki, type Source } from './groq.ts';
import { language, type Office } from '../_shared/publicQuestions.ts';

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
export function headlines(xml:string, now=Date.now()) {
  const rows: {title:string; url:string; date:string; publisher:string}[]=[];
  for (const block of xml.split(/<item>/i).slice(1,101)) {
    const title=plain(block.match(/<title>([\s\S]*?)<\/title>/i)?.[1]??'');
    const href=plain(block.match(/<link>([\s\S]*?)<\/link>/i)?.[1]??'');
    const published=Date.parse(plain(block.match(/<pubDate>([\s\S]*?)<\/pubDate>/i)?.[1]??''));
    if (!title || !Number.isFinite(published) || published>now+300000 || now-published>7*86400000) continue;
    try {
      const u=new URL(href);
      if (u.protocol!=='https:' || u.username || u.password || u.port ||
          !['news.google.com','www.bbc.co.uk','www.bbc.com'].includes(u.hostname)) continue;
      const publisher=plain(block.match(/<source\b[^>]*>([\s\S]*?)<\/source>/i)?.[1]??'') || (u.hostname==='news.google.com'?'Google News':'BBC');
      rows.push({title:title.slice(0,240),url:u.href,date:new Date(published).toISOString(),publisher:publisher.slice(0,55)});
    } catch { /* Broken link */ }
  }
  const chosen:typeof rows=[];
  for(const row of rows.sort((a,b)=>b.date.localeCompare(a.date))){
    if(chosen.some(x=>x.url===row.url||x.title===row.title))continue;
    if(row.publisher!=='BBC' && chosen.some(x=>x.publisher===row.publisher)) continue;
    chosen.push(row);
    if(chosen.length===4)break;
  }
  return chosen;
}

async function news(q:string, signal:AbortSignal):Promise<Evidence> {
  const term=q.replace(/\b(what(?:'s| is| are)?|the|latest|current|breaking|today'?s?|news|show|me|give|update[s]?|headlines?|about|on|please)\b|[?!]/gi,' ')
    .replace(/\s+/g,' ').trim();
  const feed = !term||/^world$/i.test(term)?feeds.world
    : /^cricket$/i.test(term)?feeds.cricket
    : /^sports?$/i.test(term)?feeds.sport
    : /^(business|markets?|stock markets?)$/i.test(term)?feeds.business
    : 'https://news.google.com/rss/search?q='+encodeURIComponent(term+' when:7d')+'&hl=en-IN&gl=IN&ceid=IN:en';
  const items=headlines(await get(feed,signal,1200000));
  if (!items.length) throw unavailable('No recent headlines matched. Try a shorter topic.');
  return {
    sources:items.map(({publisher,url,date})=>({title:publisher+' · '+date.slice(0,10),url})),
    reference:bounded('Recent headlines only. Include the publication dates. Do not infer live prices, scores or events from unrelated headlines.\n'+
      items.map((r,i)=>'['+(i+1)+'] '+r.date+' '+r.title).join('\n')),
  };
}

export async function publicLookup(q:string,signal:AbortSignal):Promise<Evidence> {
  if (/\b(weather|temperature|forecast|mausam)\b|मौसम/i.test(q))
    return weather(q,signal).catch(e=>{throw e instanceof ChatError ? e : unavailable('Weather is unavailable right now. Try a city name or retry later.')});
  const pair=q.toUpperCase().match(/\b(?:(\d{1,7}(?:\.\d{1,2})?)\s*)?(USD|INR|GBP|EUR|CAD|AUD|JPY|CHF)\s+(?:IN|TO)\s+(USD|INR|GBP|EUR|CAD|AUD|JPY|CHF)\b/);
  if (pair) return exchange(pair,signal).catch(()=>{throw unavailable('No recent rate found for this pair.')});
  if (/\b(news|sports?|cricket|headlines?|markets?|stocks?|score|trending|latest|today|updates?)\b/i.test(q)) return news(q,signal).catch(()=>{throw unavailable('No current headlines found. Try a shorter topic.')});
  const results = await Promise.allSettled([wiki(q,signal),news(q,signal)]);
  const found=results.flatMap(r=>r.status==='fulfilled'?[r.value]:[]);
  if (!found.length) throw unavailable('No reliable sources found. Try a shorter topic or check an official source.');
  return {reference:bounded(found.map(r=>r.sources[0].title+': '+r.reference).join('\n')),
    sources:found.flatMap(r=>r.sources).slice(0,5)};
}
