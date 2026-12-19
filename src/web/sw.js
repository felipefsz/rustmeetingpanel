// Meeting Panel service worker: app shell only. API/SSE/media always network
// (live operation must never serve stale state). LAN http is not a secure
// context, so registration simply does not happen there.
// FE-05: bump with every release (checklist docs/RELEASE-CHECKLIST.md)
// so a new shell never mixes with the previous one.
const CACHE = "meetingpanel-shell-v2.7.0-1";
const SHELL = ["/remote", "/remote.html", "/ui-kit.css", "/mobile-kit.css", "/mobile-kit.js", "/manifest.webmanifest",
  "/icons/icon-192.png", "/icons/icon-512.png"];
self.addEventListener("install", (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", (event) => {
  event.waitUntil(caches.keys()
    .then((keys) => Promise.all(keys.filter((key) => key !== CACHE).map((key) => caches.delete(key))))
    .then(() => self.clients.claim()));
});
self.addEventListener("fetch", (event) => {
  const url = new URL(event.request.url);
  // Never cache the pair page or any URL carrying a token: the QR
  // token is single-use and must not sit in Cache Storage.
  if (event.request.method !== "GET" || url.pathname.startsWith("/api/") || url.pathname.startsWith("/cache/")
      || url.pathname.startsWith("/pair") || url.search.includes("token=")) return;
  event.respondWith(fetch(event.request).then((response) => {
    if (response.ok && SHELL.includes(url.pathname)) {
      const copy = response.clone();
      caches.open(CACHE).then((cache) => cache.put(url.pathname, copy));
    }
    return response;
  }).catch(() => caches.match(url.pathname)));
});
