import type {
  Budget,
  Habit,
  HabitLog,
  LifeGoal,
  Loan,
  PlannerTask,
  SavingsGoal,
  StudySession,
  Subject,
  Transaction,
} from '@/types/domain';
import { addDaysIso, addMonthsIso, diffDaysIso } from './dates';
import { analyzeSavingsGoal, computeBudgetStatuses, computeMonthlyCashFlow } from './financeMath';
import { computeHabitStats } from './habitMath';
import { formatMoney } from './money';
import { getStudyMinutesForRange } from './studyMath';

export interface InsightItem {
  id: string;
  domain: 'finance' | 'learning' | 'habits' | 'goals' | 'planning';
  severity: 'info' | 'positive' | 'warning';
  title: string;
  detail: string;
  /** Traceable metric basis proving this insight came from real stored records */
  basis: string;
  route: string;
}

export interface InsightsContext {
  today: string;
  currentMonth: string;
  currency: string;
  timeZone: string;
  dailyStudyTargetMinutes: number;
  transactions: Transaction[];
  budgets: Budget[];
  loans: Loan[];
  savingsGoals: SavingsGoal[];
  studySessions: StudySession[];
  subjects: Subject[];
  habits: Habit[];
  habitLogs: HabitLog[];
  goals: LifeGoal[];
  tasks: PlannerTask[];
}

export interface InsightsProvider {
  id: string;
  generate(ctx: InsightsContext): InsightItem[];
}

/**
 * Deterministic rule-based insights engine.
 * Every insight includes a traceable data basis and never fabricates metrics.
 */
