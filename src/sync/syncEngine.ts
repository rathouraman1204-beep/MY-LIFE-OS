import type { RealtimeChannel, SupabaseClient } from '@supabase/supabase-js';
import Dexie, { type Table } from 'dexie';
import { db, createDefaultPreferences, type SyncOutboxItem } from '@/db/database';
import { workDaySchema, workSettingsSchema } from '@/types/schemas';

export const SYNCED_TABLES = [
  'preferences',
  'accounts',
  'transactions',
  'budgets',
  'loans',
  'loanPayments',
  'savingsGoals',
  'savingsContributions',
  'subjects',
  'learningNodes',
  'studySessions',
  'codingItems',
  'projects',
  'habits',
  'habitLogs',
  'goals',
  'journalEntries',
  'tasks',
  'workDays',
  'workSettings',
] as const;

export type SyncedTableName = (typeof SYNCED_TABLES)[number];

export interface RemoteSyncRow {
  user_id: string;
  table_name: string;
  record_id: string;
  payload: Record<string, unknown>;
  updated_at: string;
  deleted_at: string | null;
}

const LAST_SYNC_KEY = 'life_os_last_sync_iso_v1';

const remoteWrites = new WeakSet<object>();
let hooksRegistered = false;

function syncRequestError(operation: 'upload' | 'download', error: { code: string; message: string }): Error {
  const reason = `Could not ${operation} records. ${error.message}`;
  switch (error.code) {
    case '42P01':
    case 'PGRST205':
      return new Error(`${reason} Check the V2 database migrations.`);
    case '42501':
      return new Error(`${reason} Check the V2 database owner permissions.`);
    default:
      return new Error(reason);
  }
}

export function getRecordTimestamp(record: Record<string, unknown> | undefined): string {
  if (!record) return '';
  const upd = record.updatedAt;
  if (typeof upd === 'string') return upd;
  const crt = record.createdAt;
  if (typeof crt === 'string') return crt;
  return '';
}

/**
 * Last-Write-Wins conflict check using ISO timestamps.
 */
export function shouldApplyRemoteRecord(
  localRecord: Record<string, unknown> | undefined,
  remoteUpdatedAt: string,
  remoteDeletedAt: string | null,
): 'delete' | 'upsert' | 'skip' {
  const localTs = getRecordTimestamp(localRecord);
  const remoteMs = Date.parse(remoteUpdatedAt) || 0;
  const localMs = localTs ? Date.parse(localTs) || 0 : 0;

  if (remoteDeletedAt) {
    if (!localRecord) return 'skip';
    const deletedMs = Date.parse(remoteDeletedAt) || remoteMs;
    return deletedMs >= localMs ? 'delete' : 'skip';
  }

  if (!localRecord) return 'upsert';
  return remoteMs > localMs ? 'upsert' : 'skip';
}

function getDexieTable(name: SyncedTableName): Table<Record<string, unknown>, string> {
  return db.table(name) as Table<Record<string, unknown>, string>;
}

function scheduleOutboxEnqueue(item: SyncOutboxItem, onLocalMutation?: () => void) {
  // A rolled-back edit must never reach the cloud.
  const enqueue = () =>
    Dexie.ignoreTransaction(() => void db.syncOutbox.put(item).then(() => onLocalMutation?.()));
  if (Dexie.currentTransaction) Dexie.currentTransaction.on('complete', enqueue);
  else enqueue();
}

