import { useState } from 'react';
import { Database, ShieldAlert, Sparkles, UserCheck } from 'lucide-react';
import { Button, Field, Input, Select } from '@/components/ui';
import { db } from '@/db/database';
import { seedDemoData } from '@/db/seed';
import { useAppStore } from '@/stores/useAppStore';
import type { ThemeMode } from '@/types/domain';

export function OnboardingModal({ open }: { open: boolean }) {
  const pushToast = useAppStore((s) => s.pushToast);
  const [name, setName] = useState('');
  const [currency, setCurrency] = useState('INR');
  const [timezone, setTimezone] = useState('Asia/Kolkata');
  const [theme, setTheme] = useState<ThemeMode>('dark');
  const [error, setError] = useState('');
  const [studyTarget, setStudyTarget] = useState('120');
  const [submitting, setSubmitting] = useState(false);

  if (!open) return null;

  const finishSetup = async (withDemo: boolean) => {
    setError('');
    setSubmitting(true);
    try {
      const cleanName = name.trim() || 'Explorer';
      const targetMins = Math.max(15, Math.min(720, Number(studyTarget) || 120));
      await db.preferences.update('default', {
        profileName: cleanName,
        currency,
        timezone,
        theme,
        visualStyle: theme === 'light' ? 'daylight' : 'dusk',
        dailyStudyTargetMinutes: targetMins,
        onboardingCompleted: true,
        updatedAt: new Date().toISOString(),
      });
      if (withDemo) {
        await seedDemoData(timezone);
        pushToast({
          title: 'Welcome to LIFE OS',
          description: 'Sample demonstration data loaded. You can clear it anytime from the top bar.',
          variant: 'success',
        });
      } else {
        pushToast({
          title: `Welcome, ${cleanName}`,
          description: 'Your workspace is ready.',
          variant: 'success',
        });
      }
    } catch {
      if ((await db.preferences.get('default').catch(() => undefined))?.onboardingCompleted) {
        pushToast({ title: 'Could not load demo data', variant: 'danger' });
      } else {
        setError('Could not save your settings. Check your browser storage and try again.');
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
      <div className="onboarding w-full max-w-xl rounded-2xl border border-[var(--border-strong)] bg-[var(--bg-surface)] p-6 shadow-2xl max-h-[92vh] overflow-y-auto">
        <div className="welcome-art" data-style={theme === 'light' ? 'daylight' : 'dusk'}>
          <h1 className="text-2xl font-extrabold tracking-tight">Welcome to LIFE OS</h1>
          <p className="mt-1 text-sm font-semibold">Set up your daily workspace.</p>
        </div>

        <div className="mt-5 grid grid-cols-1 sm:grid-cols-2 gap-4">
          <Field label="Your Name">
            <Input
              placeholder="e.g. Aarav"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>

          <Field label="Default Currency">
            <Select value={currency} onChange={(e) => setCurrency(e.target.value)}>
              <option value="INR">INR (₹)</option>
              <option value="USD">USD ($)</option>
              <option value="EUR">EUR (€)</option>
              <option value="GBP">GBP (£)</option>
            </Select>
          </Field>

          <Field label="Timezone">
            <Select value={timezone} onChange={(e) => setTimezone(e.target.value)}>
              <option value="Asia/Kolkata">Asia/Kolkata (IST)</option>
              <option value="UTC">UTC</option>
              <option value="America/New_York">America/New_York (ET)</option>
              <option value="Europe/London">Europe/London (GMT/BST)</option>
              <option value="Asia/Singapore">Asia/Singapore (SGT)</option>
            </Select>
          </Field>

          <Field label="Daily Study Target (minutes)">
            <Input
              type="number"
              min={15}
              max={720}
              value={studyTarget}
              onChange={(e) => setStudyTarget(e.target.value)}
            />
          </Field>

          <div className="appearance-options sm:col-span-2" role="group" aria-label="Appearance" style={{gridTemplateColumns: '1fr 1fr'}}>
            <button type="button" aria-pressed={theme === 'dark'} onClick={() => setTheme('dark')}>Dusk</button>
            <button type="button" aria-pressed={theme === 'light'} onClick={() => setTheme('light')}>Daylight</button>
          </div>
        </div>

        <div className="mt-5 rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3.5 text-xs text-[var(--text-secondary)] space-y-1.5">
          <div className="flex items-center gap-2 font-medium text-[var(--text-primary)]">
            <ShieldAlert className="h-4 w-4 text-[var(--warning)]" />
            Where your data lives
          </div>
          <p>
            Clearing browser data can erase local records. Export a backup under <strong>System → Data and Backups</strong>. Optional cloud sync copies your records, including journals, to your Supabase project.
          </p>
        </div>

        {error && <p role="alert" className="mt-4 text-sm text-[var(--danger)]">{error}</p>}
        <div className="mt-6 flex flex-col sm:flex-row gap-3 justify-end">
          <Button
            variant="primary"
            disabled={submitting}
            onClick={() => finishSetup(false)}
          >
            <UserCheck className="h-4 w-4" />
            Start Clean Workspace
          </Button>
          <Button
            variant="secondary"
            disabled={submitting}
            onClick={() => finishSetup(true)}
          >
            <Sparkles className="h-4 w-4" />
            Explore with Demo Data
          </Button>
        </div>
        <p className="mt-3 text-[11px] text-[var(--text-muted)] flex items-center justify-end gap-1">
          <Database className="h-3 w-3" /> Demo records are tagged and removable with one click.
        </p>
      </div>
    </div>
  );
}
