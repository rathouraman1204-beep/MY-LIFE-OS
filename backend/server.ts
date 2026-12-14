import http, { type IncomingMessage, type ServerResponse } from 'node:http';
import { NexusAiService } from '@backend/modules/ai/nexusAiService';
import { createConfiguredLlmAdapters } from '@backend/modules/ai/llmProviders';
import { BriefingService } from '@backend/modules/analytics/briefingService';
import { AttendanceService } from '@backend/modules/attendance/attendanceService';
import { AuthService } from '@backend/modules/auth/authService';
import { AutomationService } from '@backend/modules/automation/automationService';
import { AiBillingService } from '@backend/modules/billing/aiBillingService';
import { CodingService } from '@backend/modules/coding/codingService';
import { VaultService } from '@backend/modules/files/vaultService';
import { FinanceService } from '@backend/modules/finance/financeService';
import { HabitsService } from '@backend/modules/habits/habitsService';
import { GitHubIntegrationService } from '@backend/modules/integrations/githubService';
import { GmailIntegrationService } from '@backend/modules/integrations/gmailService';
import { NotificationsService } from '@backend/modules/notifications/notificationsService';
import { PersonalCareService } from '@backend/modules/personal-care/personalCareService';
import { PlannerService } from '@backend/modules/planner/plannerService';
import { ProfileService } from '@backend/modules/profile/profileService';
import { ProjectsService } from '@backend/modules/projects/projectsService';
import { SalaryService } from '@backend/modules/salary/salaryService';
import { StudyService } from '@backend/modules/study/studyService';
import { SyncService } from '@backend/modules/sync/syncService';
import { VehiclesService } from '@backend/modules/vehicles/vehiclesService';
import { VoiceService } from '@backend/modules/voice/voiceService';
import { WorkService } from '@backend/modules/work/workService';
import type { AuthContext } from '@backend/shared/authGuard';
import { loadBackendConfig } from '@backend/shared/env';
import { ApiError, toErrorResponse } from '@backend/shared/errors';
import { SlidingWindowRateLimiter } from '@backend/shared/rateLimit';
import { SqliteStoreEngine } from '@backend/shared/repositories/sqliteStoreEngine';
import { BackendStore } from '@backend/shared/store';

export type TokenVerifier = (bearerToken: string) => Promise<AuthContext | null> | AuthContext | null;

export interface LifeOsServerOptions {
  sqlitePath?: string;
  tokenVerifier?: TokenVerifier;
  store?: BackendStore;
}

export class LifeOsBackendServer {
  public readonly store: BackendStore;
  public readonly sqliteEngine?: SqliteStoreEngine;
  private readonly server: http.Server;
  private readonly rateLimiter = new SlidingWindowRateLimiter();
  private readonly verifyToken: TokenVerifier;

  private readonly auth: AuthService;
  private readonly profile: ProfileService;
  private readonly sync: SyncService;
  private readonly finance: FinanceService;
  private readonly work: WorkService;
  private readonly attendance: AttendanceService;
  private readonly salary: SalaryService;
  private readonly study: StudyService;
  private readonly projects: ProjectsService;
  private readonly coding: CodingService;
  private readonly planner: PlannerService;
  private readonly habits: HabitsService;
  private readonly care: PersonalCareService;
  private readonly vehicles: VehiclesService;
  private readonly notifications: NotificationsService;
  private readonly billing: AiBillingService;
  private readonly ai: NexusAiService;
  private readonly voice: VoiceService;
  private readonly briefing: BriefingService;
  private readonly vault: VaultService;
  private readonly gmail: GmailIntegrationService;
  private readonly github: GitHubIntegrationService;
  private readonly automation: AutomationService;

