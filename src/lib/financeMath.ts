import type {
  Budget,
  FinancialAccount,
  Loan,
  SavingsGoal,
  Transaction,
} from '@/types/domain';
import { addMonthsIso, daysRemainingInMonth, diffDaysIso } from './dates';
import { calcSavingsRate, sumMinor } from './money';

export interface AccountBalanceSummary {
  account: FinancialAccount;
  balanceMinor: number;
  inflowsMinor: number;
  outflowsMinor: number;
}

/**
 * Computes each account's live balance from openingBalance + income - expense + transfersIn - transfersOut.
 * Transfers never inflate income or expenses.
 */
export function computeAccountBalances(
  accounts: FinancialAccount[],
  transactions: Transaction[],
): AccountBalanceSummary[] {
  const map = new Map<string, { inflows: number; outflows: number }>();
  for (const acc of accounts) {
    map.set(acc.id, { inflows: 0, outflows: 0 });
  }

  for (const tx of transactions) {
    if (tx.type === 'income') {
      if (tx.incomeStatus === 'expected') continue;
      const entry = map.get(tx.accountId);
      if (entry) entry.inflows += tx.amountMinor;
    } else if (tx.type === 'expense') {
      const entry = map.get(tx.accountId);
      if (entry) entry.outflows += tx.amountMinor;
    } else if (tx.type === 'transfer') {
      const from = map.get(tx.accountId);
      if (from) from.outflows += tx.amountMinor;
      if (tx.toAccountId) {
        const to = map.get(tx.toAccountId);
        if (to) to.inflows += tx.amountMinor;
      }
    }
  }

  return accounts.map((account) => {
    const agg = map.get(account.id) ?? { inflows: 0, outflows: 0 };
    return {
      account,
      inflowsMinor: agg.inflows,
      outflowsMinor: agg.outflows,
      balanceMinor: account.openingBalanceMinor + agg.inflows - agg.outflows,
    };
  });
}

export interface MonthlyCashFlow {
  month: string;
  incomeMinor: number;
  expectedIncomeMinor: number;
  expenseMinor: number;
  essentialExpenseMinor: number;
  discretionaryExpenseMinor: number;
  surplusMinor: number;
  savingsRate: number | null;
}

export function computeMonthlyCashFlow(transactions: Transaction[], month: string): MonthlyCashFlow {
  let incomeMinor = 0;
  let expectedIncomeMinor = 0;
  let expenseMinor = 0;
  let essentialExpenseMinor = 0;
  let discretionaryExpenseMinor = 0;

  for (const tx of transactions) {
    if (!tx.date.startsWith(month)) continue;
    if (tx.type === 'income') {
      if (tx.incomeStatus === 'expected') {
        expectedIncomeMinor += tx.expectedAmountMinor ?? tx.amountMinor;
      } else {
        incomeMinor += tx.amountMinor;
      }
    } else if (tx.type === 'expense') {
      expenseMinor += tx.amountMinor;
      if (tx.essentiality === 'discretionary') {
        discretionaryExpenseMinor += tx.amountMinor;
      } else {
        essentialExpenseMinor += tx.amountMinor;
      }
    }
  }

  const surplusMinor = incomeMinor - expenseMinor;
  return {
    month,
    incomeMinor,
    expectedIncomeMinor,
    expenseMinor,
    essentialExpenseMinor,
    discretionaryExpenseMinor,
    surplusMinor,
    savingsRate: calcSavingsRate(incomeMinor, expenseMinor),
  };
}

export interface BudgetStatus {
  budget: Budget;
  spentMinor: number;
  remainingMinor: number;
  utilizationPercent: number;
  dailyAllowanceMinor: number;
  isOverspent: boolean;
}

export function computeBudgetStatuses(
  budgets: Budget[],
  transactions: Transaction[],
  month: string,
  today: string,
): BudgetStatus[] {
  const monthBudgets = budgets.filter((b) => b.month === month);
  const monthExpenses = transactions.filter(
    (tx) => tx.type === 'expense' && tx.date.startsWith(month),
  );
  const totalSpent = sumMinor(monthExpenses.map((t) => t.amountMinor));
  const remainingDays = Math.max(1, daysRemainingInMonth(today, month));

  return monthBudgets.map((budget) => {
    const spentMinor =
      budget.category === '__TOTAL__'
        ? totalSpent
        : sumMinor(monthExpenses.filter((t) => t.category === budget.category).map((t) => t.amountMinor));

    const remainingMinor = budget.limitMinor - spentMinor;
    const utilizationPercent =
      budget.limitMinor > 0 ? Math.round((spentMinor / budget.limitMinor) * 1000) / 10 : 0;

    return {
      budget,
      spentMinor,
      remainingMinor,
      utilizationPercent,
      dailyAllowanceMinor: remainingMinor > 0 ? Math.floor(remainingMinor / remainingDays) : 0,
      isOverspent: spentMinor > budget.limitMinor,
    };
  });
}

