"use strict";
/*
 * Mobile kit compartilhado (/remote e /app): tema e fonte por aparelho, menu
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

  /* Fonte por aparelho: mesma anatomia do tema (localStorage + storage
     sync + segmented). Escala o rem raiz via --mp-font-scale (mobile-kit.css);
     alvos de toque seguem em px, nunca abaixo de 44. */
  const FONT_KEY = "mp-device-font-scale";
  const FONT_CHOICES = ["small", "normal", "large"];
  function fontChoice() {
    try {
      const saved = localStorage.getItem(FONT_KEY);
      return FONT_CHOICES.includes(saved) ? saved : "normal";
    } catch (_) { return "normal"; }
  }
  function paintFont(c) {
    document.documentElement.dataset.fontScale = c;
    document.querySelectorAll("[data-font-seg]").forEach((seg) => {
      seg.dataset.choice = c;
      seg.querySelectorAll("button[data-font-choice]").forEach((b) => {
        b.setAttribute("aria-pressed", String(b.dataset.fontChoice === c));
      });
    });
  }
  function setFontChoice(c) {
    if (!FONT_CHOICES.includes(c)) return;
    try { localStorage.setItem(FONT_KEY, c); } catch (_) { /* vale na sessão */ }
    paintFont(c);
  }
  paintFont(fontChoice()); // antes da pintura: o script roda no <head>
  function bindFontSegs(scope) {
    (scope || document).querySelectorAll("[data-font-seg] button[data-font-choice]").forEach((b) => {
      if (b.dataset.boundFont) return;
      b.dataset.boundFont = "1";
      b.addEventListener("click", () => setFontChoice(b.dataset.fontChoice));
    });
    paintFont(fontChoice());
  }
  window.addEventListener("storage", (e) => {
    if (e.key === KEY || e.key === null) paint(choice(), true);
    if (e.key === FONT_KEY || e.key === null) paintFont(fontChoice());
  });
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

  // PT/EN for /remote and /app (no PanelI18n there): exact-string
  // dictionary + a few composed-string patterns, applied to text
  // nodes and aria/title/placeholder, kept live with an observer.
  // Language precedence: this device's saved choice, then the
  // server's language (sourceLanguage), then the phone's language.
  const LANG_KEY = "mp-device-lang";
  const savedLang = () => {
    try {
      const value = localStorage.getItem(LANG_KEY);
      return value === "pt" || value === "en" ? value : "";
    } catch (_) { return ""; }
  };
  const serverLang = () => {
    try {
      const value = sessionStorage.getItem("mp-server-lang");
      return value === "pt" || value === "en" ? value : "";
    } catch (_) { return ""; }
  };
  const isEn = () => {
    const lang = savedLang() || serverLang();
    return lang ? lang === "en" : !/^pt\b/i.test(navigator.language || "pt");
  };
  // Follow the server until the device picks its own language.
  // Reloads at most once per server language (session marker).
  function followServerLanguage(lang) {
    const normalized = lang === "en" ? "en" : lang === "pt" ? "pt" : "";
    if (!normalized || savedLang() || serverLang() === normalized) return;
    const wasEn = isEn();
    try { sessionStorage.setItem("mp-server-lang", normalized); } catch (_) { return; }
    if ((normalized === "en") !== wasEn) location.reload();
  }
  function setLanguage(lang) {
    if (lang !== "pt" && lang !== "en") return;
    try { localStorage.setItem(LANG_KEY, lang); } catch (_) { /* session only */ }
    try { sessionStorage.removeItem("mp-server-lang"); } catch (_) {}
    location.reload();
  }
  function bindLangSegs(scope) {
    (scope || document).querySelectorAll("[data-lang-seg] button[data-lang-choice]").forEach((b) => {
      b.setAttribute("aria-pressed", String((b.dataset.langChoice === "en") === isEn()));
      if (b.dataset.bound) return;
      b.dataset.bound = "1";
      b.addEventListener("click", () => setLanguage(b.dataset.langChoice));
    });
  }
  const ERROR_TEXT = {
    pairingInvalid: ["Código de pareamento inválido ou expirado. Gere um novo QR no PC.", "Invalid or expired pairing code. Generate a new QR code on the PC."],
    pairingRequired: ["Este aparelho não está pareado. Leia o QR code na tela do servidor.", "This device is not paired. Scan the QR code on the server screen."],
    rateLimited: ["Muitas tentativas. Aguarde um minuto e tente de novo.", "Too many attempts. Wait a minute and try again."],
    viewOnly: ["Este aparelho está pareado só para ver. Peça o papel de operar no PC.", "This device is paired view-only. Ask for the operate role on the PC."],
    localhostOnly: ["Esta ação só pode ser feita no computador do servidor.", "This action can only be done on the server computer."],
    lanDisabled: ["A rede local está desligada. Ligue na tela do servidor e reinicie o programa.", "The local network is off. Turn it on in the server screen and restart the program."],
    lanNoAddress: ["Este computador não está numa rede local. Conecte na mesma rede do celular e tente de novo.", "This computer is not on a local network. Join the same network as the phone and try again."],
    forbidden: ["Acesso não permitido neste endereço.", "Access not allowed at this address."],
    csrfRejected: ["Solicitação recusada por segurança. Recarregue a página.", "Request refused for safety. Reload the page."],
    notFound: ["Não encontrado. Recarregue a página.", "Not found. Reload the page."],
    hubOffline: ["Sem conexão com o site oficial. Confira a internet e tente de novo.", "No connection to the official site. Check the internet and try again."],
    sourceUnavailable: ["O site oficial não respondeu. Tente de novo em instantes.", "The official site did not answer. Try again in a moment."],
    obsAuthFailed: ["O OBS recusou a identificação (senha errada). Confira a senha do obs-websocket.", "OBS refused the identification (wrong password). Check the obs-websocket password."],
    obsUnreachable: ["O OBS não respondeu. Confira se ele está aberto e o obs-websocket ligado.", "OBS did not answer. Check that it is open and obs-websocket is enabled."],
    autostartFailed: ["Não foi possível alterar o início automático neste computador.", "Could not change automatic start on this computer."],
    obsPasswordSaveFailed: ["Não foi possível guardar a senha do OBS neste computador.", "Could not save the OBS password on this computer."]
  };
  // Server errors mapped by errorCode, never raw PT on an EN device.
  function errorText(data, fallback) {
    const pair = data && ERROR_TEXT[data.errorCode];
    if (pair) return pair[isEn() ? 1 : 0];
    if (!isEn() && data && data.error) return data.error;
    return fallback || (isEn()
      ? "Something went wrong. Check the connection and try again."
      : "Algo deu errado. Confira a conexão e tente de novo.");
  }
  function i18n(dict, patterns) {
    if (!isEn()) return;
    document.documentElement.lang = "en";
    const translate = (value) => {
      const trimmed = String(value).trim();
      if (!trimmed) return value;
      if (dict[trimmed]) return value.replace(trimmed, dict[trimmed]);
      for (const [pattern, replacement] of patterns || []) {
        if (pattern.test(trimmed)) return value.replace(trimmed, trimmed.replace(pattern, replacement));
      }
      return value;
    };
    const walk = (root) => {
      const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
      const nodes = [];
      while (walker.nextNode()) nodes.push(walker.currentNode);
      for (const node of nodes) {
        if (node.parentElement?.closest("script, style, pre")) continue;
        const next = translate(node.nodeValue);
        if (next !== node.nodeValue) node.nodeValue = next;
      }
      root.querySelectorAll?.("[aria-label], [title], [placeholder]").forEach((el) => {
        for (const attr of ["aria-label", "title", "placeholder"]) {
          const value = el.getAttribute(attr);
          if (value) el.setAttribute(attr, translate(value));
        }
      });
    };
    walk(document.body);
    document.title = translate(document.title);
    new MutationObserver((mutations) => {
      for (const mutation of mutations) {
        if (mutation.type === "characterData") {
          const next = translate(mutation.target.nodeValue);
          if (next !== mutation.target.nodeValue) mutation.target.nodeValue = next;
        }
        mutation.addedNodes?.forEach((node) => {
          if (node.nodeType === 3) {
            const next = translate(node.nodeValue);
            if (next !== node.nodeValue) node.nodeValue = next;
          } else if (node.nodeType === 1) walk(node);
        });
      }
    }).observe(document.body, { childList: true, subtree: true, characterData: true });
  }

  window.MobileKit = { choice, setChoice, bindThemeSegs, fontChoice, setFontChoice, bindFontSegs, bindTopMenu, bindTabs, i18n, errorText, isEn, followServerLanguage, setLanguage, bindLangSegs };
  document.addEventListener("DOMContentLoaded", () => { bindThemeSegs(document); bindLangSegs(document); bindFontSegs(document); });
})();
