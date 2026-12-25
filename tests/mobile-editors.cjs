"use strict";
/* Editores mobile 1:1 (v2.7.0): Mostrar mídias com título, lower thirds
   editáveis, cântico inicial, escolher semana com semanas atípicas
   marcadas (assembleia/congresso/Celebração/visita) e "Escolher semana"
   centrado no painel estreito. Quem pode operar edita; só-ver não.
   Servidor estático + API mockada: npm run test:mobile-editors
   Prints (opcional): MP_PRINTS=~/workspace/your_files/prints-2.7.0 */
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");

const root = path.join(__dirname, "..", "src", "web");
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript",
  ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png",
  ".txt": "text/plain", ".woff": "font/woff", ".woff2": "font/woff2",
  ".webmanifest": "application/manifest+json" };
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(new URL(req.url, "http://x").pathname);
  const file = path.join(root, url === "/" ? "panel.html" : url);
  if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) {
    res.writeHead(404); return res.end("nf");
  }
  res.writeHead(200, { "content-type": types[path.extname(file)] || "application/octet-stream" });
  fs.createReadStream(file).pipe(res);
});

const pad = (n) => String(n).padStart(2, "0");
const iso = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
const addDays = (d, n) => new Date(d.getFullYear(), d.getMonth(), d.getDate() + n);
const today = new Date();
const monday = addDays(today, -((today.getDay() + 6) % 7));
const thursday = addDays(monday, 3);
const firstThursday = addDays(new Date(thursday.getFullYear(), 0, 4),
  -((new Date(thursday.getFullYear(), 0, 4).getDay() + 6) % 7) + 3);
const isoWeek = 1 + Math.round((thursday - firstThursday) / 604800000);
const visitWeek = `${thursday.getFullYear()}-W${pad(isoWeek)}`;
const isoWeekOf = (d) => {
  const th = addDays(d, -((d.getDay() + 6) % 7) + 3);
  const first = addDays(new Date(th.getFullYear(), 0, 4),
    -((new Date(th.getFullYear(), 0, 4).getDay() + 6) % 7) + 3);
  return { year: th.getFullYear(), week: 1 + Math.round((th - first) / 604800000) };
};
const visitOnly = isoWeekOf(addDays(monday, 14)); // visita sem assembleia/congresso
const assemblyDate = iso(addDays(monday, 5));           // sábado desta semana
const conventionDate = iso(addDays(monday, 11));        // sexta da próxima
const memorialDate = iso(addDays(monday, 23));

