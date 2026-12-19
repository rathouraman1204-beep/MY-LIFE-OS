import 'fake-indexeddb/auto';
import { expect, it } from 'vitest';
import { buildDailyReminderPayloads } from '@/lib/androidBridge';
import { routeQuestion } from '@/features/assistant/intents';
import type { Habit, PlannerTask } from '@/types/domain';

const today='2026-12-16'; // Wednesday
const nowMs=new Date(today+'T22:00:00').getTime();
const task = {id:'one', date:today, status:'todo', startTime:'08:30', recurrence:'none', category:'study', title:'Study'} as PlannerTask;
const habit = {id:'water',name:'Water',frequency:'daily', reminderTime:'21:00'} as Habit;

it('keeps upcoming tasks past midnight and beyond sixteen entries',()=>{
  const tasks = Array.from({length:20}, (_,i)=>({...task, id:String(i),date:'2026-12-17'}));
  const rows=buildDailyReminderPayloads({today, nowMs, tasks:[...tasks,task,
    {...task, status:'done', date:'2026-12-18'}, {...task, startTime:'25:20'},
  ],habits:[]});
  expect(rows).toHaveLength(20);
  expect(rows[0]?.triggerAtMs).toBe(new Date('2026-12-17T08:30:00').getTime());
  expect(rows[0]?.repeatDays).toBe(0);
});

it('rolls past daily, weekly and custom days forward without reviving archived items',()=>{
  const rows=buildDailyReminderPayloads({today, nowMs, tasks:[{...task, recurrence:'weekly'}],
    habits:[habit, {...habit,id:'days',frequency:'custom_days',scheduledDays:[2,5]},
      {...habit,archived:true},{...habit,frequency:'custom_days',scheduledDays:[]}]});
  expect(rows.map(r=>r.repeatDays)).toEqual([127,36,8]);
  expect(rows.map(r=>new Date(r.triggerAtMs).getDate())).toEqual([17,18,23]);
});

it.each(['Jarvis, add ₹150 for petrol','Petrol ke 150 rupay add kar de','जार्विस पेट्रोल के १५० रुपये जोड़ दो'])('prepares a review for %s',question=>{
  expect(routeQuestion(question,'INR')).toMatchObject({reply:{action:{kind:'expense',draft:{category:'Petrol',amount:'150'}}}});
});
it('never commits voice requests, guesses between two amounts or changes currencies',()=>{
  expect(routeQuestion('25 minute ka timer lagao','INR')).toMatchObject({reply:{action:{kind:'timer',minutes:25}}});
  for(const [q,c] of [['petrol 100 or 200','INR'],['add 150 rupees for petrol','USD'],['delete petrol 150','INR']] as const)
    expect(routeQuestion(q,c)).not.toHaveProperty('reply.action');
});
