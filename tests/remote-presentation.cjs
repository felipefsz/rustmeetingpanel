"use strict";
/* Remote apresentação 1:1 com o painel: cenas Capa/Parte/Ocultar +
   Cronômetro/QR (toggle, preenchido), mini-stage nomeado, dock de 5,
   fila de toques (coalescing, pendente, otimista+revert, Desfazer),
   selecionada ≠ no ar, Anterior=select, ensaio/lower third/vídeo
   pausado, somente-leitura e cronômetro travado quando não faz sentido.
   Servidor estático + API mockada stateful: node tests/remote-presentation.cjs */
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

// Timeout da fila é contrato (~8 s): conferido na fonte para o teste
// comportamental não esperar 8 s reais.
const remoteSource = fs.readFileSync(path.join(root, "remote.html"), "utf8");
assert.match(remoteSource, /setTimeout\(\(\) => ctl\.abort\(\), job\.opts\.timeoutMs \|\| 8000\)/, "timeout ~8s com AbortController");
assert.match(remoteSource, /action: "select"/, "Anterior/Desfazer usam action select");

function baseState() {
  return {
    revision: 1,
    profiles: [{ id: "prof1", name: "Congregação 1", color: "#2a6b77" }],
    activeProfileId: "prof1",
    operation: { rehearsal: false },
    overlay: { visible: true, mode: "part", selectedPartId: "p2", activePartId: "p2",
      speakers: [{ name: "Irmão A", description: "Leitura" }, { name: "Irmã B", description: "" }],
      activeSpeakerIndices: [], video: {}, resource: { title: "Material do QR" } },
    settings: { panelTheme: "light", nextCueBehavior: "preview" },
    timer: { status: "paused", displayMode: "timer", durationSeconds: 600, remainingSeconds: 420, elapsedSeconds: 180 },
    meeting: { dateRange: "15–21 de dezembro", publication: { label: "Apostila" },
      program: [
        { id: "p1", title: "Comentários iniciais", duration: "1 min", section: "Tesouros" },
        { id: "p2", title: "Joias espirituais", duration: "10 min", section: "Tesouros" },
        { id: "p3", title: "Leitura da Bíblia", duration: "4 min", section: "Tesouros" },
        { id: "p4", title: "Faça seu melhor no ministério", duration: "15 min", section: "Ministério" }
      ],
      songs: [{ number: 12, title: "Cântico 12" }],
      mediaLibrary: [{ id: "m1", title: "Vídeo da parte", url: "/x.mp4", duration: 95, partTitle: "Joias" }] }
  };
}

