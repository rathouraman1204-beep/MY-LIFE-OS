# LIFE OS V2.0 — Database Schema Reference

**Engine:** PostgreSQL 15+ (Supabase Managed Postgres)  
**Timezone Convention:** `timestamptz` stored in UTC; date keys (`YYYY-MM-DD`) and month keys (`YYYY-MM`) interpreted in user's configured timezone (`Asia/Kolkata` default).  
**Monetary Convention:** All currency amounts stored as `bigint` in integer minor units (paise for `INR`: `₹150.00` = `15000`).  
**Security:** Row Level Security (`ALTER TABLE ... ENABLE ROW LEVEL SECURITY`) is enforced on every user-owned table using `auth.uid() = user_id` and single-owner guard `public.is_allowed_owner(auth.uid())`.

---

## 1. Compatibility & Sync Foundation (`0001_v2_foundation_and_compat.sql`)

| Table | Purpose | Key Columns |
| :--- | :--- | :--- |
| `public.life_os_records` | V1/V2 unified offline sync table | `(user_id, table_name, record_id)` PK, `payload jsonb`, `version bigint`, `server_seq bigint identity`, `device_id text`, `idempotency_key text`, `updated_at`, `deleted_at` |
| `public.sync_cursors` | Per-device sync progress | `(user_id, device_id)` PK, `last_server_seq bigint`, `last_synced_at` |
| `public.sync_conflicts` | Manual review queue for finance/attendance conflicts | `id uuid` PK, `user_id`, `table_name`, `record_id`, `local_payload jsonb`, `remote_payload jsonb`, `status ('pending'|'resolved')`, `resolution` |
| `public.owner_allowlist` | Private single-owner policy enforcement | `email text` PK, `user_id uuid`, `is_active boolean` |
| `public.app_access_policy` | Global single-owner vs multi-user switch | `id text` PK (`'global'`), `mode ('single_owner'|'multi_user')` |

---

## 2. Domain Tables Summary

### Domain A: User & System (`0002_domain_user_system.sql`)
- `profiles`: `user_id` PK/FK -> `auth.users`, `display_name`, `tagline`, `avatar_path`, `currency`, `timezone`, `wake_time`, `sleep_time`.
- `user_preferences`: theme, visual style, glass level, accent color, daily study target, emergency fund months target, dashboard widget config, custom categories.
- `user_devices`: `id uuid`, `user_id`, `device_fingerprint`, `platform ('android'|'web'|'desktop')`, `device_name`, `app_version`, `push_fcm_token`, `web_push_subscription jsonb`, `last_seen_at`, `is_active`.
- `user_sessions`: `id uuid`, `user_id`, `device_id`, `session_token_hash`, `ip_prefix`, `user_agent`, `created_at`, `last_seen_at`, `revoked_at`.
- `feature_flags`: per-user or global toggles (`ai_enabled`, `voice_enabled`, `geofence_enabled`, `gmail_sync_enabled`, `github_sync_enabled`, `n8n_enabled`).
- `notification_preferences`: per-category toggles, sound, vibration, priority, lock-screen privacy, quiet hours (`quiet_start`, `quiet_end`), shift-aware suppression.
- `integration_connections`: `provider ('google'|'github'|'n8n')`, `account_email_or_login`, `scopes text[]`, `access_token_enc`, `refresh_token_enc`, `token_expires_at`, `status`, `last_synced_at`.
- `audit_logs`: immutable security & mutation trail (`actor_user_id`, `action`, `entity_type`, `entity_id`, `metadata jsonb`, `created_at`).
- `data_backups`: backup metadata, storage path, checksum SHA-256, record counts.

### Domain B: Financial Management (`0003_domain_finance.sql`)
- `financial_accounts`: `id text`, `user_id`, `name`, `type ('bank'|'cash'|'savings'|'credit'|'other')`, `institution`, `opening_balance_minor bigint`, `color`, `is_archived`, `version`, `deleted_at`.
- `financial_categories`: user custom & default categories (`kind: 'expense'|'income'`), icon/color.
- `transactions`: `id text`, `user_id`, `type ('income'|'expense'|'transfer')`, `amount_minor bigint CHECK (amount_minor > 0)`, `account_id`, `to_account_id` (CHECK `type <> 'transfer' OR (to_account_id IS NOT NULL AND to_account_id <> account_id)`), `category`, `income_source`, `essentiality`, `tx_date`, `occurred_at`, `description`, `is_recurring`, `recurrence_rule`, `income_status`, `expected_amount_minor`, `import_hash` (unique partial index `(user_id, import_hash) WHERE import_hash IS NOT NULL AND deleted_at IS NULL`), `source_ref` (e.g. `'gmail:msg_id'`).
- `budgets`: `(user_id, month, category)` active uniqueness, `limit_minor bigint CHECK (limit_minor >= 0)`.
- `recurring_rules`: scheduled recurring income/expense/subscription templates.
- `loans` & `emi_schedules` & `loan_payments`: principal, rate, `emi_minor`, installment schedule, payment links to `transactions.id`.
- `savings_goals` & `savings_contributions`: target/saved minor units, monthly target, contribution link to `transactions.id`.
- `subscriptions`: merchant, `amount_minor`, billing cycle, next renewal date, auto-reminder days.
- `expense_attachments`: links `transactions.id` to `vault_files.id`.

