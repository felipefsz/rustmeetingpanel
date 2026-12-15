// VERSIONINFO/icon configuration guard (SignPath prerequisite).
// The exe itself is only produced on Windows CI; this checks the wiring
// stays in place and the generated .ico is structurally valid.
const assert = require("node:assert");
const { execFileSync } = require("node:child_process");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");

const root = path.join(__dirname, "..");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");

const cargo = read("Cargo.toml");
const version = cargo.match(/^version = "([^"]+)"/m)[1];
assert.match(cargo, /\[package\.metadata\.winresource\]/);
assert.match(cargo, /ProductName = "Meeting Panel"/);
assert.match(cargo, /\[target\.'cfg\(windows\)'\.build-dependencies\][\s\S]*?winresource = "0\.1"/);
assert.match(cargo, /^description = /m);

const buildRs = read("build.rs");
assert.match(buildRs, /#\[cfg\(windows\)\]/, "icon embedding must stay Windows-gated");
assert.match(buildRs, /winresource::WindowsResource/);
assert.match(buildRs, /set_icon/);

const nsi = read("packaging/meetingpanel.nsi");
assert.match(nsi, /MUI_ICON/);
assert.match(nsi, /VIProductVersion "\$\{VERSION\}\.0"/);
assert.match(nsi, /VIAddVersionKey "ProductName" "Meeting Panel"/);

// Generated icon: valid ICONDIR, 7 entries, offsets inside the file.
const tmp = fs.mkdtempSync(path.join(os.tmpdir(), "mp-icon-"));
const icoPath = path.join(tmp, "meetingpanel.ico");
execFileSync("python3", [path.join(root, "scripts/make-icon.py"), icoPath]);
const ico = fs.readFileSync(icoPath);
assert.strictEqual(ico.readUInt16LE(0), 0, "reserved");
assert.strictEqual(ico.readUInt16LE(2), 1, "type=icon");
const count = ico.readUInt16LE(4);
assert.strictEqual(count, 7);
for (let i = 0; i < count; i++) {
  const entry = 6 + i * 16;
  assert.strictEqual(ico.readUInt16LE(entry + 6), 32, "32bpp");
  const bytes = ico.readUInt32LE(entry + 8);
  const offset = ico.readUInt32LE(entry + 12);
  assert.ok(offset + bytes <= ico.length, `entry ${i} inside file`);
  assert.strictEqual(ico.readUInt32LE(offset), 40, "BITMAPINFOHEADER");
}
console.log(`versioninfo-static ok (version ${version}, icon ${ico.length} bytes)`);
