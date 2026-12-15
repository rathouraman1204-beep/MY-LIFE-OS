import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type PlannerTaskRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';

export class PlannerService {
  private readonly auth: AuthService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
  }

  public createTask(
    ctx: AuthContext,
    input: {
      title: string;
      category?: string;
      priority?: 'low' | 'medium' | 'high';
      date: string;
      startTime?: string;
      endTime?: string;
      crossesMidnight?: boolean;
      blockType?: PlannerTaskRow['blockType'];
    },
  ): PlannerTaskRow {
    const authed = this.auth.authorize(ctx);
    if (!input.title.trim()) throw new ApiError(400, 'VALIDATION_ERROR', 'Task title is required.');
    const id = crypto.randomUUID();
    const row: PlannerTaskRow = {
      id,
      userId: authed.userId,
      title: input.title.trim(),
      category: input.category ?? 'Personal',
      priority: input.priority ?? 'medium',
      status: 'todo',
      date: input.date,
      startTime: input.startTime,
      endTime: input.endTime,
      crossesMidnight: input.crossesMidnight ?? false,
      blockType: input.blockType ?? 'task',
      order: 0,
      updatedAt: new Date().toISOString(),
    };
    this.store.tasks.set(`${authed.userId}:${id}`, row);
    return row;
  }

  public listTasks(ctx: AuthContext, date?: string): PlannerTaskRow[] {
    const authed = this.auth.authorize(ctx);
    return Array.from(this.store.tasks.values()).filter(
      (t) => t.userId === authed.userId && (!date || t.date === date),
    );
  }

  public updateTaskStatus(ctx: AuthContext, taskId: string, status: PlannerTaskRow['status']): PlannerTaskRow {
    const authed = this.auth.authorize(ctx);
    const task = this.store.tasks.get(`${authed.userId}:${taskId}`);
    if (!task) throw new ApiError(404, 'NOT_FOUND', 'Task not found.');
    task.status = status;
    task.updatedAt = new Date().toISOString();
    return task;
  }
}