### Domain C: Work, Attendance & Salary (`0004_domain_work_attendance_salary.sql`)
- `workplaces`: `id uuid`, `user_id`, `name`, `latitude double precision`, `longitude double precision`, `radius_meters integer`, `dwell_seconds integer`, `is_active`, `geofence_enabled`, `opt_in_confirmed_at`.
- `shift_templates` & `work_schedules`: configurable shift windows (including overnight shifts e.g. `19:00` to `04:00`), default break minutes, weekly off days.
- `work_settings`: configurable `pay_rule jsonb` (`basis: 'daily'|'hourly'|'monthly'`, `rateMinor`, `currency`, `paidDaysInMonth`, `paidLeaveMinutes`), `annual_paid_leave_days numeric(5,1)`.
- `work_days`: `(user_id, work_date)` unique, `status ('worked'|'paid_leave'|'unpaid_leave'|'day_off'|'holiday')`, `units numeric(3,1) CHECK (units IN (0.5, 1.0))`, `start_time`, `end_time`, `break_minutes`, `overtime_minutes`, `pay_rule_snapshot jsonb` (preserves historical rates!).
- `attendance_events`: `id uuid`, `user_id`, `workplace_id`, `work_date`, `event_type ('arrival'|'departure'|'break_start'|'break_end'|'manual_correction'|'undo')`, `source ('geofence'|'manual'|'system')`, `occurred_at`, `idempotency_key`, `is_temporary_exit`, `undone_by_event_id`.
- `leave_balances`: annual tracking of paid/unpaid/sick leave entitlement and usage.
- `salary_adjustments` & `payroll_runs`: bonuses, deductions, expected vs received salary reconciliation.

### Domains D, E, F, G, H, I (`0005_domains_growth_wellbeing_vehicle_vault.sql`)
- **Studies (D):** `subjects`, `learning_nodes` (hierarchical chapters/topics/subtopics + spaced repetition), `study_sessions`, `study_targets`, `exam_dates`, `college_admissions`.
- **Coding & Projects (E):** `coding_items`, `coding_sessions`, `projects`, `github_repositories`, `project_milestones`, `project_issues`, `github_events`.
- **Productivity (F):** `planner_tasks` (overnight `crosses_midnight`), `calendar_events`, `goals`, `habits`, `habit_logs`, `journal_entries`, `periodic_reviews`, `decision_journal`, `personal_commitments`.
- **Personal Care (G):** `care_routines`, `care_routine_logs`, `sleep_records`, `hydration_logs`, `meal_logs`, `exercise_logs`, `health_appointments`, `personal_essentials`.
- **Vehicles (H):** `vehicles`, `fuel_logs` (`linked_transaction_id` FK -> `transactions.id` prevents petrol duplicate!), `vehicle_service_schedules`, `vehicle_maintenance_logs`, `vehicle_compliance_docs`.
- **Document & Knowledge Vault (I):** `vault_folders`, `vault_files` (bucket `life-os-vault`), `knowledge_entries`, `vault_tags`, `record_links`.

### Notifications, Geofence, Automation, AI & Billing (`0006_notifications_ai_integrations_billing.sql`)
- `scheduled_notifications` & `notification_logs` (deduplication key, snooze/dismiss/read state, delivery attempts).
- `geofence_events` (raw arrival/departure event log with duplicate suppression & no continuous tracking).
- `automation_rules` & `automation_executions`.
- `ai_memories`, `ai_conversations`, `ai_messages`, `ai_pricing_config`, `ai_budget_config`, `ai_usage_ledger`.
- `email_triage_items` (Gmail proposed expenses/EMI/college alerts).
- `voice_commands` (transcript, language `en|hi|hinglish`, intent, idempotency, undo reference).
