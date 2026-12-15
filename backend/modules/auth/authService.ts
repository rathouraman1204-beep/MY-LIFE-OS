import type { UserDeviceDto, UserSessionDto } from '@contracts/types';
import { deviceRegisterSchema } from '@contracts/schemas';
import { assertAuthorized, type AuthContext } from '@backend/shared/authGuard';
import { sha256Hex } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';
import { BackendStore } from '@backend/shared/store';

export class AuthService {
  constructor(private readonly store: BackendStore) {}

  private policy() {
    return {
      mode: this.store.ownerMode,
      allowedEmails: Array.from(this.store.allowlistEmails),
      allowedUserIds: Array.from(this.store.allowlistUserIds),
      revokedSessionIds: this.store.revokedSessionIds,
    };
  }

  public authorize(ctx: AuthContext | null | undefined): AuthContext {
    return assertAuthorized(ctx, this.policy());
  }

  public bootstrapAccount(ctx: AuthContext): {
    profile: { userId: string; email: string; displayName: string; currency: string; timezone: string };
    ownerMode: 'single_owner' | 'multi_user';
  } {
    const authed = this.authorize(ctx);
    let profile = this.store.profiles.get(authed.userId);
    if (!profile) {
      profile = {
        userId: authed.userId,
        email: authed.email,
        displayName: authed.email.split('@')[0] || 'Aman',
        tagline: 'Architect Your Future.',
        currency: 'INR',
        timezone: 'Asia/Kolkata',
        wakeTime: '07:00',
        sleepTime: '23:00',
        mfaEnabled: false,
        updatedAt: new Date().toISOString(),
      };
      this.store.profiles.set(authed.userId, profile);
    }

    if (this.store.ownerMode === 'single_owner' && this.store.allowlistUserIds.size === 0) {
      this.store.allowlistUserIds.add(authed.userId);
      if (authed.email) this.store.allowlistEmails.add(authed.email.toLowerCase());
    }

    if (authed.sessionId && !this.store.sessions.has(authed.sessionId)) {
      this.store.sessions.set(authed.sessionId, {
        id: authed.sessionId,
        userId: authed.userId,
        deviceId: authed.deviceId,
        isCurrent: true,
        lastSeenAt: new Date().toISOString(),
        createdAt: new Date().toISOString(),
      });
    }

    this.store.logAudit({
      userId: authed.userId,
      action: 'auth.bootstrap',
      entityType: 'user',
      entityId: authed.userId,
      severity: 'info',
      metadata: { ownerMode: this.store.ownerMode },
    });

    return {
      profile: {
        userId: profile.userId,
        email: profile.email,
        displayName: profile.displayName,
        currency: profile.currency,
        timezone: profile.timezone,
      },
      ownerMode: this.store.ownerMode,
    };
  }

