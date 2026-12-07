import React, { useMemo, useState } from 'react';
import { CheckSquare, Compass, Plus, Square, Target, Trash2 } from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  Field,
  Input,
  Modal,
  PageHeader,
  ProgressBar,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useGoals, usePreferences, useSavingsGoals, useSubjects } from '@/db/hooks';
import { cn, generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { GoalHorizon, GoalStatus, LifeGoal, MilestoneItem, PriorityLevel } from '@/types/domain';

const HORIZONS: Array<{ id: GoalHorizon; label: string }> = [
  { id: 'short_term', label: 'Short-Term' },
  { id: 'monthly', label: 'Monthly' },
  { id: 'quarterly', label: 'Quarterly' },
  { id: 'yearly', label: 'Yearly' },
  { id: 'long_term', label: 'Long-Term Life' },
];

const CATEGORIES = ['Education', 'Career & Wealth', 'Finance', 'Personal Development', 'Health'];

export default function LifeGoalsPage() {
  usePreferences();
  const goals = useGoals();
  const savingsGoals = useSavingsGoals();
  const subjects = useSubjects();
  const pushToast = useAppStore((s) => s.pushToast);

  const [viewMode, setViewMode] = useState<'roadmap' | 'list'>('roadmap');
  const [filterStatus, setFilterStatus] = useState<'all' | GoalStatus>('active');

  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<LifeGoal | null>(null);
  const [title, setTitle] = useState('');
  const [horizon, setHorizon] = useState<GoalHorizon>('quarterly');
  const [category, setCategory] = useState(CATEGORIES[0]!);
  const [priority, setPriority] = useState<PriorityLevel>('high');
  const [targetDate, setTargetDate] = useState('');
  const [linkedSavingsId, setLinkedSavingsId] = useState('');
  const [linkedSubjectId, setLinkedSubjectId] = useState('');
  const [milestonesRaw, setMilestonesRaw] = useState('');
  const [notes, setNotes] = useState('');

  const visibleGoals = useMemo(
    () => (filterStatus === 'all' ? goals : goals.filter((g) => g.status === filterStatus)),
    [goals, filterStatus],
  );

  const savingsMap = useMemo(() => new Map(savingsGoals.map((s) => [s.id, s.name])), [savingsGoals]);
  const subjectMap = useMemo(() => new Map(subjects.map((s) => [s.id, s.name])), [subjects]);

  const openModal = (g?: LifeGoal, defaultHorizon: GoalHorizon = 'quarterly') => {
    if (g) {
      setEditing(g);
      setTitle(g.title);
      setHorizon(g.horizon);
      setCategory(g.category);
      setPriority(g.priority);
      setTargetDate(g.targetDate ?? '');
      setLinkedSavingsId(g.linkedSavingsGoalId ?? '');
      setLinkedSubjectId(g.linkedSubjectId ?? '');
      setMilestonesRaw(g.milestones.map((m) => m.title).join('\n'));
      setNotes(g.notes ?? '');
    } else {
      setEditing(null);
      setTitle('');
      setHorizon(defaultHorizon);
      setCategory(CATEGORIES[0]!);
      setPriority('high');
      setTargetDate('');
      setLinkedSavingsId('');
      setLinkedSubjectId('');
      setMilestonesRaw('');
      setNotes('');
    }
    setModalOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    const now = new Date().toISOString();
    const existingMap = new Map(editing?.milestones.map((m) => [m.title, m]) ?? []);
    const milestones: MilestoneItem[] = milestonesRaw
      .split('\n')
      .map((l) => l.trim())
      .filter(Boolean)
      .map((line) => existingMap.get(line) ?? { id: generateId(), title: line, done: false });

    const doneCount = milestones.filter((m) => m.done).length;
    const progressPercent =
      milestones.length > 0
        ? Math.round((doneCount / milestones.length) * 100)
        : editing?.progressPercent ?? 0;

    await db.goals.put({
      id: editing?.id ?? generateId(),
      title: title.trim(),
      horizon,
      category,
      priority,
      targetDate: targetDate || undefined,
      status: progressPercent === 100 ? 'completed' : editing?.status ?? 'active',
      progressPercent,
      milestones,
      linkedSavingsGoalId: linkedSavingsId || undefined,
      linkedSubjectId: linkedSubjectId || undefined,
      notes: notes.trim() || undefined,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    });
    setModalOpen(false);
    pushToast({ title: editing ? 'Goal updated' : 'Goal added to Life Roadmap', variant: 'success' });
  };

  const toggleMilestone = async (goal: LifeGoal, milestoneId: string) => {
    const updated = goal.milestones.map((m) =>
      m.id === milestoneId ? { ...m, done: !m.done } : m,
    );
    const done = updated.filter((m) => m.done).length;
    const pct = updated.length > 0 ? Math.round((done / updated.length) * 100) : goal.progressPercent;
    await db.goals.update(goal.id, {
      milestones: updated,
      progressPercent: pct,
      status: pct === 100 ? 'completed' : 'active',
      updatedAt: new Date().toISOString(),
    });
  };

  const handleDelete = async (id: string) => {
    await db.goals.delete(id);
    pushToast({ title: 'Goal deleted', variant: 'default' });
  };

  const renderGoalCard = (g: LifeGoal) => (
    <Card key={g.id} className="p-4">
      <div className="flex items-start justify-between gap-2">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-1.5">
            <Badge
              variant={
                g.priority === 'high' ? 'danger' : g.priority === 'medium' ? 'warning' : 'neutral'
              }
            >
              {g.priority}
            </Badge>
            <Badge variant="neutral">{g.category}</Badge>
            {g.status === 'completed' && <Badge variant="success">Achieved</Badge>}
          </div>
          <button
            type="button"
            onClick={() => openModal(g)}
            className="mt-2 block text-left text-sm font-semibold text-[var(--text-primary)] hover:text-[var(--accent)] cursor-pointer"
          >
            {g.title}
          </button>
        </div>
        <button
          type="button"
          onClick={() => handleDelete(g.id)}
          className="text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
          aria-label={`Delete ${g.title}`}
        >
          <Trash2 className="h-3.5 w-3.5" />
        </button>
      </div>

      <div className="mt-3 space-y-1.5">
        <div className="flex justify-between text-xs">
          <span className="text-[var(--text-muted)]">
            {g.targetDate ? `Target: ${g.targetDate}` : 'Flexible timeline'}
          </span>
          <span className="font-mono-num font-medium">{g.progressPercent}%</span>
        </div>
        <ProgressBar
          value={g.progressPercent}
          color={g.status === 'completed' ? 'var(--success)' : 'var(--accent)'}
        />
      </div>

      {(g.linkedSavingsGoalId || g.linkedSubjectId) && (
        <div className="mt-2.5 flex flex-wrap gap-1.5 text-[11px]">
          {g.linkedSavingsGoalId && (
            <Badge variant="success">
              Savings: {savingsMap.get(g.linkedSavingsGoalId) ?? 'Linked'}
            </Badge>
          )}
          {g.linkedSubjectId && (
            <Badge variant="accent">
              Subject: {subjectMap.get(g.linkedSubjectId) ?? 'Linked'}
            </Badge>
          )}
        </div>
      )}

      {g.milestones.length > 0 && (
        <ul className="mt-3 space-y-1.5 border-t border-[var(--border-subtle)] pt-2.5">
          {g.milestones.map((m) => (
            <li key={m.id}>
              <button
                type="button"
                onClick={() => toggleMilestone(g, m.id)}
                className="flex items-center gap-2 text-left text-xs text-[var(--text-secondary)] cursor-pointer"
              >
                {m.done ? (
                  <CheckSquare className="h-3.5 w-3.5 text-[var(--success)] shrink-0" />
                ) : (
                  <Square className="h-3.5 w-3.5 text-[var(--text-muted)] shrink-0" />
                )}
                <span className={m.done ? 'line-through text-[var(--text-muted)]' : ''}>
                  {m.title}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );

  return (
    <div>
      <PageHeader
        title="Life Goals & Roadmap"
        subtitle="Connect short-term sprints to long-term financial, educational, and career milestones."
        actions={
          <>
            <div className="inline-flex rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-0.5">
              {(['roadmap', 'list'] as const).map((m) => (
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
                  {m === 'roadmap' ? 'Life Roadmap' : 'All Goals'}
                </button>
              ))}
            </div>
            <Select
              value={filterStatus}
              onChange={(e) => setFilterStatus(e.target.value as 'all' | GoalStatus)}
              className="w-32"
            >
              <option value="active">Active</option>
              <option value="completed">Completed</option>
              <option value="all">All</option>
            </Select>
            <Button size="sm" onClick={() => openModal()}>
              <Plus className="h-3.5 w-3.5" /> New Goal
            </Button>
          </>
        }
      />

      {visibleGoals.length === 0 ? (
        <EmptyState
          icon={<Target className="h-5 w-5" />}
          title="No life goals in this view"
          description="Break long-term ambitions into quarterly, monthly, and actionable milestones."
          action={<Button onClick={() => openModal()}>Create First Goal</Button>}
        />
      ) : viewMode === 'roadmap' ? (
        <div className="space-y-6">
          {HORIZONS.map((h) => {
            const group = visibleGoals.filter((g) => g.horizon === h.id);
            if (group.length === 0) return null;
            return (
              <div key={h.id} className="relative pl-6 border-l-2 border-[var(--border-strong)]">
                <div className="absolute -left-[9px] top-0.5 h-4 w-4 rounded-full bg-[var(--accent)] border-2 border-[var(--bg-canvas)]" />
                <div className="mb-3 flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <Compass className="h-4 w-4 text-[var(--accent)]" />
                    <h2 className="text-sm font-semibold text-[var(--text-primary)]">{h.label}</h2>
                    <Badge variant="neutral">{group.length}</Badge>
                  </div>
                  <Button size="sm" variant="ghost" onClick={() => openModal(undefined, h.id)}>
                    + Add {h.label}
                  </Button>
                </div>
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
                  {group.map(renderGoalCard)}
                </div>
              </div>
            );
          })}
        </div>
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {visibleGoals.map(renderGoalCard)}
        </div>
      )}

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? 'Edit Life Goal' : 'Create Life Goal'}
      >
        <form onSubmit={handleSave} className="space-y-4">
          <Field label="Goal Title">
            <Input
              required
              placeholder="e.g. Master Embedded Systems & Build 6-Month Emergency Fund"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Horizon">
              <Select
                value={horizon}
                onChange={(e) => setHorizon(e.target.value as GoalHorizon)}
              >
                {HORIZONS.map((h) => (
                  <option key={h.id} value={h.id}>
                    {h.label}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Category">
              <Select value={category} onChange={(e) => setCategory(e.target.value)}>
                {CATEGORIES.map((c) => (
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

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Target Date (Opt.)">
              <Input
                type="date"
                value={targetDate}
                onChange={(e) => setTargetDate(e.target.value)}
              />
            </Field>
            <Field label="Link Savings Goal">
              <Select
                value={linkedSavingsId}
                onChange={(e) => setLinkedSavingsId(e.target.value)}
              >
                <option value="">None</option>
                {savingsGoals.map((sg) => (
                  <option key={sg.id} value={sg.id}>
                    {sg.name}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Link Subject">
              <Select
                value={linkedSubjectId}
                onChange={(e) => setLinkedSubjectId(e.target.value)}
              >
                <option value="">None</option>
                {subjects.map((sub) => (
                  <option key={sub.id} value={sub.id}>
                    {sub.name}
                  </option>
                ))}
              </Select>
            </Field>
          </div>

          <Field label="Actionable Milestones (one per line)">
            <Textarea
              placeholder="Complete chapter 1-4&#10;Build prototype&#10;Publish case study"
              value={milestonesRaw}
              onChange={(e) => setMilestonesRaw(e.target.value)}
            />
          </Field>

          <Field label="Notes">
            <Textarea value={notes} onChange={(e) => setNotes(e.target.value)} />
          </Field>

          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Goal</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
