import { z } from 'zod';

const isoDateRegex = /^\d{4}-\d{2}-\d{2}$/;
const monthRegex = /^\d{4}-\d{2}$/;
const timeRegex = /^([01]\d|2[0-3]):[0-5]\d$/;

export const deviceRegisterSchema = z.object({
  deviceFingerprint: z.string().min(4).max(128),
  platform: z.enum(['android', 'web', 'desktop', 'ios']),
  deviceName: z.string().trim().min(1).max(80),
  deviceModel: z.string().trim().max(80).optional(),
  appVersion: z.string().trim().max(32).optional(),
  timezone: z.string().min(1).max(64).default('Asia/Kolkata'),
  pushFcmToken: z.string().min(10).max(4096).optional(),
  webPushSubscription: z.record(z.unknown()).optional(),
});

export const profileUpdateSchema = z.object({
  displayName: z.string().trim().min(1).max(80).optional(),
  tagline: z.string().trim().max(140).optional(),
  currency: z.string().regex(/^[A-Z]{3}$/).optional(),
  timezone: z.string().min(1).max(64).optional(),
  wakeTime: z.string().regex(timeRegex).optional(),
  sleepTime: z.string().regex(timeRegex).optional(),
});

export const syncedTableNameSchema = z.enum([
  'preferences',
  'accounts',
  'transactions',
  'budgets',
  'loans',
  'loanPayments',
  'savingsGoals',
  'savingsContributions',
  'subjects',
  'learningNodes',
  'studySessions',
  'codingItems',
  'projects',
  'habits',
  'habitLogs',
  'goals',
  'journalEntries',
  'tasks',
  'workDays',
  'workSettings',
]);

export const syncPushSchema = z.object({
  deviceId: z.string().min(1).max(128),
  mutations: z
    .array(
      z.object({
        tableName: syncedTableNameSchema,
        recordId: z.string().min(1).max(160),
        op: z.enum(['upsert', 'delete']),
        payload: z.record(z.unknown()).optional(),
        clientUpdatedAt: z.string().datetime({ offset: true }),
        baseVersion: z.number().int().nonnegative().optional(),
        idempotencyKey: z.string().min(4).max(128),
      }),
    )
    .max(200),
});

export const syncPullSchema = z.object({
  deviceId: z.string().min(1).max(128),
  cursorSeq: z.number().int().nonnegative(),
  limit: z.number().int().min(1).max(500).default(200),
});

export const conflictResolveSchema = z.object({
  resolution: z.enum(['keep_local', 'keep_remote', 'merge']),
  mergedPayload: z.record(z.unknown()).optional(),
});

export const createAccountSchema = z.object({
  id: z.string().min(1).optional(),
  name: z.string().trim().min(1).max(80),
  type: z.enum(['bank', 'cash', 'savings', 'credit', 'other']),
  institution: z.string().trim().max(60).optional(),
  openingBalanceMinor: z.number().int(),
  currency: z.string().regex(/^[A-Z]{3}$/).default('INR'),
  color: z.string().min(1).default('#6366F1'),
});

export const createTransactionSchema = z
  .object({
    id: z.string().min(1).optional(),
    type: z.enum(['income', 'expense', 'transfer']),
    amountMinor: z.number().int().positive('Amount must be greater than zero').safe(),
    accountId: z.string().min(1),
    toAccountId: z.string().min(1).optional(),
    category: z.string().trim().min(1).max(60),
    incomeSource: z.enum(['salary', 'freelance', 'side_business', 'bonus', 'other']).optional(),
    essentiality: z.enum(['essential', 'discretionary']).optional(),
    paymentMethod: z.enum(['upi', 'cash', 'card', 'netbanking', 'auto_debit', 'other']).default('upi'),
    upiRef: z.string().max(80).optional(),
    date: z.string().regex(isoDateRegex),
    occurredAt: z.string().datetime({ offset: true }).optional(),
    description: z.string().trim().min(1).max(200),
    notes: z.string().max(500).optional(),
    isRecurring: z.boolean().default(false),
    recurrenceRule: z.enum(['none', 'weekly', 'monthly', 'yearly']).default('none'),
    incomeStatus: z.enum(['received', 'expected']).optional(),
    expectedAmountMinor: z.number().int().nonnegative().optional(),
    importHash: z.string().max(160).optional(),
  })
  .refine((d) => d.type !== 'transfer' || (!!d.toAccountId && d.toAccountId !== d.accountId), {
    message: 'Transfer requires a different destination account',
    path: ['toAccountId'],
  });

