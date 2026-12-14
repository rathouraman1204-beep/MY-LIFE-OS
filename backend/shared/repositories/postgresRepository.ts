import { createClient, type SupabaseClient } from '@supabase/supabase-js';
import type {
  AiBudgetStatusDto,
  DailyBriefingDto,
  FinanceReportDto,
  SyncPullResponseDto,
  SyncPushResponseDto,
} from '@contracts/types';
import { ApiError } from '@backend/shared/errors';

/**
 * Production PostgreSQL / Supabase repository adapter wrapping Supabase PostgREST + RPCs.
 * Used by both Node services (when SUPABASE_URL + SUPABASE_SERVICE_ROLE_KEY are configured)
 * and mirrored in Supabase Edge Functions.
 */
export class PostgresSupabaseRepository {
  public readonly client: SupabaseClient;

  constructor(supabaseUrl: string, key: string, accessToken?: string) {
    if (!supabaseUrl || !key) {
      throw new ApiError(500, 'INTERNAL_ERROR', 'Supabase URL and key are required for Postgres repository.');
    }
    this.client = createClient(supabaseUrl, key, {
      global: accessToken ? { headers: { Authorization: `Bearer ${accessToken}` } } : undefined,
      auth: { persistSession: false, autoRefreshToken: false },
    });
  }

  public async pushSyncBatch(userId: string, deviceId: string, mutations: unknown[]): Promise<SyncPushResponseDto> {
    const { data, error } = await this.client.rpc('sync_push_v2', {
      p_user_id: userId,
      p_device_id: deviceId,
      p_mutations: mutations,
    });
    if (error) throw new ApiError(400, 'VALIDATION_ERROR', error.message);
    return data as SyncPushResponseDto;
  }

  public async pullSyncDelta(userId: string, cursorSeq: number, limit = 200): Promise<SyncPullResponseDto> {
    const { data, error } = await this.client
      .from('life_os_records')
      .select('table_name, record_id, payload, version, server_seq, updated_at, deleted_at')
      .eq('user_id', userId)
      .gt('server_seq', cursorSeq)
      .order('server_seq', { ascending: true })
      .limit(limit + 1);
    if (error) throw new ApiError(400, 'VALIDATION_ERROR', error.message);

    const rows = data ?? [];
    const hasMore = rows.length > limit;
    const slice = rows.slice(0, limit);
    const nextCursorSeq = slice.length > 0 ? Number(slice[slice.length - 1]!.server_seq) : cursorSeq;

    return {
      records: slice.map((r) => ({
        tableName: r.table_name as SyncPullResponseDto['records'][number]['tableName'],
        recordId: String(r.record_id),
        payload: r.payload as Record<string, unknown>,
        version: Number(r.version),
        serverSeq: Number(r.server_seq),
        updatedAt: String(r.updated_at),
        deletedAt: r.deleted_at ? String(r.deleted_at) : null,
      })),
      nextCursorSeq,
      hasMore,
      serverTime: new Date().toISOString(),
    };
  }

  public async getFinanceMonthlyReport(userId: string, month: string): Promise<FinanceReportDto> {
    const { data, error } = await this.client.rpc('get_finance_monthly_report', {
      p_user_id: userId,
      p_month: month,
    });
    if (error) throw new ApiError(400, 'VALIDATION_ERROR', error.message);
    return data as FinanceReportDto;
  }

  public async reserveAiBudget(params: {
    userId: string;
    month: string;
    bucket: string;
    provider: string;
    modelId: string;
    requestId: string;
    reservePaise: number;
  }): Promise<{ allowed: boolean; ledgerId?: string; reason?: string; remainingMonthlyPaise?: number }> {
    const { data, error } = await this.client.rpc('reserve_ai_budget', {
      p_user_id: params.userId,
      p_month: params.month,
      p_bucket: params.bucket,
      p_provider: params.provider,
      p_model_id: params.modelId,
      p_request_id: params.requestId,
      p_reserve_paise: params.reservePaise,
    });
    if (error) throw new ApiError(500, 'INTERNAL_ERROR', error.message);
    return data as { allowed: boolean; ledgerId?: string; reason?: string; remainingMonthlyPaise?: number };
  }

  public async reconcileAiBudget(
    ledgerId: string,
    actualPaise: number,
    inputTokens: number,
    outputTokens: number,
    status: 'reconciled' | 'released' | 'failed' = 'reconciled',
  ): Promise<void> {
    const { error } = await this.client.rpc('reconcile_ai_budget', {
      p_ledger_id: ledgerId,
      p_actual_paise: actualPaise,
      p_input_tokens: inputTokens,
      p_output_tokens: outputTokens,
      p_status: status,
    });
    if (error) throw new ApiError(500, 'INTERNAL_ERROR', error.message);
  }

