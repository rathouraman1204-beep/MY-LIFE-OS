import { useMemo } from 'react';
import { Link, useNavigate } from 'react-router-dom';
import { ArrowRight, CreditCard, Landmark, PiggyBank, Plus, TrendingUp, Wallet } from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  EmptyState,
  KpiCard,
  PageHeader,
  ProgressBar,
} from '@/components/ui';
import {
  useAccounts,
  useBudgets,
  useLoans,
  usePreferences,
  useSavingsGoals,
  useTransactions,
} from '@/db/hooks';
import { currentMonthIso, formatMonthLabel, todayIso } from '@/lib/dates';
import {
  analyzeSavingsGoal,
  computeAccountBalances,
  computeBudgetStatuses,
  computeMonthlyCashFlow,
} from '@/lib/financeMath';
import { formatMoney, sumMinor } from '@/lib/money';

export default function FinancialOverviewPage() {
  const prefs = usePreferences();
  const navigate = useNavigate();
  const accounts = useAccounts();
  const transactions = useTransactions();
  const budgets = useBudgets();
  const loans = useLoans();
  const savingsGoals = useSavingsGoals();

  const today = todayIso(prefs.timezone);
  const month = currentMonthIso(prefs.timezone);

  const activeBalances = useMemo(
    () => computeAccountBalances(accounts.filter((a) => !a.isArchived), transactions),
    [accounts, transactions],
  );
  const totalLiquidityMinor = useMemo(
    () => sumMinor(activeBalances.map((b) => b.balanceMinor)),
    [activeBalances],
  );
  const cashFlow = useMemo(
    () => computeMonthlyCashFlow(transactions, month),
    [transactions, month],
  );
  const totalBudget = useMemo(
    () =>
      computeBudgetStatuses(budgets, transactions, month, today).find(
        (b) => b.budget.category === '__TOTAL__',
      ),
    [budgets, transactions, month, today],
  );
  const monthlyEmiMinor = useMemo(
    () =>
      sumMinor(
        loans
          .filter((l) => l.totalInstallments === undefined || l.paidInstallments < l.totalInstallments)
          .map((l) => l.emiMinor),
      ),
    [loans],
  );
  const savingsProj = useMemo(
    () => savingsGoals.map((g) => analyzeSavingsGoal(g, today)),
    [savingsGoals, today],
  );

  return (
    <div>
      <PageHeader
        title="Money overview"
        subtitle={formatMonthLabel(month)}
        actions={
          <>
            <Button size="sm" variant="secondary" onClick={() => navigate('/finance/transactions')}>
              View transactions
            </Button>
            <Button size="sm" onClick={() => navigate('/finance/quick-expense')}>
              <Plus className="h-3.5 w-3.5" /> Quick Expense
            </Button>
          </>
        }
      />

      <div className="mb-6 grid grid-cols-2 gap-3 sm:gap-4 xl:grid-cols-[1.5fr_1fr_1fr_1fr]">
        <section aria-label="Total account balance" className="col-span-2 min-w-0 rounded-[1.35rem] border border-[var(--border-subtle)] bg-[var(--tile-expense)] p-5 text-[var(--tile-expense-ink)] xl:col-span-1">
          <div className="flex items-center gap-2 text-sm font-extrabold"><Wallet size={17} /> Total balance</div>
          <div className="mt-2 break-words text-[2rem] font-extrabold tracking-[-0.04em] tabular-nums">{formatMoney(totalLiquidityMinor, prefs.currency)}</div>
          <Link to="/finance/accounts" className="inline-flex min-h-9 items-center gap-1 text-xs font-extrabold hover:underline">
            {activeBalances.length} {activeBalances.length === 1 ? 'account' : 'accounts'} <ArrowRight size={14} />
          </Link>
        </section>
        <KpiCard
          label="Monthly Income"
          value={formatMoney(cashFlow.incomeMinor, prefs.currency)}
          subtext={
            cashFlow.expectedIncomeMinor > 0
              ? `+${formatMoney(cashFlow.expectedIncomeMinor, prefs.currency)} expected`
              : 'Received this month'
          }
          tone="success"
          icon={<TrendingUp className="h-4 w-4" />}
        />
        <KpiCard
          label="Monthly Expenses"
          value={formatMoney(cashFlow.expenseMinor, prefs.currency)}
          subtext={
            cashFlow.savingsRate !== null
              ? `Savings rate: ${cashFlow.savingsRate}%`
              : 'Excluding internal transfers'
          }
          tone="danger"
        />
        <KpiCard
          label="Monthly EMI Commitments"
          value={formatMoney(monthlyEmiMinor, prefs.currency)}
          subtext={`${loans.length} active debt records`}
          icon={<CreditCard className="h-4 w-4" />}
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        <Card className="lg:col-span-2">
          <CardHeader
            title="Account Balances"
            subtitle="Live calculated balances excluding transfers from spending"
            action={
              <Button size="sm" variant="ghost" onClick={() => navigate('/finance/accounts')}>
                Manage <ArrowRight className="h-3.5 w-3.5" />
              </Button>
            }
          />
          {activeBalances.length === 0 ? (
            <EmptyState
              icon={<Landmark className="h-5 w-5" />}
              title="No accounts yet"
              description="Add your bank, cash, or savings accounts to begin."
              action={<Button onClick={() => navigate('/finance/accounts')}>Add Account</Button>}
            />
          ) : (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              {activeBalances.map(({ account, balanceMinor }) => (
                <div
                  key={account.id}
                  className="flex items-center justify-between rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3.5"
                >
                  <div>
                    <div className="text-xs font-semibold text-[var(--text-primary)]">
                      {account.name}
                    </div>
                    <div className="text-[11px] text-[var(--text-muted)] capitalize">
                      {account.type}
                    </div>
                  </div>
                  <div className="font-mono-num text-sm font-semibold">
                    {formatMoney(balanceMinor, prefs.currency)}
                  </div>
                </div>
              ))}
            </div>
          )}
        </Card>

        <Card>
          <CardHeader
            title="Monthly Budget & Savings"
            subtitle={month}
            action={
              <Button size="sm" variant="ghost" onClick={() => navigate('/finance/budgets')}>
                Details
              </Button>
            }
          />
          <div className="space-y-4">
            {totalBudget ? (
              <div className="space-y-1.5">
                <div className="flex justify-between text-xs">
                  <span>Monthly Cap</span>
                  <span className="font-mono-num">{totalBudget.utilizationPercent}%</span>
                </div>
                <ProgressBar
                  value={totalBudget.utilizationPercent}
                  color={totalBudget.isOverspent ? 'var(--danger)' : 'var(--accent)'}
                />
                <div className="text-[11px] text-[var(--text-muted)]">
                  Safe daily allowance: {formatMoney(totalBudget.dailyAllowanceMinor, prefs.currency)}/day
                </div>
              </div>
            ) : (
              <p className="text-xs text-[var(--text-muted)]">No overall monthly budget configured.</p>
            )}

            <div className="border-t border-[var(--border-subtle)] pt-3 space-y-2.5">
              <div className="flex items-center justify-between text-xs font-medium">
                <span className="flex items-center gap-1.5">
                  <PiggyBank className="h-3.5 w-3.5 text-[var(--success)]" /> Savings Goals
                </span>
                <button
                  type="button"
                  onClick={() => navigate('/finance/savings')}
                  className="text-[var(--accent)] hover:underline cursor-pointer"
                >
                  View all
                </button>
              </div>
              {savingsProj.length === 0 ? (
                <p className="text-xs text-[var(--text-muted)]">No savings goals created yet.</p>
              ) : (
                savingsProj.slice(0, 3).map((p) => (
                  <div key={p.goal.id} className="space-y-1">
                    <div className="flex justify-between text-xs">
                      <span className="truncate">{p.goal.name}</span>
                      <span className="font-mono-num">{p.progressPercent}%</span>
                    </div>
                    <ProgressBar value={p.progressPercent} color="var(--success)" />
                  </div>
                ))
              )}
            </div>
          </div>
        </Card>
      </div>

      <Card className="mt-5">
        <CardHeader
          title="Recent Transactions"
          subtitle="Latest 8 recorded ledger entries"
          action={
            <Button size="sm" variant="ghost" onClick={() => navigate('/finance/transactions')}>
              Full Ledger <ArrowRight className="h-3.5 w-3.5" />
            </Button>
          }
        />
        {transactions.length === 0 ? (
          <p className="text-xs text-[var(--text-muted)]">No transactions recorded yet.</p>
        ) : (
          <div className="divide-y divide-[var(--border-subtle)]">
            {transactions.slice(0, 8).map((tx) => (
              <div key={tx.id} className="flex items-center justify-between py-2.5 text-xs gap-3">
                <div className="min-w-0">
                  <div className="font-medium text-[var(--text-primary)] truncate">
                    {tx.description}
                  </div>
                  <div className="text-[11px] text-[var(--text-muted)]">
                    {tx.date} · {tx.category}
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <Badge
                    variant={
                      tx.type === 'income'
                        ? 'success'
                        : tx.type === 'transfer'
                          ? 'accent'
                          : 'neutral'
                    }
                  >
                    {tx.type}
                  </Badge>
                  <span
                    className={`font-mono-num font-semibold ${
                      tx.type === 'income'
                        ? 'text-[var(--success)]'
                        : tx.type === 'expense'
                          ? 'text-[var(--danger)]'
                          : 'text-[var(--accent)]'
                    }`}
                  >
                    {tx.type === 'income' ? '+' : tx.type === 'expense' ? '-' : ''}
                    {formatMoney(tx.amountMinor, prefs.currency)}
                  </span>
                </div>
              </div>
            ))}
          </div>
        )}
      </Card>
    </div>
  );
}
