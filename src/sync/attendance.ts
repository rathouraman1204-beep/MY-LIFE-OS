import { create } from 'zustand';
import { db } from '@/db/database';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { formatDateInTz } from '@/lib/dates';
import { useSyncStore } from '@/stores/useSyncStore';
import { cloud, deviceId } from './cloud';
import { usePhone } from './phone';
import { getSupabaseClient } from './supabaseClient';

export type ShiftEvent = { at: number; inside: boolean };
export type Visit = ShiftEvent & { id: string };
export const validFor = 15 * 60000;
// The attendance function groups shifts by their arrival date in India.
export const workZone = 'Asia/Kolkata';
export const workDate = (at: number) => formatDateInTz(new Date(at), workZone);
export const stamp = (at: number) =>
  new Date(at).toLocaleString('en-IN', {
    timeZone: workZone,
    day: 'numeric',
    month: 'short',
    hour: 'numeric',
    minute: '2-digit',
  });
export function checkoutTime(start: number, time: string, now: number) {
  if (!/^([01]\d|2[0-3]):[0-5]\d$/.test(time)) return null;
  let end = Date.parse(workDate(start) + 'T' + time + ':00+05:30');
  if (end < Math.floor(start / 60000) * 60000) end += 86400000;
  // Preserve seconds for the server's one-minute lower bound.
  end += start % 60000;
  return end <= now && end - start >= 60000 && end - start <= 1439 * 60000 ? end : null;
}

export function durationLabel(delta: number) {
  const minutes = Math.max(0, Math.floor(delta / 60000));
  return Math.floor(minutes / 60) + 'h ' + String(minutes % 60).padStart(2, '0') + 'm';
}

type State = {
  siteId: string;
  events: ShiftEvent[];
  ready: boolean;
  saving: boolean;
  problem: string;
};
const empty: State = { siteId: '', events: [], ready: false, saving: false, problem: '' };
export const useAttendance = create<State>(() => empty);
export const activeShift = (s: State) => (s.events[0]?.inside ? s.events[0].at : null);
// The server stores one paid entry per arrival date, including for night shifts.
export function completedDate(events: ShiftEvent[]) {
  const [exit, arrival] = events;
  return exit && !exit.inside && arrival?.inside ? workDate(arrival.at) : '';
}
let revision = 0;
function current(user: string, site: string) {
  return useSyncStore.getState().userId === user && usePhone.getState().site?.id === site;
}
function cache(user: string, site: string) {
  return 'attendance:' + user + ':' + site;
}
function update(user: string, siteId: string, events: ShiftEvent[]) {
  if (!current(user, siteId)) return;
  const direction = events[0]?.inside ? 'inside' : 'outside';
  localStorage.setItem(cache(user, siteId), JSON.stringify(events));
  localStorage.setItem('life-workplace-v2' + siteId, direction);
  useAttendance.setState({ siteId, events, ready: true, problem: '' });
  if (directAndroid)
    androidCommand(
      'place_work_state',
      JSON.stringify({ working: direction === 'inside', completed: completedDate(events) }),
    );
}

export function resetAttendance() {
  revision++;
  useAttendance.setState(empty);
}

export async function refreshAttendance(user: string, siteId: string) {
  if (!current(user, siteId) || useAttendance.getState().saving) return;
  const version = ++revision;
  if (useAttendance.getState().siteId !== siteId) {
    let events: ShiftEvent[] = [];
    try {
      const saved = JSON.parse(localStorage.getItem(cache(user, siteId)) || '[]');
      if (Array.isArray(saved))
        events = saved.filter((e) => Number.isFinite(e?.at) && typeof e.inside === 'boolean');
    } catch {
      /* Rebuild from the account. */
    }
    useAttendance.setState({ ...empty, siteId, events });
  }
  try {
    const client = getSupabaseClient();
    if (!client) throw Error();
    const { data, error } = await client
      .from('geofence_events')
      .select('occurred_at,transition')
      .eq('user_id', user)
      .eq('workplace_id', siteId)
      .eq('processed_status', 'processed')
      .order('occurred_at', { ascending: false })
      .limit(12);
    if (error || !data) throw Error();
    if (version !== revision || !current(user, siteId)) return;
    const events = data.map((row) => ({
      at: Date.parse(row.occurred_at),
      inside: row.transition !== 'exit',
    }));
    if (events.some((e) => !Number.isFinite(e.at))) throw Error();
    update(user, siteId, events);
  } catch {
    if (version === revision && current(user, siteId))
      useAttendance.setState({ problem: 'Could not refresh attendance. Reconnect and try again.' });
  }
}

// Both notification actions and the Work screen use the same server event.
// An arrival never creates a workDays row or contributes to estimated pay.
export async function confirmVisit(user: string, siteId: string, item: Visit) {
  const state = useAttendance.getState();
  if (!current(user, siteId) || state.siteId !== siteId || state.saving || !state.ready)
    throw Error('Refresh attendance before recording this shift.');
  const start = activeShift(state);
  if (item.inside === (start !== null)) throw Error('Attendance changed. Check the latest shift.');
  if (!Number.isFinite(item.at) || item.at > Date.now() || (item.inside && Date.now() - item.at > validFor))
    throw Error('This check is out of date. Check your location again.');
  if (start !== null && (item.at - start < 60000 || item.at - start > 1439 * 60000))
    throw Error('Choose the actual checkout time in Work. A shift must be 1 minute to 23h 59m.');
  const day = workDate(start ?? item.at);
  ++revision;
  useAttendance.setState({ saving: true });
  try {
    if (completedDate(state.events) === day || (await db.workDays.get(day)))
      throw Error('There is already an entry for this date. Review it in Work.');
    if (!current(user, siteId)) throw Error('The workplace changed.');
    const response = await cloud<{ processedStatus: string; bannerMessage?: string }>(
      '/work/geofence/events',
      {
        workplaceId: siteId,
        transition: item.inside ? 'enter' : 'exit',
        deviceId: deviceId(),
        occurredAt: new Date(item.at).toISOString(),
        idempotencyKey: item.id,
      },
    ).catch(() => {
      throw Error('Could not confirm attendance. Reconnect and retry or refresh Work.');
    });
    if (!current(user, siteId)) throw Error('The workplace changed.');
    if (response.processedStatus === 'processed') {
      update(user, siteId, [{ at: item.at, inside: item.inside }, ...state.events].slice(0, 12));
    } else if (response.processedStatus !== 'deduplicated')
      throw Error('Check the saved workplace in Settings.');
    if (!item.inside)
      void useSyncStore
        .getState()
        .syncNow()
        .catch(() => undefined);
    return (
      response.bannerMessage ||
      (response.processedStatus === 'deduplicated'
        ? 'Attendance already recorded'
        : item.inside
          ? 'Checked in'
          : 'Checked out')
    );
  } finally {
    if (current(user, siteId)) {
      useAttendance.setState({ saving: false });
      void refreshAttendance(user, siteId);
    }
  }
}
