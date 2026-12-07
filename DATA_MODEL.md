# LIFE OS — Data Model & IndexedDB Schema

**Database Name:** `life_os_db`  
**Engine:** IndexedDB via Dexie (`v1`)  
**Monetary Convention:** All currency fields are stored as **integers in minor units** (e.g., `10000` = ₹100.00).

---

## 1. Core Stores & Entities

### `preferences` (Singleton key `'default'`)
- `id: 'default'`
- `profileName: string`
- `tagline: string`
- `currency: string` (default `'INR'`)
- `timezone: string` (default `'Asia/Kolkata'`)
- `theme: 'dark' | 'light' | 'system'`
- `accentColor: 'indigo' | 'emerald' | 'amber' | 'cyan' | 'rose'`
- `dailyStudyTargetMinutes: number` (default `120`)
- `emergencyFundMonthsTarget: number` (default `6`)
- `onboardingCompleted: boolean`
- `demoModeActive: boolean`
- `reducedMotion: boolean`
- `notificationsEnabled: boolean`
- `dashboardWidgets: DashboardWidgetConfig[]` (`id`, `visible`, `order`, `size`)
- `customExpenseCategories: string[]`
- `customTaskCategories: string[]`
- `updatedAt: string`

### `accounts`
- `id`, `name`, `type` (`'bank' | 'cash' | 'savings' | 'credit' | 'other'`), `institution?`, `openingBalanceMinor`, `color`, `isArchived`, `isDemo?`, `createdAt`, `updatedAt`

### `transactions`
- `id`, `type` (`'income' | 'expense' | 'transfer'`), `amountMinor` (positive integer), `accountId`, `toAccountId?` (for transfers), `category`, `incomeSource?` (`'salary' | 'freelance' | 'side_business' | 'bonus' | 'other'`), `essentiality?` (`'essential' | 'discretionary'`), `date` (`YYYY-MM-DD`), `occurredAt` (ISO), `description`, `notes?`, `isRecurring`, `recurrenceRule?` (`'monthly' | 'weekly' | 'yearly'`), `incomeStatus?` (`'received' | 'expected'`), `expectedAmountMinor?`, `importHash?` (duplicate guard), `isDemo?`, `createdAt`, `updatedAt`

### `budgets`
- `id`, `month` (`YYYY-MM`), `category` (`'__TOTAL__'` for overall or category name), `limitMinor`, `notes?`, `isDemo?`, `createdAt`, `updatedAt`

### `loans` (EMI & Debt)
- `id`, `name`, `lender?`, `principalMinor?`, `annualInterestRate?`, `emiMinor`, `totalInstallments?`, `paidInstallments`, `startDate` (`YYYY-MM-DD`), `paymentDay` (1–31), `linkedAccountId?`, `notes?`, `isDemo?`, `createdAt`, `updatedAt`

### `loanPayments`
- `id`, `loanId`, `amountMinor`, `paymentDate` (`YYYY-MM-DD`), `transactionId?`, `notes?`, `isDemo?`, `createdAt`

### `savingsGoals`
- `id`, `name`, `category`, `targetAmountMinor`, `currentSavedMinor`, `monthlyTargetMinor`, `targetDate` (`YYYY-MM-DD`), `linkedAccountId?`, `notes?`, `isDemo?`, `createdAt`, `updatedAt`

### `savingsContributions`
- `id`, `goalId`, `amountMinor`, `date` (`YYYY-MM-DD`), `notes?`, `transactionId?`, `isDemo?`, `createdAt`

### `subjects` & `learningNodes` (Learning Centre)
- `subjects`: `id`, `name`, `color`, `targetHoursPerWeek`, `description?`, `isDemo?`, `createdAt`, `updatedAt`
- `learningNodes`: `id`, `subjectId`, `parentId?`, `level` (`'chapter' | 'topic' | 'subtopic'`), `title`, `difficulty` (`'beginner' | 'intermediate' | 'advanced'`), `status` (`'not_started' | 'in_progress' | 'review_needed' | 'completed'`), `understanding` (1–5), `nextRevisionDate?`, `studyMinutesLogged`, `notes?`, `resources: { label: string; url?: string }[]`, `milestoneLabel?`, `order`, `isDemo?`, `createdAt`, `updatedAt`

