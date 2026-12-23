import { workspace } from '@/db/workspace';
import { androidCommand, directAndroid, readPhoneTimer, writePhoneTimer } from '@/lib/androidTimers';
import { create } from 'zustand';
import { createDefaultActiveTimer, db } from '@/db/database';
import { computeElapsedTimerMs } from '@/lib/studyMath';
import { generateId } from '@/lib/utils';
import type { ActiveTimerState, StudySession } from '@/types/domain';

interface TimerStoreState {
  timer: ActiveTimerState;
  hydrated: boolean;
  hydrate: () => Promise<void>;
  setConfig: (partial: Partial<ActiveTimerState>) => Promise<void>;
  start: () => Promise<void>;
  pause: () => Promise<void>;
  resume: () => Promise<void>;
  reset: () => Promise<void>;
  completeAndLogSession: () => Promise<StudySession | null>;
}

const LOCAL_STORAGE_KEY = workspace.timer;

async function persistTimer(timer: ActiveTimerState, mirrorToPhone = true): Promise<void> {
  if (mirrorToPhone) writePhoneTimer(timer);
  try {
    localStorage.setItem(LOCAL_STORAGE_KEY, JSON.stringify(timer));
  } catch {
    // Ignore storage quota errors cleanly
  }
  await db.activeTimer.put(timer);
}

export const useTimerStore = create<TimerStoreState>((set, get) => ({
  timer: createDefaultActiveTimer(),
  hydrated: false,

  hydrate: async () => {
    let loaded: ActiveTimerState | undefined;
    try {
      const raw = localStorage.getItem(LOCAL_STORAGE_KEY);
      if (raw) loaded = JSON.parse(raw) as ActiveTimerState;
    } catch {
      loaded = undefined;
    }
    if (!loaded) {
      loaded = await db.activeTimer.get('active');
    }
    const next = loaded ?? createDefaultActiveTimer();
    set({ timer: next, hydrated: true });
    if (directAndroid) {
      if (!readPhoneTimer().status) writePhoneTimer(next);
      else await handlePhoneTimer();
    }
  },

  setConfig: async (partial) => {
    const current = get().timer;
    const updated: ActiveTimerState = { ...current, ...partial };
    set({ timer: updated });
    await persistTimer(updated);
  },

  start: async () => {
    const current = get().timer;
    const now = Date.now();
    const targetDurationMs =
      current.mode === 'pomodoro'
        ? (current.phase === 'focus' ? current.focusMinutes : current.breakMinutes) * 60_000
        : 0;
    const updated: ActiveTimerState = {
      ...current,
      status: 'running',
      startedAtMs: now,
      pausedAccumulatedMs: 0,
      targetDurationMs,
    };
    set({ timer: updated });
    await persistTimer(updated);
  },

  pause: async () => {
    const current = get().timer;
    if (current.status !== 'running') return;
    const elapsed = computeElapsedTimerMs(current, Date.now());
    const updated: ActiveTimerState = {
      ...current,
      status: 'paused',
      startedAtMs: null,
      pausedAccumulatedMs: elapsed,
    };
    set({ timer: updated });
    await persistTimer(updated);
  },

  resume: async () => {
    const current = get().timer;
    if (current.status !== 'paused') return;
    const updated: ActiveTimerState = {
      ...current,
      status: 'running',
      startedAtMs: Date.now(),
    };
    set({ timer: updated });
    await persistTimer(updated);
  },

  reset: async () => {
    const current = get().timer;
    const updated: ActiveTimerState = {
      ...current,
      status: 'idle',
      startedAtMs: null,
      pausedAccumulatedMs: 0,
      targetDurationMs:
        current.mode === 'pomodoro'
          ? (current.phase === 'focus' ? current.focusMinutes : current.breakMinutes) * 60_000
          : 0,
    };
    set({ timer: updated });
    await persistTimer(updated);
  },

  completeAndLogSession: async () => {
    const current = get().timer;
    const nowMs = Date.now();
    const measured = computeElapsedTimerMs(current, nowMs);
    const elapsedMs = current.mode === 'pomodoro' ? Math.min(measured, current.targetDurationMs) : measured;
    const durationMinutes = Math.max(1, Math.round(elapsedMs / 60_000));

    let created: StudySession | null = null;
    if (current.phase === 'focus' && current.subjectId && elapsedMs >= 15_000) {
      const endedAt = new Date(nowMs - (measured - elapsedMs)).toISOString();
      const startedAt = new Date(Date.parse(endedAt) - elapsedMs).toISOString();
      created = {
        id: generateId(),
        subjectId: current.subjectId,
        topicId: current.topicId ?? undefined,
        mode: current.mode,
        startedAt,
        endedAt,
        durationMinutes,
        notes: current.notes.trim() || undefined,
        createdAt: endedAt,
      };
      await db.studySessions.put(created);

      if (current.topicId) {
        const node = await db.learningNodes.get(current.topicId);
        if (node) {
          await db.learningNodes.update(current.topicId, {
            studyMinutesLogged: node.studyMinutesLogged + durationMinutes,
            updatedAt: endedAt,
          });
        }
      }
    }

    const nextPhase =
      current.mode === 'pomodoro' ? (current.phase === 'focus' ? 'break' : 'focus') : 'focus';
    const updated: ActiveTimerState = {
      ...current,
      status: 'idle',
      phase: nextPhase,
      startedAtMs: null,
      pausedAccumulatedMs: 0,
      targetDurationMs:
        current.mode === 'pomodoro'
          ? (nextPhase === 'focus' ? current.focusMinutes : current.breakMinutes) * 60_000
          : 0,
      notes: '',
    };
    set({ timer: updated });
    await persistTimer(updated);
    return created;
  },
}));

async function handlePhoneTimer() {
  const store = useTimerStore.getState();
  if (!store.hydrated) return;
  const snapshot = readPhoneTimer();
  // Consume the one-shot action with its snapshot, before another resume event can arrive.
  const startNext = androidCommand('next') === 'yes';
  if (snapshot.status && Object.entries(snapshot).some(([key, value]) => store.timer[key as keyof ActiveTimerState] !== value)) {
    const timer = { ...store.timer, ...snapshot };
    useTimerStore.setState({ timer });
    // Native notification controls can change the clock while the WebView sleeps.
    await persistTimer(timer, false);
  }
  if (startNext) {
    await store.completeAndLogSession();
    await store.start();
  }
}

if (directAndroid) window.addEventListener('lifeos-android', () => void handlePhoneTimer());
