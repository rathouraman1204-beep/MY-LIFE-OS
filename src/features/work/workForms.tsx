import { useState, type FormEvent } from 'react';
import { Button, Field, Input, Modal, Select, Textarea } from '@/components/ui';
import { db } from '@/db/database';
import { formatReadableDate } from '@/lib/dates';
import { formatMoney, parseToMinor } from '@/lib/money';
import { estimateWorkPay, workedMinutes } from '@/lib/workPay';
import { workDaySchema, workSettingsSchema, type WorkDay, type WorkSettings } from '@/types/schemas';

export const WORK_STATUSES = {
  worked: { label: 'Worked', short: 'Work', color: 'bg-[var(--success-soft)] text-[var(--success)]' },
  paid_leave: { label: 'Paid leave', short: 'Paid', color: 'bg-[var(--accent-soft)] text-[var(--accent)]' },
  unpaid_leave: { label: 'Unpaid leave', short: 'Unpaid', color: 'bg-[var(--warning-soft)] text-[var(--warning)]' },
  day_off: { label: 'Day off', short: 'Off', color: 'bg-[var(--bg-elevated)] text-[var(--text-secondary)]' },
} satisfies Record<WorkDay['status'], { label: string; short: string; color: string }>;

export function WorkSettingsForm({ settings, currency, onClose }: {
  settings: WorkSettings | undefined;
  currency: string;
  onClose: () => void;
}) {
  const rule = settings?.payRule;
  const [basis, setBasis] = useState(rule?.basis ?? 'daily');
  const [rate, setRate] = useState(rule ? String(rule.rateMinor / 100) : '');
  const [monthDays, setMonthDays] = useState(String(rule?.paidDaysInMonth ?? 26));
  const [paidLeaveMinutes, setPaidLeaveMinutes] = useState(String(rule?.paidLeaveMinutes ?? 480));
  const [allowance, setAllowance] = useState(settings?.annualPaidLeaveDays?.toString() ?? '');
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const ruleCurrency = rule?.currency ?? currency;

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (saving) return;
    const result = workSettingsSchema.safeParse({
      id: 'default',
      payRule: rate === '' ? undefined : {
        basis,
        rateMinor: parseToMinor(rate),
        currency: ruleCurrency,
        paidDaysInMonth: basis === 'monthly' ? Number(monthDays) : 26,
        paidLeaveMinutes: basis === 'hourly' ? Number(paidLeaveMinutes) : 480,
      },
      annualPaidLeaveDays: allowance === '' ? undefined : Number(allowance),
      updatedAt: new Date().toISOString(),
    });
    if (!result.success) {
      setError(result.error.issues[0]?.message ?? 'Check your pay and leave settings.');
      return;
    }
    setSaving(true);
    setError('');
    try {
      await db.workSettings.put(result.data);
      onClose();
    } catch {
      setError('Could not save your settings. Try again.');
    } finally {
      setSaving(false);
    }
  }

  return (
    <Modal open onClose={onClose} title="Pay & leave settings">
      <form onSubmit={save}>
        <fieldset disabled={saving} className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <Field label="Pay basis">
              <Select value={basis} onChange={(e) => setBasis(e.target.value as typeof basis)}>
                <option value="daily">Per day</option>
                <option value="hourly">Per hour</option>
                <option value="monthly">Per month</option>
              </Select>
            </Field>
            <Field label={`Gross rate (${ruleCurrency})`}>
              <Input type="number" inputMode="decimal" min="0.01" step="0.01" placeholder="Optional" value={rate} onChange={(e) => setRate(e.target.value)} />
            </Field>
          </div>
          {basis === 'monthly' && (
            <Field label="Paid days used to divide monthly salary" hint="Use the number your employer uses to calculate pay per day.">
              <Input type="number" inputMode="numeric" min="1" max="31" step="1" required={rate !== ''} value={monthDays} onChange={(e) => setMonthDays(e.target.value)} />
            </Field>
          )}
          {basis === 'hourly' && (
            <Field label="Paid minutes in a full leave day" hint="480 minutes is 8 hours.">
              <Input type="number" inputMode="numeric" min="1" max="1440" step="1" required={rate !== ''} value={paidLeaveMinutes} onChange={(e) => setPaidLeaveMinutes(e.target.value)} />
            </Field>
          )}
          <Field label="Annual paid leave (days)" hint="Leave blank if you only want to count leave used.">
            <Input type="number" inputMode="decimal" min="0" max="366" step="0.5" placeholder="Optional" value={allowance} onChange={(e) => setAllowance(e.target.value)} />
          </Field>
          {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
          <Button type="submit" className="h-11 w-full">{saving ? 'Saving…' : 'Save settings'}</Button>
        </fieldset>
      </form>
    </Modal>
  );
}

