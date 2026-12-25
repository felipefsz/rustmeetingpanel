"use strict";
/* Medição sincronia: virada de segundo painel x overlay (Playwright, SSE
   simulando tick servidor 250ms + push na mudança de segundo) e drift do
   preview (simulação do algoritmo com skew de relógio 0,3% e offset
   inicial 250ms; parâmetros lidos do código atual). */
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");
const root = path.join(__dirname, "..", "src", "web");
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".txt": "text/plain", ".woff2": "font/woff2" };

const T0 = Date.now() + 400; // início do cronômetro (fração arbitrária)
let revision = 1;
const clients = new Set();
function makeState() {
  const elapsedMs = Math.max(0, Date.now() - T0);
  const elapsed = Math.floor(elapsedMs / 1000);
  return {
    revision,
    overlay: { visible: true, mode: "timer", performanceMode: "full", selectedPartId: "p1", speakers: [], activeSpeakerIndices: [], video: {} },
    settings: { sourceLanguage: "pt", outputResolution: "1080p", panelTheme: "light" },
    meeting: { year: 2026, week: 51, type: "midweek", dateRange: "15–21 de dezembro", bibleReading: "Isaías 40",
      publication: { title: "Apostila", period: "Dezembro de 2026", coverPath: "" },
      program: [{ id: "p1", number: 1, title: "Comentários iniciais", duration: "1 min", section: "Tesouros", sectionKey: "treasures" }],
      songs: [], mediaLibrary: [] },
    timer: { status: "running", displayMode: process.env.MODE || "timer", durationSeconds: 600,
      startedAt: new Date(T0).toISOString(), elapsedSeconds: elapsed,
      elapsedMillis: elapsedMs, remainingSeconds: 600 - elapsed },
    profiles: [{ id: "a", name: "Congregação", color: "#2a6b77" }], activeProfileId: "a",
    operation: {}, mediaItems: [], lastError: ""
  };
}
let lastSecond = -1;
setInterval(() => { // tick do servidor: 250ms, publica na virada do segundo
  const elapsed = Math.floor(Math.max(0, Date.now() - T0) / 1000);
  if (elapsed === lastSecond) return;
  lastSecond = elapsed; revision++;
  const data = `event: state\ndata: ${JSON.stringify(makeState())}\n\n`;
  for (const res of clients) res.write(data);
}, 250);

const server = http.createServer((req, res) => {
  const url = decodeURIComponent(new URL(req.url, "http://x").pathname);
  if (url === "/api/events") {
    res.writeHead(200, { "content-type": "text/event-stream", "cache-control": "no-store" });
    res.write(`event: state\ndata: ${JSON.stringify(makeState())}\n\n`);
    clients.add(res); req.on("close", () => clients.delete(res)); return;
  }
  if (url.startsWith("/api/")) {
    res.writeHead(200, { "content-type": "application/json" });
    return res.end(JSON.stringify(url === "/api/health" ? { ok: true } : makeState()));
  }
  const file = path.join(root, url === "/" ? "panel.html" : url);
  if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end("nf"); }
  res.writeHead(200, { "content-type": types[path.extname(file)] || "application/octet-stream" });
  fs.createReadStream(file).pipe(res);
});

const parse = (text) => { const m = /(\d+):(\d{2})/.exec(text || ""); return m ? Number(m[1]) * 60 + Number(m[2]) : null; };
async function watch(page, selector) {
  await page.evaluate((sel) => {
    window.__flips = [];
    const el = document.querySelector(sel);
    let last = el.textContent;
    new MutationObserver(() => {
      if (el.textContent !== last) { last = el.textContent; window.__flips.push([Date.now(), last]); }
    }).observe(el, { childList: true, characterData: true, subtree: true });
  }, selector);
}

