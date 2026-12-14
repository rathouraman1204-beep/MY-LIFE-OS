-- ============================================================================
-- LIFE OS V2.0 — Optional pg_cron + pg_net Schedules (Supabase Free Tier Ready)
-- Run manually after deploying Edge Functions and setting INTERNAL_CRON_SECRET.
-- ============================================================================

-- Enable extensions (available on Supabase Free Tier)
create extension if not exists pg_cron;
create extension if not exists pg_net;

-- Example: Dispatch due reminders, EMI checks, budget warnings & inactivity alerts every 15 mins
-- Replace <PROJECT_REF> and <INTERNAL_CRON_SECRET> in SQL Editor before enabling.
/*
select cron.schedule(
  'life-os-cron-dispatcher-15m',
  '*/15 * * * *',
  $$
  select net.http_post(
    url := 'https://<PROJECT_REF>.supabase.co/functions/v1/cron-dispatcher',
    headers := jsonb_build_object(
      'Content-Type', 'application/json',
      'X-Cron-Secret', '<INTERNAL_CRON_SECRET>'
    ),
    body := jsonb_build_object('job', 'dispatch_all')
  );
  $$
);
*/
