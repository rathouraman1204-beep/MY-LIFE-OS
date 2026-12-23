import { workspace } from '@/db/workspace';
import { db } from '@/db/database';
import { todayIso } from '@/lib/dates';
import { parseToMinor } from '@/lib/money';
import { generateId } from '@/lib/utils';
import { transactionSchema } from '@/types/schemas';
import { quickCategory, type ExpenseDraft } from './expenseText';

export const LAST_ACCOUNT_KEY = workspace.account;
export const categories = [
  { label: 'Food', category: 'Dining & Coffee', essentiality: 'discretionary' },
  { label: 'Petrol', category: 'Transport', essentiality: 'essential' },
  { label: 'Other', category: 'General', essentiality: 'essential' },
] as const;

export type Receipt = { id: string; updatedAt: string; account: string };

// Only explicit instructions can bypass the form. Never run on partial speech, model output or suggestions.
export function directExpense(text: string, currency: string, draft: ExpenseDraft) {
  if (currency !== 'INR' || draft.category === 'Other') return false;
  const line = text
    .trim()
    .toLowerCase()
    .replace(/[०-९]/g, (c) => String(c.charCodeAt(0) - 2406))
    .replace(/^(?:hey )?(?:jarvis|जार्विस|जारविस)[, ]+/, '')
    .replace(/^please /, '')
    .replace(/[.!।]$/, '')
    .replace(/\s+/g, ' ')
    .replace(/सूप/g, 'soup')
    .replace(/पेट्रोल/g, 'petrol')
    .replace(/खाना/g, 'food')
    .replace(/चाय/g, 'chai')
    .replace(/(\d) *(?:rupees?|rupay[e]?|rupaiye|रुपये|रुपए)(?= |$)/g, '$1');
  const prefix = /^(?:add|log|record|note|खर्च जोड़ो) (?:an? )?(?:expense )?/;
  const suffix = / (?:add kar(?: ?d[eo]|o)?|जोड़ दो|ऐड कर दो|ऐड करो|जोड़ो)$/;
  if (!prefix.test(line) && !suffix.test(line)) return false;
  const body = line.replace(prefix, '').replace(suffix, '').replace(/₹ */, '');
  const parsed =
    body.match(/^(\d+(?:\.\d{1,2})?) (?:for |on )?([a-z]+(?: [a-z]+)?)$/) ??
    body.match(/^([a-z]+(?: [a-z]+)??) (?:(?:ke|ka|के|का) )?(\d+(?:\.\d{1,2})?)$/);
  if (!parsed || !parsed.slice(1).includes(draft.amount)) return false;
  const label = parsed[1] === draft.amount ? parsed[2] : parsed[1];
  return !!label && quickCategory(label) === draft.category;
}

export function expenseReceipt(draft: ExpenseDraft) {
  const note = draft.note.trim().toLowerCase();
  const item = quickCategory(note) === draft.category ? note : draft.category.toLowerCase();
  return {
    title: 'Added ₹' + draft.amount + ' for ' + item,
    speech: 'Sir, added ' + draft.amount + ' rupees for ' + item + '.',
  };
}

// The panel has its own JS context without the app's sync hooks. Commit its outbox
// entry in the same transaction so closing the panel cannot lose an offline edit.
export async function saveVoiceExpense(text: string, draft: ExpenseDraft, panel = false) {
  return writeExpense(draft, panel, { text });
}

export function savePanelExpense(draft: ExpenseDraft, accountId: string) {
  return writeExpense(draft, true, { accountId });
}

async function writeExpense(
  draft: ExpenseDraft,
  panel: boolean,
  source: { text: string } | { accountId: string },
) {
  const manual = 'accountId' in source;
  const category = categories.find((c) => c.label === draft.category);
  const amountMinor = parseToMinor(draft.amount);
  if (
    !category ||
    !/^\d+(?:\.\d{1,2})?$/.test(draft.amount) ||
    !Number.isSafeInteger(amountMinor) ||
    amountMinor <= 0
  )
    return;
  let preferred = '';
  try {
    preferred = localStorage.getItem(LAST_ACCOUNT_KEY) ?? '';
  } catch {
    /* first use */
  }
  return db.transaction('rw', [db.preferences, db.accounts, db.transactions, db.syncOutbox], async () => {
    const prefs = await db.preferences.get('default');
    if (!prefs || prefs.currency !== 'INR' || (!manual && !directExpense(source.text, prefs.currency, draft)))
      return;
    const active = await db.accounts.filter((a) => !a.isArchived && !a.isDemo).sortBy('createdAt');
    const account = manual
      ? active.find((a) => a.id === source.accountId)
      : preferred
        ? active.find((a) => a.id === preferred)
        : active.length === 1
          ? active[0]
          : undefined;
    if (!account) return;
    const date = todayIso(prefs.timezone);
    const now = new Date();
    const timestamp = now.toISOString();
    const repeated = await db.transactions
      .where('date')
      .equals(date)
      .and(
        (row) =>
          row.type === 'expense' &&
          row.accountId === account.id &&
          row.amountMinor === amountMinor &&
          row.category === category.category &&
          Math.abs(now.getTime() - Date.parse(row.createdAt)) < 60000,
      )
      .first();
    if (repeated) return;
    const row = transactionSchema.parse({
      id: generateId(),
      type: 'expense',
      amountMinor,
      accountId: account.id,
      category: category.category,
      essentiality: category.essentiality,
      date,
      occurredAt: timestamp,
      description: category.label,
      notes: draft.note.trim() || undefined,
      isRecurring: false,
      recurrenceRule: 'none',
      createdAt: timestamp,
      updatedAt: timestamp,
    });
    await db.transactions.add(row);
    if (panel)
      await db.syncOutbox.put({
        id: 'transactions:' + row.id,
        tableName: 'transactions',
        recordId: row.id,
        op: 'upsert',
        payload: { ...row },
        updatedAt: timestamp,
        queuedAt: Date.now(),
      });
    return { id: row.id, updatedAt: timestamp, account: account.name };
  });
}

export async function undoVoiceExpense(receipt: Receipt, panel = false) {
  return db.transaction('rw', db.transactions, db.syncOutbox, async () => {
    const item = await db.transactions.get(receipt.id);
    if (!item || item.updatedAt !== receipt.updatedAt)
      throw Error('This entry has changed. Review it in Transactions.');
    await db.transactions.delete(receipt.id);
    if (panel)
      await db.syncOutbox.put({
        id: 'transactions:' + receipt.id,
        tableName: 'transactions',
        recordId: receipt.id,
        op: 'delete',
        updatedAt: new Date().toISOString(),
        queuedAt: Date.now(),
      });
  });
}
