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

// Animação pós-clique: spinner + barra indeterminada (progresso 0 vira
// aria-valuenow="0", estado indeterminado do ui-kit) no toast e inline
// nas configurações, até recarregar ou falhar; sem % inventado, pois o
// servidor baixa+instala numa requisição só.
assert.match(panel, /function renderUpdateInstalling\(phase\)/);
assert.match(panel, /renderUpdateInstalling\("installing"\)/);
assert.match(panel, /renderUpdateInstalling\("reloading"\)/);
assert.match(panel, /renderUpdateInstalling\("failed"\)/);
assert.match(panel, /spinner: true,\n            duration: 0,/);
assert.match(panel, /progress: phase === "reloading" \? 100 : 0/);
assert.match(panel, /progress\.setAttribute\("aria-valuenow", String\(Math\.round\(percent\)\)\)/);
assert.match(panel, /if \(!status \|\| !apply \|\| updateApplying\) return;/);
const panelHtml = read("src/web/panel.html");
assert.match(panelHtml, /id="updateStatus" role="status" aria-live="polite"/);
assert.match(panelHtml, /id="updateInstallProgress" class="toast-progress" aria-hidden="true" hidden/);
// Barra inline fora do toast: sem --toast-tone próprio o segmento fica
// transparente (a variável só existe em .toast-region .toast).
assert.match(panelHtml, /id="updateInstallProgress"[^>]*--toast-tone:var\(--teal/);
// Toast instalando não fecha (é o único estado visível com o diálogo
// fechado) e o detalhe-instrução é anunciado, não só visual.
assert.match(panel, /hideClose: true,\n            announceDetail: true,/);
assert.match(panel, /if \(updateApplying\) return null;/);

// Chaves i18n PT/EN do aviso existem nos dois catálogos.
for (const file of ["src/web/i18n/pt-BR.json", "src/web/i18n/en-US.json"]) {
  const keys = JSON.parse(read(file)).keys;
  for (const key of ["updateInstallNow", "updateInstallConfirmTitle", "updateInstallConfirm", "updateToastDetail", "updateInstalling", "updateInstallingDetail", "updateInstalledReloading"]) {
    assert.ok(keys[key], `${file} sem ${key}`);
  }
}

console.log("update-auto-check-static: ok");
