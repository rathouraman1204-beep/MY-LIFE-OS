import { describe, expect, it } from 'vitest';
import { SyncService } from '@backend/modules/sync/syncService';
import { BackendStore } from '@backend/shared/store';

describe('Offline Sync V2 Engine: Cursors, Conflicts, Idempotency & Clock Skew', () => {
  const ctx = { userId: 'user-1', email: 'aman@example.test', role: 'owner' as const };

  it('supports idempotent batch push, cursor pull pagination, and deletion tombstones', async () => {
    const store = new BackendStore();
    const sync = new SyncService(store);

    const push1 = await sync.push(ctx, {
      deviceId: 'laptop-1',
      mutations: [
        {
          tableName: 'tasks',
          recordId: 'task-1',
          op: 'upsert',
          clientUpdatedAt: '2026-12-14T10:00:00.000Z',
          idempotencyKey: 'key-task-1',
          payload: { id: 'task-1', title: 'Study Python' },
        },
        {
          tableName: 'transactions',
          recordId: 'tx-1',
          op: 'upsert',
          clientUpdatedAt: '2026-12-14T10:05:00.000Z',
          idempotencyKey: 'key-tx-1',
          payload: { id: 'tx-1', amountMinor: 15000 },
        },
      ],
    });
    expect(push1.results.every((r) => r.status === 'applied')).toBe(true);
    expect(push1.latestServerSeq).toBe(2);

    // Replaying exact same idempotencyKey does not bump serverSeq
    const replay = await sync.push(ctx, {
      deviceId: 'laptop-1',
      mutations: [
        {
          tableName: 'transactions',
          recordId: 'tx-1',
          op: 'upsert',
          clientUpdatedAt: '2026-12-14T10:05:00.000Z',
          idempotencyKey: 'key-tx-1',
          payload: { id: 'tx-1', amountMinor: 15000 },
        },
      ],
    });
    expect(replay.latestServerSeq).toBe(2);

    // Phone pulls incrementally from cursor 0 with limit 1 -> paginated
    const pullPage1 = sync.pull(ctx, { deviceId: 'vivo-1', cursorSeq: 0, limit: 1 });
    expect(pullPage1.records).toHaveLength(1);
    expect(pullPage1.hasMore).toBe(true);
    const pullPage2 = sync.pull(ctx, { deviceId: 'vivo-1', cursorSeq: pullPage1.nextCursorSeq, limit: 1 });
    expect(pullPage2.records).toHaveLength(1);
    expect(pullPage2.hasMore).toBe(false);

    // Deletion tombstone propagates to devices polling after nextCursorSeq
    await sync.push(ctx, {
      deviceId: 'laptop-1',
      mutations: [
        {
          tableName: 'tasks',
          recordId: 'task-1',
          op: 'delete',
          clientUpdatedAt: '2026-12-14T10:10:00.000Z',
          idempotencyKey: 'key-task-1-del',
        },
      ],
    });
    const pullDelta = sync.pull(ctx, { deviceId: 'vivo-1', cursorSeq: pullPage2.nextCursorSeq, limit: 50 });
    expect(pullDelta.records).toHaveLength(1);
    expect(pullDelta.records[0]?.deletedAt).not.toBeNull();
  });

  it('flags concurrent edits on financial & attendance records for manual review instead of silent overwrite', async () => {
    const store = new BackendStore();
    const sync = new SyncService(store);

    // Device A creates transaction v1
    await sync.push(ctx, {
      deviceId: 'laptop-1',
      mutations: [
        {
          tableName: 'transactions',
          recordId: 'tx-conflict',
          op: 'upsert',
          clientUpdatedAt: '2026-12-14T11:00:00.000Z',
          idempotencyKey: 'key-c1',
          payload: { id: 'tx-conflict', amountMinor: 15000, description: 'Petrol' },
        },
      ],
    });

    // Device A updates to v2
    await sync.push(ctx, {
      deviceId: 'laptop-1',
      mutations: [
        {
          tableName: 'transactions',
          recordId: 'tx-conflict',
          op: 'upsert',
          baseVersion: 1,
          clientUpdatedAt: '2026-12-14T11:05:00.000Z',
          idempotencyKey: 'key-c2',
          payload: { id: 'tx-conflict', amountMinor: 16000, description: 'Petrol revised' },
        },
      ],
    });

    // Device B (offline, still on baseVersion 1) tries to overwrite with ₹180
    const conflictPush = await sync.push(ctx, {
      deviceId: 'vivo-1',
      mutations: [
        {
          tableName: 'transactions',
          recordId: 'tx-conflict',
          op: 'upsert',
          baseVersion: 1,
          clientUpdatedAt: '2026-12-14T11:06:00.000Z',
          idempotencyKey: 'key-c3',
          payload: { id: 'tx-conflict', amountMinor: 18000, description: 'Petrol offline edit' },
        },
      ],
    });

    expect(conflictPush.results[0]?.status).toBe('conflict_needs_review');
    expect(conflictPush.pendingConflictsCount).toBe(1);

    // Server record remains untouched at 16000 until user resolves
    const row = store.syncRecords.get(`${ctx.userId}:transactions:tx-conflict`);
    expect(row?.payload.amountMinor).toBe(16000);

    const conflicts = sync.listConflicts(ctx);
    const resolved = sync.resolveConflict(ctx, conflicts[0]!.id, {
      resolution: 'keep_local',
    });
    expect(resolved.appliedVersion).toBe(3);
    expect(store.syncRecords.get(`${ctx.userId}:transactions:tx-conflict`)?.payload.amountMinor).toBe(18000);
  });

  it('clamps excessive future client clock skew while still ordering by serverSeq', async () => {
    const store = new BackendStore();
    const sync = new SyncService(store);
    const fixedNow = Date.parse('2026-12-14T12:00:00.000Z');

    await sync.push(
      ctx,
      {
        deviceId: 'skewed-phone',
        mutations: [
          {
            tableName: 'habits',
            recordId: 'hab-1',
            op: 'upsert',
            clientUpdatedAt: '2030-01-01T00:00:00.000Z',
            idempotencyKey: 'skew-1',
            payload: { id: 'hab-1', name: 'Hydrate' },
          },
        ],
      },
      fixedNow,
    );

    const row = store.syncRecords.get(`${ctx.userId}:habits:hab-1`);
    expect(row?.updatedAt).toBe('2026-12-14T12:00:00.000Z');
  });
});
