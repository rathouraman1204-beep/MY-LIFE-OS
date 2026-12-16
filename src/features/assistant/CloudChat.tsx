import { useState, useEffect, useRef } from 'react';
import {
  ChevronLeft,
  History,
  Plus,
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

type View = 'chat' | 'history' | 'usage';
const name = (m?: string) => (m === models[1] ? '120B' : '20B');
const message = (error: unknown) => (error instanceof Error ? error.message : 'Please try again.');
export function CloudChat({
  owner,
  device,
  orb,
}: {
  owner: string;
  device: () => void;
  orb: React.ReactNode;
}) {
  const [model, setModel] = useState<Model>(models[0]);
  const [lookup, setLookup] = useState<Lookup>('');
  const [view, setView] = useState<View>('chat');
  const [stats, setStats] = useState<Usage>();
  const [chats, setChats] = useState<Chat[]>([]);
  const [chatId, setChatId] = useState<string | null>(null);
  const [turns, setTurns] = useState<Turn[]>([]);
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
  const warning = !!current && (current.requests >= 64 || current.tokens >= 128000);
  useEffect(() => {
    let active = true;
    void usage()
      .then((s) => {
        if (active) setStats(s);
      })
      .catch(() => {
        if (active) setError('Cannot check usage. Try Device if offline.');
      });
    return () => {
      active = false;
      controller.current?.abort();
    };
  }, []);
  useEffect(() => {
    const el = feed.current;
    if (el && follow.current && view === 'chat') el.scrollTop = el.scrollHeight;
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
    if (busy) return;
    setView(next);
    setConfirm(undefined);
    setError('');
    follow.current = true;
    if (next === 'history') void run(async () => setChats(await listChats(owner)));
    if (next === 'usage') void run(async () => setStats(await usage()));
  }
  function reset() {
    setChatId(null);
    setTurns([]);
    setText('');
    setLookup('');
    open('chat');
  }
  async function send() {
    const question = text.trim();
    if (!question || busy || disabled) return;
    const abort = new AbortController();
    controller.current = abort;
    follow.current = true;
    setPending({ question, answer: '' });
    setText('');
    let answer = '',
      frame = 0;
    const timeout = window.setTimeout(() => abort.abort(), 60000);
    try {
      const result = await chat(question, model, chatId, lookup, abort.signal, (part) => {
        answer += part;
        if (!frame)
          frame = requestAnimationFrame(() => {
            frame = 0;
            setPending({ question, answer });
          });
      });
      setChatId(result.chatId);
      setTurns((old) => [...old, { question, ...result }]);
      setLookup('');
    } catch (err) {
      setText(question);
      throw Error(abort.signal.aborted ? 'Stopped. Check saved chats before resending.' : message(err));
    } finally {
      clearTimeout(timeout);
      cancelAnimationFrame(frame);
      controller.current = null;
      setPending(null);
      void usage()
        .then(setStats)
        .catch(() => undefined);
    }
  }
  return (
    <>
      <header className="ja-top">
        <button onClick={device} aria-label="Return to device commands">
          <ChevronLeft />
        </button>
        <strong>JARVIS</strong>
        <div className="ja-actions">
          <button
            disabled={busy}
            aria-label="AI usage"
            onClick={() => open(view === 'usage' ? 'chat' : 'usage')}
          >
            <Gauge size={18} />
          </button>
          <button
            disabled={busy}
            aria-label="Saved chats"
            onClick={() => open(view === 'history' ? 'chat' : 'history')}
          >
            <History size={18} />
          </button>
          <button disabled={busy} aria-label="New chat" onClick={reset}>
            <Plus size={20} />
          </button>
        </div>
      </header>
      <div
        className="nx-feed ja-feed"
        ref={feed}
        onScroll={(e) => {
          const el = e.currentTarget;
          follow.current = el.scrollHeight - el.scrollTop - el.clientHeight < 90;
        }}
      >
        {view === 'chat' && (
          <>
            {!turns.length && !pending && (
              <div className="nx-welcome">
                {orb}
                <h1>Ask JARVIS</h1>
                <p>English or Hinglish, your choice.</p>
                <div className="ja-prompts">
                  {['Plan my study breaks', 'Python loops Hinglish mein samjhao'].map((p) => (
                    <button key={p} onClick={() => setText(p)}>
                      {p}
                    </button>
                  ))}
                </div>
                <small>
                  Chat goes to Groq and is saved in your V2 account. Personal records stay separate. Use
                  Device for actions.
                </small>
              </div>
            )}
            {turns.map((turn, i) => (
              <article key={i}>
                <div className="nx-ask">{turn.question}</div>
                <div className="ja-author">JARVIS · {name(turn.model)}</div>
                <div className="ja-answer">{turn.answer}</div>
                {!!turn.sources?.length && (
                  <div className="ja-sources">
                    {turn.sources.map((s) => (
                      <a key={s.url} href={s.url} target="_blank" rel="noopener noreferrer">
                        {s.title} ↗
                      </a>
                    ))}
                    {turn.checkedAt && <small>Retrieved {new Date(turn.checkedAt).toLocaleString()}</small>}
                  </div>
                )}
              </article>
            ))}
            {pending && (
              <article>
                <div className="nx-ask">{pending.question}</div>
                <div className="ja-author">JARVIS · {name(model)}</div>
                <div className="ja-answer">
                  {pending.answer || <span role="status">{lookup ? 'Checking sources…' : 'Thinking…'}</span>}
                </div>
              </article>
            )}
          </>
        )}
        {view === 'history' && (
          <section className="ja-section">
            <h2>Saved chats</h2>
            <p>Latest 100 chats · Last 50 exchanges per chat</p>
            {!busy && !chats.length && !error && <p>Your cloud chats will appear here.</p>}
            {chats.map((row) => (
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
                          setTurns(past);
                          setText('');
                          setLookup('');
                          setView('chat');
                          follow.current = true;
                        })
                      }
                    >
                      {row.title}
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
            <p>Last 24 hours · Life OS trial caps</p>
            {stats?.models.map((m) => (
              <div className="ja-meter" key={m.model}>
                <strong>GPT-OSS {name(m.model)}</strong>
                <p>{m.requests} / 80 requests</p>
                <progress max={80} value={m.requests} />
                <p>{m.tokens.toLocaleString()} / 160,000 tokens</p>
                <progress max={160000} value={m.tokens} />
              </div>
            ))}
            <small>
              Counts include attempts and token reservations. Groq may limit your organization sooner. No paid
              fallback.
            </small>
            <p>
              {stats?.webEnabled
                ? 'Web search is available for public questions.'
                : 'Groq Browser Search is off until free API access is confirmed.'}
            </p>
            <p>Chats use up to four prior exchanges. Lookups send only your current question.</p>
          </section>
        )}
        {busy && view !== 'chat' && <p role="status">Updating…</p>}
      </div>
      <footer>
        {error && <p role="alert">{error}</p>}
        {disabled && <p role="status">{stats.paused ? 'Cloud AI is paused.' : 'Groq is not configured.'}</p>}
        {view !== 'chat' ? (
          <button className="ja-return" disabled={busy} onClick={() => open('chat')}>
            Back to chat
          </button>
        ) : (
          <>
            {lookup && (
              <p>
                {lookup === 'wiki'
                  ? 'Public topic only · Sent to Wikipedia and Groq'
                  : 'Public question only · Sent to Groq Browser Search'}
              </p>
            )}
            <div className="ja-bar">
              <select
                disabled={busy}
                aria-label="Reasoning model"
                value={model}
                onChange={(e) => setModel(e.target.value as Model)}
              >
                <option value={models[0]}>Everyday · 20B</option>
                <option value={models[1]}>Advanced · 120B</option>
              </select>
              <button
                type="button"
                disabled={busy}
                aria-pressed={lookup === 'wiki'}
                onClick={() => setLookup(lookup === 'wiki' ? '' : 'wiki')}
              >
                <BookOpen size={15} />
                Wiki
              </button>
              {stats?.webEnabled && (
                <button
                  disabled={busy}
                  aria-pressed={lookup === 'web'}
                  onClick={() => setLookup(lookup === 'web' ? '' : 'web')}
                >
                  <Globe2 size={15} />
                  Web
                </button>
              )}
              {current && (
                <button
                  className={warning ? 'ja-warn' : ''}
                  aria-label="View request allowance"
                  disabled={busy}
                  onClick={() => open('usage')}
                >
                  {current.requests}/80
                </button>
              )}
            </div>
            <form
              className="nx-compose"
              onSubmit={(e) => {
                e.preventDefault();
                void run(send);
              }}
            >
              <input
                aria-label="Message JARVIS"
                readOnly={!!pending}
                placeholder={lookup === 'wiki' ? 'Public topic, e.g. Solar energy' : 'Ask anything…'}
                maxLength={lookup === 'wiki' ? 180 : 2000}
                value={text}
                onChange={(e) => setText(e.target.value)}
              />
              {pending ? (
                <button
                  key="stop"
                  type="button"
                  aria-label="Stop response"
                  onClick={() => controller.current?.abort()}
                >
                  <Square size={17} />
                </button>
              ) : (
                <button
                  key="send"
                  aria-label="Send to Groq"
                  type="submit"
                  disabled={!text.trim() || busy || disabled}
                >
                  <ArrowUp size={20} />
                </button>
              )}
            </form>
          </>
        )}
      </footer>
    </>
  );
}
