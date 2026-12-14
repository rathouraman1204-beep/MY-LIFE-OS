# LIFE OS V2.0 — Frontend Handoff Guide (For OpenAI Codex)

**Target Branch:** `v2-backend`  
**Base Branch:** `origin/v2` (untouched)  
**Production Branch (`main`):** Untouched  
**Frontend (`src/`) & Android (`android/`):** Untouched by backend agent

---

## 1. Complete Backend Architecture
LIFE OS V2.0 uses a **modular monolith** built on **Supabase (PostgreSQL 15+, Auth, Private Storage, Edge Functions, Realtime, `pg_cron` + `pg_net`)**, paired with isolated TypeScript domain services in `/backend/` and versioned contracts + a standalone SDK in `/contracts/`.

## 2. Current GitHub Branch & Commit Reference
- **Repository:** `https://github.com/rathouraman1204-beep/MY-LIFE-OS`
- **Branch:** `v2-backend`
- **Base Commit (`origin/v2`):** `c70ad8b`
- **Latest Backend Commit SHA:** Check `git rev-parse v2-backend` (updated in commit history on `origin/v2-backend`).

## 3. Implemented Features
- **Database & RLS (`supabase/migrations/0001`..`0007`):** Full normalized schema for Domains A–I (User/System, Finance in paise, Work/Attendance/Salary, Studies/Admissions, Coding/Projects, Productivity/Journal/Reviews, Personal Care/Sleep, Vehicles/Fuel linking, Private Document Vault), plus V1 `life_os_records` compatibility upgrades (`server_seq`, `version`, `sync_conflicts`).
- **Offline Sync V2 (`backend/modules/sync/syncService.ts` + Edge `/sync/*`):** Idempotent outbox push, `server_seq` cursor pull pagination, clock-skew clamping, manual conflict review for financial/attendance records (`conflict_needs_review`), deletion tombstones.
- **Finance, Work, Salary, Vehicles:** Minor-unit integer accounting, transfer double-count prevention, `importHash` deduplication, overnight shifts (`19:00 -> 04:00`), historical pay-rate snapshots, geofence arrival/departure with opt-in & grace period, fuel-to-petrol-transaction linking.
- **NEXUS AI, Voice & ₹1,500 Budget Guard:** Deterministic-first command handling (`₹0`), allowlisted tools, confirmation tokens for fund transfers/destructive actions, prompt-injection delimiters, Hinglish voice normalization + undo, atomic reservation/reconciliation across `reasoning/voice/document/automation/reserve` buckets with 50%/75%/90%/100% threshold alerts and emergency kill switch.
- **Notifications, Automations & Integrations:** 26 notification categories, shift-aware quiet hours, FCM/WebPush adapters, `WHEN/IF/THEN` rules with cooldown & loop prevention, encrypted Gmail OAuth + `[Add Expense] [Ignore]` proposals, GitHub HMAC-SHA256 webhooks + replay protection, n8n signed webhooks.

## 4. Partially Implemented / Credential-Dependent Features
- External provider calls (Gemini API, OpenAI API, Gmail OAuth exchange/fetch, FCM HTTP v1 HTTP dispatch, Web Push VAPID crypto, live Supabase DB push) are implemented behind adapters/Edge Functions and verified via mocks; live activation requires supplying environment secrets in Supabase Dashboard.

## 5. Remaining Work (Frontend / Android Scope for Codex)
- Connect `contracts/api-client/LifeOsV2Client.ts` into the React frontend.
- Replace manual Supabase URL/Key form in `src/features/settings/CloudSyncPage.tsx` with standard Login / Sign Up / Google OAuth / Forgot Password / MFA screens backed by `VITE_SUPABASE_URL` and `VITE_SUPABASE_ANON_KEY`.
- Add conflict review UI for `GET /api/v2/sync/conflicts`, Daily Briefing card (`GET /api/v2/briefing`), NEXUS AI + Voice UI, and Gmail triage `[Add Expense] [Ignore]` cards.
- Implement native Android FCM token bridge & optional opt-in geofencing per `docs/backend/ANDROID_INTEGRATION.md`.

## 6. Database Migration Instructions
1. Create a staging or production Supabase project (recommended region: `ap-south-1` Mumbai).
2. Run `supabase/migrations/0001_*.sql` through `0007_*.sql` in order (or `supabase db push`).
3. Run `supabase/seed.sql` to populate `ai_pricing_config` and `app_access_policy`.
4. To migrate existing V1 users' `life_os_records`, invoke `select public.migrate_v1_life_os_records('<user_uuid>');` and verify with `select public.verify_v1_v2_reconciliation('<user_uuid>');`.

## 7. Required Environment Variables
- **Frontend (public only):** `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`, `VITE_V2_API_BASE_URL`, `VITE_WEB_PUSH_VAPID_PUBLIC_KEY`.
- **Backend / Edge Secrets (server-side only):** See `backend/.env.example` and `docs/backend/ENVIRONMENT_SETUP.md`.

## 8. API URLs & SDK Operations
- **OpenAPI 3.1 Spec:** `contracts/openapi.yaml`
- **Edge Function Base:** `${VITE_SUPABASE_URL}/functions/v1/api-v2`
- **Typed SDK:** `contracts/api-client/LifeOsV2Client.ts`
- **Zod Schemas & Types:** `contracts/schemas/index.ts`, `contracts/types/index.ts`

