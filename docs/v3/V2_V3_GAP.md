# LIFE OS V2 to V3 gap

**Checkpoint used:** `238073f` on `development/lifeos-v3-native`  
**Compared against:** hybrid V2 in `src/` and `android/`  
**Runtime QA in this environment:** not possible. No `/dev/kvm`, no CPU virtualization flags, no emulator binary, no attached device.

This is a source comparison. It is not a claim that V3 has been visually verified or that the product is complete.

## Safe data path

V3 installs as `life.os.mobile.v3`, beside the current app. Android does not let that package read the other app’s private WebView IndexedDB (`life_os_db`, `life_os_db_v2`).

Until a package-identity change is approved:

1. Export JSON from the current LIFE OS app.
2. Import that file in V3.
3. Compare the counts shown after import.
4. Do not wipe Room to retry. Import upserts by record id and keeps rows the backup does not replace.

JSON import logic is unchanged. Existing imported records are not rewritten by this pass.

Timer state and the sync outbox are not in the V2 JSON backup. Those cannot be recovered from a backup file.

## Present in both, with remaining V3 limits

| Area | V3 now | Still weaker than V2 or unverified on a phone |
| --- | --- | --- |
| Today, Money, drawer, search | Native screens | Today widgets are not the V2 12-widget layout |
| Transactions | Add with account/date/notes, month filter, CSV transfers | No recurrence editor |
| Accounts | Create/edit type, archive/restore, transfer | No per-account ledger drill-in |
| Budgets | Month field, overall `__TOTAL__`, remaining, overspend | No month-over-month chart |
| EMI | Create/edit, linked account, payment writes ledger, delete removes linked EMI expenses | Phone journey not re-run |
| Savings | Create with monthly target and date, contribute/withdraw as transfers, delete removes linked rows | Phone journey not re-run |
| Salary | One managed row per month; received updates expected; payment day | Imported salary rows with other descriptions stay separate |
| Work | Any date, V2 statuses, daily/hourly/monthly rule, day editor | GPS attendance not reconnected |
| Calendar | Month/week/day, salary, EMI, savings, goals, project deadlines | Day tap does not open Planner |
| Analytics / what-if | Savings rate, essential split, cash-flow scenario, EMI extra pay | No 6/12 month charts |
| Planner, habits, journal, goals, learning, projects, coding, focus | Local screens | Editors still thinner than V2 |
| Backups | JSON import/export and count text | Restore is upsert, not V2 replace |

## Missing, not abandoned silently

- In-place Dexie, localStorage, timer, outbox, and SharedPreferences migration
- Owner login and Supabase sync
- Cloud JARVIS, voice, assist tile
- V2 protection, place alerts, lock-screen timer, reminder queue, extra widgets
- Full V2 field parity on journal prompts, goal milestones, learning resources, habit schedules

These stay listed until they are implemented or the user accepts a different cut.

## Data risk

Do not delete the current LIFE OS app to “finish” migration. Keep that app until a phone import has been compared and the records still open after a restart.
