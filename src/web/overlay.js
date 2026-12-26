const overlay = document.querySelector("#overlay");
const nodes = {
    coverScene: document.querySelector("#coverScene"),
    partScene: document.querySelector("#partScene"),
    timerScene: document.querySelector("#timerScene"),
    qrScene: document.querySelector("#qrScene"),
    speakerScene: document.querySelector("#speakerScene"),
    coverDate: document.querySelector("#coverDate"),
    coverScripture: document.querySelector("#coverScripture"),
    coverPublication: document.querySelector("#coverPublication"),
    coverImage: document.querySelector("#coverImage"),
    partLayout: document.querySelector("#partLayout"),
    partCopy: document.querySelector("#partCopy"),
    sectionIcon: document.querySelector("#sectionIcon"),
    iconFallback: document.querySelector("#iconFallback"),
    partSection: document.querySelector("#partSection"),
    partTitle: document.querySelector("#partTitle"),
    studyCopy: document.querySelector("#studyCopy"),
    studyBook: document.querySelector("#studyBook"),
    studyContext: document.querySelector("#studyContext"),
    studyTitle: document.querySelector("#studyTitle"),
    partDuration: document.querySelector("#partDuration"),
    partDetail: document.querySelector("#partDetail"),
    partImage: document.querySelector("#partImage"),
    partInlineQr: document.querySelector("#partInlineQr"),
    partInlineQrCode: document.querySelector("#partInlineQrCode"),
    partInlineQrCaption: document.querySelector("#partInlineQrCaption"),
    timerSceneLabel: document.querySelector("#timerSceneLabel"),
    timerSceneDisplay: document.querySelector("#timerSceneDisplay"),
    timerSceneCaption: document.querySelector("#timerSceneCaption"),
    qrTitle: document.querySelector("#qrTitle"),
    qrLabel: document.querySelector("#qrLabel"),
    qrRule: document.querySelector("#qrRule"),
    qrSubtitle: document.querySelector("#qrSubtitle"),
    qrCode: document.querySelector("#qrCode"),
    qrCaption: document.querySelector("#qrCaption"),
    speakerCards: [...document.querySelectorAll(".speaker-card")],
    speakerLanes: [...document.querySelectorAll(".speaker-lane")]
    ,imageScene: document.querySelector("#imageScene")
    ,mediaImage: document.querySelector("#mediaImage")
    ,mediaImageTitle: document.querySelector("#mediaImageTitle")
    ,mediaTitleLowerThird: document.querySelector("#mediaTitleLowerThird")
    ,mediaTitleSection: document.querySelector("#mediaTitleSection")
};

// Year-text scene (Texto do Ano): built here so overlay.html stays
// untouched. White editorial scene in the cover identity: gold rule,
// small-caps label, centered serif quote and reference. No logo.
const yearTextScene = document.createElement("section");
yearTextScene.className = "yeartext-scene scene";
yearTextScene.id = "yearTextScene";
yearTextScene.setAttribute("aria-label", "Texto do ano");
yearTextScene.innerHTML = `<div class="yeartext-layout">
    <p class="yeartext-label" id="yearTextLabel">Texto do ano</p>
    <div class="yeartext-rule" aria-hidden="true"></div>
    <blockquote class="yeartext-quote" id="yearTextQuote"></blockquote>
    <p class="yeartext-reference" id="yearTextReference"></p>
</div>`;
overlay.append(yearTextScene);
nodes.yearTextScene = yearTextScene;
nodes.yearTextLabel = yearTextScene.querySelector("#yearTextLabel");
nodes.yearTextQuote = yearTextScene.querySelector("#yearTextQuote");
nodes.yearTextReference = yearTextScene.querySelector("#yearTextReference");

function uiText(key, fallback = "") {
    return window.PanelI18n?.t(key, fallback) || fallback;
}

function interfaceLocale() {
    return window.PanelI18n?.locale() || document.documentElement.lang || "pt-BR";
}

let stateRevision = -1;
let timerAnchor = null;
let currentState = null;
let pollTimer = null;
let eventSource = null;
// Random per page load (never persisted: a duplicated tab must not
// share identity). The server elects the earliest eligible overlay
// as the single audio owner; this id is how we know it is us.
const overlayClientId = (window.crypto?.randomUUID
    ? window.crypto.randomUUID()
    : `overlay-${Date.now()}-${Math.random().toString(16).slice(2)}`)
    .replace(/[^A-Za-z0-9_-]/g, "").slice(0, 64);
let sseConnected = false;
let sseEverOpened = false;
let sseRetryTimer = null;
let sseFallbackTimer = null;
let sseWatchdogTimer = null;
let sseFirstStatePending = false;
let lowerRevisionPolls = 0;
let fallbackPolling = false;
let clockTimer = null;
let hideTimer = null;
let layoutFrame = null;
let isDisplayVisible = false;
let activeMode = "";
let activeSignature = "";
let sceneTransitionToken = 0;
const speakerExitTimers = new WeakMap();
let mediaTitleExitTimer = null;
let mediaTitleTransitionToken = 0;
let pollFailures = 0;
// Server-outage policy (docs/PLANO-B.md): if the server dies mid-meeting
// the last frame stays on air for OUTAGE_HOLD_MS (a restart usually
// returns inside that), then the output hides silently — never an error
// message on the broadcast — while reconnect keeps trying with backoff.
const OUTAGE_HOLD_MS = 10000;
const SSE_RETRY_MIN_MS = 1000;
const SSE_RETRY_MAX_MS = 30000;
let outageSince = 0;
let outageHideTimer = null;
let sseRetryDelayMs = SSE_RETRY_MIN_MS;
let lastAppliedLocale = "";
let fetchedYearText = "";
let yearTextFetchAt = 0;
let coverSequenceKey = "";
let coverSequenceDeadline = 0;
let coverSequencePhase = "cover";
let coverSequenceTimer = null;

window.PanelI18n?.onChange(() => {
    if (currentState) render(currentState);
});

const fallbackIcons = {
    treasures: '<svg viewBox="0 0 100 100" aria-hidden="true"><path d="M50 8 91 50 50 92 9 50 50 8Z"/><path d="m50 8 14 42-14 42L36 50 50 8ZM9 50h82"/></svg>',
    ministry: '<svg viewBox="0 0 100 100" aria-hidden="true"><path d="M50 88V17"/><path d="M50 40C28 36 25 21 29 12c15 2 22 12 21 28ZM50 55c22-4 25-19 21-28-15 2-22 12-21 28ZM50 70c-19-3-23-16-20-25 14 2 21 11 20 25ZM50 84c18-3 22-14 19-23-14 2-20 10-19 23Z"/></svg>',
    life: '<svg viewBox="0 0 100 100" aria-hidden="true"><path d="M21 64c0-18 15-31 33-31 17 0 29 11 29 25 0 14-12 25-31 25H33c-7 0-12-8-12-19Z"/><path d="M29 55c-11-8-17 0-17 10 0 8 8 13 17 8M72 44c10-13 21-4 16 7"/><circle cx="63" cy="53" r="2"/><path d="M66 65c-7 5-13 5-20 0M39 82v8M66 82v8"/></svg>',
    neutral: '<svg viewBox="0 0 100 100" aria-hidden="true"><circle cx="50" cy="50" r="34"/><path d="M50 29v42M29 50h42"/></svg>',
    // Torre de vigia desenhada (fallback sem a fonte JW Icons; o
    // glifo oficial é watchtower U+E890 em overlay.css).
    watchtower: '<svg viewBox="0 0 100 100" aria-hidden="true"><path d="M50 4v8M24 27 50 12l26 15H24Z"/><path d="M30 27v17h40V27M38 44l3 48h18l3-48M28 92h44"/><path d="M45 80V66a5 5 0 0 1 10 0v14"/></svg>'
};

function selectedPart(meeting, selectedId) {
    const parts = meeting?.program || [];
    return parts.find((part) => part.id === selectedId) || parts[0] || null;
}

function normalizePerformance(value) {
    return ["low", "normal", "full", "custom"].includes(value) ? value : "full";
}

function performanceOptionsFor(mode, settings = {}) {
    if (mode === "low") return { animations: "off", onlineFonts: false, fastUpdates: false };
    if (mode === "normal") return { animations: "reduced", onlineFonts: true, fastUpdates: false };
    if (mode === "full") return { animations: "full", onlineFonts: true, fastUpdates: true };
    const options = settings.performanceOptions || {};
    return {
        animations: ["off", "reduced", "full"].includes(options.animations) ? options.animations : "full",
        onlineFonts: options.onlineFonts !== false,
        fastUpdates: options.fastUpdates !== false
    };
}

const failedImageSources = new Map();
const IMAGE_FAILURE_TTL_MS = 30000;

function setImage(image, source) {
    const failedAt = failedImageSources.get(source);
    if (!source || (failedAt !== undefined && Date.now() - failedAt < IMAGE_FAILURE_TTL_MS)) {
        image.removeAttribute("src");
        return false;
    }
    if (image.getAttribute("src") !== source) image.setAttribute("src", source);
    return true;
}

function ensureExternalFonts(enabled) {
    const existing = document.querySelector("#jwRemoteFonts");
    if (enabled && !existing) {
        const stylesheet = document.createElement("link");
        stylesheet.id = "jwRemoteFonts";
        stylesheet.rel = "stylesheet";
        stylesheet.href = "/jw-remote.css";
        stylesheet.addEventListener("load", () => {
            // Fonte chegou depois do 1º fit (bloco 25): sem invalidar
            // a assinatura, o título ficava na fonte/tamanho do
            // fallback e mudava sozinho na 1ª exibição.
            mediaTitleFitSignature = "";
            requestLayoutFit();
        }, { once: true });
        document.head.append(stylesheet);
    }
    else if (!enabled && existing) {
        existing.remove();
    }
}

function setSectionIcon(section, part, meeting) {
    // Estudo de A Sentinela (fim de semana): ícone da torre
    // (watchtower U+E890), não o neutro. sectionKey segue "neutral"
    // p/ cor/contrato; só o ícone muda. Discurso público volta ao
    // ícone antigo (neutro) mesmo se editar a parte tiver criado um
    // objeto study vazio nela — identidade é id/seção/título do
    // estudo, nunca "tem study". Estudo bíblico do meio de semana
    // continua na seção "life" (ovelha).
    const isWatchtowerStudy = meeting?.type === "weekend"
        && (String(part?.id || "").endsWith("-study")
            || /sentinela|watchtower/i.test(`${part?.section || ""} ${part?.title || ""}`));
    const key = isWatchtowerStudy ? "watchtower"
        : fallbackIcons[section] ? section : "neutral";
    nodes.sectionIcon.dataset.section = key;
    nodes.iconFallback.innerHTML = fallbackIcons[key];
}

// fonts.load resolving only proves a face matched, not that the glyph
// exists in it: a partial/renamed JW Icons build resolved fine and left
// an empty (or tofu) box once the drawn fallback hid. Draw each glyph
// and compare its pixels with the .notdef rendering of an unassigned
// code point in the same stack; identical or blank means missing.
function glyphSignature(glyph) {
    const canvas = document.createElement("canvas");
    canvas.width = 160;
    canvas.height = 160;
    const context = canvas.getContext("2d", { willReadFrequently: true });
    if (!context) return null;
    context.font = '100px "JW Icons"';
    context.textBaseline = "middle";
    const advance = context.measureText(glyph).width;
    context.fillText(glyph, 8, 84);
    const pixels = context.getImageData(0, 0, canvas.width, canvas.height).data;
    let ink = 0;
    let hash = 0;
    let minX = canvas.width, maxX = -1, minY = canvas.height, maxY = -1;
    for (let y = 0; y < canvas.height; y += 1) {
        for (let x = 0; x < canvas.width; x += 1) {
            const alpha = pixels[(y * canvas.width + x) * 4 + 3];
            if (alpha > 24) {
                ink += 1;
                hash = ((hash * 31) + x * 7 + y * 13 + alpha) >>> 0;
                if (x < minX) minX = x;
                if (x > maxX) maxX = x;
                if (y < minY) minY = y;
                if (y > maxY) maxY = y;
            }
        }
    }
    return { advance, ink, hash, width: maxX - minX + 1, height: maxY - minY + 1 };
}

function officialGlyphsRender() {
    const tofu = glyphSignature("\u{10FFFF}");
    const unassignedPua = glyphSignature("\ue000");
    if (!tofu || !unassignedPua) return false;
    return ["\ue720", "\ue898", "\ue800", "\ue658", "\ue890"].every((glyph) => {
        const signature = glyphSignature(glyph);
        if (!signature || signature.advance <= 0 || signature.ink < 40) return false;
        const sameAs = (reference) => signature.hash === reference.hash
            && signature.ink === reference.ink
            && signature.width === reference.width
            && signature.height === reference.height;
        return !sameAs(tofu) && !sameAs(unassignedPua);
    });
}

function loadOfficialIcons() {
    if (!document.fonts?.load) return;
    // Every section glyph (incl. watchtower) must load AND render; a partial font would
    // leave one section blank now that the drawn fallback hides under
    // the glyph. Fallback stays until all five are proven on canvas.
    Promise.all(["\ue720", "\ue898", "\ue800", "\ue658", "\ue890"]
        .map((glyph) => document.fonts.load('44px "JW Icons"', glyph)))
        .then((results) => {
            const loaded = results.every((fonts) => fonts?.length > 0
                && fonts.some((font) => !font.status || font.status === "loaded"));
            document.body.classList.toggle("has-jw-icons", loaded && officialGlyphsRender());
        })
        .catch(() => document.body.classList.remove("has-jw-icons"));
}

function activeSpeakerIndices(display) {
    const rawIndices = display?.activeSpeakerIndices;
    const indices = rawIndices == null
        ? []
        : Array.isArray(rawIndices)
            ? rawIndices
            : rawIndices && typeof rawIndices === "object"
                ? Object.values(rawIndices)
                : [rawIndices];
    return [...new Set(indices.map(Number).filter((index) => index >= 0 && index < nodes.speakerCards.length))];
}

