import { registerDevice } from '@/sync/cloud';
import { create } from 'zustand';
import type { RealtimeChannel } from '@supabase/supabase-js';
import { db } from '@/db/database';
import { getSupabaseClient } from '@/sync/supabaseClient';
import {
  enqueueAllLocalRecords,
  pullRemoteChanges,
  pushOutbox,
  registerSyncHooks,
  subscribeToRealtimeSync,
} from '@/sync/syncEngine';

export type SyncStatus = 'local_only' | 'signed_out' | 'syncing' | 'synced' | 'offline' | 'error';

export interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<void>;
  userChoice: Promise<{ outcome: 'accepted' | 'dismissed' }>;
}

interface SyncStoreState {
  status: SyncStatus;
  userId: string | null;
  userEmail: string | null;
  lastSyncedAt: string | null;
  pendingCount: number;
  errorMessage: string | null;
  installPrompt: BeforeInstallPromptEvent | null;
  init: () => Promise<void>;
  syncNow: (fullPull?: boolean) => Promise<void>;
  refreshSessionAndSubscribe: () => Promise<void>;
  setInstallPrompt: (e: BeforeInstallPromptEvent | null) => void;
  triggerInstall: () => Promise<boolean>;
}

let realtimeChannel: RealtimeChannel | null = null;
let flushTimer: number | null = null;
let initialized = false;
let refreshing = 0;
const ownerKey = 'life_verified_owner';

export const useSyncStore = create<SyncStoreState>((set, get) => ({
  status: 'local_only',
  userId: null,
  userEmail: null,
  lastSyncedAt: null,
  pendingCount: 0,
  errorMessage: null,
  installPrompt: null,

  setInstallPrompt: (e) => set({ installPrompt: e }),

  triggerInstall: async () => {
    const prompt = get().installPrompt;
    if (!prompt) return false;
    await prompt.prompt();
    const res = await prompt.userChoice;
    if (res.outcome === 'accepted') {
      set({ installPrompt: null });
      return true;
    }
    return false;
  },

  init: async () => {
    if (initialized) return;
    initialized = true;

    registerSyncHooks(() => {
      void db.syncOutbox.count().then((pendingCount) => set({ pendingCount }));
      if (flushTimer) window.clearTimeout(flushTimer);
      flushTimer = window.setTimeout(() => {
        void get().syncNow(false);
      }, 900);
    });

    window.addEventListener('online', () => {
      void get().refreshSessionAndSubscribe();
    });
    window.addEventListener('offline', () => {
      if (get().userId) set({ status: 'offline' });
    });

    const pendingCount = await db.syncOutbox.count();
    set({ pendingCount });
    const client = getSupabaseClient();
    client?.auth.onAuthStateChange((event) => {
      if (event === 'SIGNED_OUT' || (event === 'SIGNED_IN' && !get().userId)) {
        if (event === 'SIGNED_OUT') set({ userId: null, userEmail: null, status: 'signed_out' });
        window.setTimeout(() => void get().refreshSessionAndSubscribe(), 0);
      }
    });
    document.addEventListener('visibilitychange', () => {
      if (!document.hidden && client && navigator.onLine) void get().refreshSessionAndSubscribe();
    });
    await get().refreshSessionAndSubscribe();
  },

  refreshSessionAndSubscribe: async () => {
    const generation = ++refreshing;
    if (realtimeChannel) {
      await realtimeChannel.unsubscribe();
      realtimeChannel = null;
    }

    const client = getSupabaseClient();
    if (!client) {
      set({ status: 'local_only', userId: null, userEmail: null, errorMessage: null });
      return;
    }

    const { data, error } = await client.auth.getSession();
    if (generation !== refreshing) return;
    if (error) {
      set({ userId: null, userEmail: null, status: 'error', errorMessage: error.message });
      return;
    }

    const user = data.session?.user ?? null;
    if (!user) {
      set({ status: 'signed_out', userId: null, userEmail: null, errorMessage: null });
      return;
    }

    const bound = localStorage.getItem(ownerKey);
    const offlineValid = bound === user.id && Number(data.session?.expires_at) > Date.now() / 1000;
    const verified = navigator.onLine ? (await client.rpc('is_allowed_owner')).data === true : offlineValid;
    if (generation !== refreshing) return;
    if (!verified || (bound && bound !== user.id)) {
      set({
        userId: null,
        userEmail: null,
        status: 'error',
        errorMessage: 'Cannot verify the registered account. Check your connection and owner access.',
      });
      return;
    }
    localStorage.setItem(ownerKey, user.id);
    if (navigator.onLine) void registerDevice().catch(() => undefined);
    set({
      userId: user.id,
      userEmail: user.email ?? null,
      status: navigator.onLine ? 'syncing' : 'offline',
      errorMessage: null,
    });

    realtimeChannel = subscribeToRealtimeSync(client, user.id, () => {
      if (get().status === 'synced') set({ lastSyncedAt: new Date().toISOString() });
    });

    await get().syncNow(!get().lastSyncedAt);
  },

  syncNow: async (fullPull = false) => {
    const client = getSupabaseClient();
    const userId = get().userId;
    if (!client || !userId) return;

    if (!navigator.onLine) {
      const pendingCount = await db.syncOutbox.count();
      set({ status: 'offline', pendingCount });
      return;
    }

    set({ status: 'syncing', errorMessage: null });
    try {
      const seedKey = 'life_initial_upload:' + userId;
      if (!fullPull && get().lastSyncedAt) await pullRemoteChanges(client, userId);
      if (fullPull) {
        const existing = new Set<string>();
        await pullRemoteChanges(client, userId, true, existing);
        if (!localStorage.getItem(seedKey)) {
          const prefs = await db.preferences.get('default');
          for (const key of await db.syncOutbox.toCollection().primaryKeys()) existing.add(key);
          if (prefs?.onboardingCompleted) await enqueueAllLocalRecords(existing);
          localStorage.setItem(seedKey, '1');
        }
      }
      if (get().userId !== userId) return;
      await pushOutbox(client, userId);
      await pullRemoteChanges(client, userId);
      if (get().userId !== userId) return;
      const pendingCount = await db.syncOutbox.count();
      set({
        status: 'synced',
        pendingCount,
        lastSyncedAt: new Date().toISOString(),
        errorMessage: null,
      });
    } catch (err) {
      const pendingCount = await db.syncOutbox.count();
      const extracted =
        err instanceof Error
          ? err.message
          : typeof err === 'object' && err !== null && 'message' in err
            ? String((err as { message: unknown }).message)
            : 'Sync failed';
      set({
        status: 'error',
        pendingCount,
        errorMessage: extracted,
      });
    }
  },
}));
