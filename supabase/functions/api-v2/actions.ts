import { type AuthedContext, okResponse, errorResponse } from '../_shared/http.ts';

export function salary(rows: Record<string, any>[]) {
  let estimatedPayMinor = 0,
    workedDays = 0,
    unpricedDays = 0,
    paidLeaveDays = 0;
  const minutes = (t: string) => Number(t.slice(0, 2)) * 60 + Number(t.slice(3));
  for (const r of rows) {
    if (r.status === 'worked') workedDays += Number(r.units);
    else if (r.status === 'paid_leave') paidLeaveDays += Number(r.units);
    else continue;
    const rule = r.pay_rule_snapshot;
    if (!rule?.rateMinor) {
      unpricedDays++;
      continue;
    }
    if (rule.basis === 'hourly') {
      if (r.status === 'worked' && (!r.end_time || !r.start_time)) {
        unpricedDays++;
        continue;
      }
      const duration =
        r.status === 'paid_leave'
          ? rule.paidLeaveMinutes * r.units
          : ((minutes(r.end_time) - minutes(r.start_time) + 1440) % 1440) - r.break_minutes;
      if (duration <= 0) {
        unpricedDays++;
        continue;
      }
      estimatedPayMinor += Math.round((duration * rule.rateMinor) / 60);
    } else
      estimatedPayMinor += Math.round(
        (r.units * rule.rateMinor) / (rule.basis === 'monthly' ? rule.paidDaysInMonth : 1),
      );
  }
  return { workedDays, paidLeaveDays, estimatedPayMinor, unpricedDays };
}