function modeSignature(display, meeting, part) {
    const videoUrl = display?.video?.url || "";
    if (display.mode === "part") return ["part", part?.id || "", part?.title || "", part?.detail || "", part?.sectionKey || "", part?.duration || "", part?.imagePath || "", part?.study?.title || "", part?.study?.imagePath || "", display.showTitle === false ? "notitle" : "", display.inlineQr ? display.resource?.url || "" : "", display.visualKey || "", videoUrl].join(":");
    if (display.mode === "timer") return ["timer", display.timer?.displayMode || "timer", videoUrl].join(":");
    if (display.mode === "qr") return ["qr", display.resource?.label || "", display.resource?.title || "", display.resource?.subtitle || "", display.resource?.url || "", display.resource?.caption || "", videoUrl].join(":");
    if (display.mode === "image") return ["image", display.image?.url || display.media?.url || "", display.title || "", videoUrl].join(":");
    if (display.mode === "yeartext") return ["yeartext", display.yearText || "", videoUrl].join(":");
    return ["cover", meeting?.dateRange || "", meeting?.bibleReading || "", meeting?.publication?.coverPath || "", meeting?.publication?.title || "", meeting?.theme || "", videoUrl].join(":");
}

function allScenes() {
    return [nodes.coverScene, nodes.yearTextScene, nodes.partScene, nodes.timerScene, nodes.qrScene, nodes.speakerScene, nodes.imageScene, document.querySelector("#videoScene")].filter(Boolean);
}

function clearSceneEntryClasses(includeExit = false) {
    // Speaker scene is not an editorial scene: cancelling it mid-entrance
    // raced the lower-third animation and could blank the card.
    for (const scene of allScenes().filter((item) => item !== nodes.speakerScene)) {
        scene.classList.remove("is-entering");
        if (includeExit) {
            window.PanelMotion?.cancel(scene);
            scene.classList.remove("is-exiting");
        }
    }
}

function sceneForMode(mode) {
    return mode === "part" ? nodes.partScene : mode === "timer" ? nodes.timerScene : mode === "qr" ? nodes.qrScene : mode === "image" ? nodes.imageScene : mode === "video" ? document.querySelector("#videoScene") : mode === "yeartext" ? nodes.yearTextScene : nodes.coverScene;
}

function animateScene(mode) {
    const scene = sceneForMode(mode);
    // Keep an outgoing editorial scene (is-exiting) alive for the crossfade.
    for (const other of allScenes()) if (other !== scene) other.classList.remove("is-entering");
    scene?.classList.remove("is-entering");
    if (!scene) return;
    scene.classList.remove("is-exiting");
    if (window.PanelMotion?.sceneEnter(scene, mode)) return;
    void scene.offsetWidth;
    scene.classList.add("is-entering");
    // Keep CSS fallback cleanup just beyond the scene duration
    // (cover/year-text crossfade is longer than a normal scene).
    const softScene = mode === "cover" || mode === "yeartext";
    const reduced = document.body?.dataset.motion === "reduced";
    const enterMs = softScene ? (reduced ? 470 : 820) : 520;
    window.setTimeout(() => scene.classList.remove("is-entering"), enterMs);
}

function animatePartChange() {
    const scene = nodes.partScene;
    if (window.PanelMotion?.partChange(scene)) return;
    scene.classList.remove("is-changing");
    void scene.offsetWidth;
    scene.classList.add("is-changing");
    window.setTimeout(() => scene.classList.remove("is-changing"), 520);
}

function hideNow() {
    sceneTransitionToken += 1;
    window.clearTimeout(hideTimer);
    clearSceneEntryClasses(true);
    nodes.speakerCards.forEach((card) => {
        const timer = speakerExitTimers.get(card);
        if (timer) window.clearTimeout(timer);
        speakerExitTimers.delete(card);
        // Active cards keep their CSS entrance state while hidden; it
        // settles to the natural visible frame. Cancelling here was one
        // of the paths that left an empty white box on re-show.
        if (card.dataset.active !== "true") {
            card.classList.remove("is-exiting", "is-entering", "is-updating", "is-visible");
        }
    });
    overlay.classList.remove("is-exiting");
    overlay.classList.add("is-hidden");
    isDisplayVisible = false;
}

function cancelSceneExitsExcept(activeScene) {
    for (const scene of allScenes()) {
        if (scene === activeScene || scene === nodes.speakerScene) continue;
        window.PanelMotion?.cancel(scene);
        scene.classList.remove("is-exiting");
    }
}

const EDITORIAL_MODES = new Set(["cover", "yeartext", "part", "timer", "qr"]);
function exitScene(scene, animationLevel) {
    if (!scene || animationLevel === "off") return 0;
    scene.classList.remove("is-entering");
    scene.classList.add("is-exiting");
    const motionDuration = window.PanelMotion?.sceneExit(scene) || 0;
    // CSS fallback duration is the shared exit token (quick when reduced), never a guess.
    const softScene = scene.classList.contains("cover-scene") || scene.classList.contains("yeartext-scene");
    const duration = motionDuration
        || (softScene ? (animationLevel === "reduced" ? 418 : 760)
            : animationLevel === "reduced" ? 150 : 300);
    window.setTimeout(() => scene.classList.remove("is-exiting"), duration + 24);
    return duration;
}

function setPresentationVisibility(visible, mode, signature, animationLevel, hasSpeakers) {
    const transitionToken = ++sceneTransitionToken;
    if (!visible) {
        const outgoingScene = sceneForMode(activeMode || mode);
        overlay.dataset.contentVisible = "false";
        if (!isDisplayVisible) {
            if (hasSpeakers) overlay.classList.remove("is-hidden", "is-exiting");
            else hideNow();
            return;
        }
        const immediateMediaExit = activeMode === "image" || activeMode === "video" || mode === "image" || mode === "video";
        if (animationLevel !== "off" && !immediateMediaExit) {
            overlay.classList.remove("is-hidden");
            const duration = exitScene(outgoingScene, animationLevel);
            window.clearTimeout(hideTimer);
            hideTimer = window.setTimeout(() => {
                if (sceneTransitionToken !== transitionToken) return;
                if (!hasSpeakers) hideNow();
            }, duration);
        }
        else if (!hasSpeakers) hideNow();
        else overlay.classList.remove("is-hidden", "is-exiting");
        isDisplayVisible = false;
        return;
    }

    const wasExiting = overlay.classList.contains("is-exiting");
    const previousMode = activeMode;
    const previousScene = sceneForMode(previousMode);
    const wasVisible = isDisplayVisible;
    window.clearTimeout(hideTimer);
    overlay.dataset.mode = mode;
    overlay.dataset.contentVisible = "true";
    overlay.classList.remove("is-hidden", "is-exiting");
    const hasChanged = !isDisplayVisible || wasExiting || activeMode !== mode || activeSignature !== signature;
    isDisplayVisible = true;
    activeMode = mode;
    activeSignature = signature;
    if (hasChanged && animationLevel !== "off") {
        if (wasVisible && previousMode === "part" && mode === "part") {
            // Same scene, new part: dip instead of re-entering the whole scene.
            animatePartChange();
        }
        else {
            // Crossfade: the old editorial scene exits under the new
            // one (including under incoming media, which fades in
            // without ever gating playback).
            if (wasVisible && previousMode !== mode && EDITORIAL_MODES.has(previousMode)) {
                exitScene(previousScene, animationLevel);
            }
            else cancelSceneExitsExcept(sceneForMode(mode));
            animateScene(mode);
        }
    }
}

function overflows(element) {
    return element.scrollHeight > element.clientHeight + 2;
}

function getOverlayScale() {
    const scale = Number.parseFloat(getComputedStyle(document.body).getPropertyValue("--type-scale"));
    return Number.isFinite(scale) && scale > 0 ? scale : 1;
}

// Portrait has height to spare: the width-based type scale leaves part/
// QR/timer text at landscape-proportional size in a tall frame, so fit
// functions boost it and their overflow guards shrink back if needed.
function portraitBoost() {
    return window.innerHeight > window.innerWidth ? 1.45 : 1;
}

function getUserScale() {
    const scale = Number.parseFloat(getComputedStyle(document.body).getPropertyValue("--user-type-scale"));
    return Number.isFinite(scale) && scale > 0 ? scale : 1.15;
}

// Capa/texto do ano: escala própria menor (bloco 19), não a geral.
function getCoverScale() {
    const scale = Number.parseFloat(getComputedStyle(document.body).getPropertyValue("--cover-type-scale"));
    return Number.isFinite(scale) && scale > 0 ? scale : 0.94;
}

// Titles keep priority when a scene must shrink to fit: their slack
// counts half, so descriptions/labels step down first.
function shrinkWeight([element, value, minimum]) {
    const isTitle = element === nodes.partTitle || element === nodes.studyTitle
        || element === nodes.coverDate;
    return (value - minimum) * (isTitle ? 0.5 : 1);
}

function fitPartText() {
    if (overlay.classList.contains("is-hidden") || overlay.dataset.mode !== "part") return;
    const hasImage = nodes.partLayout.dataset.hasImage === "true";
    const isStudy = nodes.partLayout.dataset.study === "true";
    const scale = getOverlayScale() * portraitBoost();
    const sizes = isStudy
        ? [
            [nodes.partTitle, (hasImage ? 64 : 72) * scale, 38 * scale],
            [nodes.studyBook, 38 * scale, 28 * scale],
            [nodes.studyContext, 42 * scale, 30 * scale],
            [nodes.studyTitle, (hasImage ? 54 : 60) * scale, 34 * scale],
            [nodes.partDuration, 38 * scale, 28 * scale],
            [nodes.partDetail, 40 * scale, 30 * scale]
        ]
        : [
            [nodes.partTitle, (hasImage ? 80 : 86) * scale, 34 * scale],
            [nodes.partDetail, (hasImage ? 44 : 48) * scale, 32 * scale]
        ];
    sizes.forEach(([element, value]) => {
        element.style.fontSize = value + "px";
    });
    let guard = 0;
    while (overflows(nodes.partCopy) && guard < 160) {
        const adjustable = sizes
            .filter(([element, value, minimum]) => element.textContent.trim() && value > minimum)
            .sort((a, b) => shrinkWeight(b) - shrinkWeight(a));
        if (!adjustable.length) break;
        const target = adjustable[0];
        target[1] -= scale;
        target[0].style.fontSize = target[1] + "px";
        guard += 1;
    }
}

function fitSpeakerText() {
    if (overlay.classList.contains("is-hidden") || overlay.dataset.hasSpeakers !== "true") return;
    for (const card of nodes.speakerCards.filter((item) => item.classList.contains("is-visible"))) {
        const name = card.querySelector(".speaker-name");
        const description = card.querySelector(".speaker-description");
        name.style.removeProperty("font-size");
        description?.style.removeProperty("font-size");
        description?.style.removeProperty("-webkit-line-clamp");
        card.style.removeProperty("max-height");
        const scale = getOverlayScale();
        // Start from the CSS size for this count/layout (TV hierarchy);
        // only shrink when the card would clip. The old fixed 48px
        // overrode grid/count sizes and cut letters at small viewports.
        let size = Number.parseFloat(getComputedStyle(name).fontSize) || 48 * scale;
        name.style.fontSize = size + "px";
        while (size > 40 * scale
            && (name.scrollWidth > name.clientWidth + 1
                || card.scrollHeight > card.clientHeight + 1)) {
            size -= Math.max(0.5, scale * 0.5);
            name.style.fontSize = size + "px";
        }
        if (name.scrollWidth > name.clientWidth + 1
            || card.scrollHeight > card.clientHeight + 1) {
            // At the legibility floor: grow instead of shrinking into
            // unreadable type (TV 50-70" at 10-20 m).
            card.style.maxHeight = "86dvh";
        }
        if (description?.textContent.trim()) {
            let descSize = Number.parseFloat(getComputedStyle(description).fontSize) || 22 * scale;
            description.style.fontSize = descSize + "px";
            while (descSize > 28 * scale
                && (description.scrollHeight > description.clientHeight + 1
                    || card.scrollHeight > card.clientHeight + 1)) {
                descSize -= Math.max(0.5, scale * 0.5);
                description.style.fontSize = descSize + "px";
            }
            // Still clamped at the floor (long description, count 3-4,
            // half-height source): unclamp and let the card grow rather
            // than cut letters, same escape as the media title.
            if (description.scrollHeight > description.clientHeight + 1
                || card.scrollHeight > card.clientHeight + 1) {
                description.style.setProperty("-webkit-line-clamp", "none");
                card.style.maxHeight = "86dvh";
            }
        }
        // Rule width is fitRuleWidths' job (never past either text).
    }
}
function coverTextScale() {
    // Landscape vive no canvas fixo 1920x1080 escalado por transform,
    // então só a escala do usuário vale; portrait empilha no tamanho
    // real do viewport, e o tipo segue a largura contra a referência
    // de 1080 — por isso o override de escala daqui (guardado por
    // root no renderer: render/ResizeObserver reusam, nunca voltam
    // p/ a escala cheia por cima do fit portrait).
    return getCoverScale()
        * (window.innerHeight > window.innerWidth ? Math.min(1, window.innerWidth / 1080) : 1);
}
function fitCoverText() {
    if (overlay.classList.contains("is-hidden") || overlay.dataset.mode !== "cover") return;
    // Fit compartilhado com o preview do painel (cover-renderer.js):
    // Sentinela encolhe só a citação; meio de semana, uniforme.
    window.MeetingCoverRenderer?.fitText(nodes.coverScene, coverTextScale());
}
function fitQrText() {
    if (overlay.classList.contains("is-hidden") || overlay.dataset.mode !== "qr") return;
    const layout = nodes.qrScene.querySelector(".qr-layout");
    const scale = getOverlayScale() * portraitBoost();
    const targets = [
        [nodes.qrTitle, 92 * scale, 34 * scale],
        [nodes.qrSubtitle, 36 * scale, 19 * scale]
    ];
    targets.forEach(([element, size]) => { if (element) element.style.fontSize = `${size}px`; });
    let guard = 0;
    while (layout && layout.scrollHeight > window.innerHeight * 0.88 && guard++ < 120) {
        const target = targets.filter(([element, size, min]) => element?.textContent.trim() && size > min)
            .sort((a, b) => (b[1] - b[2]) - (a[1] - a[2]))[0];
        if (!target) break;
        target[1] -= scale;
        target[0].style.fontSize = `${target[1]}px`;
    }
}

