import { describe, expect, it } from 'vitest';
import { todaySchedule } from '@/features/dashboard/todaySchedule';
import type { PlannerTask } from '@/types/domain';

const today = '2026-12-14';
const task: PlannerTask = {
  id: 'task', title: 'Study', date: today, category: 'Study', priority: 'medium', status: 'todo',
  blockType: 'study', recurrence: 'none', order: 0, createdAt: today, updatedAt: today,
};
const shift: PlannerTask = {
  ...task, id: 'shift', title: 'Night shift', date: '2026-12-13', blockType: 'work_shift',
  startTime: '22:00', endTime: '06:00',
};

describe('Today schedule', () => {
  it('keeps the overnight shift visible until the end minute', () => {
    const tasks = [task, shift];
    expect(todaySchedule(tasks, today, '05:59')).toEqual({ task: shift, shift, inProgress: true });
    expect(todaySchedule(tasks, today, '06:00')).toEqual({ task, shift: undefined, inProgress: false });
  });

  it('orders by time and supports a start time without an end time', () => {
    const later = { ...task, startTime: '15:00', endTime: '16:00' };
    const earlier = { ...task, startTime: '14:00' };
    const tasks = [task, later, earlier];
    expect(todaySchedule(tasks, today, '13:00').task).toBe(earlier);
    expect(todaySchedule(tasks, today, '14:01').task).toBe(later);
    expect(todaySchedule(tasks, today, '16:01').task).toBe(task);
  });

  it('ignores completed tasks, expired shifts and future days', () => {
    expect(todaySchedule([shift, { ...task, status: 'done' }, { ...task, date: '2026-12-15' }],
      today, '08:00').task).toBeUndefined();
  });
});
