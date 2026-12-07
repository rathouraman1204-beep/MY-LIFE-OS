import { useMemo, useState } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  Pie,
  PieChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { BarChart3 } from 'lucide-react';
import {
  Badge,
  Card,
  CardHeader,
  EmptyState,
  KpiCard,
  PageHeader,
  Select,
} from '@/components/ui';
import { useAccounts, useLoans, usePreferences, useTransactions } from '@/db/hooks';
import { addMonthsIso, currentMonthIso } from '@/lib/dates';
import { computeAccountBalances, computeMonthlyCashFlow } from '@/lib/financeMath';
import { formatMoney, sumMinor } from '@/lib/money';

const CHART_COLORS = ['#6366F1', '#10B981', '#F59E0B', '#06B6D4', '#F43F5E', '#8B5CF6', '#EC4899'];

export default function FinancialAnalyticsPage() {
  const prefs = usePreferences();
  const accounts = useAccounts();
  const transactions = useTransactions();
  const loans = useLoans();

  const [monthsBack, setMonthsBack] = useState(6);
  const currentMonth = currentMonthIso(prefs.timezone);

  const monthlySeries = useMemo(() => {
    const arr = [];
    for (let i = monthsBack - 1; i >= 0; i--) {
      const m = addMonthsIso(currentMonth, -i);
      const flow = computeMonthlyCashFlow(transactions, m);
      arr.push({
        month: m,
        Income: Math.round(flow.incomeMinor / 100),
        Expenses: Math.round(flow.expenseMinor / 100),
        Surplus: Math.round(flow.surplusMinor / 100),
        savingsRate: flow.savingsRate ?? 0,
        raw: flow,
      });
    }
    return arr;
  }, [transactions, currentMonth, monthsBack]);

  const currentFlow = monthlySeries[monthlySeries.length - 1]?.raw;

  const categoryDistribution = useMemo(() => {
    const map = new Map<string, number>();
    for (const tx of transactions) {
      if (tx.type !== 'expense' || !tx.date.startsWith(currentMonth)) continue;
      map.set(tx.category, (map.get(tx.category) ?? 0) + tx.amountMinor);
    }
    return Array.from(map.entries())
      .map(([name, minor]) => ({ name, minor, major: Math.round(minor / 100) }))
      .sort((a, b) => b.minor - a.minor);
  }, [transactions, currentMonth]);

  const liquidBalanceMinor = useMemo(() => {
    const balances = computeAccountBalances(
      accounts.filter((a) => !a.isArchived && a.type !== 'credit'),
      transactions,
    );
    return sumMinor(balances.map((b) => Math.max(0, b.balanceMinor)));
  }, [accounts, transactions]);

  const monthlyEssentialBaselineMinor = useMemo(() => {
    const nonZeroMonths = monthlySeries.filter((m) => m.raw.essentialExpenseMinor > 0);
    if (nonZeroMonths.length === 0) return 0;
    return Math.round(
      sumMinor(nonZeroMonths.map((m) => m.raw.essentialExpenseMinor)) / nonZeroMonths.length,
    );
  }, [monthlySeries]);

  const emergencyCoverageMonths =
    monthlyEssentialBaselineMinor > 0
      ? Math.round((liquidBalanceMinor / monthlyEssentialBaselineMinor) * 10) / 10
      : null;

  const recurringCommitments = useMemo(
    () => transactions.filter((t) => t.isRecurring && t.type === 'expense'),
    [transactions],
  );
  const monthlyEmiTotal = useMemo(
    () => sumMinor(loans.map((l) => l.emiMinor)),
    [loans],
  );

  return (
    <div>
      <PageHeader
        title="Financial Analytics"
        subtitle="Cash flow history, savings rate, category distribution, and emergency runway."
        actions={
          <Select
            value={String(monthsBack)}
            onChange={(e) => setMonthsBack(Number(e.target.value))}
            className="w-40"
          >
            <option value="6">Last 6 months</option>
            <option value="12">Last 12 months</option>
          </Select>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-4 mb-6">
        <KpiCard
          label="Current Month Surplus"
          value={formatMoney(currentFlow?.surplusMinor ?? 0, prefs.currency, { showSign: true })}
          tone={(currentFlow?.surplusMinor ?? 0) >= 0 ? 'success' : 'danger'}
          subtext={currentMonth}
        />
        <KpiCard
          label="Savings Rate"
          value={
            currentFlow?.savingsRate !== null && currentFlow?.savingsRate !== undefined
              ? `${currentFlow.savingsRate}%`
              : 'N/A'
          }
          tone={(currentFlow?.savingsRate ?? 0) >= 20 ? 'success' : 'neutral'}
          subtext="Net surplus / received income"
        />
        <KpiCard
          label="Emergency Fund Coverage"
          value={emergencyCoverageMonths !== null ? `${emergencyCoverageMonths} mo` : 'N/A'}
          tone={
            emergencyCoverageMonths !== null &&
            emergencyCoverageMonths >= prefs.emergencyFundMonthsTarget
              ? 'success'
              : 'warning'
          }
          subtext={`Target: ${prefs.emergencyFundMonthsTarget} months essential spend`}
        />
        <KpiCard
          label="Monthly Commitments"
          value={formatMoney(
            sumMinor(recurringCommitments.map((r) => r.amountMinor)) + monthlyEmiTotal,
            prefs.currency,
          )}
          subtext={`${recurringCommitments.length} recurring expenses + ${loans.length} EMIs`}
        />
      </div>

      {transactions.length === 0 ? (
        <EmptyState
          icon={<BarChart3 className="h-5 w-5" />}
          title="Not enough financial data yet"
          description="Record income and expenses to unlock cash flow trends and category distributions."
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
          <Card>
            <CardHeader
              title="Income vs. Expenses Trend"
              subtitle={`Last ${monthsBack} months`}
            />
            <div className="h-72 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={monthlySeries}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                  <XAxis dataKey="month" tick={{ fill: 'var(--text-muted)', fontSize: 11 }} />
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
                  <Bar dataKey="Income" fill="#10B981" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="Expenses" fill="#EF4444" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </Card>

          <Card>
            <CardHeader
              title="Net Cash Flow & Savings Rate"
              subtitle="Monthly surplus trajectory"
            />
            <div className="h-72 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart data={monthlySeries}>
                  <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                  <XAxis dataKey="month" tick={{ fill: 'var(--text-muted)', fontSize: 11 }} />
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
                  <Line
                    type="monotone"
                    dataKey="Surplus"
                    stroke="var(--accent)"
                    strokeWidth={2}
                    dot={{ r: 3 }}
                  />
                </LineChart>
              </ResponsiveContainer>
            </div>
          </Card>

          <Card>
            <CardHeader
              title={`Category Distribution (${currentMonth})`}
              subtitle="Where expenses went this month"
            />
            {categoryDistribution.length === 0 ? (
              <p className="text-xs text-[var(--text-muted)] py-8 text-center">
                No expenses recorded for {currentMonth}.
              </p>
            ) : (
              <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 items-center">
                <div className="h-56 w-full">
                  <ResponsiveContainer width="100%" height="100%">
                    <PieChart>
                      <Pie
                        data={categoryDistribution}
                        dataKey="major"
                        nameKey="name"
                        innerRadius={45}
                        outerRadius={75}
                        paddingAngle={2}
                      >
                        {categoryDistribution.map((_, i) => (
                          <Cell key={i} fill={CHART_COLORS[i % CHART_COLORS.length]} />
                        ))}
                      </Pie>
                      <Tooltip
                        contentStyle={{
                          backgroundColor: 'var(--bg-surface)',
                          border: '1px solid var(--border-strong)',
                          borderRadius: '8px',
                          fontSize: '12px',
                        }}
                      />
                    </PieChart>
                  </ResponsiveContainer>
                </div>
                <div className="space-y-2">
                  {categoryDistribution.map((c, idx) => (
                    <div key={c.name} className="flex items-center justify-between text-xs gap-2">
                      <span className="flex items-center gap-2 truncate">
                        <span
                          className="h-2.5 w-2.5 rounded-full shrink-0"
                          style={{ backgroundColor: CHART_COLORS[idx % CHART_COLORS.length] }}
                        />
                        <span className="truncate">{c.name}</span>
                      </span>
                      <span className="font-mono-num font-medium shrink-0">
                        {formatMoney(c.minor, prefs.currency)}
                      </span>
                    </div>
                  ))}
                </div>
              </div>
            )}
          </Card>

          <Card>
            <CardHeader
              title="Essential vs. Discretionary & Recurring"
              subtitle={`Current month split (${currentMonth})`}
            />
            <div className="space-y-4">
              <div className="grid grid-cols-2 gap-3">
                <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                  <div className="text-[11px] text-[var(--text-muted)]">Essential</div>
                  <div className="mt-1 text-base font-semibold font-mono-num">
                    {formatMoney(currentFlow?.essentialExpenseMinor ?? 0, prefs.currency)}
                  </div>
                </div>
                <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                  <div className="text-[11px] text-[var(--text-muted)]">Discretionary</div>
                  <div className="mt-1 text-base font-semibold font-mono-num text-[var(--accent)]">
                    {formatMoney(currentFlow?.discretionaryExpenseMinor ?? 0, prefs.currency)}
                  </div>
                </div>
              </div>

              <div>
                <div className="text-xs font-semibold mb-2">Recurring Expense Obligations</div>
                {recurringCommitments.length === 0 ? (
                  <p className="text-xs text-[var(--text-muted)]">No recurring expenses marked.</p>
                ) : (
                  <ul className="space-y-1.5">
                    {recurringCommitments.slice(0, 5).map((r) => (
                      <li key={r.id} className="flex items-center justify-between text-xs">
                        <span className="truncate">{r.description}</span>
                        <div className="flex items-center gap-2 shrink-0">
                          <Badge variant="neutral">{r.recurrenceRule}</Badge>
                          <span className="font-mono-num">
                            {formatMoney(r.amountMinor, prefs.currency)}
                          </span>
                        </div>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            </div>
          </Card>
        </div>
      )}
    </div>
  );
}
