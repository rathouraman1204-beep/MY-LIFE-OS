import React, { useEffect, useMemo, useState } from 'react';
import { TodaySummary } from './TodaySummary';
import { WeeklySpending } from '@/features/finance/WeeklySpending';
import { Link, useNavigate } from 'react-router-dom';
import {
  ArrowDown,
  ArrowUp,
  ArrowUpRight,
  BookOpen,
  Briefcase,
  CalendarClock,
  CheckCircle2,
  Circle,
  CreditCard,
  Eye,
  EyeOff,
  NotebookPen,
  PiggyBank,
  Plus,
  ReceiptText,
  RotateCcw,
  Sliders,
  Sparkles,
  Target,
  Timer,
} from 'lucide-react';
import {
  Bar,
  BarChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  Modal,
  ProgressBar,
  Textarea,
} from '@/components/ui';
import { DEFAULT_DASHBOARD_WIDGETS, db } from '@/db/database';
import {
  useAccounts,
  useBudgets,
  useGoals,
  useHabitLogs,
  useHabits,
  useJournalEntries,
  useLoans,
  usePlannerTasks,
  usePreferences,
  useProjects,
  useSavingsGoals,
  useStudySessions,
  useSubjects,
  useTransactions,
} from '@/db/hooks';
import {
  addDaysIso,
  currentMonthIso,
  diffDaysIso,
  formatReadableDate,
  getTimeGreeting,
  getWeekBounds,
  todayIso,
} from '@/lib/dates';
import {
  analyzeSavingsGoal,
  computeAccountBalances,
  computeBudgetStatuses,
  computeMonthlyCashFlow,
} from '@/lib/financeMath';
import { computeHabitStats } from '@/lib/habitMath';
import { generateInsights } from '@/lib/insights';
import { formatMoney, sumMinor } from '@/lib/money';
import { buildDailyStudySeries, getStudyMinutesForRange } from '@/lib/studyMath';
import { cn, generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { DashboardWidgetId } from '@/types/domain';

const SHORTCUTS = [
  { label: 'Quick Expense', detail: 'Log a payment', to: '/finance/quick-expense', icon: ReceiptText, tone: 'expense' },
  { label: 'Work & Pay', detail: 'Log a shift or leave', to: '/work?log=today', icon: Briefcase, tone: 'work' },
  { label: 'Focus Timer', detail: 'Start a session', to: '/growth/timer', icon: Timer, tone: 'focus' },
  { label: 'Plan today', detail: 'Open your schedule', to: '/planning/daily', icon: CalendarClock, tone: 'plan' },
];

type OverviewGroup = 'Highlights' | 'Money' | 'Focus' | 'Planning' | 'All';

const OVERVIEW_GROUPS: Record<OverviewGroup, DashboardWidgetId[]> = {
  Highlights: [],
  Money: ['financial_overview', 'monthly_budget', 'upcoming_emis', 'savings_progress'],
  Focus: ['today_study', 'weekly_learning', 'habit_overview'],
  Planning: ['upcoming_deadlines', 'long_term_goals', 'quick_journal', 'weekly_reflection', 'insights'],
  All: [],
};

export default function MissionControlPage() {
  const prefs = usePreferences();
  const navigate = useNavigate();
  const pushToast = useAppStore((s) => s.pushToast);

  const accounts = useAccounts();
  const transactions = useTransactions();
  const budgets = useBudgets();
  const loans = useLoans();
  const savingsGoals = useSavingsGoals();
  const studySessions = useStudySessions();
  const subjects = useSubjects();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const goals = useGoals();
  const journalEntries = useJournalEntries();
  const tasks = usePlannerTasks();
  const projects = useProjects();

  const [customizeOpen, setCustomizeOpen] = useState(false);
  const [quickJournalText, setQuickJournalText] = useState('');
  const [savingJournal, setSavingJournal] = useState(false);
  const [selectedAgendaDay, setSelectedAgendaDay] = useState<string>();
  const [overviewGroup, setOverviewGroup] = useState<OverviewGroup>('Highlights');

  const [clock, setClock] = useState(() => new Date());
  useEffect(() => {
    const tick = () => setClock(new Date());
    const interval = window.setInterval(tick, 60_000);
    document.addEventListener('visibilitychange', tick);
    return () => {
      window.clearInterval(interval);
      document.removeEventListener('visibilitychange', tick);
    };
  }, []);
  const today = todayIso(prefs.timezone);
  const month = currentMonthIso(prefs.timezone);
  const greeting = getTimeGreeting(prefs.timezone);
  const { start: weekStart } = getWeekBounds(today);
  const weekDates = Array.from({ length: 7 }, (_, index) => addDaysIso(weekStart, index));
  const agendaDate = selectedAgendaDay && weekDates.includes(selectedAgendaDay) ? selectedAgendaDay : today;
  const taskDates = new Set(tasks.map((task) => task.date));

  const accountBalances = useMemo(
    () => computeAccountBalances(accounts.filter((a) => !a.isArchived), transactions),
    [accounts, transactions],
  );
  const netBalanceMinor = useMemo(
    () => sumMinor(accountBalances.map((b) => b.balanceMinor)),
    [accountBalances],
  );

  const cashFlow = useMemo(
    () => computeMonthlyCashFlow(transactions, month),
    [transactions, month],
  );

  const budgetStatuses = useMemo(
    () => computeBudgetStatuses(budgets, transactions, month, today),
    [budgets, transactions, month, today],
  );
  const totalBudget = budgetStatuses.find((b) => b.budget.category === '__TOTAL__');

  const todayStudyMins = useMemo(
    () => getStudyMinutesForRange(studySessions, today, today, prefs.timezone),
    [studySessions, today, prefs.timezone],
  );
  const studySeries = useMemo(
    () => buildDailyStudySeries(studySessions, today, 7, prefs.timezone),
    [studySessions, today, prefs.timezone],
  );
  const weeklyStudyMins = useMemo(
    () => studySeries.reduce((acc, p) => acc + p.minutes, 0),
    [studySeries],
  );

  const activeHabits = useMemo(() => habits.filter((h) => !h.archived), [habits]);
  const habitStatuses = useMemo(
    () =>
      activeHabits.map((habit) => ({
        habit,
        stats: computeHabitStats(habit, habitLogs, today),
      })),
    [activeHabits, habitLogs, today],
  );

  const agenda = useMemo(
    () => tasks.filter((t) => t.date === agendaDate),
    [tasks, agendaDate],
  );

  const upcomingDeadlines = useMemo(() => {
    const items: Array<{ id: string; title: string; date: string; source: string; route: string }> = [];
    for (const t of tasks) {
      if (t.status !== 'done' && t.dueDate && diffDaysIso(today, t.dueDate) >= 0) {
        items.push({ id: `t-${t.id}`, title: t.title, date: t.dueDate, source: 'Task', route: '/planning/daily' });
      }
    }
    for (const p of projects) {
      if (p.stage !== 'completed' && p.deadline && diffDaysIso(today, p.deadline) >= 0) {
        items.push({ id: `p-${p.id}`, title: p.title, date: p.deadline, source: 'Project', route: '/growth/projects' });
      }
    }
    for (const g of goals) {
      if (g.status === 'active' && g.targetDate && diffDaysIso(today, g.targetDate) >= 0) {
        items.push({ id: `g-${g.id}`, title: g.title, date: g.targetDate, source: 'Goal', route: '/growth/goals' });
      }
    }
    return items.sort((a, b) => (a.date < b.date ? -1 : 1)).slice(0, 5);
  }, [tasks, projects, goals, today]);

  const savingsProjections = useMemo(
    () => savingsGoals.map((g) => analyzeSavingsGoal(g, today)),
    [savingsGoals, today],
  );

  const upcomingEmis = useMemo(() => {
    const currentDay = Number(today.slice(8, 10));
    return loans
      .filter((l) => l.totalInstallments === undefined || l.paidInstallments < l.totalInstallments)
      .map((l) => ({
        loan: l,
        daysAway: l.paymentDay >= currentDay ? l.paymentDay - currentDay : 30 - currentDay + l.paymentDay,
      }))
      .sort((a, b) => a.daysAway - b.daysAway)
      .slice(0, 4);
  }, [loans, today]);

  const insights = useMemo(
    () =>
      generateInsights({
        today,
        currentMonth: month,
        currency: prefs.currency,
        timeZone: prefs.timezone,
        dailyStudyTargetMinutes: prefs.dailyStudyTargetMinutes,
        transactions,
        budgets,
        loans,
        savingsGoals,
        studySessions,
        subjects,
        habits,
        habitLogs,
        goals,
        tasks,
      }),
    [
      today,
      month,
      prefs.currency,
      prefs.timezone,
      prefs.dailyStudyTargetMinutes,
      transactions,
      budgets,
      loans,
      savingsGoals,
      studySessions,
      subjects,
      habits,
      habitLogs,
      goals,
      tasks,
    ],
  );

  const latestWeeklyReflection = useMemo(
    () => journalEntries.find((j) => j.reflectionType === 'weekly'),
    [journalEntries],
  );
  const todayJournal = useMemo(
    () => journalEntries.find((j) => j.date === today && j.reflectionType === 'daily'),
    [journalEntries, today],
  );

  const toggleHabitToday = async (habitId: string) => {
    const existing = habitLogs.find((l) => l.habitId === habitId && l.date === today);
    if (existing) {
      await db.habitLogs.delete(existing.id);
    } else {
      await db.habitLogs.put({
        id: generateId(),
        habitId,
        date: today,
        status: 'completed',
        createdAt: new Date().toISOString(),
      });
    }
  };

  const toggleTaskDone = async (taskId: string, currentStatus: string) => {
    await db.tasks.update(taskId, {
      status: currentStatus === 'done' ? 'todo' : 'done',
      updatedAt: new Date().toISOString(),
    });
  };

  const handleQuickJournalSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!quickJournalText.trim()) return;
    setSavingJournal(true);
    try {
      const now = new Date().toISOString();
      await db.journalEntries.put({
        id: generateId(),
        date: today,
        title: 'Quick Mission Control Note',
        content: quickJournalText.trim(),
        gratitude: [],
        achievements: [],
        prompts: {},
        tags: ['quick-note'],
        reflectionType: 'daily',
        createdAt: now,
        updatedAt: now,
      });
      setQuickJournalText('');
      pushToast({ title: 'Journal note saved locally', variant: 'success' });
    } finally {
      setSavingJournal(false);
    }
  };

  const widgets = useMemo(() => {
    const base = prefs.dashboardWidgets?.length ? prefs.dashboardWidgets : DEFAULT_DASHBOARD_WIDGETS;
    return [...base].sort((a, b) => a.order - b.order);
  }, [prefs.dashboardWidgets]);
  const visibleWidgets = widgets.filter((widget) => widget.visible);
  const overviewWidgets = overviewGroup === 'Highlights' ? visibleWidgets.slice(0, 4)
    : overviewGroup === 'All' ? visibleWidgets
      : visibleWidgets.filter(({ id }) => OVERVIEW_GROUPS[overviewGroup].includes(id));

  const updateWidgetOrder = async (id: DashboardWidgetId, direction: -1 | 1) => {
    const list = [...widgets];
    const idx = list.findIndex((w) => w.id === id);
    const swapIdx = idx + direction;
    if (idx < 0 || swapIdx < 0 || swapIdx >= list.length) return;
    const temp = list[idx]!;
    list[idx] = list[swapIdx]!;
    list[swapIdx] = temp;
    const reordered = list.map((w, i) => ({ ...w, order: i }));
    await db.preferences.update('default', {
      dashboardWidgets: reordered,
      updatedAt: new Date().toISOString(),
    });
  };

  const toggleWidgetVisibility = async (id: DashboardWidgetId) => {
    const updated = widgets.map((w) => (w.id === id ? { ...w, visible: !w.visible } : w));
    await db.preferences.update('default', {
      dashboardWidgets: updated,
      updatedAt: new Date().toISOString(),
    });
  };

  const resetWidgets = async () => {
    await db.preferences.update('default', {
      dashboardWidgets: DEFAULT_DASHBOARD_WIDGETS,
      updatedAt: new Date().toISOString(),
    });
  };

  const renderWidget = (id: DashboardWidgetId) => {
    switch (id) {
      case 'financial_overview':
        return (
          <Card key={id}>
            <CardHeader
              title="Financial Overview"
              subtitle={`Active accounts (${accountBalances.length})`}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/finance/overview')}>
                  Open
                </Button>
              }
            />
            <div className="grid grid-cols-2 gap-3">
              <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                <div className="text-[11px] text-[var(--text-muted)]">Liquid Balance</div>
                <div className="mt-1 text-base sm:text-lg font-semibold tabular-nums">
                  {formatMoney(netBalanceMinor, prefs.currency)}
                </div>
              </div>
              <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                <div className="text-[11px] text-[var(--text-muted)]">Monthly Net</div>
                <div
                  className={cn(
                    'mt-1 text-base sm:text-lg font-semibold tabular-nums',
                    cashFlow.surplusMinor >= 0 ? 'text-[var(--success)]' : 'text-[var(--danger)]',
                  )}
                >
                  {formatMoney(cashFlow.surplusMinor, prefs.currency, { showSign: true })}
                </div>
              </div>
              <div className="text-xs text-[var(--text-secondary)]">
                Income: <span className="font-mono-num text-[var(--success)]">{formatMoney(cashFlow.incomeMinor, prefs.currency)}</span>
              </div>
              <div className="text-xs text-[var(--text-secondary)]">
                Expenses: <span className="font-mono-num text-[var(--danger)]">{formatMoney(cashFlow.expenseMinor, prefs.currency)}</span>
              </div>
            </div>
          </Card>
        );

      case 'monthly_budget':
        return (
          <Card key={id}>
            <CardHeader
              title="Monthly Budget Pulse"
              subtitle={totalBudget ? `Overall cap for ${month}` : 'No overall budget set'}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/finance/budgets')}>
                  Manage
                </Button>
              }
            />
            {totalBudget ? (
              <div className="space-y-3">
                <div className="flex items-baseline justify-between">
                  <span className="text-lg font-semibold tabular-nums">
                    {formatMoney(totalBudget.remainingMinor, prefs.currency)} left
                  </span>
                  <span className="text-xs text-[var(--text-muted)] tabular-nums">
                    {totalBudget.utilizationPercent}% used
                  </span>
                </div>
                <ProgressBar
                  value={totalBudget.utilizationPercent}
                  color={totalBudget.isOverspent ? 'var(--danger)' : 'var(--accent)'}
                />
                <div className="flex justify-between text-xs text-[var(--text-secondary)]">
                  <span>Daily allowance: <strong className="tabular-nums">{formatMoney(totalBudget.dailyAllowanceMinor, prefs.currency)}/day</strong></span>
                  <span className="tabular-nums">Cap: {formatMoney(totalBudget.budget.limitMinor, prefs.currency)}</span>
                </div>
              </div>
            ) : (
              <div className="text-xs text-[var(--text-muted)] py-3">
                Set a monthly spending limit in Budgets to track daily spending allowance.
              </div>
            )}
          </Card>
        );

      case 'today_study': {
        const pct = Math.min(
          100,
          Math.round((todayStudyMins / Math.max(1, prefs.dailyStudyTargetMinutes)) * 100),
        );
        return (
          <Card key={id}>
            <CardHeader
              title="Today's Study Progress"
              subtitle={`Target: ${prefs.dailyStudyTargetMinutes}m`}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/growth/timer')}>
                  <Timer className="h-3.5 w-3.5" /> Timer
                </Button>
              }
            />
            <div className="space-y-3">
              <div className="flex items-baseline justify-between">
                <span className="text-lg font-semibold tabular-nums">{todayStudyMins} mins</span>
                <span className="text-xs text-[var(--text-muted)] tabular-nums">{pct}%</span>
              </div>
              <ProgressBar value={pct} color="var(--success)" />
              <div className="text-xs text-[var(--text-secondary)]">
                Past 7 days: <strong className="tabular-nums">{Math.round((weeklyStudyMins / 60) * 10) / 10}h</strong> across {subjects.length} subjects
              </div>
            </div>
          </Card>
        );
      }

      case 'habit_overview': {
        const doneToday = habitStatuses.filter((h) => h.stats.todayStatus === 'completed').length;
        return (
          <Card key={id}>
            <CardHeader
              title="Habit Completion"
              subtitle={`${doneToday}/${activeHabits.length} completed today`}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/growth/habits')}>
                  All Habits
                </Button>
              }
            />
            {habitStatuses.length === 0 ? (
              <div className="text-xs text-[var(--text-muted)] py-2">
                No active habits yet. Create gentle, repeatable routines in Habits.
              </div>
            ) : (
              <ul className="space-y-2">
                {habitStatuses.slice(0, 5).map(({ habit, stats }) => {
                  const done = stats.todayStatus === 'completed';
                  return (
                    <li key={habit.id} className="flex items-center justify-between gap-2">
                      <button
                        type="button"
                        onClick={() => toggleHabitToday(habit.id)}
                        className="flex items-center gap-2 text-left text-xs hover:text-[var(--accent)] cursor-pointer min-w-0"
                      >
                        {done ? (
                          <CheckCircle2 className="h-4 w-4 text-[var(--success)] shrink-0" />
                        ) : (
                          <Circle className="h-4 w-4 text-[var(--text-muted)] shrink-0" />
                        )}
                        <span className={cn('truncate', done && 'line-through text-[var(--text-muted)]')}>
                          {habit.name}
                        </span>
                      </button>
                      <Badge variant={stats.currentStreak > 0 ? 'accent' : 'neutral'}>
                        {stats.currentStreak}d
                      </Badge>
                    </li>
                  );
                })}
              </ul>
            )}
          </Card>
        );
      }

      case 'weekly_learning':
        return (
          <Card key={id} className="md:col-span-2">
            <CardHeader
              title="Weekly Learning Activity"
              subtitle="Study minutes logged over the last 7 days"
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/growth/learning')}>
                  <BookOpen className="h-3.5 w-3.5" /> Learning Centre
                </Button>
              }
            />
            <div className="h-44 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={studySeries}>
                  <XAxis
                    dataKey="date"
                    tickFormatter={(v: string) => v.slice(5)}
                    tick={{ fill: 'var(--text-muted)', fontSize: 11 }}
                    axisLine={false}
                    tickLine={false}
                  />
                  <YAxis
                    tick={{ fill: 'var(--text-muted)', fontSize: 11 }}
                    axisLine={false}
                    tickLine={false}
                    width={32}
                  />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: 'var(--bg-surface)',
                      border: '1px solid var(--border-strong)',
                      borderRadius: '8px',
                      fontSize: '12px',
                    }}
                    formatter={(value: number) => [`${value} mins`, 'Study Time']}
                  />
                  <Bar dataKey="minutes" fill="var(--accent)" radius={[6, 6, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </Card>
        );

      case 'upcoming_emis':
        return (
          <Card key={id}>
            <CardHeader
              title="Upcoming Bills & EMIs"
              subtitle="Active loan commitments"
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/finance/emi-debt')}>
                  <CreditCard className="h-3.5 w-3.5" /> Details
                </Button>
              }
            />
            {upcomingEmis.length === 0 ? (
              <div className="text-xs text-[var(--text-muted)] py-2">No active EMI obligations recorded.</div>
            ) : (
              <ul className="space-y-2.5">
                {upcomingEmis.map(({ loan, daysAway }) => (
                  <li key={loan.id} className="flex items-center justify-between gap-2 text-xs">
                    <div className="min-w-0">
                      <div className="font-medium text-[var(--text-primary)] truncate">{loan.name}</div>
                      <div className="text-[11px] text-[var(--text-muted)]">
                        Day {loan.paymentDay} · {daysAway === 0 ? 'Due today' : `in ${daysAway}d`}
                      </div>
                    </div>
                    <span className="font-mono-num font-medium shrink-0">
                      {formatMoney(loan.emiMinor, prefs.currency)}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </Card>
        );

      case 'savings_progress':
        return (
          <Card key={id}>
            <CardHeader
              title="Savings Progress"
              subtitle={`${savingsProjections.length} active goals`}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/finance/savings')}>
                  <PiggyBank className="h-3.5 w-3.5" /> Goals
                </Button>
              }
            />
            {savingsProjections.length === 0 ? (
              <div className="text-xs text-[var(--text-muted)] py-2">Create a savings goal to track progress.</div>
            ) : (
              <div className="space-y-3">
                {savingsProjections.slice(0, 3).map((proj) => (
                  <div key={proj.goal.id} className="space-y-1">
                    <div className="flex justify-between text-xs">
                      <span className="font-medium truncate">{proj.goal.name}</span>
                      <span className="font-mono-num text-[var(--text-secondary)]">
                        {proj.progressPercent}%
                      </span>
                    </div>
                    <ProgressBar value={proj.progressPercent} color="var(--success)" />
                  </div>
                ))}
              </div>
            )}
          </Card>
        );

      case 'upcoming_deadlines':
        return (
          <Card key={id}>
            <CardHeader
              title="Upcoming Deadlines"
              subtitle="Tasks, projects & goals"
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/planning/calendar')}>
                  <CalendarClock className="h-3.5 w-3.5" /> Calendar
                </Button>
              }
            />
            {upcomingDeadlines.length === 0 ? (
              <div className="text-xs text-[var(--text-muted)] py-2">No upcoming deadlines scheduled.</div>
            ) : (
              <ul className="space-y-2">
                {upcomingDeadlines.map((d) => (
                  <li key={d.id}>
                    <button
                      type="button"
                      onClick={() => navigate(d.route)}
                      className="flex w-full items-center justify-between gap-2 text-left text-xs hover:text-[var(--accent)] cursor-pointer"
                    >
                      <span className="truncate font-medium">{d.title}</span>
                      <Badge variant="neutral">{d.date}</Badge>
                    </button>
                  </li>
                ))}
              </ul>
            )}
          </Card>
        );

      case 'long_term_goals': {
        const activeGoals = goals.filter((g) => g.status === 'active').slice(0, 3);
        return (
          <Card key={id}>
            <CardHeader
              title="Active Life Goals"
              subtitle="Turn ambition into measurable progress"
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/growth/goals')}>
                  <Target className="h-3.5 w-3.5" /> Roadmap
                </Button>
              }
            />
            {activeGoals.length === 0 ? (
              <div className="text-xs text-[var(--text-muted)] py-2">No active goals yet.</div>
            ) : (
              <div className="space-y-3">
                {activeGoals.map((g) => (
                  <div key={g.id} className="space-y-1">
                    <div className="flex justify-between text-xs gap-2">
                      <span className="font-medium truncate">{g.title}</span>
                      <span className="font-mono-num text-[var(--text-muted)]">{g.progressPercent}%</span>
                    </div>
                    <ProgressBar value={g.progressPercent} />
                  </div>
                ))}
              </div>
            )}
          </Card>
        );
      }

      case 'quick_journal':
        return (
          <Card key={id}>
            <CardHeader
              title="Quick Journal"
              subtitle={todayJournal ? 'Logged today · Stored locally' : 'Private local capture'}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/growth/journal')}>
                  <NotebookPen className="h-3.5 w-3.5" /> Editor
                </Button>
              }
            />
            <form onSubmit={handleQuickJournalSave} className="space-y-2.5">
              <Textarea
                placeholder="Capture a thought, lesson, or win from today..."
                value={quickJournalText}
                onChange={(e) => setQuickJournalText(e.target.value)}
                className="min-h-[70px] text-xs"
              />
              <div className="flex justify-end">
                <Button type="submit" size="sm" disabled={savingJournal || !quickJournalText.trim()}>
                  Save Locally
                </Button>
              </div>
            </form>
          </Card>
        );

      case 'weekly_reflection':
        return (
          <Card key={id}>
            <CardHeader
              title="Weekly Reflection"
              subtitle={latestWeeklyReflection ? `Latest: ${latestWeeklyReflection.date}` : 'Weekly synthesis'}
              action={
                <Button size="sm" variant="ghost" onClick={() => navigate('/planning/weekly-review')}>
                  Weekly Review
                </Button>
              }
            />
            {latestWeeklyReflection ? (
              <div className="space-y-2 text-xs text-[var(--text-secondary)]">
                <div className="font-medium text-[var(--text-primary)]">
                  {latestWeeklyReflection.title || 'Weekly Reflection'}
                </div>
                <p className="line-clamp-3">{latestWeeklyReflection.content}</p>
              </div>
            ) : (
              <div className="text-xs text-[var(--text-muted)] py-2">
                Generate a Weekly Review to summarize your finances, study hours, habits, and reflections.
              </div>
            )}
          </Card>
        );

      case 'insights':
        return (
          <Card key={id} className="md:col-span-2">
            <CardHeader
              title="Personal Intelligence Insights"
              subtitle="Deterministic insights computed strictly from your local data"
              action={<Badge variant="accent"><Sparkles className="h-3 w-3" /> Local Engine</Badge>}
            />
            {insights.length === 0 ? (
              <div className="text-xs text-[var(--text-muted)]">
                Add transactions, study sessions, or habits to unlock traceable insights.
              </div>
            ) : (
              <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
                {insights.slice(0, 4).map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => navigate(item.route)}
                    className="rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3 text-left hover:border-[var(--border-strong)] transition-colors cursor-pointer"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <Badge
                        variant={
                          item.severity === 'warning'
                            ? 'warning'
                            : item.severity === 'positive'
                              ? 'success'
                              : 'accent'
                        }
                      >
                        {item.domain}
                      </Badge>
                      <span className="text-[10px] text-[var(--text-muted)] truncate">{item.basis}</span>
                    </div>
                    <div className="mt-1.5 text-xs font-semibold text-[var(--text-primary)]">
                      {item.title}
                    </div>
                    <p className="mt-0.5 text-[11px] text-[var(--text-secondary)] line-clamp-2">
                      {item.detail}
                    </p>
                  </button>
                ))}
              </div>
            )}
          </Card>
        );
    }
  };

  const classic = !prefs.visualStyle || prefs.visualStyle === 'classic';
  const weekPicker = (
    <div className="agenda-week grid grid-cols-7 gap-1 pt-3" aria-label="Choose a day">
      {weekDates.map((day) => (
        <button key={day} type="button" onClick={() => setSelectedAgendaDay(day)}
          aria-label={formatReadableDate(day, { weekday: 'long' })}
          aria-current={day === today ? 'date' : undefined} aria-pressed={day === agendaDate} aria-controls="home-agenda"
          className="home-week-day relative flex min-h-13 min-w-0 cursor-pointer flex-col items-center justify-center gap-0.5 rounded-xl px-0.5 py-1.5 hover:bg-[var(--accent-soft)]">
          <span className="text-[10px] font-extrabold">{formatReadableDate(day, { weekday: 'short', month: undefined, day: undefined, year: undefined })}</span>
          <span className="text-base leading-tight font-extrabold tabular-nums">{Number(day.slice(-2))}</span>
          <span aria-hidden className={cn('absolute bottom-1.5 size-[3px] rounded-full bg-current', !taskDates.has(day) && 'invisible')} />
        </button>
      ))}
    </div>
  );

  const completedTasks = agenda.filter((task) => task.status === 'done').length;
  const plannerUrl = `/planning/daily?date=${agendaDate}`;

  return (
    <div>
      <div className={classic ? 'grid gap-5 xl:grid-cols-[minmax(0,1.55fr)_minmax(0,1fr)]' : 'today-layout'}>
        {classic ? <>
          <section aria-label="Your week" className="home-hero flex min-h-[15.5rem] flex-col justify-between gap-5 rounded-[1.55rem] px-5 py-5 sm:min-h-[18rem] sm:px-8 sm:py-8">
            <div>
              <p className="mb-3 text-xs font-extrabold tracking-[0.09em] text-[var(--home-muted)] uppercase">
                {formatReadableDate(today, { weekday: 'long', month: 'long', day: 'numeric', year: undefined })}
              </p>
              <h1 className="home-title max-w-[13ch] break-words text-[clamp(2.5rem,7.2vw,4.5rem)]">
                {greeting},<br />{prefs.profileName}.
              </h1>
            </div>
            {weekPicker}
          </section>

          <nav aria-label="Daily shortcuts" className="grid grid-cols-2 gap-2.5 sm:grid-cols-4 xl:col-span-2 xl:row-start-2">
            {SHORTCUTS.map(({ label, detail, to, icon: Icon, tone }) => (
              <Link key={label} to={to} data-tone={tone}
                className="home-shortcut flex min-h-[4.6rem] min-w-0 items-center gap-2.5 rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-2.5 shadow-[var(--shadow-card)] transition-colors sm:min-h-[5.2rem] sm:p-3.5">
                <span className="shortcut-icon grid size-9 shrink-0 place-items-center rounded-xl sm:size-11"><Icon size={19} strokeWidth={1.85} /></span>
                <span className="min-w-0">
                  <span className="block text-[0.8rem] leading-tight font-extrabold tracking-tight sm:text-sm">{label}</span>
                  <span className="mt-0.5 block text-[11px] leading-tight text-[var(--text-muted)] sm:text-xs">{detail}</span>
                </span>
                <ArrowUpRight size={15} className="ml-auto hidden shrink-0 text-[var(--text-muted)] 2xl:block" />
              </Link>
            ))}
          </nav>
        </> : (
          <TodaySummary prefs={prefs} today={today} clock={clock} tasks={tasks} greeting={greeting}
            studyMinutes={todayStudyMins} transactions={transactions} />
        )}

        <div className={classic ? 'contents' : 'grid min-w-0 gap-5'}>
          <section id="home-agenda" aria-labelledby="agenda-title"
            className={cn('flex min-w-0 flex-col rounded-[1.55rem] border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-5 shadow-[var(--shadow-card)] sm:p-6', classic && 'xl:col-start-2 xl:row-start-1')}>
            <div className="flex items-start justify-between gap-3">
              <div>
                <h2 id="agenda-title" className="text-lg font-extrabold tracking-tight">
                  {agendaDate === today ? 'Today’s agenda' : `${formatReadableDate(agendaDate, { weekday: 'long', year: undefined })}`}
                </h2>
                {agenda.length > 0 && <p className="mt-0.5 text-xs text-[var(--text-muted)]">{completedTasks} of {agenda.length} done</p>}
              </div>
              <Link to={plannerUrl} className="inline-flex min-h-9 shrink-0 items-center gap-1 rounded-full px-2 text-xs font-extrabold text-[var(--accent)] hover:bg-[var(--accent-soft)]">
                Planner <ArrowUpRight size={14} />
              </Link>
            </div>
            {!classic && weekPicker}
            {agenda.length === 0 ? (
              <div className="mt-4 flex min-h-[8.5rem] flex-1 flex-col items-start justify-center rounded-2xl bg-[var(--bg-elevated)] px-4 py-4">
                <CalendarClock size={23} strokeWidth={1.6} className="mb-2 text-[var(--accent)]" />
                <p className="text-sm font-extrabold">Nothing scheduled.</p>
                <Link to={`${plannerUrl}&new=1`} className="mt-1 flex min-h-9 items-center gap-1 text-xs font-extrabold text-[var(--accent)] hover:underline">
                  <Plus size={14} /> Add a task
                </Link>
              </div>
            ) : (
              <ul className="mt-2 divide-y divide-[var(--border-subtle)]">
                {agenda.slice(0, 4).map((task) => {
                  const done = task.status === 'done';
                  return (
                    <li key={task.id} className="flex min-h-11 items-center justify-between gap-2">
                      <button type="button" aria-pressed={done} onClick={() => void toggleTaskDone(task.id, task.status)}
                        className="flex min-h-11 min-w-0 cursor-pointer items-center gap-2 rounded-lg text-left text-sm font-bold">
                        {done ? <CheckCircle2 className="h-4 w-4 shrink-0 text-[var(--success)]" />
                          : <Circle className="h-4 w-4 shrink-0 text-[var(--text-muted)]" />}
                        <span className={cn('truncate', done && 'line-through text-[var(--text-muted)]')}>{task.title}</span>
                      </button>
                      {task.startTime && (
                        <span className="shrink-0 text-xs tabular-nums text-[var(--text-muted)]">
                          {task.startTime}{task.endTime ? `–${task.endTime}` : ''}
                          {task.crossesMidnight && <span aria-label="Ends the next day"> +1</span>}
                        </span>
                      )}
                    </li>
                  );
                })}
                {agenda.length > 4 && <li className="pt-2"><Link to={plannerUrl} className="text-xs font-bold text-[var(--accent)] hover:underline">See all {agenda.length} tasks</Link></li>}
              </ul>
            )}
          </section>
          {!classic && <WeeklySpending today={today} transactions={transactions} currency={prefs.currency} />}
        </div>
      </div>

      <section aria-labelledby="home-overview" className="mt-7 border-t border-[var(--border-subtle)] pt-5 sm:mt-9 sm:pt-6">
        <div className="mb-3 flex items-center justify-between gap-3">
          <h2 id="home-overview" className="text-xl font-extrabold tracking-[-0.03em] sm:text-2xl">Overview</h2>
          <Button size="sm" variant="secondary" onClick={() => setCustomizeOpen(true)}><Sliders size={15} /> Customize</Button>
        </div>
        <div className="section-tabs mb-4 flex gap-1.5 overflow-x-auto pb-1" role="group" aria-label="Overview views">
          {(Object.keys(OVERVIEW_GROUPS) as Array<keyof typeof OVERVIEW_GROUPS>).map((group) => (
            <button key={group} type="button" aria-pressed={overviewGroup === group} onClick={() => setOverviewGroup(group)}
              className={cn('min-h-9 shrink-0 cursor-pointer rounded-full border px-3.5 text-xs font-extrabold',
                overviewGroup === group ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                  : 'border-[var(--border-subtle)] bg-[var(--bg-surface)] text-[var(--text-secondary)] hover:border-[var(--border-strong)]')}>
              {group}
            </button>
          ))}
        </div>
        {overviewWidgets.length ? (
          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            {overviewWidgets.map((widget) => renderWidget(widget.id))}
          </div>
        ) : (
          <p className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-5 text-sm text-[var(--text-secondary)]">
            No widgets in this view. Use Customize to show them.
          </p>
        )}
      </section>

      {/* Customize Widgets Modal */}
      <Modal
        open={customizeOpen}
        onClose={() => setCustomizeOpen(false)}
        title="Customize Mission Control"
        description="Show, hide, or reorder dashboard widgets to match your daily workflow."
      >
        <div className="space-y-2">
          {widgets.map((w, idx) => (
            <div
              key={w.id}
              className="flex items-center justify-between gap-3 rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-2"
            >
              <span className="text-xs font-medium text-[var(--text-primary)]">{w.label}</span>
              <div className="flex items-center gap-1">
                <button
                  type="button"
                  disabled={idx === 0}
                  onClick={() => updateWidgetOrder(w.id, -1)}
                  className="rounded p-1 text-[var(--text-secondary)] hover:bg-[var(--bg-hover)] disabled:opacity-30 cursor-pointer"
                  aria-label={`Move ${w.label} up`}
                >
                  <ArrowUp className="h-3.5 w-3.5" />
                </button>
                <button
                  type="button"
                  disabled={idx === widgets.length - 1}
                  onClick={() => updateWidgetOrder(w.id, 1)}
                  className="rounded p-1 text-[var(--text-secondary)] hover:bg-[var(--bg-hover)] disabled:opacity-30 cursor-pointer"
                  aria-label={`Move ${w.label} down`}
                >
                  <ArrowDown className="h-3.5 w-3.5" />
                </button>
                <button
                  type="button"
                  onClick={() => toggleWidgetVisibility(w.id)}
                  className="rounded p-1 text-[var(--text-secondary)] hover:bg-[var(--bg-hover)] cursor-pointer"
                  aria-label={w.visible ? `Hide ${w.label}` : `Show ${w.label}`}
                >
                  {w.visible ? <Eye className="h-3.5 w-3.5 text-[var(--accent)]" /> : <EyeOff className="h-3.5 w-3.5" />}
                </button>
              </div>
            </div>
          ))}
        </div>
        <div className="mt-4 flex justify-between">
          <Button size="sm" variant="ghost" onClick={resetWidgets}>
            <RotateCcw className="h-3.5 w-3.5" /> Reset Defaults
          </Button>
          <Button size="sm" onClick={() => setCustomizeOpen(false)}>
            Done
          </Button>
        </div>
      </Modal>
    </div>
  );
}
