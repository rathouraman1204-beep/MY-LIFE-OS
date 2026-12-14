import type { AuthContext } from '@backend/shared/authGuard';
import { decryptSecret, encryptSecret } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type EmailTriageRow, type IntegrationConnectionRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { FinanceService } from '@backend/modules/finance/financeService';

export interface GmailOAuthClient {
  refreshAccessToken(refreshToken: string): Promise<{ accessToken: string; expiresInSeconds: number }>;
  revokeToken(token: string): Promise<void>;
}

export class MockGmailOAuthClient implements GmailOAuthClient {
  public revokedTokens: string[] = [];

  async refreshAccessToken(refreshToken: string): Promise<{ accessToken: string; expiresInSeconds: number }> {
    return { accessToken: `refreshed:${refreshToken.slice(0, 8)}`, expiresInSeconds: 3600 };
  }

  async revokeToken(token: string): Promise<void> {
    this.revokedTokens.push(token);
  }
}

export class GmailIntegrationService {
  private readonly auth: AuthService;
  private readonly finance: FinanceService;

  constructor(
    private readonly store: BackendStore,
    private readonly encryptionKey: string,
    private readonly oauthClient: GmailOAuthClient = new MockGmailOAuthClient(),
  ) {
    this.auth = new AuthService(store);
    this.finance = new FinanceService(store);
  }

