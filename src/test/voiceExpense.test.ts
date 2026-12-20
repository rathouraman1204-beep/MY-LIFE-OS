import 'fake-indexeddb/auto';
import { beforeEach, expect, it } from 'vitest';
import { createDefaultPreferences, db } from '@/db/database';
import {
  directExpense,
  expenseReceipt,
  LAST_ACCOUNT_KEY,
  saveVoiceExpense,
  savePanelExpense,
  undoVoiceExpense,
} from '@/features/finance/voiceExpense';
import { routeQuestion } from '@/features/assistant/intents';

const command = 'Add 150 for petrol';
const draft = { amount: '150', category: 'Petrol', note: 'petrol' } as const;
const account = {
  id: 'bank',
  type: 'bank',
  name: 'Example',
  openingBalanceMinor: 0,
  color: 'blue',
  isArchived: false,
  createdAt: '2025',
  updatedAt: '2025',
} as const;
beforeEach(async () => {
  localStorage.removeItem(LAST_ACCOUNT_KEY);
  await db.syncOutbox.clear();
  await db.transactions.clear();
  await db.accounts.clear();
  await db.accounts.put(account);
  await db.preferences.put({ ...createDefaultPreferences(), currency: 'INR' });
});
it.each([
  command,
  'Petrol ke 150 rupay add kar de',
  'जार्विस पेट्रोल के १५० रुपये जोड़ दो',
  'Log ₹150 for lunch',
  'Add ₹150 for petrol.',
])('recognises explicit requests %s', async (line) => {
  const request = routeQuestion(line, 'INR');
  if (!request || !('reply' in request) || request.reply.action?.kind !== 'expense')
    throw Error('not parsed');
  expect(await saveVoiceExpense(line, request.reply.action.draft)).toBeDefined();
  expect((await db.transactions.toArray())[0]?.amountMinor).toBe(15000);
});
it.each([
  'petrol 150',
  'add 150 for petrol tomorrow',
  'do not add 150 for petrol',
  'add 150 or 200 petrol',
  'did I add 150 for petrol?',
  'add 150 for petrol and coffee',
  'add $150 for petrol',
])('does not bypass review for %s', (line) => {
  expect(directExpense(line, 'INR', draft)).toBe(false);
});
it('prevents duplicates, undoes only the saved entry, protects edited entries', async () => {
  const [receipt, repeat] = await Promise.all([
    saveVoiceExpense(command, draft),
    saveVoiceExpense(command, draft),
  ]);
  expect(receipt).toBeTruthy();
  expect(repeat).toBeUndefined();
  await undoVoiceExpense(receipt!);
  expect(await db.transactions.count()).toBe(0);
  const other = await saveVoiceExpense(command, draft);
  await db.transactions.update(other!.id, { updatedAt: 'changed' });
  await expect(undoVoiceExpense(other!)).rejects.toThrow('changed');
  expect(await db.transactions.count()).toBe(1);
});
it('requires a preferred account if there are several and honors currency', async () => {
  await db.accounts.put({ ...account, id: 'second' });
  expect(await saveVoiceExpense(command, draft)).toBeUndefined();
  localStorage.setItem(LAST_ACCOUNT_KEY, 'second');
  await db.preferences.update('default', { currency: 'USD' });
  expect(await saveVoiceExpense(command, draft)).toBeUndefined();
  await db.preferences.update('default', { currency: 'INR' });
  await saveVoiceExpense(command, draft);
  expect((await db.transactions.toArray())[0]?.accountId).toBe('second');
});

it.each(['add 60 rupees for soup', 'Add ₹60 for soup.', 'Soup ke 60 rupay add kar de', 'सूप के ६० रुपये जोड़ दो'])(
  'saves and reverses a panel expense with a durable outbox for %s',
  async (text) => {
    const request = routeQuestion(text, 'INR');
    if (!request || !('reply' in request) || request.reply.action?.kind !== 'expense')
      throw Error('not parsed');
    const parsed = request.reply.action.draft;
    expect(parsed.category).toBe('Food');
    expect(expenseReceipt(parsed)).toEqual({
      title: 'Added ₹60 for soup',
      speech: 'Sir, added 60 rupees for soup.',
    });
    const result = await saveVoiceExpense(text, parsed, true);
    expect(result).toBeDefined();
    const key = 'transactions:' + result!.id;
    expect(await db.syncOutbox.get(key)).toMatchObject({
      op: 'upsert',
      payload: { amountMinor: 6000, category: 'Dining & Coffee' },
    });
    expect(await saveVoiceExpense(text, parsed, true)).toBeUndefined();
    await undoVoiceExpense(result!, true);
    expect(await db.transactions.count()).toBe(0);
    expect(await db.syncOutbox.get(key)).toMatchObject({ op: 'delete' });
  },
);

it('rolls back the expense if a panel sync entry cannot be written', async () => {
  function fail() {
    throw Error('Outbox blocked');
  }
  db.syncOutbox.hook('creating', fail);
  try {
    await expect(saveVoiceExpense(command, draft, true)).rejects.toThrow('Outbox blocked');
    expect(await db.transactions.count()).toBe(0);
  } finally {
    db.syncOutbox.hook('creating').unsubscribe(fail);
  }
});

it('saves a custom category and note only to the selected active account', async () => {
  const item = { amount: '85.50', category: 'Other', note: 'Parking' } as const;
  await db.accounts.put({ ...account, id: 'secondary' });
  await db.accounts.put({ ...account, id: 'closed', isArchived: true });
  expect(await savePanelExpense(item, 'closed')).toBeUndefined();
  expect(await savePanelExpense(item, 'missing')).toBeUndefined();
  for (const amount of ['0', '-30', '20.055', '2e4', 'NaN', '1,5']) {
    expect(await savePanelExpense({ ...item, amount }, 'bank')).toBeUndefined();
  }
  const saved = await savePanelExpense(item, 'secondary');
  expect(await db.transactions.count()).toBe(1);
  expect(await db.syncOutbox.get('transactions:' + saved!.id)).toMatchObject({
    op: 'upsert',
    payload: { amountMinor: 8550, notes: 'Parking', category: 'General', accountId: 'secondary' },
  });
  expect(await savePanelExpense(item, 'secondary')).toBeUndefined();
  await undoVoiceExpense(saved!, true);
  expect(await db.transactions.count()).toBe(0);
});
