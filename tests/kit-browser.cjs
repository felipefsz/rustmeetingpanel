"use strict";
/* Self-contained browser regression for the UI kit + overlay.
   Serves src/web statically and mocks /api/**, so it runs without PowerShell/OBS:
     npm run test:kit-browser
   Covers the dark-theme hover root cause (interaction tokens must resolve on body),
   unified mouse/keyboard highlight, menu keyboard, tooltips, command palette sync,
   settings height stability, mobile overflow, reduced motion and overlay scene
   crossfade / part-change dip / exit / QR+timer fit / poll-failure grace. */
const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");
const assert = require("node:assert/strict");
const { chromium } = require("playwright");
const { chromeExecutable } = require("./browser-path.cjs");

const root = path.join(__dirname, "..", "src", "web");
const types = { ".html": "text/html", ".css": "text/css", ".js": "text/javascript", ".json": "application/json", ".svg": "image/svg+xml", ".png": "image/png", ".txt": "text/plain", ".woff": "font/woff", ".woff2": "font/woff2" };
const server = http.createServer((req, res) => {
  const url = decodeURIComponent(new URL(req.url, "http://x").pathname);
  const file = path.join(root, url === "/" ? "panel.html" : url);
  if (!file.startsWith(root) || !fs.existsSync(file) || fs.statSync(file).isDirectory()) { res.writeHead(404); return res.end("nf"); }
  res.writeHead(200, { "content-type": types[path.extname(file)] || "application/octet-stream" });
  fs.createReadStream(file).pipe(res);
});

const meeting = {
  year: 2026, week: 36, type: "midweek", dateRange: "31 de agosto–6 de setembro",
  bibleReading: "Isaías 40–42",
  publication: { title: "Apostila da Reunião", period: "Setembro de 2026", coverPath: "" },
  program: [
    { id: "p1", number: 1, title: "Comentários iniciais", detail: "Boas-vindas", duration: "1 min", section: "Tesouros", sectionKey: "treasures" },
    { id: "p2", number: 2, title: "Joias espirituais com um título bem longo para testar quebra de linha", detail: "Detalhe", duration: "10 min", section: "Tesouros", sectionKey: "treasures" }
  ]
};
let state = {
  revision: 1,
  overlay: { visible: true, mode: "cover", performanceMode: "full", selectedPartId: "p1", speakers: [], activeSpeakerIndices: [] },
  settings: { sourceLanguage: "pt", outputResolution: "auto" },
  meeting, timer: { displayMode: "timer", remainingSeconds: 300 }, lastError: ""
};
let failState = false;

async function mockApi(page) {
  await page.route("**/api/**", async (route) => {
    const url = new URL(route.request().url()).pathname;
    if (failState && url === "/api/state") return route.abort();
    const body = url === "/api/health"
      ? { ok: true, appName: "Painel OBS Reunião", releaseVersion: "1.1.0" }
      : url === "/api/state" ? state : { ok: true, state };
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
  });
}
const bg = (locator) => locator.evaluate((el) => getComputedStyle(el).backgroundColor);

