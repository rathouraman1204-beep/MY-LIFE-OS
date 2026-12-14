import { describe, expect, it, vi } from 'vitest';
import { LifeOsApiClientError, LifeOsV2Client } from '@contracts/api-client/LifeOsV2Client';

describe('Standalone Typed Frontend SDK (LifeOsV2Client)', () => {
  it('attaches Bearer token, X-Device-Id, Idempotency-Key, retries 503, and parses structured errors', async () => {
    const fetchMock = vi
      .fn<typeof fetch>()
      .mockResolvedValueOnce(
        new Response(JSON.stringify({ ok: false, error: { code: 'TRANSIENT', message: 'Busy', requestId: 'r1' } }), {
          status: 503,
        }),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            ok: true,
            requestId: 'r2',
            data: { processedStatus: 'processed', bannerMessage: 'Workplace detected. Attendance recorded at 18:54.' },
          }),
          { status: 200 },
        ),
      )
      .mockResolvedValueOnce(
        new Response(
          JSON.stringify({
            ok: false,
            error: { code: 'OWNER_ACCESS_RESTRICTED', message: 'Owner only', requestId: 'r3' },
          }),
          { status: 403 },
        ),
      );

    const client = new LifeOsV2Client({
      baseUrl: 'https://example.supabase.co/functions/v1/api-v2',
      getAccessToken: () => 'jwt-test-token',
      deviceId: 'vivo-android-1',
      fetchImpl: fetchMock,
      maxRetries: 1,
    });

    const geoRes = await client.sendGeofenceEvent({
      workplaceId: 'wp-1',
      transition: 'enter',
      occurredAt: '2026-12-14T13:24:00.000Z',
      deviceId: 'vivo-android-1',
      idempotencyKey: 'geo-key-1234',
    });
    expect(geoRes.processedStatus).toBe('processed');
    expect(fetchMock).toHaveBeenCalledTimes(2);

    const firstCallHeaders = fetchMock.mock.calls[0]?.[1]?.headers as Record<string, string>;
    expect(firstCallHeaders.Authorization).toBe('Bearer jwt-test-token');
    expect(firstCallHeaders['X-Device-Id']).toBe('vivo-android-1');
    expect(firstCallHeaders['Idempotency-Key']).toBe('geo-key-1234');

    await expect(client.getProfile()).rejects.toThrowError(LifeOsApiClientError);
  });
});
