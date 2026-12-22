// Bloco 14: aviso automático de atualização no painel — verifica ao
// abrir e periodicamente (6 h), toast com baixar+instalar, nunca
// durante a reunião, fechar adia 3 dias. Comportamento do servidor
// (canais/digest) é testado em Rust; aqui ficam as costuras da UI.
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const read = (file) => fs.readFileSync(path.join(root, file), "utf8");
const panel = read("src/web/panel.js");

// Manual e automático compartilham check/apply (canal salvo antes).
assert.match(panel, /async function checkForUpdate\(\{ force = true, auto = false \} = \{\}\)/);
assert.match(panel, /async function applyUpdate\(\)/);
assert.match(panel, /getElementById\("updateCheck"\)\?\.addEventListener\("click", \(\) => \{ void checkForUpdate\(\{ force: true \}\); \}\)/);
assert.match(panel, /getElementById\("updateApply"\)\?\.addEventListener\("click", \(\) => \{ void applyUpdate\(\); \}\)/);

// Abertura + periódico + retorno à aba, cadência de 6 h.
assert.match(panel, /const UPDATE_AUTO_CHECK_MS = 6 \* 60 \* 60 \* 1000;/);
assert.match(panel, /setTimeout\(\(\) => \{ void checkUpdateAutomatically\(\); \}, 5000\)/);
assert.match(panel, /setInterval\(\(\) => \{ void checkUpdateAutomatically\(\); \}, 60 \* 60 \* 1000\)/);
assert.match(panel, /visibilitychange/);
assert.match(panel, /mpUpdateLastAutoCheck/);

// Toast com ação baixar+instalar (confirmação antes de aplicar) e
// dispensa de 3 dias; durante a reunião o aviso espera.
assert.match(panel, /key: "app-update"/);
assert.match(panel, /uiText\("updateInstallNow", "Baixar e instalar"\)/);
assert.match(panel, /function confirmApplyUpdate\(result\)/);
assert.match(panel, /const UPDATE_DISMISS_REOFFER_MS = 3 \* 24 \* 60 \* 60 \* 1000;/);
assert.match(panel, /mpUpdateDismissed/);
assert.match(panel, /function updateMeetingActive\(\)/);
assert.match(panel, /pendingUpdateResult = result; return;/);

// Chaves i18n PT/EN do aviso existem nos dois catálogos.
for (const file of ["src/web/i18n/pt-BR.json", "src/web/i18n/en-US.json"]) {
  const keys = JSON.parse(read(file)).keys;
  for (const key of ["updateInstallNow", "updateInstallConfirmTitle", "updateInstallConfirm", "updateToastDetail"]) {
    assert.ok(keys[key], `${file} sem ${key}`);
  }
}

console.log("update-auto-check-static: ok");
