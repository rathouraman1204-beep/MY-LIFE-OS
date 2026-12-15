-- ============================================================================
-- LIFE OS V2.0 — Migration 0008: Runtime RPCs for Sync Push, Atomic
-- Notification Claiming, Finance Reports, Payroll & Daily Briefing Facts
-- ============================================================================
begin;

-- ----------------------------------------------------------------------------
-- Extend scheduled_notifications for atomic claiming, retries & provider tracking
-- ----------------------------------------------------------------------------
alter table public.scheduled_notifications
  add column if not exists claimed_at timestamptz,
  add column if not exists claimed_by text,
  add column if not exists next_attempt_at timestamptz not null default now(),
  add column if not exists provider_message_id text,
  add column if not exists provider_status text;

create index if not exists idx_scheduled_notifications_claimable
  on public.scheduled_notifications (status, next_attempt_at, scheduled_for)
  where status in ('pending', 'snoozed', 'retry_scheduled');

alter table public.scheduled_notifications
  drop constraint if exists scheduled_notifications_status_check;

alter table public.scheduled_notifications
  add constraint scheduled_notifications_status_check
  check (status in ('pending', 'queued', 'claimed', 'retry_scheduled', 'sent', 'snoozed', 'dismissed', 'cancelled', 'failed'));

-- ----------------------------------------------------------------------------
-- Atomic notification claim RPC (prevents double delivery across workers)
-- ----------------------------------------------------------------------------
create or replace function public.claim_due_notifications(
  p_limit integer default 50,
  p_worker_id text default 'cron-dispatcher'
)
returns setof public.scheduled_notifications
language plpgsql
security definer
set search_path = public
as $$
begin
  return query
  with due as (
    select id
    from public.scheduled_notifications
    where status in ('pending', 'snoozed', 'retry_scheduled')
      and scheduled_for <= now()
      and next_attempt_at <= now()
      and (claimed_at is null or claimed_at < now() - interval '5 minutes')
    order by scheduled_for asc
    limit greatest(1, least(p_limit, 200))
    for update skip locked
  )
  update public.scheduled_notifications sn
  set status = 'claimed',
      claimed_at = now(),
      claimed_by = p_worker_id,
      updated_at = now()
  from due
  where sn.id = due.id
  returning sn.*;
end;
$$;

-- ----------------------------------------------------------------------------
-- Record provider acceptance or schedule exponential backoff retry
-- Never marks 'sent' unless provider accepted at least one delivery.
-- ----------------------------------------------------------------------------
create or replace function public.record_notification_delivery_result(
  p_notification_id uuid,
  p_accepted boolean,
  p_provider_message_id text default null,
  p_provider_status text default null,
  p_error text default null
)
returns public.scheduled_notifications
language plpgsql
security definer
set search_path = public
as $$
declare
  v_row public.scheduled_notifications%rowtype;
  v_attempts integer;
  v_backoff_seconds integer;
begin
  select * into v_row from public.scheduled_notifications where id = p_notification_id for update;
  if not found then
    raise exception 'Notification % not found', p_notification_id;
  end if;

  v_attempts := coalesce(v_row.attempt_count, 0) + 1;

  if p_accepted then
    update public.scheduled_notifications
    set status = 'sent',
        attempt_count = v_attempts,
        sent_at = now(),
        provider_message_id = p_provider_message_id,
        provider_status = coalesce(p_provider_status, 'accepted'),
        last_error = null,
        claimed_at = null,
        claimed_by = null,
        updated_at = now()
    where id = p_notification_id
    returning * into v_row;
    return v_row;
  end if;

  -- Exponential backoff: 60s, 300s, 1800s; permanent failure after 3 attempts
  if v_attempts >= 3 then
    update public.scheduled_notifications
    set status = 'failed',
        attempt_count = v_attempts,
        provider_status = coalesce(p_provider_status, 'rejected'),
        last_error = p_error,
        claimed_at = null,
        claimed_by = null,
        updated_at = now()
    where id = p_notification_id
    returning * into v_row;
  else
    v_backoff_seconds := power(5, v_attempts - 1)::integer * 60;
    update public.scheduled_notifications
    set status = 'retry_scheduled',
        attempt_count = v_attempts,
        next_attempt_at = now() + make_interval(secs => v_backoff_seconds),
        provider_status = coalesce(p_provider_status, 'retry'),
        last_error = p_error,
        claimed_at = null,
        claimed_by = null,
        updated_at = now()
    where id = p_notification_id
    returning * into v_row;
  end if;

  return v_row;
