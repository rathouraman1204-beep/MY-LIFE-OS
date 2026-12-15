-- ============================================================================
-- LIFE OS V2.0 — Migration 0003: Domain B (Financial Management, Minor Units)
-- ============================================================================
begin;

create table if not exists public.financial_accounts (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null check (char_length(trim(name)) between 1 and 80),
  type text not null check (type in ('bank', 'cash', 'savings', 'credit', 'other')),
  institution text,
  opening_balance_minor bigint not null default 0,
  currency text not null default 'INR' check (currency ~ '^[A-Z]{3}$'),
  color text not null default '#6366F1',
  is_archived boolean not null default false,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.financial_categories (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  kind text not null check (kind in ('expense', 'income')),
  name text not null check (char_length(trim(name)) between 1 and 50),
  icon text,
  color text,
  is_default boolean not null default false,
  created_at timestamptz not null default now(),
  unique (user_id, kind, name)
);

create table if not exists public.transactions (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  type text not null check (type in ('income', 'expense', 'transfer')),
  amount_minor bigint not null check (amount_minor > 0),
  account_id text not null,
  to_account_id text,
  category text not null check (char_length(trim(category)) between 1 and 60),
  income_source text check (income_source is null or income_source in ('salary', 'freelance', 'side_business', 'bonus', 'other')),
  essentiality text check (essentiality is null or essentiality in ('essential', 'discretionary')),
  payment_method text default 'upi' check (payment_method in ('upi', 'cash', 'card', 'netbanking', 'auto_debit', 'other')),
  upi_ref text,
  tx_date date not null,
  occurred_at timestamptz not null,
  description text not null check (char_length(trim(description)) between 1 and 200),
  notes text,
  is_recurring boolean not null default false,
  recurrence_rule text not null default 'none' check (recurrence_rule in ('none', 'weekly', 'monthly', 'yearly')),
  income_status text check (income_status is null or income_status in ('received', 'expected')),
  expected_amount_minor bigint check (expected_amount_minor is null or expected_amount_minor >= 0),
  import_hash text,
  source_ref text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id),
  foreign key (user_id, account_id) references public.financial_accounts(user_id, id) on delete restrict,
  foreign key (user_id, to_account_id) references public.financial_accounts(user_id, id) on delete restrict,
  constraint chk_transfer_accounts check (
    type <> 'transfer' or (to_account_id is not null and to_account_id <> account_id)
  )
);

create unique index if not exists idx_transactions_import_hash_unique
  on public.transactions (user_id, import_hash)
  where import_hash is not null and deleted_at is null;

create index if not exists idx_transactions_user_date
  on public.transactions (user_id, tx_date desc)
  where deleted_at is null;

create index if not exists idx_transactions_user_account
  on public.transactions (user_id, account_id, tx_date desc)
  where deleted_at is null;

