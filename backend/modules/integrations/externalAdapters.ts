import type { GmailOAuthClient } from '@backend/modules/integrations/gmailService';
import { signHmacSha256 } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';

export class GoogleOAuthRestClient implements GmailOAuthClient {
  constructor(
    private readonly clientId: string,
    private readonly clientSecret: string,
    private readonly redirectUri: string,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public buildAuthorizationUrl(state: string): string {
    const params = new URLSearchParams({
      client_id: this.clientId,
      redirect_uri: this.redirectUri,
      response_type: 'code',
      scope: 'https://www.googleapis.com/auth/gmail.readonly',
      access_type: 'offline',
      prompt: 'consent',
      state,
    });
    return `https://accounts.google.com/o/oauth2/v2/auth?${params.toString()}`;
  }

  public async exchangeAuthorizationCode(code: string): Promise<{
    accessToken: string;
    refreshToken: string;
    expiresInSeconds: number;
  }> {
    const res = await this.fetchImpl('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        code,
        client_id: this.clientId,
        client_secret: this.clientSecret,
        redirect_uri: this.redirectUri,
        grant_type: 'authorization_code',
      }),
    });
    const data = (await res.json()) as {
      access_token?: string;
      refresh_token?: string;
      expires_in?: number;
      error_description?: string;
    };
    if (!res.ok || !data.access_token) {
      throw new ApiError(502, 'INTERNAL_ERROR', `Google OAuth code exchange failed: ${data.error_description ?? res.status}`);
    }
    return {
      accessToken: data.access_token,
      refreshToken: data.refresh_token ?? '',
      expiresInSeconds: Number(data.expires_in ?? 3600),
    };
  }

  public async refreshAccessToken(refreshToken: string): Promise<{ accessToken: string; expiresInSeconds: number }> {
    const res = await this.fetchImpl('https://oauth2.googleapis.com/token', {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        client_id: this.clientId,
        client_secret: this.clientSecret,
        refresh_token: refreshToken,
        grant_type: 'refresh_token',
      }),
    });
    const data = (await res.json()) as { access_token?: string; expires_in?: number; error_description?: string };
    if (!res.ok || !data.access_token) {
      throw new ApiError(401, 'UNAUTHORIZED', `Google token refresh failed: ${data.error_description ?? res.status}`);
    }
    return { accessToken: data.access_token, expiresInSeconds: Number(data.expires_in ?? 3600) };
  }

  public async revokeToken(token: string): Promise<void> {
    await this.fetchImpl(`https://oauth2.googleapis.com/revoke?token=${encodeURIComponent(token)}`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    });
  }

  public async fetchRecentMessages(
    accessToken: string,
    query = 'salary OR credited OR UPI OR debited OR EMI OR subscription OR admission',
    maxResults = 15,
  ): Promise<Array<{ gmailMessageId: string; sender: string; subject: string; snippet: string; receivedAt: string; date: string }>> {
    const listUrl = `https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=${maxResults}&q=${encodeURIComponent(query)}`;
    const listRes = await this.fetchImpl(listUrl, {
      headers: { Authorization: `Bearer ${accessToken}` },
    });
    if (!listRes.ok) {
      throw new ApiError(502, 'INTERNAL_ERROR', `Gmail list messages failed with ${listRes.status}`);
    }
    const listData = (await listRes.json()) as { messages?: Array<{ id: string }> };
    const out: Array<{ gmailMessageId: string; sender: string; subject: string; snippet: string; receivedAt: string; date: string }> = [];

    for (const m of listData.messages ?? []) {
      const msgRes = await this.fetchImpl(
        `https://gmail.googleapis.com/gmail/v1/users/me/messages/${encodeURIComponent(m.id)}?format=metadata&metadataHeaders=From&metadataHeaders=Subject&metadataHeaders=Date`,
        { headers: { Authorization: `Bearer ${accessToken}` } },
      );
      if (!msgRes.ok) continue;
      const msgData = (await msgRes.json()) as {
        id: string;
        snippet?: string;
        internalDate?: string;
        payload?: { headers?: Array<{ name: string; value: string }> };
      };
      const hdrs = msgData.payload?.headers ?? [];
      const from = hdrs.find((h) => h.name.toLowerCase() === 'from')?.value ?? 'unknown';
      const subject = hdrs.find((h) => h.name.toLowerCase() === 'subject')?.value ?? '(no subject)';
      const receivedDate = msgData.internalDate ? new Date(Number(msgData.internalDate)) : new Date();
      out.push({
        gmailMessageId: msgData.id,
        sender: from,
        subject,
        snippet: msgData.snippet ?? '',
        receivedAt: receivedDate.toISOString(),
        date: receivedDate.toISOString().slice(0, 10),
      });
    }
    return out;
  }
}

