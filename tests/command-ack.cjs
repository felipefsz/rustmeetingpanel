"use strict";

// Bloco 15: command ack/idempotency + timeline advance/insertion,
// against a real local server (throwaway root, seeded meeting).
//   cargo build --locked && node tests/command-ack.cjs
// Proves: compact ack (revision + applied, no full state), duplicate
// commandId / Idempotency-Key applies once, hide auto-selects next,
// showing next advances without waiting, inserted part pauses the
// segment and hiding it returns to the same part. Also measures
// local POST ack latency (compact vs full) for the report.
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const assert = require("node:assert/strict");

const bin = process.env.MEETINGPANEL_BIN || path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
if (!fs.existsSync(bin)) { console.error(`FAIL binário não encontrado: ${bin}`); process.exit(2); }
const port = 33587; // pool fixo aprovado (AGENTS.md), nao usar pid/aleatoria
const base = `http://127.0.0.1:${port}`;
const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-ack-"));
fs.mkdirSync(path.join(root, "storage"), { recursive: true });
// Seeded meeting; the server fills defaults/normalizes on boot and
// syncs the timeline schedule from the program.
fs.writeFileSync(path.join(root, "storage/state.json"), JSON.stringify({
  settings: { timelineEnabled: true, timelineAutomatic: true, timelineAutoStartOnHide: true },
  meeting: {
    type: "midweek", openingCommentsSeconds: 60,
    program: [
      { id: "p1", title: "1. Tesouros", duration: 600 },
      { id: "p2", title: "2. Joias", duration: 600 },
      { id: "p3", title: "Estudo", duration: 3600 },
    ],
    songs: [], mediaLibrary: [],
  },
  overlay: { visible: false, mode: "cover", selectedPartId: "p1", activePartId: "",
    activeSpeakerIndices: [], speakers: [
      { name: "Ana", description: "", showDescription: true },
      { name: "", description: "", showDescription: true },
      { name: "", description: "", showDescription: true },
      { name: "", description: "", showDescription: true }] },
  operation: {}, mediaItems: [],
}));
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let seq = 0;
const cid = () => `test-${Date.now().toString(36)}-${++seq}-ack`;

async function post(route, body, headers = {}) {
  const t0 = performance.now();
  const res = await fetch(base + route, {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1", ...headers },
    body: JSON.stringify(body),
  });
  const text = await res.text();
  return { status: res.status, json: JSON.parse(text), bytes: Buffer.byteLength(text),
    ms: performance.now() - t0 };
}
const state = async () => (await (await fetch(`${base}/api/state`)).json());
const act = (body, headers) => post("/api/action", body, headers);

