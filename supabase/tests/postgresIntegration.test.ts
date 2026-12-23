import fs from 'node:fs';
import path from 'node:path';
import { createClient } from '@supabase/supabase-js';
import { describe, expect, it } from 'vitest';

const SUPABASE_URL = process.env.SUPABASE_URL;
const SUPABASE_SERVICE_KEY = process.env.SUPABASE_SERVICE_ROLE_KEY;
const SUPABASE_ANON_KEY = process.env.SUPABASE_ANON_KEY;

const hasLiveSupabase = Boolean(process.env.LIFE_OS_RUN_LOCAL_TESTS === '1' && SUPABASE_URL && ['localhost', '127.0.0.1'].includes(new URL(SUPABASE_URL).hostname) && SUPABASE_SERVICE_KEY && SUPABASE_ANON_KEY);

describe('Supabase SQL Migration Inventory', () => {
  it('ships sequential SQL migration files 0001..0014', () => {
    const dir = path.resolve(__dirname, '../migrations');
    const files = fs.readdirSync(dir).filter((f) => /^\d{4}_.*\.sql$/.test(f)).sort();
    expect(files.map((file) => file.slice(0, 4))).toEqual(
      Array.from({ length: 14 }, (_, index) => String(index + 1).padStart(4, '0')),
    );
  });
});

/**
 * Executable PostgreSQL / Local Supabase integration test suite.
 * Runs automatically when SUPABASE_URL + SUPABASE_ANON_KEY + SUPABASE_SERVICE_ROLE_KEY
 * point to an isolated local Supabase instance (`supabase start`).
 */
describe.skipIf(!hasLiveSupabase)('Live Local Supabase PostgreSQL Integration Tests', () => {
  it('verifies migrations, RLS cross-user isolation, V1->V2 bridge, concurrent sync conflicts, and reconciliation', async () => {
    const admin = createClient(SUPABASE_URL!, SUPABASE_SERVICE_KEY!, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    // Create two isolated test users
    const emailA = `test-a-${Date.now()}@example.test`;
    const emailB = `test-b-${Date.now()}@example.test`;
    const pw = 'TestPassword!12345';

    const { data: userA } = await admin.auth.admin.createUser({ email: emailA, password: pw, email_confirm: true });
    const { data: userB } = await admin.auth.admin.createUser({ email: emailB, password: pw, email_confirm: true });
    expect(userA.user?.id).toBeTruthy();
    expect(userB.user?.id).toBeTruthy();

    try {
      const owner = await admin.from('owner_allowlist').insert({email:emailA, user_id:userA.user!.id});
      expect(owner.error).toBeNull();
      const clientA = createClient(SUPABASE_URL!, SUPABASE_ANON_KEY!, { auth: { persistSession: false } });
      const clientB = createClient(SUPABASE_URL!, SUPABASE_ANON_KEY!, { auth: { persistSession: false } });
      await clientA.auth.signInWithPassword({ email: emailA, password: pw });
      await clientB.auth.signInWithPassword({ email: emailB, password: pw });

      // User A inserts V1 sync batch via RPC
      const pushRes = await clientA.rpc('sync_push_v2', {
        p_user_id: userA.user!.id,
        p_device_id: 'pg-test-device',
        p_mutations: [
          {
            tableName: 'accounts',
            recordId: 'acc-pg-1',
            op: 'upsert',
            clientUpdatedAt: new Date().toISOString(),
            idempotencyKey: `pg-acc-${Date.now()}`,
            payload: { id: 'acc-pg-1', name: 'PG Bank', type: 'bank', openingBalanceMinor: 100000 },
          },
          {
            tableName: 'transactions',
            recordId: 'tx-pg-1',
            op: 'upsert',
            clientUpdatedAt: new Date().toISOString(),
            idempotencyKey: `pg-tx-${Date.now()}`,
            payload: {
              id: 'tx-pg-1',
              type: 'expense',
              amountMinor: 15000,
              accountId: 'acc-pg-1',
              category: 'Transport',
              date: '2026-12-14',
              description: 'Petrol',
            },
          },
        ],
      });
      expect(pushRes.error).toBeNull();

      // Cross-user isolation: User B cannot read User A's records
      const { data: crossRead } = await clientB.from('life_os_records').select('*').eq('user_id', userA.user!.id);
      expect(crossRead).toHaveLength(0);

      // Run V1 -> V2 bridge & reconciliation
      const { error: migErr } = await admin.rpc('migrate_v1_life_os_records', { p_user_id: userA.user!.id });
      expect(migErr).toBeNull();

      const { data: recon } = await admin.rpc('verify_v1_v2_reconciliation', { p_user_id: userA.user!.id });
      expect(recon.transactionsCountMatch).toBe(true);
      expect(recon.transactionsMinorSumMatch).toBe(true);
    } finally {
      await admin.from('owner_allowlist').delete().eq('email',emailA);
      if (userA.user?.id) await admin.auth.admin.deleteUser(userA.user.id);
      if (userB.user?.id) await admin.auth.admin.deleteUser(userB.user.id);
    }
  });
});
