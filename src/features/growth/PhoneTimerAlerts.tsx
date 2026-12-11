import { useEffect, useState } from 'react';
import { BellRing, LayoutGrid } from 'lucide-react';
import { Button } from '@/components/ui';
import { androidCommand } from '@/lib/androidTimers';

function readSettings(): { enabled: boolean; allowed: boolean; exact: boolean } {
  return JSON.parse(androidCommand('settings'));
}

export function PhoneTimerAlerts() {
  const [settings, setSettings] = useState(readSettings);
  const [testState, setTestState] = useState<'idle' | 'sent' | 'denied'>('idle');

  useEffect(() => {
    const refresh = () => setSettings(readSettings());
    window.addEventListener('lifeos-android', refresh);
    return () => window.removeEventListener('lifeos-android', refresh);
  }, []);

  return (
    <div className="mb-5 space-y-3 rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <div className="flex items-center gap-2 text-sm font-bold">
            <BellRing size={16} className="text-[var(--accent)]" />
            Phone & Lock-Screen Alerts
          </div>
          <p className="mt-1 text-xs text-[var(--text-muted)]">
            {!settings.enabled
              ? 'Show running timers, completion alerts, and scheduled task/habit reminders on your lock screen.'
              : !settings.allowed
                ? 'Allow notifications in Android settings to see lock-screen alerts.'
                : !settings.exact
                  ? 'Android may delay alarms. Allow precise alarms for on-time focus and task reminders.'
                  : 'Lock-screen timer alerts and daily task/habit reminders are active.'}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          {settings.enabled && !settings.allowed && (
            <Button size="sm" onClick={() => androidCommand('permission')}>
              Open settings
            </Button>
          )}
          {settings.enabled && settings.allowed && !settings.exact && (
            <Button size="sm" onClick={() => androidCommand('exact')}>
              Allow precise alarms
            </Button>
          )}
          {settings.enabled && settings.allowed && (
            <Button
              size="sm"
              variant="outline"
              onClick={() => {
                const res = androidCommand('test_alert');
                setTestState(res === 'denied' ? 'denied' : 'sent');
              }}
            >
              {testState === 'sent'
                ? 'Alert Sent'
                : testState === 'denied'
                  ? 'Allow in Android Settings'
                  : 'Test Lock-Screen Alert'}
            </Button>
          )}
          <Button
            size="sm"
            variant="secondary"
            onClick={() => {
              androidCommand('toggle', settings.enabled ? 'off' : 'on');
              setSettings(readSettings());
            }}
          >
            {settings.enabled ? 'Turn off' : 'Enable alerts'}
          </Button>
        </div>
      </div>

      <div className="flex items-start gap-2 rounded-lg bg-[var(--bg-elevated)] px-3 py-2 text-[11px] text-[var(--text-secondary)]">
        <LayoutGrid size={14} className="mt-0.5 shrink-0 text-[var(--accent)]" />
        <span>
          <strong>Home Screen Widgets available:</strong> Long-press your Android home screen →{' '}
          <strong>Widgets</strong> → add <strong>LIFE OS · To-Do List</strong> or{' '}
          <strong>LIFE OS · Quick Expenses</strong>.
        </span>
      </div>
    </div>
  );
}
