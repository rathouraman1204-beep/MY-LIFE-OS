import React, { useState } from 'react';
import {
  CheckCircle2,
  Cloud,
  CloudOff,
  Copy,
  Download,
  LogOut,
  RefreshCw,
  Smartphone,
  WifiOff,
} from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  Field,
  Input,
  PageHeader,
} from '@/components/ui';
import { useAppStore } from '@/stores/useAppStore';
import { useSyncStore } from '@/stores/useSyncStore';
import {
  clearSupabaseConfig,
  getSupabaseClient,
  getSupabaseConfig,
  saveSupabaseConfig,
} from '@/sync/supabaseClient';
import { enqueueAllLocalRecords } from '@/sync/syncEngine';
import supabaseSetupSql from '@/sync/supabaseSetup.sql?raw';

export default function CloudSyncPage() {
  const pushToast = useAppStore((s) => s.pushToast);
  const {
    status,
    userEmail,
    lastSyncedAt,
    pendingCount,
    errorMessage,
    installPrompt,
    syncNow,
    refreshSessionAndSubscribe,
    triggerInstall,
  } = useSyncStore();

  const existingCfg = getSupabaseConfig();
  const [url, setUrl] = useState(existingCfg?.url ?? '');
  const [anonKey, setAnonKey] = useState(existingCfg?.anonKey ?? '');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [authMode, setAuthMode] = useState<'signin' | 'signup'>('signin');
  const [authLoading, setAuthLoading] = useState(false);

  const handleSaveConfig = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!url.trim() || !anonKey.trim()) return;
    saveSupabaseConfig({ url, anonKey });
    await refreshSessionAndSubscribe();
    pushToast({ title: 'Supabase connection saved', variant: 'success' });
  };

  const handleDisconnectConfig = async () => {
    const client = getSupabaseClient();
    if (client) await client.auth.signOut().catch(() => undefined);
    clearSupabaseConfig();
    setUrl('');
    setAnonKey('');
    await refreshSessionAndSubscribe();
    pushToast({ title: 'Switched back to Local-Only mode', variant: 'default' });
  };

  const handleAuth = async (e: React.FormEvent) => {
    e.preventDefault();
    const client = getSupabaseClient();
    if (!client) return;
    setAuthLoading(true);
    try {
      const res =
        authMode === 'signup'
          ? await client.auth.signUp({ email: email.trim(), password })
          : await client.auth.signInWithPassword({ email: email.trim(), password });

      if (res.error) {
        pushToast({ title: 'Authentication failed', description: res.error.message, variant: 'danger' });
        return;
      }

      if (authMode === 'signup' && !res.data.session) {
        pushToast({
          title: 'Account created — verify your email',
          description: 'Check your inbox for the confirmation link, then sign in.',
          variant: 'accent' as never,
        });
        return;
      }

      await enqueueAllLocalRecords();
      await refreshSessionAndSubscribe();
      pushToast({ title: 'Signed in to cloud sync', variant: 'success' });
    } finally {
      setAuthLoading(false);
    }
  };

  const handleSignOut = async () => {
    const client = getSupabaseClient();
    if (client) await client.auth.signOut();
    await refreshSessionAndSubscribe();
    pushToast({ title: 'Signed out of cloud sync', variant: 'default' });
  };

  const copySql = async () => {
    await navigator.clipboard.writeText(supabaseSetupSql);
    pushToast({ title: 'SQL schema copied to clipboard', variant: 'success' });
  };

  const statusBadge = () => {
    if (status === 'synced') return <Badge variant="success"><CheckCircle2 className="h-3 w-3" /> Synced</Badge>;
    if (status === 'syncing') return <Badge variant="accent"><RefreshCw className="h-3 w-3 animate-spin" /> Syncing</Badge>;
    if (status === 'offline') return <Badge variant="warning"><WifiOff className="h-3 w-3" /> Offline ({pendingCount} queued)</Badge>;
    if (status === 'error') return <Badge variant="danger">Sync Error</Badge>;
    if (status === 'signed_out') return <Badge variant="warning">Signed Out</Badge>;
    return <Badge variant="neutral"><CloudOff className="h-3 w-3" /> Local Only</Badge>;
  };

  return (
    <div>
      <PageHeader
        title="Cloud Sync & Mobile Phone Setup"
        subtitle="Use LIFE OS on your phone and PC with real-time Supabase sync and offline IndexedDB speed."
        actions={statusBadge()}
      />

      <div className="space-y-5 max-w-4xl">
        {/* Step 1: Mobile App Install (PWA) */}
        <Card>
          <CardHeader
            title="1. Install LIFE OS on Your Phone (PWA)"
            subtitle="Runs full-screen like a native app on Android & iPhone with offline support"
            action={<Smartphone className="h-4 w-4 text-[var(--accent)]" />}
          />
          <div className="space-y-3 text-xs text-[var(--text-secondary)]">
            <p>
              LIFE OS includes a Progressive Web App manifest and service worker. Once you host this app (for example, free on Vercel, Netlify, or Cloudflare Pages) or open it on your phone:
            </p>
            <ul className="list-disc pl-5 space-y-1">
              <li>
                <strong>Android (Chrome / Edge):</strong> Tap <em>Menu (⋮) → Install app</em> (or use the install button below if available).
              </li>
              <li>
                <strong>iPhone (Safari):</strong> Tap <em>Share → Add to Home Screen</em>.
              </li>
            </ul>
            {installPrompt && (
              <div className="pt-1">
                <Button size="sm" onClick={() => void triggerInstall()}>
                  <Download className="h-3.5 w-3.5" /> Install LIFE OS App on This Device
                </Button>
              </div>
            )}
          </div>
        </Card>

        {/* Step 2: Supabase SQL Setup */}
        <Card>
          <CardHeader
            title="2. One-Time Supabase Database Setup (Free Tier)"
            subtitle="Run this SQL in the SQL Editor for the project you connect below. You can rerun it to repair a sync setup error."
            action={
              <Button size="sm" variant="secondary" onClick={copySql}>
                <Copy className="h-3.5 w-3.5" /> Copy SQL
              </Button>
            }
          />
          <pre className="overflow-x-auto rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3 text-[11px] font-mono text-[var(--text-secondary)]">
            {supabaseSetupSql}
          </pre>
        </Card>

        {/* Step 3: Connect Supabase Project */}
        <Card>
          <CardHeader
            title="3. Connect Your Supabase Project"
            subtitle="Enter Project URL & Anon Key (found under Project Settings → API) or set VITE_SUPABASE_URL / VITE_SUPABASE_ANON_KEY"
            action={<Cloud className="h-4 w-4 text-[var(--accent)]" />}
          />
          <form onSubmit={handleSaveConfig} className="space-y-4">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <Field label="Supabase Project URL">
                <Input
                  required
                  type="url"
                  placeholder="https://your-project.supabase.co"
                  value={url}
                  onChange={(e) => setUrl(e.target.value)}
                />
              </Field>
              <Field label="Supabase Anon Public Key">
                <Input
                  required
                  type="password"
                  placeholder="eyJhbGciOi..."
                  value={anonKey}
                  onChange={(e) => setAnonKey(e.target.value)}
                />
              </Field>
            </div>
            <div className="flex flex-wrap gap-2">
              <Button type="submit" size="sm">
                Save Connection
              </Button>
              {existingCfg && (
                <Button type="button" size="sm" variant="ghost" onClick={handleDisconnectConfig}>
                  Disconnect & Use Local Only
                </Button>
              )}
            </div>
          </form>
        </Card>

        {/* Step 4: Sign In on Both PC & Phone */}
        {existingCfg && (
          <Card>
            <CardHeader
              title="4. Sign In (Use the Same Account on Phone & PC)"
              subtitle={
                userEmail
                  ? `Signed in as ${userEmail}`
                  : 'Create an account or sign in to start real-time sync'
              }
            />

            {userEmail ? (
              <div className="space-y-4">
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 text-xs">
                  <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                    <div className="text-[var(--text-muted)]">Sync Status</div>
                    <div className="mt-1 font-semibold capitalize">{status.replace('_', ' ')}</div>
                  </div>
                  <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                    <div className="text-[var(--text-muted)]">Pending Offline Queue</div>
                    <div className="mt-1 font-mono-num font-semibold">{pendingCount} record(s)</div>
                  </div>
                  <div className="rounded-lg bg-[var(--bg-elevated)] p-3">
                    <div className="text-[var(--text-muted)]">Last Synced</div>
                    <div className="mt-1 font-mono-num font-semibold">
                      {lastSyncedAt ? lastSyncedAt.slice(11, 19) + ' UTC' : 'Not yet'}
                    </div>
                  </div>
                </div>

                {errorMessage && (
                  <p role="alert" className="text-xs text-[var(--danger)]">{errorMessage}</p>
                )}

                <div className="flex flex-wrap gap-2">
                  <Button size="sm" disabled={status === 'syncing'} onClick={() => void syncNow(true)}>
                    <RefreshCw className="h-3.5 w-3.5" /> Sync Now (Full Two-Way)
                  </Button>
                  <Button size="sm" variant="secondary" onClick={handleSignOut}>
                    <LogOut className="h-3.5 w-3.5" /> Sign Out
                  </Button>
                </div>
              </div>
            ) : (
              <form onSubmit={handleAuth} className="space-y-4 max-w-md">
                <div className="inline-flex rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-0.5">
                  <button
                    type="button"
                    onClick={() => setAuthMode('signin')}
                    className={`rounded-md px-3 py-1 text-xs font-medium cursor-pointer ${
                      authMode === 'signin'
                        ? 'bg-[var(--bg-surface)] text-[var(--text-primary)]'
                        : 'text-[var(--text-muted)]'
                    }`}
                  >
                    Sign In
                  </button>
                  <button
                    type="button"
                    onClick={() => setAuthMode('signup')}
                    className={`rounded-md px-3 py-1 text-xs font-medium cursor-pointer ${
                      authMode === 'signup'
                        ? 'bg-[var(--bg-surface)] text-[var(--text-primary)]'
                        : 'text-[var(--text-muted)]'
                    }`}
                  >
                    Create Account
                  </button>
                </div>

                <Field label="Email">
                  <Input
                    type="email"
                    required
                    placeholder="you@example.com"
                    value={email}
                    onChange={(e) => setEmail(e.target.value)}
                  />
                </Field>
                <Field label="Password">
                  <Input
                    type="password"
                    required
                    minLength={6}
                    placeholder="Minimum 6 characters"
                    value={password}
                    onChange={(e) => setPassword(e.target.value)}
                  />
                </Field>
                <Button type="submit" disabled={authLoading}>
                  {authMode === 'signin' ? 'Sign In & Sync' : 'Create Account'}
                </Button>
              </form>
            )}
          </Card>
        )}
      </div>
    </div>
  );
}
