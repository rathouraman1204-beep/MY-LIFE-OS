import { useNavigate } from 'react-router-dom';
import { useEffect, useRef, useState } from 'react';
import { BriefcaseBusiness, House, Check, CalendarClock, Play } from 'lucide-react';
import { Button, Modal } from '@/components/ui';
import { addDaysIso, todayIso } from '@/lib/dates';
import { useSyncStore } from '@/stores/useSyncStore';
import { useAppStore } from '@/stores/useAppStore';
import { usePhone, waitingForWorkplace } from '@/sync/phone';
import { decideTask, unfinished, watchPlace, type Choice, type Place } from '@/sync/places';
import {
  activeShift,
  completedDate,
  workDate,
  confirmVisit,
  refreshAttendance,
  resetAttendance,
  useAttendance,
  validFor,
  type Visit,
} from '@/sync/attendance';
import { recordCrossing, useCrossings } from '@/sync/placeHistory';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import type { PlannerTask } from '@/types/domain';

function logPlace(kind: 'work' | 'home', site: string, inside: boolean, at = Date.now()) {
  const user = useSyncStore.getState().userId;
  const { site: work, home } = usePhone.getState();
  if (user) recordCrossing(user, [work?.id ?? '', home?.id ?? ''], { site, kind, inside, at });
}
const report = (locationMessage: string) => usePhone.setState({ locationMessage });
const notify = (title: string) => useAppStore.getState().pushToast({ title, variant: 'success' });

function closeAlert(tag: string) {
  if (!navigator.serviceWorker || directAndroid) return;
  void navigator.serviceWorker
    .getRegistration()
    .then(async (sw) => {
      const alerts = await sw?.getNotifications({ tag });
      alerts?.forEach((n) => n.close());
    })
    .catch(() => undefined);
}

async function alertPhone(id: string, title: string, work: boolean) {
  if (
    directAndroid ||
    !usePhone.getState().push ||
    !navigator.serviceWorker ||
    !('Notification' in window) ||
    Notification.permission !== 'granted'
  )
    return;
  const sw = await navigator.serviceWorker.getRegistration();
  const options = {
    body: work ? 'Confirm attendance or skip this visit.' : 'Review yesterday’s unfinished tasks.',
    icon: '/icon.svg',
    tag: id,
    data: { placePrompt: id },
    actions: work
      ? [
          { action: 'yes', title: 'Yes' },
          { action: 'skip', title: 'Skip' },
        ]
      : [{ action: 'review', title: 'Review tasks' }],
  };
  await sw?.showNotification(title, options);
}

