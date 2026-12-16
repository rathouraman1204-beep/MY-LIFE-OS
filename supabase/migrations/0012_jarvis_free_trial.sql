-- Only the authenticated Edge Function may allocate or settle Groq requests.
-- Existing owner policies continue to govern reading and deleting conversations.
begin;
create index if not exists jarvis_usage_recent on public.ai_usage_ledger(user_id,model_id,created_at desc)
  where provider='groq';
create index if not exists jarvis_messages_recent on public.ai_messages(user_id,conversation_id,created_at desc);
create unique index if not exists jarvis_once on public.ai_usage_ledger(user_id,request_id)
  where provider='groq';

create or replace function public.jarvis_reserve(
  p_owner uuid, p_request uuid, p_model text, p_estimate integer
) returns text language plpgsql security invoker set search_path = '' as $$
declare
  today_count int; recent_count int; today_tokens bigint; recent_tokens bigint;
  since timestamptz := now() - interval '24 hours';
begin
  if p_model not in ('openai/gpt-oss-20b','openai/gpt-oss-120b')
     or p_estimate not between 1 and 7200 then return 'invalid'; end if;
  perform pg_advisory_xact_lock(hashtextextended('jarvis:'||p_owner::text,0));
  if exists(select from public.ai_budget_config where user_id=p_owner and emergency_disable)
    then return 'disabled'; end if;
  if exists(select from public.ai_usage_ledger where provider='groq' and user_id=p_owner and request_id=p_request::text)
    then return 'duplicate'; end if;

  -- Count failed attempts too. While streaming, hold a conservative token reservation.
  select count(*), count(*) filter(where created_at > now()-interval '1 minute'),
         coalesce(sum(input_tokens+output_tokens),0),
         coalesce(sum(input_tokens+output_tokens) filter(where created_at > now()-interval '1 minute'),0)
    into today_count,recent_count,today_tokens,recent_tokens
    from public.ai_usage_ledger where provider='groq' and user_id=p_owner
      and model_id=p_model and created_at>since;
  if today_count>=80 or today_tokens+p_estimate>160000 then return 'daily'; end if;
  if recent_count>=8 or recent_tokens+p_estimate>7200 then return 'minute'; end if;
  insert into public.ai_usage_ledger(user_id,billing_month,feature_bucket,provider,model_id,
      request_id,status,reserved_paise,actual_paise,input_tokens)
    values(p_owner,to_char(now() at time zone 'Asia/Kolkata','YYYY-MM'),'reasoning',
      'groq',p_model,p_request::text,'reserved',0,0,p_estimate);
  return 'ok';
end $$;

-- Persist both messages and settle usage together. Never recreate a deleted conversation.
create or replace function public.jarvis_finish(
  p_owner uuid, p_request uuid, p_chat uuid, p_question text, p_answer text,
  p_input integer, p_output integer, p_sources jsonb
) returns uuid language plpgsql security invoker set search_path = '' as $$
declare
  model_name text; chat uuid := p_chat; stamp timestamptz := clock_timestamp();
begin
  update public.ai_usage_ledger
    set input_tokens=coalesce(p_input,input_tokens), output_tokens=coalesce(p_output,0),
        status='reconciled',reconciled_at=stamp
    where provider='groq' and user_id=p_owner and request_id=p_request::text and status='reserved'
    returning model_id into strict model_name;
  if chat is null then
    insert into public.ai_conversations(user_id,title) values(p_owner,left(p_question,76))
      returning id into chat;
  else
    update public.ai_conversations set updated_at=stamp where id=chat and user_id=p_owner;
    if not found then raise exception 'Missing conversation'; end if;
  end if;
  insert into public.ai_messages(user_id,conversation_id,role,content,provider,model,created_at,structured_response)
    values(p_owner,chat,'user',p_question,'groq',model_name,stamp,null),
      (p_owner,chat,'assistant',p_answer,'groq',model_name,stamp + interval '1 microsecond',p_sources);
  return chat;
end $$;
grant select,insert,update on public.ai_conversations, public.ai_messages to service_role;
grant select on public.ai_budget_config to service_role;
revoke all on function public.jarvis_reserve(uuid,uuid,text,integer),
  public.jarvis_finish(uuid,uuid,uuid,text,text,integer,integer,jsonb) from public,anon,authenticated;
grant execute on function public.jarvis_reserve(uuid,uuid,text,integer),
  public.jarvis_finish(uuid,uuid,uuid,text,text,integer,integer,jsonb) to service_role;
commit;