(async () => {
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const executablePath = chromeExecutable();
  const browser = await chromium.launch({ executablePath, args: ["--no-sandbox"] });
  const errors = [];
  try {
    const page = await browser.newPage({ viewport: { width: 1400, height: 900 } });
    page.on("pageerror", (e) => errors.push(String(e)));
    await mockApi(page);
    await page.goto(`${base}/panel.html`, { waitUntil: "domcontentloaded" });
    await page.waitForTimeout(1200);

    // --- hover in both themes: unchecked veil visible, checked stronger and distinct
    for (const theme of ["dark", "light"]) {
      await page.evaluate((t) => { document.body.dataset.panelTheme = t; }, theme);
      const trigger = page.locator(".ui-selector-trigger:visible").first();
      await trigger.scrollIntoViewIfNeeded();
      await trigger.click();
      await page.waitForTimeout(450);
      const options = page.locator(".ui-selector-option:visible");
      assert.ok(await options.count() > 1, `${theme}: selector opens with options`);
      const checked = page.locator('.ui-selector-option[aria-checked="true"]:visible').first();
      const unchecked = page.locator('.ui-selector-option:not([aria-checked="true"]):visible').first();
      const menuBg = await bg(page.locator(".ui-selector-panel:visible").first());
      await unchecked.hover();
      await page.waitForTimeout(160);
      const hoverBg = await bg(unchecked);
      assert.notEqual(hoverBg, menuBg, `${theme}: hover veil differs from menu surface (${hoverBg} vs ${menuBg})`);
      assert.equal(await unchecked.evaluate((el) => el.hasAttribute("data-highlighted")), true, `${theme}: hover sets unified highlight`);
      assert.equal(await page.locator("[data-highlighted]:visible").count(), 1, `${theme}: exactly one highlighted item`);
      await checked.hover();
      await page.waitForTimeout(160);
      const checkedHoverBg = await bg(checked);
      assert.notEqual(checkedHoverBg, hoverBg, `${theme}: checked hover is a distinct, stronger state`);
      assert.notEqual(checkedHoverBg, menuBg, `${theme}: checked item reacts to hover`);
      await page.keyboard.press("Escape");
      await page.waitForTimeout(250);
      assert.equal(await trigger.evaluate((el) => document.activeElement === el), true, `${theme}: Esc returns focus to trigger`);
    }

    // --- menu keyboard: arrows/Home/End/typeahead from click-open (focus must not die on body)
    const trigger = page.locator(".ui-selector-trigger:visible").first();
    await trigger.click();
    await page.waitForTimeout(400);
    await page.keyboard.press("ArrowDown");
    const firstFocus = await page.evaluate(() => document.activeElement?.textContent?.trim());
    assert.ok(firstFocus, "ArrowDown focuses a menu item");
    await page.keyboard.press("End");
    const endFocus = await page.evaluate(() => document.activeElement?.textContent?.trim());
    await page.keyboard.press("Home");
    const homeFocus = await page.evaluate(() => document.activeElement?.textContent?.trim());
    assert.notEqual(endFocus, homeFocus, "Home/End move between first and last item");
    await page.keyboard.press("Escape");
    await page.waitForTimeout(250);

    // --- long selector: search field is focused and arrows enter the list
    await page.evaluate(() => {
      const select = document.createElement("select");
      select.id = "kitTestLongSelect";
      for (let i = 0; i < 14; i += 1) select.add(new Option(`Opção número ${i}`, String(i)));
      select.style.cssText = "position:fixed;left:20px;top:20px;width:260px;z-index:200";
      document.body.append(select);
      window.UIKit.enhanceSelector(select);
    });
    await page.evaluate(() => document.querySelector("#kitTestLongSelect")._uiSelector.trigger.click());
    await page.waitForTimeout(400);
    assert.equal(await page.evaluate(() => document.activeElement?.hasAttribute("data-ui-search")), true, "long selector focuses its search field");
    await page.keyboard.press("ArrowDown");
    assert.equal(await page.evaluate(() => document.activeElement?.getAttribute("role")), "menuitemradio", "ArrowDown from search focuses first option");
    await page.keyboard.press("Escape");
    await page.waitForTimeout(250);
    await page.evaluate(() => { const sel = document.querySelector("#kitTestLongSelect"); sel?._uiSelector.root.remove(); sel?.remove(); });

    // --- collapsible + toolbar primitives
    const primitives = await page.evaluate(async () => {
      const host = document.createElement("div");
      host.innerHTML = `<div data-ui-collapsible-group>
          <button type="button" data-ui-collapsible aria-controls="kitColA" aria-expanded="false">A</button>
          <div id="kitColA" hidden>alpha</div>
          <button type="button" data-ui-collapsible aria-controls="kitColB" aria-expanded="false">B</button>
          <div id="kitColB" hidden>beta</div>
        </div>
        <div data-ui-toolbar aria-label="test"><button type="button">1</button><button type="button">2</button><button type="button">3</button></div>`;
      document.body.append(host);
      window.UIKit.init(host);
      const [a, b] = host.querySelectorAll("[data-ui-collapsible]");
      a.click();
      const aOpen = !document.getElementById("kitColA").hidden;
      b.click();
      await new Promise((r) => setTimeout(r, 220));
      const groupOk = document.getElementById("kitColA").hidden && !document.getElementById("kitColB").hidden;
      const toolbar = host.querySelector("[data-ui-toolbar]");
      const tabStops = [...toolbar.querySelectorAll("button")].filter((x) => x.tabIndex === 0).length;
      toolbar.querySelector("button").focus();
      toolbar.querySelector("button").dispatchEvent(new KeyboardEvent("keydown", { key: "ArrowRight", bubbles: true }));
      const moved = document.activeElement.textContent === "2";
      host.remove();
      return { aOpen, groupOk, tabStops, moved };
    });
    assert.deepEqual(primitives, { aOpen: true, groupOk: true, tabStops: 1, moved: true }, "collapsible group + toolbar roving tabindex");

    // --- tooltip dismisses on Escape
    await page.locator("#openSettings").hover();
    await page.waitForTimeout(700);
    const tooltipVisible = await page.evaluate(() => {
      const tip = document.querySelector(".ui-tooltip");
      return Boolean(tip && !tip.hidden && getComputedStyle(tip).display !== "none");
    });
    if (tooltipVisible) {
      await page.keyboard.press("Escape");
      await page.waitForTimeout(120);
      assert.equal(await page.evaluate(() => document.querySelector(".ui-tooltip")?.hidden), true, "Escape hides tooltip");
    }

    // --- command palette: hover moves the single active result
    await page.locator("#openSearch").click();
    await page.waitForTimeout(600);
    const results = page.locator("[data-command-index]:visible");
    if (await results.count() > 1) {
      await results.nth(1).hover();
      await page.waitForTimeout(200);
      assert.equal(await page.locator('[data-command-index][aria-selected="true"]:visible').count(), 1, "palette has one active result");
      assert.equal(await results.nth(1).getAttribute("aria-selected"), "true", "hovered palette result becomes active");
    }
    await page.keyboard.press("Escape");
    await page.waitForTimeout(300);

    // --- settings modal height is stable across tabs
    await page.locator("#openSettings").click();
    await page.waitForTimeout(700);
    const heights = [];
    const navButtons = page.locator(".settings-nav-button:visible");
    for (let i = 0; i < Math.min(4, await navButtons.count()); i += 1) {
      await navButtons.nth(i).click();
      await page.waitForTimeout(300);
      heights.push(await page.evaluate(() => Math.round(document.querySelector("#settingsDialog")?.getBoundingClientRect().height || 0)));
    }
    assert.ok(heights.length > 1 && Math.max(...heights) - Math.min(...heights) <= 2, `settings height stable (${heights.join("/")})`);
    await page.keyboard.press("Escape");
    await page.waitForTimeout(300);

    // --- mobile: no horizontal overflow
    await page.setViewportSize({ width: 390, height: 844 });
    await page.waitForTimeout(500);
    const overflow = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth);
    assert.ok(overflow <= 0, `mobile has no horizontal overflow (${overflow}px)`);
    await page.setViewportSize({ width: 1400, height: 900 });

    // --- overlay: crossfade, part dip, exit, QR/timer fit, poll grace
    const overlayPage = await browser.newPage({ viewport: { width: 1280, height: 720 }, reducedMotion: "reduce" });
    overlayPage.on("pageerror", (e) => errors.push(String(e)));
    await mockApi(overlayPage);
    await overlayPage.goto(`${base}/overlay.html`, { waitUntil: "domcontentloaded" });
    await overlayPage.waitForTimeout(900);
    assert.equal(await overlayPage.evaluate(() => document.querySelector("#coverScene") && getComputedStyle(document.querySelector("#coverScene")).display), "flex", "overlay cover visible (OS reduced-motion does not freeze output)");

    state = { ...state, revision: 2, overlay: { ...state.overlay, mode: "part", selectedPartId: "p1" } };
    await overlayPage.waitForTimeout(120);
    const crossfade = await overlayPage.evaluate(() => ({
      coverExiting: document.querySelector("#coverScene").classList.contains("is-exiting"),
      partVisible: getComputedStyle(document.querySelector("#partScene")).display
    }));
    assert.equal(crossfade.partVisible, "flex", "part scene enters");
    assert.equal(crossfade.coverExiting, true, "cover scene crossfades out instead of vanishing");
    await overlayPage.waitForTimeout(700);

    state = { ...state, revision: 3, overlay: { ...state.overlay, mode: "part", selectedPartId: "p2" } };
    await overlayPage.waitForTimeout(150);
    const dip = await overlayPage.evaluate(() => {
      const scene = document.querySelector("#partScene");
      return scene.classList.contains("is-changing") || scene.querySelector(".part-copy").getAnimations().length > 0;
    });
    assert.equal(dip, true, "part-to-part change dips instead of re-entering");
    await overlayPage.waitForTimeout(700);

    state = {
      ...state, revision: 4,
      overlay: { ...state.overlay, mode: "qr", resource: { label: "Material", title: "Um título de material muito longo que precisa caber na tela de 720p sem cortar", subtitle: "Subtítulo também longo para forçar o ajuste de fonte do QR", url: "https://example.org/material", caption: "Leia no site" } }
    };
    await overlayPage.waitForTimeout(900);
    const qrFit = await overlayPage.evaluate(() => {
      const layout = document.querySelector(".qr-layout");
      return { height: layout.scrollHeight, viewport: innerHeight };
    });
    assert.ok(qrFit.height <= qrFit.viewport, `QR fits 720p (${qrFit.height} <= ${qrFit.viewport})`);

    state = { ...state, revision: 5, overlay: { ...state.overlay, mode: "timer" }, timer: { displayMode: "clock" } };
    await overlayPage.waitForTimeout(900);
    const timerFit = await overlayPage.evaluate(() => {
      const display = document.querySelector("#timerSceneDisplay");
      const layout = document.querySelector(".timer-layout");
      return { width: display.scrollWidth, available: layout.clientWidth, text: display.textContent };
    });
    assert.ok(timerFit.width <= timerFit.available + 2, `clock fits (${timerFit.text}: ${timerFit.width} <= ${timerFit.available})`);

    failState = true;
    await overlayPage.waitForTimeout(350);
    assert.equal(await overlayPage.evaluate(() => document.querySelector("#overlay").classList.contains("is-hidden")), false, "one failed poll keeps the last frame");
    await overlayPage.waitForTimeout(1400);
    assert.equal(await overlayPage.evaluate(() => document.querySelector("#overlay").classList.contains("is-hidden")), true, "sustained outage clears output");
    failState = false;

    assert.deepEqual(errors, [], `no page errors (${errors.join("; ")})`);
    console.log("Kit browser checks passed (hover themes, keyboard, palette, settings, mobile, overlay).");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
