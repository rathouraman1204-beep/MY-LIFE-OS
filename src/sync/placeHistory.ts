import { create } from 'zustand';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import type { PlaceKind } from './places';

export type Crossing = { site: string; kind: PlaceKind; inside: boolean; at: number };
export const useCrossings = create<{ entries: Crossing[] }>(() => ({ entries: [] }));

// A device-only, bounded history. No GPS coordinates or task details are stored here.
export function combineCrossings(entries: Crossing[], sites: string[]) {
  const last = new Map<string, boolean>();
  return entries
    .filter(
      (e) =>
        sites.includes(e.site) &&
        typeof e.inside === 'boolean' &&
        (e.kind === 'work' || e.kind === 'home') &&
        Number.isFinite(e.at),
    )
    .sort((a, b) => a.at - b.at)
    .filter((e) => {
      if (last.get(e.site) === e.inside) return false;
      last.set(e.site, e.inside);
      return true;
    })
    .slice(-24)
    .reverse();
}

export function recordCrossing(user: string, sites: string[], entry?: Crossing) {
  const key = 'place-log:' + user;
  let history: Crossing[] = [];
  try {
    history = JSON.parse(localStorage.getItem(key) || '[]');
  } catch {
    /* reset invalid history */
  }
  if (!Array.isArray(history)) history = [];
  if (directAndroid) {
    const native = androidCommand('place_history');
    if (native) history.push(...JSON.parse(native));
  }
  if (entry) history.push(entry);
  const entries = combineCrossings(history, sites);
  localStorage.setItem(key, JSON.stringify(entries));
  useCrossings.setState({ entries });
}