export const createBudgetSchema = z.object({
  id: z.string().min(1).optional(),
  month: z.string().regex(monthRegex),
  category: z.string().trim().min(1).max(60),
  limitMinor: z.number().int().nonnegative().safe(),
  notes: z.string().max(300).optional(),
});

export const workPayRuleSchema = z.object({
  basis: z.enum(['daily', 'hourly', 'monthly']),
  rateMinor: z.number().int().positive().safe(),
  currency: z.string().regex(/^[A-Z]{3}$/).default('INR'),
  paidDaysInMonth: z.number().int().min(1).max(31).default(26),
  paidLeaveMinutes: z.number().int().min(1).max(1440).default(480),
});

export const workDayUpsertSchema = z.object({
  id: z.string().regex(isoDateRegex),
  workplaceId: z.string().uuid().optional(),
  status: z.enum(['worked', 'paid_leave', 'unpaid_leave', 'day_off', 'holiday']),
  units: z.union([z.literal(0.5), z.literal(1)]),
  startTime: z.string().regex(timeRegex).optional(),
  endTime: z.string().regex(timeRegex).optional(),
  breakMinutes: z.number().int().min(0).max(1439).default(0),
  notes: z.string().trim().max(500).default(''),
  payRule: workPayRuleSchema.optional(),
});

export const workplaceSchema = z.object({
  name: z.string().trim().min(1).max(80),
  addressLabel: z.string().max(160).optional(),
  latitude: z.number().min(-90).max(90),
  longitude: z.number().min(-180).max(180),
  radiusMeters: z.number().int().min(50).max(5000).default(150),
  dwellSeconds: z.number().int().min(0).max(1800).default(120),
  temporaryExitGraceMinutes: z.number().int().min(0).max(180).default(20),
  geofenceEnabled: z.boolean().default(false),
  optInConfirmed: z.boolean().default(false),
});

export const geofenceEventSchema = z.object({
  workplaceId: z.string().min(1),
  transition: z.enum(['enter', 'dwell', 'exit']),
  occurredAt: z.string().datetime({ offset: true }),
  deviceId: z.string().min(1),
  idempotencyKey: z.string().min(4).max(128),
});

export const aiCommandSchema = z.object({
  prompt: z.string().trim().min(1).max(4000),
  conversationId: z.string().uuid().optional(),
  preferredProvider: z.enum(['auto', 'deterministic', 'gemini', 'openai']).default('auto'),
  confirmationToken: z.string().optional(),
});

export const voiceCommandSchema = z.object({
  transcript: z.string().trim().min(1).max(2000),
  languageHint: z.enum(['auto', 'en', 'hi', 'hinglish']).default('auto'),
  idempotencyKey: z.string().min(4).max(128),
  confirmationToken: z.string().optional(),
});

export const vaultUploadRequestSchema = z.object({
  fileName: z.string().trim().min(1).max(180),
  mimeType: z.enum([
    'application/pdf',
    'image/png',
    'image/jpeg',
    'image/webp',
    'text/plain',
    'text/markdown',
    'application/json',
  ]),
  sizeBytes: z.number().int().positive().max(10 * 1024 * 1024),
  docCategory: z
    .enum(['receipt', 'certificate', 'study_material', 'college', 'vehicle', 'identity', 'work', 'general'])
    .default('general'),
  folderId: z.string().uuid().optional(),
  tags: z.array(z.string().trim().min(1).max(32)).max(20).default([]),
});

export const automationRuleSchema = z.object({
  name: z.string().trim().min(1).max(80),
  triggerType: z.enum(['event', 'schedule']),
  triggerKey: z.string().min(1).max(80),
  conditions: z
    .array(
      z.object({
        field: z.string().min(1),
        op: z.enum(['eq', 'neq', 'gt', 'gte', 'lt', 'lte', 'contains']),
        value: z.union([z.string(), z.number(), z.boolean()]),
      }),
    )
    .default([]),
  actionType: z.enum([
    'record_attendance',
    'calculate_daily_earnings',
    'update_finance_summary',
    'send_notification',
    'update_study_streak',
    'propose_expense',
    'trigger_n8n_webhook',
  ]),
  actionParams: z.record(z.unknown()).default({}),
  cooldownSeconds: z.number().int().min(0).max(86400).default(60),
  isEnabled: z.boolean().default(true),
});