export interface LoanAnalysis {
  loan: Loan;
  remainingInstallments: number | null;
  estimatedCompletionMonth: string | null;
  outstandingPrincipalMinor: number | null;
  totalRemainingPayableMinor: number | null;
  hasCompleteAmortizationData: boolean;
  dataCompletenessNote: string;
}

/**
 * Analyzes a loan honestly: never invents principal or interest breakdowns
 * if principalMinor, annualInterestRate, or totalInstallments are missing.
 */
export function analyzeLoan(loan: Loan): LoanAnalysis {
  const remainingInstallments =
    loan.totalInstallments !== undefined
      ? Math.max(0, loan.totalInstallments - loan.paidInstallments)
      : null;

  const startMonth = loan.startDate.slice(0, 7);
  const estimatedCompletionMonth =
    loan.totalInstallments !== undefined
      ? addMonthsIso(startMonth, Math.max(0, loan.totalInstallments - 1))
      : null;

  const totalRemainingPayableMinor =
    remainingInstallments !== null ? remainingInstallments * loan.emiMinor : null;

  // Exact amortization requires principalMinor, annualInterestRate, and totalInstallments
  if (
    loan.principalMinor !== undefined &&
    loan.annualInterestRate !== undefined &&
    loan.totalInstallments !== undefined
  ) {
    const monthlyRate = loan.annualInterestRate / 12 / 100;
    let balance = loan.principalMinor;
    for (let i = 0; i < loan.paidInstallments && balance > 0; i++) {
      const interest = Math.round(balance * monthlyRate);
      const principalPaid = Math.max(0, loan.emiMinor - interest);
      balance = Math.max(0, balance - principalPaid);
    }

    return {
      loan,
      remainingInstallments,
      estimatedCompletionMonth,
      outstandingPrincipalMinor: balance,
      totalRemainingPayableMinor,
      hasCompleteAmortizationData: true,
      dataCompletenessNote: 'Calculated from principal, interest rate, and tenure.',
    };
  }

  return {
    loan,
    remainingInstallments,
    estimatedCompletionMonth,
    outstandingPrincipalMinor: null,
    totalRemainingPayableMinor,
    hasCompleteAmortizationData: false,
    dataCompletenessNote:
      'Outstanding principal omitted because principal, interest rate, or total tenure is not specified.',
  };
}

export interface ExtraRepaymentResult {
  canSimulate: boolean;
  baselineMonths: number;
  newMonths: number;
  monthsSaved: number;
  baselineInterestMinor: number;
  newInterestMinor: number;
  interestSavedMinor: number;
  reasonIfUnavailable?: string;
}

export function simulateExtraLoanRepayment(
  loan: Loan,
  extraMonthlyMinor: number,
): ExtraRepaymentResult {
  const analysis = analyzeLoan(loan);
  if (
    !analysis.hasCompleteAmortizationData ||
    analysis.outstandingPrincipalMinor === null ||
    analysis.remainingInstallments === null ||
    loan.annualInterestRate === undefined
  ) {
    return {
      canSimulate: false,
      baselineMonths: 0,
      newMonths: 0,
      monthsSaved: 0,
      baselineInterestMinor: 0,
      newInterestMinor: 0,
      interestSavedMinor: 0,
      reasonIfUnavailable: 'Add principal, annual interest rate, and total tenure to simulate extra payments.',
    };
  }

  const monthlyRate = loan.annualInterestRate / 12 / 100;

  const runSchedule = (extra: number) => {
    let bal = analysis.outstandingPrincipalMinor ?? 0;
    let months = 0;
    let interestTotal = 0;
    while (bal > 0 && months < 600) {
      const interest = Math.round(bal * monthlyRate);
      const payment = Math.min(bal + interest, loan.emiMinor + Math.max(0, extra));
      if (payment <= interest && monthlyRate > 0) break;
      interestTotal += interest;
      bal = Math.max(0, bal + interest - payment);
      months++;
    }
    return { months, interestTotal };
  };

  const base = runSchedule(0);
  const accel = runSchedule(extraMonthlyMinor);

  return {
    canSimulate: true,
    baselineMonths: base.months,
    newMonths: accel.months,
    monthsSaved: Math.max(0, base.months - accel.months),
    baselineInterestMinor: base.interestTotal,
    newInterestMinor: accel.interestTotal,
    interestSavedMinor: Math.max(0, base.interestTotal - accel.interestTotal),
  };
}

export interface SavingsGoalProjection {
  goal: SavingsGoal;
  remainingMinor: number;
  progressPercent: number;
  monthsUntilTarget: number;
  requiredMonthlyMinor: number;
  projectedMonthsAtTargetPace: number | null;
  projectedCompletionMonth: string | null;
  onTrack: boolean;
}

