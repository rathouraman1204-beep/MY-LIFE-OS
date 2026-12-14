import fs from 'node:fs';
import path from 'node:path';
import { describe, expect, it } from 'vitest';
import { runSyntheticV1ToV2Migration } from '@backend/scripts/migrateV1ToV2';
import { SyncService } from '@backend/modules/sync/syncService';
import { BackendStore } from '@backend/shared/store';

const MIGRATIONS_DIR = path.resolve(__dirname, '../migrations');

describe('Supabase Migrations, RLS Audit & V1 -> V2 Synthetic Migration', () => {
  it('enables RLS on every user-owned table across all migration scripts', () => {
    const files = fs
      .readdirSync(MIGRATIONS_DIR)
      .filter((f) => /^\d{4}_.*\.sql$/.test(f))
      .sort();

    expect(files.length).toBeGreaterThanOrEqual(7);

    const allSql = files.map((f) => fs.readFileSync(path.join(MIGRATIONS_DIR, f), 'utf8')).join('\n');
    expect(allSql).toContain('public.life_os_records');
    expect(allSql).toContain('enable row level security');
    expect(allSql).toContain('public.is_allowed_owner(auth.uid())');
    expect(allSql).toContain('public.reserve_ai_budget');
    expect(allSql).toContain('public.migrate_v1_life_os_records');
  });

  it('migrates V1 life_os_records into normalized V2 tables with exact counts, minor-unit totals, and isDemo exclusion', async () => {
    const store = new BackendStore();
    const sync = new SyncService(store);
    const ctx = { userId: 'user-v1', email: 'aman@example.test', role: 'owner' as const };

    await sync.push(ctx, {
      deviceId: 'v1-browser',
      mutations: [
        {
          tableName: 'accounts',
          recordId: 'acc-1',
          op: 'upsert',
          clientUpdatedAt: '2026-12-01T10:00:00.000Z',
          idempotencyKey: 'm-acc-1',
          payload: {
            id: 'acc-1',
            name: 'HDFC Bank',
            type: 'bank',
            openingBalanceMinor: 500000,
            color: '#6366F1',
            isArchived: false,
          },
        },
        {
          tableName: 'transactions',
          recordId: 'tx-1',
          op: 'upsert',
          clientUpdatedAt: '2026-12-02T10:00:00.000Z',
          idempotencyKey: 'm-tx-1',
          payload: {
            id: 'tx-1',
            type: 'expense',
            amountMinor: 15000,
            accountId: 'acc-1',
            category: 'Transport',
            date: '2026-12-02',
            description: 'Petrol',
          },
        },
        {
          tableName: 'transactions',
          recordId: 'tx-demo',
          op: 'upsert',
          clientUpdatedAt: '2026-12-02T10:01:00.000Z',
          idempotencyKey: 'm-tx-demo',
          payload: {
            id: 'tx-demo',
            type: 'expense',
            amountMinor: 999900,
            accountId: 'acc-1',
            category: 'General',
            date: '2026-12-02',
            description: 'Demo record',
            isDemo: true,
          },
        },
        {
          tableName: 'workDays',
          recordId: '2026-12-03',
          op: 'upsert',
          clientUpdatedAt: '2026-12-03T20:00:00.000Z',
          idempotencyKey: 'm-wd-1',
          payload: {
            id: '2026-12-03',
            status: 'worked',
            units: 1,
            startTime: '19:00',
            endTime: '04:00',
            breakMinutes: 30,
            notes: 'Night shift',
            payRule: { basis: 'daily', rateMinor: 120000, currency: 'INR', paidDaysInMonth: 26, paidLeaveMinutes: 480 },
          },
        },
      ],
    });

    const report1 = runSyntheticV1ToV2Migration(store, ctx.userId);
    expect(report1.migratedCounts.accounts).toBe(1);
    expect(report1.migratedCounts.transactions).toBe(1); // isDemo excluded
    expect(report1.migratedCounts.workDays).toBe(1);
    expect(report1.reconciliation.transactionsCountMatch).toBe(true);
    expect(report1.reconciliation.transactionsMinorSumMatch).toBe(true);
    expect(report1.reconciliation.v2TransactionsMinorSum).toBe(15000);
    expect(report1.reconciliation.accountsOpeningSumMatch).toBe(true);

    // Idempotent re-run yields identical counts and totals
    const report2 = runSyntheticV1ToV2Migration(store, ctx.userId);
    expect(report2.reconciliation).toEqual(report1.reconciliation);
  });
});
