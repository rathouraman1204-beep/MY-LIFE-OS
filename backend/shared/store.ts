import type {
  FinancialAccountDto,
  NotificationPreferenceDto,
  SyncConflictDto,
  SyncedTableName,
  TransactionDto,
  UserDeviceDto,
  UserProfileDto,
  UserSessionDto,
  WorkDayDto,
  WorkPayRuleDto,
  WorkplaceDto,
} from '@contracts/types';

export interface SyncRecordRow {
  userId: string;
  tableName: SyncedTableName;
  recordId: string;
  payload: Record<string, unknown>;
  version: number;
  serverSeq: number;
  deviceId?: string;
  idempotencyKey?: string;
  updatedAt: string;
  deletedAt: string | null;
}

export interface AuditLogRow {
  id: string;
  userId: string;
  action: string;
  entityType: string;
  entityId?: string;
  severity: 'info' | 'warn' | 'critical';
  metadata: Record<string, unknown>;
  createdAt: string;
}

export interface BudgetRow {
  id: string;
  userId: string;
  month: string;
  category: string;
  limitMinor: number;
  notes?: string;
  version: number;
  updatedAt: string;
  deletedAt?: string | null;
}

export interface LoanRow {
  id: string;
  userId: string;
  name: string;
  lender?: string;
  principalMinor?: number;
  annualInterestRate?: number;
  emiMinor: number;
  totalInstallments?: number;
  paidInstallments: number;
  startDate: string;
  paymentDay: number;
  linkedAccountId?: string;
  updatedAt: string;
  deletedAt?: string | null;
}

export interface LoanPaymentRow {
  id: string;
  userId: string;
  loanId: string;
  amountMinor: number;
  paymentDate: string;
  transactionId?: string;
  createdAt: string;
}

export interface SavingsGoalRow {
  id: string;
  userId: string;
  name: string;
  category: string;
  targetAmountMinor: number;
  currentSavedMinor: number;
  monthlyTargetMinor: number;
  targetDate: string;
  linkedAccountId?: string;
  updatedAt: string;
}

export interface SubscriptionRow {
  id: string;
  userId: string;
  name: string;
  amountMinor: number;
  billingCycle: 'weekly' | 'monthly' | 'quarterly' | 'yearly';
  nextRenewalDate: string;
  reminderDaysBefore: number;
  status: 'active' | 'paused' | 'cancelled';
}

export interface WorkSettingsRow {
  userId: string;
  payRule?: WorkPayRuleDto;
  annualPaidLeaveDays: number;
  overtimeEnabled: boolean;
  overtimeThresholdMinutes: number;
  updatedAt: string;
}

export interface AttendanceEventRow {
  id: string;
  userId: string;
  workplaceId?: string;
  workDayId: string;
  eventType: 'arrival' | 'departure' | 'break_start' | 'break_end' | 'manual_correction' | 'undo';
  source: 'geofence' | 'manual' | 'system';
  occurredAt: string;
  deviceId?: string;
  idempotencyKey?: string;
  isTemporaryExit: boolean;
  undoneByEventId?: string;
  metadata: Record<string, unknown>;
  createdAt: string;
}

export interface SalaryAdjustmentRow {
  id: string;
  userId: string;
  month: string;
  kind: 'bonus' | 'deduction' | 'overtime_payout' | 'reimbursement';
  amountMinor: number;
  reason: string;
  createdAt: string;
}

export interface SubjectRow {
  id: string;
  userId: string;
  name: string;
  color: string;
  targetHoursPerWeek: number;
  updatedAt: string;
}

export interface StudySessionRow {
  id: string;
  userId: string;
  subjectId: string;
  topicId?: string;
  mode: 'stopwatch' | 'pomodoro' | 'manual';
  startedAt: string;
  endedAt: string;
  durationMinutes: number;
  notes?: string;
}

