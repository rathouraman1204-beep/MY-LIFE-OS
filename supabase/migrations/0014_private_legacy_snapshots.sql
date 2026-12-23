-- Historical record versions for the V2 cutover. No client or sync API access.
-- Install after the private schema migration. Never put user data in migrations.
create table life_os_private.legacy_snapshots (
  user_id uuid not null references auth.users(id) on delete cascade,
  table_name text not null,
  record_id text not null,
  payload jsonb not null,
  updated_at timestamptz not null,
  deleted_at timestamptz,
  source_digest text not null check (source_digest ~ '^[0-9a-f]{64}$'),
  archived_at timestamptz not null default now(),
  primary key (user_id, table_name, record_id, source_digest)
);
alter table life_os_private.legacy_snapshots enable row level security;
revoke all on life_os_private.legacy_snapshots from public, anon, authenticated, service_role;
