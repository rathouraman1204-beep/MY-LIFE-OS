import { db } from '@/db/database';
import { addDaysIso, todayIso } from '@/lib/dates';
import type { PlannerTask } from '@/types/domain';

export type Place = { id: string; latitude: number; longitude: number; radius_meters: number };
export type PlaceKind = 'work' | 'home';
export type Choice = 'now' | 'tomorrow' | 'done';
type Position = Pick<GeolocationCoordinates, 'latitude' | 'longitude' | 'accuracy'>;

export function homeKey(owner: string) {
  return 'life-home:' + owner;
}
export function readHome(owner: string): Place | null {
  try {
    const value = JSON.parse(localStorage.getItem(homeKey(owner)) || 'null');
    return value?.id &&
      Number.isFinite(value.latitude) &&
      Number.isFinite(value.longitude) &&
      value.radius_meters === 150
      ? value
      : null;
  } catch {
    return null;
  }
}

export function distance(
  a: Pick<Position, 'latitude' | 'longitude'>,
  b: Pick<Position, 'latitude' | 'longitude'>,
) {
  const rad = Math.PI / 180;
  const h =
    Math.sin(((b.latitude - a.latitude) * rad) / 2) ** 2 +
    Math.cos(a.latitude * rad) *
      Math.cos(b.latitude * rad) *
      Math.sin(((b.longitude - a.longitude) * rad) / 2) ** 2;
  return 12742000 * Math.asin(Math.min(1, Math.sqrt(h)));
}

// Ignore readings whose accuracy circle overlaps the edge of the place.
export function inside(site: Place, coords: Position): boolean | null {
  const meters = distance(site, coords);
  if (
    !Number.isFinite(meters + coords.accuracy) ||
    coords.accuracy > 100 ||
    Math.abs(meters - site.radius_meters) <= coords.accuracy
  )
    return null;
  return meters < site.radius_meters;
}

export function unfinished(task: PlannerTask) {
  return (
    !task.isDemo && task.status !== 'done' && task.blockType !== 'work_shift' && task.blockType !== 'break'
  );
}

export async function decideTask(task: PlannerTask, choice: Choice, timezone: string) {
  const today = todayIso(timezone);
  return db.transaction('rw', db.tasks, async () => {
    const current = await db.tasks.get(task.id);
    if (
      !current ||
      !unfinished(current) ||
      current.date !== addDaysIso(today, -1) ||
      current.updatedAt !== task.updatedAt
    )
      return false;
    const updatedAt = new Date().toISOString();
    if (choice === 'done') {
      await db.tasks.update(task.id, { status: 'done', updatedAt });
    } else {
      await db.tasks.update(task.id, {
        date: choice === 'now' ? today : addDaysIso(today, 1),
        status: choice === 'now' ? 'in_progress' : 'todo',
        updatedAt,
      });
    }
    return true;
  });
}

// Require two reliable readings. A tab resuming after sleep starts a fresh check.
export function watchPlace(site: Place, visit: (inside: boolean) => void, report: (message: string) => void) {
  const gps = navigator.geolocation;
  if (!gps) {
    report('Location is unavailable on this device.');
    return;
  }
  let watch: number | undefined;
  let timer: number | undefined;
  let retry: number | undefined;
  let target: boolean | null = null;
  let stable: boolean | null = null;
  let generation = 0;
  let active = true;
  function clear() {
    generation++;
    clearTimeout(timer);
    target = null;
  }
  function fail(error?: GeolocationPositionError) {
    if (!active || document.hidden) return;
    clear();
    clearTimeout(retry);
    if (error?.code !== 1) retry = window.setTimeout(restart, 30_000);
    report(
      error?.code === 1
        ? 'Allow precise location in Android or browser settings.'
        : 'Waiting for a GPS fix. Life OS will retry automatically.',
    );
  }
  function watchError(error: GeolocationPositionError) {
    // A provider handoff can interrupt a watch momentarily. Keep the scheduled
    // verification, which still requires a second accurate, matching fix.
    if (error.code === 2 && target !== null) return;
    fail(error);
  }
  function sample({ coords }: GeolocationPosition) {
    if (!active || document.hidden) return;
    clearTimeout(retry);
    const next = inside(site, coords);
    if (next === null) {
      clear();
      report('Waiting for a more accurate location.');
      return;
    }
    if (next === target) return;
    clear();
    if (next === stable) {
      report('');
      return;
    }
    target = next;
    const version = generation;
    timer = window.setTimeout(
      () => {
        gps.getCurrentPosition(
          ({ coords }) => {
            if (!active || document.hidden || version !== generation) return;
            clear();
            if (inside(site, coords) !== next) {
              retry = window.setTimeout(restart, 15_000);
              return;
            }
            stable = next;
            report('');
            visit(next);
          },
          (error) => {
            if (version === generation) fail(error);
          },
          { enableHighAccuracy: true, maximumAge: 5000, timeout: 15000 },
        );
      },
      next ? 15000 : 60000,
    );
  }
  function restart() {
    clearTimeout(retry);
    clear();
    if (watch !== undefined) gps.clearWatch(watch);
    watch = undefined;
    stable = null;
    if (active && !document.hidden)
      watch = gps.watchPosition(sample, watchError, {
        enableHighAccuracy: true,
        maximumAge: 5000,
        timeout: 90000,
      });
  }
  window.addEventListener('lifeos-check-places', restart);
  document.addEventListener('visibilitychange', restart);
  restart();
  return () => {
    active = false;
    window.removeEventListener('lifeos-check-places', restart);
    document.removeEventListener('visibilitychange', restart);
    restart();
  };
}
