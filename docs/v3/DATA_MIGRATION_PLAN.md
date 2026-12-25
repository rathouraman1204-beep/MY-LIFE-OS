# LIFE OS V3.0 — Data Migration Plan

**Phase:** 0 plan  
**Current active stores:** Dexie/IndexedDB, browser `localStorage`, Android `SharedPreferences`, Supabase `life_os_records`  
**Target active stores:** Room, DataStore, Android Keystore, same Supabase project

No production schema will be changed by this plan. Destructive Room migrations are forbidden for user data.

---

## 1. Sources of truth today

### 1.1 Dexie databases

`src/db/workspace.ts` chooses one of:

| Condition | Database | Timer key | Quick-expense account key |
| --- | --- | --- | --- |
| `life_os_v2_workspace=separate` or no `life_verified_owner` | `life_os_db_v2` | `life_os_active_timer_v2` | `life_os_quick_expense_account_v2` |
| Previously verified owner upgrade path | `life_os_db` | `life_os_active_timer_v1` | `life_os_quick_expense_account` |

On Android, IndexedDB lives on origin `https://appassets.androidplatform.net`, not on the public website origin.

Importer must probe **both** database names. A leftover `life_os_db` can be stranded if the marker later became `separate`.

### 1.2 Dexie tables and keys

| Table | Primary key | Notes |
| --- | --- | --- |
| `preferences` | `'default'` | Includes theme, visualStyle, widgets, shortcuts, categories |
| `accounts` | UUID | `openingBalanceMinor` integer |
| `transactions` | UUID | income/expense/transfer, `importHash`, `amountMinor` |
| `budgets` | UUID | month + category, `__TOTAL__` allowed |
| `loans` | UUID | EMI fields; some numeric fields optional |
| `loanPayments` | UUID | may lack `updatedAt` |
| `savingsGoals` | UUID | `currentSavedMinor` |
| `savingsContributions` | UUID | may lack `updatedAt` |
| `subjects` | UUID | |
| `learningNodes` | UUID | nested `resources[]` |
| `studySessions` | UUID | may lack `updatedAt` |
| `activeTimer` | `'active'` | not synced, not in JSON backup |
| `codingItems` | UUID | |
| `projects` | UUID | nested `milestones[]`, `techStack[]` |
| `habits` | UUID | `scheduledDays[]` |
| `habitLogs` | UUID | unique habit+date in app logic |
| `goals` | UUID | nested milestones |
| `journalEntries` | UUID | nested prompts, tags, gratitude |
| `tasks` | UUID | overnight `crossesMidnight` |
| `syncOutbox` | `table:record` | not in JSON backup |
| `workDays` | ISO date string | not a UUID |
| `workSettings` | `'default'` | nested pay rule; leave units may be `0.5` |

Money is integer minor units. Preserve that exactly.

### 1.3 localStorage keys that hold user or session state

- `life_os_v2_workspace`
- `life_verified_owner`
- `life_initial_upload:<userId>`
- `life_os_last_sync_iso_v1:seq:<userId>`
- active timer JSON
- last quick-expense account
- `life-device-id`
- `life-push`
- `life-workplace-v2`
- `life-home:<owner>` (home GPS)
- `life-timer-notification`
- `attendance:<user>:<siteId>`
- workplace inside/outside and prompt keys
- `place-log:<user>`
- `home-review:<homeId>`
- Supabase auth token (library default key)

### 1.4 Android SharedPreferences

| File | Contents |
| --- | --- |
| `places` | work/home coordinates, history, pending attendance |
| `timer` | native timer state |
| `widgets` | snapshot + pending todo toggles |
| `reminders` | reminder queue |
| `feed_blocker` | protection rules, keywords, lists, counts |
| `assistant` | language / auto-listen |
| `snap_check` | diagnostic probe |
| `protection_health` | monitor events |

These must be migrated or continue to be read by the existing Java services.

### 1.5 Cloud

Shipping sync table: `public.life_os_records` with `(user_id, table_name, record_id)`.

Tombstones use `deleted_at`. Client pull cursor is `server_seq`.

Normalized tables exist but the current UI does not use them as the local source of truth.

JARVIS history lives in `ai_conversations` / `ai_messages`.

Work geofences live in `workplaces` and related API routes.

---

## 2. Room target model

Create Room entities that preserve:

- Existing IDs
- Foreign keys / logical relations (`accountId`, `loanId`, `habitId`, `subjectId`, `goalId`)
- Timestamps
- Demo flags
- Nested documents via type converters
- Sync metadata: `updatedAt`, dirty/outbox state, tombstones

Suggested extra Room tables:

- `sync_outbox`
- `sync_state` (cursor, last success, last error)
- `import_runs` (retry-safe migration log)

Indexes to recreate:

- transactions by date, account, type, category, `importHash`
- budgets by month+category
- habit logs by habit+date
- tasks by date/status
- learning nodes by subject/parent

`workDays.id` remains the date string.

Preferences can live in Room for synced profile fields and DataStore for device-only UI settings. Current prefs mix both; split carefully so cloud sync of `preferences` still works.

---

## 3. Migration procedure

### Step A — Preflight

