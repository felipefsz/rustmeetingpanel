// First-run onboarding + terms/privacy acceptance + open-source licenses
// (bloco 34). Self-contained: builds its own dialog, reads /api/state and
// persists acceptance in server settings (legalTermsVersion/onboardingDone,
// PC-only keys), so it survives updates and browser changes. Bumping
// TERMS_VERSION re-asks acceptance on panel and Android (keep in sync with
// docs/TERMS.md and apps/android-native .../core/Legal.kt). Texts live in
// the i18n catalogs (legal* keys); PT fallbacks keep the gate readable if
// the catalog has not loaded yet.
(function () {
  "use strict";
  const TERMS_VERSION = "2026-12-25";
  const LICENSES = [
    ["Meeting Panel (código original / original code)", "MIT"],
    ["Slint (janela nativa opcional / optional native window)", "Slint Royalty-free 2.0"],
    ["Plyr", "MIT"],
    ["Motion (núcleo mini / mini core)", "MIT"],
    ["qrcode-generator", "MIT"],
    ["qrcode (crate Rust)", "MIT OR Apache-2.0"],
    ["keepawake (crate Rust)", "MIT"],
    ["Crates Rust do backend / backend Rust crates", "MIT / Apache-2.0 (ver THIRD-PARTY-NOTICES.md)"],
    ["AndroidX / Jetpack Compose / Material 3 / CameraX / Media3", "Apache-2.0"],
    ["Kotlin / kotlinx", "Apache-2.0"],
    ["OkHttp", "Apache-2.0"],
    ["ZXing core", "Apache-2.0"],
    ["ML Kit Barcode Scanning", "Google ML Kit Terms"],
    ["Noto Sans / Noto Serif", "SIL OFL 1.1"],
    ["Astryx Design System (referência / reference)", "Meta — ver THIRD-PARTY-NOTICES.md"],
  ];

  // PT is the panel default and its catalog is never fetched by i18n.js
  // (fallback only), so legal texts load the catalog directly; the i18n
  // JSON files stay the single source for PT/EN wording.
  let texts = {};
  const t = (key, fallback) => texts[key] || window.PanelI18n?.t(key, fallback) || fallback;
  const fmt = (key, fallback, values) =>
    Object.entries(values).reduce(
      (text, [name, value]) => text.replaceAll(`{${name}}`, String(value)),
      t(key, fallback),
    );
  const el = (tag, className, text) => {
    const node = document.createElement(tag);
    if (className) node.className = className;
    if (text != null) node.textContent = text;
    return node;
  };

  let dialog = null;
  let state = null;

  async function fetchState() {
    const response = await fetch("/api/state", { cache: "no-store" });
    if (!response.ok) throw new Error("state");
    return response.json();
  }

  async function saveAcceptance() {
    const response = await fetch("/api/settings", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        settings: { legalTermsVersion: TERMS_VERSION, onboardingDone: true },
      }),
    });
    if (!response.ok) throw new Error("settings");
  }

  function congregationName(s) {
    const profiles = Array.isArray(s?.profiles) ? s.profiles : [];
    const active = profiles.find((p) => p.id === s?.activeProfileId) || profiles[0];
    return (
      active?.congregation?.name ||
      s?.settings?.congregation?.name ||
      ""
    ).trim();
  }

  function legalTabs(initialTab) {
    const wrap = el("div", "legal-tabs-wrap");
    const tabs = el("div", "legal-tabs");
    tabs.setAttribute("role", "tablist");
    const body = el("div", "legal-scroll");
    body.tabIndex = 0;
    const pages = {
      terms: () => el("p", "legal-text", t("legalTermsBody", "")),
      privacy: () => el("p", "legal-text", t("legalPrivacyBody", "")),
      licenses: () => {
        const box = el("div");
        box.append(el("p", "legal-text", t("legalLicensesIntro", "")));
        const list = el("ul", "legal-licenses");
        for (const [name, license] of LICENSES) {
          const item = el("li");
          item.append(el("strong", null, name), el("span", null, license));
          list.append(item);
        }
        box.append(list);
        return box;
      },
    };
    const labels = {
      terms: t("legalTermsTitle", "Termos de uso"),
      privacy: t("legalPrivacyTitle", "Privacidade"),
      licenses: t("legalLicensesTitle", "Licenças de código aberto"),
    };
    const buttons = {};
    const show = (tab) => {
      for (const [name, button] of Object.entries(buttons)) {
        button.classList.toggle("is-active", name === tab);
        button.setAttribute("aria-selected", String(name === tab));
      }
      body.replaceChildren(pages[tab]());
      body.scrollTop = 0;
    };
    for (const tab of Object.keys(pages)) {
      const button = el("button", "legal-tab", labels[tab]);
      button.type = "button";
      button.setAttribute("role", "tab");
      button.addEventListener("click", () => show(tab));
      buttons[tab] = button;
      tabs.append(button);
    }
    wrap.append(tabs, body);
    show(initialTab || "terms");
    return wrap;
  }

  function buildDialog() {
    if (dialog) return dialog;
    dialog = el("dialog", "modal legal-modal");
    dialog.id = "legalDialog";
    dialog.setAttribute("aria-labelledby", "legalDialogTitle");
    // The gate is not dismissible with Esc; read mode closes normally.
    dialog.addEventListener("close", () => dialog.classList.remove("is-open"));
    dialog.addEventListener("cancel", (event) => {
      if (dialog.dataset.mode === "gate") event.preventDefault();
    });
    document.body.append(dialog);
    return dialog;
  }

  function render({ mode, step, tab }) {
    const d = buildDialog();
    d.dataset.mode = mode;
    const gate = mode === "gate";
    const firstRun = !state?.settings?.onboardingDone;
    const total = firstRun ? 2 : 1;
    const content = el("div", "legal-content");

    const heading = el("div", "legal-heading");
    const titleText = !gate
      ? t("legalAboutTitle", "Sobre e licenças")
      : step === 2
        ? t("legalCongregationTitle", "Sua congregação")
        : firstRun
          ? t("legalWelcomeTitle", "Bem-vindo ao Meeting Panel")
          : t("legalUpdatedTitle", "Os termos foram atualizados");
    const title = el("h2", null, titleText);
    title.id = "legalDialogTitle";
    heading.append(title);
    if (gate && total > 1) {
      heading.append(
        el("p", "legal-step", fmt("legalStepOf", "Etapa {step} de {total}", { step, total })),
      );
    }
    content.append(heading);

    const actions = el("div", "legal-actions");
    const error = el("p", "legal-error");
    error.setAttribute("role", "alert");
    error.hidden = true;

    if (gate && step === 1) {
      content.append(
        el("p", "legal-intro", firstRun
          ? t("legalWelcomeBody", "")
          : t("legalUpdatedBody", "")),
        el("p", "legal-version", fmt("legalVersionLabel", "Versão dos termos: {version}", { version: TERMS_VERSION })),
        legalTabs(tab),
      );
      const checkLabel = el("label", "legal-check");
      const check = document.createElement("input");
      check.type = "checkbox";
      check.id = "legalAcceptCheck";
      checkLabel.append(check, el("span", null, t("legalAcceptCheck", "Li e concordo com os termos de uso e a privacidade.")));
      content.append(checkLabel, error);

      const decline = el("button", "button button-secondary", t("legalDeclineButton", "Não concordo"));
      decline.type = "button";
      decline.addEventListener("click", () => {
        error.textContent = t("legalDeclineHelp", "");
        error.hidden = false;
      });
      const accept = el("button", "button", t("legalAcceptButton", "Aceitar e continuar"));
      accept.type = "button";
      accept.disabled = true;
      check.addEventListener("change", () => { accept.disabled = !check.checked; });
      accept.addEventListener("click", async () => {
        accept.disabled = true;
        try {
          await saveAcceptance();
          if (state?.settings) {
            state.settings.legalTermsVersion = TERMS_VERSION;
            state.settings.onboardingDone = true;
          }
          if (firstRun) render({ mode, step: 2 });
          else d.close();
        } catch {
          error.textContent = t("legalSaveError", "Não foi possível salvar o aceite. Tente de novo.");
          error.hidden = false;
          accept.disabled = false;
        }
      });
      actions.append(decline, accept);
    } else if (gate && step === 2) {
      const name = congregationName(state);
      content.append(
        el("p", "legal-intro", t("legalCongregationBody", "")),
        el("p", "legal-current", name
          ? fmt("legalCongregationCurrent", "Congregação atual: {name}", { name })
          : t("legalCongregationNone", "Nenhuma congregação escolhida ainda.")),
      );
      const later = el("button", "button button-secondary",
        name ? t("legalCongregationDone", "Já está configurada — continuar") : t("legalCongregationLater", "Configurar depois"));
      later.type = "button";
      later.addEventListener("click", () => d.close());
      const search = el("button", "button", t("legalCongregationSearch", "Buscar minha congregação"));
      search.type = "button";
      search.addEventListener("click", () => {
        d.close();
        // Reuse the existing congregation settings page/search as-is.
        document.querySelector("#openSettingsPanel")?.click();
        document.querySelector('[data-settings-page="congregation"]')?.click();
        document.querySelector("#congregationSearch")?.focus();
      });
      actions.append(later, search);
    } else {
      content.append(
        el("p", "legal-version", fmt("legalVersionLabel", "Versão dos termos: {version}", { version: TERMS_VERSION })),
        legalTabs(tab),
      );
      const close = el("button", "button", t("legalClose", "Fechar"));
      close.type = "button";
      close.addEventListener("click", () => d.close());
      actions.append(close);
    }

    content.append(actions);
    d.replaceChildren(content);
    if (!d.open) d.showModal();
    d.classList.add("is-open"); // panel.css: .modal só aparece com .is-open
    d.querySelector(".legal-check input, .legal-actions .button:last-child")?.focus();
  }

  // "Sobre e licenças" entry inside Settings > General (injected so the
  // settings nav wiring in panel.js stays untouched).
  function injectSettingsEntry() {
    const page = document.querySelector('[data-settings-panel="general"] .settings-dialog-grid');
    if (!page || document.querySelector("#legalSettingsEntry")) return;
    const group = el("div");
    group.id = "legalSettingsEntry";
    group.append(el("p", "settings-group-heading", t("legalAboutTitle", "Sobre e licenças")));
    const row = el("div", "settings-row");
    const copy = el("span", "settings-row-copy");
    copy.append(
      el("strong", null, t("legalAboutTitle", "Sobre e licenças")),
      el("small", null, t("legalAboutHelp", "Termos, privacidade e licenças dos componentes usados.")),
    );
    const open = el("button", "button button-secondary", t("legalLicensesTitle", "Licenças de código aberto"));
    open.type = "button";
    open.addEventListener("click", () => render({ mode: "read", tab: "licenses" }));
    row.append(copy, open);
    group.append(row);
    page.append(group);
  }

  async function init() {
    try {
      state = await fetchState();
    } catch {
      return; // Panel itself reports server errors; never block on this.
    }
    // Legal texts live in the i18n catalog: wait for it so the gate never
    // renders with empty terms/privacy bodies.
    try {
      const locale = state?.settings?.sourceLanguage === "en" ? "en-US" : "pt-BR";
      const response = await fetch(`/i18n/${locale}.json?v=1`, { cache: "no-store" });
      if (response.ok) texts = (await response.json())?.keys || {};
    } catch { /* PT fallbacks in t() still cover titles/buttons. */ }
    injectSettingsEntry();
    const settings = state?.settings || {};
    if (settings.legalTermsVersion !== TERMS_VERSION || !settings.onboardingDone) {
      render({ mode: "gate", step: 1 });
    }
  }

  window.MeetingPanelLegal = {
    TERMS_VERSION,
    open: (tab) => render({ mode: "read", tab }),
  };
  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
