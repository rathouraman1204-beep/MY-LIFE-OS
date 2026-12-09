import 'fake-indexeddb/auto';
import { createClient } from '@supabase/supabase-js';
import { describe, expect, it, vi } from 'vitest';
import { exportFullBackup, restoreFullBackup, validateBackupJson } from '@/db/backup';
import { db } from '@/db/database';
import { estimateWorkPay, workedMinutes } from '@/lib/workPay';
import { applyRemoteRow, pushOutbox, registerSyncHooks } from '@/sync/syncEngine';
import { workDaySchema, type WorkDay, type WorkPayRule } from '@/types/schemas';

const timestamp = '2026-12-08T12:00:00.000Z';
const rule: WorkPayRule = {
  basis: 'hourly', currency: 'INR', rateMinor: 20_000, paidDaysInMonth: 26, paidLeaveMinutes: 480,
};
const shift: WorkDay = {
  id: '2026-12-08', status: 'worked', units: 1, startTime: '22:30', endTime: '06:00',
  breakMinutes: 30, notes: '', payRule: rule, updatedAt: timestamp,
};

describe('Work & Pay', () => {
  it('estimates overnight pay after the break and requires both shift times for hourly work', () => {
    expect(workedMinutes(shift)).toBe(420);
    expect(estimateWorkPay(shift, rule)).toBe(140_000);
    expect(workDaySchema.safeParse({ ...shift, endTime: undefined }).success).toBe(false);
    expect(workDaySchema.safeParse({ ...shift, breakMinutes: 450 }).success).toBe(false);
  });

  it('calculates daily and monthly rates, and counts half paid leave while unpaid leave pays zero', () => {
    const paidLeave: WorkDay = { ...shift, status: 'paid_leave', units: 0.5 };
    expect(estimateWorkPay(paidLeave, rule)).toBe(80_000);
    expect(estimateWorkPay(paidLeave, { ...rule, basis: 'monthly', rateMinor: 2_600_000 })).toBe(50_000);
    expect(estimateWorkPay(shift, { ...rule, basis: 'daily', rateMinor: 1_000_000 })).toBe(1_000_000);
    expect(estimateWorkPay({ ...paidLeave, status: 'unpaid_leave' }, rule)).toBe(0);
    expect(estimateWorkPay(shift, undefined)).toBeNull();
  });

  it('round-trips work data through backups and accepts older backups', async () => {
    await db.workDays.put(shift);
    await db.workSettings.put({ id: 'default', payRule: rule, annualPaidLeaveDays: 12, updatedAt: timestamp });
    const exported = await exportFullBackup();
    expect(exported.data.workDays).toEqual([shift]);
    expect(exported.data.workSettings[0]?.annualPaidLeaveDays).toBe(12);
    const { workDays, workSettings, ...oldData } = exported.data;
    const legacy = validateBackupJson(JSON.stringify({ ...exported, data: oldData }));
    expect(legacy.envelope?.data.workDays).toEqual([]);
    await db.workDays.clear();
    await db.workSettings.clear();
    await restoreFullBackup(exported);
    expect(await db.workDays.get(shift.id)).toEqual(shift);
    expect(await db.workSettings.get('default')).toEqual(workSettings[0]);
  });

  it('syncs changes to a nested pay rate and retains a newer edit made during an upload', async () => {
    await db.workSettings.clear();
    await db.syncOutbox.clear();
    registerSyncHooks();
    await db.workSettings.put({ id: 'default', payRule: rule, updatedAt: timestamp });
    const outboxId = 'workSettings:default';
    await vi.waitFor(async () => expect(await db.syncOutbox.get(outboxId)).toBeDefined());
    const nextTimestamp = '2026-12-08T12:05:00.000Z';
    const supabase = createClient('https://work-pay.test', 'test-public-key', {
      auth: { persistSession: false, autoRefreshToken: false },
      global: { fetch: async () => {
        await db.workSettings.update('default', { 'payRule.rateMinor': 25_000, updatedAt: nextTimestamp });
        await vi.waitFor(async () => expect((await db.syncOutbox.get(outboxId))?.updatedAt).toBe(nextTimestamp));
        return new Response(null, { status: 201 });
      } },
    });
    await pushOutbox(supabase, 'user-1');
    expect(await db.syncOutbox.get(outboxId)).toMatchObject({
      payload: { payRule: { rateMinor: 25_000 } }, updatedAt: nextTimestamp,
    });

    const remote = { ...shift, id: '2026-12-09' };
    const remoteRow = {
      user_id: 'user-1', table_name: 'workDays', record_id: remote.id, payload: remote,
      updated_at: nextTimestamp, deleted_at: null,
    };
    expect(await applyRemoteRow(remoteRow)).toBe(true);
    expect(await db.workDays.get(remote.id)).toMatchObject({ payRule: rule, status: 'worked' });
    expect(await db.syncOutbox.get(`workDays:${remote.id}`)).toBeUndefined();
  });
});
