import type { NotificationCategory, NotificationPreferenceDto } from '@contracts/types';
import type { AuthContext } from '@backend/shared/authGuard';
import { formatTimeInTz, isTimeInQuietWindow } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type ScheduledNotificationRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export interface PushDeliveryResult {
  delivered: boolean;
  invalidToken?: boolean;
  retryable?: boolean;
  providerMessageId?: string;
  providerStatus?: string;
  errorCode?: string;
}

export interface PushProviderAdapter {
  sendFcm(token: string, title: string, body: string, deepLink: string): Promise<PushDeliveryResult>;
  sendWebPush(subscription: Record<string, unknown>, title: string, body: string, deepLink: string): Promise<PushDeliveryResult>;
}

export class MockPushAdapter implements PushProviderAdapter {
  public readonly sent: Array<{ channel: string; title: string; deepLink: string }> = [];
  public failInvalidTokens = new Set<string>();
  public failTransientTokens = new Set<string>();

  async sendFcm(token: string, title: string, _body: string, deepLink: string): Promise<PushDeliveryResult> {
    if (this.failInvalidTokens.has(token)) {
      return { delivered: false, invalidToken: true, errorCode: 'UNREGISTERED', providerStatus: 'unregistered' };
    }
    if (this.failTransientTokens.has(token)) {
      return { delivered: false, retryable: true, errorCode: 'UNAVAILABLE', providerStatus: '503' };
    }
    const id = `mock-fcm-${Date.now()}`;
    this.sent.push({ channel: 'fcm', title, deepLink });
    return { delivered: true, providerMessageId: id, providerStatus: 'accepted' };
  }

  async sendWebPush(_sub: Record<string, unknown>, title: string, _body: string, deepLink: string): Promise<PushDeliveryResult> {
    const id = `mock-wp-${Date.now()}`;
    this.sent.push({ channel: 'web_push', title, deepLink });
    return { delivered: true, providerMessageId: id, providerStatus: 'accepted' };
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

  public listNotifications(ctx: AuthContext): ScheduledNotificationRow[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.scheduledNotifications.values())
      .filter((n) => n.userId === authed.userId)
      .sort((a, b) => b.scheduledFor.localeCompare(a.scheduledFor));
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

  /**
   * Dispatches due notifications using provider delivery checks.
   * NEVER marks a notification as 'sent' unless a push provider explicitly accepted it,
   * or schedules exponential backoff retry / failure when all devices reject.
   */
  public async dispatchDueNotifications(nowIso = new Date().toISOString()): Promise<{
    sentCount: number;
    retryScheduledCount: number;
    failedCount: number;
    suppressedQuietCount: number;
    tokensDeactivated: number;
  }> {
    const nowMs = Date.parse(nowIso);
    let sentCount = 0;
    let retryScheduledCount = 0;
    let failedCount = 0;
    let suppressedQuietCount = 0;
    let tokensDeactivated = 0;

    for (const row of this.store.scheduledNotifications.values()) {
      if (row.status !== 'pending' && row.status !== 'snoozed' && row.status !== 'queued') continue;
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
        (d) => d.userId === row.userId && d.isActive && (d.hasFcmToken || d.hasWebPush),
      );

      if (devices.length === 0) {
        row.attemptCount += 1;
        row.status = row.attemptCount >= 3 ? 'failed' : 'queued';
        if (row.status === 'failed') failedCount += 1;
        else retryScheduledCount += 1;
        continue;
      }

      let acceptedCount = 0;
      let anyRetryable = false;

      for (const dev of devices) {
        const bodyText = pref.lockScreenPrivacy === 'redacted' ? 'New LIFE OS update' : row.body;
        if (dev.hasFcmToken) {
          const res = await this.pushAdapter.sendFcm(`fcm:${dev.id}`, row.title, bodyText, row.deepLink);
          if (res.delivered) acceptedCount += 1;
          else if (res.invalidToken) {
            dev.hasFcmToken = false;
            if (!dev.hasWebPush) dev.isActive = false;
            tokensDeactivated += 1;
          } else if (res.retryable) {
            anyRetryable = true;
          }
        }
        if (dev.hasWebPush) {
          const res = await this.pushAdapter.sendWebPush({}, row.title, bodyText, row.deepLink);
          if (res.delivered) acceptedCount += 1;
          else if (res.invalidToken) {
            dev.hasWebPush = false;
            if (!dev.hasFcmToken) dev.isActive = false;
            tokensDeactivated += 1;
          } else if (res.retryable) {
            anyRetryable = true;
          }
        }
      }

      row.attemptCount += 1;
      if (acceptedCount > 0) {
        row.status = 'sent';
        sentCount += 1;
      } else if (anyRetryable && row.attemptCount < 3) {
        const backoffMs = 5 ** (row.attemptCount - 1) * 60_000;
        row.scheduledFor = new Date(nowMs + backoffMs).toISOString();
        row.status = 'queued';
        retryScheduledCount += 1;
      } else {
        row.status = 'failed';
        failedCount += 1;
      }
    }

    return { sentCount, retryScheduledCount, failedCount, suppressedQuietCount, tokensDeactivated };
  }
}