function WorkPrompt({ site, user }: { site: Place; user: string }) {
  const navigate = useNavigate();
  const key = 'life-workplace-v2' + site.id;
  const pendingKey = 'pending:' + key;
  const [visit, setVisit] = useState<Visit | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const sending = useRef(false);
  const start = useAttendance(activeShift);
  useEffect(() => {
    if (visit && visit.inside === (start !== null) && !sending.current) dismiss(visit);
  }, [start, visit]);

  function dismiss(item: Visit) {
    if (localStorage.getItem(pendingKey) === item.id) localStorage.removeItem(pendingKey);
    closeAlert(item.id);
    if (directAndroid) androidCommand('place_dismiss', item.id);
    setVisit((current) => (current?.id === item.id ? null : current));
    setError('');
  }
  async function answer(item: Visit, yes: boolean) {
    if (sending.current) return;
    if (
      !yes ||
      localStorage.getItem(pendingKey) !== item.id ||
      Date.now() - item.at > validFor ||
      user !== useSyncStore.getState().userId ||
      usePhone.getState().site?.id !== site.id
    ) {
      dismiss(item);
      return;
    }
    sending.current = true;
    setBusy(true);
    setError('');
    try {
      const result = await confirmVisit(user, site.id, item);
      dismiss(item);
      notify(result);
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Check attendance in Work.');
    } finally {
      sending.current = false;
      setBusy(false);
    }
  }
  useEffect(() => {
    let manual = false;
    const requestCheck = () => {
      manual = true;
    };
    const stateKey = 'visit:' + key;
    function transition(next: boolean, native?: Visit, yes = false) {
      logPlace('work', site.id, next, native?.at);
      if (sending.current) return;
      const recheck = manual;
      manual = false;
      const direction = next ? 'inside' : 'outside';
      const previous = localStorage.getItem(stateKey);
      const shiftToken = String(activeShift(useAttendance.getState()) ?? 'off');
      if (
        !native &&
        !recheck &&
        direction === previous &&
        localStorage.getItem('shift:' + key) === shiftToken &&
        !localStorage.getItem(pendingKey) &&
        (!next || localStorage.getItem('day:' + key) === todayIso())
      )
        return;
      localStorage.setItem('day:' + key, todayIso());
      localStorage.setItem(stateKey, direction);
      localStorage.setItem('shift:' + key, shiftToken);
      const checkedIn = activeShift(useAttendance.getState()) !== null;
      if (
        next === checkedIn ||
        (next && completedDate(useAttendance.getState().events) === workDate(native?.at ?? Date.now()))
      ) {
        const id = localStorage.getItem(pendingKey);
        if (id) {
          closeAlert(id);
          if (directAndroid) androidCommand('place_dismiss', id);
        }
        localStorage.removeItem(pendingKey);
        setVisit(null);
        return;
      }
      let item = native;
      const stored = localStorage.getItem(pendingKey);
      if (!item && previous === direction && stored) {
        const at = Number(localStorage.getItem('time:' + key));
        if (!at || Date.now() - at > validFor) {
          localStorage.removeItem(pendingKey);
          closeAlert(stored);
          setVisit(null);
          // A missed or expired prompt must not suppress this new visit.
        } else item = { id: stored, at, inside: next };
      }
      let prompt = item ?? { inside: next, id: crypto.randomUUID(), at: Date.now() };
      if (!item && directAndroid) {
        // An Android fence can fire before the second foreground GPS fix.
        // Reuse its original timestamp and one-use ID so both buttons agree.
        const existing = androidCommand('place_alert', JSON.stringify({ ...prompt, site: site.id }));
        if (existing) prompt = JSON.parse(existing);
      }
      localStorage.setItem(pendingKey, prompt.id);
      localStorage.setItem('time:' + key, String(prompt.at));
      setError('');
      setVisit(prompt);
      if (yes) void answer(prompt, true);
      else if (!item && !directAndroid)
        void alertPhone(prompt.id, next ? 'At work? Check in?' : 'Leaving work? Check out?', true).catch(() =>
          report('Phone alert unavailable. Use the in-app prompt.'),
        );
    }
    function nativeEvent() {
      if (!directAndroid) return;
      const skipped = androidCommand('place_skipped');
      if (skipped && skipped === localStorage.getItem(pendingKey)) {
        localStorage.removeItem(pendingKey);
        setVisit((current) => (current?.id === skipped ? null : current));
      }
      const value = androidCommand('place_event', site.id);
      if (!value) return;
      const item = JSON.parse(value);
      if (item.at <= Date.now() && Date.now() - item.at < validFor) transition(item.inside, item, item.yes);
    }
    nativeEvent();
    window.addEventListener('lifeos-android', nativeEvent);
    window.addEventListener('lifeos-check-places', requestCheck);
    const stop = watchPlace(site, transition, report);
    return () => {
      stop?.();
      window.removeEventListener('lifeos-android', nativeEvent);
      window.removeEventListener('lifeos-check-places', requestCheck);
    };
  }, [site, key, pendingKey, user]);

  useEffect(() => {
    if (!visit) return;
    const onAction = (event: MessageEvent) => {
      if (event.source !== navigator.serviceWorker?.controller || event.data?.placePrompt !== visit.id)
        return;
      if (['yes', 'skip'].includes(event.data.action)) void answer(visit, event.data.action === 'yes');
    };
    navigator.serviceWorker?.addEventListener('message', onAction);
    const timeout = setTimeout(
      () => {
        if (!sending.current) dismiss(visit);
      },
      Math.max(0, visit.at + validFor - Date.now()),
    );
    return () => {
      clearTimeout(timeout);
      navigator.serviceWorker?.removeEventListener('message', onAction);
      closeAlert(visit.id);
    };
  }, [visit]);

  if (!visit) return null;
  const staleExit = !visit.inside && start !== null && (visit.at - start > 1439 * 60000 || visit.at <= start);
  const verb = visit.inside ? 'check in' : 'check out';
  const time = new Date(visit.at).toLocaleTimeString('en-IN', {
    timeZone: 'Asia/Kolkata',
    hour: 'numeric',
    minute: '2-digit',
  });
  return (
    <Modal
      open
      title={visit.inside ? 'Ready to check in?' : 'Ready to check out?'}
      placement="sheet"
      onClose={() => void answer(visit, false)}
    >
      <div className="flex items-center gap-3 text-sm">
        <BriefcaseBusiness className="text-[var(--accent)]" />
        <span>
          {visit.inside ? 'Arrived at work' : 'Left work'} · {time} IST
        </span>
      </div>
      <p className="my-4 text-sm text-[var(--text-secondary)]">
        {visit.inside
          ? 'Save this arrival as the start of your shift?'
          : staleExit
            ? 'This shift needs a checkout time. Choose the time you left in Work.'
            : 'End this shift and save it to Work? Skip if you’re taking a break.'}
      </p>
      {error && (
        <p role="alert" className="mb-4 text-sm">
          {error}
        </p>
      )}
      <div className="flex gap-2">
        {staleExit ? (
          <Button
            className="flex-1"
            onClick={() => {
              dismiss(visit);
              navigate('/work');
            }}
          >
            Review shift
          </Button>
        ) : (
          <Button className="flex-1" disabled={busy} onClick={() => void answer(visit, true)}>
            {busy ? 'Saving…' : 'Yes, ' + verb}
          </Button>
        )}
        <Button variant="secondary" disabled={busy} onClick={() => void answer(visit, false)}>
          Skip
        </Button>
      </div>
    </Modal>
  );
}

