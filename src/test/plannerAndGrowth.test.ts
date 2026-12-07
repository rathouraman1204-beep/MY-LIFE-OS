import 'fake-indexeddb/auto';
import { describe, expect, it } from 'vitest';
import { exportFullBackup, restoreFullBackup, validateBackupJson, wipeAllData } from '@/db/backup';
import { db, ensureInitializedDb } from '@/db/database';
import { buildTransactionsFromCsvRows, parseTransactionsCsv } from '@/lib/csv';
import { detectScheduleConflicts, resolveBlockInterval } from '@/lib/dates';
import { computeHabitStats } from '@/lib/habitMath';
import { generateInsights } from '@/lib/insights';
import { computeElapsedTimerMs, formatTimerClock } from '@/lib/studyMath';
import type { ActiveTimerState, Habit, HabitLog } from '@/types/domain';

describe('Overnight planner & conflict detection', () => {
  it('resolves overnight shifts crossing midnight and catches next-morning overlaps', () => {
    const nightShift = resolveBlockInterval({
      id: 'shift',
      date: '2026-12-07',
      startTime: '22:30',
      endTime: '06:00',
      crossesMidnight: true,
    });
    expect(nightShift?.crossesMidnight).toBe(true);
    expect((nightShift!.end - nightShift!.start)).toBe(450); // 7.5 hours = 450 mins

    const conflicts = detectScheduleConflicts([
      {
        id: 'shift',
        date: '2026-12-07',
        startTime: '22:30',
        endTime: '06:00',
        crossesMidnight: true,
      },
      {
        id: 'morning-run',
        date: '2026-12-08',
        startTime: '05:30',
        endTime: '06:30',
      },
      {
        id: 'safe-block',
        date: '2026-12-08',
        startTime: '08:00',
        endTime: '09:00',
      },
    ]);

    expect(conflicts).toEqual([['shift', 'morning-run']]);
  });
});

describe('Study timer timestamp persistence', () => {
  it('computes elapsed time accurately using timestamps across reloads', () => {
    const timer: ActiveTimerState = {
      id: 'active',
      status: 'running',
      mode: 'stopwatch',
      phase: 'focus',
      startedAtMs: 1_000_000,
      pausedAccumulatedMs: 120_000, // 2 mins before pause/resume
      targetDurationMs: 0,
      focusMinutes: 25,
      breakMinutes: 5,
      subjectId: 'sub-1',
      topicId: null,
      notes: '',
    };

    const elapsed = computeElapsedTimerMs(timer, 1_180_000); // +3 mins
    expect(elapsed).toBe(300_000); // 5 mins total
    expect(formatTimerClock(elapsed)).toBe('05:00');
  });
});

describe('Habit streaks with rest-day forgiveness', () => {
  const habit: Habit = {
    id: 'h1',
    name: 'Math Practice',
    category: 'Learning',
    frequency: 'daily',
    targetDaysPerWeek: 7,
    archived: false,
    createdAt: '2026-12-01T00:00:00Z',
    updatedAt: '2026-12-01T00:00:00Z',
  };

  it('preserves streak across rest/skip days without inflating completed count', () => {
    const logs: HabitLog[] = [
      { id: '1', habitId: 'h1', date: '2026-12-07', status: 'completed', createdAt: '' },
      { id: '2', habitId: 'h1', date: '2026-12-06', status: 'skipped', createdAt: '' },
      { id: '3', habitId: 'h1', date: '2026-12-05', status: 'completed', createdAt: '' },
      { id: '4', habitId: 'h1', date: '2026-12-04', status: 'completed', createdAt: '' },
    ];
    const stats = computeHabitStats(habit, logs, '2026-12-07');
    expect(stats.currentStreak).toBe(3); // Dec 7, Dec 5, Dec 4 (Dec 6 rest preserved continuity)
    expect(stats.weeklyCompleted).toBe(3);
  });
});

describe('CSV import validation & duplicate protection', () => {
  it('validates rows and prevents duplicate import hashes', () => {
    const csv = [
      'Date,Type,Description,Category,Amount,Essentiality',
      '2026-12-01,expense,Coffee,Dining,150,discretionary',
      'bad-date,expense,Broken,General,100,essential',
    ].join('\n');

    const parsed = parseTransactionsCsv(csv);
    expect(parsed.validRows).toHaveLength(1);
    expect(parsed.errors).toHaveLength(1);

    const existing = new Set<string>();
    const first = buildTransactionsFromCsvRows(parsed.validRows, 'acc-1', existing);
    expect(first.transactions).toHaveLength(1);
    const second = buildTransactionsFromCsvRows(parsed.validRows, 'acc-1', existing);
    expect(second.transactions).toHaveLength(0);
    expect(second.skippedDuplicates).toBe(1);
  });
});

describe('Backup export, Zod validation, and IndexedDB restore', () => {
  it('round-trips data cleanly through IndexedDB and Zod backup validation', async () => {
    await ensureInitializedDb();
    await wipeAllData();
    await db.accounts.put({
      id: 'acc-test',
      name: 'Test Checking',
      type: 'bank',
      openingBalanceMinor: 500000,
      color: '#6366F1',
      isArchived: false,
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-01T00:00:00Z',
    });

    const exported = await exportFullBackup();
    const raw = JSON.stringify(exported);
    const check = validateBackupJson(raw);
    expect(check.valid).toBe(true);

    await wipeAllData();
    expect(await db.accounts.count()).toBe(0);

    await restoreFullBackup(check.envelope!);
    expect(await db.accounts.count()).toBe(1);
    const acc = await db.accounts.get('acc-test');
    expect(acc?.openingBalanceMinor).toBe(500000);
  });
});

describe('Deterministic insights engine traceability', () => {
  it('generates traceable insights strictly from real data', () => {
    const insights = generateInsights({
      today: '2026-12-07',
      currentMonth: '2026-12',
      currency: 'INR',
      timeZone: 'Asia/Kolkata',
      dailyStudyTargetMinutes: 120,
      transactions: [
        {
          id: 't1',
          type: 'income',
          amountMinor: 1000000,
          accountId: 'a1',
          category: 'Salary',
          incomeStatus: 'received',
          date: '2026-12-01',
          occurredAt: '2026-12-01T10:00:00Z',
          description: 'Salary',
          isRecurring: true,
          recurrenceRule: 'monthly',
          createdAt: '',
          updatedAt: '',
        },
        {
          id: 't2',
          type: 'expense',
          amountMinor: 400000,
          accountId: 'a1',
          category: 'Rent',
          essentiality: 'essential',
          date: '2026-12-02',
          occurredAt: '2026-12-02T10:00:00Z',
          description: 'Rent',
          isRecurring: true,
          recurrenceRule: 'monthly',
          createdAt: '',
          updatedAt: '',
        },
      ],
      budgets: [],
      loans: [],
      savingsGoals: [],
      studySessions: [],
      subjects: [],
      habits: [],
      habitLogs: [],
      goals: [],
      tasks: [],
    });

    expect(insights.length).toBeGreaterThan(0);
    expect(insights[0]?.title).toContain('60%');
    expect(insights[0]?.basis.length).toBeGreaterThan(0);
  });
});
