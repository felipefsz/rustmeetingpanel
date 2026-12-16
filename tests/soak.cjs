// Accelerated soak: hammer state/timer/action + SSE reconnects against a
// throwaway root and fail on RSS/FD growth or any non-ok response.
// Usage:
//   node tests/soak.cjs [cycles]            (default 300, ~20 s)
//   node tests/soak.cjs --minutes=120       long pre-release soak (2 h);
//     pair with the release binary: MEETINGPANEL_BIN=target/release/meetingpanel
//   --sample-sec=N   progress line interval (default 60)
// RSS/FD baseline is taken after a 30-cycle warmup so one-off allocations
// do not count as growth. See docs/SOAK-AND-VISUAL-CI.md.
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const args = process.argv.slice(2);
const opt = (name) => {
  const hit = args.find((a) => a.startsWith(`--${name}=`));
  return hit ? Number(hit.split("=")[1]) : 0;
};
const minutesArg = args.find((a) => a.startsWith("--minutes="));
const minutes = minutesArg ? Number(minutesArg.split("=")[1]) : 0;
if (minutesArg && !(Number.isFinite(minutes) && minutes > 0)) {
  console.error(`FAIL --minutes must be a positive number (got ${minutesArg})`);
  process.exit(2);
}
const cycles = minutes ? Infinity : (Number(args.find((a) => !a.startsWith("--"))) || 300);
const sampleSec = opt("sample-sec") || 60;
const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-soak-"));
fs.mkdirSync(path.join(root, "storage"), { recursive: true });
fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
const port = 19487;
const binArg = args.find((a) => a.startsWith("--bin="))?.split("=")[1];
const bin = binArg || process.env.MEETINGPANEL_BIN || path.join(__dirname, "..", "target",
  minutes ? "release" : "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const child = spawn(bin, [], {
  env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
    MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0" },
  stdio: "ignore",
});
const base = `http://127.0.0.1:${port}`;
let failures = 0;
const sleep = ms => new Promise(r => setTimeout(r, ms));
process.on("SIGINT", () => { child.kill(); process.exit(130); });
process.on("SIGTERM", () => { child.kill(); process.exit(143); });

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
  let response;
  try {
    response = await fetch(base + route, {
    method,
    headers: body ? { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" } : undefined,
    body: body ? JSON.stringify(body) : undefined,
      signal: AbortSignal.timeout(10_000),
    });
  } catch (error) {
    failures++; console.log(`FAIL ${method} ${route} -> ${error.message}`);
    return "";
  }
  const text = await response.text();
  if (!response.ok) { failures++; console.log(`FAIL ${method} ${route} -> ${response.status}`); }
  return text;
}
async function sseOnce() {
  const controller = new AbortController();
  try {
    const response = await fetch(`${base}/api/events`, { signal: AbortSignal.any([controller.signal, AbortSignal.timeout(10_000)]) });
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
async function oneCycle(i) {
  await call("GET", "/api/state");
  await call("POST", "/api/notification", { message: `soak ${i}` });
  await call("POST", "/api/action", { action: i % 2 ? "cover" : "hide" });
  if (i % 10 === 0) await sseOnce();
}

(async () => {
  let up = false;
  for (let i = 0; i < 50 && !up; i++) {
    try { up = (await fetch(`${base}/api/health`)).ok; } catch {}
    if (!up) await sleep(200);
  }
  if (!up) { console.log(`FAIL server did not come up (${bin})`); child.kill(); process.exit(1); }
  await call("POST", "/api/timer", { action: "setDuration", value: 3600 });
  await call("POST", "/api/timer", { action: "start" });
  for (let i = 0; i < 30; i++) await oneCycle(i); // warmup, not measured
  const rss0 = rssKb(), fd0 = fdCount();
  const started = Date.now();
  const deadline = minutes ? started + minutes * 60000 : Infinity;
  let done = 0, lastSample = started;
  console.log(`soak start bin=${bin} ${minutes ? `minutes=${minutes}` : `cycles=${cycles}`} rss=${rss0} kB fd=${fd0}`);
  while (done < cycles && Date.now() < deadline) {
    await oneCycle(done + 30);
    done++;
    if (Date.now() - lastSample >= sampleSec * 1000) {
      lastSample = Date.now();
      console.log(`t=${Math.round((lastSample - started) / 1000)}s cycles=${done} rss=${rssKb()} kB fd=${fdCount()} failures=${failures}`);
    }
  }
  await sleep(1000);
  const rss1 = rssKb(), fd1 = fdCount();
  const secs = Math.round((Date.now() - started) / 1000);
  console.log(`cycles=${done} duration=${secs}s failures=${failures} rss ${rss0}->${rss1} kB fd ${fd0}->${fd1}`);
  if (!done) { failures++; console.log("FAIL soak ran zero cycles"); }
  if (rss0 && rss1 > rss0 * 1.5 + 32768) { failures++; console.log("FAIL rss growth"); }
  if (fd0 && fd1 > fd0 + 16) { failures++; console.log("FAIL fd growth"); }
  child.kill();
  fs.rmSync(root, { recursive: true, force: true });
  process.exit(failures ? 1 : 0);
})();