export interface LearningNodeRow {
  id: string;
  userId: string;
  subjectId: string;
  parentId?: string;
  level: 'chapter' | 'topic' | 'subtopic';
  title: string;
  status: 'not_started' | 'in_progress' | 'review_needed' | 'completed';
  understanding: number;
  nextRevisionDate?: string;
  spacedIntervalDays: number;
  spacedEaseFactor: number;
  studyMinutesLogged: number;
}

export interface ProjectRow {
  id: string;
  userId: string;
  title: string;
  stage: 'idea' | 'planning' | 'in_progress' | 'testing' | 'completed';
  githubUrl?: string;
  deadline?: string;
  techStack: string[];
  milestones: Array<{ id: string; title: string; done: boolean }>;
  pendingFeatures: Array<{ id: string; title: string; status: 'backlog' | 'in_progress' | 'done' }>;
  lastActivityAt: string;
  inactivityAlertDays: number;
  updatedAt: string;
}

export interface CodingSessionRow {
  id: string;
  userId: string;
  language: string;
  durationMinutes: number;
  sessionDate: string;
  projectId?: string;
  notes?: string;
}

export interface PlannerTaskRow {
  id: string;
  userId: string;
  title: string;
  category: string;
  priority: 'low' | 'medium' | 'high';
  status: 'todo' | 'in_progress' | 'done';
  date: string;
  startTime?: string;
  endTime?: string;
  crossesMidnight?: boolean;
  blockType: 'task' | 'work_shift' | 'study' | 'personal' | 'break';
  order: number;
  updatedAt: string;
}

export interface HabitRow {
  id: string;
  userId: string;
  name: string;
  category: string;
  frequency: 'daily' | 'weekly' | 'custom_days';
  targetDaysPerWeek: number;
  archived: boolean;
  reminderTime?: string;
}

export interface HabitLogRow {
  id: string;
  userId: string;
  habitId: string;
  date: string;
  status: 'completed' | 'skipped';
}

export interface CareRoutineRow {
  id: string;
  userId: string;
  routineType: 'morning' | 'before_sleep' | 'skincare' | 'grooming' | 'custom';
  title: string;
  steps: Array<{ id: string; label: string }>;
  reminderTime?: string;
  isActive: boolean;
}

export interface SleepRecordRow {
  id: string;
  userId: string;
  sleepStart: string;
  sleepEnd: string;
  durationMinutes: number;
  qualityScore?: number;
  isNightShiftRecovery: boolean;
}

export interface VehicleRow {
  id: string;
  userId: string;
  name: string;
  vehicleType: 'bike' | 'scooter' | 'car' | 'other';
  odometerKm: number;
  linkedLoanId?: string;
}

export interface FuelLogRow {
  id: string;
  userId: string;
  vehicleId: string;
  fillDate: string;
  liters: number;
  amountMinor: number;
  odometerKm?: number;
  computedMileageKmpl?: number;
  linkedTransactionId?: string;
  notes?: string;
}

export interface ScheduledNotificationRow {
  id: string;
  userId: string;
  category: string;
  title: string;
  body: string;
  deepLink: string;
  priority: 'low' | 'normal' | 'high' | 'urgent';
  dedupeKey?: string;
  scheduledFor: string;
  snoozedUntil?: string;
  status: 'pending' | 'queued' | 'sent' | 'snoozed' | 'dismissed' | 'cancelled' | 'failed';
  attemptCount: number;
  readAt?: string;
  createdAt: string;
}

export interface GeofenceEventRow {
  id: string;
  userId: string;
  workplaceId: string;
  transition: 'enter' | 'dwell' | 'exit';
  occurredAt: string;
  deviceId: string;
  idempotencyKey: string;
  processedStatus: 'processed' | 'deduplicated' | 'ignored_temporary_exit' | 'ignored_disabled';
  resultingWorkDayId?: string;
}

export interface IntegrationConnectionRow {
  id: string;
  userId: string;
  provider: 'google' | 'github' | 'n8n';
  accountLabel?: string;
  scopes: string[];
  accessTokenEnc?: string;
  refreshTokenEnc?: string;
  tokenExpiresAt?: string;
  status: 'connected' | 'expired' | 'revoked' | 'error';
  metadata: Record<string, unknown>;
  lastSyncedAt?: string;
}

