import { DatabaseSync } from 'node:sqlite';
import type { BackendStore } from '@backend/shared/store';

const SQLITE_SCHEMA_SQL = `
PRAGMA foreign_keys = ON;
PRAGMA journal_mode = WAL;

CREATE TABLE IF NOT EXISTS meta_state (
  key TEXT PRIMARY KEY,
  value TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS profiles (
  user_id TEXT PRIMARY KEY,
  email TEXT NOT NULL,
  display_name TEXT NOT NULL,
  tagline TEXT NOT NULL,
  currency TEXT NOT NULL,
  timezone TEXT NOT NULL,
  wake_time TEXT,
  sleep_time TEXT,
  mfa_enabled INTEGER NOT NULL DEFAULT 0,
  updated_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS user_devices (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  device_fingerprint TEXT NOT NULL,
  platform TEXT NOT NULL,
  device_name TEXT NOT NULL,
  timezone TEXT NOT NULL,
  has_fcm_token INTEGER NOT NULL DEFAULT 0,
  has_web_push INTEGER NOT NULL DEFAULT 0,
  is_active INTEGER NOT NULL DEFAULT 1,
  last_seen_at TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  UNIQUE(user_id, device_fingerprint)
);

CREATE TABLE IF NOT EXISTS user_sessions (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  device_id TEXT,
  is_current INTEGER NOT NULL DEFAULT 0,
  last_seen_at TEXT NOT NULL,
  revoked_at TEXT,
  created_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS life_os_records (
  user_id TEXT NOT NULL,
  table_name TEXT NOT NULL,
  record_id TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  version INTEGER NOT NULL DEFAULT 1,
  server_seq INTEGER NOT NULL,
  device_id TEXT,
  idempotency_key TEXT,
  updated_at TEXT NOT NULL,
  deleted_at TEXT,
  PRIMARY KEY (user_id, table_name, record_id)
);

CREATE TABLE IF NOT EXISTS sync_cursors (
  user_id TEXT NOT NULL,
  device_id TEXT NOT NULL,
  last_server_seq INTEGER NOT NULL DEFAULT 0,
  PRIMARY KEY (user_id, device_id)
);

CREATE TABLE IF NOT EXISTS sync_conflicts (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  table_name TEXT NOT NULL,
  record_id TEXT NOT NULL,
  status TEXT NOT NULL,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS financial_accounts (
  user_id TEXT NOT NULL,
  id TEXT NOT NULL,
  name TEXT NOT NULL,
  type TEXT NOT NULL,
  opening_balance_minor INTEGER NOT NULL,
  currency TEXT NOT NULL,
  is_archived INTEGER NOT NULL DEFAULT 0,
  deleted_at TEXT,
  payload_json TEXT NOT NULL,
  PRIMARY KEY (user_id, id)
);

CREATE TABLE IF NOT EXISTS transactions (
  user_id TEXT NOT NULL,
  id TEXT NOT NULL,
  type TEXT NOT NULL CHECK (type IN ('income', 'expense', 'transfer')),
  amount_minor INTEGER NOT NULL CHECK (amount_minor > 0),
  account_id TEXT NOT NULL,
  to_account_id TEXT,
  tx_date TEXT NOT NULL,
  import_hash TEXT,
  deleted_at TEXT,
  payload_json TEXT NOT NULL,
  PRIMARY KEY (user_id, id),
  FOREIGN KEY (user_id, account_id) REFERENCES financial_accounts(user_id, id) ON DELETE RESTRICT
);

CREATE UNIQUE INDEX IF NOT EXISTS idx_sqlite_tx_import_hash
  ON transactions(user_id, import_hash)
  WHERE import_hash IS NOT NULL AND deleted_at IS NULL;

CREATE TABLE IF NOT EXISTS work_days (
  user_id TEXT NOT NULL,
  id TEXT NOT NULL,
  status TEXT NOT NULL,
  units REAL NOT NULL CHECK (units IN (0.5, 1.0)),
  payload_json TEXT NOT NULL,
  PRIMARY KEY (user_id, id)
);

CREATE TABLE IF NOT EXISTS ai_budget_configs (
  user_id TEXT PRIMARY KEY,
  monthly_limit_paise INTEGER NOT NULL CHECK (monthly_limit_paise >= 0),
  emergency_disable INTEGER NOT NULL DEFAULT 0,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS ai_usage_ledger (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  billing_month TEXT NOT NULL,
  feature_bucket TEXT NOT NULL,
  status TEXT NOT NULL,
  actual_paise INTEGER NOT NULL,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS ai_memories (
  user_id TEXT NOT NULL,
  memory_key TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  PRIMARY KEY (user_id, memory_key)
);

CREATE TABLE IF NOT EXISTS scheduled_notifications (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  dedupe_key TEXT,
  status TEXT NOT NULL,
  scheduled_for TEXT NOT NULL,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS automation_rules (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  trigger_key TEXT NOT NULL,
  is_enabled INTEGER NOT NULL,
  payload_json TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS automation_executions (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL,
  rule_id TEXT NOT NULL,
  idempotency_key TEXT NOT NULL,
  status TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  UNIQUE(user_id, rule_id, idempotency_key)
);

CREATE TABLE IF NOT EXISTS domain_collections (
  collection_name TEXT NOT NULL,
  item_key TEXT NOT NULL,
  payload_json TEXT NOT NULL,
  PRIMARY KEY (collection_name, item_key)
);
`;

