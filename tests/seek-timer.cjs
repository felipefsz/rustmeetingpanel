"use strict";

// Pacing seek + precise timer base (no server): extracts the pure
// helpers from panel.js / overlay.js / remote.html.
//  - Pacing ignored a song seek: the monotonic-anchor carry-over kept
//    the pre-seek total. songSeekPosition rebases on the video's own
//    position when it disagrees by more than the server's 2 s drift.
//  - Overlay/remote timer anchored on integer elapsedSeconds, up to
//    ~1 s behind; serverElapsedSeconds prefers elapsedMillis.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const read = (rel) => fs.readFileSync(path.resolve(__dirname, "..", rel), "utf8");

function extract(source, name) {
  const start = source.indexOf(`function ${name}(`);
  assert(start >= 0, `function ${name} not found`);
  let depth = 0;
  for (let i = source.indexOf("{", start); i < source.length; i++) {
    if (source[i] === "{") depth++;
    else if (source[i] === "}" && --depth === 0) return source.slice(start, i + 1);
  }
  throw new Error(`unterminated ${name}`);
}

const context = { console };
vm.createContext(context);
vm.runInContext(extract(read("src/web/panel.js"), "songSeekPosition"), context);
const { songSeekPosition } = context;

const timeline = { mediaSessionId: "song-1" };
const playing = (currentTime, sessionId = "song-1", status = "playing") =>
  ({ currentTime, sessionId, status });

// Seek forward/back during the song rebases pacing to the position.
assert.equal(songSeekPosition("media", playing(150), timeline, 60), 150);
assert.equal(songSeekPosition("media", playing(10), timeline, 60), 10);
// Normal playback drift (<= 2 s) keeps the monotonic count.
assert.equal(songSeekPosition("media", playing(61.5), timeline, 60), null);
assert.equal(songSeekPosition("media", playing(58), timeline, 60), null);
// Only the timeline's own playing song counts.
assert.equal(songSeekPosition("running", playing(150), timeline, 60), null);
assert.equal(songSeekPosition("media", playing(150, "other"), timeline, 60), null);
assert.equal(songSeekPosition("media", playing(150, "song-1", "paused"), timeline, 60), null);
assert.equal(songSeekPosition("media", playing(NaN), timeline, 60), null);
assert.equal(songSeekPosition("media", null, timeline, 60), null);

// Precise base in both overlay and remote (same helper shape).
for (const file of ["src/web/overlay.js", "src/web/remote.html"]) {
  const ctx = { console };
  vm.createContext(ctx);
  vm.runInContext(extract(read(file), "serverElapsedSeconds"), ctx);
  const base = ctx.serverElapsedSeconds;
  assert.equal(base({ elapsedSeconds: 59, elapsedMillis: 59_600 }), 59.6, file);
  assert.equal(base({ elapsedSeconds: -30, elapsedMillis: -29_400 }), -29.4, file);
  assert.equal(base({ elapsedSeconds: 59 }), 59, `${file}: legacy state`);
  assert.equal(base({ elapsedSeconds: 59, elapsedMillis: "x" }), 59, file);
  assert.equal(base({}), 0, file);
  assert.equal(base(null), 0, file);
}

console.log("seek-timer checks passed");
