"use strict";

// Post-meeting report + pre-meeting checklist (no server needed).
// The report builder is extracted from panel.js and run against the real
// PT/EN catalogs with a simulated meeting of known times — the same numbers
// as timeline::tests::simulated_meeting_report_numbers (planned 3630s,
// actual 3735s, +105s over). Checklist numbers are covered in Rust
// (preflight::tests); here we pin the panel wiring (badge/summary refresh).
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");
const panelJs = read("src/web/panel.js");
const catalogs = {
  pt: JSON.parse(read("src/web/i18n/pt-BR.json")).keys,
  en: JSON.parse(read("src/web/i18n/en-US.json")).keys
};

function extractFunction(source, name) {
  let start = source.indexOf(`function ${name}(`);
  assert.ok(start >= 0, `${name} exists in panel.js`);
  if (source.slice(start - 6, start) === "async ") start -= 6;
  let depth = 0;
  // Body brace, not a default-parameter {} in the signature.
  for (let i = source.indexOf(") {", start) + 2; i < source.length; i++) {
    if (source[i] === "{") depth++;
    else if (source[i] === "}" && --depth === 0) return source.slice(start, i + 1);
  }
  throw new Error(`unbalanced ${name}`);
}

function loadReport(locale) {
  const keys = catalogs[locale];
  const uiText = (key, fallback) => keys[key] || fallback;
  const uiTextFormat = (key, fallback, values) =>
    Object.entries(values).reduce((t, [n, v]) => t.replaceAll(`{${n}}`, String(v)), uiText(key, fallback));
  return new Function("uiText", "uiTextFormat",
    `${extractFunction(panelJs, "buildMeetingReportText")}; return buildMeetingReportText;`)(uiText, uiTextFormat);
}

// Simulated meeting: comments, opening song, 3 parts, 2 songs.
const schedule = [
  { id: "official-song:0:49", title: "Cântico 49", durationSeconds: 200, durationKnown: true },
  { id: "opening-comments", title: "Comentários iniciais", durationSeconds: 60, durationKnown: true },
  { id: "p1", title: "1. Tesouros", durationSeconds: 600, durationKnown: true },
  { id: "p2", title: "2. Joias", durationSeconds: 600, durationKnown: true },
  { id: "p3", title: "Estudo", durationSeconds: 1800, durationKnown: true },
  { id: "official-song:1:153", title: "Cântico 153", durationSeconds: 180, durationKnown: true },
  { id: "official-song:2:133", title: "Cântico 133", durationSeconds: 190, durationKnown: true }
];
const actualSecondsByItemId = {
  "opening-comments": 70, "official-song:0:49": 195, p1: 660, p2: 540,
  p3: 1890, "official-song:1:153": 180, "official-song:2:133": 200
};
const full = {
  schedule, actualSecondsByItemId,
  completedItemIds: Object.keys(actualSecondsByItemId),
  completedSeconds: 3630, actualCompletedSeconds: 3735
};

const pt = loadReport("pt")(full, "8–14 de dezembro");
assert.equal(pt, [
  "Relatório da reunião — 8–14 de dezembro",
  "Partes concluídas: 7 de 7",
  "Planejado (total): 60:30",
  "Planejado (concluído): 60:30",
  "Tempo real (concluído): 62:15",
  "Diferença (concluído): +1:45 (acima do planejado)",
  "- Cântico 49: planejado 3:20 · real 3:15 · -0:05 ✓",
  "- Comentários iniciais: planejado 1:00 · real 1:10 · +0:10 ✓",
  "- 1. Tesouros: planejado 10:00 · real 11:00 · +1:00 ✓",
  "- 2. Joias: planejado 10:00 · real 9:00 · -1:00 ✓",
  "- Estudo: planejado 30:00 · real 31:30 · +1:30 ✓",
  "- Cântico 153: planejado 3:00 · real 3:00 · 0:00 ✓",
  "- Cântico 133: planejado 3:10 · real 3:20 · +0:10 ✓"
].join("\n"));

const en = loadReport("en")(full, "December 8–14");
assert.match(en, /^Meeting report — December 8–14\nParts completed: 7 of 7\nPlanned \(total\): 60:30\nPlanned \(completed\): 60:30\nActual time \(completed\): 62:15\nDifference \(completed\): \+1:45 \(over plan\)/);
assert.match(en, /- Estudo: planned 30:00 · actual 31:30 · \+1:30 ✓/);
assert.doesNotMatch(en, /[Pp]lanejado|concluíd/);

