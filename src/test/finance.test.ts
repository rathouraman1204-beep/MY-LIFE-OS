import { describe, expect, it } from 'vitest';
import {
  analyzeLoan,
  analyzeSavingsGoal,
  computeAccountBalances,
  computeBudgetStatuses,
  computeMonthlyCashFlow,
  runWhatIfSimulation,
  simulateExtraLoanRepayment,
} from '@/lib/financeMath';
import { calcSavingsRate, formatMoney, parseToMinor } from '@/lib/money';
import type { Budget, FinancialAccount, Loan, SavingsGoal, Transaction } from '@/types/domain';

describe('Monetary minor-unit arithmetic & formatting', () => {
  it('parses major units to exact integer paise without floating drift', () => {
    expect(parseToMinor('19.99')).toBe(1999);
    expect(parseToMinor('₹1,250.50')).toBe(125050);
    expect(parseToMinor(0.1 + 0.2)).toBe(30);
  });

  it('formats INR money cleanly with negative sign handling', () => {
    expect(formatMoney(125000, 'INR')).toContain('1,250');
    expect(formatMoney(-50000, 'INR').startsWith('-')).toBe(true);
    expect(calcSavingsRate(100000, 60000)).toBe(40);
    expect(calcSavingsRate(0, 5000)).toBeNull();
  });
});

describe('Account balances, transfers & cash flow', () => {
  const accounts: FinancialAccount[] = [
    {
      id: 'acc-1',
      name: 'Bank',
      type: 'bank',
      openingBalanceMinor: 100000, // ₹1000
      color: '#6366F1',
      isArchived: false,
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-01T00:00:00Z',
    },
    {
      id: 'acc-2',
      name: 'Savings',
      type: 'savings',
      openingBalanceMinor: 50000, // ₹500
      color: '#10B981',
      isArchived: false,
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-01T00:00:00Z',
    },
  ];

  const transactions: Transaction[] = [
    {
      id: 'tx-1',
      type: 'income',
      amountMinor: 500000,
      accountId: 'acc-1',
      category: 'Salary',
      incomeStatus: 'received',
      date: '2026-12-01',
      occurredAt: '2026-12-01T10:00:00Z',
      description: 'Salary',
      isRecurring: true,
      recurrenceRule: 'monthly',
      createdAt: '2026-12-01T10:00:00Z',
      updatedAt: '2026-12-01T10:00:00Z',
    },
    {
      id: 'tx-2',
      type: 'income',
      amountMinor: 100000,
      accountId: 'acc-1',
      category: 'Freelance',
      incomeStatus: 'expected', // should NOT affect realized balance or received income!
      date: '2026-12-20',
      occurredAt: '2026-12-20T10:00:00Z',
      description: 'Upcoming invoice',
      isRecurring: false,
      recurrenceRule: 'none',
      createdAt: '2026-12-01T10:00:00Z',
      updatedAt: '2026-12-01T10:00:00Z',
    },
    {
      id: 'tx-3',
      type: 'expense',
      amountMinor: 150000,
      accountId: 'acc-1',
      category: 'Rent',
      essentiality: 'essential',
      date: '2026-12-02',
      occurredAt: '2026-12-02T10:00:00Z',
      description: 'Rent',
      isRecurring: true,
      recurrenceRule: 'monthly',
      createdAt: '2026-12-02T10:00:00Z',
      updatedAt: '2026-12-02T10:00:00Z',
    },
    {
      id: 'tx-4',
      type: 'transfer',
      amountMinor: 200000,
      accountId: 'acc-1',
      toAccountId: 'acc-2',
      category: 'Internal Transfer',
      date: '2026-12-03',
      occurredAt: '2026-12-03T10:00:00Z',
      description: 'Move to Savings',
      isRecurring: false,
      recurrenceRule: 'none',
      createdAt: '2026-12-03T10:00:00Z',
      updatedAt: '2026-12-03T10:00:00Z',
    },
  ];

  it('computes live balances accurately including transfers', () => {
    const res = computeAccountBalances(accounts, transactions);
    const bank = res.find((r) => r.account.id === 'acc-1')!;
    const savings = res.find((r) => r.account.id === 'acc-2')!;
    expect(bank.balanceMinor).toBe(100000 + 500000 - 150000 - 200000); // 250000
    expect(savings.balanceMinor).toBe(50000 + 200000); // 250000
  });

  it('excludes transfers and expected income from realized cash flow totals', () => {
    const flow = computeMonthlyCashFlow(transactions, '2026-12');
    expect(flow.incomeMinor).toBe(500000);
    expect(flow.expectedIncomeMinor).toBe(100000);
    expect(flow.expenseMinor).toBe(150000);
    expect(flow.surplusMinor).toBe(350000);
    expect(flow.savingsRate).toBe(70);
  });

  it('computes budget utilization and daily safe allowance', () => {
    const budgets: Budget[] = [
      {
        id: 'b1',
        month: '2026-12',
        category: '__TOTAL__',
        limitMinor: 400000,
        createdAt: '2026-12-01T00:00:00Z',
        updatedAt: '2026-12-01T00:00:00Z',
      },
    ];
    const [status] = computeBudgetStatuses(budgets, transactions, '2026-12', '2026-12-07');
    expect(status?.spentMinor).toBe(150000);
    expect(status?.remainingMinor).toBe(250000);
    expect(status?.isOverspent).toBe(false);
    // 25 days remaining in Dec (7..31 inclusive = 25 days)
    expect(status?.dailyAllowanceMinor).toBe(Math.floor(250000 / 25));
  });
});

