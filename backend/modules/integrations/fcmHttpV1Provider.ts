import { createSign } from 'node:crypto';
import type { PushDeliveryResult } from '@backend/modules/notifications/notificationsService';
import { ApiError } from '@backend/shared/errors';

export interface FcmConfig {
  projectId: string;
  clientEmail: string;
  privateKeyPem: string;
}

export class FcmHttpV1Provider {
  private cachedAccessToken: string | null = null;
  private tokenExpiresAtMs = 0;

  constructor(
    private readonly config: FcmConfig,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public isConfigured(): boolean {
    return Boolean(this.config.projectId && this.config.clientEmail && this.config.privateKeyPem.includes('BEGIN'));
  }

  private createServiceAccountJwt(nowSec = Math.floor(Date.now() / 1000)): string {
    const header = Buffer.from(JSON.stringify({ alg: 'RS256', typ: 'JWT' })).toString('base64url');
    const claims = Buffer.from(
      JSON.stringify({
        iss: this.config.clientEmail,
        scope: 'https://www.googleapis.com/auth/firebase.messaging',
        aud: 'https://oauth2.googleapis.com/token',
        iat: nowSec,
        exp: nowSec + 3600,
      }),
    ).toString('base64url');

    const signingInput = `${header}.${claims}`;
    const normalizedPem = this.config.privateKeyPem.replace(/\\n/g, '\n');
    const signer = createSign('RSA-SHA256');
    signer.update(signingInput);
    signer.end();
    const signature = signer.sign(normalizedPem).toString('base64url');
    return `${signingInput}.${signature}`;
  }

  public async getAccessToken(nowMs = Date.now()): Promise<string> {
    if (this.cachedAccessToken && this.tokenExpiresAtMs > nowMs + 60_000) {
      return this.cachedAccessToken;
    }
    if (!this.isConfigured()) {
      throw new ApiError(503, 'INTERNAL_ERROR', 'FCM HTTP v1 credentials are not configured.');
    }

    const assertion = this.createServiceAccountJwt(Math.floor(nowMs / 1000));
    const res = await this.fetchImpl('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
        assertion,
      }),
    });

    const data = (await res.json()) as { access_token?: string; expires_in?: number; error_description?: string };
    if (!res.ok || !data.access_token) {
      throw new ApiError(502, 'INTERNAL_ERROR', `FCM OAuth token exchange failed: ${data.error_description ?? res.status}`);
    }

    this.cachedAccessToken = data.access_token;
    this.tokenExpiresAtMs = nowMs + Number(data.expires_in ?? 3600) * 1000;
    return data.access_token;
  }

  public async sendMessage(
    fcmToken: string,
    title: string,
    body: string,
    deepLink: string,
  ): Promise<PushDeliveryResult> {
    const accessToken = await this.getAccessToken();
    const url = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(this.config.projectId)}/messages:send`;

    const res = await this.fetchImpl(url, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${accessToken}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        message: {
          token: fcmToken,
          notification: { title, body },
          data: { deepLink },
          android: {
            priority: 'HIGH',
            notification: {
              channel_id: 'daily_reminders_v1',
              click_action: 'LIFE_OS_OPEN_ROUTE',
            },
          },
        },
      }),
    });

    const payload = (await res.json().catch(() => ({}))) as {
      name?: string;
      error?: { status?: string; message?: string; details?: Array<{ errorCode?: string }> };
    };

    if (res.ok && payload.name) {
      return {
        delivered: true,
        providerMessageId: payload.name,
        providerStatus: 'accepted',
      };
    }

    const detailCode = payload.error?.details?.find((d) => d.errorCode)?.errorCode;
    const errCode = detailCode ?? payload.error?.status ?? `HTTP_${res.status}`;
    const invalidToken =
      res.status === 404 ||
      res.status === 410 ||
      errCode === 'UNREGISTERED' ||
      errCode === 'INVALID_ARGUMENT';

    return {
      delivered: false,
      invalidToken,
      retryable: res.status === 429 || res.status >= 500,
      errorCode: errCode,
      providerStatus: payload.error?.message ?? `HTTP_${res.status}`,
    };
  }
}
