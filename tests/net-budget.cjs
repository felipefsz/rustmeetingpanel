"use strict";

// Network budget guard (NET-01/02/03, docs/CLAUDE-REVIEW-ANALYSIS.md):
// steady-state traffic must stay near zero. Behavior is unit-tested in
// Rust (tick outcome, effective position); this checks the seams a
// refactor could silently unwire back to per-second/per-250ms traffic.
//
// Budget: timer running = 0 state events/s (anchor extrapolation);
// video playing = 1 telemetry POST/5 s with a small ack; video paused
// = 0; idle = ping/15 s only; fallback polling backs off on failure.
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");

// NET-02: tick classifies the displayed second as Quiet (no revision,
// no SSE state, no persist) and runs inside the store lock.
const ops = read("src/ops.rs");
assert.match(ops, /TickOutcome::Quiet/, "second flip is quiet");
assert.match(ops, /update_tick\(/, "tick runs in the store lock");
assert.doesNotMatch(ops, /let mut probe = app\.store\.snapshot\(\)/,
  "no whole-state clone per tick");
const store = read("src/store.rs");
assert.match(store, /TickOutcome::None \| TickOutcome::Quiet => return/,
  "quiet tick publishes/persists nothing");

// Clients anchor monotonically and never re-anchor backward on a
// frozen sample (that was the per-second revision's crutch).
for (const file of ["src/web/panel.js", "src/web/overlay.js", "src/web/remote.html"]) {
  assert.doesNotMatch(read(file), /predicted - serverElapsed > 2/,
    `${file}: no backward re-anchor`);
}

// NET-01: telemetry heartbeat 5 s while playing, silence paused,
// transitions immediate; sync reply is a small ack.
const overlay = read("src/web/overlay.js");
assert.match(overlay, /Date\.now\(\) - lastVideoTelemetryAt >= 5000/);
assert.match(overlay, /!overlayVideoElement\.paused && !overlayVideoElement\.ended/);
assert.match(overlay, /\["pause", "seeked", "waiting", "stalled"\]/,
  "transitions (incl. loading) send at once");
assert.match(overlay, /videoTelemetryQueuedAction = action;/,
  "trailing sync coalesces during a flight, never dropped");
assert.match(overlay, /!initialSeekApplied \|\| seekPending/,
  "overlay reports loading while seeking once the seek is applied (fresh telemetryAt, no virtual-clock displacement)");
assert.doesNotMatch(overlay, /readyState < 1 \|\| overlayVideoElement\.seeking/,
  "seeking must not silence owner telemetry");
assert.doesNotMatch(overlay, /setInterval\(\(\) => sendVideoTelemetry\(\), 250\)/);
const mediaPanel = read("src/web/media-panel.js");
assert.match(mediaPanel, /Date\.now\(\) - panelTelemetryAt < 5000/);
assert.match(mediaPanel, /status !== "playing" && status !== "loading"/,
  "paused panel owner is silent; loading owner heartbeats (no virtual-clock displacement)");
assert.doesNotMatch(mediaPanel, /\}, 250\);/);
assert.match(read("src/video.rs"), /\{"ok": true, "revision": state\["revision"\]\}/,
  "sync ack is small, not the whole state");

// Consumers extrapolate the heartbeat sample instead of demanding
// fresh telemetry (timeline server-side, preview/join client-side).
assert.match(read("src/timeline.rs"), /fn anchored_video_position/);
assert.match(read("src/web/panel.js"), /Math\.min\(6, elapsed\)/);
// Bloco 16: interpolation in server time (learned offset), never the
// device wall clock against the server-stamped anchor.
assert.match(overlay, /Math\.min\(6, Math\.max\(0, \(serverNowMs\(\) - reportedAt\)/);
assert.match(read("src/web/remote.html"), /serverNowMs\(\) - Number\(video\.telemetryAt\)/);
assert.match(read("src/store.rs"), /"serverNow": crate::clock::now_ms\(\)/);

// NET-03: fallback polling backs off with jitter on failure; the
// ETag/304 path answers without cloning the state.
assert.match(read("src/web/panel.js"), /2 \*\* Math\.min\(4, pollFailureCount\)/);
assert.match(read("src/main.rs"), /let revision = app\.store\.revision\(\)\.await;/);

// Ping carries serverTime (clock offset for LAN clients).
assert.match(read("src/events.rs"), /serverTime/);

console.log("net-budget ok");
