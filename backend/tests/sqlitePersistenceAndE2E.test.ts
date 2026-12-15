import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { LifeOsApiClientError, LifeOsV2Client } from '@contracts/api-client/LifeOsV2Client';
import { LifeOsBackendServer } from '@backend/server';
import { SqliteStoreEngine } from '@backend/shared/repositories/sqliteStoreEngine';

describe('Real SQLite Persistence, Server Restart Survival & Full E2E Contract Suite', () => {
  const tempDirs: string[] = [];

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllEnvs();
    for (const dir of tempDirs) {
      fs.rmSync(dir, { recursive: true, force: true });
    }
    tempDirs.length = 0;
  });

  it('enforces real SQL constraints in SQLite and persists all domain mutations across full server restart', async () => {
    vi.stubEnv('TOKEN_ENCRYPTION_KEY', crypto.randomUUID());
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-14T10:00:00Z'));
    const tmpDir = fs.mkdtempSync(path.join(os.tmpdir(), 'lifeos-sqlite-'));
    tempDirs.push(tmpDir);
    const dbPath = path.join(tmpDir, 'lifeos-v2.sqlite');

    // 1. Direct SQL constraint checks on node:sqlite
    const engine = new SqliteStoreEngine(dbPath);
    const raw = engine.getRawDb();
    raw
      .prepare(
        `INSERT INTO financial_accounts (user_id, id, name, type, opening_balance_minor, currency, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?)`,
      )
      .run('u1', 'acc1', 'Bank', 'bank', 100000, 'INR', '{}');

    // Reject negative/zero amount_minor CHECK constraint
    expect(() =>
      raw
        .prepare(
          `INSERT INTO transactions (user_id, id, type, amount_minor, account_id, tx_date, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?)`,
        )
        .run('u1', 'tx-bad', 'expense', 0, 'acc1', '2026-12-14', '{}'),
    ).toThrow();

    // Reject missing account foreign key
    expect(() =>
      raw
        .prepare(
          `INSERT INTO transactions (user_id, id, type, amount_minor, account_id, tx_date, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?)`,
        )
        .run('u1', 'tx-nofk', 'expense', 500, 'missing-acc', '2026-12-14', '{}'),
    ).toThrow();
    engine.close();

    // Start fresh file for E2E server test
    fs.unlinkSync(dbPath);

    // 2. Boot live HTTP server #1 backed by SQLite on disk
    const tokenVerifier = (token: string) => {
      const [prefix, userId, email, sessionId] = token.split(':');
      return prefix === 'test-jwt' && userId && email
        ? { userId, email, sessionId, role: 'owner' as const }
        : null;
    };
    const server1 = new LifeOsBackendServer({ sqlitePath: dbPath, tokenVerifier });
    let server1Closed = false;
    let server2: LifeOsBackendServer | null = null;
    let server2Closed = false;

    try {
      const { baseUrl: url1 } = await server1.listen(0);

      let activeToken = 'test-jwt:user-aman:aman@example.test:sess-1';
      const client1 = new LifeOsV2Client({
        baseUrl: `${url1}/api/v2`,
        getAccessToken: () => activeToken,
        deviceId: 'vivo-android-1',
      });

      // Unauthenticated rejected with 401
      const unauthClient = new LifeOsV2Client({ baseUrl: `${url1}/api/v2`, getAccessToken: () => null });
      await expect(unauthClient.getProfile()).rejects.toThrowError(LifeOsApiClientError);

      // Exercise ALL major LifeOsV2Client endpoints against live server #1
      const health = await client1.health();
      expect(health.status).toBe('healthy');

      const boot = await client1.bootstrapAuth();
      expect(boot.ownerMode).toBe('single_owner');

      // Non-owner blocked with 403 OWNER_ACCESS_RESTRICTED
      const intruderClient = new LifeOsV2Client({
        baseUrl: `${url1}/api/v2`,
        getAccessToken: () => 'test-jwt:user-intruder:evil@example.test:sess-evil',
      });
      await expect(intruderClient.getProfile()).rejects.toMatchObject({
        status: 403,
        code: 'OWNER_ACCESS_RESTRICTED',
      });

      await client1.updateProfile({ displayName: 'Aman' });
      await client1.updatePreferences({ dailyStudyTargetMinutes: 150 });
      await client1.registerDevice({
        deviceFingerprint: 'vivo-fp-1',
        platform: 'android',
        deviceName: 'Vivo Phone',
        pushFcmToken: 'fcm-token-1234567890',
      });
      expect(await client1.listSessions()).toHaveLength(1);

      const bank = await client1.createAccount({
        name: 'HDFC Bank',
        type: 'bank',
        openingBalanceMinor: 500000,
      });
      await client1.createTransaction({
        type: 'expense',
        amountMinor: 15000,
        accountId: bank.id,
        category: 'Transport',
        date: '2026-12-14',
        description: 'Petrol',
      });
      await client1.upsertBudget({ month: '2026-12', category: '__TOTAL__', limitMinor: 2000000 });
      const report = await client1.getFinanceReport('2026-12');
      expect(report.expenseMinor).toBe(15000);

      const wp = await client1.registerWorkplace({
        name: 'Office',
        latitude: 28.6139,
        longitude: 77.209,
        geofenceEnabled: true,
        optInConfirmed: true,
      });
      const geo = await client1.sendGeofenceEvent({
        workplaceId: wp.id,
        transition: 'enter',
        occurredAt: '2026-12-14T13:24:00.000Z',
        deviceId: 'vivo-android-1',
        idempotencyKey: 'geo-e2e-1',
      });
      expect(geo.processedStatus).toBe('processed');

      await client1.upsertWorkDay({
        id: '2026-12-13',
        status: 'worked',
        units: 1,
        startTime: '19:00',
        endTime: '04:00',
        breakMinutes: 30,
        notes: 'Overnight',
      });
      const salary = await client1.getMonthlySalary('2026-12');
      expect(salary.workedDays).toBe(2);

      const pushRes = await client1.syncPush({
        deviceId: 'vivo-android-1',
        mutations: [
          {
            tableName: 'tasks',
            recordId: 't-e2e-1',
            op: 'upsert',
            clientUpdatedAt: '2026-12-14T10:00:00.000Z',
            idempotencyKey: 'sync-e2e-1',
            payload: { id: 't-e2e-1', title: 'Review backend contracts' },
          },
        ],
      });
      expect(pushRes.latestServerSeq).toBe(1);
      const pullRes = await client1.syncPull({ deviceId: 'web-1', cursorSeq: 0, limit: 50 });
      expect(pullRes.records).toHaveLength(1);
      expect((await client1.getSyncStatus('web-1')).totalActiveRecords).toBe(1);
      expect(await client1.listSyncConflicts()).toHaveLength(0);

      await client1.createProject({ title: 'Portfolio', pendingFeatures: ['Deploy', 'Dark mode'] });
      await client1.createTask({ title: 'Practice DSA', date: '2026-12-14' });
      await client1.createHabit({ name: 'Hydration' });
      await client1.updateNotificationPreference('emi_reminder', { leadMinutes: 4320 });
      await client1.scheduleReminder({
        category: 'emi_reminder',
        title: 'Bike EMI',
        body: 'Due soon',
        scheduledFor: '2026-12-18T09:00:00.000Z',
      });

      const aiRes = await client1.runAiCommand('Add ₹200 for lunch');
      expect(aiRes.intent).toBe('log_expense');
      await client1.addAiMemory({ memoryKey: 'fuel_pref', content: 'Use HDFC Bank for petrol' });
      const voiceRes = await client1.processVoiceCommand({
        transcript: 'Wake up, note 100 rupaye for petrol',
        idempotencyKey: 'voice-e2e-1',
      });
      expect(voiceRes.detectedLanguage).toBe('hinglish');

      const upload = await client1.createVaultUploadUrl({
        fileName: 'receipt.pdf',
        mimeType: 'application/pdf',
        sizeBytes: 1024,
        docCategory: 'receipt',
      });
      const download = await client1.createVaultDownloadUrl(String(upload.file.id));
      expect(download.signedUrl).toContain('sig=');
      expect(await client1.searchVault('receipt')).toHaveLength(1);

      await client1.createAutomationRule({
        name: 'EMI Alert',
        triggerType: 'schedule',
        triggerKey: 'cron.daily',
        actionType: 'send_notification',
      });

      const briefing = await client1.getDailyBriefing();
      expect(briefing.facts.todayExpenseMinor).toBe(45000); // 15000 + 20000 + 10000
      expect((await client1.getDashboard()).greeting).toBeTruthy();
      expect(await client1.getInsights()).toHaveLength(1);
      expect((await client1.exportBackup()).recordCount).toBeGreaterThan(0);

      // Close server #1 completely!
      await server1.close();
      server1Closed = true;

      // 3. Boot brand-new server #2 pointing at the SAME SQLite file on disk
      server2 = new LifeOsBackendServer({ sqlitePath: dbPath, tokenVerifier });
      const { baseUrl: url2 } = await server2.listen(0);
      const client2 = new LifeOsV2Client({
        baseUrl: `${url2}/api/v2`,
        getAccessToken: () => activeToken,
        deviceId: 'vivo-android-1',
      });

      // Verify all data survived server restart!
      expect((await client2.getProfile()).displayName).toBe('Aman');
      expect(await client2.listAccounts()).toHaveLength(1);
      expect(await client2.listTransactions('2026-12')).toHaveLength(3);
      expect((await client2.getFinanceReport('2026-12')).expenseMinor).toBe(45000);
      expect((await client2.getMonthlySalary('2026-12')).workedDays).toBe(2);
      expect(await client2.listAiMemories()).toHaveLength(1);
      expect(await client2.listNotifications()).toHaveLength(1);
      expect((await client2.getSyncStatus('web-1')).totalActiveRecords).toBe(1);

      // Session revocation via logoutAllDevices immediately invalidates active token
      await client2.logoutAllDevices();
      await expect(client2.getProfile()).rejects.toMatchObject({ status: 401 });

      await server2.close();
      server2Closed = true;
    } finally {
      if (!server1Closed) await server1.close().catch(() => undefined);
      if (server2 && !server2Closed) await server2.close().catch(() => undefined);
    }
  });
});
