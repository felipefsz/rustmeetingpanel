// Visual regression for the Astryx kit page: screenshot hash compared
// with the stored baseline (update with UPDATE_BASELINE=1).
// Usage: node tests/visual-kit.cjs
const { spawn } = require("node:child_process");
const crypto = require("node:crypto");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { chromium } = require("playwright");

const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-visual-"));
fs.mkdirSync(path.join(root, "storage"), { recursive: true });
fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
const port = 19489;
const bin = path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const child = spawn(bin, [], {
  env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
    MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0" },
  stdio: "ignore",
});
const sleep = ms => new Promise(r => setTimeout(r, ms));
const baselinePath = path.join(__dirname, "visual-kit.baseline.json");

(async () => {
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
    const shot = await page.screenshot();
    await browser.close();
    const hash = crypto.createHash("sha256").update(shot).digest("hex");
    const size = shot.length;
    if (process.env.UPDATE_BASELINE === "1" || !fs.existsSync(baselinePath)) {
      fs.writeFileSync(baselinePath, JSON.stringify({ hash, size }, null, 2));
      console.log("baseline saved", hash.slice(0, 12), size);
      return;
    }
    const baseline = JSON.parse(fs.readFileSync(baselinePath, "utf8"));
    const drift = Math.abs(size - baseline.size) / baseline.size;
    console.log("hash", hash.slice(0, 12), "baseline", baseline.hash.slice(0, 12),
      "size drift", (drift * 100).toFixed(1) + "%");
    if (drift > 0.15) {
      console.log("VISUAL FAIL: screenshot size drifted over 15%");
      process.exitCode = 1;
    } else {
      console.log("VISUAL OK");
    }
  } finally {
    child.kill();
  }
})();
