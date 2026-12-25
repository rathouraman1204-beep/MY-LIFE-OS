# LIFE OS V3.0 — Native Migration Plan

**Phase:** 0 plan, for later implementation  
**Base snapshot:** `v3` / `397dc5e`  
**Development branch:** `development/lifeos-v3-native`  
**Rule:** do not modify `main`, `v2`, or `v3` until explicit approval. Do not merge V3 into production without explicit approval.

This plan is based on the inspected repository, not on a greenfield assumption.

---

## 1. Objective

Replace the current hybrid runtime:

```text
Java WebView + React + Dexie + prompt bridge
```

with a native Android application:

```text
Kotlin + Jetpack Compose + Room + DataStore + existing Java services
```

Preserve user data, current features, Chromium-mapped visual identity, Supabase, protection services, widgets, and package/signing identity.

Advanced JARVIS work starts only after the native foundation, navigation, design system, and data migration are stable.

---

## 2. What must be preserved

### Product features

Every item in `FEATURE_INVENTORY.md` that currently exists, including partial screens. Missing edit flows should be completed during migration, not dropped.

### Android system features

- Accessibility feed/website protection
- Foreground monitor and health diagnostics
- Widgets
- Timers, reminders, boot recovery
- Place alerts and attendance confirmation
- JARVIS assist activity, QS tile, speech, TTS
- Protected reader for external web content

### Identity

- Package names `life.os.mobile` and `life.os.mobile.preview`
- Existing signing key for in-place updates
- Supabase V2 project and owner-only access

---

## 3. Target architecture

Adapt the V3 brief to this repo. Avoid empty modules.

Proposed first native tree:

```text
android-v3/   or a rewritten android/ after the audit branch is approved
├── app/                      # Application, Hilt, root activity
├── core/
│   ├── designsystem/         # Chromium-mapped tokens and components
│   ├── navigation/           # NavHost, drawer, dock
│   ├── database/             # Room entities, DAOs, migrations
│   ├── network/              # Supabase/Kotlin client
│   ├── security/             # Keystore, session storage
│   ├── preferences/          # DataStore
│   ├── sync/                 # Outbox, pull, conflict policy
│   └── common/
├── features/                 # One module or package per existing feature
├── services/                 # Existing Java services, later Kotlin
├── widgets/                  # Current RemoteViews first, Glance later
└── intelligence/             # Phase 6+
```

Keep `src/` intact until native feature parity is verified. The React app remains the data-preservation reference and temporary migration source.

Existing Java services stay until each one is wrapped or rewritten without behaviour loss.

---

## 4. Mandatory stack

Use the V3 brief stack:

- Kotlin, Jetpack Compose, Material 3 customized to current LifeOS appearance
- Navigation Compose, ViewModel, StateFlow, Coroutines
- Hilt, Room, DataStore, WorkManager
- Glance after current widgets remain functional
- Android Keystore for secrets/tokens
- Supabase Auth, Postgres, RLS, Edge Functions

Prohibited in the **final** app:

- Capacitor, React screens, HTML/CSS app UI, Dexie/IndexedDB as the active database, WebView as the primary interface

Temporary bridges allowed:

- Hidden WebView or exported JSON only to read existing Dexie data
- Protected reader WebView for external websites
- Browser/OAuth flows

---

## 5. Design mapping

The repository has no Chromium theme. V3 Chromium components must be built from the current LifeOS identity:

- Dark canvas/surfaces from current tokens (`#18171c`, `#222127`, glass)
- Iron Man mode
- Orbit / Dusk / Daylight / Graphite / Sage / Classic
- Manrope / Newsreader or a native equivalent with the same hierarchy
- Reduced motion, light/dark/system, accent preferences

Create the requested reusable components (`ChromiumCard`, `ChromiumButton`, and the rest) as the native design system names, backed by current tokens.

Do not replace the current look with stock Material purple.

---

## 6. Navigation target

Replace the current mobile dock with:

```text
Today     Money     JARVIS          (+)
```

Requirements from the V3 brief remain in force:

- Remove More from the dock
- Remove the central square plus
- Circular plus on the right, visually separate
- Contextual actions by destination
- Left drawer from menu button and left-edge swipe, without breaking system back
- Drawer search
- Preserve current features in drawer groups after inspecting actual names

Drawer seed, using existing features only:

```text
WORKSPACE
  Today, Money, JARVIS
PRODUCTIVITY
  Learning Centre, Work, Tasks, Calendar, Focus, Journal, Projects, Coding
PERSONAL
  Habits, Life Goals, Reviews
SYSTEM
  Digital Protection, Phone services, Settings, Backups, Cloud sync
```

Do not add Health, Library, Atlas, or Notes until those products exist.

Current plus actions to preserve:

- Quick expense / expense capture
- Transaction
- Work attendance
- Add task

Then add the V3 contextual actions that already have underlying features: reminder/habit/focus/note-equivalent (journal), income, savings contribution, JARVIS new conversation.

---

## 7. Implementation order

