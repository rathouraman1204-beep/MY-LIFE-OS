import { corsHeaders, errorResponse, okResponse, verifyHmacSha256Hex } from '../_shared/http.ts';

Deno.serve(async (req: Request) => {
  if (req.method === 'OPTIONS') {
    return new Response(null, { status: 204, headers: corsHeaders });
  }

  const requestId = crypto.randomUUID();
  const rawBody = await req.text();
  const tsHeader = req.headers.get('X-LifeOS-Timestamp');
  const sigHeader = req.headers.get('X-LifeOS-Signature');
  const secret = Deno.env.get('N8N_WEBHOOK_SECRET') ?? '';

  const ts = Number(tsHeader ?? 0);
  const nowSec = Math.floor(Date.now() / 1000);
  if (!Number.isFinite(ts) || Math.abs(nowSec - ts) > 300) {
    return errorResponse(401, 'INVALID_WEBHOOK_SIGNATURE', 'Timestamp expired or invalid.', requestId);
  }

  const valid = await verifyHmacSha256Hex(secret, `${ts}.${rawBody}`, sigHeader, 'sha256=');
  if (!valid) {
    return errorResponse(401, 'INVALID_WEBHOOK_SIGNATURE', 'Invalid n8n webhook signature.', requestId);
  }

  const payload = JSON.parse(rawBody) as Record<string, unknown>;
  return okResponse({ accepted: true, event: payload.event ?? 'unknown' }, requestId);
});
