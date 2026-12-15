# Life OS V2 · private rollout

Use this guide for the combined V2 app. The older backend handoff describes the standalone SQLite prototype. The phone client uses Supabase Auth, Postgres, the api-v2 and cron-dispatcher functions and the service worker. The Node server is a local test harness.

## Before migration

1. Keep the existing V1 deployment available. Export a backup on each device, wait for pending changes to sync and take a database backup. A Vercel rollback alone cannot reverse a database migration.
2. Start with a separate Supabase staging project using synthetic data and a confirmed owner account. Check that its auth.sessions table exposes id, user_id and not_after to the trusted database owner. Review any existing public tables for naming conflicts before migrations.
3. Use migrations 0001–0010 in order on the isolated project. Never expose a partially migrated database. Migration 0009 closes access until a confirmed owner UID is provisioned. Migration 0010 includes a sign-out trigger on auth.sessions. Verify sign-out and user deletion on the target Supabase version. Do not run the old V1 setup SQL afterward. It replaces the owner policy.
4. Confirm the correct user UUID in Supabase Authentication. Run the following **only from the trusted SQL editor**, replacing the placeholder once. The script rejects a missing or unconfirmed account. Check that the allowlist has only your intended active owner. If there are multiple pre-existing accounts, investigate before proceeding.

```sql
begin;
do $setup$
declare
  owner_id uuid := '<confirmed-owner-uuid>';
  result jsonb;
begin
  if exists (select from public.owner_allowlist where is_active and user_id is distinct from owner_id)
    then raise exception 'Unexpected owner. Stop and review the allowlist.'; end if;
  insert into public.owner_allowlist(email,user_id,is_active)
    select lower(email),id,true from auth.users where id=owner_id and email_confirmed_at is not null
    on conflict(email) do update set user_id=excluded.user_id,is_active=true;
  if not found then raise exception 'No confirmed owner'; end if;
  perform public.migrate_v1_life_os_records(owner_id);
  result:=public.verify_v1_v2_reconciliation(owner_id);
  if (result->>'transactionsCountMatch')::boolean is not true
    or (result->>'transactionsMinorSumMatch')::boolean is not true
    then raise exception 'Reconciliation failed. Review missing accounts and transactions.'; end if;
end $setup$;
commit;
```

Check tasks, budgets, account balances, historical salary and deleted entries as well. The bridge covers five domains. Other personal records remain in life_os_records. Retain a full database and Storage backup outside the application.

## Configure each environment

| Where | Required setup |
| --- | --- |
| Supabase Auth | Confirm the owner by email. For this private app, disable public signups once provisioned. Review allowed redirects. Configure passkeys with the stable HTTPS domain and its relying party ID. Confirm password access before registering a passkey. |
| Vercel frontend | Set VITE_SUPABASE_URL and VITE_SUPABASE_ANON_KEY to the project URL and public browser key. Set VITE_WEB_PUSH_VAPID_PUBLIC_KEY to the public key from one VAPID pair. Rebuild after changes. Never put server secrets in VITE variables. |
| Edge Function secrets | Set INTERNAL_CRON_SECRET to a strong random value. Set WEB_PUSH_VAPID_PUBLIC_KEY, WEB_PUSH_VAPID_PRIVATE_KEY (base64url), WEB_PUSH_SUBJECT (a valid mailto address). Generate the pair privately, for example with the web-push CLI. Keep the private key server-side. |
| Optional AI | Set GEMINI_API_KEY or OPENAI_API_KEY as an Edge Function secret. Local tasks and expense capture do not need an AI key. Review pricing before enabling paid calls. The ₹1,500 default is an estimate using assumed rates. Configure provider-side limits and alerts separately. |
| Functions | Deploy api-v2 and cron-dispatcher with gateway JWT verification enabled. Use a gateway-compatible signed JWT for scheduled requests. Supabase provides the function runtime URL and internal API keys. Do not deploy the test harness. |
| Supabase Vault | Set life_os_api_url to the project base URL without a trailing slash, life_os_gateway_jwt to a gateway-compatible low-privilege JWT, and life_os_cron_secret to the same value as INTERNAL_CRON_SECRET. Enable pg_cron and pg_net. Apply supabase/seed_cron.sql once. Rotate the JWT before expiry. Check the function logs for HTTP success. |

Keep passwords and provider keys in the respective dashboards. Do not send keys in a chat or commit them.

## Verify the phone

1. Use the same stable HTTPS origin on phone and desktop. Chrome site storage and passkeys are tied to the origin. Open Settings → Devices & security, verify both sessions and test revocation with a second test device. Your device chooses face, fingerprint or PIN. The app does not store biometric templates. Local IndexedDB is not independently encrypted, so use a locked personal device.
2. Swipe left on Home or tap the orbit icon. Test “₹150 fuel”, “task revise maths”, “create project electronics” and “start 25 minute focus”. Review changes before saving. The microphone uses the browser's dictation service. General questions use the selected cloud provider only after enabling Cloud AI in the chat.
3. Enable Phone notifications in Settings, grant Android and Chrome permissions and use Send test. Check with the screen off and test pause, reset and resume. Allow for one-minute polling, network delays and Vivo battery restrictions. A provider accepting a push cannot guarantee lock-screen delivery.
4. At work choose Settings → Work location → Use my location & enable. This shares a single workplace with your private account. The browser compares GPS readings locally and sends attendance events. The Maps link opens Google Maps only when tapped. No paid Maps key is required. Browser monitoring needs the app open and visible. Verify the 150 m radius and an overnight shift before relying on salary. Review missed events manually in Work. Closed-app geofencing requires a native Android implementation.
5. Test offline edits, cross-device changes and backup restoration in staging. Check two ₹150 payments total ₹300 on both devices. Review any unresolved notification or provider errors before production rollout. Use a maintenance window with a verified restore plan for the production project.

## Repeatable checks

Run npm ci, npm test and npm run build at the repository root. Under backend, run npm ci and npm run verify on Node 24. Run deno check on the Edge entrypoints and deno test --allow-env=ECE_KEYLOG,NODE_DEBUG,DEBUG,NODE_ENV,NO_COLOR --no-config --node-modules-dir=none supabase/tests/edge_test.ts. The live integration suite requires LIFE_OS_RUN_LOCAL_TESTS=1 and the URL and keys of a disposable local Supabase instance. Never use production credentials there.