export class GitHubRestClient {
  constructor(
    private readonly accessToken: string,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public async fetchRepoIntelligence(repoFullName: string): Promise<{
    openIssuesCount: number;
    defaultBranch: string;
    latestWorkflowStatus: string;
    recentCommitsCount: number;
  }> {
    if (!this.accessToken) {
      throw new ApiError(503, 'INTERNAL_ERROR', 'GitHub access token not configured.');
    }
    const headers = {
      Authorization: `Bearer ${this.accessToken}`,
      Accept: 'application/vnd.github+json',
      'User-Agent': 'LIFE-OS-V2',
    };
    const [repoRes, runsRes, commitsRes] = await Promise.all([
      this.fetchImpl(`https://api.github.com/repos/${repoFullName}`, { headers }),
      this.fetchImpl(`https://api.github.com/repos/${repoFullName}/actions/runs?per_page=1`, { headers }),
      this.fetchImpl(`https://api.github.com/repos/${repoFullName}/commits?per_page=10`, { headers }),
    ]);
    if (!repoRes.ok) {
      throw new ApiError(502, 'INTERNAL_ERROR', `GitHub repo API failed with ${repoRes.status}`);
    }
    const repoJson = (await repoRes.json()) as { open_issues_count?: number; default_branch?: string };
    const runsJson = runsRes.ok
      ? ((await runsRes.json()) as { workflow_runs?: Array<{ conclusion?: string; status?: string }> })
      : { workflow_runs: [] };
    const commitsJson = commitsRes.ok ? ((await commitsRes.json()) as unknown[]) : [];
    const latestRun = runsJson.workflow_runs?.[0];
    return {
      openIssuesCount: Number(repoJson.open_issues_count ?? 0),
      defaultBranch: repoJson.default_branch ?? 'main',
      latestWorkflowStatus: latestRun?.conclusion ?? latestRun?.status ?? 'unknown',
      recentCommitsCount: Array.isArray(commitsJson) ? commitsJson.length : 0,
    };
  }
}

export class N8nWebhookDispatcher {
  constructor(
    private readonly baseUrl: string,
    private readonly secret: string,
    private readonly fetchImpl: typeof fetch = fetch,
  ) {}

  public async dispatch(path: string, payload: Record<string, unknown>): Promise<{ accepted: boolean; status: number }> {
    if (!this.baseUrl) {
      throw new ApiError(503, 'INTERNAL_ERROR', 'N8N_BASE_URL is not configured.');
    }
    const ts = Math.floor(Date.now() / 1000);
    const body = JSON.stringify(payload);
    const sig = signHmacSha256(`${ts}.${body}`, this.secret);
    const target = `${this.baseUrl.replace(/\/+$/, '')}/${path.replace(/^\/+/, '')}`;
    const res = await this.fetchImpl(target, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'X-LifeOS-Timestamp': String(ts),
        'X-LifeOS-Signature': `sha256=${sig}`,
      },
      body,
    });
    return { accepted: res.ok, status: res.status };
  }
}
