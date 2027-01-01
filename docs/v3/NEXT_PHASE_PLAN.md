# AMAX next phase plan

Inspection date: 2027-01-01. Staging project: MY LIFE OS V2 Staging (`iojbotrxgvonymwefhtq`).

## What already exists

- Android V3.4.7 on `development/lifeos-v3-native` with Room, outbox, and staging email/password sync against `life_os_records`.
- Login currently lives under Settings → Cloud. App open still goes to onboarding or the dashboard.
- Session tokens are stored in Android Keystore via `SecretStore`. Refresh exists. Forgot-password and a first-screen gate do not.
- V2 web app is the Vite LIFE OS client. There is no separate Next.js management portal.
- Staging already has native domain tables (`transactions`, `work_days`, `financial_accounts`, and others) beside `life_os_records`. Domain `loans` is empty while EMI rows live in `life_os_records`.
- RLS is on for public tables. `life_os_records` policy is owner-only. `owner_allowlist` and `app_access_policy` have RLS, no client grants, and no policies, so clients cannot read them.

## Phase 1 — Authentication first

Modify: `LifeOsRoot`, `CloudSession`, `LifeOsViewModel`, Cloud/Settings screens, UI test harness.

Create: first-screen login, password visibility, forgot/reset password, auth loading and network errors, Settings account controls.

Keep: existing dashboard, Room data, and cloud sync after a valid session.

## Phase 2 — Database architecture

Do not rename or delete V2 tables. `life_os_records` stays the recoverable source until a V3 schema is verified.

Needed later: V3 tables with foreign keys, indexes, constraints, and migration versions, copied from current owner rows and checked against live counts and totals.

This phase starts with the comparison and migration plan. Cutover waits until that verification exists.

## Phase 3 — Security

Investigate each advisor finding before changing it.

- 78 `auth_rls_initplan` warnings: policy expressions call `auth.uid()` per row. A rewrite to `(select auth.uid())` is a performance change, not an access change, and should be done table by table.
- 49 unindexed foreign keys: add indexes only where the child table is queried by that key.
- 3 RLS-with-no-policy tables: leave locked. Adding client policies would expose allowlist or private snapshots.
- Leaked-password protection: Auth dashboard setting. Enable only through a supported Auth admin path. Do not put service-role keys in the APK or portal.

## Phase 4–6 — Portal, shared backend, V4 foundation

Create a Next.js portal that signs in the owner and reads/writes the same staging records through the user session. No service-role key in the browser.

Android and the portal share `life_os_records` until a verified V3 schema exists. Places, protection data, and local JARVIS history stay off the outbox.

V4 AI gets read APIs later, with no unrestricted access to local-only data.

## Phase 7 — Testing

Robolectric can cover the login gate, password visibility, and existing module flows. Live owner login, password-reset email, and Android-web round trips need the owner password and a phone. Those stay unclaimed until that evidence exists.
