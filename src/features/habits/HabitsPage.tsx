import React, { useMemo, useState } from 'react';
import { Activity, Archive, CheckCircle2, Coffee, Plus, Trash2 } from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  Field,
  Input,
  KpiCard,
  Modal,
  PageHeader,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useHabitLogs, useHabits, usePreferences } from '@/db/hooks';
import { addDaysIso, todayIso } from '@/lib/dates';
import { computeHabitStats } from '@/lib/habitMath';
import { cn, generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { Habit, HabitFrequency } from '@/types/domain';

const HABIT_CATEGORIES = ['Learning', 'Engineering', 'Health', 'Finance', 'Mindfulness', 'Sleep'];
const DAY_LABELS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];

export default function HabitsPage() {
  const prefs = usePreferences();
  const habits = useHabits();
  const logs = useHabitLogs();
  const pushToast = useAppStore((s) => s.pushToast);

  const today = todayIso(prefs.timezone);
  const [showArchived, setShowArchived] = useState(false);

  const [modalOpen, setModalOpen] = useState(false);
  const [name, setName] = useState('');
  const [category, setCategory] = useState(HABIT_CATEGORIES[0]!);
  const [frequency, setFrequency] = useState<HabitFrequency>('daily');
  const [targetDays, setTargetDays] = useState('5');
  const [scheduledDays, setScheduledDays] = useState<number[]>([1, 2, 3, 4, 5]);
  const [reminderTime, setReminderTime] = useState('');
  const [notes, setNotes] = useState('');

  const visibleHabits = useMemo(
    () => habits.filter((h) => (showArchived ? true : !h.archived)),
    [habits, showArchived],
  );

  const statsMap = useMemo(() => {
    const map = new Map<string, ReturnType<typeof computeHabitStats>>();
    for (const h of habits) {
      map.set(h.id, computeHabitStats(h, logs, today));
    }
    return map;
  }, [habits, logs, today]);

  const activeHabits = habits.filter((h) => !h.archived);
  const completedToday = activeHabits.filter(
    (h) => statsMap.get(h.id)?.todayStatus === 'completed',
  ).length;
  const avgWeeklyPct =
    activeHabits.length > 0
      ? Math.round(
          activeHabits.reduce(
            (acc, h) => acc + (statsMap.get(h.id)?.weeklyCompletionPercent ?? 0),
            0,
          ) / activeHabits.length,
        )
      : 0;

  const heatmapDates = useMemo(() => {
    const arr: string[] = [];
    for (let i = 27; i >= 0; i--) {
      arr.push(addDaysIso(today, -i));
    }
    return arr;
  }, [today]);

  const logStatus = async (habitId: string, status: 'completed' | 'skipped') => {
    const existing = logs.find((l) => l.habitId === habitId && l.date === today);
    if (existing && existing.status === status) {
      await db.habitLogs.delete(existing.id);
      return;
    }
    await db.habitLogs.put({
      id: existing?.id ?? generateId(),
      habitId,
      date: today,
      status,
      createdAt: new Date().toISOString(),
    });
  };

  const handleCreate = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    const now = new Date().toISOString();
    const habit: Habit = {
      id: generateId(),
      name: name.trim(),
      category,
      frequency,
      targetDaysPerWeek:
        frequency === 'daily'
          ? 7
          : frequency === 'custom_days'
            ? Math.max(1, scheduledDays.length)
            : Math.min(7, Math.max(1, Number(targetDays) || 5)),
      scheduledDays: frequency === 'custom_days' ? scheduledDays : undefined,
      reminderTime: reminderTime || undefined,
      notes: notes.trim() || undefined,
      archived: false,
      createdAt: now,
      updatedAt: now,
    };
    await db.habits.put(habit);
    setModalOpen(false);
    setName('');
    setNotes('');
    pushToast({ title: 'Habit created', variant: 'success' });
  };

  const toggleArchive = async (h: Habit) => {
    await db.habits.update(h.id, {
      archived: !h.archived,
      updatedAt: new Date().toISOString(),
    });
  };

  const handleDelete = async (id: string) => {
    await db.habitLogs.where('habitId').equals(id).delete();
    await db.habits.delete(id);
    pushToast({ title: 'Habit deleted', variant: 'default' });
  };

  return (
    <div>
      <PageHeader
        title="Habit Management"
        subtitle="Built around sustainable consistency—rest days preserve streaks without burnout."
        actions={
          <>
            <label className="flex items-center gap-2 text-xs text-[var(--text-secondary)] cursor-pointer mr-2">
              <input
                type="checkbox"
                checked={showArchived}
                onChange={(e) => setShowArchived(e.target.checked)}
              />
              Show archived
            </label>
            <Button size="sm" onClick={() => setModalOpen(true)}>
              <Plus className="h-3.5 w-3.5" /> New Habit
            </Button>
          </>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6">
        <KpiCard
          label="Today's Habits"
          value={`${completedToday} / ${activeHabits.length}`}
          subtext="Completed today"
          tone="success"
          icon={<Activity className="h-4 w-4" />}
        />
        <KpiCard
          label="7-Day Consistency"
          value={`${avgWeeklyPct}%`}
          subtext="Average across active habits"
          tone="accent"
        />
        <KpiCard
          label="Sustainable Design"
          value="Rest-Safe"
          subtext="Use 'Rest Day' to protect streaks thoughtfully"
        />
      </div>

      {visibleHabits.length === 0 ? (
        <EmptyState
          icon={<Activity className="h-5 w-5" />}
          title="No habits yet"
          description="Create repeatable daily or weekly habits like Mathematics Practice, Coding, Reading, or Sleep Routine."
          action={<Button onClick={() => setModalOpen(true)}>Create First Habit</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
          {visibleHabits.map((h) => {
            const st = statsMap.get(h.id)!;
            const habitLogMap = new Map(
              logs.filter((l) => l.habitId === h.id).map((l) => [l.date, l.status]),
            );
            return (
              <Card key={h.id}>
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <div className="flex items-center gap-2">
                      <h3 className="text-sm font-semibold text-[var(--text-primary)]">{h.name}</h3>
                      <Badge variant="neutral">{h.category}</Badge>
                      {h.archived && <Badge variant="warning">Archived</Badge>}
                    </div>
                    <div className="mt-1 text-xs text-[var(--text-muted)]">
                      Target: {h.targetDaysPerWeek}d/wk
                      {h.reminderTime ? ` · Reminder ${h.reminderTime}` : ''}
                    </div>
                  </div>
                  <div className="flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => toggleArchive(h)}
                      aria-label={`Archive ${h.name}`}
                      className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] cursor-pointer"
                    >
                      <Archive className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDelete(h.id)}
                      aria-label={`Delete ${h.name}`}
                      className="rounded p-1 text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </div>

                {/* Today Actions */}
                <div className="mt-4 flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <Button
                      size="sm"
                      variant={st.todayStatus === 'completed' ? 'primary' : 'secondary'}
                      onClick={() => logStatus(h.id, 'completed')}
                    >
                      <CheckCircle2 className="h-3.5 w-3.5" />
                      {st.todayStatus === 'completed' ? 'Completed Today' : 'Mark Done'}
                    </Button>
                    <Button
                      size="sm"
                      variant={st.todayStatus === 'skipped' ? 'primary' : 'ghost'}
                      onClick={() => logStatus(h.id, 'skipped')}
                    >
                      <Coffee className="h-3.5 w-3.5" />
                      {st.todayStatus === 'skipped' ? 'Rest Day Logged' : 'Rest / Skip'}
                    </Button>
                  </div>

                  <div className="flex items-center gap-2 text-xs">
                    <Badge variant="accent">Streak: {st.currentStreak}d</Badge>
                    <Badge variant="neutral">Best: {st.longestStreak}d</Badge>
                  </div>
                </div>

                {/* 28-day Mini Calendar Heatmap */}
                <div className="mt-4 border-t border-[var(--border-subtle)] pt-3">
                  <div className="flex justify-between text-[11px] text-[var(--text-muted)] mb-2">
                    <span>Last 28 days</span>
                    <span>
                      7d: {st.weeklyCompleted}/{st.weeklyTarget} ({st.weeklyCompletionPercent}%)
                    </span>
                  </div>
                  <div className="grid grid-cols-14 gap-1">
                    {heatmapDates.map((d) => {
                      const status = habitLogMap.get(d);
                      return (
                        <div
                          key={d}
                          title={`${d}: ${status ?? 'unlogged'}`}
                          className={cn(
                            'h-4 rounded-xs border border-[var(--border-subtle)]',
                            status === 'completed' && 'bg-[var(--success)] border-transparent',
                            status === 'skipped' && 'bg-[var(--warning)]/60 border-transparent',
                            !status && 'bg-[var(--bg-elevated)]',
                          )}
                        />
                      );
                    })}
                  </div>
                </div>
              </Card>
            );
          })}
        </div>
      )}

      <Modal open={modalOpen} onClose={() => setModalOpen(false)} title="Create Habit">
        <form onSubmit={handleCreate} className="space-y-4">
          <Field label="Habit Name">
            <Input
              required
              placeholder="e.g. Mathematics Practice"
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Category">
              <Select value={category} onChange={(e) => setCategory(e.target.value)}>
                {HABIT_CATEGORIES.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Schedule Type">
              <Select
                value={frequency}
                onChange={(e) => setFrequency(e.target.value as HabitFrequency)}
              >
                <option value="daily">Daily</option>
                <option value="weekly">N Days / Week</option>
                <option value="custom_days">Specific Days</option>
              </Select>
            </Field>
          </div>

          {frequency === 'weekly' && (
            <Field label="Target Days per Week (1-7)">
              <Input
                type="number"
                min="1"
                max="7"
                value={targetDays}
                onChange={(e) => setTargetDays(e.target.value)}
              />
            </Field>
          )}

          {frequency === 'custom_days' && (
            <Field label="Select Scheduled Days">
              <div className="flex flex-wrap gap-1.5 pt-1">
                {DAY_LABELS.map((lbl, idx) => {
                  const active = scheduledDays.includes(idx);
                  return (
                    <button
                      key={lbl}
                      type="button"
                      onClick={() =>
                        setScheduledDays((prev) =>
                          prev.includes(idx) ? prev.filter((x) => x !== idx) : [...prev, idx],
                        )
                      }
                      className={`rounded-md px-2.5 py-1 text-xs cursor-pointer ${
                        active
                          ? 'bg-[var(--accent)] text-white'
                          : 'bg-[var(--bg-elevated)] text-[var(--text-secondary)]'
                      }`}
                    >
                      {lbl}
                    </button>
                  );
                })}
              </div>
            </Field>
          )}

          <Field label="Optional Reminder Time">
            <Input
              type="time"
              value={reminderTime}
              onChange={(e) => setReminderTime(e.target.value)}
            />
          </Field>
          <Field label="Notes (Optional)">
            <Textarea value={notes} onChange={(e) => setNotes(e.target.value)} />
          </Field>

          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Create Habit</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
