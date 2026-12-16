import { db } from '@/db/database';
import { computeBudgetStatuses } from '@/lib/financeMath';
import { formatMoney, sumMinor } from '@/lib/money';
import { androidCommand, directAndroid } from '@/lib/androidTimers';
import type {
  Budget,
  Habit,
  PlannerTask,
  Transaction,
  UserPreferences,
} from '@/types/domain';

export interface WidgetTodoItem {
  id: string;
  title: string;
  time: string;
  done: boolean;
}

export interface AndroidWidgetSnapshot {
  todayExpenseText: string;
  monthExpenseText: string;
  budgetRemainingText: string;
  recentExpenseText: string;
  todos: WidgetTodoItem[];
}

export interface AndroidReminderPayload {
  id: string;
  title: string;
  body: string;
  route: string;
  triggerAtMs: number;
}

export interface WidgetTaskToggle {
  taskId: string;
  done: boolean;
  updatedAt: number;
}

export function buildAndroidWidgetSnapshot(params: {
  tasks: PlannerTask[];
  transactions: Transaction[];
  budgets: Budget[];
  prefs: UserPreferences;
  today: string;
  month: string;
}): AndroidWidgetSnapshot {
  const { tasks, transactions, budgets, prefs, today, month } = params;

  const todayExpenses = transactions.filter(
    (t) => t.type === 'expense' && t.date === today,
  );
  const monthExpenses = transactions.filter(
    (t) => t.type === 'expense' && t.date.startsWith(month),
  );

  const todayExpenseMinor = sumMinor(todayExpenses.map((t) => t.amountMinor));
  const monthExpenseMinor = sumMinor(monthExpenses.map((t) => t.amountMinor));

  const budgetStatuses = computeBudgetStatuses(budgets, transactions, month, today);
  const totalBudget = budgetStatuses.find((b) => b.budget.category === '__TOTAL__');
  const budgetRemainingText = totalBudget
    ? formatMoney(totalBudget.remainingMinor, prefs.currency)
    : '—';

  const latestExpense = monthExpenses[0] ?? todayExpenses[0];
  const recentExpenseText = latestExpense
    ? `Last: ${latestExpense.description} · ${formatMoney(latestExpense.amountMinor, prefs.currency)}`
    : 'Tap a preset below to log fast';

  const todayTasks = tasks
    .filter((t) => t.date === today)
    .sort((a, b) => {
      if (a.status === 'done' && b.status !== 'done') return 1;
      if (a.status !== 'done' && b.status === 'done') return -1;
      return a.order - b.order;
    })
    .slice(0, 5)
    .map((t) => ({
      id: t.id,
      title: t.title,
      time: t.startTime ? `${t.startTime}${t.crossesMidnight ? ' (+1d)' : ''}` : '',
      done: t.status === 'done',
    }));

  return {
    todayExpenseText: formatMoney(todayExpenseMinor, prefs.currency),
    monthExpenseText: formatMoney(monthExpenseMinor, prefs.currency),
    budgetRemainingText,
    recentExpenseText,
    todos: todayTasks,
  };
}

export function buildDailyReminderPayloads(params: {
  tasks: PlannerTask[];
  habits: Habit[];
  today: string;
  nowMs?: number;
}): AndroidReminderPayload[] {
  const { tasks, habits, today, nowMs = Date.now() } = params;
  const reminders: AndroidReminderPayload[] = [];

  const toTriggerMs = (hhmm: string): number | null => {
    const [hStr, mStr] = hhmm.split(':');
    const h = Number(hStr);
    const m = Number(mStr);
    if (!Number.isFinite(h) || !Number.isFinite(m)) return null;
    const [y, mo, d] = today.split('-').map(Number);
    if (!y || !mo || !d) return null;
    const dt = new Date(y, mo - 1, d, h, m, 0, 0);
    return dt.getTime();
  };

  for (const task of tasks) {
    if (task.date !== today || task.status === 'done' || !task.startTime) continue;
    const triggerAtMs = toTriggerMs(task.startTime);
    if (triggerAtMs && triggerAtMs > nowMs) {
      reminders.push({
        id: `task-${task.id}`,
        title: `Task · ${task.title}`,
        body: `Scheduled at ${task.startTime} (${task.category})`,
        route: '/planning/daily',
        triggerAtMs,
      });
    }
  }

  for (const habit of habits) {
    if (habit.archived || !habit.reminderTime) continue;
    const triggerAtMs = toTriggerMs(habit.reminderTime);
    if (triggerAtMs && triggerAtMs > nowMs) {
      reminders.push({
        id: `habit-${habit.id}`,
        title: `Habit · ${habit.name}`,
        body: `Daily check-in reminder (${habit.category})`,
        route: '/growth/habits',
        triggerAtMs,
      });
    }
  }

  return reminders.sort((a, b) => a.triggerAtMs - b.triggerAtMs).slice(0, 16);
}

export async function consumePendingAndroidWidgetToggles(): Promise<number> {
  if (!directAndroid) return 0;
  const raw = androidCommand('consume_widget_toggles');
  if (!raw || raw === '[]') return 0;

  let toggles: WidgetTaskToggle[] = [];
  try {
    toggles = JSON.parse(raw) as WidgetTaskToggle[];
  } catch {
    return 0;
  }

  if (!Array.isArray(toggles) || toggles.length === 0) return 0;
  let applied = 0;
  for (const item of toggles) {
    if (!item || !item.taskId) continue;
    const existing = await db.tasks.get(item.taskId);
    if (!existing) continue;
    await db.tasks.update(item.taskId, {
      status: item.done ? 'done' : 'todo',
      updatedAt: new Date(item.updatedAt || Date.now()).toISOString(),
    });
    applied++;
  }
  return applied;
}

export function pushAndroidWidgetsAndReminders(
  params: Parameters<typeof buildAndroidWidgetSnapshot>[0] & { habits: Habit[] },
  lastSent: Partial<Record<'widgets' | 'reminders', string>>,
): void {
  if (!directAndroid) return;
  const send = (name: 'widgets' | 'reminders', data: unknown) => {
    const payload = JSON.stringify(data);
    if (lastSent[name] !== payload && androidCommand(name, payload) === 'ok') {
      lastSent[name] = payload;
    }
  };
  send('widgets', buildAndroidWidgetSnapshot(params));
  send('reminders', buildDailyReminderPayloads(params));
}
