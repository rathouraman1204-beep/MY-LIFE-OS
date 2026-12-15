import { useEffect } from 'react';
import { create } from 'zustand';
import { cloud, deviceId, registerDevice } from './cloud';
import { getSupabaseClient } from './supabaseClient';
import { useSyncStore } from '@/stores/useSyncStore';
import { useTimerStore } from '@/stores/useTimerStore';
import { directAndroid } from '@/lib/androidTimers';

type Site = { id: string; latitude: number; longitude: number; radius_meters: number; name: string };
const siteKey = 'life-workplace-v2';
const timerKey = 'life-timer-notification';
export const usePhone = create<{ site: Site | null; message: string; push: boolean }>(() => ({
  site: null,
  message: '',
  push: localStorage.getItem('life-push') === 'on',
}));

export function distance(a: Pick<Site, 'latitude' | 'longitude'>, b: Pick<Site, 'latitude' | 'longitude'>) {
  const rad = Math.PI / 180;
  const h =
    Math.sin(((b.latitude - a.latitude) * rad) / 2) ** 2 +
    Math.cos(a.latitude * rad) *
      Math.cos(b.latitude * rad) *
      Math.sin(((b.longitude - a.longitude) * rad) / 2) ** 2;
  return 12742000 * Math.asin(Math.min(1, Math.sqrt(h)));
}
export async function setPush(enable: boolean) {
  if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window))
    throw Error('Use the installed Chrome app for Web Push.');
  const key = import.meta.env.VITE_WEB_PUSH_VAPID_PUBLIC_KEY;
  if (enable && !key) throw Error('The public Web Push key is missing in the app build.');
  if (enable && (await Notification.requestPermission()) !== 'granted')
    throw Error('Allow notifications for this site in Chrome settings.');
  const sw = await navigator.serviceWorker.register('/sw.js');
  await navigator.serviceWorker.ready;
  const current = await sw.pushManager.getSubscription();
  if (enable) {
    const subscription =
      current ?? (await sw.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: key }));
    try {
      await registerDevice(subscription.toJSON());
    } catch (err) {
      if (!current) await subscription.unsubscribe();
      throw err;
    }
  } else {
    await current?.unsubscribe();
    await registerDevice(null);
  }
  localStorage.setItem('life-push', enable ? 'on' : 'off');
  usePhone.setState({ push: enable });
}

export async function saveSite(position: GeolocationCoordinates) {
  if (position.accuracy > 100) throw Error('GPS accuracy is too low. Move outside and try again.');
  const site = await cloud<Site>('/work/geofence', {
    name: 'Work',
    latitude: position.latitude,
    longitude: position.longitude,
    radiusMeters: 150,
    optInConfirmed: true,
    geofenceEnabled: true,
  });
  localStorage.setItem(siteKey, site.id);
  usePhone.setState({ site, message: 'Waiting for an accurate GPS reading.' });
}
export async function removeSite() {
  const site = usePhone.getState().site;
  if (!site) return;
  const res = await getSupabaseClient()!
    .from('workplaces')
    .update({ geofence_enabled: false, is_active: false })
    .eq('id', site.id)
    .select('id')
    .single();
  if (res.error) throw Error('Could not disable the workplace. Check your connection.');
  localStorage.removeItem(siteKey);
  usePhone.setState({ site: null, message: '' });
}

let timerQueue = Promise.resolve();
async function updateAlarm(end: number | null, phase: string) {
  const previous = localStorage.getItem(timerKey);
  const client = getSupabaseClient();
  if (!client) return;
  const key = end ? 'focus:' + deviceId() + ':' + end : null;
  if (previous === key) return;
  if (previous) {
    const { error } = await client
      .from('scheduled_notifications')
      .update({ status: 'cancelled' })
      .eq('dedupe_key', previous)
      .in('status', ['pending', 'retry_scheduled', 'snoozed']);
    if (error) throw error;
    localStorage.removeItem(timerKey);
  }
  if (key && end && end > Date.now()) {
    await cloud('/reminders', {
      category: 'timer',
      title: phase === 'focus' ? 'Focus complete' : 'Break complete',
      body: 'Open your timer for the next session.',
      scheduledFor: new Date(end).toISOString(),
      dedupeKey: key,
    });
    localStorage.setItem(timerKey, key);
  }
}

