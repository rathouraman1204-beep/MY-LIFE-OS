import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.49.1';
import { corsHeaders, errorResponse, okResponse } from '../_shared/http.ts';

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: corsHeaders });
  }

  const requestId = crypto.randomUUID();
  const expectedSecret = Deno.env.get('INTERNAL_CRON_SECRET') ?? '';
  const providedSecret = req.headers.get('X-Cron-Secret') ?? '';
  if (!expectedSecret || providedSecret !== expectedSecret) {
    return errorResponse(401, 'UNAUTHORIZED', 'Invalid cron secret.', requestId);
  }

  const url = Deno.env.get('SUPABASE_URL') ?? '';
  const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? '';
  const admin = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const nowIso = new Date().toISOString();
  const { data: dueNotifications, error } = await admin
    .from('scheduled_notifications')
    .select('id, user_id, category, title, body, deep_link, priority')
    .in('status', ['pending', 'snoozed'])
    .lte('scheduled_for', nowIso)
    .limit(100);

  if (error) {
    return errorResponse(500, 'INTERNAL_ERROR', error.message, requestId);
  }

  const dispatchedIds: string[] = [];
  for (const item of dueNotifications ?? []) {
    await admin
      .from('scheduled_notifications')
      .update({ status: 'sent', sent_at: nowIso, attempt_count: 1 })
      .eq('id', item.id);
    dispatchedIds.push(item.id);
  }

  return okResponse(
    {
      dispatchedCount: dispatchedIds.length,
      checkedAt: nowIso,
    },
    requestId,
  );
});