  public connect(
    ctx: AuthContext,
    input: {
      accountEmail: string;
      accessToken: string;
      refreshToken: string;
      expiresInSeconds: number;
      scopes?: string[];
    },
  ): IntegrationConnectionRow {
    const authed = this.auth.authorize(ctx);
    const scopes = input.scopes ?? ['https://www.googleapis.com/auth/gmail.readonly'];
    if (scopes.some((s) => s.includes('gmail.send') || s.includes('gmail.modify'))) {
      throw new ApiError(403, 'FORBIDDEN', 'Only read-only Gmail permissions are allowed by default.');
    }

    const row: IntegrationConnectionRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      provider: 'google',
      accountLabel: input.accountEmail,
      scopes,
      accessTokenEnc: encryptSecret(input.accessToken, this.encryptionKey),
      refreshTokenEnc: encryptSecret(input.refreshToken, this.encryptionKey),
      tokenExpiresAt: new Date(Date.now() + input.expiresInSeconds * 1000).toISOString(),
      status: 'connected',
      metadata: { readOnly: true },
      lastSyncedAt: new Date().toISOString(),
    };
    this.store.integrationConnections.set(`${authed.userId}:google`, row);
    return row;
  }

  public async getValidAccessToken(ctx: AuthContext, nowMs = Date.now()): Promise<string> {
    const authed = this.auth.authorize(ctx);
    const conn = this.store.integrationConnections.get(`${authed.userId}:google`);
    if (!conn || conn.status === 'revoked' || !conn.accessTokenEnc) {
      throw new ApiError(404, 'NOT_FOUND', 'Google/Gmail integration is not connected.');
    }

    const expiresMs = conn.tokenExpiresAt ? Date.parse(conn.tokenExpiresAt) : 0;
    if (expiresMs > nowMs + 60_000) {
      return decryptSecret(conn.accessTokenEnc, this.encryptionKey);
    }

    if (!conn.refreshTokenEnc) {
      conn.status = 'expired';
      throw new ApiError(401, 'UNAUTHORIZED', 'Gmail refresh token missing.');
    }

    const refreshToken = decryptSecret(conn.refreshTokenEnc, this.encryptionKey);
    const refreshed = await this.oauthClient.refreshAccessToken(refreshToken);
    conn.accessTokenEnc = encryptSecret(refreshed.accessToken, this.encryptionKey);
    conn.tokenExpiresAt = new Date(nowMs + refreshed.expiresInSeconds * 1000).toISOString();
    conn.status = 'connected';
    return refreshed.accessToken;
  }

  public async disconnect(ctx: AuthContext): Promise<{ disconnected: true }> {
    const authed = this.auth.authorize(ctx);
    const conn = this.store.integrationConnections.get(`${authed.userId}:google`);
    if (!conn) return { disconnected: true };

    if (conn.refreshTokenEnc) {
      const refresh = decryptSecret(conn.refreshTokenEnc, this.encryptionKey);
      await this.oauthClient.revokeToken(refresh);
    }
    conn.accessTokenEnc = undefined;
    conn.refreshTokenEnc = undefined;
    conn.status = 'revoked';
    return { disconnected: true };
  }

  /**
   * Parses an incoming Gmail message into a proposed action without auto-mutating transactions.
   */
  public ingestMessage(
    ctx: AuthContext,
    msg: { gmailMessageId: string; sender: string; subject: string; snippet: string; receivedAt: string; date: string },
  ): EmailTriageRow {
    const authed = this.auth.authorize(ctx);
    const existing = Array.from(this.store.emailTriageItems.values()).find(
      (i) => i.userId === authed.userId && i.gmailMessageId === msg.gmailMessageId,
    );
    if (existing) return existing;

    const text = `${msg.subject} ${msg.snippet}`;
    const amountMatch = text.match(/(?:₹|rs\.?|inr)\s*(\d+(?:,\d+)*(?:\.\d{1,2})?)/i);
    const amountMinor = amountMatch
      ? Math.round(Number(amountMatch[1]!.replace(/,/g, '')) * 100)
      : undefined;

    let classification: EmailTriageRow['classification'] = 'important';
    if (/salary|payroll|credited.*salary/i.test(text)) classification = 'salary_credit';
    else if (/emi|installment|loan due/i.test(text)) classification = 'emi_reminder';
    else if (/subscription|renewal|auto[- ]debit/i.test(text)) classification = 'subscription_renewal';
    else if (/admission|college|counseling|application deadline/i.test(text)) classification = 'college_admission';
    else if (amountMinor && /recharge|debited|paid|upi|order|receipt/i.test(text)) {
      classification = 'transaction_receipt';
    }

    const row: EmailTriageRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      gmailMessageId: msg.gmailMessageId,
      sender: msg.sender,
      subject: msg.subject,
      receivedAt: msg.receivedAt,
      classification,
      extractedPayload: {
        amountMinor,
        date: msg.date,
        suggestedDescription: msg.subject.slice(0, 100),
        actions: classification === 'transaction_receipt' ? ['Add Expense', 'Ignore'] : ['Acknowledge', 'Ignore'],
      },
      status: 'pending',
    };
    this.store.emailTriageItems.set(row.id, row);
    return row;
  }

  public resolveProposedExpense(
    ctx: AuthContext,
    triageId: string,
    decision: 'add_expense' | 'ignore',
    accountId?: string,
  ): { status: 'accepted' | 'ignored'; transactionId?: string } {
    const authed = this.auth.authorize(ctx);
    const item = this.store.emailTriageItems.get(triageId);
    if (!item || item.userId !== authed.userId) {
      throw new ApiError(404, 'NOT_FOUND', 'Email triage item not found.');
    }

    if (decision === 'ignore') {
      item.status = 'ignored';
      return { status: 'ignored' };
    }

    if (item.status === 'accepted' && item.linkedTransactionId) {
      return { status: 'accepted', transactionId: item.linkedTransactionId };
    }

    const amountMinor = Number(item.extractedPayload.amountMinor ?? 0);
    const date = String(item.extractedPayload.date ?? item.receivedAt.slice(0, 10));
    const description = String(item.extractedPayload.suggestedDescription ?? item.subject);
    const targetAccountId = accountId ?? this.finance.listAccounts(authed)[0]?.id;

    if (!targetAccountId || amountMinor <= 0) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Valid account and positive amount are required.');
    }

    const importHash = this.finance.buildImportHash(
      authed.userId,
      date,
      amountMinor,
      targetAccountId,
      `gmail:${item.gmailMessageId}`,
    );

    const tx = this.finance.createTransaction(authed, {
      type: 'expense',
      amountMinor,
      accountId: targetAccountId,
      category: /recharge|internet|mobile/i.test(description) ? 'Utilities & Internet' : 'General',
      date,
      description,
      importHash,
    });

    item.status = 'accepted';
    item.linkedTransactionId = tx.id;
    return { status: 'accepted', transactionId: tx.id };
  }
}
