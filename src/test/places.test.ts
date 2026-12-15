import 'fake-indexeddb/auto';
import { afterEach, it, expect, vi } from 'vitest';
import { db } from '@/db/database';
import { addDaysIso, todayIso } from '@/lib/dates';
import type { PlannerTask } from '@/types/domain';
import { inside, decideTask, watchPlace, unfinished } from '@/sync/places';

const site = { id: 'office', latitude: 28, longitude: 77, radius_meters: 150 };
const timezone = 'Asia/Kolkata';
const day = todayIso(timezone);
const task: PlannerTask = {
  id: 't',
  title: 'Revise maths',
  category: 'Study',
  date: addDaysIso(day, -1),
  status: 'todo',
  priority: 'high',
  blockType: 'study',
  recurrence: 'none',
  order: 1,
  updatedAt: '2026-02-01T10:00:00Z',
  createdAt: '2026-02-01T10:00:00Z',
};
afterEach(async () => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  await db.tasks.clear();
});
it('ignores boundary drift, poor readings and duplicate positions', () => {
  vi.useFakeTimers();
  expect(inside(site, { ...site, latitude: 28.0013, accuracy: 30 })).toBeNull();
  expect(inside(site, { ...site, accuracy: 150 })).toBeNull();
  let coords = { ...site, accuracy: 8 };
  let sample: (p: object) => void = () => {};
  const gps = {
    watchPosition: (cb: typeof sample) => {
      sample = cb;
      return 1;
    },
    clearWatch: vi.fn(),
    getCurrentPosition: (cb: typeof sample) => cb({ coords }),
  };
  vi.stubGlobal('navigator', { geolocation: gps });
  const visit = vi.fn();
  const stop = watchPlace(site, visit, vi.fn());
  sample({ coords });
  vi.advanceTimersByTime(14999);
  expect(visit).not.toHaveBeenCalled();
  vi.advanceTimersByTime(1);
  expect(visit).toHaveBeenCalledWith(true);
  sample({ coords });
  vi.advanceTimersByTime(18000);
  expect(visit).toHaveBeenCalledTimes(1);
  coords = { ...coords, latitude: 29 };
  sample({ coords });
  vi.advanceTimersByTime(59999);
  expect(visit).toHaveBeenCalledTimes(1);
  vi.advanceTimersByTime(1);
  expect(visit).toHaveBeenLastCalledWith(false);
  stop?.();
  expect(gps.clearWatch).toHaveBeenCalled();
});
it('excludes completed tasks, shifts, breaks and demo data', () => {
  expect(unfinished(task)).toBe(true);
  for (const change of [
    { status: 'done' },
    { blockType: 'work_shift' },
    { blockType: 'break' },
    { isDemo: true },
  ] as const)
    expect(unfinished({ ...task, ...change })).toBe(false);
});
it.each([
  ['now', 0, 'in_progress'],
  ['tomorrow', 1, 'todo'],
  ['done', -1, 'done'],
] as const)('updates only the selected task for %s', async (choice, offset, status) => {
  await db.tasks.put(task);
  expect(await decideTask(task, choice, timezone)).toBe(true);
  expect(await db.tasks.get(task.id)).toMatchObject({
    status,
    date: addDaysIso(day, offset),
    title: task.title,
  });
  expect(await decideTask(task, choice, timezone)).toBe(false);
});
it('keeps newer edits from another device', async () => {
  await db.tasks.put({ ...task, updatedAt: new Date().toISOString(), title: 'Already changed' });
  expect(await decideTask(task, 'tomorrow', timezone)).toBe(false);
  expect((await db.tasks.get(task.id))?.date).toBe(task.date);
});