create table if not exists public.budgets (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  month text not null check (month ~ '^\d{4}-\d{2}$'),
  category text not null,
  limit_minor bigint not null check (limit_minor >= 0),
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create unique index if not exists idx_budgets_active_unique
  on public.budgets (user_id, month, category)
  where deleted_at is null;

create table if not exists public.recurring_rules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  type text not null check (type in ('income', 'expense', 'transfer')),
  amount_minor bigint not null check (amount_minor > 0),
  account_id text not null,
  to_account_id text,
  category text not null,
  description text not null,
  frequency text not null check (frequency in ('weekly', 'monthly', 'yearly')),
  next_due_date date not null,
  is_active boolean not null default true,
  last_generated_date date,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.loans (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null check (char_length(trim(name)) between 1 and 80),
  lender text,
  principal_minor bigint check (principal_minor is null or principal_minor > 0),
  annual_interest_rate numeric(6,3) check (annual_interest_rate is null or (annual_interest_rate >= 0 and annual_interest_rate <= 100)),
  emi_minor bigint not null check (emi_minor > 0),
  total_installments integer check (total_installments is null or (total_installments > 0 and total_installments <= 600)),
  paid_installments integer not null default 0 check (paid_installments >= 0),
  start_date date not null,
  payment_day integer not null check (payment_day between 1 and 31),
  linked_account_id text,
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.emi_schedules (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  loan_id text not null,
  installment_number integer not null check (installment_number > 0),
  due_date date not null,
  amount_minor bigint not null check (amount_minor > 0),
  principal_component_minor bigint,
  interest_component_minor bigint,
  status text not null default 'upcoming' check (status in ('upcoming', 'paid', 'overdue', 'skipped')),
  paid_payment_id text,
  created_at timestamptz not null default now(),
  unique (user_id, loan_id, installment_number),
  foreign key (user_id, loan_id) references public.loans(user_id, id) on delete cascade
);

create table if not exists public.loan_payments (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  loan_id text not null,
  amount_minor bigint not null check (amount_minor > 0),
  payment_date date not null,
  transaction_id text,
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id),
  foreign key (user_id, loan_id) references public.loans(user_id, id) on delete cascade
);

create table if not exists public.savings_goals (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  category text not null,
  target_amount_minor bigint not null check (target_amount_minor > 0),
  current_saved_minor bigint not null default 0 check (current_saved_minor >= 0),
  monthly_target_minor bigint not null default 0 check (monthly_target_minor >= 0),
  target_date date not null,
  linked_account_id text,
  notes text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id)
);

create table if not exists public.savings_contributions (
  id text not null,
  user_id uuid not null references auth.users(id) on delete cascade,
  goal_id text not null,
  amount_minor bigint not null check (amount_minor > 0),
  contribution_date date not null,
  notes text,
  transaction_id text,
  version bigint not null default 1,
  deleted_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  primary key (user_id, id),
  foreign key (user_id, goal_id) references public.savings_goals(user_id, id) on delete cascade
);

create table if not exists public.subscriptions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  name text not null,
  merchant text,
  amount_minor bigint not null check (amount_minor > 0),
  billing_cycle text not null check (billing_cycle in ('weekly', 'monthly', 'quarterly', 'yearly')),
  next_renewal_date date not null,
  reminder_days_before integer not null default 3 check (reminder_days_before between 0 and 30),
  linked_account_id text,
  category text not null default 'Software & Tools',
  status text not null default 'active' check (status in ('active', 'paused', 'cancelled')),
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.expense_attachments (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  transaction_id text not null,
  vault_file_id uuid not null,
  created_at timestamptz not null default now(),
  unique (user_id, transaction_id, vault_file_id),
  foreign key (user_id, transaction_id) references public.transactions(user_id, id) on delete cascade
);

create table if not exists public.financial_reports_cache (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  month text not null check (month ~ '^\d{4}-\d{2}$'),
  income_minor bigint not null default 0,
  expected_income_minor bigint not null default 0,
  expense_minor bigint not null default 0,
  transfer_volume_minor bigint not null default 0,
  net_savings_minor bigint not null default 0,
  category_breakdown jsonb not null default '{}'::jsonb,
  computed_at timestamptz not null default now(),
  unique (user_id, month)
);

-- Version triggers
do $$
declare
  t text;
begin
  foreach t in array array[
    'financial_accounts', 'transactions', 'budgets', 'loans',
    'loan_payments', 'savings_goals', 'savings_contributions'
  ] loop
    execute format('drop trigger if exists trg_%s_version on public.%I;', t, t);
    execute format('create trigger trg_%s_version before update on public.%I for each row execute function public.bump_record_version();', t, t);
  end loop;
end;
$$;

-- RLS
do $$
declare
  tbl text;
begin
  foreach tbl in array array[
    'financial_accounts', 'financial_categories', 'transactions', 'budgets',
    'recurring_rules', 'loans', 'emi_schedules', 'loan_payments',
    'savings_goals', 'savings_contributions', 'subscriptions',
    'expense_attachments', 'financial_reports_cache'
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
