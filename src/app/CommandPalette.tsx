import React, { useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate } from 'react-router-dom';
import { ArrowUpRight, Briefcase, Moon, PlusCircle, ReceiptText, Search, Sun, Timer } from 'lucide-react';
import { ALL_NAV_ITEMS } from '@/components/layout/navigation';
import { Input, Modal } from '@/components/ui';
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
      const focus = setTimeout(() => inputRef.current?.focus(), 10);
      return () => clearTimeout(focus);
    }
  }, [open]);

  const actions: CommandAction[] = useMemo(() => {
    const quick: CommandAction[] = [
      {
        id: 'qa-expense',
        label: 'Quick Expense',
        group: 'Quick Actions',
        keywords: 'add expense upi food petrol spend',
        icon: <ReceiptText className="h-4 w-4 text-[var(--accent)]" />,
        run: () => navigate('/finance/quick-expense'),
      },
      {
        id: 'qa-work',
        label: 'Log work day',
        group: 'Quick Actions',
        keywords: 'attendance shift leave work',
        icon: <Briefcase className="h-4 w-4 text-[var(--accent)]" />,
        run: () => navigate('/work?log=today'),
      },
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
        run: () => navigate('/planning/daily?new=1'),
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
        label: item.path === '/' ? 'Home' : item.label,
        group: 'Navigation',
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
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIndex((i) => Math.min(filtered.length - 1, i + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIndex((i) => Math.max(0, i - 1));
    } else if (e.key === 'Enter' && e.target === inputRef.current) {
      e.preventDefault();
      execute(filtered[activeIndex]);
    }
  };

  return (
    <Modal open={open} onClose={() => setOpen(false)} title="Search LIFE OS" maxWidthClass="max-w-xl">
      <div onKeyDown={handleKeyDown}>
        <div className="relative mb-3">
          <Search className="absolute left-3 top-3.5 h-4 w-4 text-[var(--text-muted)]" />
          <Input
            ref={inputRef}
            aria-label="Search pages and actions"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search pages and actions"
            className="pl-9"
          />
        </div>

        <div className="max-h-[48dvh] space-y-1 overflow-y-auto">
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
                  'flex min-h-11 w-full items-center justify-between gap-3 rounded-xl px-3 py-2 text-left transition-colors cursor-pointer',
                  idx === activeIndex ? 'bg-[var(--accent-soft)]' : 'hover:bg-[var(--bg-elevated)]',
                )}
              >
                <div className="flex items-center gap-3 min-w-0">
                  {item.icon}
                  <div className="min-w-0">
                    <div className="text-sm font-bold text-[var(--text-primary)]">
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
                  <span className="hidden text-[11px] text-[var(--text-muted)] sm:inline">{item.group}</span>
                  <ArrowUpRight className="h-3.5 w-3.5 text-[var(--text-muted)]" />
                </div>
              </button>
            ))
          )}
        </div>
      </div>
    </Modal>
  );
}
