import { useLiveQuery } from 'dexie-react-hooks';
import { BookOpen, Briefcase, CalendarPlus, ChevronRight, Clock3, Play, Plus, Timer, Wallet } from 'lucide-react';
import { Link, useNavigate } from 'react-router-dom';
import { db } from '@/db/database';
import { todaySchedule } from './todaySchedule';
import { addDaysIso, formatReadableDate } from '@/lib/dates';
import { formatMoney, sumMinor } from '@/lib/money';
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
  const workText = logged || timeRange(shift?.startTime, shift?.endTime) || 'Log today';
  const spending = sumMinor(transactions.filter(t => t.type === 'expense' && t.date === today).map(t => t.amountMinor));
  const active = timer.status !== 'idle';
  const focusTask = task?.blockType === 'study';
  const timerTitle = timer.mode === 'stopwatch' ? 'Stopwatch' : timer.phase === 'focus' ? 'Focus timer' : 'Break timer';
  const timeLabel = inProgress ? 'Now' : 'Next up';
  const startFocus = () => {
    if (!active && timer.phase === 'focus') void start();
    navigate('/growth/timer');
  };

  return (
    <section aria-label="Today" className="today-summary">
      <div className="today-art">
        <p className="today-date">{formatReadableDate(today, { weekday: 'long', year: undefined })}</p>
        <h1>{greeting},<br /><strong>{prefs.profileName}</strong></h1>
      </div>
      <div className="next-up ui-card">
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
      <div className="today-details ui-card">
        <Link to={shiftToday || shift ? '/work' : '/work?log=today'}><span><Briefcase /></span>{overnight ? 'Overnight shift' : 'Work today'}<strong>{workText}</strong><ChevronRight size={15} /></Link>
        <Link to="/finance/transactions"><span><Wallet /></span>Spent today<strong>{formatMoney(spending, prefs.currency)}</strong><ChevronRight size={15} /></Link>
        <Link to="/growth/timer"><span><BookOpen /></span>Study time<strong>{studyMinutes} / {prefs.dailyStudyTargetMinutes} min</strong><ChevronRight size={15} /></Link>
      </div>
      <Link className="today-expense" to="/finance/quick-expense"><Plus /> Add expense</Link>
    </section>
  );
}
