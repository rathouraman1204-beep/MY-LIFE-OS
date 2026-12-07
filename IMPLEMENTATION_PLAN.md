# LIFE OS — Implementation Plan

> **Product:** LIFE OS — *Architect Your Future.*  
> **Philosophy:** Turn ambition into measurable progress.  
> **Target Environment:** Local-first browser application optimized for low-spec Windows laptops, zero paid APIs, strict TypeScript, IndexedDB persistence.

---

## Execution Strategy

Development is structured into **7 sequential, verified phases**. Each phase must compile cleanly (`tsc -b`), pass unit tests for its domain logic, and render cleanly before advancing to the next phase.

### Phase 0: Planning & Scaffolding
- Inspect environment (`node`, `npm.cmd`, `git`).
- Create foundational docs: `IMPLEMENTATION_PLAN.md`, `ARCHITECTURE.md`, `DESIGN_SYSTEM.md`, `DATA_MODEL.md`, `TASKS.md`, `README.md`.
- Initialize Vite + React 19 + TypeScript (strict) + Tailwind CSS v4 + Vitest + Dexie + Zustand + Zod + Lucide + Recharts + Framer Motion + React Router.
- Configure path aliases (`@/`), font tokens, reduced-motion defaults, and strict TypeScript options.

### Phase 1: Foundation, Design System, Persistence, Onboarding & Mission Control
- **Design System & App Shell:**
  - Deep charcoal dark theme (`#0B0D10` / `#111419`) & refined crisp light theme (`#F8F9FB` / `#FFFFFF`) via CSS custom properties.
  - Collapsible sidebar grouped by `OVERVIEW`, `FINANCE`, `GROWTH`, `PLANNING`, `SYSTEM`.
  - Mobile responsive drawer navigation & compact top bar with quick-add button and `Ctrl+K` Command Palette trigger.
  - Accessible `Ctrl+K` Command Palette (global navigation, quick actions: add transaction, start focus session, log habit, add task, write journal entry, toggle theme).
  - Lazy-loaded routes (`React.lazy` + `Suspense`) with clean skeleton fallbacks.
- **Persistence & Domain Integrity:**
  - Dexie IndexedDB schema (`life_os_db`) with versioned stores, typed tables, and Zod validation schemas.
  - Seed/Demo data loader clearly tagged as demo mode (`isDemo: true`) and cleanly removable.
  - Explicit local-storage privacy notice (browser-local storage is not an encrypted vault and can be cleared by browser cache wipes; regular JSON backups recommended).
- **Onboarding:**
  - Clean multi-step onboarding modal/flow for first launch: profile name, currency (default `INR`), timezone (default `Asia/Kolkata`), theme, daily study target, and choice to start fresh or load Demonstration Data.
- **Mission Control Dashboard:**
  - Dynamic time-of-day greeting (`Good morning/afternoon/evening, <Name>`), current date in user timezone.
  - Customizable widget layout (reorder, show/hide, reset defaults) persisted in `userPreferences`.
  - Live data-driven widgets: Financial Overview, Monthly Budget Pulse, Upcoming Bills & EMI Payments, Savings Progress, Today's Study Progress, Weekly Learning Activity chart, Important Upcoming Deadlines, Habit Completion Overview, Active Long-Term Goals, Quick Journal Access, Weekly Reflection prompt, Quick-Add Action bar.

### Phase 2: Personal Finance OS (Core)
- **Accounts (`AccountsPage`):**
  - Bank, Cash, Savings, Credit/Custom accounts with opening balance, institution label, color tag, active/archived status.
  - Real-time balance computation: `openingBalance + inflows - outflows + transfersIn - transfersOut` (all in integer minor units, i.e., paise/cents).
  - Account-specific transaction ledger & atomic inter-account transfers (stored as paired/typed transfer records, excluded from income/expense totals).
- **Transactions (`TransactionsPage`):**
  - Full CRUD for Income, Expense, and Transfer entries.
  - Income types: Salary, Freelance, Side-business, Bonus, Other; recurring schedule support + Expected vs. Received tracking & monthly salary history.
  - Expense features: Essential vs. Discretionary flag, custom categories, recurring rules, transaction notes, advanced filtering (search, type, category, account, essential/discretionary, date range), duplicate detection guard on import/creation.
  - CSV import (with Zod validation, header mapping preview, duplicate check) & CSV export.
