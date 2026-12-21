import { useEffect, useState } from 'react';
import { activeShift, useAttendance } from '@/sync/attendance';
import { BriefcaseBusiness, House, LocateFixed, MapPin } from 'lucide-react';
import { Button } from '@/components/ui';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { removeSite, saveSite, usePhone, waitingForWorkplace } from '@/sync/phone';
import { distance, inside, type PlaceKind } from '@/sync/places';

type Health = Record<
  'requested' | 'gps' | 'precise' | 'background' | 'alerts' | 'work' | 'home' | 'passive' | 'registered',
  boolean
>;
function readHealth(): Health | null {
  const raw = androidCommand('places_health');
  return raw ? JSON.parse(raw) : null;
}
export function locate() {
  return new Promise<GeolocationCoordinates>((resolve, reject) => {
    if (!navigator.geolocation) return reject(Error('Location is unavailable on this device.'));
    navigator.geolocation.getCurrentPosition(
      (p) => resolve(p.coords),
      (e) =>
        reject(
          Error(
            e.code === 1
              ? 'Allow precise location in Settings, then try again.'
              : 'No GPS fix yet. Turn on Location and try near a window or outside.',
          ),
        ),
      { enableHighAccuracy: true, timeout: 20000, maximumAge: 5000 },
    );
  });
}

