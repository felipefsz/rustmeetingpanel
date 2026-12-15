// Accessibility audit: live-path target sizes, 200% zoom overflow and
// text contrast ratios computed from rendered colors.
// Usage: node tests/a11y-audit.cjs
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { chromium } = require("playwright");

const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-a11y-"));
fs.mkdirSync(path.join(root, "storage"), { recursive: true });
fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
const port = 19488;
const bin = path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const child = spawn(bin, [], {
  env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
    MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0" },
  stdio: "ignore",
});
const sleep = ms => new Promise(r => setTimeout(r, ms));

(async () => {
  let failures = 0;
  try {
    for (let i = 0; i < 50; i++) {
      try {
        const response = await fetch(`http://127.0.0.1:${port}/api/health`);
        if (response.ok) break;
      } catch { /* retry */ }
      await sleep(200);
    }
    const browser = await chromium.launch();
    const page = await browser.newPage({ viewport: { width: 1280, height: 900 } });
    await page.goto(`http://127.0.0.1:${port}/panel.html`, { waitUntil: "networkidle" }).catch(() => {});
    await sleep(1500);

    const smallTargets = await page.evaluate(() => {
      const selectors = ".timer-actions .button, .output-actions .button, .presentation-actions .button";
      return [...document.querySelectorAll(selectors)]
        .filter(el => el.offsetParent !== null)
        .map(el => ({ id: el.id || el.textContent.trim().slice(0, 24), height: el.getBoundingClientRect().height }))
        .filter(item => item.height < 44);
    });
    console.log("small live targets:", JSON.stringify(smallTargets));
    if (smallTargets.length) failures++;

    await page.setViewportSize({ width: 640, height: 900 });
    await sleep(600);
    const overflow = await page.evaluate(() =>
      document.documentElement.scrollWidth - document.documentElement.clientWidth);
    console.log("200% zoom horizontal overflow px:", overflow);
    if (overflow > 1) failures++;

    const contrast = await page.evaluate(() => {
      function luminance(rgb) {
        const parts = rgb.match(/[\d.]+/g).slice(0, 3).map(Number)
          .map(value => value / 255)
          .map(value => value <= 0.03928 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4));
        return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2];
      }
      const body = getComputedStyle(document.body);
      const ratio = (luminance(body.color) + 0.05) / (luminance(body.backgroundColor) + 0.05);
      return Math.max(ratio, 1 / ratio);
    });
    console.log("body contrast ratio:", contrast.toFixed(2));
    if (contrast < 4.5) failures++;

    await browser.close();
  } finally {
    child.kill();
  }
  console.log(failures ? `A11Y FAIL (${failures})` : "A11Y OK");
  process.exit(failures ? 1 : 0);
})();
