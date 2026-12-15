// Accelerated soak: hammer state/timer/action + SSE reconnects against a
// throwaway root and fail on RSS/FD growth or any non-ok response.
// Usage: node tests/soak.cjs [cycles]   (default 300, ~1-2 min)
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const cycles = Number(process.argv[2]) || 300;
const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-soak-"));
fs.mkdirSync(path.join(root, "storage"), { recursive: true });
fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
const port = 19487;
const bin = path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const child = spawn(bin, [], {
  env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
    MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0" },
  stdio: "ignore",
});
const base = `http://127.0.0.1:${port}`;
let failures = 0;
const sleep = ms => new Promise(r => setTimeout(r, ms));

function rssKb() {
  try {
    const status = fs.readFileSync(`/proc/${child.pid}/status`, "utf8");
    return Number(status.match(/VmRSS:\s+(\d+)/)?.[1]) || 0;
  } catch { return 0; }
}
function fdCount() {
  try { return fs.readdirSync(`/proc/${child.pid}/fd`).length; } catch { return 0; }
}
async function call(method, route, body) {
  const response = await fetch(base + route, {
    method,
    headers: body ? { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" } : undefined,
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  if (!response.ok) { failures++; console.log(`FAIL ${method} ${route} -> ${response.status}`); }
  return text;
}
async function sseOnce() {
  const controller = new AbortController();
  try {
    const response = await fetch(`${base}/api/events`, { signal: controller.signal });
    const reader = response.body.getReader();
    const { value } = await reader.read();
    if (!value || !new TextDecoder().decode(value).includes("revision")) {
      failures++; console.log("FAIL sse first frame");
    }
    controller.abort();
  } catch (error) {
    if (error.name !== "AbortError") { failures++; console.log(`FAIL sse ${error.message}`); }
  }
}

(async () => {
  for (let i = 0; i < 50; i++) {
    try { if ((await fetch(`${base}/api/health`)).ok) break; } catch {}
    await sleep(200);
  }
  await call("POST", "/api/timer", { action: "setDuration", value: 3600 });
  await call("POST", "/api/timer", { action: "start" });
  const rss0 = rssKb(), fd0 = fdCount();
  for (let i = 0; i < cycles; i++) {
    await call("GET", "/api/state");
    await call("POST", "/api/notification", { message: `soak ${i}` });
    await call("POST", "/api/action", { action: i % 2 ? "cover" : "hide" });
    if (i % 10 === 0) await sseOnce();
  }
  await sleep(1000);
  const rss1 = rssKb(), fd1 = fdCount();
  console.log(`cycles=${cycles} failures=${failures} rss ${rss0}->${rss1} kB fd ${fd0}->${fd1}`);
  if (rss0 && rss1 > rss0 * 1.5 + 32768) { failures++; console.log("FAIL rss growth"); }
  if (fd0 && fd1 > fd0 + 16) { failures++; console.log("FAIL fd growth"); }
  child.kill();
  fs.rmSync(root, { recursive: true, force: true });
  process.exit(failures ? 1 : 0);
})();
