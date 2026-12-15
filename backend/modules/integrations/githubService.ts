import type { AuthContext } from '@backend/shared/authGuard';
import { verifyHmacSha256 } from '@backend/shared/crypto';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type GitHubEventRow, type GitHubRepoRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { NotificationsService } from '@backend/modules/notifications/notificationsService';

export class GitHubIntegrationService {
  private readonly auth: AuthService;
  private readonly notifications: NotificationsService;

  constructor(
    private readonly store: BackendStore,
    private readonly webhookSecret: string,
  ) {
    this.auth = new AuthService(store);
    this.notifications = new NotificationsService(store);
  }

  public connectRepo(
    ctx: AuthContext,
    input: { repoFullName: string; projectId?: string; defaultBranch?: string },
  ): GitHubRepoRow {
    const authed = this.auth.authorize(ctx);
    const repo: GitHubRepoRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      projectId: input.projectId,
      repoFullName: input.repoFullName,
      defaultBranch: input.defaultBranch ?? 'main',
      openIssuesCount: 0,
      openPrsCount: 0,
      lastBuildStatus: 'unknown',
    };
    this.store.githubRepos.set(repo.id, repo);
    return repo;
  }

  public processWebhook(params: {
    userId: string;
    rawBody: string;
    signatureHeader: string | undefined;
    deliveryId: string | undefined;
    eventType: string | undefined;
  }): { deduplicated: boolean; event?: GitHubEventRow; alertNotificationId?: string } {
    if (!verifyHmacSha256(params.rawBody, this.webhookSecret, params.signatureHeader)) {
      throw new ApiError(401, 'INVALID_WEBHOOK_SIGNATURE', 'Invalid GitHub webhook signature.');
    }

    const deliveryId = params.deliveryId ?? '';
    if (!deliveryId) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Missing X-GitHub-Delivery header.');
    }

    const duplicate = this.store.githubEvents.find(
      (e) => e.userId === params.userId && e.deliveryId === deliveryId,
    );
    if (duplicate) {
      return { deduplicated: true, event: duplicate };
    }

    const payload = JSON.parse(params.rawBody) as Record<string, unknown>;
    const repoObj = payload.repository as Record<string, unknown> | undefined;
    const repoName = String(repoObj?.full_name ?? 'unknown/repo');
    const repo = Array.from(this.store.githubRepos.values()).find(
      (r) => r.userId === params.userId && r.repoFullName === repoName,
    );

    const eventType = params.eventType ?? 'unknown';
    let conclusion: string | undefined;
    let summary = `${eventType} on ${repoName}`;
    let externalUrl: string | undefined;
    let alertNotificationId: string | undefined;

    if (eventType === 'workflow_run') {
      const wf = (payload.workflow_run ?? {}) as Record<string, unknown>;
      conclusion = String(wf.conclusion ?? '');
      const wfName = String(wf.name ?? 'CI Workflow');
      externalUrl = typeof wf.html_url === 'string' ? wf.html_url : undefined;
      summary = `${wfName} ${conclusion || 'updated'} on ${repoName}`;
      if (repo) {
        repo.lastBuildStatus = conclusion === 'failure' ? 'failure' : conclusion === 'success' ? 'success' : 'in_progress';
      }
      if (conclusion === 'failure') {
        const { notification } = this.notifications.scheduleNotification(
          { userId: params.userId, email: '', role: 'owner' },
          {
            category: 'github_build_failed',
            title: `${repoName} build failed`,
            body: `${wfName} failed. Tap to view logs or explain error.`,
            deepLink: `/projects?repo=${encodeURIComponent(repoName)}`,
            priority: 'high',
            dedupeKey: `github:${deliveryId}`,
            scheduledFor: new Date().toISOString(),
          },
        );
        alertNotificationId = notification.id;
      }
    } else if (eventType === 'push') {
      if (repo) repo.lastCommitAt = new Date().toISOString();
    }

    const event: GitHubEventRow = {
      id: crypto.randomUUID(),
      userId: params.userId,
      repoId: repo?.id,
      deliveryId,
      eventType,
      conclusion,
      summary,
      externalUrl,
      occurredAt: new Date().toISOString(),
    };
    this.store.githubEvents.push(event);

    return { deduplicated: false, event, alertNotificationId };
  }
}
