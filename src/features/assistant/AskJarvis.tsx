import { createContext, useContext } from 'react';
import { ArrowUpRight } from 'lucide-react';

export const OpenAssistant = createContext<(() => void) | null>(null);

export function AskJarvis() {
  const open = useContext(OpenAssistant);
  if (!open) return null;
  return (
    <button className="sky-ask" type="button" onClick={open} aria-haspopup="dialog">
      <span className="sky-signal" aria-hidden="true" />
      Ask JARVIS
      <ArrowUpRight size={16} aria-hidden="true" />
    </button>
  );
}
