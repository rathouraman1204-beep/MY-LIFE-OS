begin;
-- Apply after Life OS 0010. Keep life_os_private outside the Data API's exposed schemas.
alter function public.set_updated_at() set search_path = '';
alter function public.bump_record_version() set search_path = '';

create schema life_os_private;
revoke all on schema life_os_private from public,anon,authenticated;
grant usage on schema life_os_private to authenticated,service_role;

-- Existing RLS policies retain their dependency on the same function OID.
alter function public.is_allowed_owner(uuid) set schema life_os_private;
alter function public.record_work_event(uuid,text,timestamptz,text,text) set schema life_os_private;
revoke all on function life_os_private.is_allowed_owner(uuid),
  life_os_private.record_work_event(uuid,text,timestamptz,text,text) from public,anon;
grant execute on function life_os_private.is_allowed_owner(uuid),
  life_os_private.record_work_event(uuid,text,timestamptz,text,text) to authenticated,service_role;

-- Public calls use the caller's rights. Both private helpers check the signed-in owner.
create function public.is_allowed_owner(p_uid uuid default auth.uid())
returns boolean language sql stable security invoker set search_path = '' as $$
 select life_os_private.is_allowed_owner(p_uid)
$$;
create function public.record_work_event(p_workplace uuid, p_transition text, p_occurred timestamptz, p_key text, p_device text)
returns jsonb language sql security invoker set search_path = '' as $$
 select life_os_private.record_work_event(p_workplace,p_transition,p_occurred,p_key,p_device)
$$;
revoke all on function public.is_allowed_owner(uuid),
  public.record_work_event(uuid,text,timestamptz,text,text) from public,anon;
grant execute on function public.is_allowed_owner(uuid),
  public.record_work_event(uuid,text,timestamptz,text,text) to authenticated,service_role;

commit;
