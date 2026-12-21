import 'fake-indexeddb/auto';
import { afterEach, beforeEach, it, expect, vi } from 'vitest';
import { db } from '@/db/database';
import { usePhone } from '@/sync/phone';
import { useSyncStore } from '@/stores/useSyncStore';
import { cloud } from '@/sync/cloud';
import {
  activeShift,
  checkoutTime,
  confirmVisit,
  refreshAttendance,
  resetAttendance,
  useAttendance,
  workDate,
} from '@/sync/attendance';
import { combineCrossings } from '@/sync/placeHistory';

const rows: { occurred_at: string; transition: string }[] = [];
vi.mock('@/sync/cloud', () => ({ deviceId: () => 'test', registerDevice: vi.fn(), cloud: vi.fn() }));
vi.mock('@/sync/supabaseClient', () => ({
  getSupabaseClient: () => ({
    from: () => ({
      select() {
        return this;
      },
      eq() {
        return this;
      },
      order() {
        return this;
      },
      limit: async () => ({ data: rows.slice(), error: null }),
    }),
  }),
}));
const user = 'owner',
  office = 'office';
const syncNow = vi.fn(async () => {});
beforeEach(async () => {
  rows.length = 0;
  resetAttendance();
  vi.clearAllMocks();
  vi.mocked(cloud).mockImplementation(async (_path, data) => {
    const { occurredAt, transition } = data as { occurredAt: string; transition: string };
    rows.unshift({ occurred_at: occurredAt, transition });
    return { processedStatus: 'processed' };
  });
  useSyncStore.setState({ userId: user, syncNow });
  usePhone.setState({ site: { id: office, name: 'Work', latitude: 28, longitude: 77, radius_meters: 150 } });
  await refreshAttendance(user, office);
});
afterEach(() => {
  vi.restoreAllMocks();
  localStorage.clear();
});

it('opens a shift without paying a day, restores it and only syncs pay after checkout', async () => {
  const start = Date.now() - 120000;
  const arrival = { at: start, inside: true, id: 'visit' };
  await confirmVisit(user, office, arrival);
  expect(syncNow).not.toHaveBeenCalled();
  expect(await db.workDays.count()).toBe(0);
  resetAttendance();
  localStorage.clear();
  await refreshAttendance(user, office);
  expect(activeShift(useAttendance.getState())).toBe(start);
  await expect(confirmVisit(user, office, arrival)).rejects.toThrow('changed');
  await confirmVisit(user, office, { at: Date.now(), inside: false, id: 'exit' });
  expect(syncNow).toHaveBeenCalledTimes(1);
  expect(activeShift(useAttendance.getState())).toBeNull();
  expect(rows.map((e) => e.transition)).toEqual(['exit', 'enter']);
});
it('does not save expired, wrong-account or conflicting arrivals', async () => {
  const arrival = { at: Date.now(), inside: true, id: 'visit' };
  await expect(confirmVisit('other', office, arrival)).rejects.toThrow('Refresh');
  await expect(confirmVisit(user, office, { ...arrival, at: Date.now() - 16 * 60000 })).rejects.toThrow(
    'out of date',
  );
  vi.spyOn(db.workDays, 'get').mockResolvedValueOnce({ id: workDate(arrival.at) } as never);
  await expect(confirmVisit(user, office, arrival)).rejects.toThrow('already an entry');
  expect(cloud).not.toHaveBeenCalled();
});
it('closes a missed night shift on the original IST work date and rejects invalid times', async () => {
  const start = Date.parse('2026-01-01T19:00:21+05:30');
  const now = start + 30 * 3600000;
  const end = checkoutTime(start, '04:00', now);
  expect(end).toBe(start + 9 * 3600000);
  expect(checkoutTime(start, '19:00', now)).toBeNull();
  expect(checkoutTime(start, '04:00', start + 3600000)).toBeNull();
  rows.push({ occurred_at: new Date(start).toISOString(), transition: 'enter' });
  await refreshAttendance(user, office);
  await expect(confirmVisit(user, office, { at: now, inside: false, id: 'exit' })).rejects.toThrow(
    'actual checkout',
  );
  await confirmVisit(user, office, { at: end!, inside: false, id: 'corrected' });
  expect(rows[0]?.occurred_at).toBe(new Date(end!).toISOString());
});
it('keeps only changes per saved location, merging overlapping native and foreground updates', () => {
  const entry = { site: office, kind: 'work' as const, at: 1, inside: true };
  const home = { site: 'home', kind: 'home' as const, at: 2, inside: true };
  const exit = { ...entry, at: 4, inside: false };
  expect(
    combineCrossings([exit, home, entry, { ...entry, at: 3 }, { ...entry, site: 'old' }], [office, 'home']),
  ).toEqual([exit, home, entry]);
});

it('rejects a second arrival for a completed shift date even before workDays sync', async () => {
  const at = Date.now();
  rows.push(
    { occurred_at: new Date(at).toISOString(), transition: 'exit' },
    { occurred_at: new Date(at).toISOString(), transition: 'enter' },
  );
  await refreshAttendance(user, office);
  await expect(confirmVisit(user, office, { at, inside: true, id: 'again' })).rejects.toThrow(
    'already an entry',
  );
  expect(cloud).not.toHaveBeenCalled();
});
