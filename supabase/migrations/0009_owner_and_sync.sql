begin;

-- Bootstrap an exact owner UID from a trusted SQL session. No first-user enrollment.
create or replace function public.is_allowed_owner(p_uid uuid default auth.uid())
returns boolean language sql stable security definer set search_path = '' as $$
  select coalesce(p_uid = auth.uid() and exists (
    select 1 from public.owner_allowlist o
    join auth.users u on u.id = o.user_id
    join auth.sessions s on s.user_id = u.id
    where o.is_active and o.user_id = p_uid and u.email_confirmed_at is not null
      and s.id::text = auth.jwt()->>'session_id'
      and (s.not_after is null or s.not_after > now())
      and not exists (select 1 from public.user_sessions r where r.user_id=p_uid
                      and r.session_key=s.id::text and r.revoked_at is not null)
  ), false);
$$;

-- Limit this change to Life OS functions. Keep unrelated project functions intact.
do $$
declare f regprocedure;
begin
  for f in select p.oid::regprocedure from pg_proc p where p.pronamespace='public'::regnamespace
    and p.proname in ('is_allowed_owner','sync_push_v2','get_finance_monthly_report',
      'claim_due_notifications','record_notification_delivery_result','reserve_ai_budget',
      'reconcile_ai_budget','migrate_v1_life_os_records','verify_v1_v2_reconciliation')
  loop
    execute format('revoke all on function %s from public, anon, authenticated',f);
    execute format('grant execute on function %s to service_role',f);
    execute format('alter function %s set search_path = pg_catalog, pg_temp',f);
  end loop;
end $$;
grant execute on function public.is_allowed_owner(uuid) to authenticated;
alter function public.sync_push_v2(uuid,text,jsonb) security invoker;
alter function public.get_finance_monthly_report(uuid,text) security invoker;
grant execute on function public.sync_push_v2(uuid,text,jsonb), public.get_finance_monthly_report(uuid,text) to authenticated;
grant usage on sequence public.life_os_records_server_seq_seq to authenticated;
revoke delete on public.life_os_records from authenticated;
revoke all on public.integration_connections, public.user_sessions, public.ai_usage_ledger,
 public.geofence_events, public.notification_logs from public, anon, authenticated;
grant select (id, user_id, provider, account_label, status, last_synced_at) on public.integration_connections to authenticated;
grant select (id, user_id, device_id, last_seen_at, revoked_at, created_at) on public.user_sessions to authenticated;
grant select on public.ai_usage_ledger, public.geofence_events, public.notification_logs to authenticated;
grant all on public.owner_allowlist, public.user_sessions, public.user_devices, public.ai_usage_ledger,
 public.scheduled_notifications, public.notification_logs, public.notification_preferences, public.profiles to service_role;
revoke insert, update, delete on public.financial_accounts, public.transactions, public.budgets,
 public.work_days, public.planner_tasks from authenticated;
alter table public.user_preferences drop constraint if exists user_preferences_visual_style_check;
alter table public.user_preferences add constraint user_preferences_visual_style_check
 check (visual_style in ('classic','dusk','iron','daylight','graphite','sage','orbit'));

-- Project one changed key at a time. The same implementation handles the initial backfill.
create or replace function public.project_life_records(p_user_id uuid, p_table text, p_id text)
returns jsonb
language plpgsql
security definer
set search_path = pg_catalog, pg_temp
as $$
declare
  v_accounts int := 0;
  v_transactions int := 0;
  v_budgets int := 0;
  v_work_days int := 0;
  v_tasks int := 0;
