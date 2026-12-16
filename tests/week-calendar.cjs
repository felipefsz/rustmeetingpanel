"use strict";

// Week rollover + calendar badge boundaries (no server): extracts the
// pure date/badge functions from panel.js and runs them under whatever
// TZ the process has (CI/local: try TZ=America/Fortaleza,
// TZ=Pacific/Kiritimati, TZ=America/New_York). Regression anchors:
//  - isoWeekForDate was +1 week for all of years starting Fri/Sat/Sun
//    (2027-01-04 -> 2027-W02) from a noon/midnight mix.
//  - checkWeekRollover used UTC (Sunday 21:00 in UTC-3 rolled the week)
//    and a state.timer.running flag that never exists, so a running or
//    paused timer did not block the rollover.
//  - the badge candidates were overwritten by a priority if/else that
//    ignored the 60-day window and past events.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const panelJs = fs.readFileSync(path.resolve(__dirname, "..", "src", "web", "panel.js"), "utf8");

function extract(name) {
  const start = panelJs.indexOf(`function ${name}(`);
  assert(start >= 0, `function ${name} not found in panel.js`);
  let depth = 0;
  for (let i = panelJs.indexOf("{", start); i < panelJs.length; i++) {
    if (panelJs[i] === "{") depth++;
    else if (panelJs[i] === "}" && --depth === 0) return panelJs.slice(start, i + 1);
  }
  throw new Error(`unterminated ${name}`);
}

const catalogs = {
  "pt-BR": JSON.parse(require("node:fs").readFileSync(
    require("node:path").resolve(__dirname, "..", "src/web/i18n/pt-BR.json"), "utf8")).keys,
  "en-US": JSON.parse(require("node:fs").readFileSync(
    require("node:path").resolve(__dirname, "..", "src/web/i18n/en-US.json"), "utf8")).keys,
};
let locale = "pt-BR";
const context = {
  console,
  state: null,
  calendarNoticeDate: "",
  calendarReloads: 0,
  showCalendarNotice() { context.calendarReloads++; },
  refreshed: [],
  refreshWeek(identity) { context.refreshed.push(identity); },
  interfaceLocale: () => locale,
  uiText: (key, fallback) => catalogs[locale][key] || fallback,
  dateLabel: (iso) => iso,
  lastCalendarData: null,
  uiTextFormat: (key, fallback, values) =>
    Object.entries(values).reduce((t, [k, v]) => t.replaceAll(`{${k}}`, String(v)),
      catalogs[locale][key] || fallback),
};
vm.createContext(context);
for (const name of ["isoWeekForDate", "localIso", "isoWeekMonday", "addDaysIso",
  "isoWeekOf", "checkWeekRollover", "calendarBadgeText", "obsBadgeText",
  "calendarMarks", "specialDatesInWeek"]) {
  vm.runInContext(extract(name), context);
}
const { isoWeekForDate, isoWeekMonday, isoWeekOf, addDaysIso, calendarBadgeText, obsBadgeText, specialDatesInWeek } = context;

// ISO boundaries: Sunday->Monday, 52/53/1, year turn.
const table = [
  ["2022-12-31", 2022, 52], ["2023-01-01", 2022, 52], ["2023-01-02", 2023, 1],
  ["2019-12-29", 2019, 52], ["2019-12-30", 2020, 1],
  ["2020-12-31", 2020, 53], ["2021-01-01", 2020, 53], ["2021-01-04", 2021, 1],
  ["2026-12-20", 2026, 51], ["2026-12-21", 2026, 52], ["2026-12-27", 2026, 52],
  ["2026-12-28", 2026, 53], ["2027-01-01", 2026, 53], ["2027-01-03", 2026, 53],
  ["2027-01-04", 2027, 1], ["2027-12-31", 2027, 52], ["2028-01-03", 2028, 1],
];
for (const [iso, year, week] of table) {
  assert.deepEqual({ ...isoWeekForDate(iso) }, { year, week }, iso);
  assert.equal(isoWeekOf(iso), `${year}-W${String(week).padStart(2, "0")}`, iso);
  const monday = isoWeekMonday(year, week);
  assert.equal(isoWeekOf(monday), isoWeekOf(iso), `monday of ${iso}`);
  assert.equal(new Date(`${monday}T12:00:00`).getDay(), 1, `monday weekday ${monday}`);
}
assert.equal(isoWeekForDate("2026-02-30"), null);
assert.equal(isoWeekForDate(""), null);
assert.equal(isoWeekForDate(null), null);
assert.equal(addDaysIso("2026-12-31", 1), "2027-01-01");
assert.equal(addDaysIso("2027-01-01", -1), "2026-12-31");

