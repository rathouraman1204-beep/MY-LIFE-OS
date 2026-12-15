> Historical backend handoff. Use the [combined V2 rollout guide](./V2-ROLLOUT.md) for current configuration, security and verification.

# LIFE OS V2.0 — API Reference

**Base URL:** `${SUPABASE_URL}/functions/v1/api-v2`\
**Contract Sources:**
- OpenAPI 3.1 Specification: `contracts/openapi.yaml`
- TypeScript SDK: `contracts/api-client/LifeOsV2Client.ts`
- Zod Schemas: `contracts/schemas/index.ts`

## Standard Request Headers
- `Authorization: Bearer <supabase_access_token>` (required on all endpoints except `/health` and OAuth callbacks/webhooks)
- `Content-Type: application/json`
- `X-Device-Id: <device_uuid>` (recommended for sync, attendance, and device session correlation)
- `Idempotency-Key: <uuid>` (required/recommended on mutations: `/sync/push`, `/finance/transactions`, `/work/geofence/events`, `/ai/commands`, `/voice/command`)

## Standard Error Envelope
```json
{
  "ok": false,
  "error": {
    "code": "VALIDATION_ERROR",
    "message": "Amount must be greater than zero",
    "details": { "field": "amountMinor" },
    "requestId": "req_01J..."
  }
}
```

## Endpoint Groups Mapped

| Logical Group | Edge / SDK Mapping | Auth | Rate Limit |
| :--- | :--- | :---: | :---: |
| `GET /api/v2/health` | `GET /functions/v1/api-v2/health` | Public | 60/min |
| `/api/v2/auth/*` | Supabase Auth SDK + `/api/v2/auth/{bootstrap,sessions,logout,logout-all,delete-account}` | Bearer JWT | 20/min |
| `/api/v2/profile`, `/api/v2/devices`, `/api/v2/preferences` | Edge `api-v2` + RLS PostgREST | Bearer JWT | 60/min |
| `/api/v2/sync/{push,pull,status,conflicts}` | Edge `api-v2/sync/*` | Bearer JWT | 120/min |
| `/api/v2/dashboard`, `/api/v2/briefing` | Edge `api-v2/dashboard`, `api-v2/briefing` | Bearer JWT | 60/min |
| `/api/v2/finance/{accounts,transactions,budgets,savings,loans,subscriptions,reports}` | Edge `api-v2/finance/*` + RLS PostgREST | Bearer JWT | 120/min |
| `/api/v2/work/{attendance,shifts,leave,salary,geofence}` | Edge `api-v2/work/*` | Bearer JWT | 60/min |
| `/api/v2/study/{subjects,sessions,targets,revisions}` | Edge `api-v2/study/*` + RLS PostgREST | Bearer JWT | 60/min |
| `/api/v2/{projects,coding,tasks,habits,goals,journal,care,vehicles}` | Edge `api-v2/{domain}` + RLS PostgREST | Bearer JWT | 60/min |
| `/api/v2/notifications/*`, `/api/v2/reminders` | Edge `api-v2/notifications/*`, `api-v2/reminders` | Bearer JWT | 60/min |
| `/api/v2/ai/{chat,commands,memory,usage,budget}` | Edge `api-v2/ai/*` | Bearer JWT | 30/min |
| `/api/v2/voice` | Edge `api-v2/voice/*` | Bearer JWT | 30/min |
| `/api/v2/files`, `/api/v2/search` | Edge `api-v2/files/*` (signed URLs), `api-v2/search` | Bearer JWT | 60/min |
| `/api/v2/integrations/{google,gmail,github,n8n}` | Edge `api-v2/integrations/*` + `webhook-github` + `webhook-n8n` | JWT / HMAC | 30/min |
| `/api/v2/{automations,insights,reviews,backups}` | Edge `api-v2/{automations,insights,reviews,backups}` | Bearer JWT | 30/min |

See `contracts/openapi.yaml` and `contracts/examples/` for exact schemas, validation rules, error codes, pagination, and payloads.
