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

console.log("I18n catalog checks passed.");
