import { describe, expect, it } from 'vitest';
import { readExpense } from '@/features/finance/expenseText';

describe('Quick add expense text', () => {
  it('extracts the amount, keeps the note and suggests the category', () => {
    expect(readExpense('150 petrol', 'INR')).toEqual({ amount: '150', category: 'Petrol', note: 'petrol' });
    expect(readExpense('Lunch ₹125.50 at work', 'INR')).toEqual({ amount: '125.50', category: 'Food', note: 'Lunch at work' });
    expect(readExpense('INR 250 for bike repairs', 'INR')?.category).toBe('Other');
    expect(readExpense('coffee $6', 'USD')?.category).toBe('Food');
  });
  it('does not guess when input has multiple amounts, a currency mismatch or invalid numbers', () => {
    for (const input of ['0 petrol', '1.005 lunch', '-20', '20 chai 40 lunch', '2,500', '₹-150 fuel', '€90', 'US$ 20', '2 coffee ₹100', 'food']) {
      expect(readExpense(input, 'INR')).toBeNull();
    }
  });
});
