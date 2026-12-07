import type { Habit, HabitLog } from '@/types/domain';
import { addDaysIso } from './dates';

export interface HabitStats {
  currentStreak: number;
  longestStreak: number;
  weeklyCompleted: number;
  weeklyTarget: number;
  weeklyCompletionPercent: number;
  todayStatus: 'completed' | 'skipped' | 'none';
}

/**
 * Calculates sustainable habit streaks.
 * Intentional 'skipped' (rest) days preserve an active streak without artificially inflating completed counts.
 */
export function computeHabitStats(
  habit: Habit,
  logs: HabitLog[],
  todayIso: string,
): HabitStats {
  const byDate = new Map<string, 'completed' | 'skipped'>();
  for (const log of logs) {
    if (log.habitId === habit.id) {
      byDate.set(log.date, log.status);
    }
  }

  const todayStatus = byDate.get(todayIso) ?? 'none';

  // Current streak walking backward from today (or yesterday if today isn't logged yet)
  let currentStreak = 0;
  let cursor = todayStatus === 'none' ? addDaysIso(todayIso, -1) : todayIso;
  for (let i = 0; i < 365; i++) {
    const status = byDate.get(cursor);
    if (status === 'completed') {
      currentStreak++;
      cursor = addDaysIso(cursor, -1);
    } else if (status === 'skipped') {
      // Rest/skip day preserves streak continuity without adding to completed streak count
      cursor = addDaysIso(cursor, -1);
    } else {
      break;
    }
  }

  // Longest streak across all recorded dates (up to 365 days window)
  const sortedDates = Array.from(byDate.keys()).sort();
  let longestStreak = 0;
  let running = 0;
  let prevDate: string | null = null;

  for (const date of sortedDates) {
    const status = byDate.get(date);
    if (prevDate !== null && addDaysIso(prevDate, 1) !== date) {
      running = 0;
    }
    if (status === 'completed') {
      running++;
      if (running > longestStreak) longestStreak = running;
    } else if (status === 'skipped') {
      // keep running intact across rest day
    }
    prevDate = date;
  }

  // Last 7 days completion vs target
  let weeklyCompleted = 0;
  for (let i = 0; i < 7; i++) {
    const d = addDaysIso(todayIso, -i);
    if (byDate.get(d) === 'completed') {
      weeklyCompleted++;
    }
  }

  const weeklyTarget =
    habit.frequency === 'daily'
      ? 7
      : habit.frequency === 'custom_days'
        ? Math.max(1, habit.scheduledDays?.length ?? habit.targetDaysPerWeek)
        : Math.max(1, habit.targetDaysPerWeek);

  const weeklyCompletionPercent = Math.min(
    100,
    Math.round((weeklyCompleted / weeklyTarget) * 100),
  );

  return {
    currentStreak,
    longestStreak: Math.max(longestStreak, currentStreak),
    weeklyCompleted,
    weeklyTarget,
    weeklyCompletionPercent,
    todayStatus,
  };
}
