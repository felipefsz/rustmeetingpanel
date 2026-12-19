"use strict";

// Barra de mídia (reduzida e maximizada): tempo ao vivo sem telemetria,
// progresso laranja exatamente sobre a trilha restante, sem tagarelar o
// leitor de tela. Sem servidor: CSS/HTML reais num harness + funções
// puras levantadas do panel.js.
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.resolve(__dirname, "..");
const read = (p) => fs.readFileSync(path.join(root, p), "utf8");
const panelJs = read("src/web/panel.js");
const panelCss = read("src/web/panel.css");
const panelHtml = read("src/web/panel.html");

// --- Relógio local: tick de 250 ms enquanto toca, para ao pausar/ocultar.
assert.match(panelJs, /function syncVideoHudClock\(\)/);
assert.match(panelJs, /setInterval\(\(\) => \{\s*if \(!updateVideoHudClock\(\)\) syncVideoHudClock\(\);\s*\}, 250\)/);
assert.match(panelJs, /document\.addEventListener\("visibilitychange"/);
assert.match(panelJs, /function videoDisplayPosition\(\)/);
// Tick só mexe em tempo/progresso (não repinta título/status/volume).
const clockBody = panelJs.slice(panelJs.indexOf("function updateVideoHudClock()"),
  panelJs.indexOf("function syncVideoHudClock()"));
assert.doesNotMatch(clockBody, /miniPlayerTitle|miniPlayerStatus|miniVolume|fsVolume/);

// --- A11y: tempos visuais aria-hidden; valor do slider em baldes de 5 s.
assert.match(panelHtml, /id="miniPlayerTime" aria-hidden="true"/);
assert.match(panelHtml, /id="fullscreenTime" aria-hidden="true"/);
assert.match(panelJs, /Math\.round\(position \/ 5\) \* 5/);
assert.match(panelJs, /setAttribute\("aria-valuetext"/);

// --- Geometria única: trilha, fill e thumb na mesma caixa vertical,
// sem translateY(-50%) que possa rasterizar fora da trilha.
const geometry = panelCss.slice(panelCss.indexOf("/* Progress bars: one geometry"),
  panelCss.indexOf(".mini-progress-input::-webkit-slider-runnable-track,",
    panelCss.indexOf("/* Progress bars: one geometry")));
assert.match(geometry, /--progress-track-height: 4px/);
assert.equal((geometry.match(/margin-block: auto/g) || []).length, 3,
  "trilha, fill e thumb centrados pela mesma regra");
assert.doesNotMatch(geometry, /transform:[^;]*translateY/);
assert.match(geometry, /transform: translateX\(-50%\) !important/);

// --- Browser: mede fill x trilha x thumb nos dois modos, com offset
// fracionário e escala de tela 1.25 (onde o desalinhamento aparecia).
function loadPlaywright() {
  try { return require("playwright"); }
  catch (localError) {
    try { return require(process.env.PLAYWRIGHT_PATH); }
    catch { throw localError; }
  }
}
const { chromium } = loadPlaywright();

const harness = `<!doctype html><html lang="pt-BR"><head><meta charset="utf-8">
</head><body data-panel-theme="dark" style="margin:0">
<div id="priorityHud"><div class="video-mini-player" id="videoMiniPlayer" style="margin-top:10.5px">
  <div class="mini-player-info"><span class="mini-player-status">Em exibição</span>
  <span class="mini-player-title">Cântico 22</span></div>
  <div class="mini-player-controls">
    <div class="mini-player-progress" style="--progress-ratio:.42">
      <div class="mini-progress-bar" id="miniProgressBar"></div>
      <span class="progress-visual-thumb" aria-hidden="true"></span>
      <input type="range" class="mini-progress-input" id="miniProgressInput" min="0" max="100" value="42">
    </div>
    <span class="mini-player-time" id="miniPlayerTime" aria-hidden="true">1:23/3:17</span>
  </div></div></div>
<div class="fullscreen-controls-bar" style="margin-top:130.5px">
  <div class="fs-progress" style="--progress-ratio:.42">
    <div class="fs-progress-fill" id="fsProgressBar"></div>
    <span class="progress-visual-thumb" aria-hidden="true"></span>
    <input type="range" class="fs-progress-input" id="fsProgressInput" min="0" max="100" value="42">
  </div>
  <span class="fullscreen-time" id="fullscreenTime" aria-hidden="true">1:23/3:17</span>
</div></body></html>`;

(async () => {
  const browser = await chromium.launch({
    executablePath: require("./browser-path.cjs").chromeExecutable(), headless: true });
  try {
    for (const dsf of [1, 1.25]) {
      const context = await browser.newContext(
        { viewport: { width: 1200, height: 420 }, deviceScaleFactor: dsf });
      const page = await context.newPage();
      await page.setContent(harness, { waitUntil: "load" });
      await page.addStyleTag({ path: path.join(root, "src/web/panel.css") });
      await page.addStyleTag({ path: path.join(root, "src/web/ui-kit.css") });
      for (const ratio of [0, 0.42, 1]) {
        const measured = await page.evaluate((r) => {
          const out = {};
          for (const [key, wrapSel, fillSel] of [
            ["mini", ".mini-player-progress", "#miniProgressBar"],
            ["fs", ".fs-progress", "#fsProgressBar"]]) {
            const wrap = document.querySelector(wrapSel);
            wrap.style.setProperty("--progress-ratio", String(r));
            const fill = document.querySelector(fillSel).getBoundingClientRect();
            const thumb = wrap.querySelector(".progress-visual-thumb").getBoundingClientRect();
            const box = wrap.getBoundingClientRect();
            const track = getComputedStyle(wrap, "::before");
            out[key] = {
              fillCy: fill.y + fill.height / 2, fillH: fill.height,
              fillLeft: fill.x, fillRight: fill.x + fill.width,
              thumbCx: thumb.x + thumb.width / 2, thumbCy: thumb.y + thumb.height / 2,
              trackCy: box.y + Number.parseFloat(track.marginTop) + Number.parseFloat(track.height) / 2,
              trackH: Number.parseFloat(track.height),
              trackLeft: box.x + Number.parseFloat(track.left),
              trackRight: box.x + box.width - Number.parseFloat(track.right),
            };
          }
          return out;
        }, ratio);
        for (const mode of ["mini", "fs"]) {
          const m = measured[mode];
          const where = `${mode} dsf=${dsf} ratio=${ratio}`;
          assert(Math.abs(m.fillCy - m.trackCy) < 0.01,
            `${where}: fill cy ${m.fillCy} != trilha cy ${m.trackCy}`);
          assert(Math.abs(m.thumbCy - m.trackCy) < 0.01,
            `${where}: thumb cy ${m.thumbCy} != trilha cy ${m.trackCy}`);
          assert.equal(m.fillH, m.trackH, `${where}: altura fill != trilha`);
          assert(Math.abs(m.fillLeft - m.trackLeft) < 0.01,
            `${where}: fill não começa no início da trilha`);
          assert(Math.abs(m.fillRight - m.thumbCx) < 0.6,
            `${where}: fim do fill ${m.fillRight} != centro do thumb ${m.thumbCx}`);
          if (ratio === 1) assert(Math.abs(m.fillRight - m.trackRight) < 0.6,
            `${where}: fill cheio não termina no fim da trilha`);
        }
      }
      await context.close();
    }
  } finally {
    await browser.close();
  }
  console.log("media-progress-bar: ok");
})().catch((error) => { console.error(error); process.exit(1); });
