"use strict";
/*
 * Mobile kit compartilhado (/remote e /app): tema por aparelho, menu superior
 * e navegação com indicador deslizante. Carregado no <head> (sem defer) para
 * aplicar o tema salvo antes da primeira pintura — sem flash e sem depender
 * do tema do PC. Escolha persiste neste aparelho (localStorage).
 */
(function () {
  const KEY = "mp-device-theme";
  const CHOICES = ["system", "light", "dark"];
  const systemDark = () => matchMedia("(prefers-color-scheme: dark)").matches;

  function choice() {
    try {
      const saved = localStorage.getItem(KEY);
      return CHOICES.includes(saved) ? saved : "system";
    } catch (_) { return "system"; }
  }
  function effective(c) { return c === "dark" || (c === "system" && systemDark()) ? "dark" : "light"; }
  function paint(c, animate) {
    const root = document.documentElement;
    if (animate && !matchMedia("(prefers-reduced-motion: reduce)").matches) {
      root.classList.add("theme-animating");
      clearTimeout(paint.timer);
      paint.timer = setTimeout(() => root.classList.remove("theme-animating"), 280);
    }
    if (c === "system") delete root.dataset.theme;
    else root.dataset.theme = c;
    root.dataset.themeChoice = c;
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta) meta.content = effective(c) === "dark" ? "#171a1b" : "#f6f5f2";
    document.querySelectorAll("[data-theme-seg]").forEach((seg) => {
      seg.dataset.choice = c;
      seg.querySelectorAll("button[data-theme-choice]").forEach((b) => {
        b.setAttribute("aria-pressed", String(b.dataset.themeChoice === c));
      });
    });
  }
  function setChoice(c) {
    if (!CHOICES.includes(c)) return;
    try { localStorage.setItem(KEY, c); } catch (_) { /* aparelho sem storage: vale na sessão */ }
    paint(c, true);
  }
  paint(choice(), false);
  window.addEventListener("storage", (e) => { if (e.key === KEY) paint(choice(), true); });
  matchMedia("(prefers-color-scheme: dark)").addEventListener?.("change", () => {
    if (choice() === "system") paint("system", true);
  });

  function bindThemeSegs(scope) {
    (scope || document).querySelectorAll("[data-theme-seg] button[data-theme-choice]").forEach((b) => {
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", () => setChoice(b.dataset.themeChoice));
    });
    paint(choice(), false);
  }

  /* Menu superior: abre a partir do gatilho, Esc/clique fora fecham e o
     foco volta ao gatilho (mesma convenção dos menus do painel). */
  function bindTopMenu(buttonId, menuId) {
    const btn = document.getElementById(buttonId);
    const menu = document.getElementById(menuId);
    if (!btn || !menu) return;
    const close = (refocus) => {
      if (menu.hidden) return;
      menu.hidden = true;
      btn.setAttribute("aria-expanded", "false");
      if (refocus) btn.focus();
    };
    btn.addEventListener("click", () => {
      const open = menu.hidden;
      menu.hidden = !open;
      btn.setAttribute("aria-expanded", String(open));
      if (open) (menu.querySelector('button[aria-pressed="true"]') || menu.querySelector("button,[href],input,select"))?.focus({ preventScroll: true });
    });
    document.addEventListener("pointerdown", (e) => {
      if (!menu.hidden && !menu.contains(e.target) && !btn.contains(e.target)) {
        close(menu.contains(document.activeElement));
      }
    });
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape" && !menu.hidden) { e.stopPropagation(); close(true); }
    });
    return { close };
  }

  /* Tab Bar: indicador desliza (CSS --tab-index), vista entra na direção do
     deslocamento, scroll de cada aba é preservado, SSE/estado intactos. */
  function bindTabs(tabbar, onShow) {
    const tabs = [...tabbar.querySelectorAll("button[data-tab]")];
    const scrolls = {};
    let current = tabs.findIndex((t) => t.getAttribute("aria-current") === "page");
    if (current < 0) current = 0;
    tabbar.style.setProperty("--tab-count", String(tabs.length));
    tabbar.style.setProperty("--tab-index", String(current));
    function show(name, focus) {
      const next = tabs.findIndex((t) => t.dataset.tab === name);
      if (next < 0) return;
      const prevName = tabs[current]?.dataset.tab;
      if (prevName) scrolls[prevName] = window.scrollY;
      document.querySelectorAll(".view").forEach((v) => {
        const active = v.dataset.view === name;
        v.hidden = !active;
        if (active) {
          v.dataset.dir = next >= current ? "fwd" : "back";
          v.style.animation = "none"; void v.offsetWidth; v.style.animation = "";
        }
      });
      tabs.forEach((t, i) => {
        if (i === next) t.setAttribute("aria-current", "page");
        else t.removeAttribute("aria-current");
      });
      tabbar.style.setProperty("--tab-index", String(next));
      current = next;
      document.body.classList.add("tabbed"); // rise dos cards só na 1ª carga
      window.scrollTo({ top: scrolls[name] || 0 });
      if (focus) tabs[next].focus();
      onShow?.(name);
    }
    tabs.forEach((t, i) => {
      t.addEventListener("click", () => show(t.dataset.tab));
      t.addEventListener("keydown", (e) => {
        if (!["ArrowRight", "ArrowLeft", "ArrowDown", "ArrowUp", "Home", "End"].includes(e.key)) return;
        e.preventDefault();
        const next = e.key === "Home" ? 0 : e.key === "End" ? tabs.length - 1
          : (i + (e.key === "ArrowRight" || e.key === "ArrowDown" ? 1 : -1) + tabs.length) % tabs.length;
        show(tabs[next].dataset.tab, true);
      });
    });
    return { show, current: () => tabs[current]?.dataset.tab };
  }

  window.MobileKit = { choice, setChoice, bindThemeSegs, bindTopMenu, bindTabs };
  document.addEventListener("DOMContentLoaded", () => bindThemeSegs(document));
})();
