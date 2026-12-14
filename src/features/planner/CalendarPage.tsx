import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { ChevronLeft, ChevronRight } from 'lucide-react';
import { Badge, Button, Card, PageHeader } from '@/components/ui';
import {
  useGoals,
  useLoans,
  usePlannerTasks,
  usePreferences,
  useProjects,
} from '@/db/hooks';
import { addMonthsIso, currentMonthIso, formatMonthLabel, formatReadableDate, getDaysInMonth, todayIso } from '@/lib/dates';
import { cn } from '@/lib/utils';

export default function CalendarPage() {
  const prefs = usePreferences();
  const tasks = usePlannerTasks();
  const goals = useGoals();
  const projects = useProjects();
  const loans = useLoans();

  const today = todayIso(prefs.timezone);
  const [month, setMonth] = useState(currentMonthIso(prefs.timezone));

  const gridDays = useMemo(() => {
    const daysCount = getDaysInMonth(month);
    const [y, m] = month.split('-').map(Number);
    const firstDow = new Date(Date.UTC(y ?? 2026, (m ?? 1) - 1, 1)).getUTCDay(); // 0=Sun
    const cells: Array<{ date: string | null; dayNum: number | null }> = [];
    for (let i = 0; i < firstDow; i++) cells.push({ date: null, dayNum: null });
    for (let d = 1; d <= daysCount; d++) {
      cells.push({
        date: `${month}-${String(d).padStart(2, '0')}`,
        dayNum: d,
      });
    }
    return cells;
  }, [month]);

  const eventsByDate = useMemo(() => {
    const map = new Map<string, Array<{ label: string; kind: 'task' | 'goal' | 'emi' | 'project' }>>();
    const push = (date: string, label: string, kind: 'task' | 'goal' | 'emi' | 'project') => {
      if (!date.startsWith(month)) return;
      const list = map.get(date) ?? [];
      list.push({ label, kind });
      map.set(date, list);
    };

    for (const t of tasks) push(t.date, t.title, 'task');
    for (const g of goals) if (g.targetDate) push(g.targetDate, `Goal: ${g.title}`, 'goal');
    for (const p of projects) if (p.deadline) push(p.deadline, `Project: ${p.title}`, 'project');

    const daysInM = getDaysInMonth(month);
    for (const l of loans) {
      const clampedDay = Math.min(daysInM, l.paymentDay);
      push(`${month}-${String(clampedDay).padStart(2, '0')}`, `EMI: ${l.name}`, 'emi');
    }

    return map;
  }, [month, tasks, goals, projects, loans]);

  return (
    <div>
      <PageHeader
        title="Calendar"
        actions={
          <div className="flex items-center gap-2">
            <Button
              size="sm"
              variant="secondary"
              aria-label="Previous month"
              onClick={() => setMonth((m) => addMonthsIso(m, -1))}
            >
              <ChevronLeft className="h-4 w-4" />
            </Button>
            <span className="text-sm font-semibold min-w-[140px] text-center">
              {formatMonthLabel(month)}
            </span>
            <Button
              size="sm"
              variant="secondary"
              aria-label="Next month"
              onClick={() => setMonth((m) => addMonthsIso(m, 1))}
            >
              <ChevronRight className="h-4 w-4" />
            </Button>
          </div>
        }
      />

      <Card className="p-3 sm:p-4">
        <div className="grid grid-cols-7 gap-2 pb-2 text-center text-[11px] font-semibold text-[var(--text-muted)]">
          {['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].map((d) => (
            <div key={d}>{d}</div>
          ))}
        </div>

        <div className="month-grid grid grid-cols-7 gap-1 sm:gap-2">
          {gridDays.map((cell, idx) => {
            if (!cell.date) {
              return <div key={idx} className="min-h-[82px] rounded-lg bg-transparent" />;
            }
            const items = eventsByDate.get(cell.date) ?? [];
            const isToday = cell.date === today;
            return (
              <Link
                key={cell.date}
                to={`/planning/daily?date=${cell.date}`}
                aria-current={isToday ? 'date' : undefined}
                aria-label={`${formatReadableDate(cell.date)}, ${items.length} events`}
                className={cn(
                  'min-h-[84px] rounded-lg border p-1.5 cursor-pointer transition-colors hover:border-[var(--border-strong)]',
                  isToday
                    ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                    : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)]',
                )}
              >
                <div className="flex items-center justify-between">
                  <span
                    className={cn(
                      'text-[11px] font-mono-num font-semibold',
                      isToday ? 'text-[var(--accent)]' : 'text-[var(--text-secondary)]',
                    )}
                  >
                    {cell.dayNum}
                  </span>
                  {items.length > 0 && <Badge variant="neutral">{items.length}</Badge>}
                </div>
                <div className="mt-1 space-y-1">
                  {items.slice(0, 3).map((ev, i) => (
                    <div
                      key={i}
                      className={cn(
                        'truncate rounded px-1 py-0.5 text-[10px] font-medium',
                        ev.kind === 'emi' && 'bg-[var(--warning-soft)] text-[var(--warning)]',
                        ev.kind === 'goal' && 'bg-[var(--success-soft)] text-[var(--success)]',
                        ev.kind === 'project' && 'bg-[var(--accent-soft)] text-[var(--accent)]',
                        ev.kind === 'task' && 'bg-[var(--bg-surface)] text-[var(--text-primary)]',
                      )}
                    >
                      {ev.label}
                    </div>
                  ))}
                  {items.length > 3 && (
                    <div className="text-[10px] text-[var(--text-muted)]">
                      +{items.length - 3} more
                    </div>
                  )}
                </div>
              </Link>
            );
          })}
        </div>
      </Card>
    </div>
  );
}