/**
 * Real SQLite database engine (`node:sqlite`) providing relational DDL, constraints,
 * foreign keys, and full disk persistence across process/server restarts.
 */
export class SqliteStoreEngine {
  private readonly db: DatabaseSync;

  constructor(public readonly dbPath: string) {
    this.db = new DatabaseSync(dbPath);
    this.db.exec(SQLITE_SCHEMA_SQL);
  }

  public close(): void {
    this.db.close();
  }

  public getRawDb(): DatabaseSync {
    return this.db;
  }

  public loadInto(store: BackendStore): void {
    const seqRow = this.db.prepare(`SELECT value FROM meta_state WHERE key = 'seqCounter'`).get() as
      | { value: string }
      | undefined;
    if (seqRow) store.seqCounter = Number(seqRow.value) || 0;

    const modeRow = this.db.prepare(`SELECT value FROM meta_state WHERE key = 'ownerMode'`).get() as
      | { value: string }
      | undefined;
    if (modeRow) {
      store.ownerMode = modeRow.value === 'multi_user' ? 'multi_user' : 'single_owner';
    }

    const loadJsonRows = (table: string): Array<{ payload_json: string }> =>
      this.db.prepare(`SELECT payload_json FROM ${table}`).all() as Array<{ payload_json: string }>;

    for (const row of this.db.prepare(`SELECT * FROM profiles`).all() as Array<Record<string, unknown>>) {
      store.profiles.set(String(row.user_id), {
        userId: String(row.user_id),
        email: String(row.email),
        displayName: String(row.display_name),
        tagline: String(row.tagline),
        currency: String(row.currency),
        timezone: String(row.timezone),
        wakeTime: row.wake_time ? String(row.wake_time) : undefined,
        sleepTime: row.sleep_time ? String(row.sleep_time) : undefined,
        mfaEnabled: Boolean(row.mfa_enabled),
        updatedAt: String(row.updated_at),
      });
    }

    for (const row of loadJsonRows('user_devices')) {
      const dev = JSON.parse(row.payload_json);
      store.devices.set(dev.id, dev);
    }

    for (const row of this.db.prepare(`SELECT * FROM user_sessions`).all() as Array<Record<string, unknown>>) {
      const id = String(row.id);
      store.sessions.set(id, {
        id,
        userId: String(row.user_id),
        deviceId: row.device_id ? String(row.device_id) : undefined,
        isCurrent: Boolean(row.is_current),
        lastSeenAt: String(row.last_seen_at),
        revokedAt: row.revoked_at ? String(row.revoked_at) : undefined,
        createdAt: String(row.created_at),
      });
      if (row.revoked_at) store.revokedSessionIds.add(id);
    }

    for (const row of loadJsonRows('life_os_records')) {
      const rec = JSON.parse(row.payload_json);
      store.syncRecords.set(`${rec.userId}:${rec.tableName}:${rec.recordId}`, rec);
    }
    for (const row of this.db.prepare(`SELECT * FROM sync_cursors`).all() as Array<Record<string, unknown>>) {
      store.syncCursors.set(`${row.user_id}:${row.device_id}`, Number(row.last_server_seq));
    }
    for (const row of loadJsonRows('sync_conflicts')) {
      const c = JSON.parse(row.payload_json);
      store.syncConflicts.set(c.id, c);
    }

    for (const row of loadJsonRows('financial_accounts')) {
      const a = JSON.parse(row.payload_json);
      store.accounts.set(`${a.userId}:${a.id}`, a);
    }
    for (const row of loadJsonRows('transactions')) {
      const t = JSON.parse(row.payload_json);
      store.transactions.set(`${t.userId}:${t.id}`, t);
    }
    for (const row of loadJsonRows('work_days')) {
      const wd = JSON.parse(row.payload_json);
      store.workDays.set(`${wd.userId}:${wd.id}`, wd);
    }
    for (const row of loadJsonRows('ai_budget_configs')) {
      const cfg = JSON.parse(row.payload_json);
      store.aiBudgetConfigs.set(cfg.userId, cfg);
    }
    for (const row of loadJsonRows('ai_usage_ledger')) {
      store.aiUsageLedger.push(JSON.parse(row.payload_json));
    }
    for (const row of loadJsonRows('ai_memories')) {
      const m = JSON.parse(row.payload_json);
      store.aiMemories.set(`${m.userId}:${m.memoryKey}`, m);
    }
    for (const row of loadJsonRows('scheduled_notifications')) {
      const n = JSON.parse(row.payload_json);
      store.scheduledNotifications.set(n.id, n);
    }
    for (const row of loadJsonRows('automation_rules')) {
      const r = JSON.parse(row.payload_json);
      store.automationRules.set(r.id, r);
    }
    for (const row of loadJsonRows('automation_executions')) {
      store.automationExecutions.push(JSON.parse(row.payload_json));
    }

    // Load remaining domain collections
    for (const row of this.db
      .prepare(`SELECT collection_name, item_key, payload_json FROM domain_collections`)
      .all() as Array<{ collection_name: string; item_key: string; payload_json: string }>) {
      const val = JSON.parse(row.payload_json);
      switch (row.collection_name) {
        case 'allowlistEmails': store.allowlistEmails.add(val); break;
        case 'allowlistUserIds': store.allowlistUserIds.add(val); break;
        case 'preferences': store.preferences.set(row.item_key, val); break;
        case 'budgets': store.budgets.set(row.item_key, val); break;
        case 'loans': store.loans.set(row.item_key, val); break;
        case 'loanPayments': store.loanPayments.push(val); break;
        case 'savingsGoals': store.savingsGoals.set(row.item_key, val); break;
        case 'subscriptions': store.subscriptions.set(row.item_key, val); break;
        case 'workplaces': store.workplaces.set(row.item_key, val); break;
        case 'workSettings': store.workSettings.set(row.item_key, val); break;
        case 'attendanceEvents': store.attendanceEvents.push(val); break;
        case 'salaryAdjustments': store.salaryAdjustments.push(val); break;
        case 'geofenceEvents': store.geofenceEvents.push(val); break;
        case 'subjects': store.subjects.set(row.item_key, val); break;
        case 'learningNodes': store.learningNodes.set(row.item_key, val); break;
        case 'studySessions': store.studySessions.push(val); break;
        case 'projects': store.projects.set(row.item_key, val); break;
        case 'codingSessions': store.codingSessions.push(val); break;
        case 'tasks': store.tasks.set(row.item_key, val); break;
        case 'habits': store.habits.set(row.item_key, val); break;
        case 'habitLogs': store.habitLogs.push(val); break;
        case 'careRoutines': store.careRoutines.set(row.item_key, val); break;
        case 'sleepRecords': store.sleepRecords.push(val); break;
        case 'vehicles': store.vehicles.set(row.item_key, val); break;
        case 'fuelLogs': store.fuelLogs.push(val); break;
        case 'notificationPreferences': store.notificationPreferences.set(row.item_key, val); break;
        case 'integrationConnections': store.integrationConnections.set(row.item_key, val); break;
        case 'emailTriageItems': store.emailTriageItems.set(row.item_key, val); break;
        case 'githubRepos': store.githubRepos.set(row.item_key, val); break;
        case 'githubEvents': store.githubEvents.push(val); break;
        case 'vaultFiles': store.vaultFiles.set(row.item_key, val); break;
        case 'voiceCommands': store.voiceCommands.set(row.item_key, val); break;
        case 'auditLogs': store.auditLogs.push(val); break;
        default: break;
      }
    }
  }