function fitTimerText() {
    if (overlay.classList.contains("is-hidden") || overlay.dataset.mode !== "timer") return;
    const display = nodes.timerSceneDisplay;
    const layout = nodes.timerScene.querySelector(".timer-layout");
    if (!display || !layout) return;
    const scale = getOverlayScale() * portraitBoost();
    let size = 310 * scale;
    display.style.fontSize = `${size}px`;
    let guard = 0;
    while (display.scrollWidth > layout.clientWidth && size > 72 * scale && guard++ < 160) {
        size -= 2 * scale;
        display.style.fontSize = `${size}px`;
    }
}

// Section heading: one line when it fits at a readable size (shrinking
// the type, never cutting letters); otherwise it wraps to two lines and
// the rule stays centered on the whole block. The old fixed size with
// line-clamp 2 cut long section names in portrait/half-screen sources.
function fitSectionHeading() {
    if (overlay.classList.contains("is-hidden") || overlay.dataset.mode !== "part") return;
    const heading = nodes.partScene.querySelector(".section-heading");
    const text = nodes.partSection;
    if (!heading || !text?.textContent.trim()) return;
    text.style.removeProperty("font-size");
    text.style.removeProperty("white-space");
    text.style.removeProperty("max-width");
    const base = Number.parseFloat(getComputedStyle(text).fontSize) || 46;
    const icon = heading.querySelector(".section-icon");
    const gap = Number.parseFloat(getComputedStyle(heading).columnGap) || 16;
    // Keep a visible rule beside the text: reserve its minimum plus gaps.
    const available = heading.clientWidth - (icon?.offsetWidth || 0) - gap * 2
        - Math.max(56, window.innerWidth * 0.045);
    if (available <= 0) return;
    text.style.whiteSpace = "nowrap";
    text.style.maxWidth = "none";
    text.style.fontSize = `${base}px`;
    const natural = text.scrollWidth;
    const oneLine = natural > 0 ? base * available / natural : base;
    if (oneLine >= base * 0.58) {
        text.style.fontSize = `${Math.min(base, oneLine)}px`;
        heading.classList.remove("is-wrapped");
        return;
    }
    // Too long for one readable line: wrap, shrinking only until the
    // two-line clamp stops cutting (scrollHeight beyond the clamp).
    text.style.removeProperty("white-space");
    text.style.removeProperty("max-width");
    let size = base;
    text.style.fontSize = `${size}px`;
    let guard = 0;
    while (text.scrollHeight > text.clientHeight + 2 && size > base * 0.5 && guard++ < 80) {
        size -= Math.max(0.5, base * 0.02);
        text.style.fontSize = `${size}px`;
    }
    heading.classList.add("is-wrapped");
}

// Media title: comprimento como antes (segue o texto/grade até a
// margem direita); metade da tela é só o teto de ALTURA — texto
// longo encolhe p/ caber nele, nunca corta letra nem vira parede.
let mediaTitleFitSignature = "";
document.fonts?.addEventListener?.("loadingdone", () => {
    mediaTitleFitSignature = "";
    requestLayoutFit();
});
function fitMediaTitleText() {
    const card = nodes.mediaTitleLowerThird;
    if (!card || card.hidden) return;
    const label = nodes.mediaTitleSection;
    const title = nodes.mediaImageTitle;
    // Estável: mesmo texto/viewport/escala escolhida = mesmo tamanho.
    // Sem isto cada tick de estado resetava p/ o tamanho CSS grande
    // e o fit encolhia de novo — título nascia grande e diminuía.
    const signature = [label?.textContent || "", title?.textContent || "",
        window.innerWidth, window.innerHeight, getUserScale(),
        document.body.dataset.outputResolution || "",
        document.body.dataset.onlineFonts || "",
        getComputedStyle(document.body).getPropertyValue("--resolution-scale"),
        document.fonts?.status || "",
        card.dataset.widthLayout || "", card.dataset.section || ""].join("|");
    if (signature === mediaTitleFitSignature && card.clientWidth > 0) return;
    mediaTitleFitSignature = signature;
    for (const element of [label, title]) {
        element?.style.removeProperty("font-size");
        element?.style.removeProperty("white-space");
        element?.style.removeProperty("-webkit-line-clamp");
    }
    card.style.removeProperty("max-height");
    if (label?.textContent.trim()) {
        const base = Number.parseFloat(getComputedStyle(label).fontSize) || 36;
        const floor = Math.max(11, base * 0.42);
        let size = base;
        label.style.whiteSpace = "nowrap";
        label.style.fontSize = `${size}px`;
        let guard = 0;
        while (label.scrollWidth > label.clientWidth + 1 && size > floor && guard++ < 90) {
            size -= Math.max(0.5, base * 0.02);
            label.style.fontSize = `${size}px`;
        }
        if (label.scrollWidth > label.clientWidth + 1) label.style.whiteSpace = "normal";
    }
    if (title?.textContent.trim()) {
        const base = Number.parseFloat(getComputedStyle(title).fontSize) || 44;
        // Encolhe até caber no teto de altura (50dvh no CSS). Piso
        // ~metade da fonte cheia mantém leitura em TV; rótulo
        // acompanha p/ baixo p/ hierarquia título > rótulo.
        const floor = Math.min(base, Math.max(12, base * 0.32));
        let size = base;
        title.style.fontSize = `${size}px`;
        const titleLines = () => {
            const lineHeight = Number.parseFloat(getComputedStyle(title).lineHeight) || size * 1.14;
            return Math.round(title.scrollHeight / lineHeight);
        };
        let guard = 0;
        while ((titleLines() > 5
            || title.scrollHeight > title.clientHeight + 2
            || card.scrollHeight > card.clientHeight + 2) && size > floor && guard++ < 110) {
            size -= Math.max(0.5, base * 0.02);
            title.style.fontSize = `${size}px`;
        }
        if (label?.textContent.trim()) {
            const labelSize = Number.parseFloat(getComputedStyle(label).fontSize) || 0;
            const labelTarget = Math.max(10, size / 1.35);
            if (labelSize > labelTarget) label.style.fontSize = `${labelTarget}px`;
        }
        // Sem fallback p/ parede: teto de altura vale sempre; no
        // piso extremo a fonte já encolheu p/ caber nele.
    }
}

// Rule width follows the text above/below it (workbook-cover grammar:
// short gold rule under the title, longer when the text is long).
function textLineWidth(element) {
    if (!element || !element.textContent.trim()) return 0;
    const range = document.createRange();
    range.selectNodeContents(element);
    let width = 0;
    for (const rect of range.getClientRects()) width = Math.max(width, rect.width);
    return width;
}
const ruleFitCache = new WeakMap();
const ruleMeasureCache = new WeakMap();
function ruleSignature(rule, above, below, commonTarget) {
    const scene = rule.closest("[data-count],[data-width-layout]");
    // Height and the fitted font sizes belong here too: a half-height or
    // portrait source, or a fit pass that shrank the type, changes the
    // text widths without changing text/container/scale — the cached
    // width then overshot the shorter line.
    const fontOf = (element) => element ? getComputedStyle(element).fontSize : "";
    return [above?.textContent || "", below?.textContent || "",
        rule.parentElement?.clientWidth || 0, rule.parentElement?.clientHeight || 0,
        fontOf(above), fontOf(below), above?.clientHeight || 0, below?.clientHeight || 0,
        document.body.dataset.overlayScale || "", document.body.dataset.outputResolution || "",
        window.innerWidth, window.innerHeight, scene?.dataset.count || "",
        scene?.dataset.widthLayout || "", scene?.dataset.longName || "",
        rule.closest(".media-title-lower-third")?.dataset.widthLayout || "",
        Math.round(commonTarget || 0)].join("|");
}
function measureRule(rule, above, below, min, maxRatio, maxPx, factor) {
    const signature = ruleSignature(rule, above, below, 0);
    const cached = ruleMeasureCache.get(rule);
    if (cached?.signature === signature) return cached.measured;
    const container = rule.parentElement?.clientWidth || 0;
    if (!container) return null;
    const widths = [textLineWidth(above), textLineWidth(below)].filter((value) => value > 0);
    if (!widths.length) return null;
    // Workbook proportion, hard rule from Andrey: the rule never passes
    // the text above NOR the text below it — it stays between them,
    // proportional to the shorter line.
    const shortest = Math.min(...widths);
    const ceiling = Math.min(container * maxRatio, maxPx || container, shortest);
    const desired = Math.min(ceiling, Math.max(Math.min(min, shortest), shortest * factor));
    const measured = { desired, ceiling };
    ruleMeasureCache.set(rule, { signature, measured });
    return measured;
}
function fitRule(rule, above, below, min, maxRatio, maxPx, factor = 0.42, commonTarget = 0) {
    if (!rule) return;
    const signature = ruleSignature(rule, above, below, commonTarget);
    if (ruleFitCache.get(rule) === signature) return;
    const measured = measureRule(rule, above, below, min, maxRatio, maxPx, factor);
    if (!measured) return;
    ruleFitCache.set(rule, signature);
    // Two lowers share a visual minimum: both rise toward the larger
    // desired width, each still capped by its own shorter text line.
    const width = Math.round(Math.min(measured.ceiling,
        Math.max(measured.desired, commonTarget || 0)));
    const current = Number.parseFloat(rule.style.getPropertyValue("--rule-width")) || 0;
    if (Math.abs(width - current) > 2) rule.style.setProperty("--rule-width", `${width}px`);
}
function fitRuleWidths() {
    const scale = Number.parseFloat(getComputedStyle(document.body).getPropertyValue("--resolution-scale")) || 1;
    const visibleCards = nodes.speakerCards.filter((card) => card.classList.contains("is-visible"));
    const speakerRules = visibleCards.map((card) => ({
        rule: card.querySelector(".speaker-rule"),
        name: card.querySelector(".speaker-name"),
        description: card.querySelector(".speaker-description")
    }));
    // Common visual minimum across the lowers on air (see fitRule).
    const commonTarget = speakerRules.length > 1
        ? Math.max(0, ...speakerRules.map(({ rule, name, description }) =>
            measureRule(rule, name, description, 74 * scale, 0.55, 720 * scale, 0.62)?.desired || 0))
        : 0;
    for (const { rule, name, description } of speakerRules) {
        fitRule(rule, name, description, 74 * scale, 0.55, 720 * scale, 0.62, commonTarget);
    }
    fitRule(nodes.mediaTitleLowerThird?.querySelector(".media-title-rule"),
        nodes.mediaTitleSection, nodes.mediaImageTitle, 90 * scale, 0.55, 720 * scale,
        0.62);
    // Cover rule keeps the printed proportion (206px on the 1920 canvas
    // = 10.73% of the frame, left margin respected) instead of following
    // the text; portrait frames get the same share of their real width.
    // Part heading rule stretches to near the right margin (flex).
    const coverRule = nodes.coverScene.querySelector(".cover-rule");
    const coverFrame = nodes.coverScene.querySelector(".cover-output-frame");
    if (coverRule && coverFrame?.clientWidth) {
        if (window.innerHeight <= window.innerWidth) {
            // Landscape: fixed 1920 canvas scaled by transform — the CSS
            // 206px already is the printed proportion at any source size.
            coverRule.style.removeProperty("width");
        } else {
            // Portrait stacks at real viewport size: same 10.73% share.
            const copy = nodes.coverScene.querySelector(".cover-copy");
            const width = Math.round(Math.min(206,
                Math.max(64, coverFrame.clientWidth * 0.1073),
                (copy?.clientWidth || Infinity) * 0.42));
            const current = Number.parseFloat(coverRule.style.width) || 0;
            if (Math.abs(width - current) > 2) coverRule.style.width = `${width}px`;
        }
    }
    nodes.partScene.querySelector(".section-heading-rule")?.style.removeProperty("--rule-width");
    fitRule(nodes.qrRule, nodes.qrTitle, nodes.qrSubtitle, 120 * scale, 0.55, 420 * scale);
    fitRule(nodes.timerScene.querySelector(".timer-scene-rule"), nodes.timerSceneLabel,
        nodes.timerSceneCaption, 175 * scale, 0.5, 420 * scale);
}

function requestLayoutFit() {
    window.cancelAnimationFrame(layoutFrame);
    layoutFrame = window.requestAnimationFrame(() => {
        fitCoverText();
        fitPartText();
        fitSectionHeading();
        fitSpeakerText();
        fitMediaTitleText();
        fitQrText();
        fitTimerText();
        fitRuleWidths();
    });
}

function formatTimer(seconds) {
    const safe = Math.max(0, Math.floor(Number(seconds) || 0));
    const hours = Math.floor(safe / 3600);
    const minutes = Math.floor((safe % 3600) / 60);
    const remainder = safe % 60;
    if (hours) return `${hours}:${String(minutes).padStart(2, "0")}:${String(remainder).padStart(2, "0")}`;
    return `${minutes}:${String(remainder).padStart(2, "0")}`;
}

// Precise server base when exposed (elapsedMillis, additive); the
// integer elapsedSeconds floor left overlay/remote up to ~1 s behind.
function serverElapsedSeconds(timer) {
    const ms = Number(timer?.elapsedMillis);
    return Number.isFinite(ms) ? ms / 1000 : Number(timer?.elapsedSeconds) || 0;
}

