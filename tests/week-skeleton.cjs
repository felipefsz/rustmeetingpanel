"use strict";
// Week switch/refresh: full-page Astryx skeleton (header, week bar,
// summary, timeline, program, media — text and button shapes),
// replacing the page content like large sites.
const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const base = process.env.PANEL_TEST_URL || "http://127.0.0.1:9387";

(async () => {
  const browser = await chromium.launch({
    headless: true,
    executablePath: require("./browser-path.cjs").chromeExecutable(),
    args: ["--disable-dev-shm-usage", "--disable-gpu"]
  });
  const errors = [];
  try {
    const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
    const current = await (await context.request.get(`${base}/api/state`)).json();
    current.startup = { status: "ready", progress: 100, message: "" };
    if (current.overlay) current.overlay.visible = false;
    let releaseRefresh;
    const gate = new Promise((resolve) => { releaseRefresh = resolve; });
    await context.route("**/api/events*", (route) => route.abort());
    await context.route("**/api/state*", (route) => route.fulfill({ json: current }));
    await context.route("**/api/refresh*", async (route) => {
      await gate;
      route.fulfill({ json: { state: current } });
    });
    const page = await context.newPage();
    page.on("pageerror", (error) => errors.push(error.message));
    await page.goto(`${base}/panel.html`);
    await page.waitForFunction(() => state?.meeting && document.querySelector("#loadingLayer").hidden);
    await page.click("#refreshCurrent");
    await page.waitForSelector(".page-skeleton.is-visible");
    const info = await page.evaluate(() => {
      const root = document.querySelector(".page-skeleton");
      const rect = root.getBoundingClientRect();
      return {
        layerHidden: document.querySelector("#loadingLayer").hidden,
        coversViewport: rect.width >= innerWidth && rect.height >= innerHeight,
        shapes: root.querySelectorAll(".ui-skeleton").length,
        buttons: root.querySelectorAll(".page-skeleton-button").length,
        texts: root.querySelectorAll(".ui-skeleton-text").length,
        cards: root.querySelectorAll(".page-skeleton-card").length,
        busy: document.querySelector(".app-shell")?.getAttribute("aria-busy"),
        status: document.querySelector("#weekLoadingStatus")?.textContent || "",
        statusCount: document.querySelectorAll("#weekLoadingStatus").length
      };
    });
    assert.equal(info.layerHidden, true, "old loading layer stays hidden on week switch");
    assert.ok(info.coversViewport, "skeleton replaces the whole page");
    assert.ok(info.shapes >= 30, `text/button/card shapes across the page: ${info.shapes}`);
    assert.ok(info.buttons >= 8 && info.texts >= 10, "buttons and texts are skeleton too");
    assert.ok(info.cards >= 4, "summary/timeline/program/media cards");
    assert.equal(info.busy, "true", "app shell exposes aria-busy");
    assert.ok(info.status.length > 0 && info.statusCount === 1, "single polite status");
    releaseRefresh();
    await page.waitForFunction(() => !document.querySelector(".page-skeleton"));
    assert.deepEqual(errors, []);
    console.log("week-skeleton: ok", info.shapes, "shapes");
  } finally {
    await browser.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
