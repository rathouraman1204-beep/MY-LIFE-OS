import { useState } from 'react';
import { Database, ShieldAlert, Sparkles, UserCheck } from 'lucide-react';
import { Button, Field, Input, Select } from '@/components/ui';
import { db } from '@/db/database';
import { seedDemoData } from '@/db/seed';
import { useAppStore } from '@/stores/useAppStore';
import type { AccentColor, ThemeMode } from '@/types/domain';

export function OnboardingModal({ open }: { open: boolean }) {
  const pushToast = useAppStore((s) => s.pushToast);
  const [name, setName] = useState('');
  const [currency, setCurrency] = useState('INR');
  const [timezone, setTimezone] = useState('Asia/Kolkata');
  const [theme, setTheme] = useState<ThemeMode>('dark');
  const [accentColor, setAccentColor] = useState<AccentColor>('indigo');
  const [studyTarget, setStudyTarget] = useState('120');
  const [submitting, setSubmitting] = useState(false);

  if (!open) return null;

  const finishSetup = async (withDemo: boolean) => {
    setSubmitting(true);
    try {
      const cleanName = name.trim() || 'Explorer';
      const targetMins = Math.max(15, Math.min(720, Number(studyTarget) || 120));
      await db.preferences.update('default', {
        profileName: cleanName,
        currency,
        timezone,
        theme,
        accentColor,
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
          description: 'Your clean local-first Personal Operating System is ready.',
          variant: 'success',
        });
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
      <div className="w-full max-w-xl rounded-2xl border border-[var(--border-strong)] bg-[var(--bg-surface)] p-6 shadow-2xl max-h-[92vh] overflow-y-auto">
        <div className="flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-[var(--accent)] text-white font-bold">
            L
          </div>
          <div>
            <h1 className="text-lg font-semibold text-[var(--text-primary)]">
              Welcome to LIFE OS
            </h1>
            <p className="text-xs text-[var(--text-secondary)]">
              Architect Your Future. Turn ambition into measurable progress.
            </p>
          </div>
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

          <Field label="Appearance">
            <Select value={theme} onChange={(e) => setTheme(e.target.value as ThemeMode)}>
              <option value="dark">Deep Charcoal (Dark)</option>
              <option value="light">Clean Paper (Light)</option>
            </Select>
          </Field>

          <Field label="Accent Color">
            <Select
              value={accentColor}
              onChange={(e) => setAccentColor(e.target.value as AccentColor)}
            >
              <option value="indigo">Indigo</option>
              <option value="emerald">Emerald</option>
              <option value="cyan">Cyan</option>
              <option value="amber">Amber</option>
              <option value="rose">Rose</option>
            </Select>
          </Field>
        </div>

        <div className="mt-5 rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3.5 text-xs text-[var(--text-secondary)] space-y-1.5">
          <div className="flex items-center gap-2 font-medium text-[var(--text-primary)]">
            <ShieldAlert className="h-4 w-4 text-[var(--warning)]" />
            Local-First Privacy & Storage Notice
          </div>
          <p>
            Your finances, study logs, habits, and private journal stay strictly in your browser&apos;s IndexedDB—no account or external API is used. Browser-local storage is not an encrypted vault and can be cleared if site data is wiped; export regular backups under <strong>System → Data and Backups</strong>.
          </p>
        </div>

        <div className="mt-6 flex flex-col sm:flex-row gap-3 justify-end">
          <Button
            variant="secondary"
            disabled={submitting}
            onClick={() => finishSetup(false)}
          >
            <UserCheck className="h-4 w-4" />
            Start Clean Workspace
          </Button>
          <Button
            variant="primary"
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
