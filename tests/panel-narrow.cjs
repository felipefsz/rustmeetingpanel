"use strict";
/* Lean top bar regression: critical controls stay visible, history/theme/
   guide move into the More menu (proxies of the hidden originals), and the
   header + meeting toolbar never overflow at narrow widths.
   Serves src/web statically and mocks /api/**:
     npm run test:panel-narrow */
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

const PROFILE_NAME = "Congregação Central de Pacajus — nome bem longo para testar";
function makeState(theme, language) {
  return {
    revision: 1,
    overlay: { visible: true, mode: "cover", performanceMode: "full", selectedPartId: "p1", speakers: [], activeSpeakerIndices: [] },
    settings: { sourceLanguage: language, outputResolution: "auto", panelTheme: theme, liveIndicatorStyle: "vivo" },
    meeting: {
      year: 2026, week: 36, type: "midweek", dateRange: "31 de agosto–6 de setembro",
      bibleReading: "Isaías 40–42",
      publication: { title: "Apostila da Reunião", period: "Setembro de 2026", coverPath: "" },
      program: [
        { id: "p1", number: 1, title: "Comentários iniciais", detail: "Boas-vindas", duration: "1 min", section: "Tesouros", sectionKey: "treasures" },
        { id: "p2", number: 2, title: "Joias espirituais", detail: "Detalhe", duration: "10 min", section: "Tesouros", sectionKey: "treasures" }
      ]
    },
    timer: { displayMode: "timer", remainingSeconds: 300 },
    profiles: [{ id: "a", name: PROFILE_NAME, color: "#2a6b77" }],
    activeProfileId: "a",
    activity: { onlineStatus: "online" },
    operation: { rehearsal: true },
    notifications: [
      { id: "n1", timestamp: Date.now() - 60000, message: "Primeira notificação", tone: "info" },
      { id: "n2", timestamp: Date.now() - 30000, message: "Segunda notificação", tone: "info" }
    ],
    lastError: ""
  };
}
let currentState = makeState("dark", "pt");

async function mockApi(page) {
  await page.route("**/api/**", async (route) => {
    const request = route.request();
    const url = new URL(request.url()).pathname;
    if (url === "/api/settings" && request.method() === "POST") {
      const payload = JSON.parse(request.postData() || "{}");
      currentState = { ...currentState, revision: currentState.revision + 1, settings: { ...currentState.settings, ...(payload.settings || {}) } };
    }
    const body = url === "/api/health"
      ? { ok: true, appName: "Meeting Panel", releaseVersion: "2.6.0" }
      : url === "/api/state" || url === "/api/settings" ? { ok: true, state: currentState, ...currentState }
      : { ok: true, state: currentState };
    await route.fulfill({ status: 200, contentType: "application/json", body: JSON.stringify(body) });
  });
}

async function openPanel(browser, base, { width, theme = "dark", language = "pt" }) {
  currentState = makeState(theme, language);
  const context = await browser.newContext({ viewport: { width, height: 760 }, hasTouch: true });
  const page = await context.newPage();
  const errors = [];
  page.on("pageerror", (e) => errors.push(String(e)));
  const cdp = await context.newCDPSession(page);
  await cdp.send("Emulation.setEmulatedMedia", {
    features: [{ name: "pointer", value: "coarse" }, { name: "hover", value: "none" }]
  });
  await mockApi(page);
  await page.goto(`${base}/panel.html`, { waitUntil: "domcontentloaded" });
  await page.waitForFunction((name) =>
    document.querySelector("#profileTrigger")?.getAttribute("aria-label")?.includes(name)
    && document.querySelector("#liveIndicator")?.classList.contains("is-visible")
    && !document.querySelector("#headerMoreCount")?.hidden, PROFILE_NAME, { timeout: 8000 });
  await page.waitForTimeout(350);
  return { context, page, errors };
}

const measure = (page) => page.evaluate(() => {
  const box = (selector) => {
    const el = document.querySelector(selector);
    if (!el) return null;
    const rect = el.getBoundingClientRect();
    const style = getComputedStyle(el);
    return {
      width: rect.width, height: rect.height, top: rect.top, left: rect.left,
      right: rect.right, centerY: rect.top + rect.height / 2,
      display: style.display, visibility: style.visibility, opacity: style.opacity,
      text: el.textContent.trim(), ariaLabel: el.getAttribute("aria-label") || ""
    };
  };
  return {
    innerWidth,
    scrollWidth: document.documentElement.scrollWidth,
    coarse: matchMedia("(pointer: coarse)").matches,
    header: box(".app-header"),
    title: box(".app-header h1"),
    titleWrap: box(".app-header-title"),
    profile: box("#profileTrigger"),
    profileName: box("#profileTriggerName"),
    search: box("#openSearch"),
    searchIcon: box("#openSearch svg"),
    connection: box("#connectionStatus"),
    connectionLabel: box("#connectionLabel"),
    live: box("#liveIndicator"),
    settings: box("#openSettings"),
    more: box("#headerMoreTrigger"),
    moreCount: box("#headerMoreCount"),
    historyOriginal: box(".history-trigger"),
    themeOriginal: box("#themeToggle"),
    guideOriginal: box(".guide-trigger"),
    toolbar: box(".meeting-toolbar"),
    segmented: box(".meeting-type-options"),
    option: box(".meeting-type-option"),
    typeLabel: box(".meeting-type-label"),
    modeStatus: box("#meetingModeStatus"),
    refresh: box("#refreshCurrent"),
    week: box(".week-picker > [data-ui-trigger]"),
    rehearsal: box("#rehearsalBadge"),
    ribbon: box("#onAirRibbon"),
    ribbonHidden: document.querySelector("#onAirRibbon")?.hidden,
    priorityLive: box("#priorityLiveIndicator"),
    headerText: document.querySelector(".app-header")?.textContent || ""
  };
});