function currentTimerValue(timer) {
    if (!timer || timer.displayMode === "clock") {
        return new Intl.DateTimeFormat(interfaceLocale(), { hour: "2-digit", minute: "2-digit", second: "2-digit" }).format(new Date());
    }
    if (timer.status === "running" && timer.startedAt) {
        // Anchor on performance.now() (monotonic): a PC clock step
        // (NTP/manual) must not jump the on-air timer. Base comes from
        // the server's own elapsed (ms-precise); re-anchor on disagreement.
        // Overlay and server share this PC: startedAt gives the exact
        // elapsed without receipt latency; trust it only near the
        // server sample (clock-step guard). May be negative (+adjust).
        const sampled = serverElapsedSeconds(timer);
        const wall = (Date.now() - Date.parse(timer.startedAt)) / 1000;
        const serverElapsed = Number.isFinite(wall) && Math.abs(wall - sampled) <= 2 ? wall : sampled;
        // No per-second revision from the server (NET-02): between
        // events the sample is frozen while the anchor counts. Snap
        // forward on a fresher sample, never backward on a stale one.
        const predicted = timerAnchor && timerAnchor.key === timer.startedAt
            ? timerAnchor.base + (performance.now() - timerAnchor.at) / 1000 : null;
        if (predicted === null || serverElapsed - predicted > 0.04) {
            timerAnchor = { key: timer.startedAt, base: serverElapsed, at: performance.now() };
        }
        const elapsed = Math.floor(timerAnchor.base + (performance.now() - timerAnchor.at) / 1000);
        if (timer.displayMode === "stopwatch") return formatTimer(elapsed);
        // Negative elapsed (+adjust early) means remaining > duration,
        // matching the server's remainingSeconds; formatTimer floors at 0.
        return formatTimer(Number(timer.durationSeconds || 0) - elapsed);
    }
    return formatTimer(timer.displayMode === "stopwatch" ? timer.elapsedSeconds : timer.remainingSeconds);
}

function setTextIfChanged(node, text) {
    if (node && node.textContent !== text) node.textContent = text;
}

function renderTimerScene(timer, meetingType = currentState?.meeting?.type) {
    const mode = timer?.displayMode || "timer";
    setTextIfChanged(nodes.timerSceneLabel, mode === "stopwatch" ? uiText("stopwatch", "STOPWATCH") : mode === "clock" ? uiText("currentTime", "CURRENT TIME") : uiText("timer", "TIMER"));
    setTextIfChanged(nodes.timerSceneDisplay, currentTimerValue(timer));
    setTextIfChanged(nodes.timerSceneCaption, mode === "clock"
        ? uiText("localTime", "Local time")
        : meetingType === "weekend" ? uiText("weekendMeeting", "Weekend Meeting") : uiText("midweekMeeting", "Midweek Meeting"));
}

// Delay to just after the next displayed-second flip (elapsed boundary
// while running, wall boundary in clock mode): panel and overlay flip
// together instead of each on its own 1 s interval phase.
function nextTimerTickDelay(timer, nowMs = Date.now()) {
    if (!timer || timer.displayMode === "clock") return 1005 - (nowMs % 1000);
    if (timer.status === "running" && timer.startedAt) {
        const elapsed = timerAnchor && timerAnchor.key === timer.startedAt
            ? timerAnchor.base + (performance.now() - timerAnchor.at) / 1000
            : serverElapsedSeconds(timer);
        const frac = elapsed % 1;
        return Math.max(30, Math.min(1050, (1 - (frac < 0 ? frac + 1 : frac)) * 1000 + 5));
    }
    return 250;
}

let qrSceneSignature = "";
function renderQrScene(resource = {}) {
    // Rebuilding the QR SVG on every state revision (the timer bumps it
    // each second) is wasted work when nothing QR-shaped changed.
    const signature = JSON.stringify([resource.label || "", resource.title || "",
        resource.subtitle || "", resource.url || "", resource.caption || "",
        interfaceLocale()]);
    if (signature === qrSceneSignature) return;
    qrSceneSignature = signature;
    nodes.qrLabel.textContent = resource.label || uiText("materialForReading", "Material for reading");
    nodes.qrTitle.textContent = resource.title || uiText("materialForReading", "Material for reading");
    nodes.qrSubtitle.textContent = resource.subtitle || "";
    nodes.qrCaption.textContent = resource.caption || uiText("readOnSite", "Read on site");
    nodes.qrRule.hidden = !nodes.qrSubtitle.textContent;
    nodes.qrCode.replaceChildren();
    if (!resource.url || typeof window.qrcode !== "function") return;
    const code = window.qrcode(0, "M");
    code.addData(resource.url);
    code.make();
    nodes.qrCode.innerHTML = code.createSvgTag(9, 0);
    nodes.qrCode.querySelector("svg")?.setAttribute("aria-label", `${uiText("qrCodeFor", "QR code for")} ${resource.title || uiText("openMaterial", "open the material")}`);
    requestAnimationFrame(() => {
        if (!nodes.qrRule.hidden) {
            const range = document.createRange();
            range.selectNodeContents(nodes.qrSubtitle);
            const firstLine = range.getClientRects()[0];
            // Keep the short apostila divider independent from the subtitle length.
            nodes.qrRule.style.width = firstLine ? `${Math.min(240, Math.max(100, firstLine.width * 0.46))}px` : "";
        } else {
            nodes.qrRule.style.width = "";
        }
    });
}

function renderPartInlineQr(resource = {}, visible = false, hasImage = false) {
    nodes.partInlineQr.hidden = !visible;
    nodes.partImage.hidden = !hasImage;
    if (visible && nodes.partInlineQrCode.dataset.qrUrl === (resource.url || "")) {
        nodes.partInlineQrCaption.textContent = resource.caption || uiText("readOnSite", "Read on site");
        return;
    }
    nodes.partInlineQrCode.dataset.qrUrl = visible ? (resource.url || "") : "";
    nodes.partInlineQrCode.replaceChildren();
    if (!visible || !resource.url || typeof window.qrcode !== "function") return;
    const code = window.qrcode(0, "M");
    code.addData(resource.url);
    code.make();
    nodes.partInlineQrCode.innerHTML = code.createSvgTag(8, 0);
    nodes.partInlineQrCode.querySelector("svg")?.setAttribute("aria-label", `${uiText("qrCodeFor", "QR code for")} ${resource.title || uiText("openMaterial", "open the material")}`);
    nodes.partInlineQrCaption.textContent = resource.caption || uiText("readOnSite", "Read on site");
}

function syncSpeakerSceneVisibility() {
    const visibleCards = nodes.speakerCards.filter((card) => card.classList.contains("is-visible") || card.classList.contains("is-exiting"));
    overlay.dataset.hasSpeakers = String(visibleCards.length > 0);
    nodes.speakerScene.dataset.count = String(visibleCards.length);
    if (!visibleCards.length && !isDisplayVisible && overlay.dataset.contentVisible === "false") hideNow();
}

// Adaptive lower layout: continuing cards FLIP from their previous
// rect when count/layout/font-size/content changes (add/remove a
// lower, switch division or overlay scale) instead of jumping.
const speakerLayoutRects = new WeakMap();
let speakerLayoutFrame = null;
function animateSpeakerLayout(continuing) {
    if (speakerLayoutFrame) window.cancelAnimationFrame(speakerLayoutFrame);
    speakerLayoutFrame = window.requestAnimationFrame(() => {
        speakerLayoutFrame = null;
        for (const card of nodes.speakerCards) {
            if (card.dataset.active !== "true" || !card.classList.contains("is-visible")) {
                speakerLayoutRects.delete(card);
                continue;
            }
            const rect = card.getBoundingClientRect();
            const previous = speakerLayoutRects.get(card);
            speakerLayoutRects.set(card, rect);
            if (!previous || !continuing.has(card)
                || card.classList.contains("is-entering") || card.classList.contains("is-exiting")
                || document.body?.dataset.motion === "off") continue;
            const dx = (previous.left + previous.width / 2) - (rect.left + rect.width / 2);
            const dy = (previous.top + previous.height / 2) - (rect.top + rect.height / 2);
            window.PanelMotion?.layoutShift(card, {
                x: dx, y: dy,
                scaleX: rect.width ? previous.width / rect.width : 1,
                scaleY: rect.height ? previous.height / rect.height : 1
            }, { duration: 0.38 });
        }
    });
}

function finishSpeakerExit(card, token) {
    if (card.dataset.exitToken !== String(token) || card.dataset.active === "true") return;
    speakerExitTimers.delete(card);
    card.classList.remove("is-exiting", "is-visible", "is-entering", "is-updating");
    window.PanelMotion?.cancel(card);
    syncSpeakerSceneVisibility();
    // Remaining cards reflow into the freed division: animate it.
    animateSpeakerLayout(new Set(nodes.speakerCards.filter((item) => item.dataset.active === "true")));
}

function exitSpeakerCard(card, animationLevel) {
    const token = Number(card.dataset.exitToken || 0) + 1;
    card.dataset.exitToken = String(token);
    const timer = speakerExitTimers.get(card);
    if (timer) window.clearTimeout(timer);
    card.classList.remove("is-entering", "is-updating");
    card.classList.add("is-visible", "is-exiting");
    const disabled = animationLevel === "off"
        || document.body?.dataset.motion === "off";
    // CSS-owned exit (is-exiting keyframes in overlay.css).
    const duration = disabled ? 0
        : document.body?.dataset.motion === "reduced" ? 150 : 380;
    if (!duration) {
        finishSpeakerExit(card, token);
        return;
    }
    speakerExitTimers.set(card, window.setTimeout(() => finishSpeakerExit(card, token), duration + 24));
}

function renderSpeakers(display, settings, animationLevel) {
    const speakers = display.speakers || [];
    const active = activeSpeakerIndices(display);
    const layout = settings?.lowerThirdLayout === "manual" ? "manual" : "split";
    nodes.speakerScene.dataset.layout = layout;
    nodes.speakerScene.dataset.longName = settings?.lowerThirdLongName === "grow" ? "grow" : "shrink";
    // Width mode for every division (1-4 lower thirds + media title):
    // content = text width; grid = fill the whole division. The setting
    // key keeps its original name so saved profiles keep working.
    nodes.speakerScene.dataset.widthLayout = settings?.lowerThirdTwoLayout === "grid" ? "grid" : "content";
    const continuing = new Set();
    nodes.speakerCards.forEach((card, index) => {
        const speaker = speakers[index] || (index === 0 ? display.speaker : {}) || {};
        const isActive = active.includes(index);
        const wasActive = card.dataset.active === "true";
        const wasExiting = card.classList.contains("is-exiting");
        if (isActive && wasActive && !wasExiting) continuing.add(card);
        if (isActive) {
            const timer = speakerExitTimers.get(card);
            if (timer) window.clearTimeout(timer);
            speakerExitTimers.delete(card);
            // CSS-owned entrance: removing is-exiting is the cancel.
            // No Motion frames exist on speaker cards to commit blank.
            card.classList.remove("is-exiting");
            card.classList.add("is-visible");
        }
        else if (wasActive && !wasExiting) exitSpeakerCard(card, animationLevel);
        else if (!wasExiting) card.classList.remove("is-visible", "is-exiting");
        card.dataset.active = String(isActive);
        card.dataset.position = settings?.speakerPositions?.[index] || "center";
        card.style.order = String(index);
        if (layout === "manual") {
            const lane = nodes.speakerLanes.find((item) => item.dataset.position === card.dataset.position);
            if (lane && card.parentElement !== lane) lane.append(card);
        }
        const signature = JSON.stringify([speaker.name || "", speaker.description || "", speaker.showDescription !== false]);
        const contentChanged = card.dataset.signature && card.dataset.signature !== signature;
        if (isActive || !wasActive) {
            card.dataset.signature = signature;
            card.querySelector(".speaker-name").textContent = speaker.name || "";
            const description = speaker.showDescription === false ? "" : (speaker.description || "");
            card.dataset.hasDescription = String(Boolean(description));
            card.querySelector(".speaker-description").textContent = description;
        }
        if (isActive && !wasActive) card.dataset.enteredAt = String(Date.now());
        if (isActive && !wasActive && animationLevel !== "off") {
            if (!window.PanelMotion?.speakerEnter(card)) {
                const enterToken = Number(card.dataset.enterToken || 0) + 1;
                card.dataset.enterToken = String(enterToken);
                card.classList.remove("is-entering");
                void card.offsetWidth;
                card.classList.add("is-entering");
                // Build total is 380ms, same fast speed as the exit;
                // removing the class earlier popped the full white
                // card in at once. The token keeps a stale timer
                // from cutting a re-entry.
                window.setTimeout(() => {
                    if (card.dataset.enterToken === String(enterToken)) card.classList.remove("is-entering");
                }, 420);
            }
        }
        // No update dip right after entering: a signature change in the
        // first syncs read as a blink at the end of the entrance.
        else if (isActive && wasActive && contentChanged && animationLevel !== "off"
            && Date.now() - Number(card.dataset.enteredAt || 0) > 400) {
            if (!window.PanelMotion?.speakerUpdate(card)) {
                card.classList.remove("is-updating");
                void card.offsetWidth;
                card.classList.add("is-updating");
                window.setTimeout(() => card.classList.remove("is-updating"), 300);
            }
        }
    });
    syncSpeakerSceneVisibility();
    animateSpeakerLayout(continuing);
    return nodes.speakerCards.some((card) => card.classList.contains("is-visible") || card.classList.contains("is-exiting"));
}