  constructor(options: LifeOsServerOptions = {}) {
    const cfg = loadBackendConfig();
    this.store = options.store ?? new BackendStore();
    if (options.sqlitePath) {
      this.sqliteEngine = new SqliteStoreEngine(options.sqlitePath);
      this.sqliteEngine.loadInto(this.store);
    }

    this.verifyToken =
      options.tokenVerifier ??
      ((token: string) => {
        if (token.startsWith('test-jwt:')) {
          const [, userId, email, sessionId] = token.split(':');
          if (userId && email) {
            return { userId, email, sessionId, role: 'owner' as const };
          }
        }
        return null;
      });

    this.auth = new AuthService(this.store);
    this.profile = new ProfileService(this.store);
    this.sync = new SyncService(this.store);
    this.finance = new FinanceService(this.store);
    this.work = new WorkService(this.store);
    this.attendance = new AttendanceService(this.store);
    this.salary = new SalaryService(this.store);
    this.study = new StudyService(this.store);
    this.projects = new ProjectsService(this.store);
    this.coding = new CodingService(this.store);
    this.planner = new PlannerService(this.store);
    this.habits = new HabitsService(this.store);
    this.care = new PersonalCareService(this.store);
    this.vehicles = new VehiclesService(this.store);
    this.notifications = new NotificationsService(this.store);
    this.billing = new AiBillingService(this.store);
    this.ai = new NexusAiService(this.store, cfg.tokenEncryptionKey, createConfiguredLlmAdapters(cfg));
    this.voice = new VoiceService(this.store);
    this.briefing = new BriefingService(this.store);
    this.vault = new VaultService(this.store, cfg.tokenEncryptionKey);
    this.gmail = new GmailIntegrationService(this.store, cfg.tokenEncryptionKey);
    this.github = new GitHubIntegrationService(this.store, cfg.githubWebhookSecret);
    this.automation = new AutomationService(this.store);

    this.server = http.createServer((req, res) => {
      void this.handleRequest(req, res);
    });
  }

  public async listen(port = 0, host = '127.0.0.1'): Promise<{ port: number; baseUrl: string }> {
    await new Promise<void>((resolve) => {
      this.server.listen(port, host, () => resolve());
    });
    const addr = this.server.address();
    const actualPort = typeof addr === 'object' && addr ? addr.port : port;
    return { port: actualPort, baseUrl: `http://${host}:${actualPort}` };
  }

  public async close(): Promise<void> {
    if (this.sqliteEngine) {
      this.sqliteEngine.flushFrom(this.store);
      this.sqliteEngine.close();
    }
    await new Promise<void>((resolve, reject) => {
      this.server.close((err) => (err ? reject(err) : resolve()));
    });
  }

  private sendJson(res: ServerResponse, status: number, payload: unknown): void {
    res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8' });
    res.end(JSON.stringify(payload));
  }

