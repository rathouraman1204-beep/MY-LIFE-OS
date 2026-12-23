const CACHE_NAME = 'life-os-shell-v2';
const APP_SHELL = ['/', '/manifest.webmanifest', '/icon.svg'];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(APP_SHELL)).catch(() => undefined),
  );
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k.startsWith('life-os-shell-') && k !== CACHE_NAME).map((k) => caches.delete(k))),
    ),
  );
  self.clients.claim();
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;

  const url = new URL(req.url);
  // Never intercept cross-origin Supabase/API traffic
  if (url.origin !== self.location.origin) return;

  // Keep the app shell and launcher shortcuts current, with an offline fallback.
  if (req.mode === 'navigate' || url.pathname === '/manifest.webmanifest') {
    const cacheKey = req.mode === 'navigate' ? '/' : req;
    event.respondWith(
      fetch(req)
        .then((res) => {
          if (res.ok) {
            const clone = res.clone();
            event.waitUntil(caches.open(CACHE_NAME).then((c) => c.put(cacheKey, clone)).catch(() => undefined));
          }
          return res;
        })
        .catch(async () => (await caches.match(cacheKey, { cacheName: CACHE_NAME })) ?? Response.error()),
    );
    return;
  }

  // Static assets: stale-while-revalidate
  event.respondWith(
    caches.match(req, { cacheName: CACHE_NAME }).then((cached) => {
      const fetchPromise = fetch(req)
        .then((res) => {
          if (res.ok) {
            const clone = res.clone();
            caches.open(CACHE_NAME).then((c) => c.put(req, clone)).catch(() => undefined);
          }
          return res;
        })
        .catch(() => cached);
      return cached || fetchPromise;
    }),
  );
});

self.addEventListener('push', (event) => {
  let message = {};
  try { message = event.data?.json() ?? {}; } catch { /* Use private defaults. */ }
  const path = ['/work', '/growth/timer', '/planning/daily', '/system/settings'].includes(message.deepLink) ? message.deepLink : '/';
  event.waitUntil(self.registration.showNotification(message.title || 'Life OS', {
    body: message.body || 'Open to view your update.',
    icon: '/icon.svg', tag: message.tag, data: { path },
  }));
});
self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const placePrompt = event.notification.data?.placePrompt;
  if (placePrompt) {
    event.waitUntil((async () => {
      const clients = await self.clients.matchAll({type: 'window'});
      const target = clients.find(c => c.focused) || clients[0];
      if (!target) return self.clients.openWindow('/');
      await target.focus();
      // No URL or network request can confirm attendance.
      target.postMessage({placePrompt, action: event.action});
    })());
    return;
  }
  const url = new URL(event.notification.data?.path || '/', self.location.origin);
  if (url.origin !== self.location.origin) return;
  event.waitUntil((async () => {
    const windows = await self.clients.matchAll({type: 'window'});
    const match = windows.find(w => w.url === url.href);
    if (match) return match.focus();
    return self.clients.openWindow(url.href);
  })());
});
