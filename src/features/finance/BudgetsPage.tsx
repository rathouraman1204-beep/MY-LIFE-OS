import React, { useMemo, useState } from 'react';
import { AlertTriangle, Layers, Plus, Trash2 } from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Legend,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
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
  ProgressBar,
  Select,
} from '@/components/ui';
import { db } from '@/db/database';
import { useBudgets, usePreferences, useTransactions } from '@/db/hooks';
import { addMonthsIso, currentMonthIso, daysRemainingInMonth, todayIso } from '@/lib/dates';
import { computeBudgetStatuses, computeMonthlyCashFlow } from '@/lib/financeMath';
import { formatMoney, parseToMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { budgetSchema } from '@/types/schemas';

export default function BudgetsPage() {
  const prefs = usePreferences();
  const budgets = useBudgets();
  const transactions = useTransactions();
  const pushToast = useAppStore((s) => s.pushToast);

  const today = todayIso(prefs.timezone);
  const [selectedMonth, setSelectedMonth] = useState(currentMonthIso(prefs.timezone));
  const [modalOpen, setModalOpen] = useState(false);
  const [category, setCategory] = useState('__TOTAL__');
  const [limitMajor, setLimitMajor] = useState('');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState('');

  const statuses = useMemo(
    () => computeBudgetStatuses(budgets, transactions, selectedMonth, today),
    [budgets, transactions, selectedMonth, today],
  );

  const overall = statuses.find((s) => s.budget.category === '__TOTAL__');
  const categoryBudgets = statuses.filter((s) => s.budget.category !== '__TOTAL__');

  const currentFlow = useMemo(
    () => computeMonthlyCashFlow(transactions, selectedMonth),
    [transactions, selectedMonth],
  );
  const prevMonth = addMonthsIso(selectedMonth, -1);
  const prevFlow = useMemo(
    () => computeMonthlyCashFlow(transactions, prevMonth),
    [transactions, prevMonth],
  );

  const remainingDays = daysRemainingInMonth(today, selectedMonth);

  const chartData = useMemo(
    () =>
      categoryBudgets.map((b) => ({
        category: b.budget.category,
        Planned: Math.round(b.budget.limitMinor / 100),
        Actual: Math.round(b.spentMinor / 100),
      })),
    [categoryBudgets],
  );

  const handleSaveBudget = async (e: React.FormEvent) => {
    e.preventDefault();
    const existing = budgets.find(
      (b) => b.month === selectedMonth && b.category === category,
    );
    const now = new Date().toISOString();
    const payload = {
      id: existing?.id ?? generateId(),
      month: selectedMonth,
      category,
      limitMinor: parseToMinor(limitMajor),
      notes: notes.trim() || undefined,
      createdAt: existing?.createdAt ?? now,
      updatedAt: now,
    };

    const parsed = budgetSchema.safeParse(payload);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? 'Invalid budget.');
      return;
    }

    await db.budgets.put(parsed.data);
    setModalOpen(false);
    setLimitMajor('');
    setNotes('');
    setError('');
    pushToast({ title: 'Budget saved', variant: 'success' });
  };

  const handleDelete = async (id: string) => {
    await db.budgets.delete(id);
    pushToast({ title: 'Budget removed', variant: 'default' });
  };

  const overspentCount = statuses.filter((s) => s.isOverspent).length;

  return (
    <div>
      <PageHeader
        title="Budget Management"
        subtitle="Plan monthly limits, track category utilization, and calculate safe daily allowances."
        actions={
          <>
            <Input
              type="month"
              value={selectedMonth}
              onChange={(e) => setSelectedMonth(e.target.value)}
              className="w-40"
            />
            <Button
              size="sm"
              onClick={() => {
                setCategory('__TOTAL__');
                setLimitMajor('');
                setError('');
                setModalOpen(true);
              }}
            >
              <Plus className="h-3.5 w-3.5" /> Set Budget
            </Button>
          </>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-4 mb-6">
        <KpiCard
          label="Monthly Spending Cap"
          value={overall ? formatMoney(overall.budget.limitMinor, prefs.currency) : 'Not set'}
          subtext={overall ? `Spent: ${formatMoney(overall.spentMinor, prefs.currency)}` : 'Set overall limit'}
        />
        <KpiCard
          label="Remaining Allowance"
          value={overall ? formatMoney(overall.remainingMinor, prefs.currency) : '—'}
          tone={overall?.isOverspent ? 'danger' : 'success'}
          subtext={`${remainingDays} day(s) left in ${selectedMonth}`}
        />
        <KpiCard
          label="Daily Safe Spend"
          value={overall ? formatMoney(overall.dailyAllowanceMinor, prefs.currency) : '—'}
          subtext="Remaining allowance / remaining days"
          tone="accent"
        />
        <KpiCard
          label="Month-over-Month Spend"
          value={formatMoney(currentFlow.expenseMinor, prefs.currency)}
          subtext={`Previous (${prevMonth}): ${formatMoney(prevFlow.expenseMinor, prefs.currency)}`}
          tone={overspentCount > 0 ? 'warning' : 'neutral'}
        />
      </div>

      {overspentCount > 0 && (
        <div className="mb-5 flex items-center gap-3 rounded-xl border border-[var(--danger)]/40 bg-[var(--danger-soft)] px-4 py-3 text-xs text-[var(--danger)]">
          <AlertTriangle className="h-4 w-4 shrink-0" />
          <span>
            <strong>Overspending Alert:</strong> {overspentCount} budget{overspentCount > 1 ? 's have' : ' has'} exceeded the planned limit for {selectedMonth}.
          </span>
        </div>
      )}

      {statuses.length === 0 ? (
        <EmptyState
          icon={<Layers className="h-5 w-5" />}
          title={`No budgets planned for ${selectedMonth}`}
          description="Set an overall monthly spending cap and category budgets to monitor daily allowance."
          action={<Button onClick={() => setModalOpen(true)}>Create Monthly Budget</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
          <Card>
            <CardHeader
              title="Planned vs. Actual Breakdown"
              subtitle={`Active budgets for ${selectedMonth}`}
            />
            <div className="space-y-4">
              {statuses.map((st) => {
                const label =
                  st.budget.category === '__TOTAL__'
                    ? 'Overall Monthly Cap'
                    : st.budget.category;
                return (
                  <div
                    key={st.budget.id}
                    className="rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3.5 space-y-2"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-semibold text-[var(--text-primary)]">
                          {label}
                        </span>
                        {st.isOverspent && <Badge variant="danger">Overspent</Badge>}
                      </div>
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-mono-num text-[var(--text-secondary)]">
                          {formatMoney(st.spentMinor, prefs.currency)} /{' '}
                          {formatMoney(st.budget.limitMinor, prefs.currency)}
                        </span>
                        <button
                          type="button"
                          onClick={() => handleDelete(st.budget.id)}
                          className="text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                          aria-label={`Delete ${label} budget`}
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      </div>
                    </div>
                    <ProgressBar
                      value={st.utilizationPercent}
                      color={
                        st.isOverspent
                          ? 'var(--danger)'
                          : st.utilizationPercent >= 80
                            ? 'var(--warning)'
                            : 'var(--success)'
                      }
                    />
                    <div className="flex justify-between text-[11px] text-[var(--text-muted)]">
                      <span>{st.utilizationPercent}% utilized</span>
                      <span>
                        {st.remainingMinor >= 0
                          ? `${formatMoney(st.remainingMinor, prefs.currency)} remaining (${formatMoney(st.dailyAllowanceMinor, prefs.currency)}/day)`
                          : `Over by ${formatMoney(Math.abs(st.remainingMinor), prefs.currency)}`}
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>
          </Card>

          <Card>
            <CardHeader
              title="Category Comparison"
              subtitle="Planned budget limit vs actual category expenses"
            />
            {chartData.length === 0 ? (
              <div className="py-12 text-center text-xs text-[var(--text-muted)]">
                Add category-specific budgets to compare planned vs actual spending visually.
              </div>
            ) : (
              <div className="h-72 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={chartData}>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                    <XAxis dataKey="category" tick={{ fill: 'var(--text-muted)', fontSize: 11 }} />
                    <YAxis tick={{ fill: 'var(--text-muted)', fontSize: 11 }} />
                    <Tooltip
                      contentStyle={{
                        backgroundColor: 'var(--bg-surface)',
                        border: '1px solid var(--border-strong)',
                        borderRadius: '8px',
                        fontSize: '12px',
                      }}
                    />
                    <Legend wrapperStyle={{ fontSize: '12px' }} />
                    <Bar dataKey="Planned" fill="var(--accent)" radius={[4, 4, 0, 0]} />
                    <Bar dataKey="Actual" fill="var(--warning)" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            )}
          </Card>
        </div>
      )}

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={`Set Budget for ${selectedMonth}`}
      >
        <form onSubmit={handleSaveBudget} className="space-y-4">
          <Field label="Scope / Category">
            <Select value={category} onChange={(e) => setCategory(e.target.value)}>
              <option value="__TOTAL__">Overall Monthly Budget</option>
              {prefs.customExpenseCategories.map((c) => (
                <option key={c} value={c}>
                  {c}
                </option>
              ))}
            </Select>
          </Field>

          <Field label={`Monthly Limit (${prefs.currency})`}>
            <Input
              type="number"
              min="1"
              step="0.01"
              required
              placeholder="e.g. 25000"
              value={limitMajor}
              onChange={(e) => setLimitMajor(e.target.value)}
            />
          </Field>

          <Field label="Notes (Optional)">
            <Input
              placeholder="Budget goal or reminder"
              value={notes}
              onChange={(e) => setNotes(e.target.value)}
            />
          </Field>

          {error && <p className="text-xs text-[var(--danger)]">{error}</p>}

          <div className="flex justify-end gap-2 pt-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Budget</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