1. Require the user to export a JSON backup if the old app can still open.
2. Record source database name, table counts, outbox count, and preference hash.
3. Copy the WebView IndexedDB / exported payload to app-private storage before transforming.
4. Do not delete the old store.

### Step B — Read

Preferred Android path for an in-place upgrade:

1. Open a temporary, locked-down WebView or a native extractor against the existing `appassets.androidplatform.net` IndexedDB.
2. Dump every Dexie table plus relevant localStorage keys.
3. Read Android SharedPreferences directly in native code.
4. If the user is signed in, keep the existing Supabase session if it can be moved into Encrypted storage / Keystore. If the session cannot be read from WebView storage, require one re-login rather than inventing a session.

If IndexedDB cannot be opened, fall back to:

- JSON backup import
- then a full Supabase pull for the owner account

Never treat an empty Room database as success if the old store was unreadable.

### Step C — Transform and write

1. Insert records in foreign-key-safe order: accounts before transactions, loans before payments, habits before logs, subjects before nodes, goals before linked contributions.
2. Preserve IDs. Do not regenerate UUIDs.
3. Skip nothing silently. Quarantine corrupt rows in an `import_rejects` table with reason.
4. Import `syncOutbox` after records, then replay or retain pending operations.
5. Apply pending widget todo toggles before first native widget render.
6. Merge timer state from localStorage, Dexie `activeTimer`, and Android `timer` prefs. Prefer the newest valid running/paused state.

### Step D — Validate

Compare:

- Per-table counts
- Transaction minor-unit sums
- Account list
- Task counts for today
- Habit and journal counts
- Work day counts
- Outbox remaining
- Preference visual style / profile name

If validation fails, keep the old store, mark migration failed, and allow retry.

### Step E — Cloud reconcile

1. After local import, pull `life_os_records`.
2. Do not silently overwrite newer local finance rows.
3. Upload only records that are local-only or locally newer under the approved conflict policy.
4. Keep demo records local.

### Step F — Cutover

Only after validation:

- Point UI, widgets, and JARVIS expense writes at Room
- Leave old IndexedDB in place for at least one successful upgrade cycle
- Then remove the bridge

---

## 4. Retry, backup, recovery

- Migration must be retry-safe. Re-running import must not duplicate IDs.
- Use insert-or-replace keyed by original primary key.
- Store `import_runs` with source counts, start/end, and status.
- JSON backup remains available from native Settings.
- If Room is corrupted, restore from the pre-migration copy or JSON backup.

Room schema changes after V3 ships must use additive migrations. `fallbackToDestructiveMigration` is forbidden for production user data.

---

## 5. Sync architecture after migration

```text
Compose UI
  → ViewModel
    → Repository
      → Room
        ↕
      Sync engine
        ↕
      Supabase
```

Requirements:

- Offline create/edit/view
- Outbox with retry
- Network awareness
- Pending indicators
- Tombstone deletes
- Owner isolation

Conflict rules to define before shipping native sync:

| Data | Proposed rule |
| --- | --- |
| Preferences / non-financial notes | Last-write-wins acceptable if timestamps are trustworthy |
| Tasks, habits, journal | Prefer field merge or last-write-wins with visible conflict log |
| Transactions, accounts, budgets, loans, savings, work days | No silent last-write-wins. Keep both versions or require review |
| Deletes | Tombstone wins only if delete timestamp is newer and the local row is not a newer edit |

The current client uses last-write-wins for all synced tables. V3 should improve this before claiming finance-safe sync.

---

## 6. Auth and secrets

- Continue using the publishable/anon key only.
- Move session tokens out of WebView `localStorage` into Keystore-backed storage.
- Preserve owner allowlist checks.
- Offline open can keep a previously verified owner, but native code should still bind records to that owner ID.
- Sign-out policy must be explicit: either keep local data for the same owner, or wipe on sign-out. Current app keeps IndexedDB after sign-out. Changing that is a product decision.

---

## 7. Special cases

1. **Two origins.** Website IndexedDB and Android WebView IndexedDB are different. A phone upgrade reads the Android origin.
2. **Preview package.** `life.os.mobile.preview` is the installed personal package. Migration must run inside that package to keep data.
3. **Unsynced outbox.** JSON backup does not contain it. Native upgrade must import it from Dexie.
4. **Home GPS.** Device-local. Do not upload during migration.
5. **Protection settings.** Device-local. Copy SharedPreferences as-is.
6. **JARVIS chats.** Already cloud-side for signed-in users. Native chat should read the same tables.
7. **Legacy snapshots.** `life_os_private.legacy_snapshots` is locked down and unused by the client. Do not depend on it for V3 import unless a later inspection of the live project proves otherwise.

---

## 8. Verification scenarios

- Fresh install, no old data
- Upgrade with `life_os_db_v2` only
- Upgrade with legacy `life_os_db`
- Upgrade with pending outbox
- Upgrade offline
- Interrupted import, then retry
- Signed-in owner with cloud records newer than local
- Local-only user with no Supabase config
- Corrupt row in one table
- Demo data present

Until these are executed on a device, data preservation is **not verified**.

---

## 9. Approvals required

Stop and ask before:

- Deleting IndexedDB or SharedPreferences
- Changing cloud schema
- Wiping local data on sign-out
- Shipping an APK with a new applicationId or signing key
