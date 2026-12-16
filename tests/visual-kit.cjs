"use strict";
/* Visual regression matrix: panel (light+dark), remote, app, pair and
 * guide, from a seeded empty state with reduced motion. Compares pixels
 * (per-channel tolerance, small differing-pixel budget) against PNG
 * baselines in tests/visual-baselines/ — not PNG file size.
 *   npm run test:visual            compare
 *   UPDATE_BASELINE=1 npm run test:visual   regenerate baselines
 * Needs target/debug/meetingpanel built (cargo build), or point
 * MEETINGPANEL_BIN at another build. In CI the Playwright-bundled
 * Chromium is forced (system Chrome on the runner would drift with
 * runner updates); baselines for CI should be generated in CI once —
 * see docs/SOAK-AND-VISUAL-CI.md. */
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");
const { writeManifest, checkManifest } = require("./visual-manifest.cjs");

const baselineDir = path.join(__dirname, "visual-baselines");
const port = 19489;
const bin = process.env.MEETINGPANEL_BIN || path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// name, path, viewport, seeded settings, device theme
const CASES = [
  { name: "panel-light", url: "/panel", width: 1280, height: 900, panelTheme: "light" },
  { name: "panel-dark", url: "/panel", width: 1280, height: 900, panelTheme: "dark" },
  { name: "remote", url: "/remote", width: 390, height: 844, deviceTheme: "light" },
  { name: "remote-dark", url: "/remote", width: 390, height: 844, deviceTheme: "dark" },
  { name: "remote-en", url: "/remote", width: 390, height: 844, deviceTheme: "light", lang: "en" },
  { name: "app", url: "/app", width: 390, height: 844, deviceTheme: "light" },
  { name: "app-en", url: "/app", width: 390, height: 844, deviceTheme: "dark", lang: "en" },
  { name: "pair", url: "/pair", width: 390, height: 844 },
  { name: "guide", url: "/guide", width: 1280, height: 900 },
];
// A pixel counts as different when any channel moves by more than this;
// the case fails when more than BUDGET of pixels differ.
const CHANNEL_TOLERANCE = 12;
const BUDGET = 0.001; // 0.1%

function startServer(panelTheme) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-visual-"));
  fs.mkdirSync(path.join(root, "storage"), { recursive: true });
  fs.writeFileSync(path.join(root, "storage/state.json"),
    JSON.stringify({ settings: { panelTheme: panelTheme || "dark" } }));
  const child = spawn(bin, [], {
    env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
      MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0" },
    stdio: "ignore",
  });
  return { child, root };
}

async function waitHealth() {
  for (let i = 0; i < 60; i++) {
    try {
      const response = await fetch(`http://127.0.0.1:${port}/api/health`);
      if (response.ok) return;
    } catch { /* retry */ }
    await sleep(200);
  }
  throw new Error("server did not come up (build target/debug/meetingpanel first)");
}

// Pixel diff inside the browser (canvas decode) — no new dependency.
async function pixelDiff(page, actual, baseline) {
  return page.evaluate(async ({ a, b, tolerance }) => {
    const load = (base64) => new Promise((resolve, reject) => {
      const img = new Image();
      img.onload = () => resolve(img);
      img.onerror = reject;
      img.src = `data:image/png;base64,${base64}`;
    });
    const [imgA, imgB] = await Promise.all([load(a), load(b)]);
    if (imgA.width !== imgB.width || imgA.height !== imgB.height) {
      return { ratio: 1, note: `size ${imgA.width}x${imgA.height} vs baseline ${imgB.width}x${imgB.height}` };
    }
    const pixels = (img) => {
      const canvas = document.createElement("canvas");
      canvas.width = img.width; canvas.height = img.height;
      const ctx = canvas.getContext("2d", { willReadFrequently: true });
      ctx.drawImage(img, 0, 0);
      return ctx.getImageData(0, 0, img.width, img.height).data;
    };
    const dataA = pixels(imgA), dataB = pixels(imgB);
    let different = 0;
    const total = imgA.width * imgA.height;
    for (let i = 0; i < dataA.length; i += 4) {
      if (Math.abs(dataA[i] - dataB[i]) > tolerance
        || Math.abs(dataA[i + 1] - dataB[i + 1]) > tolerance
        || Math.abs(dataA[i + 2] - dataB[i + 2]) > tolerance) different++;
    }
    return { ratio: different / total, different, total };
  }, { a: actual.toString("base64"), b: baseline.toString("base64"), tolerance: CHANNEL_TOLERANCE });
}

