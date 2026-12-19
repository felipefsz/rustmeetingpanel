"use strict";

// Screen-reader semantics, statically pinned (no server/browser needed).
// The live audit (tests/a11y-audit.cjs) covers sizes/contrast; this file
// pins the markup contract: live regions only where they announce once,
// every dialog named, no invalid roles, print sheet wiring.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");
const html = read("src/web/panel.html");
const panelJs = read("src/web/panel.js");
const uiKitJs = read("src/web/ui-kit.js");
const panelCss = read("src/web/panel.css");

const tagOf = (id) => {
  const match = html.match(new RegExp(`<[^>]*\\bid="${id}"[^>]*>`));
  assert.ok(match, `#${id} exists`);
  return match[0];
};

// 1-2. Per-second values are readable in browse mode, never live.
assert.doesNotMatch(tagOf("timelinePacing"), /aria-live/);
assert.match(tagOf("timerDisplay"), /aria-live="off"/);
assert.match(tagOf("pacingLive"), /role="status"/);
assert.match(panelJs, /function announcePacingBand\(band\)/);
assert.match(panelJs, /band === pacingBandAnnounced/); // band changes only

// 3. Every dialog has an accessible name; alertdialogs are described.
const dialogs = [...html.matchAll(/<dialog\b[^>]*>/g)].map((m) => m[0]);
assert.ok(dialogs.length >= 12, "dialogs present");
for (const dialog of dialogs) {
  const labelledby = dialog.match(/aria-labelledby="([^"]+)"/);
  assert.ok(labelledby, `dialog named: ${dialog.slice(0, 80)}`);
  assert.match(html, new RegExp(`<h2[^>]*\\bid="${labelledby[1]}"`),
    `label target is the h2: ${labelledby[1]}`);
  if (/role="alertdialog"/.test(dialog)) {
    const describedby = dialog.match(/aria-describedby="([^"]+)"/);
    assert.ok(describedby, `alertdialog described: ${dialog.slice(0, 80)}`);
    assert.match(html, new RegExp(`\\bid="${describedby[1]}"`));
  }
}
// Initial focus: first field or title, never the close X.
assert.doesNotMatch(panelJs, /querySelector\("\.modal-close/);
assert.match(panelJs, /title\.setAttribute\("tabindex", "-1"\)/);

// 4. Timeline segments: no button-as-listitem, current step kept.
assert.doesNotMatch(panelJs, /setAttribute\("role", "listitem"\)/);
assert.doesNotMatch(tagOf("timelineTrack"), /role="list"/);
assert.match(panelJs, /aria-current", "step"/);

// 5. Song radiogroup: roving tabindex + arrows + focus restored.
assert.match(panelJs, /button\.tabIndex = selected/);
assert.match(panelJs, /weekendSongList\?\.addEventListener\("keydown"/);
assert.match(panelJs, /hadFocusInList/);

// 6. Live regions: containers/buttons are not live; toast role only;
// progressbar decorative; dead priority indicator gone; AO VIVO status.
for (const id of ["priorityHud", "toastRegion", "connectionStatus",
  "onAirRibbon", "onAirPreview", "multiviewStatus", "programDialogPreview",
  "commandPaletteResults", "preflightList", "weekendSongSelection"]) {
  assert.doesNotMatch(tagOf(id), /aria-live/, `#${id} not live`);
}
// Visual VIVO mirror above dialogs: present, aria-hidden, not live;
// SR hears transitions only via #onAirLive, never the initial state.
assert.match(tagOf("priorityLiveIndicator"), /aria-hidden="true"/);
assert.doesNotMatch(tagOf("priorityLiveIndicator"), /aria-live|role="status"/);
assert.match(panelJs, /onAirAnnounced === null/); // silent baseline
assert.match(panelJs, /pacingBandPending/); // ~10 s band hysteresis
assert.match(panelJs, /10000/);
assert.match(tagOf("liveIndicator"), /aria-hidden="true"/);
assert.match(tagOf("onAirLive"), /role="status"/);
assert.match(panelJs, /toast\.setAttribute\("role", tone === "error" \? "alert" : "status"\)/);
assert.doesNotMatch(panelJs, /progress\.setAttribute\("role", "progressbar"\)/);
assert.match(panelJs, /progress\.setAttribute\("aria-hidden", "true"\)/);

// 7. Palette: activedescendant + separate count, expanded dynamic.
assert.match(panelJs, /aria-activedescendant/);
assert.match(tagOf("commandPaletteCount"), /role="status"/);
assert.match(panelJs, /commandPaletteInput\?\.setAttribute\("aria-expanded"/);
assert.match(tagOf("commandPaletteInput"), /aria-expanded="false"/);

// 8. Congregation status, LT switches, handles, skip link, rail, popover.
assert.match(tagOf("congregationStatus"), /role="status"/);
for (let i = 0; i < 4; i++) {
  assert.match(tagOf(`showDescription${i}`),
    new RegExp(`aria-label="Mostrar descrição da LT ${i + 1}"`));
}
assert.match(panelJs, /reorderSectionNamed/);
assert.match(panelJs, /resizeSectionNamed/);
assert.match(panelJs, /aria-describedby", "sectionHandleHint"/);
assert.match(html, /class="skip-link" id="skipLink" href="#operationHeading" data-i18n="skipToSections">Ir para o ritmo da reunião</);
assert.match(panelJs, /checkVisibility/); // dialog focus skips hidden fields
assert.match(panelCss, /\.skip-link:focus-visible/);
assert.match(panelJs, /focusHeading: event\.detail === 0/);
assert.match(html, /data-ui-popover data-ui-info/);
assert.match(uiKitJs, /data-ui-info/);
assert.match(uiKitJs, /this\.info \? "group" : "dialog"/);

// Print/export wiring.
assert.match(html, /<section id="printSheet"/);
for (const id of ["printReport", "exportReport", "printChecklist", "exportChecklist"]) {
  assert.ok(tagOf(id), `#${id} button`);
  assert.match(panelJs, new RegExp(`getElementById\\("${id}"\\)`));
}
assert.match(panelJs, /window\.addEventListener\("beforeprint"/);
assert.match(panelJs, /async function freshPreflightReport\(\)/);
assert.match(panelJs, /new Blob\(\[.*text\/plain/s);
assert.match(panelJs, /\["printReport", uiText\("commandPrintReport"/);
assert.match(panelJs, /\["exportReport", uiText\("commandExportReport"/);
// Print sheet is populated via textContent, never innerHTML.
const sheetFn = panelJs.slice(panelJs.indexOf("function buildPrintSheet"),
  panelJs.indexOf("async function printMeetingReport"));
assert.doesNotMatch(sheetFn, /innerHTML/);
assert.match(sheetFn, /textContent/);
assert.match(panelCss, /@media print/);
assert.match(panelCss, /@page \{ size: A4/);
assert.match(panelCss, /body\.print-has-sheet > \*:not\(#printSheet\) \{ display: none !important; \}/);
assert.doesNotMatch(tagOf("printSheet"), /aria-hidden/);
assert.match(panelJs, /print-has-sheet/);
assert.match(panelJs, /setReportBusy/); // no double print/export
assert.match(panelJs, /document\.body\.append\(link\)/); // .txt anchor in DOM
assert.match(panelJs, /setTimeout\(\(\) => URL\.revokeObjectURL/);
assert.match(panelCss, /thead \{ display: table-header-group; \}/);
assert.match(panelCss, /color: #111/);

// 9. Pair page (A11Y-01..05, FE-07, SEC-06c) + overlay (A11Y-06/FE-08).
const pair = read("src/web/pair.html");
assert.match(pair, /prefers-color-scheme:dark[^}]*--wine:#e2a49d/);
assert.match(pair, /setAttribute\("role", isError \? "alert" : "status"\)/);
assert.doesNotMatch(pair, /location\.reload/);
assert.match(pair, /history\.replaceState/);
assert.match(pair, /:focus-visible/);
assert.match(pair, /min-height:44px/);
assert.match(pair, /autocomplete="off"/);
assert.match(pair, /T\.network/); // mapped network error, never raw e.message
assert.doesNotMatch(pair, /e\.message/);
const overlay = read("src/web/overlay.html");
assert.doesNotMatch(overlay, /aria-live/);
for (const key of ["overlayCoverAlt", "overlayPartAlt", "overlayMediaAlt"]) {
  assert.match(overlay, new RegExp(`data-i18n-attr="alt:${key}"`));
}
// FE-05: SW cache versioned, pair/token URLs never cached.
const sw = read("src/web/sw.js");
assert.match(sw, /meetingpanel-shell-v\d+\.\d+\.\d+/);
assert.doesNotMatch(sw, /"\/pair\.html"/);
assert.match(sw, /url\.search\.includes\("token="\)/);

// 10. Remote: mini-stage timer is not a live region; operate-session
// expiry warns once 15 min ahead (polite toast); wake lock optional.
const remote = read("src/web/remote.html");
const miniStage = remote.match(/<[^>]*\bid="miniStage"[^>]*>/)[0];
assert.doesNotMatch(miniStage, /aria-live/, "#miniStage not live");
assert.match(remote, /navigator\.wakeLock\?\.request\("screen"\)/);
assert.match(remote, /addEventListener\("pointerdown"[\s\S]*?once: true/);
assert.match(remote, /visibilitychange[\s\S]*?acquireWakeLock\(\)/);
assert.match(remote, /sessionWarnedFor === expiresAtMs/); // warn once
assert.match(remote, /\{ info: true, duration: 12000 \}/); // role=status
assert.match(remote, /Your operate permission expires in/);
const expiryFn = remote.match(/function sessionExpiryMs[\s\S]*?\n}/)[0];
const delayFn = remote.match(/function sessionWarningDelayMs[\s\S]*?\n}/)[0];
const { sessionExpiryMs, sessionWarningDelayMs } =
  new Function(expiryFn + delayFn + "return { sessionExpiryMs, sessionWarningDelayMs };")();
assert.equal(sessionExpiryMs(1_800_000_000), 1_800_000_000_000); // server: seconds
assert.equal(sessionExpiryMs(1_800_000_000_000), 1_800_000_000_000); // tolerated: ms
assert.equal(sessionExpiryMs(null), 0);
const now = 1_800_000_000_000;
assert.equal(sessionWarningDelayMs(now + 60 * 60000, now), 45 * 60000);
assert.equal(sessionWarningDelayMs(now + 15 * 60000, now), 0);
assert.equal(sessionWarningDelayMs(now + 5 * 60000, now), 0); // already inside: warn now
assert.equal(sessionWarningDelayMs(now - 1, now), -1); // expired: no warning
assert.equal(sessionWarningDelayMs(0, now), -1);

console.log("a11y-static: ok");