begin
  -- 1. Financial Accounts
  insert into public.financial_accounts (
    id, user_id, name, type, institution, opening_balance_minor, color, is_archived, created_at, updated_at
  )
  select
    r.record_id,
    r.user_id,
    coalesce(r.payload->>'name', 'Account'),
    coalesce(r.payload->>'type', 'bank'),
    r.payload->>'institution',
    coalesce((r.payload->>'openingBalanceMinor')::bigint, 0),
    coalesce(r.payload->>'color', '#6366F1'),
    coalesce((r.payload->>'isArchived')::boolean, false),
    coalesce((r.payload->>'createdAt')::timestamptz, r.created_at),
    r.updated_at
  from public.life_os_records r
  where r.user_id = p_user_id
    and r.table_name = 'accounts'
    and (p_table is null or (p_table = 'accounts' and r.record_id=p_id))
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
  on conflict (user_id, id) do update set
    deleted_at=null,
    name = excluded.name,
    type = excluded.type,
    institution = excluded.institution,
    opening_balance_minor = excluded.opening_balance_minor,
    color = excluded.color,
    is_archived = excluded.is_archived,
    updated_at = excluded.updated_at;
  get diagnostics v_accounts = row_count;

  -- 2. Transactions (only when referenced accounts exist)
  insert into public.transactions (
    id, user_id, type, amount_minor, account_id, to_account_id, category,
    income_source, essentiality, tx_date, occurred_at, description, notes,
    is_recurring, recurrence_rule, income_status, expected_amount_minor, import_hash,
    created_at, updated_at
  )
  select
    r.record_id,
    r.user_id,
    r.payload->>'type',
    (r.payload->>'amountMinor')::bigint,
    r.payload->>'accountId',
    r.payload->>'toAccountId',
    coalesce(r.payload->>'category', 'General'),
    r.payload->>'incomeSource',
    r.payload->>'essentiality',
    (r.payload->>'date')::date,
    coalesce((r.payload->>'occurredAt')::timestamptz, r.updated_at),
    coalesce(r.payload->>'description', 'Transaction'),
    r.payload->>'notes',
    coalesce((r.payload->>'isRecurring')::boolean, false),
    coalesce(r.payload->>'recurrenceRule', 'none'),
    r.payload->>'incomeStatus',
    (r.payload->>'expectedAmountMinor')::bigint,
    r.payload->>'importHash',
    coalesce((r.payload->>'createdAt')::timestamptz, r.created_at),
    r.updated_at
  from public.life_os_records r
  where r.user_id = p_user_id
    and r.table_name = 'transactions'
    and (p_table is null or (p_table = 'transactions' and r.record_id=p_id)
      or (p_table='accounts' and p_id in (r.payload->>'accountId', r.payload->>'toAccountId')))
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
    and (r.payload->>'toAccountId' is null or exists (
      select 1 from public.financial_accounts fa where fa.user_id=r.user_id and fa.id=r.payload->>'toAccountId'
    ))
    and exists (
      select 1 from public.financial_accounts fa
      where fa.user_id = r.user_id and fa.id = r.payload->>'accountId'
    )
  on conflict (user_id, id) do update set
    deleted_at=null,
    type=excluded.type, account_id=excluded.account_id, to_account_id=excluded.to_account_id,
    notes=excluded.notes, occurred_at=excluded.occurred_at, income_source=excluded.income_source,
    essentiality=excluded.essentiality, is_recurring=excluded.is_recurring, recurrence_rule=excluded.recurrence_rule,
    expected_amount_minor=excluded.expected_amount_minor, import_hash=excluded.import_hash,
    amount_minor = excluded.amount_minor,
    category = excluded.category,
    tx_date = excluded.tx_date,
    description = excluded.description,
    income_status = excluded.income_status,
    updated_at = excluded.updated_at;
  get diagnostics v_transactions = row_count;

  -- 3. Budgets
  insert into public.budgets (id, user_id, month, category, limit_minor, notes, created_at, updated_at)
  select
    r.record_id,
    r.user_id,
    r.payload->>'month',
    r.payload->>'category',
    coalesce((r.payload->>'limitMinor')::bigint, 0),
    r.payload->>'notes',
    coalesce((r.payload->>'createdAt')::timestamptz, r.created_at),
    r.updated_at
  from public.life_os_records r
  where r.user_id = p_user_id
    and r.table_name = 'budgets'
    and (p_table is null or (p_table = 'budgets' and r.record_id=p_id))
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
  on conflict (user_id, id) do update set
    deleted_at=null,
    month=excluded.month, category=excluded.category, limit_minor = excluded.limit_minor,
    notes = excluded.notes,
    updated_at = excluded.updated_at;
  get diagnostics v_budgets = row_count;

  -- 4. Work Days (preserving historical payRule snapshot)
  insert into public.work_days (
    id, user_id, status, units, start_time, end_time, break_minutes,
    pay_rule_snapshot, notes, updated_at
  )
  select
    r.record_id,
    r.user_id,
    r.payload->>'status',
    coalesce((r.payload->>'units')::numeric, 1.0),
    r.payload->>'startTime',
    r.payload->>'endTime',
    coalesce((r.payload->>'breakMinutes')::integer, 0),
    r.payload->'payRule',
    coalesce(r.payload->>'notes', ''),
    r.updated_at
  from public.life_os_records r
  where r.user_id = p_user_id
    and r.table_name = 'workDays'
    and (p_table is null or (p_table = 'workDays' and r.record_id=p_id))
    and r.deleted_at is null
  on conflict (user_id, id) do update set
    deleted_at=null,
    status = excluded.status,
    units = excluded.units,
    start_time = excluded.start_time,
    end_time = excluded.end_time,
    break_minutes = excluded.break_minutes,
    pay_rule_snapshot = coalesce(excluded.pay_rule_snapshot, public.work_days.pay_rule_snapshot),
    notes = excluded.notes,
    updated_at = excluded.updated_at;
  get diagnostics v_work_days = row_count;

  -- 5. Planner Tasks
  insert into public.planner_tasks (
    id, user_id, title, category, priority, status, task_date, due_date,
    start_time, end_time, crosses_midnight, block_type, recurrence,
    linked_goal_id, notes, sort_order, created_at, updated_at
  )
  select
    r.record_id,
    r.user_id,
    coalesce(r.payload->>'title', 'Task'),
    coalesce(r.payload->>'category', 'Personal'),
    coalesce(r.payload->>'priority', 'medium'),
    coalesce(r.payload->>'status', 'todo'),
    (r.payload->>'date')::date,
    (r.payload->>'dueDate')::date,
    r.payload->>'startTime',
    r.payload->>'endTime',
    coalesce((r.payload->>'crossesMidnight')::boolean, false),
    coalesce(r.payload->>'blockType', 'task'),
    coalesce(r.payload->>'recurrence', 'none'),
    r.payload->>'linkedGoalId',
    r.payload->>'notes',
    coalesce((r.payload->>'order')::integer, 0),
    coalesce((r.payload->>'createdAt')::timestamptz, r.created_at),
    r.updated_at
  from public.life_os_records r
  where r.user_id = p_user_id
    and r.table_name = 'tasks'
    and (p_table is null or (p_table = 'tasks' and r.record_id=p_id))
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
  on conflict (user_id, id) do update set
    deleted_at=null,
    status = excluded.status,
    task_date=excluded.task_date, due_date=excluded.due_date, category=excluded.category,
    priority=excluded.priority, crosses_midnight=excluded.crosses_midnight, block_type=excluded.block_type,
    notes=excluded.notes, recurrence=excluded.recurrence, linked_goal_id=excluded.linked_goal_id,
    sort_order=excluded.sort_order, title = excluded.title,
    start_time = excluded.start_time,
    end_time = excluded.end_time,
    updated_at = excluded.updated_at;
  get diagnostics v_tasks = row_count;

  return jsonb_build_object(
    'userId', p_user_id,
    'accountsMigrated', v_accounts,
    'transactionsMigrated', v_transactions,
    'budgetsMigrated', v_budgets,
    'workDaysMigrated', v_work_days,
    'tasksMigrated', v_tasks
  );
