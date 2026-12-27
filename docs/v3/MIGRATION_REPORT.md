# LIFE OS V3 migration report

## What can move

A LIFE OS JSON backup can carry preferences, accounts, transactions, budgets, loans, loan payments, savings goals, savings contributions, subjects, learning nodes, study sessions, coding items, projects, habits, habit logs, goals, journal entries, tasks, work days, and work settings.

V3 import upserts by record id. Re-importing the same backup does not create a second copy of the same id. Import does not delete local rows that the backup does not mention.

After import, V3 inspects the file and reports:

- per-table source counts
- missing ids
- duplicate ids inside the file
- broken links, such as a transaction whose account is absent
- keys that V3 does not import

## What cannot move in place

The current Android app stores Dexie databases `life_os_db` and `life_os_db_v2` in its own private WebView storage. V3 installs as `life.os.mobile.v3`, so Android does not allow V3 to open those databases.

Changing the V3 package identity to the production package would be an in-place upgrade. That change is not approved, so it was not made.

## Records that are not in the JSON backup

- Dexie `activeTimer`
- sync outbox
- localStorage keys such as the last quick-expense account, workplace, and home location
- Android SharedPreferences for places, timer, widgets, reminders, and feed blocking
- Supabase session

These are reported as unsupported or absent. They are not silently treated as migrated.

## Verification status

The audit and Room reopen path have automated tests. A real phone backup has not been imported for this commit in this environment.
