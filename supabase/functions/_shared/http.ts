import { createClient, type SupabaseClient } from 'npm:@supabase/supabase-js@2.120.0';

export const corsHeaders: Record<string, string> = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers':
    'authorization, x-client-info, apikey, content-type, x-device-id, idempotency-key',
  'Access-Control-Allow-Methods': 'GET, POST, PATCH, PUT, DELETE, OPTIONS',
};

export function jsonResponse(
  status: number,
  body: unknown,
  extraHeaders: Record<string, string> = {},
): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      'Content-Type': 'application/json; charset=utf-8',
      ...corsHeaders,
      ...extraHeaders,
    },
  });
}

export function okResponse<T>(data: T, requestId: string, status = 200): Response {
  return jsonResponse(status, { ok: true, data, requestId });
}

export function errorResponse(
  status: number,
  code: string,
  message: string,
  requestId: string,
  details?: Record<string, unknown>,
): Response {
  return jsonResponse(status, {
    ok: false,
    error: { code, message, details, requestId },
  });
}

export interface AuthedContext {
  userId: string;
  jwt: string;
  sessionId: string;
  email: string;
  userClient: SupabaseClient;
  adminClient: SupabaseClient;
}

export async function requireAuth(req: Request): Promise<AuthedContext | Response> {
  const requestId = crypto.randomUUID();
  const authHeader = req.headers.get('Authorization') ?? '';
  if (!authHeader.startsWith('Bearer ')) {
    return errorResponse(401, 'UNAUTHORIZED', 'Missing Bearer access token.', requestId);
  }
  const jwt = authHeader.slice(7).trim();
  const url = Deno.env.get('SUPABASE_URL') ?? '';
  const anonKey = Deno.env.get('SUPABASE_ANON_KEY') ?? '';
  const serviceKey = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY') ?? '';

  if (!url || !anonKey || !serviceKey) {
    return errorResponse(500, 'INTERNAL_ERROR', 'Supabase environment not configured.', requestId);
  }

  const userClient = createClient(url, anonKey, {
    global: { headers: { Authorization: `Bearer ${jwt}` } },
    auth: { persistSession: false, autoRefreshToken: false },
  });
  const adminClient = createClient(url, serviceKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  const { data, error } = await userClient.auth.getUser(jwt);
  if (error || !data.user) {
    return errorResponse(401, 'UNAUTHORIZED', 'Invalid or expired session token.', requestId);
  }

  const allowed = await userClient.rpc('is_allowed_owner');
  if (allowed.error || allowed.data !== true)
    return errorResponse(
      403,
      'OWNER_ACCESS_RESTRICTED',
      'This account or session is not registered.',
      requestId,
    );
  // Read the session ID only after Supabase verified the signed token.
  const sessionId = JSON.parse(atob(jwt.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))).session_id;
  if (!sessionId) return errorResponse(401, 'UNAUTHORIZED', 'Sign in again.', requestId);
  return {
    jwt,
    sessionId,
    userId: data.user.id,
    email: data.user.email ?? '',
    userClient,
    adminClient,
  };
}

export async function verifyHmacSha256Hex(
  secret: string,
  payload: string,
  providedHeader: string | null,
  prefix = 'sha256=',
): Promise<boolean> {
  if (!secret || !providedHeader) return false;
  const key = await crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(secret),
    { name: 'HMAC', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sigBuf = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(payload));
  const hex = Array.from(new Uint8Array(sigBuf))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
  const expected = `${prefix}${hex}`;
  if (expected.length !== providedHeader.length) return false;
  let diff = 0;
  for (let i = 0; i < expected.length; i++) {
    diff |= expected.charCodeAt(i) ^ providedHeader.charCodeAt(i);
  }
  return diff === 0;
}
