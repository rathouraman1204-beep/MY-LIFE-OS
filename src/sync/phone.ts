import { useEffect } from 'react';
import { create } from 'zustand';
import { distance, homeKey, readHome, type Place, type PlaceKind } from './places';
import { cloud, deviceId, registerDevice } from './cloud';
import { getSupabaseClient } from './supabaseClient';
import { useSyncStore } from '@/stores/useSyncStore';
import { useTimerStore } from '@/stores/useTimerStore';
import { androidCommand, directAndroid } from '@/lib/androidTimers';

type Site = Place & { name: string };
const siteKey = 'life-workplace-v2';
const timerKey = 'life-timer-notification';
export const usePhone = create<{
  site: Site | null;
  home: Place | null;
  locationMessage: string;
  message: string;
  push: boolean;
}>(() => ({
  site: null,
  home: null,
  locationMessage: '',
  message: '',
  push: localStorage.getItem('life-push') === 'on',
}));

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

export function waitingForWorkplace() {
  return !!localStorage.getItem(siteKey) && !usePhone.getState().site;
}

export async function restoreOffice() {
  const user = useSyncStore.getState().userId;
  if (!user) throw Error('Sign in first.');
  const sites = await cloud<Site[]>('/work/geofence');
  if (sites.length !== 1)
    throw Error(
      sites.length
        ? 'Multiple offices found. Choose your current location in Settings.'
        : 'No saved office. Save your location at the office.',
    );
  const site = sites[0]!;
  if (useSyncStore.getState().userId !== user || usePhone.getState().site) return;
  const home = readHome(user);
  if (home && distance(site, home) <= 300) throw Error('Work and home must be more than 300 m apart.');
  localStorage.setItem(siteKey, site.id);
  usePhone.setState({ site, locationMessage: '' });
}

export async function saveSite(position: GeolocationCoordinates, kind: PlaceKind = 'work') {
  const owner = useSyncStore.getState().userId;
  if (!owner) throw Error('Sign in to save a place.');
  if (waitingForWorkplace())
    throw Error('Waiting for your saved workplace. Check your connection and reopen Life OS.');
  const other = kind === 'home' ? usePhone.getState().site : readHome(owner);
  if (other && distance(other, position) <= other.radius_meters + 150)
    throw Error('Home and work must be more than 300 m apart.');
  if (!Number.isFinite(position.accuracy) || position.accuracy > 100)
    throw Error('GPS accuracy is too low. Move outside and try again.');
  if (kind === 'home') {
    const home = {
      id: crypto.randomUUID(),
      latitude: position.latitude,
      longitude: position.longitude,
      radius_meters: 150,
    };
    localStorage.setItem(homeKey(owner), JSON.stringify(home));
    usePhone.setState({ home, locationMessage: '' });
    return;
  }
  const site = await cloud<Site>('/work/geofence', {
    name: 'Work',
    latitude: position.latitude,
    longitude: position.longitude,
    radiusMeters: 150,
    optInConfirmed: true,
    geofenceEnabled: true,
  });
  if (useSyncStore.getState().userId !== owner) return;
  localStorage.setItem(siteKey, site.id);
  usePhone.setState({ site, locationMessage: 'Waiting for an accurate GPS reading.' });
}
export async function removeSite(kind: PlaceKind = 'work') {
  const owner = useSyncStore.getState().userId;
  if (!owner) return;
  if (kind === 'home') {
    localStorage.removeItem(homeKey(owner));
    usePhone.setState({ home: null, locationMessage: '' });
    return;
  }
  const site = usePhone.getState().site;
  if (!site) return;
  const res = await getSupabaseClient()!
    .from('workplaces')
    .update({ geofence_enabled: false, is_active: false })
    .eq('id', site.id)
    .select('id')
    .single();
  if (res.error) throw Error('Could not disable the workplace. Check your connection.');
  if (localStorage.getItem(siteKey) === site.id) localStorage.removeItem(siteKey);
  if (useSyncStore.getState().userId === owner) usePhone.setState({ site: null, locationMessage: '' });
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
  const push = usePhone((s) => s.push);
  const timer = useTimerStore((s) => s.timer);
  useEffect(() => {
    if (!user && directAndroid) androidCommand('places_clear');
    usePhone.setState({ home: user ? readHome(user) : null, site: null, locationMessage: '' });
    const id = localStorage.getItem(siteKey);
    if (!user || !id) return;
    let active = true;
    let loading = false;
    const retry = async () => {
      if (loading || document.hidden || localStorage.getItem(siteKey) !== id || usePhone.getState().site)
        return;
      loading = true;
      try {
        const sites = await cloud<Site[]>('/work/geofence');
        if (!active || localStorage.getItem(siteKey) !== id) return;
        const site = sites.find((x) => x.id === id) ?? null;
        if (!site) localStorage.removeItem(siteKey);
        usePhone.setState({ site, locationMessage: '' });
      } catch {
        if (active)
          usePhone.setState({ locationMessage: 'Could not load work. Reconnect and tap Check now.' });
      } finally {
        loading = false;
      }
    };
    void retry();
    window.addEventListener('online', retry);
    window.addEventListener('lifeos-check-places', retry);
    document.addEventListener('visibilitychange', retry);
    return () => {
      active = false;
      window.removeEventListener('online', retry);
      window.removeEventListener('lifeos-check-places', retry);
      document.removeEventListener('visibilitychange', retry);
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
  return null;
}
