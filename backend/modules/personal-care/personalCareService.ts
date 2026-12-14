import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type CareRoutineRow, type SleepRecordRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class PersonalCareService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public createRoutine(
    ctx: AuthContext,
    input: {
      routineType: CareRoutineRow['routineType'];
      title: string;
      steps: Array<{ id: string; label: string }>;
      reminderTime?: string;
    },
  ): CareRoutineRow {
    const authed = this.auth.authorize(ctx);
    const id = crypto.randomUUID();
    const routine: CareRoutineRow = {
      id,
      userId: authed.userId,
      routineType: input.routineType,
      title: input.title,
      steps: input.steps,
      reminderTime: input.reminderTime,
      isActive: true,
    };
    this.store.careRoutines.set(id, routine);
    return routine;
  }

  public logSleep(
    ctx: AuthContext,
    input: { sleepStart: string; sleepEnd: string; qualityScore?: number; isNightShiftRecovery?: boolean },
  ): SleepRecordRow {
    const authed = this.auth.authorize(ctx);
    const startMs = Date.parse(input.sleepStart);
    const endMs = Date.parse(input.sleepEnd);
    if (!Number.isFinite(startMs) || !Number.isFinite(endMs) || endMs <= startMs) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Sleep end must be after sleep start.');
    }
    const row: SleepRecordRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      sleepStart: input.sleepStart,
      sleepEnd: input.sleepEnd,
      durationMinutes: Math.round((endMs - startMs) / 60_000),
      qualityScore: input.qualityScore,
      isNightShiftRecovery: input.isNightShiftRecovery ?? false,
    };
    this.store.sleepRecords.push(row);
    return row;
  }
}
