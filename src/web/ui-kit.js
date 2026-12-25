/*
 * UI kit: popover and menu primitives adapted from the Astryx design system (Meta, MIT license).
 * Astryx is a React library; this is a small vanilla port of the behavior and the motion values:
 *   - the menu opens with a spring (response .32s, damping ratio .8) and closes faster;
 *   - the panel grows from the point of its trigger;
 *   - keyboard: arrows, Home/End, typeahead, Escape, Tab; focus returns to the trigger.
 */
(function () {
    "use strict";

    // ---- springs -> CSS linear() ------------------------------------------------------------
    // SwiftUI-style (response, dampingRatio) spring, sampled into a `linear()` easing so the
    // browser runs it on the compositor, exactly like the Astryx animator does.
    const SPRINGS = {
        menuOpen: { response: 0.32, damping: 0.8 },
        menuClose: { response: 0.35, damping: 0.85 },
        alert: { response: 0.28, damping: 1 },
        settle: { response: 0.4, damping: 1 }
    };
    const supportsLinear = (() => {
        try { return window.CSS?.supports?.("animation-timing-function", "linear(0, 1)") === true; } catch { return false; }
    })();
    const cache = new Map();

    function spring(name) {
        if (cache.has(name)) return cache.get(name);
        const { response, damping } = SPRINGS[name];
        const w0 = (2 * Math.PI) / response;
        const duration = Math.min(900, Math.max(160, (Math.log(1000) / (damping * w0)) * 1000));
        let easing = "cubic-bezier(.2, .9, .3, 1)";
        if (supportsLinear) {
            const wd = w0 * Math.sqrt(Math.max(0, 1 - damping * damping));
            const points = [];
            const samples = 36;
            for (let i = 0; i <= samples; i++) {
                const t = (i / samples) * (duration / 1000);
                const decay = Math.exp(-damping * w0 * t);
                const value = damping < 1
                    ? 1 - decay * (Math.cos(wd * t) + ((damping * w0) / wd) * Math.sin(wd * t))
                    : 1 - decay * (1 + w0 * t);
                points.push(i === samples ? 1 : Math.round(value * 1000) / 1000);
            }
            easing = `linear(${points.join(", ")})`;
        }
        const result = { easing, duration: Math.round(duration) };
        cache.set(name, result);
        return result;
    }

    function motionAllowed() {
        const body = document.body;
        if (body?.dataset.motion === "off") return false;
        if (body?.dataset.surface === "overlay") return true;
        return !window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    }

    // ---- popover ----------------------------------------------------------------------------
    let openInstance = null;
    let uid = 0;

    // Dialogs ask before consuming Escape: a popover inside the top
    // dialog closes first; one behind a modal (week selector under its
    // atypical-week confirmation) must stay open for the cancel return.
    window.__mpCloseOpenPopover = () => {
        if (!openInstance) return false;
        const topDialog = [...document.querySelectorAll("dialog[open]")].at(-1);
        if (topDialog && !topDialog.contains(openInstance.root)) return false;
        openInstance.close();
        return true;
    };

    class Popover {
        constructor(root, { menu = false } = {}) {
            this.root = root;
            this.menu = menu;
            this.trigger = root.querySelector("[data-ui-trigger]");
            this.panel = root.querySelector("[data-ui-panel]");
            if (!this.trigger || !this.panel) throw new Error("UIKit: popover needs [data-ui-trigger] and [data-ui-panel]");
            this.position = this.panel.dataset.uiPosition || "auto";
            this.panel.dataset.uiPosition = this.position;
            // Top layer: a fixed panel inside a card/modal is trapped by the ancestor's transform,
            // overflow and stacking context (menu hidden behind cards, clipped by dialogs).
            this.topLayer = this.position === "auto" && typeof this.panel.showPopover === "function";
            if (this.topLayer) this.panel.popover = "manual";
            this.panel.classList.add("ui-popover-panel");
            this.panel.hidden = true;
            this.animation = null;
            this.typeahead = { text: "", timer: 0 };
            this.isOpen = false;
            if (!this.panel.id) this.panel.id = `ui-panel-${++uid}`;
            // Informational popovers (sync status, notification history)
            // are not dialogs: no aria-haspopup/role=dialog, just an
            // expanded toggle controlling a labelled group. Keyboard
            // opening still moves focus into the panel so it is read.
            this.info = !menu && root.hasAttribute("data-ui-info");
            if (!this.info) this.trigger.setAttribute("aria-haspopup", menu ? "menu" : "dialog");
            this.trigger.setAttribute("aria-expanded", "false");
            this.trigger.setAttribute("aria-controls", this.panel.id);
            if (menu) {
                this.panel.setAttribute("role", "menu");
                this.panel.classList.add("ui-menu");
                if (this.trigger.id) this.panel.setAttribute("aria-labelledby", this.trigger.id);
            }
            else {
                this.panel.setAttribute("role", this.info ? "group" : "dialog");
                if (!this.panel.hasAttribute("aria-label") && !this.panel.hasAttribute("aria-labelledby")) {
                    this.panel.setAttribute("aria-label", this.trigger.getAttribute("aria-label") || this.trigger.textContent.trim());
                }
            }
            this.trigger.addEventListener("click", (event) => { event.preventDefault(); this.toggle({ viaKeyboard: event.detail === 0 }); });
            this.trigger.addEventListener("keydown", (event) => {
                if (event.key === "ArrowDown" || event.key === "ArrowUp") { event.preventDefault(); this.open({ focus: event.key === "ArrowUp" ? "last" : "first" }); }
                else if (event.key === "Tab" && this.isOpen && !this.menu) {
                    // Focus sits on the trigger for dialog popovers: Shift+Tab
                    // leaves backwards, and a panel with nothing focusable
                    // (info popovers) has nowhere for Tab to go — close
                    // instead of staying open with focus outside.
                    const hasFocusable = [...this.panel.querySelectorAll("button, [href], input, select, textarea, [tabindex]")]
                        .some((el) => el.tabIndex >= 0 && !el.disabled && el.getClientRects().length > 0);
                    if (event.shiftKey || !hasFocusable) this.close({ restoreFocus: false });
                }
            });
            this.panel.addEventListener("keydown", (event) => this.onPanelKey(event));
            if (menu) {
                // Unified highlight: pointer and keyboard move the same [data-highlighted]
                // marker, so hover never fights the focus ring and the operator always sees
                // exactly one current item (Astryx menu behavior).
                this.panel.addEventListener("pointermove", (event) => {
                    if (event.pointerType === "touch") return;
                    const item = event.target.closest?.('[role^="menuitem"]');
                    if (!item || item.getAttribute("aria-disabled") === "true") return;
                    this.highlight(item);
                    // Move focus with the pointer so keyboard and mouse share one current
                    // item — except while typing in the selector search field.
                    const search = this.panel.querySelector("[data-ui-search]");
                    const typing = search && document.activeElement === search && !search.closest("[hidden]");
                    if (!typing && document.activeElement !== item) item.focus({ preventScroll: true });
                });
                this.panel.addEventListener("pointerleave", () => this.highlight(null));
                this.panel.addEventListener("focusin", (event) => {
                    const item = event.target.closest?.('[role^="menuitem"]');
                    if (item) this.highlight(item);
                });
                this.panel.addEventListener("click", (event) => {
                    const item = event.target.closest?.('[role^="menuitem"]');
                    if (!item || item.getAttribute("aria-disabled") === "true") return;
                    if (item.getAttribute("role") === "menuitemcheckbox") item.setAttribute("aria-checked", String(item.getAttribute("aria-checked") !== "true"));
                    if (item.dataset.uiKeepOpen === undefined) this.close();
                });
            }
        }

        items() {
            return [...this.panel.querySelectorAll('[role^="menuitem"]:not([aria-disabled="true"]):not([hidden])')];
        }

        highlight(item) {
            this.panel.querySelectorAll("[data-highlighted]").forEach((node) => {
                if (node !== item) node.removeAttribute("data-highlighted");
            });
            if (item) item.setAttribute("data-highlighted", "");
        }

        toggle(options) { this.isOpen ? this.close() : this.open(options); }

        open({ focus, viaKeyboard = false } = {}) {
            if (this.isOpen) return;
            if (openInstance && openInstance !== this) openInstance.close({ restoreFocus: false });
            openInstance = this;
            this.isOpen = true;
            this.animation?.cancel();
            this.panel.hidden = false;
            if (this.topLayer) { try { this.panel.showPopover(); } catch { /* already shown */ } }
            this.root.toggleAttribute("open", true);
            this.trigger.setAttribute("aria-expanded", "true");
            this.place();
            this.animate(true);
            document.addEventListener("pointerdown", this.onOutside = (event) => {
                // Presses inside a modal over this popover (e.g. the
                // atypical-week confirmation over the week selector) are
                // not "outside"; a popover inside the dialog still closes
                // on presses elsewhere in that same dialog.
                const dialog = event.target.closest?.("dialog[open]");
                if (dialog && !dialog.contains(this.root)) return;
                if (!this.root.contains(event.target) && !this.panel.contains(event.target)) this.close({ restoreFocus: false });
            }, true);
            document.addEventListener("scroll", this.onScroll = () => this.place(), { capture: true, passive: true });
            document.addEventListener("keydown", this.onEscape = (event) => {
                if (event.key !== "Escape") return;
                // A modal over this popover consumes Escape itself
                // (cancelling it returns here); do not close behind it.
                const topDialog = [...document.querySelectorAll("dialog[open]")].at(-1);
                if (topDialog && !topDialog.contains(this.root)) return;
                event.preventDefault(); event.stopPropagation(); this.close();
            }, true);
            window.addEventListener("resize", this.onResize = () => this.place());
            window.addEventListener("blur", this.onBlur = () => this.close({ restoreFocus: false }));
            const target = focus || (viaKeyboard ? "first" : "panel");
            // Every selector carries a search field in the DOM; only focus it when it is
            // actually shown, otherwise focus dies on <body> and arrows scroll the page.
            const search = this.panel.querySelector("[data-ui-search]");
            const searchVisible = search && !search.closest("[hidden]")
                && search.getClientRects().length > 0
                && getComputedStyle(search).visibility !== "hidden";
            if (searchVisible && target !== "last") { search.focus({ preventScroll: true }); search.select?.(); }
            else if (this.info && viaKeyboard) {
                this.panel.tabIndex = -1;
                this.panel.focus({ preventScroll: true });
            }
            else if (this.menu) {
                const items = this.items();
                if (target === "last") items.at(-1)?.focus();
                else if (target === "first") items[0]?.focus();
                else {
                    this.panel.tabIndex = -1;
                    this.panel.focus({ preventScroll: true });
                    // Orient the operator: the checked item starts highlighted, arrows take over.
                    this.highlight(this.items().find((item) => item.getAttribute("aria-checked") === "true") || null);
                }
            }
            this.root.dispatchEvent(new CustomEvent("ui-popover-open", { bubbles: true }));
        }

        close({ restoreFocus = true } = {}) {
            if (!this.isOpen) return;
            this.isOpen = false;
            this.highlight(null);
            if (openInstance === this) openInstance = null;
            this.trigger.setAttribute("aria-expanded", "false");
            this.root.removeAttribute("open");
            document.removeEventListener("pointerdown", this.onOutside, true);
            document.removeEventListener("scroll", this.onScroll, true);
            document.removeEventListener("keydown", this.onEscape, true);
            window.removeEventListener("resize", this.onResize);
            window.removeEventListener("blur", this.onBlur);
            const hide = () => {
                if (this.isOpen) return;
                if (this.topLayer) { try { this.panel.hidePopover(); } catch { /* already hidden */ } }
                this.panel.hidden = true;
            };
            const closing = this.animate(false);
            if (closing) closing.finished.then(hide, hide); else hide();
            if (restoreFocus) this.trigger.focus({ preventScroll: true });
            this.root.dispatchEvent(new CustomEvent("ui-popover-close", { bubbles: true }));
        }

        // Position fixed below/above the trigger, flipped and clamped to the viewport.
        place() {
            const trigger = this.trigger.getBoundingClientRect();
            if (this.position === "auto") {
                const panel = this.panel;
                if (panel.dataset.uiMatchTrigger !== undefined) {
                    panel.style.width = `${Math.min(Math.max(trigger.width, Math.min(480, window.innerWidth - 16)), window.innerWidth - 16)}px`;
                }
                panel.style.left = "0px"; panel.style.top = "0px";
                const size = panel.getBoundingClientRect();
                const gap = 6;
                const below = window.innerHeight - trigger.bottom - gap;
                const above = trigger.top - gap;
                const placeAbove = size.height > below && above > below;
                let left = this.panel.dataset.uiAlign === "end" ? trigger.right - size.width : trigger.left;
                left = Math.max(8, Math.min(left, window.innerWidth - size.width - 8));
                const top = placeAbove ? Math.max(8, trigger.top - size.height - gap) : trigger.bottom + gap;
                this.placeAbove = placeAbove;
                panel.style.left = `${Math.round(left)}px`;
                panel.style.top = `${Math.round(top)}px`;
                panel.style.maxHeight = `${Math.max(120, Math.min(520, placeAbove ? above : below) - 8)}px`;
                this.originFrom(trigger, left, top, size, placeAbove);
            }
            else {
                this.originFrom(trigger, this.panel.getBoundingClientRect().left, this.panel.getBoundingClientRect().top, this.panel.getBoundingClientRect(), false);
            }
        }

        // The panel grows out of the point of the trigger (Astryx "menu grow").
        originFrom(trigger, left, top, size, placeAbove) {
            const x = Math.max(0, Math.min(size.width, trigger.left + trigger.width / 2 - left));
            const y = placeAbove ? size.height : 0;
            this.panel.style.setProperty("--ui-origin-x", `${Math.round(x)}px`);
            this.panel.style.setProperty("--ui-origin-y", `${Math.round(this.position === "css" ? 0 : y)}px`);
        }

        animate(opening) {
            if (!motionAllowed() || !this.panel.animate) return null;
            const { easing, duration } = spring(opening ? "menuOpen" : "menuClose");
            this.animation?.cancel();
            // Grow from the trigger point (transform-origin is set in place()), but keep the
            // travel short: a live operator reads the menu while it is still opening.
            const drift = this.placeAbove ? 4 : -4;
            this.animation = this.panel.animate(
                opening
                    ? [{ opacity: 0, transform: `translateY(${drift}px) scale(.94)` }, { opacity: 1, offset: .35 }, { opacity: 1, transform: "translateY(0) scale(1)" }]
                    : [{ opacity: 1, transform: "translateY(0) scale(1)" }, { opacity: 0, transform: `translateY(${drift * .75}px) scale(.97)` }],
                opening ? { duration: Math.min(duration, 320), easing } : { duration: Math.min(duration, 150), easing: "cubic-bezier(.4, 0, .2, 1)" }
            );
            if (opening && this.menu) {
                // Visible items settle in (multi-selectors too); off-screen
                // items in long selectors are not animated at all.
                const panelBox = this.panel.getBoundingClientRect();
                this.items().filter((item) => {
                    const rect = item.getBoundingClientRect();
                    return rect.bottom > panelBox.top && rect.top < panelBox.bottom;
                }).slice(0, 32).forEach((item, index) => {
                    item.animate(
                        [{ opacity: 0, transform: "translateY(3px)" }, { opacity: 1, transform: "translateY(0)" }],
                        { duration: 180, delay: 24 + Math.min(index, 12) * 16, easing: "cubic-bezier(.2, .9, .3, 1)", fill: "backwards" }
                    );
                });
            }
            return this.animation;
        }

        onPanelKey(event) {
            if (event.key === "Escape") { event.preventDefault(); event.stopPropagation(); this.close(); return; }
            if (event.key === "Tab") {
                // Menus close on Tab; dialog popovers (calendars) keep Tab
                // moving inside and only close when focus would leave.
                if (this.menu) { this.close({ restoreFocus: false }); return; }
                const focusables = [...this.panel.querySelectorAll("button, [href], input, select, textarea, [tabindex]")]
                    .filter((el) => el.tabIndex >= 0 && !el.disabled && el.getClientRects().length > 0);
                const edge = event.shiftKey ? focusables[0] : focusables.at(-1);
                if (document.activeElement === this.panel || document.activeElement === edge) {
                    this.close({ restoreFocus: false });
                }
                return;
            }
            if (!this.menu) return;
            // Typeahead search field: typing filters, arrows move into the list.
            if (event.target.matches?.("[data-ui-search]")) {
                const items = this.items();
                if (event.key === "ArrowDown" && items.length) { event.preventDefault(); items[0].focus(); }
                else if (event.key === "ArrowUp" && items.length) { event.preventDefault(); items.at(-1).focus(); }
                else if (event.key === "Enter" && items.length) { event.preventDefault(); items[0].click(); }
                return;
            }
            const items = this.items();
            if (!items.length) return;
            const index = items.indexOf(document.activeElement);
            const move = (next) => { event.preventDefault(); items[(next + items.length) % items.length].focus(); };
            if (event.key === "ArrowDown") move(index + 1);
            else if (event.key === "ArrowUp") move(index < 0 ? items.length - 1 : index - 1);
            else if (event.key === "Home") move(0);
            else if (event.key === "End") move(items.length - 1);
            else if ((event.key === "Enter" || event.key === " ") && document.activeElement?.matches?.('[role^="menuitem"]')) {
                event.preventDefault(); document.activeElement.click();
            }
            else if (event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
                window.clearTimeout(this.typeahead.timer);
                this.typeahead.text += event.key.toLowerCase();
                this.typeahead.timer = window.setTimeout(() => { this.typeahead.text = ""; }, 600);
                const start = index + (this.typeahead.text.length === 1 ? 1 : 0);
                const ordered = [...items.slice(start), ...items.slice(0, start)];
                ordered.find((item) => item.textContent.trim().toLowerCase().startsWith(this.typeahead.text))?.focus();
            }
        }
    }

    // ---- calendar ---------------------------------------------------------------------------------
    // Month grid (Astryx Calendar/DateInput) with ISO week numbers: choosing a day highlights its
    // whole week, which is what the week picker needs. Writes yyyy-mm-dd into a source <input>.
    const pad2 = (value) => String(value).padStart(2, "0");
    const toIso = (date) => `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`;
    const fromIso = (text) => { const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(text || ""); return m ? new Date(+m[1], +m[2] - 1, +m[3]) : null; };
    const addDays = (date, days) => new Date(date.getFullYear(), date.getMonth(), date.getDate() + days);
    const mondayOf = (date) => addDays(date, -((date.getDay() + 6) % 7));
    // Intl.DateTimeFormat construction is the expensive part of label()
    // (~0.13ms each; a calendar render builds ~50). Cache per locale+options.
    const dateFormatters = new Map();
    function dateFormatter(locale, options) {
        const key = `${locale}|${JSON.stringify(options || {})}`;
        let formatter = dateFormatters.get(key);
        if (!formatter) {
            if (dateFormatters.size >= 32) dateFormatters.clear();
            formatter = new Intl.DateTimeFormat(locale, options);
            dateFormatters.set(key, formatter);
        }
        return formatter;
    }
    function isoWeek(date) {
        const thursday = addDays(mondayOf(date), 3);
        const firstThursday = addDays(mondayOf(new Date(thursday.getFullYear(), 0, 4)), 3);
        return { year: thursday.getFullYear(), week: 1 + Math.round((thursday - firstThursday) / 604800000) };
    }

    const calendars = new Set();
    // Language switches rewrite <html lang>; calendars re-render in the
    // new locale instead of keeping the month/weekday names they booted in.
    // i18n sync rewrites <html lang> on every state tick, even unchanged,
    // and setting the same value still fires the observer — only a real
    // language change may re-render (a tick re-render would destroy the
    // focused day button mid-keyboard-navigation).
    let calendarLang = document.documentElement.lang;
    new MutationObserver(() => {
        if (document.documentElement.lang === calendarLang) return;
        calendarLang = document.documentElement.lang;
        calendars.forEach((calendar) => calendar.render());
    }).observe(document.documentElement, { attributes: true, attributeFilter: ["lang"] });

    const MARK_KINDS = ["memorial", "convention", "assembly", "visit", "circuit"];
    const escapeHtml = (text) => String(text ?? "").replace(/[&<>"']/g,
        (ch) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[ch]));

    class Calendar {
        constructor(root, input) {
            this.root = root;
            this.input = input;
            // Atypical-week marks (assembly/convention/Memorial/visit):
            // set before init via UIKit.setCalendarMarks or after.
            this.marks = Array.isArray(root._uiMarks) ? root._uiMarks : [];
            this.markNote = "";
            // Month/year picker (title click): replaces the day grid in
            // place, so jumping far never needs month-by-month arrows.
            this.picking = false;
            this.pickYear = null;
            calendars.add(this);
            this.selected = fromIso(input.value);
            const today = new Date();
            this.today = new Date(today.getFullYear(), today.getMonth(), today.getDate());
            this.focused = this.selected || this.today;
            this.month = new Date(this.focused.getFullYear(), this.focused.getMonth(), 1);
            root.classList.add("ui-calendar");
            root.addEventListener("click", (event) => this.onClick(event));
            root.addEventListener("keydown", (event) => this.onKey(event));
            // Code that assigns input.value (e.g. restoring a draft) keeps the calendar in step.
            const native = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value");
            const self = this;
            Object.defineProperty(input, "value", {
                configurable: true,
                get() { return native.get.call(this); },
                set(next) { native.set.call(this, next); self.selected = fromIso(next); self.picking = false; if (self.selected) { self.focused = self.selected; self.month = new Date(self.selected.getFullYear(), self.selected.getMonth(), 1); } self.render(); }
            });
            this.render();
        }

        label(date, options) {
            return dateFormatter(document.documentElement.lang || navigator.language || "pt-BR", options).format(date);
        }

        render(focusDay = false) {
            if (this.picking) { this.renderMonthPicker(); return; }
            const first = this.month;
            const gridStart = mondayOf(first);
            const title = this.label(first, { month: "long", year: "numeric" });
            const selectedWeek = this.selected ? isoWeek(this.selected) : null;
            const weekdays = Array.from({ length: 7 }, (_, index) => this.label(addDays(gridStart, index), { weekday: "short" }).replace(".", ""));
            let rows = "";
            const gridMarks = [];
            for (let row = 0; row < 6; row++) {
                const start = addDays(gridStart, row * 7);
                const week = isoWeek(start);
                if (row >= 5 && start.getMonth() !== first.getMonth()) break;
                const inSelected = selectedWeek && week.year === selectedWeek.year && week.week === selectedWeek.week;
                // Whole atypical week tinted like the selected week,
                // in the kind's color; exact days carry dots.
                const weekMarks = this.marksInWeek(start);
                weekMarks.forEach((mark) => { if (!gridMarks.includes(mark)) gridMarks.push(mark); });
                const rowKind = MARK_KINDS.find((kind) => weekMarks.some((m) => m.kind === kind));
                let cells = "";
                for (let column = 0; column < 7; column++) {
                    const day = addDays(start, column);
                    const iso = toIso(day);
                    const classes = ["ui-calendar-day"];
                    if (day.getMonth() !== first.getMonth()) classes.push("is-outside");
                    if (+day === +this.today) classes.push("is-today");
                    const isSelected = this.selected && +day === +this.selected;
                    if (isSelected) classes.push("is-selected");
                    const dayMarks = this.marks.filter((m) => iso >= m.date && iso <= (m.endDate || m.date));
                    if (dayMarks.length) classes.push("has-mark");
                    const isFocus = +day === +this.focused;
                    const markLabel = dayMarks.map((m) => m.label).filter(Boolean).join(" · ");
                    const dots = dayMarks.slice(0, 3)
                        .map((m) => `<span class="ui-calendar-dot" data-kind="${m.kind}"></span>`).join("");
                    cells += `<td role="gridcell" aria-selected="${isSelected ? "true" : "false"}"><button type="button" class="${classes.join(" ")}" data-date="${iso}"${dayMarks.length ? ` data-mark="${dayMarks.map((m) => m.kind).join(" ")}" title="${escapeHtml(markLabel)}"` : ""} tabindex="${isFocus ? 0 : -1}" aria-label="${escapeHtml(this.label(day, { weekday: "long", day: "numeric", month: "long", year: "numeric" }) + (markLabel ? " — " + markLabel : ""))}"${+day === +this.today ? ' aria-current="date"' : ""}>${day.getDate()}${dots ? `<span class="ui-calendar-dots" aria-hidden="true">${dots}</span>` : ""}</button></td>`;
                }
                const weekTitle = weekMarks.map((m) => m.label).filter(Boolean).join(" · ");
                rows += `<tr class="${inSelected ? "is-selected-week" : ""}${rowKind ? ` has-mark mark-${rowKind}` : ""}"><th scope="row" class="ui-calendar-weeknum" title="${escapeHtml(weekTitle || String(week.year))}">${week.week}</th>${cells}</tr>`;
            }
            const legendKinds = MARK_KINDS.filter((kind) => gridMarks.some((m) => m.kind === kind));
            // Legend in every calendar (panel week picker included):
            // the chosen-week tint is named first, then the atypical
            // kinds present in the visible month.
            const chosenItem = this.selected
                ? `<span class="ui-calendar-legend-item"><span class="ui-calendar-legend-swatch" aria-hidden="true"></span>${escapeHtml(uiText("calendarChosenWeek", "Semana escolhida"))}</span>`
                : "";
            const legend = (chosenItem || legendKinds.length)
                ? `<div class="ui-calendar-legend">${chosenItem}${legendKinds.map((kind) => {
                    const sample = gridMarks.find((m) => m.kind === kind);
                    return `<span class="ui-calendar-legend-item"><span class="ui-calendar-dot" data-kind="${kind}"></span>${escapeHtml(sample.kindLabel || sample.label || kind)}</span>`;
                }).join("")}</div><p class="ui-calendar-note" aria-live="polite">${escapeHtml(this.markNote)}</p>`
                : "";
            const weekLabel = uiText("calendarWeekShort", this.root.dataset.weekLabel || "Sem");
            this.root.innerHTML = `<div class="ui-calendar-head">
                <button type="button" class="ui-calendar-nav" data-nav="-1" aria-label="${uiText("calendarPrevMonth", this.root.dataset.prevLabel || "Mês anterior")}"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m10 3-5 5 5 5"/></svg></button>
                <button type="button" class="ui-calendar-title" data-calendar-title aria-expanded="false" aria-label="${escapeHtml(`${title} — ${uiText("calendarPickMonthYear", "Escolher mês e ano")}`)}"><span aria-live="polite">${escapeHtml(title)}</span><svg class="ui-calendar-title-caret" viewBox="0 0 16 16" aria-hidden="true"><path d="m4 6 4 4 4-4"/></svg></button>
                <button type="button" class="ui-calendar-nav" data-nav="1" aria-label="${uiText("calendarNextMonth", this.root.dataset.nextLabel || "Próximo mês")}"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m6 3 5 5-5 5"/></svg></button>
            </div>
            <table role="grid" class="ui-calendar-grid" aria-label="${title}"><thead><tr><th scope="col" class="ui-calendar-weeknum">${weekLabel}</th>${weekdays.map((name) => `<th scope="col">${name}</th>`).join("")}</tr></thead><tbody>${rows}</tbody></table>${legend}`;
            if (focusDay) this.root.querySelector(`[data-date="${toIso(this.focused)}"]`)?.focus();
        }

        // Month/year selection: year arrows + 12 months, in place of the
        // day grid. The visible month is the one roving-tabindex stop;
        // arrows move by month/row, PageUp/PageDown by year (Shift: 10).
        renderMonthPicker(focusMonth = null) {
            const year = this.pickYear ?? this.month.getFullYear();
            this.pickYear = year;
            const activeMonth = focusMonth ?? (this.root.contains(document.activeElement)
                ? document.activeElement.dataset?.month : null);
            // Roving stop: focused month, else visible month, else
            // January — a year jump must never leave every month at
            // tabindex -1 (unreachable by Tab).
            const stopMonth = activeMonth !== null && activeMonth !== undefined
                ? Number(activeMonth)
                : (year === this.month.getFullYear() ? this.month.getMonth() : 0);
            const months = Array.from({ length: 12 }, (_, month) => {
                const date = new Date(year, month, 1);
                const isCurrent = year === this.month.getFullYear() && month === this.month.getMonth();
                const isTodayMonth = year === this.today.getFullYear() && month === this.today.getMonth();
                const classes = ["ui-calendar-month"];
                if (isCurrent) classes.push("is-current");
                else if (isTodayMonth) classes.push("is-today-month");
                const short = this.label(date, { month: "short" }).replace(".", "");
                return `<button type="button" class="${classes.join(" ")}" data-month="${month}" tabindex="${month === stopMonth ? 0 : -1}"${isCurrent ? ' aria-current="true"' : ""} aria-label="${escapeHtml(this.label(date, { month: "long", year: "numeric" }))}">${escapeHtml(short)}</button>`;
            }).join("");
            this.root.innerHTML = `<div class="ui-calendar-head">
                <button type="button" class="ui-calendar-nav" data-nav-year="-1" aria-label="${uiText("calendarPrevYear", "Ano anterior")}"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m10 3-5 5 5 5"/></svg></button>
                <button type="button" class="ui-calendar-title" data-calendar-title aria-expanded="true" aria-label="${escapeHtml(`${year} — ${uiText("calendarBackToDays", "Voltar aos dias")}`)}"><span aria-live="polite">${year}</span><svg class="ui-calendar-title-caret" viewBox="0 0 16 16" aria-hidden="true"><path d="m4 6 4 4 4-4"/></svg></button>
                <button type="button" class="ui-calendar-nav" data-nav-year="1" aria-label="${uiText("calendarNextYear", "Próximo ano")}"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m6 3 5 5-5 5"/></svg></button>
            </div>
            <div class="ui-calendar-months" role="group" aria-label="${escapeHtml(uiText("calendarPickMonthYear", "Escolher mês e ano"))}">${months}</div>`;
            if (activeMonth !== null && activeMonth !== undefined) {
                this.root.querySelector(`[data-month="${activeMonth}"]`)?.focus();
            }
        }

        pickMonth(month) {
            const lastDay = new Date(this.pickYear, month + 1, 0).getDate();
            this.month = new Date(this.pickYear, month, 1);
            this.focused = new Date(this.pickYear, month, Math.min(this.focused.getDate(), lastDay));
            this.picking = false;
            this.render(true);
        }

        marksInWeek(monday) {
            const start = toIso(monday), end = toIso(addDays(monday, 6));
            return this.marks.filter((m) => m.date <= end && (m.endDate || m.date) >= start);
        }

        setMarks(marks) {
            this.marks = (Array.isArray(marks) ? marks : []).filter((m) =>
                m && MARK_KINDS.includes(m.kind) && fromIso(m.date)
                && (!m.endDate || (fromIso(m.endDate) && m.endDate >= m.date)));
            this.root._uiMarks = this.marks;
            // Marks only show on the day grid; re-rendering the month
            // picker for them would just drop focus. Returning to the
            // days renders fresh with the new marks.
            if (this.picking) return;
            const active = this.root.contains(document.activeElement)
                ? document.activeElement.dataset?.date : null;
            this.render(Boolean(active));
        }

        move(date, focusDay = true) {
            this.focused = date;
            if (date.getMonth() !== this.month.getMonth() || date.getFullYear() !== this.month.getFullYear()) this.month = new Date(date.getFullYear(), date.getMonth(), 1);
            this.render(focusDay);
        }

        select(date) {
            // Tapping a marked week names what it is, under the grid.
            const notes = this.marksInWeek(mondayOf(date))
                .map((m) => m.label).filter(Boolean);
            this.markNote = [...new Set(notes)].join(" · ");
            this.selected = date;
            this.focused = date;
            this.render(true);
            const native = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value");
            native.set.call(this.input, toIso(date));
            this.input.dispatchEvent(new Event("input", { bubbles: true }));
            this.input.dispatchEvent(new Event("change", { bubbles: true }));
        }

        onClick(event) {
            if (event.target.closest("[data-calendar-title]")) {
                this.picking = !this.picking;
                if (this.picking) {
                    this.pickYear = this.month.getFullYear();
                    this.renderMonthPicker(String(this.month.getMonth()));
                } else {
                    this.render();
                    this.root.querySelector("[data-calendar-title]")?.focus();
                }
                return;
            }
            const navYear = event.target.closest("[data-nav-year]");
            if (navYear) {
                this.pickYear = Math.min(2100, Math.max(1900, this.pickYear + Number(navYear.dataset.navYear)));
                this.renderMonthPicker();
                this.root.querySelector(`[data-nav-year="${navYear.dataset.navYear}"]`)?.focus();
                return;
            }
            const monthButton = event.target.closest("[data-month]");
            if (monthButton) { this.pickMonth(Number(monthButton.dataset.month)); return; }
            const nav = event.target.closest("[data-nav]");
            if (nav) {
                const next = new Date(this.month.getFullYear(), this.month.getMonth() + Number(nav.dataset.nav), 1);
                this.focused = new Date(next.getFullYear(), next.getMonth(), Math.min(this.focused.getDate(), new Date(next.getFullYear(), next.getMonth() + 1, 0).getDate()));
                this.month = next;
                this.render();
                this.root.querySelector(`[data-nav="${nav.dataset.nav}"]`)?.focus();
                return;
            }
            const day = event.target.closest("[data-date]");
            if (day) this.select(fromIso(day.dataset.date));
        }

        onKey(event) {
            if (event.key === "Escape" && this.picking) {
                // Back to the days only: never let dialog/global
                // Escape handlers also close the whole modal.
                event.preventDefault();
                event.stopPropagation();
                this.picking = false;
                this.render();
                this.root.querySelector("[data-calendar-title]")?.focus();
                return;
            }
            const monthButton = event.target.closest("[data-month]");
            if (monthButton) {
                const current = Number(monthButton.dataset.month);
                const steps = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -3, ArrowDown: 3 };
                if (event.key in steps) {
                    event.preventDefault();
                    const next = Math.min(11, Math.max(0, current + steps[event.key]));
                    this.root.querySelectorAll("[data-month]").forEach((button) => {
                        button.tabIndex = Number(button.dataset.month) === next ? 0 : -1;
                    });
                    this.root.querySelector(`[data-month="${next}"]`)?.focus();
                } else if (event.key === "Home" || event.key === "End") {
                    event.preventDefault();
                    const next = event.key === "Home" ? 0 : 11;
                    this.root.querySelectorAll("[data-month]").forEach((button) => {
                        button.tabIndex = Number(button.dataset.month) === next ? 0 : -1;
                    });
                    this.root.querySelector(`[data-month="${next}"]`)?.focus();
                } else if (event.key === "PageUp" || event.key === "PageDown") {
                    event.preventDefault();
                    this.pickYear = Math.min(2100, Math.max(1900, this.pickYear + (event.key === "PageUp" ? -1 : 1) * (event.shiftKey ? 10 : 1)));
                    this.renderMonthPicker(String(current));
                }
                return;
            }
            const day = event.target.closest("[data-date]");
            if (!day) return;
            const current = fromIso(day.dataset.date);
            const steps = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };
            if (event.key in steps) { event.preventDefault(); this.move(addDays(current, steps[event.key])); }
            else if (event.key === "Home") { event.preventDefault(); this.move(mondayOf(current)); }
            else if (event.key === "End") { event.preventDefault(); this.move(addDays(mondayOf(current), 6)); }
            else if (event.key === "PageUp" || event.key === "PageDown") {
                event.preventDefault();
                const months = (event.key === "PageUp" ? -1 : 1) * (event.shiftKey ? 12 : 1);
                const target = new Date(current.getFullYear(), current.getMonth() + months, 1);
                this.move(new Date(target.getFullYear(), target.getMonth(), Math.min(current.getDate(), new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate())));
            }
        }
    }

    // ---- switch ---------------------------------------------------------------------------------
    // One switch system for every on/off control. Progressive enhancement: the native control
    // stays the source of truth (value/checked, change events, disabled) and is shown as an
    // Astryx-style switch. Covers boolean <select>s (true/false and show/hide pairs, including
    // ones rendered dynamically per part) and state-toggle checkboxes (legacy .switch-control
    // toggles, raw native toggles). Multi-selection lists (delete media, playlist review, QR
    // parts) are not state toggles: they keep the styled native checkbox via data-ui-native,
    // so role, checked state and accessible name stay the platform ones.
    const nativeSelectValue = Object.getOwnPropertyDescriptor(HTMLSelectElement.prototype, "value");
    const nativeChecked = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "checked");
    const SWITCH_PAIRS = { "false,true": ["true", "false"], "hide,show": ["show", "hide"] };

    // [onValue, offValue] when the select is a boolean pair, else null.
    function switchPair(select) {
        if (select.multiple) return null;
        return SWITCH_PAIRS[[...select.options].map((option) => option.value).sort().join()] || null;
    }

    function makeSwitchButton(source) {
        const button = document.createElement("button");
        button.type = "button";
        button.className = "ui-switch";
        button.setAttribute("role", "switch");
        button.innerHTML = '<span class="ui-switch-thumb"></span>';
        source.before(button);
        source.classList.add("ui-switch-source");
        source.tabIndex = -1;
        source.setAttribute("aria-hidden", "true");
        const caption = source.closest("label")?.querySelector(":scope > span:not(.switch-track)");
        const name = source.getAttribute("aria-label") || source.closest("label")?.title || source.title;
        if (name) button.setAttribute("aria-label", name);
        else if (caption) {
            if (!caption.id) caption.id = `ui-switch-label-${++uid}`;
            button.setAttribute("aria-labelledby", caption.id);
        }
        return button;
    }

    function enhanceSwitch(select) {
        if (select._uiSwitch || select.hasAttribute("data-ui-native")) return;
        let pair = switchPair(select);
        if (!pair) return;
        const button = makeSwitchButton(select);
        const sync = () => {
            button.setAttribute("aria-checked", String(nativeSelectValue.get.call(select) === pair[0]));
            button.disabled = select.disabled;
            button.hidden = select.hidden;
        };
        // Code that assigns select.value (rendering settings) keeps the switch in step.
        Object.defineProperty(select, "value", {
            configurable: true,
            get() { return nativeSelectValue.get.call(this); },
            set(next) { nativeSelectValue.set.call(this, next); sync(); }
        });
        button.addEventListener("click", () => {
            nativeSelectValue.set.call(select, nativeSelectValue.get.call(select) === pair[0] ? pair[1] : pair[0]);
            sync();
            select.dispatchEvent(new Event("input", { bubbles: true }));
            select.dispatchEvent(new Event("change", { bubbles: true }));
        });
        select.addEventListener("change", sync);
        // Classification is not frozen at init: options added/changed later re-pair the switch,
        // and a select that stops being boolean becomes a selector again.
        const observer = new MutationObserver(() => {
            const next = switchPair(select);
            if (!next) {
                observer.disconnect();
                button.remove();
                select.classList.remove("ui-switch-source");
                select.removeAttribute("aria-hidden");
                select.tabIndex = 0;
                delete select._uiSwitch;
                enhanceSelector(select);
                return;
            }
            pair = next;
            sync();
        });
        observer.observe(select, { childList: true, attributes: true, attributeFilter: ["disabled", "hidden"] });
        select._uiSwitch = button;
        sync();
    }

    function enhanceCheckbox(input) {
        if (input._uiSwitch || input.type !== "checkbox" || input.hasAttribute("data-ui-native")) return;
        // Legacy manual switch: its hand-drawn track is replaced by the ui-switch button.
        input.closest("label")?.querySelector(":scope > .switch-track")?.remove();
        const button = makeSwitchButton(input);
        const sync = () => {
            button.setAttribute("aria-checked", String(nativeChecked.get.call(input)));
            button.disabled = input.disabled;
            button.hidden = input.hidden;
        };
        // Code that assigns input.checked (rendering state) keeps the switch in step.
        Object.defineProperty(input, "checked", {
            configurable: true,
            get() { return nativeChecked.get.call(this); },
            set(next) { nativeChecked.set.call(this, next); sync(); }
        });
        button.addEventListener("click", (event) => {
            event.stopPropagation();
            if (input.disabled) return;
            nativeChecked.set.call(input, !nativeChecked.get.call(input));
            sync();
            input.dispatchEvent(new Event("input", { bubbles: true }));
            input.dispatchEvent(new Event("change", { bubbles: true }));
        });
        // Clicking the surrounding label text still toggles the native input; stay in step.
        input.addEventListener("change", sync);
        input.form?.addEventListener("reset", () => window.setTimeout(sync, 0));
        new MutationObserver(sync).observe(input, { attributes: true, attributeFilter: ["disabled", "hidden"] });
        input._uiSwitch = button;
        sync();
    }

    // ---- shared helpers for the remaining Astryx primitives -------------------------------------
    function uiText(key, fallback) {
        return window.PanelI18n?.t?.(key, fallback) || fallback;
    }

    function normalizeText(value) {
        return String(value || "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();
    }

    function labelTextFor(control) {
        const explicit = control.getAttribute("aria-label");
        if (explicit) return explicit.trim();
        const labelledBy = control.getAttribute("aria-labelledby");
        if (labelledBy) {
            const text = labelledBy.split(/\s+/).map((id) => document.getElementById(id)?.textContent || "").join(" ").trim();
            if (text) return text;
        }
        if (control.id) {
            const label = document.querySelector(`label[for="${CSS.escape(control.id)}"]`);
            if (label) return label.textContent.replace(/\s+/g, " ").trim();
        }
        const label = control.closest("label");
        if (!label) return "";
        const clone = label.cloneNode(true);
        clone.querySelectorAll("input, select, textarea, button, .ui-selector, .ui-switch, .ui-number, .ui-field-status, small, .field-help, .settings-note").forEach((node) => node.remove());
        return clone.textContent.replace(/\s+/g, " ").trim();
    }

    function collect(root, selector) {
        const found = [];
        if (root?.matches?.(selector)) found.push(root);
        root?.querySelectorAll?.(selector).forEach((node) => found.push(node));
        return found;
    }

    // ---- selector / typeahead / multi-selector --------------------------------------------------
    // Same contract as the switch: the native <select> stays the source of truth (value, options,
    // disabled, change events); the Astryx-style trigger + menu is only how it is shown. Long lists
    // get a search field (Typeahead); multiple selects keep the menu open (MultiSelector).
    function isBooleanSelect(select) {
        return Boolean(switchPair(select));
    }

    function enhanceSelector(select) {
        if (select._uiSelector || select._uiSwitch || select.hasAttribute("data-ui-native")) return;
        if (select.classList.contains("visually-hidden") || select.getAttribute("aria-hidden") === "true") return;
        const root = document.createElement("div");
        root.className = "ui-selector";
        root.dataset.uiMenu = "";
        const trigger = document.createElement("button");
        trigger.type = "button";
        trigger.className = "ui-selector-trigger";
        trigger.dataset.uiTrigger = "";
        trigger.innerHTML = '<span class="ui-selector-value"></span><span class="ui-selector-chevron" aria-hidden="true"><svg viewBox="0 0 16 16"><path d="m4 6 4 4 4-4"/></svg></span>';
        const panel = document.createElement("div");
        panel.className = "ui-selector-panel";
        panel.dataset.uiPanel = "";
        panel.dataset.uiMatchTrigger = "";
        panel.hidden = true;
        panel.innerHTML = `<div class="ui-selector-search" hidden><input type="search" name="ui-selector-search" data-ui-search autocomplete="off" spellcheck="false"></div>
            <div class="ui-selector-list"></div>
            <p class="ui-selector-empty ui-empty-state" hidden></p>`;
        root.append(trigger, panel);
        select.before(root);
        select.classList.add("ui-selector-source");
        select.tabIndex = -1;
        select.setAttribute("aria-hidden", "true");

        const valueLabel = trigger.querySelector(".ui-selector-value");
        const searchWrap = panel.querySelector(".ui-selector-search");
        const search = panel.querySelector("[data-ui-search]");
        const list = panel.querySelector(".ui-selector-list");
        const empty = panel.querySelector(".ui-selector-empty");
        let signature = "";
        let popover = null;

        const sync = () => {
            const selected = [...select.selectedOptions];
            valueLabel.textContent = select.multiple
                ? (selected.length === 0 ? uiText("selectorChoose", "Escolher")
                    : selected.length === 1 ? selected[0].textContent.trim()
                    : uiText("selectorSelectedCount", "{count} selecionados").replace("{count}", String(selected.length)))
                : (selected[0]?.textContent.trim() || uiText("selectorChoose", "Escolher"));
            trigger.disabled = select.disabled;
            const label = labelTextFor(select);
            trigger.setAttribute("aria-label", label ? `${label}: ${valueLabel.textContent}` : valueLabel.textContent);
            list.querySelectorAll("[data-ui-value]").forEach((item) => {
                const option = [...select.options].find((candidate) => candidate.value === item.dataset.uiValue);
                item.setAttribute("aria-checked", String(Boolean(option?.selected)));
            });
        };

        const applyFilter = () => {
            const query = normalizeText(search.value.trim());
            let visible = 0;
            list.querySelectorAll("[data-ui-value]").forEach((item) => {
                const match = !query || normalizeText(item.textContent).includes(query);
                item.hidden = !match;
                if (match) visible++;
            });
            let groupLabel = null;
            let groupVisible = false;
            [...list.children].forEach((child) => {
                if (child.classList.contains("ui-menu-label")) {
                    if (groupLabel) groupLabel.hidden = !groupVisible;
                    groupLabel = child;
                    groupVisible = false;
                } else if (!child.hidden) groupVisible = true;
            });
            if (groupLabel) groupLabel.hidden = !groupVisible;
            empty.hidden = visible > 0;
            empty.textContent = uiText("selectorNoResults", "Nenhuma opção encontrada.");
            if (popover?.isOpen) popover.place();
        };

        const rebuild = () => {
            const nextSignature = [...select.children].map((child) => child.tagName === "OPTGROUP"
                ? `g:${child.label}:${[...child.options].map((option) => `${option.value}=${option.textContent}:${option.disabled}`).join("|")}`
                : `${child.value}=${child.textContent}:${child.disabled}`).join(";");
            searchWrap.hidden = select.options.length <= 8;
            search.placeholder = uiText("selectorSearch", "Buscar nas opções");
            search.setAttribute("aria-label", uiText("selectorSearch", "Buscar nas opções"));
            if (nextSignature === signature) { sync(); return; }
            signature = nextSignature;
            list.replaceChildren();
            const addOption = (option) => {
                const item = document.createElement("button");
                item.type = "button";
                item.className = "ui-menu-item ui-selector-option";
                item.dataset.uiValue = option.value;
                item.title = option.textContent.trim();
                item.setAttribute("role", select.multiple ? "menuitemcheckbox" : "menuitemradio");
                if (select.multiple) item.dataset.uiKeepOpen = "";
                if (option.disabled) item.setAttribute("aria-disabled", "true");
                const icon = document.createElement("span");
                icon.className = "ui-menu-item-icon";
                const text = document.createElement("span");
                text.className = "ui-selector-option-text";
                text.textContent = option.textContent.trim();
                item.append(icon, text);
                item.addEventListener("click", () => {
                    if (option.disabled) return;
                    if (select.multiple) option.selected = !option.selected;
                    else nativeSelectValue.set.call(select, option.value);
                    sync();
                    select.dispatchEvent(new Event("input", { bubbles: true }));
                    select.dispatchEvent(new Event("change", { bubbles: true }));
                });
                list.append(item);
            };
            [...select.children].forEach((child) => {
                if (child.tagName === "OPTGROUP") {
                    const label = document.createElement("div");
                    label.className = "ui-menu-label";
                    label.textContent = child.label;
                    list.append(label);
                    [...child.options].forEach(addOption);
                } else if (child.tagName === "OPTION") addOption(child);
            });
            applyFilter();
            sync();
        };

        popover = new Popover(root, { menu: true });
        root._uiPopover = popover;
        root.addEventListener("ui-popover-open", () => { search.value = ""; rebuild(); applyFilter(); popover.place(); });
        search.addEventListener("input", applyFilter);
        trigger.addEventListener("keydown", (event) => {
            if (event.key.length !== 1 || event.ctrlKey || event.metaKey || event.altKey || select.disabled) return;
            event.preventDefault();
            popover.open();
            if (!searchWrap.hidden) {
                search.value = event.key;
                applyFilter();
                search.focus({ preventScroll: true });
            } else {
                popover.items().find((item) => normalizeText(item.textContent.trim()).startsWith(normalizeText(event.key)))?.focus();
            }
        });
        Object.defineProperty(select, "value", {
            configurable: true,
            get() { return nativeSelectValue.get.call(this); },
            set(next) { nativeSelectValue.set.call(this, next); sync(); }
        });
        select.addEventListener("change", sync);
        select.form?.addEventListener("reset", () => window.setTimeout(() => { rebuild(); sync(); }, 0));
        let queued = false;
        const observer = new MutationObserver(() => {
            if (queued) return;
            queued = true;
            queueMicrotask(() => {
                queued = false;
                // Options arriving after init can turn this into a boolean select: reclassify
                // as a switch instead of staying a dropdown (show/hide part controls).
                if (switchPair(select)) {
                    observer.disconnect();
                    popover?.close?.();
                    root.remove();
                    select.classList.remove("ui-selector-source");
                    select.removeAttribute("aria-hidden");
                    select.tabIndex = 0;
                    delete select._uiSelector;
                    enhanceSwitch(select);
                    return;
                }
                rebuild();
            });
        });
        observer.observe(select, { childList: true, subtree: true, characterData: true, attributes: true, attributeFilter: ["disabled", "label"] });
        select._uiSelector = { root, trigger, panel, sync, rebuild };
        rebuild();
    }

    // ---- fields: TextInput / NumberInput / FieldStatus ------------------------------------------
    function enhanceField(field) {
        if (field._uiField || field.hasAttribute("data-ui-native")) return;
        const type = (field.getAttribute("type") || field.tagName).toLowerCase();
        if (!["text", "search", "url", "number", "email", "tel", "password", "date", "time", "textarea"].includes(type)) return;
        if (field.hasAttribute("data-ui-search")) return;
        field._uiField = true;
        field.classList.add("ui-field-input");
        let anchor = field;

        if (type === "number" && !field.readOnly) {
            const wrap = document.createElement("span");
            wrap.className = "ui-number";
            field.before(wrap);
            wrap.append(field);
            const steppers = document.createElement("span");
            steppers.className = "ui-number-steppers";
            const makeStep = (direction, label, path) => {
                const button = document.createElement("button");
                button.type = "button";
                button.className = "ui-number-step";
                button.tabIndex = -1;
                button.setAttribute("aria-label", label);
                button.innerHTML = `<svg viewBox="0 0 12 8" aria-hidden="true"><path d="${path}"/></svg>`;
                button.addEventListener("pointerdown", (event) => event.preventDefault());
                button.addEventListener("click", () => {
                    if (field.disabled || field.readOnly) return;
                    try { direction > 0 ? field.stepUp() : field.stepDown(); } catch { return; }
                    field.dispatchEvent(new Event("input", { bubbles: true }));
                    field.dispatchEvent(new Event("change", { bubbles: true }));
                    field.focus({ preventScroll: true });
                });
                return button;
            };
            steppers.append(
                makeStep(1, uiText("increaseValue", "Aumentar valor"), "m2 6 4-4 4 4"),
                makeStep(-1, uiText("decreaseValue", "Diminuir valor"), "m2 2 4 4 4-4")
            );
            wrap.append(steppers);
            const syncSteppers = () => steppers.querySelectorAll("button").forEach((button) => { button.disabled = field.disabled; });
            new MutationObserver(syncSteppers).observe(field, { attributes: true, attributeFilter: ["disabled"] });
            syncSteppers();
            anchor = wrap;
        }

        if (type === "search") {
            const wrap = document.createElement("span");
            wrap.className = "ui-search-field";
            field.before(wrap);
            wrap.append(field);
            const clear = document.createElement("button");
            clear.type = "button";
            clear.className = "ui-search-clear";
            clear.setAttribute("aria-label", uiText("clearSearch", "Limpar busca"));
            clear.innerHTML = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="m4 4 8 8M12 4l-8 8"/></svg>';
            const syncClear = () => { clear.hidden = !field.value; };
            clear.addEventListener("click", () => {
                field.value = "";
                syncClear();
                field.dispatchEvent(new Event("input", { bubbles: true }));
                field.dispatchEvent(new Event("change", { bubbles: true }));
                field.focus({ preventScroll: true });
            });
            field.addEventListener("input", syncClear);
            const native = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, "value");
            Object.defineProperty(field, "value", {
                configurable: true,
                get() { return native.get.call(this); },
                set(next) { native.set.call(this, next); syncClear(); }
            });
            wrap.append(clear);
            syncClear();
            anchor = wrap;
        }

        // FieldStatus: the browser's own localized validation message, shown under the field only
        // after the operator has touched it (or tried to submit), never while first typing.
        let status = null;
        let touched = false;
        const validate = () => {
            const invalid = touched && !field.disabled && field.willValidate && !field.validity.valid;
            field.toggleAttribute("aria-invalid", invalid);
            if (invalid) field.setAttribute("aria-invalid", "true"); else field.removeAttribute("aria-invalid");
            if (invalid && !status) {
                status = document.createElement("span");
                status.className = "ui-field-status";
                status.id = `ui-field-status-${++uid}`;
                status.setAttribute("role", "status");
                anchor.after(status);
                const describedBy = (field.getAttribute("aria-describedby") || "").split(/\s+/).filter(Boolean);
                if (!describedBy.includes(status.id)) field.setAttribute("aria-describedby", [...describedBy, status.id].join(" "));
            }
            if (status) {
                status.hidden = !invalid;
                status.textContent = invalid ? field.validationMessage : "";
            }
            return !invalid;
        };
        field.addEventListener("blur", () => { touched = true; validate(); });
        field.addEventListener("input", () => { if (touched) validate(); });
        field.addEventListener("invalid", () => { touched = true; validate(); });
        field._uiValidate = validate;
    }

    // ---- tooltip + kbd ---------------------------------------------------------------------------
    let tooltipElement = null;
    let tooltipTarget = null;
    let tooltipTimer = 0;

    function hideTooltip() {
        window.clearTimeout(tooltipTimer);
        if (tooltipTarget && tooltipElement) {
            const describedBy = (tooltipTarget.getAttribute("aria-describedby") || "").split(/\s+/).filter((id) => id && id !== tooltipElement.id);
            if (describedBy.length) tooltipTarget.setAttribute("aria-describedby", describedBy.join(" "));
            else tooltipTarget.removeAttribute("aria-describedby");
        }
        tooltipTarget = null;
        if (tooltipElement) {
            if (typeof tooltipElement.hidePopover === "function") { try { tooltipElement.hidePopover(); } catch { /* not shown */ } }
            tooltipElement.hidden = true;
        }
    }

    function showTooltip(target) {
        const text = target._uiTooltipText;
        if (!text || !target.isConnected) return;
        if (!tooltipElement) {
            tooltipElement = document.createElement("div");
            tooltipElement.className = "ui-tooltip";
            tooltipElement.id = "ui-tooltip";
            tooltipElement.setAttribute("role", "tooltip");
            if (typeof tooltipElement.showPopover === "function") tooltipElement.popover = "manual";
            document.body.append(tooltipElement);
        }
        hideTooltip();
        tooltipTarget = target;
        tooltipElement.replaceChildren();
        const label = document.createElement("span");
        label.textContent = text;
        tooltipElement.append(label);
        const shortcut = target.getAttribute("aria-keyshortcuts") || target.dataset.uiShortcut;
        if (shortcut) {
            const kbd = document.createElement("kbd");
            kbd.className = "ui-kbd";
            kbd.textContent = shortcut;
            tooltipElement.append(kbd);
        }
        tooltipElement.hidden = false;
        if (typeof tooltipElement.showPopover === "function") { try { tooltipElement.showPopover(); } catch { /* already shown */ } }
        const describedBy = (target.getAttribute("aria-describedby") || "").split(/\s+/).filter(Boolean);
        if (!describedBy.includes(tooltipElement.id)) target.setAttribute("aria-describedby", [...describedBy, tooltipElement.id].join(" "));
        const rect = target.getBoundingClientRect();
        const size = tooltipElement.getBoundingClientRect();
        const gap = 8;
        const placeAbove = rect.top - size.height - gap >= 8 || rect.top > window.innerHeight - rect.bottom;
        const top = placeAbove ? rect.top - size.height - gap : rect.bottom + gap;
        const left = Math.max(8, Math.min(rect.left + rect.width / 2 - size.width / 2, window.innerWidth - size.width - 8));
        tooltipElement.style.left = `${Math.round(left)}px`;
        tooltipElement.style.top = `${Math.round(Math.max(8, top))}px`;
        tooltipElement.dataset.placement = placeAbove ? "top" : "bottom";
        tooltipElement.style.setProperty("--ui-origin-x", `${Math.round(Math.max(12, Math.min(size.width - 12, rect.left + rect.width / 2 - left)))}px`);
        if (motionAllowed() && tooltipElement.animate) {
            const { easing, duration } = spring("settle");
            tooltipElement.animate(
                [{ opacity: 0, transform: `translateY(${placeAbove ? 4 : -4}px) scale(.96)` }, { opacity: 1, transform: "translateY(0) scale(1)" }],
                { duration: Math.min(duration, 220), easing }
            );
        }
    }

    function enhanceTooltip(element) {
        // The section rail has its own label chip; menu items carry title only for long text.
        if (element.classList.contains("section-rail-button") || element.classList.contains("ui-menu-item")) return;
        const text = element.dataset.uiTooltip || element.getAttribute("title");
        if (!text) return;
        element._uiTooltipText = text.trim();
        if (element.hasAttribute("title")) element.removeAttribute("title");
        if (element._uiTooltip) return;
        element._uiTooltip = true;
        element.addEventListener("pointerenter", (event) => {
            if (event.pointerType === "touch") return;
            window.clearTimeout(tooltipTimer);
            tooltipTimer = window.setTimeout(() => showTooltip(element), 350);
        });
        element.addEventListener("pointerleave", hideTooltip);
        element.addEventListener("focus", () => {
            window.clearTimeout(tooltipTimer);
            tooltipTimer = window.setTimeout(() => showTooltip(element), 120);
        });
        element.addEventListener("blur", hideTooltip);
        element.addEventListener("click", hideTooltip);
        element.addEventListener("keydown", (event) => { if (event.key === "Escape") hideTooltip(); });
    }

    // ---- tab list / side nav ---------------------------------------------------------------------
    function enhanceTabs(container) {
        if (container._uiTabs) return;
        const tabs = [...container.querySelectorAll("[data-ui-tab], [data-settings-page]")];
        if (tabs.length < 2) return;
        container._uiTabs = true;
        container.setAttribute("role", "tablist");
        const panels = tabs.map((tab) => {
            const key = tab.dataset.settingsPage || tab.dataset.uiTab;
            const panel = (tab.getAttribute("aria-controls") && document.getElementById(tab.getAttribute("aria-controls")))
                || document.querySelector(`[data-settings-panel="${key}"]`)
                || document.querySelector(`[data-ui-tab-panel="${key}"]`);
            if (!tab.id) tab.id = `ui-tab-${key}-${++uid}`;
            tab.setAttribute("role", "tab");
            if (panel) {
                if (!panel.id) panel.id = `ui-tab-panel-${key}-${++uid}`;
                tab.setAttribute("aria-controls", panel.id);
                panel.setAttribute("role", "tabpanel");
                panel.setAttribute("aria-labelledby", tab.id);
                if (panel.getAttribute("tabindex") === "0") panel.removeAttribute("tabindex");
            }
            return panel;
        });
        const sync = () => {
            tabs.forEach((tab, index) => {
                const active = tab.classList.contains("is-active") || tab.getAttribute("aria-pressed") === "true";
                tab.setAttribute("aria-selected", String(active));
                tab.tabIndex = active ? 0 : -1;
                if (panels[index]) panels[index].hidden = !active;
            });
        };
        container.addEventListener("keydown", (event) => {
            const tab = event.target.closest?.('[role="tab"]');
            if (!tab) return;
            const index = tabs.indexOf(tab);
            const vertical = getComputedStyle(container).flexDirection.startsWith("column");
            const nextKey = vertical ? "ArrowDown" : "ArrowRight";
            const previousKey = vertical ? "ArrowUp" : "ArrowLeft";
            let next = null;
            if (event.key === nextKey) next = (index + 1) % tabs.length;
            else if (event.key === previousKey) next = (index - 1 + tabs.length) % tabs.length;
            else if (event.key === "Home") next = 0;
            else if (event.key === "End") next = tabs.length - 1;
            if (next === null) return;
            event.preventDefault();
            tabs[next].focus();
            tabs[next].click();
            sync();
        });
        container.addEventListener("click", (event) => {
            event.target.closest?.('[role="tab"]')?.focus({ preventScroll: true });
            queueMicrotask(sync);
        });
        new MutationObserver(sync).observe(container, { attributes: true, subtree: true, attributeFilter: ["class", "aria-pressed"] });
        sync();
    }

    // ---- segmented control / toggle group ---------------------------------------------------------
    function enhanceSegmented(container) {
        if (container._uiSegmented) return;
        const buttons = [...container.querySelectorAll(":scope > button")].filter((button) => !button.hidden);
        if (buttons.length < 2) return;
        container._uiSegmented = true;
        container.classList.add("ui-segmented");
        const allButtons = () => [...container.querySelectorAll(":scope > button")];
        const sync = () => {
            const visible = allButtons().filter((button) => !button.hidden);
            const activeIndex = Math.max(0, visible.findIndex((button) => button.classList.contains("is-active") || button.getAttribute("aria-pressed") === "true"));
            container.style.setProperty("--ui-segment-count", String(Math.max(1, visible.length)));
            container.style.setProperty("--ui-segment-index", String(activeIndex));
            container.toggleAttribute("data-ui-has-active", visible.some((button) => button.classList.contains("is-active") || button.getAttribute("aria-pressed") === "true"));
            if (container.hasAttribute("data-ui-segmented")) {
                visible.forEach((button, index) => { button.tabIndex = index === activeIndex ? 0 : -1; });
            }
        };
        container.addEventListener("keydown", (event) => {
            const button = event.target.closest?.("button");
            if (!button || !container.contains(button)) return;
            const visible = allButtons().filter((candidate) => !candidate.hidden && !candidate.disabled);
            const index = visible.indexOf(button);
            let next = null;
            if (event.key === "ArrowRight" || event.key === "ArrowDown") next = (index + 1) % visible.length;
            else if (event.key === "ArrowLeft" || event.key === "ArrowUp") next = (index - 1 + visible.length) % visible.length;
            else if (event.key === "Home") next = 0;
            else if (event.key === "End") next = visible.length - 1;
            if (next === null) return;
            event.preventDefault();
            visible[next].focus();
        });
        container.addEventListener("click", () => queueMicrotask(sync));
        new MutationObserver(sync).observe(container, { attributes: true, subtree: true, attributeFilter: ["class", "aria-pressed", "hidden"] });
        sync();
    }

    // ---- scrollable area / overflow ---------------------------------------------------------------
    function enhanceScrollable(element) {
        if (element._uiScrollable) return;
        element._uiScrollable = true;
        element.classList.add("ui-scrollable");
        const update = () => {
            const maxX = element.scrollWidth - element.clientWidth;
            const maxY = element.scrollHeight - element.clientHeight;
            element.classList.toggle("is-scrollable-x", maxX > 4);
            element.classList.toggle("is-scrollable-y", maxY > 4);
            element.classList.toggle("can-scroll-start", element.scrollLeft > 4 || element.scrollTop > 4);
            element.classList.toggle("can-scroll-end", (maxX > 4 && element.scrollLeft < maxX - 4) || (maxY > 4 && element.scrollTop < maxY - 4));
        };
        element.addEventListener("scroll", update, { passive: true });
        window.addEventListener("resize", update);
        new MutationObserver(() => requestAnimationFrame(update)).observe(element, { childList: true, subtree: true });
        requestAnimationFrame(update);
    }

    // ---- collapsible / toolbar (Astryx Collapsible, Toolbar) -----------------------------------
    // <button data-ui-collapsible aria-controls="panelId" aria-expanded="false">…</button>
    // Optional group: wrap several in [data-ui-collapsible-group] for one-open-at-a-time.
    function setCollapsible(button, panel, open) {
        button.setAttribute("aria-expanded", String(open));
        if (open) {
            panel.hidden = false;
            if (motionAllowed() && panel.animate) {
                panel.animate(
                    [{ opacity: 0, transform: "translateY(-4px)" }, { opacity: 1, transform: "translateY(0)" }],
                    { duration: 180, easing: "cubic-bezier(.2, .9, .3, 1)" }
                );
            }
        }
        else if (motionAllowed() && panel.animate) {
            const closing = panel.animate(
                [{ opacity: 1, transform: "translateY(0)" }, { opacity: 0, transform: "translateY(-3px)" }],
                { duration: 140, easing: "cubic-bezier(.4, 0, .2, 1)" }
            );
            closing.finished.then(() => { if (button.getAttribute("aria-expanded") !== "true") panel.hidden = true; }, () => {});
        }
        else panel.hidden = true;
    }
    function enhanceCollapsible(button) {
        if (button._uiCollapsible) return;
        const panel = document.getElementById(button.getAttribute("aria-controls") || button.dataset.uiCollapsible);
        if (!panel) return;
        button._uiCollapsible = true;
        panel.classList.add("ui-collapsible-panel");
        if (!button.hasAttribute("aria-expanded")) button.setAttribute("aria-expanded", String(!panel.hidden));
        button.addEventListener("click", () => {
            const open = button.getAttribute("aria-expanded") !== "true";
            const group = button.closest("[data-ui-collapsible-group]");
            if (open && group) {
                group.querySelectorAll("[data-ui-collapsible][aria-expanded='true']").forEach((other) => {
                    if (other === button) return;
                    const otherPanel = document.getElementById(other.getAttribute("aria-controls") || other.dataset.uiCollapsible);
                    if (otherPanel) setCollapsible(other, otherPanel, false);
                });
            }
            setCollapsible(button, panel, open);
        });
    }
    // One Tab stop, arrows/Home/End move between the toolbar's buttons (Astryx Toolbar).
    function enhanceToolbar(container) {
        if (container._uiToolbar) return;
        container._uiToolbar = true;
        container.classList.add("ui-toolbar");
        if (!container.hasAttribute("role")) container.setAttribute("role", "toolbar");
        const buttons = () => [...container.querySelectorAll("button:not(:disabled):not([hidden])")];
        const sync = () => buttons().forEach((button, index) => { button.tabIndex = index === 0 ? 0 : -1; });
        container.addEventListener("keydown", (event) => {
            const list = buttons();
            const index = list.indexOf(document.activeElement);
            if (index < 0) return;
            let next = null;
            if (event.key === "ArrowRight" || event.key === "ArrowDown") next = (index + 1) % list.length;
            else if (event.key === "ArrowLeft" || event.key === "ArrowUp") next = (index - 1 + list.length) % list.length;
            else if (event.key === "Home") next = 0;
            else if (event.key === "End") next = list.length - 1;
            if (next === null) return;
            event.preventDefault();
            list.forEach((button, i) => { button.tabIndex = i === next ? 0 : -1; });
            list[next].focus();
        });
        sync();
    }

    function init(root = document) {
        for (const host of collect(root, "[data-ui-calendar]")) {
            const input = document.getElementById(host.dataset.uiCalendar);
            if (input && !host._uiCalendar) host._uiCalendar = new Calendar(host, input);
        }
        for (const select of collect(root, "select")) {
            if (isBooleanSelect(select)) enhanceSwitch(select);
            else enhanceSelector(select);
        }
        for (const checkbox of collect(root, 'input[type="checkbox"]')) enhanceCheckbox(checkbox);
        for (const field of collect(root, "input, textarea")) enhanceField(field);
        for (const element of collect(root, "[data-ui-popover], [data-ui-menu]")) {
            if (element._uiPopover) continue;
            element._uiPopover = new Popover(element, { menu: element.hasAttribute("data-ui-menu") });
        }
        for (const element of collect(root, "[data-ui-tabs]")) enhanceTabs(element);
        for (const element of collect(root, "[data-ui-segmented], [data-ui-toggle-group]")) enhanceSegmented(element);
        for (const element of collect(root, "[data-ui-scrollable]")) enhanceScrollable(element);
        for (const element of collect(root, "[data-ui-collapsible]")) enhanceCollapsible(element);
        for (const element of collect(root, "[data-ui-toolbar]")) enhanceToolbar(element);
        for (const element of collect(root, "button[title], a[title], [role='button'][title], summary[title], [data-ui-tooltip]")) enhanceTooltip(element);
    }

    // The panel renders rows (shortcuts, part visuals, media cards) after load; enhance those too.
    let dynamicQueued = false;
    const dynamicPending = [];
    function observeDynamic() {
        if (!document.body || document.body._uiObserved) return;
        document.body._uiObserved = true;
        new MutationObserver((mutations) => {
            if (tooltipTarget && !tooltipTarget.isConnected) hideTooltip();
            for (const mutation of mutations) {
                if (mutation.type === "attributes" && mutation.attributeName === "title") {
                    const element = mutation.target;
                    if (element.matches?.("button, a, [role='button'], summary") && element.getAttribute("title")) enhanceTooltip(element);
                }
            }
            for (const mutation of mutations) {
                mutation.addedNodes?.forEach((node) => {
                    if (node.nodeType === 1 && !node.classList?.contains("ui-tooltip")) dynamicPending.push(node);
                });
            }
            if (dynamicQueued) return;
            dynamicQueued = true;
            queueMicrotask(() => {
                dynamicQueued = false;
                dynamicPending.splice(0).forEach((node) => { if (node.isConnected) init(node); });
            });
        }).observe(document.body, { childList: true, subtree: true, attributes: true, attributeFilter: ["title"] });
        window.addEventListener("scroll", hideTooltip, { passive: true, capture: true });
        window.addEventListener("resize", hideTooltip);
        // A tooltip must never outlive its context: Escape, any pointer press, a popover
        // or dialog opening, or a shortcut key all dismiss it (audit: stuck tooltips).
        document.addEventListener("keydown", (event) => {
            if (event.key === "Escape" || event.ctrlKey || event.metaKey) hideTooltip();
        }, true);
        document.addEventListener("pointerdown", hideTooltip, true);
        document.addEventListener("ui-popover-open", hideTooltip, true);
        document.addEventListener("focusin", (event) => {
            if (tooltipTarget && event.target !== tooltipTarget) hideTooltip();
        }, true);
    }

    // Alert dialogs (Astryx AlertDialog): fade and settle from 1.2x on a critically damped spring;
    // dismissal is a plain fade so it never competes with the action that closed it.
    function alertIn(target) {
        if (!target?.animate || !motionAllowed()) return null;
        const { easing, duration } = spring("alert");
        return target.animate([{ opacity: 0, transform: "scale(1.2)" }, { opacity: 1, transform: "scale(1)" }], { duration, easing });
    }

    // Toasts rise into place with the "settle" spring.
    function toastIn(target) {
        if (!target?.animate || !motionAllowed()) return null;
        const { easing, duration } = spring("settle");
        return target.animate([{ opacity: 0, transform: "translateY(14px) scale(.97)" }, { opacity: 1, transform: "translateY(0) scale(1)" }], { duration, easing });
    }

    window.UIKit = {
        spring, motionAllowed, Popover, Calendar, isoWeek, init, alertIn, toastIn,
        // Marks atypical weeks on a kit calendar (panel week picker and
        // the mobile one share this): [{kind, date, endDate?, label,
        // kindLabel}] with kind memorial|convention|assembly|visit|circuit.
        setCalendarMarks(host, marks) {
            if (!host) return;
            host._uiMarks = marks;
            host._uiCalendar?.setMarks(marks);
        },
        enhanceSelector, enhanceSwitch, enhanceCheckbox, enhanceField, enhanceTooltip, enhanceTabs,
        enhanceSegmented, enhanceScrollable, enhanceCollapsible, enhanceToolbar, hideTooltip
    };
    if (document.readyState === "loading") document.addEventListener("DOMContentLoaded", () => { init(); observeDynamic(); });
    else { init(); observeDynamic(); }
})();
