"use strict";
/* Integrity manifest for tests/visual-baselines/*.png.
 * The PNG baselines are binary: the Muse GitHub integration only pushes
 * text/UTF-8, so new/updated PNGs reach the repo via Andrey's own commit
 * or a CI artifact (see docs/SOAK-AND-VISUAL-CI.md). This manifest is
 * plain text, travels in any push, and lets CI prove the committed PNGs
 * are exactly the set that was generated — no partial/corrupted upload,
 * no baseline silently missing or extra. It does NOT replace pixel
 * comparison: a hash cannot tell a 0.05% font shift from a real break.
 *   node tests/visual-manifest.cjs           regenerate manifest.json
 *   node tests/visual-manifest.cjs --check   verify (exit 1 on drift) */
const crypto = require("node:crypto");
const fs = require("node:fs");
const path = require("node:path");

const baselineDir = path.join(__dirname, "visual-baselines");
const manifestPath = path.join(baselineDir, "manifest.json");

function entries() {
  return fs.readdirSync(baselineDir)
    .filter((name) => name.endsWith(".png") && !name.endsWith(".actual.png"))
    .sort()
    .map((name) => {
      const data = fs.readFileSync(path.join(baselineDir, name));
      // PNG IHDR: width/height are big-endian u32 at bytes 16..24.
      const width = data.readUInt32BE(16);
      const height = data.readUInt32BE(20);
      return {
        name,
        width,
        height,
        bytes: data.length,
        sha256: crypto.createHash("sha256").update(data).digest("hex"),
      };
    });
}

function writeManifest() {
  const manifest = { version: 1, baselines: entries() };
  fs.writeFileSync(manifestPath, JSON.stringify(manifest, null, 2) + "\n");
  return manifest;
}

function checkManifest() {
  if (!fs.existsSync(manifestPath)) {
    return [`manifest.json missing (run: node tests/visual-manifest.cjs)`];
  }
  const expected = JSON.parse(fs.readFileSync(manifestPath, "utf8")).baselines || [];
  const actual = entries();
  const problems = [];
  const byName = new Map(actual.map((e) => [e.name, e]));
  for (const want of expected) {
    const got = byName.get(want.name);
    if (!got) problems.push(`${want.name}: missing on disk`);
    else if (got.sha256 !== want.sha256) {
      problems.push(`${want.name}: sha256 drift (manifest ${want.sha256.slice(0, 12)}… disk ${got.sha256.slice(0, 12)}…)`);
    }
    byName.delete(want.name);
  }
  for (const extra of byName.keys()) problems.push(`${extra}: on disk but not in manifest`);
  return problems;
}

if (require.main === module) {
  if (process.argv.includes("--check")) {
    const problems = checkManifest();
    if (problems.length) {
      for (const problem of problems) console.log(`VISUAL MANIFEST FAIL ${problem}`);
      console.log("Regenerate after an intentional baseline update: UPDATE_BASELINE=1 npm run test:visual");
      process.exit(1);
    }
    console.log(`VISUAL MANIFEST OK (${entries().length} baselines)`);
  } else {
    const manifest = writeManifest();
    console.log(`manifest.json written (${manifest.baselines.length} baselines)`);
  }
}

module.exports = { writeManifest, checkManifest };
