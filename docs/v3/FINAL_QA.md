# LIFE OS V3.0 testing report

**Source commit:** `2520adb3c4c783c32e384b4a55861028f6909a92`  
**Branch:** `development/lifeos-v3-native`  
**Package:** `life.os.mobile.v3`  
**Version:** `3.0.0` · versionCode `10`

This report separates tests that ran from tests that could not run. An unperformed test is not marked passed.

## Environment

| Check | Result |
| --- | --- |
| `/dev/kvm` | Missing |
| CPU `vmx`/`svm` | 0 |
| Android emulator binary | Not installed |
| `adb devices` | No device |
| Nested virtualization | Not enabled on this VM |

Screen, navigation, and on-device persistence QA were **not** performed here.

## Tests executed

| Suite | Result |
| --- | --- |
| `./gradlew testDebugUnitTest` | 22 tests, 0 failures, 0 errors, including JARVIS disconnect/preview and backup audit |
| Money, finance math, CSV, habits, planner, work pay, salary month reuse | Passed |
| Calendar salary-day clamp and project deadlines | Passed |
| Integrated salary, EMI, savings, task, calendar, cash-flow, and transfer balances | Passed |
| Input validation for dates, times, and amounts | Passed |
| Room reopen persistence and JSON import id preservation | Passed on Robolectric, not on a phone |
| `./gradlew assembleDebug` | Succeeded |
| `./gradlew assembleDebugAndroidTest` | Succeeded. Instrumented tests were not executed |
| `./gradlew assembleRelease` | Succeeded. Output is `app-release-unsigned.apk` |

## Not executed

- Compose UI tests on a device or emulator
- Navigation tap-through
- Notification delivery
- Force-stop and reopen on a phone
- Real V2 JSON backup import on a phone for this build
- Signed release install

## Modules in this build

Dashboard, calendar, salary and work, EMI, savings, transactions, accounts, budgets, life goals linked to savings, tasks, study timer and manual sessions, habits, journal, notifications, settings, and JSON backup import/export.

Salary, EMI, savings transfers, tasks, and deadlines feed the calendar, dashboard, reminders, and reviews from the same Room records.

## Not claimed

This commit is not a final delivery. Device QA, owner cloud credentials, release signing, and in-place Dexie access are still missing. JARVIS AI is intentionally deferred.

## Remaining limitations

- V3 cannot read the current app’s private Dexie databases while the package stays `life.os.mobile.v3`. Migration is JSON export from the current app, then import here.
- JSON restore upserts by id. It does not clear tables first.
- Cloud sync, owner login, and cloud JARVIS are not connected.
- V2 protection, place alerts, lock-screen timer, and extra widgets are not reconnected.
- The release APK is unsigned because this project has no release signing key. Do not change signing without approval.
- Phone QA steps are in `docs/v3/PHONE_QA.md`.
