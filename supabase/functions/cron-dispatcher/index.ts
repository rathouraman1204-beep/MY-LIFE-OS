import { createClient } from 'npm:@supabase/supabase-js@2.120.0';
import { corsHeaders, errorResponse, okResponse } from '../_shared/http.ts';
import { getFcmAccessToken, sendFcmHttpV1, sendWebPushEndpoint } from '../_shared/push.ts';

function isQuietHours(tz: string, startHhmm: string, endHhmm: string): boolean {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: tz,
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).formatToParts(new Date());
  const hh = Number(parts.find((p) => p.type === 'hour')?.value ?? 0) % 24;
  const mm = Number(parts.find((p) => p.type === 'minute')?.value ?? 0);
  const cur = hh * 60 + mm;
  const [sh, sm] = startHhmm.split(':').map(Number);
  const [eh, em] = endHhmm.split(':').map(Number);
  const start = (sh ?? 23) * 60 + (sm ?? 0);
  const end = (eh ?? 7) * 60 + (em ?? 0);
  if (start === end) return false;
  return start < end ? cur >= start && cur < end : cur >= start || cur < end;
}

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

  // Atomically claim due notifications using FOR UPDATE SKIP LOCKED
  const { data: claimed, error } = await admin.rpc('claim_due_notifications', {
    p_limit: 50,
    p_worker_id: `cron-${requestId.slice(0, 8)}`,
  });

  if (error) {
    return errorResponse(500, 'INTERNAL_ERROR', error.message, requestId);
  }

  const fcmProjectId = Deno.env.get('FCM_PROJECT_ID') ?? '';
  const fcmEmail = Deno.env.get('FCM_CLIENT_EMAIL') ?? '';
  const fcmKey = Deno.env.get('FCM_PRIVATE_KEY') ?? '';
  const vapidPub = Deno.env.get('WEB_PUSH_VAPID_PUBLIC_KEY') ?? '';
  const vapidPriv = Deno.env.get('WEB_PUSH_VAPID_PRIVATE_KEY') ?? '';
  const vapidSub = Deno.env.get('WEB_PUSH_SUBJECT') ?? 'mailto:owner@example.com';

  let cachedFcmAccessToken: string | null = null;
  let sentCount = 0;
  let retryOrFailedCount = 0;
  let suppressedQuietCount = 0;
  let invalidTokensCleaned = 0;

  for (const item of (claimed ?? []) as Array<Record<string, unknown>>) {
    const notifId = String(item.id);
    const userId = String(item.user_id);
    const category = String(item.category);
    const priority = String(item.priority ?? 'normal');

    const lookups = await Promise.all([
      admin.from('profiles').select('timezone').eq('user_id', userId).maybeSingle(),
      admin
        .from('notification_preferences')
        .select('*')
        .eq('user_id', userId)
        .eq('category', category)
        .maybeSingle(),
      admin.from('user_devices').select('*').eq('user_id', userId).eq('is_active', true),
    ]);

    if (lookups.some((r) => r.error)) continue;
    const [{ data: profile }, { data: pref }, { data: devices }] = lookups;
    if (pref && pref.enabled === false) {
      await admin
        .from('scheduled_notifications')
        .update({ status: 'cancelled', claimed_at: null })
        .eq('id', notifId);
      continue;
    }

    const tz = profile?.timezone ?? 'Asia/Kolkata';
    const respectQuiet = pref?.respect_quiet_hours ?? true;
    if (
      respectQuiet &&
      priority !== 'urgent' &&
      isQuietHours(tz, pref?.quiet_hours_start ?? '23:00', pref?.quiet_hours_end ?? '07:00')
    ) {
      await admin
        .from('scheduled_notifications')
        .update({
          status: 'pending',
          next_attempt_at: new Date(Date.now() + 60000).toISOString(),
          claimed_at: null,
          claimed_by: null,
        })
        .eq('id', notifId);
      await admin.from('notification_logs').insert({
        user_id: userId,
        notification_id: notifId,
        channel: 'fcm',
        status: 'suppressed_quiet_hours',
      });
      suppressedQuietCount += 1;
      continue;
    }

    let acceptedCount = 0;
    let lastProviderMsgId: string | null = null;
    let lastError = 'No active push-capable devices or push credentials configured.';
    const bodyText =
      pref?.lock_screen_privacy === 'full' ? String(item.body ?? '') : 'Open to view your update.';
    const title = pref?.lock_screen_privacy === 'full' ? String(item.title) : 'Life OS';

    for (const dev of devices ?? []) {
      if (dev.push_fcm_token && fcmProjectId && fcmEmail && fcmKey) {
        try {
          if (!cachedFcmAccessToken) {
            cachedFcmAccessToken = await getFcmAccessToken(fcmEmail, fcmKey);
          }
          const fcmRes = await sendFcmHttpV1({
            projectId: fcmProjectId,
            accessToken: cachedFcmAccessToken,
            fcmToken: String(dev.push_fcm_token),
            title,
            body: bodyText,
            deepLink: String(item.deep_link ?? '/'),
          });
          if (fcmRes.delivered) {
            acceptedCount += 1;
            lastProviderMsgId = fcmRes.messageId ?? null;
            await admin.from('notification_logs').insert({
              user_id: userId,
              notification_id: notifId,
              device_id: dev.id,
              channel: 'fcm',
              status: 'delivered',
            });
          } else {
            lastError = fcmRes.statusText;
            if (fcmRes.invalidToken) {
              invalidTokensCleaned += 1;
              await admin
                .from('user_devices')
                .update({ push_fcm_token: null, is_active: Boolean(dev.web_push_subscription) })
                .eq('id', dev.id);
              await admin.from('notification_logs').insert({
                user_id: userId,
                notification_id: notifId,
                device_id: dev.id,
                channel: 'fcm',
                status: 'token_invalid',
                error_code: fcmRes.statusText,
              });
            } else {
              await admin.from('notification_logs').insert({
                user_id: userId,
                notification_id: notifId,
                device_id: dev.id,
                channel: 'fcm',
                status: 'failed',
                error_code: fcmRes.statusText,
              });
            }
          }
        } catch (err) {
          lastError = err instanceof Error ? err.message : 'FCM delivery error';
        }
      }

      if (dev.web_push_subscription?.endpoint && vapidPub && vapidPriv) {
        try {
          const wpRes = await sendWebPushEndpoint({
            subscription: dev.web_push_subscription,
            payload: { title, body: bodyText, deepLink: String(item.deep_link ?? '/'), tag: notifId },
            vapidPublicKey: vapidPub,
            vapidPrivateKey: vapidPriv,
            subject: vapidSub,
          });
          if (wpRes.delivered) {
            acceptedCount += 1;
            await admin.from('notification_logs').insert({
              user_id: userId,
              notification_id: notifId,
              device_id: dev.id,
              channel: 'web_push',
              status: 'delivered',
            });
          } else {
            lastError = wpRes.statusText;
            if (wpRes.invalidToken) {
              invalidTokensCleaned += 1;
              await admin
                .from('user_devices')
                .update({ web_push_subscription: null, is_active: Boolean(dev.push_fcm_token) })
                .eq('id', dev.id);
            }
          }
        } catch (err) {
          lastError = err instanceof Error ? err.message : 'Web Push error';
        }
      }
    }

    // Never mark 'sent' unless provider accepted delivery!
    const saved = await admin.rpc('record_notification_delivery_result', {
      p_notification_id: notifId,
      p_accepted: acceptedCount > 0,
      p_provider_message_id: lastProviderMsgId,
      p_provider_status: acceptedCount > 0 ? 'accepted' : 'failed_or_retry',
      p_error: acceptedCount > 0 ? null : lastError,
    });

    if (saved.error)
      return errorResponse(500, 'DELIVERY_ERROR', 'Could not commit delivery status.', requestId);
    if (acceptedCount > 0) sentCount += 1;
    else retryOrFailedCount += 1;
  }

  return okResponse(
    {
      claimedCount: (claimed ?? []).length,
      sentCount,
      retryOrFailedCount,
      suppressedQuietCount,
      invalidTokensCleaned,
      checkedAt: new Date().toISOString(),
    },
    requestId,
  );
});
