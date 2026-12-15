-- ============================================================================
-- LIFE OS V2.0 — Migration 0007: Idempotent V1 -> V2 Migration Bridge
-- Projects active records from public.life_os_records into normalized V2 tables
-- without touching or deleting V1 life_os_records rows.
-- ============================================================================
begin;

create or replace function public.migrate_v1_life_os_records(p_user_id uuid)
returns jsonb
language plpgsql
security definer
set search_path = public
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
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
  on conflict (user_id, id) do update set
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
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
    and exists (
      select 1 from public.financial_accounts fa
      where fa.user_id = r.user_id and fa.id = r.payload->>'accountId'
    )
  on conflict (user_id, id) do update set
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
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
  on conflict (user_id, id) do update set
    limit_minor = excluded.limit_minor,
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
    and r.deleted_at is null
  on conflict (user_id, id) do update set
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
    and r.deleted_at is null
    and coalesce((r.payload->>'isDemo')::boolean, false) = false
  on conflict (user_id, id) do update set
    status = excluded.status,
    title = excluded.title,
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

create or replace function public.verify_v1_v2_reconciliation(p_user_id uuid)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
  v1_tx_count bigint;
  v2_tx_count bigint;
  v1_tx_sum bigint;
  v2_tx_sum bigint;
begin
  select count(*), coalesce(sum((payload->>'amountMinor')::bigint), 0)
  into v1_tx_count, v1_tx_sum
  from public.life_os_records
  where user_id = p_user_id
    and table_name = 'transactions'
    and deleted_at is null
    and coalesce((payload->>'isDemo')::boolean, false) = false;

  select count(*), coalesce(sum(amount_minor), 0)
  into v2_tx_count, v2_tx_sum
  from public.transactions
  where user_id = p_user_id and deleted_at is null;

  return jsonb_build_object(
    'transactionsCountMatch', v1_tx_count = v2_tx_count,
    'v1TransactionCount', v1_tx_count,
    'v2TransactionCount', v2_tx_count,
    'transactionsMinorSumMatch', v1_tx_sum = v2_tx_sum,
    'v1TransactionsMinorSum', v1_tx_sum,
    'v2TransactionsMinorSum', v2_tx_sum
  );
end;
$$;

commit;
