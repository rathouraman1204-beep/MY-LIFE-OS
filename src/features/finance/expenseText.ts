import { parseToMinor } from '@/lib/money';

export interface ExpenseDraft {
  amount: string;
  category: 'Food' | 'Petrol' | 'Other';
  note: string;
}

// Accept one unambiguous amount. Saving still goes through the normal expense form.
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
  const fuel = /\b(petrol|diesel|fuel|gasoline|refuel)\b/i.test(note);
  const food = /\b(food|meal|lunch|dinner|breakfast|tea|coffee|chai|snacks?|zomato|swiggy)\b/i.test(note);
  return { amount, category: fuel === food ? 'Other' : fuel ? 'Petrol' : 'Food', note };
}
