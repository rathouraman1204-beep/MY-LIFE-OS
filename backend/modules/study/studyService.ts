import type { AuthContext } from '@backend/shared/authGuard';
import { addDaysIso, formatDateInTz } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type LearningNodeRow, type StudySessionRow, type SubjectRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class StudyService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public createSubject(
    ctx: AuthContext,
    input: { name: string; color?: string; targetHoursPerWeek?: number },
  ): SubjectRow {
    const authed = this.auth.authorize(ctx);
    const id = crypto.randomUUID();
    const subject: SubjectRow = {
      id,
      userId: authed.userId,
      name: input.name.trim(),
      color: input.color ?? '#6366F1',
      targetHoursPerWeek: input.targetHoursPerWeek ?? 5,
      updatedAt: new Date().toISOString(),
    };
    this.store.subjects.set(`${authed.userId}:${id}`, subject);
    return subject;
  }

  public logStudySession(
    ctx: AuthContext,
    input: {
      subjectId: string;
      topicId?: string;
      mode: 'stopwatch' | 'pomodoro' | 'manual';
      startedAt: string;
      endedAt: string;
      durationMinutes: number;
      notes?: string;
    },
  ): StudySessionRow {
    const authed = this.auth.authorize(ctx);
    const session: StudySessionRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      ...input,
    };
    this.store.studySessions.push(session);
    if (input.topicId) {
      const node = this.store.learningNodes.get(`${authed.userId}:${input.topicId}`);
      if (node) node.studyMinutesLogged += input.durationMinutes;
    }
    return session;
  }

  public recordRevisionOutcome(
    ctx: AuthContext,
    nodeId: string,
    qualityScore: 1 | 2 | 3 | 4 | 5,
    todayIso = formatDateInTz(new Date(), 'Asia/Kolkata'),
  ): LearningNodeRow {
    const authed = this.auth.authorize(ctx);
    const node = this.store.learningNodes.get(`${authed.userId}:${nodeId}`);
    if (!node) throw new ApiError(404, 'NOT_FOUND', 'Learning topic not found.');

    // SM-2 inspired spaced repetition scheduling
    if (qualityScore < 3) {
      node.spacedIntervalDays = 1;
      node.status = 'review_needed';
    } else {
      node.spacedIntervalDays =
        node.spacedIntervalDays <= 1
          ? 3
          : Math.round(node.spacedIntervalDays * node.spacedEaseFactor);
      node.status = qualityScore >= 4 ? 'completed' : 'in_progress';
    }
    node.understanding = qualityScore;
    node.spacedEaseFactor = Math.max(
      1.3,
      Number((node.spacedEaseFactor + (0.1 - (5 - qualityScore) * (0.08 + (5 - qualityScore) * 0.02))).toFixed(2)),
    );
    node.nextRevisionDate = addDaysIso(todayIso, node.spacedIntervalDays);
    return node;
  }

  public getTodayStudyProgress(ctx: AuthContext, todayIso = formatDateInTz(new Date(), 'Asia/Kolkata')): {
    minutesToday: number;
    targetMinutes: number;
    progressPercent: number;
  } {
    const authed = this.auth.authorize(ctx);
    const prefs = this.store.preferences.get(authed.userId);
    const targetMinutes = Number(prefs?.dailyStudyTargetMinutes ?? 120);
    const minutesToday = this.store.studySessions
      .filter((s) => s.userId === authed.userId && s.startedAt.startsWith(todayIso))
      .reduce((sum, s) => sum + s.durationMinutes, 0);
    const progressPercent =
      targetMinutes > 0 ? Math.min(100, Math.round((minutesToday / targetMinutes) * 100)) : 0;
    return { minutesToday, targetMinutes, progressPercent };
  }
}
