import { IndianRupee } from 'lucide-react';

// Some Android WebViews and minimal browser fonts lack the rupee glyph.
// Keep the original symbol available to screen readers and copy/paste.
export function MoneyText({ value }: { value: string }) {
  if (!value.startsWith('₹')) return <>{value}</>;
  return (
    <>
      <span className="sr-only">₹</span>
      <IndianRupee size="0.85em" strokeWidth={2.4} className="inline-block align-[-0.045em] -mx-[0.08em]" aria-hidden />
      {value.slice(1)}
    </>
  );
}
