import { useId, useEffect, useRef, useState } from 'react';
import {
  ArrowUp,
  ArrowUpRight,
  CalendarCheck,
  ChevronLeft,
  Cloud,
  Coins,
  Fuel,
  LockKeyhole,
  Mic,
  Timer,
  Trash2,
} from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { ExpenseForm } from '@/features/finance/QuickExpensePage';
import { readExpense, type ExpenseDraft } from '@/features/finance/expenseText';
import { usePreferences } from '@/db/hooks';
import { db } from '@/db/database';
import { formatDateInTz, todayIso } from '@/lib/dates';
import { formatMoney } from '@/lib/money';
import { estimateWorkPay } from '@/lib/workPay';
import { CloudChat } from './CloudChat';
import { useSyncStore } from '@/stores/useSyncStore';
import { generateId } from '@/lib/utils';
import { useTimerStore } from '@/stores/useTimerStore';
import { Button } from '@/components/ui';

type Reply = {
  question: string;
  answer: string;
  draft?: ExpenseDraft;
  task?: string;
  minutes?: number;
  project?: string;
  path?: string;
  label?: string;
};
type Speech = {
  start: () => void;
  abort: () => void;
  lang: string;
  onresult: (e: { results: { transcript: string }[][] }) => void;
  onerror: () => void;
  onend: () => void;
};
const prompts = [
  { label: 'Log ₹150 for fuel', icon: Fuel },
  { label: 'Today’s spending', icon: Coins },
  { label: 'Study time today', icon: Timer },
  { label: 'My work & salary', icon: CalendarCheck },
];

function Orb() {
  const uid = useId();
  return (
    <svg className="nexus-orb" viewBox="-110 -110 220 220" fill="none" aria-hidden>
      <defs>
        <linearGradient id={uid + 'thread'} x1="0" y1="0" x2="1" y2="1">
          <stop stopColor="var(--nx-a)" />
          <stop offset=".48" stopColor="var(--nx-b)" />
          <stop offset="1" stopColor="var(--nx-c)" />
        </linearGradient>
        <radialGradient id={uid + 'core'}>
          <stop stopColor="var(--nx-b)" stopOpacity=".22" />
          <stop offset=".8" stopColor="var(--nx-a)" stopOpacity=".07" />
          <stop offset="1" stopColor="var(--nx-b)" stopOpacity="0" />
        </radialGradient>
      </defs>
      <circle r="106" fill={'url(#' + uid + 'core)'} />
      <g stroke={'url(#' + uid + 'thread)'} strokeWidth=".8">
        {Array.from({ length: 72 }, (_, i) => (
          <ellipse
            key={i}
            cx={12 * Math.cos((i * Math.PI) / 18)}
            rx={44 + 14 * Math.sin((i * Math.PI) / 18)}
            ry={81 + 7 * Math.sin((i * Math.PI) / 9)}
            transform={'rotate(' + i * 5 + ')'}
            opacity={0.48 + 0.38 * Math.cos((i * Math.PI) / 12)}
          />
        ))}
      </g>
    </svg>
  );
}

