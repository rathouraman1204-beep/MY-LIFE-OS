import { describe, expect, it } from 'vitest';
import { AttendanceService } from '@backend/modules/attendance/attendanceService';
import { SalaryService } from '@backend/modules/salary/salaryService';
import { WorkService } from '@backend/modules/work/workService';
import { BackendStore } from '@backend/shared/store';

describe('Work, Attendance, Salary & Geofencing', () => {
  const ctx = { userId: 'user-1', email: 'aman@example.test', role: 'owner' as const };

  it('calculates overnight shifts, half-day leave, overtime, and preserves historical pay rates', () => {
    const store = new BackendStore();
    const work = new WorkService(store);
    const attendance = new AttendanceService(store);
    const salary = new SalaryService(store);

    // Day 1: ₹1,000/day rule -> 100000 paise
    work.updateWorkSettings(ctx, {
      payRule: { basis: 'daily', rateMinor: 100000, currency: 'INR', paidDaysInMonth: 26, paidLeaveMinutes: 480 },
      overtimeEnabled: true,
      overtimeThresholdMinutes: 480,
    });

    // Night shift: 19:00 -> 04:00 with 30m break = 510 worked mins (30m overtime)
    const nightDay = attendance.upsertWorkDay(ctx, {
      id: '2026-12-10',
      status: 'worked',
      units: 1,
      startTime: '19:00',
      endTime: '04:00',
      breakMinutes: 30,
      notes: 'Overnight shift',
    });
    expect(nightDay.workedMinutes).toBe(510);
    expect(nightDay.overtimeMinutes).toBe(30);
    expect(nightDay.estimatedPayMinor).toBe(100000);

    // Half-day paid leave
    const halfDay = attendance.upsertWorkDay(ctx, {
      id: '2026-12-11',
      status: 'paid_leave',
      units: 0.5,
      breakMinutes: 0,
      notes: 'Half-day leave',
    });
    expect(halfDay.estimatedPayMinor).toBe(50000);

    // Future rate hike to ₹1,500/day MUST NOT mutate historical 2026-12-10 / 2026-12-11 pay!
    work.updateWorkSettings(ctx, {
      payRule: { basis: 'daily', rateMinor: 150000, currency: 'INR', paidDaysInMonth: 26, paidLeaveMinutes: 480 },
    });
    attendance.upsertWorkDay(ctx, {
      id: '2026-12-12',
      status: 'worked',
      units: 1,
      startTime: '09:00',
      endTime: '17:30',
      breakMinutes: 30,
      notes: 'New rate day',
    });

    const payroll = salary.calculateMonthlyPayroll(ctx, '2026-12');
    expect(payroll.workedDays).toBe(2);
    expect(payroll.paidLeaveDays).toBe(0.5);
    expect(payroll.grossExpectedMinor).toBe(100000 + 50000 + 150000);
  });

  it('enforces geofence opt-in, suppresses duplicates & temporary exits, and supports undo', () => {
    const store = new BackendStore();
    const work = new WorkService(store);
    const attendance = new AttendanceService(store);

    expect(() =>
      work.registerWorkplace(ctx, {
        name: 'Office',
        latitude: 28.6139,
        longitude: 77.209,
        geofenceEnabled: true,
        optInConfirmed: false,
      }),
    ).toThrowError(/opt-in/i);

    const wp = work.registerWorkplace(ctx, {
      name: 'Office',
      latitude: 28.6139,
      longitude: 77.209,
      temporaryExitGraceMinutes: 20,
      geofenceEnabled: true,
      optInConfirmed: true,
    });

    // Arrival at 18:54 IST (13:24 UTC)
    const arrival = attendance.processGeofenceEvent(ctx, {
      workplaceId: wp.id,
      transition: 'enter',
      occurredAt: '2026-12-14T13:24:00.000Z',
      deviceId: 'vivo-1',
      idempotencyKey: 'geo-arr-1',
    });
    expect(arrival.processedStatus).toBe('processed');
    expect(arrival.bannerMessage).toContain('18:54');

    // Duplicate arrival suppressed
    const dupArrival = attendance.processGeofenceEvent(ctx, {
      workplaceId: wp.id,
      transition: 'dwell',
      occurredAt: '2026-12-14T13:26:00.000Z',
      deviceId: 'vivo-1',
      idempotencyKey: 'geo-arr-2',
    });
    expect(dupArrival.processedStatus).toBe('deduplicated');

    // Temporary exit after 10 mins ignored (< 20 min grace)
    const tempExit = attendance.processGeofenceEvent(ctx, {
      workplaceId: wp.id,
      transition: 'exit',
      occurredAt: '2026-12-14T13:34:00.000Z',
      deviceId: 'vivo-1',
      idempotencyKey: 'geo-exit-temp',
    });
    expect(tempExit.processedStatus).toBe('ignored_temporary_exit');

    // Real departure next morning 04:00 IST (22:30 UTC)
    const realExit = attendance.processGeofenceEvent(ctx, {
      workplaceId: wp.id,
      transition: 'exit',
      occurredAt: '2026-12-14T22:30:00.000Z',
      deviceId: 'vivo-1',
      idempotencyKey: 'geo-exit-real',
    });
    expect(realExit.processedStatus).toBe('processed');
    expect(realExit.workDay?.endTime).toBe('04:00');
    expect(realExit.workDay?.workedMinutes).toBe(546);

    // Undo check-in cleanly removes day and records undo audit event
    const undone = attendance.undoCheckIn(ctx, '2026-12-14');
    expect(undone.undone).toBe(true);
    expect(store.workDays.has(`${ctx.userId}:2026-12-14`)).toBe(false);
  });
});
