import { z } from 'zod';
import { workedMinutes } from '@/lib/workPay';

const isoDateRegex = /^\d{4}-\d{2}-\d{2}$/;
const monthRegex = /^\d{4}-\d{2}$/;
const timeRegex = /^([01]\d|2[0-3]):[0-5]\d$/;

export const accountSchema = z.object({
  id: z.string().min(1),
  name: z.string().trim().min(1, 'Account name is required').max(60),
  type: z.enum(['bank', 'cash', 'savings', 'credit', 'other']),
  institution: z.string().trim().max(60).optional(),
  openingBalanceMinor: z.number().int(),
  color: z.string().min(1),
  isArchived: z.boolean(),
  isDemo: z.boolean().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

export const transactionSchema = z
  .object({
    id: z.string().min(1),
    type: z.enum(['income', 'expense', 'transfer']),
    amountMinor: z.number().int().positive('Amount must be greater than zero'),
    accountId: z.string().min(1, 'Account is required'),
    toAccountId: z.string().optional(),
    category: z.string().trim().min(1, 'Category is required').max(50),
    incomeSource: z.enum(['salary', 'freelance', 'side_business', 'bonus', 'other']).optional(),
    essentiality: z.enum(['essential', 'discretionary']).optional(),
    date: z.string().regex(isoDateRegex, 'Invalid date (YYYY-MM-DD)'),
    occurredAt: z.string(),
    description: z.string().trim().min(1, 'Description is required').max(140),
    notes: z.string().max(500).optional(),
    isRecurring: z.boolean(),
    recurrenceRule: z.enum(['none', 'weekly', 'monthly', 'yearly']),
    incomeStatus: z.enum(['received', 'expected']).optional(),
    expectedAmountMinor: z.number().int().nonnegative().optional(),
    importHash: z.string().optional(),
    isDemo: z.boolean().optional(),
    createdAt: z.string(),
    updatedAt: z.string(),
  })
  .refine(
    (data) => data.type !== 'transfer' || (!!data.toAccountId && data.toAccountId !== data.accountId),
    {
      message: 'Transfer requires a different destination account',
      path: ['toAccountId'],
    },
  );

export const budgetSchema = z.object({
  id: z.string().min(1),
  month: z.string().regex(monthRegex, 'Invalid month (YYYY-MM)'),
  category: z.string().trim().min(1),
  limitMinor: z.number().int().nonnegative(),
  notes: z.string().max(300).optional(),
  isDemo: z.boolean().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

export const loanSchema = z.object({
  id: z.string().min(1),
  name: z.string().trim().min(1, 'Loan name is required').max(80),
  lender: z.string().trim().max(60).optional(),
  principalMinor: z.number().int().positive().optional(),
  annualInterestRate: z.number().min(0).max(100).optional(),
  emiMinor: z.number().int().positive('EMI amount must be positive'),
  totalInstallments: z.number().int().positive().max(600).optional(),
  paidInstallments: z.number().int().nonnegative(),
  startDate: z.string().regex(isoDateRegex),
  paymentDay: z.number().int().min(1).max(31),
  linkedAccountId: z.string().optional(),
  notes: z.string().max(500).optional(),
  isDemo: z.boolean().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

export const savingsGoalSchema = z.object({
  id: z.string().min(1),
  name: z.string().trim().min(1).max(80),
  category: z.string().trim().min(1).max(50),
  targetAmountMinor: z.number().int().positive(),
  currentSavedMinor: z.number().int().nonnegative(),
  monthlyTargetMinor: z.number().int().nonnegative(),
  targetDate: z.string().regex(isoDateRegex),
  linkedAccountId: z.string().optional(),
  notes: z.string().max(500).optional(),
  isDemo: z.boolean().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

export const plannerTaskSchema = z.object({
  id: z.string().min(1),
  title: z.string().trim().min(1, 'Task title is required').max(120),
  category: z.string().trim().min(1).max(50),
  priority: z.enum(['low', 'medium', 'high']),
  status: z.enum(['todo', 'in_progress', 'done']),
  date: z.string().regex(isoDateRegex),
  dueDate: z.string().regex(isoDateRegex).optional(),
  startTime: z.string().regex(timeRegex).optional(),
  endTime: z.string().regex(timeRegex).optional(),
  crossesMidnight: z.boolean().optional(),
  blockType: z.enum(['task', 'work_shift', 'study', 'personal', 'break']),
  recurrence: z.enum(['none', 'daily', 'weekly']),
  linkedGoalId: z.string().optional(),
  notes: z.string().max(500).optional(),
  order: z.number().int(),
  isDemo: z.boolean().optional(),
  createdAt: z.string(),
  updatedAt: z.string(),
});

const workPayRuleSchema = z.object({
  basis: z.enum(['daily', 'hourly', 'monthly']),
  rateMinor: z.number().int().positive('Enter a pay rate greater than zero.').safe(),
  currency: z.string().regex(/^[A-Z]{3}$/),
  paidDaysInMonth: z.number().int().min(1).max(31),
  paidLeaveMinutes: z.number().int().min(1).max(1440),
});

export const workSettingsSchema = z.object({
  id: z.literal('default'),
  payRule: workPayRuleSchema.optional(),
  annualPaidLeaveDays: z.number().min(0).max(366).multipleOf(0.5).optional(),
  updatedAt: z.string().datetime({ offset: true }),
});

export const workDaySchema = z.object({
  id: z.string().regex(isoDateRegex).refine((date) => {
    const parsed = Date.parse(`${date}T00:00:00Z`);
    return Number.isFinite(parsed) && new Date(parsed).toISOString().slice(0, 10) === date;
  }, 'Choose a valid date.'),
  status: z.enum(['worked', 'paid_leave', 'unpaid_leave', 'day_off']),
  units: z.union([z.literal(1), z.literal(0.5)]),
  startTime: z.string().regex(timeRegex).optional(),
  endTime: z.string().regex(timeRegex).optional(),
  breakMinutes: z.number().int().min(0).max(1439),
  notes: z.string().trim().max(500),
  payRule: workPayRuleSchema.optional(),
  updatedAt: z.string().datetime({ offset: true }),
}).superRefine((day, ctx) => {
  if (day.status !== 'worked') return;
  const { startTime, endTime, breakMinutes } = day;
  if (!startTime || !endTime) {
    if (startTime || endTime || breakMinutes > 0 || day.payRule?.basis === 'hourly') {
      ctx.addIssue({ code: 'custom', message: 'Enter both shift times to calculate hours.' });
    }
    return;
  }
  if (workedMinutes(day) === null) {
    ctx.addIssue({ code: 'custom', message: 'The shift must be longer than the unpaid break.' });
  }
});

export type WorkPayRule = z.infer<typeof workPayRuleSchema>;
export type WorkSettings = z.infer<typeof workSettingsSchema>;
export type WorkDay = z.infer<typeof workDaySchema>;

export const backupEnvelopeSchema = z.object({
  schemaVersion: z.number().int().min(1),
  app: z.literal('LIFE_OS'),
  exportedAt: z.string(),
  data: z.object({
    preferences: z.array(z.record(z.unknown())).optional(),
    accounts: z.array(accountSchema).default([]),
    transactions: z.array(transactionSchema).default([]),
    budgets: z.array(budgetSchema).default([]),
    loans: z.array(loanSchema).default([]),
    loanPayments: z.array(z.record(z.unknown())).default([]),
    savingsGoals: z.array(savingsGoalSchema).default([]),
    savingsContributions: z.array(z.record(z.unknown())).default([]),
    subjects: z.array(z.record(z.unknown())).default([]),
    learningNodes: z.array(z.record(z.unknown())).default([]),
    studySessions: z.array(z.record(z.unknown())).default([]),
    codingItems: z.array(z.record(z.unknown())).default([]),
    projects: z.array(z.record(z.unknown())).default([]),
    habits: z.array(z.record(z.unknown())).default([]),
    habitLogs: z.array(z.record(z.unknown())).default([]),
    goals: z.array(z.record(z.unknown())).default([]),
    journalEntries: z.array(z.record(z.unknown())).default([]),
    tasks: z.array(plannerTaskSchema).default([]),
    workDays: z.array(workDaySchema).default([]),
    workSettings: z.array(workSettingsSchema).default([]),
  }),
});

export type BackupEnvelope = z.infer<typeof backupEnvelopeSchema>;
