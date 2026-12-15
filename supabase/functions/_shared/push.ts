import webpush from 'npm:web-push@3.6.7';
// Real FCM HTTP v1 & Web Push VAPID helpers for Supabase Edge Functions (Deno)

function b64UrlEncode(input: Uint8Array | string): string {
  const bytes = typeof input === 'string' ? new TextEncoder().encode(input) : input;
  let str = '';
  for (const b of bytes) str += String.fromCharCode(b);
  return btoa(str).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function pemToArrayBuffer(pem: string): ArrayBuffer {
  const clean = pem
    .replace(/\\n/g, '\n')
    .replace(/-----BEGIN [A-Z ]+-----/g, '')
    .replace(/-----END [A-Z ]+-----/g, '')
    .replace(/\s+/g, '');
  const bin = atob(clean);
  const buf = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) buf[i] = bin.charCodeAt(i);
  return buf.buffer;
}

export async function getFcmAccessToken(clientEmail: string, privateKeyPem: string): Promise<string> {
  const nowSec = Math.floor(Date.now() / 1000);
  const header = b64UrlEncode(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claims = b64UrlEncode(
    JSON.stringify({
      iss: clientEmail,
      scope: 'https://www.googleapis.com/auth/firebase.messaging',
      aud: 'https://oauth2.googleapis.com/token',
      iat: nowSec,
      exp: nowSec + 3600,
    }),
  );
  const signingInput = `${header}.${claims}`;

  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToArrayBuffer(privateKeyPem),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign'],
  );
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(signingInput));
  const jwt = `${signingInput}.${b64UrlEncode(new Uint8Array(sig))}`;

  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({
      grant_type: 'urn:ietf:params:oauth:grant-type:jwt-bearer',
      assertion: jwt,
    }),
  });
  const data = (await res.json()) as { access_token?: string; error_description?: string };
  if (!res.ok || !data.access_token) {
    throw new Error(`FCM OAuth token exchange failed: ${data.error_description ?? res.status}`);
  }
  return data.access_token;
}

export async function sendFcmHttpV1(params: {
  projectId: string;
  accessToken: string;
  fcmToken: string;
  title: string;
  body: string;
  deepLink: string;
}): Promise<{ delivered: boolean; invalidToken?: boolean; messageId?: string; statusText: string }> {
  const url = `https://fcm.googleapis.com/v1/projects/${encodeURIComponent(params.projectId)}/messages:send`;
  const res = await fetch(url, {
    method: 'POST',
    headers: {
      Authorization: `Bearer ${params.accessToken}`,
      'Content-Type': 'application/json',
    },
    body: JSON.stringify({
      message: {
        token: params.fcmToken,
        notification: { title: params.title, body: params.body },
        data: { deepLink: params.deepLink },
        android: {
          priority: 'HIGH',
          notification: { channel_id: 'daily_reminders_v1' },
        },
      },
    }),
  });

  const data = (await res.json().catch(() => ({}))) as {
    name?: string;
    error?: { status?: string; message?: string; details?: Array<{ errorCode?: string }> };
  };

  if (res.ok && data.name) {
    return { delivered: true, messageId: data.name, statusText: 'accepted' };
  }

  const errCode =
    data.error?.details?.find((d) => d.errorCode)?.errorCode ?? data.error?.status ?? `HTTP_${res.status}`;
  const invalidToken = res.status === 410 || errCode === 'UNREGISTERED';
  return { delivered: false, invalidToken, statusText: `${errCode}: ${data.error?.message ?? res.status}` };
}

export async function sendWebPushEndpoint(params: {
  subscription: { endpoint: string; keys: { auth: string; p256dh: string } };
  vapidPublicKey: string;
  vapidPrivateKey: string;
  subject: string;
  payload: { title: string; body: string; deepLink: string; tag: string };
}): Promise<{ delivered: boolean; invalidToken?: boolean; statusText: string }> {
  const endpoint = new URL(params.subscription.endpoint);
  if (
    ![
      'https://fcm.googleapis.com',
      'https://updates.push.services.mozilla.com',
      'https://web.push.apple.com',
    ].includes(endpoint.origin) ||
    endpoint.username ||
    endpoint.password ||
    !params.subscription.keys?.p256dh ||
    !params.subscription.keys?.auth
  )
    return { delivered: false, invalidToken: true, statusText: 'INVALID_SUBSCRIPTION' };
  try {
    const details = webpush.generateRequestDetails(params.subscription, JSON.stringify(params.payload), {
      TTL: 3600,
      vapidDetails: {
        subject: params.subject,
        publicKey: params.vapidPublicKey,
        privateKey: params.vapidPrivateKey,
      },
    });
    const res = await fetch(endpoint, {
      method: 'POST',
      headers: details.headers,
      body: details.body,
      redirect: 'error',
      signal: AbortSignal.timeout(6000),
    });
    return {
      delivered: res.ok,
      invalidToken: [404, 410].includes(res.status),
      statusText: 'HTTP_' + res.status,
    };
  } catch {
    return { delivered: false, statusText: 'WEB_PUSH_ERROR' };
  }
}
