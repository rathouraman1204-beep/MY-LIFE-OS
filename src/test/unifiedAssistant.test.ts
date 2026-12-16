import 'fake-indexeddb/auto';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { createDefaultPreferences, db } from '@/db/database';
import { routeQuestion } from '@/features/assistant/intents';
import { answerLocal, period } from '@/features/assistant/personal';
import type { Transaction } from '@/types/domain';

const prefs = createDefaultPreferences();
const ask = (q: string) => answerLocal(routeQuestion(q,'INR')!, prefs);
const stamp = '2026-02-28T21:00:00.000Z'; // March 1 in India
function payment(id: string, amountMinor: number, extra: Partial<Transaction> = {}): Transaction {
  return {
    id, type: 'expense', date: '2026-02-28', amountMinor, accountId: 'test', category: 'Transport',
    description: 'Petrol', occurredAt: stamp, createdAt: stamp, updatedAt: stamp, recurrenceRule: 'none',
    isRecurring:false, ...extra,
  };
}

describe('one JARVIS conversation', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date(stamp));
  });
  afterEach(async () => {
    vi.useRealTimers();
    await Promise.all([db.transactions.clear(),db.workDays.clear(),db.workSettings.clear(),db.tasks.clear()]);
  });
  it.each(['How much i money spend yesterday','Kal kitna kharcha hua?', 'कल कितना खर्च हुआ?', 'Yesterday’s spending'])('answers %s from the local ledger', async q => {
    await db.transactions.bulkAdd([payment('1',14550),payment('2',450),payment('3',92000,{type:'income'}),
      payment('4',8888,{type:'transfer'}),payment('5',9900,{date:'2026-03-01'})]);
    const reply = await ask(q);
    expect(reply.answer).toContain('₹150 across 2 payments');
    expect(reply.path).toContain('2026-02');
  });
  it('avoids expected income and transfers in cash flow',async () => {
    await db.transactions.bulkAdd([payment('1',1000),payment('2',5200,{type:'income'}),
      payment('3',90000,{type:'income',incomeStatus:'expected'}),payment('4',2500,{type:'transfer'})]);
    expect((await ask('How much could I save last month?')).answer).toContain('₹42');
    expect((await ask('Compare my spending with last month')).answer).toContain('₹10 less');
  });
  it('uses the annual allowance and half days',async () => {
    await db.workSettings.put({id:'default',annualPaidLeaveDays:12,updatedAt:stamp});
    await db.workDays.put({id:'2026-01-05',status:'paid_leave',units:0.5,breakMinutes:0,notes:'',updatedAt:stamp});
    expect((await ask('How many leaves can I take?')).answer).toContain('11.5 paid leave days');
  });
  it('understands date follow-ups and does calendar math',() => {
    expect(routeQuestion('And last month?', 'INR','spend')).toMatchObject({topic:'spend'});
    expect(period('yesterday','2024-03-01','spend')?.start).toBe('2024-02-29');
    expect(period('this week','2026-03-01','review')?.start).toBe('2026-02-23');
    expect(period('last month','2026-01-01','work')?.start).toBe('2025-12-01');
  });
  it('handles salary and missing recorded rates without inventing earnings',async () => {
    const day = { id:'2026-03-01', status:'worked' as const, units:1 as const,
      breakMinutes:0,notes:'',updatedAt:stamp };
    await db.workDays.put(day);
    expect((await ask('My salary')).answer).toContain('missing pay rates');
    await db.workDays.put({ ...day, payRule:{ basis:'daily', currency:'INR', rateMinor:60000, paidDaysInMonth:26, paidLeaveMinutes:480 } });
    expect((await ask('My salary')).answer).toContain('₹600');
  });
  it('does not interpret sensitive or destructive input as an action or a cloud prompt',async () => {
    for (const q of ['delete expense 100','My password is example','Add 150 petrol yesterday']) {
      const request = routeQuestion(q,'INR');
      expect(request).not.toBeNull();
      expect((await answerLocal(request!,prefs)).action).toBeUndefined();
    }
  });
  it('only prepares actions before confirmation',async () => {
    expect((await ask('Add ₹150 for petrol')).action).toMatchObject({kind:'expense',draft:{category:'Petrol',amount:'150'}});
    expect((await ask('Start a 45-minute coding session')).action).toEqual({kind:'timer',minutes:45});
    expect((await ask('task revise maths')).action).toMatchObject({kind:'task'});
    expect((await ask('Create a project Life')).action).toMatchObject({kind:'project'});
    expect((await ask('Add ₹100 and ₹200 for food')).action).toBeUndefined();
    expect(await db.transactions.count()).toBe(0);
    expect(await db.tasks.count()).toBe(0);
  });
  it('distinguishes general conversation from private requests',() => {
    for (const q of ['Hey','Plan my study breaks','Explain a Python loop','How does WiFi work?'])
      expect(routeQuestion(q,'INR')).toBeNull();
    for (const q of ['What tasks are pending?', 'My work & salary','How productive was I this week?',
      'My study time today','Show my bank balance','Delete my transactions'])
      expect(routeQuestion(q,'INR')).not.toBeNull();
  });
});