export interface EmailTriageRow {
  id: string;
  userId: string;
  gmailMessageId: string;
  sender: string;
  subject: string;
  receivedAt: string;
  classification:
    | 'salary_credit'
    | 'transaction_receipt'
    | 'emi_reminder'
    | 'subscription_renewal'
    | 'college_admission'
    | 'important'
    | 'other';
  extractedPayload: Record<string, unknown>;
  status: 'pending' | 'accepted' | 'ignored';
  linkedTransactionId?: string;
}

export interface GitHubRepoRow {
  id: string;
  userId: string;
  projectId?: string;
  repoFullName: string;
  defaultBranch: string;
  openIssuesCount: number;
  openPrsCount: number;
  lastCommitAt?: string;
  lastBuildStatus?: 'success' | 'failure' | 'in_progress' | 'unknown';
}

export interface GitHubEventRow {
  id: string;
  userId: string;
  repoId?: string;
  deliveryId: string;
  eventType: string;
  conclusion?: string;
  summary: string;
  externalUrl?: string;
  occurredAt: string;
}

export interface AutomationRuleRow {
  id: string;
  userId: string;
  name: string;
  triggerType: 'event' | 'schedule';
  triggerKey: string;
  conditions: Array<{ field: string; op: string; value: string | number | boolean }>;
  actionType: string;
  actionParams: Record<string, unknown>;
  isEnabled: boolean;
  cooldownSeconds: number;
  lastTriggeredAt?: string;
}

export interface AutomationExecutionRow {
  id: string;
  userId: string;
  ruleId: string;
  idempotencyKey: string;
  status: 'succeeded' | 'skipped' | 'failed' | 'rate_limited';
  resultSummary: Record<string, unknown>;
  executedAt: string;
}

export interface VaultFileRow {
  id: string;
  userId: string;
  folderId?: string;
  bucketId: string;
  storagePath: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  docCategory: string;
  tags: string[];
  extractedText?: string;
  createdAt: string;
  deletedAt?: string | null;
}

export interface AiMemoryRow {
  id: string;
  userId: string;
  category: string;
  memoryKey: string;
  content: string;
  source: 'user' | 'assistant_approved';
  isActive: boolean;
  updatedAt: string;
}

export interface AiBudgetConfigRow {
  userId: string;
  monthlyLimitPaise: number;
  reasoningLimitPaise: number;
  voiceLimitPaise: number;
  documentLimitPaise: number;
  automationLimitPaise: number;
  reserveLimitPaise: number;
  usdToInrRate: number;
  taxMultiplier: number;
  emergencyDisable: boolean;
}

export interface AiUsageLedgerRow {
  id: string;
  userId: string;
  billingMonth: string;
  featureBucket: 'reasoning' | 'voice' | 'document' | 'automation' | 'reserve';
  provider: string;
  modelId: string;
  requestId: string;
  status: 'reserved' | 'reconciled' | 'released' | 'failed';
  reservedPaise: number;
  actualPaise: number;
  inputTokens: number;
  outputTokens: number;
  cached: boolean;
  createdAt: string;
}

export interface VoiceCommandRow {
  id: string;
  userId: string;
  idempotencyKey: string;
  transcript: string;
  detectedLanguage: 'en' | 'hi' | 'hinglish' | 'unknown';
  intent: string;
  executionResult: Record<string, unknown>;
  undoPayload?: Record<string, unknown>;
  undoneAt?: string;
  createdAt: string;
}

export class BackendStore {
  public seqCounter = 0;
  public readonly profiles = new Map<string, UserProfileDto>();
  public readonly preferences = new Map<string, Record<string, unknown>>();
  public readonly devices = new Map<string, UserDeviceDto>();
  public readonly sessions = new Map<string, UserSessionDto & { userId: string }>();
  public readonly revokedSessionIds = new Set<string>();
  public readonly allowlistEmails = new Set<string>();
  public readonly allowlistUserIds = new Set<string>();
  public ownerMode: 'single_owner' | 'multi_user' = 'single_owner';

