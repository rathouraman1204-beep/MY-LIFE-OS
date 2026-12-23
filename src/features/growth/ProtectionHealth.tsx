import { useState } from 'react';
import {
  Activity,
  ArrowLeft,
  BatteryCharging,
  Bell,
  ChevronRight,
  ShieldCheck,
  Smartphone,
} from 'lucide-react';
import { Button, Card } from '@/components/ui';
import { androidCommand } from '@/lib/androidTimers';

export type Health = {
  access: boolean;
  accessState?: string;
  unavailable?: boolean;
  diagnosis?: string;
  overlay?: string;
  lastStop?: number;
  recovery?: string;
  notifications: boolean;
  exempt: boolean;
  saver: boolean;
  restricted: boolean;
  boot: boolean;
  foreground: boolean;
  running: boolean;
  monitor: boolean;
  watchError: boolean;
  manufacturer: string;
  device: string;
  family: string;
  android: string;
  connectedAt: number;
  lostAt: number;
  accessOffAt?: number;
  unexpected: number;
  unexpectedReason: string;
  exitAt: number;
  exitReason: string;
  checkedAt: number;
  attempts: number;
  retryAt: number;
  events: { at: number; label: string }[];
};

const guides: Record<string, string[]> = {
  vivo: [
    'In iManager or Settings, search for Autostart and allow Life OS.',
    'Under Battery, open Background power consumption management or High background power usage. Allow Life OS to run in the background.',
    'In App info, allow background activity. Review battery optimisation if the connection still drops.',
    'If Recents offers a lock, open the Life OS card menu and lock it. This can help when clearing apps.',
  ],
  oppo: [
    'Under Apps, allow Auto launch for Life OS.',
    'Under Battery usage, allow background activity. Check App battery management if available.',
  ],
  oneplus: [
    'Allow Auto-launch under Apps if available.',
    'In Battery usage for Life OS, enable background activity and review battery optimisation.',
  ],
  xiaomi: [
    'Open Apps → Permissions → Background autostart and allow Life OS.',
    'Set Battery saver for Life OS to No restrictions if needed. Lock its Recents card if available.',
  ],
  samsung: [
    'Open Battery → Background usage limits. Remove Life OS from Sleeping and Deep sleeping apps.',
    'Add Life OS to Never auto sleeping apps if available.',
  ],
  android: [
    'Open Life OS app info and allow background usage under Battery. Check whether your device has a separate autostart setting.',
  ],
};
const muted = 'text-sm leading-relaxed text-[var(--text-secondary)]';
const when = (t: number) =>
  t
    ? new Date(t).toLocaleString(undefined, {
        month: 'short',
        day: 'numeric',
        hour: 'numeric',
        minute: '2-digit',
      })
    : 'No record';
const exit = (t: number, why: string) => (t ? why + ' · ' + when(t) : 'No record');

