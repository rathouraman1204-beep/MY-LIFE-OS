> Historical backend handoff. Use the [combined V2 rollout guide](./V2-ROLLOUT.md) for current configuration, security and verification.

# LIFE OS V2.0 — Feature Status Classification

Honest readiness classification across every backend capability on branch `v2-backend`:

## Classification Legend
- **Implemented and integration-tested**: Verified end-to-end over live HTTP (`LifeOsV2Client` <-> `LifeOsBackendServer`) with real disk SQLite (`node:sqlite`) persistence, foreign-key/`CHECK` constraints, and full server restart survival.
- **Implemented and unit-tested**: Verified via automated unit tests (`vitest`) with synthetic fixtures or mocked HTTP transport.
- **Implemented but awaiting credentials**: Real HTTP/crypto/Postgres code implemented (`PostgresSupabaseRepository`, `api-v2`, `cron-dispatcher`, `FcmHttpV1Provider`, `WebPushVapidProvider`, `GeminiRestAdapter`, `OpenAIRestAdapter`, `GoogleOAuthRestClient`, `GitHubRestClient`, `N8nWebhookDispatcher`), tested with mocked transport/local SQLite, awaiting live Supabase/API credentials & Docker/PostgreSQL runtime.
- **Mocked**: Test doubles used in automated runs (`MockPushAdapter`, `MockGmailOAuthClient`, `MockLlmProviderAdapter`, `vi.fn` fetch mocks).
- **Partially implemented**: Core flow implemented in Node + Edge Function, with secondary sub-routes or live DB execution needing target-environment verification.
- **Documentation only**: Specified for Codex / native Android implementation without modifying `android/` or `src/`.
- **Not implemented**: Out of scope or intentionally deferred.

---

## Feature Matrix

| Feature / Capability | Classification | Verification Evidence & Notes |
| :--- | :--- | :--- |
| Typed HTTP API (`LifeOsV2Client` <-> `LifeOsBackendServer`) | **Implemented and integration-tested** | All client routes verified over live `127.0.0.1` HTTP in `sqlitePersistenceAndE2E.test.ts` |
| Persistent SQLite Storage (`SqliteStoreEngine`) + Restart Survival | **Implemented and integration-tested** | `CHECK`, `FOREIGN KEY`, `UNIQUE` constraints & restart survival verified |
| Auth Bootstrap, Single-Owner Policy, Sessions, Logout-All, Account Export/Delete | **Implemented and integration-tested** | `401`, `403 OWNER_ACCESS_RESTRICTED`, and session revocation after `logoutAllDevices` verified over HTTP |
| Offline Sync V2 (`push`, `pull`, `status`, `conflicts`, `resolve`, tombstones, clock skew) | **Implemented and integration-tested** | Verified over HTTP + `syncEngineV2.test.ts` (`conflict_needs_review` + idempotency) |
| Finance (Accounts, Minor-Unit Transactions, Transfers, Budgets, Reports) | **Implemented and integration-tested** | Verified over HTTP + SQLite constraints + `financeAndVehicles.test.ts` |
| Work, Attendance, Configurable Salary, Overnight Shifts, Geofencing & Undo | **Implemented and integration-tested** | Verified over HTTP + `workAttendanceSalary.test.ts` (historical rate preservation) |
| Studies, Projects, Coding Streaks, Planner, Habits, Care, Vehicles (Petrol Linking) | **Implemented and integration-tested** | Core endpoints verified over HTTP + unit suites |
| Vault Files, MIME/Size Validation & Expiring Signed URLs | **Implemented and integration-tested** | Verified over HTTP + `authAndSecurity.test.ts` |
| Automation Engine (`WHEN/IF/THEN`, Cooldown, Idempotency, Loop Guard) | **Implemented and integration-tested** | Verified over HTTP + `notificationsAndAutomations.test.ts` |
| Notifications Delivery Guarantees (No `sent` without acceptance, Backoff Retry, Quiet Hours, Dedupe) | **Implemented and unit-tested** | Verified in `notificationsAndAutomations.test.ts` |
| NEXUS AI Deterministic Commands, Voice Hinglish/Undo, Daily Briefing, ₹1,500 Budget Guard | **Implemented and integration-tested** | Verified over HTTP + `aiVoiceIntegrations.test.ts` |
| Supabase PostgreSQL Migrations `0001`–`0008` + `PostgresSupabaseRepository` | **Implemented but awaiting credentials** | SQL syntax/RLS audited; live Postgres execution skipped because Docker/Supabase CLI are absent on host |
| Supabase Edge Functions (`api-v2`, `cron-dispatcher`, `webhook-github`, `webhook-n8n`) | **Implemented but awaiting credentials** | Full Deno code implemented; requires `supabase functions deploy` + project secrets |
| Firebase Cloud Messaging HTTP v1 (`FcmHttpV1Provider` + Deno `_shared/push.ts`) | **Implemented but awaiting credentials** | Real RS256 JWT + HTTP v1 tested against mocked `fetch` in `realProviders.test.ts` |
| Web Push VAPID (`WebPushVapidProvider` ES256 + `aes128gcm`) | **Implemented but awaiting credentials** | Real P-256 ECDH/HKDF/AES-128-GCM + ES256 VAPID tested against mocked `fetch` in `realProviders.test.ts` |
| Gemini & OpenAI REST Adapters (`GeminiRestAdapter`, `OpenAIRestAdapter`) | **Implemented but awaiting credentials** | Real REST payloads + token reconciliation tested against mocked `fetch` in `realProviders.test.ts` |
| Google OAuth / Gmail REST, GitHub REST, n8n Webhook Dispatcher | **Implemented but awaiting credentials** | Real HTTP/HMAC adapters tested against mocked `fetch` in `realProviders.test.ts` |
| Android Native FCM Bridge, Custom Local Sounds, Geofencing & Vivo Battery UX | **Documentation only** | Specified in `docs/backend/ANDROID_INTEGRATION.md` (`android/` is read-only for backend track) |
| Frontend React/Dexie UI Integration | **Documentation only** | Handed off to OpenAI Codex via `docs/backend/FRONTEND_HANDOFF.md` (`src/` untouched) |