export function WorkDayForm({ date, day, settings, currency, onClose }: {
  date: string;
  day: WorkDay | undefined;
  settings: WorkSettings | undefined;
  currency: string;
  onClose: () => void;
}) {
  const [status, setStatus] = useState<WorkDay['status']>(day?.status ?? 'worked');
  const [units, setUnits] = useState<WorkDay['units']>(day?.units ?? 1);
  const [startTime, setStartTime] = useState(day?.startTime ?? '');
  const [endTime, setEndTime] = useState(day?.endTime ?? '');
  const [breakMinutes, setBreakMinutes] = useState(String(day?.breakMinutes ?? 0));
  const [notes, setNotes] = useState(day?.notes ?? '');
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState(false);

  const isWorked = status === 'worked';
  const rule = day?.payRule ?? settings?.payRule;
  const isHourlyShift = isWorked && rule?.basis === 'hourly';
  const draft: WorkDay = {
    id: date,
    status,
    units: status === 'day_off' || isHourlyShift ? 1 : units,
    startTime: isWorked ? startTime || undefined : undefined,
    endTime: isWorked ? endTime || undefined : undefined,
    breakMinutes: isWorked ? Number(breakMinutes) : 0,
    notes,
    payRule: rule,
    updatedAt: new Date().toISOString(),
  };
  const minutes = isWorked ? workedMinutes(draft) : null;
  const pay = estimateWorkPay(draft, rule);

  async function persist(entry: WorkDay | null) {
    if (saving) return;
    setSaving(true);
    setError('');
    try {
      if (entry) await db.workDays.put({ ...entry, updatedAt: new Date().toISOString() });
      else await db.workDays.delete(date);
      onClose();
    } catch {
      setError('Could not update the day. Try again.');
    } finally {
      setSaving(false);
    }
  }

  function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const result = workDaySchema.safeParse(draft);
    if (result.success) void persist(result.data);
    else setError(result.error.issues[0]?.message ?? 'Check the day details.');
  }

  return (
    <Modal open onClose={onClose} title={formatReadableDate(date, { weekday: 'long' })}>
      <form onSubmit={save}>
        <fieldset disabled={saving} className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <Field label="Attendance">
              <Select value={status} onChange={(e) => setStatus(e.target.value as WorkDay['status'])}>
                {Object.entries(WORK_STATUSES).map(([value, option]) => <option key={value} value={value}>{option.label}</option>)}
              </Select>
            </Field>
            {status !== 'day_off' && !isHourlyShift && (
              <Field label="Day length">
                <Select value={units} onChange={(e) => setUnits(e.target.value === '0.5' ? 0.5 : 1)}>
                  <option value="1">Full day</option>
                  <option value="0.5">Half day</option>
                </Select>
              </Field>
            )}
          </div>
          {isWorked && (
            <div className="grid grid-cols-2 gap-3">
              <Field label="Shift start"><Input type="time" required={isHourlyShift} value={startTime} onChange={(e) => setStartTime(e.target.value)} /></Field>
              <Field label="Shift end"><Input type="time" required={isHourlyShift} value={endTime} onChange={(e) => setEndTime(e.target.value)} /></Field>
              <Field label="Unpaid break (min)"><Input type="number" min="0" max="1439" step="1" inputMode="numeric" value={breakMinutes} onChange={(e) => setBreakMinutes(e.target.value)} /></Field>
              {minutes !== null && <p className="self-end pb-2 text-sm text-[var(--text-secondary)]">{Math.floor(minutes / 60)}h {minutes % 60}m worked</p>}
            </div>
          )}
          <Field label="Note (optional)"><Textarea rows={2} maxLength={500} value={notes} onChange={(e) => setNotes(e.target.value)} /></Field>
          <div className="flex items-center justify-between rounded-lg bg-[var(--bg-elevated)] p-3 text-sm" aria-live="polite">
            <span>Estimated gross pay</span>
            <strong>{pay === null ? '—' : formatMoney(pay, rule?.currency ?? currency)}</strong>
          </div>
          {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
          <div className="flex flex-wrap justify-end gap-2">
            {day && <Button variant="danger" onClick={() => confirmDelete ? void persist(null) : setConfirmDelete(true)}>{confirmDelete ? 'Confirm delete' : 'Delete day'}</Button>}
            <Button type="submit">{saving ? 'Saving…' : 'Save day'}</Button>
          </div>
        </fieldset>
      </form>
    </Modal>
  );
}
