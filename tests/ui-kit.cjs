"use strict";

// UI kit primitives (popover and menu): behavior, ARIA, keyboard and motion.
// Needs the panel server running (PANEL_TEST_URL, default http://127.0.0.1:9387).
const assert = require("node:assert/strict");
const { chromium } = require("playwright");

const base = process.env.PANEL_TEST_URL || "http://127.0.0.1:9387";

(async () => {
  const browser = await chromium.launch({ executablePath: require("./browser-path.cjs").chromeExecutable(), args: ["--no-sandbox"] });
  const errors = [];
  try {
    const page = await browser.newPage({ viewport: { width: 1400, height: 900 } });
    page.on("pageerror", (error) => errors.push(String(error)));
    await page.goto(`${base}/panel.html`, { waitUntil: "domcontentloaded" });
    await page.waitForFunction(() => window.UIKit && document.querySelector("#connectionStatus")?.getAttribute("aria-haspopup"));

    // 1. Springs become compositor-friendly easings with a sane duration.
    const spring = await page.evaluate(() => window.UIKit.spring("menuOpen"));
    assert.match(spring.easing, /^(linear\(|cubic-bezier\()/);
    assert.ok(spring.duration >= 160 && spring.duration <= 900, `spring duration ${spring.duration}`);

    // 2. Popover: aria wiring, open, grow animation, Escape returns focus.
    const trigger = page.locator("#connectionStatus");
    const panel = page.locator(".connection-menu .sync-status");
    assert.equal(await trigger.getAttribute("aria-expanded"), "false");
    assert.equal(await panel.isHidden(), true);
    await trigger.click();
    assert.equal(await trigger.getAttribute("aria-expanded"), "true");
    assert.equal(await panel.isVisible(), true);
    assert.equal(await page.locator(".connection-menu").getAttribute("open"), "");
    const growing = await page.waitForFunction(() => {
      const el = document.querySelector(".connection-menu .sync-status");
      return el && el.getAnimations().some((a) => a.playState === "running" || a.currentTime > 0);
    }, null, { timeout: 2000 }).then(() => true).catch(() => false);
    assert.ok(growing, "panel should grow with an animation");
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => document.querySelector(".connection-menu .sync-status").hidden);
    assert.equal(await trigger.getAttribute("aria-expanded"), "false");
    assert.equal(await page.evaluate(() => document.activeElement?.id), "connectionStatus", "focus returns to the trigger");

    // 3. Only one popover is open at a time; outside press closes.
    await trigger.click();
    // History lives in the header More menu now (proxy of the hidden original).
    await page.locator("#headerMoreTrigger").click();
    await page.locator("#headerMoreHistory").click();
    assert.equal(await trigger.getAttribute("aria-expanded"), "false");
    assert.equal(await page.locator(".notification-menu [data-ui-trigger]").getAttribute("aria-expanded"), "true");
    await page.mouse.click(5, 450);
    await page.waitForFunction(() => document.querySelector(".notification-history").hidden);

    // 4. Menu primitive: roles, arrows, Home/End, typeahead, activation and Escape.
    await page.evaluate(() => {
      const root = document.createElement("div");
      root.id = "testMenu";
      root.dataset.uiMenu = "";
      root.style.cssText = "position:fixed;left:40px;top:300px";
      root.innerHTML = `<button type="button" data-ui-trigger id="testMenuTrigger">Menu</button>
        <div data-ui-panel hidden>
          <button type="button" role="menuitem" class="ui-menu-item"><span class="ui-menu-item-icon"></span><span>Alpha</span></button>
          <button type="button" role="menuitem" class="ui-menu-item"><span class="ui-menu-item-icon"></span><span>Bravo</span></button>
          <button type="button" role="menuitem" aria-disabled="true" class="ui-menu-item"><span class="ui-menu-item-icon"></span><span>Skipped</span></button>
          <button type="button" role="menuitemcheckbox" aria-checked="false" data-ui-keep-open class="ui-menu-item"><span class="ui-menu-item-icon"></span><span>Charlie</span></button>
        </div>`;
      document.body.append(root);
      window.UIKit.init(root.parentElement);
      window.__picked = [];
      root.querySelectorAll('[role^="menuitem"]').forEach((item) => item.addEventListener("click", () => window.__picked.push(item.textContent.trim())));
    });
    const menuTrigger = page.locator("#testMenuTrigger");
    await menuTrigger.focus();
    await page.keyboard.press("ArrowDown");
    assert.equal(await page.evaluate(() => document.activeElement.textContent.trim()), "Alpha");
    assert.equal(await page.locator("#testMenu [data-ui-panel]").getAttribute("role"), "menu");
    await page.keyboard.press("ArrowDown");
    await page.keyboard.press("ArrowDown");
    assert.equal(await page.evaluate(() => document.activeElement.textContent.trim()), "Charlie", "disabled items are skipped");
    await page.keyboard.press("ArrowDown");
    assert.equal(await page.evaluate(() => document.activeElement.textContent.trim()), "Alpha", "focus wraps around");
    await page.keyboard.press("End");
    assert.equal(await page.evaluate(() => document.activeElement.textContent.trim()), "Charlie");
    await page.keyboard.press("Home");
    await page.keyboard.type("b");
    assert.equal(await page.evaluate(() => document.activeElement.textContent.trim()), "Bravo", "typeahead");
    await page.keyboard.press("Enter");
    assert.deepEqual(await page.evaluate(() => window.__picked), ["Bravo"]);
    await page.waitForFunction(() => document.querySelector("#testMenu [data-ui-panel]").hidden);
    assert.equal(await page.evaluate(() => document.activeElement.id), "testMenuTrigger", "activation closes and restores focus");
    await menuTrigger.click();
    await page.locator('[role="menuitemcheckbox"]').click();
    assert.equal(await page.locator('[role="menuitemcheckbox"]').getAttribute("aria-checked"), "true");
    assert.equal(await page.locator("#testMenu [data-ui-panel]").isVisible(), true, "data-ui-keep-open keeps the menu open");
    await page.keyboard.press("Escape");

    // 5. Reduced motion: the panel opens without any animation.
    await page.emulateMedia({ reducedMotion: "reduce" });
    await trigger.click();
    assert.equal(await panel.evaluate((element) => element.getAnimations().length), 0, "no animation with reduced motion");
    await page.keyboard.press("Escape");

    // 6. Toast anatomy: icon, message, dismiss, status role; closes on demand.
    await page.emulateMedia({ reducedMotion: "no-preference" });
    await page.evaluate(() => { document.querySelector("#toastRegion").replaceChildren(); notify("Mensagem de teste", "info"); notify("Falha de teste", "error"); });
    const toasts = page.locator("#toastRegion .toast");
    assert.equal(await toasts.count(), 2);
    assert.equal(await toasts.nth(0).getAttribute("role"), "status");
    assert.equal(await toasts.nth(1).getAttribute("role"), "alert", "errors are announced assertively");
    assert.equal((await toasts.nth(0).locator(".toast-message").textContent()).trim(), "Mensagem de teste");
    assert.ok(await toasts.nth(0).locator(".toast-icon svg").count(), "tone icon");
    await toasts.nth(0).locator(".toast-close").click();
    await page.waitForFunction(() => document.querySelectorAll("#toastRegion .toast").length === 1);

    // 7. Alert dialog: alertdialog role, Astryx alert spring, Escape closes.
    await page.evaluate(() => showDialog(elements.confirmDialog));
    assert.equal(await page.locator("#confirmDialog").getAttribute("role"), "alertdialog");
    const alertMotion = await page.evaluate(() => {
      const animations = document.querySelector("#confirmDialog > *").getAnimations();
      return {
        count: animations.length,
        duration: animations[0]?.effect.getTiming().duration,
        spring: window.UIKit.spring("alert").duration,
        frames: JSON.stringify(animations.flatMap((animation) => animation.effect.getKeyframes().map((frame) => frame.transform || "")))
      };
    });
    assert.ok(alertMotion.count >= 1, "alert dialog animates");
    assert.ok(Math.abs(alertMotion.duration - alertMotion.spring) <= 2, `alert uses the alert spring duration (${alertMotion.duration} vs ${alertMotion.spring})`);
    assert.match(alertMotion.frames, /scale\(1\.2\)/, "alert settles from 1.2x");
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => !document.querySelector("#confirmDialog").open);

    // 8. Press feedback composes with an element's own transform instead of replacing it.
    const pressed = await page.evaluate(async () => {
      const button = document.createElement("button");
      button.className = "button";
      button.textContent = "pressed";
      button.style.cssText = "position:fixed;left:200px;top:200px;transform:translateX(10px)";
      document.body.append(button);
      return button.id = "pressProbe";
    });
    const probe = page.locator("#pressProbe");
    const box = await probe.boundingBox();
    await page.mouse.move(box.x + 5, box.y + 5);
    await page.mouse.down();
    await page.waitForTimeout(250);
    const state = await probe.evaluate((element) => ({ scale: getComputedStyle(element).scale, transform: getComputedStyle(element).transform }));
    await page.mouse.up();
    assert.ok(Math.abs(Number(state.scale) - 0.975) < 0.002, `pressed button scales down (${state.scale})`);
    assert.notEqual(state.transform, "none", "existing transform is kept");

    // 8b. A finished download is announced once; later state refreshes must not bring it back.
    const announced = await page.evaluate(() => {
      const visible = () => { const t = document.querySelector("#mediaDownloadToast"); return Boolean(t && !t.dataset.closing); };
      const dismiss = () => document.querySelector("#mediaDownloadToast .toast-close")?.click();
      const done = { status: "done", percent: 100, updatedAt: new Date().toISOString() };
      renderMediaDownload({ status: "idle" });
      renderMediaDownload(done);
      const first = visible();
      dismiss(); // what the X / 6 s timer does
      renderMediaDownload(done); renderMediaDownload(done);
      const repeated = visible();
      renderMediaDownload({ ...done, updatedAt: new Date(Date.now() + 1000).toISOString() });
      const fresh = visible();
      dismiss();
      renderMediaDownload({ status: "error", message: "x", updatedAt: new Date(Date.now() - 60000).toISOString() });
      const stale = visible();
      renderMediaDownload({ status: "idle" });
      return { first, repeated, fresh, stale };
    });
    assert.deepEqual(announced, { first: true, repeated: false, fresh: true, stale: false });

    // 8c. Week picker: popover + calendar; choosing a day selects its ISO week.
    await page.locator(".week-picker [data-ui-trigger]").click();
    assert.equal(await page.locator(".week-picker [data-ui-trigger]").getAttribute("aria-expanded"), "true");
    await page.locator('[data-week-mode="date"]').click();
    await page.evaluate(() => { document.querySelector("#weekDate").value = "2026-12-09"; });
    assert.match(await page.locator(".ui-calendar-title").textContent(), /dezembro.*2026/i);
    assert.equal((await page.locator(".ui-calendar tr.is-selected-week .ui-calendar-weeknum").textContent()).trim(), "50", "Dec 9 2026 is ISO week 50");
    assert.equal(await page.locator('.ui-calendar [data-date="2026-12-09"]').getAttribute("aria-selected") ?? "", "", "aria-selected sits on the cell");
    await page.locator('.ui-calendar [data-date="2026-12-15"]').click();
    assert.equal(await page.locator("#weekDate").inputValue(), "2026-12-15");
    assert.match(await page.locator("#weekDateResult").textContent(), /51/, "the existing result text follows the calendar");
    assert.equal((await page.locator(".ui-calendar tr.is-selected-week .ui-calendar-weeknum").textContent()).trim(), "51");
    await page.keyboard.press("ArrowRight");
    assert.equal(await page.evaluate(() => document.activeElement.dataset.date), "2026-12-16");
    await page.keyboard.press("ArrowDown");
    assert.equal(await page.evaluate(() => document.activeElement.dataset.date), "2026-12-23");
    await page.keyboard.press("Home");
    assert.equal(await page.evaluate(() => document.activeElement.dataset.date), "2026-12-21", "Home goes to Monday");
    await page.keyboard.press("PageDown");
    assert.match(await page.locator(".ui-calendar-title").textContent(), /janeiro.*2027/i);
    assert.equal((await page.locator('.ui-calendar [tabindex="0"]').count()), 1, "roving tabindex has one stop");
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => document.querySelector(".week-picker-form").hidden);

    // 8d. Keyboard-only calendar: Tab from the trigger reaches a day cell
    // without the popover closing, and arrows move from there.
    await page.locator(".week-picker [data-ui-trigger]").focus();
    await page.keyboard.press("Enter");
    let reachedDay = false;
    for (let i = 0; i < 10 && !reachedDay; i++) {
      await page.keyboard.press("Tab");
      reachedDay = await page.evaluate(() => document.activeElement?.dataset?.date !== undefined);
    }
    assert.ok(reachedDay, "Tab reaches a calendar day");
    assert.equal(await page.locator(".week-picker [data-ui-trigger]").getAttribute("aria-expanded"), "true",
      "popover stays open while tabbing inside the calendar");
    const dayBefore = await page.evaluate(() => document.activeElement.dataset.date);
    await page.keyboard.press("ArrowRight");
    const dayAfter = await page.evaluate(() => document.activeElement?.dataset?.date);
    assert.ok(dayAfter && dayAfter > dayBefore, `ArrowRight moves focus ${dayBefore} -> ${dayAfter}`);
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => document.querySelector(".week-picker-form").hidden);
    assert.equal(await page.evaluate(() => document.activeElement?.closest(".week-picker") !== null), true,
      "Escape returns focus to the week picker trigger");

    // 9. true/false selects are shown as switches but stay the source of truth.
    const switchState = await page.evaluate(() => {
      const select = document.querySelector("#timelineAutoStartOnHide");
      const toggle = select.previousElementSibling;
      const seen = [];
      select.addEventListener("change", () => seen.push(select.value));
      const before = { role: toggle.getAttribute("role"), checked: toggle.getAttribute("aria-checked"), value: select.value, label: toggle.getAttribute("aria-labelledby") };
      toggle.click();
      const afterClick = { checked: toggle.getAttribute("aria-checked"), value: select.value };
      select.value = "true";
      const afterAssign = toggle.getAttribute("aria-checked");
      select.disabled = true;
      const disabled = toggle.disabled;
      select.disabled = false;
      return { before, afterClick, afterAssign, disabled, seen, hasLabel: Boolean(document.getElementById(before.label)) };
    });
    assert.equal(switchState.before.role, "switch");
    assert.equal(switchState.before.checked, String(switchState.before.value === "true"));
    assert.notEqual(switchState.afterClick.value, switchState.before.value, "click flips the select");
    assert.equal(switchState.afterClick.checked, String(switchState.afterClick.value === "true"));
    assert.equal(switchState.seen.length, 1, "a change event reaches existing handlers");
    assert.equal(switchState.afterAssign, "true", "programmatic value assignment updates the switch");
    assert.ok(switchState.hasLabel, "switch is named by its label");


    // 10. Selector + Typeahead: native select stays the source of truth, long lists are searchable.
    await page.evaluate(() => {
      const label = document.createElement("label");
      label.id = "testSelectorLabel";
      label.style.cssText = "position:fixed;left:40px;top:120px;width:260px;z-index:90;background:var(--surface)";
      label.innerHTML = `<span>Fruta</span><select id="testSelector">${["Alpha", "Bravo", "Charlie", "Delta", "Echo", "Foxtrot", "Golf", "Hotel", "India"].map((name) => `<option value="${name.toLowerCase()}">${name}</option>`).join("")}</select>`;
      document.body.append(label);
      window.__selectorChanges = [];
      label.querySelector("select").addEventListener("change", (event) => window.__selectorChanges.push(event.target.value));
    });
    await page.waitForFunction(() => document.querySelector("#testSelector")?._uiSelector);
    await page.locator("#testSelectorLabel .ui-selector-trigger").click();
    assert.equal(await page.locator("#testSelectorLabel .ui-selector-trigger").getAttribute("aria-expanded"), "true");
    assert.equal(await page.locator("#testSelectorLabel [data-ui-search]").isVisible(), true, "long lists get a search field");
    await page.locator("#testSelectorLabel [data-ui-search]").fill("bra");
    assert.equal(await page.locator('#testSelectorLabel [data-ui-value="bravo"]').isVisible(), true);
    assert.equal(await page.locator('#testSelectorLabel [data-ui-value="alpha"]').isHidden(), true, "search filters options");
    await page.keyboard.press("Enter");
    assert.equal(await page.evaluate(() => document.querySelector("#testSelector").value), "bravo");
    assert.deepEqual(await page.evaluate(() => window.__selectorChanges), ["bravo"], "change reaches existing handlers");
    assert.match(await page.locator("#testSelectorLabel .ui-selector-value").textContent(), /Bravo/);
    await page.evaluate(() => { document.querySelector("#testSelector").value = "charlie"; });
    assert.match(await page.locator("#testSelectorLabel .ui-selector-value").textContent(), /Charlie/, "programmatic value assignment updates the trigger");

    // 10b. MultiSelector keeps the menu open and summarizes the selection.
    await page.evaluate(() => {
      const wrap = document.createElement("div");
      wrap.style.cssText = "position:fixed;left:340px;top:120px;width:200px;z-index:90";
      const select = document.createElement("select");
      select.id = "testMulti";
      select.multiple = true;
      select.innerHTML = '<option value="a">A</option><option value="b">B</option><option value="c">C</option>';
      wrap.append(select);
      document.body.append(wrap);
    });
    await page.waitForFunction(() => document.querySelector("#testMulti")?._uiSelector);
    await page.evaluate(() => document.querySelector("#testMulti")._uiSelector.trigger.click());
    await page.locator('[data-ui-value="a"]').click();
    await page.locator('[data-ui-value="c"]').click();
    assert.equal(await page.evaluate(() => document.querySelector("#testMulti")._uiSelector.panel.hidden), false, "multi menu stays open");
    assert.deepEqual(await page.evaluate(() => [...document.querySelector("#testMulti").selectedOptions].map((option) => option.value)), ["a", "c"]);
    await page.keyboard.press("Escape");

    // 11. Tooltip replaces the native title and shows on hover/focus.
    await page.evaluate(() => {
      const button = document.createElement("button");
      button.id = "testTooltip";
      button.type = "button";
      button.title = "Dica de teste";
      button.setAttribute("aria-keyshortcuts", "Ctrl+K");
      button.textContent = "i";
      button.style.cssText = "position:fixed;left:40px;top:220px;z-index:90";
      document.body.append(button);
    });
    await page.waitForFunction(() => document.querySelector("#testTooltip")?._uiTooltip);
    assert.equal(await page.locator("#testTooltip").getAttribute("title"), null, "native title is replaced");
    await page.locator("#testTooltip").hover();
    await page.waitForFunction(() => !document.querySelector("#ui-tooltip")?.hidden);
    assert.match(await page.locator("#ui-tooltip").textContent(), /Dica de teste/);
    assert.match(await page.locator("#ui-tooltip kbd").textContent(), /Ctrl\+K/);
    await page.mouse.move(700, 500);
    await page.waitForFunction(() => document.querySelector("#ui-tooltip")?.hidden);

    // 12. Segmented control: arrows move and activate.
    await page.evaluate(() => {
      const group = document.createElement("div");
      group.id = "testSegmented";
      group.dataset.uiSegmented = "";
      group.style.cssText = "position:fixed;left:40px;top:280px;z-index:90;display:flex";
      group.innerHTML = '<button type="button" aria-pressed="true">Um</button><button type="button" aria-pressed="false">Dois</button>';
      group.addEventListener("click", (event) => {
        group.querySelectorAll("button").forEach((button) => button.setAttribute("aria-pressed", String(button === event.target)));
      });
      document.body.append(group);
      window.UIKit.init(group.parentElement);
    });
    await page.locator("#testSegmented button").first().focus();
    await page.keyboard.press("ArrowRight");
    assert.equal(await page.evaluate(() => document.activeElement.textContent), "Dois");
    assert.equal(await page.locator("#testSegmented button").nth(1).getAttribute("aria-pressed"), "false", "arrows move focus without committing");
    await page.keyboard.press("Enter");
    assert.equal(await page.locator("#testSegmented button").nth(1).getAttribute("aria-pressed"), "true", "Enter confirms the segment");

    // 13. Fields: number steppers and validation status after touch.
    await page.evaluate(() => {
      const wrap = document.createElement("div");
      wrap.id = "testFields";
      wrap.style.cssText = "position:fixed;left:40px;top:340px;width:260px;z-index:90;background:var(--surface)";
      wrap.innerHTML = '<label>Quantidade<input id="testNumber" type="number" min="0" max="10" step="2" value="2"></label>'
        + '<label>Link<input id="testUrl" type="url" required></label>';
      document.body.append(wrap);
    });
    await page.waitForFunction(() => document.querySelector("#testNumber")?._uiField);
    await page.locator("#testFields .ui-number-step").first().click();
    assert.equal(await page.locator("#testNumber").inputValue(), "4", "stepper respects step");
    await page.locator("#testUrl").fill("não é url");
    await page.locator("#testNumber").click();
    assert.equal(await page.locator("#testUrl").getAttribute("aria-invalid"), "true");
    assert.equal(await page.locator("#testFields .ui-field-status").isVisible(), true, "validation message shows after touch");

    // 14. Settings navigation is a tab list; arrows move between pages.
    await page.locator("#openSettings").click();
    await page.waitForFunction(() => document.querySelector("#settingsDialog")?.open);
    assert.equal(await page.locator(".settings-nav").getAttribute("role"), "tablist");
    assert.equal(await page.locator('[data-settings-page="general"]').getAttribute("role"), "tab");
    assert.equal(await page.locator('[data-settings-page="congregation"]').getAttribute("aria-selected"), "true");
    assert.equal(await page.locator('[data-settings-panel="congregation"]').getAttribute("role"), "tabpanel");
    await page.locator('[data-settings-page="congregation"]').focus();
    await page.keyboard.press("ArrowDown");
    assert.equal(await page.locator('[data-settings-page="general"]').getAttribute("aria-selected"), "true");
    assert.equal(await page.locator('[data-settings-panel="general"]').isVisible(), true);
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => !document.querySelector("#settingsDialog")?.open);

    // 15. Scrollable areas, progress bars and empty states carry the kit patterns.
    await page.evaluate(() => renderMediaDownload({ status: "running", percent: 10, fileIndex: 1, fileCount: 2, updatedAt: new Date().toISOString() }));
    const patterns = await page.evaluate(() => ({
      timelineScrollable: document.querySelector("#timelineTrack")?.classList.contains("ui-scrollable"),
      downloadProgress: document.querySelector("#mediaDownloadProgress")?.getAttribute("role"),
      startupProgress: document.querySelector("#startupProgress")?.getAttribute("role"),
      commandEmpty: document.querySelector("#commandPaletteEmpty")?.classList.contains("ui-empty-state"),
      selectorCount: document.querySelectorAll(".ui-selector").length,
      switchCount: document.querySelectorAll(".ui-switch").length
    }));
    assert.equal(patterns.timelineScrollable, true);
    assert.equal(patterns.downloadProgress, "progressbar");
    assert.equal(patterns.startupProgress, "progressbar");
    assert.equal(patterns.commandEmpty, true);
    await page.evaluate(() => renderMediaDownload({ status: "idle" }));
    assert.ok(patterns.selectorCount >= 20, `selectors enhanced across the panel (${patterns.selectorCount})`);
    assert.ok(patterns.switchCount >= 5, `switches still enhanced (${patterns.switchCount})`);

    // 16. On a phone, editor dialogs become a bottom sheet.
    await page.setViewportSize({ width: 390, height: 844 });
    await page.evaluate(() => showDialog(elements.programDialog));
    await page.waitForTimeout(80);
    const sheet = await page.locator("#programDialog").evaluate((dialog) => {
      const rect = dialog.getBoundingClientRect();
      return { left: rect.left, right: rect.right, bottom: rect.bottom, width: rect.width };
    });
    assert.ok(sheet.left <= 1 && sheet.right >= 389, `bottom sheet spans the width (${JSON.stringify(sheet)})`);
    assert.ok(Math.abs(sheet.bottom - 844) <= 2, `bottom sheet sits on the bottom edge (${JSON.stringify(sheet)})`);
    await page.keyboard.press("Escape");
    await page.waitForFunction(() => !document.querySelector("#programDialog")?.open);
    await page.setViewportSize({ width: 1400, height: 900 });

    assert.deepEqual(errors, [], `page errors: ${errors.join("; ")}`);
    console.log("UI kit checks passed.");
  }
  finally { await browser.close(); }
})().catch((error) => { console.error(error); process.exit(1); });
