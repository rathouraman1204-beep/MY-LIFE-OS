import { automationRuleSchema } from '@contracts/schemas';
import type { AuthContext } from '@backend/shared/authGuard';
import { ApiError } from '@backend/shared/errors';
import { BackendStore, type AutomationExecutionRow, type AutomationRuleRow } from '@backend/shared/store';
import { AuthService } from '@backend/modules/auth/authService';
import { NotificationsService } from '@backend/modules/notifications/notificationsService';

export class AutomationService {
  private readonly auth: AuthService;
  private readonly notifications: NotificationsService;

  constructor(private readonly store: BackendStore) {
    this.auth = new AuthService(store);
    this.notifications = new NotificationsService(store);
  }

  public createRule(ctx: AuthContext, input: unknown): AutomationRuleRow {
    const authed = this.auth.authorize(ctx);
    const parsed = automationRuleSchema.safeParse(input);
    if (!parsed.success) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Invalid automation rule payload.', {
        issues: parsed.error.issues,
      });
    }
    const rule: AutomationRuleRow = {
      id: crypto.randomUUID(),
      userId: authed.userId,
      ...parsed.data,
    };
    this.store.automationRules.set(rule.id, rule);
    return rule;
  }

  private evaluateConditions(
    conditions: AutomationRuleRow['conditions'],
    payload: Record<string, unknown>,
  ): boolean {
    for (const cond of conditions) {
      const actual = payload[cond.field];
      switch (cond.op) {
        case 'eq':
          if (actual !== cond.value) return false;
          break;
        case 'neq':
          if (actual === cond.value) return false;
          break;
        case 'gt':
          if (Number(actual) <= Number(cond.value)) return false;
          break;
        case 'gte':
          if (Number(actual) < Number(cond.value)) return false;
          break;
        case 'lt':
          if (Number(actual) >= Number(cond.value)) return false;
          break;
        case 'lte':
          if (Number(actual) > Number(cond.value)) return false;
          break;
        case 'contains':
          if (!String(actual ?? '').includes(String(cond.value))) return false;
          break;
        default:
          return false;
      }
    }
    return true;
  }

  public triggerEvent(
    ctx: AuthContext,
    triggerKey: string,
    payload: Record<string, unknown>,
    idempotencyKey: string,
    depth = 0,
  ): AutomationExecutionRow[] {
    const authed = this.auth.authorize(ctx);
    // Loop prevention guard
    if (depth > 2) {
      throw new ApiError(400, 'VALIDATION_ERROR', 'Automation cascade depth exceeded.');
    }

    const matchingRules = Array.from(this.store.automationRules.values()).filter(
      (r) => r.userId === authed.userId && r.isEnabled && r.triggerKey === triggerKey,
    );

    const executions: AutomationExecutionRow[] = [];
    const nowMs = Date.now();

    for (const rule of matchingRules) {
      // Idempotency per rule + event
      const alreadyRan = this.store.automationExecutions.find(
        (e) => e.userId === authed.userId && e.ruleId === rule.id && e.idempotencyKey === idempotencyKey,
      );
      if (alreadyRan) {
        executions.push(alreadyRan);
        continue;
      }

      // Cooldown rate limit
      if (rule.lastTriggeredAt) {
        const elapsedSec = (nowMs - Date.parse(rule.lastTriggeredAt)) / 1000;
        if (elapsedSec < rule.cooldownSeconds) {
          const limited: AutomationExecutionRow = {
            id: crypto.randomUUID(),
            userId: authed.userId,
            ruleId: rule.id,
            idempotencyKey,
            status: 'rate_limited',
            resultSummary: { reason: 'Cooldown active' },
            executedAt: new Date(nowMs).toISOString(),
          };
          this.store.automationExecutions.push(limited);
          executions.push(limited);
          continue;
        }
      }

      if (!this.evaluateConditions(rule.conditions, payload)) {
        const skipped: AutomationExecutionRow = {
          id: crypto.randomUUID(),
          userId: authed.userId,
          ruleId: rule.id,
          idempotencyKey,
          status: 'skipped',
          resultSummary: { reason: 'Conditions not satisfied' },
          executedAt: new Date(nowMs).toISOString(),
        };
        this.store.automationExecutions.push(skipped);
        executions.push(skipped);
        continue;
      }

      let resultSummary: Record<string, unknown> = { action: rule.actionType };
      if (rule.actionType === 'send_notification') {
        const { notification } = this.notifications.scheduleNotification(authed, {
          category: 'custom_reminder',
          title: String(rule.actionParams.title ?? rule.name),
          body: String(rule.actionParams.body ?? `Triggered by ${triggerKey}`),
          dedupeKey: `auto:${rule.id}:${idempotencyKey}`,
          scheduledFor: new Date(nowMs).toISOString(),
        });
        resultSummary = { action: 'send_notification', notificationId: notification.id };
      }

      rule.lastTriggeredAt = new Date(nowMs).toISOString();
      const exec: AutomationExecutionRow = {
        id: crypto.randomUUID(),
        userId: authed.userId,
        ruleId: rule.id,
        idempotencyKey,
        status: 'succeeded',
        resultSummary,
        executedAt: new Date(nowMs).toISOString(),
      };
      this.store.automationExecutions.push(exec);
      executions.push(exec);
    }

    return executions;
  }
}