export function registerSyncHooks(onLocalMutation?: () => void): void {
  if (hooksRegistered) return;
  hooksRegistered = true;

  for (const tableName of SYNCED_TABLES) {
    const table = getDexieTable(tableName);

    table.hook('creating', (_primKey, obj) => {
      if (Dexie.currentTransaction && remoteWrites.has(Dexie.currentTransaction)) return;
      if (obj && obj.isDemo === true) return;
      const recordId = String(obj?.id ?? _primKey ?? '');
      if (!recordId) return;
      const now = new Date().toISOString();
      scheduleOutboxEnqueue(
        {
          id: `${tableName}:${recordId}`,
          tableName,
          recordId,
          op: 'upsert',
          payload: { ...obj, updatedAt: (obj.updatedAt as string) || now },
          updatedAt: (obj.updatedAt as string) || now,
          queuedAt: Date.now(),
        },
        onLocalMutation,
      );
    });

    table.hook('updating', (modifications, primKey, obj) => {
      if (Dexie.currentTransaction && remoteWrites.has(Dexie.currentTransaction)) return;
      const merged = Dexie.deepClone(obj);
      for (const [path, value] of Object.entries(modifications)) {
        Dexie.setByKeyPath(merged, path, value);
      }
      if (merged.isDemo === true) return;
      const recordId = String(merged.id ?? primKey ?? '');
      if (!recordId) return;
      const now = new Date().toISOString();
      scheduleOutboxEnqueue(
        {
          id: `${tableName}:${recordId}`,
          tableName,
          recordId,
          op: 'upsert',
          payload: { ...merged, updatedAt: (merged.updatedAt as string) || now },
          updatedAt: (merged.updatedAt as string) || now,
          queuedAt: Date.now(),
        },
        onLocalMutation,
      );
    });

    table.hook('deleting', (primKey, obj) => {
      if (Dexie.currentTransaction && remoteWrites.has(Dexie.currentTransaction)) return;
      if (obj && obj.isDemo === true) return;
      const recordId = String(obj?.id ?? primKey ?? '');
      if (!recordId) return;
      const now = new Date().toISOString();
      scheduleOutboxEnqueue(
        {
          id: `${tableName}:${recordId}`,
          tableName,
          recordId,
          op: 'delete',
          updatedAt: now,
          queuedAt: Date.now(),
        },
        onLocalMutation,
      );
    });
  }
}

export async function enqueueAllLocalRecords(skip = new Set<string>()): Promise<number> {
  const now = new Date().toISOString();
  const items: SyncOutboxItem[] = [];

  for (const tableName of SYNCED_TABLES) {
    const rows = await getDexieTable(tableName).toArray();
    for (const row of rows) {
      if (row.isDemo === true) continue;
      const recordId = String(row.id ?? '');
      if (!recordId || skip.has(tableName + ':' + recordId)) continue;
      items.push({
        id: `${tableName}:${recordId}`,
        tableName,
        recordId,
        op: 'upsert',
        payload: row,
        updatedAt: getRecordTimestamp(row) || now,
        queuedAt: Date.now(),
      });
    }
  }

  if (items.length > 0) {
    await db.syncOutbox.bulkPut(items);
  }
  return items.length;
}

export async function pushOutbox(client: SupabaseClient, userId: string, onlyKey?: string): Promise<number> {
  const pending = onlyKey
    ? await db.syncOutbox.where('id').equals(onlyKey).toArray()
    : await db.syncOutbox.orderBy('queuedAt').toArray();
  if (pending.length === 0) return 0;

  const rows: RemoteSyncRow[] = pending.map((item) => ({
    user_id: userId,
    table_name: item.tableName,
    record_id: item.recordId,
    payload: item.payload ?? { id: item.recordId },
    updated_at: item.updatedAt,
    deleted_at: item.op === 'delete' ? item.updatedAt : null,
  }));

  const chunkSize = 100;
  for (let i = 0; i < rows.length; i += chunkSize) {
    const chunk = rows.slice(i, i + chunkSize);
    const { error } = await client
      .from('life_os_records')
      .upsert(chunk, { onConflict: 'user_id,table_name,record_id' });
    if (error) throw syncRequestError('upload', error);
  }

  await db.transaction('rw', db.syncOutbox, async () => {
    const current = await db.syncOutbox.bulkGet(pending.map((item) => item.id));
    const uploadedIds = pending
      .filter((item, i) => {
        const latest = current[i];
        return (
          latest &&
          latest.queuedAt === item.queuedAt &&
          latest.updatedAt === item.updatedAt &&
          latest.op === item.op &&
          JSON.stringify(latest.payload) === JSON.stringify(item.payload)
        );
      })
      .map((item) => item.id);
    await db.syncOutbox.bulkDelete(uploadedIds);
  });
  return pending.length;
}

