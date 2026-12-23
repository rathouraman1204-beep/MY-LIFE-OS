import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { getSupabaseConfig } from '@/sync/supabaseClient';
import React, { Suspense, useEffect, useState } from 'react';
import { BrowserRouter, Navigate, Route, Routes, useLocation } from 'react-router-dom';
import { AnimatePresence, MotionConfig, motion } from 'framer-motion';
import { AppShell } from '@/components/layout/AppShell';
import { CommandPalette } from '@/app/CommandPalette';
import QuickExpensePage from '@/features/finance/QuickExpensePage';
import { OnboardingModal } from '@/features/onboarding/OnboardingModal';
import { ensureInitializedDb } from '@/db/database';
import { usePreferences } from '@/db/hooks';
import { useSyncStore, type BeforeInstallPromptEvent } from '@/stores/useSyncStore';
import { useTimerStore } from '@/stores/useTimerStore';

// Lazy-loaded feature routes for fast startup on low-spec hardware
const MissionControlPage = React.lazy(() => import('@/features/dashboard/MissionControlPage'));

// Finance
const FinancialOverviewPage = React.lazy(() => import('@/features/finance/FinancialOverviewPage'));
const TransactionsPage = React.lazy(() => import('@/features/finance/TransactionsPage'));
const AccountsPage = React.lazy(() => import('@/features/finance/AccountsPage'));
const BudgetsPage = React.lazy(() => import('@/features/finance/BudgetsPage'));
const EmiDebtPage = React.lazy(() => import('@/features/finance/EmiDebtPage'));
const SavingsGoalsPage = React.lazy(() => import('@/features/finance/SavingsGoalsPage'));
const FinancialAnalyticsPage = React.lazy(() => import('@/features/finance/FinancialAnalyticsPage'));
const SimulatorPage = React.lazy(() => import('@/features/finance/SimulatorPage'));

// Growth
const LearningCentrePage = React.lazy(() => import('@/features/growth/LearningCentrePage'));
const FeedBlockerPage = React.lazy(() => import('@/features/growth/FeedBlockerPage'));
const StudyTimerPage = React.lazy(() => import('@/features/growth/StudyTimerPage'));
const CodingTrackerPage = React.lazy(() => import('@/features/growth/CodingTrackerPage'));
const ProjectsPage = React.lazy(() => import('@/features/growth/ProjectsPage'));
const HabitsPage = React.lazy(() => import('@/features/habits/HabitsPage'));
const LifeGoalsPage = React.lazy(() => import('@/features/goals/LifeGoalsPage'));
const JournalPage = React.lazy(() => import('@/features/journal/JournalPage'));

// Planning
const DailyPlannerPage = React.lazy(() => import('@/features/planner/DailyPlannerPage'));
const CalendarPage = React.lazy(() => import('@/features/planner/CalendarPage'));
const WorkPayPage = React.lazy(() => import('@/features/work/WorkPayPage'));
const WeeklyReviewPage = React.lazy(() => import('@/features/reviews/WeeklyReviewPage'));
const MonthlyReviewPage = React.lazy(() => import('@/features/reviews/MonthlyReviewPage'));

// System
const OwnerLogin = React.lazy(async () => ({
  default: (await import('@/features/settings/CloudSyncPage')).OwnerLogin,
}));
const SettingsPage = React.lazy(() => import('@/features/settings/SettingsPage'));
const DataBackupsPage = React.lazy(() => import('@/features/settings/DataBackupsPage'));

function RouteSkeleton() {
  return (
    <div className="space-y-4 animate-pulse">
      <div className="h-8 w-56 rounded-lg bg-[var(--bg-elevated)]" />
      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        <div className="h-32 rounded-xl bg-[var(--bg-surface)] border border-[var(--border-subtle)]" />
        <div className="h-32 rounded-xl bg-[var(--bg-surface)] border border-[var(--border-subtle)]" />
        <div className="h-32 rounded-xl bg-[var(--bg-surface)] border border-[var(--border-subtle)]" />
      </div>
    </div>
  );
}

