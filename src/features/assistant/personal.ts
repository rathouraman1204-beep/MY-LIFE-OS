import { db } from '@/db/database';
import { addDaysIso, addMonthsIso, formatDateInTz, formatReadableDate, getWeekBounds, todayIso } from '@/lib/dates';
import { formatMoney } from '@/lib/money';
import { estimateWorkPay } from '@/lib/workPay';
import type { UserPreferences } from '@/types/domain';
import type { LocalReply, LocalRequest, Topic } from './intents';

type Period = { start: string; end: string; label: string };
const dayRange = (date: string, label: string): Period => ({ start: date, end: date, label });
function monthRange(day: string, offset: number): Period {
  const month = addMonthsIso(day.slice(0,7), offset);
  return {
    start: month + '-01',
    end: offset === 0 ? day : addDaysIso(addMonthsIso(month,1) + '-01',-1),
    label: offset === 0 ? 'This month so far' : 'Last month',
  };
}

export function period(line: string, today: string, topic: Topic): Period | null {
  if (/\b(?:next|tomorrow)\b/.test(line)) return null;
  if (/day before yesterday|parso|परसों/.test(line)) return dayRange(addDaysIso(today,-2),'Day before yesterday');
  if (/\byesterday\b|\bkal\b|कल/.test(line)) return dayRange(addDaysIso(today,-1),'Yesterday');
  if (/\b(today|aaj)\b|आज/.test(line)) return dayRange(today,'Today');
  if (/last 7 days|past 7 days|पिछले 7 दिन/.test(line)) return { start: addDaysIso(today,-6), end: today, label: 'Last 7 days' };
  if (/\b(last|previous|pichl[ae]|pichhl[ae]) (month|mahin\w*)|पिछले महीने/.test(line)) return monthRange(today,-1);
  if (/\b(month|monthly|mahin\w*)\b|महीन/.test(line)) return monthRange(today,0);
  if (/\b(last|previous|pichl[ae]) (week|hafte)|पिछले हफ्ते/.test(line))
    return { ...getWeekBounds(addDaysIso(today,-7)), label: 'Last week' };
  if (/week|haft[ae]|हफ्त/.test(line) || topic === 'review')
    return { start: getWeekBounds(today).start, end: today, label: 'This week so far' };
  const iso = line.match(/\b\d{4}-\d\d-\d\d\b/)?.[0];
  if (iso) return addDaysIso(iso,0) === iso ? dayRange(iso,formatReadableDate(iso)) : null;
  if (/\b(tomorrow|year|monday|tuesday|wednesday|thursday|friday|saturday|sunday|days?|ago|january|february|march|april|may|june|july|august|september|october|november|december)\b/.test(line.replace(/worked days|days (?:i )?(?:have i )?worked|days did i work/g,''))) return null;
  if (topic === 'tasks' && /pending|unfinished|open tasks|overdue|बाकी/.test(line))
    return { start: '0001-01-01', end: today, label: 'Due through today' };
  return topic === 'work' || topic === 'savings' ? monthRange(today,0) : dayRange(today,'Today');
}

async function studyMinutes(range: Period, timezone: string) {
  const sessions = await db.studySessions.where('startedAt')
    .between(addDaysIso(range.start,-1),addDaysIso(range.end,2),true,false).toArray();
  return sessions.reduce((total, session) => {
    const date = formatDateInTz(new Date(session.startedAt),timezone);
    return total + (date >= range.start && date <= range.end ? session.durationMinutes : 0);
  },0);
}

