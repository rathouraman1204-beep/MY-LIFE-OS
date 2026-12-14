import { createCipheriv, createDecipheriv, createHash, createHmac, randomBytes, timingSafeEqual } from 'node:crypto';
import { ApiError } from './errors';

function deriveAesKey(secretHexOrText: string): Buffer {
  if (/^[0-9a-fA-F]{64}$/.test(secretHexOrText)) {
    return Buffer.from(secretHexOrText, 'hex');
  }
  return createHash('sha256').update(secretHexOrText, 'utf8').digest();
}

export function sha256Hex(value: string | Buffer): string {
  return createHash('sha256').update(value).digest('hex');
}

export function encryptSecret(plaintext: string, masterKey: string): string {
  if (!masterKey) throw new ApiError(500, 'INTERNAL_ERROR', 'Encryption key not configured.');
  const key = deriveAesKey(masterKey);
  const iv = randomBytes(12);
  const cipher = createCipheriv('aes-256-gcm', key, iv);
  const encrypted = Buffer.concat([cipher.update(plaintext, 'utf8'), cipher.final()]);
  const tag = cipher.getAuthTag();
  return `${iv.toString('base64url')}.${tag.toString('base64url')}.${encrypted.toString('base64url')}`;
}

export function decryptSecret(ciphertext: string, masterKey: string): string {
  if (!masterKey) throw new ApiError(500, 'INTERNAL_ERROR', 'Encryption key not configured.');
  const parts = ciphertext.split('.');
  if (parts.length !== 3) throw new ApiError(400, 'VALIDATION_ERROR', 'Malformed encrypted token.');
  const [ivB64, tagB64, dataB64] = parts as [string, string, string];
  const key = deriveAesKey(masterKey);
  const decipher = createDecipheriv('aes-256-gcm', key, Buffer.from(ivB64, 'base64url'));
  decipher.setAuthTag(Buffer.from(tagB64, 'base64url'));
  const plain = Buffer.concat([
    decipher.update(Buffer.from(dataB64, 'base64url')),
    decipher.final(),
  ]);
  return plain.toString('utf8');
}

export function signHmacSha256(payload: string | Buffer, secret: string): string {
  return createHmac('sha256', secret).update(payload).digest('hex');
}

export function verifyHmacSha256(
  payload: string | Buffer,
  secret: string,
  providedSignature: string | undefined | null,
  prefix = 'sha256=',
): boolean {
  if (!providedSignature || !secret) return false;
  const expected = prefix + signHmacSha256(payload, secret);
  const a = Buffer.from(expected, 'utf8');
  const b = Buffer.from(providedSignature.trim(), 'utf8');
  if (a.length !== b.length) return false;
  return timingSafeEqual(a, b);
}
