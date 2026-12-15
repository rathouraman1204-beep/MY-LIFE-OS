-- ============================================================================
-- LIFE OS V2.0 — Migration 0005: Domains D..I (Studies, Coding/Projects,
-- Productivity, Personal Care, Vehicles, Document Vault + Private Buckets)
-- ============================================================================
begin;

-- ----------------------------------------------------------------------------
-- D. STUDIES AND EDUCATION
-- ----------------------------------------------------------------------------
create table if not exists public.subjects (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  color text not null default '#6366F1',
  target_hours_per_week numeric(5,2) not null default 5,
  description text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.learning_nodes (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  subject_id text not null,
  parent_id text,
  level text not null check (level in ('chapter', 'topic', 'subtopic')),
  title text not null,
  difficulty text not null default 'beginner' check (difficulty in ('beginner', 'intermediate', 'advanced')),
  status text not null default 'not_started' check (status in ('not_started', 'in_progress', 'review_needed', 'completed')),
  understanding integer not null default 3 check (understanding between 1 and 5),
  next_revision_date date,
  spaced_interval_days integer not null default 1,
  spaced_ease_factor numeric(4,2) not null default 2.50,
  study_minutes_logged integer not null default 0 check (study_minutes_logged >= 0),
  notes text,
  resources jsonb not null default '[]'::jsonb,
  milestone_label text,
  sort_order integer not null default 0,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id),
  foreign key (user_id, subject_id) references public.subjects(user_id, id) on delete cascade
);

