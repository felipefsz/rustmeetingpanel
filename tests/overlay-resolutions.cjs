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
let activeMeeting = meeting;
const weekendMeeting = {
  year: 2026, week: 2, type: "weekend", dateRange: "5–11 de janeiro",
  bibleReading: "“Os justos possuirão a terra e viverão nela para sempre, com paz abundante e alegria, porque Jeová ama a justiça e não abandonará os seus leais em nenhum momento da vida deles” — Salmo 37:28, 29",
  publication: { title: "A Sentinela", period: "Novembro de 2026", coverPath: "/cover-test.svg" },
  program: [
    // Discurso editado ganha study:{} — ícone segue o antigo (neutro).
    { id: "weekend-2026-2-talk", number: 1, title: "1. Discurso Público", detail: "", duration: "30 min", section: "Discurso Público", sectionKey: "neutral", imagePath: "", study: {} },
    { id: "weekend-2026-2-study", number: 2, title: "2. Estudo de A Sentinela", detail: "Objetivo do estudo", duration: "60 min", section: "Estudo de A Sentinela", sectionKey: "neutral", imagePath: "/part-test.svg", study: { book: "A Sentinela", chapter: "", subject: "", title: "Continue a confiar em Jeová em tempos difíceis", imagePath: "/part-test.svg" } }
  ]
};
let outputResolution = "auto";
let widthLayout = "content";
let mediaTitle = "";
function setState(overlay, timer) {
  revision += 1;
  state = {
    revision,
    overlay: { visible: true, mode: "cover", performanceMode: "low", selectedPartId: "p1", speakers, activeSpeakerIndices: [], ...overlay },
    settings: { sourceLanguage: "pt", outputResolution, lowerThirdTwoLayout: widthLayout },
    meeting: activeMeeting, timer: timer || { displayMode: "timer", remainingSeconds: 300 }, lastError: ""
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
      const heights = {};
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
          heights[`${layout}/${kind}`] = m.cardH;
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
      assert.ok(Math.abs(heights["content/curto"] - heights["grid/curto"]) <= 2,
        `mediaTitle ${vname}: altura padrão = grade cheia (${Math.round(heights["content/curto"])}px x ${Math.round(heights["grid/curto"])}px)`);
    }
    widthLayout = "content";
    mediaTitle = "";

    // Frente B: altura padrão (content) = grade cheia nas lower
    // thirds; entrada/saída na mesma velocidade rápida (380ms);
    // capa da Sentinela encolhe só a citação, com paridade no
    // preview; cena da parte do estudo mostra o ícone watchtower.
    async function openOverlay(tag, viewport = { width: 1920, height: 1080 }) {
      const page = await browser.newPage({ viewport });
      page.on("pageerror", (e) => errors.push(`${tag}: ${e}`));
      await page.route("**/api/**", async (route) => {
        const url = new URL(route.request().url()).pathname;
        const body = url === "/api/health" ? { ok: true, appName: "Meeting Panel", releaseVersion: "2.5.0" } : url === "/api/state" ? state : { ok: true, state };
        await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
      });
      await page.goto(`${base}/overlay.html`, { waitUntil: "domcontentloaded" });
      await page.waitForTimeout(650);
      return page;
    }
    const shortSpeakers = [
      { name: "Maria Silva", description: "Dirigente" },
      { name: "João Santos", description: "Ajudante" }
    ];
    for (const [count, withDesc] of [[1, true], [2, true], [1, false]]) {
      const measured = {};
      for (const layout of ["content", "grid"]) {
        widthLayout = layout;
        setState({ visible: false, mode: "cover", speakers: shortSpeakers.map((sp) => withDesc ? sp : { name: sp.name, description: "" }), activeSpeakerIndices: count === 1 ? [0] : [0, 1] });
        const page = await openOverlay(`lt-height ${count}/${withDesc}/${layout}`);
        measured[layout] = await page.evaluate(() => [...document.querySelectorAll(".speaker-card.is-visible")]
          .map((card) => ({ w: card.getBoundingClientRect().width, h: card.getBoundingClientRect().height })));
        if (count === 1 && withDesc && layout === "content") {
          const totals = await page.evaluate(() => {
            const total = (els) => Math.max(...els.flatMap((el) => el.getAnimations()
              .map((a) => { const t = a.effect.getTiming(); return (t.delay || 0) + (t.duration || 0); })));
            document.body.dataset.motion = "full"; // cena roda em performance low (motion off)
            const card = document.querySelector(".speaker-card.is-visible");
            const parts = [card, card.querySelector(".speaker-accent"), card.querySelector(".speaker-name"),
              card.querySelector(".speaker-description"), card.querySelector(".speaker-rule")];
            card.classList.remove("is-entering", "is-exiting"); void card.offsetWidth;
            card.classList.add("is-entering");
            const enter = total(parts);
            card.classList.remove("is-entering"); void card.offsetWidth;
            card.classList.add("is-exiting");
            const exit = total(parts);
            return { enter, exit };
          });
          assert.ok(Math.abs(totals.enter - 380) <= 1 && Math.abs(totals.exit - 380) <= 1,
            `lower third entrada/saída mesma velocidade rápida 380ms (entrou ${totals.enter}ms, saiu ${totals.exit}ms)`);
        }
        await page.close();
      }
      assert.equal(measured.content.length, count, `lt ${count}: cards content`);
      measured.content.forEach((card, index) => {
        assert.ok(Math.abs(card.h - measured.grid[index].h) <= 2,
          `lower third ${count} desc=${withDesc}: altura padrão ${Math.round(card.h)}px = grade cheia ${Math.round(measured.grid[index].h)}px`);
      });
      if (count === 1) assert.ok(measured.grid[0].w > measured.content[0].w + 100,
        `lower third 1: grade cheia só muda a largura (${Math.round(measured.content[0].w)}px -> ${Math.round(measured.grid[0].w)}px)`);
    }
    widthLayout = "content";

    // Título de mídia (fallback CSS): entrada = saída = 380ms.
    mediaTitle = "Imagem da semana";
    scenes.mediaTitle();
    {
      const page = await openOverlay("media-title-motion");
      const totals = await page.evaluate(() => {
        const total = (els) => Math.max(...els.flatMap((el) => el.getAnimations()
          .map((a) => { const t = a.effect.getTiming(); return (t.delay || 0) + (t.duration || 0); })));
        const card = document.querySelector("#mediaTitleLowerThird");
        window.PanelMotion?.cancel(card);
        document.body.dataset.motion = "full";
        document.body.dataset.motionEngine = "css";
        card.hidden = true; void card.offsetWidth; card.hidden = false;
        const parts = [card, card.querySelector(".media-title-accent"), card.querySelector(".media-title-label"),
          card.querySelector(".media-title-copy h2"), card.querySelector(".media-title-rule")];
        const enter = total(parts);
        card.classList.add("is-exiting");
        const exit = total(parts);
        return { enter, exit };
      });
      assert.ok(Math.abs(totals.enter - 380) <= 1 && Math.abs(totals.exit - 380) <= 1,
        `título entrada/saída mesma velocidade rápida 380ms (entrou ${totals.enter}ms, saiu ${totals.exit}ms)`);
      await page.close();
    }
    mediaTitle = "";

    // Capa da Sentinela: fit só na citação + paridade do preview.
    activeMeeting = weekendMeeting;
    scenes.cover();
    {
      const page = await openOverlay("weekend-cover");
      const cover = await page.evaluate((meetingArg) => {
        const font = (sel) => Number.parseFloat(getComputedStyle(document.querySelector(sel)).fontSize);
        const copy = document.querySelector(".cover-copy");
        const overlayFonts = {
          label: font("[data-cover-label]"), date: font("[data-cover-date]"),
          scripture: font("[data-cover-scripture]"), publication: font("[data-cover-publication]"),
          clipped: copy.scrollHeight > copy.clientHeight + 2,
          coverType: document.querySelector("#coverScene").dataset.coverType
        };
        // Preview do painel: mesmo renderer, canvas 16:9 pequeno.
        const preview = document.createElement("div");
        preview.className = "meeting-cover-preview";
        preview.style.cssText = "position:fixed;left:0;top:0;width:430px;visibility:hidden";
        preview.style.setProperty("--cover-type-scale", "0.94");
        preview.innerHTML = `<div class="cover-output-frame" data-cover-frame><div class="cover-layout">
          <div class="cover-copy"><p class="cover-label" data-cover-label></p><h1 data-cover-date></h1>
          <div class="cover-reading"><p data-cover-reading-label></p><strong data-cover-scripture></strong></div>
          <div class="cover-rule"></div><p class="cover-publication" data-cover-publication></p></div>
          <figure class="cover-art-wrap"><img data-cover-image alt=""></figure></div></div>`;
        document.body.append(preview);
        window.MeetingCoverRenderer.render(preview, meetingArg, {
          weekendLabel: "Reunião do fim de semana", studyText: "Texto de estudo", watchtowerStudy: "ESTUDO DE A SENTINELA"
        });
        const pfont = (sel) => Number.parseFloat(getComputedStyle(preview.querySelector(sel)).fontSize);
        const pcopy = preview.querySelector(".cover-copy");
        const previewFonts = {
          label: pfont("[data-cover-label]"), date: pfont("[data-cover-date]"),
          scripture: pfont("[data-cover-scripture]"), publication: pfont("[data-cover-publication]"),
          clipped: pcopy.scrollHeight > pcopy.clientHeight + 2
        };
        preview.remove();
        return { overlayFonts, previewFonts };
      }, weekendMeeting);
      const base94 = { label: 38 * 0.94, date: 100 * 0.94, publication: 36 * 0.94 };
      assert.equal(cover.overlayFonts.coverType, "weekend", "capa Sentinela marcada weekend");
      for (const key of ["label", "date", "publication"]) {
        assert.ok(Math.abs(cover.overlayFonts[key] - base94[key]) <= 1,
          `capa Sentinela: ${key} não encolhe (${cover.overlayFonts[key]}px ≈ ${base94[key].toFixed(1)}px)`);
      }
      assert.ok(cover.overlayFonts.scripture < 72 * 0.94 - 2 && cover.overlayFonts.scripture >= 22 * 0.94 - 1,
        `capa Sentinela: só a citação encolhe (${cover.overlayFonts.scripture}px)`);
      assert.equal(cover.overlayFonts.clipped, false, "capa Sentinela sem corte");
      assert.equal(cover.previewFonts.clipped, false, "preview da capa Sentinela sem corte");
      for (const key of ["label", "date", "scripture", "publication"]) {
        assert.ok(Math.abs(cover.previewFonts[key] - cover.overlayFonts[key]) <= 1,
          `preview paridade ${key}: ${cover.previewFonts[key]}px = overlay ${cover.overlayFonts[key]}px`);
      }
      await page.close();
    }

    // Capa portrait estreita: escala portrait (largura/1080) vence e
    // render/ResizeObserver do renderer não voltam p/ a escala cheia.
    {
      const page = await openOverlay("weekend-cover-portrait", { width: 720, height: 1280 });
      await page.waitForTimeout(400);
      const fonts = await page.evaluate(() => {
        const font = (sel) => Number.parseFloat(getComputedStyle(document.querySelector(sel)).fontSize);
        return { label: font("[data-cover-label]"), date: font("[data-cover-date]") };
      });
      const portraitScale = 0.94 * (720 / 1080);
      assert.ok(Math.abs(fonts.date - 100 * portraitScale) <= 1,
        `capa portrait: data na escala portrait (${fonts.date}px ≈ ${(100 * portraitScale).toFixed(1)}px, não ${(100 * 0.94).toFixed(1)}px)`);
      assert.ok(Math.abs(fonts.label - 38 * portraitScale) <= 1,
        `capa portrait: rótulo na escala portrait (${fonts.label}px)`);
      await page.close();
    }

    // Cena mostrar parte: só estudo da Sentinela com ícone watchtower
    // novo; discurso volta ao antigo (neutro), títulos numerados.
    for (const [partId, expected, expectedTitle] of [["weekend-2026-2-study", "watchtower", "2. Estudo de A Sentinela"], ["weekend-2026-2-talk", "neutral", "1. Discurso Público"]]) {
      setState({ mode: "part", selectedPartId: partId });
      const page = await openOverlay(`part-icon ${partId}`);
      const icon = await page.evaluate(() => {
        const el = document.querySelector("#sectionIcon");
        const glyph = getComputedStyle(el.querySelector(".official-icon-glyph"), "::before").content;
        return {
          section: el.dataset.section,
          glyphCode: glyph && glyph.length >= 2 ? glyph.codePointAt(1) : 0,
          fallbackSvg: Boolean(el.querySelector(".icon-fallback svg")),
          title: document.querySelector("#partTitle")?.textContent || ""
        };
      });
      assert.equal(icon.section, expected, `ícone da parte ${partId}: ${icon.section}`);
      assert.equal(icon.glyphCode, expected === "watchtower" ? 0xe890 : 0xe658,
        `glifo ${expected} U+${icon.glyphCode.toString(16).toUpperCase()}`);
      assert.equal(icon.fallbackSvg, true, `fallback desenhado ${expected} presente`);
      assert.equal(icon.title, expectedTitle, `título padrão da parte ${partId}`);
      await page.close();
    }
    activeMeeting = meeting;
    assert.deepEqual(errors, [], `no page errors (${errors.join("; ")})`);
    console.log("Overlay resolution checks passed (720p, 1080p, 4K, ultrawide, portrait × cover/part/QR/clock/4 speakers/media title + title full-length/height-capped + altura padrão=grade cheia LT/título + entrada/saída 380ms + capa Sentinela fit só citação/preview paridade + ícone watchtower).");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
