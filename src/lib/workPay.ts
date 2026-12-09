import { timeToMinutes } from '@/lib/dates';
import type { WorkDay, WorkPayRule } from '@/types/schemas';

export function workedMinutes({ startTime, endTime, breakMinutes }: Pick<WorkDay, 'startTime' | 'endTime' | 'breakMinutes'>): number | null {
  if (!startTime || !endTime) return null;
  const duration = (timeToMinutes(endTime) - timeToMinutes(startTime) + 1440) % 1440;
  return duration > breakMinutes ? duration - breakMinutes : null;
}

export function estimateWorkPay(day: WorkDay, rule: WorkPayRule | undefined): number | null {
  if (day.status === 'day_off' || day.status === 'unpaid_leave') return 0;
  if (!rule) return null;
  if (rule.basis === 'hourly') {
    const minutes = day.status === 'paid_leave' ? rule.paidLeaveMinutes * day.units : workedMinutes(day);
    return minutes === null ? null : Math.round(rule.rateMinor * (minutes / 60));
  }
  const divisor = rule.basis === 'monthly' ? rule.paidDaysInMonth : 1;
  return Math.round(rule.rateMinor * (day.units / divisor));
}