- **Budgets (`BudgetsPage`):**
  - Monthly overall & category-specific budgets.
  - Real-time utilization bars, remaining allowance, daily safe spending allowance (`remainingBudget / remainingDaysInMonth`), overspending alerts, planned vs. actual comparison, previous-month comparison.
- **Financial Overview & Analytics (`FinancialOverviewPage`, `FinancialAnalyticsPage`):**
  - Income vs. Expense cash flow charts, monthly surplus/deficit, savings rate (`(income - expense) / income`), category distribution donut/bar, essential vs. discretionary split, historical 6/12-month trends, recurring commitments, account balance trend, user-defined emergency fund coverage (months of essential expenses covered).

### Phase 3: EMI & Debt, Savings Goals & What-If Simulator
- **EMI & Debt Management (`EmiDebtPage`):**
  - Loan records: principal, interest rate (annual %), EMI amount, start date, payment day, total tenure (months), paid installments, optional notes.
  - Honest handling of partial data: if principal or interest rate is missing, clearly mark `Outstanding principal: Unavailable (incomplete loan parameters)` instead of fabricating amortization figures.
  - Amortization schedule & outstanding principal when complete data is present, payment logging (linked optionally to an account transaction), upcoming payment calendar, completion date projection, and **Extra Repayment Calculator** (shows interest saved and months reduced without mutating stored loans).
- **Savings Goals (`SavingsGoalsPage`):**
  - Unlimited goals (College fees, Emergency fund, Laptop, Travel, Business capital, custom) with target amount, target date, current saved amount, monthly contribution target.
  - Computed metrics: remaining amount, required monthly savings to hit target date, projected completion date at current monthly target, contribution history log, progress bars.
- **What-If Financial Simulator (`SimulatorPage`):**
  - Non-destructive sandbox initialized from real user financial averages/records.
  - Sliders & numeric inputs for monthly income delta, essential/discretionary expense adjustments, additional savings allocation, and extra EMI prepayments.
  - Real-time 12–60 month net cash flow, emergency fund runway, savings goal arrival dates, and debt payoff curve comparisons (Baseline vs. Simulated).

### Phase 4: Personal Growth OS — Learning, Study Timer & Coding Tracker
- **Learning Centre (`LearningCentrePage`):**
  - Custom subjects (Mathematics, Physics, Chemistry, Python, C/C++, Web Dev, Electronics, Semiconductor Engineering, Business & Entrepreneurship, or custom).
  - Hierarchical roadmap: Subject → Chapters → Topics → Subtopics.
  - Topic metadata: difficulty (`beginner`, `intermediate`, `advanced`), status (`not_started`, `in_progress`, `review_needed`, `completed`), self-assessed understanding (1–5), revision date, personal notes, learning resources (links/books), study time logged, custom milestones.
- **Study Timer (`StudyTimerPage`):**
  - Stopwatch & Pomodoro modes (custom focus duration, short/long break durations).
  - Persisted active timer state in IndexedDB/localStorage using `startedAt` + `accumulatedPausedMs` timestamp math — survives page reloads and browser closes accurately.
  - Subject & topic selector, session notes, daily study target bar, manual session entry, full session history log.
- **Learning Analytics (integrated in Learning Centre & Study Timer):**
  - Daily/weekly/monthly study hours, subject distribution chart, 12-week study consistency heatmap, planned vs. actual hours, topic completion rate, constructive insights (rest days respected, zero punitive scoring).
- **Coding Tracker & Projects (`CodingTrackerPage`, `ProjectsPage`):**
  - Track programming languages, courses, coding exercises count/notes, skills, milestones.
  - Dedicated **Projects Kanban Board** (`Idea` → `Planning` → `In Progress` → `Testing` → `Completed`) with GitHub repository URL, deadline, tech stack tags, learning notes, milestones, and quick stage transitions.

