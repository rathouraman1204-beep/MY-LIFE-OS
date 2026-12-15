begin;
-- A single transaction owns the event, completed shift and reminder.
create or replace function public.record_work_event(p_workplace uuid, p_transition text, p_occurred timestamptz, p_key text, p_device text)
returns jsonb language plpgsql security definer set search_path='' as $$
declare
  uid uuid := auth.uid();
  site public.workplaces%rowtype;
  prev public.geofence_events%rowtype;
  checkin timestamptz;
  day_id text;
  payload jsonb;
  zone text := 'Asia/Kolkata';
  hhmm text;
  note text;
begin
  if not public.is_allowed_owner(uid) then raise exception 'Owner required'; end if;
  if p_transition not in ('enter','dwell','exit') or p_occurred is null or p_occurred>now()+interval '5 minutes'
    or coalesce(length(p_key),0) not between 1 and 128 then raise exception 'Invalid event'; end if;
  perform pg_advisory_xact_lock(hashtext(uid::text));
  if exists(select from public.geofence_events where user_id=uid and idempotency_key=p_key) then
    return jsonb_build_object('processedStatus','deduplicated');
  end if;
  select * into strict site from public.workplaces where id=p_workplace and user_id=uid for update;
  if not site.is_active or not site.geofence_enabled or site.opt_in_confirmed_at is null then
    return jsonb_build_object('processedStatus','ignored_disabled');
  end if;
  select * into prev from public.geofence_events where user_id=uid and workplace_id=site.id
    and processed_status='processed' order by occurred_at desc limit 1;
  if prev.occurred_at>=p_occurred then raise exception 'Out-of-order event. Review attendance.'; end if;
  hhmm:=to_char(p_occurred at time zone zone,'HH24:MI');
  if p_transition in ('enter','dwell') then
    if prev.transition in ('enter','dwell') then
      return jsonb_build_object('processedStatus','deduplicated','workDayId',prev.resulting_work_day_id);
    end if;
    day_id:=to_char(p_occurred at time zone zone,'YYYY-MM-DD');
    note:='Arrival recorded at '||hhmm;
  else
    checkin:=prev.occurred_at;
    if checkin is null or prev.transition='exit' or p_occurred-checkin not between interval '1 minute' and interval '23 hours 59 minutes'
      then raise exception 'No matching open shift. Review attendance.'; end if;
    day_id:=prev.resulting_work_day_id;
    payload:=jsonb_strip_nulls(jsonb_build_object('id',day_id,'status','worked','units',1,
      'startTime',to_char(checkin at time zone zone,'HH24:MI'),'endTime',hhmm,'breakMinutes',0,
      'payRule',(select r.payload->'payRule' from public.life_os_records r where user_id=uid and
        table_name='workSettings' and record_id='default' and deleted_at is null),
      'notes','Automatic attendance','updatedAt',now()));
    insert into public.life_os_records(user_id,table_name,record_id,payload)
      values(uid,'workDays',day_id,payload);
    update public.work_days set workplace_id=site.id,check_in_source='geofence'
      where user_id=uid and id=day_id;
    note:='Departure recorded at '||hhmm;
  end if;
  insert into public.geofence_events(user_id,workplace_id,transition,occurred_at,device_id,idempotency_key,resulting_work_day_id)
    values(uid,site.id,p_transition,p_occurred,p_device,p_key,day_id);
  insert into public.scheduled_notifications(user_id,category,title,body,deep_link,scheduled_for,dedupe_key)
    values(uid,'attendance','Work attendance',note,'/work',now(),'work:'||p_key);
  return jsonb_build_object('processedStatus','processed','workDayId',day_id,'bannerMessage',note);
end $$;
revoke all on function public.record_work_event(uuid,text,timestamptz,text,text) from public,anon;
grant execute on function public.record_work_event(uuid,text,timestamptz,text,text) to authenticated;
create index if not exists geofence_last on public.geofence_events(user_id, workplace_id, occurred_at desc);

-- Keep authenticated sessions and push subscriptions associated. RLS checks the Auth session on each request.
alter table public.user_devices add column if not exists auth_session_id uuid;
alter table public.notification_preferences alter column lock_screen_privacy set default 'redacted';
revoke insert,update,delete on public.user_devices from authenticated;
create or replace function public.claim_due_notifications(p_limit integer default 50, p_worker_id text default 'cron-dispatcher')
returns setof public.scheduled_notifications language sql security definer set search_path='' as $$
  with due as (
    select n.id from public.scheduled_notifications n
    where ((n.status in ('pending','queued','snoozed','retry_scheduled') and (n.snoozed_until is null or n.snoozed_until<=now()))
      or (n.status='claimed' and n.claimed_at<now()-interval '5 minutes'))
      and n.scheduled_for<=now() and n.next_attempt_at<=now()
      and exists (select from public.owner_allowlist a where a.user_id=n.user_id and a.is_active)
    order by n.scheduled_for limit greatest(1,least(p_limit,100)) for update skip locked
  )
  update public.scheduled_notifications sn set status='claimed', claimed_at=now(), claimed_by=p_worker_id, updated_at=now()
    from due where sn.id=due.id returning sn.*;
$$;

-- Expire pushes immediately when Supabase removes a session.
create or replace function public.disable_signed_out_device() returns trigger
language plpgsql security definer set search_path='' as $$
begin
  update public.user_devices set is_active=false,web_push_subscription=null,push_fcm_token=null
    where user_id=old.user_id and auth_session_id=old.id;
  update public.user_sessions set revoked_at=now() where user_id=old.user_id and session_key=old.id::text;
  return old;
end $$;
revoke all on function public.disable_signed_out_device() from public,anon,authenticated;
create trigger life_os_signed_out after delete on auth.sessions for each row execute function public.disable_signed_out_device();

-- Repeated device heartbeats upsert the same session and do not generate alerts.
create or replace function public.notify_new_life_session() returns trigger
language plpgsql security definer set search_path='' as $$
begin
  if exists(select from public.user_sessions where user_id=new.user_id and (created_at,id)<(new.created_at,new.id) and revoked_at is null) then
    insert into public.scheduled_notifications(user_id, category, title, body, deep_link, scheduled_for, priority, dedupe_key)
      values(new.user_id,'security','New sign-in','Review your devices in Settings.',
        '/system/settings',now(),'urgent','session:'||new.id::text) on conflict do nothing;
  end if;
  return new;
end $$;
revoke all on function public.notify_new_life_session() from public,anon,authenticated;
create trigger life_os_new_session after insert on public.user_sessions
  for each row execute function public.notify_new_life_session();
commit;
