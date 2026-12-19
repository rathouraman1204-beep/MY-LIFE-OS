import { parseToMinor } from '@/lib/money';

export interface ExpenseDraft {
  amount: string;
  category: 'Food' | 'Petrol' | 'Other';
  note: string;
}

const fuelLabel = /^(?:petrol|diesel|fuel|gasoline|refuel)$/i;
const foodLabel = /^(?:food|meal|lunch|dinner|breakfast|tea|coffee|chai|snacks?|zomato|swiggy|soup|noodles|pizza|sandwich|burger|momos|samosa|biryani|juice|milk|water|fruit|rice|roti|paratha|dosa|idli|maggi|eggs?|salad|bread|pasta|ice cream|chicken soup|tomato soup|veg soup)$/i;

export function quickCategory(label: string): ExpenseDraft['category'] {
  return fuelLabel.test(label) ? 'Petrol' : foodLabel.test(label) ? 'Food' : 'Other';
}

// Accept one unambiguous amount. Only explicit commands can bypass review.
export function readExpense(text: string, currency: string): ExpenseDraft | null {
  const line = text.trim();
  const matches = [...line.matchAll(/(?:^|\s)(₹|\$|€|£|INR|USD|EUR|GBP)?\s*(\d+(?:\.\d{1,2})?)(?=\s|$)/gi)];
  if (matches.length !== 1) return null;
  const match = matches[0]!;
  const symbol = match[1]?.toUpperCase();
  const currencies: Record<string, string> = { '₹': 'INR', '$': 'USD', '€': 'EUR', '£': 'GBP' };
  if (symbol && (currencies[symbol] ?? symbol) !== currency) return null;
  const amount = match[2]!;
  const minor = parseToMinor(amount);
  if (minor <= 0 || !Number.isSafeInteger(minor)) return null;
  const note = line.replace(match[0], ' ').replace(/\s+/g, ' ').trim();
  if (/[0-9₹$€£]|\b(?:inr|usd|eur|gbp)\b/i.test(note) || /(?:^|\s)[+-]$/.test(note)) return null;
  const words = note.split(/[^a-z]+/i);
  const fuel = words.some(word => fuelLabel.test(word));
  const food = foodLabel.test(note.replace(/^for /i,'')) || words.some(word => foodLabel.test(word));
  return { amount, category: fuel === food ? 'Other' : fuel ? 'Petrol' : 'Food', note };
}
