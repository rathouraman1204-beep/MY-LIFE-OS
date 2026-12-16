import { describe, expect, it, vi } from 'vitest';
import { readStream, removeChat } from '@/features/assistant/jarvis';

const client = vi.hoisted(() => ({ from: vi.fn() }));
vi.mock('@/sync/supabaseClient', () => ({ getSupabaseClient: () => client }));

describe('JARVIS', () => {
  it('decodes split UTF-8 packets and returns the saved conversation ID', async () => {
    const data = new TextEncoder().encode(
      'data: {"part":"नमस्ते"}\r\n\r\ndata: {"done":true,"answer":"नमस्ते","chatId":"sample"}\n\n',
    );
    const response = new Response(
      new ReadableStream({
        start(controller) {
          for (const byte of data) controller.enqueue(Uint8Array.of(byte));
          controller.close();
        },
      }),
    );
    const update = vi.fn();
    expect(await readStream(response, update)).toEqual({ done: true, answer: 'नमस्ते', chatId: 'sample' });
    expect(update).toHaveBeenCalledWith('नमस्ते');
  });

  it('does not accept a partial answer without a save confirmation', async () => {
    await expect(readStream(new Response('data: {"part":"Hello"}\n\n'), vi.fn())).rejects.toThrow(
      'interrupted',
    );
    await expect(readStream(new Response('data: {"error":"Save failed"}\n\n'), vi.fn())).rejects.toThrow(
      'Save failed',
    );
  });

  it('requires both owner and chat ID and reports a missing row on delete', async () => {
    const builder = {
      delete: vi.fn().mockReturnThis(),
      eq: vi.fn().mockReturnThis(),
      select: vi.fn().mockReturnThis(),
      single: vi.fn().mockResolvedValue({ data: null }),
    };
    client.from.mockReturnValue(builder);
    await expect(removeChat('owner', 'chat')).rejects.toThrow('Could not delete');
    expect(client.from).toHaveBeenCalledWith('ai_conversations');
    expect(builder.eq.mock.calls).toEqual([
      ['id', 'chat'],
      ['user_id', 'owner'],
    ]);
  });
});
