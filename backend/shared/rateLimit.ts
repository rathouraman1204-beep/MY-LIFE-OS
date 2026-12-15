import { ApiError } from './errors';

interface BucketEntry {
  timestamps: number[];
}

export class SlidingWindowRateLimiter {
  private readonly store = new Map<string, BucketEntry>();

  check(key: string, maxRequests: number, windowMs: number, nowMs = Date.now()): void {
    const cutoff = nowMs - windowMs;
    const entry = this.store.get(key) ?? { timestamps: [] };
    entry.timestamps = entry.timestamps.filter((t) => t > cutoff);
    if (entry.timestamps.length >= maxRequests) {
      const oldest = entry.timestamps[0] ?? nowMs;
      const retryAfterSeconds = Math.max(1, Math.ceil((oldest + windowMs - nowMs) / 1000));
      throw new ApiError(429, 'RATE_LIMITED', 'Too many requests. Please slow down.', {
        retryAfterSeconds,
      });
    }
    entry.timestamps.push(nowMs);
    this.store.set(key, entry);
  }
}
