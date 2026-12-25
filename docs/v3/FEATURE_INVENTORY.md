# LIFE OS V3.0 — Feature Inventory

**Phase:** 0  
**Source of truth:** implementation on `v3` (`397dc5e`), not README claims.  
**Runtime verification:** frontend unit tests and Vite build passed. Phone/runtime QA was not performed.

Classification labels used:

- Fully functional
- Partially functional
- Broken
- Redundant
- Requires native migration
- Requires architectural improvement

A feature can carry more than one label. “Fully functional” here means the code path is wired to persistence and business logic. It does not mean the screen was tapped on a device during this audit.

Almost every current product screen **requires native migration**, because the UI is React inside a WebView.

---

## 1. Application shell and navigation

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| Today / Mission Control | Fully functional; Requires native migration | `MissionControlPage.tsx`, `TodaySummary.tsx` | Live local data, customizable widgets, greeting, tasks, spending, study, habits, journal |
| Mobile dock Today / Money / + / Work / More | Fully functional; Requires native migration; Requires architectural improvement | `MobileDock.tsx` | Default matches the V3 “current” description. Shortcuts are user-editable |
| Desktop sidebar | Fully functional; Requires native migration | `AppShell.tsx` | Not a mobile drawer |
| Mobile left drawer | Does not exist | Mobile uses More sheet | V3 requires a new drawer |
| Command palette search | Partially functional; Requires native migration | `CommandPalette.tsx` | Pages and actions only. No record search |
| Quick add plus button | Fully functional; Requires native migration; Requires architectural improvement | `AppShell.tsx` `QUICK_ACTIONS` | Current actions: expense capture, quick expense, transaction, work attendance, add task |
| Onboarding | Fully functional; Requires native migration | `OnboardingModal.tsx` | Offers Dusk / Daylight |
| Owner login gate | Fully functional; Requires native migration | `App.tsx`, `CloudSyncPage.tsx` | Required when cloud config or prior owner marker exists |
| PWA install / service worker | Fully functional on web; Redundant for final Android | `main.tsx`, `public/sw.js` | Skipped on Android origin |

---

## 2. Finance

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| Financial overview | Fully functional; Requires native migration | `FinancialOverviewPage.tsx` | Read dashboard |
| Quick expense | Fully functional; Requires native migration | `QuickExpensePage.tsx` | Create-only by design |
| Free-text expense capture | Fully functional; Requires native migration | `ExpenseCapture.tsx`, `expenseText.ts` | |
| Transactions ledger | Fully functional; Requires native migration | `TransactionsPage.tsx` | CRUD, filters, CSV import/export, duplicate `importHash` |
| Accounts and transfers | Fully functional; Requires native migration | `AccountsPage.tsx` | Integer minor units |
| Budgets | Fully functional; Requires native migration | `BudgetsPage.tsx` | |
| EMI and debt | Partially functional; Requires native migration | `EmiDebtPage.tsx` | Create, record installment, delete, extra-pay math. No edit of an existing loan |
| Savings goals | Partially functional; Requires native migration | `SavingsGoalsPage.tsx` | Create, contribute, delete. No edit of goal fields |
| Financial analytics | Fully functional; Requires native migration | `FinancialAnalyticsPage.tsx` | |
| What-if simulator | Partially functional; Requires native migration | `SimulatorPage.tsx` | Live math. Scenarios are not saved |
| Voice / spoken expense | Fully functional on current Android/JARVIS path; Requires native migration | `voiceExpense.ts`, tests | Confirmed actions, undo receipts |
| Integer minor-unit accounting | Fully functional; Requires architectural preservation | `money.ts`, finance tests | Must be preserved in Room |

---

## 3. Growth, study, and personal

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| Learning Centre | Partially functional; Requires native migration | `LearningCentrePage.tsx` | Nodes can be edited. Subjects can be created and deleted, not edited. This is not a Library |
| Study / focus timer | Fully functional; Requires native migration | `StudyTimerPage.tsx`, `useTimerStore.ts` | Pomodoro/stopwatch, persistence, session log. Android lock-screen controls exist natively |
| Coding tracker | Fully functional; Requires native migration | `CodingTrackerPage.tsx` | |
| Projects Kanban | Fully functional; Requires native migration | `ProjectsPage.tsx` | GitHub URL stored, not fetched |
| Habits | Partially functional; Requires native migration | `HabitsPage.tsx` | Create, complete/skip, archive, delete, heatmap. No edit of name/schedule after create |
| Life goals and roadmap | Fully functional; Requires native migration | `LifeGoalsPage.tsx` | |
| Journal | Fully functional; Requires native migration | `JournalPage.tsx` | CRUD, search, markdown export. Copy is inconsistent about sync vs local-only |
| Weekly review | Fully functional; Requires native migration | `WeeklyReviewPage.tsx` | Computed report, not a stored record |
| Monthly review | Fully functional; Requires native migration | `MonthlyReviewPage.tsx` | Same pattern |
| Rule-based insights | Fully functional; Requires native migration | `insights.ts` | Deterministic, no AI required |
| Health & Fitness module | Does not exist | Only expense/task category names | Do not treat as an existing feature |
| Library module | Does not exist | | Closest existing feature is Learning Centre |
| Atlas module | Does not exist | | |
| Dedicated Notes module | Does not exist | | Journal is the closest existing feature |

