-- ============================================================================
-- LIFE OS V2.0 — Safe Rollback Script for V2 Bridge
-- Preserves V1 public.life_os_records untouched while resetting projected V2 rows
-- only for a targeted user or non-production rollback.
-- ============================================================================
-- Usage: Replace :target_user_id before running in staging/recovery.
begin;

-- Example rollback for a single user without dropping tables or V1 records:
-- delete from public.transactions where user_id = ':target_user_id';
-- delete from public.financial_accounts where user_id = ':target_user_id';
-- delete from public.budgets where user_id = ':target_user_id';
-- delete from public.work_days where user_id = ':target_user_id';
-- delete from public.planner_tasks where user_id = ':target_user_id';

select 'V1 public.life_os_records preserved intact' as rollback_guarantee;

commit;
