"use strict";

// Regressão: vídeo terminava e tocava de novo uma vez, depois parava.
// Causa: elemento "ended" também é paused=true; os caminhos de
// revive/render (overlay requestVideoPlayback/timer, painel
// syncPanelPreview/retry/pointerdown) tratavam isso como "pausado
// preso" e chamavam play() — e play() num elemento ended volta ao
// início e repete o vídeo inteiro. Bastava o único report "ended"
// ser perdido/rejeitado (flap de eleição de dono, commandRevision
// velha) ou um render pousar antes do stop do servidor; no segundo
// fim o report era aceito e parava. Correção: ended é terminal na
// sessão (só seek explícito/sessão nova sai do fim) e o report
// "ended" é reenviado com throttle até o servidor fechar a sessão.
// Rodar: node tests/video-ended-replay.cjs

const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (rel) => fs.readFileSync(path.join(root, rel), "utf8");
const overlay = read("src/web/overlay.js");
const panel = read("src/web/panel.js");
const mediaPanel = read("src/web/media-panel.js");
const videoRs = read("src/video.rs");

function mustContain(src, needle, where) {
  assert.ok(src.includes(needle), `${where}: guarda ausente: ${needle}`);
}

// Overlay: nenhum play() em elemento ended; re-report throttled.
mustContain(overlay, "function reportEndedAgain()", "overlay");
mustContain(overlay,
  "if (overlayVideoElement.ended) { reportEndedAgain(); return; }", "overlay");
mustContain(overlay,
  "if (element.ended) { reportEndedAgain(); return; }", "overlay");
mustContain(overlay,
  "if (overlayVideoElement?.ended) reportEndedAgain();", "overlay timer");
mustContain(overlay,
  "!overlayVideoElement.ended && video?.playing", "overlay revive");
// Seek de âncora/held não limpa o ended (replay da cauda); seek
// explícito do operador (seekChanged) continua podendo sair do fim.
mustContain(overlay,
  "&& !(overlayVideoElement.ended && !seekChanged))", "overlay anchor seek");
mustContain(overlay,
  "if (!overlayVideoElement.ended && overlayVideoElement.readyState >= 1",
  "overlay held seek");

// Painel: sync/retry/pointerdown/engine nunca play() em ended;
// drift seek da âncora idem, exceto seek explícito/sessão/fonte nova.
mustContain(panel, "const elementEnded = panelVideo.ended && !seekChanged",
  "panel sync");
mustContain(panel, "const shouldSeek = !elementEnded && (seekChanged",
  "panel sync");
mustContain(panel,
  "if (videoState.playing && !heldForOwner && !panelVideo.ended)",
  "panel sync play");
mustContain(panel, "if (video.ended) return;", "panel retry");
mustContain(panel, "panelVideoElement.paused && !panelVideoElement.ended",
  "panel pointerdown");
mustContain(panel, "if (wasPlaying && !video.ended && videoState.playing)",
  "panel engine");

// Painel dono: "ended" re-reporta em heartbeat de 5 s até o
// servidor fechar a sessão (report único rejeitado não trava mais).
mustContain(mediaPanel,
  'status !== "playing" && status !== "loading" && status !== "ended"',
  "media-panel ended heartbeat");

// Servidor: ended/stop de sessão já substituída não fecha a nova
// (revalidado dentro do lock; teste unitário em video.rs).
mustContain(videoRs, "fn stop_session_stale(", "video.rs");
mustContain(videoRs,
  "if stop_session_stale(&state[\"overlay\"][\"video\"], &session)",
  "video.rs lock guard");

// Nenhum play() web novo sem guarda de ended por perto: cada
// ocorrência precisa de "ended" nas 6 linhas anteriores (a guarda
// pode estar na condição do if ou num return logo acima).
for (const [name, src] of [["overlay.js", overlay], ["panel.js", panel]]) {
  const lines = src.split("\n");
  lines.forEach((line, i) => {
    if (!line.includes(".play()")) return;
    const window = lines.slice(Math.max(0, i - 6), i + 1).join("\n");
    assert.ok(window.includes("ended"),
      `${name}:${i + 1}: play() sem guarda de ended: ${line.trim()}`);
  });
}

// Android miniplayer: STATE_ENDED terminal, só seekRevision sai;
// playWhenReady não ressuscita em ENDED (lifecycle + efeito).
const miniPlayer = read(
  "apps/android-native/app/src/main/java/com/example/ui/remote/MiniPlayer.kt");
mustContain(miniPlayer, "Player.STATE_ENDED", "miniplayer ended");
mustContain(miniPlayer, "var endedTerminal = false", "miniplayer ended flag");
mustContain(miniPlayer, "if (endedTerminal) {", "miniplayer ended guard");
assert.ok(
  (miniPlayer.match(/STATE_ENDED/g) || []).length >= 3,
  "miniplayer: guardas ENDED no loop, lifecycle e efeito play/pause");

// Painel web: barra instalando consome updateProgress real
// (percent null = indeterminado, sem % inventado).
mustContain(panel, "startUpdateProgressPoll()", "panel update progress");
mustContain(panel, 'fetch("/api/app/status"', "panel update progress");
mustContain(panel, "progress.percent", "panel update progress");

console.log("video-ended-replay: ok");
