"use strict";
/* Self-contained browser regression for media-overview group collapse.
   Serves src/web statically and mocks /api/** (same pattern as kit-browser):
     node ./tests/media-group-collapse.cjs
   A concurrent render (SSE state sync, i18n, search, another group's
   deferred render) used to rebuild the list mid-animation, cutting the
   Collapsible exit/entrance and dropping heading focus. Renders must be
   deferred/coalesced until the group animation finishes, with the final
   collapsed state, aria-expanded and focus preserved. */
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");

const root = path.join(__dirname, "..", "src", "web");
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".txt": "text/plain", ".woff": "font/woff", ".woff2": "font/woff2", ".webmanifest": "application/manifest+json" };
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(new URL(req.url, "http://x").pathname);
  const file = path.join(root, url === "/" ? "panel.html" : url);
  if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end("nf"); }
  res.writeHead(200, { "content-type": types[path.extname(file)] || "application/octet-stream" });
  fs.createReadStream(file).pipe(res);
});

const media = (id, extra) => ({ id, sourceId: id, title: id, url: `/cache/${id}.mp4`, poster: "", type: "video", source: "official", available: true, ...extra });
const meeting = {
  year: 2026, week: 36, type: "midweek", dateRange: "31 de agosto–6 de setembro",
  bibleReading: "Isaías 40–42",
  publication: { title: "Apostila da Reunião", period: "Setembro de 2026", coverPath: "" },
  program: [
    { id: "p1", number: 1, title: "Comentários iniciais", detail: "", duration: "1 min", section: "Tesouros", sectionKey: "treasures" },
    { id: "p2", number: 2, title: "Joias espirituais", detail: "", duration: "10 min", section: "Tesouros", sectionKey: "treasures" }
  ],
  mediaLibrary: [
    media("song-1", { role: "song", occurrence: 1, sortOrder: 1, sectionTitle: "Cânticos" }),
    media("song-2", { role: "song", occurrence: 2, sortOrder: 2, sectionTitle: "Cânticos" }),
    media("treasure-1", { partId: "p2", sectionKey: "treasures", sectionTitle: "Tesouros", sortOrder: 3 }),
    media("treasure-2", { partId: "p2", sectionKey: "treasures", sectionTitle: "Tesouros", sortOrder: 4 })
  ]
};
const state = {
  revision: 1,
  overlay: { visible: true, mode: "cover", performanceMode: "full", selectedPartId: "p1", speakers: [], activeSpeakerIndices: [] },
  settings: { sourceLanguage: "pt", outputResolution: "auto" },
  meeting, timer: { displayMode: "timer", remainingSeconds: 300 }, lastError: ""
};

