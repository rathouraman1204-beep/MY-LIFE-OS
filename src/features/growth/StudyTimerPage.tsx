import { directAndroid } from '@/lib/androidTimers';
import { PhoneTimerAlerts } from './PhoneTimerAlerts';
import React, { useEffect, useMemo, useState } from 'react';
import { Link, useSearchParams } from 'react-router-dom';
import { ShieldCheck, ChevronRight, Maximize2, Minimize2, CheckCircle2, Pause, Play, Plus, RotateCcw, Timer, Trash2 } from 'lucide-react';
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
  ProgressBar,
  Select,
  Textarea,
} from '@/components/ui';
import { db } from '@/db/database';
import { useLearningNodes, usePreferences, useStudySessions, useSubjects } from '@/db/hooks';
import { todayIso } from '@/lib/dates';
import { useTimerClock } from '@/lib/useTimerClock';
import { formatTimerClock, getStudyMinutesForRange } from '@/lib/studyMath';
import { generateId } from '@/lib/utils';
import { useAppStore } from '@/stores/useAppStore';
import { useTimerStore } from '@/stores/useTimerStore';

function FocusDial({ subject }: { subject?: string }) {
  const timer = useTimerStore((s) => s.timer);
  const { displayMs, elapsedMs } = useTimerClock(timer);
  return (
    <div className="focus-dial" data-state={timer.status}>
      <svg viewBox="0 0 220 220" aria-hidden>
        <circle cx="110" cy="110" r="104" stroke="var(--border-subtle)" />
        <circle cx="110" cy="110" r="95" stroke="var(--border-strong)" strokeDasharray="1 8.95" />
        <circle cx="110" cy="110" r="104" stroke="var(--metal)" strokeWidth="4"
          strokeLinecap="round" pathLength="100" strokeDasharray="100"
          strokeDashoffset={timer.mode === 'pomodoro' && timer.targetDurationMs
            ? 100 * (1 - displayMs / timer.targetDurationMs) : 100 - (elapsedMs % 60000) / 600} />
      </svg>
      <span>{timer.status === 'idle' ? 'Ready' : timer.status}</span>
      <strong className="font-mono-num" data-long={displayMs >= 3600000}>{formatTimerClock(displayMs)}</strong>
      <span>{subject ?? 'Free session'}</span>
    </div>
  );
}

