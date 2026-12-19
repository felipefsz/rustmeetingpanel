// Live-meeting protections guard (docs/PLANO-B.md): overlay outage
// policy, keep-awake, single instance + focus, network self-test and
// rotating backup stay wired. Behavior itself is unit-tested in Rust
// (keepawake/instance/backup/preflight) — this checks the seams a
// refactor could silently unwire.
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");

// 1. Overlay: hold last frame, silent hide, backoff reconnect.
const overlay = read("src/web/overlay.js");
assert.match(overlay, /const OUTAGE_HOLD_MS = 10000;/);
assert.match(overlay, /function noteServerOutage\(\)/);
assert.match(overlay, /function noteServerContact\(\)/);
assert.match(overlay, /function scheduleSseReconnect\(\)/);
assert.match(overlay, /sseRetryDelayMs = Math\.min\(SSE_RETRY_MAX_MS, sseRetryDelayMs \* 2\)/);
assert.doesNotMatch(overlay, /pollFailures >= 3\) hideNow/,
  "poll failure must not clear the output before the outage hold");
assert.doesNotMatch(overlay, /setTimeout\(connectEventStream, (10000|60000|2000)\)/,
  "SSE reconnect is backoff, never a fixed long delay");

// 2. Keep-awake: crate, watcher spawn, opt-out setting end to end.
assert.match(read("Cargo.toml"), /keepawake = \{ version = "0\.6", default-features = false \}/);
assert.match(read("src/main.rs"), /keepawake::spawn\(app_state\.clone\(\)\)/);
for (const file of ["src/store.rs", "src/update.rs"]) {
  assert.match(read(file), /"keepAwakeEnabled": true/, `${file} default on`);
}
assert.match(read("src/web/panel.html"), /id="keepAwakeEnabled"/);
assert.match(read("src/web/panel.js"), /settingsDraft\.settings\.keepAwakeEnabled/);

// 3. Single instance: lock in serve, focus route localhost-only,
// native window polls the focus stamp, health advertises the window.
assert.match(read("src/main.rs"), /acquire_instance\(&root, port, autostart_launch\)/);
assert.match(read("src/main.rs"), /"\/api\/app\/focus", post\(instance::focus\)/);
assert.match(read("src/main.rs"), /"nativeWindow": instance::native_window\(\)/);
assert.match(read("src/auth.rs"), /"\/api\/app\/focus"/);
assert.match(read("src/native_ui.rs"), /instance::focus_stamp\(&focus_root\)/);
assert.match(read("src/supervisor.rs"), /ENV_NATIVE_WINDOW/);

// 5. Network self-test: check + isolation alternatives.
const preflight = read("src/preflight.rs");
assert.match(preflight, /"id": "network"/);
assert.match(preflight, /isolationSuspected/);
assert.match(preflight, /Hotspot do Windows/);
assert.match(preflight, /compartilhamento de internet por USB/);
assert.match(read("src/pairing.rs"), /pub\(crate\) fn device_seen_summary/);

// 6. Rotating backup: boot/daily spawn + pre-update fail-closed.
assert.match(read("src/main.rs"), /backup::spawn_auto_backup\(app_state\.clone\(\)\)/);
assert.match(read("src/selfupdate.rs"), /write_auto_backup\(&state\.root, &snapshot, "pre-update"\)/);
assert.match(read("src/backup.rs"), /AUTO_BACKUP_KEEP: usize = 7/);

// 4. Plano B documented.
assert.match(read("docs/PLANO-B.md"), /isolamento de clientes/);
assert.match(read("docs/PLANO-B.md"), /storage\/backups\//);

console.log("live-protections-static: ok");
