import { useEffect, useId, useRef } from 'react';
import { useSyncStore } from '@/stores/useSyncStore';
import { AssistantChat } from './CloudChat';

function Orb() {
  const uid = useId();
  return (
    <svg className="nexus-orb" viewBox="-110 -110 220 220" fill="none" aria-hidden>
      <defs>
        <linearGradient id={uid + 'thread'} x1="0" y1="0" x2="1" y2="1">
          <stop stopColor="var(--nx-a)" />
          <stop offset=".48" stopColor="var(--nx-b)" />
          <stop offset="1" stopColor="var(--nx-c)" />
        </linearGradient>
        <radialGradient id={uid + 'core'}>
          <stop stopColor="var(--nx-b)" stopOpacity=".22" />
          <stop offset=".8" stopColor="var(--nx-a)" stopOpacity=".07" />
          <stop offset="1" stopColor="var(--nx-b)" stopOpacity="0" />
        </radialGradient>
      </defs>
      <circle r="106" fill={'url(#' + uid + 'core)'} />
      <g stroke={'url(#' + uid + 'thread)'} strokeWidth=".8">
        {Array.from({ length: 72 }, (_, i) => (
          <ellipse
            key={i}
            cx={12 * Math.cos((i * Math.PI) / 18)}
            rx={44 + 14 * Math.sin((i * Math.PI) / 18)}
            ry={81 + 7 * Math.sin((i * Math.PI) / 9)}
            transform={'rotate(' + i * 5 + ')'}
            opacity={0.48 + 0.38 * Math.cos((i * Math.PI) / 12)}
          />
        ))}
      </g>
    </svg>
  );
}

export function Nexus({ close }: { close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const owner = useSyncStore((s) => s.userId);
  const start = useRef<number | null>(null);
  useEffect(() => {
    const el = dialog.current!;
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    el.showModal();
    return () => {
      el.close();
      document.body.style.overflow = previous;
    };
  }, []);
  return (
    <dialog
      ref={dialog}
      className="nexus"
      aria-label="JARVIS assistant"
      onCancel={close}
      onClick={(e) => {
        if ((e.target as Element).closest('a[href^="/"]')) close();
      }}
      onTouchStart={(e) => {
        start.current = (e.target as Element).closest('input,button,textarea,select')
          ? null
          : (e.touches[0]?.clientX ?? null);
      }}
      onTouchEnd={(e) => {
        if (start.current !== null && (e.changedTouches[0]?.clientX ?? 0) - start.current > 100) close();
      }}
    >
      <div className="nx-wrap">
        <AssistantChat owner={owner} key={owner ?? 'local'} close={close} orb={<Orb />} />
      </div>
    </dialog>
  );
}