function makeState() {
  return {
    revision: 1, language: "pt", startup: { status: "ready" },
    profiles: [{ id: "p1", name: "Congregação 1", color: "#2a6b77" }],
    activeProfileId: "p1",
    operation: { rehearsal: false },
    settings: { sourceLanguage: "pt", panelTheme: "light", speakerSlotCount: 2,
      lowerThirdLayout: "split", lowerThirdLongName: "shrink",
      speakerPositions: ["left", "center", "right", "right"],
      circuitVisitWeek: visitWeek, conventionDate: "", assemblyDate: "", memorialDate: "" },
    overlay: { visible: false, mode: "cover", selectedPartId: "p1", activePartId: "",
      speakers: [{ name: "Irmão A", description: "Leitura", showDescription: true },
                 { name: "", description: "", showDescription: true },
                 { name: "", description: "", showDescription: true },
                 { name: "", description: "", showDescription: true }],
      activeSpeakerIndices: [], activeSpeakerIndex: 0, resource: { title: "", url: "" },
      video: { url: "", title: "", playing: false, sourceId: "", sessionId: "", showTitle: false } },
    timer: { status: "paused", displayMode: "timer", durationSeconds: 600,
      remainingSeconds: 600, elapsedSeconds: 0 },
    meeting: { year: thursday.getFullYear(), week: isoWeek, type: "weekend",
      dateRange: "Semana de teste", publication: { label: "A Sentinela", title: "A Sentinela" },
      program: [{ id: "p1", title: "Discurso público", duration: "30 min", section: "Fim de semana" }],
      openingSong: { number: 49, title: "Cântico 49", occurrence: 0, url: "/s49.mp4" },
      songs: [{ number: 49, title: "Cântico 49", occurrence: 0, url: "/s49.mp4" }],
      watchtower: { songs: [{ number: 101, title: "Cântico 101", occurrence: 2, url: "/s101.mp4" }] },
      // Biblioteca oficial real: id official-<sourceId>, source "official"
      // (sem flag official — esse é do cliente) e contexto completo.
      mediaLibrary: [
        { id: "official-image-p1-0", sourceId: "image-p1-0", source: "official",
          type: "image", role: "illustration", occurrence: 2, title: "Imagem da parte",
          url: "/img.jpg", poster: "/img.jpg", partId: "p1", partTitle: "Discurso público",
          groupTitle: "Fim de semana", description: "Ilustração do discurso",
          sectionKey: "weekend", sortOrder: 0, sourceOrder: 10, available: true },
        { id: "official-video-wt-1", sourceId: "video-wt-1", source: "official",
          type: "video", role: "video", occurrence: 0, title: "Vídeo da parte",
          url: "/vid.mp4", duration: 95, partId: "wt", partTitle: "Sentinela",
          groupTitle: "Estudo", description: "Vídeo do estudo",
          sortOrder: 1, sourceOrder: 20, available: true }
      ] },
    // mediaItems do perfil: manual + playlist do painel, cópia editada
    // do vídeo oficial (vence pelo sourceId) e itens que não são desta
    // congregação/semana (não podem aparecer).
    mediaItems: [
      { id: "media-override1", sourceId: "video-wt-1", source: "official",
        type: "video", role: "video", occurrence: 0, title: "Vídeo editado no painel",
        url: "/vid-editado.mp4", duration: 95, partId: "wt", partTitle: "Sentinela",
        groupTitle: "Estudo", description: "Vídeo do estudo", sortOrder: 1,
        scope: `${thursday.getFullYear()}-${pad(isoWeek)}`, meetingType: "weekend",
        profileId: "p1", available: true },
      { id: "media-manual1", sourceId: "", source: "manual", type: "image",
        title: "Manual do painel", url: "/manual.jpg", sortOrder: 50,
        scope: `${thursday.getFullYear()}-${pad(isoWeek)}`, meetingType: "weekend",
        profileId: "p1", available: true },
      { id: "media-playlist1", sourceId: "", source: "playlist", type: "video",
        role: "playlist", title: "Playlist do painel", url: "/playlist.mp4",
        sortOrder: 51, scope: `${thursday.getFullYear()}-${pad(isoWeek)}`,
        meetingType: "weekend", profileId: "p1", available: true },
      { id: "media-other-profile", sourceId: "", source: "manual", type: "image",
        title: "De outra congregação", url: "/outra.jpg", sortOrder: 52,
        scope: `${thursday.getFullYear()}-${pad(isoWeek)}`, meetingType: "weekend",
        profileId: "p2", available: true },
      { id: "media-other-week", sourceId: "", source: "manual", type: "image",
        title: "De outra semana", url: "/semana.jpg", sortOrder: 53,
        scope: "2000-01", meetingType: "weekend", profileId: "p1", available: true }
    ]
  };
}
const calendar = { memorialDate, memorialDays: 23, events: [
  { kind: "assembly", date: assemblyDate, label: "CE-021 A", venue: "Salão de Assembleias" },
  { kind: "convention", date: conventionDate, endDate: iso(addDays(monday, 13)), label: "" }
] };