create table if not exists public.study_sessions (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  subject_id text not null,
  topic_id text,
  mode text not null check (mode in ('stopwatch', 'pomodoro', 'manual')),
  started_at timestamptz not null,
  ended_at timestamptz not null,
  duration_minutes integer not null check (duration_minutes >= 0),
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.exam_dates (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  subject_id text,
  title text not null,
  exam_date date not null,
  exam_time text,
  syllabus_notes text,
  target_score text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.college_admissions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  institution_name text not null,
  program_name text not null,
  application_status text not null default 'researching' check (application_status in ('researching', 'in_progress', 'submitted', 'shortlisted', 'admitted', 'rejected')),
  application_deadline date,
  fee_target_minor bigint check (fee_target_minor is null or fee_target_minor >= 0),
  linked_savings_goal_id text,
  portal_url text,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ----------------------------------------------------------------------------
-- E. CODING AND PROJECT MANAGEMENT
-- ----------------------------------------------------------------------------
create table if not exists public.coding_items (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  kind text not null check (kind in ('language', 'course', 'exercise', 'skill')),
  title text not null,
  language text,
  progress_percent integer not null default 0 check (progress_percent between 0 and 100),
  exercises_completed integer not null default 0,
  target_exercises integer,
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.coding_sessions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  coding_item_id text,
  project_id text,
  language text not null,
  duration_minutes integer not null check (duration_minutes > 0),
  session_date date not null,
  notes text,
  created_at timestamptz not null default now()
);

create table if not exists public.projects (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null,
  stage text not null check (stage in ('idea', 'planning', 'in_progress', 'testing', 'completed')),
  github_url text,
  deadline date,
  tech_stack text[] not null default '{}',
  milestones jsonb not null default '[]'::jsonb,
  notes text,
  last_activity_at timestamptz not null default now(),
  inactivity_alert_days integer not null default 14,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.github_repositories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  project_id text,
  repo_full_name text not null, -- e.g. owner/repo
  default_branch text not null default 'main',
  is_private boolean not null default true,
  open_issues_count integer not null default 0,
  open_prs_count integer not null default 0,
  last_commit_at timestamptz,
  last_build_status text check (last_build_status in ('success', 'failure', 'in_progress', 'unknown')),
  last_release_tag text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (user_id, repo_full_name)
);

create table if not exists public.project_issues (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  project_id text not null,
  issue_type text not null check (issue_type in ('feature', 'bug', 'task')),
  title text not null,
  description text,
  status text not null default 'backlog' check (status in ('backlog', 'in_progress', 'blocked', 'done')),
  priority text not null default 'medium' check (priority in ('low', 'medium', 'high', 'critical')),
  github_issue_number integer,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.github_events (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  repo_id uuid references public.github_repositories(id) on delete cascade,
  delivery_id text not null,
  event_type text not null, -- push, workflow_run, pull_request, issues, release
  conclusion text,
  summary text not null,
  external_url text,
  raw_excerpt jsonb not null default '{}'::jsonb,
  occurred_at timestamptz not null default now(),
  unique (user_id, delivery_id)
);

-- ----------------------------------------------------------------------------
-- F. PERSONAL PRODUCTIVITY
-- ----------------------------------------------------------------------------
create table if not exists public.planner_tasks (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null,
  category text not null,
  priority text not null check (priority in ('low', 'medium', 'high')),
  status text not null check (status in ('todo', 'in_progress', 'done')),
  task_date date not null,
  due_date date,
  start_time text,
  end_time text,
  crosses_midnight boolean not null default false,
  block_type text not null check (block_type in ('task', 'work_shift', 'study', 'personal', 'break')),
  recurrence text not null default 'none' check (recurrence in ('none', 'daily', 'weekly')),
  linked_goal_id text,
  notes text,
  sort_order integer not null default 0,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.calendar_events (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null,
  starts_at timestamptz not null,
  ends_at timestamptz not null,
  all_day boolean not null default false,
  category text not null default 'personal',
  location text,
  reminder_minutes integer default 30,
  notes text,
  created_at timestamptz not null default now()
);

create table if not exists public.goals (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null,
  horizon text not null check (horizon in ('short_term', 'monthly', 'quarterly', 'yearly', 'long_term')),
  category text not null,
  priority text not null check (priority in ('low', 'medium', 'high')),
  target_date date,
  status text not null check (status in ('active', 'completed', 'paused')),
  progress_percent integer not null default 0 check (progress_percent between 0 and 100),
  milestones jsonb not null default '[]'::jsonb,
  linked_savings_goal_id text,
  linked_subject_id text,
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.habits (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  category text not null,
  frequency text not null check (frequency in ('daily', 'weekly', 'custom_days')),
  target_days_per_week integer not null default 7 check (target_days_per_week between 1 and 7),
  scheduled_days integer[],
  reminder_time text,
  notes text,
  archived boolean not null default false,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.habit_logs (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  habit_id text not null,
  log_date date not null,
  status text not null check (status in ('completed', 'skipped')),
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  primary key (user_id, id),
  foreign key (user_id, habit_id) references public.habits(user_id, id) on delete cascade
);

create table if not exists public.journal_entries (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  entry_date date not null,
  title text,
  content text not null,
  mood text check (mood is null or mood in ('calm', 'energized', 'focused', 'neutral', 'tired', 'stressed')),
  gratitude text[] not null default '{}',
  achievements text[] not null default '{}',
  challenges text,
  prompts jsonb not null default '{}'::jsonb,
  tags text[] not null default '{}',
  reflection_type text not null default 'daily' check (reflection_type in ('daily', 'weekly', 'monthly')),
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.decision_journal (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  title text not null,
  context text not null,
  options_considered text[] not null default '{}',
  chosen_option text not null,
  expected_outcome text,
  review_date date,
  actual_outcome text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

-- ----------------------------------------------------------------------------
-- G. PERSONAL CARE AND WELLBEING
-- ----------------------------------------------------------------------------
create table if not exists public.care_routines (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  routine_type text not null check (routine_type in ('morning', 'before_sleep', 'skincare', 'grooming', 'custom')),
  title text not null,
  steps jsonb not null default '[]'::jsonb, -- [{ id, label, productName }]
  reminder_time text,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.care_routine_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  routine_id uuid not null references public.care_routines(id) on delete cascade,
  log_date date not null,
  completed_step_ids text[] not null default '{}',
  completed_at timestamptz not null default now(),
  unique (user_id, routine_id, log_date)
);

create table if not exists public.sleep_records (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  sleep_start timestamptz not null,
  sleep_end timestamptz not null,
  duration_minutes integer not null check (duration_minutes > 0),
  quality_score integer check (quality_score between 1 and 5),
  is_night_shift_recovery boolean not null default false,
  notes text,
  created_at timestamptz not null default now()
);

create table if not exists public.wellbeing_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  log_kind text not null check (log_kind in ('hydration', 'meal', 'exercise', 'appointment')),
  log_date date not null,
  occurred_at timestamptz not null default now(),
  title text not null,
  quantity_numeric numeric(10,2),
  unit text,
  metadata jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);

create table if not exists public.personal_essentials (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  category text not null default 'skincare',
  expiry_date date,
  restock_date date,
  linked_transaction_id text,
  notes text,
  created_at timestamptz not null default now()
);

-- ----------------------------------------------------------------------------
-- H. VEHICLE MANAGEMENT (Links to transactions without duplication)
-- ----------------------------------------------------------------------------
create table if not exists public.vehicles (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  vehicle_type text not null default 'bike' check (vehicle_type in ('bike', 'scooter', 'car', 'other')),
  registration_number text,
  make_model text,
  odometer_km integer not null default 0 check (odometer_km >= 0),
  linked_loan_id text,
  is_primary boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.fuel_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  vehicle_id uuid not null references public.vehicles(id) on delete cascade,
  fill_date date not null,
  liters numeric(8,3) not null check (liters > 0),
  amount_minor bigint not null check (amount_minor > 0),
  odometer_km integer check (odometer_km is null or odometer_km >= 0),
  computed_mileage_kmpl numeric(6,2),
  -- Links existing petrol transaction instead of duplicating expense
  linked_transaction_id text,
  notes text,
  created_at timestamptz not null default now(),
  foreign key (user_id, linked_transaction_id) references public.transactions(user_id, id) on delete set null
);

create table if not exists public.vehicle_maintenance_logs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  vehicle_id uuid not null references public.vehicles(id) on delete cascade,
  service_date date not null,
  service_type text not null,
  odometer_km integer,
  cost_minor bigint check (cost_minor is null or cost_minor >= 0),
  next_service_date date,
  next_service_km integer,
  linked_transaction_id text,
  notes text,
  created_at timestamptz not null default now()
);

create table if not exists public.vehicle_compliance_docs (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  vehicle_id uuid not null references public.vehicles(id) on delete cascade,
  doc_type text not null check (doc_type in ('insurance', 'puc', 'rc', 'dl', 'loan_agreement', 'other')),
  policy_or_ref_number text,
  expires_on date,
  reminder_days_before integer not null default 15,
  vault_file_id uuid,
  created_at timestamptz not null default now()
);

-- ----------------------------------------------------------------------------
-- I. DOCUMENT AND KNOWLEDGE VAULT + PRIVATE STORAGE BUCKETS
-- ----------------------------------------------------------------------------
create table if not exists public.vault_folders (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  parent_id uuid references public.vault_folders(id) on delete cascade,
  name text not null,
  domain_tag text default 'general',
  created_at timestamptz not null default now(),
  unique (user_id, parent_id, name)
);

create table if not exists public.vault_files (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  folder_id uuid references public.vault_folders(id) on delete set null,
  bucket_id text not null default 'life-os-vault',
  storage_path text not null,
  file_name text not null,
  mime_type text not null,
  size_bytes bigint not null check (size_bytes > 0 and size_bytes <= 10485760), -- 10 MiB max
  sha256_checksum text,
  doc_category text not null default 'general' check (doc_category in ('receipt', 'certificate', 'study_material', 'college', 'vehicle', 'identity', 'work', 'general')),
  tags text[] not null default '{}',
  extracted_text text,
  ai_summary text,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (user_id, storage_path)
);

create index if not exists idx_vault_files_search
  on public.vault_files using gin (to_tsvector('english', coalesce(file_name, '') || ' ' || coalesce(extracted_text, '')));

create table if not exists public.knowledge_entries (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  folder_id uuid references public.vault_folders(id) on delete set null,
  title text not null,
  content_markdown text not null,
  tags text[] not null default '{}',
  linked_entity_type text,
  linked_entity_id text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.record_links (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  source_type text not null,
  source_id text not null,
  target_type text not null,
  target_id text not null,
  relation text not null default 'related',
  created_at timestamptz not null default now(),
  unique (user_id, source_type, source_id, target_type, target_id, relation)
);

-- RLS for all tables in migration 0005
do $$
declare
  tbl text;
begin
  foreach tbl in array array[
    'subjects', 'learning_nodes', 'study_sessions', 'exam_dates', 'college_admissions',
    'coding_items', 'coding_sessions', 'projects', 'github_repositories', 'project_issues', 'github_events',
    'planner_tasks', 'calendar_events', 'goals', 'habits', 'habit_logs', 'journal_entries', 'decision_journal',
    'care_routines', 'care_routine_logs', 'sleep_records', 'wellbeing_logs', 'personal_essentials',
    'vehicles', 'fuel_logs', 'vehicle_maintenance_logs', 'vehicle_compliance_docs',
    'vault_folders', 'vault_files', 'knowledge_entries', 'record_links'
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

-- Private storage buckets & object-level RLS
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values
  ('life-os-vault', 'life-os-vault', false, 10485760, array['application/pdf', 'image/png', 'image/jpeg', 'image/webp', 'text/plain', 'text/markdown', 'application/json']),
  ('life-os-avatars', 'life-os-avatars', false, 5242880, array['image/png', 'image/jpeg', 'image/webp'])
on conflict (id) do update set
  public = excluded.public,
  file_size_limit = excluded.file_size_limit,
  allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists "vault_objects_owner_policy" on storage.objects;
create policy "vault_objects_owner_policy"
  on storage.objects for all to authenticated
  using (
    bucket_id in ('life-os-vault', 'life-os-avatars')
    and (storage.foldername(name))[1] = auth.uid()::text
    and public.is_allowed_owner(auth.uid())
  )
  with check (
    bucket_id in ('life-os-vault', 'life-os-avatars')
    and (storage.foldername(name))[1] = auth.uid()::text
    and public.is_allowed_owner(auth.uid())
  );

commit;
