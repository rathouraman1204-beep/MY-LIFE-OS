-- ============================================================================
-- LIFE OS V2.0 — Migration 0002: Domain A (User, Devices, Sessions, Security)
-- ============================================================================
begin;

create table if not exists public.profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null default 'Explorer' check (char_length(display_name) between 1 and 80),
  tagline text not null default 'Architect Your Future.' check (char_length(tagline) <= 140),
  avatar_path text,
  currency text not null default 'INR' check (currency ~ '^[A-Z]{3}$'),
  timezone text not null default 'Asia/Kolkata',
  wake_time text default '07:00' check (wake_time is null or wake_time ~ '^([01]\d|2[0-3]):[0-5]\d$'),
  sleep_time text default '23:00' check (sleep_time is null or sleep_time ~ '^([01]\d|2[0-3]):[0-5]\d$'),
  mfa_enabled boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.user_preferences (
  user_id uuid primary key references auth.users(id) on delete cascade,
  theme text not null default 'dark' check (theme in ('dark', 'light', 'system')),
  visual_style text not null default 'dusk' check (visual_style in ('classic', 'dusk', 'iron', 'daylight', 'graphite', 'sage')),
  classic_theme text default 'dark' check (classic_theme in ('dark', 'light', 'system')),
  glass_level text not null default 'medium' check (glass_level in ('off', 'subtle', 'medium', 'high')),
  accent_color text not null default 'indigo' check (accent_color in ('indigo', 'emerald', 'amber', 'cyan', 'rose')),
  daily_study_target_minutes integer not null default 120 check (daily_study_target_minutes between 0 and 1440),
  emergency_fund_months_target integer not null default 6 check (emergency_fund_months_target between 1 and 36),
  onboarding_completed boolean not null default false,
  reduced_motion boolean not null default false,
  notifications_enabled boolean not null default true,
  dashboard_widgets jsonb not null default '[]'::jsonb,
  custom_expense_categories text[] not null default '{}',
  custom_task_categories text[] not null default '{}',
  extra_settings jsonb not null default '{}'::jsonb,
  version bigint not null default 1,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.user_devices (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  device_fingerprint text not null,
  platform text not null check (platform in ('android', 'web', 'desktop', 'ios')),
  device_name text not null,
  device_model text,
  app_version text,
  timezone text not null default 'Asia/Kolkata',
  push_fcm_token text,
  web_push_subscription jsonb,
  is_active boolean not null default true,
  last_seen_at timestamptz not null default now(),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (user_id, device_fingerprint)
);

create table if not exists public.user_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  device_id uuid references public.user_devices(id) on delete set null,
  session_key text not null,
  ip_prefix text,
  user_agent text,
  is_current boolean not null default false,
  last_seen_at timestamptz not null default now(),
  revoked_at timestamptz,
  created_at timestamptz not null default now(),
  unique (user_id, session_key)
);

create table if not exists public.feature_flags (
  user_id uuid not null references auth.users(id) on delete cascade,
  flag_key text not null,
  enabled boolean not null default false,
  config jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now(),
  primary key (user_id, flag_key)
);

create table if not exists public.notification_preferences (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  category text not null,
  enabled boolean not null default true,
  sound_enabled boolean not null default true,
  vibration_enabled boolean not null default true,
  priority text not null default 'normal' check (priority in ('low', 'normal', 'high', 'urgent')),
  lock_screen_privacy text not null default 'full' check (lock_screen_privacy in ('full', 'redacted', 'hidden')),
  lead_minutes integer not null default 15 check (lead_minutes between 0 and 10080),
  repeat_rule text not null default 'none' check (repeat_rule in ('none', 'daily', 'weekly', 'monthly')),
  respect_quiet_hours boolean not null default true,
  quiet_hours_start text default '23:00',
  quiet_hours_end text default '07:00',
  shift_aware boolean not null default true,
  updated_at timestamptz not null default now(),
  unique (user_id, category)
);

create table if not exists public.integration_connections (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  provider text not null check (provider in ('google', 'github', 'n8n')),
  external_account_id text,
  account_label text,
  scopes text[] not null default '{}',
  access_token_enc text,
  refresh_token_enc text,
  token_expires_at timestamptz,
  status text not null default 'connected' check (status in ('connected', 'expired', 'revoked', 'error')),
  metadata jsonb not null default '{}'::jsonb,
  last_synced_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (user_id, provider)
);

create table if not exists public.audit_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  action text not null,
  entity_type text not null,
  entity_id text,
  severity text not null default 'info' check (severity in ('info', 'warn', 'critical')),
  metadata jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

create table if not exists public.data_backups (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  backup_type text not null check (backup_type in ('manual_json', 'scheduled_snapshot', 'pre_migration', 'account_export')),
  storage_path text,
  checksum_sha256 text not null,
  record_count integer not null default 0,
  size_bytes bigint not null default 0,
  status text not null default 'completed' check (status in ('pending', 'completed', 'failed')),
  created_at timestamptz not null default now()
);

-- Indexes
create index if not exists idx_user_devices_user_active on public.user_devices (user_id, is_active);
create index if not exists idx_user_sessions_user_active on public.user_sessions (user_id, revoked_at);
create index if not exists idx_audit_logs_user_created on public.audit_logs (user_id, created_at desc);
create index if not exists idx_data_backups_user_created on public.data_backups (user_id, created_at desc);

-- Triggers
drop trigger if exists trg_profiles_updated on public.profiles;
create trigger trg_profiles_updated before update on public.profiles for each row execute function public.set_updated_at();

drop trigger if exists trg_user_preferences_version on public.user_preferences;
create trigger trg_user_preferences_version before update on public.user_preferences for each row execute function public.bump_record_version();

drop trigger if exists trg_user_devices_updated on public.user_devices;
create trigger trg_user_devices_updated before update on public.user_devices for each row execute function public.set_updated_at();

drop trigger if exists trg_integration_connections_updated on public.integration_connections;
create trigger trg_integration_connections_updated before update on public.integration_connections for each row execute function public.set_updated_at();

-- RLS
do $$
declare
  tbl text;
begin
  foreach tbl in array array[
    'profiles', 'user_preferences', 'user_devices', 'user_sessions',
    'feature_flags', 'notification_preferences', 'integration_connections',
    'audit_logs', 'data_backups'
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

-- Never expose encrypted token columns to direct PostgREST client reads
revoke select (access_token_enc, refresh_token_enc) on table public.integration_connections from authenticated;

commit;