---

## 4. Planning and work

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| Daily planner / tasks | Fully functional; Requires native migration | `DailyPlannerPage.tsx` | CRUD, overnight blocks, `?new=1`. UI toggles todo/done; `in_progress` exists on the type but is not a planner control |
| Calendar month view | Fully functional; Requires native migration | `CalendarPage.tsx` | Read view of tasks, goals, deadlines, EMIs |
| Work & Pay | Partially functional; Requires native migration | `WorkPayPage.tsx` | Manual days and pay settings persist. GPS attendance needs sign-in and a saved workplace |
| Place prompts / home review | Partially functional; Requires native migration | `PlacePrompts.tsx`, `Places.java` | Web and Android paths differ. Attendance requires confirmation |
| Attendance history | Partially functional; Requires native migration | `attendance.ts` | Mix of Supabase events and local cache |

---

## 5. JARVIS and assistants

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| JARVIS modal chat | Partially functional; Requires native migration | `Nexus.tsx`, `CloudChat.tsx` | Overlay, not a primary destination |
| Local device answers | Fully functional for implemented intents; Requires native migration | `intents.ts`, `personal.ts`, tests | Spending, savings, work, study, tasks, reviews |
| Confirmed local actions | Partially functional; Requires architectural improvement | `confirmAction.ts` | Expense, timer, task, project. Model output does not freely write records |
| Cloud Groq chat | Partially functional | `jarvis.ts` invokes `jarvis` | Requires sign-in and deployed function/secrets |
| Streaming | Partially functional | `jarvis.ts` stream reader, stop via AbortController | Cloud only |
| Conversation history | Partially functional | `listChats` / `loadChat` | Cloud, last 100. Local turns are session-only |
| Markdown / code rendering | Partially functional | `Reply.tsx` | Custom inert renderer. Not a full Markdown engine |
| Voice input | Partially functional | Web Speech API or Android `voice_panel` | |
| Read aloud | Partially functional | `Reply.tsx`, `AnswerReader.java` | |
| Wiki / web lookup | Partially functional | Cloud JARVIS modes | |
| OpenAI `jarvis-openai` | Redundant to current client | Function exists; `src/` does not call it | Keep as future provider option |
| Specialized assistants (Atlas, Finance, Growth, Health, System, Custom) | Does not exist | | V3 Part II |
| JARVIS three-dot workspace | Does not exist | | V3 Part II |
| AI memory controls | Does not exist in UI | Schema has `ai_memories` | Not wired into current client |
| Floating JARVIS overlay | Does not exist as a general overlay | Assist panel is a separate activity | |
| Android assistant tile / power assist | Fully functional as current native entry; Requires native migration of UI | `JarvisTile.java`, `AssistActivity.java` | Must be preserved |

JARVIS daily briefing on Today is not implemented as an AI briefing. Today has an Ask JARVIS entry, not a generated briefing card.

---

## 6. Appearance and settings

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| Themes: Orbit, Classic, Dusk, Iron Man, Daylight, Graphite, Sage | Fully functional; Requires native migration | `Appearance.tsx`, CSS | No Chromium theme exists |
| Light / dark / system | Fully functional; Requires native migration | `App.tsx` | |
| Accent colours | Fully functional for Classic; Requires native migration | `SettingsPage.tsx` | Accent picker shown for classic |
| Glass level | Fully functional; Requires native migration | preferences `glassLevel` | |
| Reduced motion | Fully functional; Requires native migration | `MotionConfig`, CSS attribute | |
| Profile, currency, timezone, categories | Fully functional; Requires native migration | `SettingsPage.tsx` | |
| Cloud sync settings | Fully functional when configured; Requires native migration | `CloudSyncPage.tsx` | |
| Data backups | Fully functional; Requires native migration | `DataBackupsPage.tsx` | JSON export/import, demo seed, wipe. Some privacy copy is stale |
| Phone services | Partially functional; Requires native migration | `PhoneServices.tsx` | Android vs web split |
| Place settings | Partially functional; Requires native migration | `PlaceSettings.tsx` | Signed-in / Android extras |

---