// Partial meeting: delta compares actual vs planned of completed only.
const partial = loadReport("pt")({
  schedule,
  completedItemIds: ["opening-comments", "official-song:0:49"],
  actualSecondsByItemId: { "opening-comments": 70, "official-song:0:49": 195 },
  actualCompletedSeconds: 265
}, "");
assert.match(partial, /Partes concluídas: 2 de 7/);
assert.match(partial, /Planejado \(concluído\): 4:20\nTempo real \(concluído\): 4:25\nDiferença \(concluído\): \+0:05/);
assert.match(partial, /- 1\. Tesouros: planejado 10:00$/m); // not done: no real, no check

// Empty states: no meeting / no parts -> "" (handler notifies, copies nothing).
assert.equal(loadReport("pt")(undefined, ""), "");
assert.equal(loadReport("pt")({ schedule: [] }, ""), "");
assert.match(panelJs, /if \(!text\) \{\s*\n\s*notify\(uiText\("reportEmpty"/);

// Stale completed ids from an older week never inflate done past the total.
const stale = loadReport("pt")({ ...full, completedItemIds: [...full.completedItemIds, "old-part", "p1"] }, "");
assert.match(stale, /Partes concluídas: 7 de 7/);

// Legacy session (no per-item actuals): aggregate still reported, no fake per-part real.
const legacy = loadReport("pt")({
  schedule, completedItemIds: ["p1"], actualCompletedSeconds: 660
}, "");
assert.match(legacy, /Tempo real \(concluído\): 11:00/);
assert.match(legacy, /- 1\. Tesouros: planejado 10:00 ✓/);

// Unknown duration: shown as —, no invented overrun. Header: the item
// stays in the real total but leaves planned/delta, with the note.
const unknown = loadReport("pt")({
  schedule: [{ id: "s", title: "Cântico", durationSeconds: 0, durationKnown: false }],
  completedItemIds: ["s"], actualSecondsByItemId: { s: 200 }, actualCompletedSeconds: 200
}, "");
assert.match(unknown, /Planejado \(total\): 0:00 \(sem 1 item sem duração planejada\)/);
assert.match(unknown, /Planejado \(concluído\): 0:00 \(sem 1 item sem duração planejada\)/);
assert.match(unknown, /Tempo real \(concluído\): 3:20/);
assert.doesNotMatch(unknown, /Diferença/); // nothing comparable: no fake delta
assert.match(unknown, /- Cântico: planejado — · real 3:20 ✓/);

// Mixed: delta compares known completed only (660 vs 600 = +1:00, not
// the +4:20 the unknown song's real time would fake against 0 planned);
// planned total notes both unknown items, delta notes the completed one.
const mixedSchedule = [
  { id: "p1", title: "1. Tesouros", durationSeconds: 600, durationKnown: true },
  { id: "s1", title: "Cântico 49", durationSeconds: 0, durationKnown: false },
  { id: "s2", title: "Cântico 133", durationSeconds: 0, durationKnown: false }
];
const mixed = {
  schedule: mixedSchedule, completedItemIds: ["p1", "s1"],
  actualSecondsByItemId: { p1: 660, s1: 200 }, actualCompletedSeconds: 860
};
const mixedPt = loadReport("pt")(mixed, "");
assert.match(mixedPt, /Planejado \(total\): 10:00 \(sem 2 itens sem duração planejada\)/);
assert.match(mixedPt, /Planejado \(concluído\): 10:00\nTempo real \(concluído\): 14:20/);
assert.match(mixedPt, /Diferença \(concluído\): \+1:00 \(acima do planejado; sem 1 item sem duração planejada\)/);
const mixedEn = loadReport("en")(mixed, "");
assert.match(mixedEn, /Planned \(total\): 10:00 \(excluding 2 items with no planned duration\)/);
assert.match(mixedEn, /Actual time \(completed\): 14:20/);
assert.match(mixedEn, /Difference \(completed\): \+1:00 \(over plan; excluding 1 item with no planned duration\)/);

// Legacy aggregate + unknown completed: delta cannot split the unknown
// item out, so it is omitted and the planned-completed line notes it.
const legacyUnknown = loadReport("pt")({
  schedule: mixedSchedule, completedItemIds: ["p1", "s1"], actualCompletedSeconds: 860
}, "");
assert.match(legacyUnknown, /Planejado \(concluído\): 10:00 \(sem 1 item sem duração planejada\)/);
assert.doesNotMatch(legacyUnknown, /Diferença/);

// Clipboard: async API, then legacy fallback, then honest failure.
(async () => {
  const loadCopy = (navigator, document) => new Function("navigator", "document",
    `${extractFunction(panelJs, "copyTextWithFallback")}; return copyTextWithFallback;`)(navigator, document);
  let written = "";
  assert.equal(await loadCopy({ clipboard: { writeText: async (t) => { written = t; } } }, {})(pt), true);
  assert.equal(written, pt);
  const fakeDoc = (execResult) => ({
    body: { append() {} },
    createElement: () => ({ style: {}, setAttribute() {}, select() {}, remove() {} }),
    execCommand: () => execResult
  });
  // Insecure context (LAN http): navigator.clipboard is undefined.
  assert.equal(await loadCopy({}, fakeDoc(true))("x"), true);
  // Clipboard denied: falls back instead of throwing.
  assert.equal(await loadCopy(
    { clipboard: { writeText: async () => { throw new Error("denied"); } } }, fakeDoc(true))("x"), true);
  assert.equal(await loadCopy({}, fakeDoc(false))("x"), false);

  // Checklist wiring: dialog render refreshes badge + summary (not boot-only),
  // empty and all-ready states have their own text.
  assert.match(panelJs, /function renderPreflightReport\(report\) \{[\s\S]*?updatePreflightBadge\(report\);/);
  assert.match(panelJs, /preflightAllReady/);
  assert.match(panelJs, /preflightUnavailable/);
  // OBS/overlay checks carry labelKey/detailKey: EN renders translated,
  // and the audio-owner chip reads the published owner.
  assert.match(panelJs, /entry\.labelKey/);
  assert.match(panelJs, /entry\.detailKey/);
  assert.match(panelJs, /audioOwnerChip/);
  for (const key of ["checkObs", "checkObsDisabled", "checkObsConnected", "checkObsDisconnected",
                     "checkOverlay", "checkOverlayConnected", "checkOverlayAbsent", "checkOverlayDuplicate",
                     "audioOwnerOverlay", "audioOwnerOverlayCount", "audioOwnerPanel"]) {
    assert.ok(catalogs.pt[key] && catalogs.en[key], `catalog key ${key}`);
  }
  // Checklist EN completo: todo check/item do servidor traz
  // labelKey/detailKey; diálogo, impressão e .txt usam os mesmos
  // helpers, então nenhum caminho vaza o PT do fallback.
  assert.match(panelJs, /function preflightEntryLabel\(entry\)/);
  assert.match(panelJs, /function preflightEntryDetail\(entry\)/);
  // (contagens incluem a definição do helper)
  assert.equal((panelJs.match(/preflightEntryLabel\(entry\)/g) || []).length, 3,
    "export .txt e folha de impressão usam o helper de label");
  assert.equal((panelJs.match(/preflightEntryDetail\(entry\)/g) || []).length, 4,
    "itens do diálogo, export .txt e impressão usam o helper de detalhe");
  const checklistKeys = [
    "checkMeeting", "checkMeetingReady", "checkMeetingNoParts", "checkMeetingNone",
    "checkMedia", "checkMediaNone", "checkMediaMissing", "checkMediaAvailable",
    "checkSource", "checkSourceCached", "checkSourceOnline", "checkSourceOffline",
    "checkSourceUnknown", "checkSpeakers", "checkSpeakersCount", "checkSpeakersNone",
    "checkServer", "checkServerDetail", "checkNetwork", "checkNetworkOff",
    "checkNetworkRestart", "checkNetworkNoAddress", "checkNetworkNoPhone",
    "checkNetworkPhoneSeen", "checkNetworkPhoneAbsent", "checkNetworkAltHotspot",
    "checkNetworkAltUsb", "checkNetworkAltRouter", "checkItemUnavailable",
    "checkItemLocal", "checkItemOnlineOnly", "closeChecklist"
  ];
  for (const key of checklistKeys) {
    assert.ok(catalogs.pt[key] && catalogs.en[key], `catalog key ${key}`);
  }
  const loadChecklistText = (locale) => {
    const keys = catalogs[locale];
    const uiText = (key, fallback) => keys[key] || fallback;
    const uiTextFormat = (key, fallback, values) =>
      Object.entries(values).reduce((t, [n, v]) => t.replaceAll(`{${n}}`, String(v)), uiText(key, fallback));
    const formatTimestamp = (value) => value;
    return new Function("uiText", "uiTextFormat", "formatTimestamp",
      ["preflightEntryLabel", "preflightEntryDetail", "preflightStatusLabel", "buildChecklistText"]
        .map((name) => extractFunction(panelJs, name)).join("\n")
      + "; return buildChecklistText;")(uiText, uiTextFormat, formatTimestamp);
  };
  const report = {
    checks: [
      { id: "meeting", status: "ok", label: "Dados da reunião", labelKey: "checkMeeting",
        detail: "Semana 51/2026 pronta", detailKey: "checkMeetingReady",
        detailParams: { week: "51", year: "2026" } },
      { id: "network", status: "warning", label: "Rede e celular (remote)", labelKey: "checkNetwork",
        detail: "Nenhum celular pareado ainda.", detailKey: "checkNetworkNoPhone", detailParams: { minutes: 0 } },
      { id: "server", status: "ok", label: "Servidor local", labelKey: "checkServer",
        detail: "Painel e API disponíveis", detailKey: "checkServerDetail" }
    ],
    items: [
      { id: "m1", title: "Song 49", status: "ok", detail: "Cópia local pronta", detailKey: "checkItemLocal" },
      { id: "m2", title: "Video", status: "warning", detail: "Só online — sem cópia local", detailKey: "checkItemOnlineOnly" }
    ]
  };
  const checklistEn = loadChecklistText("en")(report);
  assert.match(checklistEn, /- Meeting data: Ready — Week 51\/2026 ready/);
  assert.match(checklistEn, /- Network and phone \(remote\): Attention — No phone paired yet\./);
  assert.match(checklistEn, /- Local server: Ready — Panel and API available/);
  assert.match(checklistEn, /- Song 49: Ready — Local copy ready/);
  assert.match(checklistEn, /- Video: Attention — Online only — no local copy/);
  assert.doesNotMatch(checklistEn, /Dados da reunião|Semana|Servidor|Cópia|celular pareado/,
    "checklist EN sem vazamento de PT");
  const checklistPt = loadChecklistText("pt")(report);
  assert.match(checklistPt, /- Dados da reunião: Pronto — Semana 51\/2026 pronta/);
  assert.match(checklistPt, /- Song 49: Pronto — Cópia local pronta/);
  assert.doesNotMatch(panelJs, /item\(ns\)|item\(s\) to check/);
  const loadPending = (locale) => {
    const keys = catalogs[locale];
    const uiText = (key, fallback) => keys[key] || fallback;
    const uiTextFormat = (key, fallback, values) =>
      Object.entries(values).reduce((t, [n, v]) => t.replaceAll(`{${n}}`, String(v)), uiText(key, fallback));
    return new Function("uiText", "uiTextFormat",
      `${extractFunction(panelJs, "preflightPendingText")}; return preflightPendingText;`)(uiText, uiTextFormat);
  };
  assert.equal(loadPending("pt")(1), "1 item para verificar antes de começar.");
  assert.equal(loadPending("pt")(3), "3 itens para verificar antes de começar.");
  assert.equal(loadPending("en")(1), "1 item to check before starting.");
  assert.equal(loadPending("en")(3), "3 items to check before starting.");

  // mediaTooLarge names the limit when the server message carries one.
  const loadErrorText = (locale) => {
    const keys = catalogs[locale];
    const uiTextFormat = (key, fallback, values) =>
      Object.entries(values).reduce((t, [n, v]) => t.replaceAll(`{${n}}`, String(v)), keys[key] || fallback);
    return new Function("uiTextFormat",
      `${extractFunction(panelJs, "errorDisplayText")}; return errorDisplayText;`)(uiTextFormat);
  };
  assert.equal(loadErrorText("pt")("mediaTooLarge", "A imagem deve ter até 128 MB. Escolha uma imagem menor.", {}),
    "O arquivo é grande demais (limite: 128 MB). Escolha um arquivo menor.");
  assert.equal(loadErrorText("en")("mediaTooLarge", "O vídeo deve ter até 2 GB.", {}),
    "The file is too large (limit: 2 GB). Choose a smaller file.");
  assert.equal(loadErrorText("pt")("mediaTooLarge", "Arquivo excede o limite de tamanho.", {}),
    "O arquivo é grande demais. Escolha um arquivo menor.");

  console.log("report-checklist: ok");
})().catch((error) => { console.error(error); process.exit(1); });
