import type { FinancialAccountDto, TransactionDto, WorkDayDto } from '@contracts/types';
import { BackendStore, type SyncRecordRow } from '@backend/shared/store';

export interface MigrationReport {
  userId: string;
  migratedCounts: Record<string, number>;
  reconciliation: {
    transactionsCountMatch: boolean;
    v1TransactionsCount: number;
    v2TransactionsCount: number;
    transactionsMinorSumMatch: boolean;
    v1TransactionsMinorSum: number;
    v2TransactionsMinorSum: number;
    accountsOpeningSumMatch: boolean;
  };
}

/**
 * Deterministic TypeScript mirror of SQL `migrate_v1_life_os_records` & `verify_v1_v2_reconciliation`
 * used for automated synthetic migration testing and dry-run verification.
 */
export function runSyntheticV1ToV2Migration(store: BackendStore, userId: string): MigrationReport {
  const v1Rows = Array.from(store.syncRecords.values()).filter(
    (r) => r.userId === userId && !r.deletedAt && r.payload.isDemo !== true,
  );

  const migratedCounts: Record<string, number> = {
    accounts: 0,
    transactions: 0,
    budgets: 0,
    workDays: 0,
  };

  // 1. Accounts
  for (const r of v1Rows.filter((row) => row.tableName === 'accounts')) {
    const p = r.payload;
    const acc: FinancialAccountDto = {
      id: r.recordId,
      userId,
      name: String(p.name ?? 'Account'),
      type: (p.type as FinancialAccountDto['type']) ?? 'bank',
      institution: typeof p.institution === 'string' ? p.institution : undefined,
      openingBalanceMinor: Number(p.openingBalanceMinor ?? 0),
      currency: 'INR',
      color: String(p.color ?? '#6366F1'),
      isArchived: Boolean(p.isArchived ?? false),
      version: r.version,
      createdAt: String(p.createdAt ?? r.updatedAt),
      updatedAt: r.updatedAt,
      deletedAt: null,
    };
    store.accounts.set(`${userId}:${acc.id}`, acc);
    migratedCounts.accounts! += 1;
  }

  // 2. Transactions
  for (const r of v1Rows.filter((row) => row.tableName === 'transactions')) {
    const p = r.payload;
    const accountId = String(p.accountId ?? '');
    if (!store.accounts.has(`${userId}:${accountId}`)) continue;
    const tx: TransactionDto = {
      id: r.recordId,
      userId,
      type: p.type as TransactionDto['type'],
      amountMinor: Number(p.amountMinor),
      accountId,
      toAccountId: typeof p.toAccountId === 'string' ? p.toAccountId : undefined,
      category: String(p.category ?? 'General'),
      incomeSource: p.incomeSource as TransactionDto['incomeSource'],
      essentiality: p.essentiality as TransactionDto['essentiality'],
      date: String(p.date),
      occurredAt: String(p.occurredAt ?? r.updatedAt),
      description: String(p.description ?? 'Transaction'),
      notes: typeof p.notes === 'string' ? p.notes : undefined,
      isRecurring: Boolean(p.isRecurring ?? false),
      recurrenceRule: (p.recurrenceRule as TransactionDto['recurrenceRule']) ?? 'none',
      incomeStatus: p.incomeStatus as TransactionDto['incomeStatus'],
      expectedAmountMinor: typeof p.expectedAmountMinor === 'number' ? p.expectedAmountMinor : undefined,
      importHash: typeof p.importHash === 'string' ? p.importHash : undefined,
      version: r.version,
      createdAt: String(p.createdAt ?? r.updatedAt),
      updatedAt: r.updatedAt,
      deletedAt: null,
    };
    store.transactions.set(`${userId}:${tx.id}`, tx);
    migratedCounts.transactions! += 1;
  }

  // 3. WorkDays
  for (const r of v1Rows.filter((row) => row.tableName === 'workDays')) {
    const p = r.payload;
    const wd: WorkDayDto = {
      id: r.recordId,
      userId,
      status: p.status as WorkDayDto['status'],
      units: Number(p.units ?? 1) as 0.5 | 1,
      startTime: typeof p.startTime === 'string' ? p.startTime : undefined,
      endTime: typeof p.endTime === 'string' ? p.endTime : undefined,
      breakMinutes: Number(p.breakMinutes ?? 0),
      overtimeMinutes: 0,
      payRule: p.payRule as WorkDayDto['payRule'],
      notes: String(p.notes ?? ''),
      checkInSource: 'imported',
      version: r.version,
      updatedAt: r.updatedAt,
    };
    store.workDays.set(`${userId}:${wd.id}`, wd);
    migratedCounts.workDays! += 1;
  }

  // Reconciliation checks
  const v1TxRows: SyncRecordRow[] = v1Rows.filter((r) => r.tableName === 'transactions');
  const v2TxRows = Array.from(store.transactions.values()).filter(
    (t) => t.userId === userId && !t.deletedAt,
  );
  const v1TransactionsMinorSum = v1TxRows.reduce((s, r) => s + Number(r.payload.amountMinor ?? 0), 0);
  const v2TransactionsMinorSum = v2TxRows.reduce((s, t) => s + t.amountMinor, 0);

  const v1AccRows = v1Rows.filter((r) => r.tableName === 'accounts');
  const v2AccRows = Array.from(store.accounts.values()).filter(
    (a) => a.userId === userId && !a.deletedAt,
  );
  const v1AccSum = v1AccRows.reduce((s, r) => s + Number(r.payload.openingBalanceMinor ?? 0), 0);
  const v2AccSum = v2AccRows.reduce((s, a) => s + a.openingBalanceMinor, 0);

  return {
    userId,
    migratedCounts,
    reconciliation: {
      transactionsCountMatch: v1TxRows.length === v2TxRows.length,
      v1TransactionsCount: v1TxRows.length,
      v2TransactionsCount: v2TxRows.length,
      transactionsMinorSumMatch: v1TransactionsMinorSum === v2TransactionsMinorSum,
      v1TransactionsMinorSum,
      v2TransactionsMinorSum,
      accountsOpeningSumMatch: v1AccSum === v2AccSum,
    },
  };
}
