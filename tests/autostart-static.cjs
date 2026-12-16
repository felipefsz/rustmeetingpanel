// Autostart wiring guard (opt-in, off by default). The Windows reg.exe
// effect is only provable on Windows CI; this checks the contract stays
// wired: route + localhost-only + defaults + UI + NSIS cleanup, and that
// the installer never enables it.
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");

const main = read("src/main.rs");
assert.match(main, /mod autostart;/);
assert.match(main, /"\/api\/autostart", post\(autostart::autostart_post\)/);
assert.match(main, /autostart::reconcile_at_boot/);
assert.match(main, /arg == autostart::FLAG/, "--autostart flag parsed");

const auth = read("src/auth.rs");
assert.match(auth, /"\/api\/autostart"/, "localhost-only allowlist");

for (const file of ["src/store.rs", "src/update.rs"]) {
  assert.match(read(file), /"autostartEnabled": false/, `${file} default off`);
}
const update = read("src/update.rs");
assert.match(update, /"lanEnabled", "autostartEnabled"/, "preserved on reset");

const appstatus = read("src/appstatus.rs");
assert.match(appstatus, /"autostart": crate::autostart::status_json/);

const autostart = read("src/autostart.rs");
assert.match(autostart, /CurrentVersion\\Run/, "Windows Run key");
assert.match(autostart, /StartupApproved\\Run/, "Windows approved key");
assert.match(autostart, /autostart.*meetingpanel\.desktop|meetingpanel\.desktop/, "Linux entry");
assert.doesNotMatch(autostart, /unsafe\s*(\{|fn|impl)/, "no unsafe blocks");

const app = read("src/web/app.html");
assert.match(app, /id="autostartToggle" type="button" disabled>Verificando…</,
  "disabled until first refresh");
assert.doesNotMatch(app, /id="autostartToggle"[^>]*aria-pressed/,
  "verb label, no aria-pressed (LAN pattern)");
assert.match(app, /id="autostartMsg" role="status"/);
assert.match(app, /fetch\("\/api\/autostart"/);
assert.match(app, /Start with the system/, "EN label");
assert.match(app, /autostart\.os === "linux"/, "per-OS wording");
assert.match(app, /Use o botão para ativar de novo/);
assert.doesNotMatch(app, /Toque para ativar/);
assert.match(autostart, /"os":/, "status reports the OS");
assert.match(autostart, /decode_reg_output/, "CP850 reg.exe output");
assert.match(autostart, /System32/, "absolute reg.exe path");
const panelJs = read("src/web/panel.js");
assert.match(panelJs, /\["openAutostart", uiText\("commandAutostart", "Iniciar com o sistema"\)/,
  "palette entry");
assert.match(panelJs, /window\.open\("\/app#autostart"/, "palette points at /app");

const nsi = read("packaging/meetingpanel.nsi");
assert.match(nsi, /DeleteRegValue HKCU "Software\\Microsoft\\Windows\\CurrentVersion\\Run" "MeetingPanel"/);
assert.match(nsi, /DeleteRegValue HKCU "Software\\Microsoft\\Windows\\CurrentVersion\\Explorer\\StartupApproved\\Run" "MeetingPanel"/);
const installSection = nsi.split('Section "Uninstall"')[0];
assert.doesNotMatch(installSection, /CurrentVersion\\Run/, "installer never enables autostart");

console.log("autostart-static: ok");
