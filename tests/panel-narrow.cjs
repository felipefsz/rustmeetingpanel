"use strict";
/* Astryx TopNav regression: brand + title always visible, one ghost
   control height, profile/search/settings move into the More menu at
   <=599px (proxies of the hidden originals), configurable panel font
   size scales the root (dialogs included), mobile density, and the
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
function makeState(theme, language, panelScale = "normal") {
  return {
    revision: 1,
    overlay: { visible: true, mode: "cover", performanceMode: "full", selectedPartId: "p1", speakers: [], activeSpeakerIndices: [] },
    settings: { sourceLanguage: language, outputResolution: "auto", panelTheme: theme, liveIndicatorStyle: "vivo", panelScale },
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

async function openPanel(browser, base, { width, theme = "dark", language = "pt", panelScale = "normal" }) {
  currentState = makeState(theme, language, panelScale);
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
  // Entrance animation settled (opacity), not a fixed sleep: flaky otherwise.
  await page.waitForFunction(() =>
    Number(getComputedStyle(document.querySelector("#liveIndicator")).opacity) > 0.99,
    null, { timeout: 8000 });
  await page.waitForTimeout(120);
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
    brand: box(".app-brand"),
    headerAriaLabel: document.querySelector(".app-header")?.getAttribute("aria-label") || "",
    titleScrollWidth: document.querySelector(".app-header h1")?.scrollWidth || 0,
    titleClientWidth: document.querySelector(".app-header h1")?.clientWidth || 0,
    titleFontSize: parseFloat(getComputedStyle(document.querySelector(".app-header h1")).fontSize),
    rootFontSize: parseFloat(getComputedStyle(document.documentElement).fontSize),
    shellPaddingInline: parseFloat(getComputedStyle(document.querySelector(".app-shell")).paddingLeft),
    summaryPadding: parseFloat(getComputedStyle(document.querySelector(".meeting-summary")).paddingLeft),
    weekTitleFontSize: parseFloat(getComputedStyle(document.querySelector("#meetingTitle")).fontSize),
    narrowItemsHidden: [...document.querySelectorAll(".header-more-narrow")].map((el) => el.hidden),
    headerText: document.querySelector(".app-header")?.textContent || ""
  };
});

(async () => {
  await new Promise((r) => server.listen(38107, "127.0.0.1", r));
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
        // Bar: declared height, brand + title always visible (never
        // sr-only), title at TopNav size, not a headline.
        assert.equal(Math.round(m.header.height), width <= 760 ? 52 : 56,
          `${tag}: bar height ${m.header.height}`);
        assert.ok(m.brand.width >= 27 && m.brand.height >= 27, `${tag}: brand mark visible`);
        assert.notEqual(m.title.display, "none", `${tag}: title visible`);
        assert.ok(m.title.width > 40 && m.title.height > 10,
          `${tag}: title has real size (${Math.round(m.title.width)}x${Math.round(m.title.height)})`);
        assert.ok(m.titleFontSize <= 16.5, `${tag}: title is 1rem, not headline (${m.titleFontSize})`);
        assert.ok(m.headerAriaLabel.length > 0, `${tag}: bar has aria-label`);
        // Connection + More always in the bar; profile/search/settings
        // join them above 599px and move into the More menu below it.
        const inBar = width <= 599 ? ["connection", "more"] : ["profile", "search", "connection", "settings", "more"];
        for (const key of inBar) {
          assert.notEqual(m[key].display, "none", `${tag}: ${key} visible`);
          assert.ok(m[key].width >= 44 && m[key].height >= 44,
            `${tag}: ${key} is a 44px coarse target (${Math.round(m[key].width)}x${Math.round(m[key].height)})`);
          assert.ok(m[key].left >= 0 && m[key].right <= width + 1, `${tag}: ${key} inside viewport`);
        }
        if (width <= 599) {
          for (const key of ["profile", "search", "settings"]) {
            assert.equal(m[key].display, "none", `${tag}: ${key} moved into More`);
          }
          assert.deepEqual(m.narrowItemsHidden, [false, false, false, false],
            `${tag}: narrow More items enabled`);
        } else {
          assert.deepEqual(m.narrowItemsHidden, [true, true, true, true],
            `${tag}: narrow More items disabled`);
          const heights = ["profile", "search", "connection", "live", "settings", "more"].map((k) => m[k].height);
          assert.ok(Math.max(...heights) - Math.min(...heights) <= 1,
            `${tag}: all bar controls same height (${heights.map(Math.round).join("/")})`);
        }
        for (const key of ["historyOriginal", "themeOriginal", "guideOriginal"]) {
          assert.equal(m[key].display, "none", `${tag}: ${key} hidden behind More`);
        }
        if (width > 599) {
          assert.ok(m.searchIcon.width >= 19 && m.searchIcon.height >= 19,
            `${tag}: header icon does not shrink (${m.searchIcon.width}x${m.searchIcon.height})`);
        }
        // LIVE + rehearsal + ribbon never hide.
        assert.ok(Number(m.live.opacity) > 0.99, `${tag}: status pill visible (${m.live.opacity})`);
        assert.equal(m.live.text, "ENSAIO", `${tag}: rehearsal pill never says VIVO`);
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
          const centers = ["connection", "live", "more"].map((k) => m[k].centerY);
          assert.ok(Math.max(...centers) - Math.min(...centers) <= 4,
            `${tag}: header controls share one row (spread ${Math.max(...centers) - Math.min(...centers)})`);
          if (width === 390) {
            assert.ok(m.titleScrollWidth <= m.titleClientWidth + 1,
              `${tag}: title whole, no truncation (${m.titleScrollWidth} > ${m.titleClientWidth})`);
          }
          // Mobile density: 0.9375 root, compact shell/summary.
          assert.ok(Math.abs(m.rootFontSize - 15) < 0.1, `${tag}: density root 15px (${m.rootFontSize})`);
          assert.equal(m.summaryPadding, 16, `${tag}: summary padding 16`);
          assert.ok(m.weekTitleFontSize <= 1.35 * m.rootFontSize + 0.5,
            `${tag}: week title <=1.35rem (${m.weekTitleFontSize})`);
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
        if (width <= 599) {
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
      assert.equal(await page.evaluate(() => document.activeElement?.id), "headerMoreProfile", "first item is the narrow profile proxy");
      for (const id of ["headerMoreSearch", "headerMoreSettings", "headerMoreHistory", "headerMoreTheme", "headerMoreGuide"]) {
        await page.keyboard.press("ArrowDown");
        assert.equal(await page.evaluate(() => document.activeElement?.id), id, `ArrowDown moves to ${id}`);
      }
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
      assert.equal(m.live.text, "REHEARSAL", "EN rehearsal pill never says LIVE");
      await page.locator("#headerMoreTrigger").click();
      await page.waitForTimeout(350);
      const menuText = await page.locator(".header-more-panel").textContent();
      assert.equal(m.headerAriaLabel, "Panel top bar", `EN bar label (${m.headerAriaLabel})`);
      for (const expected of ["Switch congregation", "Search parts, media and commands", "Settings", "Customize the panel", "History", "Notifications since the server started", "Enable light theme", "Currently dark", "Quick guide", "Opens the quick guide in a new tab"]) {
        assert.ok(menuText.includes(expected), `EN menu contains "${expected}"`);
      }
      assert.deepEqual(errors, [], `EN: no page errors (${errors.join("; ")})`);
      await context.close();
    }

    // --- Narrow proxies: profile/search/settings open from the More menu.
    {
      const { context, page, errors } = await openPanel(browser, base, { width: 390, theme: "dark" });
      const more = page.locator("#headerMoreTrigger");
      await more.click();
      await page.waitForTimeout(350);
      assert.match(await page.locator("#headerMoreProfileName").textContent(), /Congregação Central/,
        "narrow profile item carries the congregation name");
      await page.locator("#headerMoreProfile").click();
      await page.waitForFunction(() => document.querySelector("#profilesDialog").open);
      await page.keyboard.press("Escape");
      await page.waitForFunction(() => !document.querySelector("#profilesDialog").open);
      await page.waitForFunction(() => document.activeElement?.id === "headerMoreTrigger");
      await more.click();
      await page.waitForTimeout(350);
      await page.locator("#headerMoreSearch").click();
      await page.waitForFunction(() => document.querySelector("#commandPaletteDialog").open);
      await page.keyboard.press("Escape");
      await page.waitForFunction(() => !document.querySelector("#commandPaletteDialog").open);
      await more.click();
      await page.waitForTimeout(350);
      await page.locator("#headerMoreSettings").click();
      await page.waitForFunction(() => document.querySelector("#settingsDialog").open);
      await page.locator("#cancelSettings").click();
      await page.waitForFunction(() => !document.querySelector("#settingsDialog").open);
      assert.deepEqual(errors, [], `narrow proxies: no page errors (${errors.join("; ")})`);
      await context.close();
    }

    // --- Configurable font: preview on change, revert on discard,
    //     apply persists (localStorage mirror + root scale, dialogs too).
    {
      const { context, page, errors } = await openPanel(browser, base, { width: 1024, theme: "dark" });
      const rootFont = () => page.evaluate(() => parseFloat(getComputedStyle(document.documentElement).fontSize));
      const dialogFont = () => page.evaluate(() =>
        parseFloat(getComputedStyle(document.querySelector(".settings-dialog-grid label")).fontSize));
      assert.ok(Math.abs(await rootFont() - 16) < 0.1, "root starts at 16px");
      await page.locator("#openSettings").click();
      await page.waitForFunction(() => document.querySelector("#settingsDialog").open);
      const labelBefore = await dialogFont();
      await page.evaluate(() => {
        const select = document.querySelector("#quickPanelScale");
        select.value = "large";
        select.dispatchEvent(new Event("change", { bubbles: true }));
      });
      await page.waitForFunction(() => Math.abs(parseFloat(getComputedStyle(document.documentElement).fontSize) - 18) < 0.1);
      assert.ok(await dialogFont() > labelBefore, "dialog text scales with the preview");
      // Discard: cancel asks, confirming reverts to the saved size.
      await page.locator("#cancelSettings").click();
      await page.waitForFunction(() => document.querySelector("#confirmDialog").open);
      await page.locator("#confirmAction").click();
      await page.waitForFunction(() => !document.querySelector("#settingsDialog").open);
      assert.ok(Math.abs(await rootFont() - 16) < 0.1, `discard reverts font (${await rootFont()})`);
      // Apply small: root 14.4 and the mirror survives a reload.
      await page.locator("#openSettings").click();
      await page.waitForFunction(() => document.querySelector("#settingsDialog").open);
      await page.evaluate(() => {
        const select = document.querySelector("#quickPanelScale");
        select.value = "small";
        select.dispatchEvent(new Event("change", { bubbles: true }));
      });
      await page.locator("#finishSettings").click();
      await page.waitForFunction(() => !document.querySelector("#settingsDialog").open);
      assert.ok(Math.abs(await rootFont() - 14.4) < 0.1, `applied small root (${await rootFont()})`);
      assert.equal(await page.evaluate(() => localStorage.getItem("mp-panel-font-scale-v2")), "small",
        "localStorage mirror written");
      await page.reload({ waitUntil: "domcontentloaded" });
      await page.waitForFunction(() => Math.abs(parseFloat(getComputedStyle(document.documentElement).fontSize) - 14.4) < 0.1);
      assert.deepEqual(errors, [], `font scale: no page errors (${errors.join("; ")})`);
      await context.close();
    }

    // --- Large font at 320 + the 471-760 density band: no overflow.
    {
      const { context, page, errors } = await openPanel(browser, base, { width: 320, theme: "light", panelScale: "large" });
      const m = await measure(page);
      assert.ok(Math.abs(m.rootFontSize - 16.875) < 0.1, `large+density root (${m.rootFontSize})`);
      assert.ok(m.scrollWidth <= m.innerWidth, `large/320 no overflow (${m.scrollWidth} > ${m.innerWidth})`);
      assert.ok(m.title.width > 40, "large/320 title still visible");
      assert.deepEqual(errors, [], `large/320: no page errors (${errors.join("; ")})`);
      await context.close();
    }
    {
      const { context, page, errors } = await openPanel(browser, base, { width: 700, theme: "dark" });
      const m = await measure(page);
      assert.equal(Math.round(m.header.height), 52, `700 bar 52 (${m.header.height})`);
      assert.equal(m.shellPaddingInline, 14, `700 shell padding 14 (${m.shellPaddingInline})`);
      assert.equal(m.summaryPadding, 16, `700 summary padding 16 (${m.summaryPadding})`);
      assert.ok(m.scrollWidth <= m.innerWidth, `700 no overflow (${m.scrollWidth} > ${m.innerWidth})`);
      assert.deepEqual(errors, [], `700: no page errors (${errors.join("; ")})`);
      await context.close();
    }

    console.log("Panel narrow checks passed (320/390/600/768/1024 x light/dark, TopNav, narrow proxies, font scale, density, EN).");
  } finally {
    await browser.close();
    server.close();
  }
})().catch((error) => { console.error(error); process.exit(1); });
