import { createCipheriv, createECDH, createHmac, createPrivateKey, createSign, randomBytes } from 'node:crypto';
import type { PushDeliveryResult } from '@backend/modules/notifications/notificationsService';
import { ApiError } from '@backend/shared/errors';

export interface VapidConfig {
  publicKeyB64Url: string;
  privateKeyPemOrB64Url: string;
  subject: string;
}

export interface WebPushSubscriptionPayload {
  endpoint: string;
  keys?: {
    p256dh: string;
    auth: string;
  };
}

function hkdfExtractAndExpand(salt: Buffer, ikm: Buffer, info: Buffer, length: number): Buffer {
  const prk = createHmac('sha256', salt).update(ikm).digest();
  const t1 = createHmac('sha256', prk).update(Buffer.concat([info, Buffer.from([0x01])])).digest();
  return t1.subarray(0, length);
}

export class WebPushVapidProvider {
  constructor(
    private readonly config: VapidConfig,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public isConfigured(): boolean {
    return Boolean(this.config.publicKeyB64Url && this.config.privateKeyPemOrB64Url && this.config.subject);
  }

  public createVapidAuthHeader(endpoint: string, nowSec = Math.floor(Date.now() / 1000)): string {
    if (!this.isConfigured()) {
      throw new ApiError(503, 'INTERNAL_ERROR', 'Web Push VAPID credentials are not configured.');
    }
    const aud = new URL(endpoint).origin;
    const header = Buffer.from(JSON.stringify({ typ: 'JWT', alg: 'ES256' })).toString('base64url');
    const claims = Buffer.from(
      JSON.stringify({ aud, exp: nowSec + 12 * 3600, sub: this.config.subject }),
    ).toString('base64url');
    const signingInput = `${header}.${claims}`;

    const keyObj = this.config.privateKeyPemOrB64Url.includes('BEGIN')
      ? createPrivateKey(this.config.privateKeyPemOrB64Url.replace(/\\n/g, '\n'))
      : createPrivateKey({
          key: {
            kty: 'EC',
            crv: 'P-256',
            d: this.config.privateKeyPemOrB64Url,
            x: Buffer.from(this.config.publicKeyB64Url, 'base64url').subarray(1, 33).toString('base64url'),
            y: Buffer.from(this.config.publicKeyB64Url, 'base64url').subarray(33, 65).toString('base64url'),
          },
          format: 'jwk',
        });

    const signer = createSign('SHA256');
    signer.update(signingInput);
    signer.end();
    const jwtSig = signer.sign({ key: keyObj, dsaEncoding: 'ieee-p1363' }).toString('base64url');
    return `vapid t=${signingInput}.${jwtSig}, k=${this.config.publicKeyB64Url}`;
  }

  /**
   * Encrypts Web Push payload using RFC 8291 (aes128gcm) when subscription keys are provided.
   */
  public encryptPayload(plaintextJson: string, keys: { p256dh: string; auth: string }): Buffer {
    const clientPublic = Buffer.from(keys.p256dh, 'base64url');
    const authSecret = Buffer.from(keys.auth, 'base64url');
    const serverEcdh = createECDH('prime256v1');
    const serverPublic = serverEcdh.generateKeys();
    const sharedSecret = serverEcdh.computeSecret(clientPublic);

    const salt = randomBytes(16);
    const keyInfo = Buffer.concat([Buffer.from('WebPush: info\0', 'utf8'), clientPublic, serverPublic]);
    const ikm = hkdfExtractAndExpand(authSecret, sharedSecret, keyInfo, 32);

    const cek = hkdfExtractAndExpand(salt, ikm, Buffer.from('Content-Encoding: aes128gcm\0', 'utf8'), 16);
    const nonce = hkdfExtractAndExpand(salt, ikm, Buffer.from('Content-Encoding: nonce\0', 'utf8'), 12);

    const padded = Buffer.concat([Buffer.from(plaintextJson, 'utf8'), Buffer.from([0x02])]);
    const cipher = createCipheriv('aes-128-gcm', cek, nonce);
    const ciphertext = Buffer.concat([cipher.update(padded), cipher.final(), cipher.getAuthTag()]);

    const rs = Buffer.alloc(4);
    rs.writeUInt32BE(4096, 0);
    const header = Buffer.concat([salt, rs, Buffer.from([serverPublic.length]), serverPublic]);
    return Buffer.concat([header, ciphertext]);
  }

  public async sendNotification(
    subscription: WebPushSubscriptionPayload,
    payload: { title: string; body: string; deepLink: string },
  ): Promise<PushDeliveryResult> {
    if (!subscription.endpoint) {
      return { delivered: false, invalidToken: true, errorCode: 'MISSING_ENDPOINT' };
    }
    const authHeader = this.createVapidAuthHeader(subscription.endpoint);
    const jsonBody = JSON.stringify(payload);

    const headers: Record<string, string> = {
      Authorization: authHeader,
      TTL: '86400',
      Urgency: 'high',
    };

    let body: Uint8Array | string = jsonBody;
    if (subscription.keys?.p256dh && subscription.keys?.auth) {
      body = this.encryptPayload(jsonBody, subscription.keys);
      headers['Content-Encoding'] = 'aes128gcm';
      headers['Content-Type'] = 'application/octet-stream';
    } else {
      headers['Content-Type'] = 'application/json';
    }

    const res = await this.fetchImpl(subscription.endpoint, {
      method: 'POST',
      headers,
      body: body as BodyInit,
    });

    if (res.status === 201 || res.status === 200 || res.status === 202) {
      return {
        delivered: true,
        providerMessageId: res.headers.get('location') ?? `webpush:${Date.now()}`,
        providerStatus: `HTTP_${res.status}`,
      };
    }

    const invalidToken = res.status === 404 || res.status === 410;
    return {
      delivered: false,
      invalidToken,
      retryable: res.status === 429 || res.status >= 500,
      errorCode: `HTTP_${res.status}`,
      providerStatus: `HTTP_${res.status}`,
    };
  }
}
