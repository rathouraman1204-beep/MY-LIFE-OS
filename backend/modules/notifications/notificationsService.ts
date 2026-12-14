import type { NotificationCategory, NotificationPreferenceDto } from '@contracts/types';
import type { AuthContext } from '@backend/shared/authGuard';
import { formatTimeInTz, isTimeInQuietWindow } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type ScheduledNotificationRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export interface PushDeliveryResult {
  delivered: boolean;
  invalidToken?: boolean;
  errorCode?: string;
}

export interface PushProviderAdapter {
  sendFcm(token: string, title: string, body: string, deepLink: string): Promise<PushDeliveryResult>;
  sendWebPush(subscription: Record<string, unknown>, title: string, body: string, deepLink: string): Promise<PushDeliveryResult>;
}

export class MockPushAdapter implements PushProviderAdapter {
  public readonly sent: Array<{ channel: string; title: string; deepLink: string }> = [];
  public failInvalidTokens = new Set<string>();

  async sendFcm(token: string, title: string, body: string, deepLink: string): Promise<PushDeliveryResult> {
    if (this.failInvalidTokens.has(token)) {
      return { delivered: false, invalidToken: true, errorCode: 'UNREGISTERED' };
    }
    this.sent.push({ channel: 'fcm', title, deepLink });
    return { delivered: true };
  }

  async sendWebPush(_sub: Record<string, unknown>, title: string, _body: string, deepLink: string): Promise<PushDeliveryResult> {
    this.sent.push({ channel: 'web_push', title, deepLink });
    return { delivered: true };
  }
}

export class NotificationsService {
  private readonly auth: AuthService;

  constructor(
    private readonly store: BackendStore,
    private readonly pushAdapter: PushProviderAdapter = new MockPushAdapter(),
  ) {
    this.auth = new AuthService(store);
  }

  public getPreference(ctx: AuthContext, category: NotificationCategory): NotificationPreferenceDto {
    const authed = this.auth.authorize(ctx);
    return (
      this.store.notificationPreferences.get(`${authed.userId}:${category}`) ?? {
        category,
        enabled: true,
        soundEnabled: true,
        vibrationEnabled: true,
        priority: 'normal',
        lockScreenPrivacy: 'full',
        leadMinutes: 15,
        repeatRule: 'none',
        respectQuietHours: true,
        quietHoursStart: '23:00',
        quietHoursEnd: '07:00',
        shiftAware: true,
      }
    );
  }

  public updatePreference(
    ctx: AuthContext,
    category: NotificationCategory,
    patch: Partial<NotificationPreferenceDto>,
  ): NotificationPreferenceDto {
    const authed = this.auth.authorize(ctx);
    const updated: NotificationPreferenceDto = {
      ...this.getPreference(authed, category),
      ...patch,
      category,
    };
    this.store.notificationPreferences.set(`${authed.userId}:${category}`, updated);
    return updated;
  }

  public scheduleNotification(
    ctx: AuthContext,
    input: {
      category: NotificationCategory;
      title: string;
      body: string;
      deepLink?: string;
      priority?: 'low' | 'normal' | 'high' | 'urgent';
      dedupeKey?: string;
      scheduledFor: string;
    },
  ): { notification: ScheduledNotificationRow; deduplicated: boolean } {
    const authed = this.auth.authorize(ctx);

    // Duplicate prevention
    if (input.dedupeKey) {
      const existing = Array.from(this.store.scheduledNotifications.values()).find(
        (n) =>
          n.userId === authed.userId &&
          n.dedupeKey === input.dedupeKey &&
          ['pending', 'queued', 'sent', 'snoozed'].includes(n.status),
      );
      if (existing) {
        return { notification: existing, deduplicated: true };
      }
    }

    const row: ScheduledNotificationRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      category: input.category,
      title: input.title,
      body: input.body,
      deepLink: input.deepLink ?? '/',
      priority: input.priority ?? 'normal',
      dedupeKey: input.dedupeKey,
      scheduledFor: input.scheduledFor,
      status: 'pending',
      attemptCount: 0,
      createdAt: new Date().toISOString(),
    };
    this.store.scheduledNotifications.set(row.id, row);
    return { notification: row, deduplicated: false };
  }

  public cancelNotification(ctx: AuthContext, notificationId: string): ScheduledNotificationRow {
    const authed = this.auth.authorize(ctx);
    const row = this.store.scheduledNotifications.get(notificationId);
    if (!row || row.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Notification not found.');
    }
    row.status = 'cancelled';
    return row;
  }

  public snoozeNotification(ctx: AuthContext, notificationId: string, minutes = 15): ScheduledNotificationRow {
    const authed = this.auth.authorize(ctx);
    const row = this.store.scheduledNotifications.get(notificationId);
    if (!row || row.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Notification not found.');
    }
    const until = new Date(Date.now() + minutes * 60_000).toISOString();
    row.status = 'snoozed';
    row.snoozedUntil = until;
    row.scheduledFor = until;
    return row;
  }

  public dismissNotification(ctx: AuthContext, notificationId: string): ScheduledNotificationRow {
    const authed = this.auth.authorize(ctx);
    const row = this.store.scheduledNotifications.get(notificationId);
    if (!row || row.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Notification not found.');
    }
    row.status = 'dismissed';
    row.readAt = new Date().toISOString();
    return row;
  }

  public async dispatchDueNotifications(nowIso = new Date().toISOString()): Promise<{
    sentCount: number;
    suppressedQuietCount: number;
    tokensDeactivated: number;
  }> {
    const nowMs = Date.parse(nowIso);
    let sentCount = 0;
    let suppressedQuietCount = 0;
    let tokensDeactivated = 0;

    for (const row of this.store.scheduledNotifications.values()) {
      if (row.status !== 'pending' && row.status !== 'snoozed') continue;
      if (Date.parse(row.scheduledFor) > nowMs) continue;

      const pref = this.getPreference(
        { userId: row.userId, email: '', role: 'owner' },
        row.category as NotificationCategory,
      );
      if (!pref.enabled) {
        row.status = 'cancelled';
        continue;
      }

      const profile = this.store.profiles.get(row.userId);
      const tz = profile?.timezone ?? 'Asia/Kolkata';
      const localHhmm = formatTimeInTz(new Date(nowMs), tz);

      if (
        pref.respectQuietHours &&
        row.priority !== 'urgent' &&
        isTimeInQuietWindow(localHhmm, pref.quietHoursStart, pref.quietHoursEnd)
      ) {
        suppressedQuietCount += 1;
        continue;
      }

      const devices = Array.from(this.store.devices.values()).filter(
        (d) => d.userId === row.userId && d.isActive,
      );

      for (const dev of devices) {
        if (dev.hasFcmToken) {
          const res = await this.pushAdapter.sendFcm(
            `fcm:${dev.id}`,
            row.title,
            pref.lockScreenPrivacy === 'redacted' ? 'New LIFE OS update' : row.body,
            row.deepLink,
          );
          if (res.invalidToken) {
            dev.hasFcmToken = false;
            dev.isActive = false;
            tokensDeactivated += 1;
          }
        }
        if (dev.hasWebPush) {
          await this.pushAdapter.sendWebPush({}, row.title, row.body, row.deepLink);
        }
      }

      row.attemptCount += 1;
      row.status = 'sent';
      sentCount += 1;
    }

    return { sentCount, suppressedQuietCount, tokensDeactivated };
  }
}
