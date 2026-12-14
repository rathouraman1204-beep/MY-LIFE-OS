import { generateKeyPairSync } from 'node:crypto';
import { describe, expect, it, vi } from 'vitest';
import { GeminiRestAdapter, OpenAIRestAdapter } from '@backend/modules/ai/llmProviders';
import { NexusAiService } from '@backend/modules/ai/nexusAiService';
import { AiBillingService } from '@backend/modules/billing/aiBillingService';
import { GitHubRestClient, GoogleOAuthRestClient, N8nWebhookDispatcher } from '@backend/modules/integrations/externalAdapters';
import { FcmHttpV1Provider } from '@backend/modules/integrations/fcmHttpV1Provider';
import { WebPushVapidProvider } from '@backend/modules/integrations/webPushVapidProvider';
import { BackendStore } from '@backend/shared/store';

describe('Real Provider Adapters (FCM HTTP v1, Web Push VAPID, Gemini, OpenAI, Gmail, GitHub, n8n)', () => {
  it('signs RS256 service account JWT, exchanges token, and handles FCM HTTP v1 acceptance & UNREGISTERED', async () => {
    const { privateKey } = generateKeyPairSync('rsa', { modulusLength: 2048 });
    const pem = privateKey.export({ type: 'pkcs8', format: 'pem' }).toString();

    const fetchMock = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(Response.json({ access_token: 'fcm-oauth-access-1', expires_in: 3600 }))
      .mockResolvedValueOnce(Response.json({ name: 'projects/life-os/messages/msg-101' }, { status: 200 }))
      .mockResolvedValueOnce(
        Response.json(
          { error: { status: 'NOT_FOUND', message: 'Not found', details: [{ errorCode: 'UNREGISTERED' }] } },
          { status: 404 },
        ),
      );

    const fcm = new FcmHttpV1Provider(
      { projectId: 'life-os', clientEmail: 'fcm@life-os.iam.gserviceaccount.com', privateKeyPem: pem },
      fetchMock,
    );

    const ok = await fcm.sendMessage('device-token-1', 'Shift Alert', 'Shift starts in 1h', '/work');
    expect(ok.delivered).toBe(true);
    expect(ok.providerMessageId).toBe('projects/life-os/messages/msg-101');

    const bad = await fcm.sendMessage('stale-token', 'Shift Alert', 'Shift starts in 1h', '/work');
    expect(bad.delivered).toBe(false);
    expect(bad.invalidToken).toBe(true);
    expect(bad.errorCode).toBe('UNREGISTERED');
  });

  it('signs ES256 VAPID JWT, encrypts Web Push payload, and handles 201 / 410 Gone', async () => {
    const { privateKey, publicKey } = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
    const privPem = privateKey.export({ type: 'pkcs8', format: 'pem' }).toString();
    const pubJwk = publicKey.export({ format: 'jwk' });
    const rawPub = Buffer.concat([
      Buffer.from([0x04]),
      Buffer.from(pubJwk.x!, 'base64url'),
      Buffer.from(pubJwk.y!, 'base64url'),
    ]).toString('base64url');

    const clientEc = generateKeyPairSync('ec', { namedCurve: 'prime256v1' });
    const clientJwk = clientEc.publicKey.export({ format: 'jwk' });
    const clientP256dh = Buffer.concat([
      Buffer.from([0x04]),
      Buffer.from(clientJwk.x!, 'base64url'),
      Buffer.from(clientJwk.y!, 'base64url'),
    ]).toString('base64url');

    const fetchMock = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(new Response(null, { status: 201, headers: { location: 'https://push.test/msg/1' } }))
      .mockResolvedValueOnce(new Response(null, { status: 410 }));

    const wp = new WebPushVapidProvider(
      { publicKeyB64Url: rawPub, privateKeyPemOrB64Url: privPem, subject: 'mailto:aman@example.test' },
      fetchMock,
    );

    const res1 = await wp.sendNotification(
      {
        endpoint: 'https://fcm.googleapis.com/fcm/send/sub-1',
        keys: { p256dh: clientP256dh, auth: Buffer.alloc(16, 7).toString('base64url') },
      },
      { title: 'EMI Reminder', body: 'Due in 3 days', deepLink: '/finance/loans' },
    );
    expect(res1.delivered).toBe(true);
    const reqInit = fetchMock.mock.calls[0]?.[1];
    expect((reqInit?.headers as Record<string, string>)['Content-Encoding']).toBe('aes128gcm');
    expect((reqInit?.headers as Record<string, string>).Authorization).toMatch(/^vapid t=/);

    const res2 = await wp.sendNotification(
      { endpoint: 'https://fcm.googleapis.com/fcm/send/expired-sub' },
      { title: 'Test', body: 'Body', deepLink: '/' },
    );
    expect(res2.delivered).toBe(false);
    expect(res2.invalidToken).toBe(true);
  });

  it('calls Gemini & OpenAI REST adapters and reconciles actual token spend in budget ledger', async () => {
    const store = new BackendStore();
    const billing = new AiBillingService(store);
    const ctx = { userId: 'u1', email: 'aman@example.test', role: 'owner' as const };

    const geminiFetch = vi.fn<typeof fetch>().mockResolvedValueOnce(
      Response.json({
        candidates: [{ content: { parts: [{ text: 'Focus on Python algorithms for 30 mins.' }] } }],
        usageMetadata: { promptTokenCount: 250, candidatesTokenCount: 90 },
      }),
    );
    const openaiFetch = vi.fn<typeof fetch>().mockResolvedValueOnce(
      Response.json({
        choices: [{ message: { content: 'Recommended: tackle 2 pending tasks.' } }],
        usage: { prompt_tokens: 180, completion_tokens: 70 },
      }),
    );

    const nexus = new NexusAiService(store, 'secret', {
      gemini: new GeminiRestAdapter('gem-key', 'gemini-2.5-flash-lite', geminiFetch),
      openai: new OpenAIRestAdapter('oai-key', 'gpt-4o-mini', openaiFetch),
    });

    const gemRes = await nexus.handleCommand(ctx, {
      prompt: 'Suggest a focus block before my night shift',
      preferredProvider: 'gemini',
    });
    expect(gemRes.costSummary.provider).toBe('gemini');
    expect(gemRes.executionResult?.answer).toContain('Python');

    const oaiRes = await nexus.handleCommand(ctx, {
      prompt: 'Prioritize my weekly backlog items',
      preferredProvider: 'openai',
    });
    expect(oaiRes.costSummary.provider).toBe('openai');
    expect(billing.getStatus(ctx).totalSpentPaise).toBeGreaterThan(0);
  });

  it('executes Google OAuth/Gmail REST, GitHub REST, and signed n8n webhook dispatches', async () => {
    const googleFetch = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(Response.json({ access_token: 'g-acc-1', refresh_token: 'g-ref-1', expires_in: 3600 }))
      .mockResolvedValueOnce(Response.json({ messages: [{ id: 'gmail-1' }] }))
      .mockResolvedValueOnce(
        Response.json({
          id: 'gmail-1',
          snippet: 'Debited ₹249 for mobile recharge',
          internalDate: String(Date.parse('2026-12-14T10:00:00Z')),
          payload: {
            headers: [
              { name: 'From', value: 'alerts@bank.test' },
              { name: 'Subject', value: 'Recharge ₹249' },
            ],
          },
        }),
      );

    const google = new GoogleOAuthRestClient('cid', 'csec', 'https://app.test/cb', googleFetch);
    expect(google.buildAuthorizationUrl('st-1')).toContain('gmail.readonly');
    const tokens = await google.exchangeAuthorizationCode('code-1');
    expect(tokens.refreshToken).toBe('g-ref-1');
    const msgs = await google.fetchRecentMessages(tokens.accessToken);
    expect(msgs[0]?.subject).toBe('Recharge ₹249');

    const ghFetch = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(Response.json({ open_issues_count: 4, default_branch: 'v2' }))
      .mockResolvedValueOnce(Response.json({ workflow_runs: [{ conclusion: 'success' }] }))
      .mockResolvedValueOnce(Response.json([{ sha: 'abc' }, { sha: 'def' }]));
    const gh = new GitHubRestClient('gh-pat', ghFetch);
    const repoInfo = await gh.fetchRepoIntelligence('rathouraman1204-beep/MY-LIFE-OS');
    expect(repoInfo.defaultBranch).toBe('v2');
    expect(repoInfo.recentCommitsCount).toBe(2);

    const n8nFetch = vi.fn<typeof fetch>().mockResolvedValueOnce(new Response('ok', { status: 200 }));
    const n8n = new N8nWebhookDispatcher('https://n8n.local.test', 'n8n-secret', n8nFetch);
    const n8nRes = await n8n.dispatch('/webhook/lifeos', { event: 'salary_received' });
    expect(n8nRes.accepted).toBe(true);
  });
});