## 9. Authentication Integration Example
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

// After signInWithPassword or signInWithOAuth:
await apiV2.bootstrapAuth();
await apiV2.registerDevice({
  deviceFingerprint: 'browser-fp-uuid',
  platform: 'web',
  deviceName: 'Chrome Desktop',
});
```

## 10. TypeScript Client Usage Examples
```ts
// Daily briefing
const briefing = await apiV2.getDailyBriefing();

// NEXUS AI command
const aiRes = await apiV2.runAiCommand('Add ₹150 for petrol.');

// V2 cursor pull
const delta = await apiV2.syncPull({ deviceId: 'vivo-1', cursorSeq: 0, limit: 200 });
```

## 11. Existing V1 Data Compatibility
- `public.life_os_records` is preserved with its `(user_id, table_name, record_id)` primary key.
- Existing `src/sync/syncEngine.ts` continues working without breaking changes while `server_seq` & `version` enable V2 incremental pull and conflict detection.

## 12. Offline Synchronization Integration
- Continue writing locally to Dexie (`IndexedDB`) first and queuing into `syncOutbox`.
- Upgrade `pushOutbox` to call `apiV2.syncPush(...)` with `baseVersion` and `idempotencyKey`, and handle `status === 'conflict_needs_review'` by prompting the user via `apiV2.listSyncConflicts()`.

## 13. Notification Integration Requirements
- Keep Pomodoro, countdown, and next-24h task/habit alarms **local on Android** (`Timers.java`, `Reminders.java`).
- Register FCM/Web Push tokens via `apiV2.registerDevice(...)` so server-triggered alerts (EMI 3-day warnings, GitHub build failures, missed checkouts, Gmail alerts) arrive without duplicating local timer notifications.

## 14. Android Native Integration Requirements
- Follow `docs/backend/ANDROID_INTEGRATION.md` for:
  - Notification channels (`finance_alerts_v2`, `work_attendance_v2`, `dev_github_v2`)
  - Device-local custom sounds (`SharedPreferences` URI only—never upload audio paths)
  - Optional opt-in `GeofencingClient` calling `apiV2.sendGeofenceEvent(...)`
  - Vivo battery/autostart user onboarding prompt

## 15. AI Provider Configuration
- Set `GEMINI_API_KEY` and/or `OPENAI_API_KEY` in Supabase Edge Function secrets.
- Default budget allocation (`ai_budget_config`): ₹600 reasoning, ₹200 voice, ₹150 document, ₹200 automation, ₹350 reserve = **₹1,500/month** (`150000` paise).

## 16. Gmail & GitHub Setup
- **Gmail:** Google Cloud OAuth Consent Screen in Testing mode (Aman as Test User), `gmail.readonly` scope only; set `GOOGLE_CLIENT_ID` & `GOOGLE_CLIENT_SECRET`. See `docs/backend/GMAIL_INTEGRATION.md`.
- **GitHub:** Register webhook pointing to `/functions/v1/webhook-github` with `GITHUB_WEBHOOK_SECRET` and events `push`, `workflow_run`, `pull_request`, `issues`. See `docs/backend/GITHUB_INTEGRATION.md`.

## 17. Required Frontend Changes
1. Env-based Supabase initialization (`VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`).
2. Auth UI (Sign In, Sign Up, Google Sign-In, Password Reset, Active Sessions / Logout All Devices).
3. Sync Conflict resolution modal + `server_seq` cursor persistence.
4. NEXUS AI Drawer, Voice mic trigger, Daily Briefing card, Budget meter, Gmail triage cards, Geofence workplace settings.

## 18. Test Results
- `cd backend && npm run verify`: **PASSED** (`tsc --noEmit` 0 errors; **8/8 test files, 22/22 tests passed**). See `docs/backend/TEST_REPORT.md`.

## 19. Known Limitations
- Supabase Free Tier pauses after 7 days of complete inactivity; configure a lightweight GitHub Actions ping to `GET /functions/v1/api-v2/health` every 3 days.
- Google Testing-mode OAuth refresh tokens expire after 7 days unless moved to an internal Workspace or verified app.
- Live external API integrations were validated with synthetic mocks, not live credentials.

## 20. Estimated Monthly Operating Costs
- **Fixed Infrastructure (Vercel + Supabase Free + FCM + Web Push + GitHub + Google):** **₹0/month**.
- **Variable AI (Deterministic-first + Flash-Lite / mini routing):** Typically **₹50–₹250/month**, hard-capped at **₹1,500/month** inside the app (subject to external FX/GST/provider billing delays noted in `docs/backend/COST_ESTIMATE.md`).

## 21. Safe Integration & Rollback Instructions
1. Integrate on a new frontend branch (e.g. `v2-integration`) branched from `v2` + `v2-backend`.
2. Export a full JSON backup before running migrations (`exportFullBackup()`).
3. If rollback is ever needed, revert frontend sync endpoint to `life_os_records` and run `supabase/migrations/rollback_v2_bridge.sql`—V1 records remain untouched.
