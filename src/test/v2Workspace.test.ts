import { afterEach, expect, it, vi } from 'vitest';
import { workspaceKeys } from '@/db/workspace';
import { getSupabaseConfig } from '@/sync/supabaseClient';

const origin = 'https://iojbotrxgvonymwefhtq.supabase.co';
afterEach(() => {
  vi.unstubAllEnvs();
  localStorage.clear();
});

it('keeps an old origin isolated even after the first successful V2 login', () => {
  localStorage.clear();
  localStorage.setItem('life_os_active_timer_v1', 'old timer');
  localStorage.setItem('life_os_quick_expense_account', 'old account');
  const first = workspaceKeys(localStorage);
  expect(first.database).toBe('life_os_db_v2');
  expect(localStorage.getItem(first.timer)).toBeNull();
  expect(localStorage.getItem(first.account)).toBeNull();
  localStorage.setItem('life_verified_owner', 'owner');
  expect(workspaceKeys(localStorage)).toEqual(first);
  expect(localStorage.getItem('life_os_active_timer_v1')).toBe('old timer');
});

it('keeps the local queue and timer on an upgrade of an owner-bound V2 install', () => {
  localStorage.clear();
  localStorage.setItem('life_verified_owner', 'owner');
  expect(workspaceKeys(localStorage)).toEqual({
    database: 'life_os_db', timer: 'life_os_active_timer_v1', account: 'life_os_quick_expense_account',
  });
});

it('ignores local connection overrides and rejects a mismatched deployment', () => {
  localStorage.setItem('life_os_supabase_config_v1', JSON.stringify({ url: origin, anonKey: 'old' }));
  vi.stubEnv('VITE_SUPABASE_URL', '');
  vi.stubEnv('VITE_SUPABASE_ANON_KEY', '');
  expect(getSupabaseConfig()).toBeNull();
  vi.stubEnv('VITE_SUPABASE_ANON_KEY', 'public');
  vi.stubEnv('VITE_SUPABASE_URL', origin + '.example.org');
  expect(getSupabaseConfig()).toBeNull();
  vi.stubEnv('VITE_SUPABASE_URL', origin + '/');
  expect(getSupabaseConfig()).toEqual({ url: origin, anonKey: 'public' });
});
