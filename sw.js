/* Tela Dividida: guarda só os arquivos do app; a página vem da internet primeiro */
const PREFIXO = 'tela-dividida-', CACHE = PREFIXO + 'v1';
const BASE = ['./', './manifest.json', './icon-192.png', './icon-512.png'];
self.addEventListener('install', (e) => { e.waitUntil(caches.open(CACHE).then((c) => c.addAll(BASE))); self.skipWaiting(); });
self.addEventListener('activate', (e) => {
  // apaga só versões antigas deste app: os outros apps do mesmo endereço têm caches próprios
  e.waitUntil(caches.keys().then((ks) => Promise.all(ks.filter((k) => k.startsWith(PREFIXO) && k !== CACHE).map((k) => caches.delete(k)))).then(() => self.clients.claim()));
});
self.addEventListener('fetch', (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== 'GET' || !url.href.startsWith(self.registration.scope)) return;
  e.respondWith(fetch(e.request).catch(async () => (await (await caches.open(CACHE)).match(e.request.mode === 'navigate' ? './' : e.request)) || Response.error()));
});