### Phase 5: Habits, Life Goals, Journal & Planner
- **Habit Management (`HabitsPage`):**
  - Daily, weekly (N times/week), or specific-days-of-week schedules, custom categories, notes, optional reminder time, archived state.
  - Log completions with `completed`, `skipped` (intentional rest/skip without breaking sustainable streaks), or missed, plus daily notes.
  - 90-day calendar heatmap, current & longest streaks (respecting rest/skip days), weekly completion percentage, constructive consistency messaging.
- **Life Goals & Roadmap (`LifeGoalsPage`):**
  - Horizons: `short_term`, `monthly`, `quarterly`, `yearly`, `long_term`.
  - Categories: Education, Career, Finance, Health, Personal Development, Creative.
  - Actionable milestones/sub-steps, priority, target date, progress auto-computed from milestones or manually adjusted, linked tasks, linked savings goals, linked learning subjects.
  - Interactive **Life Roadmap Timeline** view grouped by horizon & category.
- **Journal & Reflection (`JournalPage`):**
  - Private local-first editor with formatted markdown-lite/rich sections: freeform entry, optional mood check-in, gratitude list, daily achievements, challenges & lessons, and optional guided prompts (*What did I learn today?*, *What went well?*, *What could I improve?*, *What deserves my attention tomorrow?*).
  - Custom tags, calendar view, full-text search, weekly/monthly reflection tags, JSON/Markdown local export, explicit local-privacy badge.
- **Daily Planner & Calendar (`PlannerPage`, `CalendarPage`):**
  - Daily & weekly time-blocking + task list + monthly calendar overview.
  - Tasks with priorities, custom categories, deadlines, recurring rules, linked goals, completion toggles, drag-and-drop / reorder & move between status/time slots.
  - **Overnight-safe time blocks:** supports schedules like `22:00` → `06:00` (next day) cleanly using full ISO timestamps / minute-offset spans (`startAt` < `endAt` across midnight).
  - **Conflict detection:** accurately detects overlapping time blocks (including overnight spans) and surfaces non-blocking conflict warnings.

### Phase 6: Reviews, Intelligence Layer, Settings & Backups
- **Weekly & Monthly Reviews (`WeeklyReviewPage`, `MonthlyReviewPage`):**
  - Aggregated period reports from real DB data: income, expenses, net savings, savings goal deltas, study hours, subjects studied, projects progressed, habits completed, goals achieved, unfinished priorities, personal reflections, upcoming priorities.
  - Period-over-period comparison (e.g., vs. prior week/month when prior data exists).
  - Print / PDF export via clean `@media print` stylesheet.
- **Rule-Based Intelligence Layer (`src/lib/insights.ts`):**
  - Pure deterministic analyzer reading local DB snapshots to emit traceable insights (each insight includes `sourceMetric`, `basisText`, and route link).
  - Covers spending trends, upcoming bills/EMIs, savings trajectory, budget deviations, study consistency, subject balance, upcoming deadlines, habit momentum, goal progress.
  - Exposes `InsightsProvider` interface so an optional external/local AI provider can plug in cleanly in the future without altering consumers.
- **Settings & Data/Backups (`SettingsPage`, `DataBackupsPage`):**
  - Profile, currency, timezone, theme, accent color, dashboard widget customization, daily study target, emergency fund target months, custom categories, notification/reminder preferences.
  - Full JSON backup export (versioned envelope with checksum/metadata), validated JSON import (with dry-run preview & conflict strategy), Demo Mode toggle/clear demo data, and explicit multi-step "Delete All Data" reset.

### Phase 7: Testing, Performance, Accessibility & QA Verification
- Comprehensive Vitest unit test suites:
  - Monetary arithmetic (minor units, transfers excluded from income/expense, savings rate, budget daily allowance).
  - EMI & amortization math (complete vs. incomplete loan honesty, extra prepayment simulation).
  - Overnight time-block overlap & conflict detection.
  - Timestamp-based study timer elapsed calculation across reloads.
  - Habit streak calculation respecting rest/skip days.
  - Rule-based insights engine traceability.
  - Backup export/import Zod schema validation & CSV parser.
- TypeScript `tsc -b` zero errors & Vite production build (`npm.cmd run build`) bundle inspection.
- Live browser verification of all routes, interactive CRUD flows, charts, empty states, light/dark themes, `Ctrl+K`, responsive mobile layout, and console error audit.
