# LIFE OS V2.0 — Offline-First Synchronization Engine

## 1. Compatibility with Existing Dexie.js Architecture

The existing frontend (`src/db/database.ts`, `src/sync/syncEngine.ts`) uses:
- Local `Dexie` (`IndexedDB`) with 20 synced entity tables + `syncOutbox` (`id = "${tableName}:${recordId}"`, `op: 'upsert' | 'delete'`).
- Remote `public.life_os_records` table keyed by `(user_id, table_name, record_id)`.
- Exclusion of `isDemo === true` records from cloud sync.

V2 preserves **100% compatibility** with `life_os_records` while solving V1's three major sync gaps:
1. **Clock-skew vulnerability**: V1 pulled with `gte('updated_at', sinceIso)` using client timestamps. V2 adds a Postgres server-assigned monotonic `server_seq` cursor (`BIGINT GENERATED ALWAYS AS IDENTITY`) so no changes are missed even if a phone's clock lags behind a laptop.
2. **Silent overwrite of sensitive records**: V1 always used Last-Write-Wins (`remoteMs > localMs`). V2 enforces **Conflict Detection (`needs_review`)** for sensitive tables (`transactions`, `workDays`, `loans`, `loanPayments`, `attendance_events`) when both local and remote changed since the last synced version (`baseVersion !== serverVersion` and payloads differ).
3. **Missing idempotency & retry metadata**: V2 supports per-mutation `idempotencyKey`, `deviceId`, `baseVersion`, and structured exponential backoff guidance (`retryAfterMs`).

---

## 2. V2 Sync Endpoints

| Endpoint | Method | Purpose |
| :--- | :--- | :--- |
| `/api/v2/sync/push` | `POST` | Upload batched outbox mutations with idempotency keys & optimistic version checks |
| `/api/v2/sync/pull` | `POST` | Pull incremental changes strictly after `cursorSeq` (`server_seq`), paginated (`limit`, `hasMore`) |
| `/api/v2/sync/status` | `GET` | Return server cursor, unresolved conflict count, device last-seen state, and record checksums |
| `/api/v2/sync/conflicts` | `GET` | List unresolved `sync_conflicts` requiring user decision |
| `/api/v2/sync/conflicts/:id/resolve` | `POST` | Resolve a conflict (`keep_local`, `keep_remote`, or `merge`) |

---

## 3. Conflict Resolution Matrix

| Table / Domain | Conflict Policy | Behaviour on Concurrent Edit |
| :--- | :--- | :--- |
| `transactions`, `accounts`, `loans`, `loanPayments`, `workDays`, `attendance_events` | **`manual_review`** | Server stores incoming payload in `sync_conflicts` (`status = 'pending'`) and keeps current server state intact until user chooses `keep_local`, `keep_remote`, or `merge`. |
| `preferences`, `workSettings`, `budgets`, `savingsGoals`, `habits`, `tasks`, `projects`, `goals`, `subjects`, `learningNodes`, `codingItems`, `journalEntries`, `habitLogs`, `studySessions`, `savingsContributions` | **`lww_server_tiebreak`** | Newer `clientUpdatedAt` wins (clamped against excessive future clock drift `> +5 minutes`); exact timestamp ties break deterministically by `deviceId` / server arrival order. |
| Deletions | **Tombstone (`deleted_at`)** | Delete wins if `deleted_at >= local.updatedAt`; tombstones retained for 90 days before compaction so offline devices don't resurrect deleted items. |

---

## 4. Clock Skew Handling

- Client timestamps (`clientUpdatedAt`) that are more than **5 minutes in the future** relative to server UTC are clamped to `serverNow` for ordering, while preserving the original `clientUpdatedAt` in audit metadata.
- Incremental pull **never** filters by `clientUpdatedAt`; it filters strictly by `server_seq > cursorSeq`.
- On first login on a new device (`cursorSeq = 0`), client paginates `/api/v2/sync/pull` with `limit: 200` until `hasMore === false`.

---

## 5. Retry, Backoff & Recovery

- Clients should retry transient `429` / `5xx` / network errors with exponential backoff + jitter: `min(60_000, 1000 * 2^attempt) + random(0..500) ms`.
- Every mutation batch item carries `idempotencyKey`; repeating a timed-out `POST /api/v2/sync/push` returns the cached acknowledgment (`alreadyApplied: true`) without duplicating financial transactions or attendance events.
- `GET /api/v2/sync/status` exposes `tableCounts` and `financeChecksum` (sum of non-deleted transaction `amountMinor` by type) so the client can run periodic integrity verification.
