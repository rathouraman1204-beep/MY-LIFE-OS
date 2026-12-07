/**
 * Integer minor-unit monetary utilities.
 * All monetary amounts in LIFE OS are stored as integer minor units (e.g. paise/cents)
 * to eliminate IEEE-754 floating-point drift.
 */

const CURRENCY_LOCALES: Record<string, string> = {
  INR: 'en-IN',
  USD: 'en-US',
  EUR: 'de-DE',
  GBP: 'en-GB',
  JPY: 'ja-JP',
};

export function getCurrencyLocale(currency: string): string {
  return CURRENCY_LOCALES[currency.toUpperCase()] ?? 'en-IN';
}

export function minorToMajor(minor: number): number {
  return minor / 100;
}

export function parseToMinor(input: string | number): number {
  if (typeof input === 'number') {
    if (!Number.isFinite(input)) return 0;
    return Math.round(input * 100);
  }
  const cleaned = input.replace(/[,\s₹$€£¥]/g, '').trim();
  if (!cleaned) return 0;
  const parsed = Number(cleaned);
  if (!Number.isFinite(parsed)) return 0;
  return Math.round(parsed * 100);
}

export function formatMoney(
  minor: number,
  currency = 'INR',
  options?: { showSign?: boolean; maximumFractionDigits?: number },
): string {
  const safeMinor = Number.isFinite(minor) ? Math.round(minor) : 0;
  const major = safeMinor / 100;
  const locale = getCurrencyLocale(currency);
  const absFormatted = new Intl.NumberFormat(locale, {
    style: 'currency',
    currency: currency.toUpperCase(),
    minimumFractionDigits: safeMinor % 100 === 0 ? 0 : 2,
    maximumFractionDigits: options?.maximumFractionDigits ?? 2,
  }).format(Math.abs(major));

  if (safeMinor < 0) {
    return `-${absFormatted}`;
  }
  if (options?.showSign && safeMinor > 0) {
    return `+${absFormatted}`;
  }
  return absFormatted;
}

export function formatCompactMoney(minor: number, currency = 'INR'): string {
  const safeMinor = Number.isFinite(minor) ? Math.round(minor) : 0;
  const major = safeMinor / 100;
  const locale = getCurrencyLocale(currency);
  return new Intl.NumberFormat(locale, {
    style: 'currency',
    currency: currency.toUpperCase(),
    notation: 'compact',
    maximumFractionDigits: 1,
  }).format(major);
}

export function sumMinor(values: readonly number[]): number {
  let total = 0;
  for (const val of values) {
    total += Math.round(val);
  }
  return total;
}

export function calcSavingsRate(incomeMinor: number, expenseMinor: number): number | null {
  if (incomeMinor <= 0) return null;
  const net = incomeMinor - expenseMinor;
  return Math.round((net / incomeMinor) * 1000) / 10; // 1 decimal percentage
}