let state, posts, savedSeq, calendarOverride;
async function mock(page, role, mutate, calendarData) {
  state = makeState(); posts = []; savedSeq = 0;
  calendarOverride = calendarData || null;
  if (mutate) mutate(state);
  // Só-ver recebe a projeção do servidor: sem mediaItems.
  if (role === "view") delete state.mediaItems;
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url()).pathname;
    const json = (body) => route.fulfill({ status: 200,
      contentType: "application/json", body: JSON.stringify(body) });
    if (url === "/api/events") {
      return route.fulfill({ status: 200, contentType: "text/event-stream",
        body: "event: ping\ndata: {}\n\n" });
    }
    if (url === "/api/session") return json({ local: false, role, sessionExpiresAt: Date.now() + 3600e3 });
    if (url === "/api/calendar") return json({ ok: true, calendar: calendarOverride || calendar });
    if (url === "/api/song-catalog") return json({ ok: true, songs: [
      { number: 7, title: "Cântico 7 — Jeová é nosso Rei" },
      { number: 49, title: "Cântico 49" }] });
    if (url === "/api/health") return json({ ok: true, appName: "Meeting Panel", releaseVersion: "2.7.0" });
    if (request.method() === "POST") {
      const body = JSON.parse(request.postData() || "{}");
      posts.push({ url, body });
      state.revision += 1;
      if (url === "/api/video" && body.action === "play") {
        // Servidor: video.sourceId = id do item de referência.
        state.overlay.video = { url: body.url, title: body.title, playing: true,
          sourceId: body.id || body.sourceId, sessionId: "sess-1",
          mediaType: body.type || "video", showTitle: false };
        state.overlay.visible = true; state.overlay.mode = body.type === "image" ? "image" : "video";
      }
      if (url === "/api/video" && body.action === "setTitle") {
        state.overlay.video.showTitle = body.visible === true;
      }
      if (url === "/api/video" && body.action === "stop") {
        state.overlay.video = { url: "", title: "", playing: false, sourceId: "", sessionId: "", showTitle: false };
        state.overlay.visible = false;
      }
      if (url === "/api/speaker" && body.action === "update") {
        Object.assign(state.overlay.speakers[body.index],
          { name: body.name, description: body.description, showDescription: body.showDescription });
      }
      if (url === "/api/speaker" && body.action === "set") {
        state.overlay.activeSpeakerIndices = body.indices;
      }
      if (url === "/api/speaker" && body.action === "layout") {
        Object.assign(state.settings, body);
      }
      if (url === "/api/media" && body.action === "save") {
        // Como o servidor: id vazio cria item novo em mediaItems;
        // id existente substitui. A lista mesclada tem de refletir.
        const item = { ...body, available: true,
          scope: `${thursday.getFullYear()}-${pad(isoWeek)}`,
          meetingType: "weekend", profileId: "p1" };
        delete item.action;
        if (body.id) {
          item.id = body.id;
          const at = state.mediaItems.findIndex((i) => i.id === body.id);
          if (at >= 0) state.mediaItems[at] = item; else state.mediaItems.push(item);
        } else {
          item.id = "media-saved" + (++savedSeq);
          state.mediaItems.push(item);
        }
      }
      if (url === "/api/media" && body.action === "delete") {
        state.mediaItems = state.mediaItems.filter((i) => i.id !== body.id);
      }
      if (url === "/api/weekend-opening-song") {
        state.meeting.openingSong = body.number
          ? { number: body.number, title: "Cântico " + body.number, occurrence: 0, url: "/s.mp4" } : null;
      }
      return json({ ok: true, state });
    }
    return json(state);
  });
}
const findPost = (url, pred) => posts.find((p) => p.url === url && (!pred || pred(p.body)));

