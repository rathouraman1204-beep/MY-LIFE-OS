import { useEffect, useState } from 'react';
import { Fingerprint, ShieldCheck, Smartphone, RefreshCw } from 'lucide-react';
import { Button, Card, Input, Field } from '@/components/ui';
import { useSyncStore } from '@/stores/useSyncStore';
import { getSupabaseClient } from '@/sync/supabaseClient';
import { cloud } from '@/sync/cloud';
import { usePreferences } from '@/db/hooks';
import { PhoneServices } from './PhoneServices';

export function OwnerLogin() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const { refreshSessionAndSubscribe, errorMessage } = useSyncStore();
  async function login(key: boolean) {
    if (busy) return;
    setBusy(true);
    setMessage('');
    try {
      const client = getSupabaseClient();
      if (!client) throw Error('Cloud is not configured.');
      const { error } = key
        ? await client.auth.signInWithPasskey()
        : await client.auth.signInWithPassword({ email: email.trim(), password });
      if (error)
        throw Error(
          key
            ? 'Passkey unavailable. Use your email and password.'
            : 'Check your email and password and try again.',
        );
      setPassword('');
      await refreshSessionAndSubscribe();
    } catch (err) {
      setMessage(err instanceof Error ? err.message : 'Please try again.');
    } finally {
      setBusy(false);
    }
  }
  return (
    <main className="owner-entry">
      <Card>
        <ShieldCheck size={32} className="text-[var(--accent)]" />
        <h1>Welcome back</h1>
        <p>Sign in to your private workspace.</p>
        <form
          className="space-y-4 mt-6"
          onSubmit={(e) => {
            e.preventDefault();
            void login(false);
          }}
        >
          <Field label="Email">
            <Input
              type="email"
              autoComplete="username webauthn"
              required
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
          </Field>
          <Field label="Password">
            <Input
              required
              type="password"
              autoComplete="current-password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
          </Field>
          <Button type="submit" className="w-full" disabled={busy}>
            {busy ? 'Checking…' : 'Sign in'}
          </Button>
          {window.PublicKeyCredential && (
            <Button
              type="button"
              variant="secondary"
              className="w-full"
              disabled={busy}
              onClick={() => void login(true)}
            >
              <Fingerprint size={18} /> Use a passkey
            </Button>
          )}
          {(message || errorMessage) && <p role="alert">{message || errorMessage}</p>}
        </form>
      </Card>
    </main>
  );
}

interface Session {
  id: string;
  isCurrent: boolean;
  last_seen_at: string;
  user_devices: { device_name: string } | null;
}
export default function CloudSyncPage() {
  const { userEmail, userId, status, pendingCount, syncNow, errorMessage, installPrompt, triggerInstall } =
    useSyncStore();
  const prefs = usePreferences();
  const client = getSupabaseClient();
  const [sessions, setSessions] = useState<Session[]>([]);
  const [feedback, setFeedback] = useState('');
  const [busy, setBusy] = useState(false);
  async function list() {
    setSessions(await cloud<Session[]>('/auth/sessions'));
  }
  useEffect(() => {
    if (userId) void list().catch(() => setFeedback('Could not refresh signed-in devices.'));
  }, [userId]);
  async function run(action: () => Promise<unknown>, message = '') {
    if (busy) return;
    setBusy(true);
    setFeedback('');
    try {
      await action();
      setFeedback(message);
    } catch (err) {
      setFeedback(err instanceof Error ? err.message : 'Please try again.');
    } finally {
      setBusy(false);
    }
  }
  return (
    <div className="max-w-4xl space-y-5 mb-5">
      <Card>
        <div className="flex items-center gap-3">
          <ShieldCheck size={21} />
          <div className="min-w-0">
            <h2 className="font-bold">
              {userId ? prefs.profileName + ' · Private account' : 'Local workspace'}
            </h2>
            <p className="break-all text-sm text-[var(--text-secondary)]">
              {userEmail ?? 'Saved in this browser. Back up your data before changing devices.'}
            </p>
          </div>
        </div>
        {client && userId && (
          <>
            <div className="device-row">
              <span>
                {status === 'synced' ? 'Synced' : status} · {pendingCount} pending
              </span>
              <Button
                size="sm"
                variant="secondary"
                disabled={status === 'syncing'}
                onClick={() => void syncNow(true)}
              >
                <RefreshCw size={15} />
                Sync now
              </Button>
            </div>
            {errorMessage && <p role="alert">{errorMessage}</p>}
            <details
              className="device-section"
              onToggle={(e) => {
                if (e.currentTarget.open) void run(list);
              }}
            >
              <summary>Devices & security</summary>
              {sessions.map((s) => (
                <div className="device-row" key={s.id}>
                  <Smartphone size={16} />
                  <span className="mr-auto">
                    {s.user_devices?.device_name ?? 'Browser'}
                    {s.isCurrent ? ' · This device' : ''}
                    <small>{new Date(s.last_seen_at).toLocaleString()}</small>
                  </span>
                  {!s.isCurrent && (
                    <Button
                      size="sm"
                      disabled={busy}
                      variant="secondary"
                      onClick={() =>
                        void run(async () => {
                          await cloud('/auth/sessions/' + s.id, undefined, 'DELETE');
                          await list();
                        })
                      }
                    >
                      Revoke access
                    </Button>
                  )}
                </div>
              ))}
              <div className="flex flex-wrap gap-2 mt-3">
                {window.PublicKeyCredential && (
                  <Button
                    size="sm"
                    variant="secondary"
                    disabled={busy}
                    onClick={() =>
                      void run(async () => {
                        const { error } = await client.auth.registerPasskey();
                        if (error)
                          throw Error(
                            'Could not register a passkey. Check your device and Supabase passkey settings.',
                          );
                      }, 'Passkey registered.')
                    }
                  >
                    <Fingerprint size={15} />
                    Add passkey
                  </Button>
                )}
                <Button
                  size="sm"
                  variant="secondary"
                  disabled={busy}
                  onClick={() =>
                    void run(async () => {
                      const { error } = await client.auth.signOut({ scope: 'local' });
                      if (error) throw error;
                    })
                  }
                >
                  Sign out here
                </Button>
                <Button
                  size="sm"
                  variant="secondary"
                  disabled={busy}
                  onClick={() => {
                    if (confirm('Sign out on all your devices?'))
                      void run(async () => {
                        await cloud('/auth/logout-all', {});
                        await client.auth.signOut({ scope: 'local' });
                        location.reload();
                      });
                  }}
                >
                  Sign out everywhere
                </Button>
              </div>
            </details>
            {feedback && (
              <p role="status" className="text-sm mt-2">
                {feedback}
              </p>
            )}
          </>
        )}
        {installPrompt && (
          <Button className="mt-4" size="sm" onClick={() => void triggerInstall()}>
            Install on this device
          </Button>
        )}
      </Card>
      <PhoneServices />
    </div>
  );
}