// Rollover with an injected local clock.
const RealDate = Date;
function rolloverAt(local, state) {
  context.refreshed = [];
  context.state = state;
  context.Date = class extends RealDate {
    constructor(...args) { super(...(args.length ? args : [local.getTime()])); }
    static now() { return local.getTime(); }
  };
  try { context.checkWeekRollover(); } finally { context.Date = RealDate; }
  return context.refreshed.map((identity) => ({ ...identity })); // vm realm
}
const idle = (year, week) => ({
  meeting: { year, week }, timer: { status: "idle" },
  overlay: { visible: false, video: { playing: false } },
  operation: { timeline: { phase: "idle" } },
});
// Sunday 22:00 local is still the old week (UTC would say Monday).
assert.deepEqual(rolloverAt(new RealDate(2026, 11, 20, 22, 0), idle(2026, 51)), []);
// Monday 00:01 local rolls; year turn 2026-W53 -> 2027-W01.
assert.deepEqual(rolloverAt(new RealDate(2026, 11, 21, 0, 1), idle(2026, 51)),
  [{ year: 2026, week: 52 }]);
assert.deepEqual(rolloverAt(new RealDate(2027, 0, 4, 0, 1), idle(2026, 53)),
  [{ year: 2027, week: 1 }]);
assert.deepEqual(rolloverAt(new RealDate(2027, 0, 3, 23, 59), idle(2026, 53)), []);
// Actually-live states block the roll: running/waiting timer, overlay
// on air, video playing, timeline running/media/waiting.
for (const mutate of [
  (s) => { s.timer.status = "running"; },
  (s) => { s.timer.status = "waiting"; },
  (s) => { s.overlay.visible = true; },
  (s) => { s.overlay.video.playing = true; },
  (s) => { s.operation.timeline.phase = "running"; },
  (s) => { s.operation.timeline.phase = "media"; },
  (s) => { s.operation.timeline.phase = "waiting"; },
]) {
  const state = idle(2026, 51);
  mutate(state);
  assert.deepEqual(rolloverAt(new RealDate(2026, 11, 21, 0, 1), state), [],
    JSON.stringify(state));
}
// Forgotten paused/ready states with nothing on air must NOT block the
// week forever (profile-switch gate stays strict; this is rollover).
for (const mutate of [
  (s) => { s.timer.status = "paused"; },
  (s) => { s.operation.timeline.phase = "paused"; },
  (s) => { s.operation.timeline.phase = "ready"; },
  (s) => { s.timer.status = "paused"; s.operation.timeline.phase = "ready"; },
]) {
  const state = idle(2026, 51);
  mutate(state);
  assert.deepEqual(rolloverAt(new RealDate(2026, 11, 21, 0, 1), state),
    [{ year: 2026, week: 52 }], JSON.stringify(state));
}

// OBS suffix is idempotent across midnight re-runs of the notice.
assert.equal(obsBadgeText("Pronto", true), "Pronto · OBS conectado");
assert.equal(obsBadgeText("Pronto · OBS conectado", true), "Pronto · OBS conectado");
assert.equal(obsBadgeText(obsBadgeText("Pronto", false), false), "Pronto · OBS desconectado");
assert.equal(obsBadgeText("", true), " · OBS conectado");

// Crossing midnight with the panel open reloads badge/daily text once.
context.calendarNoticeDate = "2026-12-20";
context.calendarReloads = 0;
rolloverAt(new RealDate(2026, 11, 20, 23, 59), idle(2026, 51));
assert.equal(context.calendarReloads, 0);
rolloverAt(new RealDate(2026, 11, 21, 0, 1), idle(2026, 52));
assert.equal(context.calendarReloads, 1);
context.calendarNoticeDate = "";

// Badge: same week priority Memorial > convention > assembly > visit.
const today = "2026-12-14"; // Monday, 2026-W51
const sameWeek = {
  memorialDate: "2026-12-17", memorialDays: 3,
  events: [
    { kind: "assembly", date: "2026-12-19", label: "CE-021A" },
    { kind: "convention", date: "2026-12-18", endDate: "2026-12-20", label: "Congresso" },
  ],
};
// Year is consistent: Memorial carries it, convention range puts it
// once at the end, visit names the week's Monday instead of "51/2026".
assert.match(calendarBadgeText(sameWeek, "2026-W51", today),
  /^Celebração · .* de 2026 · sem reunião$/);
const convention = calendarBadgeText({ ...sameWeek, memorialDate: "", memorialDays: null },
  "2026-W51", today);
assert.match(convention, /^Congresso · .* → .* de 2026 · sem reunião local$/);
assert.equal((convention.match(/2026/g) || []).length, 1, convention);
assert.match(calendarBadgeText({ events: [sameWeek.events[0]] }, "2026-W51", today),
  /^Assembleia CE-021A /);
assert.equal(calendarBadgeText({ events: [] }, "2026-W51", today),
  "Visita do viajante · semana de 14 de dez.");
assert.equal(calendarBadgeText({ events: [] }, "2027-W03", today),
  "Visita do viajante · semana de 18 de jan."); // Monday of 2027-W03
