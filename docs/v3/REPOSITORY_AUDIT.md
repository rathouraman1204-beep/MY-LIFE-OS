# LIFE OS V3.0 — Repository Audit

**Phase:** 0 — Complete repository and system audit  
**Audit date:** 2026-12-24  
**Inspected branch:** `v3` at `397dc5e820d85c3f68b3018970c2ce9b9e4a1c76`  
**Working branch created for V3:** `development/lifeos-v3-native` (local; not pushed)  
**Method:** Source inspection of the cloned repository, plus executed frontend tests, backend tests, and a Vite production build. Device/runtime verification was not possible in this environment.

This document records what the repository actually contains. Feature classifications live in `FEATURE_INVENTORY.md`. Migration plans live in `NATIVE_MIGRATION_PLAN.md` and `DATA_MIGRATION_PLAN.md`.

---

## 1. Git branches

Remote: `https://github.com/rathouraman1204-beep/MY-LIFE-OS.git`

| Branch | SHA | Relationship |
| --- | --- | --- |
| `main` | `397dc5e` | Same commit as `v2` and `v3` |
| `v2` | `397dc5e` | Same commit as `main` and `v3` |
| `v3` | `397dc5e` | Same commit as `main` and `v2`. No V3 application code exists yet |
| `v2-backend` | `b4246b7` | Ancestor of `v3`. `v3` is 26 commits ahead |

Latest `v3` commit message: `Isolate V2 sync and local storage and protect legacy record snapshots`.

**Stable base for V3:** `origin/v3` / `origin/main` / `origin/v2` (identical). Production (`main`) was not modified.

**GitHub CLI:** not installed on this machine. Branch listing used `git ls-remote`.

**CI:** `.github/workflows/build-apk.yml` runs only on `push` to `main` and `workflow_dispatch`. It installs npm deps, runs `npm test`, and builds a signed APK with Gradle 8.10.2. If signing secrets are absent, the workflow generates a temporary keystore. That temporary signature cannot update an existing personal install.

---

## 2. Repository structure

Tracked files on `v3`: 339.

| Path | Role |
| --- | --- |
| `src/` | React 19 + TypeScript web application (current product UI) |
| `android/` | Java WebView shell, widgets, timers, protection, JARVIS assist panel |
| `supabase/` | V2 PostgreSQL migrations `0001`–`0014`, Edge Functions, tests |
| `backend/` | Isolated Node/SQLite V2 backend prototype. Not imported by `src/` |
| `contracts/` | OpenAPI, DTOs, `LifeOsV2Client`. Not imported by `src/` |
| `docs/backend/` | V2 backend handoff. Several files are stale relative to current `src/` and `android/` |
| Root Markdown (`README.md`, `ARCHITECTURE.md`, `DATA_MODEL.md`, `DESIGN_SYSTEM.md`, `IMPLEMENTATION_PLAN.md`, `TASKS.md`) | Largely V1 browser-app documentation. Stale versus the current hybrid V2.3 app |
| `public/` | PWA manifest, service worker, fonts |
| `.github/workflows/build-apk.yml` | APK CI on `main` |

There is **no Capacitor**. There is **no Kotlin**. There are **0** `.kt` files and **42** `.java` files under `android/`.

---

## 3. Current runtime architecture

The shipping Android app is a **custom Java WebView hybrid**, not a native UI application.

```text
Launcher alias (.Launcher, exported)
        ↓
MainActivity (Java)
        ↓
WebView loads https://appassets.androidplatform.net/
        ↓
Bundled Vite dist assets (IndexedDB / Dexie + React Router)
        ↓
window.prompt("lifeos:<command>", value) bridge
        ↓
Native Java: timers, widgets, reminders, places, FeedBlocker, AssistActivity
```

Evidence:

- `android/src/life/os/mobile/MainActivity.java` creates a full-screen `WebView`, enables JavaScript and DOM storage, and loads `https://appassets.androidplatform.net/`.
- `android/build.gradle` packages `../dist` as assets. `android/build-apk.sh` sets `VITE_DIRECT_ANDROID=1` then runs `npm run build`.
- `src/lib/androidTimers.ts` calls native commands through `window.prompt`.
- There is no `addJavascriptInterface` in `android/`.

The web/PWA build of the same React app can also run in a browser. Android-only routes (`/growth/feeds`) redirect home on the web because `directAndroid` is false.

**V3 implication:** the final app cannot keep this architecture. Temporary WebView bridges are allowed only to preserve data during migration.

---

## 4. Frontend architecture

