-- ============================================================================
-- LIFE OS V2.0 — Seed Data (Non-sensitive model pricing & policy defaults)
-- Contains ZERO personal records, emails, tokens, or financial data.
-- ============================================================================
begin;

insert into public.app_access_policy (id, mode)
values ('global', 'single_owner')
on conflict (id) do nothing;

insert into public.ai_pricing_config (
  model_id, provider, display_name, input_usd_per_1m, output_usd_per_1m, cached_input_usd_per_1m, is_active
) values
  ('deterministic-rules-v2', 'deterministic', 'Deterministic Local Engine', 0.0000, 0.0000, 0.0000, true),
  ('gemini-2.5-flash-lite', 'gemini', 'Gemini 2.5 Flash-Lite', 0.1000, 0.4000, 0.0250, true),
  ('gemini-2.5-flash', 'gemini', 'Gemini 2.5 Flash', 0.3000, 2.5000, 0.0750, true),
  ('gpt-4o-mini', 'openai', 'OpenAI GPT-4o-mini', 0.1500, 0.6000, 0.0750, true),
  ('gpt-5-mini', 'openai', 'OpenAI GPT-5-mini', 0.2500, 2.0000, 0.0300, true)
on conflict (model_id) do update set
  input_usd_per_1m = excluded.input_usd_per_1m,
  output_usd_per_1m = excluded.output_usd_per_1m,
  cached_input_usd_per_1m = excluded.cached_input_usd_per_1m,
  updated_at = now();

commit;
