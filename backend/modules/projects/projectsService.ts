import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type ProjectRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class ProjectsService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public createProject(
    ctx: AuthContext,
    input: {
      title: string;
      stage?: ProjectRow['stage'];
      githubUrl?: string;
      deadline?: string;
      techStack?: string[];
      pendingFeatures?: string[];
    },
  ): ProjectRow {
    const authed = this.auth.authorize(ctx);
    if (!input.title.trim()) throw new ApiError(400, 'VALIDATION_ERROR', 'Project title is required.');
    const now = new Date().toISOString();
    const id = crypto.randomUUID();
    const project: ProjectRow = {
      id,
      userId: authed.userId,
      title: input.title.trim(),
      stage: input.stage ?? 'planning',
      githubUrl: input.githubUrl,
      deadline: input.deadline,
      techStack: input.techStack ?? [],
      milestones: [],
      pendingFeatures: (input.pendingFeatures ?? []).map((title) => ({
        id: crypto.randomUUID(),
        title,
        status: 'backlog',
      })),
      lastActivityAt: now,
      inactivityAlertDays: 14,
      updatedAt: now,
    };
    this.store.projects.set(`${authed.userId}:${id}`, project);
    return project;
  }

  public listProjects(ctx: AuthContext): ProjectRow[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.projects.values()).filter((p) => p.userId === authed.userId);
  }

  public getPendingFeatures(ctx: AuthContext, projectTitleQuery?: string): Array<{
    projectId: string;
    projectTitle: string;
    featureId: string;
    featureTitle: string;
    status: string;
  }> {
    const projects = this.listProjects(ctx).filter((p) =>
      projectTitleQuery
        ? p.title.toLowerCase().includes(projectTitleQuery.toLowerCase())
        : true,
    );

    const out: Array<{
      projectId: string;
      projectTitle: string;
      featureId: string;
      featureTitle: string;
      status: string;
    }> = [];

    for (const p of projects) {
      for (const f of p.pendingFeatures) {
        if (f.status !== 'done') {
          out.push({
            projectId: p.id,
            projectTitle: p.title,
            featureId: f.id,
            featureTitle: f.title,
            status: f.status,
          });
        }
      }
    }
    return out;
  }

  public detectInactiveProjects(ctx: AuthContext, nowMs = Date.now()): ProjectRow[] {
    return this.listProjects(ctx).filter((p) => {
      if (p.stage === 'completed') return false;
      const ageDays = (nowMs - Date.parse(p.lastActivityAt)) / 86_400_000;
      return ageDays >= p.inactivityAlertDays;
    });
  }
}
