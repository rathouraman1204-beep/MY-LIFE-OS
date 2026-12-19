import { androidCommand, directAndroid } from '@/lib/androidTimers';
import { useState, useEffect, useRef } from 'react';
import { AudioLines, Check, Copy, Square } from 'lucide-react';

// Model output stays inert. Only source metadata can create an external link.
function inline(line: string) {
  return line.split(/(\*\*[^*\n]+\*\*|`[^`\n]+`)/g).map((part,i) =>
    part.startsWith('**') && part.endsWith('**') && part.length > 4
      ? <strong key={i}>{part.slice(2,-2)}</strong>
      : part.startsWith('`') && part.endsWith('`') && part.length > 2
        ? <code key={i}>{part.slice(1,-1)}</code> : part
  );
}

function blocks(content: string) {
  const lines = content.split('\n');
  const nodes = [];
  for (let i=0; i<lines.length; i++) {
    const line = lines[i]?.trim() ?? '';
    if (!line) continue;
    if (/^#{1,6} /.test(line)) {
      nodes.push(<h3 key={i}>{inline(line.replace(/^#+ /,''))}</h3>);
    } else if (/^[-*] /.test(line)) {
      const bullets = [line.slice(2)];
      while (/^[-*] /.test(lines[i+1]?.trim() ?? '')) bullets.push(lines[++i]!.trim().slice(2));
      nodes.push(<ul key={i}>{bullets.map((b,k)=><li key={k}>{inline(b)}</li>)}</ul>);
    } else if (line.includes('|') && /^\|?[\s:|-]*-{3}[\s:|-]*$/.test(lines[i+1] ?? '')) {
      const cells = (s:string)=>s.replace(/^\||\|$/g,'').split('|').map(c=>c.trim());
      const headings = cells(line);
      const rows = [];
      i++;
      while (lines[i+1]?.includes('|')) rows.push(cells(lines[++i]!.trim()));
      nodes.push(<div className="j-table" key={i}><table>
        <thead><tr>{headings.map((c,k)=><th key={k}>{inline(c)}</th>)}</tr></thead>
        <tbody>{rows.map((row,j)=><tr key={j}>{row.map((c,k)=><td key={k}>{inline(c)}</td>)}</tr>)}</tbody>
      </table></div>);
    } else {
      nodes.push(<p key={i}>{inline(line)}</p>);
    }
  }
  return nodes;
}

export function Reply({ text }: { text:string }) {
  return <div className="ja-answer">{text.split('```').map((chunk,i)=> i%2
    ? <pre key={i}><code>{chunk.replace(/^[\w+-]*\n/,'').trimEnd()}</code></pre>
    : <div key={i}>{blocks(chunk)}</div>)}</div>;
}

let nativeReader: symbol | undefined;
export function ReplyTools({ text, spokenText, autoRead, onRead }: { text:string; spokenText?:string; autoRead?:boolean; onRead?:()=>void }) {
  const [status,setStatus] = useState('');
  const [speaking,setSpeaking] = useState(false);
  const current = useRef<SpeechSynthesisUtterance | null>(null);
  const voice = window.speechSynthesis;
  const key = useRef(Symbol());
  useEffect(()=>{
    if (!directAndroid) return;
    const end = () => {
      if (nativeReader === key.current) nativeReader = undefined;
      setSpeaking(false);
    };
    window.addEventListener('lifeos-voice-end', end);
    return () => {
      window.removeEventListener('lifeos-voice-end', end);
      if (nativeReader === key.current) {
        nativeReader = undefined;
        androidCommand('read_answer','');
      }
    };
  },[]);
  useEffect(()=>{
    if (!status) return;
    const timer = setTimeout(()=>setStatus(''),2500);
    return ()=>clearTimeout(timer);
  },[status]);
  useEffect(()=>()=>{ if (current.current) { current.current=null; voice?.cancel(); } },[voice]);
  useEffect(()=>{
    if (!directAndroid || !autoRead) return;
    // Defer past StrictMode remount and cancel when the response disappears.
    const timer = window.setTimeout(()=>{ read(); onRead?.(); },100);
    return ()=>clearTimeout(timer);
  },[autoRead]);
  async function copy() {
    try { await navigator.clipboard.writeText(text); setStatus('Copied'); }
    catch { setStatus('Select the text to copy it.'); }
  }
  function read() {
    if (directAndroid) {
      window.dispatchEvent(new Event('lifeos-voice-end'));
      if (speaking) { androidCommand('read_answer',''); return; }
      if (androidCommand('read_answer',spokenText ?? text) === 'ok') {
        nativeReader=key.current;
        setSpeaking(true);
      } else setStatus('Voice unavailable.');
      return;
    }
    if (speaking) { current.current=null; voice.cancel(); setSpeaking(false); return; }
    const speech = new SpeechSynthesisUtterance(spokenText ?? text);
    speech.lang = /[\u0900-\u097f]/.test(text) ? 'hi-IN' : 'en-IN';
    speech.onend = ()=>{ if (current.current === speech) {current.current=null; setSpeaking(false);} };
    speech.onerror = e=>{
      if (current.current !== speech) return;
      current.current=null;
      setSpeaking(false);
      if (!['canceled','interrupted'].includes(e.error)) setStatus('Voice unavailable.');
    };
    voice.cancel();
    current.current = speech;
    setSpeaking(true);
    voice.speak(speech);
  }
  return <div className="j-response-tools">
    <button type="button" aria-label="Copy answer" title="Copy answer" onClick={copy}>
      {status==='Copied' ? <Check size={16}/> : <Copy size={16}/>}
    </button>
    {(directAndroid || (voice && 'SpeechSynthesisUtterance' in window)) && <button type="button" aria-label={speaking ? 'Stop reading' : 'Read aloud'}
      title="Read aloud using your device’s speech service" onClick={read}>
      {speaking ? <Square size={15}/> : <AudioLines size={18}/>}
    </button>}
    <span role="status">{status}</span>
  </div>;
}