let state, role, delayMs, failNext, requests, sessionHits;
function resetMock(mutator) {
  state = baseState();
  mutator?.(state);
  role = "operate"; delayMs = 0; failNext = null; requests = []; sessionHits = 0;
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function applyPost(url, body) {
  const ov = state.overlay;
  state.revision++;
  if (url === "/api/action") {
    const parts = state.meeting.program;
    if (body.action === "hide") { ov.visible = false; ov.activeSpeakerIndices = []; ov.video = {}; }
    else if (["cover", "timer", "qr"].includes(body.action)) {
      ov.visible = true; ov.mode = body.action; ov.activeSpeakerIndices = []; ov.video = {};
      if (body.action === "cover" && body.coverDisplay) ov.coverDisplay = body.coverDisplay;
    } else if (body.action === "part") {
      ov.visible = true; ov.mode = "part"; ov.activeSpeakerIndices = []; ov.video = {};
      if (body.partId) { ov.selectedPartId = body.partId; ov.activePartId = body.partId; }
    } else if (body.action === "cancelPendingAutomation") {
      const tl = state.operation.timeline || (state.operation.timeline = {});
      if (body.kind === "cover") tl.pendingCoverAt = "";
      if (body.kind === "prepare") { tl.pendingPartId = ""; tl.pendingPrepareAt = ""; }
    } else if (body.action === "select") {
      ov.selectedPartId = body.partId; // só seleciona, não mexe no ar
    } else if (body.action === "nextCue") {
      const idx = parts.findIndex((p) => p.id === ov.selectedPartId);
      const next = parts[idx + 1];
      if (next) {
        ov.selectedPartId = next.id;
        if (state.settings?.nextCueBehavior === "air") {
          ov.visible = true; ov.mode = "part"; ov.activePartId = next.id;
          ov.activeSpeakerIndices = []; ov.video = {};
        }
      }
    }
  } else if (url === "/api/speaker") {
    const i = body.index;
    ov.activeSpeakerIndices = ov.activeSpeakerIndices.includes(i)
      ? ov.activeSpeakerIndices.filter((x) => x !== i)
      : [...ov.activeSpeakerIndices, i].sort();
    if (ov.activeSpeakerIndices.length) ov.visible = false;
  } else if (url === "/api/timer") {
    const t = state.timer;
    if (body.action === "adjust") { t.elapsedSeconds += body.value; t.remainingSeconds -= body.value; }
    else if (body.action === "reset") { t.status = "idle"; t.elapsedSeconds = 0; t.remainingSeconds = t.durationSeconds; }
    else if (body.action === "start") t.status = "running";
    else if (body.action === "pause") t.status = "paused";
  } else if (url === "/api/video") {
    if (body.action === "pause" && ov.video) ov.video.playing = false;
    if (body.action === "resume" && ov.video) ov.video.playing = true;
    if (body.action === "stop") ov.video = {};
    if (body.action === "seek" && ov.video) ov.video.currentTime = body.position;
    if (body.action === "volume" && ov.video) ov.video.volume = body.volume;
    if (body.action === "play") ov.video = { url: body.url, title: body.title, playing: true, sourceId: body.sourceId };
  }
}

async function mock(page) {
  await page.route("**/api/**", async (route) => {
    const req = route.request();
    const url = new URL(req.url()).pathname;
    if (url === "/api/events") {
      return route.fulfill({ status: 200, contentType: "text/event-stream", body: "event: ping\ndata: {}\n\n" });
    }
    if (url === "/api/session") {
      sessionHits++;
      return route.fulfill({ status: 200, contentType: "application/json",
        body: JSON.stringify({ local: false, role, sessionExpiresAt: Date.now() + 3600e3 }) });
    }
    if (req.method() === "POST") {
      const body = JSON.parse(req.postData() || "{}");
      requests.push({ url, body });
      if (delayMs) await sleep(delayMs);
      if (failNext) {
        const status = failNext; failNext = null;
        return route.fulfill({ status, contentType: "application/json",
          body: JSON.stringify({ ok: false, errorCode: "viewOnly", error: "Só ver" }) });
      }
      applyPost(url, body);
      return route.fulfill({ status: 200, contentType: "application/json",
        body: JSON.stringify({ ok: true, state }) });
    }
    route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(state) });
  });
}

const text = (page, sel) => page.evaluate((s) => document.querySelector(s)?.textContent.trim(), sel);
const pressed = (page, sel) => page.evaluate((s) => document.querySelector(s)?.getAttribute("aria-pressed"), sel);
async function waitText(page, sel, expected) {
  await page.waitForFunction(([s, e]) => document.querySelector(s)?.textContent.trim() === e, [sel, expected]);
}

