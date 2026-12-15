"use strict";
// Real screenshots for the download page / release notes, from a local
// server with throwaway state (never the operator's data):
//   MEETINGPANEL_ROOT=$(mktemp -d) MEETINGPANEL_PORT=9499 \
//     MEETINGPANEL_NO_BROWSER=1 ./target/release/meetingpanel &
//   node scripts/screenshots.cjs [baseUrl] [outDir]
// PNGs are release assets, not repo files: the snapshot push is UTF-8
// only, so attach them to the GitHub Release / Pages by hand.
const fs = require("node:fs");
const path = require("node:path");
const { chromium } = require("playwright");

const base = process.argv[2] || "http://127.0.0.1:9499";
const out = process.argv[3] || "docs/assets/screenshots";
const shots = [
  { name: "panel", url: "/panel", width: 1440, height: 900 },
  { name: "overlay", url: "/overlay", width: 1920, height: 1080 },
  { name: "remote", url: "/remote", width: 390, height: 844 },
];

(async () => {
  fs.mkdirSync(out, { recursive: true });
  const browser = await chromium.launch();
  for (const shot of shots) {
    const page = await browser.newPage({
      viewport: { width: shot.width, height: shot.height },
      deviceScaleFactor: shot.width < 600 ? 2 : 1,
      reducedMotion: "reduce",
    });
    await page.goto(base + shot.url, { waitUntil: "networkidle" })
      .catch(() => page.goto(base + shot.url));
    await page.waitForTimeout(1200);
    const file = path.join(out, `${shot.name}.png`);
    await page.screenshot({ path: file });
    console.log(file, fs.statSync(file).size, "bytes");
    await page.close();
  }
  await browser.close();
})().catch((error) => { console.error(error); process.exit(1); });
