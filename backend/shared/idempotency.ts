import { sha256Hex } from './crypto';
import { ApiError } from './errors';

interface StoredIdempotency {
  requestHash: string;
  status: number;
  body: unknown;
  expiresAtMs: number;
}

export class IdempotencyStore {
  private readonly records = new Map<string, StoredIdempotency>();

  async execute<T>(
    userId: string,
    scope: string,
    key: string | undefined,
    payload: unknown,
    handler: () => Promise<{ status: number; body: T }>,
    nowMs = Date.now(),
  ): Promise<{ status: number; body: T; replayed: boolean }> {
    if (!key) {
      const res = await handler();
      return { ...res, replayed: false };
    }

    const mapKey = `${userId}:${scope}:${key}`;
    const requestHash = sha256Hex(JSON.stringify(payload ?? null));
    const existing = this.records.get(mapKey);
    if (existing && existing.expiresAtMs > nowMs) {
      if (existing.requestHash !== requestHash) {
        throw new ApiError(
          409,
          'CONFLICT',
          'Idempotency-Key already used with a different request payload.',
        );
      }
      return { status: existing.status, body: existing.body as T, replayed: true };
    }

    const fresh = await handler();
    this.records.set(mapKey, {
      requestHash,
      status: fresh.status,
      body: fresh.body,
      expiresAtMs: nowMs + 24 * 60 * 60 * 1000,
    });
    return { ...fresh, replayed: false };
  }
}
