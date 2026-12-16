import { useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { motion, useReducedMotion } from 'framer-motion';
import { Activity, BookOpen, Briefcase, CalendarDays, Check, Code2, FolderKanban, Grid2X2, House, NotebookPen, Plus, Timer, Wallet } from 'lucide-react';
import { Button } from '@/components/ui';
import { db } from '@/db/database';
import type { UserPreferences } from '@/types/domain';

const choices = [
  { label: 'Money', path: '/finance/transactions', icon: Wallet },
  { label: 'Work', path: '/work', icon: Briefcase },
  { label: 'Focus', path: '/growth/timer', icon: Timer },
  { label: 'Planner', path: '/planning/daily', icon: CalendarDays },
  { label: 'Habits', path: '/growth/habits', icon: Activity },
  { label: 'Projects', path: '/growth/projects', icon: FolderKanban },
  { label: 'Code', path: '/growth/coding', icon: Code2 },
  { label: 'Learn', path: '/growth/learning', icon: BookOpen },
  { label: 'Journal', path: '/growth/journal', icon: NotebookPen },
];
const home = { label: 'Today', path: '/', icon: House };
type Shortcuts = UserPreferences['mobileShortcuts'];

function pinned(paths: Shortcuts) {
  const left = choices.find(c => c.path === paths?.[0]) ?? choices[0]!;
  const right = choices.find(c => c.path === paths?.[1] && c !== left)
    ?? (left === choices[1] ? choices[0]! : choices[1]!);
  return [left, right] as const;
}

export function MobileDock({ shortcuts, onAdd, onMore }: {
  shortcuts: Shortcuts;
  onAdd: () => void;
  onMore: () => void;
}) {
  const reduced = useReducedMotion() || document.documentElement.hasAttribute('data-reduce-motion');
  const { pathname } = useLocation();
  const [left, right] = pinned(shortcuts);
  const active = [home, left, right].find(item => item.path === pathname ||
    (item.path === '/finance/transactions' && pathname.startsWith('/finance/')));
  const marker = <motion.span aria-hidden className="dock-marker" layoutId={reduced ? undefined : "dock-marker"}
    transition={{ type: 'spring', stiffness: 440, damping: 34 }} />;
  const link = (item: typeof home) => (
    <Link to={item.path} aria-current={active === item ? 'page' : undefined} className={active === item ? 'is-active' : undefined}>
      {active === item && marker}<item.icon size={22} strokeWidth={active === item ? 2.2 : 1.75} /><span>{item.label}</span>
    </Link>
  );
  return (
    <nav aria-label="Mobile navigation" className="app-dock no-print fixed z-40 grid grid-cols-5 items-center gap-0.5 lg:hidden">
      {link(home)}
      {link(left)}
      <button type="button" aria-label="Quick add" aria-haspopup="dialog" onClick={onAdd}>
        <span className="dock-add grid place-items-center"><Plus size={23} /></span>
      </button>
      {link(right)}
      <button type="button" aria-haspopup="dialog" onClick={onMore} className={!active ? 'is-active' : undefined}>
        {!active && marker}<Grid2X2 size={21} /><span>More</span>
      </button>
    </nav>
  );
}

export function EditDock({ shortcuts, close }: { shortcuts: Shortcuts; close: () => void }) {
  const [slots, setSlots] = useState(() => pinned(shortcuts));
  const [index, setIndex] = useState<0 | 1>(0);
  const [error, setError] = useState(false);
  const [busy, setBusy] = useState(false);
  async function save() {
    setBusy(true);
    try {
      await db.preferences.update('default', {
        mobileShortcuts: [slots[0].path, slots[1].path], updatedAt: new Date().toISOString(),
      });
      close();
    } catch {
      setError(true);
      setBusy(false);
    }
  }
  return (
    <div className="dock-editor">
      <div className="dock-slots">
        {slots.map(({ icon: Icon, label }, i) => (
          <button key={i} aria-pressed={index === i} onClick={() => setIndex(i === 0 ? 0 : 1)}>
            <Icon size={19} />{i === 0 ? 'Left' : 'Right'} · {label}
          </button>
        ))}
      </div>
      <div className="dock-options">
        {choices.map(item => (
          <button key={item.path} aria-pressed={slots[index] === item} onClick={() => {
            const other = slots[index === 0 ? 1 : 0];
            const opposite = item === other ? slots[index] : other;
            setSlots(index === 0 ? [item, opposite] : [opposite, item]);
          }}>
            <item.icon size={22} />{item.label}
          </button>
        ))}
      </div>
      {error && <p role="alert">Unable to save shortcuts. Try again.</p>}
      <Button disabled={busy} onClick={save} className="w-full"><Check size={17} /> Save shortcuts</Button>
    </div>
  );
}
