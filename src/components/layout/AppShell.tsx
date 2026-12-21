import { useEffect, useRef, useState, type ReactNode } from 'react';
import { MobileDock, EditDock } from './MobileDock';
import { ExpenseCapture } from './ExpenseCapture';
import { Link, NavLink, useLocation } from 'react-router-dom';
import {
  ArrowLeftRight,
  ArrowUpRight,
  Briefcase,
  CalendarDays,
  Orbit,
  SlidersHorizontal,
  Layers3,
  AlignLeft,
  ChevronDown,
  Palette,
  PanelLeftClose,
  PanelLeftOpen,
  Plus,
  ReceiptText,
  Search,
  Timer,
  X,
} from 'lucide-react';
import { ALL_NAV_ITEMS, NAV_SECTIONS } from './navigation';
import { Button, Modal } from '@/components/ui';
import { useAppStore } from '@/stores/useAppStore';
import { OpenAssistant } from '@/features/assistant/AskJarvis';
import { Nexus } from '@/features/assistant/Nexus';
import { PhoneMonitor } from '@/sync/phone';
import { PlacePrompts } from '@/features/settings/PlacePrompts';
import { useTimerStore } from '@/stores/useTimerStore';
import { usePreferences, useBudgets, useHabits, usePlannerTasks, useTransactions } from '@/db/hooks';
import { Appearance } from '@/features/settings/Appearance';
import { clearDemoData } from '@/db/seed';
import { consumePendingAndroidWidgetToggles, pushAndroidWidgetsAndReminders } from '@/lib/androidBridge';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { currentMonthIso, todayIso } from '@/lib/dates';
import { useTimerClock } from '@/lib/useTimerClock';
import { formatTimerClock } from '@/lib/studyMath';
import { cn } from '@/lib/utils';

const QUICK_ACTIONS = [
  {
    label: 'Quick expense',
    detail: 'Log a payment',
    path: '/finance/quick-expense',
    icon: ReceiptText,
    tone: 'expense',
  },
  {
    label: 'Transaction',
    detail: 'Income, expense, or transfer',
    path: '/finance/transactions?new=1',
    icon: ArrowLeftRight,
    tone: 'expense',
  },
  {
    label: 'Work attendance',
    detail: 'Check in, check out or log leave',
    path: '/work',
    icon: Briefcase,
    tone: 'work',
  },
  {
    label: 'Add a task',
    detail: 'Plan a time block',
    path: '/planning/daily?new=1',
    icon: CalendarDays,
    tone: 'plan',
  },
];

const PINNED_PAGES = ['/planning/daily', '/growth/habits', '/growth/timer', '/growth/journal'];

const iconButtonClass =
  'grid h-11 w-11 shrink-0 cursor-pointer place-items-center rounded-xl text-[var(--text-secondary)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)]';

function HeaderTimer() {
  const timer = useTimerStore((s) => s.timer);
  const { displayMs } = useTimerClock(timer);
  if (timer.status === 'idle') return null;
  return (
    <Link
      to="/growth/timer"
      title="Active study timer"
      className="flex shrink-0 items-center gap-1.5 rounded-xl bg-[var(--accent-soft)] px-2 py-1.5 text-xs font-extrabold text-[var(--accent)]"
    >
      <Timer size={15} />
      <span className="tabular-nums">{formatTimerClock(displayMs)}</span>
    </Link>
  );
}