  public registerDevice(ctx: AuthContext, input: unknown): UserDeviceDto {
    const authed = this.authorize(ctx);
    const parsed = deviceRegisterSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid device registration payload.', {
        issues: parsed.error.issues,
      });
    }
    const data = parsed.data;
    const now = new Date().toISOString();

    const existing = Array.from(this.store.devices.values()).find(
      (d) => d.userId === authed.userId && d.deviceFingerprint === data.deviceFingerprint,
    );

    const device: UserDeviceDto = {
      id: existing?.id ?? crypto.randomUUID(),
      userId: authed.userId,
      deviceFingerprint: data.deviceFingerprint,
      platform: data.platform,
      deviceName: data.deviceName,
      deviceModel: data.deviceModel,
      appVersion: data.appVersion,
      timezone: data.timezone,
      hasFcmToken: Boolean(data.pushFcmToken) || (existing?.hasFcmToken ?? false),
      hasWebPush: Boolean(data.webPushSubscription) || (existing?.hasWebPush ?? false),
      isActive: true,
      lastSeenAt: now,
    };

    this.store.devices.set(device.id, device);
    return device;
  }

  public listSessions(ctx: AuthContext): UserSessionDto[] {
    const authed = this.authorize(ctx);
    return Array.from(this.store.sessions.values())
      .filter((s) => s.userId === authed.userId)
      .map(({ userId: _u, ...rest }) => ({
        ...rest,
        isCurrent: rest.id === authed.sessionId,
      }));
  }

  public logoutAllDevices(ctx: AuthContext): { revokedCount: number } {
    const authed = this.authorize(ctx);
    const now = new Date().toISOString();
    let revokedCount = 0;

    for (const session of this.store.sessions.values()) {
      if (session.userId === authed.userId && !session.revokedAt) {
        session.revokedAt = now;
        this.store.revokedSessionIds.add(session.id);
        revokedCount += 1;
      }
    }

    for (const device of this.store.devices.values()) {
      if (device.userId === authed.userId) {
        device.isActive = false;
        device.hasFcmToken = false;
        device.hasWebPush = false;
      }
    }

    this.store.logAudit({
      userId: authed.userId,
      action: 'auth.logout_all',
      entityType: 'session',
      severity: 'warn',
      metadata: { revokedCount },
    });

    return { revokedCount };
  }

  public exportAccountData(ctx: AuthContext): {
    exportedAt: string;
    checksumSha256: string;
    recordCount: number;
    bundle: Record<string, unknown>;
  } {
    const authed = this.authorize(ctx);
    const filterMap = <T extends { userId: string }>(m: Map<string, T>) =>
      Array.from(m.values()).filter((r) => r.userId === authed.userId);
    const filterArr = <T extends { userId: string }>(arr: T[]) =>
      arr.filter((r) => r.userId === authed.userId);

    const bundle = {
      schemaVersion: 2,
      exportedAt: new Date().toISOString(),
      profile: this.store.profiles.get(authed.userId) ?? null,
      preferences: this.store.preferences.get(authed.userId) ?? null,
      accounts: filterMap(this.store.accounts),
      transactions: filterMap(this.store.transactions),
      budgets: filterMap(this.store.budgets),
      loans: filterMap(this.store.loans),
      loanPayments: filterArr(this.store.loanPayments),
      savingsGoals: filterMap(this.store.savingsGoals),
      workDays: filterMap(this.store.workDays),
      workSettings: this.store.workSettings.get(authed.userId) ?? null,
      attendanceEvents: filterArr(this.store.attendanceEvents),
      subjects: filterMap(this.store.subjects),
      studySessions: filterArr(this.store.studySessions),
      projects: filterMap(this.store.projects),
      tasks: filterMap(this.store.tasks),
      habits: filterMap(this.store.habits),
      habitLogs: filterArr(this.store.habitLogs),
      vehicles: filterMap(this.store.vehicles),
      fuelLogs: filterArr(this.store.fuelLogs),
      vaultFiles: filterMap(this.store.vaultFiles).map(({ storagePath: _p, ...meta }) => meta),
    };

    const json = JSON.stringify(bundle);
    const checksumSha256 = sha256Hex(json);
    const recordCount =
      (bundle.accounts as unknown[]).length +
      (bundle.transactions as unknown[]).length +
      (bundle.workDays as unknown[]).length +
      (bundle.tasks as unknown[]).length;

    this.store.logAudit({
      userId: authed.userId,
      action: 'account.export',
      entityType: 'user',
      entityId: authed.userId,
      severity: 'info',
      metadata: { checksumSha256, recordCount },
    });

    return {
      exportedAt: bundle.exportedAt,
      checksumSha256,
      recordCount,
      bundle,
    };
  }

  public deleteAccount(ctx: AuthContext, confirmationPhrase: string): { deleted: true } {
    const authed = this.authorize(ctx);
    if (confirmationPhrase !== 'DELETE MY LIFE OS ACCOUNT') {
      throw new ApiError(
        400,
        'VALIDATION_ERROR',
        'Invalid confirmation phrase. Type "DELETE MY LIFE OS ACCOUNT" exactly.',
      );
    }

    const purgeMap = <T extends { userId: string }>(m: Map<string, T>) => {
      for (const [k, v] of m.entries()) {
        if (v.userId === authed.userId) m.delete(k);
      }
    };

    this.store.profiles.delete(authed.userId);
    this.store.preferences.delete(authed.userId);
    this.store.workSettings.delete(authed.userId);
    this.store.aiBudgetConfigs.delete(authed.userId);
    purgeMap(this.store.devices);
    purgeMap(this.store.sessions);
    purgeMap(this.store.syncRecords);
    purgeMap(this.store.syncConflicts);
    purgeMap(this.store.accounts);
    purgeMap(this.store.transactions);
    purgeMap(this.store.budgets);
    purgeMap(this.store.loans);
    purgeMap(this.store.workDays);
    purgeMap(this.store.projects);
    purgeMap(this.store.tasks);
    purgeMap(this.store.habits);
    purgeMap(this.store.vaultFiles);
    purgeMap(this.store.integrationConnections);

    for (const [k] of this.store.vaultBlobStorage.entries()) {
      if (k.startsWith(`${authed.userId}/`)) {
        this.store.vaultBlobStorage.delete(k);
      }
    }

    this.store.allowlistUserIds.delete(authed.userId);
    if (authed.email) this.store.allowlistEmails.delete(authed.email.toLowerCase());

    return { deleted: true };
  }
}