| Item | Current implementation |
| --- | --- |
| UI | React 19, TypeScript, Vite 6, Tailwind CSS v4, Framer Motion, Recharts, Lucide |
| Routing | React Router v7 in `src/app/App.tsx` |
| Local database | Dexie / IndexedDB (`src/db/database.ts`) |
| Validation | Zod (`src/types/schemas.ts`) |
| Ephemeral UI state | Zustand (`src/stores/`) |
| Cloud | `@supabase/supabase-js` |
| Tests | Vitest + jsdom + fake-indexeddb |

### Routes actually registered

From `src/app/App.tsx`:

- `/` Today / Mission Control
- `/finance/overview`, `/finance/quick-expense`, `/finance/transactions`, `/finance/accounts`, `/finance/budgets`, `/finance/emi-debt`, `/finance/savings`, `/finance/analytics`, `/finance/simulator`
- `/growth/learning`, `/growth/feeds` (Android only), `/growth/timer`, `/growth/coding`, `/growth/projects`, `/growth/habits`, `/growth/goals`, `/growth/journal`
- `/planning/daily`, `/planning/calendar`, `/work`, `/planning/weekly-review`, `/planning/monthly-review`
- `/system/settings`, `/system/backups`
- `/system/sync` redirects to `/system/settings`
- Unknown paths redirect to `/`

JARVIS is not a route. It opens as the Nexus modal from `AppShell.tsx`.

### Navigation today

- Desktop (`lg+`): collapsible left sidebar listing `NAV_SECTIONS`.
- Mobile: `MobileDock.tsx` default is **Today | Money | [+] | Work | More**. The two shortcuts are customizable.
- Plus button actions (`AppShell.tsx` `QUICK_ACTIONS`): quick expense, transaction, work attendance, add a task. Free-text expense capture is also available.
- Search: `CommandPalette.tsx` searches pages and quick actions only. It does not search tasks, notes, expenses, or other records.

---

## 5. Android architecture

| Item | Current implementation |
| --- | --- |
| Language | Java 8 source/target |
| UI toolkit | Android Views + WebView. No Compose, no Glance |
| Gradle | AGP 8.8.2, compile/target 35, minSdk 26, versionCode 19, versionName `2.3-preview.6` |
| Package | namespace `life.os.mobile`; applicationId default `life.os.mobile`, preview override `life.os.mobile.preview` |
| Wrapper | No Gradle wrapper in repo. Build expects Gradle 8.10.2 on PATH |
| Runtime dependency | `androidx.work:work-runtime:2.10.1` only |

### Native Java components that must survive V3

These talk to Android APIs and are already native:

- `FeedBlocker` AccessibilityService
- `OverlayService` foreground monitor
- `ProtectionWorker` WorkManager health check
- `BootCompletedReceiver`
- Widgets: `TodoWidgetProvider`, `ExpenseWidgetProvider`, `TimerWidgetProvider`
- `Timers`, `Reminders`, `Places`
- `AssistActivity`, `JarvisTile`, speech, TTS
- `ProtectedBrowser` (script-disabled WebView reader)
- `OEMCompatibilityManager`, `PermissionManager`, `ServiceHealthManager`

### Manifest permissions

`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `INTERNET`, `VIBRATE`, `WAKE_LOCK`, `POST_NOTIFICATIONS`, `SCHEDULE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`, `ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`, `RECORD_AUDIO`.

`allowBackup="false"`. `usesCleartextTraffic="false"`.

Not present: FCM, Play `GeofencingClient`, VPN/DNS filter, `SYSTEM_ALERT_WINDOW` for the product UI.

---

## 6. Local data

Active store: Dexie. Database name depends on first-run markers in `src/db/workspace.ts`:

- Fresh / separate workspace: `life_os_db_v2`
- Previously verified owner upgrade path: `life_os_db`

Dexie tables: `preferences`, `accounts`, `transactions`, `budgets`, `loans`, `loanPayments`, `savingsGoals`, `savingsContributions`, `subjects`, `learningNodes`, `studySessions`, `activeTimer`, `codingItems`, `projects`, `habits`, `habitLogs`, `goals`, `journalEntries`, `tasks`, `syncOutbox`, `workDays`, `workSettings`.

Schema versions: v1 domain tables, v2 `syncOutbox`, v3 `workDays` + `workSettings`.

`DATA_MODEL.md` is stale: it still describes `life_os_db` Dexie v1 and omits work tables, outbox, and later preference fields.

JSON backup (`src/db/backup.ts`) excludes `activeTimer` and `syncOutbox`.

Android SharedPreferences hold timer state, reminder queue, widget snapshots, place coordinates, and protection settings. These are not Dexie tables.

---

## 7. Authentication, sync, and Supabase

Client config comes only from `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`. The allowed production origin is hardcoded as `https://iojbotrxgvonymwefhtq.supabase.co` in `src/sync/supabaseClient.ts`.