(async () => {
  await new Promise((r) => server.listen(38763, r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable() });
  const prints = process.env.MP_PRINTS;
  if (prints) fs.mkdirSync(prints, { recursive: true });
  const shot = async (page, name) => {
    if (prints) await page.screenshot({ path: path.join(prints, name) });
  };
  try {
    // ---------- Operar: edita tudo ----------
    const page = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    const errors = [];
    page.on("pageerror", (e) => errors.push(e.message));
    await mock(page, "operate");
    await page.goto(`${base}/remote.html`);
    await page.waitForTimeout(600);

    // Escolher semana: calendário com marcas + legenda + toque nomeia.
    await page.click("#chooseWeekBtn");
    await page.waitForTimeout(300);
    await page.click('[data-week-mode="date"]');
    await page.waitForTimeout(400);
    const legend = await page.textContent("#weekCalendarRemote .ui-calendar-legend");
    for (const label of ["Visita do viajante", "Assembleia"]) {
      assert.ok(legend.includes(label), `legenda sem ${label}: ${legend}`);
    }
    assert.ok(await page.locator("#weekCalendarRemote tr.has-mark").count() >= 1,
      "semana atípica sem tinta");
    await page.click(`#weekCalendarRemote [data-date="${assemblyDate}"]`);
    await page.waitForTimeout(200);
    const note = await page.textContent("#weekCalendarRemote .ui-calendar-note");
    assert.ok(note.includes("Assembleia") && note.includes("CE-021 A"),
      `toque não nomeou a assembleia: ${note}`);
    await shot(page, "remote-semana-marcas.png");
    // Semana de assembleia: confirmação antes, cancelar não carrega.
    await page.click("#weekLoadBtn");
    await page.waitForTimeout(400);
    assert.equal(await page.evaluate(() =>
      document.getElementById("specialWeekDialogRemote").open), true,
      "semana atípica sem confirmação no remote");
    assert.equal(await page.evaluate(() =>
      document.getElementById("weekDialog").open), true,
      "remote fechou o seletor atrás da confirmação");
    assert.ok((await page.textContent("#specialWeekMessageRemote")).includes("Assembleia"),
      "confirmação não nomeou a assembleia");
    assert.equal(findPost("/api/refresh"), undefined, "carregou sem confirmar");
    // Cancelar volta ao seletor com a seleção intacta + toast, sem postar.
    await page.click("#specialWeekCancelRemote");
    await page.waitForTimeout(300);
    assert.equal(findPost("/api/refresh"), undefined, "cancelar carregou a semana");
    assert.equal(await page.evaluate(() =>
      document.getElementById("weekDialog").open), true,
      "cancelar não voltou ao seletor no remote");
    assert.equal(await page.inputValue("#weekDateRemote"), assemblyDate,
      "cancelar perdeu a seleção no remote");
    assert.ok((await page.textContent("#toastMsg")).includes("Assembleia"),
      "cancelar não deixou o aviso no remote");
    assert.equal(await page.evaluate(() =>
      document.getElementById("toast").parentElement.id), "weekDialog",
      "toast do cancelar ficou atrás do diálogo no remote");
    // Escape na confirmação também só cancela ela, seletor continua.
    await page.click("#weekLoadBtn");
    await page.waitForTimeout(400);
    await page.keyboard.press("Escape");
    await page.waitForTimeout(300);
    assert.equal(await page.evaluate(() =>
      document.getElementById("specialWeekDialogRemote").open), false,
      "Escape não fechou a confirmação no remote");
    assert.equal(await page.evaluate(() =>
      document.getElementById("weekDialog").open), true,
      "Escape fechou o seletor atrás da confirmação no remote");
    assert.equal(findPost("/api/refresh"), undefined, "Escape carregou a semana");
    // Confirmar fecha os dois, carrega com force:true e reavisa o rótulo.
    await page.click("#weekLoadBtn");
    await page.waitForTimeout(400);
    await page.click("#specialWeekConfirmRemote");
    await page.waitForTimeout(500);
    assert.ok(findPost("/api/refresh", (b) => b.year === thursday.getFullYear()
      && b.week === isoWeek && b.force === true),
      "carregar semana não postou /api/refresh com force " + JSON.stringify(posts));
    assert.equal(await page.evaluate(() =>
      document.getElementById("weekDialog").open
      || document.getElementById("specialWeekDialogRemote").open), false,
      "confirmar não fechou os dois diálogos no remote");
    const remoteToast = await page.textContent("#toastMsg");
    assert.ok(remoteToast.includes("Programa atualizado")
      && remoteToast.includes("Assembleia"),
      `carregar atípica não reavisou no remote: ${remoteToast}`);
    // "Atualizar agora" atualiza a semana carregada, não a de hoje.
    posts = posts.filter((p) => p.url !== "/api/refresh");
    await page.click("#refreshWeekBtn");
    await page.waitForTimeout(500);
    assert.deepEqual(findPost("/api/refresh")?.body,
      { year: thursday.getFullYear(), week: isoWeek },
      "Atualizar agora não postou a semana carregada " + JSON.stringify(posts));

    // Mostrar mídias: lista mesclada (oficial + manual/playlist do
    // painel + cópia editada vencendo o oficial), título, editar,
    // adicionar e excluir.
    await page.click('.tabbar [data-tab="media"]');
    await page.waitForTimeout(300);
    const mediaList = await page.textContent("#media");
    for (const title of ["Imagem da parte", "Vídeo editado no painel",
      "Manual do painel", "Playlist do painel"]) {
      assert.ok(mediaList.includes(title), `lista mesclada sem ${title}: ${mediaList}`);
    }
    for (const title of ["Vídeo da parte", "De outra congregação", "De outra semana"]) {
      assert.ok(!mediaList.includes(title), `lista mesclada com ${title}: ${mediaList}`);
    }
    assert.equal(await page.textContent("#mediaPreviewTitle"), "Imagem da parte");
    await page.click("#mediaShowTitleBtn");
    await page.waitForTimeout(500);
    assert.ok(findPost("/api/video", (b) => b.action === "play" && b.id === "official-image-p1-0"),
      "título não exibiu a imagem antes");
    assert.ok(findPost("/api/video", (b) => b.action === "setTitle" && b.visible === true),
      "setTitle não postado " + JSON.stringify(posts));
    assert.equal(await page.textContent("#mediaTitleBtn"), "Título visível");
    await shot(page, "remote-mostrar-midias.png");
    // Oficial não exclui: botão desabilitado e nenhum delete postado.
    assert.equal(await page.isDisabled("#mediaDeleteBtn"), true,
      "excluir oficial habilitado no remote");
    // Editar oficial cria cópia (id vazio) preservando o contexto.
    await page.click("#mediaEditBtn");
    await page.waitForTimeout(300);
    await page.fill("#mediaTitleRemote", "Imagem renomeada");
    await page.click("#mediaSaveRemote");
    await page.waitForTimeout(500);
    const savedOfficial = findPost("/api/media",
      (b) => b.action === "save" && b.title === "Imagem renomeada")?.body;
    assert.ok(savedOfficial, "editar mídia oficial não salvou");
    assert.equal(savedOfficial.id, "", "editar oficial mandou id oficial");
    assert.equal(savedOfficial.sourceId, "image-p1-0");
    assert.equal(savedOfficial.partId, "p1", "payload perdeu partId");
    assert.equal(savedOfficial.role, "illustration", "payload perdeu role");
    assert.equal(savedOfficial.occurrence, 2, "payload perdeu occurrence");
    assert.equal(savedOfficial.description, "Ilustração do discurso",
      "payload perdeu description");
    assert.equal(savedOfficial.groupTitle, "Fim de semana", "payload perdeu groupTitle");
    const afterEdit = await page.textContent("#media");
    assert.ok(afterEdit.includes("Imagem renomeada")
      && !afterEdit.includes("Imagem da parte"),
      `edição do oficial não refletiu na lista: ${afterEdit}`);
    assert.equal(await page.textContent("#mediaPreviewTitle"), "Imagem renomeada",
      "seleção não seguiu a cópia editada");
    // Adicionar aparece na lista (mediaItems), selecionada.
    await page.click("#mediaAddBtn");
    await page.waitForTimeout(300);
    await page.fill("#mediaTitleRemote", "Adicionada no celular");
    await page.selectOption("#mediaTypeRemote", "image");
    await page.fill("#mediaUrlRemote", "https://example.com/nova.jpg");
    await page.click("#mediaSaveRemote");
    await page.waitForTimeout(500);
    assert.ok((await page.textContent("#media")).includes("Adicionada no celular"),
      "mídia adicionada sumiu da lista");
    assert.equal(await page.textContent("#mediaPreviewTitle"), "Adicionada no celular");
    // Excluir manual do painel funciona e some da lista.
    await page.locator("#media button", { hasText: "Manual do painel" }).click();
    await page.waitForTimeout(300);
    assert.equal(await page.isDisabled("#mediaDeleteBtn"), false,
      "excluir manual desabilitado");
    await page.click("#mediaDeleteBtn");
    await page.waitForTimeout(300);
    await page.click("#mediaDeleteConfirm");
    await page.waitForTimeout(500);
    assert.ok(findPost("/api/media", (b) => b.action === "delete" && b.id === "media-manual1"),
      "excluir mídia manual não postou");
    assert.ok(!(await page.textContent("#media")).includes("Manual do painel"),
      "mídia excluída continuou na lista");
    assert.equal(posts.filter((p) => p.url === "/api/media"
      && p.body.action === "delete").length, 1, "delete extra postado");

    // Cântico inicial.
    assert.equal(await page.isVisible("#openingSongBtn"), true, "cântico inicial oculto no fim de semana");
    await page.click("#openingSongBtn");
    await page.waitForTimeout(500);
    await page.click("#songListRemote .song-row:first-child");
    await page.click("#songSaveRemote");
    await page.waitForTimeout(400);
    assert.ok(findPost("/api/weekend-opening-song", (b) => b.number === 7),
      "cântico inicial não salvou " + JSON.stringify(posts));

    // Lower thirds editáveis + layout + conjunta.
    await page.click('.tabbar [data-tab="more"]');
    await page.waitForTimeout(300);
    await shot(page, "remote-lower-thirds.png");
    await page.locator(".slot-card").nth(1).locator("button", { hasText: "Editar" }).click();
    await page.waitForTimeout(300);
    await page.fill("#speakerNameRemote", "Irmã B");
    await page.fill("#speakerDescRemote", "Estudo");
    await page.click('#speakerForm button[type="submit"]');
    await page.waitForTimeout(400);
    assert.ok(findPost("/api/speaker", (b) => b.action === "update" && b.index === 1
      && b.name === "Irmã B" && b.description === "Estudo"), "LT não editou");
    await page.selectOption("#ltSlotCount", "4");
    await page.waitForTimeout(400);
    assert.ok(findPost("/api/speaker", (b) => b.action === "layout" && b.speakerSlotCount === 4),
      "layout LT não postou");
    await page.click('[data-batch-index="0"]');
    await page.click('[data-batch-index="1"]');
    await page.click("#ltBatchShow");
    await page.waitForTimeout(400);
    assert.ok(findPost("/api/speaker", (b) => b.action === "set"
      && JSON.stringify(b.indices) === "[0,1]"), "exibição conjunta não postou");
    assert.deepEqual(errors, [], `erros JS: ${errors}`);
    await page.close();

    // ---------- Só ver: não edita ----------
    const view = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(view, "view");
    await view.goto(`${base}/remote.html`);
    await view.waitForTimeout(600);
    await view.click('.tabbar [data-tab="media"]');
    await view.waitForTimeout(300);
    for (const id of ["#mediaAddBtn", "#mediaEditBtn", "#mediaDeleteBtn", "#openingSongBtn"]) {
      assert.equal(await view.isVisible(id), false, `só-ver viu ${id}`);
    }
    assert.equal(await view.isDisabled("#mediaShowTitleBtn"), true, "só-ver mexeu no título");
    await view.click('.tabbar [data-tab="home"]');
    await view.click("#chooseWeekBtn");
    await view.waitForTimeout(300);
    await view.click('[data-week-mode="date"]');
    await view.waitForTimeout(400);
    const viewLegend = await view.textContent("#weekCalendarRemote .ui-calendar-legend");
    assert.ok(viewLegend.includes("Assembleia"), "só-ver sem marcas no calendário");
    assert.equal(await view.isDisabled("#weekLoadBtn"), true, "só-ver carregou semana");
    await view.close();

    // ---------- Só visita + manuais passadas: sem gate, sem marca velha ----------
    const visit = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(visit, "operate", (s) => {
      s.settings.circuitVisitWeek = `${visitOnly.year}-W${pad(visitOnly.week)}`;
      s.settings.assemblyDate = iso(addDays(monday, -9));
      s.settings.conventionDate = iso(addDays(monday, -16));
      s.settings.memorialDate = iso(addDays(monday, -23));
    }, { memorialDate: "", memorialDays: null, events: [] });
    await visit.goto(`${base}/remote.html`);
    await visit.waitForTimeout(600);
    const markKinds = await visit.evaluate(() => calendarMarksRemote().map((m) => m.kind));
    assert.deepEqual(markKinds, ["visit"],
      `marcas manuais passadas revividas: ${markKinds}`);
    await visit.click("#chooseWeekBtn");
    await visit.waitForTimeout(300);
    await visit.fill("#weekYearRemote", String(visitOnly.year));
    await visit.fill("#weekNumberRemote", String(visitOnly.week));
    await visit.click("#weekLoadBtn");
    await visit.waitForTimeout(600);
    assert.equal(await visit.evaluate(() =>
      document.getElementById("specialWeekDialogRemote").open), false,
      "semana de visita pediu confirmação de sem reunião");
    assert.ok(findPost("/api/refresh", (b) => b.year === visitOnly.year
      && b.week === visitOnly.week && b.force === true),
      "semana de visita não carregou com force " + JSON.stringify(posts));
    await visit.close();

    // ---------- Painel estreito: centrado + marcas ----------
    const panel = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(panel, "operate");
    await panel.goto(`${base}/panel.html`);
    await panel.waitForTimeout(900);
    const center = await panel.evaluate(() => {
      const btn = document.querySelector(".week-picker > [data-ui-trigger]");
      const label = btn.querySelector("span:first-child");
      const chevron = btn.querySelector(".week-picker-chevron");
      const b = btn.getBoundingClientRect();
      const groupLeft = Math.min(label.getBoundingClientRect().left, chevron.getBoundingClientRect().left);
      const groupRight = Math.max(label.getBoundingClientRect().right, chevron.getBoundingClientRect().right);
      return { diff: Math.abs((groupLeft + groupRight) / 2 - (b.left + b.right) / 2),
        text: label.textContent };
    });
    assert.ok(center.diff <= 2, `"${center.text}" descentralizado ${center.diff}px`);
    await panel.click(".week-picker > [data-ui-trigger]");
    await panel.waitForTimeout(300);
    await panel.click('[data-week-mode="date"]');
    await panel.waitForTimeout(500);
    const panelLegend = await panel.textContent("#weekCalendar .ui-calendar-legend");
    assert.ok(panelLegend.includes("Assembleia") && panelLegend.includes("Visita do viajante"),
      `painel sem legenda de marcas: ${panelLegend}`);
    await panel.click(`#weekCalendar [data-date="${assemblyDate}"]`);
    await panel.waitForTimeout(200);
    const panelNote = await panel.textContent("#weekCalendar .ui-calendar-note");
    assert.ok(panelNote.includes("Assembleia"), `painel: toque não nomeou: ${panelNote}`);
    await shot(panel, "painel-semana-marcas.png");
    // SSE entre escolher e carregar não reseta a seleção (data nem número).
    await panel.evaluate(() => {
      document.getElementById("weekNumber").value = "7";
      document.getElementById("weekNumber")
        .dispatchEvent(new Event("input", { bubbles: true }));
      renderState({ ...state, revision: state.revision + 1 });
    });
    await panel.waitForTimeout(200);
    assert.equal(await panel.inputValue("#weekDate"), assemblyDate,
      "painel: SSE resetou a data escolhida");
    assert.equal(await panel.inputValue("#weekNumber"), "7",
      "painel: SSE resetou o número editado");
    // Confirmação sobre o seletor aberto; Escape cancela só ela.
    await panel.click("#loadWeek");
    await panel.waitForTimeout(400);
    assert.equal(await panel.evaluate(() =>
      document.getElementById("specialWeekDialog").open), true,
      "painel: semana de assembleia sem confirmação");
    assert.equal(await panel.evaluate(() =>
      document.querySelector(".week-picker").hasAttribute("open")), true,
      "painel: fechou o seletor atrás da confirmação");
    await panel.keyboard.press("Escape");
    await panel.waitForTimeout(600);
    assert.equal(await panel.evaluate(() =>
      document.getElementById("specialWeekDialog").open), false,
      "painel: Escape não fechou a confirmação");
    assert.equal(await panel.evaluate(() =>
      document.querySelector(".week-picker").hasAttribute("open")), true,
      "painel: Escape fechou o seletor atrás da confirmação");
    assert.equal(await panel.inputValue("#weekDate"), assemblyDate,
      "painel: cancelar perdeu a seleção");
    assert.equal(findPost("/api/refresh"), undefined,
      "painel: cancelar a confirmação carregou a semana");
    assert.ok(await panel.evaluate(() =>
      [...document.querySelectorAll(".toast")].some((t) =>
        t.dataset.toastKey?.startsWith("special-week-cancel-")
        && t.textContent.includes("Assembleia"))),
      "painel: cancelar não deixou o toast da assembleia");
    // Dispensa os avisos que cobrem o botão no estreito e carrega de novo.
    await panel.evaluate(() => [...document.querySelectorAll(".toast")]
      .filter((t) => t.textContent.includes("Assembleia"))
      .forEach((t) => t.querySelector(".toast-close")?.click()));
    await panel.waitForTimeout(400);
    // Confirmar fecha os dois, posta a semana escolhida e reavisa
    // (key própria fura o dedupe de 10s do aviso da seleção).
    await panel.click("#loadWeek");
    await panel.waitForTimeout(400);
    await panel.click("#specialWeekConfirm");
    await panel.waitForTimeout(800);
    assert.ok(findPost("/api/refresh", (b) => b.year === thursday.getFullYear()
      && b.week === isoWeek && b.force === true),
      "painel: confirmar não postou a semana escolhida " + JSON.stringify(posts));
    assert.equal(await panel.evaluate(() =>
      document.getElementById("specialWeekDialog").open
      || document.querySelector(".week-picker").hasAttribute("open")), false,
      "painel: confirmar não fechou seletor+confirmação");
    assert.ok(await panel.evaluate(() =>
      [...document.querySelectorAll(".toast")].some((t) =>
        t.dataset.toastKey?.startsWith("special-week-loaded-")
        && t.textContent.includes("Assembleia"))),
      "painel: carregar atípica não reavisou o rótulo");
    await panel.close();

    // ---------- Calendar vazio no boot, assembleia ao abrir o seletor ----------
    const late = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(late, "operate", null,
      { memorialDate: "", memorialDays: null, events: [] });
    await late.goto(`${base}/panel.html`);
    await late.waitForTimeout(900);
    calendarOverride = calendar; // assembleia só chega depois do boot
    await late.click(".week-picker > [data-ui-trigger]");
    await late.waitForTimeout(300);
    await late.click('[data-week-mode="date"]');
    await late.waitForTimeout(600);
    const lateLegend = await late.textContent("#weekCalendar .ui-calendar-legend");
    assert.ok(lateLegend.includes("Assembleia"),
      `painel: assembleia tardia sem marca ao abrir: ${lateLegend}`);
    assert.ok((await late.textContent("#weekDateResult")).includes("Assembleia"),
      "painel: resultado da data sem a assembleia tardia");
    assert.ok(!(await late.evaluate(() =>
      [...document.querySelectorAll(".toast")].map((t) => t.textContent).join(" ")))
      .includes("Celebração da morte"),
      "painel: abrir o seletor repetiu o toast de boot");
    await late.close();

    // Remote idem: calendar vazio no boot, marca ao abrir o diálogo.
    const lateRemote = await browser.newPage({ viewport: { width: 390, height: 844 }, locale: "pt-BR" });
    await mock(lateRemote, "operate", null,
      { memorialDate: "", memorialDays: null, events: [] });
    await lateRemote.goto(`${base}/remote.html`);
    await lateRemote.waitForTimeout(600);
    calendarOverride = calendar;
    await lateRemote.click("#chooseWeekBtn");
    await lateRemote.waitForTimeout(300);
    await lateRemote.click('[data-week-mode="date"]');
    await lateRemote.waitForTimeout(600);
    assert.ok((await lateRemote.textContent("#weekCalendarRemote .ui-calendar-legend"))
      .includes("Assembleia"), "remote: assembleia tardia sem marca ao abrir");
    await lateRemote.close();
    console.log("mobile-editors: ok (lista mesclada oficial+mediaItems, editar oficial/adicionar/excluir manual, LT/cântico, semana com force+confirmação sobre o seletor, SSE não reseta seleção, cancelar/Escape voltam, confirmar reavisa, calendar tardio marca painel+remote, visita sem gate, manuais passadas fora, só-ver não edita)");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