  public readonly syncRecords = new Map<string, SyncRecordRow>(); // `${userId}:${table}:${recordId}`
  public readonly syncCursors = new Map<string, number>(); // `${userId}:${deviceId}`
  public readonly syncConflicts = new Map<string, SyncConflictDto & { userId: string }>();
  public readonly auditLogs: AuditLogRow[] = [];

  public readonly accounts = new Map<string, FinancialAccountDto>(); // `${userId}:${id}`
  public readonly transactions = new Map<string, TransactionDto>(); // `${userId}:${id}`
  public readonly budgets = new Map<string, BudgetRow>();
  public readonly loans = new Map<string, LoanRow>();
  public readonly loanPayments: LoanPaymentRow[] = [];
  public readonly savingsGoals = new Map<string, SavingsGoalRow>();
  public readonly subscriptions = new Map<string, SubscriptionRow>();

  public readonly workplaces = new Map<string, WorkplaceDto>();
  public readonly workSettings = new Map<string, WorkSettingsRow>();
  public readonly workDays = new Map<string, WorkDayDto>(); // `${userId}:${id}`
  public readonly attendanceEvents: AttendanceEventRow[] = [];
  public readonly salaryAdjustments: SalaryAdjustmentRow[] = [];
  public readonly geofenceEvents: GeofenceEventRow[] = [];

  public readonly subjects = new Map<string, SubjectRow>();
  public readonly learningNodes = new Map<string, LearningNodeRow>();
  public readonly studySessions: StudySessionRow[] = [];
  public readonly projects = new Map<string, ProjectRow>();
  public readonly codingSessions: CodingSessionRow[] = [];
  public readonly tasks = new Map<string, PlannerTaskRow>();
  public readonly habits = new Map<string, HabitRow>();
  public readonly habitLogs: HabitLogRow[] = [];
  public readonly careRoutines = new Map<string, CareRoutineRow>();
  public readonly sleepRecords: SleepRecordRow[] = [];
  public readonly vehicles = new Map<string, VehicleRow>();
  public readonly fuelLogs: FuelLogRow[] = [];

  public readonly notificationPreferences = new Map<string, NotificationPreferenceDto>(); // `${userId}:${category}`
  public readonly scheduledNotifications = new Map<string, ScheduledNotificationRow>();
  public readonly integrationConnections = new Map<string, IntegrationConnectionRow>(); // `${userId}:${provider}`
  public readonly emailTriageItems = new Map<string, EmailTriageRow>();
  public readonly githubRepos = new Map<string, GitHubRepoRow>();
  public readonly githubEvents: GitHubEventRow[] = [];
  public readonly automationRules = new Map<string, AutomationRuleRow>();
  public readonly automationExecutions: AutomationExecutionRow[] = [];
  public readonly vaultFiles = new Map<string, VaultFileRow>();
  public readonly vaultBlobStorage = new Map<string, Buffer>(); // synthetic local test bucket store

  public readonly aiMemories = new Map<string, AiMemoryRow>();
  public readonly aiBudgetConfigs = new Map<string, AiBudgetConfigRow>();
  public readonly aiUsageLedger: AiUsageLedgerRow[] = [];
  public readonly aiResponseCache = new Map<string, { value: unknown; expiresAtMs: number }>();
  public readonly voiceCommands = new Map<string, VoiceCommandRow>();

  public nextSeq(): number {
    this.seqCounter += 1;
    return this.seqCounter;
  }

  public logAudit(entry: Omit<AuditLogRow, 'id' | 'createdAt'>): void {
    this.auditLogs.push({
      id: crypto.randomUUID(),
      createdAt: new Date().toISOString(),
      ...entry,
    });
  }
}
