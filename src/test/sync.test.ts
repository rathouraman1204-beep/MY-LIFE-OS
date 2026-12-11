import 'fake-indexeddb/auto';
import { createClient } from '@supabase/supabase-js';
import { describe, expect, it, vi } from 'vitest';
import { wipeAllData } from '@/db/backup';
import { db, ensureInitializedDb } from '@/db/database';
import { useSyncStore } from '@/stores/useSyncStore';
import * as supabaseClient from '@/sync/supabaseClient';
import {
  applyRemoteRow,
  enqueueAllLocalRecords,
  registerSyncHooks,
  shouldApplyRemoteRecord,
} from '@/sync/syncEngine';

describe('Cloud Sync conflict resolution & outbox queue', () => {
  it('applies Last-Write-Wins cleanly for upserts and remote deletes', () => {
    const local = { id: 'a1', updatedAt: '2026-12-07T10:00:00.000Z' };

    expect(shouldApplyRemoteRecord(local, '2026-12-07T10:05:00.000Z', null)).toBe('upsert');
    expect(shouldApplyRemoteRecord(local, '2026-12-07T09:55:00.000Z', null)).toBe('skip');
    expect(
      shouldApplyRemoteRecord(local, '2026-12-07T10:05:00.000Z', '2026-12-07T10:05:00.000Z'),
    ).toBe('delete');
    expect(
      shouldApplyRemoteRecord(undefined, '2026-12-07T10:05:00.000Z', '2026-12-07T10:05:00.000Z'),
    ).toBe('skip');
  });

  it('queues non-demo local records and excludes isDemo records from cloud sync', async () => {
    await ensureInitializedDb();
    await wipeAllData();

    await db.accounts.put({
      id: 'acc-real',
      name: 'Real Account',
      type: 'bank',
      openingBalanceMinor: 100000,
      color: '#6366F1',
      isArchived: false,
      createdAt: '2026-12-07T10:00:00.000Z',
      updatedAt: '2026-12-07T10:00:00.000Z',
    });

    await db.accounts.put({
      id: 'acc-demo',
      name: 'Demo Account',
      type: 'bank',
      openingBalanceMinor: 999999,
      color: '#10B981',
      isArchived: false,
      isDemo: true,
      createdAt: '2026-12-07T10:00:00.000Z',
      updatedAt: '2026-12-07T10:00:00.000Z',
    });

    await db.syncOutbox.clear();
    await enqueueAllLocalRecords();
    const outbox = await db.syncOutbox.toArray();

    expect(outbox.some((item) => item.recordId === 'acc-real')).toBe(true);
    expect(outbox.some((item) => item.recordId === 'acc-demo')).toBe(false);
  });

  it.each([
    { status: 403, code: '42501', message: 'permission denied for table life_os_records' },
    { status: 404, code: 'PGRST205', message: 'Could not find the table public.life_os_records' },
  ])('explains Supabase error $code and keeps the upload queued for retry', async (failure) => {
    await wipeAllData();
    await enqueueAllLocalRecords();
    const supabaseFetch = vi.fn()
      .mockResolvedValueOnce(Response.json(failure, { status: failure.status }))
      .mockResolvedValueOnce(new Response(null, { status: 201 }))
      .mockResolvedValueOnce(Response.json([]));
    const client = createClient(`https://example-${failure.status}.test`, 'test-public-key', {
      auth: { persistSession: false, autoRefreshToken: false },
      global: { fetch: supabaseFetch },
    });
    const clientSpy = vi.spyOn(supabaseClient, 'getSupabaseClient').mockReturnValue(client);
    const store = useSyncStore.getState();
    useSyncStore.setState({ userId: 'user-1', lastSyncedAt: null });

    try {
      await store.syncNow();
      expect(useSyncStore.getState()).toMatchObject({ status: 'error', pendingCount: 1, lastSyncedAt: null });
      expect(useSyncStore.getState().errorMessage).toContain(`Could not upload records. ${failure.message}`);
      expect(useSyncStore.getState().errorMessage).toContain('database setup SQL in step 2');
      expect(await db.syncOutbox.count()).toBe(1);

      await store.syncNow();
      expect(useSyncStore.getState()).toMatchObject({ status: 'synced', pendingCount: 0, errorMessage: null });
    } finally {
      clientSpy.mockRestore();
      useSyncStore.setState(store);
      localStorage.clear();
    }
  });

  it('applies remote upsert and delete without re-enqueuing into syncOutbox', async () => {
    await ensureInitializedDb();
    await wipeAllData();
    await db.syncOutbox.clear();
    registerSyncHooks();

    const applied = await applyRemoteRow({
      user_id: 'user-1',
      table_name: 'accounts',
      record_id: 'acc-from-phone',
      payload: {
        id: 'acc-from-phone',
        name: 'Phone Wallet',
        type: 'cash',
        openingBalanceMinor: 25000,
        color: '#10B981',
        isArchived: false,
        createdAt: '2026-12-07T12:00:00.000Z',
        updatedAt: '2026-12-07T12:00:00.000Z',
      },
      updated_at: '2026-12-07T12:00:00.000Z',
      deleted_at: null,
    });

    expect(applied).toBe(true);
    const saved = await db.accounts.get('acc-from-phone');
    expect(saved?.name).toBe('Phone Wallet');

    // Give any deferred setTimeout(0) hooks a tick to flush
    await new Promise((r) => setTimeout(r, 20));
    expect(await db.syncOutbox.count()).toBe(0);
  });
});
