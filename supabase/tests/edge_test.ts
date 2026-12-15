import assert from 'node:assert/strict';
import webpush from 'npm:web-push@3.6.7';
import { actions, salary } from '../functions/api-v2/actions.ts';
import { sendWebPushEndpoint } from '../functions/_shared/push.ts';
import type { AuthedContext } from '../functions/_shared/http.ts';

Deno.test('salary uses overnight duration, breaks, leave and stored pay rates', () => {
  const hourly = { basis: 'hourly', rateMinor: 10000, paidLeaveMinutes: 480 };
  const stats = salary([
    {
      status: 'worked',
      pay_rule_snapshot: hourly,
      start_time: '19:00',
      end_time: '04:00',
      break_minutes: 30,
      units: 1,
    },
    { status: 'paid_leave', units: 0.5, pay_rule_snapshot: hourly },
    {
      status: 'worked',
      units: 1,
      pay_rule_snapshot: { basis: 'monthly', paidDaysInMonth: 30, rateMinor: 3000000 },
    },
  ]);
  assert.equal(stats.estimatedPayMinor, 225000);
  assert.equal(stats.workedDays, 2);
});
Deno.test('phone routes handle submissions and surface database failures', async () => {
  const ids: string[] = [];
  const db = {
    rpc: () => ({ error: { message: 'test failure' } }),
    from: (table: string) => {
      const q = {
        select: () => q,
        eq: () => q,
        in: () => q,
        is: () => q,
        maybeSingle: () => ({ data: null }),
        single: () => ({ data: { id: 'ok' } }),
        insert: () => q,
        upsert: (row: { table_name: string }) => {
          ids.push(row.table_name);
          return { data: [], error: null };
        },
        data: [],
      };
      return q;
    },
  };
  const auth = { userClient: db, userId: 'owner' } as unknown as AuthedContext;
  const post = (path: string, b: Record<string, unknown>) =>
    actions(auth, path, 'POST', b, new URLSearchParams(), 'test', '2026-01-01');
  assert.equal(
    (await post('/finance/budgets', { limitMinor: 200, month: '2026-01', category: 'Food' }))?.status,
    200,
  );
  assert.equal((await post('/tasks', { title: 'Maths', date: '2026-01-01' }))?.status, 200);
  assert.equal(
    (await post('/work/attendance', { id: '2026-01-01', status: 'worked', units: 1 }))?.status,
    200,
  );
  assert.deepEqual(ids, ['budgets', 'tasks', 'workDays']);
  assert.equal((await post('/work/geofence', { latitude: 0, longitude: 0 }))?.status, 400);
  assert.equal((await post('/work/geofence/events', {}))?.status, 400);
});
Deno.test('encrypts browser notifications and restricts delivery destinations', async () => {
  const keys = webpush.generateVAPIDKeys();
  const params = {
    subscription: {
      endpoint: 'https://fcm.googleapis.com/fcm/send/example',
      keys: {
        p256dh: webpush.generateVAPIDKeys().publicKey,
        auth: 'MTIzNDU2Nzg5MDEyMzQ1Ng',
      },
    },
    vapidPublicKey: keys.publicKey,
    vapidPrivateKey: keys.privateKey,
    subject: 'mailto:owner@example.test',
    payload: { title: 'Fixture', body: 'private reminder', deepLink: '/', tag: 'abc' },
  };
  const original = globalThis.fetch;
  let calls = 0;
  let encrypted = false;
  globalThis.fetch = async (_, init) => {
    calls++;
    encrypted =
      new Headers(init?.headers).get('content-encoding') === 'aes128gcm' &&
      !(await new Response(init?.body).text()).includes('private reminder');
    return new Response(null, { status: 201 });
  };
  try {
    const sent = await sendWebPushEndpoint(params);
    assert.equal(sent.delivered, true);
    assert.equal(encrypted, true);
    params.subscription.endpoint = 'https://invalid.example/';
    assert.equal((await sendWebPushEndpoint(params)).delivered, false);
    assert.equal(calls, 1);
  } finally {
    globalThis.fetch = original;
  }
});