(async () => {
  if (!fs.existsSync(bin)) {
    console.error(`missing ${bin} — run cargo build first`);
    process.exit(1);
  }
  fs.mkdirSync(baselineDir, { recursive: true });
  const update = process.env.UPDATE_BASELINE === "1";
  if (!update) {
    // Committed PNGs must match the text manifest before pixels are
    // compared; drift here means a partial/corrupted baseline upload.
    const problems = checkManifest();
    if (problems.length) {
      for (const problem of problems) console.log(`VISUAL MANIFEST FAIL ${problem}`);
      process.exit(1);
    }
  }
  const browser = await chromium.launch({
    executablePath: process.env.CI ? undefined : chromeExecutable(),
    args: ["--no-sandbox"],
  });
  let failures = 0;
  try {
    for (const testCase of CASES) {
      const { child } = startServer(testCase.panelTheme);
      try {
        await waitHealth();
        const context = await browser.newContext({
          viewport: { width: testCase.width, height: testCase.height },
          reducedMotion: "reduce",
          colorScheme: testCase.deviceTheme || "light",
          locale: testCase.lang === "en" ? "en-US" : "pt-BR",
        });
        if (testCase.deviceTheme || testCase.lang) {
          await context.addInitScript(({ theme, lang }) => {
            try {
              if (theme) localStorage.setItem("mp-device-theme", theme);
              if (lang) localStorage.setItem("mp-device-lang", lang);
            } catch (_) {}
          }, { theme: testCase.deviceTheme || "", lang: testCase.lang || "" });
        }
        const page = await context.newPage();
        const nav = await page.goto(`http://127.0.0.1:${port}${testCase.url}`, { waitUntil: "networkidle" }).catch(() => null);
        if (!nav || !nav.ok()) throw new Error(`visual ${testCase.name}: navigation failed (${nav ? nav.status() : "no response"})`);
        await page.waitForSelector("body > *", { timeout: 5000 });
        await page.addStyleTag({ content:
          "*,*::before,*::after{animation:none!important;transition:none!important;caret-color:transparent!important}" })
          .catch(() => {});
        await page.evaluate(() => document.fonts?.ready).catch(() => {});
        await sleep(900);
        // Mask volatile text (version, port/address, clocks, uptime,
        // dates) so baselines survive a version bump or a slow run.
        await page.evaluate(() => {
          const patterns = [
            /\bv?\d+\.\d+\.\d+\b/g,
            /\b(?:127\.0\.0\.1|localhost):\d+\b/g,
            /\b\d{1,2}:\d{2}(?::\d{2})?\b/g,
            /\b\d+\s*(?:d|h|min|s)\b/g,
            /\b\d{1,2}\/\d{1,2}(?:\/\d{2,4})?\b/g,
          ];
          const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
          const nodes = [];
          while (walker.nextNode()) nodes.push(walker.currentNode);
          for (const node of nodes) {
            let text = node.nodeValue;
            for (const pattern of patterns) text = text.replace(pattern, "•••");
            if (text !== node.nodeValue) node.nodeValue = text;
          }
        }).catch(() => {});
        const shot = await page.screenshot();
        const baselinePath = path.join(baselineDir, `${testCase.name}.png`);
        if (update) {
          fs.writeFileSync(baselinePath, shot);
          console.log(`${testCase.name}: baseline saved (${shot.length} bytes)`);
        } else if (!fs.existsSync(baselinePath)) {
          // A missing baseline is a failure, not a silent pass:
          // regenerating is an explicit UPDATE_BASELINE=1 decision.
          failures++;
          console.log(`${testCase.name}: VISUAL FAIL baseline missing (run UPDATE_BASELINE=1 npm run test:visual)`);
        } else {
          const diff = await pixelDiff(page, shot, fs.readFileSync(baselinePath));
          const pct = (diff.ratio * 100).toFixed(3);
          if (diff.ratio > BUDGET) {
            failures++;
            const actualPath = path.join(baselineDir, `${testCase.name}.actual.png`);
            fs.writeFileSync(actualPath, shot);
            console.log(`${testCase.name}: VISUAL FAIL ${pct}% pixels differ ${diff.note || ""} (actual: ${actualPath})`);
          } else {
            console.log(`${testCase.name}: ok (${pct}% pixels differ)`);
          }
        }
        await context.close();
      } finally {
        child.kill();
        await sleep(250);
      }
    }
  } finally {
    await browser.close();
  }
  if (failures) {
    console.log(`VISUAL FAIL: ${failures} case(s) over ${(BUDGET * 100)}% pixel budget`);
    process.exit(1);
  }
  if (update) {
    writeManifest();
    console.log("manifest.json regenerated with the new baselines");
  }
  console.log("VISUAL OK");
})().catch((error) => { console.error(error); process.exit(1); });