function HomePrompt({ home, tasks, timezone }: { home: Place; tasks: PlannerTask[]; timezone: string }) {
  const [day, setDay] = useState(() => todayIso(timezone));
  const [here, setHere] = useState(false);
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const yesterday = addDaysIso(day, -1);
  const items = tasks.filter((t) => t.date === yesterday && unfinished(t));
  const key = 'home-review:' + home.id;
  const tag = key + ':' + day;
  useEffect(() => {
    const update = () => {
      if (todayIso(timezone) !== day) {
        setOpen(false);
        setHere(false);
        setDay(todayIso(timezone));
      }
    };
    function fromNotification() {
      if (directAndroid && androidCommand('place_home', home.id) === 'review') {
        update();
        setHere(true);
        if (localStorage.getItem(key) === todayIso(timezone)) setOpen(true);
      }
    }
    fromNotification();
    window.addEventListener('lifeos-android', fromNotification);
    const timer = setInterval(update, 60000);
    const stop = watchPlace(
      home,
      (inside) => {
        update();
        logPlace('home', home.id, inside);
        setHere(inside);
        if (!inside) setOpen(false);
      },
      report,
    );
    return () => {
      stop?.();
      clearInterval(timer);
      window.removeEventListener('lifeos-android', fromNotification);
    };
  }, [home, timezone, day, key]);
  useEffect(() => {
    if (!here || !items.length || localStorage.getItem(key) === day) return;
    localStorage.setItem(key, day);
    if (directAndroid) androidCommand('place_home_seen', home.id);
    setOpen(true);
    void alertPhone(tag, 'Welcome home', false).catch(() => report('Open the in-app task list to review.'));
  }, [day, here, items.length, key, tag]);
  useEffect(() => {
    if (!items.length) setOpen(false);
  }, [items.length]);
  useEffect(() => {
    if (open) return () => closeAlert(tag);
  }, [open, tag]);
  async function choose(task: PlannerTask, choice: Choice) {
    setBusy(true);
    setError('');
    try {
      if (await decideTask(task, choice, timezone)) {
        notify(
          choice === 'now'
            ? 'In progress today'
            : choice === 'tomorrow'
              ? 'Moved to tomorrow'
              : 'Marked done',
        );
      } else setError('The task changed. Review the latest list.');
    } catch {
      setError('Could not update this task. Try again.');
    } finally {
      setBusy(false);
    }
  }
  return (
    <Modal
      open={open && items.length > 0}
      title="Welcome home"
      placement="sheet"
      description="You left these tasks unfinished yesterday."
      onClose={() => setOpen(false)}
    >
      <div className="space-y-3">
        {items.map((t) => (
          <section
            key={t.id}
            className="rounded-2xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-4"
          >
            <div className="mb-4 flex items-center gap-3">
              <House size={18} className="shrink-0 text-[var(--accent)]" />
              <strong className="break-words min-w-0 text-sm">{t.title}</strong>
            </div>
            <div className="flex gap-2 flex-wrap">
              <Button size="sm" disabled={busy} onClick={() => void choose(t, 'now')}>
                <Play size={14} />
                Do now
              </Button>
              <Button
                size="sm"
                variant="secondary"
                disabled={busy}
                onClick={() => void choose(t, 'tomorrow')}
              >
                <CalendarClock size={14} />
                Tomorrow
              </Button>
              <Button size="sm" variant="ghost" disabled={busy} onClick={() => void choose(t, 'done')}>
                <Check size={14} />
                Done
              </Button>
            </div>
          </section>
        ))}
        {error && <p role="alert">{error}</p>}
        <Button variant="ghost" className="w-full" onClick={() => setOpen(false)}>
          Not now
        </Button>
      </div>
    </Modal>
  );
}