export function analyzeSavingsGoal(goal: SavingsGoal, today: string): SavingsGoalProjection {
  const remainingMinor = Math.max(0, goal.targetAmountMinor - goal.currentSavedMinor);
  const progressPercent =
    goal.targetAmountMinor > 0
      ? Math.min(100, Math.round((goal.currentSavedMinor / goal.targetAmountMinor) * 1000) / 10)
      : 0;

  const daysLeft = Math.max(0, diffDaysIso(today, goal.targetDate));
  const monthsUntilTarget = Math.max(1, Math.ceil(daysLeft / 30));
  const requiredMonthlyMinor =
    remainingMinor === 0 ? 0 : Math.ceil(remainingMinor / monthsUntilTarget);

  const projectedMonthsAtTargetPace =
    remainingMinor === 0
      ? 0
      : goal.monthlyTargetMinor > 0
        ? Math.ceil(remainingMinor / goal.monthlyTargetMinor)
        : null;

  const currentMonth = today.slice(0, 7);
  const projectedCompletionMonth =
    projectedMonthsAtTargetPace !== null
      ? addMonthsIso(currentMonth, projectedMonthsAtTargetPace)
      : null;

  const onTrack =
    remainingMinor === 0 ||
    (goal.monthlyTargetMinor > 0 && goal.monthlyTargetMinor >= requiredMonthlyMinor);

  return {
    goal,
    remainingMinor,
    progressPercent,
    monthsUntilTarget,
    requiredMonthlyMinor,
    projectedMonthsAtTargetPace,
    projectedCompletionMonth,
    onTrack,
  };
}

export interface WhatIfSimulationInput {
  monthsHorizon: number;
  baselineIncomeMinor: number;
  baselineEssentialMinor: number;
  baselineDiscretionaryMinor: number;
  baselineEmiMinor: number;
  startingLiquidBalanceMinor: number;
  incomeDeltaMinor: number;
  essentialDeltaPercent: number;
  discretionaryDeltaPercent: number;
  extraSavingsMinor: number;
  extraEmiMinor: number;
}

export interface WhatIfPoint {
  monthIndex: number;
  monthLabel: string;
  baselineNetWorthMinor: number;
  simulatedNetWorthMinor: number;
  baselineMonthlySurplusMinor: number;
  simulatedMonthlySurplusMinor: number;
}

export function runWhatIfSimulation(
  input: WhatIfSimulationInput,
  startMonth: string,
): {
  points: WhatIfPoint[];
  baselineMonthlySurplusMinor: number;
  simulatedMonthlySurplusMinor: number;
  emergencyRunwayMonths: number | null;
} {
  const baseExpense =
    input.baselineEssentialMinor + input.baselineDiscretionaryMinor + input.baselineEmiMinor;
  const baselineMonthlySurplusMinor = input.baselineIncomeMinor - baseExpense;

  const simIncome = Math.max(0, input.baselineIncomeMinor + input.incomeDeltaMinor);
  const simEssential = Math.max(
    0,
    Math.round(input.baselineEssentialMinor * (1 + input.essentialDeltaPercent / 100)),
  );
  const simDiscretionary = Math.max(
    0,
    Math.round(input.baselineDiscretionaryMinor * (1 + input.discretionaryDeltaPercent / 100)),
  );
  const simEmi = input.baselineEmiMinor + Math.max(0, input.extraEmiMinor);
  const simTotalOutflow = simEssential + simDiscretionary + simEmi;
  const simulatedMonthlySurplusMinor = simIncome - simTotalOutflow;

  const points: WhatIfPoint[] = [];
  let baseCumulative = input.startingLiquidBalanceMinor;
  let simCumulative = input.startingLiquidBalanceMinor;

  for (let i = 0; i <= input.monthsHorizon; i++) {
    points.push({
      monthIndex: i,
      monthLabel: addMonthsIso(startMonth, i),
      baselineNetWorthMinor: baseCumulative,
      simulatedNetWorthMinor: simCumulative,
      baselineMonthlySurplusMinor,
      simulatedMonthlySurplusMinor,
    });
    baseCumulative += baselineMonthlySurplusMinor;
    simCumulative += simulatedMonthlySurplusMinor + Math.max(0, input.extraSavingsMinor);
  }

  const monthlyCoreNeed = simEssential + simEmi;
  const emergencyRunwayMonths =
    monthlyCoreNeed > 0
      ? Math.round((Math.max(0, input.startingLiquidBalanceMinor) / monthlyCoreNeed) * 10) / 10
      : null;

  return {
    points,
    baselineMonthlySurplusMinor,
    simulatedMonthlySurplusMinor,
    emergencyRunwayMonths,
  };
}
