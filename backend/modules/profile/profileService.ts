import type { UserProfileDto } from '@contracts/types';
import { profileUpdateSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class ProfileService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public getProfile(ctx: AuthContext): UserProfileDto {
    const authed = this.auth.authorize(ctx);
    const existing = this.store.profiles.get(authed.userId);
    if (existing) return existing;
    this.auth.bootstrapAccount(authed);
    return this.store.profiles.get(authed.userId)!;
  }

  public updateProfile(ctx: AuthContext, input: unknown): UserProfileDto {
    const authed = this.auth.authorize(ctx);
    const parsed = profileUpdateSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid profile update payload.', {
        issues: parsed.error.issues,
      });
    }
    const current = this.getProfile(authed);
    const updated: UserProfileDto = {
      ...current,
      ...parsed.data,
      updatedAt: new Date().toISOString(),
    };
    this.store.profiles.set(authed.userId, updated);
    return updated;
  }

  public getPreferences(ctx: AuthContext): Record<string, unknown> {
    const authed = this.auth.authorize(ctx);
    return (
      this.store.preferences.get(authed.userId) ?? {
        currency: 'INR',
        timezone: 'Asia/Kolkata',
        theme: 'dark',
        visualStyle: 'dusk',
        accentColor: 'indigo',
        dailyStudyTargetMinutes: 120,
        notificationsEnabled: true,
      }
    );
  }

  public updatePreferences(ctx: AuthContext, patch: Record<string, unknown>): Record<string, unknown> {
    const authed = this.auth.authorize(ctx);
    const merged = {
      ...this.getPreferences(authed),
      ...patch,
      updatedAt: new Date().toISOString(),
    };
    this.store.preferences.set(authed.userId, merged);
    return merged;
  }
}
