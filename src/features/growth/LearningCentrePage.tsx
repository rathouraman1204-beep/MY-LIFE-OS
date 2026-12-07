import React, { useMemo, useState } from 'react';
import { BookOpen, Calendar, ExternalLink, Layers, Plus, Sparkles, Trash2 } from 'lucide-react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import {
  Badge,
  Button,
  Card,
  CardHeader,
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
import { useLearningNodes, usePreferences, useStudySessions, useSubjects } from '@/db/hooks';
import { addDaysIso, formatDateInTz, todayIso } from '@/lib/dates';
import { buildDailyStudySeries } from '@/lib/studyMath';
import { cn, generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type {
  DifficultyLevel,
  LearningLevel,
  LearningNode,
  LearningStatus,
  Subject,
} from '@/types/domain';

const SUBJECT_PRESETS = [
  'Mathematics',
  'Physics',
  'Chemistry',
  'Python',
  'C and C++',
  'Web Development',
  'Electronics',
  'Semiconductor Engineering',
  'Business & Entrepreneurship',
];

const SUBJECT_COLORS = ['#6366F1', '#10B981', '#F59E0B', '#06B6D4', '#F43F5E', '#8B5CF6'];

export default function LearningCentrePage() {
  const prefs = usePreferences();
  const subjects = useSubjects();
  const nodes = useLearningNodes();
  const sessions = useStudySessions();
  const pushToast = useAppStore((s) => s.pushToast);

  const today = todayIso(prefs.timezone);
  const [selectedSubjectId, setSelectedSubjectId] = useState<string | null>(null);
  const [activeTab, setActiveTab] = useState<'roadmap' | 'analytics'>('roadmap');

  // Subject modal
  const [subjModal, setSubjModal] = useState(false);
  const [subjName, setSubjName] = useState('');
  const [subjHours, setSubjHours] = useState('5');
  const [subjDesc, setSubjDesc] = useState('');
  const [subjColor, setSubjColor] = useState(SUBJECT_COLORS[0]!);

  // Node modal
  const [nodeModal, setNodeModal] = useState(false);
  const [editingNode, setEditingNode] = useState<LearningNode | null>(null);
  const [nodeLevel, setNodeLevel] = useState<LearningLevel>('chapter');
  const [nodeParentId, setNodeParentId] = useState<string>('');
  const [nodeTitle, setNodeTitle] = useState('');
  const [nodeDiff, setNodeDiff] = useState<DifficultyLevel>('intermediate');
  const [nodeStatus, setNodeStatus] = useState<LearningStatus>('not_started');
  const [nodeUnderstanding, setNodeUnderstanding] = useState(3);
  const [nodeRevision, setNodeRevision] = useState('');
  const [nodeMilestone, setNodeMilestone] = useState('');
  const [nodeNotes, setNodeNotes] = useState('');
  const [nodeResourceLabel, setNodeResourceLabel] = useState('');
  const [nodeResourceUrl, setNodeResourceUrl] = useState('');

  const activeSubject: Subject | null =
    subjects.find((s) => s.id === selectedSubjectId) ?? subjects[0] ?? null;

  const subjectNodes = useMemo(
    () =>
      activeSubject
        ? nodes
            .filter((n) => n.subjectId === activeSubject.id)
            .sort((a, b) => a.order - b.order)
        : [],
    [nodes, activeSubject],
  );

  const subjectStats = useMemo(() => {
    const map = new Map<string, { total: number; done: number; weekMins: number }>();
    const weekAgo = addDaysIso(today, -6);
    for (const s of subjects) {
      const sNodes = nodes.filter((n) => n.subjectId === s.id);
      const done = sNodes.filter((n) => n.status === 'completed').length;
      const weekMins = sessions
        .filter((sess) => {
          if (sess.subjectId !== s.id) return false;
          const d = formatDateInTz(new Date(sess.startedAt), prefs.timezone);
          return d >= weekAgo && d <= today;
        })
        .reduce((acc, cur) => acc + cur.durationMinutes, 0);
      map.set(s.id, { total: sNodes.length, done, weekMins });
    }
    return map;
  }, [subjects, nodes, sessions, today, prefs.timezone]);

  const heatmapDays = useMemo(
    () => buildDailyStudySeries(sessions, today, 56, prefs.timezone),
    [sessions, today, prefs.timezone],
  );

  const subjectDistribution = useMemo(
    () =>
      subjects.map((s) => {
        const mins = sessions
          .filter((sess) => sess.subjectId === s.id)
          .reduce((acc, cur) => acc + cur.durationMinutes, 0);
        return {
          name: s.name,
          Planned: s.targetHoursPerWeek,
          ActualWeek: Math.round(((subjectStats.get(s.id)?.weekMins ?? 0) / 60) * 10) / 10,
          totalHours: Math.round((mins / 60) * 10) / 10,
        };
      }),
    [subjects, sessions, subjectStats],
  );

  const totalNodes = nodes.length;
  const completedNodes = nodes.filter((n) => n.status === 'completed').length;
  const completionRate = totalNodes > 0 ? Math.round((completedNodes / totalNodes) * 100) : 0;

  const handleCreateSubject = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!subjName.trim()) return;
    const now = new Date().toISOString();
    const id = generateId();
    await db.subjects.put({
      id,
      name: subjName.trim(),
      color: subjColor,
      targetHoursPerWeek: Math.max(1, Number(subjHours) || 5),
      description: subjDesc.trim() || undefined,
      createdAt: now,
      updatedAt: now,
    });
    setSelectedSubjectId(id);
    setSubjModal(false);
    setSubjName('');
    setSubjDesc('');
    pushToast({ title: 'Subject added to Learning Centre', variant: 'success' });
  };

  const handleDeleteSubject = async (id: string) => {
    await db.learningNodes.where('subjectId').equals(id).delete();
    await db.subjects.delete(id);
    if (selectedSubjectId === id) setSelectedSubjectId(null);
    pushToast({ title: 'Subject deleted', variant: 'default' });
  };

  const openNodeModal = (node?: LearningNode, defaultParent?: string, defaultLevel: LearningLevel = 'chapter') => {
    if (node) {
      setEditingNode(node);
      setNodeLevel(node.level);
      setNodeParentId(node.parentId ?? '');
      setNodeTitle(node.title);
      setNodeDiff(node.difficulty);
      setNodeStatus(node.status);
      setNodeUnderstanding(node.understanding);
      setNodeRevision(node.nextRevisionDate ?? '');
      setNodeMilestone(node.milestoneLabel ?? '');
      setNodeNotes(node.notes ?? '');
      setNodeResourceLabel(node.resources[0]?.label ?? '');
      setNodeResourceUrl(node.resources[0]?.url ?? '');
    } else {
      setEditingNode(null);
      setNodeLevel(defaultLevel);
      setNodeParentId(defaultParent ?? '');
      setNodeTitle('');
      setNodeDiff('intermediate');
      setNodeStatus('not_started');
      setNodeUnderstanding(3);
      setNodeRevision('');
      setNodeMilestone('');
      setNodeNotes('');
      setNodeResourceLabel('');
      setNodeResourceUrl('');
    }
    setNodeModal(true);
  };

  const handleSaveNode = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!activeSubject || !nodeTitle.trim()) return;
    const now = new Date().toISOString();
    const resources = nodeResourceLabel.trim()
      ? [{ label: nodeResourceLabel.trim(), url: nodeResourceUrl.trim() || undefined }]
      : [];

    const payload: LearningNode = {
      id: editingNode?.id ?? generateId(),
      subjectId: activeSubject.id,
      parentId: nodeParentId || undefined,
      level: nodeLevel,
      title: nodeTitle.trim(),
      difficulty: nodeDiff,
      status: nodeStatus,
      understanding: nodeUnderstanding,
      nextRevisionDate: nodeRevision || undefined,
      studyMinutesLogged: editingNode?.studyMinutesLogged ?? 0,
      notes: nodeNotes.trim() || undefined,
      resources,
      milestoneLabel: nodeMilestone.trim() || undefined,
      order: editingNode?.order ?? subjectNodes.length,
      isDemo: editingNode?.isDemo,
      createdAt: editingNode?.createdAt ?? now,
      updatedAt: now,
    };

    await db.learningNodes.put(payload);
    setNodeModal(false);
    pushToast({ title: editingNode ? 'Topic updated' : 'Added to roadmap', variant: 'success' });
  };

  const handleCycleStatus = async (node: LearningNode) => {
    const order: LearningStatus[] = ['not_started', 'in_progress', 'review_needed', 'completed'];
    const next = order[(order.indexOf(node.status) + 1) % order.length]!;
    await db.learningNodes.update(node.id, {
      status: next,
      updatedAt: new Date().toISOString(),
    });
  };

  const handleDeleteNode = async (id: string) => {
    await db.learningNodes.filter((n) => n.parentId === id).delete();
    await db.learningNodes.delete(id);
    pushToast({ title: 'Item removed', variant: 'default' });
  };

  const statusBadge = (s: LearningStatus) => {
    if (s === 'completed') return <Badge variant="success">Completed</Badge>;
    if (s === 'in_progress') return <Badge variant="accent">In Progress</Badge>;
    if (s === 'review_needed') return <Badge variant="warning">Review Needed</Badge>;
    return <Badge variant="neutral">Not Started</Badge>;
  };

  return (
    <div>
      <PageHeader
        title="Learning Centre & Roadmaps"
        subtitle="Structure subjects into chapters, topics, and subtopics with constructive analytics."
        actions={
          <>
            <div className="inline-flex rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-0.5">
              <button
                type="button"
                onClick={() => setActiveTab('roadmap')}
                className={cn(
                  'rounded-md px-3 py-1 text-xs font-medium cursor-pointer',
                  activeTab === 'roadmap'
                    ? 'bg-[var(--bg-surface)] text-[var(--text-primary)]'
                    : 'text-[var(--text-muted)]',
                )}
              >
                Subjects & Roadmaps
              </button>
              <button
                type="button"
                onClick={() => setActiveTab('analytics')}
                className={cn(
                  'rounded-md px-3 py-1 text-xs font-medium cursor-pointer',
                  activeTab === 'analytics'
                    ? 'bg-[var(--bg-surface)] text-[var(--text-primary)]'
                    : 'text-[var(--text-muted)]',
                )}
              >
                Learning Analytics
              </button>
            </div>
            <Button size="sm" onClick={() => setSubjModal(true)}>
              <Plus className="h-3.5 w-3.5" /> Add Subject
            </Button>
          </>
        }
      />

      {activeTab === 'analytics' ? (
        <div className="space-y-5">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
            <KpiCard
              label="Total Study Hours"
              value={`${Math.round((sessions.reduce((a, b) => a + b.durationMinutes, 0) / 60) * 10) / 10}h`}
              subtext={`${sessions.length} recorded sessions`}
              tone="accent"
            />
            <KpiCard
              label="Topic Completion Rate"
              value={`${completionRate}%`}
              subtext={`${completedNodes} of ${totalNodes} roadmap items completed`}
              tone="success"
            />
            <KpiCard
              label="Active Subjects"
              value={String(subjects.length)}
              subtext="Self-paced roadmaps without punitive scoring"
            />
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
            <Card>
              <CardHeader
                title="Planned vs. Actual Weekly Hours"
                subtitle="Last 7 days by subject"
              />
              <div className="h-64 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <BarChart data={subjectDistribution}>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--border-subtle)" />
                    <XAxis dataKey="name" tick={{ fill: 'var(--text-muted)', fontSize: 11 }} />
                    <YAxis tick={{ fill: 'var(--text-muted)', fontSize: 11 }} />
                    <Tooltip
                      contentStyle={{
                        backgroundColor: 'var(--bg-surface)',
                        border: '1px solid var(--border-strong)',
                        borderRadius: '8px',
                        fontSize: '12px',
                      }}
                    />
                    <Bar dataKey="Planned" fill="var(--border-strong)" radius={[4, 4, 0, 0]} />
                    <Bar dataKey="ActualWeek" fill="var(--accent)" radius={[4, 4, 0, 0]} />
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card>
              <CardHeader
                title="56-Day Study Consistency Heatmap"
                subtitle="Rest days are normal—focus on sustainable weekly momentum"
                action={<Badge variant="accent"><Sparkles className="h-3 w-3" /> Constructive</Badge>}
              />
              <div className="grid grid-cols-14 gap-1.5 pt-2">
                {heatmapDays.map((d) => {
                  const intensity =
                    d.minutes === 0
                      ? 'bg-[var(--bg-elevated)]'
                      : d.minutes < 45
                        ? 'bg-[var(--accent)]/30'
                        : d.minutes < 90
                          ? 'bg-[var(--accent)]/65'
                          : 'bg-[var(--accent)]';
                  return (
                    <div
                      key={d.date}
                      title={`${d.date}: ${d.minutes} mins`}
                      className={cn('h-5 rounded-sm border border-[var(--border-subtle)]', intensity)}
                    />
                  );
                })}
              </div>
              <p className="mt-4 text-xs text-[var(--text-secondary)]">
                Tip: Consistent 30–60 minute sessions compound faster than occasional marathon crams. Use rest days intentionally to consolidate memory.
              </p>
            </Card>
          </div>
        </div>
      ) : subjects.length === 0 ? (
        <EmptyState
          icon={<BookOpen className="h-5 w-5" />}
          title="No subjects in your Learning Centre"
          description="Add subjects like Mathematics, Python, Web Development, or Semiconductor Engineering to map chapters and topics."
          action={<Button onClick={() => setSubjModal(true)}>Add First Subject</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-4 gap-5">
          {/* Subject List */}
          <div className="space-y-2.5">
            {subjects.map((sub) => {
              const st = subjectStats.get(sub.id) ?? { total: 0, done: 0, weekMins: 0 };
              const pct = st.total > 0 ? Math.round((st.done / st.total) * 100) : 0;
              const isSelected = activeSubject?.id === sub.id;
              return (
                <div
                  key={sub.id}
                  onClick={() => setSelectedSubjectId(sub.id)}
                  className={cn(
                    'rounded-xl border p-3.5 cursor-pointer transition-colors',
                    isSelected
                      ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                      : 'border-[var(--border-subtle)] bg-[var(--bg-surface)] hover:border-[var(--border-strong)]',
                  )}
                >
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2 min-w-0">
                      <span
                        className="h-2.5 w-2.5 rounded-full shrink-0"
                        style={{ backgroundColor: sub.color }}
                      />
                      <span className="text-xs font-semibold truncate">{sub.name}</span>
                    </div>
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        handleDeleteSubject(sub.id);
                      }}
                      className="text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                      aria-label={`Delete ${sub.name}`}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                  </div>
                  <div className="mt-2.5 space-y-1">
                    <ProgressBar value={pct} color={sub.color} />
                    <div className="flex justify-between text-[11px] text-[var(--text-muted)]">
                      <span>
                        {st.done}/{st.total} topics
                      </span>
                      <span>
                        {Math.round((st.weekMins / 60) * 10) / 10}h / {sub.targetHoursPerWeek}h wk
                      </span>
                    </div>
                  </div>
                </div>
              );
            })}
          </div>

          {/* Selected Subject Roadmap */}
          <Card className="lg:col-span-3">
            {activeSubject && (
              <>
                <CardHeader
                  title={activeSubject.name}
                  subtitle={activeSubject.description || `Target: ${activeSubject.targetHoursPerWeek} hrs/week`}
                  action={
                    <Button
                      size="sm"
                      onClick={() => openNodeModal(undefined, undefined, 'chapter')}
                    >
                      <Plus className="h-3.5 w-3.5" /> Add Chapter / Topic
                    </Button>
                  }
                />

                {subjectNodes.length === 0 ? (
                  <EmptyState
                    icon={<Layers className="h-5 w-5" />}
                    title="Empty subject roadmap"
                    description="Break this subject into chapters, topics, and subtopics with revision dates."
                    action={
                      <Button
                        size="sm"
                        onClick={() => openNodeModal(undefined, undefined, 'chapter')}
                      >
                        Add First Chapter
                      </Button>
                    }
                  />
                ) : (
                  <div className="space-y-2.5">
                    {subjectNodes.map((node) => {
                      const indent =
                        node.level === 'subtopic'
                          ? 'ml-8 border-l-2 border-l-[var(--accent)]'
                          : node.level === 'topic'
                            ? 'ml-4'
                            : '';
                      return (
                        <div
                          key={node.id}
                          className={cn(
                            'rounded-lg border border-[var(--border-subtle)] bg-[var(--bg-elevated)] p-3.5',
                            indent,
                          )}
                        >
                          <div className="flex flex-wrap items-start justify-between gap-2">
                            <div className="min-w-0">
                              <div className="flex flex-wrap items-center gap-2">
                                <Badge variant="neutral">{node.level}</Badge>
                                <span className="text-xs font-semibold text-[var(--text-primary)]">
                                  {node.title}
                                </span>
                                <button
                                  type="button"
                                  onClick={() => handleCycleStatus(node)}
                                  className="cursor-pointer"
                                  title="Click to cycle status"
                                >
                                  {statusBadge(node.status)}
                                </button>
                                <Badge variant="neutral">{node.difficulty}</Badge>
                                {node.milestoneLabel && (
                                  <Badge variant="accent">{node.milestoneLabel}</Badge>
                                )}
                              </div>
                              {node.notes && (
                                <p className="mt-1.5 text-xs text-[var(--text-secondary)]">
                                  {node.notes}
                                </p>
                              )}
                              <div className="mt-2 flex flex-wrap items-center gap-3 text-[11px] text-[var(--text-muted)]">
                                <span>Understanding: {node.understanding}/5</span>
                                <span>Logged: {node.studyMinutesLogged}m</span>
                                {node.nextRevisionDate && (
                                  <span className="inline-flex items-center gap-1">
                                    <Calendar className="h-3 w-3" /> Revise: {node.nextRevisionDate}
                                  </span>
                                )}
                                {node.resources.map((r, i) =>
                                  r.url ? (
                                    <a
                                      key={i}
                                      href={r.url}
                                      target="_blank"
                                      rel="noreferrer"
                                      className="inline-flex items-center gap-1 text-[var(--accent)] hover:underline"
                                    >
                                      {r.label} <ExternalLink className="h-3 w-3" />
                                    </a>
                                  ) : (
                                    <span key={i}>Resource: {r.label}</span>
                                  ),
                                )}
                              </div>
                            </div>

                            <div className="flex items-center gap-1.5 shrink-0">
                              {node.level !== 'subtopic' && (
                                <Button
                                  size="sm"
                                  variant="ghost"
                                  onClick={() =>
                                    openNodeModal(
                                      undefined,
                                      node.id,
                                      node.level === 'chapter' ? 'topic' : 'subtopic',
                                    )
                                  }
                                >
                                  + Child
                                </Button>
                              )}
                              <Button
                                size="sm"
                                variant="ghost"
                                onClick={() => openNodeModal(node)}
                              >
                                Edit
                              </Button>
                              <button
                                type="button"
                                onClick={() => handleDeleteNode(node.id)}
                                className="rounded p-1 text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                                aria-label={`Delete ${node.title}`}
                              >
                                <Trash2 className="h-3.5 w-3.5" />
                              </button>
                            </div>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                )}
              </>
            )}
          </Card>
        </div>
      )}

      {/* Add Subject Modal */}
      <Modal open={subjModal} onClose={() => setSubjModal(false)} title="Add Learning Subject">
        <form onSubmit={handleCreateSubject} className="space-y-4">
          <Field label="Subject Name">
            <Input
              required
              list="subject-presets"
              placeholder="e.g. Semiconductor Engineering"
              value={subjName}
              onChange={(e) => setSubjName(e.target.value)}
            />
            <datalist id="subject-presets">
              {SUBJECT_PRESETS.map((p) => (
                <option key={p} value={p} />
              ))}
            </datalist>
          </Field>
          <Field label="Target Study Hours / Week">
            <Input
              type="number"
              min="1"
              max="80"
              value={subjHours}
              onChange={(e) => setSubjHours(e.target.value)}
            />
          </Field>
          <Field label="Description / Scope">
            <Input
              placeholder="Key textbooks, exam goals, or focus"
              value={subjDesc}
              onChange={(e) => setSubjDesc(e.target.value)}
            />
          </Field>
          <Field label="Color">
            <div className="flex gap-2 pt-1">
              {SUBJECT_COLORS.map((c) => (
                <button
                  key={c}
                  type="button"
                  onClick={() => setSubjColor(c)}
                  className="h-7 w-7 rounded-full border-2 cursor-pointer"
                  style={{
                    backgroundColor: c,
                    borderColor: subjColor === c ? 'var(--text-primary)' : 'transparent',
                  }}
                />
              ))}
            </div>
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setSubjModal(false)}>
              Cancel
            </Button>
            <Button type="submit">Add Subject</Button>
          </div>
        </form>
      </Modal>

      {/* Add/Edit Learning Node Modal */}
      <Modal
        open={nodeModal}
        onClose={() => setNodeModal(false)}
        title={editingNode ? 'Edit Roadmap Item' : 'Add Chapter / Topic / Subtopic'}
      >
        <form onSubmit={handleSaveNode} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Level">
              <Select
                value={nodeLevel}
                onChange={(e) => setNodeLevel(e.target.value as LearningLevel)}
              >
                <option value="chapter">Chapter</option>
                <option value="topic">Topic</option>
                <option value="subtopic">Subtopic</option>
              </Select>
            </Field>
            <Field label="Difficulty">
              <Select
                value={nodeDiff}
                onChange={(e) => setNodeDiff(e.target.value as DifficultyLevel)}
              >
                <option value="beginner">Beginner</option>
                <option value="intermediate">Intermediate</option>
                <option value="advanced">Advanced</option>
              </Select>
            </Field>
          </div>

          <Field label="Title">
            <Input
              required
              placeholder="e.g. MOSFET Threshold Voltage"
              value={nodeTitle}
              onChange={(e) => setNodeTitle(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Status">
              <Select
                value={nodeStatus}
                onChange={(e) => setNodeStatus(e.target.value as LearningStatus)}
              >
                <option value="not_started">Not Started</option>
                <option value="in_progress">In Progress</option>
                <option value="review_needed">Review Needed</option>
                <option value="completed">Completed</option>
              </Select>
            </Field>
            <Field label="Understanding (1-5)">
              <Select
                value={String(nodeUnderstanding)}
                onChange={(e) => setNodeUnderstanding(Number(e.target.value))}
              >
                {[1, 2, 3, 4, 5].map((n) => (
                  <option key={n} value={n}>
                    {n} / 5
                  </option>
                ))}
              </Select>
            </Field>
            <Field label="Revision Date">
              <Input
                type="date"
                value={nodeRevision}
                onChange={(e) => setNodeRevision(e.target.value)}
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Resource Label (Opt.)">
              <Input
                placeholder="e.g. MIT OCW Lecture 4"
                value={nodeResourceLabel}
                onChange={(e) => setNodeResourceLabel(e.target.value)}
              />
            </Field>
            <Field label="Resource URL (Opt.)">
              <Input
                type="url"
                placeholder="https://..."
                value={nodeResourceUrl}
                onChange={(e) => setNodeResourceUrl(e.target.value)}
              />
            </Field>
          </div>

          <Field label="Milestone Tag (Opt.)">
            <Input
              placeholder="e.g. Mid-sem Exam Ready"
              value={nodeMilestone}
              onChange={(e) => setNodeMilestone(e.target.value)}
            />
          </Field>

          <Field label="Personal Notes">
            <Textarea
              placeholder="Key formulas, tricky edge cases, or summary..."
              value={nodeNotes}
              onChange={(e) => setNodeNotes(e.target.value)}
            />
          </Field>

          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setNodeModal(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Item</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