(async () => {
  await new Promise((r) => server.listen(33571, r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable() });
  const errors = [];
  async function openPage(viewport = { width: 320, height: 640 }, locale = "pt-BR") {
    const page = await browser.newPage({ viewport, locale });
    page.on("pageerror", (e) => errors.push(e.message));
    await mock(page);
    await page.goto(`${base}/remote.html`);
    await page.waitForTimeout(450);
    return page;
  }
  try {
    /* 1. Cenas + mini-stage + dock em 320, parte no ar nomeada. */
    resetMock();
    let page = await openPage();
    assert.equal(await text(page, "#stageMode"), "No ar · Parte");
    assert.equal(await text(page, "#stageTitle"), "Joias espirituais");
    assert.equal(await text(page, "#onAir"), "No ar: Joias espirituais");
    assert.equal(await text(page, "#partHint"), "No ar · Joias espirituais", "Parte exibe a selecionada no ar");
    assert.equal(await pressed(page, "#partBtn"), "true");
    assert.equal(await pressed(page, "#hideBtn"), "false");
    const layout = await page.evaluate(() => {
      const box = (id) => document.getElementById(id).getBoundingClientRect();
      return {
        overflow: document.documentElement.scrollWidth - innerWidth,
        coverRowY: [box("coverYearTextBtn").top, box("coverBtn").top, box("yearTextBtn").top],
        partRowY: [box("partBtn").top, box("hideBtn").top],
        coverAbovePart: box("coverBtn").bottom <= box("partBtn").top + 1,
        secondaryBelow: box("timerBtn").top > box("partBtn").bottom - 1 && box("qrBtn").top === box("timerBtn").top,
        small: ["coverYearTextBtn", "coverBtn", "yearTextBtn", "partBtn", "hideBtn", "timerBtn", "qrBtn", "miniStage"]
          .filter((id) => box(id).height < 44)
      };
    });
    assert.equal(layout.overflow, 0, "overflow em 320");
    assert.ok(Math.max(...layout.coverRowY) - Math.min(...layout.coverRowY) < 2, "cenas de capa na mesma linha");
    assert.ok(Math.max(...layout.partRowY) - Math.min(...layout.partRowY) < 2, "Parte/Ocultar na mesma linha");
    assert.equal(layout.coverAbovePart, true, "capa acima de Parte/Ocultar (3 linhas de cenas)");
    assert.equal(layout.secondaryBelow, true, "Cronômetro/QR na linha secundária");
    assert.deepEqual(layout.small, [], "alvos das cenas ≥44px");
    // Dock fora do Início: 5 botões ícone+label, Parte ativa, Próxima nomeada.
    await page.click('[data-tab="parts"]');
    await page.waitForTimeout(250);
    const dock = await page.evaluate(() => [...document.querySelectorAll(".thumbbar button")].map((b) => ({
      id: b.id, label: b.querySelector(".dock-label")?.textContent, icon: Boolean(b.querySelector("svg")),
      h: b.getBoundingClientRect().height, w: b.getBoundingClientRect().width,
      active: b.classList.contains("active"), pressed: b.getAttribute("aria-pressed")
    })));
    assert.deepEqual(dock.map((d) => d.label), ["Iniciar", "Capa", "Parte", "Ocultar", "Próxima"]);
    assert.ok(dock.every((d) => d.icon && d.h >= 44 && d.w >= 44), `dock alvos/ícones ${JSON.stringify(dock)}`);
    assert.equal(dock.find((d) => d.id === "thumbPart").active, true);
    assert.equal(await text(page, "#thumbNextName"), "Leitura da", "Próxima com nome curto visível");
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth), 0);
    // Mini-stage leva à aba certa (parte → Partes, já estamos nela; volta e toca).
    await page.click('[data-tab="home"]');
    await page.click("#miniStage");
    await page.waitForTimeout(200);
    assert.equal(await page.evaluate(() => document.querySelector('[data-view="parts"]').hidden), false,
      "mini-stage de parte abre Partes");
    await page.click('[data-tab="home"]');

    /* 2. Retocar cena ativa oculta + Desfazer volta; capa preenchida. */
    await page.click("#partBtn");
    await waitText(page, "#toastMsg", "Ocultado");
    assert.equal(await pressed(page, "#hideBtn"), "true", "Ocultar ativo sem nada visível");
    assert.equal(await text(page, "#stageMode"), "Nada no ar");
    assert.equal(await page.evaluate(() => !document.getElementById("toastUndo").hidden), true, "Desfazer visível");
    await page.click("#toastUndo");
    await waitText(page, "#toastMsg", "Desfeito.");
    assert.equal(await pressed(page, "#partBtn"), "true", "Desfazer restaurou a parte");
    assert.deepEqual(requests.map((r) => r.body.action), ["hide", "part"]);
    await page.click("#coverBtn");
    await waitText(page, "#toastMsg", "Capa no ar");
    await page.waitForTimeout(350); // transição de fundo assenta
    const coverBg = await page.evaluate(() => getComputedStyle(document.getElementById("coverBtn")).backgroundColor);
    assert.equal(coverBg, "rgb(42, 107, 119)", "capa ativa preenchida teal");
    assert.equal(await text(page, "#stageTitle"), "15–21 de dezembro");
    await page.close();

    /* 3. Fila: coalescing ±1min, pendente, nada descartado. */
    resetMock();
    page = await openPage({ width: 390, height: 844 });
    delayMs = 400;
    await page.evaluate(() => {
      document.getElementById("timerPlus").click();
      document.getElementById("timerPlus").click();
      document.getElementById("timerPlus").click();
      document.getElementById("coverBtn").click();
    });
    await page.waitForTimeout(80);
    const pending = await page.evaluate(() => ({
      plus: document.getElementById("timerPlus").getAttribute("aria-busy"),
      plusSpin: Boolean(document.querySelector("#timerPlus .spin")),
      cover: document.getElementById("coverBtn").getAttribute("aria-busy")
    }));
    assert.deepEqual(pending, { plus: "true", plusSpin: true, cover: "true" }, "botões tocados pendentes");
    await page.waitForFunction(() => !document.querySelector("button.pending"), null, { timeout: 5000 });
    delayMs = 0;
    assert.deepEqual(requests.map((r) => [r.url, r.body.action, r.body.value || ""]),
      [["/api/timer", "adjust", 60], ["/api/timer", "adjust", 120], ["/api/action", "cover", ""]],
      "coalescing 60+120 e capa enfileirada sem descarte");
    // Fila cheia avisa em vez de descartar em silêncio.
    requests = []; delayMs = 500;
    await page.evaluate(() => {
      ["coverBtn", "partBtn", "hideBtn", "timerBtn", "qrBtn", "homeNext", "timerToggle"]
        .forEach((id) => document.getElementById(id).click());
    });
    await waitText(page, "#toastMsg", "Muitos toques de uma vez — aguarde um instante.");
    await page.waitForFunction(() => !document.querySelector("button.pending"), null, { timeout: 8000 });
    delayMs = 0;
    await page.close();

    /* 4. Otimista reverte em erro; 403 chama loadSession → banner. */
    resetMock();
    page = await openPage({ width: 390, height: 844 });
    const sessionsBefore = sessionHits;
    delayMs = 350; failNext = 403; role = "view";
    await page.click("#qrBtn");
    await page.waitForTimeout(80);
    assert.equal(await pressed(page, "#qrBtn"), "true", "feedback otimista imediato");
    await page.waitForFunction(() => document.getElementById("qrBtn").getAttribute("aria-pressed") === "false");
    delayMs = 0;
    assert.ok(sessionHits > sessionsBefore, "403 chamou loadSession");
    await page.waitForFunction(() => !document.getElementById("readonlyBanner").hidden);
    assert.equal(await page.evaluate(() => document.getElementById("coverBtn").disabled), true);
    assert.equal(await page.evaluate(() => document.getElementById("miniStage").disabled), false,
      "mini-stage (navegação) livre no somente-leitura");
    await page.close();

    /* 5. Selecionada ≠ no ar; Anterior=select; Próxima preparar + desfazer. */
    resetMock((s) => { s.overlay.selectedPartId = "p3"; });
    page = await openPage({ width: 390, height: 844 });
    await page.click('[data-tab="parts"]');
    await page.waitForTimeout(200);
    const partStates = await page.evaluate(() => [...document.querySelectorAll("#parts .item")].map((el) => ({
      title: el.querySelector(".t").textContent, active: el.classList.contains("active"),
      selected: el.classList.contains("selected"),
      chips: [...el.querySelectorAll(".chip-tag")].map((c) => c.textContent)
    })));
    assert.deepEqual(partStates[1], { title: "Joias espirituais", active: true, selected: false, chips: ["no ar"] });
    assert.deepEqual(partStates[2], { title: "Leitura da Bíblia", active: false, selected: true, chips: ["selecionada"] });
    assert.equal(await pressed(page, "#partBtn"), "false", "selecionada ≠ ativa: Parte não pressionada");
    assert.equal(await text(page, "#nextPartLabel"), "Preparar próxima: Faça seu melhor no ministério");
    // Parte p2 no ar + p3 selecionada: passo guiado coerente com o ar
    // (Atualizar), nunca "Mostrar capa" com parte exibida.
    assert.equal(await text(page, "#homeNextKind"), "Atualizar parte", "passo guiado: selecionada ≠ no ar");
    await page.click("#prevPart");
    await waitText(page, "#toastMsg", "Selecionada: Joias espirituais");
    assert.deepEqual(requests.at(-1).body, { action: "select", partId: "p2" }, "Anterior só seleciona");
    assert.equal(state.overlay.activePartId, "p2");
    await page.click("#prevPart");
    await waitText(page, "#toastMsg", "Selecionada: Comentários iniciais");
    assert.equal(await page.evaluate(() => document.getElementById("prevPart").disabled), true,
      "Anterior desabilitado na primeira");
    await page.click("#nextPart");
    await waitText(page, "#toastMsg", "Próxima preparada: Joias espirituais");
    await page.click("#toastUndo");
    await waitText(page, "#toastMsg", "Desfeito.");
    assert.deepEqual(requests.at(-1).body, { action: "select", partId: "p1" }, "Desfazer da próxima volta a seleção");
    // Foco/scroll: estado só de cronômetro não re-renderiza a lista.
    await page.evaluate(() => {
      const item = document.querySelectorAll("#parts .item")[1];
      item.dataset.mark = "keep";
      item.focus();
      document.getElementById("timerPlus").click();
    });
    await page.waitForTimeout(400);
    const focusKept = await page.evaluate(() => ({
      same: document.activeElement?.dataset?.mark === "keep",
      connected: document.querySelector('[data-mark="keep"]') === document.activeElement
    }));
    assert.deepEqual(focusKept, { same: true, connected: true }, "lista não re-renderizou com só timer");
    await page.close();

    /* 6. Sem settings no estado, Próxima não inventa preparar/exibir. */
    resetMock((s) => { delete s.settings; });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await text(page, "#nextPartLabel"), "Próxima: Leitura da Bíblia");
    assert.equal(await text(page, "#homeNextKind"), "Ocultar parte", "passo guiado sem settings: parte no ar oculta");
    await page.close();

    /* 7. Ensaio nunca diz "No ar"; lower third conta; vídeo pausado qualifica. */
    resetMock((s) => {
      s.operation.rehearsal = true;
      s.overlay = { ...s.overlay, visible: true, mode: "cover", activeSpeakerIndices: [], video: {} };
    });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await text(page, "#stageMode"), "Ensaio: Capa");
    assert.equal(await text(page, "#onAir"), "Ensaio: Capa");
    assert.ok(!(await text(page, "#stageMode")).includes("No ar"));
    await page.close();

    resetMock((s) => {
      s.overlay = { ...s.overlay, visible: false, mode: "cover", activeSpeakerIndices: [0], video: {} };
    });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await text(page, "#stageMode"), "No ar · Lower third");
    assert.equal(await text(page, "#stageTitle"), "Irmão A");
    assert.equal(await text(page, "#onAir"), "No ar: Lower third: Irmão A");
    assert.equal(await pressed(page, "#hideBtn"), "false", "lower third no ar: Ocultar não ativo");
    await page.click("#miniStage");
    await page.waitForTimeout(200);
    assert.equal(await page.evaluate(() => document.querySelector('[data-view="more"]').hidden), false,
      "mini-stage lower third abre Mais");
    // Ocultar limpa o lower third; Desfazer restaura o snapshot.
    await page.click('[data-tab="home"]');
    await page.click("#hideBtn");
    await waitText(page, "#toastMsg", "Ocultado");
    assert.equal(await pressed(page, "#hideBtn"), "true");
    await page.click("#toastUndo");
    await waitText(page, "#toastMsg", "Desfeito.");
    assert.equal(await text(page, "#stageTitle"), "Irmão A", "Desfazer restaurou o lower third");
    assert.deepEqual(requests.map((r) => [r.url, r.body.action]),
      [["/api/action", "hide"], ["/api/action", "hide"], ["/api/speaker", "toggle"]]);
    await page.close();

    resetMock((s) => {
      s.overlay = { ...s.overlay, visible: true, mode: "video",
        video: { url: "/x.mp4", title: "Vídeo da parte", playing: false, sourceId: "m1", sessionId: "vid1" } };
    });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await text(page, "#stageMode"), "No ar · Vídeo pausado");
    assert.equal(await text(page, "#onAir"), "Vídeo pausado: Vídeo da parte");
    assert.equal(await pressed(page, "#hideBtn"), "false");
    assert.equal(await page.evaluate(() => document.getElementById("badgeMedia").getAttribute("aria-label")), "mídia pausada");
    await page.close();

    /* 8. Cronômetro: relógio trava, zerado trava, Zerar confirma. */
    resetMock((s) => { s.timer = { status: "idle", displayMode: "clock", durationSeconds: 600, remainingSeconds: 600, elapsedSeconds: 0 }; });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await text(page, "#clockState"), "Hora atual");
    for (const id of ["timerToggle", "timerMinus", "timerPlus", "timerReset"]) {
      assert.equal(await page.evaluate((i) => document.getElementById(i).disabled, id), true, `clock trava ${id}`);
    }
    await page.close();

    resetMock((s) => { s.timer = { status: "idle", displayMode: "timer", durationSeconds: 600, remainingSeconds: 600, elapsedSeconds: 0 }; });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await page.evaluate(() => document.getElementById("timerReset").disabled), true, "zerado parado: Zerar off");
    assert.equal(await page.evaluate(() => document.getElementById("timerMinus").disabled), false);
    await page.close();

    resetMock();
    page = await openPage({ width: 1280, height: 800 });
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth), 0, "sem overflow em 1280");
    await page.click("#timerReset");
    assert.equal(await text(page, "#timerReset"), "Confirmar zerar?");
    assert.equal(requests.length, 0, "1º toque não zera");
    await page.click("#timerReset");
    await page.waitForFunction(() => document.getElementById("timerReset").disabled);
    assert.deepEqual(requests.map((r) => r.body.action), ["reset"]);
    await page.close();

    /* 9. Automação armada visível e cancelável (capa e preparar). */
    resetMock((s) => {
      s.operation.timeline = { phase: "waiting", activeItemId: "p2",
        pendingCoverAt: "2026-12-19T19:00:05-03:00", pendingPartId: "", pendingPrepareAt: "" };
    });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await page.evaluate(() => document.getElementById("pendingAutomation").hidden), false);
    assert.equal(await text(page, "#pendingAutomationText"), "A seguir automático: capa");
    await page.click("#pendingAutomationCancel");
    await waitText(page, "#toastMsg", "Automação cancelada.");
    assert.deepEqual(requests.at(-1).body, { action: "cancelPendingAutomation", kind: "cover" });
    await page.waitForFunction(() => document.getElementById("pendingAutomation").hidden);
    await page.close();

    resetMock((s) => {
      s.operation.timeline = { phase: "running", activeItemId: "p2", segmentElapsedSeconds: 120,
        pendingCoverAt: "", pendingPartId: "p3", pendingPrepareAt: "2026-12-19T19:01:00-03:00" };
    });
    page = await openPage({ width: 390, height: 844 });
    assert.equal(await text(page, "#pendingAutomationText"),
      "A seguir automático: preparar Leitura da Bíblia");
    await page.click("#pendingAutomationCancel");
    await waitText(page, "#toastMsg", "Automação cancelada.");
    assert.deepEqual(requests.at(-1).body, { action: "cancelPendingAutomation", kind: "prepare" });
    assert.equal(state.operation.timeline.segmentElapsedSeconds, 120, "cancelar não contamina o segmento");
    assert.equal(state.overlay.activePartId, "p2", "cancelar não mexe no ar");
    await page.close();

    /* 10. Transporte da mídia no ar: seek −10/+15, slider de posição,
       volume com debounce, dono do áudio; imagem e somente-leitura
       não mostram controle (projeção só-ver nem traz posição/volume). */
    const videoAir = (extra = {}) => (s) => {
      s.overlay = { ...s.overlay, visible: true, mode: "video",
        video: { url: "/x.mp4", title: "Vídeo da parte", playing: false, status: "paused",
          mediaType: "video", sourceId: "m1", sessionId: "vid1", currentTime: 60,
          duration: 180, volume: 80, audioOwner: "overlay", ...extra } };
    };
    resetMock(videoAir());
    page = await openPage({ width: 390, height: 844 });
    await page.click('[data-tab="media"]');
    await page.waitForTimeout(200);
    const transport = await page.evaluate(() => {
      const box = (id) => document.getElementById(id).getBoundingClientRect();
      return {
        hidden: document.getElementById("mediaTransport").hidden,
        title: document.getElementById("transportTitle").textContent,
        owner: document.getElementById("transportOwner").textContent,
        time: document.getElementById("transportTime").textContent,
        seek: document.getElementById("seekRange").value,
        seekMax: document.getElementById("seekRange").max,
        seekLabel: document.getElementById("seekRange").getAttribute("aria-label"),
        seekText: document.getElementById("seekRange").getAttribute("aria-valuetext"),
        volume: document.getElementById("volumeRange").value,
        volumeLabel: document.getElementById("volumeRange").getAttribute("aria-label"),
        small: ["seekBack", "seekForward", "seekRange", "volumeRange"]
          .filter((id) => box(id).height < 44 || box(id).width < 44),
        overflow: document.documentElement.scrollWidth - innerWidth
      };
    });
    assert.deepEqual(transport, {
      hidden: false, title: "Vídeo da parte", owner: "Som pelo overlay (OBS)",
      time: "01:00 / 03:00", seek: "60", seekMax: "180",
      seekLabel: "Posição da mídia no ar", seekText: "01:00 de 03:00",
      volume: "80", volumeLabel: "Volume da mídia no ar", small: [], overflow: 0
    }, `transporte ${JSON.stringify(transport)}`);
    await page.click("#seekForward");
    await page.waitForFunction(() => document.getElementById("transportTime").textContent === "01:15 / 03:00");
    assert.deepEqual(requests.at(-1).body, { action: "seek", position: 75, sessionId: "vid1" }, "+15s com sessão");
    await page.click("#seekBack");
    await page.waitForFunction(() => document.getElementById("transportTime").textContent === "01:05 / 03:00");
    assert.deepEqual(requests.at(-1).body, { action: "seek", position: 65, sessionId: "vid1" }, "−10s com sessão");
    // Teclado no slider: seta = passo de 5 s e envia no change.
    await page.focus("#seekRange");
    await page.keyboard.press("ArrowRight");
    await page.waitForFunction(() => document.getElementById("transportTime").textContent === "01:10 / 03:00");
    assert.deepEqual(requests.at(-1).body, { action: "seek", position: 70, sessionId: "vid1" }, "seta do teclado busca +5s");
    // Volume: arrastar gera input repetido, mas só o valor final sai.
    const volumeRequestsBefore = requests.filter((r) => r.body.action === "volume").length;
    await page.evaluate(() => {
      const range = document.getElementById("volumeRange");
      range.focus();
      for (const value of ["60", "50", "40"]) {
        range.value = value;
        range.dispatchEvent(new Event("input", { bubbles: true }));
      }
      range.dispatchEvent(new Event("change", { bubbles: true }));
    });
    await page.waitForFunction(() => document.getElementById("transportVolume").textContent === "40%");
    await page.waitForTimeout(250); // debounce de 120 ms não pode duplicar
    const volumeRequests = requests.filter((r) => r.body.action === "volume");
    assert.equal(volumeRequests.length, volumeRequestsBefore + 1, "volume coalescido num envio só");
    assert.deepEqual(volumeRequests.at(-1).body, { action: "volume", volume: 40, sessionId: "vid1" });
    await page.close();

    // Imagem no ar: sem posição nem som — transporte some.
    resetMock((s) => {
      s.overlay = { ...s.overlay, visible: true, mode: "image",
        video: { url: "/x.jpg", title: "Imagem", playing: false, mediaType: "image", sessionId: "img1" } };
    });
    page = await openPage({ width: 390, height: 844 });
    await page.click('[data-tab="media"]');
    assert.equal(await page.evaluate(() => document.getElementById("mediaTransport").hidden), true,
      "imagem não mostra seek/volume");
    await page.close();

    // Somente-leitura: não controla nem vê valor inventado.
    resetMock(videoAir());
    role = "view";
    page = await openPage({ width: 390, height: 844 });
    await page.click('[data-tab="media"]');
    await page.waitForTimeout(200);
    assert.equal(await page.evaluate(() => document.getElementById("mediaTransport").hidden), true,
      "somente-leitura sem transporte");
    assert.equal(requests.filter((r) => ["seek", "volume"].includes(r.body.action)).length, 0);
    await page.close();

    // EN do transporte (labels, dono do áudio, valuetext).
    resetMock(videoAir({ audioOwner: "panel" }));
    page = await openPage({ width: 390, height: 844 }, "en-US");
    await page.click('[data-tab="media"]');
    await page.waitForTimeout(200);
    const transportEn = await page.evaluate(() => ({
      group: document.getElementById("mediaTransport").getAttribute("aria-label"),
      owner: document.getElementById("transportOwner").textContent,
      seekLabel: document.getElementById("seekRange").getAttribute("aria-label"),
      seekText: document.getElementById("seekRange").getAttribute("aria-valuetext"),
      back: document.getElementById("seekBack").getAttribute("aria-label"),
      volumeLabel: document.getElementById("volumeRange").getAttribute("aria-label")
    }));
    assert.deepEqual(transportEn, {
      group: "Media on air", owner: "Sound from the panel",
      seekLabel: "Position of the media on air", seekText: "01:00 of 03:00",
      back: "Back 10 seconds", volumeLabel: "Volume of the media on air"
    }, `transporte EN ${JSON.stringify(transportEn)}`);
    await page.close();

    /* 11. EN pelo MobileKit.i18n. */
    resetMock();
    page = await openPage({ width: 390, height: 844 }, "en-US");
    assert.equal(await text(page, "#coverBtn .scene-label"), "Show cover");
    assert.equal(await text(page, "#hideBtn .scene-label"), "Hide");
    assert.equal(await text(page, "#stageMode"), "On air · Part");
    assert.equal(await text(page, "#coverYearTextBtn .scene-label"), "Show cover + year text");
    assert.equal(await text(page, "#yearTextBtn .scene-label"), "Show year text");
    await page.close();

    assert.deepEqual(errors, [], `erros de página: ${errors}`);
    console.log("remote-presentation: ok (cenas, mini-stage, dock, fila/coalescing/undo, selecionada≠no ar, ensaio/LT/vídeo, transporte seek/volume, readonly, timer, EN)");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((e) => { console.error(e); process.exit(1); });
