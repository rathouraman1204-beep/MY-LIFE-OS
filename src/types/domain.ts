export type ThemeMode = 'dark' | 'light' | 'system';
export type VisualStyle = 'orbit' | 'classic' | 'dusk' | 'iron' | 'daylight' | 'graphite' | 'sage';
export type AccentColor = 'indigo' | 'emerald' | 'amber' | 'cyan' | 'rose';

export type DashboardWidgetId =
  | 'financial_overview'
  | 'monthly_budget'
  | 'upcoming_emis'
  | 'savings_progress'
  | 'today_study'
  | 'weekly_learning'
  | 'upcoming_deadlines'
  | 'habit_overview'
  | 'long_term_goals'
  | 'quick_journal'
  | 'weekly_reflection'
  | 'insights';

export interface DashboardWidgetConfig {
  id: DashboardWidgetId;
  label: string;
  visible: boolean;
  order: number;
}

export interface UserPreferences {
  id: 'default';
  profileName: string;
  tagline: string;
  currency: string;
  timezone: string;
  theme: ThemeMode;
  visualStyle?: VisualStyle;
  mobileShortcuts?: [string, string];
  classicTheme?: ThemeMode;
  glassLevel?: 'off' | 'subtle' | 'medium' | 'high';
  accentColor: AccentColor;
  dailyStudyTargetMinutes: number;
  emergencyFundMonthsTarget: number;
  onboardingCompleted: boolean;
  demoModeActive: boolean;
  reducedMotion: boolean;
  notificationsEnabled: boolean;
  dashboardWidgets: DashboardWidgetConfig[];
  customExpenseCategories: string[];
  customTaskCategories: string[];
  updatedAt: string;
}

export type AccountType = 'bank' | 'cash' | 'savings' | 'credit' | 'other';

