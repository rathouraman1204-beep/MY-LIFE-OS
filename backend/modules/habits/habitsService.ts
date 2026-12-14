import type { AuthContext } from '@backend/shared/authGuard';
import { addDaysIso, formatDateInTz } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type HabitLogRow, type HabitRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class HabitsService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public createHabit(
    ctx: AuthContext,
    input: { name: string; category?: string; frequency?: HabitRow['frequency']; targetDaysPerWeek?: number; reminderTime?: string },
  ): HabitRow {
    const authed = this.auth.authorize(ctx);
    const id = crypto.randomUUID();
    const habit: HabitRow = {
      id,
      userId: authed.userId,
      name: input.name.trim(),
      category: input.category ?? 'Health',
      frequency: input.frequency ?? 'daily',
      targetDaysPerWeek: input.targetDaysPerWeek ?? 7,
      archived: false,
      reminderTime: input.reminderTime,
    };
    this.store.habits.set(`${authed.userId}:${id}`, habit);
    return habit;
  }

  public logHabit(
    ctx: AuthContext,
    habitId: string,
    date: string,
    status: 'completed' | 'skipped' = 'completed',
  ): HabitLogRow {
    const authed = this.auth.authorize(ctx);
    const habit = this.store.habits.get(`${authed.userId}:${habitId}`);
    if (!habit) throw new ApiError(404, 'NOT_FOUND', 'Habit not found.');
    const existing = this.store.habitLogs.find(
      (l) => l.userId === authed.userId && l.habitId === habitId && l.date === date,
    );
    if (existing) {
      existing.status = status;
      return existing;
    }
    const row: HabitLogRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      habitId,
      date,
      status,
    };
    this.store.habitLogs.push(row);
    return row;
  }

  public getStreak(ctx: AuthContext, habitId: string, todayIso = formatDateInTz(new Date(), 'Asia/Kolkata')): number {
    const authed = this.auth.authorize(ctx);
    const logs = new Map(
      this.store.habitLogs
        .filter((l) => l.userId === authed.userId && l.habitId === habitId)
        .map((l) => [l.date, l.status]),
    );
    let streak = 0;
    let cursor = logs.has(todayIso) ? todayIso : addDaysIso(todayIso, -1);
    while (logs.has(cursor)) {
      if (logs.get(cursor) === 'completed') streak += 1;
      cursor = addDaysIso(cursor, -1);
    }
    return streak;
  }
}
