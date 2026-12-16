"use strict";

// v2.6.0 end-to-end flows against a real local server (throwaway root +
// XDG config): autostart toggle/divergence/reconcile (Linux; Windows is
// covered by the Rust unit tests), dev-channel setting + update check /
// apply refusal off Windows, meeting history (retention, .txt export
// builder, delete/clear, profile deletion), and profile import
// collisions (guid, name, active+live, limit 8, concurrent import).
// Usage: cargo build && node tests/v260-flows.cjs
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const bin = process.env.MEETINGPANEL_BIN || path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
const port = 19587;
const base = `http://127.0.0.1:${port}`;
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "mp-v260-"));
const root = path.join(tmp, "root");
const xdg = path.join(tmp, "xdg");
const desktopFile = path.join(xdg, "autostart", "meetingpanel.desktop");
let child = null;
let stopping = false;
let failures = 0;
let checks = 0;

function check(name, condition, detail = "") {
  checks += 1;
  if (condition) console.log(`ok   ${name}`);
  else { failures += 1; console.log(`FAIL ${name}${detail ? ` — ${detail}` : ""}`); }
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function start(extraArgs = []) {
  child = spawn(bin, extraArgs, {
    env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
      MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0",
      XDG_CONFIG_HOME: xdg, HOME: path.join(tmp, "home") },
    stdio: ["ignore", fs.openSync(path.join(tmp, "server.log"), "a"), fs.openSync(path.join(tmp, "server.log"), "a")],
  });
  child.on("exit", (code, signal) => {
    if (!stopping) console.log(`server exited unexpectedly: code=${code} signal=${signal}`);
  });
  for (let i = 0; i < 100; i += 1) {
    try {
      const r = await fetch(`${base}/api/health`);
      if (r.ok) return;
    } catch { /* not up yet */ }
    await sleep(100);
  }
  throw new Error("server did not come up");
}
async function stop() {
  if (!child) return;
  stopping = true;
  const done = new Promise((r) => child.once("exit", r));
  child.kill();
  await Promise.race([done, sleep(3000).then(() => child.kill("SIGKILL"))]);
  child = null;
  stopping = false;
  await sleep(150);
}
async function restart(args = []) { await stop(); await start(args); }

