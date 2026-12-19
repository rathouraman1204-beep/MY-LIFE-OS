-- Independent of the V2.1 endpoint. Keep prior conversations and quotas intact.
create index if not exists jarvis_openai_usage_recent on public.ai_usage_ledger(user_id,model_id,created_at desc)
  where provider='openai' and model_id='gpt-6-luna';

create unique index if not exists jarvis_openai_once on public.ai_usage_ledger(user_id,request_id)
  where provider='openai' and model_id='gpt-6-luna';

create or replace function public.jarvis_openai_reserve(
  p_owner uuid, p_request uuid, p_model text, p_estimate integer
) returns text language plpgsql security invoker set search_path = '' as $$
declare
  allocation jsonb; hold bigint;
  today_count int; recent_count int; today_tokens bigint; recent_tokens bigint;
  since timestamptz := now() - interval '24 hours';
begin
  if p_model is distinct from 'gpt-6-luna'
     or p_estimate is null or p_estimate not between 1 and 7200 then return 'invalid'; end if;
  perform pg_advisory_xact_lock(hashtextextended('jarvis:'||p_owner::text,0));
  if exists(select from public.ai_budget_config where user_id=p_owner and emergency_disable)
    then return 'disabled'; end if;
  if exists(select from public.ai_usage_ledger where provider='openai' and model_id='gpt-6-luna' and user_id=p_owner and request_id=p_request::text)
    then return 'duplicate'; end if;

  -- Count failed attempts too. While streaming, hold a conservative token reservation.
  select count(*), count(*) filter(where created_at > now()-interval '1 minute'),
         coalesce(sum(input_tokens+output_tokens),0),
         coalesce(sum(input_tokens+output_tokens) filter(where created_at > now()-interval '1 minute'),0)
    into today_count,recent_count,today_tokens,recent_tokens
    from public.ai_usage_ledger where provider='openai' and model_id='gpt-6-luna' and user_id=p_owner
      and model_id=p_model and created_at>since;
  if today_count>=80 or today_tokens+p_estimate>160000 then return 'daily'; end if;
  if recent_count>=8 or recent_tokens+p_estimate>7200 then return 'minute'; end if;
  -- GPT-6 Luna standard rates in USD per million tokens. Round up in paise.
  -- Hold the maximum bounded text request, including 896 output tokens. No paid tools.
  select ceil((7200 * 0.10 + 896 * 0.50) * usd_to_inr_rate * tax_multiplier / 10000)::bigint
    into hold from public.ai_budget_config where user_id=p_owner;
  allocation := public.reserve_ai_budget(p_owner,to_char(now() at time zone 'Asia/Kolkata','YYYY-MM'),
    'reasoning','openai',p_model,p_request::text,coalesce(hold,12));
  if (allocation->>'allowed') is distinct from 'true' then return 'budget'; end if;
  update public.ai_usage_ledger set input_tokens=p_estimate
    where id=(allocation->>'ledgerId')::uuid and user_id=p_owner;
  return 'ok';
end $$;

-- Persist both messages and settle usage together. Never recreate a deleted conversation.
create or replace function public.jarvis_openai_finish(
  p_owner uuid, p_request uuid, p_chat uuid, p_question text, p_answer text,
  p_input integer, p_output integer, p_sources jsonb
) returns uuid language plpgsql security invoker set search_path = '' as $$
declare
  model_name text; chat uuid := p_chat; stamp timestamptz := clock_timestamp();
begin
  update public.ai_usage_ledger
    set input_tokens=p_input, output_tokens=p_output,
        actual_paise=(select ceil((p_input*0.10+p_output*0.50)*usd_to_inr_rate*tax_multiplier/10000)::bigint
          from public.ai_budget_config where user_id=p_owner),
        status='reconciled',reconciled_at=stamp
    where provider='openai' and model_id='gpt-6-luna' and user_id=p_owner and request_id=p_request::text and status='reserved'
    returning model_id into strict model_name;
  if chat is null then
    insert into public.ai_conversations(user_id,title) values(p_owner,left(p_question,76))
      returning id into chat;
  else
    update public.ai_conversations set updated_at=stamp where id=chat and user_id=p_owner;
    if not found then raise exception 'Missing conversation'; end if;
  end if;
  insert into public.ai_messages(user_id,conversation_id,role,content,provider,model,created_at,structured_response)
    values(p_owner,chat,'user',p_question,'openai',model_name,stamp,null),
      (p_owner,chat,'assistant',p_answer,'openai',model_name,stamp + interval '1 microsecond',p_sources);
  return chat;
end $$;
revoke all on function public.jarvis_openai_reserve(uuid,uuid,text,integer),
  public.jarvis_openai_finish(uuid,uuid,uuid,text,text,integer,integer,jsonb) from public,anon,authenticated;
grant execute on function public.jarvis_openai_reserve(uuid,uuid,text,integer),
  public.jarvis_openai_finish(uuid,uuid,uuid,text,text,integer,integer,jsonb) to service_role;
