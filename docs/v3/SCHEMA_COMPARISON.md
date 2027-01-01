# V2 / V3 schema comparison

## Current stores

| Store | Role | Keep? |
| --- | --- | --- |
| V2 Dexie | Hybrid app local store | Yes, until V2 is retired |
| `life_os_records` | Cloud sync source of truth for V2 and current V3 | Yes, recoverable compatibility layer |
| V2 domain tables | Server projections of some sync rows | Yes, do not delete |
| V3 Room | Android local store | Yes |

## Live staging owner data

`life_os_records`: 122 rows, 117 live. Domain `transactions`: 73 / 71 live. Domain `work_days`: 31. Domain `loans`: 0, while sync has 1 loan and 3 payments.

## Mapping rule

V3 Room IDs stay equal to V2 `record_id` values. Timestamps stay ISO strings locally and `timestamptz` in cloud rows. Soft deletes stay `deleted_at`.

## Recommended V3 cloud shape

Create new tables only after a copy-and-verify migration:

- `v3_accounts`, `v3_transactions`, `v3_loans`, `v3_loan_payments`, `v3_savings_goals`, `v3_savings_contributions`
- `v3_work_days`, `v3_work_settings`
- `v3_tasks`, `v3_habits`, `v3_habit_logs`, `v3_goals`, `v3_journal_entries`
- `v3_subjects`, `v3_study_sessions`
- `v3_sync_meta` for cursor, device, and conflict rows

Each table keeps the original text id, `user_id`, `created_at`, `updated_at`, `deleted_at`, and owner RLS.

## Migration order

1. Snapshot counts and finance totals from `life_os_records`.
2. Create V3 tables and owner policies.
3. Copy live and deleted rows, preserving ids.
4. Compare counts, ids, and transaction totals.
5. Point Android and the portal at V3 tables only after the comparison matches.
6. Leave `life_os_records` readable until that cutover is verified.

Do not drop V2 tables in this phase.
