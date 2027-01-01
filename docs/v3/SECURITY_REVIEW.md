# Staging security review

Project: MY LIFE OS V2 Staging. RLS was left enabled. No service-role key is used by Android or the portal.

## Advisor findings

### Leaked password protection disabled
This is an Auth setting. It cannot be turned on from SQL without the Auth admin API and a service-role credential. It stays disabled until that setting is changed in the Supabase Auth configuration. Android and the portal still reject short passwords in the client, and Supabase still checks the stored password hash.

### 78 auth_rls_initplan warnings
Policies call `auth.uid()` and `life_os_private.is_allowed_owner(auth.uid())` per row. Rewriting every policy in one pass can change owner checks if a function argument is altered. `life_os_records` currently uses `((auth.uid() = user_id) AND life_os_private.is_allowed_owner(auth.uid()))`. That expression is correct for access. A later change can wrap the calls as `(select auth.uid())` after a policy-by-policy review.

### 49 unindexed foreign keys
These are performance findings, mostly on `user_id` columns. Adding 49 indexes at once increases write cost. Indexes should be added only for tables the portal or sync actually filters.

### RLS enabled, no policy
- `public.owner_allowlist`: no anon/authenticated grants. No policy means clients cannot read the allowlist. Leave locked.
- `public.app_access_policy`: same. Leave locked.
- `life_os_private.legacy_snapshots`: private schema, RLS on, no policies. Leave locked.

## Live checks

- Unauthenticated `life_os_records` read returns `[]`.
- Unauthenticated insert returns `42501`.
- Unauthenticated `is_allowed_owner` returns permission denied.
