import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { needsLive, privateText, searchTopic } from '../../../supabase/functions/_shared/publicQuestions';
import { formatMoney } from '@/lib/money';
import { MoneyText } from '@/components/MoneyText';
import { Reply, ReplyTools } from './Reply';
import { useState, useEffect, useRef, useLayoutEffect } from 'react';
import {
  ChevronLeft, Mic, ArrowUpRight, Wallet, Timer, CalendarCheck, Fuel, LockKeyhole, SlidersHorizontal, SquarePen, Search, MessageCircle, Sparkles,
  History,
  ArrowUp,
  Trash2,
  Square,
  Gauge,
  BookOpen,
  Globe2,
  Check,
  X,
} from 'lucide-react';
import {
  models,
  chat,
  listChats,
  loadChat,
  removeChat,
  usage,
  type Chat,
  type Usage,
  type Turn,
  type Model,
  type Lookup,
} from './jarvis';


import { useNavigate } from 'react-router-dom';
import { usePreferences } from '@/db/hooks';
import { ExpenseForm } from '@/features/finance/QuickExpensePage';
import { routeQuestion, type LocalReply } from './intents';
import { answerLocal } from './personal';
import { confirmAction } from './confirmAction';

type Entry = Turn & Partial<LocalReply> & { local?: boolean };
type Speech = {
  start: () => void;
  abort: () => void;
  lang: string;
  onresult: (e: { results: { transcript: string }[][] }) => void;
  onerror: () => void;
  onend: () => void;
};
const prompts = [
  { label: 'Yesterday’s spending', question: 'How much did I spend yesterday?', icon: Wallet },
  { label: 'Salary this month', question: 'My salary this month', icon: CalendarCheck },
  { label: 'Log fuel', question: 'Log 150 for fuel', icon: Fuel },
  { label: 'Focus for 25 min', question: 'Start a 25 min timer', icon: Timer },
];

const periods = [
  ['Yesterday', 'Yesterday'],
  ['Today', 'Today'],
  ['This week', 'This week so far'],
  ['This month', 'This month so far'],
] as const;

