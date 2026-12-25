'use strict';

/* Lets the app open without a connection. The newest files come first; nothing that goes to a launcher passes here. */
const NAME = 'cubora-app';

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()));
self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET' || new URL(event.request.url).origin !== location.origin) return;
  event.respondWith((async () => {
    const kept = await caches.open(NAME);
    try {
      const fresh = await fetch(event.request);
      if (fresh.ok) await kept.put(event.request, fresh.clone());
      return fresh;
    } catch (error) {
      const old = await kept.match(event.request, { ignoreSearch: true });
      if (old) return old;
      throw error;
    }
  })());
});
