export type CurrencyCode = string;
export type IsoDate = string; // YYYY-MM-DD
export type IsoMonth = string; // YYYY-MM
export type IsoTimestamp = string; // ISO-8601

export interface ApiSuccessEnvelope<T> {
  ok: true;
  data: T;
  requestId: string;
}

export interface ApiErrorEnvelope {
  ok: false;
  error: {
    code: string;
    message: string;
    details?: Record<string, unknown>;
    requestId: string;
  };
}

// ============================================================================
// Domain A: Auth, Profile, Devices, Preferences
// ============================================================================
export interface UserProfileDto {
  userId: string;
  email: string;
  displayName: string;
  tagline: string;
  avatarPath?: string;
  currency: CurrencyCode;
  timezone: string;
  wakeTime?: string;
  sleepTime?: string;
  mfaEnabled: boolean;
  updatedAt: IsoTimestamp;
}

export interface UserDeviceDto {
  id: string;
  userId: string;
  deviceFingerprint: string;
  platform: 'android' | 'web' | 'desktop' | 'ios';
  deviceName: string;
  deviceModel?: string;
  appVersion?: string;
  timezone: string;
  hasFcmToken: boolean;
  hasWebPush: boolean;
  isActive: boolean;
  lastSeenAt: IsoTimestamp;
}

export interface UserSessionDto {
  id: string;
  deviceId?: string;
  ipPrefix?: string;
  userAgent?: string;
  isCurrent: boolean;
  lastSeenAt: IsoTimestamp;
  revokedAt?: IsoTimestamp;
  createdAt: IsoTimestamp;
}

// ============================================================================
// Offline Sync Engine V2
// ============================================================================
export type SyncedTableName =
  | 'preferences'
  | 'accounts'
  | 'transactions'
  | 'budgets'
  | 'loans'
  | 'loanPayments'
  | 'savingsGoals'
  | 'savingsContributions'
  | 'subjects'
  | 'learningNodes'
  | 'studySessions'
  | 'codingItems'
  | 'projects'
  | 'habits'
  | 'habitLogs'
  | 'goals'
  | 'journalEntries'
  | 'tasks'
  | 'workDays'
  | 'workSettings';

export interface SyncMutationDto {
  tableName: SyncedTableName;
  recordId: string;
  op: 'upsert' | 'delete';
  payload?: Record<string, unknown>;
  clientUpdatedAt: IsoTimestamp;
  baseVersion?: number;
  idempotencyKey: string;
}

export interface SyncPushRequestDto {
  deviceId: string;
  mutations: SyncMutationDto[];
}

export interface SyncPushResultItemDto {
  tableName: SyncedTableName;
  recordId: string;
  status: 'applied' | 'conflict_needs_review' | 'skipped_stale' | 'rejected';
  serverVersion?: number;
  serverSeq?: number;
  conflictId?: string;
  reason?: string;
}

export interface SyncPushResponseDto {
  results: SyncPushResultItemDto[];
  latestServerSeq: number;
  pendingConflictsCount: number;
}

export interface SyncPullRequestDto {
  deviceId: string;
  cursorSeq: number;
  limit?: number;
}

export interface SyncRemoteRecordDto {
  tableName: SyncedTableName;
  recordId: string;
  payload: Record<string, unknown>;
  version: number;
  serverSeq: number;
  updatedAt: IsoTimestamp;
  deletedAt: IsoTimestamp | null;
}

export interface SyncPullResponseDto {
  records: SyncRemoteRecordDto[];
  nextCursorSeq: number;
  hasMore: boolean;
  serverTime: IsoTimestamp;
}

export interface SyncConflictDto {
  id: string;
  tableName: SyncedTableName;
  recordId: string;
  baseVersion?: number;
  serverVersion: number;
  localPayload: Record<string, unknown>;
  remotePayload: Record<string, unknown>;
  conflictReason: string;
  status: 'pending' | 'resolved' | 'dismissed';
  createdAt: IsoTimestamp;
}

// ============================================================================
// Domain B: Finance (All amounts in integer minor units — paise for INR)
// ============================================================================
export interface FinancialAccountDto {
  id: string;
  userId: string;
  name: string;
  type: 'bank' | 'cash' | 'savings' | 'credit' | 'other';
  institution?: string;
  openingBalanceMinor: number;
  currency: CurrencyCode;
  color: string;
  isArchived: boolean;
  version: number;
  createdAt: IsoTimestamp;
  updatedAt: IsoTimestamp;
  deletedAt?: IsoTimestamp | null;
}

export interface TransactionDto {
  id: string;
  userId: string;
  type: 'income' | 'expense' | 'transfer';
  amountMinor: number;
  accountId: string;
  toAccountId?: string;
  category: string;
  incomeSource?: 'salary' | 'freelance' | 'side_business' | 'bonus' | 'other';
  essentiality?: 'essential' | 'discretionary';
  paymentMethod?: 'upi' | 'cash' | 'card' | 'netbanking' | 'auto_debit' | 'other';
  upiRef?: string;
  date: IsoDate;
  occurredAt: IsoTimestamp;
  description: string;
  notes?: string;
  isRecurring: boolean;
  recurrenceRule: 'none' | 'weekly' | 'monthly' | 'yearly';
  incomeStatus?: 'received' | 'expected';
  expectedAmountMinor?: number;
  importHash?: string;
  sourceRef?: string;
  version: number;
  createdAt: IsoTimestamp;
  updatedAt: IsoTimestamp;
  deletedAt?: IsoTimestamp | null;
}

