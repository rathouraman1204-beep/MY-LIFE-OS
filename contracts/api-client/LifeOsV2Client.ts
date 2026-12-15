import type {
  AiBudgetStatusDto,
  AiStructuredResponseDto,
  ApiErrorEnvelope,
  ApiSuccessEnvelope,
  DailyBriefingDto,
  FinanceReportDto,
  FinancialAccountDto,
  GeofenceEventRequestDto,
  GeofenceEventResponseDto,
  NotificationCategory,
  NotificationPreferenceDto,
  SyncConflictDto,
  SyncPullRequestDto,
  SyncPullResponseDto,
  SyncPushRequestDto,
  SyncPushResponseDto,
  TransactionDto,
  UserDeviceDto,
  UserProfileDto,
  UserSessionDto,
  WorkDayDto,
  WorkplaceDto,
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

  // Health & Auth
  public health(): Promise<{ service: string; status: string; timestamp: string }> {
    return this.request('GET', '/health', undefined, { skipAuth: true });
  }

  public bootstrapAuth(): Promise<{
    profile: { userId: string; email: string; displayName: string; currency: string; timezone: string };
    ownerMode: string;
  }> {
    return this.request('POST', '/auth/bootstrap', {});
  }

  public getProfile(): Promise<UserProfileDto> {
    return this.request('GET', '/profile');
  }

  public updateProfile(patch: Partial<UserProfileDto>): Promise<UserProfileDto> {
    return this.request('PATCH', '/profile', patch);
  }

  public getPreferences(): Promise<Record<string, unknown>> {
    return this.request('GET', '/preferences');
  }

  public updatePreferences(patch: Record<string, unknown>): Promise<Record<string, unknown>> {
    return this.request('PATCH', '/preferences', patch);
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

  public logoutAllDevices(): Promise<{ revokedCount: number }> {
    return this.request('POST', '/auth/logout-all', {});
  }

  public deleteAccount(confirmationPhrase: string): Promise<{ deleted: true }> {
    return this.request('POST', '/auth/delete-account', { confirmationPhrase });
  }

  // Sync V2
  public syncPush(payload: SyncPushRequestDto): Promise<SyncPushResponseDto> {
    return this.request('POST', '/sync/push', payload);
  }

  public syncPull(payload: SyncPullRequestDto): Promise<SyncPullResponseDto> {
    return this.request('POST', '/sync/pull', payload);
  }

  public getSyncStatus(deviceId?: string): Promise<{
    latestServerSeq: number;
    deviceCursorSeq: number;
    pendingConflictsCount: number;
    totalActiveRecords: number;
  }> {
    const qs = deviceId ? `?deviceId=${encodeURIComponent(deviceId)}` : '';
    return this.request('GET', `/sync/status${qs}`);
  }

  public listSyncConflicts(): Promise<SyncConflictDto[]> {
    return this.request('GET', '/sync/conflicts');
  }

  public resolveSyncConflict(
    conflictId: string,
    payload: { resolution: 'keep_local' | 'keep_remote' | 'merge'; mergedPayload?: Record<string, unknown> },
  ): Promise<{ conflictId: string; status: 'resolved'; appliedVersion: number }> {
    return this.request('POST', `/sync/conflicts/${encodeURIComponent(conflictId)}/resolve`, payload);
  }

  // Dashboard, Briefing, Insights
  public getDashboard(): Promise<Record<string, unknown>> {
    return this.request('GET', '/dashboard');
  }

  public getDailyBriefing(): Promise<DailyBriefingDto> {
    return this.request('GET', '/briefing');
  }

  public getInsights(): Promise<Array<Record<string, unknown>>> {
    return this.request('GET', '/insights');
  }

  // Finance
  public listAccounts(): Promise<FinancialAccountDto[]> {
    return this.request('GET', '/finance/accounts');
  }

  public createAccount(input: {
    name: string;
    type: FinancialAccountDto['type'];
    openingBalanceMinor: number;
    currency?: string;
    color?: string;
  }): Promise<FinancialAccountDto> {
    return this.request('POST', '/finance/accounts', input);
  }

  public listTransactions(month?: string): Promise<TransactionDto[]> {
    const qs = month ? `?month=${encodeURIComponent(month)}` : '';
    return this.request('GET', `/finance/transactions${qs}`);
  }

  public createTransaction(input: {
    type: 'income' | 'expense' | 'transfer';
    amountMinor: number;
    accountId: string;
    toAccountId?: string;
    category: string;
    date: string;
    description: string;
    importHash?: string;
  }): Promise<TransactionDto> {
    return this.request('POST', '/finance/transactions', input);
  }

  public upsertBudget(input: { month: string; category: string; limitMinor: number }): Promise<Record<string, unknown>> {
    return this.request('POST', '/finance/budgets', input);
  }

  public getFinanceReport(month: string): Promise<FinanceReportDto> {
    return this.request('GET', `/finance/reports?month=${encodeURIComponent(month)}`);
  }

  // Work, Attendance, Salary & Geofencing
  public upsertWorkDay(input: {
    id: string;
    status: WorkDayDto['status'];
    units: 0.5 | 1;
    startTime?: string;
    endTime?: string;
    breakMinutes?: number;
    notes?: string;
  }): Promise<WorkDayDto> {
    return this.request('POST', '/work/attendance', input);
  }

  public getMonthlySalary(month: string): Promise<Record<string, unknown>> {
    return this.request('GET', `/work/salary?month=${encodeURIComponent(month)}`);
  }

  public registerWorkplace(input: {
    name: string;
    latitude: number;
    longitude: number;
    geofenceEnabled: boolean;
    optInConfirmed: boolean;
  }): Promise<WorkplaceDto> {
    return this.request('POST', '/work/geofence', input);
  }

  public sendGeofenceEvent(payload: GeofenceEventRequestDto): Promise<GeofenceEventResponseDto> {
    return this.request('POST', '/work/geofence/events', payload, {
      idempotencyKey: payload.idempotencyKey,
    });
  }

  // Growth, Tasks, Habits, Vehicles
  public createProject(input: { title: string; stage?: string; pendingFeatures?: string[] }): Promise<Record<string, unknown>> {
    return this.request('POST', '/projects', input);
  }

  public createTask(input: { title: string; date: string; category?: string }): Promise<Record<string, unknown>> {
    return this.request('POST', '/tasks', input);
  }

  public createHabit(input: { name: string; category?: string }): Promise<Record<string, unknown>> {
    return this.request('POST', '/habits', input);
  }

  // Notifications & Reminders
  public updateNotificationPreference(
    category: NotificationCategory,
    patch: Partial<NotificationPreferenceDto>,
  ): Promise<NotificationPreferenceDto> {
    return this.request('PUT', '/notifications/preferences', { category, ...patch });
  }

  public scheduleReminder(input: {
    category: NotificationCategory;
    title: string;
    body: string;
    scheduledFor: string;
    dedupeKey?: string;
  }): Promise<{ notification: Record<string, unknown>; deduplicated: boolean }> {
    return this.request('POST', '/reminders', input);
  }

  public listNotifications(): Promise<Array<Record<string, unknown>>> {
    return this.request('GET', '/notifications');
  }

  // NEXUS AI & Voice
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

  public addAiMemory(input: { memoryKey: string; content: string; category?: string }): Promise<Record<string, unknown>> {
    return this.request('POST', '/ai/memory', input);
  }

  public listAiMemories(): Promise<Array<Record<string, unknown>>> {
    return this.request('GET', '/ai/memory');
  }

  public processVoiceCommand(input: {
    transcript: string;
    idempotencyKey: string;
    languageHint?: 'auto' | 'en' | 'hi' | 'hinglish';
  }): Promise<{ commandId: string; replayed: boolean; detectedLanguage: string; result: unknown; undoAvailable: boolean }> {
    return this.request('POST', '/voice', input, { idempotencyKey: input.idempotencyKey });
  }

  // Vault Files & Search
  public createVaultUploadUrl(input: {
    fileName: string;
    mimeType: string;
    sizeBytes: number;
    docCategory: string;
  }): Promise<{ file: Record<string, unknown>; signedUploadPath: string }> {
    return this.request('POST', '/files/upload-url', input);
  }

  public createVaultDownloadUrl(fileId: string): Promise<{ signedUrl: string; expiresAt: string }> {
    return this.request('POST', '/files/download-url', { fileId });
  }

  public searchVault(query: string): Promise<Array<Record<string, unknown>>> {
    return this.request('GET', `/search?q=${encodeURIComponent(query)}`);
  }

  // Integrations, Automations & Backups
  public createAutomationRule(input: Record<string, unknown>): Promise<Record<string, unknown>> {
    return this.request('POST', '/automations', input);
  }

  public exportBackup(): Promise<{ exportedAt: string; checksumSha256: string; recordCount: number }> {
    return this.request('POST', '/backups/export', {});
  }
}