export function PlaceSettings() {
  const { site, home, locationMessage } = usePhone();
  const [busy, setBusy] = useState<PlaceKind | 'check' | null>(null);
  const [error, setError] = useState('');
  const [health, setHealth] = useState<Health | null>(null);
  const [fix, setFix] = useState<{ coords: GeolocationCoordinates; at: string } | null>(null);
  const active = useAttendance(activeShift);
  const checking = useAttendance((s) => !s.ready || s.siteId !== site?.id || s.saving);
  const pending = waitingForWorkplace();
  useEffect(() => {
    if (window.location.hash === '#places') {
      const id = requestAnimationFrame(() =>
        document.getElementById('places')?.scrollIntoView({ block: 'start' }),
      );
      return () => cancelAnimationFrame(id);
    }
  }, []);
  const saved = !!(home || site);
  useEffect(() => {
    if (!directAndroid) return;
    const refresh = () => setHealth(readHealth());
    // Read after the saved places have been handed to Android.
    const timer = window.setTimeout(refresh, 0);
    window.addEventListener('lifeos-android', refresh);
    return () => {
      clearTimeout(timer);
      window.removeEventListener('lifeos-android', refresh);
    };
  }, [site, home]);

  async function update(kind: PlaceKind | 'check', remove = false) {
    setError('');
    setFix(null);
    setBusy(kind);
    try {
      if (kind === 'check') {
        // Retry the cloud lookup even if this device cannot obtain a GPS fix.
        if (waitingForWorkplace()) window.dispatchEvent(new Event('lifeos-check-places'));
        const coords = await locate();
        setFix({ coords, at: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) });
        window.dispatchEvent(new Event('lifeos-check-places'));
        setHealth(readHealth());
      } else if (remove) await removeSite(kind);
      else await saveSite(await locate(), kind);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not update this place.');
    } finally {
      setBusy(null);
    }
  }

  const enabled = health?.requested;
  const blocked = health && ((site && !health.work) || (home && !health.home) || !health.alerts);
  const problem = !health
    ? ''
    : !health.gps
      ? 'Turn on Location on your phone.'
      : !health.precise
        ? 'Allow precise location for Life OS.'
        : blocked
          ? 'Enable notifications and the Work attendance and Home tasks channels.'
          : !health.background
            ? 'For background alerts, set Location to “Allow all the time”.'
            : enabled && !health.registered
              ? health.passive
                ? 'Only passive checks are active. Restart alerts to retry.'
                : 'Android did not register your places. Restart alerts to retry.'
              : '';
  function toggle(on: boolean) {
    const result = androidCommand('places_toggle', on ? 'on' : 'off');
    setHealth(readHealth());
    setError(
      result === 'permission'
        ? 'After granting permission, tap Enable again.'
        : result === 'unavailable'
          ? 'Could not start background alerts. Check Android settings.'
          : '',
    );
  }

  return (
    <details className="device-section" open={window.location.hash === '#places'} id="places">
      <summary>
        <MapPin size={17} />
        Work &amp; home alerts
      </summary>
      <p>Save each place while you’re there. Life OS checks a 150 m radius and asks before making changes.</p>
      {(['work', 'home'] as const).map((kind) => {
        const isWork = kind === 'work';
        const place = isWork ? site : home;
        const Icon = isWork ? BriefcaseBusiness : House;
        const match = place && fix ? inside(place, fix.coords) : null;
        const meters = place && fix ? distance(place, fix.coords) : 0;
        const range = meters >= 1000 ? (meters / 1000).toFixed(1) + ' km' : Math.round(meters) + ' m';
        return (
          <section key={kind} className="my-3 rounded-2xl border border-[var(--border-subtle)] p-4">
            <div className="flex items-center gap-2 text-sm font-semibold">
              <Icon size={17} className="text-[var(--accent)]" />
              {isWork ? 'Work' : 'Home'}
              <span className="ml-auto text-xs text-[var(--text-secondary)]">
                {place
                  ? fix
                    ? match === null
                      ? 'Uncertain'
                      : match
                        ? 'Inside'
                        : 'Outside'
                    : 'Saved'
                  : isWork && pending
                    ? 'Waiting for cloud'
                    : ''}
              </span>
            </div>
            <p className="my-2 text-sm">
              {isWork
                ? 'Confirm arrival and departure. Work is saved to your private account.'
                : 'Review yesterday’s unfinished tasks once a day. Home stays on this phone.'}
            </p>
            {fix && place && (
              <p className="mb-2 text-sm font-semibold">
                {range} from {kind} · ±{Math.round(fix.coords.accuracy)} m
              </p>
            )}
            <div className="flex flex-wrap items-center gap-4">
              <Button
                size="sm"
                disabled={!!busy || (!place && pending) || (isWork && !!place && (!!active || checking))}
                variant={place ? 'secondary' : 'primary'}
                onClick={() => void update(kind, !!place)}
              >
                {busy === kind
                  ? 'Updating…'
                  : place
                    ? isWork
                      ? active
                        ? 'Check out before removing work'
                        : 'Stop work alerts'
                      : 'Forget home'
                    : 'Save current location as ' + kind}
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
      {(saved || pending) && (
        <div className="my-3 flex flex-wrap gap-2">
          <Button size="sm" disabled={!!busy} onClick={() => void update('check')}>
            <LocateFixed size={16} />
            {busy === 'check' ? 'Locating…' : 'Check now'}
          </Button>
          {directAndroid && saved && (
            <>
              <Button size="sm" variant="secondary" disabled={!!busy} onClick={() => toggle(!enabled)}>
                {enabled ? 'Stop background alerts' : 'Enable background alerts'}
              </Button>
              {enabled && (
                <Button size="sm" variant="secondary" disabled={!!busy} onClick={() => toggle(true)}>
                  Restart alerts
                </Button>
              )}
            </>
          )}
        </div>
      )}
      {directAndroid && site && (
        <p>
          When background alerts are on, Android can use occasional network location updates. Missed work
          prompts get one reminder after about five minutes. Skip cancels the reminder.
        </p>
      )}
      {fix && (
        <p role="status">
          Checked at {fix.at}.{' '}
          {fix.coords.accuracy > 100
            ? 'Move outside for a clearer reading.'
            : 'Attendance still needs your confirmation.'}
        </p>
      )}
      {saved && (
        <p>
          {enabled && !problem
            ? 'Background alerts are on. Android battery restrictions can delay them.'
            : 'Keep Life OS visible for foreground checks.'}
        </p>
      )}
      {directAndroid && problem && (
        <div className="mt-2 space-y-2">
          <p>{problem}</p>
          <Button
            size="sm"
            variant="secondary"
            onClick={() => androidCommand('places_settings', health?.gps ? 'app' : 'gps')}
          >
            Open Android settings
          </Button>
        </div>
      )}
      {(error || locationMessage) && <p role="status">{error || locationMessage}</p>}
    </details>
  );
}