  private async readJsonBody(req: IncomingMessage): Promise<Record<string, unknown>> {
    const chunks: Buffer[] = [];
    for await (const chunk of req) {
      chunks.push(Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk));
    }
    const raw = Buffer.concat(chunks).toString('utf8').trim();
    if (!raw) return {};
    return JSON.parse(raw) as Record<string, unknown>;
  }

  private async handleRequest(req: IncomingMessage, res: ServerResponse): Promise<void> {
    const requestId = crypto.randomUUID();
    try {
      const url = new URL(req.url ?? '/', 'http://127.0.0.1');
      const path = url.pathname.replace(/^\/api\/v2/, '') || '/';
      const method = (req.method ?? 'GET').toUpperCase();

      if (method === 'GET' && path === '/health') {
        this.sendJson(res, 200, {
          ok: true,
          requestId,
          data: { service: 'life-os-v2-node', status: 'healthy', timestamp: new Date().toISOString() },
        });
        return;
      }

      const authHeader = req.headers.authorization ?? '';
      if (!authHeader.startsWith('Bearer ')) {
        throw new ApiError(401, 'UNAUTHORIZED', 'Missing Bearer access token.');
      }
      const ctx = await this.verifyToken(authHeader.slice(7).trim());
      if (!ctx) {
        throw new ApiError(401, 'UNAUTHORIZED', 'Invalid or expired access token.');
      }
      const authed = this.auth.authorize(ctx);
      this.rateLimiter.check(authed.userId, 300, 60_000);

      const body = method === 'GET' || method === 'DELETE' ? {} : await this.readJsonBody(req);
      let status = 200;
      let data: unknown;

      // Auth & Profile
      if (method === 'POST' && path === '/auth/bootstrap') {
        data = this.auth.bootstrapAccount(authed);
      } else if (method === 'GET' && path === '/auth/sessions') {
        data = this.auth.listSessions(authed);
      } else if (method === 'POST' && path === '/auth/logout-all') {
        data = this.auth.logoutAllDevices(authed);
      } else if (method === 'POST' && path === '/auth/delete-account') {
        data = this.auth.deleteAccount(authed, String(body.confirmationPhrase ?? ''));
      } else if (method === 'GET' && path === '/profile') {
        data = this.profile.getProfile(authed);
      } else if (method === 'PATCH' && path === '/profile') {
        data = this.profile.updateProfile(authed, body);
      } else if (method === 'GET' && path === '/preferences') {
        data = this.profile.getPreferences(authed);
      } else if (method === 'PATCH' && path === '/preferences') {
        data = this.profile.updatePreferences(authed, body);
      } else if (method === 'POST' && path === '/devices') {
        data = this.auth.registerDevice(authed, body);
      }
      // Sync V2
      else if (method === 'POST' && path === '/sync/push') {
        data = await this.sync.push(authed, body);
      } else if (method === 'POST' && path === '/sync/pull') {
        data = this.sync.pull(authed, body);
      } else if (method === 'GET' && path === '/sync/status') {
        data = this.sync.getStatus(authed, url.searchParams.get('deviceId') ?? undefined);
      } else if (method === 'GET' && path === '/sync/conflicts') {
        data = this.sync.listConflicts(authed);
      } else if (method === 'POST' && path.startsWith('/sync/conflicts/') && path.endsWith('/resolve')) {
        const conflictId = path.split('/')[3]!;
        data = this.sync.resolveConflict(authed, conflictId, body);
      }
      // Dashboard, Briefing, Insights
      else if (method === 'GET' && (path === '/briefing' || path === '/dashboard')) {
        data = this.briefing.generateDailyBriefing(authed);
      } else if (method === 'GET' && path === '/insights') {
        data = [{ type: 'briefing_ready', summary: this.briefing.generateDailyBriefing(authed).suggestedNextAction }];
      }
      // Finance
      else if (method === 'GET' && path === '/finance/accounts') {
        data = this.finance.listAccounts(authed);
      } else if (method === 'POST' && path === '/finance/accounts') {
        status = 201;
        data = this.finance.createAccount(authed, body);
      } else if (method === 'GET' && path === '/finance/transactions') {
        data = this.finance.listTransactions(authed, {
          month: url.searchParams.get('month') ?? undefined,
          date: url.searchParams.get('date') ?? undefined,
        });
      } else if (method === 'POST' && path === '/finance/transactions') {
        status = 201;
        data = this.finance.createTransaction(authed, body);
      } else if (method === 'POST' && path === '/finance/budgets') {
        data = this.finance.upsertBudget(authed, body);
      } else if (method === 'GET' && path === '/finance/reports') {
        data = this.finance.getMonthlyReport(
          authed,
          url.searchParams.get('month') ?? new Date().toISOString().slice(0, 7),
        );
      }
      // Work, Attendance, Salary, Geofencing
      else if (method === 'POST' && path === '/work/attendance') {
        data = this.attendance.upsertWorkDay(authed, body);
      } else if (method === 'GET' && path === '/work/salary') {
        data = this.salary.calculateMonthlyPayroll(
          authed,
          url.searchParams.get('month') ?? new Date().toISOString().slice(0, 7),
        );
      } else if (method === 'POST' && path === '/work/geofence') {
        status = 201;
        data = this.work.registerWorkplace(authed, body);
      } else if (method === 'GET' && path === '/work/geofence') {
        data = this.work.listWorkplaces(authed);
      } else if (method === 'POST' && path === '/work/geofence/events') {
        data = this.attendance.processGeofenceEvent(authed, body);
      }
      // Growth, Planner, Habits, Care, Vehicles
      else if (method === 'POST' && path === '/projects') {
        status = 201;
        data = this.projects.createProject(authed, body as { title: string });
      } else if (method === 'GET' && path === '/projects') {
        data = this.projects.listProjects(authed);
      } else if (method === 'POST' && path === '/tasks') {
        status = 201;
        data = this.planner.createTask(authed, body as { title: string; date: string });
      } else if (method === 'GET' && path === '/tasks') {
        data = this.planner.listTasks(authed);
      } else if (method === 'POST' && path === '/habits') {
        status = 201;
        data = this.habits.createHabit(authed, body as { name: string });
      } else if (method === 'POST' && path === '/coding') {
        status = 201;
        data = this.coding.logCodingSession(authed, body as { language: string; durationMinutes: number });
      } else if (method === 'POST' && path === '/study/subjects') {
        status = 201;
        data = this.study.createSubject(authed, body as { name: string });
      } else if (method === 'POST' && path === '/care/sleep') {
        status = 201;
        data = this.care.logSleep(authed, body as { sleepStart: string; sleepEnd: string });
      } else if (method === 'POST' && path === '/vehicles') {
        status = 201;
        data = this.vehicles.registerVehicle(authed, body as { name: string });
      }
      // Notifications & Reminders
      else if (method === 'GET' && path === '/notifications') {
        data = this.notifications.listNotifications(authed);
      } else if (method === 'PUT' && path === '/notifications/preferences') {
        data = this.notifications.updatePreference(authed, body.category as never, body as never);
      } else if (method === 'POST' && path === '/reminders') {
        status = 201;
        data = this.notifications.scheduleNotification(authed, body as never);
      }
      // NEXUS AI & Voice
      else if (method === 'POST' && (path === '/ai/commands' || path === '/ai/chat')) {
        data = await this.ai.handleCommand(authed, body);
      } else if (method === 'GET' && path === '/ai/budget') {
        data = this.billing.getStatus(authed);
      } else if (method === 'POST' && path === '/ai/memory') {
        status = 201;
        data = this.ai.addMemory(authed, body as { memoryKey: string; content: string; category?: string });
      } else if (method === 'GET' && path === '/ai/memory') {
        data = this.ai.listMemories(authed);
      } else if (method === 'POST' && path === '/voice') {
        data = await this.voice.processVoiceCommand(authed, body);
      }
      // Files, Search, Automations, Integrations, Backups
      else if (method === 'POST' && path === '/files/upload-url') {
        data = this.vault.requestUpload(authed, body);
      } else if (method === 'POST' && path === '/files/download-url') {
        data = this.vault.createExpiringSignedUrl(authed, String(body.fileId ?? ''));
      } else if (method === 'GET' && path === '/search') {
        data = this.vault.search(authed, url.searchParams.get('q') ?? '');
      } else if (method === 'POST' && path === '/automations') {
        status = 201;
        data = this.automation.createRule(authed, body);
      } else if (method === 'POST' && path === '/backups/export') {
        data = this.auth.exportAccountData(authed);
      } else if (method === 'GET' && path === '/integrations/gmail') {
        data = Array.from(this.store.emailTriageItems.values()).filter((e) => e.userId === authed.userId);
      } else if (method === 'GET' && path === '/integrations/github') {
        data = Array.from(this.store.githubRepos.values()).filter((r) => r.userId === authed.userId);
      } else {
        throw new ApiError(404, 'NOT_FOUND', `Route ${method} ${path} not found.`);
      }

      // Persist SQLite state on any mutating request so restarts never lose state
      if (this.sqliteEngine && method !== 'GET') {
        this.sqliteEngine.flushFrom(this.store);
      }

      this.sendJson(res, status, { ok: true, data, requestId });
    } catch (err) {
      const formatted = toErrorResponse(err, requestId);
      this.sendJson(res, formatted.status, formatted.body);
    }
  }
}
