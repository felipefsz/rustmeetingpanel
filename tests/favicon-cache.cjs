"use strict";

// Favicon/PWA icon cache contract, statically pinned (no server needed).
// Browsers key the tab-icon cache by URL and hold it well past max-age,
// so a logo swap at the same URL leaves the old icon in the tab (logo
// A -> B did exactly that). Every page, the manifest and the service
// worker must therefore reference the icon through the versioned URL
// whose token matches ICON_CACHE_VERSION in src/icons.rs; bump the
// token there and here together whenever the drawn logo changes.
// The guide is the one exception: it is a standalone file, so its icon
// is an inline data: URI (already logo B, nothing to cache).
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");

const iconsRs = read("src/icons.rs");
const token = iconsRs.match(/ICON_CACHE_VERSION: &str = "([^"]+)"/)?.[1];
assert.ok(token, "ICON_CACHE_VERSION exists in src/icons.rs");
const versioned = (name) => `/icons/${name}?v=${token}`;

// Unversioned icon URLs must revalidate; versioned ones are immutable.
assert.match(iconsRs, /"no-cache"/);
assert.match(iconsRs, /max-age=31536000, immutable/);
assert.match(iconsRs, /header::ETAG/);
assert.doesNotMatch(iconsRs, /max-age=86400/, "no timed cache on unversioned icons");

const pages = [
  "src/web/panel.html",
  "src/web/overlay.html",
  "src/web/remote.html",
  "src/web/app.html",
  "src/web/pair.html",
  "src/web/not-found.html",
];
for (const page of pages) {
  const html = read(page);
  assert.ok(
    html.includes(`rel="icon" type="image/png" sizes="192x192" href="${versioned("icon-192.png")}"`),
    `${page} favicon is the versioned logo URL`,
  );
  assert.doesNotMatch(html, /href="\/icons\/[^"]*\.png"/, `${page} has no unversioned icon URL`);
}
assert.ok(
  read("src/web/remote.html").includes(`rel="apple-touch-icon" href="${versioned("icon-192.png")}"`),
  "remote apple-touch-icon is versioned",
);

// Guide: inline data URI, no cacheable URL at all.
assert.match(read("docs/guide.html"), /rel="icon" href="data:image\/svg\+xml,/);

const manifest = JSON.parse(read("src/web/manifest.webmanifest"));
assert.deepEqual(
  manifest.icons.map((icon) => icon.src),
  [versioned("icon-192.png"), versioned("icon-512.png"), versioned("icon-maskable-512.png")],
  "manifest icons are versioned",
);

const sw = read("src/web/sw.js");
assert.match(sw, /meetingpanel-shell-v\d+\.\d+\.\d+-\d+/, "SW cache name is versioned");
assert.ok(sw.includes(`"${versioned("icon-192.png")}"`), "SW precaches the versioned 192 icon");
assert.ok(sw.includes(`"${versioned("icon-512.png")}"`), "SW precaches the versioned 512 icon");
assert.doesNotMatch(sw, /"\/icons\/[^"]*\.png"/, "SW precaches no unversioned icon URL");
// Shell entries are keyed with their query so a versioned icon is never
// aliased to the previous logo's Cache Storage entry.
assert.match(sw, /url\.pathname \+ url\.search/);

console.log(`favicon-cache: ok (token ${token}, ${pages.length} pages + manifest + SW)`);
