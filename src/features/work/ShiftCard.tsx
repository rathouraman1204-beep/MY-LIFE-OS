import { useEffect, useState } from 'react';
import { Clock3, MapPin, ArrowRight, History, RefreshCw, Bell, MapPinCheck } from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button, Card, Input } from '@/components/ui';
import { usePhone, waitingForWorkplace, restoreOffice } from '@/sync/phone';
import { useSyncStore } from '@/stores/useSyncStore';
import { useCrossings } from '@/sync/placeHistory';
import {
  useAttendance,
  activeShift,
  checkoutTime,
  durationLabel,
  stamp,
  confirmVisit,
  refreshAttendance,
  workDate,
  completedDate,
} from '@/sync/attendance';
import { inside } from '@/sync/places';
import { locate } from '../settings/PlaceSettings';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { useAppStore } from '@/stores/useAppStore';

function alertStatus() {
  if (!directAndroid) return '';
  const raw = androidCommand('places_health');
  if (!raw) return '';
  const h = JSON.parse(raw);
  if (!h.gps || !h.precise) return 'Check location access';
  if (!h.work || !h.alerts) return 'Work alerts blocked';
  if (!h.background || !h.requested || !(h.registered || h.passive)) return 'Set up background alerts';
  return 'Work alerts on';
}

