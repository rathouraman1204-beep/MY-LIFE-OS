# LIFE OS V2 source audit

**Audited from source on** `development/lifeos-v3-native`  
**V2 UI:** 113 TypeScript, TSX, and CSS files under `src/`  
**V2 Android shell:** 33 Java files under `android/src/life/os/mobile/`  
**Runtime of V2 on a phone:** not re-run in this audit. Behavior below is from source.

This audit is the specification for the native rebuild. A feature is listed even when it is not on the dashboard.

Status key for the current simplified V3:

- `partial` — a thinner native screen exists
- `missing` — no native equivalent
- `deferred` — intentionally not implemented in this phase
- `blocked` — needs credentials, hardware, or a package-identity decision

## Source map

| Area | Files |
| --- | --- |
| Shell and routes | `src/app/App.tsx`, `CommandPalette.tsx`, `src/components/layout/AppShell.tsx`, `MobileDock.tsx`, `navigation.ts`, `ExpenseCapture.tsx` |
| UI kit | `src/components/ui/index.tsx`, `MoneyText.tsx` |
| Themes | `src/index.css`, `appearance.css`, `today.css`, `nexus.css` |
| Pages | `src/features/**` |
| Data | `src/db/database.ts`, `hooks.ts`, `backup.ts`, `workspace.ts`, `seed.ts` |
| Domain | `src/types/domain.ts`, `schemas.ts` |
| Logic | `src/lib/*.ts` |
| State | `src/stores/useAppStore.ts`, `useSyncStore.ts`, `useTimerStore.ts` |
| Cloud and places | `src/sync/*.ts` |
| Android services | `android/src/life/os/mobile/*.java`, `android/AndroidManifest.xml` |

V2 is local-first. Records live in Dexie. On the Android build, Java owns notifications, widgets, places, the timer clock, and protection. The WebView talks to Java through `window.prompt('lifeos:...')`. Another package cannot read that IndexedDB or those private preferences.

## Feature inventory

