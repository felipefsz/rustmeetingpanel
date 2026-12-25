"use strict";
/* Overlay overflow/scale regression across real output resolutions.
   Serves src/web statically and mocks /api/** (same pattern as kit-browser):
     npm run test:overlay-resolutions
   Scenes use long titles/names on purpose. Asserts nothing leaves the
   viewport, lower-third cards/descriptions are not clipped, content keeps a
   safe margin, and type scales with the limiting viewport dimension
   (720p shrinks, 4K/ultrawide grow, portrait stays proportional). */
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");

const root = path.join(__dirname, "..", "src", "web");
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".woff": "font/woff", ".woff2": "font/woff2", ".webmanifest": "application/json" };
const coverSvg = `<svg xmlns="http://www.w3.org/2000/svg" width="800" height="1060"><rect width="800" height="1060" fill="#577375"/><rect x="60" y="60" width="680" height="940" fill="#f7efe8"/></svg>`;
const partSvg = `<svg xmlns="http://www.w3.org/2000/svg" width="1200" height="800"><rect width="1200" height="800" fill="#d9e0df"/><circle cx="600" cy="380" r="240" fill="#577375"/></svg>`;
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(new URL(req.url, "http://x").pathname);
  if (url === "/cover-test.svg" || url === "/part-test.svg") {
    res.writeHead(200, { "content-type": "image/svg+xml" });
    return res.end(url === "/cover-test.svg" ? coverSvg : partSvg);
  }
  const file = path.join(root, url === "/" ? "overlay.html" : url);
  if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end("nf"); }
  res.writeHead(200, { "content-type": types[path.extname(file)] || "application/octet-stream" });
  fs.createReadStream(file).pipe(res);
});

const speakers = [
  { name: "Maria Fernanda Albuquerque Cavalcanti", description: "Dirigente da demonstração de revisita com publicação" },
  { name: "João Pedro Nascimento dos Santos Ferreira", description: "Ajudante — conversa inicial com morador interessado" },
  { name: "Ana Beatriz Rodrigues de Oliveira Martins", description: "Leitora do estudo bíblico congregacional" },
  { name: "Carlos Eduardo Pereira da Silva Júnior", description: "Presidente da reunião do meio de semana" }
];
const meeting = {
  year: 2026, week: 1, type: "midweek", dateRange: "29 de dezembro–4 de janeiro",
  bibleReading: "2 Crônicas 34–36; Salmo 119:1-96",
  publication: { title: "Apostila da Reunião", period: "Novembro–dezembro de 2026", coverPath: "/cover-test.svg" },
  program: [{ id: "p1", number: 7, title: "Como preparar uma revisita quando a pessoa demonstrou interesse genuíno na mensagem do Reino", detail: "Demonstração com ajudante — vídeo e comentários da assistência sobre a conversa", duration: "5 min", section: "Faça Seu Melhor no Ministério", sectionKey: "ministry", imagePath: "/part-test.svg" }]
};
let revision = 0;
let state;
let outputResolution = "auto";
let widthLayout = "content";
let mediaTitle = "";
function setState(overlay, timer) {
  revision += 1;
  state = {
    revision,
    overlay: { visible: true, mode: "cover", performanceMode: "low", selectedPartId: "p1", speakers, activeSpeakerIndices: [], ...overlay },
    settings: { sourceLanguage: "pt", outputResolution, lowerThirdTwoLayout: widthLayout },
    meeting, timer: timer || { displayMode: "timer", remainingSeconds: 300 }, lastError: ""
  };
}
const scenes = {
  cover: () => setState({ mode: "cover" }),
  part: () => setState({ mode: "part" }),
  qr: () => setState({ mode: "qr", resource: { label: "Material para leitura complementar", title: "Um título de material muito longo que precisa caber na tela sem cortar nenhuma palavra", subtitle: "Subtítulo também bem longo para forçar o ajuste de fonte e conferir a área segura da cena do QR", url: "https://www.jw.org/pt/biblioteca/revistas/despertai-no4-2026/como-a-biblia-mudou-minha-vida/", caption: "Leia no JW.ORG" } }),
  clock: () => setState({ mode: "timer" }, { displayMode: "clock" }),
  speakers4: () => setState({ visible: false, mode: "cover", activeSpeakerIndices: [0, 1, 2, 3] }),
  // Título de mídia bem longo (perto do limite de 180 do editor):
  // comprimento como antes (ate a margem direita); metade e so a altura.
  mediaTitle: () => setState({ mode: "image", video: { mediaType: "image", url: "/part-test.svg", sessionId: "mt1", showTitle: true, sectionKey: "ministry", title: mediaTitle || "Como a confiança em Jeová ajuda a família a enfrentar tempos difíceis sem perder a alegria, a paz interior e a esperança nas promessas do Reino de Deus para o futuro" } })
};
const viewports = [["720p", 1280, 720], ["1080p", 1920, 1080], ["4k", 3840, 2160], ["ultrawide", 3440, 1440], ["retrato", 1080, 1920]];

