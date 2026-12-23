import { useEffect, useState, type ReactNode } from 'react';
import {
  ArrowLeft,
  Check,
  Clapperboard,
  Globe,
  Ghost,
  LockKeyhole,
  TextSearch,
  X,
  RefreshCw,
  ShieldCheck,
  Smartphone,
  Youtube,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import { Button, Card, Modal, Field, Input, Textarea, Select } from '@/components/ui';
import { androidCommand } from '@/lib/androidTimers';

import ProtectionHealth, { type Health } from './ProtectionHealth';

const targets = {
  reels: 'Instagram Reels',
  shorts: 'YouTube Shorts',
  spotlight: 'Spotlight',
  stories: 'Stories',
  discover: 'Discover',
  snap: 'All of Snapchat',
  web: 'Website protection',
};
type Target = keyof typeof targets;
type SwitchKey = Target | 'banner' | 'temporary' | 'adult' | 'safe';
type Options = Record<SwitchKey, boolean> & {
  message: string;
  mode: string;
  start: string;
  end: string;
  cooldown: number;
  minutes: number;
  allow: string;
  deny: string;
  keywords: string;
  keywordEnabled: boolean;
  partialKeywords: boolean;
};
type Status = Options &
  Record<`${Target}Count`, number> & {
    total: number;
    connected: boolean;
    health?: Health;
    active: boolean;
    domains: number;
    failed: boolean;
    barSeen: boolean;
    browserCheck?: string;
    browserProbe?: boolean;
    snapDetail?: string;
    snapPhase?: 'running' | 'complete' | 'interrupted';
    snapAt?: number;
    snapResult: string;
    probe: boolean;
    issue: string;
    cooldownLeft: number;
    accessLeft: number;
  };
const keys = Object.keys(targets) as Target[];
const small = 'text-xs leading-relaxed text-[var(--text-secondary)]';
const snapLabels: Record<string, string> = {
  unchecked: 'No check yet',
  waiting: 'Waiting for Snapchat',
  essential: 'Camera or messaging',
  unknown: 'Layout not recognised',
  spotlight: 'Spotlight',
  stories: 'Stories',
  discover: 'Discover',
};
function read(action = 'feed_status', value = ''): Status | null {
  try {
    const data = JSON.parse(androidCommand(action, value));
    if (typeof data?.connected === 'boolean' && keys.every((k) => typeof data[k] === 'boolean')) return data;
  } catch {
    /* Retry in the UI. */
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

function Row({
  label,
  on,
  change,
  icon,
  children,
  disabled = false,
}: {
  label: string;
  on: boolean;
  change: () => void;
  icon?: ReactNode;
  children?: ReactNode;
  disabled?: boolean;
}) {
  return (
    <button
      role="switch"
      aria-checked={on}
      aria-label={label}
      onClick={change}
      type="button"
      disabled={disabled}
      className="flex min-h-[60px] w-full items-center gap-3 py-3 text-left disabled:opacity-55"
    >
      {icon}
      <span className="mr-auto text-sm font-semibold">
        {label}
        {children && <span className={'mt-0.5 block font-normal ' + small}>{children}</span>}
      </span>
      <Toggle on={on} />
    </button>
  );
}

function Editor({ state, save }: { state: Status; save: (patch: Partial<Options>) => boolean }) {
  const [settings, set] = useState({
    mode: state.mode,
    start: state.start,
    end: state.end,
    message: state.message,
    minutes: String(state.minutes),
    cooldown: String(state.cooldown),
    temporary: state.temporary,
    banner: state.banner,
  });
  const [notice, notify] = useState('');
  const patch = (value: Partial<typeof settings>) => {
    set({ ...settings, ...value });
    notify('');
  };
  return (
    <form
      className="space-y-4"
      onSubmit={(e) => {
        e.preventDefault();
        if (settings.mode === 'schedule' && settings.start === settings.end) {
          notify('Choose different start and end times.');
          return;
        }
        const valid = save({
          ...settings,
          minutes: Number(settings.minutes),
          cooldown: Number(settings.cooldown),
        });
        notify(valid ? 'Rules saved on this phone.' : 'Check the times and durations, then try again.');
      }}
    >
      <Card className="space-y-3">
        <Field label="Protect selected apps and sites">
          <Select value={settings.mode} onChange={(e) => patch({ mode: e.target.value })}>
            <option value="always">All day</option>
            <option value="focus">During Focus</option>
            <option value="schedule">Daily schedule</option>
          </Select>
        </Field>
        {settings.mode === 'focus' && (
          <p className={small}>Active while your focus timer or stopwatch runs. Pauses during breaks.</p>
        )}
        {settings.mode === 'schedule' && (
          <>
            <div className="grid grid-cols-2 gap-3">
              {(['start', 'end'] as const).map((k) => (
                <Field key={k} label={k === 'start' ? 'From' : 'Until'}>
                  <Input
                    type="time"
                    required
                    value={settings[k]}
                    onChange={(e) => patch({ [k]: e.target.value })}
                  />
                </Field>
              ))}
            </div>
            <p className={small}>
              Phone time · {settings.end < settings.start ? 'Ends the following day' : 'Repeats every day'}
            </p>
          </>
        )}
      </Card>
      <Card>
        <Row
          label="Show protection panel"
          on={settings.banner}
          change={() => patch({ banner: !settings.banner })}
        >
          After leaving a blocked screen
        </Row>
        <Field label="Your message" hint="Leave blank to hide. Save before previewing.">
          <Textarea
            value={settings.message}
            maxLength={140}
            onChange={(e) => patch({ message: e.target.value })}
          />
        </Field>
        <Row
          label="Temporary access"
          on={settings.temporary}
          change={() => patch({ temporary: !settings.temporary, banner: true })}
        >
          Allow one section or exact site. Saving settings ends any active pass.
        </Row>
        {settings.temporary && (
          <>
            {!settings.banner && (
              <p className={small}>Switch on the panel to use temporary access outside the reader.</p>
            )}
            <div className="grid grid-cols-2 gap-3">
              <Field label="Access (min)">
                <Input
                  required
                  type="number"
                  min="1"
                  max="30"
                  value={settings.minutes}
                  onChange={(e) => patch({ minutes: e.target.value })}
                />
              </Field>
              <Field label="Cooldown (min)">
                <Input
                  required
                  type="number"
                  min="1"
                  max="1440"
                  value={settings.cooldown}
                  onChange={(e) => patch({ cooldown: e.target.value })}
                />
              </Field>
            </div>
            <p className={'mt-2 ' + small}>
              The cooldown starts after access expires and applies to every rule.
            </p>
          </>
        )}
        <Button type="submit" className="mt-4 w-full">
          Save rules
        </Button>
        {notice && (
          <p className="mt-2 text-sm" role="status">
            {notice}
          </p>
        )}
      </Card>
    </form>
  );
}

// Native matching repeats this validation so older clients cannot save an invalid rule.
const keywordKey = (value: string) =>
  value.normalize('NFKC').toLowerCase().replace(/\p{Cf}/gu, '').replace(/[^\p{L}\p{M}\p{N}]+/gu, ' ').trim();

function Keywords({ state, save }: { state: Status; save: (patch: Partial<Options>) => boolean }) {
  const [draft, setDraft] = useState('');
  const [notice, notify] = useState('');
  const terms = state.keywords.split('\n').filter(Boolean);
  function update(patch: Partial<Options>, message: string) {
    const saved = save(patch);
    notify(saved ? message : 'Could not save keywords. Try again.');
    return saved;
  }
  function add() {
    const text = draft.trim();
    const key = keywordKey(text);
    if (!/[\p{L}\p{N}]/u.test(key)) return notify('Use at least one letter or number.');
    if (text.length > 64) return notify('Use 64 characters or fewer.');
    if (terms.some((term) => keywordKey(term) === key)) return notify('This keyword is already on your list.');
    if (terms.length >= 100) return notify('Remove a keyword before adding another.');
    const patch = { keywords: [...terms, text].join('\n'), keywordEnabled: !terms.length || state.keywordEnabled };
    if (update(patch, 'Keyword saved on this phone.')) setDraft('');
  }
  return (
    <Card className="space-y-3">
      <div className="flex items-center gap-2">
        <TextSearch size={18} className="shrink-0 text-[var(--accent)]" />
        <h2 className="mr-auto font-semibold">Blocked keywords</h2>
        <span className={'tabular-nums ' + small}>{terms.length} / 100</span>
      </div>
      <p className={small}>
        Add a word or phrase to block matching web addresses and submitted searches. The reader checks
        before opening. Other browsers need a visible URL. Always allow exceptions win.
      </p>
      {!state.web && <p className="text-sm">Turn on Website protection above to apply these rules.</p>}
      <form
        className="flex items-center gap-2"
        onSubmit={(event) => {
          event.preventDefault();
          add();
        }}
      >
        <input
          aria-label="Word or phrase"
          className="h-11 min-w-0 flex-1 rounded-2xl border border-[var(--border-strong)] bg-[var(--bg-elevated)] px-3 text-base focus-visible:outline-[var(--accent)]"
          placeholder="Word or phrase"
          autoComplete="off"
          autoCapitalize="none"
          autoCorrect="off"
          spellCheck={false}
          enterKeyHint="done"
          value={draft}
          onChange={(event) => {
            setDraft(event.target.value);
            notify('');
          }}
        />
        <Button type="submit" disabled={!draft.trim()}>Add</Button>
      </form>
      {notice && <p className={small} role="status">{notice}</p>}
      {terms.length > 0 && (
        <>
          <ul className="flex max-h-52 flex-wrap gap-2 overflow-y-auto" aria-label="Saved keywords">
            {terms.map((term, i) => (
              <li key={term} className="max-w-full">
                <button
                  type="button"
                  aria-label={'Remove ' + term}
                  className="flex min-h-11 max-w-full items-center gap-2 rounded-2xl border border-[var(--border-strong)] bg-[var(--bg-elevated)] px-3 text-sm"
                  onClick={() => update({ keywords: terms.filter((_, n) => n !== i).join('\n') }, 'Keyword removed.')}
                >
                  <span className="break-all">{term}</span>
                  <X size={15} className="shrink-0" />
                </button>
              </li>
            ))}
          </ul>
          <div className="divide-y divide-[var(--border-subtle)]">
            <Row
              label="Keyword blocking"
              on={state.keywordEnabled}
              change={() => update({ keywordEnabled: !state.keywordEnabled }, state.keywordEnabled ? 'Keywords paused.' : 'Keywords enabled.')}
            >
              {state.keywordEnabled ? 'Follows your protection schedule.' : 'Paused. Your list stays saved.'}
            </Row>
            <Row
              label="Match inside words"
              on={state.partialKeywords}
              change={() => update({ partialKeywords: !state.partialKeywords }, 'Matching preference saved.')}
            >
              {state.partialKeywords ? '“game” also matches “games”.' : 'Only whole words and phrases match.'}
            </Row>
          </div>
        </>
      )}
      <p className={small}>One entry at a time. Capitalisation is ignored. Your list stays on this phone.</p>
    </Card>
  );
}

function Lists({ state, save }: { state: Status; save: (patch: Partial<Options>) => boolean }) {
  const [allow, setAllow] = useState(state.allow),
    [deny, setDeny] = useState(state.deny);
  const [notice, notify] = useState('');
  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">Your domain lists</h2>
      <p className={small}>
        One domain per line, up to 200 per list. Subdomains follow the same rule. Exceptions always win,
        including for health and education sites.
      </p>
      <Field label="Always allow">
        <Textarea
          autoComplete="off"
          spellCheck={false}
          autoCapitalize="none"
          value={allow}
          placeholder="health.example.org"
          onChange={(e) => {
            setAllow(e.target.value);
            notify('');
          }}
        />
      </Field>
      <Field label="Block">
        <Textarea
          autoComplete="off"
          spellCheck={false}
          autoCapitalize="none"
          value={deny}
          placeholder="example.com"
          onChange={(e) => {
            setDeny(e.target.value);
            notify('');
          }}
        />
      </Field>
      <Button
        className="w-full"
        onClick={() =>
          notify(
            save({ allow, deny })
              ? 'Lists saved on this phone.'
              : 'Check each domain. Leave out https://, paths and wildcards.',
          )
        }
      >
        Save lists
      </Button>
      {notice && (
        <p className="text-sm" role="status">
          {notice}
        </p>
      )}
    </Card>
  );
}

export default function FeedBlockerPage() {
  const [status, setStatus] = useState<Status | null>(() => read());
  const [tab, setTab] = useState('Apps');
  const [healthOpen, setHealthOpen] = useState(false);
  function healthAction(action: string, value = '') {
    const next = read(action, value);
    if (!next) return false;
    setStatus(next);
    return true;
  }
  function showHealth(open: boolean) {
    setHealthOpen(open);
    window.scrollTo(0, 0);
  }
  const [consent, confirm] = useState<Target | 'probe' | null>(null);
  const [problem, report] = useState('');
  function refresh() {
    setStatus(read());
    report('');
  }
  useEffect(() => {
    let retry: number | undefined;
    const resume = () => {
      if (document.hidden) return;
      refresh();
      clearTimeout(retry);
      retry = window.setTimeout(refresh, 1200);
    };
    window.addEventListener('lifeos-android', resume);
    document.addEventListener('visibilitychange', resume);
    const check = window.setInterval(() => {
      if (!document.hidden) setStatus(read());
    }, 60000);
    return () => {
      clearInterval(check);
      clearTimeout(retry);
      window.removeEventListener('lifeos-android', resume);
      document.removeEventListener('visibilitychange', resume);
    };
  }, []);
  function launch(action: string) {
    if (!androidCommand(action)) report('Android could not open this action. Refresh and try again.');
  }
  function save(patch: Partial<Options>) {
    if (!status) return false;
    const { message, mode, start, end, allow, deny, adult, safe, minutes, cooldown, banner, temporary } =
      status;
    const flags = Object.fromEntries(keys.map((k) => [k, status[k]]));
    const next = read(
      'feed_config',
      JSON.stringify({
        ...flags,
        keywords: status.keywords,
        keywordEnabled: status.keywordEnabled,
        partialKeywords: status.partialKeywords,
        message,
        mode,
        start,
        end,
        allow,
        deny,
        adult,
        safe,
        minutes,
        cooldown,
        banner,
        temporary,
        ...patch,
      }),
    );
    if (!next) {
      report('Could not save changes. Check your entries and try again.');
      return false;
    }
    setStatus(next);
    report('');
    return true;
  }
  function agree() {
    if (!consent || !status) return;
    if (consent === 'probe') {
      const data = read('snap_probe');
      if (data?.probe) setStatus(data);
      else report('Check Accessibility access and try again.');
    } else if (save({ [consent]: true }) && !status.connected) launch('feed_access');
    confirm(null);
  }
  const selected = status && keys.some((k) => status[k]);
  const connected = !!status?.connected && status.health?.access !== false;
  const unavailable = status?.health?.unavailable || (status?.web && status.adult && status.failed);
  const active = connected && !unavailable && status?.active && selected;
  const row = (key: Target, icon?: ReactNode, detail?: string) => {
    if (!status) return null;
    const paused = status.snap && ['spotlight', 'stories', 'discover'].includes(key);
    return (
      <Row
        key={key}
        label={targets[key]}
        icon={icon}
        on={status[key]}
        change={() => (status[key] ? save({ [key]: false }) : confirm(key))}
      >
        {paused ? 'Covered by full app block' : detail || (status[key] ? 'On' : 'Off')} ·{' '}
        {status[`${key}Count`]} today
      </Row>
    );
  };
  return (
    <div className="mx-auto max-w-xl space-y-4">
      {healthOpen && status?.health && (
        <ProtectionHealth
          health={status.health}
          selected={!!selected}
          connected={connected}
          run={healthAction}
          close={() => showHealth(false)}
        />
      )}
      <div className="space-y-4" hidden={healthOpen && !!status?.health}>
        <div className="flex items-center gap-3">
          <Link
            to="/system/settings"
            aria-label="Back to settings"
            className="grid size-11 shrink-0 place-items-center rounded-full border border-[var(--border-strong)] bg-[var(--bg-surface)]"
          >
            <ArrowLeft size={19} />
          </Link>
          <h1 className="mr-auto text-2xl font-bold tracking-tight">Protection</h1>
          <Button variant="secondary" aria-label="Refresh protection status" onClick={refresh}>
            <RefreshCw size={16} />
          </Button>
        </div>
        {!status ? (
          <Card role="alert">Couldn’t read protection status. Tap refresh to retry.</Card>
        ) : (
          <>
            <Card className="relative isolate overflow-hidden">
              <div
                aria-hidden="true"
                className="pointer-events-none absolute -right-7 top-1/2 -z-10 grid size-48 -translate-y-1/2 place-items-center rounded-full text-[var(--accent)]"
                style={{
                  background:
                    'radial-gradient(circle,color-mix(in srgb,var(--accent) 26%,transparent),transparent 71%)',
                }}
              >
                {[86, 124, 164].map((d, i) => (
                  <span
                    key={d}
                    className="absolute rounded-full border border-current"
                    style={{ width: d, height: d, opacity: 0.38 - i * 0.11 }}
                  />
                ))}
                <ShieldCheck size={42} strokeWidth={1.5} />
              </div>
              <div className="flex items-center gap-2 text-sm font-semibold" role="status">
                <span
                  className="size-2 rounded-full"
                  style={{ background: active ? '#22bc8a' : selected ? '#eba138' : 'var(--text-muted)' }}
                />
                {!selected
                  ? 'Blocking off'
                  : unavailable
                    ? 'Protection limited'
                    : !connected
                      ? status.health?.access
                        ? 'Disconnected'
                        : 'Access needed'
                      : !status.active
                        ? 'Waiting for ' + (status.mode === 'focus' ? 'Focus' : 'schedule')
                        : 'Blocking active'}
              </div>
              <div className="mt-3 text-4xl font-semibold tabular-nums tracking-tight">{status.total}</div>
              <p className={small}>Blocked today</p>
              <Button className="mt-3" size="sm" variant="secondary" onClick={() => launch('feed_preview')}>
                <Smartphone size={15} />
                Preview panel
              </Button>
              {status.cooldownLeft > 0 && (
                <p className={'mt-2 ' + small}>
                  {status.accessLeft ? 'Access ends in ' + status.accessLeft + ' min · ' : ''}Next pass in{' '}
                  {status.cooldownLeft} min
                </p>
              )}
            </Card>
            {status.health && (
              <Card>
                <button
                  className="flex min-h-12 w-full items-center gap-3 text-left"
                  type="button"
                  onClick={() => showHealth(true)}
                >
                  <ShieldCheck size={21} className="shrink-0 text-[var(--accent)]" />
                  <span className="mr-auto">
                    <span className="block text-sm font-semibold">Protection health</span>
                    <span className={small}>
                      {!connected
                        ? status.health.access
                          ? 'Disconnected · Review connection'
                          : 'Setup & diagnostics'
                        : status.health.running && status.health.monitor
                          ? 'Background monitor running'
                          : status.health.monitor
                            ? 'Check background monitor'
                            : 'Set up background monitoring'}
                    </span>
                  </span>
                  <ArrowLeft className="rotate-180" size={17} />
                </button>
              </Card>
            )}
            {selected && status.health?.accessState === 'Revoked' && (
              <Card role="alert">
                <h2 className="font-semibold">Android Accessibility is off</h2>
                <p className={'my-3 ' + small}>
                  {status.health.accessOffAt
                    ? 'Last seen off ' + new Date(status.health.accessOffAt).toLocaleString() + '. '
                    : ''}
                  Your rules are saved. To resume, turn on Life OS · Feed blocker in Android Accessibility.
                  Then check the background monitor in Protection health.
                </p>
                <Button className="w-full" onClick={() => launch('feed_access')}>
                  Open Accessibility
                </Button>
              </Card>
            )}
            {selected && !connected && !status.health && (
              <Card>
                <p className="mb-3 text-sm">
                  Enable Life OS · Feed blocker under Android Accessibility, then return here.
                </p>
                <Button onClick={() => launch('feed_access')}>Open Accessibility</Button>
              </Card>
            )}
            {(problem || status.issue) && <Card role="alert">{problem || status.issue}</Card>}
            <div className="segmented grid w-full grid-cols-3">
              {['Apps', 'Websites', 'Rules'].map((name) => (
                <button
                  key={name}
                  type="button"
                  className="min-h-11 flex-1 rounded-full px-2 text-sm font-semibold aria-pressed:bg-[var(--bg-elevated)]"
                  aria-pressed={tab === name}
                  onClick={() => setTab(name)}
                >
                  {name}
                </button>
              ))}
            </div>
            <div hidden={tab !== 'Apps'} className="space-y-4">
              <Card className="divide-y divide-[var(--border-subtle)]">
                {row(
                  'reels',
                  <span className="grid size-10 shrink-0 place-items-center rounded-2xl bg-[#bf2e66] text-white">
                    <Clapperboard size={20} />
                  </span>,
                )}
                {row(
                  'shorts',
                  <span className="grid size-10 shrink-0 place-items-center rounded-2xl bg-[#ce3535] text-white">
                    <Youtube size={20} />
                  </span>,
                )}
              </Card>
              <Card>
                <h2 className="flex items-center gap-2 font-semibold">
                  <Ghost size={19} />
                  Snapchat
                </h2>
                <p className={'mt-2 ' + small}>
                  Section detection is experimental. Unrecognised screens stay open to protect chat and camera
                  access.
                </p>
                <div className="divide-y divide-[var(--border-subtle)]">
                  {row('spotlight', undefined, 'Short videos')}
                  {row('stories')}
                  {row('discover')}
                  {row('snap', undefined, 'Includes chats and camera')}
                </div>
                <Button
                  variant="secondary"
                  className="w-full"
                  onClick={() => (status.connected ? confirm('probe') : launch('feed_access'))}
                >
                  Check Snapchat layout
                </Button>
                <div className={'mt-3 space-y-1 ' + small} role="status">
                  {status.probe && <p>Check running · Visit one Snapchat section, then return here.</p>}
                  {status.snapPhase === 'interrupted' && (
                    <p className="font-semibold text-[var(--text-primary)]">
                      Check interrupted. Review Protection health and start a new check.
                    </p>
                  )}
                  {status.snapPhase === 'complete' && <p>60-second check finished.</p>}
                  <p>
                    Last result ·{' '}
                    {status.snapResult === 'waiting' && !status.probe
                      ? 'No section detected'
                      : snapLabels[status.snapResult] || 'Unknown'}
                  </p>
                  {status.snapDetail && <p>{status.snapDetail}</p>}
                  {!!status.snapAt && <p>Started {new Date(status.snapAt).toLocaleString()}</p>}
                </div>
              </Card>
            </div>
            <div hidden={tab !== 'Websites'} className="space-y-4">
              <Card>
                <h2 className="flex items-center gap-2 font-semibold">
                  <Globe size={18} />
                  Local website filter
                </h2>
                {row('web', undefined, 'Supported address bars')}
                <p className={small}>
                  Checks visible address bars in Chrome, Brave, Edge, Firefox, Samsung Internet and compatible
                  Vivo Browser versions. Private tabs may hide URLs. Embedded browsers and hidden bars can get
                  through. Pages can load before Android goes back.
                </p>
                <Row label="Adult websites" on={status.adult} change={() => save({ adult: !status.adult })}>
                  {!status.web
                    ? 'Starts with website protection'
                    : status.failed
                      ? 'List unavailable · switch off and on to retry'
                      : status.domains
                        ? status.domains.toLocaleString() + ' bundled domains'
                        : 'Loading local list…'}
                </Row>
                <Row label="Strict SafeSearch" on={status.safe} change={() => save({ safe: !status.safe })}>
                  Block recognised Google, Bing and DuckDuckGo search URLs without a strict flag. Requires a
                  visible search URL.
                </Row>
                {status.web && (
                  <>
                    <Button className="w-full" onClick={() => launch('protected_reader')}>
                      Open protected reader
                    </Button>
                    <p className={'mt-2 ' + small}>
                      Checks HTTPS destinations before opening links. Scripts are off. Searches you submit go
                      to DuckDuckGo. Your schedule applies here too.
                    </p>
                    <div className="mt-4 space-y-2 border-t border-[var(--border-subtle)] pt-4">
                      <Button
                        variant="secondary"
                        className="w-full"
                        disabled={!connected}
                        onClick={() => {
                          if (!healthAction('browser_probe'))
                            report('Could not start the check. Review Protection health.');
                        }}
                      >
                        Check browser
                      </Button>
                      <p className={small} role="status">
                        {!connected
                          ? 'Connect Accessibility to test external browsers.'
                          : status.browserCheck ||
                            (status.barSeen
                              ? 'An address was readable earlier.'
                              : 'Test address detection for 60 seconds.')}
                      </p>
                      {status.browserProbe && (
                        <p className={small}>
                          Open example.org in your browser, close the keyboard, then return here. Only the
                          detection result stays in memory. No website is added to your lists.
                        </p>
                      )}
                    </div>
                  </>
                )}
              </Card>
              {typeof status.keywords === 'string' && <Keywords state={status} save={save} />}
              <Lists state={status} save={save} />
              <p className={small}>
                Bundled oisd NSFW Small list · Stephan van Ruth · GPLv3. This offline snapshot updates with
                the app.
              </p>
            </div>
            <div hidden={tab !== 'Rules'}>
              <Editor state={status} save={save} />
            </div>
            <Card>
              <h2 className="flex items-center gap-2 font-semibold">
                <LockKeyhole size={16} />
                On this phone
              </h2>
              <p className={'my-3 ' + small}>
                Protection works even after you leave Life OS. Settings and daily counts stay here. No
                screenshots, page contents or browsing history go to JARVIS or cloud sync. Android can stop
                the service if battery restrictions apply.
              </p>
              <Button className="w-full" variant="secondary" onClick={() => launch('feed_access')}>
                {status.connected ? 'Manage access' : 'Accessibility settings'}
              </Button>
            </Card>
          </>
        )}
      </div>
      <Modal
        open={!!consent}
        title={
          consent === 'probe'
            ? 'Check Snapchat for 60 seconds?'
            : consent === 'web'
              ? 'Enable website protection?'
              : 'Block ' + (consent ? targets[consent] : '') + '?'
        }
        onClose={() => confirm(null)}
        placement="sheet"
      >
        <div className="space-y-4 text-sm leading-relaxed">
          <p>
            Android Accessibility allows Life OS to inspect screen controls and act while other apps are open.
          </p>
          <p>
            {consent === 'web'
              ? 'Life OS checks visible browser addresses after navigation. It checks domains, enabled keyword rules and SafeSearch flags locally. It requests Back on a match. Addresses and searches are never logged by the blocker.'
              : consent === 'probe'
                ? 'Open one Snapchat section, then return here. Life OS checks visible controls for one minute. Only the latest check’s time, status, section and control statistics are saved on this phone. Starting a new check replaces it. Your existing rules still apply.'
                : consent === 'snap'
                  ? 'Opening Snapchat will send you Home. This also blocks messaging and camera access.'
                  : 'Life OS checks visible control IDs, layout and selected navigation labels for the chosen app and presses Back when a blocked section is recognised.'}
          </p>
          <p>No screenshots or chat text are collected. Revoke access in Android Settings at any time.</p>
          <Button className="w-full" onClick={agree}>
            {consent === 'probe'
              ? 'Start check'
              : status?.connected
                ? 'Agree and enable'
                : 'Agree and open Accessibility'}
          </Button>
          <Button variant="secondary" className="w-full" onClick={() => confirm(null)}>
            Cancel
          </Button>
        </div>
      </Modal>
    </div>
  );
}
