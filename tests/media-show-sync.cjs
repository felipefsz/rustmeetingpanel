"use strict";
/* Mostrar mídias (barra flutuante + preview) e sincronização:
   - barra sticky painel/remote com Exibir + Exibir título (scene
     pattern), título só imagem, ids sem duplicar, handlers reusados;
   - preview visual img/video muted+playsinline+preload=metadata,
     dblclick exibe; visão geral dblclick não pisca o card;
   - tick alinhado à virada do segundo (painel/overlay), telemetria
     250 ms, fingerprint 0,25 s, nudge de playbackRate no preview;
   - lank resolve na seleção (warm) com cache no servidor;
   - overlay não reconstrói QR nem reaplica i18n sem mudança.
   Medição antes/depois: npm run test:sync-measure */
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

const panelHtml = read("src/web/panel.html");
const panelCss = read("src/web/panel.css");
const panelJs = read("src/web/panel.js");
const mediaJs = read("src/web/media-panel.js");
const overlayJs = read("src/web/overlay.js");
const remote = read("src/web/remote.html");
const storeRs = read("src/store.rs");
const videoRs = read("src/video.rs");
const refreshRs = read("src/refresh.rs");

// --- Barra flutuante + preview (painel) ---
for (const id of ["mediaShowBtn", "mediaShowTitleBtn", "mediaPreviewVisual",
  "mediaPreviewImage", "mediaPreviewVideo"]) {
  assert.equal(panelHtml.split(`id="${id}"`).length - 1, 1, `panel id duplicado/ausente: ${id}`);
  assert.equal(remote.split(`id="${id}"`).length - 1, 1, `remote id duplicado/ausente: ${id}`);
}
assert.match(panelHtml, /class="scene-button scene-cover media-show-button" id="mediaShowBtn"/);
assert.match(panelHtml, /class="scene-button scene-part media-show-button" id="mediaShowTitleBtn"[^>]*disabled/);
assert.match(remote, /class="scene-btn" id="mediaShowBtn" data-scene="media"/);
assert.match(remote, /class="scene-btn" id="mediaShowTitleBtn" data-scene="media-title"[^>]*disabled/);
assert.match(panelCss, /\.media-show-bar \{[^}]*position: sticky;[^}]*bottom:/s);
assert.match(remote, /\.media-show-bar\{position:sticky;bottom:calc\(76px/);
assert.ok(!/body\.dock-on \.media-show-bar/.test(remote),
  "aba Midias sem dock: flutuante so acima da tabbar (2 barras)");
assert.match(remote, /currentView !== "home" && currentView !== "media"/,
  "dock desligado na aba Midias");
// Geometria, não número mágico: toast sempre acima da barra flutuante
// (bottom 76 + altura 58+16 padding+2 borda = topo em 152) e do dock
// (thumbbar bottom 72 + ~70 de altura = topo em ~142), com folga.
const px = (re, label) => {
  const m = remote.match(re);
  assert.ok(m, label);
  return Number(m[1]);
};
const mediaToast = px(/body\[data-view="media"\] \.toast\{bottom:calc\((\d+)px/,
  "toast da aba Midias sem bottom");
assert.ok(mediaToast >= 152 + 8,
  `toast (${mediaToast}px) atras da barra flutuante (topo 152px) no remote`);
const dockToast = px(/body\.dock-on \.toast\{bottom:calc\((\d+)px/,
  "toast do dock sem bottom");
assert.ok(dockToast >= 142 + 4,
  `toast (${dockToast}px) atras do dock (topo ~142px) no remote`);
// Acao primaria unica: sem Exibir no OBS duplicado, toggles indicadores.
assert.ok(!panelHtml.includes('id="mediaPlayBtn"'), "painel sem mediaPlayBtn duplicado");
assert.ok(!remote.includes('id="mediaPlayBtn"'), "remote sem mediaPlayBtn duplicado");
assert.match(panelHtml, /is-indicator[\s\S]*?id="mediaVisibilityToggle"[^>]*disabled/);
assert.match(remote, /class="media-state-indicator" id="mediaVisibilityBtn"/);
for (const src of [panelHtml, remote]) {
  assert.match(src, /<video id="mediaPreviewVideo" muted playsinline preload="metadata"/);
  assert.match(src, /<img id="mediaPreviewImage"/);
}
// Título só imagem / disabled em vídeo; handlers reusados.
assert.match(mediaJs, /title\.disabled = !isImage;/);
assert.match(remote, /b\.id === "mediaShowTitleBtn"\) off = off \|\| !mediaTitleTarget\(\)/);
assert.match(mediaJs, /mediaShowBtn\?\.addEventListener\("click", toggleSelectedMediaShow\)/);
assert.ok(!mediaJs.includes("mediaPlayBtn"), "media-panel sem mediaPlayBtn");
assert.match(remote, /\$\("mediaShowBtn"\)\.addEventListener\("click", toggleMediaShowRemote\)/);
assert.match(remote, /\$\("mediaShowTitleBtn"\)\.addEventListener\("click", toggleMediaTitleRemote\)/);
// dblclick no preview exibe no overlay.
assert.match(mediaJs, /mediaPreviewVisual\?\.addEventListener\("dblclick"[\s\S]*?playSelectedMedia\(\)/);
assert.match(remote, /\$\("mediaPreviewVisual"\)\.addEventListener\("dblclick"[\s\S]*?playMedia\(item/);
// Visão geral: clique simples segurado, dblclick cancela (sem piscar).
assert.match(mediaJs, /overviewClickTimer = window\.setTimeout\(\s*\(\) => openOverviewMediaDetails\(item, context, trigger\), 280\)/);
assert.match(mediaJs, /addEventListener\("dblclick"[\s\S]*?clearTimeout\(overviewClickTimer\)/);

// --- Sincronização ---
// Tick alinhado à virada (sem setInterval de 1 s no relógio).
assert.ok(!/setInterval\([^)]*formatClock/.test(panelJs), "painel ainda usa interval 1s p/ relógio");
assert.ok(!/setInterval\([^)]*tickTimerScene/.test(overlayJs),
  "overlay ainda usa interval p/ tick do relogio");
assert.match(panelJs, /setTimeout\(tickTimerDisplay, nextTimerTickDelay\(timer\)\)/);
assert.match(overlayJs, /setTimeout\(tickTimerScene, nextTimerTickDelay/);
// NET-01: heartbeat de telemetria a cada 5 s tocando (gate de 1 s so
// confere o relogio, nao envia), transicoes enviam na hora.
assert.match(overlayJs, /Date\.now\(\) - lastVideoTelemetryAt >= 5000/,
  "heartbeat de telemetria 5s");
// Bloco 24: telemetria do painel carrega o id eleito (sem ele o
// servidor rejeitava tudo com eleição SSE, âncora congelava em
// 0/loading, app rodava solto e abrir o overlay reiniciava);
// só o painel eleito reporta, elemento de outra sessão nunca, e
// heartbeat também por timeupdate (timer de aba oculta é estrangulado).
assert.match(mediaJs, /sourceClientId: panelClientId/,
  "telemetria do painel com sourceClientId");
assert.match(mediaJs, /ownerId === panelClientId/,
  "só painel eleito reporta telemetria");
assert.match(mediaJs, /element\.dataset\.sessionId !== video\.sessionId/,
  "elemento de sessão velha não reporta");
assert.match(mediaJs, /addEventListener\("timeupdate", panelTelemetryTick\)/,
  "heartbeat do painel por timeupdate");
assert.match(overlayJs, /addEventListener\("timeupdate"/,
  "heartbeat do overlay por timeupdate");
// Seguidores seguram na âncora até o dono confirmar (status
// playing): painel, overlay seguidor e app nunca contam à frente
// do dono; app sem soltura por prazo.
assert.match(panelJs, /function panelVideoHeldForOwner\(\)/,
  "preview seguidor segura sem confirmação do dono");
assert.match(panelJs, /videoState\.playing && !heldForOwner/,
  "preview não toca enquanto segurado");
assert.match(overlayJs, /function overlayHeldForOwner\(video\)/,
  "overlay seguidor segura sem confirmação do dono");
assert.match(overlayJs, /if \(overlayHeldForOwner\(video\)\) return;/,
  "clique/visibilidade não solta overlay seguidor");
{
  const miniPlayer = read(
    "apps/android-native/app/src/main/java/com/example/ui/remote/MiniPlayer.kt");
  assert.ok(!miniPlayer.includes("heldMs > 6_000L"),
    "app sem soltura de 6s sem confirmação do dono");
  assert.match(miniPlayer, /playingNow && !confirmedNow && holder\.firstFrame/,
    "app segura na âncora até o dono confirmar");
}
// Relógio virtual do servidor (bloco 24): play só no app sem
// painel/overlay não pode travar em loading — servidor confirma
// playing, reancora, encerra na duração e entrega congelado no
// handoff; overlay seguidor do virtual pousa na âncora.
{
  const opsRs = read("src/ops.rs");
  const eventsRs = read("src/events.rs");
  assert.match(opsRs, /fn virtual_clock_tick\(/, "relógio virtual no tick");
  assert.match(opsRs, /"audioOwnerClientId"\] = json!\("server"\)/,
    "servidor assume como dono do relógio");
  assert.match(opsRs, /close_song_media\(\s*state,\s*&video_before,\s*true/,
    "fim virtual fecha a linha do tempo como ended");
  assert.match(eventsRs, /previous_owner == "server"/,
    "presença sem dono novo não derruba o relógio virtual");
  assert.match(overlayJs, /ownerId === "server"/,
    "overlay seguidor do virtual seeka p/ a âncora");
  assert.match(videoRs, /displacedOwnerClientId/,
    "dono deslocado pode retomar ao voltar a tocar na âncora");
}
assert.match(storeRs, /currentTime"\]\.as_f64\(\)\.unwrap_or\(0\.0\) \* 4\.0/,
  "fingerprint 0,25s");
// Overlay pula QR/i18n sem mudança de assinatura/locale.
assert.match(overlayJs, /if \(signature === qrSceneSignature\) return;/);
assert.match(overlayJs, /if \(locale !== lastAppliedLocale\)/);

// nextTimerTickDelay: relógio alinha na virada da parede; rodando, na
// virada do elapsed; parado, poll curto.
{
  const ctx = { console, performance, window: { location: { hostname: "127.0.0.1" } } };
  vm.createContext(ctx);
  vm.runInContext(extract(panelJs, "isLoopbackHost"), ctx);
  vm.runInContext(extract(panelJs, "serverElapsedSeconds"), ctx);
  vm.runInContext("let panelTimerAnchor = null;", ctx);
  vm.runInContext(extract(panelJs, "timerElapsedNow"), ctx);
  vm.runInContext(extract(panelJs, "nextTimerTickDelay"), ctx);
  assert.equal(ctx.nextTimerTickDelay({ displayMode: "clock" }, 1_700_000_000_400), 605);
  assert.equal(ctx.nextTimerTickDelay({ displayMode: "timer", status: "paused" }), 250);
  const running = { displayMode: "timer", status: "running",
    startedAt: new Date(Date.now() - 10_400).toISOString(), elapsedMillis: 10_000 };
  const delay = ctx.nextTimerTickDelay(running);
  assert.ok(delay > 400 && delay < 800, `delay alinhado ~605ms, veio ${delay}`);
}
// previewSyncRate: deadband 0,15s, nudge 2–5%, pausado = 1x.
{
  const ctx = { console };
  vm.createContext(ctx);
  vm.runInContext(extract(panelJs, "previewSyncRate"), ctx);
  const rate = ctx.previewSyncRate;
  assert.equal(rate(0.1, true), 1);
  assert.equal(rate(-0.15, true), 1);
  assert.equal(rate(0.3, false), 1);
  assert.ok(rate(-0.3, true) > 1.02 && rate(-0.3, true) <= 1.05, "atrás acelera");
  assert.ok(rate(0.3, true) < 0.98 && rate(0.3, true) >= 0.95, "adiantado desacelera");
  assert.equal(rate(-2, true), 1.05);
  assert.equal(rate(NaN, true), 1);
}
// Seek em erro grande tocando (0,6; 0,25 quando o audio volta ao
// painel); pausado, drift > 0,15 ja busca o frame. Dono do audio e o
// relogio: nunca seeka contra a propria telemetria velha.
assert.match(panelJs, /const seekThreshold = !videoState\.playing \|\| heldForOwner \? 0\.15\s*: ownerChanged && ownsAudio \? 0\.25 : 0\.6;/);
assert.match(panelJs, /Math\.abs\(drift\) > seekThreshold/);

// --- Lank na seleção + cache ---
assert.match(mediaJs, /action: "resolve", url/);
assert.match(remote, /action: "resolve", url/);
assert.match(videoRs, /if action == "resolve"/);
assert.match(refreshRs, /fn lank_cache\(\s*\)/);
assert.match(refreshRs, /from_secs\(30 \* 60\)/);
// Warm no cliente: TTL 30min, chave idioma+qualidade, cooldown de falha.
for (const src of [mediaJs, remote]) {
  assert.match(src, /LANK_WARM_TTL_MS = 30 \* 60 \* 1000/);
  assert.match(src, /LANK_WARM_COOLDOWN_MS/);
  assert.match(src, /function lankWarmKey/);
  assert.match(src, /failedLankMedia\.set\(key, Date\.now\(\)\)/);
}

// --- Bloco 25: seek ±10/15 e slider sem dessync ---
// Painel: relativo parte da posição viva/pendente, nunca da amostra
// crua do heartbeat (currentTime até ~5 s velho: +15 netava ~+10 e
// clique rápido repetia o mesmo alvo absoluto = sem efeito).
assert.doesNotMatch(panelJs, /videoState\.currentTime\) \|\| 0\) [-+] 1[05]/);
assert.match(panelJs, /function seekRelative\(deltaSeconds\) \{\s*if \(videoState\.mediaType === "image"\) return Promise\.resolve\(null\);\s*const base = pendingSeekPosition\(\) \?\? videoDisplayPosition\(\);/);
assert.equal((panelJs.match(/seekRelative\(-10\)/g) || []).length, 3);
assert.equal((panelJs.match(/seekRelative\(15\)/g) || []).length, 3);
// Preview pousa no alvo extrapolado do instante do seek, não no cru.
assert.match(panelJs, /Math\.max\(Math\.max\(0, Number\(videoState\.seekPosition\) \|\| 0\), videoPositionNow\(\)\)/);
// Overlay: idem (base seekPosition + idade desde telemetryAt) e seek
// pendente (readyState<1) reaplica sem depender de commandChanged.
assert.match(overlayJs, /if \(force \|\| commandChanged \|\| ownerChanged \|\| seekChanged\)/);
assert.match(overlayJs, /const base = seekChanged && !force\s*\? Number\(video\.seekPosition\) \|\| 0\s*: Number\(video\.currentTime\) \|\| 0;\s*let target = base \+ elapsed;/);

// --- Bloco 25 (frente B): título verdade do estado + fonte 1ª vez ---
// Reveal repetido (tick) não cancela a animação de entrada; fonte
// que carrega depois do 1º fit invalida a assinatura (senão o título
// ficava no fallback e mudava sozinho); imagem carregando com título
// ligado já mostra o título (sem sumir/reentrar na troca de cena).
assert.match(overlayJs, /title\.dataset\.motionSession === sessionId\) \{\s*fitMediaTitleText\(\);/);
assert.match(overlayJs, /document\.fonts\?\.addEventListener\?\.\("loadingdone"/);
assert.match(overlayJs, /document\.fonts\?\.status \|\| ""/);
assert.match(overlayJs, /else if \(titleVisible && !\(nodes\.mediaImage\.complete/);
// Servidor: identidade do play = item tocado; referência prefere id
// exato à cópia custom com sourceId = id do oficial.
assert.match(videoRs, /Id exato primeiro \(bloco 25\)/);
assert.match(videoRs, /Identidade = item tocado \(bloco 25\)/);

// --- Bloco 34 (frente B): imagem sem pausa/seek; capa por tipo ---
for (const id of ["fsRewind10", "fsPlayPause", "fsForward15", "fsVolume"]) {
  assert.match(panelHtml, new RegExp(`data-video-control[^>]*id="${id}"|id="${id}"[^>]*data-video-control`),
    `tela cheia: ${id} some p/ imagem (data-video-control)`);
}
assert.match(panelJs, /mediaPlayPause"\) \{\s*if \(videoState\.mediaType === "image"\) return;/);
assert.match(remote, /function imageOnAir\(\)/);
assert.match(remote, /\$\("songPause"\)\.hidden = imageOnAir\(\);/);
assert.match(remote, /b\.id === "songPause"\) off = off \|\| !transportActive\(\)/);
assert.match(refreshRs, /kind == "weekend" && !cover\.is_empty\(\) && cover != first_article/);
assert.match(refreshRs, /"Capa da apostila"/);
assert.match(refreshRs, /if weekend && meeting\["watchtower"\]\.is_object\(\)/);
console.log("media-show-sync checks passed");
