"use strict";

// Closing-comments gate (Frente C): panel + /remote mirrors of the
// backend rule (timeline::closing_comments_unlocked) — unlocked only
// while the Bible study segment (right before closing) is running, or
// once it is completed. Skipped study, prepared/paused study and a
// ready/paused closing segment never unlock. No server needed.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");

function extractFunction(source, name) {
  let start = source.indexOf(`function ${name}(`);
  assert.ok(start >= 0, `${name} exists`);
  let depth = 0;
  for (let i = source.indexOf(") {", start) + 2; i < source.length; i++) {
    if (source[i] === "{") depth++;
    else if (source[i] === "}" && --depth === 0) return source.slice(start, i + 1);
  }
  throw new Error(`unbalanced ${name}`);
}

const items = [
  { id: "p1" }, { id: "study" }, { id: "closing-comments" }, { id: "final-song" }
];
const panelGate = new Function("state", "timelineItems",
  `${extractFunction(read("src/web/panel.js"), "closingCommentsUnlocked")};
   return closingCommentsUnlocked;`);
const remoteGate = new Function("state", "timelineItemsRemote",
  `${extractFunction(read("src/web/remote.html"), "closingUnlockedRemote")};
   return closingUnlockedRemote;`);

function unlocked(timeline) {
  const state = { operation: { timeline } };
  const panel = panelGate(state, () => items)();
  const remote = remoteGate(state, () => items)();
  assert.equal(panel, remote, `panel/remote diverge for ${JSON.stringify(timeline)}`);
  return panel;
}

// Locked: before the study, study prepared/paused/waiting, skipped
// study (final song active/completed, expected past closing), closing
// itself ready/paused without the study.
for (const timeline of [
  { phase: "idle", activeItemId: "", completedItemIds: [] },
  { phase: "running", activeItemId: "p1", completedItemIds: [] },
  { phase: "ready", activeItemId: "study", completedItemIds: [] },
  { phase: "paused", activeItemId: "study", completedItemIds: [] },
  { phase: "waiting", activeItemId: "study", completedItemIds: [] },
  { phase: "media", activeItemId: "final-song", completedItemIds: ["p1"] },
  { phase: "ready", activeItemId: "final-song", completedItemIds: ["final-song", "closing-comments"],
    lastCompletedItemId: "final-song", expectedItemId: "final-song" },
  { phase: "ready", activeItemId: "closing-comments", completedItemIds: [] },
  { phase: "paused", activeItemId: "closing-comments", completedItemIds: ["p1"] },
  { phase: "running", activeItemId: "p1", expectedItemId: "closing-comments", completedItemIds: [] }
]) {
  assert.equal(unlocked(timeline), false, `locked: ${JSON.stringify(timeline)}`);
}

// Unlocked: study running (manual advance), study completed (any
// later state), closing already counting (idempotent).
for (const timeline of [
  { phase: "running", activeItemId: "study", completedItemIds: ["p1"] },
  { phase: "ready", activeItemId: "closing-comments", completedItemIds: ["p1", "study"] },
  { phase: "paused", activeItemId: "closing-comments", completedItemIds: ["study"] },
  { phase: "media", activeItemId: "final-song", completedItemIds: ["study", "closing-comments"] },
  { phase: "running", activeItemId: "closing-comments", completedItemIds: [] }
]) {
  assert.equal(unlocked(timeline), true, `unlocked: ${JSON.stringify(timeline)}`);
}

console.log("closing-gate: ok");
