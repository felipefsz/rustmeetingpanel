"use strict";
/* Settings organization regression (static, no server): 8 topics by
   frequency, nav order = DOM order, one hairline row pattern for every
   control kind, dependents indented, home = one row per section. */
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (rel) => fs.readFileSync(path.join(root, rel), "utf8");
const panel = read("src/web/panel.html");
const panelJs = read("src/web/panel.js");
const kitCss = read("src/web/ui-kit.css");
const panelCss = read("src/web/panel.css");

const expected = ["congregation", "general", "operation", "home", "obs", "media", "shortcuts", "backup"];
const nav = [...panel.matchAll(/data-settings-page="([^"]+)"/g)].map((m) => m[1]);
const pages = [...panel.matchAll(/data-settings-panel="([^"]+)"/g)].map((m) => m[1]);
assert.deepEqual(nav, expected, `settings nav order: ${nav}`);
assert.deepEqual(pages, expected, `settings DOM order must equal nav order: ${pages}`);

// Every page has titled internal groups, except shortcuts (its own heading).
for (const page of expected.filter((p) => p !== "shortcuts")) {
  const start = panel.indexOf(`data-settings-panel="${page}"`);
  const end = panel.indexOf("data-settings-panel=", start + 10);
  const body = panel.slice(start, end === -1 ? panel.indexOf("settings-modal-footer", start) : end);
  assert.match(body, /settings-group-heading/, `${page} needs titled groups`);
}

// Home: one row per section carrying show + width + height together.
const homeRows = [...panel.matchAll(/settings-section-row" data-settings-section="([^"]+)"/g)].map((m) => m[1]);
assert.deepEqual(homeRows, ["presentation", "timer", "program", "media", "speakers", "resource", "settings"]);
for (const section of homeRows) {
  for (const attr of ["data-section-visibility", "data-section-size", "data-section-height"]) {
    assert.equal(panel.split(`${attr}="${section}"`).length - 1, 1, `${attr}=${section} exactly once`);
  }
}

// One row pattern: hairline box, title left, control right column, narrow drop.
assert.match(kitCss, /\.settings-dialog-grid \{ grid-template-columns: minmax\(0, 1fr\)/,
  "settings rows are a single column");
assert.match(kitCss, /\.settings-dialog-grid > label,[\s\S]*?border: 1px solid var\(--ui-hairline\)/,
  "every settings label is a hairline box");
for (const control of [".ui-selector", ".ui-switch", ".settings-number-field", ".date-picker", ".circuit-group-options"]) {
  assert.ok(kitCss.includes(control), `row pattern covers ${control}`);
}
assert.match(kitCss, /@media \(max-width: 640px\) \{[\s\S]*?\.settings-dialog-grid > label,[\s\S]*?grid-template-columns: minmax\(0, 1fr\)/,
  "narrow: control drops full width in the same box");
assert.match(kitCss, /\.settings-dependents \{[^}]*margin: 8px 0 0 18px/,
  "dependents indented under the parent");
assert.match(kitCss, /\.is-dependent-disabled \{ opacity: var\(--ui-disabled-opacity\)/,
  "dependents dim while disabled");

// Animations: sliding nav indicator, direction by index, row stagger,
// segmented thumb, congregation skeleton/check, profile pending/editor.
assert.match(panel, /settings-nav-indicator/, "nav indicator element");
assert.match(panelJs, /syncSettingsNavIndicator/, "nav indicator follows the active topic");
assert.match(panelJs, /settingsDirection = nextIndex < settingsPageIndex \? "back" : "forward"/,
  "page slide direction follows topic index");
assert.match(panelCss, /settings-page-in-back/, "back-direction slide");
assert.match(panelCss, /\.settings-page\.is-entering[\s\S]*?animation-delay: calc\(min\(var\(--settings-row-index/,
  "short row stagger");
assert.match(kitCss, /--ui-segment-index/, "segmented thumb slides");
assert.match(panelJs, /ui-skeleton ui-skeleton-row/, "congregation search skeleton");
assert.match(panelJs, /congregation-result/, "congregation results");
assert.match(panelCss, /\.congregation-result\.is-selected \.congregation-check/, "selected check");
assert.match(panelCss, /#congregationCurrent:not\(:empty\)/, "current name badge");
assert.match(panelCss, /\.profile-card\.is-pending/, "profile pending state");
assert.match(panelCss, /\.profiles-dialog\.is-opening \.profile-card/, "profile stagger only on opening");
assert.match(panelJs, /syncSettingsDependents/, "dependent sync");
assert.match(panelJs, /closest?.*settings-dialog-grid label/, "whole-row click opens selector/switch");

// Restore-per-page keys match the new topics; identity has no page default.
for (const page of ["general", "operation", "home", "obs", "media", "shortcuts"]) {
  assert.ok(panel.includes(`data-restore-page="${page}"`), `restore defaults on ${page}`);
  assert.match(panelJs, new RegExp(`\\b${page}: \\[`), `PAGE_DEFAULT_KEYS.${page}`);
}
assert.ok(!panel.includes('data-restore-page="congregation"'), "congregation identity has no page default");

console.log("Settings organization checks passed.");