### Phase 0 — Audit

Complete. Documents in `docs/v3/`.

### Phase 1 — Native foundation

- New Kotlin/Compose Gradle project or module set
- Keep existing `applicationId` strategy
- Hilt, Compose, Navigation, Room skeleton, DataStore
- Chromium-mapped design system
- Edge-to-edge and insets
- No removal of the current WebView app yet

### Phase 2 — Primary UI redesign

- New dock, circular plus, drawer, search shell
- Today dashboard reading live Room data
- Money home
- JARVIS interface foundation (UI shell only)

### Phase 3 — Data migration

See `DATA_MIGRATION_PLAN.md`.

- Backup
- Import Dexie + prefs + native SharedPreferences
- Room as source of truth
- Auth session migration
- Supabase sync
- Verify counts before disabling the bridge

### Phase 4 — Complete native feature migration

Port every existing screen. Preserve calculations in `money.ts`, `financeMath.ts`, `habitMath.ts`, `studyMath.ts`, `workPay.ts`, `dates.ts`.

Keep Java protection/widgets/timers operational against Room or a compatibility adapter.

### Phase 5 — Stabilization

- Build APK
- Upgrade test from current V2.3 preview
- Offline, restart, revoked permissions
- Performance and security
- Remove WebView product UI only after data verification

### Phase 6 — JARVIS foundation

Native chat destination, history, streaming, provider abstraction, connectivity centre, AI settings.

### Phase 7 — Advanced intelligence

Assistants, tools, memory, live voice, floating assistant. No continuous mic/camera/screen capture.

### Phase 8 — Final verification

Regression, security, feature parity, docs, Codex review pack.

Do not skip unresolved data-migration problems to start Phase 6.

---

## 8. Hybrid-to-native cutover strategy

1. Leave current APK behaviour unchanged on production branches.
2. Build V3 beside the existing Android tree until the native shell can open.
3. First launch of V3 on an existing install:
   - Detect WebView IndexedDB / exported snapshot
   - Import into Room
   - Keep old store until verification succeeds
4. Native screens replace React screens one feature at a time only if a compatibility shell is required. Prefer a dedicated V3 application build that still knows how to import old data.
5. Widgets and protection services continue to function during the transition.
6. Remove Dexie, React assets, and the prompt bridge only after upgrade QA.

Because the current UI is entirely WebView, a “screen-by-screen inside the same WebView” migration would not meet the native requirement. The practical path is a native app that imports old data.

---

## 9. Service preservation plan

| Current Java component | V3 approach |
| --- | --- |
| `FeedBlocker` and protection helpers | Keep. Expose status to Compose. Do not weaken permission handling |
| `OverlayService` / `ProtectionWorker` | Keep. Compose health screen replaces React health screen |
| Widgets | Keep RemoteViews until Room is live, then migrate to Glance without losing actions |
| `Timers` / `Reminders` | Keep alarm behaviour. Point UI to Compose |
| `Places` | Keep location callbacks. Compose confirmation UI |
| `AssistActivity` | Replace UI with Compose later. Preserve entry points |
| `MainActivity` WebView | Temporary migration reader, then remove from launcher path |
| `ProtectedBrowser` | May remain as external content viewer |

Respect Android rules: never silently re-enable Accessibility or overlay permissions.

OEM limitations on Vivo/Funtouch remain. Document them. Do not claim programmatic Autostart control.

---

## 10. Backend plan

Keep:

- Supabase Auth, `life_os_records` compatibility during transition
- Owner RLS
- `jarvis` Edge Function
- `api-v2` routes the current app already uses

Do not:

- Put service-role keys in the APK
- Destructively rewrite production schema
- Require the Node `backend/` process on device

Later, a Kotlin client may use more of the normalized V2 tables. That is an architectural improvement, not a Phase 1 requirement.

Conflict policy:

- Do not keep silent last-write-wins for financial records
- Define review or field-level merge before native sync ships
- Existing `sync_conflicts` machinery may be reused if it still matches the live schema

---

## 11. Testing plan

Must eventually include:

- JVM unit tests for money, dates, habits, work pay
- Room migration tests
- Dexie import tests with fixture databases for both `life_os_db` and `life_os_db_v2`
- Compose navigation tests
- Widget tests
- Protection permission tests
- Upgrade-from-V2.3 scenario

Current environment blocker: JDK, Gradle, and Android SDK are not installed here. Native build/test cannot be claimed until that toolchain exists.

---

## 12. Decisions that need approval before irreversible action

Stop and ask before:

- Changing `applicationId` or signing key
- Deleting Dexie data or the current APK assets
- Destructive Supabase migrations
- Merging into `main` / `v2` / `v3`
- Removing protection services
- Dropping a current feature because the V3 drawer list omitted it

---

## 13. Immediate next step after Phase 0

Phase 1: create the native Kotlin/Compose foundation on `development/lifeos-v3-native`, without removing the current hybrid app.

This requires an Android/Kotlin toolchain on the development machine.
