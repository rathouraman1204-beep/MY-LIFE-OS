// Private Android WebMessagePort. No exported JS interface, URL parameters or model calls.
import { directAndroid } from '@/lib/androidTimers';
import { getSupabaseClient } from '@/sync/supabaseClient';
import { pushOutbox } from '@/sync/syncEngine';
import { routeQuestion } from '../assistant/intents';
import { directExpense, expenseReceipt, saveVoiceExpense, undoVoiceExpense } from './voiceExpense';

async function verifiedSession() {
  const bound = localStorage.getItem('life_verified_owner');
  const client = getSupabaseClient();
  if (!client || !bound) return;
  const {
    data: { session },
    error,
  } = await client.auth.getSession();
  if (error || session?.user.id !== bound || !(Number(session.expires_at) > Date.now() / 1000)) return;
  if (navigator.onLine && (await client.rpc('is_allowed_owner')).data !== true) return;
  if (localStorage.getItem('life_verified_owner') !== bound) return;
  return { client, owner: bound };
}

async function handle(port: MessagePort, text: string) {
  const report = (state: string, extra: Record<string, string> = {}) =>
    port.postMessage(JSON.stringify({ state, ...extra }));
  const request = routeQuestion(text, 'INR');
  if (!request || !('reply' in request) || request.reply.action?.kind !== 'expense') {
    report('chat');
    return;
  }
  const draft = request.reply.action.draft;
  if (!directExpense(text, 'INR', draft)) {
    report('review');
    return;
  }
  const identity = await verifiedSession();
  if (!identity) {
    report('login');
    return;
  }
  if (document.hidden) return;
  const receipt = await saveVoiceExpense(text, draft, true);
  if (!receipt) {
    report('review');
    return;
  }

  // Serialize upload and reversal. If Android closes the panel mid-request,
  // the durable outbox is retried on the next normal sync.
  const flush = async () => {
    if (navigator.onLine && localStorage.getItem('life_verified_owner') === identity.owner)
      await pushOutbox(identity.client, identity.owner, 'transactions:' + receipt.id);
  };
  const upload = flush().catch(() => undefined);
  port.onmessage = async (e) => {
    if (e.data !== 'undo' || document.hidden) return;
    port.onmessage = null;
    try {
      const current = await verifiedSession();
      if (current?.owner !== identity.owner || document.hidden) throw Error();
      await undoVoiceExpense(receipt, true);
      report('undone');
      void upload.then(flush).catch(() => undefined);
    } catch {
      report('undoFailed');
    }
  };
  report('saved', expenseReceipt(draft));
}

if (directAndroid && window.top === window) {
  window.addEventListener(
    'message',
    (event) => {
      const port = event.ports[0];
      if (!port || typeof event.data !== 'string' || event.data.length > 1800) return;
      void handle(port, event.data).catch(() => port.postMessage(JSON.stringify({ state: 'failed' })));
    },
    { once: true },
  );
}
