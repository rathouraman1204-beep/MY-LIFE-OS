import type {
  SyncConflictDto,
  SyncPullResponseDto,
  SyncPushResponseDto,
  SyncPushResultItemDto,
  SyncedTableName,
} from '@contracts/types';
import { conflictResolveSchema, syncPullSchema, syncPushSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { IdempotencyStore } from '@backend/shared/idempotency';
import { BackendStore, type SyncRecordRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

const MANUAL_CONFLICT_TABLES = new Set<SyncedTableName>([
  'transactions',
  'accounts',
  'loans',
  'loanPayments',
  'workDays',
]);

const MAX_FUTURE_SKEW_MS = 5 * 60 * 1000;

export class SyncService {
  private readonly auth: AuthService;
  private readonly idempotency = new IdempotencyStore();

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  private clampClientTimestamp(clientIso: string, serverNowMs: number): string {
    const parsed = Date.parse(clientIso);
    if (!Number.isFinite(parsed)) return new Date(serverNowMs).toISOString();
    if (parsed > serverNowMs + MAX_FUTURE_SKEW_MS) {
      return new Date(serverNowMs).toISOString();
    }
    return new Date(parsed).toISOString();
  }

  public async push(ctx: AuthContext, input: unknown, nowMs = Date.now()): Promise<SyncPushResponseDto> {
    const authed = this.auth.authorize(ctx);
    const parsed = syncPushSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid sync push payload.', {
        issues: parsed.error.issues,
      });
    }

    const { deviceId, mutations } = parsed.data;
    const results: SyncPushResultItemDto[] = [];

    for (const mut of mutations) {
      const exec = await this.idempotency.execute<SyncPushResultItemDto>(
        authed.userId,
        `sync:${mut.tableName}:${mut.recordId}`,
        mut.idempotencyKey,
        { op: mut.op, payload: mut.payload, clientUpdatedAt: mut.clientUpdatedAt },
        async () => {
          const key = `${authed.userId}:${mut.tableName}:${mut.recordId}`;
          const existing = this.store.syncRecords.get(key);
          const effectiveUpdatedAt = this.clampClientTimestamp(mut.clientUpdatedAt, nowMs);

          // Conflict check for concurrent edits
          if (existing) {
            const versionMismatch =
              mut.baseVersion !== undefined && mut.baseVersion !== existing.version;
            const incomingPayload = mut.payload ?? { id: mut.recordId };
            const payloadsDiffer =
              JSON.stringify(existing.payload) !== JSON.stringify(incomingPayload);

            if (
              versionMismatch &&
              payloadsDiffer &&
              MANUAL_CONFLICT_TABLES.has(mut.tableName)
            ) {
              const conflictId = crypto.randomUUID();
              this.store.syncConflicts.set(conflictId, {
                id: conflictId,
                userId: authed.userId,
                tableName: mut.tableName,
                recordId: mut.recordId,
                baseVersion: mut.baseVersion,
                serverVersion: existing.version,
                localPayload: incomingPayload,
                remotePayload: existing.payload,
                conflictReason: `Concurrent edit on ${mut.tableName}:${mut.recordId} (base v${mut.baseVersion} vs server v${existing.version})`,
                status: 'pending',
                createdAt: new Date(nowMs).toISOString(),
              });
              return {
                status: 200,
                body: {
                  tableName: mut.tableName,
                  recordId: mut.recordId,
                  status: 'conflict_needs_review',
                  serverVersion: existing.version,
                  serverSeq: existing.serverSeq,
                  conflictId,
                  reason: 'Manual conflict review required to prevent silent overwrite.',
                } satisfies SyncPushResultItemDto,
              };
            }

            // LWW check for non-manual tables or when baseVersion wasn't tracked (V1 compat)
            const remoteMs = Date.parse(existing.updatedAt) || 0;
            const incomingMs = Date.parse(effectiveUpdatedAt) || 0;
            if (mut.baseVersion === undefined && incomingMs < remoteMs) {
              return {
                status: 200,
                body: {
                  tableName: mut.tableName,
                  recordId: mut.recordId,
                  status: 'skipped_stale',
                  serverVersion: existing.version,
                  serverSeq: existing.serverSeq,
                  reason: 'Server record has a newer timestamp.',
                } satisfies SyncPushResultItemDto,
              };
            }
          }

          const nextVersion = (existing?.version ?? 0) + 1;
          const nextSeq = this.store.nextSeq();
          const row: SyncRecordRow = {
            userId: authed.userId,
            tableName: mut.tableName,
            recordId: mut.recordId,
            payload: mut.payload ?? { id: mut.recordId },
            version: nextVersion,
            serverSeq: nextSeq,
            deviceId,
            idempotencyKey: mut.idempotencyKey,
            updatedAt: effectiveUpdatedAt,
            deletedAt: mut.op === 'delete' ? effectiveUpdatedAt : null,
          };
          this.store.syncRecords.set(key, row);

          return {
            status: 200,
            body: {
              tableName: mut.tableName,
              recordId: mut.recordId,
              status: 'applied',
              serverVersion: nextVersion,
              serverSeq: nextSeq,
            } satisfies SyncPushResultItemDto,
          };
        },
        nowMs,
      );
      results.push(exec.body);
    }

    const latestServerSeq = this.getLatestSeqForUser(authed.userId);
    this.store.syncCursors.set(`${authed.userId}:${deviceId}`, latestServerSeq);

    return {
      results,
      latestServerSeq,
      pendingConflictsCount: this.listConflicts(ctx).length,
    };
  }

  public pull(ctx: AuthContext, input: unknown, nowMs = Date.now()): SyncPullResponseDto {
    const authed = this.auth.authorize(ctx);
    const parsed = syncPullSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid sync pull payload.', {
        issues: parsed.error.issues,
      });
    }
    const { deviceId, cursorSeq, limit } = parsed.data;

    const matching = Array.from(this.store.syncRecords.values())
      .filter((r) => r.userId === authed.userId && r.serverSeq > cursorSeq)
      .sort((a, b) => a.serverSeq - b.serverSeq);

    const slice = matching.slice(0, limit);
    const hasMore = matching.length > limit;
    const nextCursorSeq = slice.length > 0 ? slice[slice.length - 1]!.serverSeq : cursorSeq;

    this.store.syncCursors.set(`${authed.userId}:${deviceId}`, nextCursorSeq);

    return {
      records: slice.map((r) => ({
        tableName: r.tableName,
        recordId: r.recordId,
        payload: r.payload,
        version: r.version,
        serverSeq: r.serverSeq,
        updatedAt: r.updatedAt,
        deletedAt: r.deletedAt,
      })),
      nextCursorSeq,
      hasMore,
      serverTime: new Date(nowMs).toISOString(),
    };
  }

  public listConflicts(ctx: AuthContext): SyncConflictDto[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.syncConflicts.values())
      .filter((c) => c.userId === authed.userId && c.status === 'pending')
      .map(({ userId: _u, ...rest }) => rest);
  }

  public resolveConflict(
    ctx: AuthContext,
    conflictId: string,
    input: unknown,
  ): { conflictId: string; status: 'resolved'; appliedVersion: number } {
    const authed = this.auth.authorize(ctx);
    const parsed = conflictResolveSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid conflict resolution payload.');
    }
    const conflict = this.store.syncConflicts.get(conflictId);
    if (!conflict || conflict.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Sync conflict not found.');
    }
    if (conflict.status !== 'pending') {
      throw new ApiError(409, 'CONFLICT', 'Sync conflict has already been resolved.');
    }

    const key = `${authed.userId}:${conflict.tableName}:${conflict.recordId}`;
    const existing = this.store.syncRecords.get(key);
    let chosenPayload = conflict.remotePayload;
    if (parsed.data.resolution === 'keep_local') {
      chosenPayload = conflict.localPayload;
    } else if (parsed.data.resolution === 'merge') {
      if (!parsed.data.mergedPayload) {
        throw new ApiError(400, 'VALIDATION_ERROR', 'mergedPayload is required for merge resolution.');
      }
      chosenPayload = parsed.data.mergedPayload;
    }

    const nextVersion = (existing?.version ?? conflict.serverVersion) + 1;
    const now = new Date().toISOString();
    this.store.syncRecords.set(key, {
      userId: authed.userId,
      tableName: conflict.tableName,
      recordId: conflict.recordId,
      payload: chosenPayload,
      version: nextVersion,
      serverSeq: this.store.nextSeq(),
      updatedAt: now,
      deletedAt: null,
    });

    conflict.status = 'resolved';
    return { conflictId, status: 'resolved', appliedVersion: nextVersion };
  }

  public getStatus(ctx: AuthContext, deviceId?: string): {
    latestServerSeq: number;
    deviceCursorSeq: number;
    pendingConflictsCount: number;
    totalActiveRecords: number;
  } {
    const authed = this.auth.authorize(ctx);
    const latestServerSeq = this.getLatestSeqForUser(authed.userId);
    const deviceCursorSeq = deviceId
      ? (this.store.syncCursors.get(`${authed.userId}:${deviceId}`) ?? 0)
      : latestServerSeq;
    const active = Array.from(this.store.syncRecords.values()).filter(
      (r) => r.userId === authed.userId && !r.deletedAt,
    );
    return {
      latestServerSeq,
      deviceCursorSeq,
      pendingConflictsCount: this.listConflicts(ctx).length,
      totalActiveRecords: active.length,
    };
  }

  private getLatestSeqForUser(userId: string): number {
    let maxSeq = 0;
    for (const r of this.store.syncRecords.values()) {
      if (r.userId === userId && r.serverSeq > maxSeq) maxSeq = r.serverSeq;
    }
    return maxSeq;
  }
}
