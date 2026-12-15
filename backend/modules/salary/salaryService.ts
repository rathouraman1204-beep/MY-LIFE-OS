import type { WorkDayDto, WorkPayRuleDto } from '@contracts/types';
import type { AuthContext } from '@backend/shared/authGuard';
import { workedMinutesBetween } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type SalaryAdjustmentRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { WorkService } from '@backend/modules/work/workService';

export class SalaryService {
  private readonly auth: AuthService;
  private readonly work: WorkService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
    this.work = new WorkService(store);
  }

  public estimateDayPay(day: Pick<WorkDayDto, 'status' | 'units' | 'startTime' | 'endTime' | 'breakMinutes' | 'payRule'>, fallbackRule?: WorkPayRuleDto): number | null {
    if (day.status === 'day_off' || day.status === 'unpaid_leave') return 0;
    const rule = day.payRule ?? fallbackRule;
    if (!rule) return null;

    if (rule.basis === 'hourly') {
      const minutes =
        day.status === 'paid_leave'
          ? rule.paidLeaveMinutes * day.units
          : workedMinutesBetween(day.startTime, day.endTime, day.breakMinutes);
      return minutes === null ? null : Math.round(rule.rateMinor * (minutes / 60));
    }

    const divisor = rule.basis === 'monthly' ? rule.paidDaysInMonth : 1;
    return Math.round(rule.rateMinor * (day.units / divisor));
  }

  public addAdjustment(
    ctx: AuthContext,
    input: {
      month: string;
      kind: 'bonus' | 'deduction' | 'overtime_payout' | 'reimbursement';
      amountMinor: number;
      reason: string;
    },
  ): SalaryAdjustmentRow {
    const authed = this.auth.authorize(ctx);
    if (input.amountMinor <= 0) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Adjustment amount must be positive.');
    }
    const row: SalaryAdjustmentRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      month: input.month,
      kind: input.kind,
      amountMinor: input.amountMinor,
      reason: input.reason,
      createdAt: new Date().toISOString(),
    };
    this.store.salaryAdjustments.push(row);
    return row;
  }

  public calculateMonthlyPayroll(ctx: AuthContext, month: string): {
    month: string;
    workedDays: number;
    paidLeaveDays: number;
    unpaidLeaveDays: number;
    overtimeMinutes: number;
    grossExpectedMinor: number;
    bonusesMinor: number;
    deductionsMinor: number;
    netExpectedMinor: number;
    receivedSalaryMinor: number;
    varianceMinor: number;
  } {
    const authed = this.auth.authorize(ctx);
    const settings = this.work.getWorkSettings(authed);

    const days = Array.from(this.store.workDays.values()).filter(
      (d) => d.userId === authed.userId && d.id.startsWith(month),
    );

    let workedDays = 0;
    let paidLeaveDays = 0;
    let unpaidLeaveDays = 0;
    let overtimeMinutes = 0;
    let grossExpectedMinor = 0;

    for (const day of days) {
      if (day.status === 'worked') workedDays += day.units;
      else if (day.status === 'paid_leave') paidLeaveDays += day.units;
      else if (day.status === 'unpaid_leave') unpaidLeaveDays += day.units;

      overtimeMinutes += day.overtimeMinutes;
      // Preserve historical payRule attached to the day; only fall back to current rule if absent
      const dayPay = this.estimateDayPay(day, settings.payRule);
      if (dayPay !== null) grossExpectedMinor += dayPay;
    }

    let bonusesMinor = 0;
    let deductionsMinor = 0;
    for (const adj of this.store.salaryAdjustments) {
      if (adj.userId !== authed.userId || adj.month !== month) continue;
      if (adj.kind === 'deduction') deductionsMinor += adj.amountMinor;
      else bonusesMinor += adj.amountMinor;
    }

    const netExpectedMinor = Math.max(0, grossExpectedMinor + bonusesMinor - deductionsMinor);

    const receivedSalaryMinor = Array.from(this.store.transactions.values())
      .filter(
        (t) =>
          t.userId === authed.userId &&
          !t.deletedAt &&
          t.type === 'income' &&
          t.incomeSource === 'salary' &&
          t.incomeStatus !== 'expected' &&
          t.date.startsWith(month),
      )
      .reduce((sum, t) => sum + t.amountMinor, 0);

    return {
      month,
      workedDays,
      paidLeaveDays,
      unpaidLeaveDays,
      overtimeMinutes,
      grossExpectedMinor,
      bonusesMinor,
      deductionsMinor,
      netExpectedMinor,
      receivedSalaryMinor,
      varianceMinor: receivedSalaryMinor - netExpectedMinor,
    };
  }
}