type View = 'chat' | 'history' | 'usage';
const name = (m?: string) => (m === models[1] ? '120B' : '20B');
const message = (error: unknown) => (error instanceof Error ? error.message : 'Please try again.');
export function AssistantChat({
  owner,
  close,
  orb,
}: {
  owner: string | null;
  close: () => void;
  orb: React.ReactNode;
}) {
  const prefs = usePreferences();
  const navigate = useNavigate();
  const input = useRef<HTMLTextAreaElement>(null);
  const speech = useRef<Speech | null>(null);
  const [tools, setTools] = useState(false);
  const [filter, setFilter] = useState('');
  const picker = useRef<HTMLDivElement>(null);
  const modeButton = useRef<HTMLButtonElement>(null);
  const toggle = useRef<HTMLButtonElement>(null);
  const [allowCloud, setAllowCloud] = useState(false);
  const [askCloud, setAskCloud] = useState(false);
  const [listening, setListening] = useState(false);
  const [model, setModel] = useState<Model>(models[0]);
  const [lookup, setLookup] = useState<Lookup>('');
  const [searching, setSearching] = useState(false);
  const [view, setView] = useState<View>('chat');
  const [stats, setStats] = useState<Usage>();
  const [chats, setChats] = useState<Chat[]>([]);
  const [chatId, setChatId] = useState<string | null>(null);
  const [turns, setTurns] = useState<Entry[]>([]);
  const [pending, setPending] = useState<Turn | null>(null);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const [confirm, setConfirm] = useState<string>();
  const feed = useRef<HTMLDivElement>(null);
  const controller = useRef<AbortController | null>(null);
  const follow = useRef(true);
  const current = stats?.models.find((r) => r.model === model);
  const disabled = stats && (!stats.ready || stats.paused);
  const previous = turns.at(-1)?.topic;
  const local = text.trim() ? routeQuestion(text, prefs.currency, previous) : null;
  const external = !!text.trim() && !local;
  const autoSearch = !lookup && external && !privateText(text) && needsLive(text);
  const mode: Lookup = autoSearch ? 'live' : lookup;
  const warning = !!current && (current.requests >= 64 || current.tokens >= 128000);
  useEffect(()=>{ if (tools) picker.current?.querySelector('select')?.focus({preventScroll:true}); },[tools]);
  const welcome = view === 'chat' && !turns.length && !pending;
  const hour = new Date().getHours();
  const greeting = hour < 12 ? 'Good morning' : hour < 17 ? 'Good afternoon' : 'Good evening';
  const visibleChats = chats.filter(c => c.title.toLowerCase().includes(filter.trim().toLowerCase()));
  useLayoutEffect(() => {
    const field = input.current;
    if (!field) return;
    field.style.height = 'auto';
    field.style.height = field.scrollHeight + 'px';
    if (follow.current && feed.current && !welcome && view === 'chat')
      feed.current.scrollTop = feed.current.scrollHeight;
  }, [text, view, welcome, askCloud]);
  useEffect(() => {
    if (!tools) return;
    const outside = (event: Event) => {
      if (event.target instanceof Node && !picker.current?.contains(event.target)
        && !toggle.current?.contains(event.target) && !modeButton.current?.contains(event.target)) setTools(false);
    };
    document.addEventListener('pointerdown', outside);
    document.addEventListener('focusin', outside);
    return () => {
      document.removeEventListener('pointerdown', outside);
      document.removeEventListener('focusin', outside);
    };
  }, [tools]);
  const Recognition =
    (
      window as unknown as {
        SpeechRecognition?: new () => Speech;
        webkitSpeechRecognition?: new () => Speech;
      }
    ).SpeechRecognition ??
    (window as unknown as { webkitSpeechRecognition?: new () => Speech }).webkitSpeechRecognition;
  useEffect(() => () => speech.current?.abort(), []);
  function listen() {
    if (directAndroid) {
      setTools(false);
      if (androidCommand('voice_panel') !== 'ok') setError('Unlock your phone to use voice input.');
      return;
    }
    if (listening) {
      speech.current?.abort();
      return;
    }
    if (!Recognition) return;
    const mic = new Recognition();
    speech.current = mic;
    mic.lang = 'en-IN';
    mic.onresult = (e) => {
      setAskCloud(false);
      setText(e.results[0]?.[0]?.transcript ?? '');
      input.current?.focus();
    };
    mic.onerror = () => setError('Voice input unavailable. Check microphone permissions or type instead.');
    mic.onend = () => setListening(false);
    try {
      setError('');
      mic.start();
      setListening(true);
    } catch {
      setError('Could not start your microphone.');
    }
  }
  useEffect(() => {
    if (!owner) return;
    let active = true;
    void usage()
      .then((s) => {
        if (active) setStats(s);
      })
      .catch(() => {
        if (active) setStats(undefined);
      });
    return () => {
      active = false;
      controller.current?.abort();
    };
  }, []);
  useEffect(() => {
    const el = feed.current;
    if (el && follow.current) el.scrollTop = view === 'chat' && (turns.length || pending) ? el.scrollHeight : 0;
  }, [turns, pending, view, error]);

  async function run(fn: () => Promise<void>) {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await fn();
    } catch (err) {
      setError(message(err));
    } finally {
      setBusy(false);
    }
  }
  function open(next: View) {
    setAskCloud(false);
    if (busy) return;
    if (next !== 'chat') speech.current?.abort();
    setTools(false);
    setFilter('');
    if (next !== 'chat') setIncoming('');
    setView(next);
    setConfirm(undefined);
    setError('');
    follow.current = true;
    if (owner && next === 'history') {
      setChats([]);
      void run(async () => setChats(await listChats(owner)));
    }
    if (owner && next === 'usage') void run(async () => setStats(await usage()));
  }
  function reset() {
    speech.current?.abort();
    setAllowCloud(false);
    setChatId(null);
    setIncoming('');
    setTurns([]);
    setText('');
    setLookup('');
    open('chat');
  }
  // Quick actions only use device tools. Leave an unsent draft intact.
  function askDevice(question: string) {
    if (listening || busy) return;
    const request = routeQuestion(question, prefs.currency);
    if (!request) return;
    setAskCloud(false);
    follow.current = true;
    void run(async () => {
      const reply = await answerLocal(request, prefs);
      setTurns(old => [...old, { question, ...reply, local: true }]);
    });
  }

  const [incoming, setIncoming] = useState('');
  const hasDraft = useRef(false);
  hasDraft.current = Boolean(text.trim() || turns.at(-1)?.action);

  function acceptVoice(question: string) {
    setAskCloud(false);
    setIncoming('');
    setLookup('');
    setText('');
    // Device requests only prepare a review or read a summary. No automatic cloud dispatch.
    if (routeQuestion(question, prefs.currency)) askDevice(question);
    else setText(question);
  }
  useEffect(() => {
    if (!directAndroid || !owner || busy) return;
    const receive = () => {
      const raw = androidCommand('assistant_take');
      if (!raw) return;
      let request;
      try { request = JSON.parse(raw); } catch { return; }
      if (typeof request?.text !== 'string') return;
      open('chat');
      const question = request.text.trim().slice(0,1800);
      if (!question) return;
      if (hasDraft.current) setIncoming(question);
      else acceptVoice(question);
    };
    receive();
    window.addEventListener('lifeos-android', receive);
    return () => window.removeEventListener('lifeos-android', receive);
  }, [owner, busy]);

  async function send(approved = false) {
    const question = text.trim();
    if (!question || busy || listening || incoming) return;
    setTools(false);
    follow.current = true;
    if (local) {
      const reply = await answerLocal(local, prefs);
      setTurns((old) => [...old, { question, ...reply, local: true }]);
      setLookup('');
      setText('');
      return;
    }
    if (!owner) throw Error('Sign in for general questions. Personal tools still work here.');
    if (!navigator.onLine) throw Error('Offline. Your spending, tasks and timers still work here.');
    if (disabled) throw Error(stats?.paused ? 'Cloud AI is paused.' : 'Groq is not configured.');
    if (mode && (privateText(question) || question.length > 180))
      throw Error('Use a short public topic without personal details or links.');
    if (mode && !searchTopic(question))
      throw Error('Include the name or topic you want to search for.');
    if (!approved && (!allowCloud || mode)) {
      setAskCloud(true);
      return;
    }
    setAskCloud(false);
    const abort = new AbortController();
    controller.current = abort;
    setSearching(!!mode);
    setPending({ question, answer: '' });
    setText('');
    let answer = '',
      frame = 0;
    const timeout = window.setTimeout(() => abort.abort(), 60000);
    try {
      const result = await chat(question, model, chatId, mode, abort.signal, (part) => {
        answer += part;
        if (!frame)
          frame = requestAnimationFrame(() => {
            frame = 0;
            setPending({ question, answer });
          });
      });
      setChatId(result.chatId);
      // A server reply cannot supply navigation targets or confirmation controls.
      const { answer: reply, checkedAt, model: usedModel } = result;
      const sources = result.sources?.filter(s => /^https:\/\//i.test(s.url));
      setTurns((old) => [...old, { question, answer: reply, sources, checkedAt, model: usedModel }]);
      setLookup('');
    } catch (err) {
      setText(question);
      throw Error(abort.signal.aborted ? 'Stopped. Check saved chats before resending.' : message(err));
    } finally {
      clearTimeout(timeout);
      cancelAnimationFrame(frame);
      controller.current = null;
      setPending(null);
      setSearching(false);
      void usage()
        .then(setStats)
        .catch(() => undefined);
    }
  }
  function finish(item: Entry, answer: string) {
    setTurns(old => old.map(t => t === item ? { question: item.question, answer, local: true } : t));
  }
  function controls(item: Entry) {
    const action = item.action;
    if (!action) return null;
    const cancel = <button type="button" disabled={busy} onClick={() => finish(item,'Cancelled.')}>Cancel</button>;
    if (action.kind === 'expense') return (
      <div className="expense-entry nx-expense">
        <ExpenseForm draft={action.draft}
          onSaved={() => finish(item,'Expense saved. You can review it in Transactions.')} />
        <div className="ja-confirm">{cancel}</div>
      </div>
    );
    return (
      <div className="ja-confirm">
        <button type="button" disabled={busy}
          onClick={() => void run(async () => finish(item, await confirmAction(action,prefs.timezone)))}>
          {action.kind === 'timer' ? 'Start focus' : action.kind === 'project' ? 'Create project' : 'Add task'}
        </button>
        {cancel}
      </div>
    );
  }
  return (
    <>
      <header className="ja-top">
        <button onClick={view === 'chat' ? close : () => open('chat')} disabled={view !== 'chat' && busy}
          data-close-panel={view !== 'chat' ? '' : undefined}
          aria-label={view === 'chat' ? 'Close assistant' : 'Back to chat'}>
          <ChevronLeft size={21}/>
        </button>
        <strong>JARVIS</strong>
        <div className="ja-actions">
          {owner && <>
            <button disabled={busy} className={warning ? 'ja-warn' : ''} title="AI usage" aria-label="AI usage"
              aria-pressed={view==='usage'} onClick={()=>open(view==='usage'?'chat':'usage')}>
              <Gauge size={19}/><span>Usage</span>
            </button>
            <button disabled={busy} title="Saved chats" aria-label="Saved chats"
              aria-pressed={view==='history'} onClick={()=>open(view==='history'?'chat':'history')}>
              <History size={19}/><span>History</span>
            </button>
          </>}
          <button disabled={busy} title="New chat" aria-label="New chat" onClick={reset}>
            <SquarePen size={18}/><span>New chat</span>
          </button>
        </div>
      </header>
      <div
        className="nx-feed ja-feed" data-view={view}
        ref={feed}
        onScroll={(e) => {
          const el = e.currentTarget;
          follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 90;
        }}
      >
        {view === 'chat' && (
          <>
            {welcome && (
              <div className="nx-welcome">
                {orb}
                <h1>{greeting}, <em>{prefs.profileName.trim().split(/\s+/)[0] || 'there'}.</em></h1>
                <p>What’s on your mind?</p>
                <div className="ja-shortcuts" role="group" aria-label="Quick actions">
                  {prompts.map(({ label, question, icon: Icon }) => (
                    <button key={label} type="button" disabled={busy || listening}
                      onClick={() => askDevice(question)}>
                      <Icon size={17} />{label}{Icon === Fuel && <span><MoneyText value={formatMoney(15000,prefs.currency)} /></span>}
                    </button>
                  ))}
                </div>
              </div>
            )}
            {turns.map((turn, i) => (
              <article key={i}>
                <div className="nx-ask">{turn.question}</div>
                <div className="ja-author">
                  <span className="j-mark"><Sparkles size={15}/></span> Jarvis
                  {turn.local ? <small><LockKeyhole size={12}/> On device</small> :
                    turn.sources?.length ? <small><Globe2 size={12}/> Sources</small> : null}
                </div>
                {turn.spending ? (
                  <section className="ja-spend" aria-label="Spending summary">
                    <div>
                      <span>{turn.spending.scope} · {turn.spending.dateLabel}</span>
                      <strong><MoneyText value={turn.spending.amount} /></strong>
                      <p>{turn.spending.count === 0 ? 'No matching payments on this device' :
                        turn.spending.count === 1 ? '1 payment' : turn.spending.count + ' payments'}</p>
                    </div>
                    {i === turns.length - 1 &&
                      <div className="ja-ranges" role="group" aria-label="Check another period">
                        {periods.map(([caption, period]) => {
                          const selected = turn.spending?.period === period;
                          return (
                            <button type="button" key={caption} aria-pressed={selected}
                              disabled={busy || listening || selected}
                              onClick={() => askDevice((turn.spending?.scope === 'Expenses' ? '' : turn.spending?.scope + ' ') +
                                'spending ' + caption.toLowerCase())}>
                              {caption}
                            </button>
                          );
                        })}
                      </div>
                    }
                  </section>
                ) : turn.local ? <div className="ja-answer">{turn.answer}</div> : <Reply text={turn.answer}/>}
                {turn.path && (
                  <button className="nx-link" onClick={() => { close(); navigate(turn.path!); }}>
                    {turn.label} <ArrowUpRight size={16} />
                  </button>
                )}
                {i === turns.length - 1 && controls(turn)}
                {!!turn.sources?.length && (
                  <div className="ja-sources">
                    {turn.sources.map((s, index) => (
                      <a key={s.url} href={s.url} target="_blank" rel="noopener noreferrer">
                        <span>{index + 1}</span> {s.title} <ArrowUpRight size={12} />
                      </a>
                    ))}
                    {turn.checkedAt && <small>Checked {new Date(turn.checkedAt).toLocaleString('en-IN', { dateStyle:'medium', timeStyle:'short' })}</small>}
                  </div>
                )}
                {(!turn.local || (directAndroid && !turn.action)) && <ReplyTools text={turn.answer}/>}
              </article>
            ))}
            {pending && (
              <article>
                <div className="nx-ask">{pending.question}</div>
                <div className="ja-author"><span className="j-mark"><Sparkles size={15}/></span> Jarvis</div>
                <div className="ja-answer">
                  {pending.answer || <span className="j-busy" role="status">{searching ? 'Checking sources…' : 'Thinking…'}</span>}
                </div>
              </article>
            )}
          </>
        )}
        {owner && view === 'history' && (
          <section className="ja-section">
            <h2>Saved chats</h2>
            <p>Your last 100 cloud conversations. Personal replies stay on this device.</p>
            <label className="j-filter"><Search size={18}/>
              <input type="search" placeholder="Search conversations" aria-label="Search conversations" value={filter}
                onChange={e=>{ setFilter(e.target.value); setConfirm(undefined); }} />
            </label>
            {!busy && !!chats.length && !visibleChats.length && <p>No chats match this search.</p>}
            {!busy && !chats.length && !error && <p>Your cloud chats will appear here.</p>}
            {visibleChats.map((row) => (
              <div className="ja-row" key={row.id}>
                {confirm === row.id ? (
                  <>
                    <span>Delete this chat and its messages?</span>
                    <button
                      aria-label="Confirm deletion"
                      disabled={busy}
                      onClick={() =>
                        void run(async () => {
                          await removeChat(owner, row.id);
                          setChats((list) => list.filter((c) => c.id !== row.id));
                          setConfirm(undefined);
                          if (chatId === row.id) {
                            setAllowCloud(false);
                            setChatId(null);
                            setTurns([]);
                            setText('');
                          }
                        })
                      }
                    >
                      <Check size={19} />
                    </button>
                    <button aria-label="Keep chat" onClick={() => setConfirm(undefined)}>
                      <X size={18} />
                    </button>
                  </>
                ) : (
                  <>
                    <button
                      className="ja-title"
                      disabled={busy}
                      onClick={() =>
                        void run(async () => {
                          const past = await loadChat(owner, row.id);
                          setChatId(row.id);
                          setAllowCloud(false);
                          setTurns(past);
                          setText('');
                          setLookup('');
                          setView('chat');
                          follow.current = true;
                        })
                      }
                    >
                      <MessageCircle size={18}/><span>{row.title}</span>
                      <small>{new Date(row.updated_at).toLocaleDateString()}</small>
                    </button>
                    <button
                      disabled={busy}
                      aria-label={'Delete ' + row.title}
                      onClick={() => setConfirm(row.id)}
                    >
                      <Trash2 size={17} />
                    </button>
                  </>
                )}
              </div>
            ))}
          </section>
        )}
        {view === 'usage' && (
          <section className="ja-section">
            <h2>AI usage</h2>
            <p>Last 24 hours · Free plan</p>
            {stats?.models.map((m) => (
              <div className="ja-meter" key={m.model}>
                <strong>{m.model === models[0] ? 'Everyday' : 'Advanced'} <small>GPT-OSS {name(m.model)}</small></strong>
                <p>{m.requests} / 80 requests</p>
                <progress aria-label="Requests" max={80} value={m.requests} />
                <p>{m.tokens.toLocaleString()} / 160,000 tokens</p>
                <progress aria-label="Tokens" max={160000} value={m.tokens} />
              </div>
            ))}
            <small>
              Counts include attempts and token reservations. Groq may limit your organization sooner. No paid
              fallback.
            </small>
            <p>Web checks public sources for current questions. Wiki looks up encyclopedia topics. Dedicated live feeds cover current weather, news and exchange rates. Stock and sports news may lag live prices and scores.</p>
            <p>Only cloud questions count. Groq gets up to four prior cloud exchanges. Lookups send only your current topic.</p>
          </section>
        )}
        {busy && view !== 'chat' && <p role="status">Updating…</p>}
      </div>
      <footer className="ja-footer" hidden={view !== 'chat' && !error}>
        {error && <div className="j-error" role="alert"><span>{error}</span>
          <button type="button" aria-label="Dismiss error" onClick={()=>setError('')}><X size={16}/></button></div>}
        {incoming && view === 'chat' && <div className="ja-permission">
          <p>Replace the current draft with “{incoming}”?</p>
          <div className="ja-confirm">
            <button disabled={busy} onClick={()=>acceptVoice(incoming)}>Use voice request</button>
            <button onClick={()=>setIncoming('')}>Keep draft</button>
          </div>
        </div>}
        {!incoming && askCloud && external && owner && view === 'chat' && (
          <div className="ja-permission">
            <p>{mode
              ? <>Search for <strong style={{ overflowWrap: 'anywhere' }}>“{searchTopic(text)}”</strong>? {mode === 'wiki' ? 'Wikipedia' : 'Wikipedia, Google News or a data provider'} may receive the topic. Groq may summarize it. Earlier messages stay private. This answer is saved to your account.</>
              : 'Send general questions to Groq for this chat? They’re saved in your account. Personal results stay on this device.'}</p>
            <div className="ja-confirm">
              <button disabled={busy || listening} onClick={() => {
                if (!mode) setAllowCloud(true);
                void run(() => send(true));
              }}>{mode ? 'Search now' : 'Allow and send'}</button>
              <button disabled={busy} onClick={() => setAskCloud(false)}>Cancel</button>
            </div>
          </div>
        )}
        {listening && <p role="status">Listening…</p>}
        {view === 'chat' && (
          <form className="nx-compose" onSubmit={e=>{
            e.preventDefault();
            if (!listening) void run(()=>send());
          }}>
            <textarea ref={input} rows={1} aria-label="Message JARVIS"
              readOnly={busy} placeholder={lookup==='wiki' ? 'Look up a Wikipedia topic…' :
                lookup === 'live' ? 'Search public sources…' : 'Ask Jarvis anything…'}
              maxLength={2000} value={text}
              onKeyDown={e=>{
                if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing &&
                    !window.matchMedia('(pointer: coarse)').matches) {
                  e.preventDefault();
                  e.currentTarget.form?.requestSubmit();
                }
              }}
              onChange={e=>{setAskCloud(false); setError(''); setText(e.target.value);}} />
            <div className="j-controls">
              {owner && <button ref={toggle} type="button" title="Chat tools" aria-label="Chat tools"
                aria-expanded={tools} disabled={busy || listening} onClick={()=>setTools(!tools)}>
                <SlidersHorizontal size={18}/>
              </button>}
              {owner && !local && <button ref={modeButton} className="j-mode" type="button" disabled={busy}
                aria-label={lookup ? 'Clear search mode' : 'Select mode'}
                title={lookup ? 'Clear search mode' : 'Select mode'}
                onClick={()=>{ if (lookup) {setLookup('');setAskCloud(false);} else setTools(!tools); }}>
                {mode ? mode==='wiki' ? <BookOpen size={15}/> : <Globe2 size={15}/> : null}
                {mode ? mode==='wiki' ? 'Wiki' : 'Web' : model===models[0] ? 'Everyday' : 'Advanced'}
                {lookup && <X size={13}/>}
              </button>}
              {local && <span className="j-mode"><LockKeyhole size={13}/> On device</span>}
              {!local && !owner && <span className="j-mode">Device only</span>}
              <div className="j-space"/>
              {(directAndroid || Recognition) && !pending && <button type="button" onClick={listen} disabled={busy}
                title={directAndroid ? 'Open voice panel' : 'Dictate using your browser’s speech service'} aria-label="Dictate a message" aria-pressed={listening}>
                <Mic size={20}/>
              </button>}
              {pending ? <button className="j-submit" type="button" aria-label="Stop response" onClick={()=>controller.current?.abort()}>
                <Square size={16} fill="currentColor"/>
              </button> : <button className="j-submit" aria-label={external && owner ? mode ? 'Review public search' : 'Send to Groq' : 'Send message'}
                type="submit" disabled={!text.trim() || busy || listening || !!incoming}>
                <ArrowUp size={21} strokeWidth={2.3}/>
              </button>}
            </div>
            {owner && tools && <div className="j-tools" ref={picker} role="group" aria-label="Chat options">
              <div><strong>Chat tools</strong><button type="button" data-close-panel aria-label="Close tools"
                onClick={()=>{setTools(false);toggle.current?.focus();}}><X size={17}/></button></div>
              <label>Model
                <select aria-label="Reasoning model" value={model}
                  onChange={e=>setModel(e.target.value as Model)}>
                  <option value={models[0]}>Everyday · 20B</option>
                  <option value={models[1]}>Advanced · 120B</option>
                </select>
              </label>
              {directAndroid && <button type="button" onClick={()=>{setTools(false); androidCommand('assistant_settings');}}>
                <Mic size={17}/> Android assistant settings
              </button>}
              <p>{local ? 'Personal requests stay on this device.' : 'Search this question only'}</p>
              {([['live','Web',Globe2],['wiki','Wiki',BookOpen]] as const).map(([key,label,Icon])=>(
                <button key={key} type="button" aria-pressed={!local && lookup===key} disabled={!!local}
                  onClick={()=>{setAskCloud(false);setLookup(lookup===key?'':key);setTools(false);input.current?.focus();}}>
                  <Icon size={17}/>{label}{lookup===key && <Check size={16}/>}
                </button>
              ))}
            </div>}
          </form>
        )}
      </footer>
    </>
  );
}
