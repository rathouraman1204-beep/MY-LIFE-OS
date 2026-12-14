import { useMemo } from 'react';
import { Printer } from 'lucide-react';
import { Badge, Button, Card, CardHeader, KpiCard, PageHeader } from '@/components/ui';
import {
  useGoals,
  useHabitLogs,
  useHabits,
  useJournalEntries,
  usePlannerTasks,
  usePreferences,
  useProjects,
  useSavingsContributions,
  useStudySessions,
  useSubjects,
  useTransactions,
} from '@/db/hooks';
import { formatDateInTz, formatReadableDate } from '@/lib/dates';
import { formatMoney, sumMinor } from '@/lib/money';

export function ReviewReportView({
  periodLabel,
  startIso,
  endIso,
  prevStartIso,
  prevEndIso,
  controls,
}: {
  periodLabel: string;
  startIso: string;
  endIso: string;
  prevStartIso: string;
  prevEndIso: string;
  controls?: React.ReactNode;
}) {
  const prefs = usePreferences();
  const transactions = useTransactions();
  const savingsContributions = useSavingsContributions();
  const studySessions = useStudySessions();
  const subjects = useSubjects();
  const projects = useProjects();
  const habits = useHabits();
  const habitLogs = useHabitLogs();
  const goals = useGoals();
  const tasks = usePlannerTasks();
  const journalEntries = useJournalEntries();

  const subjectMap = useMemo(() => new Map(subjects.map((s) => [s.id, s.name])), [subjects]);

  const summarize = (from: string, to: string) => {
    const txs = transactions.filter((t) => t.date >= from && t.date <= to);
    const incomeMinor = sumMinor(
      txs.filter((t) => t.type === 'income' && t.incomeStatus !== 'expected').map((t) => t.amountMinor),
    );
    const expenseMinor = sumMinor(txs.filter((t) => t.type === 'expense').map((t) => t.amountMinor));
    const netSavingsMinor = incomeMinor - expenseMinor;
    const goalContribMinor = sumMinor(
      savingsContributions.filter((c) => c.date >= from && c.date <= to).map((c) => c.amountMinor),
    );

    const sessions = studySessions.filter((s) => {
      const d = formatDateInTz(new Date(s.startedAt), prefs.timezone);
      return d >= from && d <= to;
    });
    const studyMinutes = sessions.reduce((a, b) => a + b.durationMinutes, 0);
    const subjectsStudied = Array.from(
      new Set(sessions.map((s) => subjectMap.get(s.subjectId) ?? 'Subject')),
    );

    const completedHabitsCount = habitLogs.filter(
      (l) => l.date >= from && l.date <= to && l.status === 'completed',
    ).length;

    return {
      incomeMinor,
      expenseMinor,
      netSavingsMinor,
      goalContribMinor,
      studyMinutes,
      subjectsStudied,
      completedHabitsCount,
    };
  };

  const current = useMemo(() => summarize(startIso, endIso), [
    startIso,
    endIso,
    transactions,
    savingsContributions,
    studySessions,
    habitLogs,
    prefs.timezone,
    subjectMap,
  ]);
  const previous = useMemo(() => summarize(prevStartIso, prevEndIso), [
    prevStartIso,
    prevEndIso,
    transactions,
    savingsContributions,
    studySessions,
    habitLogs,
    prefs.timezone,
    subjectMap,
  ]);

  const hasPreviousData =
    previous.incomeMinor > 0 ||
    previous.expenseMinor > 0 ||
    previous.studyMinutes > 0 ||
    previous.completedHabitsCount > 0;

  const periodReflections = useMemo(
    () => journalEntries.filter((j) => j.date >= startIso && j.date <= endIso),
    [journalEntries, startIso, endIso],
  );
  const unfinishedTasks = useMemo(
    () => tasks.filter((t) => t.date >= startIso && t.date <= endIso && t.status !== 'done'),
    [tasks, startIso, endIso],
  );
  const upcomingTasks = useMemo(
    () => tasks.filter((t) => t.date > endIso && t.status !== 'done').slice(0, 6),
    [tasks, endIso],
  );
  const activeProjects = projects.filter((p) => p.stage !== 'idea');
  const achievedGoals = goals.filter((g) => g.status === 'completed');

  return (
    <div>
      <PageHeader
        title={periodLabel}
        subtitle={`${formatReadableDate(startIso, { year: undefined })} – ${formatReadableDate(endIso)} · ${prefs.profileName}`}
        actions={
          <div className="no-print flex flex-wrap items-center gap-2">
            {controls}
            <Button size="sm" variant="secondary" onClick={() => window.print()}>
              <Printer className="h-3.5 w-3.5" /> Export or print
            </Button>
          </div>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4 mb-6">
        <KpiCard
          label="Total Income"
          value={formatMoney(current.incomeMinor, prefs.currency)}
          subtext={
            hasPreviousData
              ? `Prev: ${formatMoney(previous.incomeMinor, prefs.currency)}`
              : 'No prior period data'
          }
          tone="success"
        />
        <KpiCard
          label="Total Expenses"
          value={formatMoney(current.expenseMinor, prefs.currency)}
          subtext={
            hasPreviousData
              ? `Prev: ${formatMoney(previous.expenseMinor, prefs.currency)}`
              : 'No prior period data'
          }
          tone="danger"
        />
        <KpiCard
          label="Study Hours"
          value={`${Math.round((current.studyMinutes / 60) * 10) / 10}h`}
          subtext={
            hasPreviousData
              ? `Prev: ${Math.round((previous.studyMinutes / 60) * 10) / 10}h`
              : `${current.subjectsStudied.length} subject(s)`
          }
          tone="accent"
        />
        <KpiCard
          label="Habits Completed"
          value={String(current.completedHabitsCount)}
          subtext={`Across ${habits.filter((h) => !h.archived).length} active habits`}
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <Card>
          <CardHeader title="Financial & Savings Summary" subtitle="Period cash flow & goal contributions" />
          <div className="space-y-2.5 text-xs">
            <div className="flex justify-between py-1.5 border-b border-[var(--border-subtle)]">
              <span className="text-[var(--text-secondary)]">Net Cash Surplus / Deficit</span>
              <span className="font-mono-num font-semibold">
                {formatMoney(current.netSavingsMinor, prefs.currency, { showSign: true })}
              </span>
            </div>
            <div className="flex justify-between py-1.5 border-b border-[var(--border-subtle)]">
              <span className="text-[var(--text-secondary)]">Savings Goal Contributions</span>
              <span className="font-mono-num font-semibold text-[var(--success)]">
                {formatMoney(current.goalContribMinor, prefs.currency)}
              </span>
            </div>
            <div className="flex justify-between py-1.5">
              <span className="text-[var(--text-secondary)]">Subjects Studied</span>
              <span className="text-right font-medium">
                {current.subjectsStudied.length > 0
                  ? current.subjectsStudied.join(', ')
                  : 'None logged'}
              </span>
            </div>
          </div>
        </Card>

        <Card>
          <CardHeader title="Projects & Life Goals" subtitle="Progress snapshot" />
          <div className="space-y-3 text-xs">
            <div>
              <div className="font-semibold mb-1.5 text-[var(--text-primary)]">
                Active & Completed Projects ({activeProjects.length})
              </div>
              {activeProjects.length === 0 ? (
                <p className="text-[var(--text-muted)]">No active projects.</p>
              ) : (
                <ul className="space-y-1">
                  {activeProjects.slice(0, 4).map((p) => (
                    <li key={p.id} className="flex justify-between">
                      <span className="truncate">{p.title}</span>
                      <Badge variant="accent">{p.stage.replace('_', ' ')}</Badge>
                    </li>
                  ))}
                </ul>
              )}
            </div>
            <div className="border-t border-[var(--border-subtle)] pt-2">
              <div className="font-semibold mb-1 text-[var(--text-primary)]">
                Goals Achieved ({achievedGoals.length})
              </div>
              {achievedGoals.length === 0 ? (
                <p className="text-[var(--text-muted)]">Active goals remain in progress.</p>
              ) : (
                achievedGoals.map((g) => <div key={g.id}>• {g.title}</div>)
              )}
            </div>
          </div>
        </Card>

        <Card>
          <CardHeader title="Unfinished & Upcoming Priorities" subtitle="Carry-forward focus" />
          <div className="space-y-3 text-xs">
            <div>
              <div className="font-semibold text-[var(--warning)] mb-1">
                Unfinished in Period ({unfinishedTasks.length})
              </div>
              {unfinishedTasks.length === 0 ? (
                <p className="text-[var(--text-muted)]">All scheduled items in this window were completed.</p>
              ) : (
                <ul className="space-y-1">
                  {unfinishedTasks.slice(0, 5).map((t) => (
                    <li key={t.id}>
                      • {t.title} ({t.date})
                    </li>
                  ))}
                </ul>
              )}
            </div>
            <div className="border-t border-[var(--border-subtle)] pt-2">
              <div className="font-semibold text-[var(--text-primary)] mb-1">
                Upcoming Scheduled Priorities ({upcomingTasks.length})
              </div>
              {upcomingTasks.length === 0 ? (
                <p className="text-[var(--text-muted)]">No upcoming scheduled tasks yet.</p>
              ) : (
                <ul className="space-y-1">
                  {upcomingTasks.map((t) => (
                    <li key={t.id}>
                      • {t.title} ({t.date})
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>
        </Card>

        <Card>
          <CardHeader title="Personal Reflections" subtitle={`${periodReflections.length} journal entries in period`} />
          {periodReflections.length === 0 ? (
            <p className="text-xs text-[var(--text-muted)]">No journal entries logged during this window.</p>
          ) : (
            <div className="space-y-3 text-xs">
              {periodReflections.slice(0, 4).map((j) => (
                <div key={j.id} className="rounded-lg bg-[var(--bg-elevated)] p-3">
                  <div className="flex justify-between text-[11px] text-[var(--text-muted)]">
                    <span>{j.date}</span>
                    {j.mood && <span>Mood: {j.mood}</span>}
                  </div>
                  <div className="mt-1 font-semibold text-[var(--text-primary)]">
                    {j.title || 'Reflection'}
                  </div>
                  <p className="mt-1 text-[var(--text-secondary)] line-clamp-3">{j.content}</p>
                </div>
              ))}
            </div>
          )}
        </Card>
      </div>
    </div>
  );
}
