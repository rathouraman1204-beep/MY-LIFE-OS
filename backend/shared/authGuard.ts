import { signHmacSha256, sha256Hex, verifyHmacSha256 } from './crypto';
import { ApiError } from './errors';

export interface AuthContext {
  userId: string;
  email: string;
  sessionId?: string;
  deviceId?: string;
  role: 'owner' | 'user';
}

export interface AccessPolicyConfig {
  mode: 'single_owner' | 'multi_user';
  allowedEmails: string[];
  allowedUserIds: string[];
  revokedSessionIds: Set<string>;
}

export function assertAuthorized(
  ctx: AuthContext | null | undefined,
  policy: AccessPolicyConfig,
): AuthContext {
  if (!ctx || !ctx.userId) {
    throw new ApiError(401, 'UNAUTHORIZED', 'Authentication is required.');
  }
  if (ctx.sessionId && policy.revokedSessionIds.has(ctx.sessionId)) {
    throw new ApiError(401, 'UNAUTHORIZED', 'Session has been revoked.');
  }
  if (policy.mode === 'single_owner') {
    const hasAllowlist = policy.allowedEmails.length > 0 || policy.allowedUserIds.length > 0;
    if (hasAllowlist) {
      const emailOk = policy.allowedEmails.some((e) => e.toLowerCase() === ctx.email.toLowerCase());
      const idOk = policy.allowedUserIds.includes(ctx.userId);
      if (!emailOk && !idOk) {
        throw new ApiError(
          403,
          'OWNER_ACCESS_RESTRICTED',
          'Access restricted to configured application owner.',
        );
      }
    }
  }
  return ctx;
}

export function assertRecordOwnership(recordUserId: string, actorUserId: string): void {
  if (recordUserId !== actorUserId) {
    throw new ApiError(403, 'FORBIDDEN', 'You do not have permission to access this resource.');
  }
}

export function createConfirmationToken(
  userId: string,
  action: string,
  payload: unknown,
  secret: string,
  expiresAtMs = Date.now() + 5 * 60_000,
): string {
  const payloadHash = sha256Hex(JSON.stringify(payload));
  const body = `${userId}|${action}|${payloadHash}|${expiresAtMs}`;
  const sig = signHmacSha256(body, secret);
  return Buffer.from(`${body}|${sig}`, 'utf8').toString('base64url');
}

export function verifyConfirmationToken(
  token: string,
  userId: string,
  action: string,
  payload: unknown,
  secret: string,
  nowMs = Date.now(),
): boolean {
  try {
    const decoded = Buffer.from(token, 'base64url').toString('utf8');
    const parts = decoded.split('|');
    if (parts.length !== 5) return false;
    const [tUser, tAction, tHash, tExpStr, tSig] = parts as [string, string, string, string, string];
    if (tUser !== userId || tAction !== action) return false;
    if (Number(tExpStr) < nowMs) return false;
    if (tHash !== sha256Hex(JSON.stringify(payload))) return false;
    const body = `${tUser}|${tAction}|${tHash}|${tExpStr}`;
    return verifyHmacSha256(body, secret, `sha256=${tSig}`);
  } catch {
    return false;
  }
}
