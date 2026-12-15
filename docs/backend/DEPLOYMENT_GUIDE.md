# LIFE OS V2.0 — Environment & Deployment Guide

## 1. Environment Setup (`ENVIRONMENT_SETUP.md` + `DEPLOYMENT_GUIDE.md`)

### Frontend Public Variables (Vercel / `.env`)
Only **public** keys belong in the frontend bundle:
- `VITE_SUPABASE_URL` — Supabase project HTTPS URL
- `VITE_SUPABASE_ANON_KEY` — Supabase public anon key
- `VITE_V2_API_BASE_URL` — `https://<project-ref>.supabase.co/functions/v1/api-v2`
- `VITE_WEB_PUSH_VAPID_PUBLIC_KEY` — Public VAPID key (safe to expose)

### Server-Side Secrets (Supabase Edge Functions Secrets — NEVER in frontend)
Set via Supabase CLI (`supabase secrets set ...`):
- `SUPABASE_SERVICE_ROLE_KEY`
- `TOKEN_ENCRYPTION_KEY` (32-byte hex for AES-256-GCM)
- `LIFE_OS_OWNER_MODE=single_owner`
- `LIFE_OS_OWNER_EMAIL=<your-email>`
- `GEMINI_API_KEY` / `OPENAI_API_KEY`
- `FCM_PROJECT_ID`, `FCM_CLIENT_EMAIL`, `FCM_PRIVATE_KEY`
- `WEB_PUSH_VAPID_PRIVATE_KEY`, `WEB_PUSH_SUBJECT`
- `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`
- `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `GITHUB_WEBHOOK_SECRET`
- `INTERNAL_CRON_SECRET`, `N8N_WEBHOOK_SECRET`

---

## 2. Deployment Order (When Ready for Staging/Production)

> **Note:** No production deployment was performed by the backend agent.

1. **Create a Supabase Project** (Mumbai `ap-south-1` region recommended for lowest latency in India).
2. **Apply Migrations in Order:**
   ```bash
   supabase db push
   ```
   Or execute `supabase/migrations/0001_*.sql` through `0007_*.sql` sequentially in SQL Editor.
3. **Configure Storage Buckets:** Migration `0005` creates private buckets `life-os-vault` and `life-os-avatars` with RLS policies (`storage.objects`).
4. **Configure Auth Providers:**
   - Enable Email + Password & Email Confirmations.
   - Configure Google OAuth provider with Supabase redirect URL.
   - Optionally enroll TOTP MFA.
5. **Deploy Edge Functions:**
   ```bash
   supabase functions deploy api-v2 --no-verify-jwt=false
   supabase functions deploy cron-dispatcher --no-verify-jwt=true
   supabase functions deploy webhook-github --no-verify-jwt=true
   supabase functions deploy webhook-n8n --no-verify-jwt=true
   ```
   *(Note: `cron-dispatcher` validates `X-Cron-Secret`; `webhook-github` and `webhook-n8n` validate HMAC signatures.)*
6. **Enable `pg_cron` & `pg_net`:** Run `supabase/seed_cron.sql` (or configure schedules in Dashboard -> Database -> Cron) to trigger `cron-dispatcher` every 15 minutes.
7. **Keep Free-Tier Alive:** Add a lightweight scheduled ping (e.g., GitHub Action hitting `GET /functions/v1/api-v2/health` every 3 days) so Supabase Free Tier does not auto-pause after 7 days of inactivity.
