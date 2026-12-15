# LIFE OS V2.0 — Environment Variables Reference

See `backend/.env.example` for the complete template with safe placeholders.

## 1. Frontend Variables (Safe for Browser / Android WebView)

| Variable | Required | Description |
| :--- | :---: | :--- |
| `VITE_SUPABASE_URL` | Yes | Supabase project URL (`https://<ref>.supabase.co`) |
| `VITE_SUPABASE_ANON_KEY` | Yes | Public Supabase anon key (enforces RLS) |
| `VITE_V2_API_BASE_URL` | Yes | Edge Function base (`https://<ref>.supabase.co/functions/v1/api-v2`) |
| `VITE_WEB_PUSH_VAPID_PUBLIC_KEY` | Optional | Public VAPID key for Web Push subscription |

## 2. Backend / Edge Function Variables (Server-Side Only)

| Variable | Required | Description |
| :--- | :---: | :--- |
| `SUPABASE_URL` | Yes | Supabase project URL |
| `SUPABASE_ANON_KEY` | Yes | Supabase anon key |
| `SUPABASE_SERVICE_ROLE_KEY` | Yes | Privileged key for admin auth ops, cron, webhooks |
| `TOKEN_ENCRYPTION_KEY` | Yes | 64-char hex (32 bytes) AES-256-GCM key for OAuth tokens |
| `LIFE_OS_OWNER_MODE` | Yes | `single_owner` (default) or `multi_user` |
| `LIFE_OS_OWNER_EMAIL` | Recommended | Owner email allowlisted in single-owner mode |
| `AI_DEFAULT_PROVIDER` | Yes | `gemini` \| `openai` \| `deterministic` |
| `GEMINI_API_KEY` | Optional | Server-side Google Gemini API key |
| `OPENAI_API_KEY` | Optional | Server-side OpenAI API key |
| `AI_MONTHLY_BUDGET_PAISE` | Yes | Default `150000` (₹1,500) |
| `USD_TO_INR_RATE` | Yes | Configurable FX rate (e.g. `85.00`) |
| `AI_EMERGENCY_DISABLE` | Yes | `false` by default; `true` disables all paid AI calls |
| `FCM_PROJECT_ID`, `FCM_CLIENT_EMAIL`, `FCM_PRIVATE_KEY` | Optional | Firebase Admin service account for FCM HTTP v1 |
| `WEB_PUSH_VAPID_PUBLIC_KEY`, `WEB_PUSH_VAPID_PRIVATE_KEY`, `WEB_PUSH_SUBJECT` | Optional | Web Push VAPID credentials |
| `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GOOGLE_REDIRECT_URI` | Optional | Gmail read-only OAuth credentials |
| `GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`, `GITHUB_WEBHOOK_SECRET` | Optional | GitHub read-only OAuth & webhook HMAC secret |
| `INTERNAL_CRON_SECRET`, `N8N_WEBHOOK_SECRET` | Yes | Shared HMAC / secret headers for cron and n8n webhooks |
