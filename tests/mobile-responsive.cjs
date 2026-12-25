"use strict";
/* Remote + app mobile: tema por aparelho, nav/top menu animados e layout
   celular pequeno → tablet → paisagem. Servidor estático + API mockada:
     npm run test:mobile */
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");

const root = path.join(__dirname, "..", "src", "web");
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png" };
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(new URL(req.url, "http://x").pathname);
  const file = path.join(root, url);
  if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
    res.writeHead(404); return res.end("nf");
  }
  res.writeHead(200, { "content-type": types[path.extname(file)] || "application/octet-stream" });
  fs.createReadStream(file).pipe(res);
});

const state = {
  revision: 1,
  profiles: [{ id: "p1", name: "Congregação 1", color: "#2a6b77" }],
  activeProfileId: "p1",
  operation: { rehearsal: true },
  overlay: { visible: true, mode: "part", selectedPartId: "p1", activePartId: "p1",
    speakers: [{ name: "Irmão A", description: "Leitura" }], activeSpeakerIndices: [], video: {} },
  settings: { panelTheme: "light" }, // tema do PC NÃO pode mandar no aparelho
  timer: { status: "running", displayMode: "timer", durationSeconds: 600, startedAt: new Date().toISOString() },
  meeting: { dateRange: "15–21 de dezembro", publication: { label: "Apostila" },
    program: [
      { id: "p1", title: "Comentários iniciais", duration: "1 min", section: "Tesouros" },
      { id: "p2", title: "Joias espirituais com um título bem longo para testar duas linhas", duration: "10 min", section: "Tesouros" }
    ],
    songs: [{ number: 12, title: "Cântico 12" }],
    mediaLibrary: [{ id: "m1", title: "Vídeo da parte", url: "/x.mp4", duration: 95, partTitle: "Joias" }] }
};
let appStatus = { port: 9387, version: "2.5.0", uptimeSeconds: 3600, lanEnabled: true, lanBound: true,
  lanUrl: "http://192.168.0.10:9387", mdnsEnabled: false, profiles: state.profiles, activeProfileId: "p1",
  meeting: { type: "midweek", week: 51, year: 2026, dateRange: "15–21 de dezembro", publicationTitle: "Apostila" },
  operation: { rehearsal: true }, overlay: { visible: true },
  mediaDownload: {}, obs: { enabled: false }, obsConfig: {}, logLines: ["start"] };

async function mock(page, role) {
  await page.route("**/api/**", async (route) => {
    const url = new URL(route.request().url()).pathname;
    if (url === "/api/events") {
      return route.fulfill({ status: 200, contentType: "text/event-stream", body: "event: ping\ndata: {}\n\n" });
    }
    const body = url === "/api/session"
      ? { local: false, role: role || "operate", sessionExpiresAt: Date.now() + 3600e3 }
      : url === "/api/app/status" ? appStatus
      : url === "/api/pair/devices" ? { devices: [] }
      : url === "/api/obs/scenes" ? { scenes: [] }
      : state;
    route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
  });
}

const VIEWPORTS = [
  [320, 640], [360, 740], [390, 844], [430, 932], [600, 900],
  [768, 1024], [834, 1112], [1024, 768], [1280, 800], [844, 390]
];

