import { privateText } from '../../../supabase/functions/_shared/publicQuestions';
import { readExpense, type ExpenseDraft } from '@/features/finance/expenseText';

export type Topic = 'spend' | 'savings' | 'work' | 'leave' | 'study' | 'tasks' | 'review';
export type Action =
  | { kind: 'expense'; draft: ExpenseDraft }
  | { kind: 'timer'; minutes: number }
  | { kind: 'task' | 'project'; title: string };

export type LocalReply = {
  answer: string;
  topic?: Topic;
  spending?: {
    scope: 'Expenses' | 'Food' | 'Fuel';
    dateLabel: string;
    amount: string;
    count: number;
    period: string;
  };
  action?: Action;
  path?: string;
  label?: string;
};

export type LocalRequest = { topic: Topic; line: string } | { reply: LocalReply };
const hint = (answer: string): LocalRequest => ({ reply: { answer } });
const review = (answer: string, action: Action): LocalRequest => ({ reply: { answer, action } });

const digits = (s: string) => s.replace(/[०-९]/g, (n) => String(n.charCodeAt(0) - 2406));

// Only user input can create a local action. Never interpret a model reply as a command.
export function routeQuestion(raw: string, currency: string, previous?: Topic): LocalRequest | null {
  const question = digits(raw.trim()).replace(/^(?:hey\s+)?(?:(?:jarvis|जार्विस|जारविस)[,\s]+)?(?:please\s+)?/i, '').trim();
  const line = question.toLowerCase().replace(/[?.!।]+$/, '').trim();
  const query = (topic: Topic): LocalRequest => ({ topic, line });

  // A credential or destructive instruction should never be forwarded or turned into an add action.
  if (/\b(password|passcode|otp|api key|pin code|account number|bank statement)\b|(?:gsk_|sb_secret_)[\w-]+/.test(line))
    return hint('Keep passwords, keys and banking details out of chat.');
  if (/^(?:delete|remove|erase|clear|edit|update|cancel)\b/.test(line))
    return hint('Open the relevant Life OS page to change or delete existing records.');

  const task = question.match(/^(?:add (?:a )?task|create (?:a )?task|task|remind me to|टास्क जोड़ो|काम जोड़ो)\s*[:\-]?\s+(.+)$/i);
  const project = question.match(/^(?:(?:new|create|add)(?: a)?(?: new)? project|प्रोजेक्ट बनाओ)\s*[:\-]?\s+(.+)$/i);
  if (task || project) {
    const title = (task ?? project)![1]!.trim();
    if (title.length > 180) return hint('Choose a shorter title, up to 180 characters.');
    return task
      ? review('Add “' + title + '” to today’s plan?', { kind: 'task', title })
      : review('Create “' + title + '” in Projects?', { kind: 'project', title });
  }

  const timer = line.match(/^(?:(?:start|set|run|begin)\s+)?(?:an?\s+)?(\d+)\s*[- ]?\s*(?:min(?:ute)?s?|मिनट)(?:\s+(?:का|की|ka|ki))?\s+(?:coding|study|focus|pomodoro|timer|टाइमर|पढ़ाई)(?:\s|$)/i);
  const reverse = line.match(/^(?:start |set )?(?:a )?(?:focus |coding |study |pomodoro )?(?:session|timer|pomodoro) (?:for )?(\d+)\s*min/);
  if (timer || reverse) {
    const minutes = Number((timer ?? reverse)![1]);
    if (minutes < 5 || minutes > 180) return hint('Choose a focus length from 5 to 180 minutes.');
    return review('Start a ' + minutes + '-minute focus session?', { kind: 'timer', minutes });
  }

  // A public pump price question is different from the owner's fuel spending.
  if (!privateText(line) && !/\b(?:add|log|record|spent|paid|spend|kharcha)\b|₹|खर्च/.test(line)
      && /\b(?:petrol|diesel|fuel)\b|पेट्रोल/.test(line)
      && /\b(?:rate|price|prices|cost|daam)\b|कीमत/.test(line)) return null;

  // Keep advice and tutorials distinct from queries about logged activity.
  if (/^(?:plan my study breaks|how does .+ work|explain |teach me |how (?:can i|to) (?:improve|learn|study|focus))/.test(line)
      && !/\b(my (?:salary|spending|expenses|accounts?|tasks|payments)|i spent)\b|₹/.test(line)) return null;
  const asking = /^(?:how|what|when|where|show|tell|compare|list|did|kitn|kya)|\b(?:kitn[iae]|total|compare|summary|breakdown)\b|कितन|कुल/.test(line);
  const dated = /\b(?:yesterday|tomorrow|kal|last week|last month|\d{4}-\d\d-\d\d)\b|कल/.test(line);
  const expenseWord = /\b(log|paid|add|note|spent|record|expense|fuel|petrol|coffee|chai|food|lunch|dinner|diesel|kharch[a]?|rupay[e]?)\b|खर्च|पेट्रोल|चाय|खाना|रुपये|₹/.test(line);
  if (!asking && dated && expenseWord && /\d/.test(line) && /^(add|log|spent|record|paid|note)\b/.test(line))
    return hint('Use a single amount and category, then choose the date on the expense form before saving.');
  if (!asking && !dated && expenseWord && /\d/.test(line) && !/\b(?:salary|income|save|savings|budget|minutes?|days?|weeks?|months?|leave)\b/.test(line)) {
    if (currency !== 'INR' && /rupees?|rupay|rupaiye|रुपए|रुपये/i.test(question))
      return hint('This amount is in rupees. Check the currency before adding the expense.');
    const input = question.replace(/^(?:(?:log|add|note|spent|record|paid)(?: an?)?(?: expense)?\s+|खर्च जोड़ो\s+)/i, '')
      .replace(/[.!।]$/, '')
      .replace(/\s+(?:add kar(?: ?d[eo]|o)?|जोड़ दो|ऐड कर दो|ऐड करो|जोड़ो)$/i, '')
      .replace(/(?:^|\s)(?:ke|का|के|ka)\s+(?=₹?\d)/ig, ' ')
      .replace(/(\d)\s*(?:rupees?|rupay[e]?|rupaiye|रुपए|रुपये)(?=\s|$)/ig,'$1')
      .replace(/सूप/g, 'soup').replace(/पेट्रोल/g, 'petrol').replace(/चाय/g, 'chai').replace(/खाना/g, 'food');
    const draft = readExpense(input, currency);
    if (!draft) return hint('Use one amount in ' + currency + ', for example “150 petrol”.');
    return review('Check the amount, date and account before saving.', {
      kind: 'expense', draft: { ...draft, note: draft.note.replace(/^for\s+/i, '') },
    });
  }

  if (/\b(productive|productivity|weekly review|weekly reset)\b|हफ्ते की रिपोर्ट/.test(line)) return query('review');
  if (/\b(leave|leaves|chutti|chhutti|chutiyan|chuttiyan)\b|छुट्ट/.test(line)) return query('leave');
  if (/\b(savings?|save|surplus|bachat|bacha|bache|bachenge)\b|बचत|बचा|बचे/.test(line)) return query('savings');
  if (/\b(spent|spend|spending|expenses?|expenditure|kharch[ae]?|kharchey|paisa|paise|petrol|fuel|transactions?)\b|खर्च|पैसे|पैसा|पेट्रोल/.test(line)) return query('spend');
  if (/\b(attendance|salary|pay|paycheck|earnings|earned|shifts?|worked|work days|did i work|days have i worked|tankhwa|kamaya|hazri)\b|^(?:my )?work$|सैलरी|वेतन|हाज़िरी|कमाई/.test(line)) return query('work');
  if (/\b(tasks?|agenda|pending|todo|to-do|my plan|kaam|kya karna hai)\b|टास्क|बाकी काम/.test(line)) return query('tasks');
  if (/\b(studied|focus time|study time|study sessions?|padhai|padha|pomodoros?)\b|पढ़ाई|पढाई|पढ़ा/.test(line)
      || (/\b(study|focus|coding)\b/.test(line) && /\b(my|did i|i have|logged|today|yesterday|week|month|minutes|hours)\b/.test(line))) return query('study');
  if (previous && /^\d{4}-\d\d-\d\d$/.test(line)) return query(previous);
  if (previous && /^(?:(?:what about|how about|and|aur|और) )?(?:today|yesterday|(?:this|last) (?:week|month)|aaj|kal|आज|कल)$/.test(line))
    return query(previous);

  if (/\b(?:my (?:transactions?|money|balance|bank|projects?|data|records?|notes|habits?|bills?|loans?|journal|account)|upi|otp|password|pin code|account number|bank statement|delete|remove|start timer)\b|₹|खाता/.test(line))
    return hint('I can check spending, savings, shifts, leave, tasks and study time. Open the relevant page for other personal records or edits.');
  return null;
}