  public async claimDueNotifications(limit = 50, workerId = 'cron-dispatcher'): Promise<Array<Record<string, unknown>>> {
    const { data, error } = await this.client.rpc('claim_due_notifications', {
      p_limit: limit,
      p_worker_id: workerId,
    });
    if (error) throw new ApiError(500, 'INTERNAL_ERROR', error.message);
    return (data ?? []) as Array<Record<string, unknown>>;
  }

  public async recordNotificationDeliveryResult(params: {
    notificationId: string;
    accepted: boolean;
    providerMessageId?: string;
    providerStatus?: string;
    error?: string;
  }): Promise<void> {
    const { error } = await this.client.rpc('record_notification_delivery_result', {
      p_notification_id: params.notificationId,
      p_accepted: params.accepted,
      p_provider_message_id: params.providerMessageId ?? null,
      p_provider_status: params.providerStatus ?? null,
      p_error: params.error ?? null,
    });
    if (error) throw new ApiError(500, 'INTERNAL_ERROR', error.message);
  }

  public async getAiBudgetStatus(userId: string, month: string): Promise<AiBudgetStatusDto> {
    const [{ data: cfg }, { data: rows }] = await Promise.all([
      this.client.from('ai_budget_config').select('*').eq('user_id', userId).maybeSingle(),
      this.client
        .from('ai_usage_ledger')
        .select('feature_bucket, status, reserved_paise, actual_paise')
        .eq('user_id', userId)
        .eq('billing_month', month),
    ]);

    const monthlyLimitPaise = Number(cfg?.monthly_limit_paise ?? 150000);
    const limits = {
      reasoning: Number(cfg?.reasoning_limit_paise ?? 60000),
      voice: Number(cfg?.voice_limit_paise ?? 20000),
      document: Number(cfg?.document_limit_paise ?? 15000),
      automation: Number(cfg?.automation_limit_paise ?? 20000),
      reserve: Number(cfg?.reserve_limit_paise ?? 35000),
    };
    const spent = { reasoning: 0, voice: 0, document: 0, automation: 0, reserve: 0 };
    let totalSpentPaise = 0;

    for (const r of rows ?? []) {
      const cost =
        r.status === 'reserved'
          ? Number(r.reserved_paise)
          : r.status === 'reconciled'
            ? Number(r.actual_paise)
            : 0;
      totalSpentPaise += cost;
      const b = r.feature_bucket as keyof typeof spent;
      if (b in spent) spent[b] += cost;
    }

    const utilizationPercent =
      monthlyLimitPaise > 0 ? Math.min(100, Math.round((totalSpentPaise / monthlyLimitPaise) * 100)) : 100;
    const alertsTriggered: Array<50 | 75 | 90 | 100> = [];
    for (const t of [50, 75, 90, 100] as const) {
      if (utilizationPercent >= t) alertsTriggered.push(t);
    }

    return {
      month,
      monthlyLimitPaise,
      totalSpentPaise,
      remainingPaise: Math.max(0, monthlyLimitPaise - totalSpentPaise),
      utilizationPercent,
      emergencyDisable: Boolean(cfg?.emergency_disable ?? false),
      buckets: {
        reasoning: { limitPaise: limits.reasoning, spentPaise: spent.reasoning, remainingPaise: Math.max(0, limits.reasoning - spent.reasoning) },
        voice: { limitPaise: limits.voice, spentPaise: spent.voice, remainingPaise: Math.max(0, limits.voice - spent.voice) },
        document: { limitPaise: limits.document, spentPaise: spent.document, remainingPaise: Math.max(0, limits.document - spent.document) },
        automation: { limitPaise: limits.automation, spentPaise: spent.automation, remainingPaise: Math.max(0, limits.automation - spent.automation) },
        reserve: { limitPaise: limits.reserve, spentPaise: spent.reserve, remainingPaise: Math.max(0, limits.reserve - spent.reserve) },
      },
      alertsTriggered,
    };
  }

  public async migrateV1Records(userId: string): Promise<Record<string, unknown>> {
    const { data, error } = await this.client.rpc('migrate_v1_life_os_records', { p_user_id: userId });
    if (error) throw new ApiError(500, 'INTERNAL_ERROR', error.message);
    return data as Record<string, unknown>;
  }

  public async verifyReconciliation(userId: string): Promise<Record<string, unknown>> {
    const { data, error } = await this.client.rpc('verify_v1_v2_reconciliation', { p_user_id: userId });
    if (error) throw new ApiError(500, 'INTERNAL_ERROR', error.message);
    return data as Record<string, unknown>;
  }

  // Used as helper type reference
  public static emptyBriefingPlaceholder(): DailyBriefingDto | null {
    return null;
  }
}
