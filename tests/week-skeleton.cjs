"use strict";
// Week switch/refresh: skeleton inside the cards, never a full-screen
// layer. Header, toolbar and card headings stay visible as context.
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
    await page.waitForSelector(".week-skeleton-summary.is-visible");
    const info = await page.evaluate(() => ({
      layerHidden: document.querySelector("#loadingLayer").hidden,
      skeletons: [...document.querySelectorAll(".week-skeleton")].map((n) => n.className),
      busyCards: document.querySelectorAll(".has-week-skeleton[aria-busy='true']").length,
      status: document.querySelector("#weekLoadingStatus")?.textContent || "",
      headerVisible: !!document.querySelector(".app-header")?.offsetParent,
      timelineHeadingVisible: !!document.querySelector("#timelineHeading")?.offsetParent,
      summarySkeletonInsideCard: (() => {
        const card = document.querySelector(".meeting-summary").getBoundingClientRect();
        const skel = document.querySelector(".week-skeleton-summary").getBoundingClientRect();
        return skel.left >= card.left && skel.right <= card.right + 1 && skel.width < innerWidth;
      })()
    }));
    assert.equal(info.layerHidden, true, "full-screen loading layer stays hidden on week switch");
    assert.ok(info.skeletons.length >= 3, `skeleton in summary/timeline/program cards: ${info.skeletons}`);
    assert.ok(info.busyCards >= 3, "cards expose aria-busy while loading");
    assert.ok(info.status.length > 0, "single polite status announcement");
    assert.ok(info.headerVisible && info.timelineHeadingVisible, "header/timeline context stays visible");
    assert.ok(info.summarySkeletonInsideCard, "summary skeleton contained in its card");
    releaseRefresh();
    await page.waitForFunction(() => !document.querySelector(".week-skeleton"));
    assert.deepEqual(errors, []);
    console.log("week-skeleton: ok", info.skeletons.join(" | "));
  } finally {
    await browser.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
