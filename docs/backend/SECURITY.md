> Historical backend handoff. Use the [combined V2 rollout guide](./V2-ROLLOUT.md) for current configuration, security and verification.

# LIFE OS V2.0 — Security & Privacy Architecture

## 1. Threat Model & Core Controls

LIFE OS stores highly sensitive personal data: bank/UPI transactions, salary rates, home/work coordinates, private journals, receipts, emails, and OAuth tokens.

| Layer | Security Control | Implementation |
| :--- | :--- | :--- |
| **Database** | Row Level Security (RLS) on **every** user-owned table | `auth.uid() = user_id` (`USING` and `WITH CHECK`) |
| **Database** | Least-privilege grants | `anon` has no table access; `authenticated` restricted to RLS policies; `service_role` only inside server/Edge Functions |
| **API Auth** | Bearer JWT verification | `supabase.auth.getUser(token)` inside Edge Function middleware; never trust client-supplied `userId` |
| **Owner Lock** | Single-owner enforcement | `LIFE_OS_OWNER_MODE=single_owner` + `owner_allowlist` table |
| **Secrets** | Server-side secret isolation | Service role, Gemini/OpenAI keys, Google/GitHub client secrets, FCM private keys stored exclusively in Supabase Secrets / backend `.env` |
| **OAuth Tokens** | Envelope encryption at rest | AES-256-GCM (`TOKEN_ENCRYPTION_KEY`) applied to `access_token_enc` and `refresh_token_enc` in `integration_connections` |
| **Webhooks** | Signature & replay verification | GitHub `X-Hub-Signature-256` + `X-GitHub-Delivery` deduplication; n8n `X-LifeOS-Signature` HMAC-SHA256 + timestamp window (`±300s`) |
| **Storage** | Private buckets only | `life-os-vault` and `life-os-avatars` are `public = false`; access only via short-lived signed URLs (default 300s) |
| **File Upload** | MIME, extension & size validation | Allowlisted MIME types (`application/pdf`, `image/png`, `image/jpeg`, `image/webp`, `text/plain`, `text/markdown`), max 10 MB/file |
| **AI Safety** | Tool allowlisting & prompt-injection defense | Zero raw SQL or shell tools; confirmation gates for money/destructive/external actions; untrusted email/doc content wrapped in data-only delimiters |
| **Logging** | Automatic secret/PII redaction | `backend/shared/redact.ts` masks tokens, API keys, authorization headers, and raw financial/email bodies |
| **Rate Limiting** | Per-user / per-IP sliding window | Applied to auth, AI chat, voice, sync push, and file upload endpoints |
| **Auditability** | Immutable `audit_logs` | Records auth events, account export/deletion, manual attendance edits, OAuth connect/revoke, and AI tool executions |

---

## 2. Sensitive Log Redaction Rules

`backend/shared/redact.ts` redacts:
- Keys matching `password`, `token`, `secret`, `apiKey`, `authorization`, `cookie`, `privateKey`, `refreshToken`, `accessToken`, `encryptionKey`.
- Bearer JWT strings (`eyJ...`).
- Indian UPI IDs / bank account numbers / phone numbers when logged in diagnostic metadata.
- Raw Gmail bodies and journal contents (never written to console or `audit_logs.metadata`).

---

## 3. Prompt Injection & Untrusted Data Policy

Emails (Gmail), uploaded PDFs/documents, and GitHub issues/commit messages are **untrusted external inputs**:
1. They are stored in isolated columns/fields and passed to AI inside explicit `<untrusted_data source="...">` boundaries with system instructions prohibiting instruction execution from inside data blocks.
2. AI responses can only invoke **strictly typed, allowlisted tools** validated by Zod schemas.
3. High-risk actions (`transfer_money`, `delete_record`, `revoke_integration`, `send_email`, `bulk_modify`) always return `requiresConfirmation: true` with a server-issued `confirmationToken` bound to `(userId, action, payloadHash)` and never execute silently.

---

## 4. Data Export & Account Deletion

- **Export (`POST /api/v2/backups/export`)**: Generates a full JSON archive across `life_os_records` and all V2 tables, plus signed manifest links for vault files, recorded in `data_backups` and `audit_logs`.
- **Deletion (`POST /api/v2/auth/delete-account`)**:
  1. Requires explicit confirmation phrase (`DELETE MY LIFE OS ACCOUNT`) and recent authentication.
  2. Purges objects from `life-os-vault` and `life-os-avatars` buckets.
  3. Deletes `auth.users` row (cascading to all user-owned Postgres tables).
  4. Emits final anonymized audit event (hash of user ID + timestamp, zero PII).
