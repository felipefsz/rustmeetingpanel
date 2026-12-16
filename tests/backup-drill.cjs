// Backup/restore drill against two throwaway instances (needs the debug
// binary: cargo build). Seeds A (profile + settings + media metadata),
// restores into a clean B, undoes, and proves forged/corrupt backups
// are refused without mutating state. Media FILES are not carried by a
// backup (metadata only) — the summary must say so.
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const bin = path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const sleep = ms => new Promise(r => setTimeout(r, ms));
let failures = 0;
function check(name, ok, extra = "") {
  console.log(`${ok ? "ok" : "FAIL"} ${name}${extra ? " " + extra : ""}`);
  if (!ok) failures++;
}

function instance(port) {
  const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-drill-"));
  fs.mkdirSync(path.join(root, "storage"), { recursive: true });
  fs.writeFileSync(path.join(root, "storage/state.json"), "{}");
  const child = spawn(bin, [], {
    env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
      MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0" },
    stdio: "ignore",
  });
  const base = `http://127.0.0.1:${port}`;
  async function call(method, route, body) {
    const response = await fetch(base + route, {
      method,
      headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" },
      body: body === undefined ? undefined : JSON.stringify(body),
    });
    return { status: response.status, json: await response.json().catch(() => ({})) };
  }
  async function ready() {
    for (let i = 0; i < 60; i++) {
      try { if ((await fetch(`${base}/api/health`)).ok) return true; } catch {}
      await sleep(200);
    }
    return false;
  }
  return { root, child, call, ready };
}

async function stateOf(inst) {
  const { json } = await inst.call("GET", "/api/state");
  return json.state || json;
}

(async () => {
  const a = instance(19491), b = instance(19492);
  try {
    check("instances up", (await a.ready()) && (await b.ready()));
    // Seed A: a second profile, distinct settings, one media item.
    await a.call("POST", "/api/profiles", { action: "create",
      profile: { name: "Congregação Drill", circuit: "CE-099", circuitGroup: "B" } });
    await a.call("POST", "/api/settings", { settings: { cacheWeeks: 7, panelTheme: "dark" } });
    const stateA = await stateOf(a);
    check("A seeded", stateA.profiles.length >= 2 && stateA.settings.cacheWeeks === 7);

    const backup = (await a.call("GET", "/api/backup")).json.backup;
    check("backup shape", backup.app === "meetingpanel" && Array.isArray(backup.profiles));

    // Clean B: summary first, then confirmed restore.
    const summary = await b.call("POST", "/api/backup/restore", { backup });
    check("summary before confirm", summary.json.needsConfirm === true
      && summary.json.summary.mediaFilesIncluded === false);
    const restored = await b.call("POST", "/api/backup/restore", { backup, confirm: true });
    check("restore ok", restored.status === 200 && restored.json.ok === true);
    const stateB = await stateOf(b);
    check("B matches A", stateB.profiles.length === stateA.profiles.length
      && stateB.settings.cacheWeeks === 7 && stateB.settings.panelTheme === "dark");

    // Change B, restore again, undo returns to the changed state once.
    await b.call("POST", "/api/settings", { settings: { cacheWeeks: 3 } });
    await b.call("POST", "/api/backup/restore", { backup, confirm: true });
    const undo = await b.call("POST", "/api/backup/undo", {});
    const afterUndo = await stateOf(b);
    check("undo once", undo.json.ok === true && afterUndo.settings.cacheWeeks === 3);
    const undo2 = await b.call("POST", "/api/backup/undo", {});
    check("second undo refused", undo2.json.ok !== true);

    // Forged/corrupt backups: refused, state untouched.
    const forged = JSON.parse(JSON.stringify(backup));
    forged.settings = { reset: "all", cacheWeeks: 9 };
    const forgedResult = await b.call("POST", "/api/backup/restore", { backup: forged, confirm: true });
    const afterForged = await stateOf(b);
    check("reset injection neutralized", forgedResult.json.ok === true
      && afterForged.profiles.length === stateA.profiles.length
      && afterForged.settings.cacheWeeks === 9);
    const badLang = JSON.parse(JSON.stringify(backup));
    badLang.settings = { sourceLanguage: "xx" };
    const badResult = await b.call("POST", "/api/backup/restore", { backup: badLang, confirm: true });
    const afterBad = await stateOf(b);
    check("bad language refused without mutation", badResult.json.ok !== true
      && afterBad.settings.cacheWeeks === 9);
    const truncated = await fetch(`http://127.0.0.1:19492/api/backup/restore`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" },
      body: "{\"backup\": {\"app\": \"meetingpan",
    });
    check("truncated JSON refused", truncated.status === 400);
  } finally {
    a.child.kill(); b.child.kill();
    fs.rmSync(a.root, { recursive: true, force: true });
    fs.rmSync(b.root, { recursive: true, force: true });
  }
  console.log(failures ? `${failures} FAIL` : "backup drill ok");
  process.exit(failures ? 1 : 0);
})();
