import type { RealtimeChannel, SupabaseClient } from '@supabase/supabase-js';
import Dexie, { type Table } from 'dexie';
import { db, type SyncOutboxItem } from '@/db/database';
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

export const SUPABASE_SETUP_SQL = `-- Run this once in your Supabase SQL Editor
create table if not exists public.life_os_records (
  user_id uuid not null references auth.users(id) on delete cascade,
  table_name text not null,
  record_id text not null,
  payload jsonb not null,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (user_id, table_name, record_id)
);

alter table public.life_os_records enable row level security;

drop policy if exists "Users manage own life_os_records" on public.life_os_records;
create policy "Users manage own life_os_records"
  on public.life_os_records
  for all
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

-- Enable real-time Phone <-> PC sync
alter publication supabase_realtime add table public.life_os_records;
`;

const LAST_SYNC_KEY = 'life_os_last_sync_iso_v1';

let isApplyingRemote = false;
let hooksRegistered = false;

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
  // Defer outside the originating Dexie transaction so syncOutbox never causes TransactionInactiveError
  setTimeout(() => {
    void db.syncOutbox
      .put(item)
      .then(() => {
        onLocalMutation?.();
      })
      .catch(() => undefined);
  }, 0);
}

export function registerSyncHooks(onLocalMutation?: () => void): void {
  if (hooksRegistered) return;
  hooksRegistered = true;

  for (const tableName of SYNCED_TABLES) {
    const table = getDexieTable(tableName);

    table.hook('creating', (_primKey, obj) => {
      if (isApplyingRemote) return;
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
      if (isApplyingRemote) return;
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
      if (isApplyingRemote) return;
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

export async function enqueueAllLocalRecords(): Promise<number> {
  const now = new Date().toISOString();
  const items: SyncOutboxItem[] = [];

  for (const tableName of SYNCED_TABLES) {
    const rows = await getDexieTable(tableName).toArray();
    for (const row of rows) {
      if (row.isDemo === true) continue;
      const recordId = String(row.id ?? '');
      if (!recordId) continue;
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

export async function pushOutbox(client: SupabaseClient, userId: string): Promise<number> {
  const pending = await db.syncOutbox.orderBy('queuedAt').toArray();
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
    if (error) throw error;
  }

  await db.transaction('rw', db.syncOutbox, async () => {
    const current = await db.syncOutbox.bulkGet(pending.map((item) => item.id));
    const uploadedIds = pending.filter((item, i) => {
      const latest = current[i];
      return latest && latest.queuedAt === item.queuedAt && latest.updatedAt === item.updatedAt &&
        latest.op === item.op && JSON.stringify(latest.payload) === JSON.stringify(item.payload);
    }).map((item) => item.id);
    await db.syncOutbox.bulkDelete(uploadedIds);
  });
  return pending.length;
}

export async function applyRemoteRow(row: RemoteSyncRow): Promise<boolean> {
  if (!SYNCED_TABLES.includes(row.table_name as SyncedTableName)) return false;
  const table = getDexieTable(row.table_name as SyncedTableName);
  const localRecord = await table.get(row.record_id);
  const action = shouldApplyRemoteRecord(localRecord, row.updated_at, row.deleted_at);

  if (action === 'skip') return false;

  const record = { ...row.payload, id: row.record_id, updatedAt: row.updated_at };
  const schema = row.table_name === 'workDays' ? workDaySchema
    : row.table_name === 'workSettings' ? workSettingsSchema : undefined;
  const parsed = action === 'upsert' ? schema?.safeParse(record) : undefined;
  if (parsed && !parsed.success) return false;

  isApplyingRemote = true;
  try {
    if (action === 'delete') {
      await table.delete(row.record_id);
    } else {
      await table.put(parsed?.data ?? record);
    }
    return true;
  } finally {
    isApplyingRemote = false;
  }
}

export async function pullRemoteChanges(
  client: SupabaseClient,
  userId: string,
  fullPull = false,
): Promise<number> {
  const sinceIso = fullPull ? null : localStorage.getItem(LAST_SYNC_KEY);
  let query = client
    .from('life_os_records')
    .select('user_id,table_name,record_id,payload,updated_at,deleted_at')
    .eq('user_id', userId)
    .order('updated_at', { ascending: true });

  if (sinceIso) {
    query = query.gte('updated_at', sinceIso);
  }

  const { data, error } = await query;
  if (error) throw error;

  let applied = 0;
  let maxUpdatedAt = sinceIso ?? '';
  for (const row of (data ?? []) as RemoteSyncRow[]) {
    const changed = await applyRemoteRow(row);
    if (changed) applied++;
    if (row.updated_at > maxUpdatedAt) {
      maxUpdatedAt = row.updated_at;
    }
  }

  localStorage.setItem(LAST_SYNC_KEY, maxUpdatedAt || new Date().toISOString());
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