function applyAutoResolution() {
    // Design canvas is 1920x1080. Scale by the limiting dimension so 720p
    // shrinks, 4K/ultrawide grow and portrait stays proportional. The
    // output preset's legibility tweak only applies when the viewport is
    // not already that resolution: a 1280x720 viewport with the 720p
    // preset is already scaled by the viewport, and tweaking again
    // would count the same shrink twice.
    const width = window.innerWidth || 1920;
    const height = window.innerHeight || 1080;
    const viewport = Math.min(width / 1920, height / 1080);
    const preset = { "720p": [1280, 720, 0.92], "4k": [3840, 2160, 1.08] }[document.body.dataset.outputResolution];
    const matchesPreset = preset
        && Math.abs(width - preset[0]) <= preset[0] * 0.02
        && Math.abs(height - preset[1]) <= preset[1] * 0.02;
    const tweak = preset && !matchesPreset ? preset[2] : 1;
    const resolution = Math.min(2.25, Math.max(0.45, viewport)) * tweak;
    const user = { xsmall: 0.84, small: 1, normal: 1.15, large: 1.32, xlarge: 1.48 }
        [document.body.dataset.overlayScale] || 1.15;
    const cover = { xsmall: 0.7, small: 0.82, normal: 0.94, large: 1.08, xlarge: 1.22 }
        [document.body.dataset.overlayScale] || 0.94;
    document.body.style.setProperty("--resolution-scale", String(resolution));
    document.body.style.setProperty("--user-type-scale", String(user));
    document.body.style.setProperty("--cover-type-scale", String(cover));
    document.body.style.setProperty("--type-scale", String(resolution * user));
}

// --- Year text (Texto do Ano) ---
// Variant resolution: transient overlay.coverDisplay (quick action)
// wins over settings.coverDisplayMode (default "cover-yeartext").
// coverYearTextEnabled=false turns the feature off entirely (cover
// only). In cover-yeartext the cover shows first and swaps to the
// year text after coverYearTextDelaySeconds (default 10).
function coverVariant(display, settings) {
    if (settings?.coverYearTextEnabled === false) return "cover";
    const raw = display?.coverDisplay || settings?.coverDisplayMode || "cover-yeartext";
    return ["cover-yeartext", "cover", "yeartext"].includes(raw) ? raw : "cover-yeartext";
}
function yearTextValue(settings) {
    return String(settings?.coverYearTextManual || "").trim() || fetchedYearText;
}
async function refreshYearText() {
    if (Date.now() - yearTextFetchAt < 3600000 && fetchedYearText) return;
    yearTextFetchAt = Date.now();
    try {
        const response = await fetch("/api/calendar", { cache: "no-store" });
        const data = await response.json();
        const text = String(data?.calendar?.yearText || "").trim();
        if (text && text !== fetchedYearText) {
            fetchedYearText = text;
            if (currentState) render(currentState);
        }
    } catch (_) { /* cover stays; next hour retries */ }
}
function splitYearText(text) {
    const clean = String(text || "").trim();
    const match = clean.match(/^(.*?)[\s]*[—–-]\s*([^\s—–-][^—–-]{1,40})$/);
    if (match && /\d/.test(match[2]) && match[1].length > 12) {
        return { quote: match[1].trim(), reference: match[2].trim() };
    }
    return { quote: clean, reference: "" };
}
function renderYearText(settings) {
    const { quote, reference } = splitYearText(yearTextValue(settings));
    nodes.yearTextLabel.textContent = uiText("yearTextLabel", "Texto do ano");
    nodes.yearTextQuote.textContent = quote;
    nodes.yearTextReference.textContent = reference ? `— ${reference}` : "";
    nodes.yearTextReference.hidden = !reference;
}
// Returns the effective mode for a cover request. In cover-yeartext
// the cover shows for the configured delay, then the year text for
// the same delay, alternating in a loop. Any other mode/hide or a
// settings/text change resets it, so re-showing starts from the cover.
function scheduleCoverSequence(delay) {
    window.clearTimeout(coverSequenceTimer);
    coverSequenceDeadline = Date.now() + delay * 1000;
    coverSequenceTimer = window.setTimeout(() => {
        coverSequencePhase = coverSequencePhase === "cover" ? "yeartext" : "cover";
        scheduleCoverSequence(delay);
        if (currentState) render(currentState);
    }, delay * 1000);
}
function coverSequenceMode(display, settings, visible) {
    const variant = coverVariant(display, settings);
    const delay = Math.min(120, Math.max(3, Number(settings?.coverYearTextDelaySeconds) || 10));
    const key = visible ? `${variant}:${delay}:${yearTextValue(settings)}` : "";
    if (key !== coverSequenceKey) {
        coverSequenceKey = key;
        coverSequencePhase = "cover";
        window.clearTimeout(coverSequenceTimer);
        coverSequenceTimer = null;
        if (visible && variant === "cover-yeartext") scheduleCoverSequence(delay);
    }
    if (!visible || variant === "cover") return "cover";
    if (!yearTextValue(settings)) { void refreshYearText(); return "cover"; }
    if (variant === "yeartext") return "yeartext";
    return coverSequencePhase;
}

