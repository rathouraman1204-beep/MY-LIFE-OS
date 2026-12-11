import { describe, expect, it } from 'vitest';
import { createDefaultPreferences } from '@/db/database';
import {
  buildAndroidWidgetSnapshot,
  buildDailyReminderPayloads,
} from '@/lib/androidBridge';
import type { Budget, Habit, PlannerTask, Transaction } from '@/types/domain';

describe('Android widget snapshot & reminder payloads', () => {
  it('builds To-Do and Quick Expense snapshots with incomplete tasks prioritized', () => {
    const prefs = createDefaultPreferences();
    const tasks: PlannerTask[] = [
      {
        id: 't1',
        title: 'Completed morning task',
        category: 'Study',
        priority: 'medium',
        status: 'done',
        date: '2026-12-11',
        startTime: '08:00',
        blockType: 'study',
        recurrence: 'none',
        order: 0,
        createdAt: '',
        updatedAt: '',
      },
      {
        id: 't2',
        title: 'Finish OS lab',
        category: 'Deep Work',
        priority: 'high',
        status: 'todo',
        date: '2026-12-11',
        startTime: '19:30',
        blockType: 'task',
        recurrence: 'none',
        order: 1,
        createdAt: '',
        updatedAt: '',
      },
    ];

    const transactions: Transaction[] = [
      {
        id: 'tx1',
        type: 'expense',
        amountMinor: 24000, // ₹240
        accountId: 'a1',
        category: 'Dining & Coffee',
        essentiality: 'discretionary',
        date: '2026-12-11',
        occurredAt: '2026-12-11T10:00:00Z',
        description: 'Coffee',
        isRecurring: false,
        recurrenceRule: 'none',
        createdAt: '',
        updatedAt: '',
      },
      {
        id: 'tx2',
        type: 'expense',
        amountMinor: 100000, // ₹1,000
        accountId: 'a1',
        category: 'Groceries',
        essentiality: 'essential',
        date: '2026-12-03',
        occurredAt: '2026-12-03T10:00:00Z',
        description: 'Groceries',
        isRecurring: false,
        recurrenceRule: 'none',
        createdAt: '',
        updatedAt: '',
      },
    ];

    const budgets: Budget[] = [
      {
        id: 'b1',
        month: '2026-12',
        category: '__TOTAL__',
        limitMinor: 500000, // ₹5,000
        createdAt: '',
        updatedAt: '',
      },
    ];

    const snapshot = buildAndroidWidgetSnapshot({
      tasks,
      transactions,
      budgets,
      prefs,
      today: '2026-12-11',
      month: '2026-12',
    });

    expect(snapshot.todayExpenseText).toContain('240');
    expect(snapshot.monthExpenseText).toContain('1,240');
    expect(snapshot.budgetRemainingText).toContain('3,760');
    expect(snapshot.recentExpenseText).toContain('Coffee');
    expect(snapshot.todos).toHaveLength(2);
    // Incomplete task must come before done task on home-screen widget
    expect(snapshot.todos[0]?.id).toBe('t2');
    expect(snapshot.todos[1]?.done).toBe(true);
  });

  it('schedules only future today reminders for unfinished tasks and active habits', () => {
    const tasks: PlannerTask[] = [
      {
        id: 't-future',
        title: 'Evening study',
        category: 'Study',
        priority: 'high',
        status: 'todo',
        date: '2026-12-11',
        startTime: '20:30',
        blockType: 'study',
        recurrence: 'none',
        order: 0,
        createdAt: '',
        updatedAt: '',
      },
      {
        id: 't-past',
        title: 'Morning done',
        category: 'Study',
        priority: 'low',
        status: 'done',
        date: '2026-12-11',
        startTime: '08:00',
        blockType: 'study',
        recurrence: 'none',
        order: 1,
        createdAt: '',
        updatedAt: '',
      },
    ];

    const habits: Habit[] = [
      {
        id: 'h1',
        name: 'Journal Review',
        category: 'Mindfulness',
        frequency: 'daily',
        targetDaysPerWeek: 7,
        reminderTime: '21:15',
        archived: false,
        createdAt: '',
        updatedAt: '',
      },
    ];

    const noonMs = new Date(2026, 11, 11, 12, 0, 0, 0).getTime();
    const reminders = buildDailyReminderPayloads({
      tasks,
      habits,
      today: '2026-12-11',
      nowMs: noonMs,
    });

    expect(reminders).toHaveLength(2);
    expect(reminders[0]?.id).toBe('task-t-future');
    expect(reminders[0]?.route).toBe('/planning/daily');
    expect(reminders[1]?.id).toBe('habit-h1');
    expect(reminders[1]?.route).toBe('/growth/habits');
  });
});
