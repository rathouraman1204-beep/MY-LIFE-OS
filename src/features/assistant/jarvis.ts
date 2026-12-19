import { getSupabaseClient } from '@/sync/supabaseClient';

export const models = ['openai/gpt-oss-120b', 'openai/gpt-oss-20b'] as const;
export type Model = (typeof models)[number];
export type Lookup = '' | 'wiki' | 'live' | 'web';
export type Usage = {
  ready: boolean;
  paused: boolean;
  webEnabled: boolean;
  models: { model: Model; requests: number; tokens: number }[];
};
export type Chat = { id: string; title: string; updated_at: string };
export type Answer = {
  answer: string;
  model?: string;
  sources?: { title: string; url: string }[];
  checkedAt?: string;
};
export type Turn = Answer & { question: string };
const client = () => {
  const c = getSupabaseClient();
  if (!c) throw Error('Sign in to use cloud chat.');
  return c;
};

async function call<T>(body: Record<string, unknown>, signal?: AbortSignal) {
  const { data, error } = await client().functions.invoke<T>('jarvis', { body, signal });
  if (error || !data) {
    const detail = await error?.context?.json?.().catch(() => null);
    throw Error(
      detail?.error?.message ||
        (error?.context?.status === 401
          ? 'Sign in again for cloud chat.'
          : 'Cloud unavailable. Try again or switch to Device.'),
    );
  }
  return data;
}
export const usage = () => call<Usage>({ op: 'status' });

export async function listChats(owner: string) {
  const { data, error } = await client()
    .from('ai_conversations')
    .select('id,title,updated_at')
    .eq('user_id', owner)
    .order('updated_at', { ascending: false })
    .limit(100);
  if (error) throw Error('Could not load recent chats.');
  return data as Chat[];
}
export async function removeChat(owner: string, id: string) {
  const { data, error } = await client()
    .from('ai_conversations')
    .delete()
    .eq('id', id)
    .eq('user_id', owner)
    .select('id')
    .single();
  if (error || !data) throw Error('Could not delete this chat.');
}
export async function loadChat(owner: string, id: string) {
  const { data, error } = await client()
    .from('ai_messages')
    .select('role,content,model,structured_response')
    .eq('user_id', owner)
    .eq('conversation_id', id)
    .in('provider', ['groq','openai'])
    .order('created_at', { ascending: false })
    .limit(100);
  if (error) throw Error('Could not open this chat.');
  const turns: Turn[] = [];
  let question = '';
  for (const r of data.reverse()) {
    if (r.role === 'user') question = r.content;
    if (r.role === 'assistant' && question) {
      const meta = r.structured_response;
      turns.push({
        question,
        answer: r.content,
        model: r.model,
        sources: Array.isArray(meta?.sources)
          ? meta.sources.filter(
              (s: { url?: string }) => typeof s?.url === 'string' && s.url.startsWith('https://'),
            )
          : [],
        checkedAt: meta?.checkedAt,
      });
      question = '';
    }
  }
  return turns;
}

export async function readStream(response: Response, onText: (part: string) => void) {
  const reader = response.body?.getReader();
  if (!reader) throw Error('Streaming is unavailable on this device.');
  const decoder = new TextDecoder();
  let buffer = '';
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      buffer += decoder.decode(value, { stream: true });
      const lines = buffer.split('\n');
      buffer = lines.pop()!;
      for (const line of lines) {
        if (!line.startsWith('data: ')) continue;
        const event = JSON.parse(line.slice(6));
        if (event.error) throw Error(event.error);
        if (event.part) onText(event.part);
        if (event.done && event.chatId && event.answer) return event as Answer & { chatId: string };
      }
    }
    throw Error('Connection interrupted. Check saved chats before retrying.');
  } finally {
    reader.releaseLock();
  }
}
export async function chat(
  prompt: string,
  model: Model,
  chatId: string | null,
  lookup: Lookup,
  signal: AbortSignal,
  onText: (part: string) => void,
) {
  const response = await call<Response>(
    { prompt, model, chatId, lookup, requestId: crypto.randomUUID() },
    signal,
  );
  return readStream(response, onText);
}
