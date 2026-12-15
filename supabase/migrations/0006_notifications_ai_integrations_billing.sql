-- ============================================================================
-- LIFE OS V2.0 — Migration 0006: Notifications, Geofence, Automations,
-- NEXUS AI, Voice, Email Triage, and Atomic INR AI Budget Guard
-- ============================================================================
begin;

-- ----------------------------------------------------------------------------
-- Idempotency keys for Edge Function API mutations
-- ----------------------------------------------------------------------------
create table if not exists public.idempotency_keys (
  user_id uuid not null references auth.users(id) on delete cascade,
  scope text not null,
  idempotency_key text not null,
  request_hash text not null,
  response_status integer not null,
  response_body jsonb not null,
  expires_at timestamptz not null default (now() + interval '24 hours'),
  created_at timestamptz not null default now(),
  primary key (user_id, scope, idempotency_key)
);

-- ----------------------------------------------------------------------------
-- Notification Queue & History
-- ----------------------------------------------------------------------------
create table if not exists public.scheduled_notifications (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category text not null,
  title text not null,
  body text not null,
  deep_link text not null default '/',
  priority text not null default 'normal' check (priority in ('low', 'normal', 'high', 'urgent')),
  dedupe_key text,
  scheduled_for timestamptz not null,
  snoozed_until timestamptz,
  repeat_rule text not null default 'none' check (repeat_rule in ('none', 'daily', 'weekly', 'monthly')),
  actions jsonb not null default '[]'::jsonb,
  status text not null default 'pending' check (status in ('pending', 'queued', 'sent', 'snoozed', 'dismissed', 'cancelled', 'failed')),
  attempt_count integer not null default 0,
  last_error text,
  sent_at timestamptz,
  read_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create unique index if not exists idx_scheduled_notifications_dedupe
  on public.scheduled_notifications (user_id, dedupe_key)
  where dedupe_key is not null and status in ('pending', 'queued', 'sent', 'snoozed');

create index if not exists idx_scheduled_notifications_due
  on public.scheduled_notifications (status, scheduled_for)
  where status in ('pending', 'snoozed');

create table if not exists public.notification_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  notification_id uuid references public.scheduled_notifications(id) on delete cascade,
  device_id uuid references public.user_devices(id) on delete set null,
  channel text not null check (channel in ('fcm', 'web_push', 'in_app', 'android_local')),
  status text not null check (status in ('delivered', 'failed', 'token_invalid', 'suppressed_quiet_hours')),
  error_code text,
  created_at timestamptz not null default now()
);

-- ----------------------------------------------------------------------------
-- Geofencing Events (arrival/departure only — never continuous breadcrumb trail)
-- ----------------------------------------------------------------------------
create table if not exists public.geofence_events (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  workplace_id uuid not null references public.workplaces(id) on delete cascade,
  transition text not null check (transition in ('enter', 'dwell', 'exit')),
  occurred_at timestamptz not null,
  device_id text,
  idempotency_key text not null,
  processed_status text not null default 'processed' check (processed_status in ('processed', 'deduplicated', 'ignored_temporary_exit', 'ignored_disabled')),
  resulting_work_day_id text,
  created_at timestamptz not null default now(),
  unique (user_id, idempotency_key)
);

-- ----------------------------------------------------------------------------
-- Configurable Automation Engine (WHEN event IF conditions THEN action)
-- ----------------------------------------------------------------------------
create table if not exists public.automation_rules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  trigger_type text not null check (trigger_type in ('event', 'schedule')),
  trigger_key text not null, -- e.g. 'geofence.arrival', 'github.build_failed', 'cron.daily'
  conditions jsonb not null default '[]'::jsonb,
  action_type text not null, -- Allowlisted action key
  action_params jsonb not null default '{}'::jsonb,
  is_enabled boolean not null default true,
  cooldown_seconds integer not null default 60 check (cooldown_seconds >= 0),
  last_triggered_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.automation_executions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  rule_id uuid not null references public.automation_rules(id) on delete cascade,
  idempotency_key text not null,
  status text not null check (status in ('succeeded', 'skipped', 'failed', 'rate_limited')),
  trigger_payload jsonb not null default '{}'::jsonb,
  result_summary jsonb not null default '{}'::jsonb,
  error_message text,
  executed_at timestamptz not null default now(),
  unique (user_id, rule_id, idempotency_key)
);

-- ----------------------------------------------------------------------------
-- NEXUS AI: Memory, Conversations, Voice, Email Triage & Budget Controls
-- ----------------------------------------------------------------------------
create table if not exists public.ai_memories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category text not null default 'preference',
  memory_key text not null,
  content text not null,
  source text not null default 'user' check (source in ('user', 'assistant_approved')),
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (user_id, memory_key)
);