export interface FinanceReportDto {
  month: IsoMonth;
  totalBalanceMinor: number;
  availableSpendMinor: number;
  incomeMinor: number;
  expectedIncomeMinor: number;
  expenseMinor: number;
  transferVolumeMinor: number;
  savingsRatePercent: number | null;
  categoryBreakdown: Record<string, number>;
  accountBalances: Array<{ accountId: string; name: string; balanceMinor: number }>;
}

// ============================================================================
// Domain C: Work, Attendance, Salary & Geofencing
// ============================================================================
export interface WorkPayRuleDto {
  basis: 'daily' | 'hourly' | 'monthly';
  rateMinor: number;
  currency: CurrencyCode;
  paidDaysInMonth: number;
  paidLeaveMinutes: number;
}

export interface WorkDayDto {
  id: IsoDate;
  userId: string;
  workplaceId?: string;
  status: 'worked' | 'paid_leave' | 'unpaid_leave' | 'day_off' | 'holiday';
  units: 0.5 | 1;
  startTime?: string;
  endTime?: string;
  breakMinutes: number;
  workedMinutes?: number | null;
  overtimeMinutes: number;
  payRule?: WorkPayRuleDto;
  estimatedPayMinor?: number | null;
  notes: string;
  checkInSource: 'manual' | 'geofence' | 'imported';
  version: number;
  updatedAt: IsoTimestamp;
}

export interface WorkplaceDto {
  id: string;
  userId: string;
  name: string;
  addressLabel?: string;
  latitude: number;
  longitude: number;
  radiusMeters: number;
  dwellSeconds: number;
  temporaryExitGraceMinutes: number;
  geofenceEnabled: boolean;
  optInConfirmedAt?: IsoTimestamp;
}

export interface GeofenceEventRequestDto {
  workplaceId: string;
  transition: 'enter' | 'dwell' | 'exit';
  occurredAt: IsoTimestamp;
  deviceId: string;
  idempotencyKey: string;
}

export interface GeofenceEventResponseDto {
  processedStatus: 'processed' | 'deduplicated' | 'ignored_temporary_exit' | 'ignored_disabled';
  bannerMessage?: string;
  workDay?: WorkDayDto;
  overtimeMinutes?: number;
  estimatedPayMinor?: number | null;
}

// ============================================================================
// Notifications, Automations, NEXUS AI, Voice & Budget
// ============================================================================
export type NotificationCategory =
  | 'pomodoro_complete'
  | 'break_complete'
  | 'countdown_complete'
  | 'study_reminder'
  | 'revision_due'
  | 'daily_study_target'
  | 'coding_streak'
  | 'work_shift'
  | 'auto_attendance'
  | 'missing_attendance'
  | 'salary_credit'
  | 'emi_reminder'
  | 'bill_reminder'
  | 'subscription_renewal'
  | 'budget_warning'
  | 'savings_target'
  | 'habit_reminder'
  | 'personal_care'
  | 'sleep_reminder'
  | 'project_deadline'
  | 'github_build_failed'
  | 'important_email'
  | 'college_deadline'
  | 'daily_briefing'
  | 'weekly_summary'
  | 'custom_reminder';

export interface NotificationPreferenceDto {
  category: NotificationCategory;
  enabled: boolean;
  soundEnabled: boolean;
  vibrationEnabled: boolean;
  priority: 'low' | 'normal' | 'high' | 'urgent';
  lockScreenPrivacy: 'full' | 'redacted' | 'hidden';
  leadMinutes: number;
  repeatRule: 'none' | 'daily' | 'weekly' | 'monthly';
  respectQuietHours: boolean;
  quietHoursStart: string;
  quietHoursEnd: string;
  shiftAware: boolean;
}

export interface AiStructuredResponseDto {
  intent: string;
  params: Record<string, unknown>;
  proposedAction: string;
  requiresConfirmation: boolean;
  confirmationToken?: string;
  missingInformation: string[];
  executionResult: Record<string, unknown> | null;
  recordIds: string[];
  suggestedNextActions: string[];
  costSummary: {
    provider: 'deterministic' | 'gemini' | 'openai';
    model: string;
    estimatedPaise: number;
    budgetRemainingPaise: number;
    cached: boolean;
  };
}

export interface AiBudgetStatusDto {
  month: IsoMonth;
  monthlyLimitPaise: number;
  totalSpentPaise: number;
  remainingPaise: number;
  utilizationPercent: number;
  emergencyDisable: boolean;
  buckets: Record<
    'reasoning' | 'voice' | 'document' | 'automation' | 'reserve',
    { limitPaise: number; spentPaise: number; remainingPaise: number }
  >;
  alertsTriggered: Array<50 | 75 | 90 | 100>;
}

export interface DailyBriefingDto {
  generatedAt: IsoTimestamp;
  timezone: string;
  greeting: string;
  shiftContext: {
    isNightShiftMode: boolean;
    nextShiftStart?: string;
    activeWorkStatus?: string;
  };
  facts: {
    todayExpenseMinor: number;
    availableBalanceMinor: number;
    estimatedMonthlySalaryMinor: number;
    workedDaysThisMonth: number;
    upcomingEmis: Array<{ loanId: string; name: string; amountMinor: number; dueInDays: number }>;
    studyProgressPercent: number;
    codingStreakDays: number;
    pendingFeaturesCount: number;
    pendingTasksCount: number;
    importantEmailsCount: number;
  };
  summaryText: string;
  suggestedNextAction: string;
  source: 'deterministic' | 'ai_enhanced';
}
