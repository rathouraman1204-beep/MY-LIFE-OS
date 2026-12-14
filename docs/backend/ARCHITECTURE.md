# LIFE OS V2.0 — Backend Architecture

**Owner:** Aman  
**Primary Device:** Android smartphone (Vivo) + Web/PWA  
**Primary Currency:** `INR` (integer minor units in paise: `₹150.00` = `15000`)  
**Primary Timezone:** `Asia/Kolkata` (`IST`, UTC+05:30)  
**Target Monthly Infrastructure & AI Budget:** ₹1,000–₹1,500 maximum  
**Pattern:** Modular Monolith on Managed Postgres + Serverless Edge Functions

---

## 1. Architectural Principles

1. **Local-First & Offline-Safe by Default**
   - The frontend (`Dexie.js` / `IndexedDB`) remains the instant read/write cache for core personal records.
   - Cloud sync works incrementally via `life_os_records` (V1 compatibility) and V2 cursor-based synchronization (`/api/v2/sync/push`, `/api/v2/sync/pull`, `/api/v2/sync/status`).
   - Time-sensitive local timers (Pomodoro, stopwatch, daily alarms) continue running natively on Android via `AlarmManager` and `Timers.java` / `Reminders.java` so they never depend on internet connectivity.

2. **Modular Monolith over Microservices**
   - All backend domain logic lives under `backend/modules/<domain>/` as clean, pure, testable TypeScript services with explicit repository interfaces.
   - Supabase serves as the unified managed backend:
     - **PostgreSQL 15+**: Normalized V2 relational tables + V1 `life_os_records` compatibility table + `pg_cron` + `pg_net`.
     - **Supabase Auth**: Email/password, Google OAuth, password recovery, email verification, persistent refresh tokens, optional MFA (TOTP), single-owner allowlist enforcement.
     - **Supabase Storage**: Private buckets (`life-os-vault`, `life-os-avatars`) with RLS policies and short-lived signed URLs.
     - **Supabase Edge Functions (Deno)**: Versioned `/api/v2/*` HTTP endpoints, AI orchestration (`NEXUS AI`), webhook ingestion (GitHub, n8n), scheduled dispatchers (`cron-dispatcher`).
     - **Supabase Realtime**: Low-latency change broadcast filtered by `user_id`.

3. **Zero Conflicting Sources of Truth**
   - Existing V1 entities (`accounts`, `transactions`, `budgets`, `loans`, `loanPayments`, `savingsGoals`, `savingsContributions`, `subjects`, `learningNodes`, `studySessions`, `codingItems`, `projects`, `habits`, `habitLogs`, `goals`, `journalEntries`, `tasks`, `workDays`, `workSettings`, `preferences`) remain compatible with `public.life_os_records` while migrating cleanly into normalized V2 relational tables.
   - Vehicle fuel logs (`fuel_logs`) link to `transactions.id` via `linked_transaction_id` rather than duplicating petrol expense entries.

4. **Deterministic First, AI Second**
   - Balances, budgets, EMI amortization, salary calculations, attendance durations, streaks, and daily briefing facts are computed **deterministically** in SQL/TypeScript.
   - LLMs (`Gemini` / `OpenAI`) are invoked only for natural-language understanding, intent extraction, email/document summarization, and conversational guidance—always behind an atomic INR budget reservation guard.

5. **Strict Security & Privacy Boundaries**
   - PostgreSQL Row Level Security (`auth.uid() = user_id`) enabled on every user-owned table.
   - Single-owner mode (`single_owner`) optionally restricts sign-up/access to the configured owner email/UUID via database guard & Edge Function checks.
   - OAuth refresh tokens (Google/GitHub) are encrypted at rest using AES-256-GCM before persistence.
   - Untrusted inputs (emails, uploaded PDFs, GitHub repo/issue bodies) are isolated as data—never executed as AI tool instructions.

---

## 2. High-Level System Topology