  public flushFrom(store: BackendStore): void {
    this.db.exec('BEGIN IMMEDIATE');
    try {
      const clearTables = [
        'profiles', 'user_devices', 'user_sessions', 'life_os_records', 'sync_cursors',
        'sync_conflicts', 'transactions', 'financial_accounts', 'work_days',
        'ai_budget_configs', 'ai_usage_ledger', 'ai_memories', 'scheduled_notifications',
        'automation_executions', 'automation_rules', 'domain_collections',
      ];
      for (const tbl of clearTables) {
        this.db.exec(`DELETE FROM ${tbl}`);
      }

      const metaStmt = this.db.prepare(`INSERT OR REPLACE INTO meta_state (key, value) VALUES (?, ?)`);
      metaStmt.run('seqCounter', String(store.seqCounter));
      metaStmt.run('ownerMode', store.ownerMode);

      const profStmt = this.db.prepare(
        `INSERT INTO profiles (user_id, email, display_name, tagline, currency, timezone, wake_time, sleep_time, mfa_enabled, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      );
      for (const p of store.profiles.values()) {
        profStmt.run(p.userId, p.email, p.displayName, p.tagline, p.currency, p.timezone, p.wakeTime ?? null, p.sleepTime ?? null, p.mfaEnabled ? 1 : 0, p.updatedAt);
      }

      const devStmt = this.db.prepare(
        `INSERT INTO user_devices (id, user_id, device_fingerprint, platform, device_name, timezone, has_fcm_token, has_web_push, is_active, last_seen_at, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      );
      for (const d of store.devices.values()) {
        devStmt.run(d.id, d.userId, d.deviceFingerprint, d.platform, d.deviceName, d.timezone, d.hasFcmToken ? 1 : 0, d.hasWebPush ? 1 : 0, d.isActive ? 1 : 0, d.lastSeenAt, JSON.stringify(d));
      }

      const sessStmt = this.db.prepare(
        `INSERT INTO user_sessions (id, user_id, device_id, is_current, last_seen_at, revoked_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)`,
      );
      for (const s of store.sessions.values()) {
        sessStmt.run(s.id, s.userId, s.deviceId ?? null, s.isCurrent ? 1 : 0, s.lastSeenAt, s.revokedAt ?? null, s.createdAt);
      }

      const syncStmt = this.db.prepare(
        `INSERT INTO life_os_records (user_id, table_name, record_id, payload_json, version, server_seq, device_id, idempotency_key, updated_at, deleted_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      );
      for (const r of store.syncRecords.values()) {
        syncStmt.run(r.userId, r.tableName, r.recordId, JSON.stringify(r), r.version, r.serverSeq, r.deviceId ?? null, r.idempotencyKey ?? null, r.updatedAt, r.deletedAt);
      }

      const curStmt = this.db.prepare(`INSERT INTO sync_cursors (user_id, device_id, last_server_seq) VALUES (?, ?, ?)`);
      for (const [k, seq] of store.syncCursors.entries()) {
        const idx = k.indexOf(':');
        curStmt.run(k.slice(0, idx), k.slice(idx + 1), seq);
      }

      const confStmt = this.db.prepare(`INSERT INTO sync_conflicts (id, user_id, table_name, record_id, status, payload_json) VALUES (?, ?, ?, ?, ?, ?)`);
      for (const c of store.syncConflicts.values()) {
        confStmt.run(c.id, c.userId, c.tableName, c.recordId, c.status, JSON.stringify(c));
      }

      const accStmt = this.db.prepare(
        `INSERT INTO financial_accounts (user_id, id, name, type, opening_balance_minor, currency, is_archived, deleted_at, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      );
      for (const a of store.accounts.values()) {
        accStmt.run(a.userId, a.id, a.name, a.type, a.openingBalanceMinor, a.currency, a.isArchived ? 1 : 0, a.deletedAt ?? null, JSON.stringify(a));
      }

      const txStmt = this.db.prepare(
        `INSERT INTO transactions (user_id, id, type, amount_minor, account_id, to_account_id, tx_date, import_hash, deleted_at, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      );
      for (const t of store.transactions.values()) {
        txStmt.run(t.userId, t.id, t.type, t.amountMinor, t.accountId, t.toAccountId ?? null, t.date, t.importHash ?? null, t.deletedAt ?? null, JSON.stringify(t));
      }

      const wdStmt = this.db.prepare(`INSERT INTO work_days (user_id, id, status, units, payload_json) VALUES (?, ?, ?, ?, ?)`);
      for (const w of store.workDays.values()) {
        wdStmt.run(w.userId, w.id, w.status, w.units, JSON.stringify(w));
      }

      const cfgStmt = this.db.prepare(`INSERT INTO ai_budget_configs (user_id, monthly_limit_paise, emergency_disable, payload_json) VALUES (?, ?, ?, ?)`);
      for (const c of store.aiBudgetConfigs.values()) {
        cfgStmt.run(c.userId, c.monthlyLimitPaise, c.emergencyDisable ? 1 : 0, JSON.stringify(c));
      }

      const ledgerStmt = this.db.prepare(`INSERT INTO ai_usage_ledger (id, user_id, billing_month, feature_bucket, status, actual_paise, payload_json) VALUES (?, ?, ?, ?, ?, ?, ?)`);
      for (const l of store.aiUsageLedger) {
        ledgerStmt.run(l.id, l.userId, l.billingMonth, l.featureBucket, l.status, l.actualPaise, JSON.stringify(l));
      }

      const memStmt = this.db.prepare(`INSERT INTO ai_memories (user_id, memory_key, payload_json) VALUES (?, ?, ?)`);
      for (const m of store.aiMemories.values()) {
        memStmt.run(m.userId, m.memoryKey, JSON.stringify(m));
      }

      const notifStmt = this.db.prepare(`INSERT INTO scheduled_notifications (id, user_id, dedupe_key, status, scheduled_for, payload_json) VALUES (?, ?, ?, ?, ?, ?)`);
      for (const n of store.scheduledNotifications.values()) {
        notifStmt.run(n.id, n.userId, n.dedupeKey ?? null, n.status, n.scheduledFor, JSON.stringify(n));
      }

      const ruleStmt = this.db.prepare(`INSERT INTO automation_rules (id, user_id, trigger_key, is_enabled, payload_json) VALUES (?, ?, ?, ?, ?)`);
      for (const r of store.automationRules.values()) {
        ruleStmt.run(r.id, r.userId, r.triggerKey, r.isEnabled ? 1 : 0, JSON.stringify(r));
      }

      const execStmt = this.db.prepare(`INSERT INTO automation_executions (id, user_id, rule_id, idempotency_key, status, payload_json) VALUES (?, ?, ?, ?, ?, ?)`);
      for (const e of store.automationExecutions) {
        execStmt.run(e.id, e.userId, e.ruleId, e.idempotencyKey, e.status, JSON.stringify(e));
      }

      const colStmt = this.db.prepare(`INSERT INTO domain_collections (collection_name, item_key, payload_json) VALUES (?, ?, ?)`);
      const saveMap = (name: string, m: Map<string, unknown>) => {
        for (const [k, v] of m.entries()) colStmt.run(name, k, JSON.stringify(v));
      };
      const saveArr = (name: string, arr: unknown[]) => {
        arr.forEach((v, idx) => colStmt.run(name, String(idx), JSON.stringify(v)));
      };

      for (const e of store.allowlistEmails) colStmt.run('allowlistEmails', e, JSON.stringify(e));
      for (const id of store.allowlistUserIds) colStmt.run('allowlistUserIds', id, JSON.stringify(id));
      saveMap('preferences', store.preferences);
      saveMap('budgets', store.budgets);
      saveMap('loans', store.loans);
      saveArr('loanPayments', store.loanPayments);
      saveMap('savingsGoals', store.savingsGoals);
      saveMap('subscriptions', store.subscriptions);
      saveMap('workplaces', store.workplaces);
      saveMap('workSettings', store.workSettings);
      saveArr('attendanceEvents', store.attendanceEvents);
      saveArr('salaryAdjustments', store.salaryAdjustments);
      saveArr('geofenceEvents', store.geofenceEvents);
      saveMap('subjects', store.subjects);
      saveMap('learningNodes', store.learningNodes);
      saveArr('studySessions', store.studySessions);
      saveMap('projects', store.projects);
      saveArr('codingSessions', store.codingSessions);
      saveMap('tasks', store.tasks);
      saveMap('habits', store.habits);
      saveArr('habitLogs', store.habitLogs);
      saveMap('careRoutines', store.careRoutines);
      saveArr('sleepRecords', store.sleepRecords);
      saveMap('vehicles', store.vehicles);
      saveArr('fuelLogs', store.fuelLogs);
      saveMap('notificationPreferences', store.notificationPreferences);
      saveMap('integrationConnections', store.integrationConnections);
      saveMap('emailTriageItems', store.emailTriageItems);
      saveMap('githubRepos', store.githubRepos);
      saveArr('githubEvents', store.githubEvents);
      saveMap('vaultFiles', store.vaultFiles);
      saveMap('voiceCommands', store.voiceCommands);
      saveArr('auditLogs', store.auditLogs);

      this.db.exec('COMMIT');
    } catch (err) {
      this.db.exec('ROLLBACK');
      throw err;
    }
  }
}
