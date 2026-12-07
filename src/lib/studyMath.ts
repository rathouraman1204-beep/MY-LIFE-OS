import type { ActiveTimerState, StudySession } from '@/types/domain';
import { addDaysIso, formatDateInTz } from './dates';

/**
 * Computes accurate elapsed milliseconds for the active study timer using timestamps,
 * immune to browser tab throttling, sleep, or page reloads.
 */
export function computeElapsedTimerMs(timer: ActiveTimerState, nowMs = Date.now()): number {
  if (timer.status === 'idle') return 0;
  if (timer.status === 'paused' || timer.startedAtMs === null) {
    return Math.max(0, timer.pausedAccumulatedMs);
  }
  return Math.max(0, timer.pausedAccumulatedMs + Math.max(0, nowMs - timer.startedAtMs));
}

export function formatTimerClock(ms: number): string {
  const totalSeconds = Math.max(0, Math.floor(ms / 1000));
  const hours = Math.floor(totalSeconds / 3600);
  const minutes = Math.floor((totalSeconds % 3600) / 60);
  const seconds = totalSeconds % 60;
  const pad = (n: number) => String(n).padStart(2, '0');
  if (hours > 0) {
    return `${pad(hours)}:${pad(minutes)}:${pad(seconds)}`;
  }
  return `${pad(minutes)}:${pad(seconds)}`;
}

export function getStudyMinutesForRange(
  sessions: StudySession[],
  startIso: string,
  endIso: string,
  timeZone = 'Asia/Kolkata',
): number {
  let total = 0;
  for (const session of sessions) {
    const day = formatDateInTz(new Date(session.startedAt), timeZone);
    if (day >= startIso && day <= endIso) {
      total += session.durationMinutes;
    }
  }
  return total;
}

export interface DailyStudyPoint {
  date: string;
  minutes: number;
  hours: number;
}

export function buildDailyStudySeries(
  sessions: StudySession[],
  endIso: string,
  days: number,
  timeZone = 'Asia/Kolkata',
): DailyStudyPoint[] {
  const byDay = new Map<string, number>();
  for (const s of sessions) {
    const day = formatDateInTz(new Date(s.startedAt), timeZone);
    byDay.set(day, (byDay.get(day) ?? 0) + s.durationMinutes);
  }

  const points: DailyStudyPoint[] = [];
  for (let i = days - 1; i >= 0; i--) {
    const date = addDaysIso(endIso, -i);
    const minutes = byDay.get(date) ?? 0;
    points.push({
      date,
      minutes,
      hours: Math.round((minutes / 60) * 10) / 10,
    });
  }
  return points;
}