(async () => {
  await new Promise((r) => server.listen(36441, r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable() });
  try {
    for (const pageName of ["remote.html", "app.html"]) {
      for (const [w, h] of VIEWPORTS) {
        for (const scheme of ["light", "dark"]) {
          const page = await browser.newPage({ viewport: { width: w, height: h }, colorScheme: scheme, locale: "pt-BR" });
          const errors = [];
          page.on("pageerror", (e) => errors.push(e.message));
          await mock(page);
          await page.goto(`${base}/${pageName}`);
          await page.waitForTimeout(450);
          const m = await page.evaluate(() => ({
            overflow: document.documentElement.scrollWidth - innerWidth,
            theme: document.documentElement.dataset.theme || "system",
            small: [...document.querySelectorAll("button, a.btn")]
              .filter((el) => el.offsetParent && el.getBoundingClientRect().height < 43.5)
              .map((el) => el.id || el.textContent.trim().slice(0, 24))
          }));
          assert.equal(m.overflow, 0, `${pageName} ${w}x${h} ${scheme}: overflow ${m.overflow}px`);
          assert.deepEqual(m.small, [], `${pageName} ${w}x${h} ${scheme}: alvos <44px ${m.small}`);
          assert.deepEqual(errors, [], `${pageName} ${w}x${h}: ${errors}`);
          // Tema do PC (light no estado) não sobrescreve o aparelho.
          assert.equal(m.theme, "system", `${pageName}: panelTheme vazou para o aparelho`);
          await page.close();
        }
      }
    }

    // Tema independente: escolher escuro persiste e sobrevive a reload,
    // mesmo com o PC em claro; sistema volta a seguir o aparelho.
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, colorScheme: "light", locale: "pt-BR" });
    await mock(page);
    await page.goto(`${base}/remote.html`);
    await page.waitForTimeout(400);
    await page.click("#topMenuBtn");
    await page.click('#topMenu [data-theme-choice="dark"]');
    await page.waitForTimeout(350);
    assert.equal(await page.evaluate(() => document.documentElement.dataset.theme), "dark");
    assert.equal(await page.evaluate(() => localStorage.getItem("mp-device-theme")), "dark");
    assert.equal(await page.evaluate(() => document.body.classList.contains("dock-on")), false,
      "dock não pode duplicar o Início");
    await page.reload(); await page.waitForTimeout(400);
    assert.equal(await page.evaluate(() => document.documentElement.dataset.theme), "dark", "tema não persistiu");
    // Nav: indicador desliza (transform muda), título contextual, dock fora do início.
    const before = await page.evaluate(() =>
      getComputedStyle(document.querySelector(".tab-thumb")).transform);
    await page.click('[data-tab="parts"]');
    await page.waitForTimeout(400);
    const after = await page.evaluate(() => ({
      thumb: getComputedStyle(document.querySelector(".tab-thumb")).transform,
      title: document.getElementById("viewTitle").textContent,
      dock: document.body.classList.contains("dock-on"),
      badge: !document.getElementById("badgeParts").hidden
    }));
    assert.notEqual(after.thumb, before, "indicador da nav não deslizou");
    assert.equal(after.title, "Partes");
    assert.equal(after.dock, true);
    assert.equal(after.badge, true, "badge de parte no ar ausente");
    // Busca em partes + um X só.
    await page.fill("#partsSearch", "joias");
    await page.waitForTimeout(150);
    const visible = await page.evaluate(() =>
      [...document.querySelectorAll("#parts .item")].filter((el) => !el.hidden).length);
    assert.equal(visible, 1);
    await page.close();

    // Somente-leitura: controles desabilitados de verdade, tema/nav livres.
    const ro = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(ro, "view");
    await ro.goto(`${base}/remote.html`);
    await ro.waitForTimeout(500);
    const roState = await ro.evaluate(() => ({
      timer: document.getElementById("timerToggle").disabled,
      tab: document.querySelector('[data-tab="media"]').disabled
    }));
    assert.equal(roState.timer, true, "view deveria desabilitar o cronômetro");
    assert.equal(roState.tab, false, "view não pode travar a navegação");
    await ro.close();

    // App: abas completas e tema próprio.
    const app = await browser.newPage({ viewport: { width: 768, height: 1024 }, colorScheme: "dark", locale: "pt-BR" });
    await mock(app);
    await app.goto(`${base}/app.html`);
    await app.waitForTimeout(500);
    for (const tab of ["pair", "server", "more", "home"]) {
      await app.click(`[data-tab="${tab}"]`);
      await app.waitForTimeout(320);
      const shown = await app.evaluate((t) =>
        !document.querySelector(`.view[data-view="${t}"]`).hidden, tab);
      assert.equal(shown, true, `app: vista ${tab} não abriu`);
    }
    await app.click('[data-tab="more"]');
    await app.click('.view[data-view="more"] [data-theme-choice="light"]');
    await app.waitForTimeout(350);
    assert.equal(await app.evaluate(() => document.documentElement.dataset.theme), "light");
    await app.close();
    // Idioma: sem escolha no aparelho segue o servidor (EN mesmo com
    // o celular em PT); meio/fim de semana e papel não se perdem;
    // status por código; seletor PT/EN persiste no aparelho.
    appStatus = { ...appStatus, sourceLanguage: "en",
      meeting: { type: "weekend", week: 51, year: 2026, dateRange: "Dec 19-20", publicationTitle: "Watchtower" },
      mediaDownload: { status: "running", percent: 42 } };
    const en = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(en);
    await en.goto(`${base}/app.html`);
    await en.waitForTimeout(1200); // follow-server reload
    const enState = await en.evaluate(() => ({
      lang: document.documentElement.lang,
      week: document.getElementById("meetingWeek").textContent,
      download: document.getElementById("download").textContent,
      mdns: document.body.innerText.includes("mDNS"),
      hub: /\bhub\b/i.test(document.body.innerText)
    }));
    assert.equal(enState.lang, "en", `app seguiu o servidor: ${JSON.stringify(enState)}`);
    assert.match(enState.week, /Weekend · Week 51\/2026/, enState.week);
    assert.match(enState.download, /Downloading · 42%/, enState.download);
    assert.equal(enState.mdns, false, "jargão mDNS na tela");
    await en.click("#topMenuBtn");
    await en.click('#topMenu [data-lang-choice="pt"]');
    await en.waitForTimeout(900);
    assert.equal(await en.evaluate(() => localStorage.getItem("mp-device-lang")), "pt");
    assert.equal(await en.evaluate(() => document.documentElement.lang), "pt-BR",
      "escolha do aparelho vence o servidor");
    await en.close();

    appStatus = { ...appStatus, sourceLanguage: "pt", mediaDownload: {},
      meeting: { type: "midweek", week: 51, year: 2026, dateRange: "15–21 de dezembro", publicationTitle: "Apostila" } };
    // Top bar: app 320 ⋮/hero/perfil/ENSAIO dentro da viewport (claro+escuro);
    // remote 390 header compacto, selos críticos numa linha, perfil no ⋮.
    const printDir = process.env.MP_PRINT_DIR;
    if (printDir) fs.mkdirSync(printDir, { recursive: true });
    for (const scheme of ["light", "dark"]) {
      const p320 = await browser.newPage({ viewport: { width: 320, height: 640 }, colorScheme: scheme, locale: "pt-BR" });
      await mock(p320);
      await p320.goto(`${base}/app.html`);
      await p320.waitForTimeout(500);
      const m = await p320.evaluate(() => {
        const r = (id) => { const b = document.getElementById(id).getBoundingClientRect();
          return { left: b.left, right: b.right, width: b.width, height: b.height,
            visible: b.width > 0 && getComputedStyle(document.getElementById(id)).display !== "none" }; };
        const hero = document.querySelector(".hero").getBoundingClientRect();
        return { hero: { left: hero.left, right: hero.right }, btn: r("topMenuBtn"),
          profile: r("profileSeal"), air: r("airSeal"),
          airText: document.getElementById("airSeal").textContent,
          overflow: document.documentElement.scrollWidth - innerWidth };
      });
      assert.ok(m.hero.left >= 0 && m.hero.right <= 320, `app 320 ${scheme}: hero fora ${JSON.stringify(m.hero)}`);
      assert.ok(m.btn.left >= 0 && m.btn.right <= 320 && m.btn.width >= 44 && m.btn.height >= 44,
        `app 320 ${scheme}: ⋮ inalcançável ${JSON.stringify(m.btn)}`);
      assert.ok(m.profile.visible && m.profile.right <= 320, `app 320 ${scheme}: perfil sumiu/estourou`);
      assert.ok(m.air.visible && ["ENSAIO", "REHEARSAL"].includes(m.airText), `app 320 ${scheme}: selo ENSAIO ${m.airText}`);
      assert.equal(m.overflow, 0);
      if (printDir && scheme === "light") await p320.screenshot({ path: path.join(printDir, "app-top-320.png") });
      await p320.close();
    }
    for (const w of [390, 600, 768, 1280]) {
      const pg = await browser.newPage({ viewport: { width: w, height: 800 }, locale: "pt-BR" });
      await mock(pg);
      await pg.goto(`${base}/app.html`);
      await pg.waitForTimeout(400);
      const hero = await pg.evaluate(() => { const b = document.querySelector(".hero").getBoundingClientRect();
        const btn = document.getElementById("topMenuBtn").getBoundingClientRect();
        return { left: b.left, right: b.right, btnRight: btn.right }; });
      assert.ok(hero.left >= 0 && hero.right <= w && hero.btnRight <= w, `app ${w}: hero/⋮ fora ${JSON.stringify(hero)}`);
      await pg.close();
    }
    const r390 = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(r390);
    await r390.goto(`${base}/remote.html`);
    await r390.waitForTimeout(600);
    const rm = await r390.evaluate(() => {
      const vis = (id) => { const el = document.getElementById(id);
        return getComputedStyle(el).display !== "none" && el.getBoundingClientRect().width > 0; };
      const tops = ["connSeal", "onAir", "rehearsalSeal"].map((id) =>
        Math.round(document.getElementById(id).getBoundingClientRect().top));
      return { headerH: document.querySelector("header").getBoundingClientRect().height,
        tops, profileVis: vis("profileSeal"), connTextVis: vis("connLabel"),
        connAria: document.getElementById("connSeal").getAttribute("aria-label"),
        menuAria: document.getElementById("topMenuBtn").getAttribute("aria-label"),
        onAirVis: vis("onAir"), rehearsalVis: vis("rehearsalSeal"),
        overflow: document.documentElement.scrollWidth - innerWidth };
    });
    assert.ok(rm.headerH <= 110, `remote 390: header ${rm.headerH}px`);
    assert.ok(Math.max(...rm.tops) - Math.min(...rm.tops) <= 8, `remote 390: selos fora de uma linha ${rm.tops}`);
    assert.equal(rm.profileVis, false, "remote 390: perfil deveria sair da linha");
    assert.equal(rm.connTextVis, false, "remote 390: conexão ok deveria ser só ponto");
    assert.equal(rm.connAria, "Conectado");
    assert.match(rm.menuAria, /Congregação 1/, "nome do perfil acessível no ⋮");
    assert.ok(rm.onAirVis && rm.rehearsalVis, "remote 390: no-ar/ensaio sempre visíveis");
    assert.equal(rm.overflow, 0);
    if (printDir) await r390.screenshot({ path: path.join(printDir, "remote-top-390.png") });
    await r390.close();
    // Conexão caída ≤390: texto volta (crítico), ainda numa linha.
    const rDown = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(rDown);
    await rDown.route("**/api/state", (route) => route.abort());
    await rDown.route("**/api/events", (route) => route.abort());
    await rDown.goto(`${base}/remote.html`);
    await rDown.waitForTimeout(700);
    const down = await rDown.evaluate(() => ({
      label: document.getElementById("connLabel").textContent,
      labelVis: getComputedStyle(document.getElementById("connLabel")).display !== "none",
      headerH: document.querySelector("header").getBoundingClientRect().height }));
    assert.equal(down.labelVis, true, `remote 390 caída: texto sumiu ${JSON.stringify(down)}`);
    assert.ok(down.headerH <= 150, `remote 390 caída: header ${down.headerH}px`);
    await rDown.close();
    // ≥600 mantém a informação: perfil visível com alvo ≥44 e texto da conexão.
    const r600 = await browser.newPage({ viewport: { width: 600, height: 900 }, locale: "pt-BR" });
    await mock(r600);
    await r600.goto(`${base}/remote.html`);
    await r600.waitForTimeout(600);
    const wide = await r600.evaluate(() => { const p = document.getElementById("profileSeal");
      return { profileH: p.getBoundingClientRect().height,
        profileVis: getComputedStyle(p).display !== "none",
        connTextVis: getComputedStyle(document.getElementById("connLabel")).display !== "none" }; });
    assert.ok(wide.profileVis && wide.profileH >= 44 && wide.connTextVis,
      `remote 600: informação/alvo ${JSON.stringify(wide)}`);
    await r600.close();

    // Fonte por aparelho: small/large mudam o rem computado na hora,
    // persistem, sincronizam entre abas do mesmo aparelho, não vazam
    // para outro contexto, large não estoura 320 e small mantém ≥44px.
    for (const pageName of ["remote.html", "app.html"]) {
      const ctx = await browser.newContext({ viewport: { width: 320, height: 640 }, locale: "pt-BR" });
      const fp = await ctx.newPage();
      await mock(fp);
      await fp.goto(`${base}/${pageName}`);
      await fp.waitForTimeout(450);
      const measure = () => fp.evaluate(() => ({
        scale: document.documentElement.dataset.fontScale,
        html: parseFloat(getComputedStyle(document.documentElement).fontSize),
        body: parseFloat(getComputedStyle(document.body).fontSize),
        overflow: document.documentElement.scrollWidth - innerWidth,
        saved: localStorage.getItem("mp-device-font-scale"),
        segs: [...document.querySelectorAll("[data-font-seg]")].map((seg) => seg.dataset.choice),
        pressed: [...document.querySelectorAll('[data-font-choice][aria-pressed="true"]')]
          .map((b) => b.dataset.fontChoice),
        small: [...document.querySelectorAll("button, a.btn")]
          .filter((el) => el.getClientRects().length && el.getBoundingClientRect().height < 43.5)
          .map((el) => el.id || el.textContent.trim().slice(0, 24))
      }));
      let fm = await measure();
      assert.equal(fm.scale, "normal", `${pageName}: fonte padrão ${fm.scale}`);
      assert.equal(fm.html, 16); assert.equal(fm.body, 15);
      assert.deepEqual(fm.segs, ["normal", "normal"], `${pageName}: 2 segmented de fonte`);
      await fp.click("#topMenuBtn");
      await fp.click('#topMenu [data-font-choice="large"]');
      await fp.waitForTimeout(150);
      fm = await measure();
      assert.equal(fm.scale, "large"); assert.equal(fm.saved, "large");
      assert.equal(fm.html, 18, `${pageName}: html large ${fm.html}`);
      assert.ok(fm.body > 15, `${pageName}: body large ${fm.body}`);
      assert.equal(fm.overflow, 0, `${pageName} 320 large: overflow ${fm.overflow}px`);
      assert.deepEqual(fm.segs, ["large", "large"], `${pageName}: segmented dessincronizados`);
      assert.deepEqual(fm.pressed, ["large", "large"]);
      await fp.click('#topMenu [data-font-choice="small"]');
      await fp.waitForTimeout(150);
      fm = await measure();
      assert.equal(fm.scale, "small"); assert.equal(fm.saved, "small");
      assert.ok(Math.abs(fm.html - 14.4) < 0.01, `${pageName}: html small ${fm.html}`);
      assert.ok(fm.body < 15, `${pageName}: body small ${fm.body}`);
      assert.deepEqual(fm.small, [], `${pageName} small: alvos <44px ${fm.small}`);
      // Aba Mais também troca (e sincroniza o menu), persiste no reload.
      await fp.click("#topMenuBtn");
      await fp.click('[data-tab="more"]');
      await fp.waitForTimeout(350);
      await fp.click('.view[data-view="more"] [data-font-choice="large"]');
      await fp.waitForTimeout(150);
      fm = await measure();
      assert.equal(fm.scale, "large", `${pageName}: fonte pela aba Mais`);
      assert.deepEqual(fm.segs, ["large", "large"]);
      await fp.reload(); await fp.waitForTimeout(450);
      fm = await measure();
      assert.equal(fm.scale, "large", `${pageName}: fonte não persistiu`);
      assert.equal(fm.html, 18);
      // Outra aba do mesmo aparelho segue via evento storage.
      const fp2 = await ctx.newPage();
      await mock(fp2);
      await fp2.goto(`${base}/${pageName}`);
      await fp2.waitForTimeout(400);
      await fp.evaluate(() => MobileKit.setFontChoice("small"));
      await fp2.waitForFunction(() => document.documentElement.dataset.fontScale === "small");
      await ctx.close();
      // Outro aparelho/contexto: sem vazamento da escolha.
      const other = await browser.newContext({ viewport: { width: 320, height: 640 }, locale: "pt-BR" });
      const op = await other.newPage();
      await mock(op);
      await op.goto(`${base}/${pageName}`);
      await op.waitForTimeout(400);
      const om = await op.evaluate(() => ({
        scale: document.documentElement.dataset.fontScale,
        saved: localStorage.getItem("mp-device-font-scale") }));
      assert.equal(om.scale, "normal", `${pageName}: fonte vazou p/ outro contexto`);
      assert.equal(om.saved, null);
      await other.close();
    }

    if (printDir) {
      for (const [file, pageName, scheme] of [
        ["remote.png", "remote.html", "light"], ["remote-dark.png", "remote.html", "dark"],
        ["app.png", "app.html", "light"]]) {
        const shot = await browser.newPage({ viewport: { width: 390, height: 844 }, colorScheme: scheme, locale: "pt-BR" });
        await mock(shot);
        await shot.goto(`${base}/${pageName}`);
        await shot.waitForTimeout(600);
        await shot.screenshot({ path: path.join(printDir, file) });
        await shot.close();
      }
    }

    console.log("mobile-responsive: ok (remote+app, 10 viewports × claro/escuro, tema/fonte/nav/readonly)");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((e) => { console.error(e); process.exit(1); });
