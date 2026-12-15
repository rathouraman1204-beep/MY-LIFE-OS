import { useState, type FormEvent } from 'react';
import { ArrowUp, ChevronLeft } from 'lucide-react';
import { Input } from '@/components/ui';
import { ExpenseForm } from '@/features/finance/QuickExpensePage';
import { readExpense, type ExpenseDraft } from '@/features/finance/expenseText';

export function ExpenseCapture({ currency, onSaved, children }: {
  currency: string;
  onSaved: () => void;
  children: React.ReactNode;
}) {
  const [text, setText] = useState('');
  const [draft, setDraft] = useState<ExpenseDraft | null>(null);
  const [invalid, setInvalid] = useState(false);
  function review(event: FormEvent) {
    event.preventDefault();
    const result = readExpense(text, currency);
    setInvalid(!result);
    setDraft(result);
  }

  if (draft) {
    return (
      <div className="expense-entry review-draft">
        <button type="button" className="inline-flex min-h-10 items-center gap-1 text-sm" onClick={() => setDraft(null)}>
          <ChevronLeft size={16} /> Edit text
        </button>
        <ExpenseForm draft={draft} onSaved={onSaved} />
      </div>
    );
  }
  return (
    <>
      <form className="expense-capture" onSubmit={review}>
        <label htmlFor="expense-text">Type an expense · {currency}</label>
        <div>
          <Input id="expense-text" placeholder="150 petrol on the way home" autoComplete="off"
            value={text} maxLength={500} onChange={e => { setText(e.target.value); setInvalid(false); }} />
          <button aria-label="Review expense" disabled={!text.trim()}><ArrowUp size={20} /></button>
        </div>
        {invalid && <p role="alert">Enter one positive amount in {currency}, like “150 petrol”.</p>}
      </form>
      {children}
    </>
  );
}
