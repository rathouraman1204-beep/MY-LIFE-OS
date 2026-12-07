# LIFE OS — Development Tasks Tracker

Legend: `[x]` Completed · `[/]` In Progress · `[ ]` Pending

---

## Phase 0: Environment, Docs & Scaffolding
- [x] Inspect Node.js, npm, git, and workspace directory
- [x] Create `IMPLEMENTATION_PLAN.md`, `ARCHITECTURE.md`, `DESIGN_SYSTEM.md`, `DATA_MODEL.md`, `TASKS.md`, `README.md`
- [x] Scaffold Vite + React + TypeScript + Tailwind + dependencies (`@types/node`, `dexie`, `dexie-react-hooks`, `zustand`, `zod`, `recharts`, `framer-motion`, `lucide-react`, `react-router-dom`, `vitest`, `fake-indexeddb`)
- [x] Verify TypeScript strict compilation (`tsc -b`) & Vite build

## Phase 1: Foundation, Design System, DB, Onboarding & Mission Control
- [x] Design tokens (dark/light themes, 5 accent presets, reduced-motion, `@media print`)
- [x] Reusable UI primitives (Button, Card, Input, Select, Modal, Badge, EmptyState, ProgressBar, KpiCard)
- [x] Collapsible sidebar + mobile drawer + TopBar + `Ctrl+K` Command Palette
- [x] Dexie IndexedDB database (`life_os_db`) + Zod schemas + clearly tagged Demo dataset
- [x] Onboarding wizard (clean workspace vs. demo data, currency/timezone/targets)
- [x] Mission Control dashboard with real data widgets + customize/reorder/hide

## Phase 2: Personal Finance OS (Core)
- [x] Financial accounts CRUD, opening balance, live balance math, account ledger, transfers
- [x] Transactions CRUD (income/expense/transfer), recurring flag, expected vs received income, salary history
- [x] Expense filtering, essential vs discretionary split, CSV import & export with duplicate guard
- [x] Monthly & category budgets, daily safe allowance, overspending alerts, comparison
- [x] Financial Overview & Financial Analytics charts + emergency fund coverage

## Phase 3: EMI & Debt, Savings Goals & What-If Simulator
- [x] EMI & Debt manager (honest partial-data handling, amortization, payment history, calendar, extra repayment calculator)
- [x] Savings Goals CRUD, contribution history, required monthly savings & ETA math
- [x] Non-destructive What-If Financial Simulator with baseline vs simulated projections

## Phase 4: Personal Growth OS
- [x] Learning Centre (subjects, chapters, topics, subtopics, notes, resources, revision dates, understanding)
- [x] Focus & Study Timer (Stopwatch & Pomodoro, timestamp persistence across reloads, manual log, session history)
- [x] Learning Analytics (daily/weekly/monthly hours, subject distribution, consistency heatmap, constructive insights)
- [x] Coding Tracker (languages, courses, exercises, skills) & Projects Kanban board

## Phase 5: Habits, Goals, Journal & Planner
- [x] Habit tracker (daily/weekly/custom schedules, rest/skip days, streaks, 28-day heatmap, archive)
- [x] Life Goals & interactive Life Roadmap timeline with linked savings & subjects
- [x] Private local Journal (editor, mood, gratitude, prompts, tags, search, Markdown export)
- [x] Daily & Weekly Planner (time blocking, overnight shifts crossing midnight, overlap conflict detection, reorder) & Monthly Calendar

## Phase 6: Reviews, Intelligence Layer, Settings & Backups
- [x] Weekly & Monthly Reviews with period comparisons & printable report export
- [x] Deterministic rule-based Insights Engine (traceable insights + extensible `InsightsProvider` interface)
- [x] Settings & Data/Backups (profile, preferences, JSON backup export/import validation, demo mode toggle, delete all)

## Phase 7: QA, Testing, Performance & Polish
- [x] Vitest unit tests (`src/test/finance.test.ts`, `src/test/plannerAndGrowth.test.ts` — 15/15 passing)
- [x] `tsc -b` strict typecheck & `vite build` production check
- [x] Interactive browser QA across routes, CRUD flows, timer reload persistence, light/dark themes, and mobile layout
- [x] Finalize `README.md` with test results, known limitations, and future development roadmap