export async function actions(
  auth: AuthedContext,
  path: string,
  method: string,
  b: Record<string, any>,
  query: URLSearchParams,
  requestId: string,
  today: string,
) {
  const db = auth.userClient,
    user_id = auth.userId;
  const success = (data: unknown) => okResponse(data, requestId);
  const invalid = (message: string) => errorResponse(400, 'VALIDATION_ERROR', message, requestId);
  const result = ({ data, error }: { data: unknown; error: unknown }) =>
    error ? invalid('Could not complete this request. Check your details and try again.') : success(data);
  const now = new Date().toISOString();
  const month = query.get('month') ?? today.slice(0, 7);
  if (!/^\d{4}-(0[1-9]|1[012])$/.test(month)) return invalid('Choose a valid month.');
  const tables: Record<string, string> = {
    '/finance/accounts': 'accounts',
    '/finance/transactions': 'transactions',
    '/finance/budgets': 'budgets',
    '/work/attendance': 'workDays',
    '/tasks': 'tasks',
    '/projects': 'projects',
    '/habits': 'habits',
  };
  const table = tables[path];
  if (table && method === 'GET') {
    let q = db
      .from('life_os_records')
      .select('payload')
      .eq('user_id', user_id)
      .eq('table_name', table)
      .is('deleted_at', null)
      .order('updated_at', { ascending: false });
    if (table === 'transactions' && query.has('month')) q = q.like('payload->>date', month + '%');
    const { data, error } = await q;
    return result({ data: data?.map((r) => r.payload), error });
  }
  if (table && method === 'POST') {
    let id = crypto.randomUUID() as string;
    let fields: Record<string, unknown> = {};
    if (table === 'accounts')
      fields = {
        name: b.name,
        type: b.type,
        openingBalanceMinor: b.openingBalanceMinor ?? 0,
        color: b.color ?? '#6366F1',
        isArchived: false,
      };
    if (table === 'transactions') {
      if (
        !Number.isSafeInteger(b.amountMinor) ||
        b.amountMinor <= 0 ||
        !b.accountId ||
        !b.description?.trim()
      )
        return invalid('Choose an account, amount and description.');
      for (const key of [b.accountId, ...(b.type === 'transfer' ? [b.toAccountId] : [])]) {
        const { data } = await db
          .from('financial_accounts')
          .select('id')
          .eq('user_id', user_id)
          .eq('id', key)
          .is('deleted_at', null)
          .eq('is_archived', false)
          .maybeSingle();
        if (!data) return invalid('Choose an active account.');
      }
      fields = {
        type: b.type,
        amountMinor: b.amountMinor,
        accountId: b.accountId,
        toAccountId: b.toAccountId,
        category: b.category,
        date: b.date,
        description: b.description,
        occurredAt: b.occurredAt ?? now,
        notes: b.notes,
        isRecurring: false,
        recurrenceRule: 'none',
        incomeStatus: b.incomeStatus,
        incomeSource: b.incomeSource,
        importHash: b.importHash,
      };
    }
    if (table === 'budgets') {
      const prev = await db
        .from('budgets')
        .select('id')
        .eq('user_id', user_id)
        .eq('category', b.category)
        .eq('month', b.month)
        .is('deleted_at', null)
        .maybeSingle();
      if (prev.error || !Number.isSafeInteger(b.limitMinor)) return invalid('Invalid budget.');
      id = prev.data?.id ?? id;
      fields = { month: b.month, category: b.category, limitMinor: b.limitMinor };
    }
    if (table === 'tasks') {
      if (!b.title?.trim()) return invalid('Enter a title.');
      fields = {
        title: b.title,
        date: b.date,
        category: b.category ?? 'Personal',
        priority: 'medium',
        status: 'todo',
        blockType: 'task',
        recurrence: 'none',
        order: 0,
      };
    }
    if (table === 'workDays') {
      if (
        !/^\d{4}-\d\d-\d\d$/.test(b.id) ||
        !Number.isFinite(Date.parse(b.id)) ||
        new Date(b.id).toISOString().slice(0, 10) !== b.id ||
        !!b.startTime !== !!b.endTime
      )
        return invalid('Check shift date and times.');
      id = b.id;
      const { data, error } = await db
        .from('life_os_records')
        .select('table_name,payload')
        .eq('user_id', user_id)
        .in('table_name', ['workSettings', 'workDays'])
        .in('record_id', ['default', id])
        .is('deleted_at', null);
      if (error) return invalid('Unable to load pay settings.');
      const rule =
        data.find((x) => x.table_name === 'workDays')?.payload.payRule ??
        data.find((x) => x.table_name === 'workSettings')?.payload.payRule;
      fields = {
        status: b.status,
        units: b.units,
        startTime: b.startTime,
        endTime: b.endTime,
        breakMinutes: b.breakMinutes ?? 0,
        notes: b.notes ?? '',
        payRule: rule,
      };
    }
    if (table === 'projects') {
      if (!b.title?.trim()) return invalid('Enter a project title.');
      fields = {
        title: b.title,
        stage: b.stage ?? 'idea',
        techStack: [],
        milestones: (b.pendingFeatures ?? []).map((title: string) => ({
          id: crypto.randomUUID(),
          title,
          done: false,
        })),
      };
    }
    if (table === 'habits') {
      if (!b.name?.trim()) return invalid('Enter a habit.');
      fields = {
        name: b.name,
        category: b.category ?? 'Personal',
        frequency: 'daily',
        targetDaysPerWeek: 7,
        archived: false,
      };
    }
    const payload = { ...fields, id, createdAt: now, updatedAt: now };
    const { error } = await db
      .from('life_os_records')
      .upsert(
        { user_id, table_name: table, record_id: id, payload, updated_at: now, deleted_at: null },
        { onConflict: 'user_id,table_name,record_id' },
      );
    return result({ data: payload, error });
  }
  if (path === '/work/salary' && method === 'GET') {
    const { data, error } = await db
      .from('work_days')
      .select('*')
      .eq('user_id', user_id)
      .like('id', month + '-%')
      .is('deleted_at', null);
    return result({ data: { month, ...salary(data ?? []) }, error });
  }
  if (path === '/work/geofence' && method === 'POST') {
    if (b.optInConfirmed !== true || !Number.isFinite(b.latitude) || !Number.isFinite(b.longitude))
      return invalid('Confirm location permission and select your workplace.');
    const { data, error } = await db
      .from('workplaces')
      .insert({
        user_id,
        name: b.name,
        latitude: b.latitude,
        longitude: b.longitude,
        radius_meters: b.radiusMeters ?? 150,
        geofence_enabled: b.geofenceEnabled === true,
        opt_in_confirmed_at: now,
      })
      .select()
      .single();
    return result({ data, error });
  }
  if (path === '/work/geofence/events' && method === 'POST') {
    return result(
      await db.rpc('record_work_event', {
        p_workplace: b.workplaceId,
        p_transition: b.transition,
        p_occurred: b.occurredAt ?? now,
        p_key: b.idempotencyKey,
        p_device: b.deviceId ?? null,
      }),
    );
  }
  if (path === '/notifications/preferences' && method === 'PUT') {
    return result(
      await db
        .from('notification_preferences')
        .upsert(
          {
            user_id,
            category: b.category,
            enabled: b.enabled,
            sound_enabled: b.soundEnabled,
            vibration_enabled: b.vibrationEnabled,
            priority: b.priority,
            lock_screen_privacy: b.lockScreenPrivacy,
            respect_quiet_hours: b.respectQuietHours,
            quiet_hours_start: b.quietHoursStart,
            quiet_hours_end: b.quietHoursEnd,
          },
          { onConflict: 'user_id,category' },
        )
        .select()
        .single(),
    );
  }
  if (path === '/reminders' && method === 'POST') {
    if (!b.title?.trim() || !Number.isFinite(Date.parse(b.scheduledFor)))
      return invalid('Enter a title and reminder time.');
    const { data, error } = await db
      .from('scheduled_notifications')
      .insert({
        user_id,
        title: b.title,
        category: b.category,
        priority: ['timer', 'test'].includes(b.category) ? 'urgent' : 'normal',
        body: b.body ?? '',
        scheduled_for: b.scheduledFor,
        dedupe_key: b.dedupeKey,
        deep_link: b.category === 'timer' ? '/growth/timer' : '/',
      })
      .select()
      .single();
    if (error?.code === '23505' && b.dedupeKey) {
      const prior = await db
        .from('scheduled_notifications')
        .select('*')
        .eq('user_id', user_id)
        .eq('dedupe_key', b.dedupeKey)
        .order('created_at', { ascending: false })
        .limit(1)
        .single();
      return result({ data: { notification: prior.data, deduplicated: true }, error: prior.error });
    }
    return result({ data: { notification: data, deduplicated: false }, error });
  }
  if (path === '/ai/memory' && method === 'POST')
    return result(
      await db
        .from('ai_memories')
        .upsert(
          { user_id, memory_key: b.memoryKey, category: b.category, content: b.content },
          { onConflict: 'user_id,memory_key' },
        )
        .select()
        .single(),
    );
  if (path === '/automations' && method === 'POST') {
    if (!['notify', 'reminder'].includes(b.actionType)) return invalid('Choose a reminder or notification.');
    return result(
      await db
        .from('automation_rules')
        .insert({
          user_id,
          name: b.name,
          trigger_type: b.triggerType,
          trigger_key: b.triggerKey,
          action_type: b.actionType,
          action_params: b.actionParams,
        })
        .select()
        .single(),
    );
  }
  if (path === '/search' && method === 'GET')
    return result(
      await db
        .from('vault_files')
        .select('id,file_name,doc_category')
        .eq('user_id', user_id)
        .is('deleted_at', null)
        .ilike('file_name', '%' + (query.get('q') ?? '') + '%')
        .limit(50),
    );
  if (path === '/insights' && method === 'GET') {
    const { data, error } = await db.rpc('get_finance_monthly_report', {
      p_user_id: user_id,
      p_month: month,
    });
    return result({ data: [{ month, expenseMinor: data?.expenseMinor }], error });
  }
  return null;
}
