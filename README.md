# LIFE OS — Architect Your Future.

**LIFE OS** is a local-first Personal Operating System that unifies personal finance, learning, coding/project tracking, habit building, life goal roadmaps, private journaling, and overnight-capable time-blocking into a single fast, privacy-respecting web application.

> **Philosophy:** Turn ambition into measurable progress.

---

## Key Capabilities

- **Mission Control:** Customizable central dashboard driven strictly by live local data, with reorderable/hideable widgets and quick actions.
- **Personal Finance OS:** Multi-account balances (integer minor units), atomic transfers (excluded from income/expense totals), income & expense ledgers, CSV import/export with duplicate protection, category budgets with daily safe allowance, EMI/debt tracking (with honest handling of incomplete loan inputs), savings goals, and a non-destructive What-If Financial Simulator.
- **Personal Growth OS:** Hierarchical Learning Centre (subjects → chapters → topics → subtopics), reload-resilient Stopwatch/Pomodoro Study Timer, constructive learning analytics, coding progress tracker, and a 5-stage Projects Kanban board.
- **Habits & Life Goals:** Rest-day-friendly habit tracking with calendar heatmaps and multi-horizon Life Goals with an interactive Life Roadmap.
- **Private Journal & Planner:** Local-only reflective journal with guided prompts and Markdown export; daily/weekly/monthly planner with overnight-shift time blocking (`22:30` → `06:00`) and overlap conflict detection.
- **Reviews & Rule-Based Insights:** Printable Weekly/Monthly Reviews and deterministic insights traceable directly to stored records—no external AI API required.

---

## Tech Stack

- **Frontend:** React 19, TypeScript (strict), Vite 6, Tailwind CSS v4, Lucide Icons
- **Visualization & Motion:** Recharts, Framer Motion (with reduced-motion support)
- **Persistence & Validation:** IndexedDB (`Dexie`), `Zustand`, `Zod`
- **Routing & Testing:** React Router v7, Vitest, `fake-indexeddb`

---

## Setup & Local Development

```bash
# 1. Install dependencies
npm install

# 2. Start development server
npm run dev

# 3. Run unit tests
npm test

# 4. Typecheck and build for production
npm run build

# 5. Preview production build
npm run preview
```

*(On Windows PowerShell where script execution policies restrict `.ps1` wrappers, use `npm.cmd` and `npx.cmd`.)*

---

## Verification & Test Results

- **Unit Tests (`npm.cmd test`):** `2` test files (`src/test/finance.test.ts`, `src/test/plannerAndGrowth.test.ts`), `15/15` tests passed:
  - Integer minor-unit parsing/formatting & floating-point precision safety
  - Account balance calculation, transfer exclusion from income/expenses, expected vs received income
  - Budget utilization & daily safe allowance math
  - EMI honest partial-data behavior & extra prepayment amortization savings
  - Savings goal ETA & What-If non-destructive simulator
  - Overnight schedule interval resolution & next-day overlap conflict detection
  - Timestamp-based study timer elapsed calculation across reloads
  - Rest-day-preserving habit streak math
  - CSV validation + duplicate `importHash` guard
  - IndexedDB export/Zod validation/restore round-trip (`fake-indexeddb`)
  - Rule-based insights traceability
- **TypeScript & Production Build (`npm.cmd run build`):** `tsc -b` and `vite build` passed with zero errors; lazy-loaded route chunks range from ~0.7 kB to ~26 kB.
- **Interactive Browser QA:** Verified onboarding, demo mode, `Ctrl+K` Command Palette, Transaction CRUD, EMI partial-data guard, What-If Simulator chart, Learning Centre, Projects Kanban, Habits, Life Goals, Journal, Daily Planner overnight shift (`Overnight (+1d)`), Study Timer persistence across page reload, Light/Dark theme switching, and mobile responsiveness (`390×844`) with zero console or page errors.

---

## Privacy & Local Storage Notice

LIFE OS stores records in your browser's IndexedDB by default. If you enable cloud sync, your records, including journal entries, also sync to your Supabase project.

> **Important:** Browser-local storage is **not** an encrypted vault and can be wiped if browser site data is cleared. Use **System → Data and Backups** regularly to export verified JSON backups.

### Set up cloud sync

1. In your Supabase project's **SQL Editor**, run [the database setup SQL](./src/sync/supabaseSetup.sql). You can rerun it if the sync table already exists.
2. In LIFE OS, open **System → Cloud Sync**. Save the same Supabase Project URL and publishable or anon key on both devices, then sign in with the same LIFE OS account.
3. If you're already signed in and the first sync failed, run the setup SQL in the connected Supabase project, then select **Sync Now (Full Two-Way)**. Failed uploads stay queued for retry.

---

## Known Limitations

1. **Single-Browser Local Persistence:** Without cloud sync enabled yet, data stored in IndexedDB stays inside the browser profile on the current device until exported/imported via JSON backups.
2. **Unencrypted Browser Storage:** Browser IndexedDB is readable to local scripts/extensions running on the same origin; sensitive journal/financial files should be backed up to an encrypted drive if shared hardware is used.
3. **Manual Recurrence Logging:** Recurring transactions and recurring tasks carry recurrence metadata (`monthly`, `weekly`, `daily`) for planning and analytics, rather than silently auto-posting future ledger entries without user review.
4. **No Live Bank Aggregation:** Bank credentials and live bank feeds are intentionally excluded in v1 for security and zero-API reliability; CSV import handles statement ingestion.

---

## Future Development Roadmap

- **Optional Passphrase Encryption:** Client-side WebCrypto (`AES-GCM`) encryption for exported backups and optional journal lock.
- **Automated Recurring Posting Prompt:** One-click "Post Due Recurring Transactions" banner at the start of each month.
- **Optional Local/BYO AI Insights Provider:** Plug in a local WebLLM or user-supplied API key behind `InsightsProvider` (`src/lib/insights.ts`) to complement the deterministic engine.

---

## Documentation

- [IMPLEMENTATION_PLAN.md](./IMPLEMENTATION_PLAN.md) — Phased execution roadmap
- [ARCHITECTURE.md](./ARCHITECTURE.md) — System architecture & beginner-friendly design notes
- [DESIGN_SYSTEM.md](./DESIGN_SYSTEM.md) — Tokens, typography, themes, and accessibility
- [DATA_MODEL.md](./DATA_MODEL.md) — IndexedDB schema and integrity invariants
- [TASKS.md](./TASKS.md) — Development task checklist