| Feature | V2 implementation | Dependencies | Data | Native replacement | Current V3 |
| --- | --- | --- | --- | --- | --- |
| Startup gates | `App.tsx` opens Dexie, hydrates timer, starts sync, shows loading, retry, owner login, onboarding | Dexie, sync store, timer store | preferences, session | Compose startup state machine | partial |
| Owner login | `CloudSyncPage.tsx` email/password or passkey; `is_allowed_owner` | Supabase URL and anon key | session, `life_verified_owner` | Keystore session plus owner check | blocked |
| Onboarding | `OnboardingModal.tsx` name, currency, timezone, study target, Dusk/Daylight, optional demo | preferences | preferences | Compose onboarding with the same fields | partial |
| App shell | Desktop rail, mobile dock, quick add, command palette, swipe to JARVIS | navigation, app store | `mobileShortcuts` | Navigation Compose, dock, command search | partial |
| Today | `MissionControlPage.tsx`, `TodaySummary.tsx` greeting, week picker, 12 widgets, insights, quick journal | finance, habit, study, insights | many tables, `dashboardWidgets` | Native Today with the same widget ids | partial |
| Financial overview | `FinancialOverviewPage.tsx` balance, income, savings rate, EMI, budget, goals, recent ledger | financeMath | accounts, transactions, budgets, loans, savings | Native overview route | missing |
| Quick expense | `QuickExpensePage.tsx` amount, Food/Petrol/Other, account, date, last account | accounts, localStorage key | transactions | Native quick-expense route | missing |
| Expense capture | `ExpenseCapture.tsx`, `expenseText.ts` free text to form | readExpense | transactions | Parser plus review form | partial |
| Voice expense | `voiceExpense.ts` confirmed INR Food/Petrol, 60s duplicate guard, undo | accounts | transactions, outbox | Native speech plus the same guards | partial |
| Transactions | `TransactionsPage.tsx` month statement, 7-day chart, filters, CSV, salary history, full editor | csv, financeMath | transactions, accounts, categories | Native ledger with the same fields and filters | partial |
| Accounts | `AccountsPage.tsx` types, institution, color, archive, restore, delete if unused, transfer, per-account ledger | financeMath | accounts, transactions | Native accounts with ledger | partial |
| Budgets | `BudgetsPage.tsx` month, `__TOTAL__`, notes, MoM, planned vs actual | financeMath | budgets, transactions | Native budgets with chart | partial |
| EMI | `EmiDebtPage.tsx` create, log payment without ledger row, delete, due list, extra-pay math | financeMath | loans, loanPayments | Native EMI; V3 also writes a ledger expense | partial |
| Savings | `SavingsGoalsPage.tsx` full create fields, contribute with date/notes, projection, history | financeMath | savingsGoals, contributions | Native savings; V3 also moves account money | partial |
| Analytics | `FinancialAnalyticsPage.tsx` 6/12 month charts, savings rate, emergency cover, commitments | financeMath, Recharts | accounts, transactions, loans | Native charts | partial |
| What-if | `SimulatorPage.tsx` horizon, deltas, runway, dual line | financeMath | accounts, transactions, loans | Native simulator | partial |
| Learning | `LearningCentrePage.tsx` subject fields, nested roadmap, status, understanding, resources, heatmap | study sessions | subjects, learningNodes, studySessions | Native learning editor | partial |
| Focus timer | `StudyTimerPage.tsx`, `useTimerStore.ts` pomodoro/stopwatch, subject required, 15s log, ambient, manual log | studyMath, Android timer | activeTimer, studySessions, learningNodes | Native timer with the same log rules | partial |
| Feed blocker | `FeedBlockerPage.tsx`, `FeedBlocker.java` Reels, Shorts, Snapchat, websites, schedule, temporary access | Accessibility | device prefs, not Dexie | Port the Java rules into the V3 package | missing |
| Protection health | `ProtectionHealth.tsx`, `ServiceHealthManager.java` | Accessibility, notifications | protection prefs | Native health screen | missing |
| Coding | `CodingTrackerPage.tsx` kind, language, exercises, +1, filter, KPIs | coding items | codingItems | Native coding CRUD | partial |
| Projects | `ProjectsPage.tsx` kanban, deadline, stack, milestones, delete | projects | projects | Native board | partial |
| Habits | `HabitsPage.tsx` frequency, reminder, 28-day heatmap, streaks, delete | habitMath | habits, habitLogs | Native habits with the same math | partial |
| Life goals | `LifeGoalsPage.tsx` roadmap, milestones, savings and subject links | goals | goals, savingsGoals, subjects | Native goals editor | partial |
| Journal | `JournalPage.tsx` type, mood, gratitude, prompts, tags, filters, markdown | journal | journalEntries | Native journal editor | partial |
| Planner | `DailyPlannerPage.tsx` day and week, full task fields, reorder, overnight conflicts | dates | tasks, goals | Native planner | partial |
| Calendar | `CalendarPage.tsx` tasks, goals, project deadlines, EMI days; day opens planner | loans, projects | tasks, goals, projects, loans | Native month calendar that opens the day | partial |
| Work and pay | `WorkPayPage.tsx`, `workPay.ts` month grid, shift editor, pay rule, leave | attendance, places | workDays, workSettings | Native work month and pay math | partial |
| GPS attendance | `ShiftCard.tsx`, `attendance.ts` confirm check-in/out, IST date, no auto work day | cloud, location | geofence events | Native attendance after sign-in | blocked |
| Places | `places.ts`, `Places.java` 150 m, accuracy gate, confirm prompt, home review | location, cloud | places prefs, home local | Native place service | missing |
| Weekly review | `WeeklyReviewPage.tsx`, `ReviewReportView.tsx` period compare, print | many tables | local records | Native review with period navigation | partial |
| Monthly review | `MonthlyReviewPage.tsx` same report for a month | many tables | local records | Native monthly review | partial |
| Insights | `insights.ts` deterministic rules with a data basis and route | finance, habits, study | local records | Native insight rules | partial |
| Settings | `SettingsPage.tsx`, `Appearance.tsx` profile, currency, timezone, targets, categories, themes, glass, motion | preferences | preferences | Native settings; V3 product direction is light/dark only | partial |
| Phone services | `PhoneServices.tsx`, `PhoneTimerAlerts.tsx` timer sounds, widgets, places | Android bridge | device prefs | Native phone settings | partial |
| Backups | `DataBackupsPage.tsx`, `backup.ts` export, validated replace, demo, typed wipe | Zod | 20 backup collections | Native backup with preview and replace | partial |
| Demo seed | `seed.ts` demo rows excluded from sync | Dexie | `isDemo` | Native demo seed and clear | missing |
| Cloud sync | `syncEngine.ts` outbox, `server_seq` pull, last-write-wins, realtime | Supabase | `life_os_records` | Native sync engine | blocked |
| JARVIS local | `intents.ts`, `personal.ts`, `confirmAction.ts` answers and confirmed writes | local records | finance, work, study, tasks | Keep UI; local answers are not the deferred AI | deferred |
| JARVIS cloud | `jarvis.ts`, `CloudChat.tsx` Groq chat, history, voice, TTS | sign-in, edge function | `ai_conversations` | Deferred | deferred |
| Assist and tile | `AssistActivity.java`, `JarvisTile.java` lock refusal, voice panel, quick expense | mic, session | local records | Native assist panel | partial |
| Widgets | todo, expense, timer providers | snapshot prefs | tasks, spend, timer | Native widgets reading Room | partial |
| Reminders | `Reminders.java` one alarm, task and habit times | notifications | reminder queue | Native reminder queue | partial |
| Lock-screen timer | `Timers.java`, `TimerClock.java` public chronometer, exact alarm, +5 min | exact alarm | timer prefs | Native timer service | partial |
| Boot recovery | boot receivers for timer, reminders, places, protection | boot permission | private prefs | Native boot receivers | missing |
| Protected reader | `ProtectedBrowser.java` HTTPS, no JS, SafeSearch | network | none | Native reader | missing |
| PWA install | `main.tsx`, service worker | browser | none | Not needed on native Android | incompatible |

## Data rules the rebuild must keep

- Money is integer minor units.
- Expected income does not change balances.
- Transfers are not income or expense.
- Loan outstanding principal is omitted when principal, rate, or tenure is missing.
- Work day id is the date. Pay uses the day’s saved rule when present.
- Habit skips preserve a streak and do not increment it.
- Planner overnight blocks use `crossesMidnight` or end time not after start.
- Backup envelope is `{ app: LIFE_OS, schemaVersion: 1, data }` and excludes timer and outbox.
- Demo rows stay out of cloud sync.
- V3 currently installs as `life.os.mobile.v3` and cannot open V2 IndexedDB.

## Visual reference

V2 uses Manrope, Newsreader for Classic, surface tokens, glass levels, and theme scenes. The later product direction for V3 is light and dark only, with readable surfaces. The rebuild should keep V2 information density, widget structure, charts, and navigation groups, without restoring the extra visual styles unless that direction changes.

## What this audit does not claim

No V2 or V3 screen was tapped on a device during this audit. File inventory and source behavior are the evidence.
