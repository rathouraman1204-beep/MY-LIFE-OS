import { useEffect, useId, useRef } from 'react';
import { useSyncStore } from '@/stores/useSyncStore';
import { AssistantChat } from './CloudChat';

// Two translucent wave fields meet inside a glass lens. Only the layers move.
function Orb() {
  const id = useId();
  const ref = (key: string) => 'url(#' + id + key + ')';
  return (
    <div className="j-horizon" aria-hidden>
      <svg className="j-ribbon" viewBox="0 0 1000 240" fill="none" preserveAspectRatio="none">
        <defs>
          <linearGradient id={id + 'veil'}>
            <stop stopColor="var(--sky)" stopOpacity="0" />
            <stop offset=".24" stopColor="var(--sky)" />
            <stop offset=".51" stopColor="var(--violet)" />
            <stop offset=".77" stopColor="var(--rose)" />
            <stop offset="1" stopColor="var(--rose)" stopOpacity="0" />
          </linearGradient>
        </defs>
        <g stroke={ref('veil')} strokeWidth=".85">
          {Array.from({ length: 34 }, (_, i) =>
            <path key={i} d={`M0 ${132+i} C200 ${38+i*4} 295 ${233-i*5} 500 120 S800 ${193-i*5} 1000 ${84+i*2}`} />
          )}
        </g>
      </svg>
      <svg className="j-orb" viewBox="-102 -102 204 204" fill="none">
        <defs>
          <clipPath id={id + 'lens'}><circle r="96"/></clipPath>
          <linearGradient id={id + 'silk'} x2="1" y2=".4">
            <stop stopColor="var(--sky)"/><stop offset=".3" stopColor="#fff"/>
            <stop offset=".68" stopColor="var(--rose)"/><stop offset="1" stopColor="#fff"/>
          </linearGradient>
          <radialGradient id={id+'body'} cx=".38" cy=".26" r=".8">
            <stop stopColor="#fff"/><stop offset=".24" stopColor="var(--sky)"/>
            <stop offset=".65" stopColor="var(--violet)"/><stop offset=".85" stopColor="var(--deep)"/>
            <stop offset="1" stopColor="var(--rose)"/>
          </radialGradient>
          <radialGradient id={id+'rim'}>
            <stop offset=".65" stopColor="#fff" stopOpacity="0"/>
            <stop offset=".88" stopColor="var(--rose)" stopOpacity=".28"/>
            <stop offset=".98" stopColor="#fff" stopOpacity=".63"/>
            <stop offset="1" stopColor="var(--sky)"/>
          </radialGradient>
        </defs>
        <circle r="96" fill={ref('body')}/>
        <g clipPath={ref('lens')}>
          {[0,1].map(k => <g key={k} className={'j-silk j-silk-'+k}>
            <path d="M-115 38 Q-50 -42 0 8 T120 -35 V120 H-115Z" fill={ref('body')} opacity=".58"/>
            {Array.from({ length: 31 }, (_, i) =>
              <path key={i} d={`M-112 ${10+i*2} C-20 ${-125+i*6} 5 ${140-i*2} 116 ${-53-i}`}
                stroke={ref('silk')} strokeWidth={i===0 ? 1.8 : .68} opacity={.85-i*.022} />
            )}
          </g>)}
          <circle r="96" fill={ref('rim')} />
          <path d="M-80 -38Q-44 -97 21 -83" stroke="white" strokeWidth="2" opacity=".72" strokeLinecap="round"/>
        </g>
        <circle r="96" stroke={ref('silk')} strokeWidth="1.6"/>
      </svg>
    </div>
  );
}

export function Nexus({ close }: { close: () => void }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const owner = useSyncStore((s) => s.userId);
  const start = useRef<{x:number;y:number} | null>(null);
  useEffect(() => {
    const el = dialog.current!;
    const previous = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    el.showModal();
    const viewport = window.visualViewport;
    const keyboard = (navigator as Navigator & {
      virtualKeyboard?: EventTarget & { boundingRect: DOMRect };
    }).virtualKeyboard;
    const resize = () => {
      const native = (window as Window & { lifeOSHeightPx?: number }).lifeOSHeightPx;
      const top = Math.max(0, viewport?.offsetTop ?? 0);
      const keyboardTop = keyboard?.boundingRect.height ? keyboard.boundingRect.top : Infinity;
      const bottom = Math.min(
        window.innerHeight,
        top + (viewport?.height || window.innerHeight),
        native ? native / window.devicePixelRatio : Infinity,
        keyboardTop,
      );
      const height = Math.floor(bottom - top);
      if (height <= 0) return;
      el.style.setProperty('--chat-height', height + 'px');
      el.style.setProperty('--chat-top', top + 'px');
      el.toggleAttribute('data-short', height < 500);
    };
    resize();
    viewport?.addEventListener('resize', resize);
    viewport?.addEventListener('scroll', resize);
    keyboard?.addEventListener('geometrychange', resize);
    window.addEventListener('lifeos-viewport', resize);
    window.addEventListener('resize', resize);
    return () => {
      viewport?.removeEventListener('resize', resize);
      viewport?.removeEventListener('scroll', resize);
      keyboard?.removeEventListener('geometrychange', resize);
      window.removeEventListener('lifeos-viewport', resize);
      window.removeEventListener('resize', resize);
      el.close();
      document.body.style.overflow = previous;
    };
  }, []);
  return (
    <dialog
      ref={dialog}
      className="nexus"
      aria-label="JARVIS assistant"
      onCancel={e => {
        const panel = dialog.current?.querySelector<HTMLButtonElement>('[data-close-panel]');
        if (panel) { e.preventDefault(); panel.click(); } else close();
      }}
      onClick={(e) => {
        if ((e.target as Element).closest('a[href^="/"]')) close();
      }}
      onTouchStart={(e) => {
        const finger = e.touches[0];
        start.current = !finger || (e.target as Element).closest('input,button,textarea,select,a,pre,summary')
          ? null
          : {x:finger.clientX,y:finger.clientY};
      }}
      onTouchEnd={(e) => {
        const end = e.changedTouches[0], from = start.current;
        start.current = null;
        if (from && end && end.clientX - from.x > 100 && Math.abs(end.clientY - from.y) < 60) {
          const panel = dialog.current?.querySelector<HTMLButtonElement>('[data-close-panel]');
          if (panel) panel.click(); else close();
        }
      }}
    >
      <div className="nx-wrap">
        <AssistantChat owner={owner} key={owner ?? 'local'} close={close} orb={<Orb />} />
      </div>
    </dialog>
  );
}