## 7. Android-only system features

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| WebView app shell | Fully functional as hybrid runtime; Requires native migration; Redundant in final V3 | `MainActivity.java` | Must remain only as a temporary data bridge |
| JS prompt bridge | Fully functional; Requires architectural improvement | `androidTimers.ts` | Replace with typed native APIs |
| Feed blocker settings UI | Fully functional on Android; Web: absent | `FeedBlockerPage.tsx` | Route gated by `directAndroid` |
| Reels / Shorts blocking | Partially functional; Requires native preservation | `FeedBlocker.java`, `FeedRules.java` | Heuristic. Depends on Accessibility |
| Snapchat section blocking | Partially functional | `ScreenDetector.java` | Experimental layouts. Unknown layouts stay open |
| Website / keyword / adult list blocking | Partially functional | `DomainRules.java`, `KeywordRules.java` | Best-effort in external browsers. Protected reader is stricter |
| Protection health / OEM guidance | Partially functional | `ProtectionHealth.tsx`, `OEMCompatibilityManager.java` | Guidance only. Cannot flip OEM toggles |
| Foreground protection monitor | Partially functional | `OverlayService.java` | Opt-in visible monitor, not a draw-over-apps overlay |
| Boot recovery | Partially functional | receivers | Subject to Android/OEM limits |
| Todo widget | Partially functional; Requires native migration to Glance later | `TodoWidgetProvider.java` | Max 5 tasks. Toggle applies after app open |
| Expense widget | Fully functional as current widget; Requires native preservation | `ExpenseWidgetProvider.java` | Opens native expense sheet / JARVIS |
| Timer widget | Fully functional as current widget; Requires native preservation | `TimerWidgetProvider.java` | Native chronometer |
| Recurring local reminders | Fully functional; Requires native preservation | `Reminders.java` | Single-queue alarm after later previews |
| Lock-screen timer | Fully functional; Requires native preservation | `Timers.java` | |
| Background place alerts | Partially functional | `Places.java` | Proximity + passive/network, not Play Geofencing |
| Protected reader | Partially functional | `ProtectedBrowser.java` | Legitimate remaining WebView for external web content |
| FCM push on Android | Not implemented | No FCM client in `android/` | Documented only |
| Native Compose UI | Not implemented | 0 Kotlin files | |

---

## 8. Data, sync, backend

| Feature | Status | Evidence | Notes |
| --- | --- | --- | --- |
| Dexie local-first CRUD | Fully functional; Requires native migration to Room | `database.ts`, hooks | Active application database |
| JSON backup/restore | Fully functional; Requires native migration | `backup.ts` | Excludes timer and outbox |
| Demo mode seed/clear | Fully functional; Requires native migration | `seed.ts` | |
| V2 owner auth | Fully functional when Supabase is configured | `useSyncStore.ts` | |
| `life_os_records` sync | Fully functional; Requires architectural improvement | `syncEngine.ts` | Last-write-wins |
| V2 conflict review tables | Redundant to current client | SQL exists, client unused | Revisit for finance conflicts |
| Normalized Supabase domain tables | Partially functional as backend projection | migrations `0002`–`0009` | Client UI does not read them directly |
| Node `backend/` server | Redundant to shipping app | Not imported by `src/` | Keep as test harness / reference, do not ship inside APK |
| `contracts/` SDK | Redundant to shipping app | Not imported by `src/` | Useful reference for future Kotlin client |
| Gmail / GitHub / n8n / Health Connect | Not implemented in current client UI | Backend adapters exist | Connectivity centre is future work |
| Vault / file storage UI | Not implemented in current client | Storage buckets exist in SQL | |

---

## 9. Features requested by V3 that do not exist yet

These are **new work**, not migrations of existing screens:

- Native Compose application shell
- Bottom nav Today | Money | JARVIS with separate circular plus
- Mobile left drawer with universal search
- Room-backed universal search
- JARVIS as a primary destination
- JARVIS dedicated workspace
- Specialized assistants and orchestrator
- Connectivity centre
- AI memory controls
- Glance widgets
- Room + DataStore + Hilt architecture

---

## 10. Feature-parity checklist seed

V3 must preserve at least:

1. Today dashboard with live data and widget customization
2. Full finance suite, including CSV, EMI, savings, analytics, simulator
3. Planner, calendar, work/pay, attendance confirmation
4. Learning, timer, coding, projects, habits, goals, journal, reviews
5. Appearance preferences, including Iron Man and reduced motion
6. Owner auth, cloud sync, backups
7. Android protection, widgets, timers, reminders, places, JARVIS assist entry
8. Existing records in Dexie, localStorage, and Android preferences

Known gaps to fix during native migration rather than copy forward:

- Missing edit flows for habits, savings goals, EMI loans, learning subjects
- Search limited to navigation
- Last-write-wins finance sync
- Widget data living in a snapshot instead of the primary database
