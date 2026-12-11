import 'fake-indexeddb/auto';
import { afterEach, expect, it, vi } from 'vitest';
import { createDefaultActiveTimer, db } from '@/db/database';
import { useTimerStore } from '@/stores/useTimerStore';

afterEach(async () => {
  vi.restoreAllMocks();
  await db.studySessions.clear();
  useTimerStore.setState({ timer: createDefaultActiveTimer() });
});

it('logs only the planned focus interval when the timer is opened after the alert', async () => {
  const start = new Date('2026-12-11T10:00:00Z').getTime();
  vi.spyOn(Date, 'now').mockReturnValue(start + 40 * 60_000);
  useTimerStore.setState({ timer: { ...createDefaultActiveTimer(), subjectId: 'study', mode: 'pomodoro',
    status: 'running', phase: 'focus', startedAtMs: start, targetDurationMs: 25 * 60_000 } });
  const saved = await useTimerStore.getState().completeAndLogSession();
  expect(saved?.durationMinutes).toBe(25);
  expect(saved?.endedAt).toBe('2026-12-11T10:25:00.000Z');
  expect(useTimerStore.getState().timer.phase).toBe('break');
});
