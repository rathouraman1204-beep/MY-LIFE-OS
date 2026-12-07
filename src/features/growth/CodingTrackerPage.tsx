import React, { useMemo, useState } from 'react';
import { Code2, Plus, Trash2 } from 'lucide-react';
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
  ProgressBar,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useCodingItems, useProjects } from '@/db/hooks';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { CodingItem, CodingItemKind } from '@/types/domain';

export default function CodingTrackerPage() {
  const items = useCodingItems();
  const projects = useProjects();
  const pushToast = useAppStore((s) => s.pushToast);

  const [filterKind, setFilterKind] = useState<'all' | CodingItemKind>('all');
  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<CodingItem | null>(null);
  const [kind, setKind] = useState<CodingItemKind>('language');
  const [title, setTitle] = useState('');
  const [language, setLanguage] = useState('');
  const [progress, setProgress] = useState(0);
  const [exercisesDone, setExercisesDone] = useState('');
  const [exercisesTarget, setExercisesTarget] = useState('');
  const [notes, setNotes] = useState('');

  const filtered = useMemo(
    () => (filterKind === 'all' ? items : items.filter((i) => i.kind === filterKind)),
    [items, filterKind],
  );

  const avgProgress =
    items.length > 0
      ? Math.round(items.reduce((acc, i) => acc + i.progressPercent, 0) / items.length)
      : 0;
  const totalExercises = items.reduce((acc, i) => acc + (i.exercisesCompleted ?? 0), 0);

  const openModal = (item?: CodingItem) => {
    if (item) {
      setEditing(item);
      setKind(item.kind);
      setTitle(item.title);
      setLanguage(item.language ?? '');
      setProgress(item.progressPercent);
      setExercisesDone(item.exercisesCompleted !== undefined ? String(item.exercisesCompleted) : '');
      setExercisesTarget(item.targetExercises !== undefined ? String(item.targetExercises) : '');
      setNotes(item.notes ?? '');
    } else {
      setEditing(null);
      setKind('language');
      setTitle('');
      setLanguage('');
      setProgress(0);
      setExercisesDone('');
      setExercisesTarget('');
      setNotes('');
    }
    setModalOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    const now = new Date().toISOString();
    const doneNum = exercisesDone ? Number(exercisesDone) : undefined;
    const targetNum = exercisesTarget ? Number(exercisesTarget) : undefined;
    const computedPct =
      doneNum !== undefined && targetNum && targetNum > 0
        ? Math.min(100, Math.round((doneNum / targetNum) * 100))
        : progress;

    await db.codingItems.put({
      id: editing?.id ?? generateId(),
      kind,
      title: title.trim(),
      language: language.trim() || undefined,
      progressPercent: computedPct,
      exercisesCompleted: doneNum,
      targetExercises: targetNum,
      notes: notes.trim() || undefined,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    });
    setModalOpen(false);
    pushToast({ title: editing ? 'Coding item updated' : 'Coding item added', variant: 'success' });
  };

  const handleDelete = async (id: string) => {
    await db.codingItems.delete(id);
    pushToast({ title: 'Item deleted', variant: 'default' });
  };

  const bumpExercises = async (item: CodingItem) => {
    const nextDone = (item.exercisesCompleted ?? 0) + 1;
    const nextPct =
      item.targetExercises && item.targetExercises > 0
        ? Math.min(100, Math.round((nextDone / item.targetExercises) * 100))
        : Math.min(100, item.progressPercent + 5);
    await db.codingItems.update(item.id, {
      exercisesCompleted: nextDone,
      progressPercent: nextPct,
      updatedAt: new Date().toISOString(),
    });
  };

  return (
    <div>
      <PageHeader
        title="Coding Progress Tracker"
        subtitle="Track programming languages, courses, coding drills, and portfolio readiness."
        actions={
          <Button size="sm" onClick={() => openModal()}>
            <Plus className="h-3.5 w-3.5" /> Add Skill / Course
          </Button>
        }
      />

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4 mb-6">
        <KpiCard
          label="Tracked Skills & Courses"
          value={String(items.length)}
          subtext={`Average mastery: ${avgProgress}%`}
          tone="accent"
          icon={<Code2 className="h-4 w-4" />}
        />
        <KpiCard
          label="Exercises Completed"
          value={String(totalExercises)}
          subtext="Across coding drills & problem sets"
          tone="success"
        />
        <KpiCard
          label="Portfolio Projects"
          value={`${projects.filter((p) => p.stage === 'completed').length}/${projects.length}`}
          subtext="Completed projects on Kanban board"
        />
      </div>

      <div className="flex flex-wrap gap-2 mb-4">
        {(['all', 'language', 'course', 'exercise', 'skill'] as const).map((k) => (
          <button
            key={k}
            type="button"
            onClick={() => setFilterKind(k)}
            className={`rounded-lg px-3 py-1.5 text-xs font-medium capitalize cursor-pointer ${
              filterKind === k
                ? 'bg-[var(--accent-soft)] text-[var(--accent)]'
                : 'bg-[var(--bg-surface)] border border-[var(--border-subtle)] text-[var(--text-secondary)]'
            }`}
          >
            {k}
          </button>
        ))}
      </div>

      {filtered.length === 0 ? (
        <EmptyState
          icon={<Code2 className="h-5 w-5" />}
          title="No coding tracks yet"
          description="Add programming languages (Python, C++, TypeScript), courses, or exercise sets."
          action={<Button onClick={() => openModal()}>Add First Track</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-4">
          {filtered.map((item) => (
            <Card key={item.id}>
              <div className="flex items-start justify-between gap-2">
                <div>
                  <div className="flex items-center gap-2">
                    <Badge variant="accent">{item.kind}</Badge>
                    {item.language && <Badge variant="neutral">{item.language}</Badge>}
                  </div>
                  <h3 className="mt-2 text-sm font-semibold text-[var(--text-primary)]">
                    {item.title}
                  </h3>
                </div>
                <button
                  type="button"
                  onClick={() => handleDelete(item.id)}
                  className="text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                  aria-label={`Delete ${item.title}`}
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </button>
              </div>

              <div className="mt-4 space-y-1.5">
                <div className="flex justify-between text-xs">
                  <span className="text-[var(--text-secondary)]">Progress</span>
                  <span className="font-mono-num font-medium">{item.progressPercent}%</span>
                </div>
                <ProgressBar value={item.progressPercent} />
              </div>

              {item.exercisesCompleted !== undefined && (
                <div className="mt-3 flex items-center justify-between text-xs">
                  <span className="text-[var(--text-muted)]">
                    Exercises: <strong className="font-mono-num">{item.exercisesCompleted}</strong>
                    {item.targetExercises ? ` / ${item.targetExercises}` : ''}
                  </span>
                  <Button size="sm" variant="secondary" onClick={() => bumpExercises(item)}>
                    +1 Exercise
                  </Button>
                </div>
              )}

              {item.notes && (
                <p className="mt-3 text-xs text-[var(--text-secondary)] line-clamp-2">{item.notes}</p>
              )}

              <div className="mt-3 pt-2.5 border-t border-[var(--border-subtle)] flex justify-end">
                <Button size="sm" variant="ghost" onClick={() => openModal(item)}>
                  Edit Details
                </Button>
              </div>
            </Card>
          ))}
        </div>
      )}

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? 'Edit Coding Item' : 'Add Language / Course / Skill'}
      >
        <form onSubmit={handleSave} className="space-y-4">
          <div className="grid grid-cols-2 gap-3">
            <Field label="Kind">
              <Select value={kind} onChange={(e) => setKind(e.target.value as CodingItemKind)}>
                <option value="language">Programming Language</option>
                <option value="course">Course</option>
                <option value="exercise">Coding Exercises</option>
                <option value="skill">Technical Skill</option>
              </Select>
            </Field>
            <Field label="Language / Stack">
              <Input
                placeholder="e.g. C++, Python, TS"
                value={language}
                onChange={(e) => setLanguage(e.target.value)}
              />
            </Field>
          </div>
          <Field label="Title">
            <Input
              required
              placeholder="e.g. Data Structures & Algorithms"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Exercises Completed (Opt.)">
              <Input
                type="number"
                min="0"
                value={exercisesDone}
                onChange={(e) => setExercisesDone(e.target.value)}
              />
            </Field>
            <Field label="Target Exercises (Opt.)">
              <Input
                type="number"
                min="1"
                value={exercisesTarget}
                onChange={(e) => setExercisesTarget(e.target.value)}
              />
            </Field>
          </div>
          <div>
            <div className="flex justify-between text-xs mb-1">
              <span className="text-[var(--text-secondary)]">Manual Progress %</span>
              <span className="font-mono-num">{progress}%</span>
            </div>
            <input
              type="range"
              min={0}
              max={100}
              step={5}
              value={progress}
              onChange={(e) => setProgress(Number(e.target.value))}
              className="w-full accent-[var(--accent)]"
            />
          </div>
          <Field label="Learning Notes">
            <Textarea value={notes} onChange={(e) => setNotes(e.target.value)} />
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
