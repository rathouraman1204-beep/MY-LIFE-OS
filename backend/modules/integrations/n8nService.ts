import { signHmacSha256, verifyHmacSha256 } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';

export class N8nIntegrationService {
  constructor(private readonly secret: string) {}

  public signOutboundPayload(payload: Record<string, unknown>, timestampSec = Math.floor(Date.now() / 1000)): {
    body: string;
    headers: Record<string, string>;
  } {
    const body = JSON.stringify(payload);
    const sig = signHmacSha256(`${timestampSec}.${body}`, this.secret);
    return {
      body,
      headers: {
        'Content-Type': 'application/json',
        'X-LifeOS-Timestamp': String(timestampSec),
        'X-LifeOS-Signature': `sha256=${sig}`,
      },
    };
  }

  public verifyInboundWebhook(
    rawBody: string,
    timestampHeader: string | undefined,
    signatureHeader: string | undefined,
    nowSec = Math.floor(Date.now() / 1000),
  ): Record<string, unknown> {
    const ts = Number(timestampHeader ?? 0);
    if (!Number.isFinite(ts) || Math.abs(nowSec - ts) > 300) {
      throw new ApiError(401, 'INVALID_WEBHOOK_SIGNATURE', 'Webhook timestamp expired or missing.');
    }
    if (!verifyHmacSha256(`${ts}.${rawBody}`, this.secret, signatureHeader)) {
      throw new ApiError(401, 'INVALID_WEBHOOK_SIGNATURE', 'Invalid n8n webhook signature.');
    }
    return JSON.parse(rawBody) as Record<string, unknown>;
  }
}
