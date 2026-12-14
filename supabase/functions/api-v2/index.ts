import {
  corsHeaders,
  errorResponse,
  jsonResponse,
  okResponse,
  requireAuth,
} from '../_shared/http.ts';

function normalizePath(urlStr: string): string {
  const url = new URL(urlStr);
  return url.pathname
    .replace(/^\/functions\/v1\/api-v2/, '')
    .replace(/^\/api-v2/, '')
    .replace(/^\/api\/v2/, '') || '/';
}

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: corsHeaders });
  }

  const requestId = crypto.randomUUID();
  const path = normalizePath(req.url);

  // Public health check (used also by free-tier keepalive ping)
  if (req.method === 'GET' && path === '/health') {
    return okResponse(
      {
        service: 'life-os-v2-api',
        status: 'healthy',
        timestamp: new Date().toISOString(),
        timezone: Deno.env.get('LIFE_OS_TIMEZONE') ?? 'Asia/Kolkata',
      },
      requestId,
    );
  }

  const auth = await requireAuth(req);
  if (auth instanceof Response) return auth;

  try {
    const body =
      req.method === 'GET' || req.method === 'DELETE'
        ? null
        : await req.json().catch(() => ({}));

    // ------------------------------------------------------------------------
    // AUTH & ACCOUNT MANAGEMENT
    // ------------------------------------------------------------------------
    if (req.method === 'POST' && path === '/auth/bootstrap') {
      const { error } = await auth.userClient.from('profiles').upsert(
        {
          user_id: auth.userId,
          display_name: auth.email.split('@')[0] || 'Aman',
          currency: 'INR',
          timezone: 'Asia/Kolkata',
        },
        { onConflict: 'user_id' },
      );
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse({ userId: auth.userId, email: auth.email, bootstrapped: true }, requestId);
    }

    if (req.method === 'POST' && path === '/auth/logout-all') {
      await auth.adminClient
        .from('user_sessions')
        .update({ revoked_at: new Date().toISOString() })
        .eq('user_id', auth.userId)
        .is('revoked_at', null);
      await auth.adminClient
        .from('user_devices')
        .update({ is_active: false, push_fcm_token: null, web_push_subscription: null })
        .eq('user_id', auth.userId);
      await auth.adminClient.auth.admin.signOut(auth.userId, 'global');
      return okResponse({ revokedAllSessions: true }, requestId);
    }

    if (req.method === 'POST' && path === '/auth/delete-account') {
      if (body?.confirmationPhrase !== 'DELETE MY LIFE OS ACCOUNT') {
        return errorResponse(400, 'VALIDATION_ERROR', 'Invalid deletion confirmation phrase.', requestId);
      }
      const { error } = await auth.adminClient.auth.admin.deleteUser(auth.userId);
      if (error) return errorResponse(500, 'INTERNAL_ERROR', error.message, requestId);
      return okResponse({ deleted: true }, requestId);
    }

    // ------------------------------------------------------------------------
    // PROFILE, DEVICES & PREFERENCES
    // ------------------------------------------------------------------------
    if (path === '/profile' && req.method === 'GET') {
      const { data, error } = await auth.userClient
        .from('profiles')
        .select('*')
        .eq('user_id', auth.userId)
        .maybeSingle();
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse(data, requestId);
    }

    if (path === '/profile' && req.method === 'PATCH') {
      const { data, error } = await auth.userClient
        .from('profiles')
        .upsert({ user_id: auth.userId, ...body }, { onConflict: 'user_id' })
        .select()
        .single();
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse(data, requestId);
    }

    if (path === '/devices' && req.method === 'POST') {
      const { data, error } = await auth.userClient
        .from('user_devices')
        .upsert(
          {
            user_id: auth.userId,
            device_fingerprint: body.deviceFingerprint,
            platform: body.platform,
            device_name: body.deviceName,
            device_model: body.deviceModel,
            app_version: body.appVersion,
            timezone: body.timezone ?? 'Asia/Kolkata',
            push_fcm_token: body.pushFcmToken,
            web_push_subscription: body.webPushSubscription,
            is_active: true,
            last_seen_at: new Date().toISOString(),
          },
          { onConflict: 'user_id,device_fingerprint' },
        )
        .select()
        .single();
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse(data, requestId);
    }

    // ------------------------------------------------------------------------
    // OFFLINE SYNC ENGINE V2
    // ------------------------------------------------------------------------
    if (path === '/sync/pull' && req.method === 'POST') {
      const cursorSeq = Number(body?.cursorSeq ?? 0);
      const limit = Math.min(500, Math.max(1, Number(body?.limit ?? 200)));
      const { data, error } = await auth.userClient
        .from('life_os_records')
        .select('table_name, record_id, payload, version, server_seq, updated_at, deleted_at')
        .eq('user_id', auth.userId)
        .gt('server_seq', cursorSeq)
        .order('server_seq', { ascending: true })
        .limit(limit + 1);
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);

      const rows = data ?? [];
      const hasMore = rows.length > limit;
      const slice = rows.slice(0, limit);
      const nextCursorSeq = slice.length > 0 ? slice[slice.length - 1].server_seq : cursorSeq;

      return okResponse(
        {
          records: slice.map((r) => ({
            tableName: r.table_name,
            recordId: r.record_id,
            payload: r.payload,
            version: r.version,
            serverSeq: r.server_seq,
            updatedAt: r.updated_at,
            deletedAt: r.deleted_at,
          })),
          nextCursorSeq,
          hasMore,
          serverTime: new Date().toISOString(),
        },
        requestId,
      );
    }

    if (path === '/sync/status' && req.method === 'GET') {
      const [{ count: conflictsCount }, { data: latestRow }] = await Promise.all([
        auth.userClient
          .from('sync_conflicts')
          .select('*', { count: 'exact', head: true })
          .eq('user_id', auth.userId)
          .eq('status', 'pending'),
        auth.userClient
          .from('life_os_records')
          .select('server_seq')
          .eq('user_id', auth.userId)
          .order('server_seq', { ascending: false })
          .limit(1)
          .maybeSingle(),
      ]);
      return okResponse(
        {
          latestServerSeq: latestRow?.server_seq ?? 0,
          pendingConflictsCount: conflictsCount ?? 0,
        },
        requestId,
      );
    }

    // ------------------------------------------------------------------------
    // AI BUDGET & MEMORY
    // ------------------------------------------------------------------------
    if (path === '/ai/budget' && req.method === 'GET') {
      const { data, error } = await auth.userClient
        .from('ai_budget_config')
        .select('*')
        .eq('user_id', auth.userId)
        .maybeSingle();
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse(data, requestId);
    }

    if (path === '/ai/memory' && req.method === 'GET') {
      const { data, error } = await auth.userClient
        .from('ai_memories')
        .select('*')
        .eq('user_id', auth.userId)
        .order('updated_at', { ascending: false });
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse(data ?? [], requestId);
    }

    // ------------------------------------------------------------------------
    // PRIVATE STORAGE SIGNED URLS (/api/v2/files)
    // ------------------------------------------------------------------------
    if (path === '/files/upload-url' && req.method === 'POST') {
      const safeName = String(body?.fileName ?? 'document').replace(/[^a-zA-Z0-9._-]/g, '_');
      const category = String(body?.docCategory ?? 'general').replace(/[^a-z_]/g, '');
      const storagePath = `${auth.userId}/${category}/${crypto.randomUUID()}-${safeName}`;
      const { data, error } = await auth.adminClient.storage
        .from('life-os-vault')
        .createSignedUploadUrl(storagePath);
      if (error) return errorResponse(400, 'STORAGE_POLICY_VIOLATION', error.message, requestId);
      return okResponse({ storagePath, signedUrl: data.signedUrl, token: data.token }, requestId);
    }

    if (path === '/files/download-url' && req.method === 'POST') {
      const storagePath = String(body?.storagePath ?? '');
      if (!storagePath.startsWith(`${auth.userId}/`)) {
        return errorResponse(403, 'FORBIDDEN', 'Cross-user storage access denied.', requestId);
      }
      const { data, error } = await auth.adminClient.storage
        .from('life-os-vault')
        .createSignedUrl(storagePath, 300);
      if (error) return errorResponse(400, 'STORAGE_POLICY_VIOLATION', error.message, requestId);
      return okResponse({ signedUrl: data.signedUrl, expiresInSeconds: 300 }, requestId);
    }

    // ------------------------------------------------------------------------
    // ACCOUNT EXPORT / BACKUPS
    // ------------------------------------------------------------------------
    if (path === '/backups/export' && req.method === 'POST') {
      const { data: records, error } = await auth.userClient
        .from('life_os_records')
        .select('table_name, record_id, payload, version, updated_at, deleted_at')
        .eq('user_id', auth.userId)
        .is('deleted_at', null);
      if (error) return errorResponse(400, 'VALIDATION_ERROR', error.message, requestId);
      return okResponse(
        {
          schemaVersion: 2,
          exportedAt: new Date().toISOString(),
          recordCount: records?.length ?? 0,
          records: records ?? [],
        },
        requestId,
      );
    }

    return jsonResponse(404, {
      ok: false,
      error: {
        code: 'NOT_FOUND',
        message: `Route ${req.method} ${path} is not implemented in Edge router yet; check contracts/openapi.yaml for PostgREST mappings.`,
        requestId,
      },
    });
  } catch (err) {
    return errorResponse(
      500,
      'INTERNAL_ERROR',
      err instanceof Error ? err.message : 'Unexpected error',
      requestId,
    );
  }
});
