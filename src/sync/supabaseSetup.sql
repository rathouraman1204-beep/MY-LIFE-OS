-- Run in the SQL Editor for the Supabase project used by LIFE OS.
begin;

create table if not exists public.life_os_records (
  user_id uuid not null references auth.users(id) on delete cascade,
  table_name text not null,
  record_id text not null,
  payload jsonb not null,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,
  primary key (user_id, table_name, record_id)
);

alter table public.life_os_records enable row level security;
grant select, insert, update on table public.life_os_records to authenticated;

drop policy if exists "Users manage own life_os_records" on public.life_os_records;
create policy "Users manage own life_os_records"
  on public.life_os_records
  for all to authenticated
  using (auth.uid() = user_id)
  with check (auth.uid() = user_id);

do $$
begin
  if not exists (
    select 1 from pg_publication_tables
    where pubname = 'supabase_realtime'
      and schemaname = 'public'
      and tablename = 'life_os_records'
  ) then
    alter publication supabase_realtime add table public.life_os_records;
  end if;
end;
$$;

notify pgrst, 'reload schema';
commit;
