import { vaultUploadRequestSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { signHmacSha256, verifyHmacSha256 } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type VaultFileRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class VaultService {
  private readonly auth: AuthService;

  constructor(
    private readonly store: BackendStore,
    private readonly signingSecret = 'dev-vault-signing-secret',
  ) {
    this.auth = new AuthService(store);
  }

  public requestUpload(
    ctx: AuthContext,
    input: unknown,
    fileBytes?: Buffer,
  ): { file: VaultFileRow; signedUploadPath: string } {
    const authed = this.auth.authorize(ctx);
    const parsed = vaultUploadRequestSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'STORAGE_POLICY_VIOLATION', 'File validation failed (MIME or size limit).', {
        issues: parsed.error.issues,
      });
    }

    const safeFileName = parsed.data.fileName.replace(/[^a-zA-Z0-9._-]/g, '_');
    const id = crypto.randomUUID();
    const storagePath = `${authed.userId}/${parsed.data.docCategory}/${id}-${safeFileName}`;

    const file: VaultFileRow = {
      id,
      userId: authed.userId,
      folderId: parsed.data.folderId,
      bucketId: 'life-os-vault',
      storagePath,
      fileName: parsed.data.fileName,
      mimeType: parsed.data.mimeType,
      sizeBytes: parsed.data.sizeBytes,
      docCategory: parsed.data.docCategory,
      tags: parsed.data.tags,
      createdAt: new Date().toISOString(),
      deletedAt: null,
    };

    this.store.vaultFiles.set(id, file);
    if (fileBytes) {
      this.store.vaultBlobStorage.set(storagePath, fileBytes);
    }

    return {
      file,
      signedUploadPath: `/storage/v1/object/upload/sign/life-os-vault/${storagePath}`,
    };
  }

  public createExpiringSignedUrl(
    ctx: AuthContext,
    fileId: string,
    ttlSeconds = 300,
    nowMs = Date.now(),
  ): { signedUrl: string; expiresAt: string } {
    const authed = this.auth.authorize(ctx);
    const file = this.store.vaultFiles.get(fileId);
    if (!file || file.deletedAt) {
      throw new ApiError(404, 'NOT_FOUND', 'Vault file not found.');
    }
    if (file.userId !== authed.userId) {
      throw new ApiError(403, 'FORBIDDEN', 'Cross-user access to private vault file denied.');
    }
    const clampedTtl = Math.min(3600, Math.max(30, ttlSeconds));
    const expMs = nowMs + clampedTtl * 1000;
    const tokenPayload = `${authed.userId}|${file.storagePath}|${expMs}`;
    const sig = signHmacSha256(tokenPayload, this.signingSecret);
    return {
      signedUrl: `/storage/v1/object/sign/${file.bucketId}/${file.storagePath}?exp=${expMs}&sig=${sig}`,
      expiresAt: new Date(expMs).toISOString(),
    };
  }

  public verifySignedDownload(
    actorUserId: string,
    storagePath: string,
    expMs: number,
    sig: string,
    nowMs = Date.now(),
  ): Buffer {
    if (expMs < nowMs) {
      throw new ApiError(401, 'UNAUTHORIZED', 'Signed file URL has expired.');
    }
    if (!storagePath.startsWith(`${actorUserId}/`)) {
      throw new ApiError(403, 'FORBIDDEN', 'Cannot access another user’s storage path.');
    }
    const expectedBody = `${actorUserId}|${storagePath}|${expMs}`;
    if (!verifyHmacSha256(expectedBody, this.signingSecret, `sha256=${sig}`)) {
      throw new ApiError(401, 'UNAUTHORIZED', 'Invalid signed URL signature.');
    }
    return this.store.vaultBlobStorage.get(storagePath) ?? Buffer.alloc(0);
  }

  public search(ctx: AuthContext, query: string): VaultFileRow[] {
    const authed = this.auth.authorize(ctx);
    const q = query.trim().toLowerCase();
    return Array.from(this.store.vaultFiles.values()).filter(
      (f) =>
        f.userId === authed.userId &&
        !f.deletedAt &&
        (f.fileName.toLowerCase().includes(q) ||
          f.tags.some((t) => t.toLowerCase().includes(q)) ||
          (f.extractedText ?? '').toLowerCase().includes(q)),
    );
  }
}
