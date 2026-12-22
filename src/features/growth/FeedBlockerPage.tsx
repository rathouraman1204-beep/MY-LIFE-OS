import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Check,
  Clapperboard,
  EyeOff,
  LockKeyhole,
  RefreshCw,
  ShieldCheck,
  Youtube,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button, Card, Modal } from '@/components/ui';
import { androidCommand } from '@/lib/androidTimers';

type Feed = 'reels' | 'shorts';
type Options = Record<Feed | 'banner', boolean>;
type Status = Options & { connected: boolean; reelsCount: number; shortsCount: number };
const feeds = [
  { id: 'reels', name: 'Instagram Reels', icon: Clapperboard, color: '#cc346e' },
  { id: 'shorts', name: 'YouTube Shorts', icon: Youtube, color: '#dc3838' },
] as const;

function read(config?: Options): Status | null {
  try {
    const raw = config
      ? androidCommand('feed_config', JSON.stringify(config))
      : androidCommand('feed_status');
    const data = JSON.parse(raw);
    if (
      typeof data.connected === 'boolean' &&
      typeof data.banner === 'boolean' &&
      feeds.every(({ id }) => typeof data[id] === 'boolean' && Number.isInteger(data[id + 'Count']))
    )
      return data;
  } catch {
    /* Show a retry control if Android couldn't provide status. */
  }
  return null;
}

function Toggle({ on }: { on: boolean }) {
  return (
    <span
      aria-hidden="true"
      className="relative h-7 w-12 shrink-0 rounded-full border border-[var(--border-strong)] transition-colors motion-reduce:transition-none"
      style={{ background: on ? 'var(--accent)' : 'var(--bg-elevated)' }}
    >
      <span
        className="absolute left-[3px] top-[3px] grid size-5 place-items-center rounded-full bg-white text-zinc-800 shadow transition-transform motion-reduce:transition-none"
        style={{ transform: on ? 'translateX(20px)' : undefined }}
      >
        {on && <Check size={13} strokeWidth={3} />}
      </span>
    </span>
  );
}

