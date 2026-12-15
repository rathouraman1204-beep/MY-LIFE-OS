import { getSupabaseClient } from './supabaseClient';

export async function cloud<T>(
  path: string,
  body?: unknown,
  method = body === undefined ? 'GET' : 'POST',
): Promise<T> {
  const client = getSupabaseClient();
  if (!client) throw new Error('This workspace is local. Cloud services are unavailable.');
  const { data, error } = await client.functions.invoke('api-v2' + path, {
    method: method as 'POST' | 'GET' | 'DELETE' | 'PUT',
    body: body as Record<string, unknown>,
  });
  if (error || !data?.ok) {
    const detail = await error?.context?.json?.().catch(() => null);
    throw new Error(
      detail?.error?.message ??
        data?.error?.message ??
        'Cloud service unavailable. Check your connection and try again.',
    );
  }
  return data.data as T;
}

export function deviceId() {
  const key = 'life-device-id';
  const id = localStorage.getItem(key) ?? crypto.randomUUID();
  localStorage.setItem(key, id);
  return id;
}
export async function registerDevice(subscription?: PushSubscriptionJSON | null) {
  if (
    subscription === undefined &&
    localStorage.getItem('life-push') === 'on' &&
    'serviceWorker' in navigator
  ) {
    const registration = await navigator.serviceWorker.getRegistration();
    const active = await registration?.pushManager?.getSubscription();
    if (active) subscription = active.toJSON();
  }
  return cloud('/devices', {
    deviceFingerprint: deviceId(),
    platform: 'web',
    deviceName: /Android/.test(navigator.userAgent)
      ? 'Android phone'
      : /iPhone/.test(navigator.userAgent)
        ? 'iPhone'
        : 'Web browser',
    webPushSubscription: subscription,
  });
}
