const assert = require("node:assert/strict");
function loadPlaywright() {
    try { return require("playwright"); }
    catch (e) { return require(process.env.PLAYWRIGHT_PATH); }
}
const { chromium } = loadPlaywright();
const base = process.env.PANEL_TEST_URL || "http://127.0.0.1:9387";

async function api(path, options = {}) {
    const r = await fetch(`${base}${path}`, {
        headers: { "Content-Type": "application/json", "X-MeetingPanel-Action": "1" },
        ...options
    });
    assert(r.ok, `${path} ${r.status}`);
    return r.json();
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
    const original = (await api("/api/state")).settings;
    const browser = await chromium.launch({
        executablePath: require("./browser-path.cjs").chromeExecutable(), headless: true
    });
    try {
        // Checklist off: its command must not be listed.
        await api("/api/settings", { method: "POST", body: JSON.stringify({ settings: { preflightEnabled: false, multiviewEnabled: false } }) });
        const page = await browser.newPage({ viewport: { width: 1280, height: 850 } });
        const errors = [];
        page.on("pageerror", (e) => errors.push(e.message));
        await page.goto(`${base}/panel`, { waitUntil: "domcontentloaded" });
        await page.waitForTimeout(900);

        // Ctrl+K opens, Ctrl+K again closes (toggle).
        await page.keyboard.press("Control+k");
        await page.waitForTimeout(250);
        assert.equal(await page.evaluate(() => document.querySelector("#commandPaletteDialog").open), true, "palette opens");
        // Token AND + title ranking: "backup exportar" -> export first.
        await page.fill("#commandPaletteInput", "backup exportar");
        await page.waitForTimeout(250);
        let first = await page.evaluate(() =>
            document.querySelector("#commandPaletteResults .command-palette-result strong")?.textContent || "");
        assert.match(first, /backup/i, `export backup ranked first, got ${first}`);
        // Dead commands absent.
        await page.fill("#commandPaletteInput", "checklist");
        await page.waitForTimeout(250);
        let titles = await page.evaluate(() =>
            [...document.querySelectorAll("#commandPaletteResults .command-palette-result")].map((n) =>
                n.querySelector(".command-palette-result-category").textContent + ":" + n.querySelector("strong").textContent));
        assert(!titles.some((t) => /^(Comando|Command):Checklist$/.test(t)), `checklist command listed while disabled: ${titles}`);
        await page.fill("#commandPaletteInput", "multiview");
        await page.waitForTimeout(250);
        titles = await page.evaluate(() =>
            [...document.querySelectorAll("#commandPaletteResults .command-palette-result")].map((n) =>
                n.querySelector(".command-palette-result-category").textContent + ":" + n.querySelector("strong").textContent));
        assert(!titles.some((t) => /^(Comando|Command):Multiview$/.test(t)), `multiview command listed while disabled: ${titles}`);
        // Settings field search finds the field by label.
        await page.fill("#commandPaletteInput", "qualidade de vídeo");
        await page.waitForTimeout(250);
        first = await page.evaluate(() =>
            document.querySelector("#commandPaletteResults .command-palette-result strong")?.textContent || "");
        assert.match(first, /Qualidade/i, `settings field found, got ${first}`);
        // Home does not steal the caret while a query exists.
        await page.evaluate(() => {
            const input = document.querySelector("#commandPaletteInput");
            input.focus(); input.setSelectionRange(4, 4);
        });
        await page.keyboard.press("Home");
        assert.equal(await page.evaluate(() => document.querySelector("#commandPaletteInput").selectionStart), 0, "Home moves caret");
        await page.keyboard.press("Control+k");
        await page.waitForTimeout(300);
        assert.equal(await page.evaluate(() => document.querySelector("#commandPaletteDialog").open), false, "palette toggles shut");

        // Dirty settings draft survives Ctrl+K + page switch via palette.
        await page.evaluate(() => document.querySelector("#openSettings")?.click()
            || document.querySelector("#openSettingsPanel")?.click());
        await page.waitForTimeout(500);
        await page.evaluate(() => {
            const field = document.querySelector("#quickCacheWeeks");
            field.value = "8";
            field.dispatchEvent(new Event("change", { bubbles: true }));
        });
        await page.keyboard.press("Control+k");
        await page.waitForTimeout(300);
        await page.fill("#commandPaletteInput", "fontes");
        await page.waitForTimeout(250);
        await page.keyboard.press("Enter");
        await page.waitForTimeout(600);
        const draft = await page.evaluate(() => ({
            settingsOpen: document.querySelector("#settingsDialog").open,
            sourcesActive: document.querySelector('[data-settings-panel="sources"]').hidden === false,
            cacheWeeks: document.querySelector("#quickCacheWeeks").value,
            dirty: document.querySelector("#settingsDraftStatus").classList.contains("is-dirty")
        }));
        assert.equal(draft.settingsOpen, true, "settings still open");
        assert.equal(draft.sourcesActive, true, "switched to Fontes");
        assert.equal(draft.cacheWeeks, "8", "dirty draft value preserved");
        assert.equal(draft.dirty, true, "draft still dirty");

        // Enter in congregation search does not apply/close.
        await page.fill("#congregationSearch", "Pacajus");
        await page.keyboard.press("Enter");
        await page.waitForTimeout(700);
        assert.equal(await page.evaluate(() => document.querySelector("#settingsDialog").open), true,
            "Enter in congregation search kept settings open");

        // Media shortcut rows visible without any video playing.
        await page.evaluate(() => document.querySelector('[data-settings-page="shortcuts"]').click());
        await page.waitForTimeout(300);
        const rows = await page.evaluate(() =>
            [...document.querySelectorAll("#shortcutList .shortcut-row select")].map((n) => n.value));
        assert(rows.includes("mediaPlayPause"), `media rows visible: ${rows}`);

        // Reserved key refused at capture.
        await page.evaluate(() => {
            const input = document.querySelector("#shortcutList .shortcut-key");
            input.focus();
            input.dispatchEvent(new KeyboardEvent("keydown", { key: "Tab", bubbles: true, cancelable: true }));
        });
        await page.waitForTimeout(200);
        const firstKey = await page.evaluate(() =>
            document.querySelector("#shortcutList .shortcut-key").value);
        assert.notEqual(firstKey, "Tab", "Tab refused as shortcut");

        await page.evaluate(() => document.activeElement?.blur());
        // Palette a11y: results out of tab order, aria-expanded tracks
        // whether there are results, chip/meta never echo each other.
        await page.keyboard.press("Control+k");
        await page.waitForTimeout(300);
        const paletteA11y = await page.evaluate(() => ({
            tabIndexes: [...document.querySelectorAll("#commandPaletteResults .command-palette-result")]
                .map((n) => n.tabIndex),
            expanded: document.querySelector("#commandPaletteInput").getAttribute("aria-expanded"),
            echoes: [...document.querySelectorAll("#commandPaletteResults .command-palette-result")]
                .filter((n) => n.querySelector("small").textContent.trim()
                    && n.querySelector("small").textContent.trim()
                        === n.querySelector(".command-palette-result-category").textContent.trim())
                .length,
            tooltip: document.querySelector("#openSearch").dataset.uiTooltip || document.querySelector("#openSearch").title
        }));
        assert(paletteA11y.tabIndexes.length > 0 && paletteA11y.tabIndexes.every((t) => t === -1),
            `results tabindex=-1: ${paletteA11y.tabIndexes}`);
        assert.equal(paletteA11y.expanded, "true", "aria-expanded with results");
        assert.equal(paletteA11y.echoes, 0, "no chip/meta echo");
        assert.match(paletteA11y.tooltip, /Ctrl\+K/, `search tooltip names shortcut: ${paletteA11y.tooltip}`);
        await page.fill("#commandPaletteInput", "zzzz-nada-aqui");
        await page.waitForTimeout(300);
        assert.equal(await page.evaluate(() =>
            document.querySelector("#commandPaletteInput").getAttribute("aria-expanded")), "false",
            "aria-expanded without results");
        await page.keyboard.press("Escape");
        await page.waitForTimeout(300);

        // Reset-per-page exists on every applicable settings page.
        const restorePages = await page.evaluate(() =>
            [...document.querySelectorAll("[data-restore-page]")].map((b) => b.dataset.restorePage));
        for (const pageName of ["general", "panels", "layout", "lower-thirds", "qr-codes",
                                "graphs", "sources", "operation", "shortcuts"]) {
            assert(restorePages.includes(pageName), `restore defaults on ${pageName}: ${restorePages}`);
        }

        // Concurrent change while the dialog is open is not reverted:
        // draft edits cacheWeeks, the server changes cacheMaxGb, Apply
        // must keep both (diff is draft x base, not draft x live).
        await page.evaluate(() => document.querySelector('[data-settings-page="general"]').click());
        await page.waitForTimeout(200);
        await page.evaluate(() => {
            const field = document.querySelector("#quickCacheWeeks");
            field.value = "8";
            field.dispatchEvent(new Event("change", { bubbles: true }));
        });
        await api("/api/settings", { method: "POST", body: JSON.stringify({ settings: { cacheMaxGb: 12 } }) });
        await page.evaluate(() => document.querySelector("#finishSettings").click());
        await page.waitForTimeout(900);
        let nowSettings = (await api("/api/state")).settings;
        assert.equal(nowSettings.cacheWeeks, 8, "draft change applied");
        assert.equal(nowSettings.cacheMaxGb, 12, "concurrent change preserved");

        // Reset Tudo calls the server reset immediately (not a draft
        // simulation): gridColumns returns to default without Apply,
        // identity fields survive.
        await api("/api/settings", { method: "POST", body: JSON.stringify({ settings: { gridColumns: 5 } }) });
        await page.evaluate(() => document.querySelector("#openSettings")?.click()
            || document.querySelector("#openSettingsPanel")?.click());
        await page.waitForTimeout(500);
        await page.evaluate(() => document.querySelector('[data-settings-page="reset"]').click());
        await page.waitForTimeout(200);
        await page.evaluate(() => document.querySelector("#resetAllSettings").click());
        await page.waitForTimeout(300);
        const confirmText = await page.evaluate(() =>
            document.querySelector("#confirmMessage").textContent);
        assert.match(confirmText, /sem esperar o Aplicar|without waiting for Apply/i,
            `honest immediate scope: ${confirmText}`);
        await page.evaluate(() => document.querySelector("#confirmAction").click());
        await page.waitForTimeout(900);
        nowSettings = (await api("/api/state")).settings;
        assert.equal(nowSettings.gridColumns, 3, "server reset applied immediately");
        assert.equal(nowSettings.cacheWeeks, 3, "server reset restored defaults");
        // Put the operator's settings back for the next test.
        await api("/api/settings", { method: "POST", body: JSON.stringify({ settings: original }) })
            .catch(() => {});

        assert.deepEqual(errors, [], `page errors: ${errors.join("; ")}`);
        console.log("palette-settings ok");
    } finally {
        await browser.close();
        await api("/api/settings", { method: "POST", body: JSON.stringify({ settings: {
            preflightEnabled: original.preflightEnabled !== false,
            multiviewEnabled: original.multiviewEnabled !== false } }) }).catch(() => {});
    }
})().catch((e) => { console.error(e); process.exit(1); });
