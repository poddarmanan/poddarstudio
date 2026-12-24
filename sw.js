// Keeps the app itself on the phone, so it still opens when the PC's address has changed and can look up the new one.
const C = 'studio-23', F = ['./', 'preact.js', 'jsqr.js', 'app.webmanifest', 'icon.png', 'fonts/display.woff2', 'fonts/text.woff2'];
self.addEventListener('install', (e) => { self.skipWaiting(); e.waitUntil(caches.open(C).then((c) => c.addAll(F))); });
self.addEventListener('activate', (e) => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', (e) => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== location.origin || /^\/(api|thumb|yt|short|full)\b/.test(u.pathname)) return;
  e.respondWith(fetch(e.request).then((r) => { if (!r.ok) throw 0; const k = r.clone(); caches.open(C).then((c) => c.put(e.request.url.split(/[?#]/)[0], k)); return r; }).catch(() => caches.match(e.request, { ignoreSearch: true })));
});