Auth:

- Email/password or passkey login in `CloudSyncPage.tsx`.
- No `signUp` in `src/`.
- Owner check: online `rpc('is_allowed_owner')`; offline uses `life_verified_owner` plus unexpired session.
- Session persisted by the Supabase JS client (`persistSession: true`).

Sync used by the shipping client:

- Outbox in Dexie `syncOutbox`
- Direct PostgREST upsert/select on `life_os_records`
- Realtime `postgres_changes` filtered by `user_id`
- Conflict rule: last-write-wins on ISO timestamps (`shouldApplyRemoteRecord`)

The client does **not** call `sync_push_v2`, `sync_conflicts`, or the Node backend `/sync/*` routes.

Edge Functions the client actually calls:

- `jarvis` (Groq chat/status)
- `api-v2` for devices, sessions, logout-all, work geofence, geofence events, reminders

Present but unused by current `src/`:

- `jarvis-openai`
- Most other `api-v2` routes
- `webhook-github`, `webhook-n8n`, `cron-dispatcher` (server-side)

Supabase migrations `0001`–`0014` define a much larger normalized schema than the client currently reads. The shipping UI reads Dexie. Normalized tables are populated in part by projection triggers from `life_os_records`.

`src/sync/supabaseSetup.sql` is a weaker V1-style setup script and must not replace the numbered migrations.

---

## 8. Design system

There is **no theme, token, or component named Chromium** in this repository.

Actual current visual system:

- CSS tokens in `src/index.css`, `src/appearance.css`, `src/today.css`, `src/nexus.css`
- Fonts: Manrope and Newsreader
- Styles: `orbit`, `classic`, `dusk`, `iron` (Iron Man), `daylight`, `graphite`, `sage`
- Light / dark / system, glass levels, classic accent colours, reduced motion
- Default new preference: `visualStyle: 'dusk'`

`DESIGN_SYSTEM.md` still describes an older Inter / Linear-Stripe palette and is stale.

**V3 design decision required:** “Chromium” in the V3 brief must be mapped onto the existing LifeOS appearance (dark surfaces, glass, Iron Man, Orbit/Dusk/Daylight). It is not currently a named implementation.

---

## 9. Existing documentation quality

| Document | Status |
| --- | --- |
| Root `README.md`, `ARCHITECTURE.md`, `DATA_MODEL.md`, `DESIGN_SYSTEM.md` | Stale V1 browser-app docs |
| `docs/backend/FEATURE_STATUS.md` | Historical backend-track classification. Explicitly says frontend/Android were out of that track |
| `docs/backend/ANDROID_INTEGRATION.md` | Partly stale (reminder slot count, FCM, geofencing API) |
| `docs/backend/OFFLINE_SYNC.md` | Describes V2 conflict review that the current client does not use |
| `android/README.md` | Closest current operational description of the APK |
| `docs/backend/V2-ROLLOUT.md` | Current combined-V2 rollout notes. States Node server is a local test harness |

Do not use stale docs as the source of truth for V3 migration.

---

## 10. Tests executed during this audit

These commands were actually run on 2026-12-24 against this clone.

| Command | Result |
| --- | --- |
| `npm test` (repo root) | **18 files, 100/100 tests passed** |
| `npm run build` | **Passed.** `tsc -b` and Vite production build completed |
| `backend && npm test` | **12 files, 29 passed, 1 skipped** (`postgresIntegration` live DB test skipped) |
| Android unit / Robolectric tests | **Not run.** `java`, `gradle`, and `ANDROID_HOME` are not available in this environment |
| Device / emulator UI test | **Not run** |
| Live Supabase project inspection | **Not run.** No credentials were used |

Frontend tests cover finance math, planner/growth math, backup round-trip, sync conflict helpers, JARVIS local intents, voice expense parsing, Android bridge helpers, attendance, places, and workspace isolation. They do **not** prove every screen works on a phone.

---

## 11. Security findings

No live service-role key, Groq key, or OpenAI key was found in tracked source. `.env` files are gitignored. `.env.example` contains empty placeholders.

