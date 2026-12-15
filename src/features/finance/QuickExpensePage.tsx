import { useState, type FormEvent } from 'react';
import { useLiveQuery } from 'dexie-react-hooks';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ChevronLeft, CircleEllipsis, Fuel, Utensils } from 'lucide-react';
import { Button, Card, Field, Input, PageHeader, Select, Textarea } from '@/components/ui';
import { db } from '@/db/database';
import { usePreferences } from '@/db/hooks';
import { formatDateInTz } from '@/lib/dates';
import { parseToMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { ExpenseDraft } from './expenseText';
import { transactionSchema } from '@/types/schemas';

const LAST_ACCOUNT_KEY = 'life_os_quick_expense_account';
const CATEGORIES = [
  { label: 'Food', category: 'Dining & Coffee', essentiality: 'discretionary', icon: Utensils },
  { label: 'Petrol', category: 'Transport', essentiality: 'essential', icon: Fuel },
  { label: 'Other', category: 'General', essentiality: 'essential', icon: CircleEllipsis },
] as const;

export default function QuickExpensePage() {
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const presetParam = searchParams.get('preset');
  return (
    <div className="mx-auto max-w-md">
      <Link to="/finance/transactions" className="mb-2 inline-flex min-h-9 items-center gap-0.5 text-xs font-extrabold text-[var(--accent)] hover:underline">
        <ChevronLeft size={16} /> Transactions
      </Link>
      <PageHeader title="Quick expense" />
      <Card className="expense-entry">
        <ExpenseForm preset={presetParam} onSaved={(date) => navigate(`/finance/transactions?month=${date.slice(0, 7)}`, { replace: true })} />
      </Card>
    </div>
  );
}

interface ExpenseFormProps {
  draft?: ExpenseDraft;
  preset?: string | null;
  onSaved: (date: string) => void;
}

export function ExpenseForm({ draft, preset, onSaved }: ExpenseFormProps) {
  const presetParam = draft?.category ?? preset;
  const prefs = usePreferences();
  const accounts = useLiveQuery(() =>
    db.accounts.filter((account) => !account.isArchived).sortBy('createdAt'),
  );
  const initialCategory =
    CATEGORIES.find((item) => item.label.toLowerCase() === presetParam?.toLowerCase()) ??
    CATEGORIES[2];
  const pushToast = useAppStore((s) => s.pushToast);
  const [amount, setAmount] = useState(draft?.amount ?? '');
  const [category, setCategory] = useState<(typeof CATEGORIES)[number]>(initialCategory);
  const [note, setNote] = useState(draft?.note ?? '');
  const [date, setDate] = useState('');
  const [preferredAccountId, setPreferredAccountId] = useState(() => {
    try {
      return localStorage.getItem(LAST_ACCOUNT_KEY) ?? '';
    } catch {
      return '';
    }
  });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  const accountId = accounts?.find((account) => account.id === preferredAccountId)?.id
    ?? accounts?.find((account) => account.type === 'bank' && !account.isDemo)?.id
    ?? accounts?.find((account) => !account.isDemo)?.id
    ?? accounts?.[0]?.id
    ?? '';

  const handleSave = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (saving) return;

    const normalizedAmount = amount.trim().replace(',', '.');
    const amountMinor = parseToMinor(normalizedAmount);
    if (!/^(?:\d+(?:\.\d{0,2})?|\.\d{1,2})$/.test(normalizedAmount) ||
        !Number.isSafeInteger(amountMinor) || amountMinor <= 0) {
      setError('Enter an amount greater than zero with up to two decimal places.');
      return;
    }

    const now = new Date();
    const today = formatDateInTz(now, prefs.timezone);
    const expenseDate = date || today;
    const timestamp = now.toISOString();
    const expense = transactionSchema.safeParse({
      id: generateId(),
      type: 'expense',
      amountMinor,
      accountId,
      category: category.category,
      essentiality: category.essentiality,
      date: expenseDate,
      occurredAt: expenseDate === today ? timestamp : `${expenseDate}T12:00:00.000Z`,
      description: category.label === 'Other' ? 'Quick Expense' : category.label,
      notes: note.trim() || undefined,
      isRecurring: false,
      recurrenceRule: 'none',
      createdAt: timestamp,
      updatedAt: timestamp,
    });
    if (!expense.success) {
      setError(expense.error.issues[0]?.message ?? 'Check the expense details and try again.');
      return;
    }

    setError('');
    setSaving(true);
    try {
      const saved = await db.transaction('rw', db.accounts, db.transactions, async () => {
        const account = await db.accounts.get(accountId);
        if (!account || account.isArchived) return false;
        await db.transactions.add({ ...expense.data, isDemo: account.isDemo });
        return true;
      });
      if (!saved) {
        setError('That account is no longer available. Choose an active account and try again.');
        return;
      }

      try {
        localStorage.setItem(LAST_ACCOUNT_KEY, accountId);
      } catch {
        // The expense is saved even if this browser blocks remembering the account.
      }

      pushToast({ title: 'Expense saved', variant: 'success' });
      onSaved(expenseDate);
    } catch {
      setError('Could not save the expense. Try again.');
    } finally {
      setSaving(false);
    }
  };

  return (
    <>
      {accounts === undefined ? (
        <p role="status" className="text-sm text-[var(--text-secondary)]">Loading accounts…</p>
      ) : accounts.length === 0 ? (
        <div className="space-y-3">
          <p className="text-sm text-[var(--text-secondary)]">Add an account to record where your payment came from.</p>
          <Link className="inline-flex min-h-11 items-center text-sm font-semibold text-[var(--accent)]" to="/finance/accounts">
            Go to Accounts
          </Link>
        </div>
      ) : (
        <form onSubmit={handleSave}>
          <fieldset disabled={saving} className="space-y-4">
            <Field label={`Amount (${prefs.currency})`}>
              <Input
                autoFocus={!draft}
                required
                inputMode="decimal"
                placeholder="0.00"
                value={amount}
                onChange={(event) => setAmount(event.target.value)}
                className="expense-amount tabular-nums"
              />
            </Field>
            <div role="group" aria-label="Category" className="grid grid-cols-3 gap-2">
              {CATEGORIES.map((option) => (
                <Button
                  key={option.label}
                  aria-pressed={category === option}
                  variant={category === option ? 'primary' : 'secondary'}
                  className="min-h-15 flex-col gap-1 text-xs"
                  onClick={() => setCategory(option)}
                >
                  <option.icon size={22} strokeWidth={1.75} /> {option.label}
                </Button>
              ))}
            </div>
            <Field label="Note (optional)">
              <Textarea
                rows={2}
                maxLength={500}
                placeholder="e.g. Lunch or bike refill"
                value={note}
                onChange={(event) => setNote(event.target.value)}
              />
            </Field>
            <div className="grid grid-cols-2 gap-3">
              <Field label="Account">
                <Select value={accountId} onChange={(event) => setPreferredAccountId(event.target.value)}>
                  {accounts.map((account) => (
                    <option key={account.id} value={account.id}>{account.name}</option>
                  ))}
                </Select>
              </Field>
              <Field label="Date">
                <Input
                  required
                  type="date"
                  value={date || formatDateInTz(new Date(), prefs.timezone)}
                  onChange={(event) => setDate(event.target.value)}
                />
              </Field>
            </div>
            {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
            <Button type="submit" className="h-11 w-full">
              {saving ? 'Saving…' : 'Save Expense'}
            </Button>
          </fieldset>
        </form>
      )}
    </>
  );
}