export function AppShell({ children }: { children: ReactNode }) {
  const prefs = usePreferences();
  const tasks = usePlannerTasks();
  const habits = useHabits();
  const transactions = useTransactions();
  const budgets = useBudgets();
  const location = useLocation();
  const tabsRef = useRef<HTMLElement>(null);
  const { sidebarCollapsed, toggleSidebar, setCommandPaletteOpen, toasts, dismissToast, pushToast } =
    useAppStore();
  const [openPanel, setOpenPanel] = useState<{
    type: 'more' | 'add' | 'appearance' | 'section' | 'dock';
    locationKey: string;
  } | null>(null);
  const panel = openPanel?.locationKey === location.key ? openPanel.type : null;
  const [nexus, setNexus] = useState(false);
  useEffect(() => {
    let start: Touch | undefined;
    function begin(e: TouchEvent) {
      const target = e.target as HTMLElement;
      start = undefined;
      if (
        e.touches.length !== 1 ||
        target.closest('input,textarea,select,dialog,[role=slider],.recharts-wrapper')
      )
        return;
      for (let el: HTMLElement | null = target; el; el = el.parentElement)
        if (
          el.scrollWidth > el.clientWidth + 2 &&
          ['auto', 'scroll'].includes(getComputedStyle(el).overflowX)
        )
          return;
      start = e.touches[0];
    }
    function end(e: TouchEvent) {
      const t = e.changedTouches[0];
      if (start && t && start.clientX - t.clientX > 90 && Math.abs(t.clientY - start.clientY) < 45) {
        setNexus(true);
        start = undefined;
      }
      if (e.type === 'touchend') start = undefined;
    }
    if (nexus || panel || !prefs.onboardingCompleted) return;
    window.addEventListener('touchstart', begin, { passive: true });
    window.addEventListener('touchmove', end, { passive: true });
    const cancel = () => { start = undefined; };
    window.addEventListener('touchend', end);
    window.addEventListener('touchcancel', cancel);
    return () => {
      window.removeEventListener('touchstart', begin);
      window.removeEventListener('touchmove', end);
      window.removeEventListener('touchend', end);
      window.removeEventListener('touchcancel', cancel);
    };
  }, [nexus, panel, prefs.onboardingCompleted]);

  const currentItem = ALL_NAV_ITEMS.find((item) => item.path === location.pathname);
  const section =
    NAV_SECTIONS.find((group) => group.items.some((item) => item.path === location.pathname)) ??
    (location.pathname.startsWith('/finance/')
      ? NAV_SECTIONS.find((group) => group.title === 'FINANCE')
      : undefined);
  const title = location.pathname === '/' ? 'Today' : (currentItem?.label ?? 'Quick Expense');
  const isHome = location.pathname === '/';
  const hasSectionTabs =
    section && section.items.length > 1 && location.pathname !== '/finance/quick-expense';

  const sectionLabel =
    section?.title === 'FINANCE'
      ? 'Money'
      : section?.title.toLowerCase().replace(/^./, (c) => c.toUpperCase());
  const lastSent = useRef<{ widgets?: string; reminders?: string }>({});
  const [resumeCount, setResumeCount] = useState(0);
  useEffect(() => {
    if (!directAndroid) return;
    let active = true;
    const handleResume = () => {
      if (androidCommand('assistant_pending') === 'yes') {
        setOpenPanel(null);
        setNexus(true);
      }
      void consumePendingAndroidWidgetToggles().then((changes) => {
        if (!active) return;
        if (changes) delete lastSent.current.widgets;
        setResumeCount((n) => n + 1);
      });
    };
    handleResume();
    window.addEventListener('lifeos-android', handleResume);
    return () => {
      active = false;
      window.removeEventListener('lifeos-android', handleResume);
    };
  }, []);

  useEffect(() => {
    if (!directAndroid) return;
    // Coalesce startup queries and bursts of related changes, flushing before backgrounding.
    const syncWidgets = () => {
      pushAndroidWidgetsAndReminders(
        {
          tasks, habits, transactions, budgets, prefs,
          today: todayIso(prefs.timezone),
          month: currentMonthIso(prefs.timezone),
        },
        lastSent.current,
      );
    };
    if (document.hidden) {
      syncWidgets();
      return;
    }
    const pending = window.setTimeout(() => {
      document.removeEventListener('visibilitychange', flush);
      syncWidgets();
    }, 100);
    function flush() {
      if (!document.hidden) return;
      window.clearTimeout(pending);
      document.removeEventListener('visibilitychange', flush);
      syncWidgets();
    }
    document.addEventListener('visibilitychange', flush);
    return () => {
      window.clearTimeout(pending);
      document.removeEventListener('visibilitychange', flush);
    };
  }, [tasks, habits, transactions, budgets, prefs, resumeCount]);

  useEffect(() => {
    const tabs = tabsRef.current;
    const activeTab = tabs?.querySelector<HTMLElement>('[aria-current="page"]');
    if (tabs && activeTab) {
      tabs.scrollLeft =
        activeTab.offsetLeft - tabs.offsetLeft - (tabs.clientWidth - activeTab.clientWidth) / 2;
    }
  }, [location.pathname]);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setOpenPanel(null);
        setCommandPaletteOpen(true);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [setCommandPaletteOpen]);

  function openSearch() {
    setOpenPanel(null);
    setCommandPaletteOpen(true);
  }

  function showPanel(type: 'more' | 'add' | 'appearance' | 'section' | 'dock') {
    setOpenPanel({ type, locationKey: location.key });
  }

  async function handleExitDemo() {
    await clearDemoData();
    pushToast({ title: 'Demo data removed', variant: 'success' });
  }

  return (
    <div className="app-shell flex min-h-dvh text-[var(--text-primary)]" data-page={location.pathname}>
      <div className="wallpaper no-print" aria-hidden />
      <aside
        className={cn(
          'sticky top-0 hidden h-dvh shrink-0 flex-col border-r border-[var(--border-subtle)] bg-[var(--bg-rail)] lg:flex',
          sidebarCollapsed ? 'w-[4.5rem]' : 'w-[14rem] xl:w-[15rem]',
        )}
      >
        <div
          className={cn(
            'flex h-20 shrink-0 items-center justify-between',
            sidebarCollapsed ? 'justify-center px-2' : 'px-4',
          )}
        >
          <Link to="/" aria-label="LIFE OS home" className="flex min-w-0 items-center gap-2.5">
            <span className="brand-mark">
              <Layers3 size={20} strokeWidth={1.75} />
            </span>
            {!sidebarCollapsed && <span className="font-extrabold tracking-[-0.045em]">LIFE OS</span>}
          </Link>
          {!sidebarCollapsed && (
            <button
              type="button"
              onClick={toggleSidebar}
              aria-label="Collapse sidebar"
              className={cn(iconButtonClass, 'h-9 w-9')}
            >
              <PanelLeftClose size={17} />
            </button>
          )}
        </div>
        <nav aria-label="Main navigation" className="flex-1 space-y-5 overflow-y-auto px-3 pb-4">
          {NAV_SECTIONS.map((group) => (
            <div key={group.title} className="space-y-1">
              {!sidebarCollapsed && (
                <div className="px-3 pb-1 text-[10px] font-extrabold tracking-[0.14em] text-[var(--text-muted)]">
                  {group.title}
                </div>
              )}
              {group.items.map(({ path, label, icon: Icon }) => (
                <NavLink
                  key={path}
                  to={path}
                  end
                  title={sidebarCollapsed ? label : undefined}
                  aria-label={sidebarCollapsed ? label : undefined}
                  className={({ isActive }) =>
                    cn(
                      'flex min-h-9 items-center gap-2.5 rounded-xl px-3 text-[0.8125rem] font-bold transition-colors',
                      sidebarCollapsed && 'justify-center px-1',
                      isActive
                        ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                        : 'text-[var(--text-secondary)] hover:bg-[var(--bg-hover)] hover:text-[var(--text-primary)]',
                    )
                  }
                >
                  <Icon size={16} className="shrink-0" />
                  {!sidebarCollapsed && <span className="truncate">{path === '/' ? 'Today' : label}</span>}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        {sidebarCollapsed && (
          <button
            type="button"
            onClick={toggleSidebar}
            aria-label="Expand sidebar"
            className={cn(iconButtonClass, 'mx-auto mb-3')}
          >
            <PanelLeftOpen size={17} />
          </button>
        )}
      </aside>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="app-topbar relative z-30">
          <div className="mx-auto flex h-[3.75rem] w-full max-w-[1380px] items-center justify-between gap-2 px-4 sm:px-7 lg:h-[4.25rem]">
            {hasSectionTabs ? (
              <button
                type="button"
                aria-haspopup="dialog"
                aria-label={`Browse ${sectionLabel} pages`}
                className="menu-trigger section-trigger lg:hidden"
                onClick={() => showPanel('section')}
              >
                <span>{sectionLabel}</span>
                <ChevronDown size={17} />
              </button>
            ) : (
              <button
                type="button"
                aria-haspopup="dialog"
                aria-label="Open all pages"
                className="menu-trigger lg:hidden"
                onClick={() => showPanel('more')}
              >
                <AlignLeft size={21} />
              </button>
            )}
            <div className="hidden min-w-0 items-center gap-2 text-xs font-bold lg:flex">
              {hasSectionTabs && (
                <span className="text-[var(--text-muted)]">
                  {section.title.toLowerCase().replace(/^./, (c) => c.toUpperCase())} /
                </span>
              )}
              <span className="truncate text-sm">{title}</span>
            </div>
            <div className="header-tools flex min-w-0 items-center gap-0.5 sm:gap-2">
              <HeaderTimer />
              <div className="header-cluster">
                <button
                  type="button"
                  onClick={openSearch}
                  aria-label="Search or jump to a page"
                  className={cn(
                    iconButtonClass,
                    'lg:flex lg:h-9 lg:w-auto lg:gap-2 lg:border lg:border-[var(--border-subtle)] lg:bg-[var(--bg-surface)] lg:px-3',
                  )}
                >
                  <Search size={18} />
                  <span className="hidden text-xs font-bold lg:inline">Search</span>
                  <kbd className="hidden rounded-md bg-[var(--bg-elevated)] px-1.5 py-0.5 text-[10px] lg:inline">
                    Ctrl K
                  </kbd>
                </button>
                <button
                  type="button"
                  className={isHome ? "nx-launch home-launch" : "nx-launch"}
                  aria-label="Open JARVIS assistant"
                  title="JARVIS · Swipe left"
                  onClick={() => setNexus(true)}
                >
                  <Orbit size={21} />
                  <span className="hidden lg:inline">JARVIS</span>
                </button>
              </div>
              <button
                type="button"
                onClick={() => showPanel('appearance')}
                aria-label="Change appearance"
                aria-haspopup="dialog"
                className={cn(iconButtonClass, 'max-sm:w-10')}
              >
                {isHome ? (
                  <span className="profile-initial">
                    {prefs.profileName.trim().slice(0, 1).toUpperCase() || 'A'}
                  </span>
                ) : (
                  <Palette size={18} />
                )}
              </button>
              <Button size="sm" onClick={() => showPanel('add')} className="hidden lg:inline-flex">
                <Plus size={16} /> Quick add
              </Button>
            </div>
          </div>
        </header>

        {prefs.demoModeActive && (
          <div className="no-print flex flex-wrap items-center justify-between gap-1 border-b border-[var(--border-subtle)] bg-[var(--accent-soft)] px-4 py-1 sm:px-7">
            <span className="text-xs font-bold text-[var(--text-secondary)]">
              Demo workspace · sample data
            </span>
            <Button variant="ghost" size="sm" onClick={handleExitDemo}>
              Clear demo data
            </Button>
          </div>
        )}

        <main
          id="main-content"
          className="app-main print-container mx-auto w-full max-w-[1380px] flex-1 px-4 pt-5 sm:px-7 sm:pt-7"
        >
          {hasSectionTabs && (
            <nav
              ref={tabsRef}
              aria-label={`${section.title.toLowerCase()} pages`}
              className="section-tabs no-print -mx-1 mb-6 hidden lg:flex gap-1.5 overflow-x-auto px-1 py-1 sm:mb-7"
            >
              {section.items.map((item) => (
                <NavLink
                  key={item.path}
                  to={item.path}
                  end
                  className={({ isActive }) =>
                    cn(
                      'flex min-h-9 shrink-0 items-center whitespace-nowrap rounded-full border px-3.5 text-xs font-extrabold',
                      isActive
                        ? 'border-[var(--accent)] bg-[var(--accent-soft)] text-[var(--accent)]'
                        : 'border-[var(--border-subtle)] bg-[var(--bg-surface)] text-[var(--text-secondary)] hover:border-[var(--border-strong)]',
                    )
                  }
                >
                  {item.path === '/finance/overview' ? 'Overview' : item.label}
                </NavLink>
              ))}
            </nav>
          )}
          <OpenAssistant.Provider value={() => setNexus(true)}>
            {children}
          </OpenAssistant.Provider>
        </main>

        <MobileDock
          shortcuts={prefs.mobileShortcuts}
          onAdd={() => showPanel('add')}
          onMore={() => showPanel('more')}
        />
      </div>

      <Modal
        open={panel === 'appearance'}
        onClose={() => setOpenPanel(null)}
        title="Appearance"
        placement="sheet"
        maxWidthClass="max-w-md"
      >
        <Appearance />
      </Modal>

      <Modal
        open={panel === 'add'}
        onClose={() => setOpenPanel(null)}
        title="Quick add"
        placement="sheet"
        maxWidthClass="max-w-md"
      >
        <ExpenseCapture currency={prefs.currency} onSaved={() => setOpenPanel(null)}>
          <div className="quick-grid">
            {QUICK_ACTIONS.map(({ label, detail, path, icon: Icon, tone }) => (
              <Link
                key={path}
                to={path}
                onClick={() => setOpenPanel(null)}
                data-tone={tone}
                className="home-shortcut flex items-center gap-3 rounded-lg px-1.5 py-2.5 hover:bg-[var(--bg-elevated)]"
              >
                <span className="shortcut-icon grid size-10 shrink-0 place-items-center rounded-xl">
                  <Icon size={18} />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block text-sm font-extrabold">{label}</span>
                  <span className="block text-xs text-[var(--text-secondary)]">{detail}</span>
                </span>
                <ArrowUpRight size={15} className="text-[var(--text-muted)]" />
              </Link>
            ))}
          </div>
        </ExpenseCapture>
      </Modal>

      {section && (
        <Modal
          open={panel === 'section'}
          onClose={() => setOpenPanel(null)}
          title={sectionLabel ?? 'Pages'}
          placement="sheet"
          maxWidthClass="max-w-md"
        >
          <nav className="section-menu" aria-label={sectionLabel}>
            {section.items.map(({ path, label, icon: Icon }) => (
              <NavLink key={path} to={path} end onClick={() => setOpenPanel(null)}>
                <Icon size={19} />
                {label}
                <ArrowUpRight size={16} />
              </NavLink>
            ))}
          </nav>
        </Modal>
      )}

      <Modal
        open={panel === 'dock'}
        onClose={() => setOpenPanel(null)}
        title="Edit shortcuts"
        placement="sheet"
        maxWidthClass="max-w-md"
      >
        <EditDock shortcuts={prefs.mobileShortcuts} close={() => setOpenPanel(null)} />
      </Modal>

      <Modal open={panel === 'more'} onClose={() => setOpenPanel(null)} title="All pages" placement="sheet">
        <div className="mb-4 flex gap-2">
          <button
            type="button"
            onClick={openSearch}
            className="flex min-h-11 flex-1 cursor-pointer items-center gap-2 rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-3 text-sm font-bold text-[var(--text-secondary)]"
          >
            <Search size={17} /> Search pages
          </button>
          <Button size="sm" variant="secondary" onClick={() => showPanel('dock')}>
            <SlidersHorizontal size={16} /> Edit shortcuts
          </Button>
        </div>
        <div className="page-menu space-y-4">
          <div className="grid grid-cols-2 gap-1.5" role="group" aria-label="Daily pages">
            {PINNED_PAGES.map((path) => {
              const item = ALL_NAV_ITEMS.find((page) => page.path === path);
              if (!item) return null;
              const Icon = item.icon;
              return (
                <NavLink
                  key={path}
                  to={path}
                  end
                  onClick={() => setOpenPanel(null)}
                  className="flex min-h-11 items-center gap-2 rounded-xl bg-[var(--accent-soft)] px-2.5 py-1.5 text-[0.8rem] font-extrabold text-[var(--accent)] hover:bg-[var(--bg-hover)]"
                >
                  <Icon size={16} className="shrink-0" /> {item.label}
                </NavLink>
              );
            })}
          </div>
          {NAV_SECTIONS.filter((group) => group.title !== 'OVERVIEW').map((group) => (
            <section key={group.title}>
              <h3 className="mb-2 text-[11px] font-extrabold tracking-[0.13em] text-[var(--text-muted)]">
                {group.title}
              </h3>
              <div className="grid grid-cols-2 gap-1.5">
                {group.items
                  .filter((item) => !PINNED_PAGES.includes(item.path))
                  .map(({ path, label, icon: Icon }) => (
                    <NavLink
                      to={path}
                      key={path}
                      end
                      onClick={() => setOpenPanel(null)}
                      className={({ isActive }) =>
                        cn(
                          'flex min-h-11 items-center gap-2 rounded-xl px-2 py-1.5 text-[0.8rem] leading-snug font-bold',
                          isActive
                            ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                            : 'bg-[var(--bg-elevated)] hover:bg-[var(--bg-hover)]',
                        )
                      }
                    >
                      <Icon size={15} className="shrink-0 text-[var(--accent)]" /> {label}
                    </NavLink>
                  ))}
              </div>
            </section>
          ))}
        </div>
      </Modal>

      <PhoneMonitor />
      <PlacePrompts tasks={tasks} timezone={prefs.timezone} />
      {nexus && <Nexus close={() => setNexus(false)} />}
      <div
        className="app-toasts fixed right-0 z-50 flex w-full max-w-sm flex-col gap-2 px-4 pointer-events-none"
        role="status"
        aria-live="polite"
      >
        {toasts.map((toast) => (
          <div
            key={toast.id}
            className={cn(
              'pointer-events-auto flex items-start justify-between gap-3 rounded-xl border bg-[var(--bg-surface)] p-3.5 shadow-[var(--shadow-raised)]',
              toast.variant === 'danger' && 'border-[var(--danger)]',
              toast.variant === 'success' && 'border-[var(--success)]',
              toast.variant === 'warning' && 'border-[var(--warning)]',
              toast.variant === 'default' && 'border-[var(--border-strong)]',
            )}
          >
            <div>
              <div className="text-sm font-extrabold">{toast.title}</div>
              {toast.description && (
                <p className="mt-0.5 text-xs text-[var(--text-secondary)]">{toast.description}</p>
              )}
            </div>
            <button
              type="button"
              onClick={() => dismissToast(toast.id)}
              aria-label="Dismiss notification"
              className="cursor-pointer rounded p-1 text-[var(--text-muted)]"
            >
              <X size={16} />
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}
