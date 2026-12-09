import React, { useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  Download,
  Pencil,
  Plus,
  Search,
  Trash2,
  Upload,
} from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  EmptyState,
  Field,
  Input,
  KpiCard,
  Modal,
  PageHeader,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useAccounts, usePreferences, useTransactions } from '@/db/hooks';
import {
  buildImportHash,
  buildTransactionsFromCsvRows,
  exportTransactionsToCsv,
  parseTransactionsCsv,
} from '@/lib/csv';
import { currentMonthIso, todayIso } from '@/lib/dates';
import { computeMonthlyCashFlow } from '@/lib/financeMath';
import { formatMoney, parseToMinor, sumMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { transactionSchema } from '@/types/schemas';
import type {
  Essentiality,
  IncomeSource,
  IncomeStatus,
  RecurrenceRule,
  Transaction,
  TransactionType,
} from '@/types/domain';

export default function TransactionsPage() {
  const prefs = usePreferences();
  const accounts = useAccounts();
  const transactions = useTransactions();
  const pushToast = useAppStore((s) => s.pushToast);
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();

  const activeAccounts = useMemo(() => accounts.filter((a) => !a.isArchived), [accounts]);
  const accountMap = useMemo(
    () => new Map(accounts.map((a) => [a.id, a.name])),
    [accounts],
  );

  // Filters
  const [search, setSearch] = useState('');
  const [filterType, setFilterType] = useState<'all' | TransactionType>('all');
  const [filterCategory, setFilterCategory] = useState('all');
  const [filterAccount, setFilterAccount] = useState('all');
  const [filterEss, setFilterEss] = useState<'all' | Essentiality>('all');
  const [filterMonth, setFilterMonth] = useState(() => {
    const month = searchParams.get('month');
    return month && /^\d{4}-(0[1-9]|1[0-2])$/.test(month) ? month : currentMonthIso(prefs.timezone);
  });

  // Add/Edit Modal
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<Transaction | null>(null);
  const [txType, setTxType] = useState<TransactionType>('expense');
  const [amountMajor, setAmountMajor] = useState('');
  const [accountId, setAccountId] = useState('');
  const [toAccountId, setToAccountId] = useState('');
  const [category, setCategory] = useState('Groceries');
  const [newCategoryInput, setNewCategoryInput] = useState('');
  const [incomeSource, setIncomeSource] = useState<IncomeSource>('salary');
  const [incomeStatus, setIncomeStatus] = useState<IncomeStatus>('received');
  const [expectedAmountMajor, setExpectedAmountMajor] = useState('');
  const [essentiality, setEssentiality] = useState<Essentiality>('essential');
  const [date, setDate] = useState(todayIso(prefs.timezone));
  const [description, setDescription] = useState('');
  const [notes, setNotes] = useState('');
  const [recurrenceRule, setRecurrenceRule] = useState<RecurrenceRule>('none');
  const [formError, setFormError] = useState('');

  // CSV Import Modal
  const [importOpen, setImportOpen] = useState(false);
  const [csvText, setCsvText] = useState('');
  const [importAccountId, setImportAccountId] = useState('');

  useEffect(() => {
    if (searchParams.get('new') === '1') {
      openCreateModal('expense');
      setSearchParams({}, { replace: true });
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchParams]);

  const openCreateModal = (defaultType: TransactionType = 'expense') => {
    setEditing(null);
    setTxType(defaultType);
    setAmountMajor('');
    setAccountId(activeAccounts[0]?.id ?? '');
    setToAccountId(activeAccounts[1]?.id ?? '');
    setCategory(defaultType === 'income' ? 'Salary' : prefs.customExpenseCategories[0] ?? 'General');
    setNewCategoryInput('');
    setIncomeSource('salary');
    setIncomeStatus('received');
    setExpectedAmountMajor('');
    setEssentiality('essential');
    setDate(todayIso(prefs.timezone));
    setDescription('');
    setNotes('');
    setRecurrenceRule('none');
    setFormError('');
    setModalOpen(true);
  };

  const openEditModal = (tx: Transaction) => {
    setEditing(tx);
    setTxType(tx.type);
    setAmountMajor(String(tx.amountMinor / 100));
    setAccountId(tx.accountId);
    setToAccountId(tx.toAccountId ?? '');
    setCategory(tx.category);
    setNewCategoryInput('');
    setIncomeSource(tx.incomeSource ?? 'other');
    setIncomeStatus(tx.incomeStatus ?? 'received');
    setExpectedAmountMajor(
      tx.expectedAmountMinor !== undefined ? String(tx.expectedAmountMinor / 100) : '',
    );
    setEssentiality(tx.essentiality ?? 'essential');
    setDate(tx.date);
    setDescription(tx.description);
    setNotes(tx.notes ?? '');
    setRecurrenceRule(tx.recurrenceRule);
    setFormError('');
    setModalOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const chosenCat = newCategoryInput.trim() || category;
    if (newCategoryInput.trim() && txType === 'expense') {
      if (!prefs.customExpenseCategories.includes(chosenCat)) {
        await db.preferences.update('default', {
          customExpenseCategories: [...prefs.customExpenseCategories, chosenCat],
          updatedAt: new Date().toISOString(),
        });
      }
    }

    const now = new Date().toISOString();
    const amountMinor = parseToMinor(amountMajor);
    const payload: Transaction = {
      id: editing?.id ?? generateId(),
      type: txType,
      amountMinor,
      accountId,
      toAccountId: txType === 'transfer' ? toAccountId : undefined,
      category: txType === 'transfer' ? 'Internal Transfer' : chosenCat,
      incomeSource: txType === 'income' ? incomeSource : undefined,
      incomeStatus: txType === 'income' ? incomeStatus : undefined,
      expectedAmountMinor:
        txType === 'income' && expectedAmountMajor
          ? parseToMinor(expectedAmountMajor)
          : undefined,
      essentiality: txType === 'expense' ? essentiality : undefined,
      date,
      occurredAt: editing?.occurredAt ?? `${date}T12:00:00.000Z`,
      description: description.trim(),
      notes: notes.trim() || undefined,
      isRecurring: recurrenceRule !== 'none',
      recurrenceRule,
      importHash: editing?.importHash,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    };

    const parsed = transactionSchema.safeParse(payload);
    if (!parsed.success) {
      setFormError(parsed.error.issues[0]?.message ?? 'Invalid transaction details.');
      return;
    }

    await db.transactions.put(parsed.data);
    setModalOpen(false);
    pushToast({
      title: editing ? 'Transaction updated' : 'Transaction saved',
      variant: 'success',
    });
  };

  const handleDelete = async (id: string) => {
    await db.transactions.delete(id);
    pushToast({ title: 'Transaction deleted', variant: 'default' });
  };

  const allCategories = useMemo(() => {
    const set = new Set<string>(prefs.customExpenseCategories);
    for (const t of transactions) set.add(t.category);
    return Array.from(set).sort();
  }, [prefs.customExpenseCategories, transactions]);

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return transactions.filter((tx) => {
      if (filterMonth && !tx.date.startsWith(filterMonth)) return false;
      if (filterType !== 'all' && tx.type !== filterType) return false;
      if (filterCategory !== 'all' && tx.category !== filterCategory) return false;
      if (filterAccount !== 'all' && tx.accountId !== filterAccount && tx.toAccountId !== filterAccount)
        return false;
      if (filterEss !== 'all' && tx.essentiality !== filterEss) return false;
      if (
        q &&
        !tx.description.toLowerCase().includes(q) &&
        !tx.category.toLowerCase().includes(q) &&
        !(tx.notes ?? '').toLowerCase().includes(q)
      ) {
        return false;
      }
      return true;
    });
  }, [transactions, filterMonth, filterType, filterCategory, filterAccount, filterEss, search]);

  const monthFlow = useMemo(
    () => computeMonthlyCashFlow(transactions, filterMonth || currentMonthIso(prefs.timezone)),
    [transactions, filterMonth, prefs.timezone],
  );

  const salaryHistory = useMemo(
    () =>
      transactions
        .filter((t) => t.type === 'income' && t.incomeSource === 'salary')
        .sort((a, b) => (a.date < b.date ? 1 : -1)),
    [transactions],
  );

  const handleExportCsv = () => {
    const csv = exportTransactionsToCsv(filtered, accountMap);
    const blob = new Blob([csv], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `life-os-transactions-${filterMonth || 'all'}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    pushToast({ title: `Exported ${filtered.length} transactions to CSV`, variant: 'success' });
  };

  const parsedCsv = useMemo(() => parseTransactionsCsv(csvText), [csvText]);

  const handleCsvFile = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => setCsvText(String(reader.result ?? ''));
    reader.readAsText(file);
  };

  const handleImportCsv = async () => {
    const targetAcc = importAccountId || activeAccounts[0]?.id;
    if (!targetAcc) {
      pushToast({ title: 'Create an account first before importing', variant: 'warning' });
      return;
    }
    const existingHashes = new Set<string>();
    for (const tx of transactions) {
      if (tx.importHash) existingHashes.add(tx.importHash);
      else existingHashes.add(buildImportHash(tx.date, tx.amountMinor, tx.accountId, tx.description));
    }

    const { transactions: newTxs, skippedDuplicates } = buildTransactionsFromCsvRows(
      parsedCsv.validRows,
      targetAcc,
      existingHashes,
    );

    if (newTxs.length > 0) {
      await db.transactions.bulkPut(newTxs);
    }
    setImportOpen(false);
    setCsvText('');
    pushToast({
      title: `Imported ${newTxs.length} transactions`,
      description:
        skippedDuplicates > 0 ? `${skippedDuplicates} duplicate rows were skipped.` : undefined,
      variant: 'success',
    });
  };

  return (
    <div>
      <PageHeader
        title="Transactions & Cash Flow Ledger"
        subtitle="Track income, essential vs discretionary expenses, recurring items, and CSV imports."
        actions={
          <>
            <Button size="sm" className="max-sm:h-11" onClick={() => navigate('/finance/quick-expense')}>
              <Plus className="h-3.5 w-3.5" /> Quick Expense
            </Button>
            <Button
              size="sm"
              variant="secondary"
              onClick={() => {
                setImportAccountId(activeAccounts[0]?.id ?? '');
                setImportOpen(true);
              }}
            >
              <Upload className="h-3.5 w-3.5" /> Import CSV
            </Button>
            <Button size="sm" variant="secondary" onClick={handleExportCsv}>
              <Download className="h-3.5 w-3.5" /> Export CSV
            </Button>
            <Button
              size="sm"
              variant="secondary"
              disabled={activeAccounts.length === 0}
              onClick={() => openCreateModal('expense')}
            >
              <Plus className="h-3.5 w-3.5" /> Add Transaction
            </Button>
          </>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-4 mb-5">
        <KpiCard
          label="Received Income"
          value={formatMoney(monthFlow.incomeMinor, prefs.currency)}
          subtext={
            monthFlow.expectedIncomeMinor > 0
              ? `+${formatMoney(monthFlow.expectedIncomeMinor, prefs.currency)} expected`
              : filterMonth || 'All time'
          }
          tone="success"
        />
        <KpiCard
          label="Total Expenses"
          value={formatMoney(monthFlow.expenseMinor, prefs.currency)}
          subtext={`Essential: ${formatMoney(monthFlow.essentialExpenseMinor, prefs.currency)}`}
          tone="danger"
        />
        <KpiCard
          label="Discretionary Spend"
          value={formatMoney(monthFlow.discretionaryExpenseMinor, prefs.currency)}
          subtext="Non-essential outflows"
        />
        <KpiCard
          label="Filtered Count"
          value={String(filtered.length)}
          subtext={`Sum: ${formatMoney(sumMinor(filtered.map((t) => t.amountMinor)), prefs.currency)}`}
        />
      </div>

      {/* Filters Bar */}
      <Card className="mb-5">
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-6 gap-3">
          <div className="relative lg:col-span-2">
            <Search className="h-3.5 w-3.5 text-[var(--text-muted)] absolute left-3 top-3" />
            <Input
              className="pl-8"
              placeholder="Search description, category, notes..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </div>
          <Input
            type="month"
            value={filterMonth}
            onChange={(e) => setFilterMonth(e.target.value)}
            title="Filter by month (clear for all)"
          />
          <Select
            value={filterType}
            onChange={(e) => setFilterType(e.target.value as 'all' | TransactionType)}
          >
            <option value="all">All Types</option>
            <option value="income">Income</option>
            <option value="expense">Expense</option>
            <option value="transfer">Transfer</option>
          </Select>
          <Select value={filterCategory} onChange={(e) => setFilterCategory(e.target.value)}>
            <option value="all">All Categories</option>
            {allCategories.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </Select>
          <Select
            value={filterAccount}
            onChange={(e) => setFilterAccount(e.target.value)}
          >
            <option value="all">All Accounts</option>
            {accounts.map((a) => (
              <option key={a.id} value={a.id}>
                {a.name}
              </option>
            ))}
          </Select>
        </div>
        <div className="mt-3 flex flex-wrap items-center justify-between gap-2 text-xs">
          <div className="flex items-center gap-2">
            <span className="text-[var(--text-muted)]">Essentiality:</span>
            {(['all', 'essential', 'discretionary'] as const).map((opt) => (
              <button
                key={opt}
                type="button"
                onClick={() => setFilterEss(opt)}
                className={`rounded-md px-2.5 py-1 capitalize cursor-pointer ${
                  filterEss === opt
                    ? 'bg-[var(--accent-soft)] text-[var(--accent)] font-medium'
                    : 'bg-[var(--bg-elevated)] text-[var(--text-secondary)]'
                }`}
              >
                {opt}
              </button>
            ))}
          </div>
          {filterMonth && (
            <button
              type="button"
              onClick={() => setFilterMonth('')}
              className="text-[var(--accent)] hover:underline cursor-pointer"
            >
              Show all dates
            </button>
          )}
        </div>
      </Card>

      {/* Transactions Table */}
      <Card className="mb-6">
        {filtered.length === 0 ? (
          <EmptyState
            icon={<Plus className="h-5 w-5" />}
            title="No matching transactions"
            description={
              activeAccounts.length === 0
                ? 'Create a financial account first, then record your income and expenses.'
                : 'Log your first income, expense, or import a CSV statement.'
            }
            action={
              activeAccounts.length > 0 ? (
                <Button onClick={() => openCreateModal('expense')}>Add Transaction</Button>
              ) : undefined
            }
          />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-[var(--border-subtle)] text-[var(--text-muted)]">
                <tr>
                  <th className="py-2.5 pr-3">Date</th>
                  <th className="py-2.5 pr-3">Description</th>
                  <th className="py-2.5 pr-3">Category</th>
                  <th className="py-2.5 pr-3">Account</th>
                  <th className="py-2.5 pr-3">Tags</th>
                  <th className="py-2.5 pr-3 text-right">Amount</th>
                  <th className="py-2.5 text-right">Actions</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[var(--border-subtle)]">
                {filtered.map((tx) => (
                  <tr key={tx.id} className="hover:bg-[var(--bg-elevated)]/50">
                    <td className="py-2.5 pr-3 font-mono-num text-[var(--text-muted)] whitespace-nowrap">
                      {tx.date}
                    </td>
                    <td className="py-2.5 pr-3">
                      <div className="font-medium text-[var(--text-primary)]">{tx.description}</div>
                      {tx.notes && (
                        <div className="text-[11px] text-[var(--text-muted)] truncate max-w-xs">
                          {tx.notes}
                        </div>
                      )}
                    </td>
                    <td className="py-2.5 pr-3 text-[var(--text-secondary)]">{tx.category}</td>
                    <td className="py-2.5 pr-3 text-[var(--text-secondary)]">
                      {accountMap.get(tx.accountId) ?? 'Unknown'}
                      {tx.type === 'transfer' && tx.toAccountId
                        ? ` → ${accountMap.get(tx.toAccountId) ?? ''}`
                        : ''}
                    </td>
                    <td className="py-2.5 pr-3">
                      <div className="flex flex-wrap gap-1">
                        {tx.type === 'income' && tx.incomeStatus === 'expected' && (
                          <Badge variant="warning">Expected</Badge>
                        )}
                        {tx.type === 'expense' && tx.essentiality && (
                          <Badge variant={tx.essentiality === 'essential' ? 'neutral' : 'accent'}>
                            {tx.essentiality}
                          </Badge>
                        )}
                        {tx.isRecurring && <Badge variant="accent">{tx.recurrenceRule}</Badge>}
                      </div>
                    </td>
                    <td
                      className={`py-2.5 pr-3 text-right font-mono-num font-semibold whitespace-nowrap ${
                        tx.type === 'income'
                          ? 'text-[var(--success)]'
                          : tx.type === 'expense'
                            ? 'text-[var(--danger)]'
                            : 'text-[var(--accent)]'
                      }`}
                    >
                      {tx.type === 'income' ? '+' : tx.type === 'expense' ? '-' : ''}
                      {formatMoney(tx.amountMinor, prefs.currency)}
                    </td>
                    <td className="py-2.5 text-right whitespace-nowrap">
                      <button
                        type="button"
                        onClick={() => openEditModal(tx)}
                        aria-label={`Edit ${tx.description}`}
                        className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)] cursor-pointer"
                      >
                        <Pencil className="h-3.5 w-3.5" />
                      </button>
                      <button
                        type="button"
                        onClick={() => handleDelete(tx.id)}
                        aria-label={`Delete ${tx.description}`}
                        className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--danger-soft)] hover:text-[var(--danger)] cursor-pointer ml-1"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </Card>

      {/* Monthly Salary History */}
      {salaryHistory.length > 0 && (
        <Card>
          <CardHeader
            title="Salary History"
            subtitle="Recorded monthly salary entries and received vs expected status"
          />
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            {salaryHistory.slice(0, 6).map((s) => (
              <div
                key={s.id}
                className="flex items-center justify-between rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3 text-xs"
              >
                <div>
                  <div className="font-medium text-[var(--text-primary)]">{s.date}</div>
                  <div className="text-[11px] text-[var(--text-muted)]">{s.description}</div>
                </div>
                <div className="text-right">
                  <div className="font-mono-num font-semibold text-[var(--success)]">
                    {formatMoney(s.amountMinor, prefs.currency)}
                  </div>
                  <Badge variant={s.incomeStatus === 'expected' ? 'warning' : 'success'}>
                    {s.incomeStatus ?? 'received'}
                  </Badge>
                </div>
              </div>
            ))}
          </div>
        </Card>
      )}

      {/* Add / Edit Transaction Modal */}
      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? 'Edit Transaction' : 'Record Transaction'}
      >
        <form onSubmit={handleSave} className="space-y-4">
          <div className="grid grid-cols-3 gap-2">
            {(['expense', 'income', 'transfer'] as const).map((t) => (
              <button
                key={t}
                type="button"
                onClick={() => setTxType(t)}
                className={`rounded-lg py-2 text-xs font-medium capitalize border cursor-pointer ${
                  txType === t
                    ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                    : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)] text-[var(--text-secondary)]'
                }`}
              >
                {t}
              </button>
            ))}
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={`Amount (${prefs.currency})`}>
              <Input
                type="number"
                step="0.01"
                min="0.01"
                required
                placeholder="0.00"
                value={amountMajor}
                onChange={(e) => setAmountMajor(e.target.value)}
              />
            </Field>
            <Field label="Date">
              <Input type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
            </Field>
          </div>

          <Field label="Description">
            <Input
              required
              placeholder="e.g. Monthly Rent, Grocery Run, Salary"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label={txType === 'transfer' ? 'From Account' : 'Account'}>
              <Select value={accountId} onChange={(e) => setAccountId(e.target.value)}>
                {activeAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
              </Select>
            </Field>

            {txType === 'transfer' ? (
              <Field label="To Account">
                <Select value={toAccountId} onChange={(e) => setToAccountId(e.target.value)}>
                  {activeAccounts.map((a) => (
                    <option key={a.id} value={a.id}>
                      {a.name}
                    </option>
                  ))}
                </Select>
              </Field>
            ) : (
              <Field label="Category">
                <Select value={category} onChange={(e) => setCategory(e.target.value)}>
                  {txType === 'income'
                    ? ['Salary', 'Freelance', 'Side Business', 'Bonus', 'Other'].map((c) => (
                        <option key={c} value={c}>
                          {c}
                        </option>
                      ))
                    : allCategories.map((c) => (
                        <option key={c} value={c}>
                          {c}
                        </option>
                      ))}
                </Select>
              </Field>
            )}
          </div>

          {txType === 'expense' && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <Field label="Or New Custom Category">
                <Input
                  placeholder="Optional custom category"
                  value={newCategoryInput}
                  onChange={(e) => setNewCategoryInput(e.target.value)}
                />
              </Field>
              <Field label="Essentiality">
                <Select
                  value={essentiality}
                  onChange={(e) => setEssentiality(e.target.value as Essentiality)}
                >
                  <option value="essential">Essential</option>
                  <option value="discretionary">Discretionary</option>
                </Select>
              </Field>
            </div>
          )}

          {txType === 'income' && (
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              <Field label="Income Source">
                <Select
                  value={incomeSource}
                  onChange={(e) => setIncomeSource(e.target.value as IncomeSource)}
                >
                  <option value="salary">Salary</option>
                  <option value="freelance">Freelance</option>
                  <option value="side_business">Side Business</option>
                  <option value="bonus">Bonus</option>
                  <option value="other">Other</option>
                </Select>
              </Field>
              <Field label="Status">
                <Select
                  value={incomeStatus}
                  onChange={(e) => setIncomeStatus(e.target.value as IncomeStatus)}
                >
                  <option value="received">Received</option>
                  <option value="expected">Expected (Upcoming)</option>
                </Select>
              </Field>
              <Field label="Expected Amount (Opt.)">
                <Input
                  type="number"
                  step="0.01"
                  value={expectedAmountMajor}
                  onChange={(e) => setExpectedAmountMajor(e.target.value)}
                />
              </Field>
            </div>
          )}

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Recurrence">
              <Select
                value={recurrenceRule}
                onChange={(e) => setRecurrenceRule(e.target.value as RecurrenceRule)}
              >
                <option value="none">One-time</option>
                <option value="monthly">Monthly Recurring</option>
                <option value="weekly">Weekly Recurring</option>
                <option value="yearly">Yearly Recurring</option>
              </Select>
            </Field>
            <Field label="Notes (Optional)">
              <Input
                placeholder="Additional details"
                value={notes}
                onChange={(e) => setNotes(e.target.value)}
              />
            </Field>
          </div>

          {formError && <p className="text-xs text-[var(--danger)]">{formError}</p>}

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">{editing ? 'Update Transaction' : 'Save Transaction'}</Button>
          </div>
        </form>
      </Modal>

      {/* CSV Import Modal */}
      <Modal
        open={importOpen}
        onClose={() => setImportOpen(false)}
        title="Import Transactions from CSV"
        description="Required columns: Date (YYYY-MM-DD), Description, Amount. Optional: Type, Category, Essentiality, Notes."
        maxWidthClass="max-w-2xl"
      >
        <div className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Target Account">
              <Select
                value={importAccountId}
                onChange={(e) => setImportAccountId(e.target.value)}
              >
                {activeAccounts.map((a) => (
                  <option key={a.id} value={a.id}>
                    {a.name}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Upload CSV File">
              <Input type="file" accept=".csv,text/csv" onChange={handleCsvFile} />
            </Field>
          </div>

          <Field label="Or Paste CSV Content">
            <Textarea
              placeholder="Date,Type,Description,Category,Amount,Essentiality&#10;2026-12-01,expense,Coffee,Dining & Coffee,240,discretionary"
              value={csvText}
              onChange={(e) => setCsvText(e.target.value)}
              className="font-mono text-xs min-h-[120px]"
            />
          </Field>

          {csvText.trim() && (
            <div className="rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3 text-xs space-y-1">
              <div className="font-medium text-[var(--text-primary)]">
                Validation Preview: {parsedCsv.validRows.length} valid row(s),{' '}
                {parsedCsv.errors.length} error(s)
              </div>
              {parsedCsv.errors.slice(0, 4).map((err, i) => (
                <div key={i} className="text-[var(--danger)]">
                  {err}
                </div>
              ))}
            </div>
          )}

          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setImportOpen(false)}>
              Cancel
            </Button>
            <Button disabled={parsedCsv.validRows.length === 0} onClick={handleImportCsv}>
              Import {parsedCsv.validRows.length} Rows
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  );
}
