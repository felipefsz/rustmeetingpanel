"use strict";

// Congregation profiles + calendar pickers + dark-mode root fixes.
// Static checks (no server): one clear X, no native week input, kit
// calendars for visit/convention/assembly, contrast of key token pairs.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");
const panel = read("src/web/panel.html");
const panelCss = read("src/web/panel.css");
const panelJs = read("src/web/panel.js");
const kitCss = read("src/web/ui-kit.css");

// Profiles UI: header trigger + picker dialog + manage/create.
assert.match(panel, /id="profileTrigger"/);
assert.match(panel, /id="profilesDialog"/);
assert.match(panel, /id="profileCreate"/);
assert.match(panelJs, /\/api\/profiles/);
assert.match(panelJs, /liveMeeting/); // switch gate confirmation
// Picker opens in pick mode and saving an edit returns to it, so a card
// tap switches instead of reopening the editor (manage-mode leak).
assert.match(panelJs, /function openProfilesDialog\(\) \{\n(?:.*\n)*?\s*setProfilesManageMode\(false, false\);/);
assert.match(panelJs, /setProfilesManageMode\(false\);\n\s*closeProfileEditor\(\);/);
// Arrow keys walk the profile grid.
assert.match(panelJs, /profilesGrid"\)\.addEventListener\("keydown"/);

// Calendar: kit calendar everywhere, no native week picker left.
assert.doesNotMatch(panel, /type="week"/);
for (const id of ["circuitVisitDate", "conventionDateInput", "assemblyDateInput", "memorialDateInput"]) {
  assert.match(panel, new RegExp(`data-ui-calendar="${id}"`), id);
}
assert.match(panel, /data-circuit-group="A"/);
assert.match(panel, /data-circuit-group="B"/);

// Single X: native search cancel hidden, kit SVG clear remains.
assert.match(kitCss, /::-webkit-search-cancel-button/);
assert.match(kitCss, /\.ui-search-clear/);

// Dark root: color-scheme follows the panel theme; filled buttons keep
// the strong palette color in both themes (white text stays readable).
assert.match(panelCss, /body \{ color-scheme: light; \}/);
assert.match(panelCss, /body\[data-panel-theme="dark"\] \{ color-scheme: dark; \}/);
assert.match(panelCss, /--teal-strong: #2a6b77/);
assert.doesNotMatch(panelCss, /background: var\(--teal\);/);
assert.match(panelCss, /\.button \{\n    min-height: 39px;\n    background: var\(--teal-strong\);/);

// Contrast (WCAG relative luminance) for the pairs Andrey reported.
function luminance(hex) {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.03928 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}
function contrast(a, b) {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}
assert.ok(contrast("#ffffff", "#2a6b77") >= 4.5, "white on teal button");
assert.ok(contrast("#ffffff", "#942924") >= 4.5, "white on wine button");
assert.ok(contrast("#f4f1ea", "#171a1b") >= 7, "dark ink on paper");
assert.ok(contrast("#bcc3c0", "#222627") >= 4.5, "dark soft ink on surface");
assert.ok(contrast("#292929", "#f6f5f2") >= 7, "light ink on paper");
assert.ok(contrast("#66625d", "#ffffff") >= 4.5, "light soft ink on surface");

console.log("profiles-static: ok");
