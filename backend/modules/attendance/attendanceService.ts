import type { GeofenceEventResponseDto, WorkDayDto } from '@contracts/types';
import { geofenceEventSchema, workDayUpsertSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { formatDateInTz, formatTimeInTz, workedMinutesBetween } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { SalaryService } from '@backend/modules/salary/salaryService';
import { WorkService } from '@backend/modules/work/workService';

export class AttendanceService {
  private readonly auth: AuthService;
  private readonly work: WorkService;
  private readonly salary: SalaryService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
    this.work = new WorkService(store);
    this.salary = new SalaryService(store);
  }

  public upsertWorkDay(
    ctx: AuthContext,
    input: unknown,
    source: 'manual' | 'geofence' | 'imported' = 'manual',
  ): WorkDayDto {
    const authed = this.auth.authorize(ctx);
    const parsed = workDayUpsertSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid work day payload.', {
        issues: parsed.error.issues,
      });
    }
    const data = parsed.data;
    const settings = this.work.getWorkSettings(authed);
    const existing = this.store.workDays.get(`${authed.userId}:${data.id}`);

    // Preserve historical payRule if updating an existing day without an explicit new rule
    const effectiveRule = data.payRule ?? existing?.payRule ?? settings.payRule;

    const worked =
      data.status === 'worked'
        ? workedMinutesBetween(data.startTime, data.endTime, data.breakMinutes)
        : null;

    if (
      data.status === 'worked' &&
      data.startTime &&
      data.endTime &&
      worked === null
    ) {
      throw new ApiError(
        400,
        'VALIDATION_ERROR',
        'Shift duration must be longer than unpaid break.',
      );
    }

    const overtimeMinutes =
      settings.overtimeEnabled && worked !== null && worked > settings.overtimeThresholdMinutes
        ? worked - settings.overtimeThresholdMinutes
        : 0;

    const record: WorkDayDto = {
      id: data.id,
      userId: authed.userId,
      workplaceId: data.workplaceId ?? existing?.workplaceId,
      status: data.status,
      units: data.units,
      startTime: data.startTime,
      endTime: data.endTime,
      breakMinutes: data.breakMinutes,
      workedMinutes: worked,
      overtimeMinutes,
      payRule: effectiveRule,
      notes: data.notes,
      checkInSource: source,
      version: (existing?.version ?? 0) + 1,
      updatedAt: new Date().toISOString(),
    };
    record.estimatedPayMinor = this.salary.estimateDayPay(record, effectiveRule);

    this.store.workDays.set(`${authed.userId}:${record.id}`, record);

    if (source === 'manual') {
      this.store.attendanceEvents.push({
        id: crypto.randomUUID(),
        userId: authed.userId,
        workplaceId: record.workplaceId,
        workDayId: record.id,
        eventType: 'manual_correction',
        source: 'manual',
        occurredAt: new Date().toISOString(),
        isTemporaryExit: false,
        metadata: { previousVersion: existing?.version ?? null, newVersion: record.version },
        createdAt: new Date().toISOString(),
      });
    }

    return record;
  }

  public processGeofenceEvent(ctx: AuthContext, input: unknown): GeofenceEventResponseDto {
    const authed = this.auth.authorize(ctx);
    const parsed = geofenceEventSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid geofence event payload.', {
        issues: parsed.error.issues,
      });
    }
    const ev = parsed.data;

    // 1. Idempotency / duplicate event prevention
    const duplicate = this.store.geofenceEvents.find(
      (g) => g.userId === authed.userId && g.idempotencyKey === ev.idempotencyKey,
    );
    if (duplicate) {
      return {
        processedStatus: 'deduplicated',
        workDay: duplicate.resultingWorkDayId
          ? this.store.workDays.get(`${authed.userId}:${duplicate.resultingWorkDayId}`)
          : undefined,
      };
    }

    const workplace = this.store.workplaces.get(ev.workplaceId);
    if (!workplace || workplace.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Workplace not found.');
    }

    if (!workplace.geofenceEnabled) {
      this.store.geofenceEvents.push({
        id: crypto.randomUUID(),
        userId: authed.userId,
        ...ev,
        processedStatus: 'ignored_disabled',
      });
      return { processedStatus: 'ignored_disabled' };
    }

    const profile = this.store.profiles.get(authed.userId);
    const tz = profile?.timezone ?? 'Asia/Kolkata';
    const dt = new Date(ev.occurredAt);
    const localDate = formatDateInTz(dt, tz);
    const localTime = formatTimeInTz(dt, tz);

    if (ev.transition === 'enter' || ev.transition === 'dwell') {
      // Prevent duplicate arrival check-in for the same day if already checked in
      const existing = this.store.workDays.get(`${authed.userId}:${localDate}`);
      if (existing && existing.startTime) {
        this.store.geofenceEvents.push({
          id: crypto.randomUUID(),
          userId: authed.userId,
          ...ev,
          processedStatus: 'deduplicated',
          resultingWorkDayId: localDate,
        });
        return { processedStatus: 'deduplicated', workDay: existing };
      }

      const workDay = this.upsertWorkDay(
        authed,
        {
          id: localDate,
          workplaceId: workplace.id,
          status: 'worked',
          units: 1,
          startTime: localTime,
          breakMinutes: 0,
          notes: `Auto check-in at ${workplace.name}`,
        },
        'geofence',
      );

      this.store.attendanceEvents.push({
        id: crypto.randomUUID(),
        userId: authed.userId,
        workplaceId: workplace.id,
        workDayId: localDate,
        eventType: 'arrival',
        source: 'geofence',
        occurredAt: ev.occurredAt,
        deviceId: ev.deviceId,
        idempotencyKey: `att:${ev.idempotencyKey}`,
        isTemporaryExit: false,
        metadata: { localTime },
        createdAt: new Date().toISOString(),
      });

      this.store.geofenceEvents.push({
        id: crypto.randomUUID(),
        userId: authed.userId,
        ...ev,
        processedStatus: 'processed',
        resultingWorkDayId: localDate,
      });

      return {
        processedStatus: 'processed',
        bannerMessage: `Workplace detected. Attendance recorded at ${localTime}.`,
        workDay,
      };
    }

    // Exit transition: find open shift today or yesterday (overnight shift!)
    const prevDateObj = new Date(dt.getTime() - 24 * 60 * 60 * 1000);
    const prevDate = formatDateInTz(prevDateObj, tz);
    const openDay =
      this.store.workDays.get(`${authed.userId}:${localDate}`)?.startTime &&
      !this.store.workDays.get(`${authed.userId}:${localDate}`)?.endTime
        ? this.store.workDays.get(`${authed.userId}:${localDate}`)!
        : this.store.workDays.get(`${authed.userId}:${prevDate}`);

    if (!openDay || !openDay.startTime) {
      return { processedStatus: 'deduplicated' };
    }

    // Ignore quick temporary exits shorter than temporaryExitGraceMinutes
    const arrivalEv = [...this.store.attendanceEvents]
      .reverse()
      .find(
        (a) =>
          a.userId === authed.userId &&
          a.workDayId === openDay.id &&
          a.eventType === 'arrival' &&
          !a.undoneByEventId,
      );
    if (arrivalEv) {
      const elapsedMin = (dt.getTime() - Date.parse(arrivalEv.occurredAt)) / 60_000;
      if (elapsedMin >= 0 && elapsedMin < workplace.temporaryExitGraceMinutes) {
        this.store.geofenceEvents.push({
          id: crypto.randomUUID(),
          userId: authed.userId,
          ...ev,
          processedStatus: 'ignored_temporary_exit',
          resultingWorkDayId: openDay.id,
        });
        return { processedStatus: 'ignored_temporary_exit', workDay: openDay };
      }
    }

    const updated = this.upsertWorkDay(
      authed,
      {
        id: openDay.id,
        workplaceId: workplace.id,
        status: 'worked',
        units: openDay.units,
        startTime: openDay.startTime,
        endTime: localTime,
        breakMinutes: openDay.breakMinutes,
        notes: openDay.notes,
        payRule: openDay.payRule,
      },
      'geofence',
    );

    this.store.attendanceEvents.push({
      id: crypto.randomUUID(),
      userId: authed.userId,
      workplaceId: workplace.id,
      workDayId: openDay.id,
      eventType: 'departure',
      source: 'geofence',
      occurredAt: ev.occurredAt,
      deviceId: ev.deviceId,
      idempotencyKey: `att:${ev.idempotencyKey}`,
      isTemporaryExit: false,
      metadata: { localTime, workedMinutes: updated.workedMinutes },
      createdAt: new Date().toISOString(),
    });

    this.store.geofenceEvents.push({
      id: crypto.randomUUID(),
      userId: authed.userId,
      ...ev,
      processedStatus: 'processed',
      resultingWorkDayId: openDay.id,
    });

    return {
      processedStatus: 'processed',
      bannerMessage: `Departure recorded at ${localTime}.`,
      workDay: updated,
      overtimeMinutes: updated.overtimeMinutes,
      estimatedPayMinor: updated.estimatedPayMinor,
    };
  }

  public undoCheckIn(ctx: AuthContext, workDayId: string): { undone: boolean; workDayId: string } {
    const authed = this.auth.authorize(ctx);
    const key = `${authed.userId}:${workDayId}`;
    const existing = this.store.workDays.get(key);
    if (!existing) throw new ApiError(404, 'NOT_FOUND', 'Work day record not found.');

    const undoId = crypto.randomUUID();
    for (const ev of this.store.attendanceEvents) {
      if (ev.userId === authed.userId && ev.workDayId === workDayId && !ev.undoneByEventId) {
        ev.undoneByEventId = undoId;
      }
    }
    this.store.attendanceEvents.push({
      id: undoId,
      userId: authed.userId,
      workDayId,
      eventType: 'undo',
      source: 'manual',
      occurredAt: new Date().toISOString(),
      isTemporaryExit: false,
      metadata: { previousStartTime: existing.startTime },
      createdAt: new Date().toISOString(),
    });
    this.store.workDays.delete(key);
    return { undone: true, workDayId };
  }

  public detectMissingCheckouts(ctx: AuthContext, nowIso = new Date().toISOString()): WorkDayDto[] {
    const authed = this.auth.authorize(ctx);
    const today = formatDateInTz(new Date(nowIso), 'Asia/Kolkata');
    return Array.from(this.store.workDays.values()).filter(
      (d) =>
        d.userId === authed.userId &&
        d.status === 'worked' &&
        Boolean(d.startTime) &&
        !d.endTime &&
        d.id < today,
    );
  }
}