| Severity | Finding | Evidence |
| --- | --- | --- |
| High for native rewrite | Product UI runs in a privileged WebView. Any XSS on `appassets.androidplatform.net` can invoke the full `lifeos:` command switch | `MainActivity.java`, `androidTimers.ts` |
| Medium | Session tokens stored by Supabase JS in `localStorage` | `supabaseClient.ts` |
| Medium | Sign-out does not wipe IndexedDB | `CloudSyncPage.tsx`, `workspace.ts` |
| Medium | Offline owner check is local UUID + unexpired session | `useSyncStore.ts` |
| Medium | Home GPS stored in `localStorage` / Android prefs | `places.ts`, `Places.java` |
| Medium | Exported `.Launcher` can open arbitrary in-app paths via `safeRoute` | `AndroidManifest.xml`, `MainActivity.java` |
| Medium | `AssistActivity` is exported with `STATUS_BAR` permission | `AndroidManifest.xml` |
| Medium | Edge CORS allows `*` | `supabase/functions/_shared/http.ts` |
| Medium | Current client uses last-write-wins for finance records | `syncEngine.ts` |
| Low | `ExpenseWidgetProvider` exported; other widgets are not | `AndroidManifest.xml` |
| Low | `ai_pricing_config` readable by any authenticated user | `0006` migration |
| Low | Local Supabase config still enables signup | `supabase/config.toml` |
| Hygiene | Production npm audit: 1 high (`zod`) | `npm audit --omit=dev` |
| Hygiene | Full npm audit: 6 vulnerabilities (1 moderate, 3 high, 2 critical), mostly dev tooling | `npm audit` |
| CI | Missing signing secrets cause a temporary keystore | `.github/workflows/build-apk.yml` |

Positive:

- Cleartext disabled
- App backup disabled
- File/content access disabled on the main WebView
- No service-role key in the Android or Vite app
- Owner RLS exists on V2 tables
- JARVIS model output is rendered as inert text, not HTML

---

## 12. Performance notes from source

- React routes are lazy-loaded.
- Android path disables some route motion (`directAndroid`).
- Current production JS includes large vendor chunks: charts ~435 kB, supabase ~232 kB, main index ~432 kB uncompressed. This is acceptable for a WebView app but is a reason to move to native lists and Room queries.
- Widgets refresh from a web-pushed snapshot, not from a shared native database. Todo toggles apply only after the WebView app opens.
- Timer widget uses a native chronometer and does not poll every second through Glance.

---

## 13. Incomplete, redundant, or stale areas

- Node `backend/` and `contracts/` duplicate a large V2 API that the shipping app does not call.
- `jarvis-openai` exists server-side; current client still invokes `jarvis`.
- Android FCM is documented and implemented in backend adapters, but absent from `android/`.
- Several docs contradict current code.
- Root package version is still `1.0.0` while Android versionName is `2.3-preview.6`.
- Habits, savings goals, EMI loans, and learning subjects lack edit flows after create.
- Universal record search does not exist.
- Health & fitness, Library, Atlas, and a dedicated Notes module do not exist as product features.

---

## 14. Risks for V3

1. **Data loss on upgrade.** Two IndexedDB names, WebView origin `appassets.androidplatform.net`, unsynced outbox, and native prefs must all be migrated.
2. **Package identity.** In-place update requires keeping `life.os.mobile` / `life.os.mobile.preview` and the existing signing key.
3. **Protection regressions.** Feed blocking, website filtering, and OEM recovery are already device-sensitive, especially on Vivo.
4. **Finance conflict handling.** Last-write-wins is unsafe as a silent default for money records.
5. **Scope.** A full native rewrite of every current screen plus JARVIS foundation is a multi-phase project. Placeholders must not be reported as complete.
6. **Design mismatch.** V3 asks for Chromium; the repo currently implements Orbit/Dusk/Iron/Daylight and related styles.
7. **Build environment.** This machine currently lacks JDK, Gradle, and Android SDK, so APK builds cannot be verified here yet.

---

## 15. Architectural decisions recorded in Phase 0

1. Treat `origin/v3` (`397dc5e`) as the stable source snapshot. It currently equals `main` and `v2`.
2. Perform V3 work on `development/lifeos-v3-native`. Do not commit to `main`, `v2`, or `v3` without explicit approval.
3. Preserve Supabase as the backend. Do not adopt the unused Node `backend/` as the Android runtime.
4. Preserve existing Java services during the UI rewrite. Migrate them to Kotlin later without breaking protection, widgets, or timers.
5. Keep Dexie/WebView only as a temporary migration bridge until Room import is verified.
6. Map V3 “Chromium” to the existing LifeOS visual identity unless a later inspection finds a separate Chromium spec outside this repo.
7. Do not invent Health, Library, Atlas, or Notes modules. The drawer must list features that actually exist, then add new ones only as explicit new work.

---

## 16. What Phase 0 did not do

- No native application was generated.
- No production branch was modified.
- No database schema was changed.
- No APK was built.
- No live user data was accessed.
- Documentation was written locally and has not been committed or pushed.
