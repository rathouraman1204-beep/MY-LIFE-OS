import { activeShift, useAttendance } from '@/sync/attendance';
import { MoneyText } from '@/components/MoneyText';
import { AskJarvis } from '@/features/assistant/AskJarvis';
import { useLiveQuery } from 'dexie-react-hooks';
import { ArrowUpRight, Briefcase, CalendarPlus, ChevronRight, Clock3, Maximize2, Play, Plus, Timer, Wallet } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { db } from '@/db/database';
import { todaySchedule } from './todaySchedule';
import { addDaysIso, formatReadableDate } from '@/lib/dates';
import { useExpenseWeek } from '@/features/finance/WeeklySpending';
import { formatMoney } from '@/lib/money';
import { useTimerStore } from '@/stores/useTimerStore';
import type { PlannerTask, Transaction, UserPreferences } from '@/types/domain';

function humanTime(value: string) {
  const [hour, minutes] = value.split(':');
  const h = Number(hour);
  return `${h % 12 || 12}${minutes === '00' ? '' : ':' + minutes} ${h >= 12 ? 'PM' : 'AM'}`;
}

function timeRange(start?: string, end?: string) {
  if (!start) return '';
  return end ? `${humanTime(start)} – ${humanTime(end)}` : humanTime(start);
}

interface TodayProps {
  prefs: UserPreferences;
  today: string;
  clock: Date;
  tasks: PlannerTask[];
  transactions: Transaction[];
  greeting: string;
  studyMinutes: number;
}

export function TodaySummary({ prefs, today, clock, tasks, transactions, greeting, studyMinutes }: TodayProps) {
  const navigate = useNavigate();
  const timer = useTimerStore(state => state.timer);
  const start = useTimerStore(state => state.start);
  const yesterday = addDaysIso(today, -1);
  const work = useLiveQuery(() => db.workDays.bulkGet([yesterday, today]), [yesterday, today]);
  const time = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit', timeZone: prefs.timezone }).format(clock);
  const { task, shift, inProgress } = todaySchedule(tasks, today, time);
  const [previous, entry] = work ?? [];
  const overnight = previous?.status === 'worked' && previous.startTime && previous.endTime &&
    previous.endTime < previous.startTime && time < previous.endTime;
  const shiftToday = overnight ? previous : entry;
  const workLabels = { paid_leave: 'Paid leave', unpaid_leave: 'Unpaid leave', day_off: 'Day off', worked: 'Worked' };
  const logged = shiftToday?.status === 'worked'
    ? timeRange(shiftToday.startTime, shiftToday.endTime) || workLabels.worked
    : shiftToday && workLabels[shiftToday.status];
  const startTime=useAttendance(activeShift);
  const workText = startTime ? 'Checked in' : logged || timeRange(shift?.startTime, shift?.endTime) || 'Check in';
  const days = useExpenseWeek(transactions, today);
  const spending = days[6]!.amount;
  const peak = Math.max(1, ...days.map(day => day.amount));
  const studyPct = Math.min(100, Math.round(100 * studyMinutes / Math.max(1, prefs.dailyStudyTargetMinutes)));
  const [hour, minutes] = time.split(':');
  const period = Number(hour) >= 12 ? 'PM' : 'AM';
  const display = `${Number(hour) % 12 || 12}:${minutes}`;
  const active = timer.status !== 'idle';
  const focusTask = task?.blockType === 'study';
  const timerTitle = timer.mode === 'stopwatch' ? 'Stopwatch' : timer.phase === 'focus' ? 'Focus timer' : 'Break timer';
  const timeLabel = inProgress ? 'Now' : 'Next up';
  const startFocus = () => {
    if (!active && timer.phase === 'focus') void start();
    navigate('/growth/timer?view=ambient');
  };

  return (
    <section aria-label="Today" className="today-summary">
      <div className="day-sky">
        <h1>{greeting}, {prefs.profileName}</h1>
        <Link className="sky-clock" to="/growth/timer?view=ambient" aria-label={`${display} ${period} · Open full-screen focus`}>
          <time dateTime={time}>{display}</time><span>{period}<Maximize2 size={13} /></span>
        </Link>
        <p>{formatReadableDate(today, { weekday: 'long', month: 'long', year: undefined })}</p>
        <AskJarvis />
      </div>
      <div className="day-sheet ui-card">
        <div className="next-up">
          <div className="min-w-0">
            <p className="today-date">{active ? timer.status : task ? timeLabel : 'Today'}</p>
            <h2>{active ? timerTitle : task?.title ?? 'Your day is open'}</h2>
            {!active && task?.startTime && <p className="next-time"><Clock3 size={14} />{timeRange(task.startTime, task.endTime)}</p>}
          </div>
          {active || focusTask ? (
            <button type="button" onClick={startFocus} className="today-action">
              {active ? <Timer size={16} /> : <Play size={15} fill="currentColor" />}
              {active || timer.phase === 'break' ? 'Open timer' : 'Start focus'}
            </button>
          ) : (
            <Link className="today-action" to={task ? '/planning/daily?date=' + task.date : '/planning/daily?new=1'}>
              <CalendarPlus size={16} /> {task ? 'View in planner' : 'Plan today'}
            </Link>
          )}
        </div>
        <div className="today-details">
          <section className="spend-glance">
            <Link to="/finance/transactions">
              <span className="glance-label"><Wallet size={16} /> Spent today</span>
              <strong><MoneyText value={formatMoney(spending, prefs.currency)} /></strong>
              <div className="micro-bars" aria-label="Expenses over the last seven days">
                {days.map(day => (
                  <span key={day.date} title={formatReadableDate(day.date) + ' · ' + formatMoney(day.amount, prefs.currency)}
                    style={{ height: day.amount ? Math.max(4, 34 * day.amount / peak) : 2 }} />
                ))}
              </div>
            </Link>
            <Link className="today-expense" aria-label="Add expense" title="Add expense" to="/finance/quick-expense"><Plus size={19} /></Link>
          </section>
          <Link className="study-glance" to="/growth/timer">
            <span className="glance-label"><Timer size={16} /> Study time <ArrowUpRight size={15} /></span>
            <div className="study-target">
              <div><strong>{studyMinutes}<small>m</small></strong><p>of {prefs.dailyStudyTargetMinutes} min</p></div>
              <span className="study-orbit">
                <svg viewBox="0 0 60 60" aria-hidden>
                  <circle cx="30" cy="30" r="26" stroke="var(--border-subtle)" />
                  <circle cx="30" cy="30" r="26" stroke="currentColor" strokeLinecap="round"
                    pathLength="100" strokeDasharray="100" strokeDashoffset={100 - studyPct} />
                </svg>
                {studyPct}%
              </span>
            </div>
          </Link>
          <Link className="work-glance" to="/work">
            <Briefcase size={18} />{overnight ? 'Overnight shift' : 'Work today'}<strong>{workText}</strong><ChevronRight size={15} />
          </Link>
        </div>
      </div>
    </section>
  );
}
