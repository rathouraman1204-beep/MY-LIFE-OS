# LIFE OS V2.0 — Authentication & Account Management

## 1. Shift from V1 to V2

In V1 (`src/features/settings/CloudSyncPage.tsx`), users manually pasted a Supabase Project URL and Anon Key into `localStorage`.  
In V2:
- The frontend reads public Supabase config strictly from build-time environment variables (`VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY`).
- Users see a standard **Sign In / Sign Up / Continue with Google / Forgot Password** flow.
- `service_role`, OAuth client secrets, AI keys, FCM private keys, and token encryption keys remain strictly server-side inside Supabase Edge Functions / Secrets.

---

## 2. Supported Capabilities

| Capability | Mechanism | Endpoint / SDK Mapping |
| :--- | :--- | :--- |
| Email + Password Sign Up | Supabase Auth (`signUp`) + Email Verification | `supabase.auth.signUp` + `/api/v2/auth/bootstrap` |
| Email + Password Sign In | Supabase Auth (`signInWithPassword`) | `supabase.auth.signInWithPassword` + `/api/v2/devices/register` |
| Google Sign-In | Supabase Auth OAuth PKCE (`provider: 'google'`) | `supabase.auth.signInWithOAuth` |
| Password Reset | Email recovery link (`resetPasswordForEmail` + `updateUser`) | `supabase.auth.resetPasswordForEmail` |
| Email Verification | Confirmation link / OTP | `supabase.auth.verifyOtp` |
| Persistent Sessions & Refresh | Supabase Auth JWT (1h access) + rotating refresh token | Auto-managed by `@supabase/supabase-js` |
| Optional MFA (TOTP) | Supabase Auth MFA (`enroll`, `challenge`, `verify`) | `supabase.auth.mfa.*` |
| Logout (Current Device) | Revoke local session + mark `user_devices` inactive | `supabase.auth.signOut({ scope: 'local' })` + `/api/v2/auth/logout` |
| Logout All Devices | Global token revocation + revoke all `user_sessions` | `supabase.auth.signOut({ scope: 'global' })` + `/api/v2/auth/logout-all` |
| Profile & Avatar | `profiles` table + private `life-os-avatars` bucket | `GET/PATCH /api/v2/profile`, `POST /api/v2/profile/avatar-upload-url` |
| Device Registration | Tracks Android Vivo / Web browsers, FCM/WebPush tokens | `POST /api/v2/devices`, `DELETE /api/v2/devices/:id` |
| Active Session Management | Lists active devices/sessions and allows remote revoke | `GET /api/v2/auth/sessions`, `DELETE /api/v2/auth/sessions/:id` |
| Account Export | Complete JSON + metadata bundle of all user-owned data | `POST /api/v2/backups/export` |
| Account Deletion | Verified cascade deletion across storage + DB + `auth.users` | `POST /api/v2/auth/delete-account` (requires explicit confirmation token) |

---

## 3. Private Single-Owner Access Configuration

Since LIFE OS is built primarily for Aman's private daily usage while staying extensible for future users:

1. **Application Access Mode (`app_access_policy` table & `LIFE_OS_OWNER_MODE` env):**
   - `single_owner`: Only email addresses/user IDs listed in `owner_allowlist` (or matching `LIFE_OS_OWNER_EMAIL`) are permitted to bootstrap data and pass Edge Function authorization checks.
   - `multi_user`: Open for future additional users; every table remains strictly isolated by RLS (`auth.uid() = user_id`).
2. **Database-Level Guard:**
   - Function `public.is_allowed_owner(uid uuid)` checks `owner_allowlist` when `single_owner` mode is active.
   - Even if someone creates an auth user in Supabase Auth when signups are open, RLS + `/api/v2/auth/bootstrap` rejects unauthorized accounts with `403 OWNER_ACCESS_RESTRICTED` and logs an audit event.
3. **Recommended Supabase Dashboard Setting:**
   - Disable open public sign-ups after creating Aman's account (or enable `Confirm email` + keep `LIFE_OS_OWNER_EMAIL` configured).

---

## 4. Session & Device Lifecycle

1. User signs in via Supabase Auth -> receives short-lived JWT access token + rotating refresh token.
2. Client calls `POST /api/v2/devices/register` with `{ deviceFingerprint, platform: 'android' | 'web', deviceName, appVersion, timezone }`.
3. Server upserts `user_devices` and `user_sessions` (`last_seen_at`, `revoked_at`).
4. On `POST /api/v2/auth/logout-all`:
   - Marks all `user_sessions.revoked_at = now()`.
   - Deactivates push tokens for non-current sessions or all sessions.
   - Calls `supabaseAdmin.auth.admin.signOut(userId, 'global')` (with JWT fallback).
5. Edge Functions verify `user_sessions` revocation status when `X-Session-Id` is supplied, closing the window before JWT expiry.