(async () => {
  await new Promise((r) => server.listen(39659, "127.0.0.1", r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable(), args: ["--no-sandbox"] });
  const errors = [];
  try {
    for (const [vname, width, height] of viewports) {
      const page = await browser.newPage({ viewport: { width, height } });
      page.on("pageerror", (e) => errors.push(`${vname}: ${e}`));
      await page.route("**/api/**", async (route) => {
        const url = new URL(route.request().url()).pathname;
        const body = url === "/api/health" ? { ok: true, appName: "Meeting Panel", releaseVersion: "2.5.0" } : url === "/api/state" ? state : { ok: true, state };
        await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
      });
      for (const sname of Object.keys(scenes)) {
        scenes[sname]();
        await page.goto(`${base}/overlay.html`, { waitUntil: "domcontentloaded" });
        await page.waitForTimeout(650);
        const m = await page.evaluate(() => {
          const out = {
            W: innerWidth, H: innerHeight,
            scale: Number.parseFloat(getComputedStyle(document.body).getPropertyValue("--resolution-scale")),
            docX: document.documentElement.scrollWidth - innerWidth,
            docY: document.documentElement.scrollHeight - innerHeight,
            els: []
          };
          const sel = ".scene h1,.scene h2,.scene p,.scene output,.scene figure,.speaker-card,.media-title-lower-third,.qr-card,.timer-layout,.cover-copy,.part-copy,.part-image-wrap,.section-heading";
          for (const el of document.querySelectorAll(sel)) {
            const cs = getComputedStyle(el);
            if (cs.display === "none" || cs.visibility === "hidden") continue;
            const scene = el.closest(".scene");
            if (scene && getComputedStyle(scene).display === "none") continue;
            const r = el.getBoundingClientRect();
            if (!r.width && !r.height) continue;
            out.els.push({
              name: el.id ? `#${el.id}` : `.${String(el.className).split(" ")[0]}`,
              x: r.x, y: r.y, right: r.right, bottom: r.bottom,
              sw: el.scrollWidth, cw: el.clientWidth, sh: el.scrollHeight, ch: el.clientHeight,
              font: Number.parseFloat(cs.fontSize), text: (el.textContent || "").trim().slice(0, 40)
            });
          }
          return out;
        });
        const tag = `${vname}/${sname}`;
        const expectedScale = Math.min(width / 1920, height / 1080);
        assert.ok(Math.abs(m.scale - expectedScale) < 0.02, `${tag}: resolution scale ${m.scale} ≈ ${expectedScale.toFixed(3)}`);
        assert.ok(m.docX <= 0 && m.docY <= 0, `${tag}: no document overflow (${m.docX},${m.docY})`);
        assert.ok(m.els.length > 2, `${tag}: scene rendered (${m.els.length} elements)`);
        for (const e of m.els) {
          assert.ok(e.x >= -2 && e.y >= -2 && e.right <= m.W + 2 && e.bottom <= m.H + 2,
            `${tag}: ${e.name} inside viewport [${Math.round(e.x)},${Math.round(e.y)}..${Math.round(e.right)},${Math.round(e.bottom)}] "${e.text}"`);
          assert.ok(e.sw <= e.cw + 2, `${tag}: ${e.name} no horizontal clip (${e.sw}>${e.cw}) "${e.text}"`);
          // Cards/descriptions must never clip; other text may exceed its
          // line box by glyph overshoot only (tight line-height by design).
          if (e.name === ".speaker-card" || e.name === ".speaker-description") {
            assert.ok(e.sh <= e.ch + 2, `${tag}: ${e.name} not clipped (${e.sh}>${e.ch}) "${e.text}"`);
          }
        }
        // Safe area: visible content keeps >=2% margin on every side
        // (cover art may sit closer to the right edge by design: >=1.5%).
        const minX = Math.min(...m.els.map((e) => e.x)) / m.W;
        const minY = Math.min(...m.els.map((e) => e.y)) / m.H;
        const maxRight = Math.max(...m.els.map((e) => e.right)) / m.W;
        const maxBottom = Math.max(...m.els.map((e) => e.bottom)) / m.H;
        assert.ok(minX >= 0.02 && minY >= 0.015 && maxRight <= 0.985 && maxBottom <= 0.98,
          `${tag}: safe margins x=${minX.toFixed(3)} y=${minY.toFixed(3)} right=${maxRight.toFixed(3)} bottom=${maxBottom.toFixed(3)}`);
        // Portrait spends the height: cover stacks copy over art across
        // most of the frame (not a floating 16:9 band), part/QR/clock
        // type grows past the width-proportional size.
        if (vname === "retrato") {
          const span = (maxBottom - minY);
          if (sname === "cover") assert.ok(span > 0.8, `${tag}: cover uses portrait height (span ${span.toFixed(2)})`);
          if (sname === "part") {
            const title = m.els.find((e) => e.name === "#partTitle");
            assert.ok(title.font > m.W * 0.055, `${tag}: part title boosted (${title.font}px)`);
          }
          if (sname === "qr") assert.ok(span > 0.6, `${tag}: QR uses portrait height (span ${span.toFixed(2)})`);
          if (sname === "clock") {
            const display = m.els.find((e) => e.name === "#timerSceneDisplay");
            assert.ok(display.font > m.W * 0.18, `${tag}: clock boosted (${display.font}px)`);
          }
        }
        // Legibility floor relative to the design canvas dimension.
        const design = Math.min(m.W, m.H * 16 / 9);
        const floor = { clock: ["#timerSceneDisplay", 0.13], speakers4: [".speaker-name", 0.02], qr: ["#qrTitle", 0.025], part: ["#partTitle", 0.02] }[sname];
        if (floor) {
          const el = m.els.find((e) => e.name === floor[0]);
          assert.ok(el && el.font >= design * floor[1], `${tag}: ${floor[0]} legible (${el?.font}px >= ${(design * floor[1]).toFixed(0)}px)`);
        }
      }
      await page.close();
    }
    // Output preset must not double-count: preset == viewport keeps the
    // automatic scale; the tweak only applies when they differ.
    for (const [width, height, preset, expected] of [
      [1280, 720, "720p", 1280 / 1920],
      [3840, 2160, "4k", 2],
      [1920, 1080, "720p", 0.92],
      [1920, 1080, "4k", 1.08],
      [1920, 1080, "auto", 1]
    ]) {
      outputResolution = preset;
      scenes.cover();
      const page = await browser.newPage({ viewport: { width, height } });
      page.on("pageerror", (e) => errors.push(`preset ${preset}@${width}x${height}: ${e}`));
      await page.route("**/api/**", async (route) => {
        const url = new URL(route.request().url()).pathname;
        const body = url === "/api/health" ? { ok: true, appName: "Meeting Panel", releaseVersion: "2.5.0" } : url === "/api/state" ? state : { ok: true, state };
        await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
      });
      await page.goto(`${base}/overlay.html`, { waitUntil: "domcontentloaded" });
      await page.waitForTimeout(650);
      const scale = await page.evaluate(() =>
        Number.parseFloat(getComputedStyle(document.body).getPropertyValue("--resolution-scale")));
      assert.ok(Math.abs(scale - expected) < 0.02,
        `preset ${preset} @ ${width}x${height}: scale ${scale} ≈ ${expected.toFixed(3)}`);
      await page.close();
    }
    outputResolution = "auto";
    // Título da mídia: mesma configuração das lower thirds
    // (content = segue o texto, grid = grade cheia até a margem
    // direita, como antes); metade da tela é só o teto de ALTURA.
    const longTitle = "Como a confiança em Jeová ajuda a família a enfrentar tempos difíceis sem perder a alegria, a paz interior e a esperança nas promessas do Reino de Deus para o futuro";
    for (const [vname, width, height] of [["1080p", 1920, 1080], ["720p", 1280, 720], ["retrato", 1080, 1920], ["estreito", 800, 600]]) {
      const fonts = {};
      for (const layout of ["content", "grid"]) {
        for (const [kind, text] of [["curto", "Imagem da semana"], ["longo", longTitle]]) {
          widthLayout = layout;
          mediaTitle = text;
          scenes.mediaTitle();
          const page = await browser.newPage({ viewport: { width, height } });
          page.on("pageerror", (e) => errors.push(`mediaTitle ${vname}/${layout}/${kind}: ${e}`));
          await page.route("**/api/**", async (route) => {
            const url = new URL(route.request().url()).pathname;
            const body = url === "/api/health" ? { ok: true, appName: "Meeting Panel", releaseVersion: "2.5.0" } : url === "/api/state" ? state : { ok: true, state };
            await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
          });
          await page.goto(`${base}/overlay.html`, { waitUntil: "domcontentloaded" });
          await page.waitForFunction(() => !document.querySelector("#mediaTitleLowerThird").hidden);
          await page.waitForTimeout(650);
          const m = await page.evaluate(() => {
            const card = document.querySelector("#mediaTitleLowerThird");
            const title = document.querySelector("#mediaImageTitle");
            const label = document.querySelector("#mediaTitleSection");
            const r = card.getBoundingClientRect();
            const lineHeight = Number.parseFloat(getComputedStyle(title).lineHeight);
            return {
              W: innerWidth, cardW: r.width, cardH: r.height, left: r.left, right: r.right, bottom: r.bottom,
              layout: card.dataset.widthLayout,
              titleFont: Number.parseFloat(getComputedStyle(title).fontSize),
              labelFont: Number.parseFloat(getComputedStyle(label).fontSize),
              lines: Math.round(title.scrollHeight / lineHeight),
              clipped: title.scrollHeight > title.clientHeight + 2 || card.scrollHeight > card.clientHeight + 2
            };
          });
          const tag = `mediaTitle ${vname}/${layout}/${kind}`;
          assert.equal(m.layout, layout, `${tag}: layout aplicado`);
          const margin = Math.max(16, m.W * 0.04);
          assert.ok(m.cardW <= m.W - 2 * margin + 1, `${tag}: card ${Math.round(m.cardW)}px <= largura menos margens (${Math.round(m.W - 2 * margin)}px)`);
          assert.ok(m.right <= m.W - margin + 2 && m.bottom <= height + 2, `${tag}: borda direita sem passar da margem (${Math.round(m.right)}px)`);
          assert.ok(m.cardH <= height / 2 + 2, `${tag}: altura limitada a metade (${Math.round(m.cardH)}px)`);
          assert.ok(!m.clipped, `${tag}: sem corte de letras`);
          assert.ok(m.titleFont > m.labelFont, `${tag}: hierarquia título ${m.titleFont} > rótulo ${m.labelFont}`);
          if (layout === "grid") assert.ok(Math.abs(m.right - (m.W - margin)) <= 2, `${tag}: grade cheia termina na margem direita (${Math.round(m.right)}px)`);
          if (kind === "curto" && layout === "content") assert.ok(m.cardW < m.W / 2 - 40, `${tag}: segue o texto, não estica (${Math.round(m.cardW)}px)`);
          // Comprimento como antes: longo passa do meio da tela
          // (nunca preso em metade da largura) e a altura segue
          // limitada a metade, sem cortar nem virar parede.
          if (kind === "longo") {
            assert.ok(m.right > m.W * 0.75, `${tag}: longo passa do meio, ate perto da margem direita (${Math.round(m.right)}px de ${m.W}px)`);
            assert.ok(m.lines >= 2, `${tag}: texto longo em ${m.lines} linhas (fonte ${m.titleFont}px, altura ${Math.round(m.cardH)}px)`);
          }
          fonts[`${layout}/${kind}`] = m.titleFont;
          if (process.env.MEDIA_TITLE_SCREENSHOT_DIR) {
            await page.screenshot({ path: path.join(process.env.MEDIA_TITLE_SCREENSHOT_DIR, `media-title-${vname}-${layout}-${kind}.png`) });
          }
          await page.close();
        }
        // Fonte do longo encolhe só o bastante p/ o teto de altura,
        // mantendo leitura em TV (piso ~55% neste texto).
        assert.ok(fonts[`${layout}/longo`] >= fonts[`${layout}/curto`] * 0.55,
          `mediaTitle ${vname}/${layout}: fonte respeitada no texto longo (${fonts[`${layout}/curto`]} -> ${fonts[`${layout}/longo`]})`);
      }
    }
    widthLayout = "content";
    mediaTitle = "";
    assert.deepEqual(errors, [], `no page errors (${errors.join("; ")})`);
    console.log("Overlay resolution checks passed (720p, 1080p, 4K, ultrawide, portrait × cover/part/QR/clock/4 speakers/media title + title full-length-to-right-margin/height-capped/content/grid).");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
