import type { WorkPayRuleDto, WorkplaceDto } from '@contracts/types';
import { workPayRuleSchema, workplaceSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type WorkSettingsRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class WorkService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public getWorkSettings(ctx: AuthContext): WorkSettingsRow {
    const authed = this.auth.authorize(ctx);
    return (
      this.store.workSettings.get(authed.userId) ?? {
        userId: authed.userId,
        annualPaidLeaveDays: 12,
        overtimeEnabled: true,
        overtimeThresholdMinutes: 480,
        updatedAt: new Date().toISOString(),
      }
    );
  }

  public updateWorkSettings(
    ctx: AuthContext,
    input: {
      payRule?: WorkPayRuleDto;
      annualPaidLeaveDays?: number;
      overtimeEnabled?: boolean;
      overtimeThresholdMinutes?: number;
    },
  ): WorkSettingsRow {
    const authed = this.auth.authorize(ctx);
    if (input.payRule) {
      const parsedRule = workPayRuleSchema.safeParse(input.payRule);
      if (!parsedRule.success) {
        throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid pay rule configuration.');
      }
    }
    const current = this.getWorkSettings(authed);
    const updated: WorkSettingsRow = {
      ...current,
      ...input,
      updatedAt: new Date().toISOString(),
    };
    this.store.workSettings.set(authed.userId, updated);
    return updated;
  }

  public registerWorkplace(ctx: AuthContext, input: unknown): WorkplaceDto {
    const authed = this.auth.authorize(ctx);
    const parsed = workplaceSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid workplace geofence payload.', {
        issues: parsed.error.issues,
      });
    }
    const data = parsed.data;
    if (data.geofenceEnabled && !data.optInConfirmed) {
      throw new ApiError(
        400,
        'VALIDATION_ERROR',
        'Explicit opt-in confirmation is required before enabling geofence attendance.',
      );
    }

    const workplace: WorkplaceDto = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      name: data.name,
      addressLabel: data.addressLabel,
      latitude: data.latitude,
      longitude: data.longitude,
      radiusMeters: data.radiusMeters,
      dwellSeconds: data.dwellSeconds,
      temporaryExitGraceMinutes: data.temporaryExitGraceMinutes,
      geofenceEnabled: data.geofenceEnabled,
      optInConfirmedAt: data.optInConfirmed ? new Date().toISOString() : undefined,
    };
    this.store.workplaces.set(workplace.id, workplace);
    return workplace;
  }

  public toggleGeofence(ctx: AuthContext, workplaceId: string, enabled: boolean, optInConfirmed = false): WorkplaceDto {
    const authed = this.auth.authorize(ctx);
    const wp = this.store.workplaces.get(workplaceId);
    if (!wp || wp.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Workplace not found.');
    }
    if (enabled && !wp.optInConfirmedAt && !optInConfirmed) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Geofence opt-in consent is required.');
    }
    wp.geofenceEnabled = enabled;
    if (enabled && !wp.optInConfirmedAt) {
      wp.optInConfirmedAt = new Date().toISOString();
    }
    return wp;
  }

  public listWorkplaces(ctx: AuthContext): WorkplaceDto[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.workplaces.values()).filter((w) => w.userId === authed.userId);
  }
}