async function call(method, route, body, headers = {}) {
  // GETs retry: this suite may run beside soak/CI load on a small box.
  for (let attempt = 0; ; attempt += 1) {
    try { return await callOnce(method, route, body, headers); }
    catch (error) {
      if (method !== "GET" || attempt >= 3) throw new Error(`${method} ${route}: ${error.message}`);
      await sleep(300);
    }
  }
}
async function callOnce(method, route, body, headers = {}) {
  const response = await fetch(base + route, {
    method,
    headers: { Connection: "close", ...(body ? { "Content-Type": "application/json" } : {}), ...headers },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  let json = null;
  try { json = JSON.parse(text); } catch { /* keep null */ }
  return { status: response.status, json, text };
}
const act = (method, route, body) =>
  call(method, route, body, { "X-MeetingPanel-Action": "1" });
const autostartStatus = async () => (await call("GET", "/api/app/status")).json?.autostart;
const settings = async () => (await call("GET", "/api/state")).json?.settings || {};
const profiles = async () => (await call("GET", "/api/state")).json?.profiles || [];

async function main() {
  fs.mkdirSync(path.join(root, "storage"), { recursive: true });
  await start();

  // ---------------------------------------------------------- autostart
  if (process.platform === "linux") {
    let st = await autostartStatus();
    check("autostart: off by default", st?.supported === true && st.enabled === false && st.active === false, JSON.stringify(st));
    check("autostart: no desktop file by default", !fs.existsSync(desktopFile));
    const noCsrf = await call("POST", "/api/autostart", { enabled: true });
    check("autostart: CSRF guard", noCsrf.status === 403, String(noCsrf.status));
    let r = await act("POST", "/api/autostart", { enabled: true });
    const content = fs.existsSync(desktopFile) ? fs.readFileSync(desktopFile, "utf8") : "";
    check("autostart: enable writes XDG entry with --autostart",
      r.status === 200 && content.includes("--autostart") && content.includes(path.basename(bin)), content);
    st = await autostartStatus();
    check("autostart: desired=real=on", st.enabled === true && st.active === true, JSON.stringify(st));
    r = await act("POST", "/api/autostart", { enabled: false });
    st = await autostartStatus();
    check("autostart: disable removes entry", r.status === 200 && !fs.existsSync(desktopFile) && st.enabled === false && st.active === false);
    await act("POST", "/api/autostart", { enabled: true });
    // User removes the entry in the OS: boot must NOT recreate it.
    fs.rmSync(desktopFile);
    await restart();
    st = await autostartStatus();
    check("autostart: removed in OS stays removed (divergence shown)",
      !fs.existsSync(desktopFile) && st.enabled === true && st.active === false, JSON.stringify(st));
    await act("POST", "/api/autostart", { enabled: true });
    // Exe moved: stale Exec is rewritten at boot.
    fs.writeFileSync(desktopFile, fs.readFileSync(desktopFile, "utf8")
      .replace(/Exec=.*/, 'Exec="/old/place/meetingpanel" --autostart'));
    await restart();
    st = await autostartStatus();
    check("autostart: stale path rewritten at boot",
      fs.readFileSync(desktopFile, "utf8").includes(bin) && st.active === true);
    // Disabled in GNOME + stale: never reactivated/rewritten at boot.
    fs.writeFileSync(desktopFile, fs.readFileSync(desktopFile, "utf8")
      .replace(/Exec=.*/, 'Exec="/old/place/meetingpanel" --autostart')
      .replace("X-GNOME-Autostart-enabled=true", "X-GNOME-Autostart-enabled=false"));
    await restart();
    st = await autostartStatus();
    check("autostart: OS-disabled stays disabled at boot",
      fs.readFileSync(desktopFile, "utf8").includes("/old/place/") && st.enabled === true && st.active === false);
    r = await act("POST", "/api/autostart", { enabled: true });
    st = await autostartStatus();
    check("autostart: explicit toggle reactivates", r.status === 200 && st.active === true);
    // Desired off but entry present (e.g. restored backup): boot keeps
    // the entry, divergence is visible, one toggle removes it.
    await act("POST", "/api/autostart", { enabled: false });
    await act("POST", "/api/autostart", { enabled: true });
    await act("POST", "/api/settings", { settings: { autostartEnabled: false } });
    await restart();
    st = await autostartStatus();
    check("autostart: desired off + entry present = divergence, not deleted",
      fs.existsSync(desktopFile) && st.enabled === false && st.active === true, JSON.stringify(st));
    await act("POST", "/api/autostart", { enabled: false });
    check("autostart: toggle off cleans divergence", !fs.existsSync(desktopFile));
    // The --autostart launch itself serves (tray/server only).
    await restart(["--autostart"]);
    check("autostart: --autostart launch serves", (await call("GET", "/api/health")).status === 200);
  }

  // ------------------------------------------------------- dev channel
  let r = await act("POST", "/api/settings", { settings: { updateChannel: "dev" } });
  check("channel: dev saved", r.status === 200 && (await settings()).updateChannel === "dev");
  await act("POST", "/api/settings", { settings: { updateChannel: "beta" } });
  check("channel: invalid value refused (stays dev)", (await settings()).updateChannel === "dev");
  const devCheck = await call("GET", "/api/update/check");
  if (devCheck.status === 200) {
    check("channel: check echoes dev, nothing offered past current",
      devCheck.json.channel === "dev" && typeof devCheck.json.updateAvailable === "boolean",
      JSON.stringify(devCheck.json));
  } else {
    console.log(`skip channel check (no GitHub access here: HTTP ${devCheck.status})`);
  }
  await act("POST", "/api/settings", { settings: { updateChannel: "stable" } });
  check("channel: back to stable", (await settings()).updateChannel === "stable");
  if (process.platform !== "win32") {
    await act("POST", "/api/settings", { settings: { updateChannel: "dev" } });
    r = await act("POST", "/api/update/apply", {});
    check("channel: apply refused off Windows, no pre-dev backup written",
      r.status >= 400 && !fs.existsSync(path.join(root, "storage/runtime/pre-dev-backup.json")),
      `${r.status} ${r.text.slice(0, 120)}`);
    await act("POST", "/api/settings", { settings: { updateChannel: "stable" } });
  }

  // ------------------------------------------- profiles + history seed
  r = await act("POST", "/api/profiles", { action: "create",
    profile: { name: "Leste", congregation: { guid: "g-leste", id: 2, name: "Leste" } } });
  check("profiles: create second", r.status === 200 && r.json.profiles.length === 2, r.text.slice(0, 160));
  const [p1, p2] = await profiles();
  await act("POST", "/api/profiles", { action: "update", id: p1.id,
    profile: { name: "Central", congregation: { guid: "g-central", id: 1, name: "Central" } } });
  await stop();
  const statePath = path.join(root, "storage/state.json");
  const seeded = JSON.parse(fs.readFileSync(statePath, "utf8"));
  const entry = (id, profileId, profileName) => ({ id, profileId, profileName,
    date: "2026-12-13", dateRange: "7–13 de dezembro", week: 50, year: 2026,
    plannedSeconds: 660, actualSeconds: 700, completedCount: 2, totalCount: 3,
    items: [{ title: "Cântico", plannedSeconds: 60, actualSeconds: 65, completed: true },
            { title: "Parte", plannedSeconds: 600, actualSeconds: 635, completed: true }] });
  seeded.meetingHistory = [entry("h1", p1.id, "Central"), entry("h2", p1.id, "Central"),
    entry("h3", p2.id, "Leste")];
  fs.writeFileSync(statePath, JSON.stringify(seeded));
  await start();
  r = await call("GET", "/api/history");
  check("history: seeded entries listed", r.status === 200 && r.json.history.length === 3);
  check("history: not in /api/state (never streamed to paired devices)",
    !("meetingHistory" in ((await call("GET", "/api/state")).json || {})));
  // .txt export: run the panel's own builder over the API payload.
  const panelJs = fs.readFileSync(path.join(__dirname, "..", "src/web/panel.js"), "utf8");
  const builder = panelJs.slice(panelJs.indexOf("function historyEntryText"),
    panelJs.indexOf("function renderHistory"));
  const formatTimer = (s) => `${Math.floor(s / 60)}:${String(s % 60).padStart(2, "0")}`;
  const uiTextFormat = (key, fallback, vars) =>
    fallback.replace("{planned}", vars.planned).replace("{actual}", vars.actual).replace("{delta}", vars.delta);
  const historyEntryText = eval(`${builder}; historyEntryText`);
  const txt = r.json.history.map(historyEntryText).join("\n\n");
  check("history: .txt export content",
    txt.includes("Central — 7–13 de dezembro") && txt.includes("Planejado 11:00 · real 11:40 · +0:40")
    && txt.includes("- Cântico: 1:00 · 1:05 ✓"), txt.split("\n")[0]);
  r = await act("POST", "/api/history", { action: "delete", id: "h1" });
  check("history: delete one", r.json.history.length === 2 && !r.json.history.some((e) => e.id === "h1"));
  r = await act("POST", "/api/history", { action: "bogus" });
  check("history: bad action refused", r.status === 400);
  const noCsrfHist = await call("POST", "/api/history", { action: "clear" });
  check("history: CSRF guard", noCsrfHist.status === 403);

  // ----------------------------------------------------- profile import
  const exported = (await act("POST", "/api/profiles", { action: "export", id: p1.id })).json.profileFile;
  check("import: export file shape", exported?.kind === "congregation-profile" && exported.profile.name === "Central");
  const sameGuid = structuredClone(exported);
  sameGuid.profile.name = "Central Renomeada";
  sameGuid.profile.conventionDate = "2027-07-16";
  r = await act("POST", "/api/profiles", { action: "import", profileFile: sameGuid });
  check("import: same guid collides (409, no silent overwrite)",
    r.status === 409 && r.json.code === "profileExists" && r.json.existingId === p1.id, r.text.slice(0, 160));
  check("import: collision left profile untouched",
    (await profiles()).find((p) => p.id === p1.id)?.name === "Central");
  const sameName = structuredClone(exported);
  sameName.profile.congregation = { guid: "g-outra", id: 9, name: "Central" };
  r = await act("POST", "/api/profiles", { action: "import", profileFile: sameName });
  check("import: same name collides even with other guid", r.status === 409 && r.json.code === "profileExists");
  r = await act("POST", "/api/profiles",
    { action: "import", profileFile: sameGuid, confirmOverwrite: true });
  const afterOverwrite = await profiles();
  check("import: confirmed overwrite replaces active, keeps id, mirrors settings",
    r.status === 200 && afterOverwrite.length === 2
    && afterOverwrite.find((p) => p.id === p1.id)?.conventionDate === "2027-07-16"
    && (await settings()).conventionDate === "2027-07-16", r.text.slice(0, 160));
  r = await call("GET", "/api/history");
  check("import: overwrite keeps the profile's history", r.json.history.length === 2);
  const empty = { app: "meetingpanel", kind: "congregation-profile", profile: {} };
  r = await act("POST", "/api/profiles", { action: "import", profileFile: empty });
  check("import: empty profile file refused", r.status === 400, `${r.status} ${r.text.slice(0, 120)}`);
  // Concurrent import of the same new profile: exactly one may win;
  // the other must see the collision, never silently overwrite.
  const novo = structuredClone(exported);
  novo.profile = { name: "Nova", congregation: { guid: "g-nova", id: 3, name: "Nova" } };
  const race = await Promise.all([
    act("POST", "/api/profiles", { action: "import", profileFile: novo }),
    act("POST", "/api/profiles", { action: "import", profileFile: novo }),
  ]);
  check("import: concurrent same profile = one ok, one 409",
    race.map((x) => x.status).sort().join(",") === "200,409",
    race.map((x) => x.status).join(","));
  check("import: race created exactly one profile",
    (await profiles()).filter((p) => p.name === "Nova").length === 1);
  // Fill to the 8-profile limit.
  for (let n = (await profiles()).length; n < 8; n += 1) {
    const filler = structuredClone(exported);
    filler.profile = { name: `Extra ${n}`, congregation: { guid: `g-extra-${n}`, id: n, name: `Extra ${n}` } };
    r = await act("POST", "/api/profiles", { action: "import", profileFile: filler });
    if (r.status !== 200) break;
  }
  check("import: filled to 8 profiles", (await profiles()).length === 8);
  const ninth = structuredClone(exported);
  ninth.profile = { name: "Nona", congregation: { guid: "g-nona", id: 99, name: "Nona" } };
  r = await act("POST", "/api/profiles", { action: "import", profileFile: ninth });
  check("import: 9th profile refused at limit", r.status === 400 && r.json.code === "profileLimit");
  r = await act("POST", "/api/profiles",
    { action: "import", profileFile: sameGuid, confirmOverwrite: true });
  check("import: overwrite still allowed at limit", r.status === 200 && (await profiles()).length === 8);
  // Replacing the ACTIVE profile mid-meeting needs the live confirm too.
  await act("POST", "/api/timer", { action: "setDuration", value: 300 });
  await act("POST", "/api/timer", { action: "start" });
  r = await act("POST", "/api/profiles",
    { action: "import", profileFile: sameGuid, confirmOverwrite: true });
  check("import: active+live needs confirmLive", r.status === 409 && r.json.code === "liveMeeting", r.text.slice(0, 160));
  r = await act("POST", "/api/profiles",
    { action: "import", profileFile: sameGuid, confirmOverwrite: true, confirmLive: true });
  check("import: active+live confirmed goes through", r.status === 200);
  await act("POST", "/api/timer", { action: "reset" });

  // -------------------------------------- history clear + profile delete
  r = await act("POST", "/api/history", { action: "clear", profileId: p1.id });
  check("history: clear one profile keeps the other's",
    r.json.history.length === 1 && r.json.history[0].profileId === p2.id);
  r = await act("POST", "/api/profiles", { action: "delete", id: p2.id });
  check("profiles: delete non-active", r.status === 200);
  r = await call("GET", "/api/history");
  check("history: deleting a profile removes its history (no orphans)",
    r.json.history.length === 0, JSON.stringify(r.json.history.map((e) => e.id)));

  // ---------------------------------------------------------- retention
  await stop();
  const many = JSON.parse(fs.readFileSync(statePath, "utf8"));
  many.meetingHistory = [
    ...Array.from({ length: 110 }, (_, i) => entry(`cap-${i}`, p1.id, "Central")),
    entry("other-1", "p-other", "Outra"),
  ];
  fs.writeFileSync(statePath, JSON.stringify(many));
  await start();
  r = await call("GET", "/api/history");
  const mine = r.json.history.filter((e) => e.profileId === p1.id);
  check("history: retention caps at 104/profile, newest kept, others kept",
    mine.length === 104 && mine[0].id === "cap-0" && mine.at(-1).id === "cap-103"
    && r.json.history.some((e) => e.id === "other-1"),
    `mine=${mine.length} total=${r.json.history.length}`);
  r = await act("POST", "/api/history", { action: "clear" });
  check("history: clear without profile clears all", r.json.history.length === 0);

  await stop();
  fs.rmSync(tmp, { recursive: true, force: true });
  console.log(`v260-flows: ${checks - failures}/${checks} ok`);
  if (failures) process.exit(1);
}

main().catch(async (error) => {
  console.error(error);
  try { console.error(fs.readFileSync(path.join(tmp, "server.log"), "utf8").slice(-3000)); } catch {}
  await stop().catch(() => {});
  process.exit(1);
});