(async () => {
  const child = spawn(bin, [], {
    env: { ...process.env, MEETINGPANEL_ROOT: root, MEETINGPANEL_PORT: String(port),
      MEETINGPANEL_NO_TRAY: "1", MEETINGPANEL_NO_BROWSER: "1", MEETINGPANEL_LAN: "0",
      HTTPS_PROXY: "http://127.0.0.1:9", HTTP_PROXY: "http://127.0.0.1:9",
      NO_PROXY: "127.0.0.1,localhost" },
    stdio: "ignore",
  });
  try {
    for (let i = 0; i < 100; i++) {
      try { if ((await fetch(`${base}/api/health`)).ok) break; } catch {}
      await sleep(100);
    }
    // Show p1 (compact ack), hide it: counts + next auto-selected.
    let r = await act({ action: "part", partId: "p1", ack: "compact", commandId: cid() });
    assert.equal(r.json.ok, true);
    assert.equal(r.json.applied.overlay.activePartId, "p1");
    assert.equal(r.json.state, undefined, "compact ack omits full state");
    assert.ok(Number.isInteger(r.json.revision));
    const compactBytes = r.bytes;
    r = await act({ action: "hide", ack: "compact", commandId: cid() });
    assert.equal(r.json.applied.timeline.phase, "running");
    assert.equal(r.json.applied.timeline.activeItemId, "p1");
    assert.equal(r.json.applied.overlay.selectedPartId, "p2", "hide auto-selects next");
    // Full ack keeps the frozen shape + revision/commandId.
    r = await act({ action: "select", partId: "p2", commandId: "test-full-ack-1" });
    assert.ok(r.json.state, "full ack keeps state");
    assert.equal(r.json.commandId, "test-full-ack-1");
    assert.equal(r.json.revision, r.json.state.revision);
    const fullBytes = r.bytes;
    // Showing the next part advances without waiting for p1's time.
    r = await act({ action: "part", partId: "p2", ack: "compact", commandId: cid() });
    assert.equal(r.json.applied.timeline.activeItemId, "p2");
    assert.ok(r.json.applied.timeline.completedItemIds.includes("p1"));
    await act({ action: "hide", ack: "compact", commandId: cid() });
    let st = await state();
    assert.equal(st.operation.timeline.activeItemId, "p2");
    assert.equal(st.overlay.selectedPartId, "p3");
    // Insertion: expected next is p3... use p1 again as inserted over
    // counting p2 (not the expected step): pauses, hide returns.
    r = await act({ action: "part", partId: "p1", ack: "compact", commandId: cid() });
    assert.equal(r.json.applied.timeline.insertion.returnItemId, "p2");
    assert.equal(r.json.applied.timeline.insertion.insertedItemId, "p1");
    r = await act({ action: "hide", ack: "compact", commandId: cid() });
    assert.equal(r.json.applied.timeline.insertion, null);
    assert.equal(r.json.applied.timeline.activeItemId, "p2", "back to same part");
    assert.equal(r.json.applied.timeline.phase, "running");
    assert.equal(r.json.applied.overlay.selectedPartId, "p2");
    // Idempotency: same commandId twice = one application.
    const dupId = cid();
    const first = await post("/api/speaker",
      { action: "set", indices: [0], ack: "compact", commandId: dupId });
    const retry = await post("/api/speaker",
      { action: "set", indices: [], ack: "compact", commandId: dupId });
    assert.equal(first.json.duplicate, false);
    assert.equal(retry.json.duplicate, true);
    assert.equal(retry.json.revision, first.json.revision);
    st = await state();
    assert.deepEqual(st.overlay.activeSpeakerIndices, [0], "retry did not re-apply");
    // Idempotency-Key header works the same for external controllers.
    const h1 = await act({ action: "hide" }, { "Idempotency-Key": "ext-key-123456" });
    const h2 = await act({ action: "cover" }, { "Idempotency-Key": "ext-key-123456" });
    assert.equal(h2.json.duplicate, true);
    assert.equal(h2.json.revision, h1.json.revision);
    // Latency: compact vs full ack, alternating cover/hide.
    const lat = { compact: [], full: [] };
    for (let i = 0; i < 30; i++) {
      const c = await act({ action: i % 2 ? "hide" : "cover", ack: "compact", commandId: cid() });
      lat.compact.push(c.ms);
      const f = await act({ action: i % 2 ? "cover" : "hide", commandId: cid() });
      lat.full.push(f.ms);
    }
    const sum = (a) => { const s = [...a].sort((x, y) => x - y);
      return { p50: +s[15].toFixed(2), p95: +s[28].toFixed(2), max: +s[29].toFixed(2) }; };
    console.log(`ack compacto: ${compactBytes} B · ack full: ${fullBytes} B`);
    console.log(`POST /api/action compacto ms: ${JSON.stringify(sum(lat.compact))}`);
    console.log(`POST /api/action full ms:     ${JSON.stringify(sum(lat.full))}`);
    console.log("PASS command-ack");
  } finally {
    child.kill("SIGKILL");
    fs.rmSync(root, { recursive: true, force: true });
  }
})().catch((error) => { console.error("FAIL command-ack:", error.message); process.exit(1); });
