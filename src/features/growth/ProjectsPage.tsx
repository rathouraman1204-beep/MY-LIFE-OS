import React, { useState } from 'react';
import { CheckSquare, ExternalLink, FolderKanban, Plus, Square, Trash2 } from 'lucide-react';
import {
  Badge,
  Button,
  Card,
  EmptyState,
  Field,
  Input,
  Modal,
  PageHeader,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useProjects } from '@/db/hooks';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { MilestoneItem, ProjectItem, ProjectStage } from '@/types/domain';

const STAGES: Array<{ id: ProjectStage; label: string }> = [
  { id: 'idea', label: 'Idea' },
  { id: 'planning', label: 'Planning' },
  { id: 'in_progress', label: 'In Progress' },
  { id: 'testing', label: 'Testing' },
  { id: 'completed', label: 'Completed' },
];

export default function ProjectsPage() {
  const projects = useProjects();
  const pushToast = useAppStore((s) => s.pushToast);

  const [modalOpen, setModalOpen] = useState(false);
  const [editing, setEditing] = useState<ProjectItem | null>(null);
  const [title, setTitle] = useState('');
  const [stage, setStage] = useState<ProjectStage>('idea');
  const [githubUrl, setGithubUrl] = useState('');
  const [deadline, setDeadline] = useState('');
  const [techStackRaw, setTechStackRaw] = useState('');
  const [milestonesRaw, setMilestonesRaw] = useState('');
  const [notes, setNotes] = useState('');

  const openModal = (proj?: ProjectItem, defaultStage: ProjectStage = 'idea') => {
    if (proj) {
      setEditing(proj);
      setTitle(proj.title);
      setStage(proj.stage);
      setGithubUrl(proj.githubUrl ?? '');
      setDeadline(proj.deadline ?? '');
      setTechStackRaw(proj.techStack.join(', '));
      setMilestonesRaw(proj.milestones.map((m) => m.title).join('\n'));
      setNotes(proj.notes ?? '');
    } else {
      setEditing(null);
      setTitle('');
      setStage(defaultStage);
      setGithubUrl('');
      setDeadline('');
      setTechStackRaw('');
      setMilestonesRaw('');
      setNotes('');
    }
    setModalOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!title.trim()) return;
    const now = new Date().toISOString();
    const techStack = techStackRaw
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);

    const existingMap = new Map(editing?.milestones.map((m) => [m.title, m]) ?? []);
    const milestones: MilestoneItem[] = milestonesRaw
      .split('\n')
      .map((l) => l.trim())
      .filter(Boolean)
      .map((line) => existingMap.get(line) ?? { id: generateId(), title: line, done: false });

    await db.projects.put({
      id: editing?.id ?? generateId(),
      title: title.trim(),
      stage,
      githubUrl: githubUrl.trim() || undefined,
      deadline: deadline || undefined,
      techStack,
      milestones,
      notes: notes.trim() || undefined,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    });
    setModalOpen(false);
    pushToast({ title: editing ? 'Project updated' : 'Project added to board', variant: 'success' });
  };

  const moveStage = async (proj: ProjectItem, nextStage: ProjectStage) => {
    await db.projects.update(proj.id, {
      stage: nextStage,
      updatedAt: new Date().toISOString(),
    });
  };

  const toggleMilestone = async (proj: ProjectItem, milestoneId: string) => {
    const updated = proj.milestones.map((m) =>
      m.id === milestoneId ? { ...m, done: !m.done } : m,
    );
    await db.projects.update(proj.id, {
      milestones: updated,
      updatedAt: new Date().toISOString(),
    });
  };

  const handleDelete = async (id: string) => {
    await db.projects.delete(id);
    pushToast({ title: 'Project removed', variant: 'default' });
  };

  return (
    <div>
      <PageHeader
        title="Projects Kanban Board"
        subtitle="Manage engineering and portfolio projects from Idea through Completed."
        actions={
          <Button size="sm" onClick={() => openModal()}>
            <Plus className="h-3.5 w-3.5" /> New Project
          </Button>
        }
      />

      {projects.length === 0 ? (
        <EmptyState
          icon={<FolderKanban className="h-5 w-5" />}
          title="No projects on the board"
          description="Track coding projects, GitHub links, milestones, and deadlines across 5 Kanban stages."
          action={<Button onClick={() => openModal()}>Add First Project</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 md:grid-cols-3 xl:grid-cols-5 gap-4 items-start">
          {STAGES.map((col) => {
            const colProjects = projects.filter((p) => p.stage === col.id);
            return (
              <div
                key={col.id}
                className="rounded-xl border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-3 space-y-3"
              >
                <div className="flex items-center justify-between">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-[var(--text-primary)]">
                      {col.label}
                    </span>
                    <Badge variant="neutral">{colProjects.length}</Badge>
                  </div>
                  <button
                    type="button"
                    onClick={() => openModal(undefined, col.id)}
                    className="rounded p-1 text-[var(--text-muted)] hover:bg-[var(--bg-elevated)] hover:text-[var(--text-primary)] cursor-pointer"
                    aria-label={`Add project to ${col.label}`}
                  >
                    <Plus className="h-3.5 w-3.5" />
                  </button>
                </div>

                <div className="space-y-2.5">
                  {colProjects.map((proj) => (
                    <Card key={proj.id} className="p-3 bg-[var(--bg-elevated)]">
                      <div className="flex items-start justify-between gap-2">
                        <button
                          type="button"
                          onClick={() => openModal(proj)}
                          className="text-left text-xs font-semibold text-[var(--text-primary)] hover:text-[var(--accent)] cursor-pointer"
                        >
                          {proj.title}
                        </button>
                        <button
                          type="button"
                          onClick={() => handleDelete(proj.id)}
                          className="text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer shrink-0"
                          aria-label={`Delete ${proj.title}`}
                        >
                          <Trash2 className="h-3 w-3" />
                        </button>
                      </div>

                      {proj.techStack.length > 0 && (
                        <div className="mt-2 flex flex-wrap gap-1">
                          {proj.techStack.map((t) => (
                            <Badge key={t} variant="neutral">
                              {t}
                            </Badge>
                          ))}
                        </div>
                      )}

                      {proj.milestones.length > 0 && (
                        <ul className="mt-2.5 space-y-1">
                          {proj.milestones.map((m) => (
                            <li key={m.id}>
                              <button
                                type="button"
                                onClick={() => toggleMilestone(proj, m.id)}
                                className="flex items-center gap-1.5 text-left text-[11px] text-[var(--text-secondary)] cursor-pointer"
                              >
                                {m.done ? (
                                  <CheckSquare className="h-3 w-3 text-[var(--success)] shrink-0" />
                                ) : (
                                  <Square className="h-3 w-3 text-[var(--text-muted)] shrink-0" />
                                )}
                                <span className={m.done ? 'line-through text-[var(--text-muted)]' : ''}>
                                  {m.title}
                                </span>
                              </button>
                            </li>
                          ))}
                        </ul>
                      )}

                      <div className="mt-3 flex items-center justify-between gap-2 pt-2 border-t border-[var(--border-subtle)] text-[11px]">
                        <div className="flex items-center gap-2 text-[var(--text-muted)]">
                          {proj.deadline && <span>Due {proj.deadline}</span>}
                          {proj.githubUrl && (
                            <a
                              href={proj.githubUrl}
                              target="_blank"
                              rel="noreferrer"
                              className="inline-flex items-center gap-0.5 text-[var(--accent)] hover:underline"
                            >
                              Repo <ExternalLink className="h-2.5 w-2.5" />
                            </a>
                          )}
                        </div>
                        <select
                          value={proj.stage}
                          onChange={(e) => moveStage(proj, e.target.value as ProjectStage)}
                          aria-label={`Change stage for ${proj.title}`}
                          className="rounded border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-1.5 py-0.5 text-[10px] text-[var(--text-secondary)] cursor-pointer"
                        >
                          {STAGES.map((s) => (
                            <option key={s.id} value={s.id}>
                              {s.label}
                            </option>
                          ))}
                        </select>
                      </div>
                    </Card>
                  ))}
                </div>
              </div>
            );
          })}
        </div>
      )}

      <Modal
        open={modalOpen}
        onClose={() => setModalOpen(false)}
        title={editing ? 'Edit Project' : 'New Project'}
      >
        <form onSubmit={handleSave} className="space-y-4">
          <Field label="Project Title">
            <Input
              required
              placeholder="e.g. RISC-V Pipeline Simulator"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Stage">
              <Select value={stage} onChange={(e) => setStage(e.target.value as ProjectStage)}>
                {STAGES.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.label}
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Deadline (Optional)">
              <Input
                type="date"
                value={deadline}
                onChange={(e) => setDeadline(e.target.value)}
              />
            </Field>
          </div>
          <Field label="GitHub Repository URL (Optional)">
            <Input
              type="url"
              placeholder="https://github.com/..."
              value={githubUrl}
              onChange={(e) => setGithubUrl(e.target.value)}
            />
          </Field>
          <Field label="Tech Stack (comma separated)">
            <Input
              placeholder="TypeScript, React, Dexie"
              value={techStackRaw}
              onChange={(e) => setTechStackRaw(e.target.value)}
            />
          </Field>
          <Field label="Milestones (one per line)">
            <Textarea
              placeholder="Design schema&#10;Build core engine&#10;Write tests"
              value={milestonesRaw}
              onChange={(e) => setMilestonesRaw(e.target.value)}
            />
          </Field>
          <Field label="Learning Notes">
            <Textarea value={notes} onChange={(e) => setNotes(e.target.value)} />
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setModalOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Project</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