function render(nextState) {
    const meeting = nextState.meeting;
    const display = nextState.overlay || {};
    const performance = normalizePerformance(display.performanceMode);
    const features = performanceOptionsFor(performance, nextState.settings || {});
    const requestedMode = ["cover", "part", "timer", "qr", "video", "image"].includes(display.mode) ? display.mode : "cover";
    // Cover sequence: cover / yeartext / cover->yeartext after delay.
    const coverMode = requestedMode === "cover"
        ? coverSequenceMode(display, nextState.settings || {}, Boolean(display.visible))
        : (coverSequenceMode(display, nextState.settings || {}, false), requestedMode);
    // A media command and the presentation mode can arrive in different
    // revisions. The active media type is the authoritative scene choice.
    const hasActiveMedia = Boolean(display.visible && display.video?.url);
    const mode = hasActiveMedia
        ? (display.video.mediaType === "image" ? "image" : "video")
        : coverMode;
    currentState = nextState;
    window.PanelI18n?.sync(nextState.settings?.sourceLanguage || "pt");
    stateRevision = Number(nextState.revision || 0);
    document.body.dataset.performance = performance;
    document.body.dataset.motion = features.animations;
    document.body.dataset.onlineFonts = String(features.onlineFonts);
    document.body.dataset.overlayScale = ["xsmall", "small", "normal", "large", "xlarge"].includes(nextState.settings?.overlayScale) ? nextState.settings.overlayScale : "normal";
    document.body.dataset.outputResolution = ["720p", "1080p", "4k"].includes(nextState.settings?.outputResolution) ? nextState.settings.outputResolution : "auto";
    if (nodes.mediaTitleLowerThird) nodes.mediaTitleLowerThird.dataset.widthLayout = nextState.settings?.lowerThirdTwoLayout === "grid" ? "grid" : "content";
    applyAutoResolution();
    const theme = meeting?.publication?.theme || {};
    const title = theme.title || theme.primary;
    if (/^#[0-9a-f]{6}$/i.test(title || "")) {
        document.documentElement.style.setProperty("--month-title", title);
        document.documentElement.style.setProperty("--month-primary", title);
    }
    if (/^#[0-9a-f]{6}$/i.test(theme.line || "")) document.documentElement.style.setProperty("--month-line", theme.line);
    // Rule/bar color = the workbook line color. Sampled themes can land
    // on a near-gray (scenery/text); a gray rule is never right — fall
    // back to the workbook gold from the palette.
    const lineHex = /^#[0-9a-f]{6}$/i.test(theme.line || "") ? theme.line : "";
    const rgb = lineHex ? [1, 3, 5].map((i) => Number.parseInt(lineHex.slice(i, i + 2), 16)) : [];
    const saturation = rgb.length ? (Math.max(...rgb) - Math.min(...rgb)) / Math.max(1, Math.max(...rgb)) : 0;
    document.documentElement.style.setProperty("--rule-color",
        saturation >= 0.18 ? lineHex : "#ab7800");
    if (/^#[0-9a-f]{6}$/i.test(theme.lineSoft || "")) document.documentElement.style.setProperty("--month-line-soft", theme.lineSoft);
    if (/^#[0-9a-f]{6}$/i.test(theme.accent || "")) document.documentElement.style.setProperty("--month-accent", theme.accent);
    if (/^#[0-9a-f]{6}$/i.test(theme.accentSoft || "")) document.documentElement.style.setProperty("--month-accent-soft", theme.accentSoft);
    if (/^#[0-9a-f]{6}$/i.test(theme.meta || "")) document.documentElement.style.setProperty("--month-meta", theme.meta);
    if (/^#[0-9a-f]{6}$/i.test(theme.soft || "")) document.documentElement.style.setProperty("--month-soft", theme.soft);
    if (/^#[0-9a-f]{6}$/i.test(theme.ink || "")) document.documentElement.style.setProperty("--month-ink", theme.ink || title);
    ensureExternalFonts(features.onlineFonts);
    // Sem semana carregada (meeting=null) a saída NÃO apaga: capa,
    // lower thirds, temporizador, QR e mídia são do overlay, não do
    // programa. Só o conteúdo da capa/parte depende da reunião — sem
    // ela, limpa a capa (nunca deixar a semana anterior no ar).
    const coverLabels = {
        midweekLabel: uiText("midweekMeeting", "Midweek Meeting"),
        weekendLabel: uiText("weekendMeeting", "Weekend Meeting"),
        bibleReading: uiText("bibleReading", "Bible reading"),
        studyText: uiText("studyText", "Study text"),
        meetingWorkbook: uiText("meetingWorkbook", "Meeting workbook")
    };
    if (!meeting) {
        for (const selector of ["[data-cover-label]", "[data-cover-date]",
            "[data-cover-reading-label]", "[data-cover-scripture]", "[data-cover-publication]"]) {
            const el = nodes.coverScene?.querySelector(selector);
            if (el) el.textContent = "";
        }
        setImage(nodes.coverImage, "");
    }
    else if (window.MeetingCoverRenderer) window.MeetingCoverRenderer.render(nodes.coverScene, meeting, coverLabels, coverTextScale());
    else {
        document.querySelector(".cover-label").textContent = meeting.type === "weekend" ? coverLabels.weekendLabel : coverLabels.midweekLabel;
        document.querySelector(".cover-reading > p").textContent = meeting.type === "weekend" ? coverLabels.studyText : coverLabels.bibleReading;
        nodes.coverDate.textContent = meeting.dateRange || "";
        nodes.coverScripture.textContent = meeting.bibleReading || "";
        nodes.coverPublication.textContent = meeting.publication?.period || coverLabels.meetingWorkbook;
        setImage(nodes.coverImage, meeting.publication?.coverPath);
    }
    const activePartId = display.activePartId || display.selectedPartId;
    const part = selectedPart(meeting, activePartId);
    let showPartQr = false;
    let showPartImage = false;
    let showStudyDetails = false;
    if (part) {
        const section = part.sectionKey || "neutral";
        const displayOptions = part.display || {};
        // QR só manual nas opções: id em partQrIds (padrão nenhum).
        showPartQr = nextState.settings?.qrInPartEnabled !== false && (nextState.settings?.partQrIds || []).includes(part.id) && Boolean(display.resource?.url);
        const study = part.study && typeof part.study === "object" ? part.study : null;
        const hasStudy = Boolean(study?.title || study?.book || study?.subject);
        showStudyDetails = displayOptions.study !== false && hasStudy && (nextState.settings?.partStudyDetailsIds || []).includes(part.id);
        const savedImagePath = typeof (study?.imagePath || part.imagePath) === "string" ? String(study?.imagePath || part.imagePath).trim() : "";
        showPartImage = displayOptions.image !== false && Boolean(savedImagePath) && !(nextState.settings?.partImageHiddenIds || []).includes(part.id);
        const hasPartImage = showPartImage;
        const hasMedia = showPartQr || hasPartImage;
        const mediaMode = showPartQr && hasPartImage ? "image-qr" : showPartQr ? "qr" : hasPartImage ? "image" : "none";
        nodes.partLayout.dataset.section = section;
        nodes.partLayout.dataset.hasImage = hasMedia ? "true" : "false";
        nodes.partLayout.dataset.media = mediaMode;
        setSectionIcon(section, part, meeting);
        nodes.partSection.textContent = part.section || "";
        nodes.partTitle.textContent = part.title || "";
        nodes.partTitle.hidden = displayOptions.title === false;
        nodes.studyCopy.hidden = !showStudyDetails;
        nodes.partLayout.dataset.study = showStudyDetails ? "true" : "false";
        nodes.studyBook.textContent = study?.book || "";
        const studyContext = [study?.chapter, study?.subject]
            .map((value) => String(value || "").trim())
            .filter((value, index, values) => value && values.indexOf(value) === index);
        nodes.studyContext.textContent = studyContext.join(" ");
        nodes.studyTitle.textContent = study?.title || "";
        nodes.partDuration.textContent = String(part.duration || "").trim().replace(/^\(+/, "").replace(/\)+$/, "");
        nodes.partDuration.hidden = displayOptions.duration === false;
        nodes.partDetail.textContent = part.detail || "";
        nodes.partDetail.hidden = displayOptions.detail === false;
        setImage(nodes.partImage, hasPartImage ? savedImagePath : "");
        renderPartInlineQr(display.resource || {}, showPartQr, hasPartImage);
    }
    if (!part) {
        // Sem reunião/parte: não deixar a parte anterior na cena.
        nodes.partSection.textContent = "";
        nodes.partTitle.textContent = "";
        nodes.partDuration.textContent = "";
        nodes.partDetail.textContent = "";
        nodes.studyCopy.hidden = true;
        setImage(nodes.partImage, "");
        renderPartInlineQr({}, false, false);
    }
    renderYearText(nextState.settings || {});
    renderTimerScene(nextState.timer || {}, meeting?.type);
    renderQrScene(display.resource || {});
    const hasSpeakers = renderSpeakers(display, nextState.settings || {}, features.animations);
    setPresentationVisibility(Boolean(display.visible), mode, modeSignature({ ...display, mode, yearText: yearTextValue(nextState.settings || {}), timer: nextState.timer, inlineQr: showPartQr, visualKey: `${showPartImage}:${showStudyDetails}` }, meeting, part), features.animations, hasSpeakers);
    renderVideoState(display.video, Boolean(display.visible && ["video", "image"].includes(mode)));
    // apply() walks every text node; static strings only change with the
    // locale (load/notifyChange already applies), dynamic ones go
    // through uiText. Skip it while the locale signature is unchanged.
    const locale = interfaceLocale();
    if (locale !== lastAppliedLocale) {
        lastAppliedLocale = locale;
        window.PanelI18n?.apply(document);
    }
    requestLayoutFit();
}

function noteServerContact() {
    outageSince = 0;
    sseRetryDelayMs = SSE_RETRY_MIN_MS;
    window.clearTimeout(outageHideTimer);
    outageHideTimer = null;
}
function noteServerOutage() {
    if (outageSince) return;
    outageSince = Date.now();
    window.clearTimeout(outageHideTimer);
    outageHideTimer = window.setTimeout(() => {
        outageHideTimer = null;
        if (!outageSince) return;
        // Sustained outage: hide silently and stop local media so no
        // ghost audio keeps playing over a hidden scene. Reconnect
        // (SSE backoff + fallback polling) continues regardless; the
        // first snapshot after the server returns re-renders as-is.
        hideNow();
        try { overlayVideoElement?.pause(); } catch (_) { /* already gone */ }
    }, OUTAGE_HOLD_MS);
}
function scheduleSseReconnect() {
    window.clearTimeout(sseRetryTimer);
    sseRetryTimer = window.setTimeout(connectEventStream, sseRetryDelayMs);
    sseRetryDelayMs = Math.min(SSE_RETRY_MAX_MS, sseRetryDelayMs * 2);
}

async function poll() {
    try {
        const headers = stateRevision >= 0 ? { "If-None-Match": `"state-${stateRevision}"` } : {};
        const response = await fetch("/api/state", { cache: "no-store", headers });
        if (response.status === 304) {
            pollFailures = 0;
            noteServerContact();
            lowerRevisionPolls = 0;
            await refreshOverlayVideoState();
            return;
        }
        const nextState = await response.json();
        if (!response.ok) throw new Error("State unavailable");
        pollFailures = 0;
        noteServerContact();
        const revision = Number(nextState.revision || 0);
        if (revision > stateRevision) { lowerRevisionPolls = 0; render(nextState); }
        else if (revision < stateRevision && ++lowerRevisionPolls >= 3) {
            // Three sequential polls behind us: server restarted/reset
            // while SSE was down (one lower poll is just stale).
            lowerRevisionPolls = 0;
            render(nextState);
        }
        else if (revision === stateRevision) lowerRevisionPolls = 0;
    }
    catch (_) {
        // Keep the last frame through the outage hold; only a sustained
        // outage (OUTAGE_HOLD_MS) clears the output, silently.
        pollFailures += 1;
        noteServerOutage();
    }
    finally {
        if (fallbackPolling) {
            const mode = normalizePerformance(currentState?.overlay?.performanceMode);
            let delay = performanceOptionsFor(mode, currentState?.settings || {}).fastUpdates ? 220 : 620;
            // Server down: exponential backoff with jitter (cap 5 s,
            // same as the panel) instead of hammering every 220 ms;
            // first success resets pollFailures to the normal cadence.
            if (pollFailures > 0) {
                delay = Math.min(5000, delay * 2 ** Math.min(4, pollFailures))
                    * (0.8 + Math.random() * 0.4);
            }
            pollTimer = window.setTimeout(poll, delay);
        }
    }
}


// One SSE connection replaces the state poll; polling is only the fallback
// for backends without /api/events (PowerShell) or a dropped stream.
function startFallbackPolling() {
    if (fallbackPolling) return;
    fallbackPolling = true;
    poll();
}
function stopFallbackPolling() {
    fallbackPolling = false;
    window.clearTimeout(pollTimer);
    pollTimer = null;
}
// Server `ping` every 15 s; 35 s of silence = frozen half-open stream
// (no error fires): fall back to polling and reconnect from scratch.
function armSseWatchdog(source) {
    window.clearTimeout(sseWatchdogTimer);
    sseWatchdogTimer = window.setTimeout(() => {
        if (eventSource !== source) return;
        sseConnected = false;
        sseFirstStatePending = false;
        source.close();
        eventSource = null;
        noteServerOutage();
        startFallbackPolling();
        scheduleSseReconnect();
    }, 35000);
}
function noteSseActivity(source) {
    if (eventSource !== source) return;
    sseConnected = true;
    pollFailures = 0;
    noteServerContact();
    window.clearTimeout(sseFallbackTimer);
    stopFallbackPolling();
    armSseWatchdog(source);
}

// Server-clock offset (bloco 16): join/owner-handoff seeks land on
// the position anchor (currentTime @ telemetryAt, server frame)
// interpolated in server time, not this page's wall clock.
let serverClockOffsetMs = null;
function noteServerNow(serverNow) {
    const ms = Number(serverNow) || 0;
    if (!ms) return;
    const offset = ms - Date.now();
    if (Math.abs(offset) < 7 * 24 * 3600 * 1000) serverClockOffsetMs = offset;
}
function serverNowMs() {
    return serverClockOffsetMs === null ? Date.now() : Date.now() + serverClockOffsetMs;
}

function connectEventStream() {
    if (typeof window.EventSource !== "function") { startFallbackPolling(); return; }
    window.clearTimeout(sseRetryTimer);
    eventSource?.close();
    const source = new window.EventSource(`/api/events?client=overlay&clientId=${encodeURIComponent(overlayClientId)}`);
    eventSource = source;
    armSseWatchdog(source);
    source.addEventListener("open", () => {
        sseConnected = true;
        sseEverOpened = true;
        sseFirstStatePending = true;
        pollFailures = 0;
        window.clearTimeout(sseFallbackTimer);
        armSseWatchdog(source);
        // Polling stops on the first event, not on open (frozen stream).
    });
    source.addEventListener("state", (event) => {
        noteSseActivity(source);
        const authoritative = sseFirstStatePending;
        sseFirstStatePending = false;
        try {
            const nextState = JSON.parse(event.data);
            const revision = Number(nextState.revision || 0);
            // First snapshot after (re)connect is authoritative: revision
            // may regress/repeat after a server restart/reset.
            if (authoritative) { lowerRevisionPolls = 0; render(nextState); }
            else if (revision > stateRevision) render(nextState);
            else if (revision === stateRevision && nextState.overlay?.video && currentState) {
                currentState = { ...currentState, overlay: { ...currentState.overlay, video: nextState.overlay.video } };
                renderVideoState(nextState.overlay.video,
                    Boolean(currentState.overlay.visible && ["video", "image"].includes(currentState.overlay.mode)));
            }
        } catch (_) { /* next snapshot heals */ }
    });
    source.addEventListener("video", (event) => {
        noteSseActivity(source);
        try {
            const payload = JSON.parse(event.data);
            noteServerNow(payload.serverNow);
            if (Number(payload.revision || 0) === stateRevision && payload.video && currentState) {
                currentState = { ...currentState, overlay: { ...currentState.overlay, video: payload.video } };
                renderVideoState(payload.video,
                    Boolean(currentState.overlay.visible && ["video", "image"].includes(currentState.overlay.mode)));
            }
        } catch (_) { /* next snapshot heals */ }
    });
    source.addEventListener("ping", (event) => {
        noteSseActivity(source);
        try { noteServerNow(JSON.parse(event.data)?.serverTime); } catch (_) { /* keepalive only */ }
    });
    source.addEventListener("error", () => {
        sseConnected = false;
        noteServerOutage();
        if (!sseEverOpened) {
            // Backend without SSE (or server down at load): polling is
            // the transport; keep probing SSE with the same backoff.
            window.clearTimeout(sseWatchdogTimer);
            source.close();
            if (eventSource === source) eventSource = null;
            startFallbackPolling();
            scheduleSseReconnect();
            return;
        }
        window.clearTimeout(sseFallbackTimer);
        sseFallbackTimer = window.setTimeout(() => { if (!sseConnected) startFallbackPolling(); }, 4000);
        if (source.readyState === window.EventSource.CLOSED) {
            scheduleSseReconnect();
        }
    });
}

nodes.partImage.addEventListener("error", () => {
    const failedSource = nodes.partImage.getAttribute("src");
    if (failedSource) failedImageSources.set(failedSource, Date.now());
    nodes.partImage.removeAttribute("src");
    nodes.partImage.hidden = true;
    const hasQr = !nodes.partInlineQr.hidden;
    nodes.partLayout.dataset.hasImage = hasQr ? "true" : "false";
    nodes.partLayout.dataset.media = hasQr ? "qr" : "none";
    requestLayoutFit();
});
nodes.partImage.addEventListener("load", requestLayoutFit);
nodes.mediaImage.addEventListener("load", () => {
    const video = currentState?.overlay?.video;
    if (video?.mediaType !== "image" || video.sessionId !== activeVideoSession || !video.url) return;
    nodes.mediaImage.hidden = false;
    nodes.imageScene.hidden = false;
    fadeInMedia(nodes.mediaImage);
    if (video.showTitle === true && Boolean(video.title || video.description)) revealMediaTitleLowerThird(video.sessionId);
    else hideMediaTitleLowerThird(true);
});
nodes.mediaImage.addEventListener("error", () => {
    const video = currentState?.overlay?.video;
    if (video?.mediaType !== "image" || video.sessionId !== activeVideoSession) return;
    if (mediaFailed(video)) return;
    markMediaFailed(video);
    // Corrupt/giant image: never a silent dead screen. Keep the title as
    // the fallback scene and tell the panel (plain-language error there).
    nodes.mediaImage.hidden = true;
    nodes.mediaImage.removeAttribute("src");
    nodes.imageScene.hidden = false;
    nodes.mediaImageTitle.textContent = video.title || video.description || "";
    if (nodes.mediaImageTitle.textContent) revealMediaTitleLowerThird(video.sessionId);
    void fetch("/api/video", {method:"POST", headers:{"Content-Type":"application/json"}, body:JSON.stringify({
        action:"error", source:"overlay", sourceClientId:overlayClientId,
        sessionId:video.sessionId,
        commandRevision:video.commandRevision || 0
    })}).catch(() => {});
});
window.addEventListener("resize", () => { applyAutoResolution(); requestLayoutFit(); });
const tickTimerScene = () => {
    if (currentState?.overlay?.visible && currentState.overlay.mode === "timer") renderTimerScene(currentState.timer || {});
    clockTimer = window.setTimeout(tickTimerScene, nextTimerTickDelay(currentState?.timer || {}));
};
tickTimerScene();
window.addEventListener("beforeunload", () => {
    window.clearTimeout(pollTimer);
    window.clearTimeout(sseRetryTimer);
    window.clearTimeout(sseFallbackTimer);
    window.clearTimeout(sseWatchdogTimer);
    eventSource?.close();
    window.clearTimeout(clockTimer);
    window.clearTimeout(coverSequenceTimer);
    window.clearTimeout(outageHideTimer);
    window.clearTimeout(hideTimer);
    window.cancelAnimationFrame(layoutFrame);
    nodes.speakerCards.forEach((card) => {
        const timer = speakerExitTimers.get(card);
        if (timer) window.clearTimeout(timer);
        window.PanelMotion?.cancel(card);
    });
    allScenes().forEach((scene) => window.PanelMotion?.cancel(scene));
});

let plyrOverlay = null;
let overlayVideoElement = null;
let overlayVideoEngine = "";
let activeVideoSession = "";
// Session+command whose media already failed here: never re-set its
// src on SSE re-renders (corrupt image looped error -> POST -> revision
// -> src). A new operator command (resume/setTitle bumps
// commandRevision, status leaves "error") earns one retry.
let failedMediaSession = "";
let failedMediaRevision = -1;
function mediaFailed(video) {
    return Boolean(video) && (video.status === "error"
        || (failedMediaSession === video.sessionId
            && failedMediaRevision === (video.commandRevision || 0)));
}
function markMediaFailed(video) {
    failedMediaSession = video.sessionId;
    failedMediaRevision = video.commandRevision || 0;
}
let appliedVideoCommand = -1;
let appliedAudioOwner = "";
let audioUnmuteTimer = null;
let audioOwnerSince = 0;
let initialSeekApplied = false;
let appliedSeekRevision = -1;
let videoSyncTimer = null;
let videoTelemetryPending = false;
let videoTelemetryQueuedAction = "";
let lastVideoTelemetryAt = 0;
let videoPlayRetryTimer = null;
let videoPlayRetries = 0;
let videoGestureBound = false;
let lastEndedReportAt = 0;
// "ended" is terminal for this session: play() on an ended element
// seeks back to 0 and replays the whole video (the revive/render
// paths below treated ended+paused as "stuck paused"). If the
// single ended report was lost or rejected (owner election flap,
// stale commandRevision), re-report it throttled until the server
// closes the session — never restart locally. An explicit operator
// seek still applies first in applyVideoCommand and clears ended.
function reportEndedAgain() {
    const video = currentState?.overlay?.video;
    if (!video?.playing || !overlayVideoElement?.ended
        || video.sessionId !== activeVideoSession) return;
    if (Date.now() - lastEndedReportAt < 2000) return;
    lastEndedReportAt = Date.now();
    void sendVideoTelemetry("ended");
}

function bindOverlayVideoEvents() {
    const element = overlayVideoElement;
    const isCurrent = () => element === overlayVideoElement
        && element.dataset.session === activeVideoSession
        && currentState?.overlay?.video?.sessionId === activeVideoSession
        && currentState?.overlay?.video?.mediaType !== "image";
    element.addEventListener("ended", () => {
        if (!isCurrent()) return;
        lastEndedReportAt = Date.now();
        void sendVideoTelemetry("ended");
    });
    // NET-01 transitions report at once; the heartbeat below only
    // covers steady playing, and a paused video sends nothing.
    for (const eventName of ["pause", "seeked", "waiting", "stalled"]) {
        // waiting/stalled = dono carregando (seek/buffer): reporta
        // "loading" na hora p/ a âncora congelar; sem isto o status
        // seguia "playing" e painel/app andavam sem o overlay.
        element.addEventListener(eventName, () => { if (isCurrent()) void sendVideoTelemetry(); });
    }
    element.addEventListener("error", () => { if (isCurrent() && element.error) void sendVideoTelemetry("error"); });
    for (const eventName of ["loadstart", "loadedmetadata", "loadeddata", "canplay", "canplaythrough", "playing"]) {
        element.addEventListener(eventName, () => {
            if (!isCurrent()) return;
            applyVideoCommand(currentState?.overlay?.video, eventName === "loadedmetadata");
            if (eventName !== "playing") requestVideoPlayback(currentState?.overlay?.video);
            sendVideoTelemetry();
        });
    }
    // Heartbeat also rides timeupdate: a backgrounded overlay tab
    // has its timers throttled while audible media keeps playing,
    // and a stale anchor made the next owner seek back (restart).
    element.addEventListener("timeupdate", () => {
        if (isCurrent() && !element.paused && !element.ended
            && Date.now() - lastVideoTelemetryAt >= 5000) {
            void sendVideoTelemetry();
        }
    });
}

function mountOverlayPlayer(engine, sessionId) {
    const nextEngine = engine === "native" ? "native" : "plyr";
    if (overlayVideoElement && overlayVideoEngine === nextEngine && overlayVideoElement.dataset.session === sessionId) return false;
    const container = document.getElementById("plyrOverlay");
    const previous = overlayVideoElement;
    overlayVideoElement = null;
    if (previous) {
        previous.pause();
        previous.removeAttribute("src");
        previous.load();
    }
    plyrOverlay?.destroy();
    plyrOverlay = null;
    overlayVideoElement = document.createElement("video");
    overlayVideoElement.id = "videoPlayer";
    overlayVideoElement.autoplay = true;
    overlayVideoElement.playsInline = true;
    overlayVideoElement.preload = "auto";
    overlayVideoElement.dataset.mediaType = "video";
    overlayVideoElement.dataset.engine = nextEngine;
    overlayVideoElement.dataset.session = sessionId;
    container.replaceChildren(overlayVideoElement);
    if (nextEngine === "plyr" && typeof window.Plyr === "function") {
        plyrOverlay = new window.Plyr(overlayVideoElement, {
            controls: [], autoplay: true, clickToPlay: false, fullscreen: { enabled: false },
            keyboard: { focused: false, global: false }, storage: { enabled: false }, loadSprite: false,
            iconUrl: "/vendor/plyr/plyr.svg", blankVideo: ""
        });
    }
    overlayVideoEngine = nextEngine;
    bindOverlayVideoEvents();
    if (!videoGestureBound) {
        document.addEventListener("pointerdown", () => requestVideoPlayback(currentState?.overlay?.video), {passive:true});
        videoGestureBound = true;
    }
    // NET-01: 5 s heartbeat while actually playing (consumers
    // extrapolate from telemetryAt), zero traffic while paused —
    // pause/seeked/ended/error/playing transitions send immediately.
    if (!videoSyncTimer) videoSyncTimer = setInterval(() => {
        if (overlayVideoElement && !overlayVideoElement.paused && !overlayVideoElement.ended
            && Date.now() - lastVideoTelemetryAt >= 5000) {
            void sendVideoTelemetry();
        }
        // Owner stuck paused (autoplay blocked / OBS scene was
        // hidden) after the retry budget ran out: revive playback
        // attempts so showing the scene resumes without a click.
        // Followers held for the owner never revive themselves.
        const video = currentState?.overlay?.video;
        if (overlayVideoElement?.ended) reportEndedAgain();
        if (overlayVideoElement?.paused && !overlayVideoElement.ended && video?.playing
            && video.sessionId === activeVideoSession
            && !overlayHeldForOwner(video) && videoPlayRetries >= 12) {
            videoPlayRetries = 0;
            requestVideoPlayback(video);
        }
    }, 1000);
    return true;
}

// Follower hold: desired-playing is not playing until the elected
// owner confirms (status "playing"). A muted follower overlay that
// runs free while the anchor is frozen drifts ahead and seeks back
// on promotion/confirmation. No specific other owner (generic
// "panel", nobody elected) = play: this output is the only clock.
function overlayHeldForOwner(video) {
    const ownerId = video?.audioOwnerClientId || "";
    return Boolean(video?.playing && video.status
        && video.status !== "playing"
        && ownerId && ownerId !== "panel" && ownerId !== overlayClientId);
}
function requestVideoPlayback(video) {
    if (!video?.playing || !overlayVideoElement || video.sessionId !== activeVideoSession) return;
    if (overlayVideoElement.ended) { reportEndedAgain(); return; }
    if (overlayHeldForOwner(video)) return;
    const element = overlayVideoElement;
    const isCurrent = () => element === overlayVideoElement && video.sessionId === activeVideoSession
        && currentState?.overlay?.video?.playing && currentState.overlay.video.commandRevision === video.commandRevision;
    window.clearTimeout(videoPlayRetryTimer);
    const attempt = () => {
        if (!isCurrent() || !element.paused || element.dataset.playPending === "true") return;
        if (element.ended) { reportEndedAgain(); return; }
        element.dataset.playPending = "true";
        const playback = element.play();
        if (playback?.then) playback.then(() => {
            if (!isCurrent()) return;
            element.dataset.autoplay = "allowed";
            if (element.paused && !element.ended && ++videoPlayRetries < 12) {
                videoPlayRetryTimer = window.setTimeout(attempt, 350);
            }
        }).catch(error => {
            if (!isCurrent()) return;
            if (error.name === "AbortError") return;
            if (error.name === "NotAllowedError") {
                element.dataset.autoplay = "blocked";
                // Keep the OBS command active. Chromium may grant audible
                // autoplay only after the Browser Source becomes visible.
                if (++videoPlayRetries < 120) videoPlayRetryTimer = window.setTimeout(attempt, 500);
                return;
            }
            // Network/decoder readiness may lag behind the first state update.
            // Keep retrying briefly without changing the operator's requested state.
            if (++videoPlayRetries < 12) videoPlayRetryTimer = window.setTimeout(attempt, 350);
        }).finally(() => { delete element.dataset.playPending; });
    };
    attempt();
}

function clearOverlayVideoElement() {
    window.clearTimeout(videoPlayRetryTimer);
    if (!overlayVideoElement) return;
    overlayVideoElement.pause();
    const hadSource = overlayVideoElement.hasAttribute("src");
    overlayVideoElement.removeAttribute("src");
    overlayVideoElement.removeAttribute("poster");
    if (hadSource) overlayVideoElement.load();
    overlayVideoElement.dataset.autoplay = "idle";
}

function hideOverlayImageScene() {
    if (nodes.imageScene) {
        window.PanelMotion?.cancel(nodes.imageScene);
        nodes.imageScene.hidden = true;
        nodes.imageScene.classList.remove("is-entering", "is-exiting");
    }
    if (nodes.mediaImage) {
        nodes.mediaImage.hidden = true;
        nodes.mediaImage.removeAttribute("src");
    }
    if (nodes.mediaImageTitle) nodes.mediaImageTitle.textContent = "";
    if (nodes.mediaTitleSection) nodes.mediaTitleSection.textContent = "";
    if (nodes.mediaTitleLowerThird) {
        hideMediaTitleLowerThird(true);
    }
}

function revealMediaTitleLowerThird(sessionId) {
    const title = nodes.mediaTitleLowerThird;
    if (!title || !sessionId) return;
    // Já visível nesta sessão (tick de estado/telemetria): só refit
    // se o texto mudou. Cancelar aqui matava a animação de entrada
    // no meio e o título pulava p/ o frame final (bloco 25).
    if (!title.hidden && !title.classList.contains("is-exiting")
        && title.dataset.motionSession === sessionId) {
        fitMediaTitleText();
        fitRuleWidths();
        return;
    }
    const wasHidden = title.hidden;
    const wasExiting = title.classList.contains("is-exiting");
    window.clearTimeout(mediaTitleExitTimer);
    mediaTitleExitTimer = null;
    mediaTitleTransitionToken += 1;
    window.PanelMotion?.cancel(title);
    // Pre-clip to the accent bar: during the Motion delay the whole
    // white card must not sit static under the animation.
    if (wasHidden || wasExiting) {
        const accent = title.querySelector(".media-title-accent");
        const accentWidth = Math.max(1, Math.round(accent?.getBoundingClientRect().width) || 12);
        title.style.clipPath = `inset(0 calc(100% - ${accentWidth}px) 0 0)`;
    }
    title.hidden = false;
    title.classList.remove("is-exiting");
    title.setAttribute("aria-hidden", "false");
    // Fit ANTES do primeiro frame visível (ainda pré-clipado na
    // barra): a animação já nasce no tamanho final da fonte
    // escolhida, sem nascer grande e encolher depois.
    fitMediaTitleText();
    fitRuleWidths();
    if (!wasHidden && !wasExiting && title.dataset.motionSession === sessionId) return;
    title.dataset.motionSession = sessionId;
    window.PanelMotion?.lowerThirdEnter(title);
}

function hideMediaTitleLowerThird(immediate = false) {
    const title = nodes.mediaTitleLowerThird;
    if (!title) return;
    if (title.hidden && !title.classList.contains("is-exiting")) {
        title.setAttribute("aria-hidden", "true");
        return;
    }
    if (!immediate && title.classList.contains("is-exiting") && mediaTitleExitTimer !== null) return;
    const token = ++mediaTitleTransitionToken;
    window.clearTimeout(mediaTitleExitTimer);
    mediaTitleExitTimer = null;
    title.setAttribute("aria-hidden", "true");
    const finish = () => {
        if (token !== mediaTitleTransitionToken) return;
        mediaTitleExitTimer = null;
        window.PanelMotion?.cancel(title);
        title.hidden = true;
        title.classList.remove("is-exiting");
        title.dataset.section = "neutral";
        delete title.dataset.motionSession;
    };
    if (immediate || title.hidden) {
        finish();
        return;
    }
    title.classList.add("is-exiting");
    const motionDuration = window.PanelMotion?.lowerThirdExit(title) || 0;
    const cssFallback = !motionDuration
        && document.body.dataset.motionEngine === "css"
        && document.body.dataset.motion !== "off"
        && document.body.dataset.motion !== "reduced";
    const duration = motionDuration || (cssFallback ? 380 : 0);
    if (!duration) finish();
    else mediaTitleExitTimer = window.setTimeout(finish, duration + 24);
}

function resolveMediaUrl(value) {
    try {
        const url = new URL(String(value || "").trim(), window.location.href);
        return ["http:", "https:"].includes(url.protocol) ? url.href : "";
    }
    catch (_) {
        return "";
    }
}

function applyVideoCommand(video, force = false) {
    if (!video || !overlayVideoElement || video.sessionId !== activeVideoSession) return;
    const ownerId = video.audioOwnerClientId || "";
    const ownerChanged = appliedAudioOwner !== ownerId;
    const commandChanged = appliedVideoCommand !== video.commandRevision;
    const seekChanged = appliedSeekRevision !== -1
        && appliedSeekRevision !== video.seekRevision;
    if (force || commandChanged || ownerChanged || seekChanged) {
        appliedVideoCommand = video.commandRevision;
        appliedAudioOwner = ownerId;
        // Exactly one audio owner, elected by the server: only the
        // overlay whose id matches sounds. A second overlay, an
        // overlay opened while the panel owns, and any overlay that
        // has not been elected yet stay muted. On a handoff the
        // incoming owner waits a beat muted so the outgoing side
        // processes its mute first (no double audio, tiny gap).
        const ownsAudio = ownerId === overlayClientId;
        if (ownerChanged) audioOwnerSince = ownsAudio ? Date.now() : 0;
        const audibleVolume = Math.max(0, Math.min(100, Number(video.volume ?? 100))) / 100;
        window.clearTimeout(audioUnmuteTimer);
        audioUnmuteTimer = null;
        if (ownsAudio && Date.now() - audioOwnerSince >= 120) {
            overlayVideoElement.muted = false;
            overlayVideoElement.volume = audibleVolume;
        } else {
            overlayVideoElement.muted = true;
            overlayVideoElement.volume = 0;
            if (ownsAudio) {
                const sessionId = video.sessionId;
                audioUnmuteTimer = window.setTimeout(() => {
                    audioUnmuteTimer = null;
                    const current = currentState?.overlay?.video;
                    if (overlayVideoElement && current?.sessionId === sessionId
                        && current.audioOwnerClientId === overlayClientId) {
                        overlayVideoElement.muted = false;
                        overlayVideoElement.volume = Math.max(0,
                            Math.min(100, Number(current.volume ?? 100))) / 100;
                    }
                }, Math.max(0, 120 - (Date.now() - audioOwnerSince)));
            }
        }
        // Seek only for a real reason: explicit seek command, first
        // metadata (joining mid-song at the frozen currentTime, never
        // the initial seekPosition), or becoming owner with drift.
        // Volume/pause/resume never rewind to a stale sample.
        const joining = appliedSeekRevision === -1;
        // Virtual clock takeover (ownerId "server"): this output
        // becomes a muted follower and must land on the anchor the
        // server is advancing, like an incoming owner — otherwise
        // it plays its old local position behind the app.
        if ((seekChanged || force || joining || (ownerChanged && (ownsAudio || ownerId === "server")))
            && !(overlayVideoElement.ended && !seekChanged)) {
            if (overlayVideoElement.readyState >= 1) {
                // Explicit seek: seekPosition was true at
                // telemetryAt (server stamped the seek instant).
                // Landing on the raw value left this output behind
                // the anchor by the transit age; the seeked
                // telemetry then re-anchored everyone backwards and
                // the panel/app slider jumped. Extrapolate from the
                // seek instant exactly like a join/owner handoff.
                const reportedAt = Number(video.telemetryAt) || 0;
                const elapsed = video.playing && video.status === "playing" && reportedAt
                    ? Math.min(6, Math.max(0, (serverNowMs() - reportedAt) / 1000)) : 0;
                const base = seekChanged && !force
                    ? Number(video.seekPosition) || 0
                    : Number(video.currentTime) || 0;
                let target = base + elapsed;
                target = Math.min(target, overlayVideoElement.duration || Infinity);
                const drift = Math.abs((overlayVideoElement.currentTime || 0) - target);
                if (seekChanged || joining || drift > 0.6
                    || (ownerChanged && ownerId === "server" && drift > 0.25)) {
                    overlayVideoElement.currentTime = target;
                }
                appliedSeekRevision = video.seekRevision;
                initialSeekApplied = true;
            } else if (!seekChanged) {
                // Metadata pending: loadedmetadata re-applies with
                // force and lands on the then-current frozen position.
                appliedSeekRevision = video.seekRevision;
            }
            // Explicit seek before metadata stays pending (seekChanged
            // remains true) until loadedmetadata force applies it via
            // currentTime, which the seek command also updated.
        }
    }
    overlayVideoElement.autoplay = Boolean(video.playing && !overlayVideoElement.ended);
    if (overlayHeldForOwner(video)) {
        window.clearTimeout(videoPlayRetryTimer);
        if (!overlayVideoElement.paused) overlayVideoElement.pause();
        // Sit exactly on the frozen anchor while held, so the
        // confirmation resume needs no seek (smooth, no restart).
        const target = Math.min(Number(video.currentTime) || 0,
            overlayVideoElement.duration || Infinity);
        if (!overlayVideoElement.ended && overlayVideoElement.readyState >= 1 && !overlayVideoElement.seeking
            && Math.abs((overlayVideoElement.currentTime || 0) - target) > 0.25) {
            overlayVideoElement.currentTime = target;
        }
    } else if (video.playing) requestVideoPlayback(video);
    else { window.clearTimeout(videoPlayRetryTimer); overlayVideoElement.pause(); }
}
// Outgoing-media snapshot: media->media, media->scene and hide fade
// the last frame out above the incoming content instead of flashing
// black. Playback of the new media is never delayed by it.
let mediaTransitionLayer = null;
let mediaTransitionTimer = null;
function captureMediaTransition() {
    if (!activeVideoSession || document.body?.dataset.motion === "off") return;
    const imageVisible = nodes.imageScene && !nodes.imageScene.hidden
        && nodes.mediaImage && !nodes.mediaImage.hidden && nodes.mediaImage.naturalWidth > 0;
    const videoVisible = overlayVideoElement && overlayVideoElement.readyState >= 2
        && !document.getElementById("videoScene")?.hidden;
    if (!imageVisible && !videoVisible) return;
    window.clearTimeout(mediaTransitionTimer);
    mediaTransitionLayer?.remove();
    const layer = document.createElement("div");
    layer.className = "media-transition-layer";
    layer.setAttribute("aria-hidden", "true");
    if (imageVisible) {
        const clone = document.createElement("img");
        clone.alt = "";
        clone.src = nodes.mediaImage.currentSrc || nodes.mediaImage.src;
        layer.append(clone);
    } else {
        const canvas = document.createElement("canvas");
        canvas.width = overlayVideoElement.videoWidth || 1280;
        canvas.height = overlayVideoElement.videoHeight || 720;
        try { canvas.getContext("2d")?.drawImage(overlayVideoElement, 0, 0, canvas.width, canvas.height); }
        catch (_) { return; }
        layer.append(canvas);
    }
    document.body.append(layer);
    mediaTransitionLayer = layer;
    window.requestAnimationFrame(() => layer.classList.add("is-fading"));
    const duration = document.body?.dataset.motion === "reduced" ? 150 : 300;
    mediaTransitionTimer = window.setTimeout(() => {
        layer.remove();
        if (mediaTransitionLayer === layer) mediaTransitionLayer = null;
    }, duration + 40);
}
function fadeInMedia(element) {
    if (!element || document.body?.dataset.motion === "off") return;
    element.classList.remove("media-fade-in");
    void element.offsetWidth;
    element.classList.add("media-fade-in");
    window.setTimeout(() => element.classList.remove("media-fade-in"), 520);
}

function renderVideoState(video, visible) {
    if (!video?.url || !visible) {
        if (activeVideoSession) captureMediaTransition();
        stopVideo();
        return;
    }
    if (activeVideoSession && video.sessionId !== activeVideoSession) captureMediaTransition();
    const mediaUrl = resolveMediaUrl(video.url);
    if (!mediaUrl) { stopVideo(); return; }
    if (video.mediaType === "image") {
        const scene = nodes.imageScene;
        const videoScene = document.getElementById("videoScene");
        if (videoScene) videoScene.hidden = true;
        if (videoScene) videoScene.classList.remove("is-entering", "is-exiting");
        clearOverlayVideoElement();
        const imageUrl = mediaUrl;
        const failed = mediaFailed(video);
        const sameImage = activeVideoSession === video.sessionId
            && nodes.mediaImage.src === imageUrl;
        activeVideoSession = video.sessionId;
        if (failed) {
            // Fallback scene (title) only; re-setting src would re-fire
            // error and loop against the server revision forever.
            markMediaFailed(video);
            nodes.mediaImage.hidden = true;
            nodes.mediaImage.removeAttribute("src");
            scene.hidden = false;
        } else if (!sameImage) {
            scene.hidden = true;
            nodes.mediaImage.hidden = true;
            nodes.mediaImage.removeAttribute("src");
            nodes.mediaImage.src = mediaUrl;
        }
        nodes.mediaImageTitle.textContent = video.title || video.description || "";
        if (nodes.mediaTitleSection) nodes.mediaTitleSection.textContent = uiText("imageOnAir", "Imagem em exibição");
        const titleVisible = video.showTitle === true && Boolean(video.title || video.description);
        if (nodes.mediaTitleLowerThird) {
            nodes.mediaTitleLowerThird.dataset.section = ["treasures", "ministry", "life", "neutral"].includes(video.sectionKey) ? video.sectionKey : "neutral";
            // Não desocultar aqui: quem revela é
            // revealMediaTitleLowerThird (pré-clip + fit antes do
            // 1º frame). Desocultar direto mostrava o título no
            // tamanho CSS e ele encolhia quando o fit rodava.
            if (!titleVisible) hideMediaTitleLowerThird();
        }
        if (failed) {
            if (titleVisible) revealMediaTitleLowerThird(video.sessionId);
        } else if (titleVisible && !(nodes.mediaImage.complete && nodes.mediaImage.naturalWidth > 0)) {
            // Troca imagem->imagem com título ligado: ele continua no
            // ar durante a carga (palco preto + título), sem sumir e
            // reentrar quando a imagem chega (bloco 25). O load só
            // revela a imagem; o reveal repetido é no-op.
            scene.hidden = false;
            revealMediaTitleLowerThird(video.sessionId);
        } else if (nodes.mediaImage.complete && nodes.mediaImage.naturalWidth > 0) {
            if (nodes.mediaImage.hidden) fadeInMedia(nodes.mediaImage);
            nodes.mediaImage.hidden = false;
            scene.hidden = false;
            if (titleVisible) revealMediaTitleLowerThird(video.sessionId);
        }
        return;
    }
    hideOverlayImageScene();
    const mounted = mountOverlayPlayer(currentState?.settings?.overlayVideoEngine, video.sessionId);
    const scene = document.getElementById("videoScene");
    scene.hidden = false;
    scene.classList.remove("is-entering", "is-exiting");
    if (mediaFailed(video)) {
        markMediaFailed(video);
        activeVideoSession = video.sessionId;
        clearOverlayVideoElement();
        return;
    }
    if (mounted || activeVideoSession !== video.sessionId) {
        activeVideoSession = video.sessionId;
        appliedVideoCommand = -1;
        appliedSeekRevision = -1;
        appliedAudioOwner = "";
        initialSeekApplied = false;
        videoPlayRetries = 0;
        lastEndedReportAt = 0;
        // The overlay must reveal the decoded video, not its poster thumbnail.
        // Posters remain available to the panel preview and media overview.
        overlayVideoElement.removeAttribute("poster");
        overlayVideoElement.src = mediaUrl;
        overlayVideoElement.load();
        overlayVideoElement.removeAttribute("poster");
        fadeInMedia(document.getElementById("plyrOverlay"));
    }
    applyVideoCommand(video);
}
async function sendVideoTelemetry(action = "sync") {
    const video = currentState?.overlay?.video;
    if (!activeVideoSession || !video || !overlayVideoElement || video.mediaType === "image" || video.sessionId !== activeVideoSession) return;
    // One flight at a time (retries included): a transition landing
    // mid-flight is queued once, never sent in parallel/duplicated.
    if (videoTelemetryPending) {
        // Trailing sync: transição (seeked/pause/waiting) que pousa
        // durante um heartbeat em voo NÃO pode se perder — pausado
        // não há heartbeat atrás e a âncora ficava velha até o
        // próximo comando. Coalesce em 1 envio ao fim do voo.
        videoTelemetryQueuedAction = action;
        return;
    }
    // Never report the pre-seek clock: joining mid-song, this element
    // sits at 0 until the frozen position is applied, and a seek
    // command not yet applied to the element (metadata pending)
    // still shows the old position; reporting either would rewind
    // everyone. Once the seek IS applied, currentTime is already
    // the target while seeking/buffering: report it as "loading"
    // (waiting/heartbeat) so telemetryAt stays fresh — silence
    // > 15 s in loading made the server virtual clock displace
    // this owner and run the anchor ahead of the element.
    // Ended/error still go through.
    const seekPending = appliedSeekRevision !== -1
        && appliedSeekRevision !== (video.seekRevision || 0);
    if (action === "sync" && (!initialSeekApplied || seekPending)) return;
    if (action === "error") {
        if (mediaFailed(video)) return;
        markMediaFailed(video);
    }
    videoTelemetryPending = true;
    const sessionId = activeVideoSession;
    try {
        // Transition reports (pause/seeked/ended/error) have no
        // heartbeat behind them while paused, so a single lost
        // fetch used to lose the transition for good. Retry with
        // short backoff, rebuilding the payload each attempt, and
        // only stamp lastVideoTelemetryAt after a confirmed send
        // (a failure leaves the heartbeat due immediately).
        for (let attempt = 0; attempt < 3; attempt += 1) {
            if (attempt > 0) {
                await new Promise(resolve => window.setTimeout(resolve, attempt === 1 ? 300 : 900));
                if (sessionId !== activeVideoSession || !overlayVideoElement) return;
            }
            try {
                const response = await fetch("/api/video", {method:"POST", headers:{"Content-Type":"application/json"}, body:JSON.stringify({
                    action, source:"overlay", sourceClientId:overlayClientId,
                    sessionId, commandRevision:appliedVideoCommand,
                    currentTime: overlayVideoElement.currentTime || 0,
                    // Sampling instant (same PC as the server in the
                    // normal setup): the anchor stamps this, not the
                    // POST receipt, so followers don't sit behind by
                    // the transit. Server sanity-clamps skewed clocks.
                    sampledAt: Date.now(),
                    duration: Number.isFinite(overlayVideoElement.duration) ? overlayVideoElement.duration : 0,
                    // Loading em qualquer posição (não só < 0,5 s):
                    // seek p/ 60 s bufferizando reportava "playing"
                    // e a âncora extrapolava sem o elemento andar.
                    status: currentState?.overlay?.video?.playing && overlayVideoElement.dataset.autoplay === "blocked" ? "awaiting-autoplay"
                        : overlayVideoElement.paused ? "paused"
                        : overlayVideoElement.seeking || overlayVideoElement.readyState < 3 ? "loading" : "playing"
                })});
                if (!response.ok) throw new Error("telemetry rejected");
                lastVideoTelemetryAt = Date.now();
                return;
            } catch (_) { /* retry below; desired state stays intact */ }
        }
    } finally {
        videoTelemetryPending = false;
        const queued = videoTelemetryQueuedAction;
        videoTelemetryQueuedAction = "";
        if (queued && sessionId === activeVideoSession) {
            void sendVideoTelemetry(queued);
        }
    }
}
function stopVideo() {
    const scene = document.getElementById("videoScene");
    if (scene) {
        scene.hidden = true;
        scene.classList.remove("is-entering", "is-exiting");
    }
    hideOverlayImageScene();
    activeVideoSession = "";
    window.clearTimeout(videoPlayRetryTimer);
    window.clearTimeout(audioUnmuteTimer);
    audioUnmuteTimer = null;
    appliedVideoCommand = -1;
    appliedAudioOwner = "";
    appliedSeekRevision = -1;
    initialSeekApplied = false;
    lastEndedReportAt = 0;
    clearOverlayVideoElement();
}

async function refreshOverlayVideoState() {
    if (!currentState?.overlay?.video?.url) return;
    try {
        const response = await fetch("/api/video/state", { cache: "no-store" });
        if (response.status === 304 || !response.ok) return;
        const payload = await response.json();
        if (!payload?.video || Number(payload.revision) !== stateRevision) return;
        currentState = {
            ...currentState,
            overlay: { ...currentState.overlay, video: payload.video, visible: payload.visible, mode: payload.mode }
        };
        renderVideoState(payload.video, Boolean(payload.visible && ["video", "image"].includes(payload.mode)));
    }
    catch (_) {
        // The full state poll remains the recovery path after a transient error.
    }
}

document.addEventListener("visibilitychange", () => {
    if (!document.hidden) requestVideoPlayback(currentState?.overlay?.video);
});
window.addEventListener("pageshow", () => requestVideoPlayback(currentState?.overlay?.video));
window.addEventListener("load", () => requestVideoPlayback(currentState?.overlay?.video));

loadOfficialIcons();
void refreshYearText();
connectEventStream();
