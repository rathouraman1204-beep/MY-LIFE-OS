import CloudSyncPage from './CloudSyncPage';
import React, { useEffect, useState } from 'react';
import { directAndroid } from '@/lib/androidTimers';
import { Link } from 'react-router-dom';
import { Save, ShieldCheck, ChevronRight } from 'lucide-react';
import {
  Button,
  Card,
  CardHeader,
  Field,
  Input,
  PageHeader,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { usePreferences } from '@/db/hooks';
import { useAppStore } from '@/stores/useAppStore';
import { Appearance } from './Appearance';
import type { AccentColor } from '@/types/domain';

export default function SettingsPage() {
  const prefs = usePreferences();
  const pushToast = useAppStore((s) => s.pushToast);

  const [profileName, setProfileName] = useState(prefs.profileName);
  const [tagline, setTagline] = useState(prefs.tagline);
  const [currency, setCurrency] = useState(prefs.currency);
  const [timezone, setTimezone] = useState(prefs.timezone);
  const [accentColor, setAccentColor] = useState<AccentColor>(prefs.accentColor);
  const [studyTarget, setStudyTarget] = useState(String(prefs.dailyStudyTargetMinutes));
  const [efMonths, setEfMonths] = useState(String(prefs.emergencyFundMonthsTarget));
  const [reducedMotion, setReducedMotion] = useState(prefs.reducedMotion);
  const [notificationsEnabled, setNotificationsEnabled] = useState(prefs.notificationsEnabled);
  const [expenseCats, setExpenseCats] = useState(prefs.customExpenseCategories.join('\n'));
  const [taskCats, setTaskCats] = useState(prefs.customTaskCategories.join('\n'));

  useEffect(() => {
    setProfileName(prefs.profileName);
    setTagline(prefs.tagline);
    setCurrency(prefs.currency);
    setTimezone(prefs.timezone);
    setAccentColor(prefs.accentColor);
    setStudyTarget(String(prefs.dailyStudyTargetMinutes));
    setEfMonths(String(prefs.emergencyFundMonthsTarget));
    setReducedMotion(prefs.reducedMotion);
    setNotificationsEnabled(prefs.notificationsEnabled);
    setExpenseCats(prefs.customExpenseCategories.join('\n'));
    setTaskCats(prefs.customTaskCategories.join('\n'));
  }, [prefs.profileName, prefs.tagline, prefs.currency, prefs.timezone, prefs.accentColor,
    prefs.dailyStudyTargetMinutes, prefs.emergencyFundMonthsTarget, prefs.reducedMotion,
    prefs.notificationsEnabled, prefs.customExpenseCategories.join('\n'), prefs.customTaskCategories.join('\n')]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    await db.preferences.update('default', {
      profileName: profileName.trim() || 'Explorer',
      tagline: tagline.trim() || 'Architect Your Future.',
      currency,
      timezone,
      accentColor,
      dailyStudyTargetMinutes: Math.max(15, Math.min(720, Number(studyTarget) || 120)),
      emergencyFundMonthsTarget: Math.max(1, Math.min(36, Number(efMonths) || 6)),
      reducedMotion,
      notificationsEnabled,
      customExpenseCategories: expenseCats
        .split('\n')
        .map((s) => s.trim())
        .filter(Boolean),
      customTaskCategories: taskCats
        .split('\n')
        .map((s) => s.trim())
        .filter(Boolean),
      updatedAt: new Date().toISOString(),
    });
    pushToast({ title: 'Preferences saved', variant: 'success' });
  };

  return (
    <div>
      <PageHeader
        title="Settings"
      />

      {directAndroid && (
        <Link to="/growth/feeds" className="mb-4 block">
          <Card className="flex items-center gap-3">
            <ShieldCheck size={23} className="text-[var(--accent)]" />
            <span className="mr-auto font-semibold">Feed blocker
              <span className="block text-xs font-normal text-[var(--text-secondary)]">Reels, Shorts, Snapchat &amp; websites</span>
            </span>
            <ChevronRight size={18} />
          </Card>
        </Link>
      )}
      <CloudSyncPage/>
      <form onSubmit={handleSave} className="space-y-5 max-w-4xl">
        <Card>
          <div className="mb-5 flex items-center gap-3">
            <span className="profile-initial">{profileName.trim()[0]?.toUpperCase() || 'A'}</span>
            <h2 className="text-lg font-semibold">Your profile</h2>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Field label="Profile Name">
              <Input
                value={profileName}
                onChange={(e) => setProfileName(e.target.value)}
              />
            </Field>
            <Field label="Personal Tagline">
              <Input value={tagline} onChange={(e) => setTagline(e.target.value)} />
            </Field>
            <Field label="Currency">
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
          </div>
        </Card>

        <Card>
          <CardHeader title="Appearance" subtitle="Style and display changes save immediately." />
          <Appearance />
          {(!prefs.visualStyle || prefs.visualStyle === 'classic') && <div className="mt-4">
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
          </div>}
          <div className="mt-4 flex flex-col sm:flex-row gap-4 text-xs">
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={reducedMotion}
                onChange={(e) => setReducedMotion(e.target.checked)}
              />
              Reduce motion
            </label>
            <label className="flex items-center gap-2 cursor-pointer">
              <input
                type="checkbox"
                checked={notificationsEnabled}
                onChange={(e) => setNotificationsEnabled(e.target.checked)}
              />
              Show in-app reminder badges
            </label>
          </div>
        </Card>

        <Card>
          <CardHeader title="Targets & Custom Categories" subtitle="Study goals, emergency coverage, and category lists" />
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 mb-4">
            <Field label="Daily Study Target (minutes)">
              <Input
                type="number"
                min="15"
                max="720"
                value={studyTarget}
                onChange={(e) => setStudyTarget(e.target.value)}
              />
            </Field>
            <Field label="Emergency Fund Target (months of essential spend)">
              <Input
                type="number"
                min="1"
                max="36"
                value={efMonths}
                onChange={(e) => setEfMonths(e.target.value)}
              />
            </Field>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
            <Field label="Custom Expense Categories (one per line)">
              <Textarea
                className="min-h-[120px]"
                value={expenseCats}
                onChange={(e) => setExpenseCats(e.target.value)}
              />
            </Field>
            <Field label="Custom Planner Categories (one per line)">
              <Textarea
                className="min-h-[120px]"
                value={taskCats}
                onChange={(e) => setTaskCats(e.target.value)}
              />
            </Field>
          </div>
        </Card>

        <div className="flex justify-end">
          <Button type="submit" size="lg">
            <Save className="h-4 w-4" /> Save Preferences
          </Button>
        </div>
      </form>
    </div>
  );
}