export async function applyRemoteRow(row: RemoteSyncRow): Promise<boolean> {
  if (!SYNCED_TABLES.includes(row.table_name as SyncedTableName)) return false;
  const table = getDexieTable(row.table_name as SyncedTableName);
  return db.transaction('rw', table, db.syncOutbox, async (tx) => {
    remoteWrites.add(tx);
    const localRecord = await table.get(row.record_id);
    const outboxId = row.table_name + ':' + row.record_id;
    const pending = await db.syncOutbox.get(outboxId);
    if (pending && Date.parse(pending.updatedAt) > Date.parse(row.updated_at)) return false;
    const firstProfile =
      row.table_name === 'preferences' &&
      !localRecord?.onboardingCompleted &&
      row.payload?.onboardingCompleted;
    const action = shouldApplyRemoteRecord(
      firstProfile ? undefined : localRecord,
      row.updated_at,
      row.deleted_at,
    );

    if (action === 'skip') return false;

    const record = {
      ...(row.table_name === 'preferences' ? createDefaultPreferences() : {}),
      ...row.payload,
      id: row.record_id,
      updatedAt: row.updated_at,
    };
    const schema =
      row.table_name === 'workDays'
        ? workDaySchema
        : row.table_name === 'workSettings'
          ? workSettingsSchema
          : undefined;
    const parsed = action === 'upsert' ? schema?.safeParse(record) : undefined;
    if (parsed && !parsed.success) return false;

    if (action === 'delete') {
      await table.delete(row.record_id);
    } else {
      await table.put(parsed?.data ?? record);
    }
    if (pending)
      await db.syncOutbox
        .where('id')
        .equals(outboxId)
        .filter((item) => item.queuedAt === pending.queuedAt)
        .delete();
    return true;
  });
}

export async function pullRemoteChanges(
  client: SupabaseClient,
  userId: string,
  fullPull = false,
  remoteKeys?: Set<string>,
): Promise<number> {
  const key = LAST_SYNC_KEY + ':seq:' + userId;
  let cursor = fullPull ? 0 : Number(localStorage.getItem(key) || 0);
  let applied = 0;
  for (;;) {
    const { data, error } = await client
      .from('life_os_records')
      .select('user_id,table_name,record_id,payload,updated_at,deleted_at,server_seq')
      .eq('user_id', userId)
      .gt('server_seq', cursor)
      .order('server_seq', { ascending: true })
      .limit(250);
    if (error) throw syncRequestError('download', error);
    if (!data?.length) break;
    for (const row of data) {
      remoteKeys?.add(row.table_name + ':' + row.record_id);
      if (await applyRemoteRow(row as RemoteSyncRow)) applied++;
      cursor = Number(row.server_seq);
    }
    if (!Number.isSafeInteger(cursor)) throw new Error('Invalid cloud cursor.');
    localStorage.setItem(key, String(cursor));
    if (data.length < 250) break;
  }
  return applied;
}

export function subscribeToRealtimeSync(
  client: SupabaseClient,
  userId: string,
  onApplied: () => void,
): RealtimeChannel {
  return client
    .channel(`life-os-sync-${userId}`)
    .on(
      'postgres_changes',
      {
        event: '*',
        schema: 'public',
        table: 'life_os_records',
        filter: `user_id=eq.${userId}`,
      },
      (payload) => {
        const row = (payload.new ?? payload.old) as RemoteSyncRow | undefined;
        if (!row || !row.table_name || !row.record_id) return;
        void applyRemoteRow(row).then((changed) => {
          if (changed) onApplied();
        });
      },
    )
    .subscribe();
}
