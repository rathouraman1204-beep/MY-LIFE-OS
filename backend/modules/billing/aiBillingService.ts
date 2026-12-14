import type { AiBudgetStatusDto } from '@contracts/types';
import type { AuthContext } from '@backend/shared/authGuard';
import { formatDateInTz } from '@backend/shared/dates';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type AiBudgetConfigRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export type AiBucket = 'reasoning' | 'voice' | 'document' | 'automation' | 'reserve';

export interface ModelPricingRate {
  modelId: string;
  provider: 'deterministic' | 'gemini' | 'openai';
  inputUsdPer1M: number;
  outputUsdPer1M: number;
}

export const DEFAULT_MODEL_RATES: Record<string, ModelPricingRate> = {
  'deterministic-rules-v2': { modelId: 'deterministic-rules-v2', provider: 'deterministic', inputUsdPer1M: 0, outputUsdPer1M: 0 },
  'gemini-2.5-flash-lite': { modelId: 'gemini-2.5-flash-lite', provider: 'gemini', inputUsdPer1M: 0.1, outputUsdPer1M: 0.4 },
  'gemini-2.5-flash': { modelId: 'gemini-2.5-flash', provider: 'gemini', inputUsdPer1M: 0.3, outputUsdPer1M: 2.5 },
  'gpt-4o-mini': { modelId: 'gpt-4o-mini', provider: 'openai', inputUsdPer1M: 0.15, outputUsdPer1M: 0.6 },
  'gpt-5-mini': { modelId: 'gpt-5-mini', provider: 'openai', inputUsdPer1M: 0.25, outputUsdPer1M: 2.0 },
};

export class AiBillingService {
  private readonly auth: AuthService;
  private readonly rates: Record<string, ModelPricingRate>;

  constructor(private readonly store: BackendStore, customRates?: Record<string, ModelPricingRate>) {
    this.auth = new AuthService(store);
    this.rates = { ...DEFAULT_MODEL_RATES, ...customRates };
  }

  public getConfig(ctx: AuthContext): AiBudgetConfigRow {
    const authed = this.auth.authorize(ctx);
    let cfg = this.store.aiBudgetConfigs.get(authed.userId);
    if (!cfg) {
      cfg = {
        userId: authed.userId,
        monthlyLimitPaise: 150000, // ₹1,500
        reasoningLimitPaise: 60000, // ₹600
        voiceLimitPaise: 20000, // ₹200
        documentLimitPaise: 15000, // ₹150
        automationLimitPaise: 20000, // ₹200
        reserveLimitPaise: 35000, // ₹350
        usdToInrRate: 85,
        taxMultiplier: 1.18,
        emergencyDisable: false,
      };
      this.store.aiBudgetConfigs.set(authed.userId, cfg);
    }
    return cfg;
  }

  public updateConfig(ctx: AuthContext, patch: Partial<Omit<AiBudgetConfigRow, 'userId'>>): AiBudgetConfigRow {
    const authed = this.auth.authorize(ctx);
    const updated: AiBudgetConfigRow = { ...this.getConfig(authed), ...patch, userId: authed.userId };
    this.store.aiBudgetConfigs.set(authed.userId, updated);
    return updated;
  }

  public estimateCostPaise(
    modelId: string,
    inputTokens: number,
    outputTokens: number,
    cfg: AiBudgetConfigRow,
  ): number {
    const rate = this.rates[modelId] ?? DEFAULT_MODEL_RATES['gemini-2.5-flash-lite']!;
    const usd =
      (inputTokens / 1_000_000) * rate.inputUsdPer1M +
      (outputTokens / 1_000_000) * rate.outputUsdPer1M;
    return Math.ceil(usd * cfg.usdToInrRate * cfg.taxMultiplier * 100);
  }