```text
+-----------------------------------------------------------------------+
|  CLIENTS (Read-Only Reference — Managed by Codex / Android Build)     |
|  - React 19 + Dexie.js PWA (Vercel)                                   |
|  - Android WebView App (life.os.mobile) + Native Timers/Widgets/FCM   |
+-----------------------------------+-----------------------------------+
                                    | HTTPS (JWT + Idempotency-Key)
                                    v
+-----------------------------------------------------------------------+
|  CONTRACTS LAYER (/contracts/)                                        |
|  - OpenAPI 3.1 (openapi.yaml)                                         |
|  - Zod Schemas + TypeScript DTOs + Standalone LifeOsV2Client          |
+-----------------------------------+-----------------------------------+
                                    |
        +---------------------------+---------------------------+
        |                                                       |
        v                                                       v
+-------------------------------+       +-------------------------------+
| SUPABASE EDGE FUNCTIONS       |       | SUPABASE CORE SERVICES        |
| (/supabase/functions/)        |       | - Auth (Email/Google/MFA)     |
| - api-v2 (REST Router)        |       | - PostgREST + Realtime        |
| - cron-dispatcher (pg_cron)   |       | - Private Storage Buckets     |
| - webhook-github              |       +---------------+---------------+
| - webhook-n8n                 |                       |
+---------------+---------------+                       |
                |                                       |
                +-------------------+-------------------+
                                    |
                                    v
+-----------------------------------------------------------------------+
|  POSTGRESQL DATABASE (/supabase/migrations/)                          |
|  - V1 Sync Table: public.life_os_records (+ server_seq, version)      |
|  - V2 Normalized Domains: A..I + Sync Conflicts + Audit Logs          |
|  - Notification Queue + Geofence Events + Automation Rules            |
|  - NEXUS AI Memory + Atomic INR Budget Ledger (reserve/reconcile)     |
+-----------------------------------+-----------------------------------+
                                    |
        +---------------------------+---------------------------+
        |                           |                           |
        v                           v                           v
+---------------+         +-----------------+         +-----------------+
| PUSH SERVICES |         | AI PROVIDERS    |         | INTEGRATIONS    |
| - FCM HTTP v1 |         | - Gemini API    |         | - Gmail API     |
| - Web Push    |         | - OpenAI API    |         | - GitHub API    |
+---------------+         +-----------------+         | - n8n Webhooks  |
                                                      +-----------------+
```

---

## 3. Repository & Directory Isolation

| Path | Ownership | Purpose |
| :--- | :--- | :--- |
| `/backend/` | Backend Agent | Modular TypeScript domain services, AI engine, sync engine, tests |
| `/supabase/` | Backend Agent | SQL migrations, RLS policies, RPCs, Edge Functions, seed data |
| `/contracts/` | Backend Agent -> Codex | OpenAPI spec, Zod schemas, TS types, examples, mock data, typed SDK |
| `/docs/backend/` | Backend Agent -> Codex | Architecture, schema, security, Android spec, integration handoff |
| `/src/`, `/android/` | Frontend / Codex | **Read-only** for backend agent; untouched on `v2-backend` |

---

## 4. Compatibility Between V1 (`life_os_records`) and V2

1. Existing V1 `src/sync/syncEngine.ts` pushes and pulls JSON payloads from `public.life_os_records`.
2. Migration `0001_v2_foundation_and_compat.sql` preserves `public.life_os_records` with its exact primary key `(user_id, table_name, record_id)` and RLS policy, while adding:
   - `version` (monotonic integer)
   - `server_seq` (identity sequence for reliable incremental cursor pull without clock-skew loss)
   - `device_id` and `idempotency_key`
3. V2 `/api/v2/sync/push` and `/api/v2/sync/pull` operate on cursor `server_seq` and detect conflicts on sensitive tables (`transactions`, `workDays`, `loans`, `loanPayments`, `attendance_events`) instead of silently overwriting.
4. A documented backfill/projection script (`0007_v1_to_v2_migration_bridge.sql` + `backend/scripts/migrateV1ToV2.ts`) projects `life_os_records` into normalized V2 tables with exact record-count and minor-unit financial reconciliation.
