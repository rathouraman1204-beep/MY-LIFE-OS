import { useMemo, useState } from 'react';
import { RotateCcw, SlidersHorizontal } from 'lucide-react';
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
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
  Field,
  Input,
  KpiCard,
  PageHeader,
  Select,
} from '@/components/ui';
import { useAccounts, useLoans, usePreferences, useTransactions } from '@/db/hooks';
import { currentMonthIso } from '@/lib/dates';
import {
  computeAccountBalances,
  computeMonthlyCashFlow,
  runWhatIfSimulation,
} from '@/lib/financeMath';
import { formatMoney, parseToMinor, sumMinor } from '@/lib/money';

export default function SimulatorPage() {
  const prefs = usePreferences();
  const accounts = useAccounts();
  const transactions = useTransactions();
  const loans = useLoans();

  const currentMonth = currentMonthIso(prefs.timezone);
  const currentFlow = useMemo(
    () => computeMonthlyCashFlow(transactions, currentMonth),
    [transactions, currentMonth],
  );

  const startingLiquidBalanceMinor = useMemo(() => {
    const balances = computeAccountBalances(
      accounts.filter((a) => !a.isArchived && a.type !== 'credit'),
      transactions,
    );
    return sumMinor(balances.map((b) => Math.max(0, b.balanceMinor)));
  }, [accounts, transactions]);

  const baselineEmiMinor = useMemo(
    () =>
      sumMinor(
        loans
          .filter((l) => l.totalInstallments === undefined || l.paidInstallments < l.totalInstallments)
          .map((l) => l.emiMinor),
      ),
    [loans],
  );

  const [monthsHorizon, setMonthsHorizon] = useState(24);
  const [incomeDeltaMajor, setIncomeDeltaMajor] = useState('0');
  const [essentialDeltaPct, setEssentialDeltaPct] = useState(0);
  const [discretionaryDeltaPct, setDiscretionaryDeltaPct] = useState(0);
  const [extraSavingsMajor, setExtraSavingsMajor] = useState('0');
  const [extraEmiMajor, setExtraEmiMajor] = useState('0');

  const result = useMemo(
    () =>
      runWhatIfSimulation(
        {
          monthsHorizon,
          baselineIncomeMinor: currentFlow.incomeMinor,
          baselineEssentialMinor: currentFlow.essentialExpenseMinor,
          baselineDiscretionaryMinor: currentFlow.discretionaryExpenseMinor,
          baselineEmiMinor,
          startingLiquidBalanceMinor,
          incomeDeltaMinor: parseToMinor(incomeDeltaMajor),
          essentialDeltaPercent: essentialDeltaPct,
          discretionaryDeltaPercent: discretionaryDeltaPct,
          extraSavingsMinor: parseToMinor(extraSavingsMajor),
          extraEmiMinor: parseToMinor(extraEmiMajor),
        },
        currentMonth,
      ),
    [
      monthsHorizon,
      currentFlow,
      baselineEmiMinor,
      startingLiquidBalanceMinor,
      incomeDeltaMajor,
      essentialDeltaPct,
      discretionaryDeltaPct,
      extraSavingsMajor,
      extraEmiMajor,
      currentMonth,
    ],
  );

  const chartData = useMemo(
    () =>
      result.points.map((pt) => ({
        month: pt.monthLabel,
        Baseline: Math.round(pt.baselineNetWorthMinor / 100),
        Simulated: Math.round(pt.simulatedNetWorthMinor / 100),
      })),
    [result],
  );

  const finalPoint = result.points[result.points.length - 1];
  const resetControls = () => {
    setIncomeDeltaMajor('0');
    setEssentialDeltaPct(0);
    setDiscretionaryDeltaPct(0);
    setExtraSavingsMajor('0');
    setExtraEmiMajor('0');
  };

  return (
    <div>
      <PageHeader
        title="What-If Financial Simulator"
        subtitle="Explore salary changes, expense cuts, and extra EMI prepayments safely—without modifying any stored records."
        actions={
          <>
            <Badge variant="accent">Read-Only Sandbox</Badge>
            <Button size="sm" variant="secondary" onClick={resetControls}>
              <RotateCcw className="h-3.5 w-3.5" /> Reset Variables
            </Button>
          </>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-4 gap-4 mb-6">
        <KpiCard
          label="Baseline Monthly Surplus"
          value={formatMoney(result.baselineMonthlySurplusMinor, prefs.currency, { showSign: true })}
          subtext={`From ${currentMonth} ledger + EMIs`}
        />
        <KpiCard
          label="Simulated Monthly Surplus"
          value={formatMoney(result.simulatedMonthlySurplusMinor, prefs.currency, { showSign: true })}
          tone={result.simulatedMonthlySurplusMinor >= 0 ? 'success' : 'danger'}
          subtext="Projected monthly net"
        />
        <KpiCard
          label={`Projected Liquid (${monthsHorizon}m)`}
          value={formatMoney(finalPoint?.simulatedNetWorthMinor ?? 0, prefs.currency)}
          subtext={`Baseline: ${formatMoney(finalPoint?.baselineNetWorthMinor ?? 0, prefs.currency)}`}
          tone="accent"
        />
        <KpiCard
          label="Emergency Runway"
          value={
            result.emergencyRunwayMonths !== null ? `${result.emergencyRunwayMonths} mo` : 'N/A'
          }
          subtext="Starting liquid / simulated core expenses"
        />
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        <Card>
          <CardHeader
            title="Simulation Controls"
            subtitle="Adjust monthly variables"
            action={<SlidersHorizontal className="h-4 w-4 text-[var(--accent)]" />}
          />
          <div className="space-y-4">
            <Field label="Projection Horizon">
              <Select
                value={String(monthsHorizon)}
                onChange={(e) => setMonthsHorizon(Number(e.target.value))}
              >
                <option value="12">12 Months (1 Year)</option>
                <option value="24">24 Months (2 Years)</option>
                <option value="36">36 Months (3 Years)</option>
                <option value="60">60 Months (5 Years)</option>
              </Select>
            </Field>

            <Field
              label={`Monthly Income Change (${prefs.currency})`}
              hint={`Baseline received income: ${formatMoney(currentFlow.incomeMinor, prefs.currency)}`}
            >
              <Input
                type="number"
                step="500"
                value={incomeDeltaMajor}
                onChange={(e) => setIncomeDeltaMajor(e.target.value)}
              />
            </Field>

            <div>
              <div className="flex justify-between text-xs mb-1">
                <span className="text-[var(--text-secondary)]">Essential Expenses Adjustment</span>
                <span className="font-mono-num">{essentialDeltaPct > 0 ? `+${essentialDeltaPct}%` : `${essentialDeltaPct}%`}</span>
              </div>
              <input
                type="range"
                min={-40}
                max={40}
                step={5}
                value={essentialDeltaPct}
                onChange={(e) => setEssentialDeltaPct(Number(e.target.value))}
                className="w-full accent-[var(--accent)]"
              />
            </div>

            <div>
              <div className="flex justify-between text-xs mb-1">
                <span className="text-[var(--text-secondary)]">Discretionary Spending Adjustment</span>
                <span className="font-mono-num">{discretionaryDeltaPct > 0 ? `+${discretionaryDeltaPct}%` : `${discretionaryDeltaPct}%`}</span>
              </div>
              <input
                type="range"
                min={-80}
                max={80}
                step={5}
                value={discretionaryDeltaPct}
                onChange={(e) => setDiscretionaryDeltaPct(Number(e.target.value))}
                className="w-full accent-[var(--accent)]"
              />
            </div>

            <Field label={`Additional Monthly Savings Boost (${prefs.currency})`}>
              <Input
                type="number"
                min="0"
                step="500"
                value={extraSavingsMajor}
                onChange={(e) => setExtraSavingsMajor(e.target.value)}
              />
            </Field>

            <Field label={`Extra Monthly EMI Prepayment (${prefs.currency})`}>
              <Input
                type="number"
                min="0"
                step="500"
                value={extraEmiMajor}
                onChange={(e) => setExtraEmiMajor(e.target.value)}
              />
            </Field>
          </div>
        </Card>

        <Card className="lg:col-span-2">
          <CardHeader
            title="Baseline vs. Simulated Wealth Trajectory"
            subtitle={`Cumulative liquid balance over ${monthsHorizon} months`}
          />
          <div className="h-80 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart data={chartData}>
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
                  dataKey="Baseline"
                  stroke="#9CA3AF"
                  strokeDasharray="5 5"
                  strokeWidth={2}
                  dot={false}
                />
                <Line
                  type="monotone"
                  dataKey="Simulated"
                  stroke="var(--accent)"
                  strokeWidth={2.5}
                  dot={false}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </Card>
      </div>
    </div>
  );
}