export async function answerLocal(request: LocalRequest, prefs: UserPreferences): Promise<LocalReply> {
  if ('reply' in request) return request.reply;
  const { line, topic } = request;
  const today = todayIso(prefs.timezone);
  const money = (amount: number) => formatMoney(amount, prefs.currency);
  const reply = (answer: string, path: string, label: string) => ({ answer, topic, path, label });
  if (topic === 'leave') {
    const year = today.slice(0,4);
    const [settings, records] = await Promise.all([
      db.workSettings.get('default'), db.workDays.where('id').startsWith(year + '-').toArray(),
    ]);
    const used = records.reduce((n,r)=> n + (r.status === 'paid_leave' ? r.units : 0), 0);
    const quota = settings?.annualPaidLeaveDays;
    const balance = quota == null ? 'Set your annual allowance in Work to calculate the balance.'
      : quota >= used ? (quota-used) + ' paid leave days remaining.' : (used-quota) + ' days over your allowance.';
    return reply(balance + '\n' + used + ' paid leave days recorded for ' + year + ', including planned dates.', '/work','Review leave');
  }
  const range = period(line,today,topic);
  if (!range) return {answer:'Which dates? Try yesterday, this week, last month or a date like 2026-05-10.', topic};
  const {start,end,label} = range;
  const dates = start === end ? formatReadableDate(start) : formatReadableDate(start) + ' – ' + formatReadableDate(end);
  const header = (label === dates || label === 'Due through today' ? label : label + ' · ' + dates) + '\n';
  if (topic === 'work') {
    const rows = await db.workDays.where('id').between(start,end,true,true).toArray();
    const worked = rows.reduce((n,r) => n + (r.status === 'worked' ? r.units : 0),0);
    const currencies = new Set(rows.flatMap(r => r.payRule ? [r.payRule.currency] : []));
    if (currencies.size > 1) return reply(header + worked + ' worked days. Review the different pay currencies in Work.', '/work', 'Review shifts');
    const payCurrency = [...currencies][0] ?? prefs.currency;
    const pay = rows.map(r=>estimateWorkPay(r,r.payRule));
    const result = !rows.length ? 'No shifts recorded.' : worked + ' worked days. ' +
      (pay.includes(null) ? 'Check missing pay rates or shift times.' :
        'Estimated earnings for recorded days ' + formatMoney(pay.reduce<number>((n,p) => n + (p ?? 0),0), payCurrency) + '.');
    return reply(header + result,'/work','Review shifts');
  }
  if (topic === 'tasks' || topic === 'review') {
    const tasks = await db.tasks.where('date').between(start,end,true,true).toArray();
    const open = tasks.filter(t=>t.status !== 'done');
    if (topic === 'review') {
      const minutes = await studyMinutes(range,prefs.timezone);
      return reply(header + minutes + ' study minutes logged.\n' + (tasks.length-open.length) + ' of ' +
        tasks.length + ' scheduled tasks done. ' + open.length + ' still open.', '/planning/daily','Open planner');
    }
    const titles = open.slice(0,10).map(t=>'• ' + t.title + (t.date === today ? '' : ' · ' + formatReadableDate(t.date)));
    if (open.length > 10) titles.push('And ' + (open.length - 10) + ' more.');
    return reply(header + (titles.join('\n') || 'No unfinished tasks.'),'/planning/daily','Open planner');
  }
  if (topic === 'study') {
    const minutes = await studyMinutes(range,prefs.timezone);
    return reply(header + minutes + (start === today && end === today ? ' of ' + prefs.dailyStudyTargetMinutes : '') +
      ' study minutes logged.', '/growth/timer','Open focus timer');
  }

  const fuel = topic === 'spend' && /petrol|fuel|diesel|पेट्रोल/.test(line);
  const food = topic === 'spend' && /\b(food|meal|lunch|dinner|coffee|chai)\b|खाना/.test(line);
  async function totals(window: Period) {
    const rows = await db.transactions.where('date').between(window.start,window.end,true,true).toArray();
    const spent = rows.filter(r => {
      if (r.type !== 'expense') return false;
      const detail = [r.category,r.description,r.notes].join(' ');
      if (fuel) return /\b(petrol|fuel|diesel|refuel)\b|पेट्रोल/i.test(detail);
      if (food) return /dining|food|lunch|meal|dinner|coffee|chai|snacks|swiggy|zomato|खाना/i.test(detail);
      return true;
    });
    return {
      count: spent.length,
      amount: spent.reduce((sum,r)=>sum+r.amountMinor,0),
      income: rows.reduce((sum,r)=>sum+(r.type==='income' && r.incomeStatus!=='expected' ? r.amountMinor : 0),0),
    };
  }
  const scope = fuel ? 'Fuel' : food ? 'Food' : 'Expenses';
  const transactions = (answer: string, date = end) => reply(answer,'/finance/transactions?month=' + date.slice(0,7),'View transactions');
  if (topic === 'spend' && /compare|versus|\bvs\b|comparison|तुलना/.test(line)) {
    if (!/month|mahin|महीन/.test(line)) return {topic,answer:'Try “Compare my spending with last month”.'};
    const [current,last] = await Promise.all([totals(monthRange(today,0)),totals(monthRange(today,-1))]);
    const delta = current.amount-last.amount;
    return transactions(scope + ' · This month so far ' + money(current.amount) + '\nLast full month ' +
      money(last.amount) + '\n' + (delta===0 ? 'Same total.' : money(Math.abs(delta)) + (delta>0?' more':' less') + ' so far.'),today);
  }
  const { amount, count, income } = await totals(range);
  if (topic === 'savings') {
    const surplus = income-amount;
    return transactions(header + 'Received ' + money(income) + ' · Spent ' + money(amount) + '\n' +
      (surplus < 0 ? 'Shortfall ' : 'Available surplus ') + money(Math.abs(surplus)) +
      '. Based on logged cash flow, before future bills and excluding expected income.');
  }
  const formatted = money(amount);
  const answer = header + scope + ' · ' + formatted + ' across ' + count +
    (count === 1 ? ' payment.' : ' payments.') + (count ? '' : '\nNo matching expenses recorded on this device.');
  return {
    ...transactions(answer),
    spending: { scope, dateLabel: dates, amount: formatted, count, period: label },
  };
}
