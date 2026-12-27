# Native rebuild plan

**Basis:** `docs/v3/V2_SOURCE_AUDIT.md`  
**Branch:** `development/lifeos-v3-native`  
**Do not modify:** `main`, `v3`, or the hybrid V2 app in `src/` and `android/`

The current V3 screens are a partial port. They are not the target product. The rebuild follows V2 behavior and moves that behavior into Kotlin layers.

## Architecture

```text
Compose UI
  -> ViewModel / StateFlow
    -> domain use cases and math
      -> repositories
        -> Room, DataStore, Keystore
        -> platform services: timer, reminders, widgets, places, protection
        -> cloud client, only after credentials exist
```

| Layer | Responsibility |
| --- | --- |
| Presentation | Screens, navigation, charts, empty/loading/error states |
| Domain | Money, finance, pay, habits, planner, insights, timer rules |
| Data | Room entities matching V2 records, backup import/export, outbox |
| Platform | Notifications, alarms, widgets, location, accessibility |

JARVIS stays behind `JarvisGateway`. No model calls in this phase.

## Migration path

1. Keep V2 installed.
2. Export a JSON backup from V2.
3. Import into V3 and audit counts, ids, and links.
4. Do not change `life.os.mobile.v3` unless an in-place Dexie upgrade is approved.
5. Device-only V2 state — timer, places, protection, reminder queue — cannot be read by the V3 package. Those settings are recreated in V3 after install.

## Build order

1. Domain math parity with V2 tests.
2. Today, financial overview, quick expense, and the full ledger.
3. Accounts, budgets, EMI, savings, analytics, what-if.
4. Planner, calendar, work month, reviews, insights.
5. Learning, focus, coding, projects, habits, goals, journal.
6. Settings, backups, demo seed, wipe.
7. Widgets, reminders, lock-screen timer, boot recovery.
8. Places, attendance, and protection, after device testing is possible.
9. Owner login and sync, after credentials are provided.
10. JARVIS AI remains deferred.

## Parity statuses to use at the end

- Fully implemented and tested
- Implemented but awaiting device verification
- Requires external credentials or hardware
- Technically incompatible, with a documented alternative

No APK is a completion signal. Device workflows stay unverified until a phone or emulator actually runs them.