export const ruleBasedInsightsProvider: InsightsProvider = {
  id: 'deterministic-local-v1',
  generate(ctx: InsightsContext): InsightItem[] {
    const insights: InsightItem[] = [];
    const { today, currentMonth, currency } = ctx;

    // 1. Month-over-month spending & savings rate insight
    const currentFlow = computeMonthlyCashFlow(ctx.transactions, currentMonth);
    const prevMonth = addMonthsIso(currentMonth, -1);
    const prevFlow = computeMonthlyCashFlow(ctx.transactions, prevMonth);

    if (currentFlow.incomeMinor > 0 && currentFlow.savingsRate !== null) {
      insights.push({
        id: 'savings-rate-current',
        domain: 'finance',
        severity: currentFlow.savingsRate >= 20 ? 'positive' : 'info',
        title: `Savings rate is ${currentFlow.savingsRate}% this month`,
        detail:
          currentFlow.surplusMinor >= 0
            ? `Net surplus of ${formatMoney(currentFlow.surplusMinor, currency)} across recorded ${currentMonth} transactions.`
            : `Expenses exceed received income by ${formatMoney(Math.abs(currentFlow.surplusMinor), currency)} so far.`,
        basis: `Income ${formatMoney(currentFlow.incomeMinor, currency)} vs Expense ${formatMoney(currentFlow.expenseMinor, currency)}`,
        route: '/finance/analytics',
      });
    }

    if (prevFlow.expenseMinor > 0 && currentFlow.expenseMinor > 0) {
      const pctDiff = Math.round(
        ((currentFlow.expenseMinor - prevFlow.expenseMinor) / prevFlow.expenseMinor) * 100,
      );
      if (Math.abs(pctDiff) >= 10) {
        insights.push({
          id: 'spending-trend-mom',
          domain: 'finance',
          severity: pctDiff > 15 ? 'warning' : 'info',
          title:
            pctDiff > 0
              ? `Spending is ${pctDiff}% higher than ${prevMonth}`
              : `Spending is ${Math.abs(pctDiff)}% lower than ${prevMonth}`,
          detail: `${formatMoney(currentFlow.expenseMinor, currency)} spent in ${currentMonth} compared to ${formatMoney(prevFlow.expenseMinor, currency)} in ${prevMonth}.`,
          basis: `Comparing ${currentMonth} vs ${prevMonth} non-transfer expenses`,
          route: '/finance/transactions',
        });
      }
    }

    // 2. Budget deviations
    const budgetStatuses = computeBudgetStatuses(ctx.budgets, ctx.transactions, currentMonth, today);
    const overspent = budgetStatuses.filter((b) => b.isOverspent);
    if (overspent.length > 0) {
      const top = overspent[0]!;
      const label = top.budget.category === '__TOTAL__' ? 'Overall Monthly Budget' : top.budget.category;
      insights.push({
        id: `budget-alert-${top.budget.id}`,
        domain: 'finance',
        severity: 'warning',
        title: `${label} exceeded by ${formatMoney(Math.abs(top.remainingMinor), currency)}`,
        detail: `${overspent.length} budget${overspent.length > 1 ? 's are' : ' is'} currently over target for ${currentMonth}.`,
        basis: `Spent ${formatMoney(top.spentMinor, currency)} / Limit ${formatMoney(top.budget.limitMinor, currency)}`,
        route: '/finance/budgets',
      });
    }

    // 3. Upcoming EMI commitments within 7 days
    const currentDay = Number(today.slice(8, 10));
    const upcomingLoans = ctx.loans.filter((loan) => {
      const remaining =
        loan.totalInstallments !== undefined ? loan.totalInstallments - loan.paidInstallments : 1;
      if (remaining <= 0) return false;
      const diff = loan.paymentDay - currentDay;
      return diff >= 0 && diff <= 7;
    });
    if (upcomingLoans.length > 0) {
      const totalDue = upcomingLoans.reduce((s, l) => s + l.emiMinor, 0);
      insights.push({
        id: 'upcoming-emis',
        domain: 'finance',
        severity: 'info',
        title: `${upcomingLoans.length} EMI payment${upcomingLoans.length > 1 ? 's' : ''} due within 7 days`,
        detail: `${upcomingLoans.map((l) => l.name).join(', ')} totaling ${formatMoney(totalDue, currency)}.`,
        basis: `Payment days between day ${currentDay} and ${currentDay + 7}`,
        route: '/finance/emi-debt',
      });
    }

    // 4. Savings goal off-track check
    const offTrackGoals = ctx.savingsGoals
      .map((g) => analyzeSavingsGoal(g, today))
      .filter((p) => p.remainingMinor > 0 && !p.onTrack);
    if (offTrackGoals.length > 0) {
      const g = offTrackGoals[0]!;
      insights.push({
        id: `savings-pace-${g.goal.id}`,
        domain: 'finance',
        severity: 'warning',
        title: `"${g.goal.name}" needs ${formatMoney(g.requiredMonthlyMinor, currency)}/mo`,
        detail: `Current monthly target is ${formatMoney(g.goal.monthlyTargetMinor, currency)}/mo to reach ${formatMoney(g.goal.targetAmountMinor, currency)} by ${g.goal.targetDate}.`,
        basis: `Remaining ${formatMoney(g.remainingMinor, currency)} over ${g.monthsUntilTarget} month(s)`,
        route: '/finance/savings',
      });
    }

    // 5. Study consistency & subject distribution (last 7 days)
    const weekStart = addDaysIso(today, -6);
    const weekMinutes = getStudyMinutesForRange(ctx.studySessions, weekStart, today, ctx.timeZone);
    const weekHours = Math.round((weekMinutes / 60) * 10) / 10;
    const weeklyTargetHours = Math.round(((ctx.dailyStudyTargetMinutes * 7) / 60) * 10) / 10;

    if (ctx.studySessions.length > 0) {
      insights.push({
        id: 'study-weekly-pace',
        domain: 'learning',
        severity: weekMinutes >= ctx.dailyStudyTargetMinutes * 5 ? 'positive' : 'info',
        title: `${weekHours}h studied over the past 7 days`,
        detail:
          weekHours >= weeklyTargetHours
            ? `You met your weekly study cadence target of ${weeklyTargetHours}h.`
            : `Target pace is ${weeklyTargetHours}h/week (${ctx.dailyStudyTargetMinutes}m/day). Steady short sessions build momentum.`,
        basis: `${ctx.studySessions.length} logged sessions total; ${weekMinutes}m in ${weekStart}..${today}`,
        route: '/growth/timer',
      });
    }

    // 6. Habit momentum
    const activeHabits = ctx.habits.filter((h) => !h.archived);
    if (activeHabits.length > 0) {
      const statsList = activeHabits.map((h) => ({
        habit: h,
        stats: computeHabitStats(h, ctx.habitLogs, today),
      }));
      const avgPct = Math.round(
        statsList.reduce((acc, s) => acc + s.stats.weeklyCompletionPercent, 0) / statsList.length,
      );
      const topStreak = [...statsList].sort((a, b) => b.stats.currentStreak - a.stats.currentStreak)[0];
      insights.push({
        id: 'habit-weekly-momentum',
        domain: 'habits',
        severity: avgPct >= 70 ? 'positive' : 'info',
        title: `${avgPct}% weekly habit consistency across ${activeHabits.length} active habits`,
        detail: topStreak && topStreak.stats.currentStreak > 0
          ? `Strongest streak: "${topStreak.habit.name}" at ${topStreak.stats.currentStreak} day(s). Rest days keep streaks sustainable.`
          : `Log today's habits to build sustainable streaks without burnout.`,
        basis: `Calculated from last 7 days of habitLogs`,
        route: '/growth/habits',
      });
    }

    // 7. Upcoming deadlines in tasks & goals (next 7 days)
    const urgentTasks = ctx.tasks.filter(
      (t) =>
        t.status !== 'done' &&
        t.dueDate &&
        diffDaysIso(today, t.dueDate) >= 0 &&
        diffDaysIso(today, t.dueDate) <= 7,
    );
    if (urgentTasks.length > 0) {
      insights.push({
        id: 'upcoming-task-deadlines',
        domain: 'planning',
        severity: 'warning',
        title: `${urgentTasks.length} task deadline${urgentTasks.length > 1 ? 's' : ''} due within 7 days`,
        detail: urgentTasks
          .slice(0, 3)
          .map((t) => `${t.title} (${t.dueDate})`)
          .join(' · '),
        basis: `Tasks with status != done and dueDate between ${today} and ${addDaysIso(today, 7)}`,
        route: '/planning/daily',
      });
    }

    return insights;
  },
};

export function generateInsights(
  ctx: InsightsContext,
  provider: InsightsProvider = ruleBasedInsightsProvider,
): InsightItem[] {
  return provider.generate(ctx);
}