create table if not exists public.ai_conversations (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null default 'NEXUS Session',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.ai_messages (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  conversation_id uuid not null references public.ai_conversations(id) on delete cascade,
  role text not null check (role in ('user', 'assistant', 'tool')),
  content text not null,
  structured_response jsonb,
  provider text,
  model text,
  estimated_paise integer not null default 0,
  created_at timestamptz not null default now()
);

create table if not exists public.ai_pricing_config (
  model_id text primary key,
  provider text not null check (provider in ('gemini', 'openai', 'deterministic')),
  display_name text not null,
  input_usd_per_1m numeric(10,4) not null,
  output_usd_per_1m numeric(10,4) not null,
  cached_input_usd_per_1m numeric(10,4) not null default 0,
  is_active boolean not null default true,
  updated_at timestamptz not null default now()
);

create table if not exists public.ai_budget_config (
  user_id uuid primary key references auth.users(id) on delete cascade,
  monthly_limit_paise bigint not null default 150000 check (monthly_limit_paise >= 0),
  reasoning_limit_paise bigint not null default 60000 check (reasoning_limit_paise >= 0),
  voice_limit_paise bigint not null default 20000 check (voice_limit_paise >= 0),
  document_limit_paise bigint not null default 15000 check (document_limit_paise >= 0),
  automation_limit_paise bigint not null default 20000 check (automation_limit_paise >= 0),
  reserve_limit_paise bigint not null default 35000 check (reserve_limit_paise >= 0),
  usd_to_inr_rate numeric(8,3) not null default 85.000 check (usd_to_inr_rate > 0),
  tax_multiplier numeric(5,3) not null default 1.180 check (tax_multiplier >= 1.000),
  emergency_disable boolean not null default false,
  updated_at timestamptz not null default now()
);

create table if not exists public.ai_usage_ledger (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  billing_month text not null check (billing_month ~ '^\d{4}-\d{2}$'),
  feature_bucket text not null check (feature_bucket in ('reasoning', 'voice', 'document', 'automation', 'reserve')),
  provider text not null,
  model_id text not null,
  request_id text not null,
  status text not null check (status in ('reserved', 'reconciled', 'released', 'failed')),
  reserved_paise bigint not null default 0 check (reserved_paise >= 0),
  actual_paise bigint not null default 0 check (actual_paise >= 0),
  input_tokens integer not null default 0,
  output_tokens integer not null default 0,
  cached boolean not null default false,
  created_at timestamptz not null default now(),
  reconciled_at timestamptz
);

create index if not exists idx_ai_usage_user_month
  on public.ai_usage_ledger (user_id, billing_month, feature_bucket, status);

create table if not exists public.email_triage_items (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  gmail_message_id text not null,
  thread_id text,
  sender text not null,
  subject text not null,
  received_at timestamptz not null,
  classification text not null check (classification in ('salary_credit', 'transaction_receipt', 'emi_reminder', 'subscription_renewal', 'college_admission', 'important', 'other')),
  extracted_payload jsonb not null default '{}'::jsonb,
  status text not null default 'pending' check (status in ('pending', 'accepted', 'ignored')),
  linked_transaction_id text,
  created_at timestamptz not null default now(),
  unique (user_id, gmail_message_id)
);

create table if not exists public.voice_commands (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  idempotency_key text not null,
  transcript text not null,
  detected_language text not null default 'en' check (detected_language in ('en', 'hi', 'hinglish', 'unknown')),
  intent text,
  execution_result jsonb not null default '{}'::jsonb,
  undo_payload jsonb,
  undone_at timestamptz,
  created_at timestamptz not null default now(),
  unique (user_id, idempotency_key)
);

-- ----------------------------------------------------------------------------
-- Atomic AI Budget Reservation & Reconciliation RPCs
-- ----------------------------------------------------------------------------
create or replace function public.reserve_ai_budget(
  p_user_id uuid,
  p_month text,
  p_bucket text,
  p_provider text,
  p_model_id text,
  p_request_id text,
  p_reserve_paise bigint
)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
  v_cfg public.ai_budget_config%rowtype;
  v_bucket_limit bigint;
  v_total_spent bigint;
  v_bucket_spent bigint;
  v_ledger_id uuid;
  v_threshold integer := 0;
begin
  -- Serialize reservations per user to prevent concurrent overspend races
  perform pg_advisory_xact_lock(hashtext(p_user_id::text || ':' || p_month));

  insert into public.ai_budget_config (user_id)
  values (p_user_id)
  on conflict (user_id) do nothing;

  select * into v_cfg from public.ai_budget_config where user_id = p_user_id;

  if v_cfg.emergency_disable then
    return jsonb_build_object('allowed', false, 'reason', 'AI_EMERGENCY_DISABLED');
  end if;

  v_bucket_limit := case p_bucket
    when 'reasoning' then v_cfg.reasoning_limit_paise
    when 'voice' then v_cfg.voice_limit_paise
    when 'document' then v_cfg.document_limit_paise
    when 'automation' then v_cfg.automation_limit_paise
    when 'reserve' then v_cfg.reserve_limit_paise
    else 0
  end;

  select
    coalesce(sum(case when status = 'reserved' then reserved_paise when status = 'reconciled' then actual_paise else 0 end), 0),
    coalesce(sum(case when feature_bucket = p_bucket then (case when status = 'reserved' then reserved_paise when status = 'reconciled' then actual_paise else 0 end) else 0 end), 0)
  into v_total_spent, v_bucket_spent
  from public.ai_usage_ledger
  where user_id = p_user_id and billing_month = p_month;

  if (v_total_spent + p_reserve_paise) > v_cfg.monthly_limit_paise then
    return jsonb_build_object(
      'allowed', false,
      'reason', 'MONTHLY_BUDGET_EXHAUSTED',
      'totalSpentPaise', v_total_spent,
      'monthlyLimitPaise', v_cfg.monthly_limit_paise
    );
  end if;

  if (v_bucket_spent + p_reserve_paise) > v_bucket_limit then
    return jsonb_build_object(
      'allowed', false,
      'reason', 'BUCKET_BUDGET_EXHAUSTED',
      'bucket', p_bucket,
      'bucketSpentPaise', v_bucket_spent,
      'bucketLimitPaise', v_bucket_limit
    );
  end if;

  insert into public.ai_usage_ledger (
    user_id, billing_month, feature_bucket, provider, model_id,
    request_id, status, reserved_paise
  ) values (
    p_user_id, p_month, p_bucket, p_provider, p_model_id,
    p_request_id, 'reserved', p_reserve_paise
  ) returning id into v_ledger_id;

  if v_cfg.monthly_limit_paise > 0 then
    v_threshold := floor(((v_total_spent + p_reserve_paise)::numeric / v_cfg.monthly_limit_paise::numeric) * 100)::integer;
  end if;

  return jsonb_build_object(
    'allowed', true,
    'ledgerId', v_ledger_id,
    'remainingMonthlyPaise', v_cfg.monthly_limit_paise - (v_total_spent + p_reserve_paise),
    'utilizationPercent', v_threshold
  );
end;
$$;

create or replace function public.reconcile_ai_budget(
  p_ledger_id uuid,
  p_actual_paise bigint,
  p_input_tokens integer,
  p_output_tokens integer,
  p_status text default 'reconciled'
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  update public.ai_usage_ledger
  set status = case when p_status in ('reconciled', 'released', 'failed') then p_status else 'reconciled' end,
      actual_paise = greatest(0, p_actual_paise),
      input_tokens = greatest(0, p_input_tokens),
      output_tokens = greatest(0, p_output_tokens),
      reconciled_at = now()
  where id = p_ledger_id;
end;
$$;

-- RLS
alter table public.ai_pricing_config enable row level security;
grant select on table public.ai_pricing_config to authenticated;
drop policy if exists "read_ai_pricing_config" on public.ai_pricing_config;
create policy "read_ai_pricing_config" on public.ai_pricing_config for select to authenticated using (true);

do $$
declare
  tbl text;
begin
  foreach tbl in array array[
    'idempotency_keys', 'scheduled_notifications', 'notification_logs',
    'geofence_events', 'automation_rules', 'automation_executions',
    'ai_memories', 'ai_conversations', 'ai_messages', 'ai_budget_config',
    'ai_usage_ledger', 'email_triage_items', 'voice_commands'
  ] loop
    execute format('alter table public.%I enable row level security;', tbl);
    execute format('grant select, insert, update, delete on table public.%I to authenticated;', tbl);
    execute format('drop policy if exists "owner_isolation_%s" on public.%I;', tbl, tbl);
    execute format(
      'create policy "owner_isolation_%s" on public.%I for all to authenticated using (auth.uid() = user_id and public.is_allowed_owner(auth.uid())) with check (auth.uid() = user_id and public.is_allowed_owner(auth.uid()));',
      tbl, tbl
    );
  end loop;
end;
$$;

commit;
