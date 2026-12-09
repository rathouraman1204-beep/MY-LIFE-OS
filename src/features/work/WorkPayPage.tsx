import { useEffect, useState } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { ChevronLeft, ChevronRight, Plus, Settings2, Wallet } from 'lucide-react';
import { Link, useSearchParams } from 'react-router-dom';
import { Button, Card, Input, KpiCard, PageHeader } from '@/components/ui';
import { db } from '@/db/database';
import { usePreferences } from '@/db/hooks';
import { addMonthsIso, formatMonthLabel, formatReadableDate, getDaysInMonth, todayIso } from '@/lib/dates';
import { formatMoney } from '@/lib/money';
import { cn } from '@/lib/utils';
import { estimateWorkPay, workedMinutes } from '@/lib/workPay';
import { useSyncStore } from '@/stores/useSyncStore';
import { WORK_STATUSES, WorkDayForm, WorkSettingsForm } from './workForms';

const WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const SYNC_LABELS = {
  local_only: 'Stored on this device',
  signed_out: 'Sign in to sync',
  synced: 'Cloud synced',
  syncing: 'Syncing',
  offline: 'Offline · sync pending',
  error: 'Cloud sync needs attention',
};

export default function WorkPayPage() {
  const prefs = usePreferences();
  const syncStatus = useSyncStore((state) => state.status);
  const today = todayIso(prefs.timezone);
  const [selectedMonth, setSelectedMonth] = useState('');
  const [editDate, setEditDate] = useState<string | null>(null);
  const [showSettings, setShowSettings] = useState(false);
  const [searchParams, setSearchParams] = useSearchParams();
  const logToday = searchParams.get('log') === 'today';
  const month = selectedMonth || today.slice(0, 7);
  const year = month.slice(0, 4);
  const yearDays = useLiveQuery(
    () => db.workDays.where('id').between(`${year}-01-01`, `${year}-12-31`, true, true).toArray(),
    [year],
  );
  const settings = useLiveQuery(() => db.workSettings.get('default'), [], null);
  const days = (yearDays ?? []).filter((entry) => entry.id.startsWith(month));
  const daysByDate = new Map(days.map((entry) => [entry.id, entry]));
  const editingDay = useLiveQuery(async () => {
    if (!editDate) return null;
    return { date: editDate, entry: await db.workDays.get(editDate) };
  }, [editDate], null);

  useEffect(() => {
    if (!logToday) return;
    setSelectedMonth(today.slice(0, 7));
    setEditDate(today);
    setSearchParams((previous) => {
      const next = new URLSearchParams(previous);
      next.delete('log');
      return next;
    }, { replace: true });
  }, [logToday, today, setSearchParams]);

  let workedDays = 0;
  let scheduledMinutes = 0;
  let monthPaidLeave = 0;
  let monthUnpaidLeave = 0;
  let unpricedDays = 0;
  const payByCurrency = new Map<string, number>();
  for (const entry of days) {
    if (entry.status === 'worked') {
      workedDays += entry.units;
      scheduledMinutes += workedMinutes(entry) ?? 0;
    }
    if (entry.status === 'paid_leave') monthPaidLeave += entry.units;
    if (entry.status === 'unpaid_leave') monthUnpaidLeave += entry.units;
    const rule = entry.payRule ?? settings?.payRule;
    const pay = estimateWorkPay(entry, rule);
    if (pay === null) unpricedDays++;
    else if (rule && pay > 0) payByCurrency.set(rule.currency, (payByCurrency.get(rule.currency) ?? 0) + pay);
  }
  const yearPaidLeave = (yearDays ?? []).reduce((sum, entry) => sum + (entry.status === 'paid_leave' ? entry.units : 0), 0);
  const allowance = settings?.annualPaidLeaveDays;
  const remaining = allowance === undefined ? null : allowance - yearPaidLeave;
  const grossPay = Array.from(payByCurrency, ([currency, amount]) => formatMoney(amount, currency));
  const firstWeekday = new Date(`${month}-01T00:00:00Z`).getUTCDay();
  const daysInMonth = getDaysInMonth(month);
  const ready = yearDays !== undefined && settings !== null;

  return (
    <div className="mx-auto max-w-5xl">
      <PageHeader
        title="Work & Pay"
        subtitle="Shifts, leave and pay estimates"
        actions={<>
          <Button size="sm" variant="secondary" onClick={() => setShowSettings(true)} disabled={settings === null}>
            <Settings2 className="h-4 w-4" /> Pay & leave settings
          </Button>
          <Button size="sm" onClick={() => { setSelectedMonth(today.slice(0, 7)); setEditDate(today); }}>
            <Plus className="h-4 w-4" /> Log today
          </Button>
        </>}
      />

      <div className="mb-3 flex items-center justify-between gap-2">
        <h2 className="text-base font-semibold">{formatMonthLabel(month)}</h2>
        <Link to="/system/sync" className="text-right text-xs font-medium text-[var(--text-secondary)] hover:underline">
          {SYNC_LABELS[syncStatus]}
        </Link>
      </div>
      <div className="mb-5 grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-[1.4fr_1fr_1fr_1fr]">
        <section aria-label="Estimated gross pay" className="col-span-2 min-w-0 rounded-[1.2rem] border border-[var(--border-subtle)] bg-[var(--tile-work)] p-4 text-[var(--tile-work-ink)] sm:col-span-3 lg:col-span-1">
          <div className="flex items-center gap-2 text-sm font-extrabold"><Wallet size={16} /> Estimated gross pay</div>
          <div className="mt-1 break-words text-3xl font-extrabold tracking-tight tabular-nums">{grossPay.length ? grossPay.join(' + ') : (!ready || unpricedDays ? '—' : formatMoney(0, prefs.currency))}</div>
          <p className="mt-1 text-xs">{unpricedDays ? `${unpricedDays} ${unpricedDays === 1 ? 'day needs' : 'days need'} a rate or shift hours` : 'From logged days'}</p>
        </section>
        <KpiCard label="Worked days" value={ready ? String(workedDays) : '—'}
          subtext={`${Math.floor(scheduledMinutes / 60)}h ${scheduledMinutes % 60}m logged`} />
        <KpiCard label="Leave this month" value={ready ? String(monthPaidLeave + monthUnpaidLeave) : '—'}
          subtext={`${monthPaidLeave} paid · ${monthUnpaidLeave} unpaid`} />
        <KpiCard label={`Paid leave left · ${year}`} value={ready && remaining !== null ? String(remaining) : '—'}
          subtext={allowance === undefined ? `${yearPaidLeave} used · set your allowance` : `${yearPaidLeave} used of ${allowance}`} />
      </div>

      <div className="grid items-start gap-4 lg:grid-cols-[1.2fr_1fr]">
        <Card className="p-3 sm:p-4">
          <div className="mb-3 flex items-center justify-between gap-2">
            <Button aria-label="Previous month" size="sm" variant="secondary" onClick={() => setSelectedMonth(addMonthsIso(month, -1))}>
              <ChevronLeft className="h-4 w-4" />
            </Button>
            <Input aria-label="Choose month" type="month" value={month} onChange={(e) => {
              if (/^\d{4}-(0[1-9]|1[0-2])$/.test(e.target.value)) setSelectedMonth(e.target.value);
            }} className="w-auto min-w-0" />
            <Button aria-label="Next month" size="sm" variant="secondary" onClick={() => setSelectedMonth(addMonthsIso(month, 1))}>
              <ChevronRight className="h-4 w-4" />
            </Button>
          </div>
          <div className="grid grid-cols-7 gap-1 sm:gap-2">
            {WEEKDAYS.map((day) => <div key={day} className="pb-1 text-center text-[11px] text-[var(--text-muted)]">{day}</div>)}
            {Array.from({ length: firstWeekday }, (_, index) => <div key={`empty-${index}`} aria-hidden />)}
            {Array.from({ length: daysInMonth }, (_, index) => {
              const date = `${month}-${String(index + 1).padStart(2, '0')}`;
              const entry = daysByDate.get(date);
              const status = entry && WORK_STATUSES[entry.status];
              return (
                <button key={date} type="button" onClick={() => setEditDate(date)}
                  aria-label={`${formatReadableDate(date)}, ${status?.label ?? 'no entry'}`} aria-current={date === today ? 'date' : undefined}
                  className={cn('flex min-h-12 min-w-0 flex-col items-center justify-center rounded-lg border text-sm font-semibold hover:border-[var(--accent)]',
                    status?.color ?? 'bg-[var(--bg-surface)] text-[var(--text-primary)]',
                    date === today ? 'border-[var(--accent)]' : 'border-[var(--border-subtle)]')}>
                  {index + 1}
                  {status && <span className="max-w-full truncate px-0.5 text-[9px] sm:text-[11px]">{status.short}</span>}
                </button>
              );
            })}
          </div>
        </Card>

        <Card>
          <h2 className="mb-2 text-base font-semibold">Daily entries</h2>
          {days.length === 0 && <p className="text-sm text-[var(--text-secondary)]">{ready ? 'Tap a date to log a shift, leave, or a day off.' : 'Loading work records…'}</p>}
          <ul className="divide-y divide-[var(--border-subtle)]">
            {days.map((entry) => {
              const status = WORK_STATUSES[entry.status];
              const rule = entry.payRule ?? settings?.payRule;
              const pay = estimateWorkPay(entry, rule);
              return (
                <li key={entry.id}>
                  <button type="button" onClick={() => setEditDate(entry.id)} className="flex w-full items-start justify-between gap-3 py-3 text-left hover:text-[var(--accent)]">
                    <span className="min-w-0">
                      <span className="block text-sm font-semibold">{formatReadableDate(entry.id, { year: undefined })} · {status.label}{entry.units === 0.5 ? ' (half)' : ''}</span>
                      {entry.notes && <span className="block break-words text-xs text-[var(--text-secondary)]">{entry.notes}</span>}
                    </span>
                    <span className="shrink-0 text-sm font-semibold">{pay === null ? '—' : formatMoney(pay, rule?.currency ?? prefs.currency)}</span>
                  </button>
                </li>
              );
            })}
          </ul>
        </Card>
      </div>

      {showSettings && <WorkSettingsForm settings={settings ?? undefined} currency={prefs.currency} onClose={() => setShowSettings(false)} />}
      {editingDay && editingDay.date === editDate && settings !== null && (
        <WorkDayForm key={editDate} date={editDate} day={editingDay.entry} settings={settings} currency={prefs.currency} onClose={() => setEditDate(null)} />
      )}
    </div>
  );
}
