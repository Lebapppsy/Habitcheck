// Opens the app from the device straight away, even offline, and fetches any
// newer version in the background for the next time it is opened.
const CACHE = 'habitcheck';
const FILES = ['./', 'manifest.webmanifest', 'fonts/outfit-latin.woff2', 'icons/icon-192.png', 'icons/icon-512.png'];

self.addEventListener('install', event => {
  self.skipWaiting();
  event.waitUntil(caches.open(CACHE).then(cache => cache.addAll(FILES)));
});

self.addEventListener('activate', event => event.waitUntil(self.clients.claim()));

self.addEventListener('fetch', event => {
  const { request } = event;
  const { origin, pathname } = new URL(request.url);
  if (request.method !== 'GET' || origin !== location.origin || pathname.endsWith('.apk')) return;
  event.respondWith((async () => {
    const cache = await caches.open(CACHE);
    const saved = await cache.match(request, { ignoreSearch: true });
    const fresh = fetch(request, { cache: 'no-cache' }).then(response => {
      return response.ok ? cache.put(request, response.clone()).then(() => response) : response;
    });
    if (!saved) return fresh;
    event.waitUntil(fresh.catch(() => {}));
    return saved;
  })());
});
