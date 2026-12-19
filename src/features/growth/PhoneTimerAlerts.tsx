import { useEffect, useState } from 'react';
import { BellRing, FileAudio, LayoutGrid, Music2, Volume2 } from 'lucide-react';
import { Button } from '@/components/ui';
import { androidCommand } from '@/lib/androidTimers';

const channels = [
  ['focus', 'Focus complete'],
  ['break', 'Break complete'],
  ['reminders', 'Tasks & habits'],
  ['work', 'Work attendance'],
  ['home', 'Home tasks'],
] as const;

type Settings = { enabled: boolean; allowed: boolean; exact: boolean; pin: boolean; audioImport: boolean };

function readSettings() {
  try {
    const settings: Settings = JSON.parse(androidCommand('settings'));
    const sounds: Record<string, string> = JSON.parse(androidCommand('sounds') || '{}');
    return { ...settings, sounds };
  } catch {
    return null;
  }
}

const manual = 'Long-press your home screen, then choose Widgets → Life OS → Focus timer.';

export function PhoneTimerAlerts() {
  const [settings, setSettings] = useState(readSettings);
  const [message, setMessage] = useState('');

  useEffect(() => {
    const refresh = () => setSettings(readSettings());
    window.addEventListener('lifeos-android', refresh);
    return () => window.removeEventListener('lifeos-android', refresh);
  }, []);

  if (!settings) return <p role="status">Couldn’t read phone settings. Reopen Life OS to try again.</p>;
  const active = settings.enabled && settings.allowed;
  function run(command: string, value = '') {
    const result = androidCommand(command, value);
    if (command === 'pin_timer') {
      setMessage(result === 'ok' ? 'Confirm the widget on your home screen.' : manual);
    } else if (command === 'test_alert' || command === 'sound_test') {
      setMessage(
        result === 'ok'
          ? 'Test sent. Check your phone’s notifications.'
          : 'Check notification permissions and the chosen sound in Android settings.',
      );
    } else if (command.startsWith('sound_') && result !== 'ok') {
      setMessage('Open Android settings → Apps → Life OS → Notifications to choose a sound.');
    } else setMessage('');
    setSettings(readSettings());
  }

  return (
    <div className="space-y-3">
      <details className="device-section">
        <summary>
          <BellRing size={17} />
          Lock-screen timer & alerts
          <span className="ml-auto text-xs font-normal text-[var(--text-secondary)]">
            {active ? 'On' : settings.enabled ? 'Blocked' : 'Off'}
          </span>
        </summary>
        <p>
          {!settings.enabled
            ? 'Show a live timer with pause, resume and +5 min controls. Get alerts for focus, breaks, tasks and habits.'
            : !settings.allowed
              ? 'Allow notifications in Android settings to see alerts.'
              : !settings.exact
                ? 'Allow precise alarms so Android can deliver reminders on time.'
                : 'Focus, breaks and reminders are on. Your lock screen follows Android privacy settings.'}
        </p>
        {active && <p>Timed tasks and habit alerts follow your phone clock. Open Life OS after editing reminders on another device.</p>}
        <div className="flex flex-wrap gap-2">
          {settings.enabled && !settings.allowed && (
            <Button size="sm" onClick={() => run('permission')}>
              Open settings
            </Button>
          )}
          {active && !settings.exact && (
            <Button size="sm" onClick={() => run('exact')}>
              Allow precise alarms
            </Button>
          )}
          {active && (
            <Button size="sm" variant="outline" onClick={() => run('test_alert')}>
              Test alert
            </Button>
          )}
          <Button
            size="sm"
            variant={settings.enabled ? 'secondary' : 'primary'}
            onClick={() => run('toggle', settings.enabled ? 'off' : 'on')}
          >
            {settings.enabled ? 'Turn off' : 'Enable alerts'}
          </Button>
        </div>
        <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-[var(--border-subtle)] pt-3">
          <LayoutGrid size={16} className="text-[var(--accent)]" />
          {settings.pin ? (
            <Button size="sm" variant="secondary" onClick={() => run('pin_timer')}>
              Add timer widget
            </Button>
          ) : (
            <p>{manual}</p>
          )}
        </div>
        <p>Find Quick Expenses and To-Do List under Widgets → Life OS.</p>
      </details>
      <details className="device-section">
        <summary>
          <Music2 size={17} />
          Notification sounds
        </summary>
        <p>Tap Choose, then Sound in Android. Silent mode and Do Not Disturb still apply.</p>
        {settings.audioImport && (
          <>
            <Button size="sm" variant="secondary" onClick={() => run('sound_import')}>
              <FileAudio size={16} />
              Add audio from phone
            </Button>
            <p>
              Copies one MP3, WAV, OGG or M4A up to 5 MB to Notifications/Life OS on this phone. Select it
              below after import.
            </p>
          </>
        )}
        <ul>
          {channels.map(([key, label]) => (
            <li key={key} className="flex items-center gap-2 border-t border-[var(--border-subtle)] py-2">
              <div className="min-w-0 flex-1 text-sm font-medium">
                {label}
                <div className="text-xs font-normal text-[var(--text-secondary)]">
                  {settings.sounds[key] || 'Android settings'}
                </div>
              </div>
              <button
                type="button"
                aria-label={'Test ' + label}
                className="grid h-11 w-11 shrink-0 place-items-center rounded-full text-[var(--accent)] transition-colors active:bg-[var(--bg-elevated)] disabled:opacity-40"
                disabled={!settings.allowed}
                onClick={() => run('sound_test', key)}
              >
                <Volume2 size={18} />
              </button>
              <Button
                size="sm"
                variant="secondary"
                aria-label={'Choose sound for ' + label}
                onClick={() => run('sound_settings', key)}
              >
                Choose
              </Button>
            </li>
          ))}
        </ul>
        {!settings.allowed && <p>Allow Android notifications to test a sound.</p>}
      </details>
      {message && (
        <p role="status" className="text-xs text-[var(--text-secondary)]">
          {message}
        </p>
      )}
    </div>
  );
}
