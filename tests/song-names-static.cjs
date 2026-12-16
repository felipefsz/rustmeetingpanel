"use strict";

// Song naming + opening-song dedupe (no server): extracts the pure
// helpers from panel.js / media-panel.js.
//  - Standard name everywhere: "Cântico 22. Que venha o reino de Deus!".
//  - Midweek opening song listed once (openingSong repeats as songs[0]);
//    weekend Watchtower repeats stay.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");

const read = (rel) => fs.readFileSync(path.resolve(__dirname, "..", rel), "utf8");

function extract(source, name) {
  const start = source.indexOf(`function ${name}(`);
  assert(start >= 0, `function ${name} not found`);
  let depth = 0;
  for (let i = source.indexOf("{", start); i < source.length; i++) {
    if (source[i] === "{") depth++;
    else if (source[i] === "}" && --depth === 0) return source.slice(start, i + 1);
  }
  throw new Error(`unterminated ${name}`);
}

const panelJs = read("src/web/panel.js");
const mediaJs = read("src/web/media-panel.js");
const context = { console, uiText: (key, fallback) => fallback };
vm.createContext(context);
vm.runInContext(extract(panelJs, "songDisplayTitle"), context);
vm.runInContext(extract(mediaJs, "songNumberOfMedia"), context);
vm.runInContext(extract(mediaJs, "standardSongTitle"), context);
vm.runInContext(extract(mediaJs, "withStandardSongTitle"), context);

const expected = "Cântico 22. Que venha o reino de Deus!";
for (const title of [
  "22. Que venha o reino de Deus!",
  "Que venha o reino de Deus!",
  "Cântico 22. Que venha o reino de Deus!",
  "Cantico 22 - Que venha o reino de Deus!",
]) {
  assert.equal(context.songDisplayTitle({ number: 22, title }), expected, title);
  assert.equal(context.standardSongTitle({ number: 22, title }), expected, title);
}
assert.equal(context.songDisplayTitle({ number: 22, title: "Cântico 22" }), "Cântico 22");
assert.equal(context.songDisplayTitle({ number: 22, title: "" }), "Cântico 22");
// Library rows without a number field: number comes from id/sourceId.
assert.equal(context.songNumberOfMedia({ sourceId: "song:1:153", title: "Cântico 153" }), 153);
assert.equal(
  context.withStandardSongTitle({ role: "song", sourceId: "song:0:22", title: "22. Que venha o reino de Deus!" }).title,
  expected);
// Non-song media keeps its title untouched.
assert.equal(context.withStandardSongTitle({ title: "Vídeo 22. Exemplo" }).title, "Vídeo 22. Exemplo");

// Timeline fallback list: opening song once on midweek, repeats kept
// on the weekend.
function timelineSongs(meeting) {
  const ctx = { console, uiText: (key, fallback) => fallback, state: { meeting }, weekendSongCatalog: [] };
  vm.createContext(ctx);
  vm.runInContext(extract(panelJs, "timelineSongItems"), ctx);
  return ctx.timelineSongItems();
}
const midweek = timelineSongs({
  type: "midweek",
  openingSong: { number: 22, occurrence: 0, title: "22. Que venha o reino de Deus!", sourceOrder: -100 },
  songs: [
    { number: 22, occurrence: 1, title: "Cântico 22", sourceOrder: 10 },
    { number: 153, occurrence: 2, title: "Cântico 153", sourceOrder: 9000 },
  ],
  mediaLibrary: [
    { id: "official-song:0:22", sourceId: "song:0:22", role: "song", occurrence: 0, title: "Cântico 22", sourceOrder: -100 },
    { id: "official-song:1:22", sourceId: "song:1:22", role: "song", occurrence: 1, title: "Cântico 22", sourceOrder: 10 },
  ],
});
assert.equal(midweek.map((song) => `${song.occurrence}:${song.number}`).join(","), "0:22,2:153");

const weekend = timelineSongs({
  type: "weekend",
  openingSong: { number: 10, occurrence: 0, title: "Cântico 10", sourceOrder: -100 },
  watchtower: { songs: [
    { number: 10, occurrence: 1, title: "Cântico 10", sourceOrder: 1000 },
    { number: 20, occurrence: 2, title: "Cântico 20", sourceOrder: 2000 },
  ] },
  mediaLibrary: [],
});
assert.equal(weekend.map((song) => `${song.occurrence}:${song.number}`).join(","), "0:10,1:10,2:20");

console.log("song-names-static: ok");
