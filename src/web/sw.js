// Meeting Panel service worker: app shell only. API/SSE/media always network
// (live operation must never serve stale state). LAN http is not a secure
// context, so registration simply does not happen there.
// FE-05: bump with every release (checklist docs/RELEASE-CHECKLIST.md)
// so a new shell never mixes with the previous one. The v2.8.0 bump also
// evicts the pre-logo-B shell: activate deletes every other cache, and the
// versioned icon URLs (?v=logo-b, see src/icons.rs ICON_CACHE_VERSION)
// miss both the old Cache Storage entry and the browser favicon/HTTP
// cache, so the new logo shows without clearing anything by hand.
const CACHE = "meetingpanel-shell-v2.8.0-1";
const SHELL = ["/remote", "/remote.html", "/ui-kit.css", "/mobile-kit.css", "/mobile-kit.js", "/manifest.webmanifest",
  "/icons/icon-192.png?v=logo-b", "/icons/icon-512.png?v=logo-b"];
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
  // Key includes the query so a versioned icon is stored/matched under
  // its versioned URL, never aliased to the previous logo's entry.
  const key = url.pathname + url.search;
  event.respondWith(fetch(event.request).then((response) => {
    if (response.ok && SHELL.includes(key)) {
      const copy = response.clone();
      caches.open(CACHE).then((cache) => cache.put(key, copy));
    }
    return response;
  }).catch(() => caches.match(key).then((hit) => hit || caches.match(key, { ignoreSearch: true }))));
});
