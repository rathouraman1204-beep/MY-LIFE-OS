# LIFE OS — Architecture Documentation

## 1. Architectural Principles

LIFE OS is built as a **local-first, modular, feature-based React + TypeScript application** designed to feel instantaneous on modest hardware while remaining clean enough for a future cloud sync adapter (e.g., Supabase) without rewriting domain or UI code.

### Core Tenets
1. **Local-First Persistence:** All data lives in IndexedDB via `Dexie` (`src/db/database.ts`). Reads/writes happen locally in milliseconds with zero network dependency.
2. **Repository / Service Abstraction:** UI components never construct raw IndexedDB queries directly inside render loops; they interact with typed hooks (`useLiveQuery` wrappers or domain store/repository functions in `src/db/repositories/`). Replacing or adding a remote sync layer requires only implementing a sync adapter behind the repository layer.
3. **Integer Minor-Unit Accounting:** Every monetary value is stored as an integer in minor units (e.g., `₹1,250.50` = `125050` paise). Floating-point arithmetic is prohibited for stored balances, budgets, EMIs, and analytics totals.
4. **Timestamp-Driven Time & Timers:** Focus timers, overnight planner blocks, and scheduled occurrences use Unix epoch milliseconds or ISO-8601 strings with explicit timezone formatting (`Intl.DateTimeFormat` configured to the user's timezone, default `Asia/Kolkata`).
5. **Lazy Route Code-Splitting:** Every page route is loaded via `React.lazy`, keeping the initial JavaScript bundle lean for older laptops.
6. **Zero Paid APIs & Privacy by Default:** No telemetry, no analytics beacons, and no external API calls for journal entries, financial records, or insights.

---

## 2. Directory Structure

```text
src/
├── app/                      # App root, router, providers, command palette
│   ├── App.tsx
│   ├── Router.tsx
│   └── CommandPalette.tsx
├── components/
│   ├── layout/               # AppShell, Sidebar, TopBar, MobileNav, PageHeader
│   ├── ui/                   # Reusable accessible primitives (Button, Card, Modal, Input, Select, Badge, Tabs, EmptyState, Toast)
│   └── charts/               # Lightweight Recharts wrappers with consistent theme tokens
├── db/
│   ├── database.ts           # Dexie schema, versioned migrations, table indices
│   ├── seed.ts               # Clearly tagged Demo Mode dataset + cleanup helpers
│   ├── backup.ts             # Versioned JSON backup export/import + Zod validation
│   └── repositories/         # Domain-specific CRUD & integrity guards
├── features/
│   ├── onboarding/           # First-run setup flow
│   ├── dashboard/            # Mission Control & customizable widget grid
│   ├── finance/              # Overview, Accounts, Transactions, Budgets, EMI/Debt, Savings, Analytics, Simulator
│   ├── growth/               # Learning Centre, Study Timer, Coding Tracker, Projects Kanban
│   ├── habits/               # Habit tracker, rest-day streaks, heatmaps
│   ├── goals/                # Life Goals & Life Roadmap timeline
│   ├── journal/              # Private journal editor, prompts, calendar, export
│   ├── planner/              # Daily Planner, overnight time-blocking, Calendar, conflict detection
│   ├── reviews/              # Weekly & Monthly Review generators + printable export
│   └── settings/             # Preferences, categories, Data & Backups
├── lib/
│   ├── money.ts              # Minor-unit formatting, parsing, safe rounding, transfers
│   ├── dates.ts              # Timezone-aware formatting, overnight interval overlap, week/month bounds
│   ├── financeMath.ts        # Budget allowance, EMI amortization, simulator projections
│   ├── studyMath.ts          # Timestamp timer math, heatmaps, constructive analytics
│   ├── habitMath.ts          # Rest-aware streak & completion calculations
│   ├── insights.ts           # Deterministic rule-based insights engine + extensible provider interface
│   ├── csv.ts                # Safe CSV parser & exporter with duplicate protection
│   └── utils.ts              # Classname merge & shared helpers
├── stores/
│   ├── useAppStore.ts        # Ephemeral UI state (sidebar collapsed, theme, command palette, toasts)
│   └── useTimerStore.ts      # Active focus timer mirror backed by IndexedDB/localStorage persistence
├── types/
│   ├── domain.ts             # Canonical TypeScript interfaces for all entities
│   └── schemas.ts            # Zod schemas for forms, imports, and DB validation
└── test/                     # Vitest unit tests
```

---

## 3. Data Flow & State Management

1. **Persistent Domain State (`Dexie` + `dexie-react-hooks`):**
   - `useLiveQuery` reactively updates only components subscribed to affected tables.
   - All writes go through Zod validation and repository helpers that enforce referential integrity (e.g., preventing account deletion if linked transactions exist without reassignment/confirmation, pairing transfers atomically).
2. **Ephemeral UI State (`Zustand`):**
   - Sidebar collapse state, active Command Palette open state, notification toasts, active modal state.
3. **Timer Resilience:**
   - The active study timer persists `{ status, mode, startedAtMs, pausedAccumulatedMs, durationMs, subjectId, topicId, notes }` into both Zustand and `localStorage` / IndexedDB (`timerState` record).
   - Elapsed time is always computed as:
     - Running: `pausedAccumulatedMs + (Date.now() - startedAtMs)`
     - Paused: `pausedAccumulatedMs`
   - Reloading or reopening the browser restores exact elapsed progress.

---

## 4. Extensibility for Future Cloud Sync

Every stored entity carries:
- `id: string` (UUID v4 / `crypto.randomUUID()`)
- `createdAt: string` (ISO timestamp)
- `updatedAt: string` (ISO timestamp)
- `isDemo?: boolean` (for clean demo removal)

To add Supabase later:
1. Map each Dexie table to a Postgres table with `user_id` and `updated_at`.
2. Add an outbox/sync queue table in Dexie (`syncQueue`) inside a new Dexie version migration (`version(2)`).
3. Wrap repository mutations to enqueue sync events when online/authenticated without touching UI components.

---

## 5. Beginner-Friendly Architectural Notes

- **Why integer minor units?** In JavaScript, `0.1 + 0.2 === 0.30000000000000004`. Storing `₹100.50` as `10050` paise guarantees sums, budgets, and CSV imports never drift by a paisa.
- **Why Dexie instead of `localStorage`?** `localStorage` is synchronous, limited to ~5–10 MB, and stores only strings. IndexedDB via Dexie is asynchronous, handles tens of thousands of transactions smoothly, and supports indexed range queries by date or account.
- **Why timestamp math for timers?** Browser tabs throttle `setInterval` when backgrounded or sleeping. Recording `startedAtMs` means a 45-minute study session remains accurate even if the laptop sleeps or the browser closes.