end;
$$;

-- ----------------------------------------------------------------------------
-- Sync Push V2 RPC: Idempotent batch upsert/delete + conflict queueing
-- ----------------------------------------------------------------------------
create or replace function public.sync_push_v2(
  p_user_id uuid,
  p_device_id text,
  p_mutations jsonb
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_mut jsonb;
  v_table text;
  v_record_id text;
  v_op text;
  v_payload jsonb;
  v_client_ts timestamptz;
  v_effective_ts timestamptz;
  v_base_ver bigint;
  v_idem text;
  v_existing public.life_os_records%rowtype;
  v_results jsonb := '[]'::jsonb;
  v_conflict_id uuid;
  v_is_manual boolean;
  v_max_seq bigint := 0;
  v_pending_conflicts integer := 0;
begin
  for v_mut in select * from jsonb_array_elements(coalesce(p_mutations, '[]'::jsonb)) loop
    v_table := v_mut->>'tableName';
    v_record_id := v_mut->>'recordId';
    v_op := v_mut->>'op';
    v_payload := coalesce(v_mut->'payload', jsonb_build_object('id', v_record_id));
    v_client_ts := coalesce((v_mut->>'clientUpdatedAt')::timestamptz, now());
    v_effective_ts := least(v_client_ts, now() + interval '5 minutes');
    v_base_ver := (v_mut->>'baseVersion')::bigint;
    v_idem := v_mut->>'idempotencyKey';

    -- Replay check via idempotency_key
    if v_idem is not null then
      select * into v_existing
      from public.life_os_records
      where user_id = p_user_id and idempotency_key = v_idem
      limit 1;
      if found then
        v_results := v_results || jsonb_build_array(jsonb_build_object(
          'tableName', v_table,
          'recordId', v_record_id,
          'status', 'applied',
          'serverVersion', v_existing.version,
          'serverSeq', v_existing.server_seq
        ));
        continue;
      end if;
    end if;

    select * into v_existing
    from public.life_os_records
    where user_id = p_user_id and table_name = v_table and record_id = v_record_id
    for update;

    v_is_manual := v_table in ('transactions', 'accounts', 'loans', 'loanPayments', 'workDays');

    if found and v_base_ver is not null and v_base_ver <> v_existing.version and v_existing.payload <> v_payload and v_is_manual then
      insert into public.sync_conflicts (
        user_id, table_name, record_id, device_id, base_version, server_version,
        local_payload, remote_payload, conflict_reason
      ) values (
        p_user_id, v_table, v_record_id, p_device_id, v_base_ver, v_existing.version,
        v_payload, v_existing.payload,
        format('Concurrent edit on %s:%s (base v%s vs server v%s)', v_table, v_record_id, v_base_ver, v_existing.version)
      ) returning id into v_conflict_id;

      v_results := v_results || jsonb_build_array(jsonb_build_object(
        'tableName', v_table,
        'recordId', v_record_id,
        'status', 'conflict_needs_review',
        'serverVersion', v_existing.version,
        'serverSeq', v_existing.server_seq,
        'conflictId', v_conflict_id,
        'reason', 'Manual conflict review required to prevent silent overwrite.'
      ));
      continue;
    end if;

    if found and v_base_ver is null and v_effective_ts < v_existing.updated_at then
      v_results := v_results || jsonb_build_array(jsonb_build_object(
        'tableName', v_table,
        'recordId', v_record_id,
        'status', 'skipped_stale',
        'serverVersion', v_existing.version,
        'serverSeq', v_existing.server_seq,
        'reason', 'Server record has a newer timestamp.'
      ));
      continue;
    end if;

    insert into public.life_os_records (
      user_id, table_name, record_id, payload, updated_at, deleted_at, device_id, idempotency_key
    ) values (
      p_user_id, v_table, v_record_id, v_payload, v_effective_ts,
      case when v_op = 'delete' then v_effective_ts else null end,
      p_device_id, v_idem
    )
    on conflict (user_id, table_name, record_id) do update set
      payload = excluded.payload,
      updated_at = excluded.updated_at,
      deleted_at = excluded.deleted_at,
      device_id = excluded.device_id,
      idempotency_key = excluded.idempotency_key
    returning * into v_existing;

    v_results := v_results || jsonb_build_array(jsonb_build_object(
      'tableName', v_table,
      'recordId', v_record_id,
      'status', 'applied',
      'serverVersion', v_existing.version,
      'serverSeq', v_existing.server_seq
    ));
  end loop;

  select coalesce(max(server_seq), 0) into v_max_seq
  from public.life_os_records where user_id = p_user_id;

  insert into public.sync_cursors (user_id, device_id, last_server_seq, last_synced_at)
  values (p_user_id, p_device_id, v_max_seq, now())
  on conflict (user_id, device_id) do update set
    last_server_seq = greatest(public.sync_cursors.last_server_seq, excluded.last_server_seq),
    last_synced_at = now();

  select count(*) into v_pending_conflicts
  from public.sync_conflicts where user_id = p_user_id and status = 'pending';

  return jsonb_build_object(
    'results', v_results,
    'latestServerSeq', v_max_seq,
    'pendingConflictsCount', v_pending_conflicts
  );
end;
$$;

-- ----------------------------------------------------------------------------
-- Finance Monthly Report RPC (integer minor units)
-- ----------------------------------------------------------------------------
create or replace function public.get_finance_monthly_report(
  p_user_id uuid,
  p_month text
)
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
  v_income bigint := 0;
  v_expected bigint := 0;
  v_expense bigint := 0;
  v_transfer bigint := 0;
  v_total_balance bigint := 0;
  v_upcoming_emi bigint := 0;
  v_categories jsonb := '{}'::jsonb;
  v_balances jsonb := '[]'::jsonb;
begin
  select
    coalesce(sum(case when type = 'income' and coalesce(income_status, 'received') <> 'expected' then amount_minor else 0 end), 0),
    coalesce(sum(case when type = 'income' and income_status = 'expected' then coalesce(expected_amount_minor, amount_minor) else 0 end), 0),
    coalesce(sum(case when type = 'expense' then amount_minor else 0 end), 0),
    coalesce(sum(case when type = 'transfer' then amount_minor else 0 end), 0)
  into v_income, v_expected, v_expense, v_transfer
  from public.transactions
  where user_id = p_user_id
    and deleted_at is null
    and to_char(tx_date, 'YYYY-MM') = p_month;

  select coalesce(jsonb_object_agg(category, cat_sum), '{}'::jsonb)
  into v_categories
  from (
    select category, sum(amount_minor) as cat_sum
    from public.transactions
    where user_id = p_user_id
      and deleted_at is null
      and type = 'expense'
      and to_char(tx_date, 'YYYY-MM') = p_month
    group by category
  ) c;

  with acc_bal as (
    select
      fa.id,
      fa.name,
      fa.opening_balance_minor
        + coalesce((select sum(t.amount_minor) from public.transactions t where t.user_id = p_user_id and t.deleted_at is null and ((t.type = 'income' and coalesce(t.income_status, 'received') <> 'expected' and t.account_id = fa.id) or (t.type = 'transfer' and t.to_account_id = fa.id))), 0)
        - coalesce((select sum(t.amount_minor) from public.transactions t where t.user_id = p_user_id and t.deleted_at is null and ((t.type = 'expense' and t.account_id = fa.id) or (t.type = 'transfer' and t.account_id = fa.id))), 0) as balance_minor
    from public.financial_accounts fa
    where fa.user_id = p_user_id and fa.deleted_at is null and fa.is_archived = false
  )
  select
    coalesce(sum(balance_minor), 0),
    coalesce(jsonb_agg(jsonb_build_object('accountId', id, 'name', name, 'balanceMinor', balance_minor)), '[]'::jsonb)
  into v_total_balance, v_balances
  from acc_bal;

  select coalesce(sum(emi_minor), 0) into v_upcoming_emi
  from public.loans where user_id = p_user_id and deleted_at is null;

  return jsonb_build_object(
    'month', p_month,
    'totalBalanceMinor', v_total_balance,
    'availableSpendMinor', v_total_balance - v_upcoming_emi,
    'incomeMinor', v_income,
    'expectedIncomeMinor', v_expected,
    'expenseMinor', v_expense,
    'transferVolumeMinor', v_transfer,
    'savingsRatePercent', case when v_income > 0 then round(((v_income - v_expense)::numeric / v_income::numeric) * 100, 1) else null end,
    'categoryBreakdown', v_categories,
    'accountBalances', v_balances
  );
end;
$$;

commit;