export interface FinancialAccount {
  id: string;
  name: string;
  type: AccountType;
  institution?: string;
  openingBalanceMinor: number;
  color: string;
  isArchived: boolean;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type TransactionType = 'income' | 'expense' | 'transfer';
export type IncomeSource = 'salary' | 'freelance' | 'side_business' | 'bonus' | 'other';
export type Essentiality = 'essential' | 'discretionary';
export type RecurrenceRule = 'none' | 'weekly' | 'monthly' | 'yearly';
export type IncomeStatus = 'received' | 'expected';

export interface Transaction {
  id: string;
  type: TransactionType;
  amountMinor: number;
  accountId: string;
  toAccountId?: string;
  category: string;
  incomeSource?: IncomeSource;
  essentiality?: Essentiality;
  date: string; // YYYY-MM-DD
  occurredAt: string; // ISO
  description: string;
  notes?: string;
  isRecurring: boolean;
  recurrenceRule: RecurrenceRule;
  incomeStatus?: IncomeStatus;
  expectedAmountMinor?: number;
  importHash?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface Budget {
  id: string;
  month: string; // YYYY-MM
  category: string; // '__TOTAL__' for overall monthly budget or category name
  limitMinor: number;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface Loan {
  id: string;
  name: string;
  lender?: string;
  principalMinor?: number;
  annualInterestRate?: number; // e.g., 9.5 for 9.5%
  emiMinor: number;
  totalInstallments?: number;
  paidInstallments: number;
  startDate: string; // YYYY-MM-DD
  paymentDay: number; // 1..31
  linkedAccountId?: string;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface LoanPayment {
  id: string;
  loanId: string;
  amountMinor: number;
  paymentDate: string; // YYYY-MM-DD
  transactionId?: string;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
}

export interface SavingsGoal {
  id: string;
  name: string;
  category: string;
  targetAmountMinor: number;
  currentSavedMinor: number;
  monthlyTargetMinor: number;
  targetDate: string; // YYYY-MM-DD
  linkedAccountId?: string;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface SavingsContribution {
  id: string;
  goalId: string;
  amountMinor: number;
  date: string; // YYYY-MM-DD
  notes?: string;
  transactionId?: string;
  isDemo?: boolean;
  createdAt: string;
}

export interface Subject {
  id: string;
  name: string;
  color: string;
  targetHoursPerWeek: number;
  description?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type LearningLevel = 'chapter' | 'topic' | 'subtopic';
export type DifficultyLevel = 'beginner' | 'intermediate' | 'advanced';
export type LearningStatus = 'not_started' | 'in_progress' | 'review_needed' | 'completed';

export interface LearningResource {
  label: string;
  url?: string;
}

export interface LearningNode {
  id: string;
  subjectId: string;
  parentId?: string;
  level: LearningLevel;
  title: string;
  difficulty: DifficultyLevel;
  status: LearningStatus;
  understanding: number; // 1..5
  nextRevisionDate?: string; // YYYY-MM-DD
  studyMinutesLogged: number;
  notes?: string;
  resources: LearningResource[];
  milestoneLabel?: string;
  order: number;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type TimerMode = 'stopwatch' | 'pomodoro' | 'manual';

export interface StudySession {
  id: string;
  subjectId: string;
  topicId?: string;
  mode: TimerMode;
  startedAt: string; // ISO
  endedAt: string; // ISO
  durationMinutes: number;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
}

export interface ActiveTimerState {
  id: 'active';
  status: 'idle' | 'running' | 'paused';
  mode: 'stopwatch' | 'pomodoro';
  phase: 'focus' | 'break';
  startedAtMs: number | null;
  pausedAccumulatedMs: number;
  targetDurationMs: number;
  focusMinutes: number;
  breakMinutes: number;
  subjectId: string | null;
  topicId: string | null;
  notes: string;
}

export type CodingItemKind = 'language' | 'course' | 'exercise' | 'skill';

export interface CodingItem {
  id: string;
  kind: CodingItemKind;
  title: string;
  language?: string;
  progressPercent: number;
  exercisesCompleted?: number;
  targetExercises?: number;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type ProjectStage = 'idea' | 'planning' | 'in_progress' | 'testing' | 'completed';

export interface MilestoneItem {
  id: string;
  title: string;
  done: boolean;
}

export interface ProjectItem {
  id: string;
  title: string;
  stage: ProjectStage;
  githubUrl?: string;
  deadline?: string; // YYYY-MM-DD
  techStack: string[];
  milestones: MilestoneItem[];
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type HabitFrequency = 'daily' | 'weekly' | 'custom_days';

export interface Habit {
  id: string;
  name: string;
  category: string;
  frequency: HabitFrequency;
  targetDaysPerWeek: number;
  scheduledDays?: number[]; // 0=Sun..6=Sat
  reminderTime?: string; // HH:mm
  notes?: string;
  archived: boolean;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type HabitLogStatus = 'completed' | 'skipped';

export interface HabitLog {
  id: string;
  habitId: string;
  date: string; // YYYY-MM-DD
  status: HabitLogStatus;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
}

export type GoalHorizon = 'short_term' | 'monthly' | 'quarterly' | 'yearly' | 'long_term';
export type PriorityLevel = 'low' | 'medium' | 'high';
export type GoalStatus = 'active' | 'completed' | 'paused';

export interface LifeGoal {
  id: string;
  title: string;
  horizon: GoalHorizon;
  category: string;
  priority: PriorityLevel;
  targetDate?: string; // YYYY-MM-DD
  status: GoalStatus;
  progressPercent: number;
  milestones: MilestoneItem[];
  linkedSavingsGoalId?: string;
  linkedSubjectId?: string;
  notes?: string;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type MoodOption = 'calm' | 'energized' | 'focused' | 'neutral' | 'tired' | 'stressed';
export type ReflectionType = 'daily' | 'weekly' | 'monthly';

export interface JournalEntry {
  id: string;
  date: string; // YYYY-MM-DD
  title?: string;
  content: string;
  mood?: MoodOption;
  gratitude: string[];
  achievements: string[];
  challenges?: string;
  prompts: {
    learnedToday?: string;
    wentWell?: string;
    couldImprove?: string;
    focusTomorrow?: string;
  };
  tags: string[];
  reflectionType: ReflectionType;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}

export type TaskStatus = 'todo' | 'in_progress' | 'done';
export type PlannerBlockType = 'task' | 'work_shift' | 'study' | 'personal' | 'break';

export interface PlannerTask {
  id: string;
  title: string;
  category: string;
  priority: PriorityLevel;
  status: TaskStatus;
  date: string; // YYYY-MM-DD
  dueDate?: string; // YYYY-MM-DD
  startTime?: string; // HH:mm
  endTime?: string; // HH:mm
  crossesMidnight?: boolean;
  blockType: PlannerBlockType;
  recurrence: 'none' | 'daily' | 'weekly';
  linkedGoalId?: string;
  notes?: string;
  order: number;
  isDemo?: boolean;
  createdAt: string;
  updatedAt: string;
}