export function ShiftCard({ todayRecorded }: { todayRecorded: boolean }) {
  const site = usePhone((s) => s.site);
  const user = useSyncStore((s) => s.userId);
  const entries = useCrossings((s) => s.entries);
  const attendance = useAttendance();
  const ready = attendance.ready && attendance.siteId === site?.id;
  const start = attendance.siteId === site?.id ? activeShift(attendance) : null;
  const [now, setNow] = useState(Date.now);
  const [alerts, setAlerts] = useState('');
  const [correction, setCorrection] = useState(false);
  const [time, setTime] = useState('');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const elapsed = start === null ? 0 : now - start;
  const late = elapsed > 1439 * 60000;
  const editing = start !== null && (late || correction);
  const end = start !== null && editing ? checkoutTime(start, time, now) : null;
  const closed = !start && (todayRecorded || completedDate(attendance.events) === workDate(now));
  const lastWork = entries.find((e) => e.kind === 'work' && e.site === site?.id);
  useEffect(() => {
    const refresh = () => {
      setNow(Date.now());
      setAlerts(alertStatus());
    };
    refresh();
    const clock = setInterval(() => setNow(Date.now()), 15000);
    document.addEventListener('visibilitychange', refresh);
    window.addEventListener('lifeos-android', refresh);
    return () => {
      clearInterval(clock);
      document.removeEventListener('visibilitychange', refresh);
      window.removeEventListener('lifeos-android', refresh);
    };
  }, [site]);
  useEffect(() => {
    setTime('');
    setCorrection(false);
    setError('');
  }, [site, start]);
  async function log() {
    if (!user || !site || !ready || busy || attendance.saving) return;
    setBusy(true);
    setError('');
    try {
      if (!editing) {
        const coords = await locate();
        const here = inside(site, coords);
        if (here === null) throw Error('GPS is uncertain. Move away from the boundary and try again.');
        if (here !== (start === null))
          throw Error(
            here
              ? 'Still at the office. Check out after you leave.'
              : 'You’re outside the saved office. Check in when you arrive.',
          );
      }
      if (editing && !end)
        throw Error('Choose a time after arrival and before now, within 23h 59m of check-in.');
      const result = await confirmVisit(user, site.id, {
        inside: start === null,
        at: end ?? Date.now(),
        id: crypto.randomUUID(),
      });
      useAppStore.getState().pushToast({ title: result, variant: 'success' });
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Could not record attendance.');
    } finally {
      setBusy(false);
    }
  }

  return (
    <Card className="mb-4 overflow-hidden">
      <div className="flex items-center justify-between gap-2 text-xs font-medium text-[var(--text-secondary)]">
        <span className="flex items-center gap-2">
          <Clock3 size={16} />
          Attendance · IST
        </span>
        {site && user && (
          <button
            type="button"
            disabled={busy || attendance.saving}
            className="flex min-h-10 items-center gap-1.5 px-1"
            onClick={() => {
              setError('');
              void refreshAttendance(user, site.id);
            }}
          >
            <RefreshCw size={14} />
            Refresh
          </button>
        )}
      </div>
      <h2 className="mt-2 text-xl font-semibold tracking-tight">
        {!site
          ? waitingForWorkplace()
            ? 'Loading office…'
            : 'Set up your office'
          : !ready
            ? attendance.problem
              ? 'Attendance unavailable'
              : 'Checking attendance…'
            : late
              ? 'Finish your previous shift'
              : start
                ? 'Checked in'
                : closed
                  ? 'Day recorded'
                  : 'Not checked in'}
      </h2>
      {start !== null ? (
        <div className="mt-2">
          {!late && (
            <p className="text-3xl font-semibold tabular-nums text-[var(--accent)]">
              {durationLabel(elapsed)}
            </p>
          )}
          <p className="mt-1 text-sm">Started {stamp(start)}</p>
          <p className="mt-1 text-xs text-[var(--text-secondary)]">
            {late
              ? 'Enter the time you left. The shift stays on its original date.'
              : 'Hours and pay are recorded after checkout.'}
          </p>
        </div>
      ) : (
        <p className="mt-1 text-sm text-[var(--text-secondary)]">
          {!site
            ? 'Save your office while you’re there to get arrival and departure alerts.'
            : closed
              ? 'View the entry in your calendar.'
              : 'Check in when you arrive. Check out after leaving.'}
        </p>
      )}
      {editing && (
        <div className="mt-4 space-y-2">
          <label className="block text-sm">
            Actual checkout time · IST
            <Input
              type="time"
              value={time}
              onChange={(e) => {
                setTime(e.target.value);
                setNow(Date.now());
                setError('');
              }}
            />
          </label>
          {end && start && (
            <p className="text-sm">
              {stamp(end)} · {durationLabel(end - start)} worked
            </p>
          )}
          {time && !end && (
            <p className="text-sm" role="status">
              Choose a past time within 23h 59m of check-in.
            </p>
          )}
        </div>
      )}
      {!site && user && !waitingForWorkplace() && (
        <Button
          className="mt-3 w-full"
          disabled={busy}
          variant="secondary"
          onClick={async () => {
            setBusy(true);
            setError('');
            try {
              await restoreOffice();
            } catch (e) {
              setError(e instanceof Error ? e.message : 'Could not restore your office.');
            } finally {
              setBusy(false);
            }
          }}
        >
          Use saved office on this device
        </Button>
      )}
      {site && ready && !closed && (
        <Button
          className="mt-4 w-full"
          disabled={busy || attendance.saving || (editing && !end)}
          onClick={() => void log()}
        >
          {busy || attendance.saving
            ? 'Checking…'
            : editing
              ? 'Save checkout'
              : start
                ? 'Check out'
                : 'Check in'}{' '}
          <ArrowRight size={16} />
        </Button>
      )}
      {start && !late && (
        <Button
          variant="ghost"
          size="sm"
          className="mt-1 w-full"
          disabled={busy || attendance.saving}
          onClick={() => {
            setCorrection(!correction);
            setError('');
          }}
        >
          {correction ? 'Use current location' : 'Missed checkout?'}
        </Button>
      )}
      {(error || attendance.problem) && (
        <p role="alert" className="mt-2 text-sm">
          {error || attendance.problem}
        </p>
      )}
      <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-[var(--border-subtle)] pt-3 text-xs">
        <Link to="/system/settings#places" className="flex min-h-10 items-center gap-2 text-[var(--accent)]">
          {site ? <Bell size={15} /> : <MapPin size={15} />}
          {site ? alerts || 'Work & home alerts' : 'Work & home settings'}
        </Link>
        {lastWork && (
          <span className="flex items-center gap-1 text-[var(--text-secondary)]">
            <MapPinCheck size={14} />
            Last seen {lastWork.inside ? 'inside' : 'outside'}
          </span>
        )}
        {!site && waitingForWorkplace() && (
          <Button
            size="sm"
            variant="secondary"
            onClick={() => window.dispatchEvent(new Event('lifeos-check-places'))}
          >
            Retry
          </Button>
        )}
      </div>
      <details className="mt-1 text-sm">
        <summary className="flex min-h-10 cursor-pointer items-center gap-2 font-medium">
          <History size={16} /> Attendance & location history <span className="ml-auto">⌄</span>
        </summary>
        <h3 className="mt-2 text-xs font-medium text-[var(--text-secondary)]">Confirmed attendance</h3>
        {!attendance.events.length && <p className="py-2 text-xs">No confirmed events yet.</p>}
        {attendance.events.slice(0, 6).map((e) => (
          <div key={e.at} className="flex flex-wrap justify-between gap-2 py-2">
            <span>{e.inside ? 'Checked in' : 'Checked out'}</span>
            <span className="tabular-nums">{stamp(e.at)}</span>
          </div>
        ))}
        <h3 className="mt-3 text-xs font-medium text-[var(--text-secondary)]">
          Detected on this device · no attendance changes
        </h3>
        {!entries.length && <p className="py-2 text-xs">Waiting for a reliable location.</p>}
        {entries.slice(0, 8).map((e) => (
          <div key={e.site + e.at} className="flex flex-wrap justify-between gap-2 py-2">
            <span>
              {e.inside ? 'Inside' : 'Outside'} {e.kind}
            </span>
            <span className="tabular-nums">{stamp(e.at)}</span>
          </div>
        ))}
      </details>
    </Card>
  );
}