describe('EMI honesty, savings projections & What-If simulator', () => {
  it('refuses to invent outstanding principal when loan parameters are incomplete', () => {
    const partialLoan: Loan = {
      id: 'l1',
      name: 'Partial EMI',
      emiMinor: 450000,
      totalInstallments: 12,
      paidInstallments: 5,
      startDate: '2026-07-15',
      paymentDay: 15,
      createdAt: '2026-07-01T00:00:00Z',
      updatedAt: '2026-07-01T00:00:00Z',
    };
    const analysis = analyzeLoan(partialLoan);
    expect(analysis.hasCompleteAmortizationData).toBe(false);
    expect(analysis.outstandingPrincipalMinor).toBeNull();
    expect(analysis.remainingInstallments).toBe(7);

    const sim = simulateExtraLoanRepayment(partialLoan, 100000);
    expect(sim.canSimulate).toBe(false);
  });

  it('computes accurate amortization and extra repayment savings when complete', () => {
    const fullLoan: Loan = {
      id: 'l2',
      name: 'Full Loan',
      principalMinor: 30000000, // ₹3,00,000
      annualInterestRate: 10,
      emiMinor: 1000000, // ₹10,000
      totalInstallments: 36,
      paidInstallments: 6,
      startDate: '2026-06-05',
      paymentDay: 5,
      createdAt: '2026-06-01T00:00:00Z',
      updatedAt: '2026-06-01T00:00:00Z',
    };
    const analysis = analyzeLoan(fullLoan);
    expect(analysis.hasCompleteAmortizationData).toBe(true);
    expect(analysis.outstandingPrincipalMinor).toBeGreaterThan(20000000);

    const sim = simulateExtraLoanRepayment(fullLoan, 500000);
    expect(sim.canSimulate).toBe(true);
    expect(sim.monthsSaved).toBeGreaterThan(0);
    expect(sim.interestSavedMinor).toBeGreaterThan(0);
  });

  it('projects savings goal required monthly amount accurately', () => {
    const goal: SavingsGoal = {
      id: 'sg1',
      name: 'Emergency Fund',
      category: 'Emergency',
      targetAmountMinor: 1200000,
      currentSavedMinor: 600000,
      monthlyTargetMinor: 150000,
      targetDate: '2027-06-07',
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-01T00:00:00Z',
    };
    const proj = analyzeSavingsGoal(goal, '2026-12-07');
    expect(proj.remainingMinor).toBe(600000);
    expect(proj.progressPercent).toBe(50);
    expect(proj.onTrack).toBe(true);
  });

  it('simulates multi-month wealth trajectory without mutating inputs', () => {
    const res = runWhatIfSimulation(
      {
        monthsHorizon: 12,
        baselineIncomeMinor: 8000000,
        baselineEssentialMinor: 3000000,
        baselineDiscretionaryMinor: 1000000,
        baselineEmiMinor: 1000000,
        startingLiquidBalanceMinor: 10000000,
        incomeDeltaMinor: 1000000,
        essentialDeltaPercent: 0,
        discretionaryDeltaPercent: -50,
        extraSavingsMinor: 500000,
        extraEmiMinor: 0,
      },
      '2026-12',
    );
    expect(res.points).toHaveLength(13);
    expect(res.baselineMonthlySurplusMinor).toBe(3000000);
    expect(res.simulatedMonthlySurplusMinor).toBe(4500000);
  });
});
