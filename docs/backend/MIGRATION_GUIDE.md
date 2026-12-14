# LIFE OS V2.0 — V1 to V2 Compatibility & Migration Guide

## 1. Migration Philosophy

1. **Zero Data Loss & Zero Production Side Effects:** Never run migrations directly against production until verified on a staging clone or synthetic test dataset.
2. **Dual-Path Compatibility:**
   - V1/V2 Dexie clients continue reading and writing `public.life_os_records` seamlessly.
   - Normalized V2 relational tables (`financial_accounts`, `transactions`, `work_days`, `subjects`, `projects`, etc.) receive projected data via an idempotent SQL bridge (`0007_v1_to_v2_migration_bridge.sql`) and TypeScript verification script (`backend/scripts/migrateV1ToV2.ts`).

---

## 2. Entity Mapping (V1 `life_os_records.table_name` -> V2 Relational Table)

| V1 Table Name | V2 Target Table | Strategy |
| :--- | :--- | :--- |
| `preferences` | `user_preferences` + `profiles` | Singleton `'default'` mapped to user row |
| `accounts` | `financial_accounts` | Direct column mapping + minor-unit integer preservation |
| `transactions` | `transactions` | Preserves `amountMinor`, `importHash`, transfer `toAccountId` |
| `budgets` | `budgets` | Mapped by `(user_id, month, category)` |
| `loans` / `loanPayments` | `loans` / `loan_payments` | Preserves installment counters & links |
| `savingsGoals` / `savingsContributions` | `savings_goals` / `savings_contributions` | Preserves minor units & links |
| `subjects` / `learningNodes` / `studySessions` | `subjects` / `learning_nodes` / `study_sessions` | Preserves hierarchy (`parentId`) & logged minutes |
| `codingItems` / `projects` | `coding_items` / `projects` (+ `project_milestones`) | Milestones normalized + JSON mirror kept |
| `habits` / `habitLogs` | `habits` / `habit_logs` | Preserves `scheduledDays` & streaks |
| `goals` / `journalEntries` / `tasks` | `goals` / `journal_entries` / `planner_tasks` | Preserves overnight `crossesMidnight` |
| `workDays` / `workSettings` | `work_days` / `work_settings` | Preserves historical `payRule` snapshot on each `work_day` |

---

## 3. Verification & Reconciliation Checklist

Before cutting over or enabling V2 relational queries for a migrated account:
1. **Record-Count Verification:** Compare `COUNT(*)` per `table_name` in `life_os_records` (excluding `deleted_at IS NOT NULL` and `isDemo = true`) against target V2 table counts.
2. **Financial Total Reconciliation (Exact Minor Units):**
   - `SUM(opening_balance_minor)` across `financial_accounts` must match V1 exactly.
   - `SUM(amount_minor)` grouped by `(type, income_status)` across `transactions` must match V1 with **0 paise drift**.
3. **Synthetic Migration Tests:** Run `npm run test` inside `backend/` (includes `migration.test.ts` validating synthetic V1 dataset projection, idempotent re-run, and rollback).

---

## 4. Rollback Plan

1. V1 `life_os_records` is **never truncated or mutated destructively** during migration.
2. If any V2 migration issue occurs:
   - Point frontend back to `life_os_records` sync (already active in `src/sync/syncEngine.ts`).
   - Execute `supabase/migrations/rollback_v2_bridge.sql` (or restore pre-migration `pg_dump` / JSON backup exported via `exportFullBackup()`).
