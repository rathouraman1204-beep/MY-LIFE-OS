import 'fake-indexeddb/auto';
import { beforeEach, expect, it } from 'vitest';
import { createDefaultPreferences, db } from '@/db/database';
import {
  directExpense,
  LAST_ACCOUNT_KEY,
  saveVoiceExpense,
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
