const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const files = {
  pt: path.join(root, "src", "web", "i18n", "pt-BR.json"),
  en: path.join(root, "src", "web", "i18n", "en-US.json")
};
const catalogs = Object.fromEntries(Object.entries(files).map(([code, file]) => {
  assert(fs.existsSync(file), `Catalog missing: ${code}`);
  return [code, JSON.parse(fs.readFileSync(file, "utf8"))];
}));

for (const section of ["keys"]) {
  const pt = Object.keys(catalogs.pt[section] || {}).sort();
  const en = Object.keys(catalogs.en[section] || {}).sort();
  assert.deepEqual(pt, en, `Catalog section mismatch: ${section}`);
}
for (const code of Object.keys(catalogs)) {
  for (const section of ["keys", "strings"]) {
    for (const [key, value] of Object.entries(catalogs[code][section] || {})) {
      assert.notEqual(String(value).trim(), "", `Empty translation: ${code}/${section}/${key}`);
    }
  }
}
// Every literal key the UI asks for must exist in the catalogs; a missing
// key silently renders the Portuguese fallback in the English UI.
const webDir = path.join(root, "src", "web");
const usedKeys = new Set();
for (const file of fs.readdirSync(webDir)) {
  if (!/\.(js|html)$/.test(file)) continue;
  const source = fs.readFileSync(path.join(webDir, file), "utf8");
  for (const match of source.matchAll(/uiText(?:Format)?\("([A-Za-z0-9]+)"/g)) usedKeys.add(match[1]);
  for (const match of source.matchAll(/data-i18n(?:-attr)?="([^"]+)"/g)) {
    for (const part of match[1].split(",")) {
      const key = part.split(":").at(-1).trim();
      if (/^[A-Za-z0-9]+$/.test(key)) usedKeys.add(key);
    }
  }
}
const missing = [...usedKeys].filter((key) => !(key in catalogs.pt.keys)).sort();
assert.deepEqual(missing, [], `i18n keys used but missing from catalogs: ${missing.join(", ")}`);


// Duplicate keys in a catalog silently shadow each other in JSON.parse
// (mediaDownloadFailed once carried both the single-media and the
// batch message). Scan the raw text per section.
for (const [code, file] of Object.entries(files)) {
  const raw = fs.readFileSync(file, "utf8");
  for (const section of ["keys", "strings"]) {
    const start = raw.indexOf(`"${section}": {`);
    if (start < 0) continue;
    const rest = raw.slice(start);
    const end = rest.indexOf("\n  }");
    const body = end > 0 ? rest.slice(0, end) : rest;
    const seen = new Map();
    for (const match of body.matchAll(/^\s+"((?:[^"\\]|\\.)*)"\s*:/gm)) {
      seen.set(match[1], (seen.get(match[1]) || 0) + 1);
    }
    const duplicates = [...seen].filter(([, count]) => count > 1).map(([key]) => key);
    assert.deepEqual(duplicates, [], `Duplicate i18n keys in ${code}/${section}: ${duplicates.join(", ")}`);
  }
}

// Static PT in panel.html must be translatable: either covered by
// data-i18n / data-i18n-attr or present in the EN strings map (the
// exact-string translator in i18n.js). Anything else leaks PT into EN.
{
  const strings = catalogs.en.strings || {};
  // Proper names that stay in PT in both languages.
  const allowlist = new Set(["Cante de Coração para Jeová — Reuniões"]);
  let html = fs.readFileSync(path.join(webDir, "panel.html"), "utf8")
    .replace(/<script[\s\S]*?<\/script>/g, "")
    .replace(/<style[\s\S]*?<\/style>/g, "");
  const withoutCovered = html.replace(
    /<(\w+)[^>]*\bdata-i18n="[^"]+"[^>]*>[^<]*<\/\1>/g, "");
  const missing = new Set();
  const looksPt = (text) => /[À-ÿ]/.test(text);
  for (const match of withoutCovered.matchAll(/>([^<]+)</g)) {
    const text = match[1].replace(/\s+/g, " ").trim();
    if (text && looksPt(text) && !(text in strings) && !allowlist.has(text)) {
      missing.add(text);
    }
  }
  for (const match of html.matchAll(/<[^>]+>/g)) {
    const tag = match[0];
    const covered = new Set();
    const attrDecl = tag.match(/data-i18n-attr="([^"]+)"/);
    if (attrDecl) {
      for (const part of attrDecl[1].split(",")) covered.add(part.split(":")[0].trim());
    }
    for (const attr of tag.matchAll(/(title|aria-label|placeholder)="([^"]+)"/g)) {
      if (covered.has(attr[1])) continue;
      const text = attr[2].trim();
      if (looksPt(text) && !(text in strings) && !allowlist.has(text)) missing.add(text);
    }
  }
  assert.deepEqual([...missing].sort(), [],
    `panel.html PT without EN translation: ${[...missing].sort().join(" | ")}`);
}

// Dead entries (bloco 42 audit): a catalog key/PT literal that no
// source file mentions can only be reached by dynamic key building,
// which this codebase does not do (no uiText(`...`), no
// getIdentifier-style lookup; t()/translateValue() take literals).
// Catalogs themselves are excluded from the corpus so a value that
// only exists inside the catalog does not keep itself alive.
{
  const corpusFiles = [];
  const walk = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const full = path.join(dir, entry.name);
      if (entry.isDirectory()) walk(full);
      else if (/\.(js|html|rs)$/.test(entry.name)) corpusFiles.push(full);
    }
  };
  walk(path.join(root, "src"));
  const corpus = corpusFiles
    .filter((file) => !file.endsWith(path.join("web", "i18n.js")))
    .map((file) => fs.readFileSync(file, "utf8"))
    .join("\n");
  const deadKeys = Object.keys(catalogs.pt.keys).filter((key) => !corpus.includes(key));
  assert.deepEqual(deadKeys, [], `Dead i18n keys: ${deadKeys.join(", ")}`);
  const deadStrings = Object.keys(catalogs.en.strings || {}).filter((key) => !corpus.includes(key));
  assert.deepEqual(deadStrings, [], `Dead EN strings literals: ${deadStrings.join(" | ")}`);
}

console.log("I18n catalog checks passed.");
