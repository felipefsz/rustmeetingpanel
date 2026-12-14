"use strict";

// Static Astryx adoption checks: every component family in docs/ASTRYX-ADOPTION.md must have a
// real hook in the panel/overlay markup, styles or kit code. Runs without the panel server.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (relativePath) => fs.readFileSync(path.join(root, relativePath), "utf8");
const panel = read("src/web/panel.html");
const overlay = read("src/web/overlay.html");
const kitJs = read("src/web/ui-kit.js");
const kitCss = read("src/web/ui-kit.css");
const panelJs = read("src/web/panel.js");
const motionJs = read("src/web/motion.js");

const families = {
  Popover: /class Popover/,
  Menu: /ui-menu-item/,
  Calendar: /class Calendar/,
  Switch: /enhanceSwitch/,
  Selector: /enhanceSelector/,
  Typeahead: /data-ui-search/,
  MultiSelector: /select\.multiple/,
  Tooltip: /enhanceTooltip/,
  Kbd: /ui-kbd/,
  TabList: /enhanceTabs/,
  SegmentedControl: /enhanceSegmented/,
  TextInput: /enhanceField/,
  NumberInput: /ui-number-step/,
  FieldStatus: /ui-field-status/,
  ScrollableArea: /enhanceScrollable/,
  Toast: /toastIn/,
  AlertDialog: /alertIn/,
  BottomSheet: /isBottomSheet/,
  ProgressBar: /role="progressbar"/,
  Spinner: /ui-spinner/,
  Skeleton: /ui-skeleton/,
  EmptyState: /ui-empty-state/,
  Banner: /form-feedback/,
  Badge: /history-count/,
  StatusDot: /preflight-status-dot/,
  MetadataList: /sync-status p/,
  Card: /media-overview-item/,
  CommandPalette: /aria-activedescendant/,
  Reorderable: /is-dragging/,
  Slider: /mini-volume/,
  Checkbox: /input\[type="checkbox"\]/,
  Collapsible: /enhanceCollapsible/,
  Toolbar: /enhanceToolbar/,
  MoreMenu: /ui-more-menu-trigger/
};
const haystack = [panel, overlay, kitJs, kitCss, panelJs, motionJs].join("\n");
for (const [name, pattern] of Object.entries(families)) {
  assert.match(haystack, pattern, `Astryx family missing from the panel: ${name}`);
}

// The native controls stay the source of truth for selector/switch.
assert.match(kitJs, /nativeSelectValue\.set\.call\(select/, "selector must write back to the native select");
assert.match(panel, /id="meetingMode"[^>]*data-ui-native/, "meeting mode keeps its segmented control, not a selector");

// Overlay shares the kit tokens/motion but gets no interactive chrome.
assert.match(overlay, /href="\/ui-kit\.css"/, "overlay loads the kit styles");
assert.match(overlay, /src="\/ui-kit\.js"/, "overlay loads the kit springs");
assert.doesNotMatch(overlay, /<button/, "overlay must not gain interactive controls");

// Motion policy: springs for entrances, no animation of seek/volume/polling.
assert.match(motionJs, /springTiming\("settle"/, "scene entrances use the Astryx settle spring");
assert.doesNotMatch(kitCss, /transition:[^;]*box-shadow/, "kit must not transition box-shadow");

const libraryGuide = read("docs/UI-KIT.md");
for (const section of ["Regras de ouro", "Tokens", "Hierarquia de estados", "Catálogo", "Movimento", "O que NÃO fazer"]) {
  assert.ok(libraryGuide.includes(section), `docs/UI-KIT.md must document: ${section}`);
}
assert.match(kitCss, /body \{[^}]*--ui-hover:/s, "interaction tokens must resolve on body, not :root");

console.log("UI kit static adoption checks passed.");