export default function StudyTimerPage() {
  const prefs = usePreferences();
  const [params, setParams] = useSearchParams();
  const ambient = params.get('view') === 'ambient';
  const dialogRef = React.useRef<HTMLDialogElement>(null);
  const setAmbient = (open: boolean) => {
    const next = new URLSearchParams(params);
    if (open) next.set('view', 'ambient');
    else next.delete('view');
    setParams(next, { replace: true });
  };
  useEffect(() => {
    if (!ambient) return;
    const dialog = dialogRef.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, [ambient]);
  const subjects = useSubjects();
  const nodes = useLearningNodes();
  const sessions = useStudySessions();
  const pushToast = useAppStore((s) => s.pushToast);

  const { timer, setConfig, start, pause, resume, reset, completeAndLogSession } = useTimerStore();

  // Manual entry modal
  const [manualOpen, setManualOpen] = useState(false);
  const [manualSubjectId, setManualSubjectId] = useState('');
  const [manualTopicId, setManualTopicId] = useState('');
  const [manualDate, setManualDate] = useState(todayIso(prefs.timezone));
  const [manualMinutes, setManualMinutes] = useState('45');
  const [manualNotes, setManualNotes] = useState('');

  // Default subject selection if unset
  useEffect(() => {
    if (!timer.subjectId && subjects.length > 0) {
      void setConfig({ subjectId: subjects[0]!.id });
    }
  }, [timer.subjectId, subjects, setConfig]);

  const subjectTopics = useMemo(
    () => nodes.filter((n) => n.subjectId === timer.subjectId),
    [nodes, timer.subjectId],
  );
  const subjectMap = useMemo(() => new Map(subjects.map((s) => [s.id, s])), [subjects]);

  const today = todayIso(prefs.timezone);
  const todayMinutes = useMemo(
    () => getStudyMinutesForRange(sessions, today, today, prefs.timezone),
    [sessions, today, prefs.timezone],
  );
  const dailyGoalPct = Math.min(
    100,
    Math.round((todayMinutes / Math.max(1, prefs.dailyStudyTargetMinutes)) * 100),
  );

  const handleComplete = async () => {
    const saved = await completeAndLogSession();
    if (ambient) setAmbient(false);
    if (saved) {
      pushToast({
        title: `Logged ${saved.durationMinutes}m study session`,
        variant: 'success',
      });
    } else {
      pushToast({
        title: 'Session ended',
        description:
          timer.phase === 'break'
            ? 'Break complete — ready for next focus block.'
            : 'Sessions under 15 seconds or without a subject are not logged.',
        variant: 'default',
      });
    }
  };

  const handleManualSave = async (e: React.FormEvent) => {
    e.preventDefault();
    const subjId = manualSubjectId || subjects[0]?.id;
    if (!subjId) return;
    const mins = Math.max(1, Math.min(720, Number(manualMinutes) || 30));
    const endIso = `${manualDate}T18:00:00.000Z`;
    const startMs = new Date(endIso).getTime() - mins * 60_000;

    await db.studySessions.put({
      id: generateId(),
      subjectId: subjId,
      topicId: manualTopicId || undefined,
      mode: 'manual',
      startedAt: new Date(startMs).toISOString(),
      endedAt: endIso,
      durationMinutes: mins,
      notes: manualNotes.trim() || undefined,
      createdAt: new Date().toISOString(),
    });
    if (manualTopicId) {
      const node = await db.learningNodes.get(manualTopicId);
      if (node) {
        await db.learningNodes.update(manualTopicId, {
          studyMinutesLogged: node.studyMinutesLogged + mins,
          updatedAt: new Date().toISOString(),
        });
      }
    }
    setManualOpen(false);
    setManualNotes('');
    pushToast({ title: `Logged ${mins}m manual study session`, variant: 'success' });
  };

  const handleDeleteSession = async (id: string) => {
    await db.studySessions.delete(id);
    pushToast({ title: 'Study session deleted', variant: 'default' });
  };

  const clockPanel = (
    <div className="focus-clock text-center">
      <FocusDial subject={timer.subjectId ? subjectMap.get(timer.subjectId)?.name : undefined} />
      {!timer.subjectId && <p className="text-xs">Choose a subject to save your study time.</p>}
      {ambient && timer.status === 'idle' && timer.mode === 'pomodoro' && timer.phase === 'focus' && (
        <div className="duration-presets" role="group" aria-label="Focus duration">
          {Array.from(new Set([15, 25, 50, timer.focusMinutes])).sort((a, b) => a - b).map(minutes => (
            <button key={minutes} aria-pressed={timer.focusMinutes === minutes}
              onClick={() => void setConfig({ focusMinutes: minutes, targetDurationMs: minutes * 60_000 })}>
              {minutes} min
            </button>
          ))}
        </div>
      )}
      <div className="flex flex-wrap justify-center gap-2">
        {timer.status === 'idle' && (
          <Button size="lg" onClick={() => start()}>
            <Play className="h-4 w-4" /> Start {timer.mode === 'pomodoro' ? timer.phase : 'timer'}
          </Button>
        )}
        {timer.status === 'running' && (
          <Button size="lg" variant="secondary" onClick={() => pause()}>
            <Pause className="h-4 w-4" /> Pause
          </Button>
        )}
        {timer.status === 'paused' && (
          <Button size="lg" onClick={() => resume()}>
            <Play className="h-4 w-4" /> Resume
          </Button>
        )}
        {timer.status !== 'idle' && (
          <>
            <Button size="lg" variant="primary" onClick={handleComplete}>
              <CheckCircle2 className="h-4 w-4" /> Finish & Log
            </Button>
            <Button size="lg" variant="ghost" onClick={() => reset()}>
              <RotateCcw className="h-4 w-4" /> Reset
            </Button>
          </>
        )}
      </div>
    </div>
  );

  return (
    <div>
      <PageHeader
        title="Focus"
        actions={<>
          <Button size="sm" variant="secondary" aria-label="Open full-screen focus" onClick={() => setAmbient(true)}>
            <Maximize2 size={16} />
          </Button>
          <Button
            size="sm"
            variant="secondary"
            disabled={subjects.length === 0}
            onClick={() => {
              setManualSubjectId(subjects[0]?.id ?? '');
              setManualDate(today);
              setManualOpen(true);
            }}
          >
            <Plus className="h-3.5 w-3.5" /> Log time
          </Button>
        </>}
      />

      <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
        <Card className="focus-panel lg:col-span-2">
          <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[var(--border-subtle)] pb-4">
            <div className="segmented">
              {(['pomodoro', 'stopwatch'] as const).map((m) => (
                <button
                  key={m}
                  aria-pressed={timer.mode === m}
                  type="button"
                  disabled={timer.status !== 'idle'}
                  onClick={() =>
                    setConfig({
                      mode: m,
                      phase: 'focus',
                      targetDurationMs: m === 'pomodoro' ? timer.focusMinutes * 60_000 : 0,
                    })
                  }
                  className={`rounded-md px-3 py-1.5 text-xs font-medium capitalize cursor-pointer disabled:opacity-60 ${
                    timer.mode === m
                      ? 'bg-[var(--bg-surface)] text-[var(--text-primary)]'
                      : 'text-[var(--text-muted)]'
                  }`}
                >
                  {m}
                </button>
              ))}
            </div>

            {timer.mode === 'pomodoro' && (
              <div className="flex items-center gap-2 text-xs">
                <Badge variant={timer.phase === 'focus' ? 'accent' : 'success'}>
                  {timer.phase === 'focus' ? 'Focus' : 'Break'}
                </Badge>
                <button
                  type="button"
                  disabled={timer.status !== 'idle'}
                  onClick={() => {
                    const nextPhase = timer.phase === 'focus' ? 'break' : 'focus';
                    void setConfig({
                      phase: nextPhase,
                      targetDurationMs:
                        (nextPhase === 'focus' ? timer.focusMinutes : timer.breakMinutes) * 60_000,
                    });
                  }}
                  className="text-[var(--accent)] hover:underline cursor-pointer disabled:opacity-50"
                >
                  Switch to {timer.phase === 'focus' ? 'Break' : 'Focus'}
                </button>
              </div>
            )}
          </div>

          {ambient ? (
            <dialog ref={dialogRef} aria-label="Full-screen focus" className="ambient-view"
              onCancel={event => { event.preventDefault(); setAmbient(false); }}>
              <div className="ambient-space">
                <div className="ambient-heading">
                  <span>{timer.mode === 'stopwatch' ? 'Stopwatch' : timer.phase === 'focus' ? 'Focus' : 'Break'}</span>
                  <button aria-label="Exit full-screen focus" onClick={() => setAmbient(false)}><Minimize2 size={19} /></button>
                </div>
                {clockPanel}
                <button className="ambient-settings" onClick={() => setAmbient(false)}>Timer settings</button>
              </div>
            </dialog>
          ) : clockPanel}

          {directAndroid && (
            <div className="mb-4 border-y border-[var(--border-subtle)]">
              <Link to="/growth/feeds" className="flex min-h-12 items-center gap-2 text-sm font-semibold">
                <ShieldCheck size={17} /> Feed blocker <ChevronRight className="ml-auto" size={16} />
              </Link>
              <PhoneTimerAlerts />
            </div>
          )}

          <div className="flex flex-wrap justify-between gap-2 pb-4 text-xs font-semibold">
            <span>Today · {todayMinutes} / {prefs.dailyStudyTargetMinutes} min</span>
            <span>{sessions.length} {sessions.length === 1 ? 'session' : 'sessions'} in total</span>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-4 border-t border-[var(--border-subtle)] pt-4">
            <Field label="Subject">
              <Select
                value={timer.subjectId ?? ''}
                onChange={(e) => setConfig({ subjectId: e.target.value || null, topicId: null })}
              >
                <option value="">Select subject...</option>
                {subjects.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name}
                  </option>
                ))}
              </Select>
            </Field>

            <Field label="Topic (Optional)">
              <Select
                value={timer.topicId ?? ''}
                onChange={(e) => setConfig({ topicId: e.target.value || null })}
              >
                <option value="">General subject study</option>
                {subjectTopics.map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.title}
                  </option>
                ))}
              </Select>
            </Field>

            {timer.mode === 'pomodoro' && (
              <>
                <Field label="Focus Duration (minutes)">
                  <Input
                    type="number"
                    min="5"
                    max="180"
                    disabled={timer.status !== 'idle'}
                    value={timer.focusMinutes}
                    onChange={(e) => {
                      const mins = Math.max(5, Number(e.target.value) || 25);
                      void setConfig({
                        focusMinutes: mins,
                        targetDurationMs:
                          timer.phase === 'focus' ? mins * 60_000 : timer.targetDurationMs,
                      });
                    }}
                  />
                </Field>
                <Field label="Break Duration (minutes)">
                  <Input
                    type="number"
                    min="1"
                    max="60"
                    disabled={timer.status !== 'idle'}
                    value={timer.breakMinutes}
                    onChange={(e) => {
                      const mins = Math.max(1, Number(e.target.value) || 5);
                      void setConfig({
                        breakMinutes: mins,
                        targetDurationMs:
                          timer.phase === 'break' ? mins * 60_000 : timer.targetDurationMs,
                      });
                    }}
                  />
                </Field>
              </>
            )}

            <div className="sm:col-span-2">
              <Field label="Session Notes">
                <Input
                  placeholder="What are you focusing on in this block?"
                  value={timer.notes}
                  onChange={(e) => setConfig({ notes: e.target.value })}
                />
              </Field>
            </div>
          </div>
        </Card>

        <div className="space-y-4">
          <Card>
            <CardHeader
              title="Daily Study Target"
              subtitle={`${todayMinutes} / ${prefs.dailyStudyTargetMinutes} minutes`}
            />
            <ProgressBar value={dailyGoalPct} color="var(--success)" />
            <p className="mt-2 text-xs text-[var(--text-muted)]">
              {dailyGoalPct >= 100
                ? 'Daily goal reached! Remember to take breaks.'
                : `${Math.max(0, prefs.dailyStudyTargetMinutes - todayMinutes)} minutes remaining today.`}
            </p>
          </Card>

          <Card>
            <CardHeader title="Recent Sessions" subtitle="Latest logged study blocks" />
            {sessions.length === 0 ? (
              <EmptyState
                icon={<Timer className="h-5 w-5" />}
                title="No sessions yet"
                description="Complete a focus session or log study time manually."
              />
            ) : (
              <div className="divide-y divide-[var(--border-subtle)] max-h-[340px] overflow-y-auto">
                {sessions.slice(0, 12).map((s) => (
                  <div key={s.id} className="flex items-center justify-between gap-2 py-2.5 text-xs">
                    <div className="min-w-0">
                      <div className="font-medium truncate">
                        {subjectMap.get(s.subjectId)?.name ?? 'Subject'}
                      </div>
                      <div className="text-[11px] text-[var(--text-muted)]">
                        {s.startedAt.slice(0, 10)} · {s.mode}
                        {s.notes ? ` · ${s.notes}` : ''}
                      </div>
                    </div>
                    <div className="flex items-center gap-2 shrink-0">
                      <Badge variant="accent">{s.durationMinutes}m</Badge>
                      <button
                        type="button"
                        onClick={() => handleDeleteSession(s.id)}
                        className="text-[var(--text-muted)] hover:text-[var(--danger)] cursor-pointer"
                        aria-label="Delete session"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </Card>
        </div>
      </div>

      <Modal open={manualOpen} onClose={() => setManualOpen(false)} title="Log Manual Study Session">
        <form onSubmit={handleManualSave} className="space-y-4">
          <Field label="Subject">
            <Select
              value={manualSubjectId}
              onChange={(e) => {
                setManualSubjectId(e.target.value);
                setManualTopicId('');
              }}
            >
              {subjects.map((s) => (
                <option key={s.id} value={s.id}>
                  {s.name}
                </option>
              ))}
            </Select>
          </Field>
          <Field label="Topic (Optional)">
            <Select value={manualTopicId} onChange={(e) => setManualTopicId(e.target.value)}>
              <option value="">General study</option>
              {nodes
                .filter((n) => n.subjectId === manualSubjectId)
                .map((t) => (
                  <option key={t.id} value={t.id}>
                    {t.title}
                  </option>
                ))}
            </Select>
          </Field>
          <div className="grid grid-cols-2 gap-3">
            <Field label="Date">
              <Input
                type="date"
                required
                value={manualDate}
                onChange={(e) => setManualDate(e.target.value)}
              />
            </Field>
            <Field label="Duration (minutes)">
              <Input
                type="number"
                min="1"
                max="720"
                required
                value={manualMinutes}
                onChange={(e) => setManualMinutes(e.target.value)}
              />
            </Field>
          </div>
          <Field label="Notes">
            <Textarea
              placeholder="What did you cover?"
              value={manualNotes}
              onChange={(e) => setManualNotes(e.target.value)}
            />
          </Field>
          <div className="flex justify-end gap-2">
            <Button variant="ghost" onClick={() => setManualOpen(false)}>
              Cancel
            </Button>
            <Button type="submit">Log Session</Button>
          </div>
        </form>
      </Modal>
    </div>
  );
}
