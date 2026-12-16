import 'fake-indexeddb/auto';
import { expect, it, vi } from 'vitest';
import { createDefaultActiveTimer, db } from '@/db/database';
import { useTimerStore } from '@/stores/useTimerStore';
import type { ActiveTimerState } from '@/types/domain';

const phone = vi.hoisted(() => ({ state: {} as Partial<ActiveTimerState>, next: false }));
vi.mock('@/lib/androidTimers', () => ({
  directAndroid: true,
  readPhoneTimer: () => phone.state,
  writePhoneTimer: (timer: ActiveTimerState) => {
    const { mode, phase, status, startedAtMs, pausedAccumulatedMs, targetDurationMs } = timer;
    phone.state = { mode, phase, status, startedAtMs, pausedAccumulatedMs, targetDurationMs };
  },
  androidCommand: (command: string) => {
    if (command !== 'next' || !phone.next) return '';
    phone.next = false;
    return 'yes';
  },
}));

it('seeds the widget, imports native controls and starts the next phase only once', async () => {
  const store = useTimerStore.getState();
  const start = Date.now();
  try {
    await store.hydrate();
    expect(phone.state.status).toBe('idle');
    await store.setConfig({ subjectId: 'test', notes: 'private' });
    await store.start();
    expect(phone.state).not.toHaveProperty('notes');
    phone.state = {
      ...phone.state,
      status: 'paused',
      startedAtMs: null,
      pausedAccumulatedMs: 60000,
      targetDurationMs: 1800000,
    };
    window.dispatchEvent(new Event('lifeos-android'));
    expect(useTimerStore.getState().timer).toMatchObject({
      status: 'paused',
      targetDurationMs: 1800000,
      notes: 'private',
    });
    phone.state = { ...phone.state, status: 'running', startedAtMs: start - 29 * 60000 };
    phone.next = true;
    await store.hydrate();
    await store.hydrate();
    expect(phone.state).toMatchObject({ phase: 'break', status: 'running', targetDurationMs: 300000 });
    const sessions = await db.studySessions.toArray();
    expect(sessions).toHaveLength(1);
    expect(sessions[0]?.durationMinutes).toBe(30);
  } finally {
    await db.studySessions.clear();
    await db.activeTimer.clear();
    useTimerStore.setState({ timer: createDefaultActiveTimer(), hydrated: false });
    localStorage.clear();
  }
});
