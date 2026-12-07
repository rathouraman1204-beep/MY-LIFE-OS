import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowRight, Moon, PlusCircle, Search, Sun, Timer } from 'lucide-react';
import { ALL_NAV_ITEMS } from '@/components/layout/navigation';
import { useAppStore } from '@/stores/useAppStore';
import { usePreferences } from '@/db/hooks';
import { db } from '@/db/database';
import { cn } from '@/lib/utils';

interface CommandAction {
  id: string;
  label: string;
  group: 'Quick Actions' | 'Navigation';
  subtitle?: string;
  keywords: string;
  icon: React.ReactNode;
  run: () => void;
}

export function CommandPalette() {
  const open = useAppStore((s) => s.commandPaletteOpen);
  const setOpen = useAppStore((s) => s.setCommandPaletteOpen);
  const navigate = useNavigate();
  const prefs = usePreferences();
  const [query, setQuery] = useState('');
  const [activeIndex, setActiveIndex] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (open) {
      setQuery('');
      setActiveIndex(0);
      setTimeout(() => inputRef.current?.focus(), 10);
    }
  }, [open]);

  const actions: CommandAction[] = useMemo(() => {
    const quick: CommandAction[] = [
      {
        id: 'qa-tx',
        label: 'Log Transaction (Income / Expense)',
        group: 'Quick Actions',
        subtitle: 'Jump to Transactions ledger',
        keywords: 'add expense income money spend',
        icon: <PlusCircle className="h-4 w-4 text-[var(--accent)]" />,
        run: () => navigate('/finance/transactions?new=1'),
      },
      {
        id: 'qa-timer',
        label: 'Open Focus & Study Timer',
        group: 'Quick Actions',
        subtitle: 'Start Pomodoro or Stopwatch session',
        keywords: 'study focus pomodoro timer',
        icon: <Timer className="h-4 w-4 text-[var(--success)]" />,
        run: () => navigate('/growth/timer'),
      },
      {
        id: 'qa-task',
        label: 'Plan Today / Add Task',
        group: 'Quick Actions',
        subtitle: 'Open Daily Planner & time blocking',
        keywords: 'task todo schedule block',
        icon: <PlusCircle className="h-4 w-4 text-[var(--warning)]" />,
        run: () => navigate('/planning/daily'),
      },
      {
        id: 'qa-journal',
        label: 'Write Journal Entry',
        group: 'Quick Actions',
        subtitle: 'Private local reflection',
        keywords: 'journal diary reflection gratitude',
        icon: <PlusCircle className="h-4 w-4 text-[var(--accent)]" />,
        run: () => navigate('/growth/journal'),
      },
      {
        id: 'qa-theme',
        label: `Switch to ${prefs.theme === 'dark' ? 'Light' : 'Dark'} Theme`,
        group: 'Quick Actions',
        subtitle: 'Update visual appearance',
        keywords: 'theme dark light mode appearance',
        icon: prefs.theme === 'dark' ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />,
        run: () => {
          void db.preferences.update('default', {
            theme: prefs.theme === 'dark' ? 'light' : 'dark',
            updatedAt: new Date().toISOString(),
          });
        },
      },
    ];

    const navActions: CommandAction[] = ALL_NAV_ITEMS.map((item) => {
      const Icon = item.icon;
      return {
        id: `nav-${item.path}`,
        label: item.label,
        group: 'Navigation',
        subtitle: item.path,
        keywords: [item.label, ...(item.keywords ?? [])].join(' ').toLowerCase(),
        icon: <Icon className="h-4 w-4 text-[var(--text-secondary)]" />,
        run: () => navigate(item.path),
      };
    });

    return [...quick, ...navActions];
  }, [navigate, prefs.theme]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return actions;
    return actions.filter(
      (a) => a.label.toLowerCase().includes(q) || a.keywords.toLowerCase().includes(q),
    );
  }, [actions, query]);

  useEffect(() => {
    setActiveIndex(0);
  }, [query]);

  if (!open) return null;

  const execute = (action: CommandAction | undefined) => {
    if (!action) return;
    setOpen(false);
    action.run();
  };

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (e.key === 'Escape') {
      setOpen(false);
    } else if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIndex((i) => Math.min(filtered.length - 1, i + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIndex((i) => Math.max(0, i - 1));
    } else if (e.key === 'Enter') {
      e.preventDefault();
      execute(filtered[activeIndex]);
    }
  };

  return (
    <div
      className="fixed inset-0 z-50 flex items-start justify-center bg-black/60 pt-[12vh] p-4"
      onClick={(e) => {
        if (e.target === e.currentTarget) setOpen(false);
      }}
    >
      <div
        className="w-full max-w-xl overflow-hidden rounded-xl border border-[var(--border-strong)] bg-[var(--bg-surface)] shadow-2xl"
        onKeyDown={handleKeyDown}
      >
        <div className="flex items-center gap-2.5 border-b border-[var(--border-subtle)] px-4 py-3">
          <Search className="h-4 w-4 text-[var(--text-muted)]" />
          <input
            ref={inputRef}
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Type a page name or action (e.g. Simulator, Habits, Theme)..."
            className="w-full bg-transparent text-sm text-[var(--text-primary)] placeholder:text-[var(--text-muted)] focus:outline-none"
          />
          <kbd className="rounded border border-[var(--border-subtle)] bg-[var(--bg-elevated)] px-1.5 py-0.5 text-[10px] font-mono text-[var(--text-muted)]">
            ESC
          </kbd>
        </div>

        <div className="max-h-[55vh] overflow-y-auto p-2">
          {filtered.length === 0 ? (
            <div className="py-8 text-center text-xs text-[var(--text-muted)]">
              No matching pages or commands found.
            </div>
          ) : (
            filtered.map((item, idx) => (
              <button
                key={item.id}
                type="button"
                onClick={() => execute(item)}
                onMouseEnter={() => setActiveIndex(idx)}
                className={cn(
                  'flex w-full items-center justify-between gap-3 rounded-lg px-3 py-2 text-left transition-colors cursor-pointer',
                  idx === activeIndex ? 'bg-[var(--accent-soft)]' : 'hover:bg-[var(--bg-elevated)]',
                )}
              >
                <div className="flex items-center gap-3 min-w-0">
                  {item.icon}
                  <div className="min-w-0">
                    <div className="text-xs font-medium text-[var(--text-primary)] truncate">
                      {item.label}
                    </div>
                    {item.subtitle && (
                      <div className="text-[11px] text-[var(--text-muted)] truncate">
                        {item.subtitle}
                      </div>
                    )}
                  </div>
                </div>
                <div className="flex items-center gap-2 shrink-0">
                  <span className="text-[10px] text-[var(--text-muted)]">{item.group}</span>
                  <ArrowRight className="h-3.5 w-3.5 text-[var(--text-muted)]" />
                </div>
              </button>
            ))
          )}
        </div>
      </div>
    </div>
  );
}