function driftModel({ telemetryMs, fingerprintDiv, deadband, nudge }) {
  // Overlay em t; preview com skew +0,3% e offset inicial -250ms.
  // Telemetria a cada telemetryMs, publica quando o bucket do fingerprint
  // muda; painel extrapola a idade da amostra (target = posição real).
  const dt = 0.01, skew = 0.003;
  let preview = -0.25, rate = 1, seeks = 0, max = 0, sumSq = 0, n = 0, lastBucket = -1, nextSample = 0;
  for (let t = 0; t <= 180; t += dt) {
    preview += dt * rate * (1 + skew);
    if (t >= nextSample) {
      nextSample = t + telemetryMs / 1000;
      const bucket = Math.floor(t * fingerprintDiv);
      if (bucket !== lastBucket) {
        lastBucket = bucket;
        const drift = preview - t; // target extrapolado = t
        if (Math.abs(drift) > (nudge ? 0.6 : deadband)) { preview = t; rate = 1; seeks++; }
        else if (nudge) rate = Math.abs(drift) <= deadband ? 1
          : 1 - Math.sign(drift) * Math.min(0.05, Math.max(0.02, Math.abs(drift) * 0.25));
      }
    }
    if (t > 5) { const d = Math.abs(preview - t); max = Math.max(max, d); sumSq += d * d; n++; }
  }
  return { maxMs: Math.round(max * 1000), rmsMs: Math.round(Math.sqrt(sumSq / n) * 1000), seeks };
}

(async () => {
  await new Promise((r) => server.listen(41887, r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable() });
  const panel = await browser.newPage({ viewport: { width: 1280, height: 800 } });
  const overlay = await browser.newPage({ viewport: { width: 1280, height: 720 } });
  await panel.goto(`${base}/panel.html`);
  await overlay.goto(`${base}/overlay.html`);
  await panel.waitForTimeout(600);
  await watch(panel, "#timerDisplay");
  await watch(overlay, "#timerSceneDisplay");
  await panel.waitForTimeout(8000);
  const pf = await panel.evaluate(() => window.__flips);
  const of = await overlay.evaluate(() => window.__flips);
  await browser.close(); server.close();
  const lags = (flips) => flips.map(([at, text]) => {
    if (process.env.MODE === "clock") {
      const sec = Number(/(\d{2})\D*$/.exec(text.trim())?.[1]);
      if (!Number.isFinite(sec)) return null;
      let boundary = Math.floor(at / 1000) * 1000;
      if (new Date(boundary).getSeconds() !== sec) boundary -= 1000;
      return { remaining: sec, lag: at - boundary };
    }
    const remaining = parse(text); if (remaining === null) return null;
    const boundary = T0 + (600 - remaining) * 1000;
    return { remaining, lag: at - boundary };
  }).filter((x) => x && x.lag > -100 && x.lag < 2000);
  const P = lags(pf), O = lags(of);
  const byRem = new Map(O.map((o) => [o.remaining, o.lag]));
  const diffs = P.filter((p) => byRem.has(p.remaining)).map((p) => Math.abs(p.lag - byRem.get(p.remaining)));
  const stats = (a) => a.length ? `n=${a.length} média=${Math.round(a.reduce((s, x) => s + x, 0) / a.length)}ms máx=${Math.max(...a)}ms` : "sem flips";
  console.log("painel  lag virada:", stats(P.map((p) => p.lag)), JSON.stringify(P.map((p) => p.lag)));
  console.log("overlay lag virada:", stats(O.map((o) => o.lag)), JSON.stringify(O.map((o) => o.lag)));
  console.log("diferença painel×overlay:", stats(diffs));
  const overlayJs = fs.readFileSync(path.join(root, "overlay.js"), "utf8");
  const panelJs = fs.readFileSync(path.join(root, "panel.js"), "utf8");
  const storeRs = fs.readFileSync(path.join(__dirname, "..", "src", "store.rs"), "utf8");
  const telemetryMs = Number(/sendVideoTelemetry\(\), (\d+)\)/.exec(overlayJs)?.[1] || 700);
  const fingerprintDiv = /currentTime"\]\.as_f64\(\)\.unwrap_or\(0\.0\) \* 4\.0/.test(storeRs) ? 4 : 1;
  const nudge = panelJs.includes("previewSyncRate");
  const deadband = nudge ? 0.15 : 0.35;
  console.log(`drift preview (modelo skew 0,3%, offset -250ms, 180s) telemetria=${telemetryMs}ms fingerprint=${1 / fingerprintDiv}s deadband=${deadband}s nudge=${nudge}:`,
    JSON.stringify(driftModel({ telemetryMs, fingerprintDiv, deadband, nudge })));
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
