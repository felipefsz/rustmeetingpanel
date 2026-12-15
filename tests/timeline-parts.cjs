"use strict";

// Timeline clock: removing a part's scene starts its segment on the timeline's own clock (never the card timer).
// Needs the panel server running (PANEL_TEST_URL, default http://127.0.0.1:9387).
const assert = require("node:assert/strict");

const base = process.env.PANEL_TEST_URL || "http://127.0.0.1:9387";
const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function api(path, body) {
  const response = await fetch(base + path, body === undefined ? {} : {
    method: "POST", headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" }, body: JSON.stringify(body)
  });
  if (!response.ok) throw new Error(`${path} -> ${response.status} ${(await response.text()).slice(0, 200)}`);
  return response.json();
}
const state = () => api("/api/state");

(async () => {
  const initial = await state();
  const part = initial.meeting.program.find((item) => /\d+\s*min/i.test(String(item.duration)));
  assert.ok(part, "the meeting needs a part with a duration");
  const minutes = Number(String(part.duration).match(/(\d+)\s*min/i)[1]);

  await api("/api/timer", { action: "reset" });
  await api("/api/action", { action: "timelineReset" });
  await api("/api/action", { action: "hide" });
  await sleep(400);

  // 1. Showing the scene does not start anything.
  await api("/api/action", { action: "part", partId: part.id });
  await sleep(600);
  let current = await state();
  assert.notEqual(current.timer.status, "running", "showing the part scene must not start the clock");

  // 2. Removing the scene starts the part's own minutes.
  await api("/api/action", { action: "hide" });
  await sleep(600);
  current = await state();
  assert.notEqual(current.timer.status, "running", "timeline must not use the card timer");
  assert.equal(current.operation.timeline.phase, "running");
  assert.equal(current.operation.timeline.activeItemId, part.id);
  const segment = current.operation.timeline.schedule.find((item) => item.id === part.id);
  assert.equal(segment.durationSeconds, minutes * 60, "duration must come from the program");

  // 3. Re-showing and hiding the same scene must not restart the running part.
  const elapsedBefore = current.operation.timeline.segmentElapsedSeconds;
  await api("/api/action", { action: "part", partId: part.id });
  await api("/api/action", { action: "hide" });
  await sleep(600);
  current = await state();
  assert.equal(current.operation.timeline.phase, "running");
  assert.ok(current.operation.timeline.segmentElapsedSeconds >= elapsedBefore,
    "re-showing freezes and hiding resumes without losing elapsed time");

  // 4. The feature can be switched off.
  await api("/api/timer", { action: "reset" });
  await api("/api/settings", { settings: { timelineAutoStartOnHide: false } });
  await api("/api/action", { action: "part", partId: part.id });
  await api("/api/action", { action: "hide" });
  await sleep(600);
  current = await state();
  assert.notEqual(current.operation.timeline.phase, "running", "disabled setting must not start the segment");

  await api("/api/settings", { settings: { timelineAutoStartOnHide: true } });
  await api("/api/timer", { action: "reset" });
  console.log("Timeline part segment checks passed.");
})().catch((error) => { console.error(error); process.exit(1); });
