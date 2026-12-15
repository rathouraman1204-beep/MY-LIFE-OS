> Historical backend handoff. Use the [combined V2 rollout guide](./V2-ROLLOUT.md) for current configuration, security and verification.

# LIFE OS V2.0 — Frontend Handoff Guide (For OpenAI Codex)

**Target Branch:** `v2-backend`\
**Base Branch:** `origin/v2` (`c70ad8b`, untouched)\
**Production Branch (`main`):** Untouched\
**Frontend (`src/`) & Android (`android/`):** Untouched by backend agent

---

## 1. Complete Backend Architecture
LIFE OS V2.0 uses a **modular monolith** built on **Supabase (PostgreSQL 15+, Auth, Private Storage, Edge Functions, Realtime, `pg_cron` + `pg_net`)**, paired with isolated TypeScript domain services in `/backend/`, persistent SQLite local runtime (`backend/server.ts` + `SqliteStoreEngine` for local E2E/dev), Postgres adapter (`PostgresSupabaseRepository`), and versioned contracts + SDK in `/contracts/`.

## 2. Current GitHub Branch & Commit Reference
- **Repository:** `https://github.com/rathouraman1204-beep/MY-LIFE-OS`
- **Branch:** `v2-backend`
- **Latest Backend Commit SHA:** Check `git rev-parse origin/v2-backend` after push.

## 3. Honest Implementation Status Summary
See `docs/backend/FEATURE_STATUS.md` for the full breakdown:
- **Implemented and integration-tested (live HTTP + persistent SQLite + restart survival):** Auth bootstrap/single-owner/sessions/logout-all, Sync V2 (`push`, `pull`, `status`, `conflicts`, `resolve`), Finance (accounts, transactions, budgets, reports in integer paise), Work/Attendance/Salary/Geofencing, Growth/Tasks/Habits/Vehicles, Vault signed URLs, Automations, NEXUS AI deterministic commands, Voice Hinglish/undo, Daily Briefing, and Backup export.
- **Implemented and unit-tested:** Notification backoff/acceptance guarantees, `LifeOsV2Client` retries, synthetic V1→V2 migration reconciliation, log redaction.
- **Implemented but awaiting credentials (tested with mocked HTTP/crypto):** `PostgresSupabaseRepository`, Supabase Edge Functions (`api-v2`, `cron-dispatcher`, `webhook-github`, `webhook-n8n`), `FcmHttpV1Provider`, `WebPushVapidProvider`, `GeminiRestAdapter`, `OpenAIRestAdapter`, `GoogleOAuthRestClient`, `GitHubRestClient`, `N8nWebhookDispatcher`.
- **Documentation only:** Native Android changes (`docs/backend/ANDROID_INTEGRATION.md`) and React frontend integration (`src/`).

## 4. Database Migration Instructions
1. Create a staging or production Supabase project (recommended region: `ap-south-1` Mumbai).
2. Run `supabase/migrations/0001_*.sql` through `0008_*.sql` in sequential order (or `supabase db push`).
3. Run `supabase/seed.sql` to populate `ai_pricing_config` and `app_access_policy`.
4. To migrate existing V1 users' `life_os_records`, execute `select public.migrate_v1_life_os_records('<user_uuid>');` and verify with `select public.verify_v1_v2_reconciliation('<user_uuid>');`.

## 5. Required Environment Variables & Credential Setup
- **Frontend (public only):** `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`, `VITE_V2_API_BASE_URL`, `VITE_WEB_PUSH_VAPID_PUBLIC_KEY`.
- **Server-Side Secrets (Supabase Secrets / `backend/.env`):**
  - **Supabase:** `SUPABASE_URL`, `SUPABASE_ANON_KEY`, `SUPABASE_SERVICE_ROLE_KEY`, `TOKEN_ENCRYPTION_KEY` (64-hex AES-256 key), `INTERNAL_CRON_SECRET`, `LIFE_OS_OWNER_MODE=single_owner`, `LIFE_OS_OWNER_EMAIL`.
  - **Firebase HTTP v1:** Create a Firebase project -> Project Settings -> Service Accounts -> Generate new private key -> set `FCM_PROJECT_ID`, `FCM_CLIENT_EMAIL`, `FCM_PRIVATE_KEY`.
  - **Web Push VAPID:** Generate P-256 VAPID keys (`npx web-push generate-vapid-keys`) -> set `WEB_PUSH_VAPID_PUBLIC_KEY`, `WEB_PUSH_VAPID_PRIVATE_KEY` (PEM or base64url), `WEB_PUSH_SUBJECT=mailto:you@example.com`.
  - **Google OAuth / Gmail:** Google Cloud Console -> OAuth 2.0 Client (Web) -> enable Gmail API -> Testing mode with Aman as Test User -> scope `https://www.googleapis.com/auth/gmail.readonly` -> set `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI`.
  - **GitHub:** Create GitHub OAuth App or fine-grained PAT (read-only `Contents`, `Issues`, `Pull requests`, `Actions`) + Repository Webhook pointing to `/functions/v1/webhook-github` with `GITHUB_WEBHOOK_SECRET`.
  - **AI Providers:** Set `GEMINI_API_KEY` and/or `OPENAI_API_KEY`.
  - **Optional n8n:** Set `N8N_BASE_URL` and `N8N_WEBHOOK_SECRET`.