export default function ProtectionHealth({
  health: h,
  connected,
  selected,
  run,
  close,
}: {
  health: Health;
  connected: boolean;
  selected: boolean;
  run: (action: string, value?: string) => boolean;
  close: () => void;
}) {
  const [notice, setNotice] = useState('');
  function setting(step: string) {
    const result = androidCommand('protection_setting', step);
    setNotice(
      !result
        ? 'Open this setting manually in Android Settings.'
        : result === 'fallback'
          ? 'Find this option in Life OS app info.'
          : '',
    );
  }
  const live = connected && h.access;
  const monitor = h.running && h.monitor;
  const ready = h.foreground && h.notifications;
  const rows = [
    ['Accessibility access', h.accessState || (h.access ? 'Allowed' : 'Off')],
    ['Service connection', live ? 'Connected' : 'Disconnected'],
    ['Foreground monitor', monitor ? 'Running' : h.monitor ? 'Stopped' : 'Off'],
    ['Protection panel', h.overlay || (live ? 'Via Accessibility' : 'Needs connection')],
    ['Last monitor stop', when(h.lastStop || 0)],
    ['Notification access', h.notifications ? 'Allowed' : 'Off'],
    ['Battery optimisation', h.exempt ? 'Exempt' : 'Optimised'],
    ['Background restricted', h.restricted ? 'Yes' : 'No'],
    ['Battery saver', h.saver ? 'On' : 'Off'],
    ['Boot permission', h.boot ? 'Granted' : 'Unavailable'],
    ['Foreground permissions', h.foreground ? 'Granted' : 'Unavailable'],
    ['Last connection', when(h.connectedAt)],
    ['Last disconnect', when(h.lostAt)],
    ['Last observed switch off', when(h.accessOffAt || 0)],
    ['Last app exit', exit(h.exitAt, h.exitReason)],
    ['Unexpected exit', exit(h.unexpected, h.unexpectedReason)],
    ['Recovery attempts', String(h.attempts)],
    ['Recovery status', h.recovery || 'No attempts yet'],
    ['Last periodic check', when(h.checkedAt)],
  ];
  const stage = !selected
    ? 0
    : !h.access
      ? 1
      : !live || h.unavailable
        ? 2
        : !h.notifications
          ? 3
          : !monitor
            ? 4
            : 5;
  const steps = [
    ['Choose what to protect', 'Select a feed, app or website rule first.', 'Choose rules'],
    [
      'Allow Accessibility',
      'Life OS needs Android Accessibility to recognise selected screens and leave them. Choose Life OS · Feed blocker in Android Settings.',
      'Open Accessibility',
    ],
    [
      'Reconnect Accessibility',
      'Access is allowed, but Android has not connected the service. Wait a few seconds. If it stays disconnected, turn Life OS · Feed blocker off and back on in Accessibility.',
      'Review Accessibility',
    ],
    [
      'Allow notifications',
      'The optional monitor shows a persistent status notification and alerts you if the connection drops. Blocking works without this extra monitor.',
      'Enable notifications',
    ],
    [
      'Keep watch in the background',
      'The optional monitor runs alongside Accessibility. It uses a persistent notification and checks periodically, including after reboot. It may use extra battery.',
      'Start monitor',
    ],
    [
      'Background monitor running',
      'Life OS will alert you if the Accessibility connection drops. Android can delay checks during battery saving.',
      'Stop monitor',
    ],
  ];
  const retryAccess = selected && h.unavailable;
  const [title, description, action] = retryAccess
    ? ['Check service status', 'Retry after unlocking. If this continues, review Android Accessibility.', 'Retry check']
    : steps[stage]!;
  function refreshConnection() {
    setNotice(run('protection_check') ? 'Status refreshed.' : 'Could not refresh status.');
  }
  const cooling = stage === 4 && h.retryAt > Date.now();
  function proceed() {
    if (!stage) return close();
    if (retryAccess) return refreshConnection();
    if (stage <= 2) return setting('access');
    if (stage === 3) return setting('notifications');
    setNotice(
      run('protection_monitor', stage === 5 ? 'off' : 'on')
        ? ''
        : 'Could not change monitor. Check Android settings.',
    );
  }
  const model = [h.manufacturer, h.device].filter(Boolean).join(' ');
  return (
    <div className="space-y-4">
      <div className="flex items-center gap-3">
        <button
          aria-label="Back to protection"
          type="button"
          onClick={close}
          className="grid size-11 shrink-0 place-items-center rounded-full border border-[var(--border-strong)]"
        >
          <ArrowLeft size={18} />
        </button>
        <div>
          <h1 className="text-xl font-bold tracking-tight">Protection health</h1>
          <p className="text-xs text-[var(--text-secondary)]">
            {model} · Android {h.android}
          </p>
        </div>
      </div>
      <Card className="space-y-4">
        <div className="flex items-center gap-2 text-sm font-semibold" role="status">
          <span className="grid size-10 place-items-center rounded-full bg-[var(--bg-elevated)] text-[var(--accent)]">
            {stage === 3 ? <Bell size={20} /> : <ShieldCheck size={21} />}
          </span>
          {h.unavailable
            ? 'Temporarily unavailable'
            : live
              ? 'Accessibility connected'
              : h.access
                ? 'Disconnected'
                : 'Access off'}
        </div>
        <div className="flex gap-1.5" aria-hidden="true">
          {[1, 3, 4].map((i) => (
            <div
              key={i}
              className="h-1 flex-1 rounded-full"
              style={{ background: stage > i ? 'var(--accent)' : 'var(--border-strong)' }}
            />
          ))}
        </div>
        <div>
          <h2 className="text-lg font-semibold">{title}</h2>
          <p className={'mt-1 ' + muted}>{description}</p>
          {h.diagnosis && (
            <p className={'mt-3 rounded-2xl bg-[var(--bg-elevated)] p-3 ' + muted} role="status">
              {h.diagnosis}
            </p>
          )}
        </div>
        {cooling && (
          <p role="status" className={muted}>
            Android restricted the last start. Recheck after {when(h.retryAt)}.
          </p>
        )}
        {stage === 4 && !ready ? (
          <p role="alert">Foreground service unavailable. Check your installed build.</p>
        ) : (
          <Button
            variant={monitor ? 'secondary' : 'primary'}
            disabled={cooling}
            className="w-full"
            onClick={proceed}
          >
            {action}
          </Button>
        )}
        {h.monitor && stage !== 5 && (
          <Button variant="secondary" className="w-full" onClick={() => run('protection_monitor', 'off')}>
            Stop monitor
          </Button>
        )}
        {h.watchError && (
          <p role="alert">Periodic checks unavailable. Stop and start the monitor to retry.</p>
        )}
        {notice && <p role="status">{notice}</p>}
      </Card>
      <Card className="space-y-3">
        <h2 className="flex items-center gap-2 font-semibold">
          <Smartphone size={18} />
          {h.family === 'vivo' ? 'Vivo · OriginOS & Funtouch OS' : 'Background settings'}
        </h2>
        <p className={muted}>
          {h.restricted
            ? 'Android is restricting Life OS. Allow background usage to improve reliability.'
            : 'If blocking stops after a few minutes, check these phone settings. Names vary by version.'}
        </p>
        <ol className="space-y-3">
          {(guides[h.family] || guides.android!).map((tip, i) => (
            <li key={tip} className="flex gap-3 text-sm leading-relaxed">
              <span className="grid size-6 shrink-0 place-items-center rounded-full bg-[var(--bg-elevated)] text-xs font-semibold">
                {i + 1}
              </span>
              {tip}
            </li>
          ))}
        </ol>
        <Button variant="secondary" className="w-full" onClick={() => setting('app')}>
          Open app info <ChevronRight size={16} />
        </Button>
        {!h.exempt && (
          <>
            <p className={muted}>
              Optional · Choose Life OS under All apps in battery optimisation. Exemption may increase battery
              use.
            </p>
            <Button variant="secondary" className="w-full" onClick={() => setting('battery')}>
              <BatteryCharging size={18} /> Battery optimisation
            </Button>
          </>
        )}
      </Card>
      <Card className="space-y-3">
        <h2 className="flex items-center gap-2 font-semibold">
          <Activity size={18} />
          Diagnostics
        </h2>
        <dl className="divide-y divide-[var(--border-subtle)]">
          {rows.map(([label, value]) => (
            <div key={label} className="grid grid-cols-2 gap-2 py-2 text-sm">
              <dt className="text-[var(--text-secondary)]">{label}</dt>
              <dd className="break-words text-right font-medium">{value}</dd>
            </div>
          ))}
        </dl>
        <p className={muted}>
          Exit reasons describe the whole app when Android provides them. No separate overlay or usage access
          is needed. Periodic checks run about every 15 minutes or later when enabled.
        </p>
        <Button variant="secondary" className="w-full" onClick={refreshConnection}>
          Check connection
        </Button>
        <details>
          <summary className="cursor-pointer py-2 text-sm font-semibold">
            Recent events · on this phone
          </summary>
          {h.events.length ? (
            [...h.events].reverse().map(({ at, label }, i) => (
              <p key={i} className="py-1 text-sm">
                {label}
                <span className="block text-xs text-[var(--text-secondary)]">{when(at)}</span>
              </p>
            ))
          ) : (
            <p className={muted}>No events yet.</p>
          )}
        </details>
      </Card>
    </div>
  );
}