  public reserve(
    ctx: AuthContext,
    params: {
      month?: string;
      bucket: AiBucket;
      provider: string;
      modelId: string;
      requestId: string;
      reservePaise: number;
    },
  ): { ledgerId: string; remainingMonthlyPaise: number; alertsTriggered: Array<50 | 75 | 90 | 100> } {
    const authed = this.auth.authorize(ctx);
    const cfg = this.getConfig(authed);
    if (cfg.emergencyDisable) {
      throw new ApiError(403, 'AI_EMERGENCY_DISABLED', 'AI services are paused by emergency disable switch.');
    }

    const month = params.month ?? formatDateInTz(new Date(), 'Asia/Kolkata').slice(0, 7);
    const status = this.getStatus(authed, month);

    if (status.totalSpentPaise + params.reservePaise > cfg.monthlyLimitPaise) {
      throw new ApiError(402, 'AI_BUDGET_EXHAUSTED', 'Monthly AI budget of ₹1,500 is exhausted.');
    }

    const bucketInfo = status.buckets[params.bucket];
    if (bucketInfo.spentPaise + params.reservePaise > bucketInfo.limitPaise) {
      throw new ApiError(
        402,
        'AI_BUDGET_EXHAUSTED',
        `Monthly AI budget for "${params.bucket}" is exhausted.`,
      );
    }

    const ledgerId = crypto.randomUUID();
    this.store.aiUsageLedger.push({
      id: ledgerId,
      userId: authed.userId,
      billingMonth: month,
      featureBucket: params.bucket,
      provider: params.provider,
      modelId: params.modelId,
      requestId: params.requestId,
      status: 'reserved',
      reservedPaise: params.reservePaise,
      actualPaise: 0,
      inputTokens: 0,
      outputTokens: 0,
      cached: false,
      createdAt: new Date().toISOString(),
    });

    const post = this.getStatus(authed, month);
    return {
      ledgerId,
      remainingMonthlyPaise: post.remainingPaise,
      alertsTriggered: post.alertsTriggered,
    };
  }

  public reconcile(
    ledgerId: string,
    actualPaise: number,
    inputTokens: number,
    outputTokens: number,
    status: 'reconciled' | 'released' | 'failed' = 'reconciled',
  ): void {
    const row = this.store.aiUsageLedger.find((r) => r.id === ledgerId);
    if (!row) return;
    row.status = status;
    row.actualPaise = Math.max(0, actualPaise);
    row.inputTokens = Math.max(0, inputTokens);
    row.outputTokens = Math.max(0, outputTokens);
  }

  public getStatus(
    ctx: AuthContext,
    month = formatDateInTz(new Date(), 'Asia/Kolkata').slice(0, 7),
  ): AiBudgetStatusDto {
    const authed = this.auth.authorize(ctx);
    const cfg = this.getConfig(authed);

    const bucketLimits: Record<AiBucket, number> = {
      reasoning: cfg.reasoningLimitPaise,
      voice: cfg.voiceLimitPaise,
      document: cfg.documentLimitPaise,
      automation: cfg.automationLimitPaise,
      reserve: cfg.reserveLimitPaise,
    };

    const bucketSpent: Record<AiBucket, number> = {
      reasoning: 0,
      voice: 0,
      document: 0,
      automation: 0,
      reserve: 0,
    };

    let totalSpentPaise = 0;
    for (const row of this.store.aiUsageLedger) {
      if (row.userId !== authed.userId || row.billingMonth !== month) continue;
      const cost =
        row.status === 'reserved'
          ? row.reservedPaise
          : row.status === 'reconciled'
            ? row.actualPaise
            : 0;
      totalSpentPaise += cost;
      bucketSpent[row.featureBucket] += cost;
    }

    const utilizationPercent =
      cfg.monthlyLimitPaise > 0
        ? Math.min(100, Math.round((totalSpentPaise / cfg.monthlyLimitPaise) * 100))
        : 100;

    const alertsTriggered: Array<50 | 75 | 90 | 100> = [];
    for (const threshold of [50, 75, 90, 100] as const) {
      if (utilizationPercent >= threshold) alertsTriggered.push(threshold);
    }

    const buckets = {
      reasoning: {
        limitPaise: bucketLimits.reasoning,
        spentPaise: bucketSpent.reasoning,
        remainingPaise: Math.max(0, bucketLimits.reasoning - bucketSpent.reasoning),
      },
      voice: {
        limitPaise: bucketLimits.voice,
        spentPaise: bucketSpent.voice,
        remainingPaise: Math.max(0, bucketLimits.voice - bucketSpent.voice),
      },
      document: {
        limitPaise: bucketLimits.document,
        spentPaise: bucketSpent.document,
        remainingPaise: Math.max(0, bucketLimits.document - bucketSpent.document),
      },
      automation: {
        limitPaise: bucketLimits.automation,
        spentPaise: bucketSpent.automation,
        remainingPaise: Math.max(0, bucketLimits.automation - bucketSpent.automation),
      },
      reserve: {
        limitPaise: bucketLimits.reserve,
        spentPaise: bucketSpent.reserve,
        remainingPaise: Math.max(0, bucketLimits.reserve - bucketSpent.reserve),
      },
    };

    return {
      month,
      monthlyLimitPaise: cfg.monthlyLimitPaise,
      totalSpentPaise,
      remainingPaise: Math.max(0, cfg.monthlyLimitPaise - totalSpentPaise),
      utilizationPercent,
      emergencyDisable: cfg.emergencyDisable,
      buckets,
      alertsTriggered,
    };
  }
}
