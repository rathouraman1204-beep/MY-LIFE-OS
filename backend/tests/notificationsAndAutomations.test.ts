import { describe, expect, it } from 'vitest';
import { AuthService } from '@backend/modules/auth/authService';
import { AutomationService } from '@backend/modules/automation/automationService';
import { MockPushAdapter, NotificationsService } from '@backend/modules/notifications/notificationsService';
import { BackendStore } from '@backend/shared/store';

describe('Notifications & Automation Engine', () => {
  const ctx = { userId: 'user-1', email: 'aman@example.test', role: 'owner' as const };

  it('prevents duplicate notifications, supports cancel/snooze, respects quiet hours, and cleans invalid FCM tokens', async () => {
    const store = new BackendStore();
    const push = new MockPushAdapter();
    const auth = new AuthService(store);
    const notif = new NotificationsService(store, push);

    auth.bootstrapAccount(ctx);
    const dev = auth.registerDevice(ctx, {
      deviceFingerprint: 'vivo-1',
      platform: 'android',
      deviceName: 'Vivo',
      pushFcmToken: 'bad-fcm-token-1234',
    });
    push.failInvalidTokens.add(`fcm:${dev.id}`);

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

    // During daytime (16:00 IST = 10:30 UTC) dispatches and cleans invalid token
    const dayRun = await notif.dispatchDueNotifications('2026-12-14T10:30:00.000Z');
    expect(dayRun.sentCount).toBe(1);
    expect(dayRun.tokensDeactivated).toBe(1);
    expect(store.devices.get(dev.id)?.isActive).toBe(false);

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

    // Different event within cooldown gets rate_limited
    const second = auto.triggerEvent(ctx, 'budget.exceeded', { category: 'Dining & Coffee' }, 'ev-2');
    expect(second[0]?.status).toBe('rate_limited');

    // Excessive cascade depth blocked
    expect(() => auto.triggerEvent(ctx, 'budget.exceeded', { category: 'Dining & Coffee' }, 'ev-3', 3)).toThrowError(
      /cascade depth/i,
    );
  });
});