### `studySessions` & `activeTimer`
- `studySessions`: `id`, `subjectId`, `topicId?`, `mode` (`'stopwatch' | 'pomodoro' | 'manual'`), `startedAt` (ISO), `endedAt` (ISO), `durationMinutes`, `notes?`, `isDemo?`, `createdAt`
- `activeTimer` (singleton `'active'`): `id`, `status` (`'idle' | 'running' | 'paused'`), `mode` (`'stopwatch' | 'pomodoro'`), `phase` (`'focus' | 'break'`), `startedAtMs: number | null`, `pausedAccumulatedMs: number`, `targetDurationMs: number`, `focusMinutes: number`, `breakMinutes: number`, `subjectId: string | null`, `topicId: string | null`, `notes: string`

### `codingItems` & `projects`
- `codingItems`: `id`, `kind` (`'language' | 'course' | 'exercise' | 'skill'`), `title`, `language?`, `progressPercent`, `exercisesCompleted?`, `targetExercises?`, `notes?`, `isDemo?`, `createdAt`, `updatedAt`
- `projects`: `id`, `title`, `stage` (`'idea' | 'planning' | 'in_progress' | 'testing' | 'completed'`), `githubUrl?`, `deadline?`, `techStack: string[]`, `milestones: { id: string; title: string; done: boolean }[]`, `notes?`, `isDemo?`, `createdAt`, `updatedAt`

### `habits` & `habitLogs`
- `habits`: `id`, `name`, `category`, `frequency` (`'daily' | 'weekly' | 'custom_days'`), `targetDaysPerWeek` (1–7), `scheduledDays?` (0–6), `reminderTime?`, `notes?`, `archived`, `isDemo?`, `createdAt`, `updatedAt`
- `habitLogs`: `id`, `habitId`, `date` (`YYYY-MM-DD`), `status` (`'completed' | 'skipped'`), `notes?`, `isDemo?`, `createdAt`

### `goals`
- `id`, `title`, `horizon` (`'short_term' | 'monthly' | 'quarterly' | 'yearly' | 'long_term'`), `category`, `priority` (`'low' | 'medium' | 'high'`), `targetDate?`, `status` (`'active' | 'completed' | 'paused'`), `progressPercent`, `milestones: { id: string; title: string; done: boolean }[]`, `linkedSavingsGoalId?`, `linkedSubjectId?`, `notes?`, `isDemo?`, `createdAt`, `updatedAt`

### `journalEntries`
- `id`, `date` (`YYYY-MM-DD`), `title?`, `content`, `mood?` (`'calm' | 'energized' | 'focused' | 'neutral' | 'tired' | 'stressed'`), `gratitude: string[]`, `achievements: string[]`, `challenges?`, `prompts: { learnedToday?: string; wentWell?: string; couldImprove?: string; focusTomorrow?: string }`, `tags: string[]`, `reflectionType` (`'daily' | 'weekly' | 'monthly'`), `isDemo?`, `createdAt`, `updatedAt`

### `tasks` (Planner & Time Blocks)
- `id`, `title`, `category`, `priority` (`'low' | 'medium' | 'high'`), `status` (`'todo' | 'in_progress' | 'done'`), `date` (`YYYY-MM-DD`), `dueDate?`, `startTime?` (`HH:mm`), `endTime?` (`HH:mm`), `crossesMidnight?` (boolean), `blockType` (`'task' | 'work_shift' | 'study' | 'personal' | 'break'`), `recurrence` (`'none' | 'daily' | 'weekly'`), `linkedGoalId?`, `notes?`, `order`, `isDemo?`, `createdAt`, `updatedAt`

---

## 2. Integrity & Migration Rules

- **Unique IDs:** Generated via `crypto.randomUUID()`.
- **Transfers:** Never double-counted; excluded from income & expense aggregates.
- **Duplicate Prevention:** `importHash` on imported transactions (`date|amountMinor|accountId|description`) prevents accidental double-import.
- **Privacy Notice:** IndexedDB data resides purely in the browser profile. Clearing browser site data deletes it; users are encouraged to export JSON backups via `Data & Backups`.
