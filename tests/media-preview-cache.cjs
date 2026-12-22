"use strict";

// Frente mídias/preview/cache: profile ownership of custom media,
// preview telemetry-age compensation, deletion warnings. No server:
// the pure functions are lifted from the shipped JS and exercised.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");
const mediaPanel = read("src/web/media-panel.js");
const panelJs = read("src/web/panel.js");

function lift(source, name) {
  const start = source.indexOf(`function ${name}(`);
  assert(start >= 0, `${name} not found`);
  let depth = 0;
  for (let i = source.indexOf("{", start); i < source.length; i += 1) {
    if (source[i] === "{") depth += 1;
    if (source[i] === "}" && --depth === 0) return source.slice(start, i + 1);
  }
  throw new Error(`unbalanced ${name}`);
}

// (c/d) Custom/playlist/modified media belongs to its congregation;
// official media is shared (not in mediaItems). Legacy items without
// profileId stay visible until edited.
const mediaItemsForActiveWeek = eval(`(${lift(mediaPanel, "mediaItemsForActiveWeek")})`);
const meeting = { year: 2026, week: 50, type: "midweek" };
const items = [
  { id: "mine", scope: "2026-50", meetingType: "midweek", profileId: "p1" },
  { id: "theirs", scope: "2026-50", meetingType: "midweek", profileId: "p2" },
  { id: "legacy", scope: "2026-50", meetingType: "midweek" },
  { id: "other-week", scope: "2026-51", meetingType: "midweek", profileId: "p1" },
  { id: "weekend", scope: "2026-50", meetingType: "weekend", profileId: "p1" },
];
assert.deepEqual(
  mediaItemsForActiveWeek(items, meeting, "p1").map((i) => i.id),
  ["mine", "legacy"]);
assert.deepEqual(
  mediaItemsForActiveWeek(items, meeting, "p2").map((i) => i.id),
  ["theirs", "legacy"]);
// Week switch changes the list (no stale week leaking in).
assert.deepEqual(
  mediaItemsForActiveWeek(items, { ...meeting, week: 51 }, "p1").map((i) => i.id),
  ["other-week"]);

// Server stamps the owner on save and playlist commit.
assert.match(read("src/media.rs"), /"profileId": s\(&state\["activeProfileId"\]\)/);
assert.match(read("src/playlist.rs"), /"profileId": state\["activeProfileId"\]/);

// (c) Overview identity carries week + profile, and explicit week load
// forces revalidation instead of a forever-stale manual-week snapshot.
assert.match(panelJs, /state\?\.meeting\?\.week, state\?\.meeting\?\.type, state\?\.activeProfileId/);
assert.match(panelJs, /refreshWeek\(\{ \.\.\.identity, force: true \}\)/);
assert.match(read("src/refresh.rs"), /body\["force"\]/);

// (a) Preview sync: telemetry age is compensated even without
// serverNow (SSE path), and position extrapolates while playing.
const isLoopbackHost = eval(`(${lift(panelJs, "isLoopbackHost")})`);
global.window = { location: { hostname: "127.0.0.1" } };
// Bloco 16: adoptVideoState interpolates the anchor in server time
// via the learned offset (noteServerNow/serverNowMs lifted too).
global.serverClockOffsetMs = null;
global.noteServerNow = eval(`(${lift(panelJs, "noteServerNow")})`);
global.serverNowMs = eval(`(${lift(panelJs, "serverNowMs")})`);
const adoptVideoState = eval(`(${lift(panelJs, "adoptVideoState")})`);
const videoState = { currentTime: 10, duration: 100, playing: true, status: "playing" };
const videoPositionNow = eval(`(${lift(panelJs, "videoPositionNow")})`);
const adopted = adoptVideoState(
  { currentTime: 10, duration: 100, playing: true, status: "playing", telemetryAt: Date.now() - 700 });
assert(adopted.ageSeconds > 0.5 && adopted.ageSeconds < 1, `age ${adopted.ageSeconds}`);
const position = videoPositionNow(adopted);
assert(position > 10.5 && position < 11.2, `position ${position}`);
assert.equal(videoPositionNow({ ...adopted, playing: false }), 10);
// Skewed device clock (1 h behind the server): the anchor age comes
// from serverNow/offset, not Date.now() — still ~0.7 s, not 0 or 6.
const serverNow = Date.now() + 3600000;
const skewed = adoptVideoState(
  { currentTime: 10, duration: 100, playing: true, status: "playing",
    telemetryAt: serverNow - 700 }, serverNow);
assert(skewed.ageSeconds > 0.5 && skewed.ageSeconds < 1, `skew age ${skewed.ageSeconds}`);
const skewedNext = adoptVideoState(
  { currentTime: 10, duration: 100, playing: true, status: "playing",
    telemetryAt: serverNow - 700 });
assert(skewedNext.ageSeconds > 0.5 && skewedNext.ageSeconds < 1,
  `learned-offset age ${skewedNext.ageSeconds}`);
assert.match(panelJs, /Math\.abs\(drift\) > seekThreshold/);

// (e) Deletion warnings: confirm before freeing space, automatic
// prune/reconcile recorded in notification history, toast on open.
assert.match(panelJs, /window\.confirm\(uiText\("cachePruneConfirm"/);
assert.match(read("src/refresh.rs"), /push_notification\(state, report\.notification\(\)\)/);
assert.match(read("src/backup.rs"), /push_notification/);
assert.match(read("src/media.rs"), /notify_missing_removed/);
assert.match(mediaPanel, /mediaMissingRemoved/);
// Manual bulk deletion already had a confirm dialog; keep it.
assert.match(mediaPanel, /mediaDeleteConfirmSummary/);

console.log("media-preview-cache: ok");