(async () => {
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const base = `http://127.0.0.1:${server.address().port}`;
  const browser = await chromium.launch({ executablePath: chromeExecutable(), args: ["--no-sandbox"] });
  try {
    for (const theme of ["dark", "light"]) {
      for (const width of [320, 390, 600, 768, 1024]) {
        const { context, page, errors } = await openPanel(browser, base, { width, theme });
        const m = await measure(page);
        const tag = `${theme}/${width}`;
        assert.equal(m.coarse, true, `${tag}: coarse pointer emulated`);
        assert.ok(m.scrollWidth <= m.innerWidth, `${tag}: no horizontal overflow (${m.scrollWidth} > ${m.innerWidth})`);
        // Critical controls visible; proxied originals hidden.
        for (const key of ["profile", "search", "connection", "settings", "more"]) {
          assert.notEqual(m[key].display, "none", `${tag}: ${key} visible`);
          assert.ok(m[key].width >= 44 && m[key].height >= 44,
            `${tag}: ${key} is a 44px coarse target (${Math.round(m[key].width)}x${Math.round(m[key].height)})`);
          assert.ok(m[key].left >= 0 && m[key].right <= width + 1, `${tag}: ${key} inside viewport`);
        }
        for (const key of ["historyOriginal", "themeOriginal", "guideOriginal"]) {
          assert.equal(m[key].display, "none", `${tag}: ${key} hidden behind More`);
        }
        assert.ok(m.searchIcon.width >= 19 && m.searchIcon.height >= 19,
          `${tag}: header icon does not shrink (${m.searchIcon.width}x${m.searchIcon.height})`);
        // LIVE + rehearsal + ribbon never hide.
        assert.equal(m.live.opacity, "1", `${tag}: VIVO visible`);
        assert.ok(m.live.width > 0 && m.live.right <= width + 1, `${tag}: VIVO inside viewport`);
        assert.notEqual(m.rehearsal.display, "none", `${tag}: ENSAIO badge visible`);
        assert.notEqual(m.ribbon.display, "none", `${tag}: ribbon not display:none`);
        assert.equal(m.priorityLive.display, "none", `${tag}: HUD VIVO mirror does not cover header controls`);
        // Badge migrated to the More trigger.
        assert.equal(m.moreCount.text, "2", `${tag}: badge count on More`);
        assert.notEqual(m.moreCount.display, "none", `${tag}: badge visible on More`);
        assert.match(m.more.ariaLabel, /2/, `${tag}: More accessible name carries the count`);
        // Accessible names survive the narrow collapses.
        assert.ok(m.profile.ariaLabel.includes(PROFILE_NAME), `${tag}: profile name in aria-label`);
        assert.match(m.connection.ariaLabel, /fonte online/, `${tag}: connection state in aria-label (${m.connection.ariaLabel})`);
        if (width <= 599) {
          assert.ok(m.header.height <= 56, `${tag}: header one line <=56px (${m.header.height})`);
          const centers = ["profile", "search", "connection", "live", "settings", "more"].map((k) => m[k].centerY);
          assert.ok(Math.max(...centers) - Math.min(...centers) <= 4,
            `${tag}: header controls share one row (spread ${Math.max(...centers) - Math.min(...centers)})`);
          assert.ok(m.titleWrap.width <= 1, `${tag}: title visually hidden, kept for screen readers`);
          assert.ok(m.title.text.length > 0, `${tag}: title text still in the DOM`);
        } else {
          assert.ok(m.title.width > 40, `${tag}: title visible`);
        }
        if (width <= 600) {
          assert.equal(m.profileName.display, "none", `${tag}: profile is avatar-only`);
          assert.ok(Math.abs(m.segmented.width - m.toolbar.width) <= 2,
            `${tag}: segmented is full-width (${m.segmented.width} vs ${m.toolbar.width})`);
          assert.ok(m.option.height >= 44, `${tag}: segmented option 44px (${m.option.height})`);
          assert.equal(m.typeLabel.display, "none", `${tag}: duplicate meeting label hidden`);
          assert.equal(m.modeStatus.display, "none", `${tag}: duplicate mode status hidden`);
          assert.ok(m.refresh.height >= 44 && m.week.height >= 44,
            `${tag}: Atualizar/Semana 44px (${m.refresh.height}/${m.week.height})`);
          assert.ok(m.toolbar.height <= 132, `${tag}: toolbar does not stack tall (${m.toolbar.height})`);
        } else {
          assert.notEqual(m.profileName.display, "none", `${tag}: profile name visible`);
        }
        if (width <= 470) {
          assert.equal(m.connectionLabel.display, "none", `${tag}: connection is dot-only`);
        } else {
          assert.notEqual(m.connectionLabel.display, "none", `${tag}: connection label visible`);
        }
        assert.deepEqual(errors, [], `${tag}: no page errors (${errors.join("; ")})`);
        await context.close();
      }
    }

    // --- More menu: hover never opens; keyboard opens, arrows move, Esc returns focus.
    {
      const { context, page, errors } = await openPanel(browser, base, { width: 390, theme: "dark" });
      const more = page.locator("#headerMoreTrigger");
      const panel = page.locator(".header-more-panel");
      await more.hover();
      await page.waitForTimeout(450);
      assert.equal(await panel.isHidden(), true, "hover does not open the More menu");
      await more.focus();
      await page.keyboard.press("ArrowDown");
      await page.waitForTimeout(350);
      assert.equal(await panel.isVisible(), true, "ArrowDown opens the More menu");
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreHistory", "first item focused");
      await page.keyboard.press("ArrowDown");
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreTheme", "ArrowDown moves to theme");
      await page.keyboard.press("ArrowDown");
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreGuide", "ArrowDown moves to guide");
      await page.keyboard.press("ArrowUp");
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreTheme", "ArrowUp moves back");
      await page.keyboard.press("Escape");
      await page.waitForFunction(() => document.querySelector(".header-more-panel").hidden);
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreTrigger", "Esc returns focus to More");

      // History proxy: opens the original popover, Esc lands back on More.
      await more.click();
      await page.waitForTimeout(350);
      assert.equal(await page.locator("#headerMoreHistoryCount").isVisible(), true, "badge also inside the menu");
      await page.locator("#headerMoreHistory").click();
      await page.waitForTimeout(400);
      assert.equal(await page.locator(".notification-history").isVisible(), true, "history proxy opens the original popover");
      assert.equal(await page.locator(".history-trigger").getAttribute("aria-expanded"), "true", "original trigger state intact");
      await page.keyboard.press("Escape");
      await page.waitForFunction(() => document.querySelector(".notification-history").hidden);
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreTrigger",
        "closing the proxied popover returns focus to More");

      // Theme proxy: flips the theme and the menu copy follows.
      await more.click();
      await page.waitForTimeout(350);
      assert.match(await page.locator("#headerThemeLabel").textContent(), /claro/, "theme item offers light in dark theme");
      await page.locator("#headerMoreTheme").click();
      await page.waitForFunction(() => document.body.dataset.panelTheme === "light");
      await more.click();
      await page.waitForTimeout(350);
      assert.match(await page.locator("#headerThemeLabel").textContent(), /escuro/, "theme item offers dark after switching");
      assert.match(await page.locator("#headerThemeDesc").textContent(), /claro/, "theme description shows current theme");

      // Guide proxy: opens /guide in a new tab through the original link.
      const popupPromise = context.waitForEvent("page", { timeout: 5000 });
      await page.locator("#headerMoreGuide").click();
      const popup = await popupPromise;
      await popup.waitForLoadState("domcontentloaded").catch(() => {});
      assert.match(popup.url(), /\/guide/, `guide proxy opens the guide (${popup.url()})`);
      await popup.close();
      assert.deepEqual(errors, [], `menu flow: no page errors (${errors.join("; ")})`);
      await context.close();
    }

    // --- EN: no PT leak in the bar, menu and accessible names translated.
    {
      const { context, page, errors } = await openPanel(browser, base, { width: 390, theme: "dark", language: "en" });
      const m = await measure(page);
      assert.ok(!m.headerText.includes("Painel"), `EN header has no "Painel" leak (${m.headerText.replace(/\s+/g, " ").trim()})`);
      assert.match(m.connection.ariaLabel, /^Connection: /, `EN connection name (${m.connection.ariaLabel})`);
      assert.match(m.more.ariaLabel, /^More actions/, `EN More name (${m.more.ariaLabel})`);
      assert.match(m.profile.ariaLabel, /^Current congregation: /, `EN profile name (${m.profile.ariaLabel})`);
      assert.equal(m.live.text, "LIVE", "EN live label");
      await page.locator("#headerMoreTrigger").click();
      await page.waitForTimeout(350);
      const menuText = await page.locator(".header-more-panel").textContent();
      for (const expected of ["History", "Notifications since the server started", "Enable light theme", "Currently dark", "Quick guide", "Opens the quick guide in a new tab"]) {
        assert.ok(menuText.includes(expected), `EN menu contains "${expected}"`);
      }
      assert.deepEqual(errors, [], `EN: no page errors (${errors.join("; ")})`);
      await context.close();
    }

    console.log("Panel narrow checks passed (320/390/600/768/1024 x light/dark, More menu keyboard/proxies, badge, EN).");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
