// Private Android WebMessagePort. No exported JS interface, URL parameters or model calls.
import { db } from '@/db/database';
import { todayIso } from '@/lib/dates';
import { buildAndroidWidgetSnapshot } from '@/lib/androidBridge';
import type { ExpenseDraft } from './expenseText';
import { directAndroid } from '@/lib/androidTimers';
import { getSupabaseClient } from '@/sync/supabaseClient';
import { pushOutbox } from '@/sync/syncEngine';
import { routeQuestion } from '../assistant/intents';
import {
  categories,
  LAST_ACCOUNT_KEY,
  savePanelExpense,
  type Receipt,
  expenseReceipt,
  saveVoiceExpense,
  undoVoiceExpense,
} from './voiceExpense';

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

// Recompute only the finance part of the widget, keeping its existing to-do list.
async function refreshWidget(port: MessagePort, owner: string) {
  const prefs = await db.preferences.get('default');
  if (!prefs) return;
  const today = todayIso(prefs.timezone);
  const month = today.slice(0, 7);
  const [transactions, budgets] = await Promise.all([
    db.transactions.where('date').startsWith(month).reverse().sortBy('occurredAt'),
    db.budgets.where('month').equals(month).toArray(),
  ]);
  if (localStorage.getItem('life_verified_owner') !== owner) return;
  const { todos: _, ...fields } = buildAndroidWidgetSnapshot({
    prefs,
    today,
    month,
    tasks: [],
    transactions,
    budgets,
  });
  port.postMessage(JSON.stringify({ state: 'widget', fields }));
}

async function handle(port: MessagePort, text: string) {
  const report = (state: string, extra: Record<string, unknown> = {}) =>
    port.postMessage(JSON.stringify({ state, ...extra }));
  const preset = categories.find((c) => text === 'panel:' + c.label);
  const request = routeQuestion(text, 'INR');
  const action = request && 'reply' in request ? request.reply.action : undefined;
  if (!preset && action?.kind !== 'expense') return report('chat');
  const identity = await verifiedSession();
  if (!identity) return report('login');
  if (document.hidden) return;
  const { client, owner } = identity;

  function saved(receipt: Receipt, draft: ExpenseDraft) {
    const flush = async () => {
      if (navigator.onLine && localStorage.getItem('life_verified_owner') === owner)
        await pushOutbox(client, owner, 'transactions:' + receipt.id);
    };
    const upload = flush().catch(() => undefined);
    port.onmessage = async (e) => {
      if (e.data !== 'undo' || document.hidden) return;
      port.onmessage = null;
      try {
        const current = await verifiedSession();
        if (current?.owner !== owner || document.hidden) throw Error();
        await undoVoiceExpense(receipt, true);
        report('undone');
        void refreshWidget(port, owner).catch(() => undefined);
        void upload.then(flush).catch(() => undefined);
      } catch {
        report('undoFailed');
      }
    };
    report('saved', expenseReceipt(draft));
    void refreshWidget(port, owner).catch(() => undefined);
  }

  const draft: ExpenseDraft =
    action?.kind === 'expense' ? action.draft : { amount: '', note: '', category: preset?.label ?? 'Other' };
  if (!preset) {
    const receipt = await saveVoiceExpense(text, draft, true);
    if (receipt) return saved(receipt, draft);
  }
  const prefs = await db.preferences.get('default');
  const accounts = await db.accounts.filter((a) => !a.isArchived && !a.isDemo).sortBy('createdAt');
  if (prefs?.currency !== 'INR' || !accounts.length)
    return report('setup', {
      title: !accounts.length
        ? 'Add a payment account in Life OS first.'
        : 'Quick expenses need an INR account.',
    });
  if (localStorage.getItem('life_verified_owner') !== owner) return report('login');
  // Only the native sheet renders fields. This page stays hidden and owns
  // the authenticated, same-origin database connection for this one request.
  const preferred = localStorage.getItem(LAST_ACCOUNT_KEY);
  const selected = accounts.length === 1 ? accounts[0] : accounts.find((a) => a.id === preferred);
  let pending = false;
  const reject = (title: string) => report('invalid', { title });
  port.onmessage = async ({ data }) => {
    if (pending || document.hidden || typeof data !== 'string' || data.length > 4096) return;
    let input;
    try {
      input = JSON.parse(data);
    } catch {
      return reject('Check your entry and try again.');
    }
    if (input?.type !== 'save') return;
    if (
      typeof input.amount !== 'string' ||
      !/^\d{1,9}(?:\.\d{1,2})?$/.test(input.amount) ||
      Number(input.amount) <= 0
    )
      return reject('Enter an amount above zero with up to two decimal places.');
    const category = categories.find((c) => c.label === input.category);
    if (!category || typeof input.note !== 'string' || input.note.length > 180)
      return reject('Check the category and note.');
    const account = accounts.find((a) => a.id === input.accountId);
    if (!account) return reject('Choose a payment account.');
    const entry: ExpenseDraft = { amount: input.amount, category: category.label, note: input.note.trim() };
    pending = true;
    try {
      const current = await verifiedSession();
      if (current?.owner !== owner || document.hidden) return report('login');
      const receipt = await savePanelExpense(entry, account.id);
      if (!receipt) return reject('Check the account or wait a minute if you just saved this amount.');
      saved(receipt, entry);
      try {
        localStorage.setItem(LAST_ACCOUNT_KEY, account.id);
      } catch {
        /* optional preference */
      }
    } catch {
      reject('Could not verify or save. Check your connection and try again.');
    } finally {
      pending = false;
    }
  };
  report('review', {
    amount: draft.amount,
    note: draft.note.slice(0, 180),
    category: draft.category,
    categories: categories.map((c) => c.label),
    accounts: accounts.map(({ id, name }) => ({ id, name })),
    accountId: selected?.id ?? '',
  });
}

if (directAndroid && window.top === window) {
  function receive(event: MessageEvent) {
    const port = event.ports[0];
    if (!port || typeof event.data !== 'string' || event.data.length > 1800) return;
    window.removeEventListener('message', receive);
    void handle(port, event.data).catch(() => port.postMessage(JSON.stringify({ state: 'failed' })));
  }
  window.addEventListener('message', receive);
}
