import { useMemo, useState } from 'react';
import { addDaysIso, formatReadableDate } from '@/lib/dates';
import { formatMoney } from '@/lib/money';
import type { Transaction } from '@/types/domain';

interface WeeklySpendingProps {
  today: string;
  transactions: Transaction[];
  currency: string;
}

export function WeeklySpending({ today, transactions, currency }: WeeklySpendingProps) {
  const [selection, setSelection] = useState<string>();
  const days = useExpenseWeek(transactions, today);
  const peak = Math.max(1, ...days.map(day => day.amount));
  const current = days.find(day => day.date === selection) ?? days[6]!;

  return (
    <section aria-label="Spending over the last seven days" className="weekly-spending">
      <div className="flex flex-wrap items-center justify-between gap-1">
        <h2 className="text-lg font-extrabold tracking-tight">Last 7 days</h2>
        <span className="text-xs font-semibold text-[var(--text-secondary)]" aria-live="polite">
          {current.date === today ? 'Today' : formatReadableDate(current.date, { year: undefined })}
          <strong className="ml-2 text-base text-[var(--text-primary)]">{formatMoney(current.amount, currency)}</strong>
        </span>
      </div>
      <div className="mt-3 grid grid-cols-7">
        {days.map(({ date, amount }) => (
          <button type="button" key={date} aria-pressed={date === current.date}
            aria-label={formatReadableDate(date) + ', spent ' + formatMoney(amount, currency)}
            onClick={() => setSelection(date)}>
            <span className="expense-bar" style={{ height: amount ? Math.max(4, 74 * amount / peak) : 2 }} />
            {formatReadableDate(date, { weekday: 'short', year: undefined, month: undefined, day: undefined })}
          </button>
        ))}
      </div>
    </section>
  );
}

export function useExpenseWeek(transactions: Transaction[], today: string) {
  return useMemo(() => {
    const totals = new Map<string, number>();
    const first = addDaysIso(today, -6);
    for (const tx of transactions) {
      if (tx.type === 'expense' && tx.date >= first && tx.date <= today) {
        totals.set(tx.date, (totals.get(tx.date) ?? 0) + tx.amountMinor);
      }
    }
    return Array.from({ length: 7 }, (_, index) => {
      const date = addDaysIso(first, index);
      return { date, amount: totals.get(date) ?? 0 };
    });
  }, [transactions, today]);
}
