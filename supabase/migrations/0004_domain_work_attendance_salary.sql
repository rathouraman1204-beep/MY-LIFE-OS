-- ============================================================================
-- LIFE OS V2.0 — Migration 0004: Domain C (Work, Geofence Attendance & Salary)
-- ============================================================================
begin;

create table if not exists public.workplaces (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null check (char_length(trim(name)) between 1 and 80),
  address_label text,
  latitude double precision not null check (latitude between -90 and 90),
  longitude double precision not null check (longitude between -180 and 180),
  radius_meters integer not null default 150 check (radius_meters between 50 and 5000),
  dwell_seconds integer not null default 120 check (dwell_seconds between 0 and 1800),
  temporary_exit_grace_minutes integer not null default 20 check (temporary_exit_grace_minutes between 0 and 180),
  geofence_enabled boolean not null default false,
  opt_in_confirmed_at timestamptz,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.shift_templates (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  start_time text not null check (start_time ~ '^([01]\d|2[0-3]):[0-5]\d$'),
  end_time text not null check (end_time ~ '^([01]\d|2[0-3]):[0-5]\d$'),
  is_overnight boolean not null default false,
  default_break_minutes integer not null default 30 check (default_break_minutes between 0 and 480),
  standard_minutes integer not null default 480 check (standard_minutes between 30 and 1440),
  overtime_multiplier numeric(4,2) not null default 1.50 check (overtime_multiplier >= 1.00),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.work_schedules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  workplace_id uuid references public.workplaces(id) on delete set null,
  shift_template_id uuid references public.shift_templates(id) on delete set null,
  weekly_off_days integer[] not null default '{0}', -- 0=Sun..6=Sat
  effective_from date not null,
  effective_to date,
  is_active boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.work_settings (
  user_id uuid primary key references auth.users(id) on delete cascade,
  pay_rule jsonb, -- { basis, rateMinor, currency, paidDaysInMonth, paidLeaveMinutes }
  annual_paid_leave_days numeric(5,1) not null default 12.0 check (annual_paid_leave_days >= 0 and annual_paid_leave_days <= 366),
  overtime_enabled boolean not null default true,
  overtime_threshold_minutes integer not null default 480,
  version bigint not null default 1,
  updated_at timestamptz not null default now()
);

create table if not exists public.work_days (
  id text not null, -- YYYY-MM-DD (V1 compatible)
  user_id uuid not null references auth.users(id) on delete cascade,
  workplace_id uuid references public.workplaces(id) on delete set null,
  status text not null check (status in ('worked', 'paid_leave', 'unpaid_leave', 'day_off', 'holiday')),
  units numeric(3,1) not null check (units in (0.5, 1.0)),
  start_time text check (start_time is null or start_time ~ '^([01]\d|2[0-3]):[0-5]\d$'),
  end_time text check (end_time is null or end_time ~ '^([01]\d|2[0-3]):[0-5]\d$'),
  break_minutes integer not null default 0 check (break_minutes between 0 and 1439),
  worked_minutes integer check (worked_minutes is null or worked_minutes >= 0),
  overtime_minutes integer not null default 0 check (overtime_minutes >= 0),
  -- Historical pay rule snapshot preserves past earnings if future salary changes
  pay_rule_snapshot jsonb,
  estimated_pay_minor bigint,
  notes text not null default '',
  check_in_source text not null default 'manual' check (check_in_source in ('manual', 'geofence', 'imported')),
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create index if not exists idx_work_days_user_id_desc
  on public.work_days (user_id, id desc)
  where deleted_at is null;

create table if not exists public.attendance_events (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  workplace_id uuid references public.workplaces(id) on delete set null,
  work_day_id text not null,
  event_type text not null check (event_type in ('arrival', 'departure', 'break_start', 'break_end', 'manual_correction', 'undo')),
  source text not null check (source in ('geofence', 'manual', 'system')),
  occurred_at timestamptz not null,
  device_id text,
  idempotency_key text,
  is_temporary_exit boolean not null default false,
  undone_by_event_id uuid references public.attendance_events(id) on delete set null,
  metadata jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

create unique index if not exists idx_attendance_events_idempotency
  on public.attendance_events (user_id, idempotency_key)
  where idempotency_key is not null;

create index if not exists idx_attendance_events_user_day
  on public.attendance_events (user_id, work_day_id, occurred_at desc);

create table if not exists public.leave_balances (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  year integer not null check (year between 2020 and 2100),
  paid_entitled_days numeric(5,1) not null default 0,
  paid_used_days numeric(5,1) not null default 0,
  unpaid_used_days numeric(5,1) not null default 0,
  updated_at timestamptz not null default now(),
  unique (user_id, year)
);

create table if not exists public.salary_adjustments (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  month text not null check (month ~ '^\d{4}-\d{2}$'),
  kind text not null check (kind in ('bonus', 'deduction', 'overtime_payout', 'reimbursement')),
  amount_minor bigint not null check (amount_minor > 0),
  reason text not null,
  work_day_id text,
  created_at timestamptz not null default now()
);

create table if not exists public.payroll_runs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  month text not null check (month ~ '^\d{4}-\d{2}$'),
  worked_days numeric(5,1) not null default 0,
  paid_leave_days numeric(5,1) not null default 0,
  unpaid_leave_days numeric(5,1) not null default 0,
  overtime_minutes integer not null default 0,
  gross_expected_minor bigint not null default 0,
  bonuses_minor bigint not null default 0,
  deductions_minor bigint not null default 0,
  net_expected_minor bigint not null default 0,
  received_minor bigint not null default 0,
  linked_transaction_id text,
  status text not null default 'estimated' check (status in ('estimated', 'pending_credit', 'received', 'discrepancy')),
  calculated_at timestamptz not null default now(),
  unique (user_id, month)
);

-- Triggers
drop trigger if exists trg_workplaces_updated on public.workplaces;
create trigger trg_workplaces_updated before update on public.workplaces for each row execute function public.set_updated_at();

drop trigger if exists trg_work_settings_version on public.work_settings;
create trigger trg_work_settings_version before update on public.work_settings for each row execute function public.bump_record_version();

drop trigger if exists trg_work_days_version on public.work_days;
create trigger trg_work_days_version before update on public.work_days for each row execute function public.bump_record_version();

-- RLS
do $$
declare
  tbl text;
begin
  foreach tbl in array array[
    'workplaces', 'shift_templates', 'work_schedules', 'work_settings',
    'work_days', 'attendance_events', 'leave_balances',
    'salary_adjustments', 'payroll_runs'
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
