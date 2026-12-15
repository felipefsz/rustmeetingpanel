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
const panelCss = read("src/web/panel.css");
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

// Focus coverage: every :focus/:focus-visible/:focus-within selector in
// panel.css must have a ui-kit.css equivalent carrying the token ring
// (outline: ... var(--ui-focus-ring)), so no screen invents its own focus
// outline or ships without one. Kit loads last, so its ring wins ties.
function cssRules(css) {
  const clean = css.replace(/\/\*[\s\S]*?\*\//g, "");
  const rules = [];
  (function parse(text) {
    let i = 0;
    while (i < text.length) {
      const open = text.indexOf("{", i);
      if (open < 0) break;
      const selector = text.slice(i, open).trim();
      let depth = 1;
      let j = open + 1;
      while (j < text.length && depth > 0) {
        if (text[j] === "{") depth += 1;
        else if (text[j] === "}") depth -= 1;
        j += 1;
      }
      const body = text.slice(open + 1, j - 1);
      if (selector.startsWith("@")) parse(body);
      else if (selector) rules.push({ selector, body });
      i = j;
    }
  })(clean);
  return rules;
}
function splitSelectors(list) {
  const parts = [];
  let depth = 0;
  let start = 0;
  for (let i = 0; i < list.length; i += 1) {
    if ("([".includes(list[i])) depth += 1;
    else if (")]".includes(list[i])) depth -= 1;
    else if (list[i] === "," && depth === 0) {
      parts.push(list.slice(start, i));
      start = i + 1;
    }
  }
  parts.push(list.slice(start));
  return parts.map((part) => part.trim().replace(/\s+/g, " ")).filter(Boolean);
}
// The focusable base of a panel selector: drop theme ancestors
// (body[data-panel-theme="dark"] .x), a leading type (button.x), decorative
// pseudo-elements and descendants styled on focus (.x:focus-visible svg).
function focusBase(selector) {
  let base = selector.replace(/^body\[[^\]]*\]\s+/, "");
  base = base.replace(/^[a-z][a-z0-9-]*(\.)/, "$1");
  base = base.replace(/::[a-z-]+$/, "");
  base = base.replace(/(:focus(?:-visible|-within)?)(?:\s*[>+~]?\s+\S.*|\s*[>+~]\s*\S.*)$/, "$1");
  return base;
}
const kitSelectors = new Set();
const kitRingSelectors = new Set();
for (const rule of cssRules(kitCss)) {
  for (const selector of splitSelectors(rule.selector)) {
    kitSelectors.add(selector);
    if (/outline\s*:[^;]*var\(--ui-focus-ring\)/.test(rule.body)) {
      kitRingSelectors.add(selector);
    }
  }
}
// Container indicators, not focusable controls: the kit styles the
// container (border) and panel.css paints the accent bar; no ring.
const focusExceptions = new Map([
  [".dock-section:focus-within", "dock container accent bar, kit border rule"],
]);
const uncoveredFocus = new Set();
for (const rule of cssRules(panelCss)) {
  for (const selector of splitSelectors(rule.selector)) {
    if (!/:focus/.test(selector.replace(/:not\([^)]*\)/g, ""))) continue;
    const base = focusBase(selector);
    // A panel :focus rule is covered by the kit :focus-visible ring on the
    // same control (keyboard focus rings; panel keeps its mouse styling).
    const covered = kitRingSelectors.has(base)
      || kitRingSelectors.has(base.replace(/:focus$/, ":focus-visible"))
      || (focusExceptions.has(base) && kitSelectors.has(base));
    if (!covered) uncoveredFocus.add(`${selector} (base: ${base})`);
  }
}
assert.deepEqual([...uncoveredFocus], [],
  "panel.css focus selectors without a ui-kit token-ring equivalent:\n"
  + [...uncoveredFocus].join("\n"));

// Clipped rings: options inside an overflow:hidden segmented container
// (circuit A/B, meeting type) must ring inward (negative outline-offset)
// in ui-kit.css, or the container crops the focus ring. The media view
// switcher is the same tight segmented pattern, so it rings inward too.
function selectorBodies(css) {
  const bodies = new Map();
  for (const rule of cssRules(css)) {
    for (const selector of splitSelectors(rule.selector)) {
      bodies.set(selector, `${bodies.get(selector) || ""} ${rule.body}`);
    }
  }
  return bodies;
}
const panelBodies = selectorBodies(panelCss);
const kitBodies = selectorBodies(kitCss);
for (const [container, option] of [
  [".circuit-group-options", ".circuit-group-options button:focus-visible"],
  [".meeting-type-options", ".meeting-type-options .meeting-type-option:focus-visible"],
  [".media-overview-view", ".media-overview-view .media-view-option:focus-visible"],
]) {
  if (container !== ".media-overview-view") {
    assert.match(panelBodies.get(container) || "", /overflow\s*:\s*hidden/,
      `${container} expected overflow:hidden in panel.css (update this list if it changed)`);
  }
  assert.match(kitBodies.get(option) || "", /outline-offset\s*:\s*-\d/,
    `${option} inside ${container} needs a negative outline-offset in ui-kit.css or its focus ring is clipped`);
}
// One focus indicator per control: no second ring/halo on top of the
// card :focus-within ring or the shortcut key's token ring.
assert.match(kitBodies.get(".media-overview-item .media-overview-card-trigger:focus-visible") || "",
  /outline\s*:\s*none/, "card trigger must not draw a second ring inside the :focus-within card");
assert.match(kitBodies.get(".shortcut-key:focus") || "", /box-shadow\s*:\s*none/,
  "shortcut key must not add a box-shadow halo on top of the token ring");
assert.match(kitBodies.get("button.media-overview-group") || "", /min-height\s*:\s*44px/,
  "media group heading must be a 44px target");

console.log("UI kit static adoption checks passed.");
