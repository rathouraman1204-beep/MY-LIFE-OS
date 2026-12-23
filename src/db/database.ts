import { workspace } from '@/db/workspace';
import Dexie, { type Table } from 'dexie';
import type { WorkDay, WorkSettings } from '@/types/schemas';
import type {
  ActiveTimerState,
  Budget,
  CodingItem,
  DashboardWidgetConfig,
  FinancialAccount,
  Habit,
  HabitLog,
  JournalEntry,
  LearningNode,
  LifeGoal,
  Loan,
  LoanPayment,
  PlannerTask,
  ProjectItem,
  SavingsContribution,
  SavingsGoal,
  StudySession,
  Subject,
  Transaction,
  UserPreferences,
} from '@/types/domain';

export const DEFAULT_DASHBOARD_WIDGETS: DashboardWidgetConfig[] = [
  { id: 'financial_overview', label: 'Financial Overview', visible: true, order: 0 },
  { id: 'monthly_budget', label: 'Monthly Budget Pulse', visible: true, order: 1 },
  { id: 'today_study', label: "Today's Study Progress", visible: true, order: 2 },
  { id: 'habit_overview', label: 'Habit Completion', visible: true, order: 3 },
  { id: 'weekly_learning', label: 'Weekly Learning Activity', visible: true, order: 4 },
  { id: 'upcoming_emis', label: 'Upcoming Bills & EMIs', visible: true, order: 5 },
  { id: 'savings_progress', label: 'Savings Progress', visible: true, order: 6 },
  { id: 'upcoming_deadlines', label: 'Upcoming Deadlines', visible: true, order: 7 },
  { id: 'long_term_goals', label: 'Long-Term Goals', visible: true, order: 8 },
  { id: 'quick_journal', label: 'Quick Journal', visible: true, order: 9 },
  { id: 'weekly_reflection', label: 'Weekly Reflection', visible: true, order: 10 },
  { id: 'insights', label: 'Personal Insights', visible: true, order: 11 },
];

export const DEFAULT_EXPENSE_CATEGORIES = [
  'Housing & Rent',
  'Groceries',
  'Dining & Coffee',
  'Utilities & Internet',
  'Transport',
  'Education & Books',
  'Health & Fitness',
  'EMI & Debt',
  'Software & Tools',
  'Personal & Leisure',
  'General',
];

export const DEFAULT_TASK_CATEGORIES = [
  'Deep Work',
  'Study',
  'Work Shift',
  'Finance',
  'Health',
  'Personal',
];

export function createDefaultPreferences(): UserPreferences {
  return {
    id: 'default',
    profileName: 'Explorer',
    tagline: 'Architect Your Future.',
    currency: 'INR',
    timezone: 'Asia/Kolkata',
    theme: 'dark',
    visualStyle: 'dusk',
    accentColor: 'indigo',
    dailyStudyTargetMinutes: 120,
    emergencyFundMonthsTarget: 6,
    onboardingCompleted: false,
    demoModeActive: false,
    reducedMotion: false,
    notificationsEnabled: true,
    dashboardWidgets: DEFAULT_DASHBOARD_WIDGETS,
    customExpenseCategories: DEFAULT_EXPENSE_CATEGORIES,
    customTaskCategories: DEFAULT_TASK_CATEGORIES,
    updatedAt: new Date().toISOString(),
  };
}

export function createDefaultActiveTimer(): ActiveTimerState {
  return {
    id: 'active',
    status: 'idle',
    mode: 'pomodoro',
    phase: 'focus',
    startedAtMs: null,
    pausedAccumulatedMs: 0,
    targetDurationMs: 25 * 60 * 1000,
    focusMinutes: 25,
    breakMinutes: 5,
    subjectId: null,
    topicId: null,
    notes: '',
  };
}

export interface SyncOutboxItem {
  id: string; // `${tableName}:${recordId}`
  tableName: string;
  recordId: string;
  op: 'upsert' | 'delete';
  payload?: Record<string, unknown>;
  updatedAt: string;
  queuedAt: number;
}

export class LifeOSDatabase extends Dexie {
  workDays!: Table<WorkDay, string>;
  workSettings!: Table<WorkSettings, 'default'>;
  preferences!: Table<UserPreferences, 'default'>;
  accounts!: Table<FinancialAccount, string>;
  transactions!: Table<Transaction, string>;
  budgets!: Table<Budget, string>;
  loans!: Table<Loan, string>;
  loanPayments!: Table<LoanPayment, string>;
  savingsGoals!: Table<SavingsGoal, string>;
  savingsContributions!: Table<SavingsContribution, string>;
  subjects!: Table<Subject, string>;
  learningNodes!: Table<LearningNode, string>;
  studySessions!: Table<StudySession, string>;
  activeTimer!: Table<ActiveTimerState, 'active'>;
  codingItems!: Table<CodingItem, string>;
  projects!: Table<ProjectItem, string>;
  habits!: Table<Habit, string>;
  habitLogs!: Table<HabitLog, string>;
  goals!: Table<LifeGoal, string>;
  journalEntries!: Table<JournalEntry, string>;
  tasks!: Table<PlannerTask, string>;
  syncOutbox!: Table<SyncOutboxItem, string>;

  constructor() {
    super(workspace.database);
    this.version(1).stores({
      preferences: 'id',
      accounts: 'id, type, isArchived, isDemo',
      transactions: 'id, type, accountId, toAccountId, category, date, isRecurring, importHash, isDemo',
      budgets: 'id, month, category, [month+category], isDemo',
      loans: 'id, paymentDay, isDemo',
      loanPayments: 'id, loanId, paymentDate, isDemo',
      savingsGoals: 'id, category, targetDate, isDemo',
      savingsContributions: 'id, goalId, date, isDemo',
      subjects: 'id, name, isDemo',
      learningNodes: 'id, subjectId, parentId, level, status, nextRevisionDate, isDemo',
      studySessions: 'id, subjectId, topicId, startedAt, isDemo',
      activeTimer: 'id',
      codingItems: 'id, kind, language, isDemo',
      projects: 'id, stage, deadline, isDemo',
      habits: 'id, category, archived, isDemo',
      habitLogs: 'id, habitId, date, [habitId+date], isDemo',
      goals: 'id, horizon, category, status, targetDate, isDemo',
      journalEntries: 'id, date, reflectionType, isDemo',
      tasks: 'id, date, status, priority, blockType, linkedGoalId, isDemo',
    });

    this.version(2).stores({
      syncOutbox: 'id, tableName, recordId, queuedAt',
    });

    this.version(3).stores({ workDays: 'id', workSettings: 'id' });
  }
}

export const db = new LifeOSDatabase();

export async function ensureInitializedDb(): Promise<UserPreferences> {
  const existing = await db.preferences.get('default');
  if (existing) return existing;
  const prefs = createDefaultPreferences();
  await db.preferences.put(prefs);
  const timer = await db.activeTimer.get('active');
  if (!timer) {
    await db.activeTimer.put(createDefaultActiveTimer());
  }
  return prefs;
}