export function PhoneMonitor() {
  const user = useSyncStore((s) => s.userId);
  const { site, push } = usePhone();
  const timer = useTimerStore((s) => s.timer);
  useEffect(() => {
    const id = localStorage.getItem(siteKey);
    if (!user || !id) return;
    let active = true;
    void cloud<Site[]>('/work/geofence')
      .then((sites) => {
        if (active) usePhone.setState({ site: sites.find((x) => x.id === id) ?? null });
      })
      .catch(() => usePhone.setState({ message: 'Could not load workplace.' }));
    return () => {
      active = false;
    };
  }, [user]);
  useEffect(() => {
    if (!user || directAndroid) return;
    const end =
      push && timer.status === 'running' && timer.mode === 'pomodoro' && timer.startedAtMs
        ? timer.startedAtMs + timer.targetDurationMs - timer.pausedAccumulatedMs
        : null;
    const schedule = () => {
      timerQueue = timerQueue
        .then(() => updateAlarm(end, timer.phase))
        .catch(() => {
          usePhone.setState({ message: 'Timer alert could not sync. Check your connection.' });
        });
    };
    schedule();
    window.addEventListener('online', schedule);
    return () => window.removeEventListener('online', schedule);
  }, [timer, user, push]);
  useEffect(() => {
    if (!site || !user || !navigator.geolocation) return;
    const key = siteKey + site.id;
    let timerId = 0,
      busy = false,
      active = true;
    let inside = localStorage.getItem(key) === 'inside';
    const status = (message: string) => {
      if (active) usePhone.setState({ message });
    };
    async function record(next: boolean) {
      if (!active || busy || next === inside || document.hidden) return;
      busy = true;
      try {
        const id = localStorage.getItem(key + '-event') ?? crypto.randomUUID();
        localStorage.setItem(key + '-event', id);
        const result = await cloud<{ processedStatus: string; bannerMessage?: string }>(
          '/work/geofence/events',
          {
            workplaceId: site!.id,
            transition: next ? 'enter' : 'exit',
            deviceId: deviceId(),
            occurredAt: new Date().toISOString(),
            idempotencyKey: id,
          },
        );
        if (!['processed', 'deduplicated'].includes(result.processedStatus))
          throw Error('Workplace disabled.');
        inside = next;
        localStorage.removeItem(key + '-event');
        localStorage.setItem(key, next ? 'inside' : 'outside');
        status(result.bannerMessage ?? 'Attendance is up to date.');
        if (!next) await useSyncStore.getState().syncNow();
      } catch {
        status('Attendance could not be confirmed. Check Work before retrying.');
      } finally {
        busy = false;
      }
    }
    function sample({ coords }: GeolocationPosition) {
      if (document.hidden || !active) return;
      const meters = distance(site!, coords);
      if (coords.accuracy > 100 || Math.abs(meters - site!.radius_meters) < coords.accuracy) {
        status('Waiting for better GPS accuracy.');
        return;
      }
      const next = meters < site!.radius_meters;
      if (next === inside) {
        clearTimeout(timerId);
        timerId = 0;
        status(inside ? 'At work · checked in' : 'Outside the work area');
        return;
      }
      if (timerId || busy) return;
      status(next ? 'Confirming arrival…' : 'Confirming departure…');
      // Debounce GPS drift with a second independent reading.
      timerId = window.setTimeout(
        () =>
          navigator.geolocation.getCurrentPosition(
            ({ coords: c }) => {
              timerId = 0;
              const d = distance(site!, c);
              if (
                c.accuracy <= 100 &&
                Math.abs(d - site!.radius_meters) > c.accuracy &&
                d < site!.radius_meters === next
              )
                void record(next);
            },
            () => {
              timerId = 0;
              status('Location unavailable.');
            },
            { enableHighAccuracy: true, timeout: 15000 },
          ),
        next ? 15000 : 60000,
      );
    }
    const watch = navigator.geolocation.watchPosition(
      sample,
      () => status('Allow precise location in Chrome settings.'),
      { enableHighAccuracy: true, timeout: 30000 },
    );
    return () => {
      active = false;
      clearTimeout(timerId);
      navigator.geolocation.clearWatch(watch);
    };
  }, [site, user]);
  return null;
}
