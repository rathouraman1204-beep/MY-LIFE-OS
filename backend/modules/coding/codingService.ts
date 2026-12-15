import type { AuthContext } from '@backend/shared/authGuard';
import { addDaysIso, formatDateInTz } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type CodingSessionRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class CodingService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public logCodingSession(
    ctx: AuthContext,
    input: { language: string; durationMinutes: number; sessionDate?: string; projectId?: string; notes?: string },
  ): CodingSessionRow {
    const authed = this.auth.authorize(ctx);
    if (input.durationMinutes <= 0) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Coding duration must be positive.');
    }
    const row: CodingSessionRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      language: input.language.trim(),
      durationMinutes: input.durationMinutes,
      sessionDate: input.sessionDate ?? formatDateInTz(new Date(), 'Asia/Kolkata'),
      projectId: input.projectId,
      notes: input.notes,
    };
    this.store.codingSessions.push(row);
    return row;
  }

  public getCodingStreakDays(ctx: AuthContext, todayIso = formatDateInTz(new Date(), 'Asia/Kolkata')): number {
    const authed = this.auth.authorize(ctx);
    const activeDates = new Set(
      this.store.codingSessions
        .filter((s) => s.userId === authed.userId)
        .map((s) => s.sessionDate),
    );
    let streak = 0;
    let cursor = activeDates.has(todayIso) ? todayIso : addDaysIso(todayIso, -1);
    while (activeDates.has(cursor)) {
      streak += 1;
      cursor = addDaysIso(cursor, -1);
    }
    return streak;
  }
}
