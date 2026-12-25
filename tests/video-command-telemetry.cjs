"use strict";

// Bloco 16 (backend/web), against a real local server (throwaway
// root, seeded meeting):
//   cargo build --locked && node tests/video-command-telemetry.cjs
// Proves: (1) a custom part added mid-meeting enters the timeline
// schedule/ritmo at once (insertion over a counting segment like an
// official part, planned time in the account, delete leaves no
// dangling segment); (2) /api/video operational commands dedupe by
// commandId/Idempotency-Key like /api/action (retry does not restart
// the song, bump commandRevision or re-apply seek/stop), compact ack
// opt-in, legacy raw-state contract without a command id;
// (3) the media position anchor (currentTime @ telemetryAt, server
// steady frame) is stamped on seek/pause/resume and serverNow rides
// the ack + SSE video event so clients interpolate in server time.
const { spawn } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const assert = require("node:assert/strict");

const bin = process.env.MEETINGPANEL_BIN || path.join(__dirname, "..", "target", "debug",
  process.platform === "win32" ? "meetingpanel.exe" : "meetingpanel");
if (!fs.existsSync(bin)) { console.error(`FAIL binário não encontrado: ${bin}`); process.exit(2); }
const port = 45693; // pool fixo aprovado (AGENTS.md), nao usar pid/aleatoria
const base = `http://127.0.0.1:${port}`;
const root = fs.mkdtempSync(path.join(os.tmpdir(), "mp-b16-"));
fs.mkdirSync(path.join(root, "storage"), { recursive: true });
fs.mkdirSync(path.join(root, "cache/shared/media"), { recursive: true });
fs.writeFileSync(path.join(root, "cache/shared/media/song.mp4"), "x");
fs.writeFileSync(path.join(root, "storage/state.json"), JSON.stringify({
  settings: { timelineEnabled: true, timelineAutomatic: true, timelineAutoStartOnHide: true },
  meeting: {
    type: "midweek", openingCommentsSeconds: 60,
    program: [
      { id: "p1", title: "1. Tesouros", duration: 600, editorialOrder: 1000 },
      { id: "p2", title: "2. Joias", duration: 600, editorialOrder: 2000 },
      { id: "p3", title: "Estudo bíblico", duration: 1800, editorialOrder: 3000 },
    ],
    openingSong: { number: 49, duration: 200, sourceId: "song-open" },
    songs: [{ number: 133, occurrence: 2, duration: 190, sourceOrder: 9000 }],
    mediaLibrary: [],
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
const cid = () => `b16-${Date.now().toString(36)}-${++seq}-cmd`;

async function post(route, body, headers = {}) {
  const res = await fetch(base + route, {
    method: "POST",
    headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1", ...headers },
    body: JSON.stringify(body),
  });
  const text = await res.text();
  return { status: res.status, json: JSON.parse(text), bytes: Buffer.byteLength(text) };
}
const state = async () => (await (await fetch(`${base}/api/state`)).json());
const act = (body) => post("/api/action", { ack: "compact", commandId: cid(), ...body });
const video = (body, headers) => post("/api/video", body, headers);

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

    // ---- (1) custom part enters schedule/ritmo mid-meeting ----
    await act({ action: "part", partId: "p1" });
    await act({ action: "hide" }); // p1 counting
    let st = await state();
    assert.equal(st.operation.timeline.activeItemId, "p1");
    assert.equal(st.operation.timeline.phase, "running");

    let r = await post("/api/program",
      { action: "add", title: "Anúncio local", duration: "5 min", section: "PROGRAMA" });
    assert.equal(r.json.ok, true);
    const custom = r.json.state.meeting.program.find((p) => p.id.startsWith("custom-"));
    assert.ok(custom, "custom part created");
    const schedule = r.json.state.operation.timeline.schedule;
    const ids = schedule.map((e) => e.id);
    const pos = (id) => ids.indexOf(id);
    assert.ok(pos(custom.id) > pos("p3"), `custom after study: ${ids}`);
    assert.ok(pos(custom.id) < pos("closing-comments"), `custom before closing comments: ${ids}`);
    assert.ok(pos("closing-comments") < pos("official-song:2:133"), `closing before song: ${ids}`);
    const seg = schedule.find((e) => e.id === custom.id);
    assert.equal(seg.durationSeconds, 300, "planned time in the ritmo account");
    assert.equal(seg.durationKnown, true);
    assert.notEqual(seg.countsInPacing, false);

    // Inserted over counting p1 exactly like an official part.
    r = await act({ action: "part", partId: custom.id });
    assert.equal(r.json.applied.timeline.insertion.returnItemId, "p1");
    assert.equal(r.json.applied.timeline.insertion.insertedItemId, custom.id);
    r = await act({ action: "hide" });
    assert.equal(r.json.applied.timeline.insertion, null);
    assert.equal(r.json.applied.timeline.activeItemId, "p1", "back to counting part");
    assert.equal(r.json.applied.timeline.phase, "running");

    // Edited duration follows into the schedule at once.
    r = await post("/api/program", { action: "update", id: custom.id, duration: "7 min" });
    assert.equal(
      r.json.state.operation.timeline.schedule.find((e) => e.id === custom.id).durationSeconds,
      420, "edited duration in schedule");

    // Deleting the counting part leaves no dangling segment.
    r = await post("/api/program", { action: "delete", id: "p1" });
    assert.equal(r.json.state.operation.timeline.activeItemId, "");
    assert.equal(r.json.state.operation.timeline.phase, "ready");
    assert.ok(!r.json.state.operation.timeline.schedule.some((e) => e.id === "p1"));

    // ---- (2) /api/video dedupe + ack, legacy contract intact ----
    const playBody = { action: "play", id: "song-x", url: "/cache/shared/media/song.mp4",
      title: "Cântico 133", duration: 190 };
    // Legacy: no command id -> raw state, no wrapper.
    r = await video(playBody);
    assert.ok(r.json.overlay?.video?.sessionId, "legacy play returns raw state");
    assert.equal(r.json.ok, undefined, "legacy has no ack wrapper");
    const legacySession = r.json.overlay.video.sessionId;
    await video({ action: "stop", sessionId: legacySession });

    // Ack play + retry with the same commandId: one application.
    const playId = cid();
    const first = await video({ ...playBody, ack: "compact", commandId: playId });
    assert.equal(first.json.ok, true);
    assert.equal(first.json.duplicate, false);
    assert.equal(first.json.state, undefined, "compact ack omits full state");
    assert.ok(Number.isInteger(first.json.serverNow), "ack carries serverNow");
    const session = first.json.applied.overlay.video.sessionId;
    assert.ok(session && session !== legacySession);
    assert.ok(first.json.applied.overlay.video.telemetryAt > 0, "anchor stamped on play");
    const retry = await video({ ...playBody, ack: "compact", commandId: playId });
    assert.equal(retry.json.duplicate, true, "retry is a duplicate");
    assert.equal(retry.json.appliedRevision, first.json.revision);
    assert.equal(retry.json.applied.overlay.video.sessionId, session,
      "retry did not restart the song with a fresh session");

    // Seek dedupe: commandRevision bumps once; anchor = target @ now.
    const before = (await state()).overlay.video;
    const seekId = cid();
    const seek = await video({ action: "seek", position: 60, sessionId: session,
      ack: "compact", commandId: seekId });
    assert.equal(seek.json.applied.overlay.video.currentTime, 60);
    // Frente A: seek tocando = "loading" até o dono confirmar
    // (âncora congelada no alvo; "playing" extrapolava sem o
    // elemento andar e o seeked puxava slider/app p/ trás).
    assert.equal(seek.json.applied.overlay.video.status, "loading",
      "seek marks loading until owner confirms");
    assert.equal(seek.json.applied.overlay.video.observedStatus, "loading");
    assert.ok(Math.abs(seek.json.applied.overlay.video.telemetryAt - seek.json.serverNow) < 2000,
      "seek anchors target at server now (no +sample-age jump)");
    const seekRetry = await video({ action: "seek", position: 10, sessionId: session,
      ack: "compact", commandId: seekId });
    assert.equal(seekRetry.json.duplicate, true);
    st = await state();
    assert.equal(st.overlay.video.currentTime, 60, "seek retry did not re-apply");
    assert.equal(st.overlay.video.commandRevision, before.commandRevision + 1,
      "commandRevision bumped exactly once");

    // Idempotency-Key header works too (external controllers).
    const h1 = await video({ action: "volume", volume: 40, sessionId: session },
      { "Idempotency-Key": "ext-video-key-123" });
    const h2 = await video({ action: "volume", volume: 90, sessionId: session },
      { "Idempotency-Key": "ext-video-key-123" });
    assert.equal(h1.json.duplicate, false);
    assert.equal(h2.json.duplicate, true);
    assert.equal((await state()).overlay.video.volume, 40);

    // Validation error does not burn the command id.
    const badId = cid();
    r = await video({ action: "play", id: "nope", url: "http://inseguro.example/x.mp4",
      ack: "compact", commandId: badId });
    assert.equal(r.status, 400);
    r = await video({ action: "volume", volume: 55, sessionId: session,
      ack: "compact", commandId: badId });
    assert.equal(r.json.duplicate, false, "id reusable after validation error");

    // ---- (3) position anchor on pause/resume + SSE serverNow ----
    // Owner sync sample at 62 s (just past the 60 s seek target).
    st = await state();
    const rev = st.overlay.video.commandRevision;
    r = await video({ action: "sync", source: "panel", sourceClientId: "panel",
      sessionId: session, commandRevision: rev, currentTime: 62, duration: 190,
      status: "playing" });
    assert.equal(r.json.ok, true);
    await sleep(1200);
    r = await video({ action: "pause", sessionId: session, ack: "compact", commandId: cid() });
    const pausedAt = r.json.applied.overlay.video.currentTime;
    assert.ok(pausedAt >= 62.8 && pausedAt <= 64.5,
      `pause froze interpolated position, not stale sample: ${pausedAt}`);
    assert.ok(Math.abs(r.json.applied.overlay.video.telemetryAt - r.json.serverNow) < 2000,
      "pause anchor stamped at freeze instant");
    // Seek pausado: alvo exato, status segue "paused".
    r = await video({ action: "seek", position: 30, sessionId: session,
      ack: "compact", commandId: cid() });
    assert.equal(r.json.applied.overlay.video.currentTime, 30);
    assert.equal(r.json.applied.overlay.video.status, "paused",
      "paused seek stays paused at exact target");
    r = await video({ action: "seek", position: pausedAt, sessionId: session,
      ack: "compact", commandId: cid() });
    r = await video({ action: "resume", sessionId: session, ack: "compact", commandId: cid() });
    assert.equal(r.json.applied.overlay.video.status, "loading");
    assert.equal(r.json.applied.overlay.video.observedStatus, "loading");
    assert.ok(Math.abs(r.json.applied.overlay.video.currentTime - pausedAt) < 0.001,
      "resume keeps frozen position");
    assert.ok(Math.abs(r.json.applied.overlay.video.telemetryAt - r.json.serverNow) < 2000,
      "resume re-anchors (paused age never added)");

    // SSE video event carries serverNow for offset learning.
    const sse = await fetch(`${base}/api/events`);
    const reader = sse.body.getReader();
    let buf = "";
    const deadline = Date.now() + 8000;
    // Trigger a quiet telemetry publish while reading.
    const syncLater = sleep(300).then(async () => {
      const s2 = await state();
      await video({ action: "sync", source: "panel", sourceClientId: "panel",
        sessionId: session, commandRevision: s2.overlay.video.commandRevision,
        currentTime: 63, duration: 190, status: "playing" });
    });
    let videoEvent = null;
    while (Date.now() < deadline && !videoEvent) {
      const { value, done } = await reader.read();
      if (done) break;
      buf += Buffer.from(value).toString("utf8");
      for (const block of buf.split("\n\n")) {
        if (block.includes("event: video")) {
          const data = block.split("\n").find((l) => l.startsWith("data:"));
          if (data) videoEvent = JSON.parse(data.slice(5));
        }
      }
    }
    await syncLater;
    await reader.cancel().catch(() => {});
    assert.ok(videoEvent, "SSE video event received");
    assert.ok(Number.isInteger(videoEvent.serverNow), "video event carries serverNow");
    assert.ok(videoEvent.video.telemetryAt > 0, "video event carries anchor stamp");

    // Stop retry: duplicate ack, segment not re-closed.
    const stopId = cid();
    const stop1 = await video({ action: "stop", sessionId: session,
      ack: "compact", commandId: stopId });
    assert.equal(stop1.json.duplicate, false);
    const stop2 = await video({ action: "stop", sessionId: session,
      ack: "compact", commandId: stopId });
    assert.equal(stop2.json.duplicate, true, "retried stop acks duplicate, not stale-raw");
    assert.equal(stop2.json.appliedRevision, stop1.json.revision);

    console.log("PASS video-command-telemetry (bloco 16)");
  } finally {
    child.kill("SIGKILL");
    fs.rmSync(root, { recursive: true, force: true });
  }
})().catch((error) => { console.error("FAIL video-command-telemetry:", error.message); process.exit(1); });
