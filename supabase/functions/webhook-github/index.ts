import { createClient } from 'https://esm.sh/@supabase/supabase-js@2.49.1';
import { corsHeaders, errorResponse, okResponse, verifyHmacSha256Hex } from '../_shared/http.ts';

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: corsHeaders });
  }

  const requestId = crypto.randomUUID();
  const rawBody = await req.text();
  const secret = Deno.env.get('GITHUB_WEBHOOK_SECRET') ?? '';
  const sigHeader = req.headers.get('X-Hub-Signature-256');
  const deliveryId = req.headers.get('X-GitHub-Delivery') ?? '';
  const eventType = req.headers.get('X-GitHub-Event') ?? 'unknown';

  const valid = await verifyHmacSha256Hex(secret, rawBody, sigHeader, 'sha256=');
  if (!valid) {
    return errorResponse(401, 'INVALID_WEBHOOK_SIGNATURE', 'Invalid GitHub signature.', requestId);
  }
  if (!deliveryId) {
    return errorResponse(400, 'VALIDATION_ERROR', 'Missing X-GitHub-Delivery.', requestId);
  }

  const payload = JSON.parse(rawBody) as Record<string, unknown>;
  const repoFullName = String((payload.repository as Record<string, unknown> | undefined)?.full_name ?? '');

  const admin = createClient(
    Deno.env.get('SUPABASE_URL') ?? '',
    Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? '',
    { auth: { persistSession: false, autoRefreshToken: false } },
  );

  const { data: repo } = await admin
    .from('github_repositories')
    .select('id, user_id, repo_full_name')
    .eq('repo_full_name', repoFullName)
    .maybeSingle();

  if (!repo) {
    return okResponse({ ignored: true, reason: 'Repository not registered' }, requestId);
  }

  const { data: existing } = await admin
    .from('github_events')
    .select('id')
    .eq('user_id', repo.user_id)
    .eq('delivery_id', deliveryId)
    .maybeSingle();

  if (existing) {
    return okResponse({ deduplicated: true, deliveryId }, requestId);
  }

  const wf = (payload.workflow_run ?? {}) as Record<string, unknown>;
  const conclusion = typeof wf.conclusion === 'string' ? wf.conclusion : null;
  const summary =
    eventType === 'workflow_run'
      ? `${String(wf.name ?? 'CI')} ${conclusion ?? 'updated'} on ${repoFullName}`
      : `${eventType} on ${repoFullName}`;

  await admin.from('github_events').insert({
    user_id: repo.user_id,
    repo_id: repo.id,
    delivery_id: deliveryId,
    event_type: eventType,
    conclusion,
    summary,
    external_url: typeof wf.html_url === 'string' ? wf.html_url : null,
  });

  if (eventType === 'workflow_run' && conclusion === 'failure') {
    await admin.from('scheduled_notifications').insert({
      user_id: repo.user_id,
      category: 'github_build_failed',
      title: `${repoFullName} build failed`,
      body: `${String(wf.name ?? 'Workflow')} failed. Tap to view logs or explain error.`,
      deep_link: `/projects?repo=${encodeURIComponent(repoFullName)}`,
      priority: 'high',
      dedupe_key: `github:${deliveryId}`,
      scheduled_for: new Date().toISOString(),
    });
  }

  return okResponse({ processed: true, deliveryId, eventType }, requestId);
});
