import { useEffect, useState } from 'react';
import { BriefcaseBusiness, House, MapPin } from 'lucide-react';
import { Button } from '@/components/ui';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { removeSite, saveSite, usePhone } from '@/sync/phone';
import type { PlaceKind } from '@/sync/places';

export function PlaceSettings() {
  const { site, home, locationMessage } = usePhone();
  const [busy, setBusy] = useState<PlaceKind | null>(null);
  const [error, setError] = useState('');
  const [background, setBackground] = useState(false);
  useEffect(() => {
    if (!directAndroid) return;
    const refresh = () => setBackground(androidCommand('places_status') === 'on');
    refresh();
    window.addEventListener('lifeos-android', refresh);
    return () => window.removeEventListener('lifeos-android', refresh);
  }, [site, home]);
  async function toggle(kind: PlaceKind, remove: boolean) {
    setError('');
    setBusy(kind);
    try {
      if (remove) await removeSite(kind);
      else {
        if (!navigator.geolocation) throw Error('Location is unavailable in this browser.');
        const coords = await new Promise<GeolocationCoordinates>((resolve, reject) =>
          navigator.geolocation.getCurrentPosition(
            (p) => resolve(p.coords),
            () => reject(Error('Allow precise location, then try again.')),
            { enableHighAccuracy: true, timeout: 20000, maximumAge: 0 },
          ),
        );
        await saveSite(coords, kind);
      }
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not update this place.');
    } finally {
      setBusy(null);
    }
  }
  return (
    <details className="device-section">
      <summary>
        <MapPin size={17} />
        Work &amp; home alerts
      </summary>
      <p>Save each place while you’re there. Life OS checks a 150 m radius and asks before making changes.</p>
      {(['work', 'home'] as const).map((kind) => {
        const isWork = kind === 'work';
        const place = isWork ? site : home;
        const Icon = isWork ? BriefcaseBusiness : House;
        return (
          <section key={kind} className="my-3 rounded-2xl border border-[var(--border-subtle)] p-4">
            <div className="flex items-center gap-2 text-sm font-semibold">
              <Icon size={17} className="text-[var(--accent)]" />
              {isWork ? 'Work' : 'Home'}
              {place && <span className="ml-auto text-xs text-[var(--text-secondary)]">Saved</span>}
            </div>
            <p className="my-2 text-sm">
              {isWork
                ? 'Confirm check-in and checkout. Your work location is saved to your private account.'
                : 'Review yesterday’s unfinished tasks. Home stays on this device.'}
            </p>
            <div className="flex flex-wrap items-center gap-4">
              <Button
                size="sm"
                disabled={!!busy}
                variant={place ? 'secondary' : 'primary'}
                onClick={() => void toggle(kind, !!place)}
              >
                {busy === kind
                  ? 'Updating…'
                  : place
                    ? isWork
                      ? 'Stop work alerts'
                      : 'Forget home'
                    : isWork
                      ? 'Save current location as work'
                      : 'Save current location as home'}
              </Button>
              {site && isWork && (
                <a
                  target="_blank"
                  rel="noreferrer"
                  className="text-xs"
                  href={
                    'https://www.google.com/maps/search/?api=1&query=' + site.latitude + ',' + site.longitude
                  }
                >
                  View in Maps ↗
                </a>
              )}
            </div>
          </section>
        );
      })}
      {directAndroid && (home || site) && (
        <Button
          size="sm"
          variant="secondary"
          onClick={() => {
            const state = androidCommand('places_toggle', background ? 'off' : 'on');
            setBackground(state === 'on');
            setError(
              state === 'unavailable'
                ? 'Background location is unavailable on this device.'
                : state === 'permission'
                  ? 'Allow precise location, notifications and “Allow all the time” in Android, then enable again.'
                  : '',
            );
          }}
        >
          {background ? 'Stop background alerts' : 'Enable background alerts'}
        </Button>
      )}
      <p>
        {background
          ? 'Android watches saved places in the background.'
          : 'Keep Life OS visible to detect arrivals and departures.'}
      </p>
      {(error || locationMessage) && <p role="status">{error || locationMessage}</p>}
    </details>
  );
}
