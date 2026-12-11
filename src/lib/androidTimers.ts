import type { ActiveTimerState } from '@/types/domain';

export const directAndroid = import.meta.env.VITE_DIRECT_ANDROID === '1' &&
  location.origin === 'https://appassets.androidplatform.net';

export function androidCommand(name: string, value = '') {
  return directAndroid ? window.prompt('lifeos:' + name, value) ?? '' : '';
}

export function readPhoneTimer(): Partial<ActiveTimerState> {
  const raw = androidCommand('state');
  return raw ? JSON.parse(raw) : {};
}

export function writePhoneTimer(timer: ActiveTimerState) {
  if (!directAndroid) return;
  const { mode, phase, status, startedAtMs, pausedAccumulatedMs, targetDurationMs } = timer;
  androidCommand('write', JSON.stringify({ mode, phase, status, startedAtMs, pausedAccumulatedMs, targetDurationMs }));
}