## 6. API URLs & SDK Operations
- **OpenAPI 3.1 Spec:** `contracts/openapi.yaml`
- **Edge Function Base:** `${VITE_SUPABASE_URL}/functions/v1/api-v2`
- **Local Node Server (for dev/E2E):** `backend/server.ts` (`LifeOsBackendServer` on `/api/v2/*`)
- **Typed SDK:** `contracts/api-client/LifeOsV2Client.ts`
- **Zod Schemas & Types:** `contracts/schemas/index.ts`, `contracts/types/index.ts`

## 7. Authentication & SDK Usage Example
```ts
import { createClient } from '@supabase/supabase-js';
import { LifeOsV2Client } from '../contracts/api-client/LifeOsV2Client';

const supabase = createClient(
  import.meta.env.VITE_SUPABASE_URL,
  import.meta.env.VITE_SUPABASE_ANON_KEY,
);

export const apiV2 = new LifeOsV2Client({
  baseUrl: import.meta.env.VITE_V2_API_BASE_URL,
  deviceId: localStorage.getItem('life_os_device_id') ?? 'web-default',
  getAccessToken: async () => (await supabase.auth.getSession()).data.session?.access_token ?? null,
});

await apiV2.bootstrapAuth();
const briefing = await apiV2.getDailyBriefing();
const aiRes = await apiV2.runAiCommand('Add ₹150 for petrol.');
```

## 8. Existing V1 Compatibility & Offline Sync
- `public.life_os_records` retains `(user_id, table_name, record_id)` PK so existing V1 clients remain compatible.
- V2 sync adds `server_seq` cursors (`POST /sync/push`, `POST /sync/pull`), idempotency keys, clock-skew clamping, and `sync_conflicts` manual review (`GET /sync/conflicts`, `POST /sync/conflicts/:id/resolve`) for concurrent financial/attendance edits.

## 9. Notifications & Android Native Integration
- `cron-dispatcher` atomically claims due rows (`claim_due_notifications`), enforces quiet hours, delivers via FCM HTTP v1 / Web Push VAPID, cleans invalid tokens, and calls `record_notification_delivery_result`—**never** marking `sent` without provider acceptance.
- Keep time-sensitive Pomodoro, countdown, and next-24h reminders local on Android (`Timers.java`, `Reminders.java`), and see `docs/backend/ANDROID_INTEGRATION.md` for FCM token registration, custom local sound URIs, opt-in `GeofencingClient`, and Vivo battery guidance.

## 10. Test Results & Local Postgres Verification
- `cd backend && npm run verify`: **PASSED** (`tsc --noEmit` 0 errors; **11 files: 28 passed, 1 skipped**).
- The 1 skipped test is `supabase/tests/postgresIntegration.test.ts` (live Postgres), skipped solely because Docker / `psql` / Supabase CLI are not installed on this Windows host. On any machine with Docker + Supabase CLI:
  ```bash
  supabase start
  supabase db reset
  SUPABASE_URL=http://127.0.0.1:54321 SUPABASE_ANON_KEY=... SUPABASE_SERVICE_ROLE_KEY=... npm --prefix backend run test
  ```

## 11. Estimated Monthly Operating Costs & Rollback
- **Fixed Infrastructure:** **₹0/month** (Vercel Hobby + Supabase Free + FCM Spark + Web Push + GitHub + Google). Keep Supabase Free Tier active with a ping to `/health` every 3 days (7-day inactivity pause).
- **Variable AI:** Typically **₹50–₹250/month** via deterministic-first routing, hard-capped at **₹1,500/month** (`150000` paise) with atomic reservation/reconciliation.
- **Rollback:** Revert frontend sync to `life_os_records` and run `supabase/migrations/rollback_v2_bridge.sql`—V1 records remain untouched.