function AnimatedRoutes() {
  const location = useLocation();
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [location.pathname]);
  return (
    <AnimatePresence mode={directAndroid ? 'sync' : 'wait'}>
      <motion.div
        key={location.pathname}
        initial={directAndroid ? false : { opacity: 0, y: 12 }}
        animate={{ opacity: 1, y: 0 }}
        exit={directAndroid ? undefined : { opacity: 0, transition: { duration: 0.08 } }}
        transition={{ y: { type: 'spring', stiffness: 420, damping: 34 }, opacity: { duration: 0.16 } }}
      >
        <Suspense fallback={<RouteSkeleton />}>
          <Routes location={location}>
            <Route path="/" element={<MissionControlPage />} />

            <Route path="/finance/overview" element={<FinancialOverviewPage />} />
            <Route path="/finance/quick-expense" element={<QuickExpensePage />} />
            <Route path="/finance/transactions" element={<TransactionsPage />} />
            <Route path="/finance/accounts" element={<AccountsPage />} />
            <Route path="/finance/budgets" element={<BudgetsPage />} />
            <Route path="/finance/emi-debt" element={<EmiDebtPage />} />
            <Route path="/finance/savings" element={<SavingsGoalsPage />} />
            <Route path="/finance/analytics" element={<FinancialAnalyticsPage />} />
            <Route path="/finance/simulator" element={<SimulatorPage />} />

            <Route path="/growth/learning" element={<LearningCentrePage />} />
            {directAndroid && <Route path="/growth/feeds" element={<FeedBlockerPage />} />}
            <Route path="/growth/timer" element={<StudyTimerPage />} />
            <Route path="/growth/coding" element={<CodingTrackerPage />} />
            <Route path="/growth/projects" element={<ProjectsPage />} />
            <Route path="/growth/habits" element={<HabitsPage />} />
            <Route path="/growth/goals" element={<LifeGoalsPage />} />
            <Route path="/growth/journal" element={<JournalPage />} />

            <Route path="/planning/daily" element={<DailyPlannerPage />} />
            <Route path="/planning/calendar" element={<CalendarPage />} />
            <Route path="/work" element={<WorkPayPage />} />
            <Route path="/planning/weekly-review" element={<WeeklyReviewPage />} />
            <Route path="/planning/monthly-review" element={<MonthlyReviewPage />} />

            <Route path="/system/sync" element={<Navigate to="/system/settings" replace />} />
            <Route path="/system/settings" element={<SettingsPage />} />
            <Route path="/system/backups" element={<DataBackupsPage />} />

            <Route path="*" element={<Navigate to="/" replace />} />
          </Routes>
        </Suspense>
      </motion.div>
    </AnimatePresence>
  );
}

export function App() {
  const userId = useSyncStore((s) => s.userId);
  const status = useSyncStore((s) => s.status);
  const [startupError, setStartupError] = useState(false);
  const [ready, setReady] = useState(false);
  const prefs = usePreferences();

  useEffect(() => {
    let active = true;
    ensureInitializedDb()
      .then(() => Promise.all([useTimerStore.getState().hydrate(), useSyncStore.getState().init()]))
      .then(() => {
        if (active) setReady(true);
      })
      .catch(() => setStartupError(true));

    const onBeforeInstall = (e: Event) => {
      e.preventDefault();
      useSyncStore.getState().setInstallPrompt(e as BeforeInstallPromptEvent);
    };
    window.addEventListener('beforeinstallprompt', onBeforeInstall);
    return () => {
      active = false;
      window.removeEventListener('beforeinstallprompt', onBeforeInstall);
    };
  }, []);

  useEffect(() => {
    if (directAndroid) androidCommand('protection_appearance', JSON.stringify({
      theme: prefs.theme, iron: prefs.visualStyle === 'iron', reduce: prefs.reducedMotion,
    }));
    const root = document.documentElement;
    root.toggleAttribute('data-android', directAndroid);
    const systemTheme = window.matchMedia('(prefers-color-scheme: light)');
    const applyTheme = () => {
      const theme = prefs.theme === 'system' ? (systemTheme.matches ? 'light' : 'dark') : prefs.theme;
      root.classList.remove('dark', 'light');
      root.classList.add(theme);
      root.dataset.style = prefs.visualStyle ?? 'classic';
      root.dataset.glass = prefs.glassLevel ?? 'subtle';
      root.dataset.accent = root.dataset.style === 'classic' ? prefs.accentColor : 'indigo';
      root.toggleAttribute('data-reduce-motion', prefs.reducedMotion);
      const canvas = getComputedStyle(root).getPropertyValue('--bg-canvas').trim();
      document.querySelector('meta[name="theme-color"]')?.setAttribute('content', canvas);
    };
    applyTheme();
    if (prefs.theme !== 'system') return;
    systemTheme.addEventListener('change', applyTheme);
    return () => systemTheme.removeEventListener('change', applyTheme);
  }, [prefs.theme, prefs.accentColor, prefs.visualStyle, prefs.glassLevel, prefs.reducedMotion]);

  if (startupError)
    return (
      <main className="owner-entry">
        <button onClick={() => location.reload()}>Could not open your workspace. Tap to retry.</button>
      </main>
    );
  if (!ready) {
    return (
      <div className="grid min-h-dvh place-items-center bg-[var(--bg-canvas)] text-sm font-bold text-[var(--text-secondary)]">
        Loading LIFE OS…
      </div>
    );
  }

  const cloud = getSupabaseConfig();
  const needsCloud = localStorage.getItem('life_verified_owner') ||
    import.meta.env.VITE_SUPABASE_URL || import.meta.env.VITE_SUPABASE_ANON_KEY;
  if (status === 'local_only' && !cloud && needsCloud)
    return (
      <main className="owner-entry">
        Cloud configuration is missing. Restore the connection to access your private workspace.
      </main>
    );
  if ((cloud || status !== 'local_only') && !userId)
    return (
      <Suspense fallback={<RouteSkeleton />}>
        <OwnerLogin />
      </Suspense>
    );
  if (!prefs.onboardingCompleted && status === 'syncing') return <RouteSkeleton />;
  return (
    <MotionConfig reducedMotion={prefs.reducedMotion ? 'always' : 'user'}>
      <BrowserRouter>
        <AppShell>
          <AnimatedRoutes />
        </AppShell>
        <CommandPalette />
        <OnboardingModal open={!prefs.onboardingCompleted} />
      </BrowserRouter>
    </MotionConfig>
  );
}

export default App;
