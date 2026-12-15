import type { FinanceReportDto, FinancialAccountDto, TransactionDto } from '@contracts/types';
import { createAccountSchema, createBudgetSchema, createTransactionSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { sha256Hex } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';
import {
  BackendStore,
  type BudgetRow,
  type LoanRow,
  type SavingsGoalRow,
  type SubscriptionRow,
} from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class FinanceService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public createAccount(ctx: AuthContext, input: unknown): FinancialAccountDto {
    const authed = this.auth.authorize(ctx);
    const parsed = createAccountSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid account payload.', {
        issues: parsed.error.issues,
      });
    }
    const now = new Date().toISOString();
    const id = parsed.data.id ?? crypto.randomUUID();
    const account: FinancialAccountDto = {
      id,
      userId: authed.userId,
      name: parsed.data.name,
      type: parsed.data.type,
      institution: parsed.data.institution,
      openingBalanceMinor: parsed.data.openingBalanceMinor,
      currency: parsed.data.currency,
      color: parsed.data.color,
      isArchived: false,
      version: 1,
      createdAt: now,
      updatedAt: now,
      deletedAt: null,
    };
    this.store.accounts.set(`${authed.userId}:${id}`, account);
    return account;
  }

  public listAccounts(ctx: AuthContext): FinancialAccountDto[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.accounts.values()).filter(
      (a) => a.userId === authed.userId && !a.deletedAt,
    );
  }

  public buildImportHash(userId: string, date: string, amountMinor: number, accountId: string, description: string): string {
    return sha256Hex(`${userId}|${date}|${amountMinor}|${accountId}|${description.trim().toLowerCase()}`);
  }

  public createTransaction(ctx: AuthContext, input: unknown): TransactionDto {
    const authed = this.auth.authorize(ctx);
    const parsed = createTransactionSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid transaction payload.', {
        issues: parsed.error.issues,
      });
    }
    const data = parsed.data;

    const sourceAcc = this.store.accounts.get(`${authed.userId}:${data.accountId}`);
    if (!sourceAcc || sourceAcc.deletedAt) {
      throw new ApiError(404, 'NOT_FOUND', 'Source financial account not found.');
    }

    if (data.type === 'transfer') {
      const destAcc = this.store.accounts.get(`${authed.userId}:${data.toAccountId}`);
      if (!destAcc || destAcc.deletedAt) {
        throw new ApiError(404, 'NOT_FOUND', 'Destination financial account not found.');
      }
    }

    // Duplicate prevention via importHash
    if (data.importHash) {
      const dup = Array.from(this.store.transactions.values()).find(
        (t) => t.userId === authed.userId && !t.deletedAt && t.importHash === data.importHash,
      );
      if (dup) {
        throw new ApiError(409, 'DUPLICATE_EVENT', 'Duplicate transaction detected via importHash.', {
          existingTransactionId: dup.id,
        });
      }
    }

    const now = new Date().toISOString();
    const id = data.id ?? crypto.randomUUID();
    const tx: TransactionDto = {
      id,
      userId: authed.userId,
      type: data.type,
      amountMinor: data.amountMinor,
      accountId: data.accountId,
      toAccountId: data.toAccountId,
      category: data.category,
      incomeSource: data.incomeSource,
      essentiality: data.essentiality,
      paymentMethod: data.paymentMethod,
      upiRef: data.upiRef,
      date: data.date,
      occurredAt: data.occurredAt ?? now,
      description: data.description,
      notes: data.notes,
      isRecurring: data.isRecurring,
      recurrenceRule: data.recurrenceRule,
      incomeStatus: data.incomeStatus,
      expectedAmountMinor: data.expectedAmountMinor,
      importHash: data.importHash,
      version: 1,
      createdAt: now,
      updatedAt: now,
      deletedAt: null,
    };
    this.store.transactions.set(`${authed.userId}:${id}`, tx);
    return tx;
  }

  public listTransactions(
    ctx: AuthContext,
    filter?: { month?: string; type?: 'income' | 'expense' | 'transfer'; date?: string },
  ): TransactionDto[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.transactions.values())
      .filter((t) => {
        if (t.userId !== authed.userId || t.deletedAt) return false;
        if (filter?.month && !t.date.startsWith(filter.month)) return false;
        if (filter?.date && t.date !== filter.date) return false;
        if (filter?.type && t.type !== filter.type) return false;
        return true;
      })
      .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt));
  }

  public upsertBudget(ctx: AuthContext, input: unknown): BudgetRow {
    const authed = this.auth.authorize(ctx);
    const parsed = createBudgetSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid budget payload.');
    }
    const existing = Array.from(this.store.budgets.values()).find(
      (b) =>
        b.userId === authed.userId &&
        !b.deletedAt &&
        b.month === parsed.data.month &&
        b.category === parsed.data.category,
    );
    const id = existing?.id ?? parsed.data.id ?? crypto.randomUUID();
    const row: BudgetRow = {
      id,
      userId: authed.userId,
      month: parsed.data.month,
      category: parsed.data.category,
      limitMinor: parsed.data.limitMinor,
      notes: parsed.data.notes,
      version: (existing?.version ?? 0) + 1,
      updatedAt: new Date().toISOString(),
      deletedAt: null,
    };
    this.store.budgets.set(`${authed.userId}:${id}`, row);
    return row;
  }

  public createLoan(
    ctx: AuthContext,
    input: Omit<LoanRow, 'id' | 'userId' | 'updatedAt' | 'deletedAt'>,
  ): LoanRow {
    const authed = this.auth.authorize(ctx);
    if (input.emiMinor <= 0) throw new ApiError(400, 'VALIDATION_ERROR', 'EMI must be positive.');
    const id = crypto.randomUUID();
    const loan: LoanRow = {
      ...input,
      id,
      userId: authed.userId,
      updatedAt: new Date().toISOString(),
      deletedAt: null,
    };
    this.store.loans.set(`${authed.userId}:${id}`, loan);
    return loan;
  }

  public recordLoanPayment(
    ctx: AuthContext,
    loanId: string,
    amountMinor: number,
    paymentDate: string,
    accountId?: string,
  ): { paymentId: string; transactionId?: string; paidInstallments: number } {
    const authed = this.auth.authorize(ctx);
    const loan = this.store.loans.get(`${authed.userId}:${loanId}`);
    if (!loan || loan.deletedAt) throw new ApiError(404, 'NOT_FOUND', 'Loan not found.');
    if (amountMinor <= 0) throw new ApiError(400, 'VALIDATION_ERROR', 'Amount must be positive.');

    let transactionId: string | undefined;
    const payAccountId = accountId ?? loan.linkedAccountId;
    if (payAccountId) {
      const tx = this.createTransaction(authed, {
        type: 'expense',
        amountMinor,
        accountId: payAccountId,
        category: 'EMI & Debt',
        essentiality: 'essential',
        date: paymentDate,
        description: `${loan.name} EMI`,
      });
      transactionId = tx.id;
    }

    const paymentId = crypto.randomUUID();
    this.store.loanPayments.push({
      id: paymentId,
      userId: authed.userId,
      loanId,
      amountMinor,
      paymentDate,
      transactionId,
      createdAt: new Date().toISOString(),
    });

    loan.paidInstallments += 1;
    loan.updatedAt = new Date().toISOString();

    return { paymentId, transactionId, paidInstallments: loan.paidInstallments };
  }

  public createSavingsGoal(
    ctx: AuthContext,
    input: Omit<SavingsGoalRow, 'id' | 'userId' | 'updatedAt'>,
  ): SavingsGoalRow {
    const authed = this.auth.authorize(ctx);
    const id = crypto.randomUUID();
    const goal: SavingsGoalRow = {
      ...input,
      id,
      userId: authed.userId,
      updatedAt: new Date().toISOString(),
    };
    this.store.savingsGoals.set(`${authed.userId}:${id}`, goal);
    return goal;
  }

  public createSubscription(
    ctx: AuthContext,
    input: Omit<SubscriptionRow, 'id' | 'userId'>,
  ): SubscriptionRow {
    const authed = this.auth.authorize(ctx);
    const id = crypto.randomUUID();
    const sub: SubscriptionRow = { ...input, id, userId: authed.userId };
    this.store.subscriptions.set(`${authed.userId}:${id}`, sub);
    return sub;
  }

  public getMonthlyReport(ctx: AuthContext, month: string): FinanceReportDto {
    const authed = this.auth.authorize(ctx);
    const accounts = this.listAccounts(authed);
    const allTxs = this.listTransactions(authed);

    const balanceMap = new Map<string, number>();
    for (const acc of accounts) {
      balanceMap.set(acc.id, acc.openingBalanceMinor);
    }

    // Compute live account balances across all non-deleted transactions (transfers move funds without inflating income/expense)
    for (const tx of allTxs) {
      if (tx.type === 'income') {
        if (tx.incomeStatus === 'expected') continue;
        balanceMap.set(tx.accountId, (balanceMap.get(tx.accountId) ?? 0) + tx.amountMinor);
      } else if (tx.type === 'expense') {
        balanceMap.set(tx.accountId, (balanceMap.get(tx.accountId) ?? 0) - tx.amountMinor);
      } else if (tx.type === 'transfer' && tx.toAccountId) {
        balanceMap.set(tx.accountId, (balanceMap.get(tx.accountId) ?? 0) - tx.amountMinor);
        balanceMap.set(tx.toAccountId, (balanceMap.get(tx.toAccountId) ?? 0) + tx.amountMinor);
      }
    }

    let incomeMinor = 0;
    let expectedIncomeMinor = 0;
    let expenseMinor = 0;
    let transferVolumeMinor = 0;
    const categoryBreakdown: Record<string, number> = {};

    for (const tx of allTxs) {
      if (!tx.date.startsWith(month)) continue;
      if (tx.type === 'income') {
        if (tx.incomeStatus === 'expected') {
          expectedIncomeMinor += tx.expectedAmountMinor ?? tx.amountMinor;
        } else {
          incomeMinor += tx.amountMinor;
        }
      } else if (tx.type === 'expense') {
        expenseMinor += tx.amountMinor;
        categoryBreakdown[tx.category] = (categoryBreakdown[tx.category] ?? 0) + tx.amountMinor;
      } else if (tx.type === 'transfer') {
        transferVolumeMinor += tx.amountMinor;
      }
    }

    const accountBalances = accounts
      .filter((a) => !a.isArchived)
      .map((a) => ({
        accountId: a.id,
        name: a.name,
        balanceMinor: balanceMap.get(a.id) ?? a.openingBalanceMinor,
      }));

    const totalBalanceMinor = accountBalances.reduce((s, a) => s + a.balanceMinor, 0);
    const upcomingObligationsMinor = Array.from(this.store.loans.values())
      .filter((l) => l.userId === authed.userId && !l.deletedAt)
      .reduce((s, l) => s + l.emiMinor, 0);

    const savingsRatePercent =
      incomeMinor > 0 ? Math.round(((incomeMinor - expenseMinor) / incomeMinor) * 1000) / 10 : null;

    return {
      month,
      totalBalanceMinor,
      availableSpendMinor: totalBalanceMinor - upcomingObligationsMinor,
      incomeMinor,
      expectedIncomeMinor,
      expenseMinor,
      transferVolumeMinor,
      savingsRatePercent,
      categoryBreakdown,
      accountBalances,
    };
  }
}
