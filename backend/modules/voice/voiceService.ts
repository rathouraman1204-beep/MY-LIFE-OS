import { voiceCommandSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type VoiceCommandRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { NexusAiService } from '@backend/modules/ai/nexusAiService';

export class VoiceService {
  private readonly auth: AuthService;
  private readonly nexus: NexusAiService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
    this.nexus = new NexusAiService(store);
  }

  public detectLanguage(transcript: string, hint?: string): 'en' | 'hi' | 'hinglish' | 'unknown' {
    if (hint && hint !== 'auto') return hint as 'en' | 'hi' | 'hinglish';
    if (/[\u0900-\u097F]/.test(transcript)) return 'hi';
    if (/\b(rupaye|kharch|petrol|aaj|kal|kitna|paisa|likho|jodo|batao)\b/i.test(transcript)) {
      return 'hinglish';
    }
    return 'en';
  }

  public normalizeTranscriptToCommand(transcript: string): string {
    const cleaned = transcript
      .replace(/^(?:hey\s+life\s*os|wake\s*up|nexus)[,\s]*/i, '')
      .trim();

    // Support Hindi/Hinglish fuel/expense phrasing: "aaj petrol pe 150 rupaye kharch kiye" / "note 150 for fuel"
    const hinglishMatch = cleaned.match(/(\d+(?:\.\d{1,2})?)\s*(?:rupaye|rs|₹)?\s*(?:for|pe|ka|ke)?\s*(petrol|fuel|khana|chai|coffee|auto)?/i);
    if (/\b(kharch|likho|jodo|note|add)\b/i.test(cleaned) && hinglishMatch) {
      const amount = hinglishMatch[1];
      const item = hinglishMatch[2] || 'General';
      return `Add ₹${amount} for ${item}`;
    }
    return cleaned;
  }

  public async processVoiceCommand(ctx: AuthContext, input: unknown): Promise<{
    commandId: string;
    replayed: boolean;
    detectedLanguage: string;
    result: unknown;
    undoAvailable: boolean;
  }> {
    const authed = this.auth.authorize(ctx);
    const parsed = voiceCommandSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid voice command payload.', {
        issues: parsed.error.issues,
      });
    }

    const existing = Array.from(this.store.voiceCommands.values()).find(
      (v) => v.userId === authed.userId && v.idempotencyKey === parsed.data.idempotencyKey,
    );
    if (existing) {
      return {
        commandId: existing.id,
        replayed: true,
        detectedLanguage: existing.detectedLanguage,
        result: existing.executionResult,
        undoAvailable: Boolean(existing.undoPayload && !existing.undoneAt),
      };
    }

    const lang = this.detectLanguage(parsed.data.transcript, parsed.data.languageHint);
    const normalized = this.normalizeTranscriptToCommand(parsed.data.transcript);
    const aiRes = await this.nexus.handleCommand(authed, {
      prompt: normalized,
      preferredProvider: 'deterministic',
      confirmationToken: parsed.data.confirmationToken,
    });

    const undoPayload =
      aiRes.intent === 'log_expense' && aiRes.recordIds[0]
        ? { type: 'delete_transaction', transactionId: aiRes.recordIds[0] }
        : undefined;

    const row: VoiceCommandRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      idempotencyKey: parsed.data.idempotencyKey,
      transcript: parsed.data.transcript,
      detectedLanguage: lang,
      intent: aiRes.intent,
      executionResult: aiRes as unknown as Record<string, unknown>,
      undoPayload,
      createdAt: new Date().toISOString(),
    };
    this.store.voiceCommands.set(row.id, row);

    return {
      commandId: row.id,
      replayed: false,
      detectedLanguage: lang,
      result: aiRes,
      undoAvailable: Boolean(undoPayload),
    };
  }

  public undoVoiceCommand(ctx: AuthContext, commandId: string): { undone: boolean } {
    const authed = this.auth.authorize(ctx);
    const row = this.store.voiceCommands.get(commandId);
    if (!row || row.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Voice command not found.');
    }
    if (row.undoneAt || !row.undoPayload) {
      throw new ApiError(409, 'CONFLICT', 'Voice command cannot be undone.');
    }
    if (row.undoPayload.type === 'delete_transaction') {
      const txId = String(row.undoPayload.transactionId);
      const tx = this.store.transactions.get(`${authed.userId}:${txId}`);
      if (tx) tx.deletedAt = new Date().toISOString();
    }
    row.undoneAt = new Date().toISOString();
    return { undone: true };
  }
}