end;
$$;

revoke all on function public.project_life_records(uuid,text,text) from public, anon, authenticated;
create or replace function public.migrate_v1_life_os_records(p_user_id uuid)
returns jsonb language sql security definer set search_path='' as $$
 select public.project_life_records(p_user_id,null,null);
$$;

create or replace function public.on_life_record_changed()
returns trigger language plpgsql security definer set search_path='' as $$
declare target text;
begin
  target := case new.table_name when 'accounts' then 'financial_accounts' when 'transactions' then 'transactions'
    when 'workDays' then 'work_days' when 'tasks' then 'planner_tasks' when 'budgets' then 'budgets' end;
  if target is null then return new; end if;
  if new.deleted_at is not null or coalesce((new.payload->>'isDemo')::boolean,false) then
    execute format('update public.%I set deleted_at=$1 where user_id=$2 and id=$3', target)
      using coalesce(new.deleted_at,now()),new.user_id,new.record_id;
  else
    perform public.project_life_records(new.user_id,new.table_name,new.record_id);
  end if;
  return new;
end $$;
revoke all on function public.on_life_record_changed() from public,anon,authenticated;
create trigger project_life_record after insert or update on public.life_os_records
  for each row execute function public.on_life_record_changed();

-- Serialize same-owner upserts and reject stale V1 replay on reconnect.
create or replace function public.life_os_records_on_write()
returns trigger language plpgsql security definer set search_path='' as $$
begin
  if tg_op='UPDATE' then
    if (new.user_id,new.table_name,new.record_id) is distinct from (old.user_id,old.table_name,old.record_id) then
      raise exception 'Record identities are immutable';
    end if;
    if new.updated_at < old.updated_at then raise exception 'Newer cloud version exists. Refresh before retrying.'; end if;
    new.version:=old.version+1;
  else
    new.version:=1;
  end if;
  if new.updated_at>now()+interval '5 minutes' then raise exception 'Check the device clock'; end if;
  new.server_seq:=nextval(pg_get_serial_sequence('public.life_os_records','server_seq'));
  return new;
end $$;
revoke all on function public.life_os_records_on_write() from public,anon,authenticated;

create or replace function public.resolve_life_conflict(p_id uuid,p_resolution text,p_payload jsonb default null)
returns jsonb language plpgsql security invoker set search_path='' as $$
declare
 c public.sync_conflicts%rowtype;
 chosen jsonb;
 applied bigint;
begin
 select * into strict c from public.sync_conflicts
   where id=p_id and user_id=auth.uid() and status='pending' for update;
 chosen:=case p_resolution when 'keep_local' then c.local_payload when 'keep_remote' then c.remote_payload
   when 'merge' then p_payload end;
 if chosen is null or jsonb_typeof(chosen)<>'object' then raise exception 'Invalid resolution'; end if;
 update public.life_os_records set payload=chosen,updated_at=now()
   where user_id=c.user_id and table_name=c.table_name and record_id=c.record_id and version=c.server_version
   returning version into strict applied;
 update public.sync_conflicts set status='resolved',resolution=p_resolution,resolved_payload=chosen,resolved_at=now()
   where id=c.id;
 return jsonb_build_object('conflictId',c.id,'status','resolved','appliedVersion',applied);
end $$;
revoke all on function public.resolve_life_conflict(uuid,text,jsonb) from public,anon;
grant execute on function public.resolve_life_conflict(uuid,text,jsonb) to authenticated;

commit;
