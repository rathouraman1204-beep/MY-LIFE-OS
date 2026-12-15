import type { DailyBriefingDto } from '@contracts/types';
import type { AuthContext } from '@backend/shared/authGuard';
import { formatDateInTz, getHourInTz } from '@backend/shared/dates';
import { BackendStore } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { CodingService } from '@backend/modules/coding/codingService';
import { FinanceService } from '@backend/modules/finance/financeService';
import { ProjectsService } from '@backend/modules/projects/projectsService';
import { SalaryService } from '@backend/modules/salary/salaryService';
import { StudyService } from '@backend/modules/study/studyService';

export class BriefingService {
  private readonly auth: AuthService;
  private readonly finance: FinanceService;
  private readonly salary: SalaryService;
  private readonly study: StudyService;
  private readonly coding: CodingService;
  private readonly projects: ProjectsService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
    this.finance = new FinanceService(store);
    this.salary = new SalaryService(store);
    this.study = new StudyService(store);
    this.coding = new CodingService(store);
    this.projects = new ProjectsService(store);
  }

  public generateDailyBriefing(ctx: AuthContext, now = new Date()): DailyBriefingDto {
    const authed = this.auth.authorize(ctx);
    const profile = this.store.profiles.get(authed.userId);
    const tz = profile?.timezone ?? 'Asia/Kolkata';
    const name = profile?.displayName ?? 'Aman';

    const today = formatDateInTz(now, tz);
    const month = today.slice(0, 7);
    const hour = getHourInTz(now, tz);
    const greeting =
      hour < 12 ? `Good morning, ${name}.` : hour < 17 ? `Good afternoon, ${name}.` : `Good evening, ${name}.`;

    const todayExpenses = this.finance.listTransactions(authed, { date: today, type: 'expense' });
    const todayExpenseMinor = todayExpenses.reduce((s, t) => s + t.amountMinor, 0);
    const financeReport = this.finance.getMonthlyReport(authed, month);
    const payroll = this.salary.calculateMonthlyPayroll(authed, month);
    const studyProgress = this.study.getTodayStudyProgress(authed, today);
    const codingStreakDays = this.coding.getCodingStreakDays(authed, today);
    const pendingFeatures = this.projects.getPendingFeatures(authed);

    const todayTasks = Array.from(this.store.tasks.values()).filter(
      (t) => t.userId === authed.userId && t.date === today,
    );
    const shiftTask = todayTasks.find((t) => t.blockType === 'work_shift');
    const isNightShiftMode = Boolean(shiftTask?.crossesMidnight) || hour >= 18 || hour < 5;

    const dayOfMonth = Number(today.slice(8, 10));
    const upcomingEmis = Array.from(this.store.loans.values())
      .filter((l) => l.userId === authed.userId && !l.deletedAt)
      .map((l) => ({
        loanId: l.id,
        name: l.name,
        amountMinor: l.emiMinor,
        dueInDays: l.paymentDay >= dayOfMonth ? l.paymentDay - dayOfMonth : 30 - dayOfMonth + l.paymentDay,
      }))
      .filter((e) => e.dueInDays <= 7);

    const pendingTasksCount = todayTasks.filter((t) => t.status !== 'done').length;
    const importantEmailsCount = Array.from(this.store.emailTriageItems.values()).filter(
      (e) => e.userId === authed.userId && e.status === 'pending',
    ).length;

    const lines = [
      greeting,
      `You have spent ₹${(todayExpenseMinor / 100).toFixed(0)} today.`,
      `Available balance: ₹${(financeReport.availableSpendMinor / 100).toFixed(0)}.`,
      `Estimated monthly salary: ₹${(payroll.netExpectedMinor / 100).toFixed(0)} (${payroll.workedDays} worked days).`,
    ];
    if (upcomingEmis[0]) {
      lines.push(`${upcomingEmis[0].name} EMI (₹${(upcomingEmis[0].amountMinor / 100).toFixed(0)}) is due in ${upcomingEmis[0].dueInDays} days.`);
    }
    lines.push(`Study progress: ${studyProgress.progressPercent}% of today's target. Pending project features: ${pendingFeatures.length}.`);

    const suggestedNextAction =
      studyProgress.progressPercent < 100
        ? 'Complete a focused 30-minute study block before your next shift.'
        : pendingTasksCount > 0
          ? 'Clear your highest-priority planner task.'
          : 'Review pending inbox proposals or log today’s reflection.';

    return {
      generatedAt: now.toISOString(),
      timezone: tz,
      greeting,
      shiftContext: {
        isNightShiftMode,
        nextShiftStart: shiftTask?.startTime,
        activeWorkStatus: this.store.workDays.get(`${authed.userId}:${today}`)?.status,
      },
      facts: {
        todayExpenseMinor,
        availableBalanceMinor: financeReport.availableSpendMinor,
        estimatedMonthlySalaryMinor: payroll.netExpectedMinor,
        workedDaysThisMonth: payroll.workedDays,
        upcomingEmis,
        studyProgressPercent: studyProgress.progressPercent,
        codingStreakDays,
        pendingFeaturesCount: pendingFeatures.length,
        pendingTasksCount,
        importantEmailsCount,
      },
      summaryText: lines.join('\n'),
      suggestedNextAction,
      source: 'deterministic',
    };
  }
}