locale = "en-US";
assert.equal(calendarBadgeText({ events: [] }, "2027-W03", today),
  "Circuit overseer visit · week of Jan 18");
assert.match(calendarBadgeText(sameWeek, "2026-W51", today),
  /^Memorial · .*2026 · no meeting$/);
const conventionEn = calendarBadgeText({ ...sameWeek, memorialDate: "", memorialDays: null },
  "2026-W51", today);
assert.equal((conventionEn.match(/2026/g) || []).length, 1, conventionEn);
locale = "pt-BR";
assert.match(calendarBadgeText(
  { events: [{ kind: "circuit", date: "2026-12-19", label: "Circuito CE-021" }] },
  "2026-W51", today), /^Visita do viajante/); // visit > other circuit
// Nearest week beats priority: assembly next week vs Memorial in 5 weeks.
assert.match(calendarBadgeText({
  memorialDate: "2027-01-21", memorialDays: 38,
  events: [{ kind: "assembly", date: "2026-12-26", label: "CE-021B" }],
}, "", today), /^Assembleia CE-021B /);
// Ongoing convention (started Friday, today Saturday) still badges.
assert.match(calendarBadgeText({
  events: [{ kind: "convention", date: "2026-12-18", endDate: "2026-12-20" }],
}, "", "2026-12-19"), /^Congresso /);
// Past, beyond 60 days, phantom visit week and garbage stay hidden.
assert.equal(calendarBadgeText({
  memorialDate: "2026-12-13", memorialDays: -1,
  events: [{ kind: "assembly", date: "2026-12-12", label: "CE-021A" },
    { kind: "convention", date: "2027-03-01", endDate: "2027-03-03" },
    { kind: "assembly", date: "lixo", label: "CE-021A" }],
}, "2027-W53", today), "");
assert.equal(calendarBadgeText({ memorialDate: "2027-02-20", memorialDays: 68, events: [] },
  "", today), "");
assert.equal(calendarBadgeText(null, "", today), "");

// Special-week gate data: hub assembly (with theme) + manual visit in
// the target week only; neighbouring weeks stay clean.
const hubCalendar = {
  memorialDate: "2027-03-22",
  events: [{ kind: "assembly", date: "2027-02-06", endDate: "2027-02-06", label: "CE-021 A" }],
  specialDates: [
    { kind: "assembly", date: "2027-02-06", endDate: "2027-02-06", label: "CE-021 A",
      theme: "Tema", scripture: "Sal. 1:1", venue: "Local", source: "hub" },
    { kind: "memorial", date: "2027-03-22", endDate: "2027-03-22", source: "hub" },
  ],
};
const assemblyWeek = specialDatesInWeek({ year: 2027, week: 5 }, hubCalendar, { circuitVisitWeek: "2027-W05" });
// Visit week is a normal meeting week: marked on the calendar, but it
// never joins the "sem reunião local" gate/warning.
assert.deepEqual([...assemblyWeek.map(m => m.kind)], ["assembly"]);
assert.match(assemblyWeek[0].label, /Tema · Sal\. 1:1 · Local/);
assert.equal(specialDatesInWeek({ year: 2027, week: 6 }, hubCalendar, {}).length, 0);
assert.equal(specialDatesInWeek({ year: 2027, week: 12 }, hubCalendar, {})[0].kind, "memorial");
assert.equal(specialDatesInWeek(null, hubCalendar, {}).length, 0);
// Visit-only and circuit-only weeks load without confirmation.
assert.equal(specialDatesInWeek({ year: 2027, week: 6 }, { events: [] },
  { circuitVisitWeek: "2027-W06" }).length, 0);
assert.equal(specialDatesInWeek({ year: 2027, week: 5 },
  { events: [{ kind: "circuit", date: "2027-02-06", label: "Circuito CE-021" }] }, {}).length, 0);
// ...while the visit mark itself stays on the calendar.
const { calendarMarks } = context;
assert.deepEqual([...calendarMarks({ events: [] }, { circuitVisitWeek: "2099-W02" })
  .map(m => m.kind)], ["visit"]);
// Past manual dates are dropped client-side too (the server already
// drops them from /api/calendar; settings must not revive them).
assert.equal(calendarMarks(null, {
  memorialDate: "2020-04-07", conventionDate: "2020-07-03",
  assemblyDate: "2020-09-05", circuitVisitWeek: "2020-W02",
}).length, 0);
assert.deepEqual([...calendarMarks(null, {
  memorialDate: "2099-04-07", conventionDate: "2099-07-03",
  assemblyDate: "2099-09-05", circuitVisitWeek: "2099-W02",
}).map(m => m.kind)].sort(), ["assembly", "convention", "memorial", "visit"]);

console.log(`week-calendar checks passed (TZ=${process.env.TZ || "local"})`);
