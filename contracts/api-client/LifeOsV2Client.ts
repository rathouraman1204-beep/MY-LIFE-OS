import type {
  AiBudgetStatusDto,
  AiStructuredResponseDto,
  ApiErrorEnvelope,
  ApiSuccessEnvelope,
  DailyBriefingDto,
  FinanceReportDto,
  GeofenceEventRequestDto,
  GeofenceEventResponseDto,
  SyncConflictDto,
  SyncPullRequestDto,
  SyncPullResponseDto,
  SyncPushRequestDto,
  SyncPushResponseDto,
  UserDeviceDto,
  UserProfileDto,
  UserSessionDto,
} from '../types';

export interface LifeOsClientOptions {
  baseUrl: string;
  getAccessToken: () => Promise<string | null> | string | null;
  deviceId?: string;
  fetchImpl?: typeof fetch;
  maxRetries?: number;
}

export class LifeOsApiClientError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly requestId?: string,
    public readonly details?: Record<string, unknown>,
  ) {
    super(message);
    this.name = 'LifeOsApiClientError';
  }
}

export class LifeOsV2Client {
  private readonly fetchImpl: typeof fetch;
  private readonly maxRetries: number;

  constructor(private readonly options: LifeOsClientOptions) {
    this.fetchImpl = options.fetchImpl ?? fetch;
    this.maxRetries = options.maxRetries ?? 2;
  }

  private async request<T>(
    method: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE',
    path: string,
    body?: unknown,
    opts?: { idempotencyKey?: string; skipAuth?: boolean },
  ): Promise<T> {
    const base = this.options.baseUrl.replace(/\/+$/, '');
    const normalizedPath = path.startsWith('/') ? path : `/${path}`;
    const url = `${base}${normalizedPath}`;

    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
    };
    if (!opts?.skipAuth) {
      const token = await this.options.getAccessToken();
      if (token) headers.Authorization = `Bearer ${token}`;
    }
    if (this.options.deviceId) {
      headers['X-Device-Id'] = this.options.deviceId;
    }
    if (opts?.idempotencyKey) {
      headers['Idempotency-Key'] = opts.idempotencyKey;
    }

    let lastErr: unknown;
    for (let attempt = 0; attempt <= this.maxRetries; attempt++) {
      try {
        const res = await this.fetchImpl(url, {
          method,
          headers,
          body: body !== undefined ? JSON.stringify(body) : undefined,
        });

        const parsed = (await res.json()) as ApiSuccessEnvelope<T> | ApiErrorEnvelope;
        if (!res.ok || !parsed.ok) {
          const errObj = !parsed.ok ? parsed.error : undefined;
          const retryable = res.status === 429 || res.status >= 500;
          if (retryable && attempt < this.maxRetries) {
            await new Promise((r) => setTimeout(r, 250 * 2 ** attempt));
            continue;
          }
          throw new LifeOsApiClientError(
            res.status,
            errObj?.code ?? 'HTTP_ERROR',
            errObj?.message ?? `Request failed with status ${res.status}`,
            errObj?.requestId,
            errObj?.details,
          );
        }
        return parsed.data;
      } catch (err) {
        lastErr = err;
        if (err instanceof LifeOsApiClientError) throw err;
        if (attempt < this.maxRetries) {
          await new Promise((r) => setTimeout(r, 250 * 2 ** attempt));
          continue;
        }
      }
    }
    throw lastErr;
  }

  public health(): Promise<{ service: string; status: string; timestamp: string }> {
    return this.request('GET', '/health', undefined, { skipAuth: true });
  }

  public bootstrapAuth(): Promise<{ userId: string; email: string; bootstrapped: boolean }> {
    return this.request('POST', '/auth/bootstrap', {});
  }

  public getProfile(): Promise<UserProfileDto> {
    return this.request('GET', '/profile');
  }

  public updateProfile(patch: Partial<UserProfileDto>): Promise<UserProfileDto> {
    return this.request('PATCH', '/profile', patch);
  }

  public registerDevice(device: {
    deviceFingerprint: string;
    platform: 'android' | 'web' | 'desktop' | 'ios';
    deviceName: string;
    pushFcmToken?: string;
    webPushSubscription?: Record<string, unknown>;
  }): Promise<UserDeviceDto> {
    return this.request('POST', '/devices', device);
  }

  public listSessions(): Promise<UserSessionDto[]> {
    return this.request('GET', '/auth/sessions');
  }

  public logoutAllDevices(): Promise<{ revokedAllSessions: boolean }> {
    return this.request('POST', '/auth/logout-all', {});
  }

  public syncPush(payload: SyncPushRequestDto): Promise<SyncPushResponseDto> {
    return this.request('POST', '/sync/push', payload);
  }

  public syncPull(payload: SyncPullRequestDto): Promise<SyncPullResponseDto> {
    return this.request('POST', '/sync/pull', payload);
  }

  public listSyncConflicts(): Promise<SyncConflictDto[]> {
    return this.request('GET', '/sync/conflicts');
  }

  public getDailyBriefing(): Promise<DailyBriefingDto> {
    return this.request('GET', '/briefing');
  }

  public getFinanceReport(month: string): Promise<FinanceReportDto> {
    return this.request('GET', `/finance/reports?month=${encodeURIComponent(month)}`);
  }

  public sendGeofenceEvent(payload: GeofenceEventRequestDto): Promise<GeofenceEventResponseDto> {
    return this.request('POST', '/work/geofence/events', payload, {
      idempotencyKey: payload.idempotencyKey,
    });
  }

  public runAiCommand(
    prompt: string,
    opts?: { confirmationToken?: string; preferredProvider?: 'auto' | 'deterministic' | 'gemini' | 'openai' },
  ): Promise<AiStructuredResponseDto> {
    return this.request('POST', '/ai/commands', {
      prompt,
      preferredProvider: opts?.preferredProvider ?? 'auto',
      confirmationToken: opts?.confirmationToken,
    });
  }

  public getAiBudget(): Promise<AiBudgetStatusDto> {
    return this.request('GET', '/ai/budget');
  }

  public createVaultUploadUrl(input: {
    fileName: string;
    mimeType: string;
    sizeBytes: number;
    docCategory: string;
  }): Promise<{ storagePath: string; signedUrl: string; token: string }> {
    return this.request('POST', '/files/upload-url', input);
  }

  public createVaultDownloadUrl(storagePath: string): Promise<{ signedUrl: string; expiresInSeconds: number }> {
    return this.request('POST', '/files/download-url', { storagePath });
  }

  public exportBackup(): Promise<{ schemaVersion: number; exportedAt: string; recordCount: number }> {
    return this.request('POST', '/backups/export', {});
  }
}