export function Nexus({ close }: { close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const input = useRef<HTMLInputElement>(null);
  const log = useRef<HTMLDivElement>(null);
  const speech = useRef<Speech | null>(null);
  const navigate = useNavigate();
  const prefs = usePreferences();
  const owner = useSyncStore((s) => s.userId);
  const [remote, setRemote] = useState(false);
  const [busy, setBusy] = useState(false);
  const [listening, setListening] = useState(false);
  const [hint, setHint] = useState('');
  const [text, setText] = useState('');
  const [history, setHistory] = useState<Reply[]>([]);
  const start = useRef<number | null>(null);
  const Recognition =
    (
      window as unknown as {
        SpeechRecognition?: new () => Speech;
        webkitSpeechRecognition?: new () => Speech;
      }
    ).SpeechRecognition ??
    (window as unknown as { webkitSpeechRecognition?: new () => Speech }).webkitSpeechRecognition;
  useEffect(() => {
    const el = dialog.current!;
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    el.showModal();
    return () => {
      speech.current?.abort();
      el.close();
      document.body.style.overflow = previous;
    };
  }, []);
  useEffect(() => {
    log.current?.lastElementChild?.scrollIntoView({ block: 'start' });
  }, [history, busy]);
  function listen() {
    if (listening) {
      speech.current?.abort();
      return;
    }
    if (!Recognition) return;
    const mic = new Recognition();
    speech.current = mic;
    mic.lang = 'en-IN';
    mic.onresult = (e) => {
      setText(e.results[0]?.[0]?.transcript ?? '');
      input.current?.focus();
    };
    mic.onerror = () => setHint('Voice input unavailable. Check microphone permissions or type instead.');
    mic.onend = () => setListening(false);
    try {
      setHint('');
      mic.start();
      setListening(true);
    } catch {
      setHint('Could not start your microphone.');
    }
  }
  async function ask(raw: string) {
    const question = raw.trim();
    if (!question || busy) return;
    setBusy(true);
    setText('');
    setHint('');
    const line = question.toLowerCase().replace(/[?.!]$/, '');
    const day = todayIso(prefs.timezone);
    const money = (value: number) => formatMoney(value, prefs.currency);
    const respond = (answer: string, extra: Partial<Reply> = {}) =>
      setHistory((h) => [...h, { question, answer, ...extra }]);
    try {
      const draft = readExpense(
        question.replace(/^(?:please )?(?:log|add|note|spent|record)\s+/i, '').replace(/[.!]$/, ''),
        prefs.currency,
      );
      const duration = line.match(
        /^(?:start |set )?(?:a )?(\d+)\s*-?\s*min(?:ute)?s? (?:focus|pomodoro|timer)/,
      );
      if (duration) {
        const minutes = Number(duration[1]);
        if (minutes < 5 || minutes > 180) respond('Choose a focus length from 5 to 180 minutes.');
        else if (useTimerStore.getState().timer.status !== 'idle')
          respond('You already have an active session.', { path: '/growth/timer', label: 'View timer' });
        else respond('Start a ' + minutes + ' minute focus session?', { minutes });
      } else if (/^(?:new|create|add) project /.test(line)) {
        const project = question.replace(/^(?:new|create|add) project /i, '').trim();
        respond('Create “' + project + '” in Projects?', { project });
      } else if (/^(add task|task|remind me to)\s+/.test(line)) {
        const task = question.replace(/^(add task|task|remind me to)\s+/i, '').trim();
        respond('Add “' + task + '” to today’s plan?', { task });
      } else if (
        draft &&
        /\b(log|paid|add|note|spent|expense|fuel|petrol|coffee|chai|food|lunch|dinner|diesel)\b/i.test(line)
      ) {
        respond('Check the amount and account before saving.', {
          draft: { ...draft, note: draft.note.replace(/^for\s+/i, '') },
        });
      } else if (/\b(spent|spend|spending|expenses)\b/.test(line)) {
        const monthly = line.includes('month');
        const rows = (await db.transactions.toArray()).filter(
          (t) => t.type === 'expense' && t.date.startsWith(monthly ? day.slice(0, 7) : day),
        );
        const total = rows.reduce((sum, t) => sum + t.amountMinor, 0);
        respond(
          'You’ve spent ' +
            money(total) +
            (monthly ? ' this month' : ' today') +
            ' across ' +
            rows.length +
            ' payment' +
            (rows.length === 1 ? '' : 's') +
            '.',
          { path: '/finance/transactions', label: 'View transactions' },
        );
      } else if (/\b(work|attendance|salary|pay)\b/.test(line)) {
        const rows = await db.workDays.where('id').startsWith(day.slice(0, 7)).toArray();
        const payments = rows.map((day) => estimateWorkPay(day, day.payRule));
        const days = rows.reduce((n, r) => n + (r.status === 'worked' ? r.units : 0), 0);
        respond(
          days +
            ' worked days this month. ' +
            (payments.includes(null)
              ? 'Some shifts need a pay rate.'
              : 'Estimated earnings ' + money(payments.reduce<number>((n, p) => n + (p ?? 0), 0)) + '.'),
          { path: '/work', label: 'Review shifts' },
        );
      } else if (/\b(study|focus|pomodoro|timer)\b/.test(line)) {
        const mins = (await db.studySessions.toArray()).reduce(
          (n, r) =>
            n + (formatDateInTz(new Date(r.startedAt), prefs.timezone) === day ? r.durationMinutes : 0),
          0,
        );
        respond('You’ve logged ' + mins + ' of ' + prefs.dailyStudyTargetMinutes + ' study minutes today.', {
          path: '/growth/timer',
          label: 'Open focus timer',
        });
      } else if (/\b(tasks|plan|agenda)\b/.test(line)) {
        const tasks = (await db.tasks.where('date').equals(day).toArray()).filter((t) => t.status !== 'done');
        respond(
          tasks.length
            ? tasks.map((t) => '• ' + t.title).join('\n')
            : 'You have no unfinished tasks for today.',
          { path: '/planning/daily', label: 'Open planner' },
        );
      } else
        respond(
          'Try “₹150 petrol”, “task revise maths”, “my salary” or “show my plan”.' +
            (owner ? ' Open Cloud chat for general questions.' : ''),
        );
    } catch (e) {
      respond(e instanceof Error ? e.message : 'Could not complete this request.');
    } finally {
      setBusy(false);
    }
  }
  const finish = (answer: string) =>
    setHistory((h) => h.map((r, i) => (i === h.length - 1 ? { question: r.question, answer } : r)));
  async function confirmAction(item: Reply) {
    setBusy(true);
    try {
      if (item.minutes) {
        const store = useTimerStore.getState();
        if (store.timer.status !== 'idle') throw Error('Finish your active session first.');
        await store.setConfig({ mode: 'pomodoro', phase: 'focus', focusMinutes: item.minutes });
        await store.start();
        finish('Your ' + item.minutes + ' minute timer has started.');
      } else if (item.project) {
        const timestamp = new Date().toISOString();
        await db.projects.add({
          id: generateId(),
          title: item.project,
          createdAt: timestamp,
          updatedAt: timestamp,
          stage: 'idea',
          techStack: [],
          milestones: [],
        });
        finish('Project saved in Projects.');
      }
    } catch (err) {
      setHint(err instanceof Error ? err.message : 'Please try again.');
    } finally {
      setBusy(false);
    }
  }
  async function addTask(title: string) {
    setBusy(true);
    const now = new Date().toISOString();
    try {
      await db.tasks.add({
        id: generateId(),
        date: todayIso(prefs.timezone),
        title,
        priority: 'medium',
        category: 'Personal',
        status: 'todo',
        order: Date.now(),
        blockType: 'task',
        recurrence: 'none',
        createdAt: now,
        updatedAt: now,
      });
      finish('Added to today’s plan.');
    } catch {
      setHint('Could not save that task. Please retry.');
    } finally {
      setBusy(false);
    }
  }
  return (
    <dialog
      ref={dialog}
      className="nexus"
      aria-label="JARVIS assistant"
      onCancel={close}
      onClick={(e) => {
        if (!remote && (e.target as Element).closest('a')) close();
      }}
      onTouchStart={(e) => {
        start.current = (e.target as Element).closest('input,button,textarea,select')
          ? null
          : (e.touches[0]?.clientX ?? null);
      }}
      onTouchEnd={(e) => {
        if (start.current !== null && (e.changedTouches[0]?.clientX ?? 0) - start.current > 100) close();
      }}
    >
      <div className="nx-wrap">
        {remote && owner ? (
          <CloudChat owner={owner} key={owner} device={() => setRemote(false)} orb={<Orb />} />
        ) : (
          <>
            <header>
              <button aria-label="Close assistant" onClick={close}>
                <ChevronLeft />
              </button>
              <strong>JARVIS</strong>
              <button
                disabled={busy || !history.length}
                style={{ visibility: history.length ? 'visible' : 'hidden' }}
                aria-label="Clear chat"
                onClick={() => {
                  setHistory([]);
                  setHint('');
                }}
              >
                <Trash2 size={18} />
              </button>
            </header>
            <div className="nx-feed" ref={log} aria-live="polite">
              {!history.length && !busy && (
                <div className="nx-welcome">
                  <Orb />
                  <h1>Hi, {prefs.profileName.split(' ')[0]}.</h1>
                  <p>What’s on your mind?</p>
                  <div className="nx-prompts">
                    {prompts.map(({ label, icon: Icon }) => (
                      <button key={label} onClick={() => void ask(label)}>
                        <Icon size={19} />
                        {label}
                      </button>
                    ))}
                  </div>
                </div>
              )}
              {history.map((item, i) => (
                <article key={i}>
                  <div className="nx-ask">{item.question}</div>
                  <div className="nx-answer">
                    <Orb />
                    <p>{item.answer}</p>
                  </div>
                  {item.path && (
                    <button
                      className="nx-link"
                      onClick={() => {
                        close();
                        navigate(item.path!);
                      }}
                    >
                      {item.label}
                      <ArrowUpRight size={16} />
                    </button>
                  )}
                  {i === history.length - 1 && item.draft && (
                    <div className="expense-entry nx-expense">
                      <ExpenseForm
                        draft={item.draft}
                        onSaved={() => finish('Expense saved. You can review it in Transactions.')}
                      />
                    </div>
                  )}
                  {i === history.length - 1 && (item.project || item.minutes) && (
                    <Button disabled={busy} onClick={() => void confirmAction(item)}>
                      {item.project ? 'Create project' : 'Start focus'}
                    </Button>
                  )}
                  {i === history.length - 1 && item.task && (
                    <Button disabled={busy} onClick={() => void addTask(item.task!)}>
                      Add task
                    </Button>
                  )}
                </article>
              ))}
              {busy && <p role="status">Working…</p>}
            </div>
            <footer>
              <div className="nx-mode">
                <span>
                  <LockKeyhole size={13} />
                  Device
                </span>
                {owner && (
                  <button
                    className="ja-open"
                    disabled={busy}
                    onClick={() => {
                      speech.current?.abort();
                      setListening(false);
                      setRemote(true);
                    }}
                  >
                    <Cloud size={16} /> Open Cloud chat <ArrowUpRight size={14} />
                  </button>
                )}
              </div>
              {(hint || listening) && <p role="status">{listening ? 'Listening…' : hint}</p>}
              <form
                className="nx-compose"
                onSubmit={(e) => {
                  e.preventDefault();
                  void ask(text);
                }}
              >
                <input
                  ref={input}
                  aria-label="Device command"
                  placeholder="Log an expense or start a timer…"
                  maxLength={2000}
                  value={text}
                  onChange={(e) => setText(e.target.value)}
                />
                {Recognition && (
                  <button
                    type="button"
                    onClick={listen}
                    title="Dictate using your browser’s speech service"
                    aria-label="Dictate a message"
                    aria-pressed={listening}
                  >
                    <Mic size={19} />
                  </button>
                )}
                <button type="submit" aria-label="Send message" disabled={busy || !text.trim()}>
                  <ArrowUp size={20} />
                </button>
              </form>
            </footer>
          </>
        )}
      </div>
    </dialog>
  );
}
