import { describe, expect, it } from 'vitest';
import { AuthService } from '@backend/modules/auth/authService';
import { AutomationService } from '@backend/modules/automation/automationService';
import { MockPushAdapter, NotificationsService } from '@backend/modules/notifications/notificationsService';
import { BackendStore } from '@backend/shared/store';

describe('Notifications & Automation Engine', () => {
  const ctx = { userId: 'user-1', email: 'aman@example.test', role: 'owner' as const };

  it('never marks sent on provider rejection, retries transient failures with backoff, and marks sent only when accepted', async () => {
    const store = new BackendStore();
    const push = new MockPushAdapter();
    const auth = new AuthService(store);
    const notif = new NotificationsService(store, push);

    auth.bootstrapAccount(ctx);
    const badDev = auth.registerDevice(ctx, {
      deviceFingerprint: 'vivo-bad',
      platform: 'android',
      deviceName: 'Vivo Bad Token',
      pushFcmToken: 'bad-fcm-token-1234',
    });
    push.failInvalidTokens.add(`fcm:${badDev.id}`);

    const first = notif.scheduleNotification(ctx, {
      category: 'emi_reminder',
      title: 'Bike EMI due in 3 days',
      body: '₹4,500 due',
      dedupeKey: 'emi:bike:2026-12',
      scheduledFor: '2026-12-14T10:00:00.000Z',
    });
    const dup = notif.scheduleNotification(ctx, {
      category: 'emi_reminder',
      title: 'Bike EMI due in 3 days',
      body: '₹4,500 due',
      dedupeKey: 'emi:bike:2026-12',
      scheduledFor: '2026-12-14T10:00:00.000Z',
    });
    expect(dup.deduplicated).toBe(true);
    expect(dup.notification.id).toBe(first.notification.id);

    // During quiet hours (23:30 IST = 18:00 UTC) normal priority is suppressed
    const quietRun = await notif.dispatchDueNotifications('2026-12-14T18:00:00.000Z');
    expect(quietRun.suppressedQuietCount).toBe(1);
    expect(quietRun.sentCount).toBe(0);

    // Provider rejects unregistered token -> NOT marked sent, token deactivated, notification marked failed
    const rejectedRun = await notif.dispatchDueNotifications('2026-12-14T10:30:00.000Z');
    expect(rejectedRun.sentCount).toBe(0);
    expect(rejectedRun.failedCount).toBe(1);
    expect(rejectedRun.tokensDeactivated).toBe(1);
    expect(store.devices.get(badDev.id)?.isActive).toBe(false);
    expect(store.scheduledNotifications.get(first.notification.id)?.status).toBe('failed');

    // Register a healthy device + test transient 503 retry -> queued for backoff, then accepted
    const goodDev = auth.registerDevice(ctx, {
      deviceFingerprint: 'vivo-good',
      platform: 'android',
      deviceName: 'Vivo Primary',
      pushFcmToken: 'good-fcm-token-1234',
    });
    push.failTransientTokens.add(`fcm:${goodDev.id}`);

    const n2 = notif.scheduleNotification(ctx, {
      category: 'budget_warning',
      title: 'Food budget 90%',
      body: 'Check expenses',
      scheduledFor: '2026-12-14T10:00:00.000Z',
    });

    const retryRun = await notif.dispatchDueNotifications('2026-12-14T10:30:00.000Z');
    expect(retryRun.sentCount).toBe(0);
    expect(retryRun.retryScheduledCount).toBe(1);
    expect(store.scheduledNotifications.get(n2.notification.id)?.status).toBe('queued');

    // Clear transient failure and dispatch after backoff (+2 mins)
    push.failTransientTokens.delete(`fcm:${goodDev.id}`);
    const successRun = await notif.dispatchDueNotifications('2026-12-14T10:32:00.000Z');
    expect(successRun.sentCount).toBe(1);
    expect(store.scheduledNotifications.get(n2.notification.id)?.status).toBe('sent');

    // Cancel another reminder
    const rem = notif.scheduleNotification(ctx, {
      category: 'study_reminder',
      title: 'Study Python',
      body: '30m block',
      scheduledFor: '2026-12-15T10:00:00.000Z',
    });
    expect(notif.cancelNotification(ctx, rem.notification.id).status).toBe('cancelled');
  });

  it('evaluates WHEN/IF/THEN automation rules with idempotency, cooldown, and loop prevention', () => {
    const store = new BackendStore();
    const auto = new AutomationService(store);

    auto.createRule(ctx, {
      name: 'Budget warning',
      triggerType: 'event',
      triggerKey: 'budget.exceeded',
      conditions: [{ field: 'category', op: 'eq', value: 'Dining & Coffee' }],
      actionType: 'send_notification',
      actionParams: { title: 'Food budget exceeded' },
      cooldownSeconds: 300,
    });

    const first = auto.triggerEvent(ctx, 'budget.exceeded', { category: 'Dining & Coffee' }, 'ev-1');
    expect(first[0]?.status).toBe('succeeded');

    const second = auto.triggerEvent(ctx, 'budget.exceeded', { category: 'Dining & Coffee' }, 'ev-2');
    expect(second[0]?.status).toBe('rate_limited');

    expect(() => auto.triggerEvent(ctx, 'budget.exceeded', { category: 'Dining & Coffee' }, 'ev-3', 3)).toThrowError(
      /cascade depth/i,
    );
  });
});
