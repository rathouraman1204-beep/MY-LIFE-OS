import 'fake-indexeddb/auto';
import { act } from 'react';
import { createRoot } from 'react-dom/client';
import { expect, it, vi } from 'vitest';
import { createDefaultActiveTimer, createDefaultPreferences } from '@/db/database';
import { pushAndroidWidgetsAndReminders } from '@/lib/androidBridge';
import { useTimerClock } from '@/lib/useTimerClock';

const command = vi.hoisted(() => vi.fn(() => 'ok'));
vi.mock('@/lib/androidTimers', () => ({ directAndroid: true, androidCommand: command }));

it('sends only changed widget and reminder data and retries unsuccessful writes', () => {
  const params = {
    tasks: [],
    habits: [],
    transactions: [],
    budgets: [],
    prefs: createDefaultPreferences(),
    today: '2026-12-15',
    month: '2026-12',
  };
  const cache = {};
  command.mockReturnValueOnce('');
  pushAndroidWidgetsAndReminders(params, cache);
  pushAndroidWidgetsAndReminders(params, cache);
  pushAndroidWidgetsAndReminders(params, cache);
  expect(command.mock.calls.map((args: unknown[]) => args[0])).toEqual(['widgets', 'reminders', 'widgets']);
});

it('stops hidden display ticks, catches up on resume and stops at zero', async () => {
  vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', true);
  vi.useFakeTimers();
  const visibility = vi.spyOn(document, 'hidden', 'get').mockReturnValue(false);
  const timer = {
    ...createDefaultActiveTimer(),
    status: 'running' as const,
    startedAtMs: Date.now(),
    targetDurationMs: 5000,
  };
  const node = document.createElement('div');
  const root = createRoot(node);
  function Clock() {
    return <span>{useTimerClock(timer).displayMs}</span>;
  }
  try {
    await act(async () => root.render(<Clock />));
    expect(node.textContent).toBe('5000');
    await act(async () => {
      vi.advanceTimersByTime(1100);
    });
    expect(node.textContent).toBe('4000');
    visibility.mockReturnValue(true);
    document.dispatchEvent(new Event('visibilitychange'));
    await act(async () => {
      vi.advanceTimersByTime(2500);
    });
    expect(node.textContent).toBe('4000');
    visibility.mockReturnValue(false);
    await act(async () => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(node.textContent).toBe('2000');
    await act(async () => {
      vi.advanceTimersByTime(1400);
    });
    expect(node.textContent).toBe('0');
    expect(vi.getTimerCount()).toBe(0);
  } finally {
    await act(async () => root.unmount());
    visibility.mockRestore();
    vi.useRealTimers();
    vi.unstubAllGlobals();
  }
});
