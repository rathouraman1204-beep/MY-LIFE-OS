import { useEffect, useState } from 'react';
import { Button } from '@/components/ui';
import { androidCommand } from '@/lib/androidTimers';

function readSettings(): { enabled: boolean; allowed: boolean; exact: boolean } {
  return JSON.parse(androidCommand('settings'));
}

export function PhoneTimerAlerts() {
  const [settings, setSettings] = useState(readSettings);
  useEffect(() => {
    const refresh = () => setSettings(readSettings());
    window.addEventListener('lifeos-android', refresh);
    return () => window.removeEventListener('lifeos-android', refresh);
  }, []);
  return (
    <div className="mb-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[var(--border-subtle)] p-4">
      <div>
        <div className="text-sm font-bold">Phone timer alerts</div>
        <p className="mt-1 text-xs text-[var(--text-muted)]">
          {!settings.enabled ? 'Show your timer on the lock screen and alert you when focus or break time ends.'
            : !settings.allowed ? 'Allow notifications in Android settings to see timer alerts.'
            : !settings.exact ? 'Android may delay alerts. Allow precise alarms for on-time reminders.'
            : 'Focus and break alerts are on. Your stopwatch appears while it runs.'}
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        {settings.enabled && !settings.allowed && <Button size="sm" onClick={() => androidCommand('permission')}>Open settings</Button>}
        {settings.enabled && settings.allowed && !settings.exact && <Button size="sm" onClick={() => androidCommand('exact')}>Allow precise alarms</Button>}
        <Button size="sm" variant="secondary" onClick={() => {
          androidCommand('toggle', settings.enabled ? 'off' : 'on');
          setSettings(readSettings());
        }}>{settings.enabled ? 'Turn off' : 'Enable alerts'}</Button>
      </div>
    </div>
  );
}
