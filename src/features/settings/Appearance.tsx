import { useId, useState } from 'react';
import { Check, Monitor, Moon, Sun } from 'lucide-react';
import { db } from '@/db/database';
import { usePreferences } from '@/db/hooks';
import type { ThemeMode, UserPreferences, VisualStyle } from '@/types/domain';

const styles = [
  { id: 'orbit', label: 'Orbit', mode: 'dark' },
  { id: 'dusk', label: 'Dusk', mode: 'dark' },
  { id: 'iron', label: 'Iron Man', mode: 'dark' },
  { id: 'daylight', label: 'Daylight', mode: 'light' },
  { id: 'graphite', label: 'Graphite', mode: 'dark' },
  { id: 'sage', label: 'Sage', mode: 'light' },
  { id: 'classic', label: 'Classic', mode: 'system' },
] as const;

const modes = [
  { mode: 'light', label: 'Light', icon: Sun },
  { mode: 'dark', label: 'Dark', icon: Moon },
  { mode: 'system', label: 'System', icon: Monitor },
] as const;

export function Appearance() {
  const prefs = usePreferences();
  const glassId = useId();
  const current = prefs.visualStyle ?? 'classic';
  const [error, setError] = useState('');

  async function save(changes: Partial<UserPreferences>) {
    setError('');
    try {
      await db.preferences.update('default', { ...changes, updatedAt: new Date().toISOString() });
    } catch {
      setError('Could not save your appearance. Please try again.');
    }
  }

  function chooseStyle(id: VisualStyle, mode: ThemeMode) {
    if (id === current) return;
    const classicTheme = current === 'classic' ? prefs.theme : prefs.classicTheme;
    void save({ visualStyle: id, classicTheme, theme: id === 'classic' ? classicTheme ?? 'dark' : mode });
  }

  return (
    <div className="space-y-4">
      <div className="style-choices grid grid-cols-3 gap-2 sm:gap-3" role="group" aria-label="Visual style">
        {styles.map(({ id, label, mode }) => (
          <button type="button" key={id} className="style-option" aria-pressed={current === id}
            onClick={() => chooseStyle(id, mode)}>
            <span className="style-preview" data-style={id}>
              {current === id && <span className="style-check"><Check size={14} strokeWidth={3} /></span>}
            </span>
            <span className="style-name">{label}</span>
          </button>
        ))}
      </div>
      <div className="appearance-options" role="group" aria-label="Theme mode">
        {modes.map(({ mode, label, icon: Icon }) => (
          <button key={mode} type="button" aria-pressed={mode === prefs.theme} onClick={() => void save({ theme: mode })}>
            <Icon size={15} /> {label}
          </button>
        ))}
      </div>
      <div className="flex flex-wrap items-center justify-between gap-2 text-sm font-bold">
        <label htmlFor={glassId}>Glass effect</label>
        <select id={glassId} className="cursor-pointer rounded-xl bg-[var(--bg-elevated)] px-3 py-3"
          value={prefs.glassLevel ?? 'subtle'}
          onChange={(e) => void save({ glassLevel: e.target.value as UserPreferences['glassLevel'] })}>
          <option value="off">Off</option>
          <option value="subtle">Subtle</option>
          <option value="medium">Medium</option>
          <option value="high">High</option>
        </select>
      </div>
      {error && <p role="alert" className="text-sm text-[var(--danger)]">{error}</p>}
    </div>
  );
}
