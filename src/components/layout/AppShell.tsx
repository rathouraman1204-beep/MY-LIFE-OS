import React, { useEffect } from 'react';
import { NavLink, useLocation, useNavigate } from 'react-router-dom';
import {
  Activity,
  ArrowLeftRight,
  CheckSquare,
  ChevronLeft,
  ChevronRight,
  Cloud,
  CloudOff,
  Command,
  Gauge,
  Menu,
  Moon,
  Plus,
  RefreshCw,
  Sparkles,
  Sun,
  Timer,
  Trash2,
  X,
} from 'lucide-react';
import { NAV_SECTIONS } from './navigation';
import { useAppStore } from '@/stores/useAppStore';
import { useSyncStore } from '@/stores/useSyncStore';
import { useTimerStore } from '@/stores/useTimerStore';
import { usePreferences } from '@/db/hooks';
import { db } from '@/db/database';
import { clearDemoData } from '@/db/seed';
import { computeElapsedTimerMs, formatTimerClock } from '@/lib/studyMath';
import { cn } from '@/lib/utils';

export function AppShell({ children }: { children: React.ReactNode }) {
  const prefs = usePreferences();
  const navigate = useNavigate();
  const location = useLocation();
  const {
    sidebarCollapsed,
    toggleSidebar,
    mobileMenuOpen,
    setMobileMenuOpen,
    setCommandPaletteOpen,
    toasts,
    dismissToast,
    pushToast,
  } = useAppStore();

  const timer = useTimerStore((s) => s.timer);
  const syncStatus = useSyncStore((s) => s.status);
  const syncPending = useSyncStore((s) => s.pendingCount);
  const [liveTimerText, setLiveTimerText] = React.useState('');

  // Close mobile drawer on route change
  useEffect(() => {
    setMobileMenuOpen(false);
  }, [location.pathname, setMobileMenuOpen]);

  // Global Ctrl+K shortcut
  useEffect(() => {
    const onKeyDown = (e: KeyboardEvent) => {
      if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCommandPaletteOpen(true);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [setCommandPaletteOpen]);

  // Live timer pill readout in top bar when timer is active
  useEffect(() => {
    if (timer.status === 'idle') {
      setLiveTimerText('');
      return;
    }
    const tick = () => {
      const elapsed = computeElapsedTimerMs(timer, Date.now());
      if (timer.mode === 'pomodoro' && timer.targetDurationMs > 0) {
        const rem = Math.max(0, timer.targetDurationMs - elapsed);
        setLiveTimerText(formatTimerClock(rem));
      } else {
        setLiveTimerText(formatTimerClock(elapsed));
      }
    };
    tick();
    const id = window.setInterval(tick, 1000);
    return () => window.clearInterval(id);
  }, [timer]);

  const toggleTheme = async () => {
    const next = prefs.theme === 'dark' ? 'light' : 'dark';
    await db.preferences.update('default', {
      theme: next,
      updatedAt: new Date().toISOString(),
    });
  };

  const handleExitDemo = async () => {
    await clearDemoData();
    pushToast({
      title: 'Demonstration data removed',
      description: 'Your workspace is now clean for personal records.',
      variant: 'success',
    });
  };

  const renderNavContent = (collapsed: boolean) => (
    <div className="flex h-full flex-col">
      <div
        className={cn(
          'flex h-14 items-center border-b border-[var(--border-subtle)] px-3.5',
          collapsed ? 'justify-center' : 'justify-between',
        )}
      >
        <button
          type="button"
          onClick={() => navigate('/')}
          className="flex items-center gap-2.5 text-left cursor-pointer"
        >
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-[var(--accent)] text-white font-semibold text-sm shadow-xs">
            L
          </div>
          {!collapsed && (
            <div>
              <div className="text-sm font-semibold tracking-tight text-[var(--text-primary)] leading-none">
                LIFE OS
              </div>
              <div className="mt-0.5 text-[10px] text-[var(--text-muted)] truncate max-w-[140px]">
                {prefs.tagline}
              </div>
            </div>
          )}
        </button>
        {!collapsed && (
          <button
            type="button"
            onClick={toggleSidebar}
            title="Collapse sidebar"
            className="hidden lg:flex rounded-md p-1 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)] cursor-pointer"
          >
            <ChevronLeft className="h-4 w-4" />
          </button>
        )}
      </div>

      <nav className="flex-1 overflow-y-auto px-2.5 py-3 space-y-5" aria-label="Main navigation">
        {NAV_SECTIONS.map((section) => (
          <div key={section.title}>
            {!collapsed && (
              <div className="px-2.5 mb-1.5 text-[10px] font-semibold tracking-wider text-[var(--text-muted)] uppercase">
                {section.title}
              </div>
            )}
            <ul className="space-y-0.5">
              {section.items.map((item) => {
                const Icon = item.icon;
                return (
                  <li key={item.path}>
                    <NavLink
                      to={item.path}
                      end={item.path === '/'}
                      title={collapsed ? item.label : undefined}
                      className={({ isActive }) =>
                        cn(
                          'flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] font-medium transition-colors',
                          collapsed && 'justify-center px-2',
                          isActive
                            ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                            : 'text-[var(--text-secondary)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)]',
                        )
                      }
                    >
                      <Icon className="h-4 w-4 shrink-0" />
                      {!collapsed && <span className="truncate">{item.label}</span>}
                    </NavLink>
                  </li>
                );
              })}
            </ul>
          </div>
        ))}
      </nav>

      {collapsed && (
        <div className="border-t border-[var(--border-subtle)] p-2 flex justify-center">
          <button
            type="button"
            onClick={toggleSidebar}
            title="Expand sidebar"
            className="rounded-md p-1.5 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)] cursor-pointer"
          >
            <ChevronRight className="h-4 w-4" />
          </button>
        </div>
      )}
    </div>
  );

  return (
    <div className="flex min-h-screen bg-[var(--bg-canvas)] text-[var(--text-primary)]">
      {/* Desktop Sidebar */}
      <aside
        className={cn(
          'hidden lg:block shrink-0 border-r border-[var(--border-subtle)] bg-[var(--bg-surface)] sticky top-0 h-screen transition-[width] duration-200',
          sidebarCollapsed ? 'w-[68px]' : 'w-[240px]',
        )}
      >
        {renderNavContent(sidebarCollapsed)}
      </aside>

      {/* Mobile Drawer */}
      {mobileMenuOpen && (
        <div
          className="fixed inset-0 z-50 flex lg:hidden bg-black/60"
          onClick={(e) => {
            if (e.target === e.currentTarget) setMobileMenuOpen(false);
          }}
        >
          <aside className="w-[260px] bg-[var(--bg-surface)] border-r border-[var(--border-subtle)] h-full shadow-2xl">
            {renderNavContent(false)}
          </aside>
        </div>
      )}

      {/* Main Content */}
      <div className="flex-1 flex flex-col min-w-0">
        <header className="sticky top-0 z-30 flex h-14 items-center justify-between gap-3 border-b border-[var(--border-subtle)] bg-[var(--bg-surface)]/95 backdrop-blur-xs px-4 sm:px-6">
          <div className="flex items-center gap-2.5 min-w-0">
            <button
              type="button"
              onClick={() => setMobileMenuOpen(true)}
              aria-label="Open navigation menu"
              className="lg:hidden rounded-lg p-1.5 text-[var(--text-secondary)] hover:bg-[var(--bg-elevated)] cursor-pointer"
            >
              <Menu className="h-5 w-5" />
            </button>

            <button
              type="button"
              onClick={() => setCommandPaletteOpen(true)}
              className="flex items-center gap-2 rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 py-1.5 text-xs text-[var(--text-muted)] hover:border-[var(--border-strong)] hover:text-[var(--text-secondary)] transition-colors cursor-pointer w-44 sm:w-64"
            >
              <Command className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">Search or jump to...</span>
              <kbd className="ml-auto hidden sm:inline-block rounded bg-[var(--bg-surface)] px-1.5 py-0.5 text-[10px] font-mono border border-[var(--border-subtle)]">
                Ctrl K
              </kbd>
            </button>
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={() => navigate('/system/sync')}
              title="Cloud Sync & Mobile Phone status"
              className="hidden sm:inline-flex items-center gap-1.5 rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-2.5 py-1.5 text-[11px] font-medium text-[var(--text-secondary)] hover:text-[var(--text-primary)] cursor-pointer"
            >
              {syncStatus === 'syncing' ? (
                <RefreshCw className="h-3.5 w-3.5 text-[var(--accent)] animate-spin" />
              ) : syncStatus === 'synced' ? (
                <Cloud className="h-3.5 w-3.5 text-[var(--success)]" />
              ) : (
                <CloudOff className="h-3.5 w-3.5 text-[var(--text-muted)]" />
              )}
              <span>
                {syncStatus === 'synced'
                  ? 'Synced'
                  : syncStatus === 'syncing'
                    ? 'Syncing'
                    : syncStatus === 'offline'
                      ? `Offline (${syncPending})`
                      : 'Local'}
              </span>
            </button>

            {liveTimerText && (
              <button
                type="button"
                onClick={() => navigate('/growth/timer')}
                className="flex items-center gap-1.5 rounded-lg bg-[var(--accent-soft)] px-2.5 py-1.5 text-xs font-medium text-[var(--accent)] cursor-pointer"
                title="Active study timer"
              >
                <Timer className="h-3.5 w-3.5" />
                <span className="font-mono-num">{liveTimerText}</span>
              </button>
            )}

            <button
              type="button"
              onClick={() => setCommandPaletteOpen(true)}
              className="hidden sm:inline-flex items-center gap-1.5 rounded-lg bg-[var(--accent)] px-2.5 py-1.5 text-xs font-medium text-white hover:opacity-90 cursor-pointer"
            >
              <Plus className="h-3.5 w-3.5" />
              Quick Action
            </button>

            <button
              type="button"
              onClick={toggleTheme}
              aria-label="Toggle color theme"
              title={`Switch to ${prefs.theme === 'dark' ? 'light' : 'dark'} mode`}
              className="rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-2 text-[var(--text-secondary)] hover:text-[var(--text-primary)] cursor-pointer"
            >
              {prefs.theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
            </button>
          </div>
        </header>

        {prefs.demoModeActive && (
          <div className="no-print flex flex-wrap items-center justify-between gap-2 border-b border-[var(--border-subtle)] bg-[var(--accent-soft)] px-4 sm:px-6 py-2 text-xs">
            <div className="flex items-center gap-2 text-[var(--text-primary)]">
              <Sparkles className="h-3.5 w-3.5 text-[var(--accent)] shrink-0" />
              <span>
                <strong>Demo Mode Active:</strong> Sample records are marked as demonstration data and can be removed anytime.
              </span>
            </div>
            <button
              type="button"
              onClick={handleExitDemo}
              className="inline-flex items-center gap-1 rounded-md bg-[var(--bg-surface)] px-2.5 py-1 text-[11px] font-medium text-[var(--text-primary)] border border-[var(--border-subtle)] hover:bg-[var(--bg-elevated)] cursor-pointer"
            >
              <Trash2 className="h-3 w-3" />
              Clear Demo Data
            </button>
          </div>
        )}

        <main className="flex-1 mx-auto w-full max-w-[1360px] px-4 sm:px-6 py-6 pb-20 lg:pb-6 print-container">
          {children}
        </main>

        {/* Mobile Bottom Quick-Access Bar (Phone-friendly thumb navigation) */}
        <nav
          aria-label="Mobile quick navigation"
          className="no-print fixed bottom-0 left-0 right-0 z-40 flex lg:hidden items-center justify-around border-t border-[var(--border-subtle)] bg-[var(--bg-surface)]/95 backdrop-blur-xs py-1.5 pb-[max(0.375rem,env(safe-area-inset-bottom))]"
        >
          {[
            { label: 'Home', path: '/', icon: Gauge },
            { label: 'Money', path: '/finance/transactions', icon: ArrowLeftRight },
            { label: 'Timer', path: '/growth/timer', icon: Timer },
            { label: 'Habits', path: '/growth/habits', icon: Activity },
            { label: 'Plan', path: '/planning/daily', icon: CheckSquare },
          ].map((tab) => {
            const Icon = tab.icon;
            return (
              <NavLink
                key={tab.path}
                to={tab.path}
                end={tab.path === '/'}
                className={({ isActive }) =>
                  cn(
                    'flex flex-col items-center gap-0.5 px-2 py-1 text-[10px] font-medium',
                    isActive ? 'text-[var(--accent)]' : 'text-[var(--text-muted)]',
                  )
                }
              >
                <Icon className="h-4 w-4" />
                <span>{tab.label}</span>
              </NavLink>
            );
          })}
        </nav>
      </div>

      {/* Toast Notifications */}
      <div className="fixed bottom-4 right-4 z-50 flex flex-col gap-2 max-w-sm w-full pointer-events-none px-4 sm:px-0">
        {toasts.map((toast) => (
          <div
            key={toast.id}
            className={cn(
              'pointer-events-auto flex items-start justify-between gap-3 rounded-xl border bg-[var(--bg-surface)] p-3.5 shadow-xl',
              toast.variant === 'danger' && 'border-[var(--danger)]',
              toast.variant === 'success' && 'border-[var(--success)]',
              toast.variant === 'warning' && 'border-[var(--warning)]',
              toast.variant === 'default' && 'border-[var(--border-strong)]',
            )}
          >
            <div className="min-w-0">
              <div className="text-xs font-semibold text-[var(--text-primary)]">{toast.title}</div>
              {toast.description && (
                <div className="mt-0.5 text-[11px] text-[var(--text-secondary)]">
                  {toast.description}
                </div>
              )}
            </div>
            <button
              type="button"
              onClick={() => dismissToast(toast.id)}
              className="text-[var(--text-muted)] hover:text-[var(--text-primary)] cursor-pointer"
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}
