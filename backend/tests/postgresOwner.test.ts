import fs from 'node:fs';
import { PGlite } from '@electric-sql/pglite';
import { pgcrypto } from '@electric-sql/pglite/contrib/pgcrypto';
import { it, expect } from 'vitest';

it('migrates V1, denies unregistered sessions, synchronizes reports, overnight attendance and notification leases', async () => {
  const db = new PGlite({ extensions: { pgcrypto } });
  const user = '00000000-0000-4000-8000-000000000001';
  const scalar = async (sql: string) =>
    (await db.query<{ result: unknown }>('select ' + sql + ' as result')).rows[0]?.result;
  try {
    await db.exec(`create publication supabase_realtime;create schema auth;
 create table auth.users(id uuid primary key, email text,email_confirmed_at timestamptz);
 create table auth.sessions(id uuid primary key,user_id uuid,not_after timestamptz);
 create role authenticated;create role anon;create role service_role bypassrls;
 create function auth.uid() returns uuid language sql stable as $$select '${user}'::uuid$$;
 create function auth.jwt() returns jsonb language sql stable as $$select '{"session_id":"${user}"}'::jsonb$$;
 grant usage on schema auth to authenticated;
 create schema storage;create table storage.buckets(id text primary key,name text,public boolean,file_size_limit bigint,allowed_mime_types text[]);
 create table storage.objects(bucket_id text,name text); create function storage.foldername(text) returns text[] language sql as $$select string_to_array($1,'/')$$;
 insert into auth.users values ('${user}','demo@example.test',now()); insert into auth.sessions values ('${user}','${user}',null);`);
    const folder = '../supabase/migrations/';
    for (const file of [
      '../src/sync/supabaseSetup.sql',
      ...fs
        .readdirSync(folder)
        .filter((n) => /^\d+_/.test(n))
        .sort()
        .map((n) => folder + n),
    ])
      await db.exec(fs.readFileSync(file, 'utf8'));
    expect(await scalar('public.is_allowed_owner()')).toBe(false);
    expect(
      await scalar("has_function_privilege('anon','public.sync_push_v2(uuid,text,jsonb)','execute')"),
    ).toBe(false);
    expect(
      await scalar(
        "has_column_privilege('authenticated','public.integration_connections','access_token_enc','select')",
      ),
    ).toBe(false);
    await db.exec(
      `insert into owner_allowlist(email,user_id) values ('demo@example.test','${user}');set role authenticated;`,
    );
    const push = async (tableName: string, recordId: string, payload: object, op = 'upsert') => {
      const item = {
        tableName,
        recordId,
        op,
        payload: { id: recordId, ...payload },
        idempotencyKey: crypto.randomUUID(),
      };
      return scalar(`sync_push_v2('${user}','phone','${JSON.stringify([item])}')`);
    };
    const report = () => scalar(`get_finance_monthly_report('${user}','2026-12')->'expenseMinor'`);
    const tx = {
      accountId: 'cash',
      type: 'expense',
      amountMinor: 15000,
      date: '2026-12-14',
      description: 'Fuel',
      category: 'Transport',
    };
    await push('transactions', 'a', tx);
    await push('accounts', 'cash', { name: 'Cash', type: 'cash' });
    expect(await report()).toBe(15000);
    await push('transactions', 'b', tx);
    expect(await report()).toBe(30000);
    await push('transactions', 'b', { ...tx, amountMinor: 20000 });
    await push('transactions', 'a', {}, 'delete');
    expect(await report()).toBe(20000);
    await db.exec(`insert into workplaces(id,user_id,name,latitude,longitude,geofence_enabled,opt_in_confirmed_at)
 values('${user}','${user}','Work',28,77,true,now())`);
    const event = (transition: string, time: string) =>
      scalar(
        `record_work_event('${user}','${transition}','2025-12-${time}Z','${transition}','phone')->>'processedStatus'`,
      );
    expect(await event('enter', '14T13:30')).toBe('processed');
    expect(await event('dwell', '14T13:35')).toBe('deduplicated');
    expect(await event('exit', '14T22:30')).toBe('processed');
    expect(await event('exit', '14T22:30')).toBe('deduplicated');
    expect(await scalar("(select id||' '||start_time||'-'||end_time from work_days)")).toBe(
      '2025-12-14 19:00-04:00',
    );
    await db.exec('reset role');
    const claim = () => scalar('(select count(*)::int from claim_due_notifications())');
    expect(await claim()).toBe(2);
    expect(await claim()).toBe(0);
    await db.exec("update scheduled_notifications set claimed_at=now()-interval '10 minutes'");
    expect(await claim()).toBe(2);
    await db.exec(`insert into public.user_sessions(user_id,session_key) values ('${user}','${user}'),('${user}','other');
      insert into public.user_sessions(user_id,session_key) values ('${user}','other')
      on conflict(user_id,session_key) do update set last_seen_at=now();`);
    expect(await scalar("(select count(*)::int from scheduled_notifications where category='security')")).toBe(1);
    await db.exec('delete from auth.sessions');
    expect(await scalar('public.is_allowed_owner()')).toBe(false);
  } finally {
    await db.close();
  }
}, 30000);
