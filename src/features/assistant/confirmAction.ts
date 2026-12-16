import { db } from '@/db/database';
import { todayIso } from '@/lib/dates';
import { generateId } from '@/lib/utils';
import { useTimerStore } from '@/stores/useTimerStore';
import type { Action } from './intents';

// ExpenseForm owns its own validation and save button.
export async function confirmAction(action: Exclude<Action, {kind:'expense'}>, timezone: string) {
  const now = new Date().toISOString();
  if (action.kind === 'timer') {
    const store = useTimerStore.getState();
    if (store.timer.status !== 'idle') throw Error('Finish your active session first.');
    await store.setConfig({ mode: 'pomodoro', phase: 'focus', focusMinutes: action.minutes });
    await store.start();
    return 'Your ' + action.minutes + '-minute focus session has started.';
  }
  if (action.kind === 'project') {
    await db.projects.add({
      id: generateId(), title: action.title, createdAt: now, updatedAt: now, stage: 'idea',
      techStack: [], milestones: [],
    });
    return 'Project saved in Projects.';
  }
  await db.tasks.add({
    id: generateId(), date: todayIso(timezone), title: action.title, priority: 'medium',
    category: 'Personal', status: 'todo', order: Date.now(), blockType: 'task',
    recurrence: 'none', createdAt: now, updatedAt: now,
  });
  return 'Added to today’s plan.';
}
