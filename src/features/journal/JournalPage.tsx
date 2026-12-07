import React, { useMemo, useState } from 'react';
import { Download, Lock, NotebookPen, Plus, Search, Trash2 } from 'lucide-react';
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
import { useJournalEntries, usePreferences } from '@/db/hooks';
import { todayIso } from '@/lib/dates';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import type { JournalEntry, MoodOption, ReflectionType } from '@/types/domain';

const MOODS: MoodOption[] = ['calm', 'focused', 'energized', 'neutral', 'tired', 'stressed'];

export default function JournalPage() {
  const prefs = usePreferences();
  const entries = useJournalEntries();
  const pushToast = useAppStore((s) => s.pushToast);

  const today = todayIso(prefs.timezone);
  const [search, setSearch] = useState('');
  const [filterType, setFilterType] = useState<'all' | ReflectionType>('all');
  const [filterDate, setFilterDate] = useState('');
  const [selectedId, setSelectedId] = useState<string | null>(null);

  const [editorOpen, setEditorOpen] = useState(false);
  const [editing, setEditing] = useState<JournalEntry | null>(null);
  const [date, setDate] = useState(today);
  const [title, setTitle] = useState('');
  const [reflectionType, setReflectionType] = useState<ReflectionType>('daily');
  const [mood, setMood] = useState<MoodOption | ''>('focused');
  const [content, setContent] = useState('');
  const [gratitudeRaw, setGratitudeRaw] = useState('');
  const [achievementsRaw, setAchievementsRaw] = useState('');
  const [challenges, setChallenges] = useState('');
  const [learnedToday, setLearnedToday] = useState('');
  const [wentWell, setWentWell] = useState('');
  const [couldImprove, setCouldImprove] = useState('');
  const [focusTomorrow, setFocusTomorrow] = useState('');
  const [tagsRaw, setTagsRaw] = useState('');

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase();
    return entries.filter((e) => {
      if (filterType !== 'all' && e.reflectionType !== filterType) return false;
      if (filterDate && e.date !== filterDate) return false;
      if (
        q &&
        !e.content.toLowerCase().includes(q) &&
        !(e.title ?? '').toLowerCase().includes(q) &&
        !e.tags.some((t) => t.toLowerCase().includes(q))
      ) {
        return false;
      }
      return true;
    });
  }, [entries, filterType, filterDate, search]);

  const activeEntry =
    filtered.find((e) => e.id === selectedId) ?? filtered[0] ?? null;

  const openEditor = (entry?: JournalEntry) => {
    if (entry) {
      setEditing(entry);
      setDate(entry.date);
      setTitle(entry.title ?? '');
      setReflectionType(entry.reflectionType);
      setMood(entry.mood ?? '');
      setContent(entry.content);
      setGratitudeRaw(entry.gratitude.join('\n'));
      setAchievementsRaw(entry.achievements.join('\n'));
      setChallenges(entry.challenges ?? '');
      setLearnedToday(entry.prompts.learnedToday ?? '');
      setWentWell(entry.prompts.wentWell ?? '');
      setCouldImprove(entry.prompts.couldImprove ?? '');
      setFocusTomorrow(entry.prompts.focusTomorrow ?? '');
      setTagsRaw(entry.tags.join(', '));
    } else {
      setEditing(null);
      setDate(today);
      setTitle('');
      setReflectionType('daily');
      setMood('focused');
      setContent('');
      setGratitudeRaw('');
      setAchievementsRaw('');
      setChallenges('');
      setLearnedToday('');
      setWentWell('');
      setCouldImprove('');
      setFocusTomorrow('');
      setTagsRaw('');
    }
    setEditorOpen(true);
  };

  const handleSave = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!content.trim() && !learnedToday.trim() && !wentWell.trim()) return;
    const now = new Date().toISOString();
    const id = editing?.id ?? generateId();
    const payload: JournalEntry = {
      id,
      date,
      title: title.trim() || undefined,
      content: content.trim(),
      mood: mood || undefined,
      gratitude: gratitudeRaw.split('\n').map((s) => s.trim()).filter(Boolean),
      achievements: achievementsRaw.split('\n').map((s) => s.trim()).filter(Boolean),
      challenges: challenges.trim() || undefined,
      prompts: {
        learnedToday: learnedToday.trim() || undefined,
        wentWell: wentWell.trim() || undefined,
        couldImprove: couldImprove.trim() || undefined,
        focusTomorrow: focusTomorrow.trim() || undefined,
      },
      tags: tagsRaw.split(',').map((s) => s.trim()).filter(Boolean),
      reflectionType,
      isDemo: editing?.isDemo,
      createdAt: editing?.createdAt ?? now,
      updatedAt: now,
    };

    await db.journalEntries.put(payload);
    setSelectedId(id);
    setEditorOpen(false);
    pushToast({ title: 'Journal entry saved locally', variant: 'success' });
  };

  const handleDelete = async (id: string) => {
    await db.journalEntries.delete(id);
    if (selectedId === id) setSelectedId(null);
    pushToast({ title: 'Journal entry deleted', variant: 'default' });
  };

  const handleExportMarkdown = () => {
    const md = entries
      .map((e) => {
        const lines = [
          `# ${e.date} — ${e.title || e.reflectionType.toUpperCase()}`,
          e.mood ? `*Mood: ${e.mood}*` : '',
          e.tags.length ? `Tags: ${e.tags.map((t) => `#${t}`).join(' ')}` : '',
          '',
          e.content,
          e.gratitude.length ? `\n**Gratitude:**\n${e.gratitude.map((g) => `- ${g}`).join('\n')}` : '',
          e.achievements.length
            ? `\n**Achievements:**\n${e.achievements.map((a) => `- ${a}`).join('\n')}`
            : '',
          e.prompts.learnedToday ? `\n**What did I learn today?** ${e.prompts.learnedToday}` : '',
          e.prompts.wentWell ? `\n**What went well?** ${e.prompts.wentWell}` : '',
          e.prompts.couldImprove ? `\n**What could I improve?** ${e.prompts.couldImprove}` : '',
          e.prompts.focusTomorrow
            ? `\n**What deserves my attention tomorrow?** ${e.prompts.focusTomorrow}`
            : '',
          '\n---\n',
        ];
        return lines.filter(Boolean).join('\n');
      })
      .join('\n');

    const blob = new Blob([md], { type: 'text/markdown;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `life-os-journal-${today}.md`;
    a.click();
    URL.revokeObjectURL(url);
    pushToast({ title: 'Journal exported to Markdown', variant: 'success' });
  };

  return (
    <div>
      <PageHeader
        title="Private Journal & Reflections"
        subtitle="100% local IndexedDB storage—journal entries never leave your browser."
        actions={
          <>
            <Badge variant="success">
              <Lock className="h-3 w-3" /> Local-Only
            </Badge>
            <Button size="sm" variant="secondary" onClick={handleExportMarkdown}>
              <Download className="h-3.5 w-3.5" /> Export Markdown
            </Button>
            <Button size="sm" onClick={() => openEditor()}>
              <Plus className="h-3.5 w-3.5" /> New Entry
            </Button>
          </>
        }
      />

      <Card className="mb-5">
        <div className="grid grid-cols-1 sm:grid-cols-4 gap-3">
          <div className="relative sm:col-span-2">
            <Search className="h-3.5 w-3.5 text-[var(--text-muted)] absolute left-3 top-3" />
            <Input
              className="pl-8"
              placeholder="Search entries, lessons, or tags..."
              value={search}
              onChange={(e) => setSearch(e.target.value)}
            />
          </div>
          <Select
            value={filterType}
            onChange={(e) => setFilterType(e.target.value as 'all' | ReflectionType)}
          >
            <option value="all">All Reflections</option>
            <option value="daily">Daily</option>
            <option value="weekly">Weekly</option>
            <option value="monthly">Monthly</option>
          </Select>
          <Input
            type="date"
            value={filterDate}
            onChange={(e) => setFilterDate(e.target.value)}
            title="Filter by date"
          />
        </div>
      </Card>

      {filtered.length === 0 ? (
        <EmptyState
          icon={<NotebookPen className="h-5 w-5" />}
          title="Your private journal is empty"
          description="Write daily entries, gratitude notes, lessons learned, and weekly reflections locally."
          action={<Button onClick={() => openEditor()}>Write First Entry</Button>}
        />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
          <div className="space-y-2.5">
            {filtered.map((entry) => (
              <button
                key={entry.id}
                type="button"
                onClick={() => setSelectedId(entry.id)}
                className={`w-full text-left rounded-xl border p-3.5 transition-colors cursor-pointer ${
                  activeEntry?.id === entry.id
                    ? 'border-[var(--accent)] bg-[var(--accent-soft)]'
                    : 'border-[var(--border-subtle)] bg-[var(--bg-surface)] hover:border-[var(--border-strong)]'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="font-mono-num text-[11px] text-[var(--text-muted)]">
                    {entry.date}
                  </span>
                  <div className="flex gap-1">
                    <Badge variant="neutral">{entry.reflectionType}</Badge>
                    {entry.mood && <Badge variant="accent">{entry.mood}</Badge>}
                  </div>
                </div>
                <div className="mt-1.5 text-xs font-semibold text-[var(--text-primary)] truncate">
                  {entry.title || 'Untitled Reflection'}
                </div>
                <p className="mt-1 text-xs text-[var(--text-secondary)] line-clamp-2">
                  {entry.content}
                </p>
              </button>
            ))}
          </div>

          <Card className="lg:col-span-2">
            {activeEntry && (
              <>
                <CardHeader
                  title={activeEntry.title || `${activeEntry.reflectionType} reflection`}
                  subtitle={`${activeEntry.date}${activeEntry.mood ? ` · Mood: ${activeEntry.mood}` : ''}`}
                  action={
                    <div className="flex gap-2">
                      <Button size="sm" variant="secondary" onClick={() => openEditor(activeEntry)}>
                        Edit
                      </Button>
                      <button
                        type="button"
                        onClick={() => handleDelete(activeEntry.id)}
                        className="rounded p-1.5 text-[var(--text-muted)] hover:bg-[var(--danger-soft)] hover:text-[var(--danger)] cursor-pointer"
                        aria-label="Delete journal entry"
                      >
                        <Trash2 className="h-4 w-4" />
                      </button>
                    </div>
                  }
                />

                <div className="space-y-4 text-sm text-[var(--text-primary)] leading-relaxed">
                  {activeEntry.content && (
                    <p className="whitespace-pre-wrap">{activeEntry.content}</p>
                  )}

                  {activeEntry.gratitude.length > 0 && (
                    <div className="rounded-lg bg-[var(--bg-elevated)] p-3.5 text-xs">
                      <div className="font-semibold mb-1.5 text-[var(--success)]">Gratitude</div>
                      <ul className="list-disc pl-4 space-y-1 text-[var(--text-secondary)]">
                        {activeEntry.gratitude.map((g, i) => (
                          <li key={i}>{g}</li>
                        ))}
                      </ul>
                    </div>
                  )}

                  {activeEntry.achievements.length > 0 && (
                    <div className="rounded-lg bg-[var(--bg-elevated)] p-3.5 text-xs">
                      <div className="font-semibold mb-1.5 text-[var(--accent)]">Daily Achievements</div>
                      <ul className="list-disc pl-4 space-y-1 text-[var(--text-secondary)]">
                        {activeEntry.achievements.map((a, i) => (
                          <li key={i}>{a}</li>
                        ))}
                      </ul>
                    </div>
                  )}

                  {(activeEntry.prompts.learnedToday ||
                    activeEntry.prompts.wentWell ||
                    activeEntry.prompts.couldImprove ||
                    activeEntry.prompts.focusTomorrow) && (
                    <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
                      {activeEntry.prompts.learnedToday && (
                        <div className="rounded-lg border border-[var(--border-subtle)] p-3">
                          <div className="font-semibold text-[var(--text-muted)]">
                            What did I learn today?
                          </div>
                          <p className="mt-1 text-[var(--text-primary)]">
                            {activeEntry.prompts.learnedToday}
                          </p>
                        </div>
                      )}
                      {activeEntry.prompts.wentWell && (
                        <div className="rounded-lg border border-[var(--border-subtle)] p-3">
                          <div className="font-semibold text-[var(--text-muted)]">
                            What went well?
                          </div>
                          <p className="mt-1 text-[var(--text-primary)]">
                            {activeEntry.prompts.wentWell}
                          </p>
                        </div>
                      )}
                      {activeEntry.prompts.couldImprove && (
                        <div className="rounded-lg border border-[var(--border-subtle)] p-3">
                          <div className="font-semibold text-[var(--text-muted)]">
                            What could I improve?
                          </div>
                          <p className="mt-1 text-[var(--text-primary)]">
                            {activeEntry.prompts.couldImprove}
                          </p>
                        </div>
                      )}
                      {activeEntry.prompts.focusTomorrow && (
                        <div className="rounded-lg border border-[var(--border-subtle)] p-3">
                          <div className="font-semibold text-[var(--text-muted)]">
                            What deserves attention tomorrow?
                          </div>
                          <p className="mt-1 text-[var(--text-primary)]">
                            {activeEntry.prompts.focusTomorrow}
                          </p>
                        </div>
                      )}
                    </div>
                  )}

                  {activeEntry.tags.length > 0 && (
                    <div className="flex flex-wrap gap-1.5 pt-2">
                      {activeEntry.tags.map((t) => (
                        <Badge key={t} variant="neutral">
                          #{t}
                        </Badge>
                      ))}
                    </div>
                  )}
                </div>
              </>
            )}
          </Card>
        </div>
      )}

      <Modal
        open={editorOpen}
        onClose={() => setEditorOpen(false)}
        title={editing ? 'Edit Journal Entry' : 'New Private Journal Entry'}
        maxWidthClass="max-w-2xl"
      >
        <form onSubmit={handleSave} className="space-y-4">
          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <Field label="Date">
              <Input type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
            </Field>
            <Field label="Type">
              <Select
                value={reflectionType}
                onChange={(e) => setReflectionType(e.target.value as ReflectionType)}
              >
                <option value="daily">Daily Entry</option>
                <option value="weekly">Weekly Reflection</option>
                <option value="monthly">Monthly Reflection</option>
              </Select>
            </Field>
            <Field label="Mood Check-in (Opt.)">
              <Select value={mood} onChange={(e) => setMood(e.target.value as MoodOption | '')}>
                <option value="">Skip</option>
                {MOODS.map((m) => (
                  <option key={m} value={m}>
                    {m}
                  </option>
                ))}
              </Select>
            </Field>
          </div>

          <Field label="Title (Optional)">
            <Input
              placeholder="Give this reflection a headline"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
            />
          </Field>

          <Field label="Main Journal Entry">
            <Textarea
              className="min-h-[110px]"
              placeholder="Write freely. Everything stays strictly local."
              value={content}
              onChange={(e) => setContent(e.target.value)}
            />
          </Field>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="Gratitude (one per line)">
              <Textarea
                className="min-h-[70px]"
                value={gratitudeRaw}
                onChange={(e) => setGratitudeRaw(e.target.value)}
              />
            </Field>
            <Field label="Daily Achievements (one per line)">
              <Textarea
                className="min-h-[70px]"
                value={achievementsRaw}
                onChange={(e) => setAchievementsRaw(e.target.value)}
              />
            </Field>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <Field label="What did I learn today?">
              <Input value={learnedToday} onChange={(e) => setLearnedToday(e.target.value)} />
            </Field>
            <Field label="What went well?">
              <Input value={wentWell} onChange={(e) => setWentWell(e.target.value)} />
            </Field>
            <Field label="What could I improve?">
              <Input value={couldImprove} onChange={(e) => setCouldImprove(e.target.value)} />
            </Field>
            <Field label="What deserves attention tomorrow?">
              <Input value={focusTomorrow} onChange={(e) => setFocusTomorrow(e.target.value)} />
            </Field>
          </div>

          <Field label="Tags (comma separated)">
            <Input
              placeholder="focus, learning, finance"
              value={tagsRaw}
              onChange={(e) => setTagsRaw(e.target.value)}
            />
          </Field>

          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setEditorOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Save Entry</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
