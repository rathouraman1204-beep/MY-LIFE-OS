import { useEffect, useReducer } from 'react';
import { computeElapsedTimerMs } from './studyMath';
import type { ActiveTimerState } from '@/types/domain';

// Only the dial and header subscribe to display ticks. Android owns background alarms.
export function useTimerClock(timer: ActiveTimerState) {
  const [, tick] = useReducer((v: number) => v + 1, 0);
  const { status, startedAtMs, pausedAccumulatedMs, mode, targetDurationMs } = timer;
  const countdown = mode === 'pomodoro' && targetDurationMs > 0;
  useEffect(() => {
    if (status !== 'running' || startedAtMs === null) return;
    let id: number | undefined;
    const schedule = () => {
      if (document.hidden) return;
      const elapsed = Math.max(0, Date.now() - startedAtMs) + pausedAccumulatedMs;
      if (countdown && elapsed >= targetDurationMs) return;
      id = window.setTimeout(() => {
        tick();
        schedule();
      }, 1000 - (elapsed % 1000));
    };
    const resume = () => {
      window.clearTimeout(id);
      if (!document.hidden) tick();
      schedule();
    };
    schedule();
    document.addEventListener('visibilitychange', resume);
    return () => {
      document.removeEventListener('visibilitychange', resume);
      window.clearTimeout(id);
    };
  }, [status, startedAtMs, pausedAccumulatedMs, countdown, targetDurationMs]);

  const elapsedMs = computeElapsedTimerMs(timer, Date.now());
  const displayMs = countdown ? Math.max(0, targetDurationMs - elapsedMs) : elapsedMs;
  // Match Android's countdown rounding, including immediately after Start.
  return { elapsedMs, displayMs: countdown ? Math.ceil(displayMs / 1000) * 1000 : displayMs };
}
