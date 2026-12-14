import React, { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  ArrowDown,
  ArrowUp,
  CheckCircle2,
  Circle,
  Clock,
  Moon,
  Plus,
  Trash2,
} from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  CardHeader,
  EmptyState,
  Field,
  Input,
  Modal,
  PageHeader,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useGoals, usePlannerTasks, usePreferences } from '@/db/hooks';
import {
  addDaysIso,
  detectScheduleConflicts,
  formatDurationFromTimes,
  getWeekBounds,
  timeToMinutes,
  todayIso,
  formatReadableDate,
} from '@/lib/dates';
import { cn, generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { plannerTaskSchema } from '@/types/schemas';
import type { PlannerBlockType, PlannerTask, PriorityLevel, TaskStatus } from '@/types/domain';

export default function DailyPlannerPage() {
  const prefs = usePreferences();
  const tasks = usePlannerTasks();
  const goals = useGoals();
  const pushToast = useAppStore((s) => s.pushToast);
  const [searchParams, setSearchParams] = useSearchParams();

  const today = todayIso(prefs.timezone);
  const dateParam = searchParams.get('date');
  const linkedDate = dateParam && /^\d{4}-\d{2}-\d{2}$/.test(dateParam) &&
    Number.isFinite(Date.parse(dateParam)) ? dateParam : null;
  const requestedNew = searchParams.get('new') === '1';
  const [selectedDate, setSelectedDate] = useState(linkedDate ?? today);
  const [viewMode, setViewMode] = useState<'daily' | 'weekly'>('daily');

  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<PlannerTask | null>(null);
  const [title, setTitle] = useState('');
  const [category, setCategory] = useState(prefs.customTaskCategories[0] ?? 'Deep Work');
  const [priority, setPriority] = useState<PriorityLevel>('medium');
  const [blockType, setBlockType] = useState<PlannerBlockType>('task');
  const [date, setDate] = useState(today);
  const [dueDate, setDueDate] = useState('');
  const [startTime, setStartTime] = useState('');
  const [endTime, setEndTime] = useState('');
  const [recurrence, setRecurrence] = useState<'none' | 'daily' | 'weekly'>('none');
  const [linkedGoalId, setLinkedGoalId] = useState('');
  const [notes, setNotes] = useState('');
  const [error, setError] = useState('');

  // Conflict detection spans +/- 1 day so overnight shifts crossing midnight are caught accurately
  const conflictIds = useMemo(() => {
    const windowStart = addDaysIso(selectedDate, -1);
    const windowEnd = addDaysIso(selectedDate, 7);
    const candidateBlocks = tasks.filter(
      (t) => t.date >= windowStart && t.date <= windowEnd && t.startTime && t.endTime,
    );
    const pairs = detectScheduleConflicts(candidateBlocks);
    const set = new Set<string>();
    for (const [a, b] of pairs) {
      set.add(a);
      set.add(b);
    }
    return set;
  }, [tasks, selectedDate]);

  const dayTasks = useMemo(
    () => tasks.filter((t) => t.date === selectedDate),
    [tasks, selectedDate],
  );

  const weekBounds = useMemo(() => getWeekBounds(selectedDate), [selectedDate]);
  const weekDays = useMemo(() => {
    const arr: string[] = [];
    for (let i = 0; i < 7; i++) arr.push(addDaysIso(weekBounds.start, i));
    return arr;
  }, [weekBounds]);

  const openModal = (task?: PlannerTask, defaultDate = selectedDate) => {
    if (task) {
      setEditing(task);
      setTitle(task.title);
      setCategory(task.category);
      setPriority(task.priority);
      setBlockType(task.blockType);
      setDate(task.date);
      setDueDate(task.dueDate ?? '');
      setStartTime(task.startTime ?? '');
      setEndTime(task.endTime ?? '');
      setRecurrence(task.recurrence);
      setLinkedGoalId(task.linkedGoalId ?? '');
      setNotes(task.notes ?? '');
    } else {
      setEditing(null);
      setTitle('');
      setCategory(prefs.customTaskCategories[0] ?? 'Deep Work');
      setPriority('medium');
      setBlockType('task');
      setDate(defaultDate);
      setDueDate('');
      setStartTime('09:00');
      setEndTime('10:30');
      setRecurrence('none');
      setLinkedGoalId('');
      setNotes('');
    }
    setError('');
    setModalOpen(true);
  };

  const isOvernightPreview =
    Boolean(startTime && endTime) && timeToMinutes(endTime) <= timeToMinutes(startTime);

  useEffect(() => {
    if (linkedDate) {
      setSelectedDate(linkedDate);
      setViewMode('daily');
    }
    if (!requestedNew) return;
    setSelectedDate(linkedDate ?? today);
    setViewMode('daily');
    openModal(undefined, linkedDate ?? today);
    setSearchParams((previous) => {
      const next = new URLSearchParams(previous);
      next.delete('new');
      return next;
    }, { replace: true });
  }, [linkedDate, requestedNew, today, setSearchParams]);

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const now = new Date().toISOString();
    const crossesMidnight =
      startTime && endTime ? timeToMinutes(endTime) <= timeToMinutes(startTime) : false;

    const payload: PlannerTask = {
      id: editing?.id ?? generateId(),
      title: title.trim(),
      category,
      priority,
      status: editing?.status ?? 'todo',
      date,
      dueDate: dueDate || undefined,
      startTime: startTime || undefined,
      endTime: endTime || undefined,
      crossesMidnight: crossesMidnight || undefined,
      blockType,
      recurrence,
      linkedGoalId: linkedGoalId || undefined,
      notes: notes.trim() || undefined,
      order: editing?.order ?? tasks.length,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    };

    const parsed = plannerTaskSchema.safeParse(payload);
    if (!parsed.success) {
      setError(parsed.error.issues[0]?.message ?? 'Invalid task or schedule.');
      return;
    }

    await db.tasks.put(parsed.data);
    setModalOpen(false);
    pushToast({ title: editing ? 'Schedule updated' : 'Added to planner', variant: 'success' });
  };

  const toggleStatus = async (task: PlannerTask) => {
    const next: TaskStatus = task.status === 'done' ? 'todo' : 'done';
    await db.tasks.update(task.id, { status: next, updatedAt: new Date().toISOString() });
  };

  const reorderTask = async (task: PlannerTask, direction: -1 | 1) => {
    const idx = dayTasks.findIndex((t) => t.id === task.id);
    const swapIdx = idx + direction;
    if (idx < 0 || swapIdx < 0 || swapIdx >= dayTasks.length) return;
    const target = dayTasks[swapIdx]!;
    await db.tasks.update(task.id, { order: target.order });
    await db.tasks.update(target.id, { order: task.order });
  };

  const handleDelete = async (id: string) => {
    await db.tasks.delete(id);
    pushToast({ title: 'Task removed', variant: 'default' });
  };

  const dayConflictsCount = dayTasks.filter((t) => conflictIds.has(t.id)).length;

  return (
    <div>
      <PageHeader
        title="Planner"
        actions={
          <>
            <div className="inline-flex rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-0.5">
              {(['daily', 'weekly'] as const).map((m) => (
                <button
                  key={m}
                  type="button"
                  onClick={() => setViewMode(m)}
                  className={cn(
                    'rounded-md px-3 py-1 text-xs font-medium capitalize cursor-pointer',
                    viewMode === m
                      ? 'bg-[var(--bg-surface)] text-[var(--text-primary)]'
                      : 'text-[var(--text-muted)]',
                  )}
                >
                  {m}
                </button>
              ))}
            </div>
            <Input
              type="date"
              value={selectedDate}
              onChange={(e) => setSelectedDate(e.target.value)}
              className="w-40"
            />
            <Button size="sm" onClick={() => openModal()}>
              <Plus className="h-3.5 w-3.5" /> Add Time Block
            </Button>
          </>
        }
      />

      {dayConflictsCount > 0 && (
        <div className="mb-5 flex items-center gap-3 rounded-xl border border-[var(--warning)]/40 bg-[var(--warning-soft)] px-4 py-3 text-xs text-[var(--warning)]">
          <AlertTriangle className="h-4 w-4 shrink-0" />
          <span>
            <strong>Schedule Conflict Detected:</strong> {dayConflictsCount} time block(s) overlap (including any overnight shifts spanning midnight).
          </span>
        </div>
      )}

      {viewMode === 'weekly' ? (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-4 xl:grid-cols-7 gap-3">
          {weekDays.map((d) => {
            const list = tasks.filter((t) => t.date === d);
            return (
              <Card key={d} className="p-3">
                <div className="flex items-center justify-between mb-2 pb-2 border-b border-[var(--border-subtle)]">
                  <button
                    type="button"
                    onClick={() => {
                      setSelectedDate(d);
                      setViewMode('daily');
                    }}
                    className="text-xs font-semibold hover:text-[var(--accent)] cursor-pointer"
                  >
                    {d === today ? `${d.slice(5)} (Today)` : d.slice(5)}
                  </button>
                  <button
                    type="button"
                    onClick={() => openModal(undefined, d)}
                    className="text-[var(--text-muted)] hover:text-[var(--text-primary)] cursor-pointer"
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                </div>
                {list.length === 0 ? (
                  <p className="text-[11px] text-[var(--text-muted)] py-3">Open day</p>
                ) : (
                  <div className="space-y-2">
                    {list.map((t) => (
                      <div
                        key={t.id}
                        onClick={() => openModal(t)}
                        className={cn(
                          'rounded-lg border p-2 text-xs cursor-pointer',
                          conflictIds.has(t.id)
                            ? 'border-[var(--warning)] bg-[var(--warning-soft)]'
                            : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)]',
                        )}
                      >
                        <div className="font-medium truncate">{t.title}</div>
                        {t.startTime && (
                          <div className="mt-0.5 text-[10px] font-mono-num text-[var(--text-muted)]">
                            {t.startTime}–{t.endTime}
                            {t.crossesMidnight ? ' (+1d)' : ''}
                          </div>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </Card>
            );
          })}
        </div>
      ) : dayTasks.length === 0 ? (
        <EmptyState
          icon={<Clock className="h-5 w-5" />}
          title={`No tasks or time blocks on ${selectedDate}`}
          description="Schedule study blocks, work shifts (including overnight shifts crossing midnight), breaks, or deadlines."
          action={<Button onClick={() => openModal()}>Add First Time Block</Button>}
        />
      ) : (
        <Card>
          <CardHeader
            title={formatReadableDate(selectedDate, { weekday: 'long', year: undefined })}
            subtitle={`${dayTasks.filter((t) => t.status === 'done').length}/${dayTasks.length} completed`}
          />
          <div className="space-y-2.5">
            {dayTasks.map((task, idx) => {
              const hasConflict = conflictIds.has(task.id);
              const dur = formatDurationFromTimes(
                task.startTime,
                task.endTime,
                task.crossesMidnight,
              );
              return (
                <div
                  key={task.id}
                  className={cn(
                    'schedule-entry flex flex-wrap items-center justify-between gap-2 rounded-xl border p-3',
                    hasConflict
                      ? 'border-[var(--warning)] bg-[var(--warning-soft)]/40'
                      : 'border-[var(--border-subtle)] bg-[var(--bg-elevated)]',
                  )}
                >
                  <div className="flex items-start gap-3 min-w-0">
                    <button
                      type="button"
                      onClick={() => toggleStatus(task)}
                      aria-label={`Toggle ${task.title}`}
                      aria-pressed={task.status === 'done'}
                      className="task-toggle"
                    >
                      {task.status === 'done' ? (
                        <CheckCircle2 className="h-4 w-4 text-[var(--success)]" />
                      ) : (
                        <Circle className="h-4 w-4 text-[var(--text-muted)]" />
                      )}
                    </button>
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <button
                          type="button"
                          onClick={() => openModal(task)}
                          className={cn(
                            'text-xs font-semibold text-left hover:text-[var(--accent)] cursor-pointer',
                            task.status === 'done' && 'line-through text-[var(--text-muted)]',
                          )}
                        >
                          {task.title}
                        </button>
                        <Badge variant="neutral">{task.blockType.replace('_', ' ')}</Badge>
                        <Badge
                          variant={
                            task.priority === 'high'
                              ? 'danger'
                              : task.priority === 'medium'
                                ? 'warning'
                                : 'neutral'
                          }
                        >
                          {task.priority}
                        </Badge>
                        {task.crossesMidnight && (
                          <Badge variant="accent">
                            <Moon className="h-3 w-3" /> Overnight (+1d)
                          </Badge>
                        )}
                        {hasConflict && <Badge variant="warning">Overlap</Badge>}
                      </div>
                      <div className="mt-1 text-[11px] text-[var(--text-muted)] flex flex-wrap gap-3">
                        {task.startTime && (
                          <span className="font-mono-num">
                            {task.startTime}{task.endTime && ` → ${task.endTime} (${dur})`}
                          </span>
                        )}
                        <span>{task.category}</span>
                        {task.dueDate && <span>Due: {task.dueDate}</span>}
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center gap-1 shrink-0">
                    <button
                      type="button"
                      disabled={idx === 0}
                      onClick={() => reorderTask(task, -1)}
                      className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] disabled:opacity-30 cursor-pointer"
                      aria-label="Move up"
                    >
                      <ArrowUp className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      disabled={idx === dayTasks.length - 1}
                      onClick={() => reorderTask(task, 1)}
                      className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-hover)] disabled:opacity-30 cursor-pointer"
                      aria-label="Move down"
                    >
                      <ArrowDown className="h-3.5 w-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => handleDelete(task.id)}
                      className="rounded p-1 text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                      aria-label={`Delete ${task.title}`}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        </Card>
      )}

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? 'Edit Time Block / Task' : 'Add Time Block / Task'}
      >
        <form onSubmit={handleSave} className="space-y-4">
          <Field label="Title">
            <Input
              required
              placeholder="e.g. Night Shift, Deep Study, Meal Break"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Block Type">
              <Select
                value={blockType}
                onChange={(e) => setBlockType(e.target.value as PlannerBlockType)}
              >
                <option value="task">Task</option>
                <option value="study">Study Session</option>
                <option value="work_shift">Work Shift</option>
                <option value="personal">Personal / Meal / Sleep</option>
                <option value="break">Break</option>
              </Select>
            </Field>
            <Field label="Category">
              <Select value={category} onChange={(e) => setCategory(e.target.value)}>
                {prefs.customTaskCategories.map((c) => (
                  <option key={c} value={c}>
                    {c}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Priority">
              <Select
                value={priority}
                onChange={(e) => setPriority(e.target.value as PriorityLevel)}
              >
                <option value="high">High</option>
                <option value="medium">Medium</option>
                <option value="low">Low</option>
              </Select>
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Scheduled Date">
              <Input type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
            </Field>
            <Field label="Deadline (Optional)">
              <Input type="date" value={dueDate} onChange={(e) => setDueDate(e.target.value)} />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Start Time (Optional)">
              <Input type="time" value={startTime} onChange={(e) => setStartTime(e.target.value)} />
            </Field>
            <Field
              label="End Time (Optional)"
              hint={
                isOvernightPreview
                  ? 'Ends after midnight — automatically treated as next day (+1d).'
                  : undefined
              }
            >
              <Input type="time" value={endTime} onChange={(e) => setEndTime(e.target.value)} />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Recurrence">
              <Select
                value={recurrence}
                onChange={(e) => setRecurrence(e.target.value as 'none' | 'daily' | 'weekly')}
              >
                <option value="none">One-time</option>
                <option value="daily">Daily</option>
                <option value="weekly">Weekly</option>
              </Select>
            </Field>
            <Field label="Link Life Goal (Opt.)">
              <Select value={linkedGoalId} onChange={(e) => setLinkedGoalId(e.target.value)}>
                <option value="">None</option>
                {goals.map((g) => (
                  <option key={g.id} value={g.id}>
                    {g.title}
                  </option>
                ))}
              </Select>
            </Field>
          </div>

          <Field label="Notes">
            <Textarea value={notes} onChange={(e) => setNotes(e.target.value)} />
          </Field>

          {error && <p className="text-xs text-[var(--danger)]">{error}</p>}

          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Block</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