export default function FeedBlockerPage() {
  const [status, setStatus] = useState<Status | null>(() => read());
  const [consent, setConsent] = useState<Feed | null>(null);
  const [problem, setProblem] = useState('');
  function refresh() {
    setStatus(read());
    setProblem('');
  }
  useEffect(() => {
    let retry: number | undefined;
    const resume = () => {
      if (document.hidden) return;
      refresh();
      clearTimeout(retry);
      retry = window.setTimeout(refresh, 900);
    };
    window.addEventListener('lifeos-android', resume);
    document.addEventListener('visibilitychange', resume);
    const daily = window.setInterval(() => {
      if (!document.hidden) setStatus(read());
    }, 60000);
    return () => {
      clearTimeout(retry);
      clearInterval(daily);
      window.removeEventListener('lifeos-android', resume);
      document.removeEventListener('visibilitychange', resume);
    };
  }, []);
  function access() {
    if (androidCommand('feed_access') !== 'opened')
      setProblem('Open Android Settings → Accessibility and select Life OS · Feed blocker.');
  }
  function change(key: keyof Options) {
    if (!status) return;
    const { reels, shorts, banner } = status;
    const response = read({ reels, shorts, banner, [key]: !status[key] });
    setConsent(null);
    if (!response) {
      setProblem('Could not save this change. Refresh and try again.');
      return;
    }
    setProblem('');
    setStatus(response);
    if (key !== 'banner' && !status[key] && !response.connected) access();
  }
  const selected = status && (status.reels || status.shorts);
  const active = status?.connected && selected;
  const secondary = 'text-[var(--text-secondary)]';
  return (
    <div className="mx-auto max-w-xl space-y-4">
      <div className="flex items-center gap-3">
        <Link
          to="/system/settings"
          aria-label="Back to settings"
          className="grid size-11 shrink-0 place-items-center rounded-full border border-[var(--border-strong)] bg-[var(--bg-surface)]"
        >
          <ArrowLeft size={19} />
        </Link>
        <h1 className="mr-auto text-2xl font-bold tracking-tight">Feed blocker</h1>
        <Button variant="secondary" aria-label="Refresh blocker status" onClick={refresh}>
          <RefreshCw size={16} />
        </Button>
      </div>
      {!status ? (
        <Card role="alert">Couldn’t read the blocker status. Tap refresh to retry.</Card>
      ) : (
        <>
          <Card className="relative isolate overflow-hidden">
            <div
              className="pointer-events-none absolute -right-7 top-1/2 -z-10 grid size-48 -translate-y-1/2 place-items-center rounded-full text-[var(--accent)]"
              aria-hidden="true"
              style={{
                background:
                  'radial-gradient(circle, color-mix(in srgb, var(--accent) 26%, transparent), transparent 71%)',
              }}
            >
              {[90, 130, 174].map((d, i) => (
                <span
                  key={d}
                  className="absolute rounded-full border border-current"
                  style={{ width: d, height: d, opacity: 0.38 - i * 0.12 }}
                />
              ))}
              <ShieldCheck size={46} strokeWidth={1.5} />
            </div>
            <div className="flex items-center gap-2 text-sm font-semibold" role="status">
              <span
                className="size-2 rounded-full"
                style={{ background: active ? '#22bc8a' : selected ? '#eba138' : 'var(--text-muted)' }}
              />
              {active ? 'Blocking active' : selected ? 'Access needed' : 'Blocking off'}
            </div>
            <div className="mt-4 text-5xl font-semibold tabular-nums tracking-tight">
              {status.reelsCount + status.shortsCount}
            </div>
            <p className={'mt-1 text-sm ' + secondary}>Block attempts today</p>
          </Card>
          <Card>
            <h2 className="font-semibold">Short video feeds</h2>
            <p className={'mt-1 text-sm leading-relaxed ' + secondary}>
              Go back when a full-screen feed opens. Keep messages and regular videos available.
            </p>
            <div className="mt-2 divide-y divide-[var(--border-subtle)]">
              {feeds.map(({ id, icon: Icon, name, color }) => (
                <button
                  key={id}
                  type="button"
                  role="switch"
                  aria-checked={status[id]}
                  aria-label={name}
                  onClick={() => (status[id] ? change(id) : setConsent(id))}
                  className="flex min-h-[76px] w-full items-center gap-3 py-3 text-left"
                >
                  <span
                    className="grid size-10 shrink-0 place-items-center rounded-2xl text-white"
                    style={{ backgroundColor: color }}
                  >
                    <Icon size={21} />
                  </span>
                  <span className="mr-auto text-sm font-semibold">
                    {name}
                    <span className={'mt-1 block text-xs font-normal ' + secondary}>
                      {status[id] ? (status.connected ? 'Active' : 'Waiting for access') : 'Off'} ·{' '}
                      {id === 'reels' ? status.reelsCount : status.shortsCount} today
                    </span>
                  </span>
                  <Toggle on={status[id]} />
                </button>
              ))}
              <button
                type="button"
                role="switch"
                aria-checked={status.banner}
                aria-label="Floating confirmation"
                onClick={() => change('banner')}
                className="flex w-full items-center gap-3 pt-4 text-left"
              >
                <span className="mr-auto text-sm font-semibold">
                  Floating confirmation
                  <span className={'mt-1 block text-xs font-normal ' + secondary}>
                    Show a brief message after Back.
                  </span>
                </span>
                <Toggle on={status.banner} />
              </button>
            </div>
          </Card>
          {problem && <Card role="alert">{problem}</Card>}
          <Card>
            <h2 className="flex items-center gap-2 font-semibold">
              <LockKeyhole size={16} />
              Android accessibility
            </h2>
            <p className={'mb-3 mt-2 text-sm leading-relaxed ' + secondary}>
              {status.connected
                ? active
                  ? 'Connected. Try opening a selected feed. If it stays open, this app version may use different controls.'
                  : 'Connected but idle. Turn the service off in Android to revoke access.'
                : selected
                  ? 'In Accessibility, find Life OS · Feed blocker under installed services and turn it on. Return here to check the status.'
                  : 'Choose a feed above to start setup. Preferences and daily counts stay on this phone.'}
            </p>
            {(selected || status.connected) && (
              <Button
                variant={status.connected ? 'secondary' : 'primary'}
                className="w-full"
                onClick={access}
              >
                {status.connected ? 'Manage access' : 'Open Accessibility'}
              </Button>
            )}
            <details className="mt-2 text-sm">
              <summary className="flex min-h-11 cursor-pointer items-center gap-2 font-medium">
                <EyeOff size={16} />
                Privacy &amp; troubleshooting
              </summary>
              <p className={'leading-relaxed ' + secondary}>
                Life OS checks visible control IDs, selection and layout only in the chosen apps. It does not
                read message text or send screens to JARVIS. Blocking stays on when Life OS closes. Turn off
                both switches to pause it.
              </p>
              <p className={'mt-3 leading-relaxed ' + secondary}>
                Counts reset at local midnight and track Back requests. A clip may flash briefly. Previews,
                browser videos and other app versions can get through. If a regular screen closes, switch off
                that feed.
              </p>
            </details>
          </Card>
        </>
      )}
      <Modal
        open={!!consent}
        title={'Block ' + feeds.find((f) => f.id === consent)?.name + '?'}
        onClose={() => setConsent(null)}
        placement="sheet"
      >
        <div className="space-y-4 text-sm leading-relaxed">
          <p>
            Android Accessibility lets Life OS inspect screen controls and act on your behalf, even while Life
            OS is closed.
          </p>
          <p>
            For the feeds you choose, it checks visible control IDs and layout, then presses Back when it
            recognises a viewer. It saves only preferences and daily counts on this phone. No screenshots or
            message text are collected.
          </p>
          <p>You can stop blocking here or revoke access in Android Settings at any time.</p>
          <Button className="w-full" onClick={() => consent && change(consent)}>
            {status?.connected ? 'Agree and enable' : 'Agree and open Accessibility'}
          </Button>
          <Button variant="secondary" className="w-full" onClick={() => setConsent(null)}>
            Cancel
          </Button>
        </div>
      </Modal>
    </div>
  );
}
