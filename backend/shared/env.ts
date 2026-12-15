export interface BackendConfig {
  supabaseUrl: string;
  supabaseAnonKey: string;
  supabaseServiceRoleKey: string;
  ownerMode: 'single_owner' | 'multi_user';
  ownerEmail: string;
  defaultTimezone: string;
  defaultCurrency: string;
  tokenEncryptionKey: string;
  internalCronSecret: string;
  n8nWebhookSecret: string;
  githubWebhookSecret: string;
  aiDefaultProvider: 'gemini' | 'openai' | 'deterministic';
  geminiApiKey: string;
  openaiApiKey: string;
  aiMonthlyBudgetPaise: number;
  usdToInrRate: number;
  aiEmergencyDisable: boolean;
}

export function loadBackendConfig(env: Record<string, string | undefined> = process.env): BackendConfig {
  if (!env.TOKEN_ENCRYPTION_KEY || env.TOKEN_ENCRYPTION_KEY.length < 32) throw new Error('A private TOKEN_ENCRYPTION_KEY is required');
  return {
    supabaseUrl: env.SUPABASE_URL ?? '',
    supabaseAnonKey: env.SUPABASE_ANON_KEY ?? '',
    supabaseServiceRoleKey: env.SUPABASE_SERVICE_ROLE_KEY ?? '',
    ownerMode: env.LIFE_OS_OWNER_MODE === 'multi_user' ? 'multi_user' : 'single_owner',
    ownerEmail: (env.LIFE_OS_OWNER_EMAIL ?? '').trim().toLowerCase(),
    defaultTimezone: env.LIFE_OS_TIMEZONE ?? 'Asia/Kolkata',
    defaultCurrency: env.LIFE_OS_CURRENCY ?? 'INR',
    tokenEncryptionKey: env.TOKEN_ENCRYPTION_KEY,
    internalCronSecret: env.INTERNAL_CRON_SECRET ?? '',
    n8nWebhookSecret: env.N8N_WEBHOOK_SECRET ?? '',
    githubWebhookSecret: env.GITHUB_WEBHOOK_SECRET ?? '',
    aiDefaultProvider:
      env.AI_DEFAULT_PROVIDER === 'openai'
        ? 'openai'
        : env.AI_DEFAULT_PROVIDER === 'deterministic'
          ? 'deterministic'
          : 'gemini',
    geminiApiKey: env.GEMINI_API_KEY ?? '',
    openaiApiKey: env.OPENAI_API_KEY ?? '',
    aiMonthlyBudgetPaise: Number(env.AI_MONTHLY_BUDGET_PAISE ?? 150000) || 150000,
    usdToInrRate: Number(env.USD_TO_INR_RATE ?? 85) || 85,
    aiEmergencyDisable: env.AI_EMERGENCY_DISABLE === 'true',
  };
}