(async () => {
  await new Promise((resolve) => server.listen(36493, "127.0.0.1", resolve));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable(), args: ["--no-sandbox"] });
  const errors = [];
  try {
    const page = await browser.newPage({ viewport: { width: 1400, height: 900 } });
    page.on("pageerror", (error) => errors.push(String(error)));
    await page.route("**/api/**", async (route) => {
      const url = new URL(route.request().url()).pathname;
      const body = url === "/api/health"
        ? { ok: true, appName: "Meeting Panel", releaseVersion: "2.5.0" }
        : url === "/api/state" ? state : { ok: true, state };
      await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
    });
    await page.goto(`${base}/panel.html`, { waitUntil: "domcontentloaded" });
    await page.waitForTimeout(1000);
    await page.click("#mediaOverview");
    await page.waitForFunction(() => document.querySelector("#mediaOverviewDialog")?.open
      && document.querySelectorAll("#mediaOverviewList button.media-overview-group").length >= 2);
    await page.waitForTimeout(400); // opening stagger done

    // 1. Collapse + concurrent render mid-animation: node/animation survive,
    //    deferred render then applies collapsed state and restores focus.
    const collapse = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
      const heading = document.querySelector('button.media-overview-group[data-media-group="songs"]');
      const items = heading.closest(".media-overview-group-block").querySelector(".media-overview-group-items");
      heading.focus();
      heading.click();
      renderMediaOverview(); // concurrent render ~0ms into the exit
      const during = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      const mid = { sameNode: during === items, hidden: during.hidden, animating: during.dataset.motionActive === "true", inert: during.inert, headingHeight: heading.getBoundingClientRect().height };
      await sleep(800);
      const after = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      return {
        ...mid,
        finalHidden: after.hidden,
        rowsHidden: [...after.querySelectorAll("[data-media-card]")].every((row) => row.hidden),
        aria: document.querySelector('button.media-overview-group[data-media-group="songs"]').getAttribute("aria-expanded"),
        focusId: document.activeElement?.id || ""
      };
    });
    assert.deepEqual(collapse, {
      sameNode: true, hidden: false, animating: true, inert: true, headingHeight: 44,
      finalHidden: true, rowsHidden: true, aria: "false",
      focusId: "media-overview-group-toggle-songs"
    }, `concurrent render must not cut collapse: ${JSON.stringify(collapse)}`);

    // 2. Expand + concurrent render mid-animation: same protection.
    const expand = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
      const heading = document.querySelector('button.media-overview-group[data-media-group="songs"]');
      heading.click();
      const items = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      renderMediaOverview();
      const during = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      const mid = { sameNode: during === items, hidden: during.hidden, inert: during.inert };
      await sleep(700);
      const after = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      return {
        ...mid,
        finalHidden: after.hidden,
        rowsVisible: [...after.querySelectorAll("[data-media-card]")].every((row) => !row.hidden),
        aria: document.querySelector('button.media-overview-group[data-media-group="songs"]').getAttribute("aria-expanded")
      };
    });
    assert.deepEqual(expand, { sameNode: true, hidden: false, inert: false, finalHidden: false, rowsVisible: true, aria: "true" },
      `concurrent render must not cut expand: ${JSON.stringify(expand)}`);

    // 3. Collapsing a second group 150ms later: the first group's finish
    //    must not rebuild/cut the second group's exit.
    const twoGroups = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
      document.querySelector('button.media-overview-group[data-media-group="songs"]').click();
      await sleep(150);
      const headingB = document.querySelector('button.media-overview-group[data-media-group="section:treasures"]');
      const itemsB = headingB.closest(".media-overview-group-block").querySelector(".media-overview-group-items");
      headingB.click();
      await sleep(210); // first exit done, second still running
      const duringB = document.querySelector('[data-media-group="section:treasures"] .media-overview-group-items');
      const mid = { sameNodeB: duringB === itemsB, hiddenB: duringB.hidden, animatingB: duringB.dataset.motionActive === "true" };
      await sleep(600);
      return {
        ...mid,
        finalHiddenA: document.querySelector('[data-media-group="songs"] .media-overview-group-items').hidden,
        finalHiddenB: document.querySelector('[data-media-group="section:treasures"] .media-overview-group-items').hidden,
        ariaA: document.querySelector('button.media-overview-group[data-media-group="songs"]').getAttribute("aria-expanded"),
        ariaB: document.querySelector('button.media-overview-group[data-media-group="section:treasures"]').getAttribute("aria-expanded")
      };
    });
    assert.deepEqual(twoGroups, {
      sameNodeB: true, hiddenB: false, animatingB: true,
      finalHiddenA: true, finalHiddenB: true, ariaA: "false", ariaB: "false"
    }, `second group must not be cut by the first: ${JSON.stringify(twoGroups)}`);

    // 4. Rapid re-toggle of the same group mid-collapse ends expanded.
    const retoggle = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
      const heading = document.querySelector('button.media-overview-group[data-media-group="songs"]');
      heading.click(); // expand
      await sleep(700);
      heading.click(); // collapse…
      await sleep(100);
      heading.click(); // …re-expand before the exit finishes
      renderMediaOverview();
      await sleep(700);
      const items = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      return {
        hidden: items.hidden,
        aria: document.querySelector('button.media-overview-group[data-media-group="songs"]').getAttribute("aria-expanded")
      };
    });
    assert.deepEqual(retoggle, { hidden: false, aria: "true" },
      `rapid re-toggle must end expanded: ${JSON.stringify(retoggle)}`);

    // 5. While searching, matches stay visible; the persisted collapse
    //    applies once the search clears.
    const search = await page.evaluate(async () => {
      const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
      const input = document.querySelector("#mediaOverviewSearch");
      input.value = "song-1";
      input.dispatchEvent(new Event("input", { bubbles: true }));
      // Wait out the 120 ms search debounce so its render does not
      // rebuild the heading (generic hint) right after the click.
      await sleep(300);
      document.querySelector('button.media-overview-group[data-media-group="songs"]').click();
      // Hint before the 120 ms search-debounce render rebuilds the heading.
      await sleep(50);
      const duringSearch = document.querySelector('[data-media-group="songs"] .media-overview-group-items');
      const visibleDuringSearch = !duringSearch.hidden
        && [...duringSearch.querySelectorAll("[data-media-card]")].some((row) => !row.hidden);
      // Feedback is captured during the search: clearing it rebuilds the
      // heading (title back to the toggle hint).
      const hintHeading = document.querySelector('button.media-overview-group[data-media-group="songs"]');
      const hint = hintHeading._uiTooltipText || hintHeading.title; // kit tooltip strips title
      const toast = [...document.querySelectorAll("#toastRegion .toast-message")]
        .map((node) => node.textContent).find((text) => text.includes("busca/filtro")) || "";
      input.value = "";
      input.dispatchEvent(new Event("input", { bubbles: true }));
      // Clearing also goes through the 120 ms search debounce.
      await sleep(400);
      return {
        visibleDuringSearch,
        hint,
        toast,
        hiddenAfterClear: document.querySelector('[data-media-group="songs"] .media-overview-group-items').hidden,
        ariaAfterClear: document.querySelector('button.media-overview-group[data-media-group="songs"]').getAttribute("aria-expanded")
      };
    });
    assert.deepEqual(search, {
      visibleDuringSearch: true,
      hint: "Seção recolhida: vale quando a busca/filtro limpar.",
      toast: "Seção recolhida: vale quando a busca/filtro limpar.",
      hiddenAfterClear: true, ariaAfterClear: "false"
    },
      `search must keep matches visible, collapse applies after: ${JSON.stringify(search)}`);

    assert.deepEqual(errors, [], `page errors: ${errors.join("; ")}`);
    console.log("media-group-collapse: ok");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