export function PlacePrompts({ tasks, timezone }: { tasks: PlannerTask[]; timezone: string }) {
  const user = useSyncStore((s) => s.userId);
  const { site, home } = usePhone();
  const ready = useAttendance((s) => s.ready && s.siteId === site?.id);
  useEffect(() => {
    if (!user || !site) {
      resetAttendance();
      return;
    }
    const refresh = () => {
      if (!document.hidden) void refreshAttendance(user, site.id);
    };
    refresh();
    document.addEventListener('visibilitychange', refresh);
    window.addEventListener('online', refresh);
    window.addEventListener('lifeos-check-places', refresh);
    return () => {
      document.removeEventListener('visibilitychange', refresh);
      window.removeEventListener('online', refresh);
      window.removeEventListener('lifeos-check-places', refresh);
      resetAttendance();
    };
  }, [user, site]);
  useEffect(() => {
    if (!user || waitingForWorkplace()) {
      useCrossings.setState({ entries: [] });
      return;
    }
    const read = () => recordCrossing(user, [site?.id ?? '', home?.id ?? '']);
    read();
    document.addEventListener('visibilitychange', read);
    return () => document.removeEventListener('visibilitychange', read);
  }, [user, site, home]);
  useEffect(() => {
    if (!directAndroid) return;
    return useSyncStore.subscribe((state, previous) => {
      if (previous.userId && !state.userId) androidCommand('places_clear');
    });
  }, []);
  useEffect(() => {
    if (!directAndroid || !user || waitingForWorkplace()) return;
    const dates = [...new Set(tasks.filter(unfinished).map((t) => t.date))];
    androidCommand(
      'places',
      JSON.stringify({
        work: site,
        home,
        timezone,
        dates,
        working: !!site && localStorage.getItem('life-workplace-v2' + site.id) === 'inside',
      }),
    );
  }, [site, home, tasks, user, timezone]);
  if (!user) return null;
  return (
    <>
      {site && ready && <WorkPrompt key={site.id} site={site} user={user} />}
      {home && <HomePrompt key={home.id} home={home} tasks={tasks} timezone={timezone} />}
    </>
  );
}
