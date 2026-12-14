import { describe, expect, it } from 'vitest';
import { AuthService } from '@backend/modules/auth/authService';
import { FinanceService } from '@backend/modules/finance/financeService';
import { VaultService } from '@backend/modules/files/vaultService';
import { ApiError } from '@backend/shared/errors';
import { redactForLog } from '@backend/shared/redact';
import { BackendStore } from '@backend/shared/store';

describe('Authentication, Authorization, Cross-User Isolation & Vault Privacy', () => {
  const ownerCtx = { userId: 'user-owner', email: 'aman@example.test', sessionId: 'sess-1', role: 'owner' as const };
  const intruderCtx = { userId: 'user-other', email: 'other@example.test', sessionId: 'sess-2', role: 'user' as const };

  it('rejects unauthenticated requests and enforces single-owner allowlist', () => {
    const store = new BackendStore();
    const auth = new AuthService(store);

    expect(() => auth.authorize(null)).toThrowError(ApiError);
    auth.bootstrapAccount(ownerCtx);

    expect(() => auth.bootstrapAccount(intruderCtx)).toThrowError(/owner/i);
  });

  it('revokes all sessions and deactivates device push tokens on logoutAllDevices', () => {
    const store = new BackendStore();
    const auth = new AuthService(store);
    auth.bootstrapAccount(ownerCtx);
    auth.registerDevice(ownerCtx, {
      deviceFingerprint: 'vivo-fp-1',
      platform: 'android',
      deviceName: 'Aman Vivo',
      pushFcmToken: 'fcm-token-placeholder-12345',
    });

    const res = auth.logoutAllDevices(ownerCtx);
    expect(res.revokedCount).toBe(1);
    expect(() => auth.authorize(ownerCtx)).toThrowError(/revoked/i);
    const devices = Array.from(store.devices.values());
    expect(devices[0]?.isActive).toBe(false);
    expect(devices[0]?.hasFcmToken).toBe(false);
  });

  it('isolates finance accounts and private vault signed URLs across users in multi_user mode', () => {
    const store = new BackendStore();
    store.ownerMode = 'multi_user';
    const finance = new FinanceService(store);
    const vault = new VaultService(store, 'test-vault-secret');

    const acc = finance.createAccount(ownerCtx, {
      name: 'Owner Bank',
      type: 'bank',
      openingBalanceMinor: 50000,
    });
    expect(finance.listAccounts(intruderCtx)).toHaveLength(0);
    expect(() =>
      finance.createTransaction(intruderCtx, {
        type: 'expense',
        amountMinor: 1000,
        accountId: acc.id,
        category: 'General',
        date: '2026-12-14',
        description: 'Cross-user attempt',
      }),
    ).toThrowError(ApiError);

    const { file } = vault.requestUpload(
      ownerCtx,
      {
        fileName: 'salary-slip.pdf',
        mimeType: 'application/pdf',
        sizeBytes: 2048,
        docCategory: 'work',
        tags: ['salary'],
      },
      Buffer.from('synthetic-pdf'),
    );

    expect(() => vault.createExpiringSignedUrl(intruderCtx, file.id)).toThrowError(/Cross-user/i);

    const { signedUrl } = vault.createExpiringSignedUrl(ownerCtx, file.id, 60, 1_000_000);
    const sig = new URL(`https://local.test${signedUrl}`).searchParams.get('sig')!;
    expect(vault.verifySignedDownload(ownerCtx.userId, file.storagePath, 1_060_000, sig, 1_010_000).toString()).toBe(
      'synthetic-pdf',
    );
    expect(() =>
      vault.verifySignedDownload(ownerCtx.userId, file.storagePath, 1_060_000, sig, 1_070_000),
    ).toThrowError(/expired/i);
    expect(() =>
      vault.verifySignedDownload(intruderCtx.userId, file.storagePath, 1_060_000, sig, 1_010_000),
    ).toThrowError(/another user/i);
  });

  it('rejects disallowed MIME types and oversized files in vault', () => {
    const store = new BackendStore();
    const vault = new VaultService(store);

    expect(() =>
      vault.requestUpload(ownerCtx, {
        fileName: 'malware.exe',
        mimeType: 'application/x-msdownload',
        sizeBytes: 512,
      }),
    ).toThrowError(ApiError);

    expect(() =>
      vault.requestUpload(ownerCtx, {
        fileName: 'huge.pdf',
        mimeType: 'application/pdf',
        sizeBytes: 50 * 1024 * 1024,
      }),
    ).toThrowError(ApiError);
  });

  it('redacts tokens, secrets, and JWTs from diagnostic logs', () => {
    const redacted = redactForLog({
      authorization: 'Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig',
      refreshToken: 'secret-refresh',
      nested: { apiKey: 'sk-12345', safeField: 'ok' },
    }) as Record<string, unknown>;

    expect(redacted.authorization).toBe('[REDACTED]');
    expect(redacted.refreshToken).toBe('[REDACTED]');
    expect((redacted.nested as Record<string, unknown>).apiKey).toBe('[REDACTED]');
    expect((redacted.nested as Record<string, unknown>).safeField).toBe('ok');
  });
});
