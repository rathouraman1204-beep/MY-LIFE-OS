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
  const report = (state: string, extra: Record<string, string> = {}) =>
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
  const form = document.querySelector('form')!;
  const account = form.querySelector('select')!;
  const amount = form.querySelector<HTMLInputElement>('#amount')!;
  const note = form.querySelector<HTMLInputElement>('#note')!;
  const message = form.querySelector('p')!;
  const button = form.querySelector('button')!;
  const preferred = localStorage.getItem(LAST_ACCOUNT_KEY);
  if (accounts.length > 1) account.add(new Option('Choose account', ''));
  for (const a of accounts) account.add(new Option(a.name, a.id, false, a.id === preferred));
  amount.value = draft.amount;
  note.value = draft.note.slice(0, 180);
  form.querySelector<HTMLInputElement>('input[value="' + draft.category + '"]')!.checked = true;
  if (!preset) message.textContent = 'Check today’s expense before saving.';
  form.hidden = false;
  form.onsubmit = async (e) => {
    e.preventDefault();
    if (button.disabled || document.hidden) return;
    const value = amount.value.trim();
    if (!/^\d{1,9}(?:\.\d{1,2})?$/.test(value) || Number(value) <= 0) {
      message.textContent = 'Enter a positive amount with up to two decimal places.';
      amount.focus();
      return;
    }
    if (!account.value) {
      message.textContent = 'Choose a payment account.';
      return;
    }
    const selection = account.value;
    const entry: ExpenseDraft = {
      amount: value,
      category: (form.elements.namedItem('category') as RadioNodeList).value as ExpenseDraft['category'],
      note: note.value.trim(),
    };
    button.disabled = true;
    button.textContent = 'Saving…';
    message.textContent = '';
    try {
      const current = await verifiedSession();
      if (current?.owner !== owner || document.hidden) return report('login');
      const receipt = await savePanelExpense(entry, selection);
      if (receipt) {
        form.hidden = true;
        saved(receipt, entry);
        try {
          localStorage.setItem(LAST_ACCOUNT_KEY, selection);
        } catch {
          /* optional preference */
        }
        return;
      }
      message.textContent = 'Check your account or wait a minute if you just saved this amount.';
    } catch {
      message.textContent = 'Could not verify or save. Check your connection and try again.';
    }
    button.disabled = false;
    button.textContent = 'Save expense';
  };
  report('review');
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
