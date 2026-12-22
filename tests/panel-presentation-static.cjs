// Presentation-action guard for panel.js: one FIFO queue, patch-only
// overlay writes, success toasts only after a confirmed response, and
// a rehearsal toggle rendered from its own response (not SSE).
const assert = require("node:assert");
const fs = require("node:fs");
const path = require("node:path");

const panel = fs.readFileSync(path.join(__dirname, "..", "src/web/panel.js"), "utf8");
const has = (needle, label) => assert(panel.includes(needle), label || needle);
const lacks = (needle, label) => assert(!panel.includes(needle), label || needle);

// 1. Single queue: the old per-domain queues are gone and every
// presentation entry point enqueues (nextCue -> Ocultar keeps order).
for (const old of ["overlaySaveQueue", "outputActionQueue", "operationActionQueue", "timerActionQueue", "overlayWritesPending"]) {
    lacks(old, `stale queue/counter still present: ${old}`);
}
has("let presentationQueue = Promise.resolve();");
has("function enqueuePresentation(taskFn)");
for (const entry of [
    "return enqueuePresentation(() => saveOverlayNow(prepared));",
    "return enqueuePresentation(() => sendOutputActionNow(action, extra));",
    "return enqueuePresentation(() => togglePresentationNow(mode, coverDisplay));",
    "return enqueuePresentation(() => timerActionNow(action, value, options));",
    "return enqueuePresentation(() => saveSpeakerNowInQueue(index));",
    "const task = enqueuePresentation(async () => {", // sendOperationAction
    'if (action === "play" || action === "stop")', // videoAction joins the queue
]) has(entry);

// 2. Patch-only overlay write (server applies only present fields),
// with optimistic rollback + authoritative reload on error.
has("{ overlay: overlayPatch }");
lacks("{ overlay: optimisticOverlay }", "whole-overlay write resurrects phone-hidden cover/lower third");
has("rolledBack[key] = previousOverlay[key];");
has("await loadState({ force: true });");
lacks("nextState.overlay = { ...nextState.overlay, ...state.overlay };",
    "streamed/loaded state must re-apply only pending patches");
has("nextState.overlay = overlayWithPendingPatches(nextState.overlay);");

// 3. No false success: toasts only on a non-null confirmed result.
has('if (hidden) notifyKey("presentationHidden"');
has("if (!shown) return null;");
has('if (await sendOutputAction("hide")) notifyKey("hideScreen"');
has("if (!result) return null;"); // showSelectedSpeakers
has("if (!await saveOverlayNow(prepareOverlayPatch({ resource: resourcePatch }))) return null;",
    "failed QR save must not put the previous resource on air");

// 4. Modo ensaio removido da UI (decisao do Andrey): nenhum toggle
// volta sem ele pedir.
lacks("/api/rehearsal", "toggle de ensaio nao volta a UI");

// 5. Timeline button coherence (Andrey: "depois de clicar em Exibir
// parte ele nao mostra Ocultar parte"): expectedItemId is the
// FOLLOWING item, so a part before a song / the study before closing
// comments must still offer Ocultar while ON AIR; the song/closing
// offers only appear after hiding (part counting off-overlay).
// Selected != on air is Atualizar. Panel and remote agree.
{
    const vm = require("node:vm");
    const remote = fs.readFileSync(path.join(__dirname, "..", "src/web/remote.html"), "utf8");
    const extract = (source, name) => {
        const start = source.indexOf(`function ${name}(`);
        assert(start >= 0, `function ${name} not found`);
        let depth = 0;
        for (let i = source.indexOf("{", start); i < source.length; i++) {
            if (source[i] === "{") depth++;
            else if (source[i] === "}" && --depth === 0) return source.slice(start, i + 1);
        }
        throw new Error(`unterminated ${name}`);
    };
    const items = [
        { id: "pre-meeting-timer", kind: "timer" },
        { id: "song0", kind: "song", occurrence: 0, number: 49 },
        { id: "opening-comments", kind: "opening" },
        { id: "p1", kind: "part", title: "p1", part: { id: "p1" } },
        { id: "p2", kind: "part", title: "p2", part: { id: "p2" } },
        { id: "song1", kind: "song", occurrence: 1, number: 10 },
        { id: "study", kind: "part", part: { id: "study" } },
        { id: "closing-comments", kind: "closing" },
        { id: "song2", kind: "song", occurrence: 2, number: 20 },
    ];
    const parts = ["p1", "p2", "study"].map((id) => ({ id, title: id }));
    const makeState = (phase, active, expected, overlay = {}) => ({
        meeting: { program: parts },
        timer: { status: "idle" },
        settings: { timelineTimerStepEnabled: true },
        overlay: { visible: true, mode: "part", selectedPartId: active,
            activePartId: active, video: { url: "" }, ...overlay },
        operation: { timeline: { phase, activeItemId: active,
            expectedItemId: expected, completedItemIds: [] } },
    });
    const closingUnlocked = (state) => {
        const tl = state.operation.timeline;
        const ci = items.findIndex((i) => i.id === "closing-comments");
        const idx = (id) => items.findIndex((i) => i.id === id);
        return idx(tl.activeItemId) === ci - 1 || idx(tl.expectedItemId) > ci;
    };
    const panelLabel = (state) => {
        const ctx = { state, timerStepShown: false, elements: {},
            operationSettings: () => ({ timelineTimerStepEnabled: true }),
            timelineItems: () => items, timerClockMode: () => false,
            closingCommentsUnlocked: () => closingUnlocked(state),
            uiText: (key, fallback) => fallback,
            runTimerStepFlow: async () => {}, runOpeningSongFlow: async () => {},
            startOpeningComments: async () => {}, startClosingComments: async () => {},
            selectTimelineSongMedia: () => null, videoAction: async () => {},
            hidePartAndSelectNext: async () => {}, showTimelineNextPart: async () => {},
            togglePresentation: async () => {} };
        vm.createContext(ctx);
        vm.runInContext(`${extract(panel, "timelineNextPartItem")}\n${extract(panel, "nextTimelineStep")};this.step = nextTimelineStep();`, ctx);
        return ctx.step;
    };
    const remoteLabel = (state) => {
        const ctx = { state,
            programParts: () => parts,
            selectedIdx: () => Math.max(0, parts.findIndex((p) => p.id === state.overlay.selectedPartId)),
            partOnAir: () => Boolean(state.overlay.visible
                && state.overlay.mode === "part" && state.overlay.activePartId),
            closingUnlockedRemote: () => closingUnlocked(state),
            timelineItemsRemote: () => items,
            songForTimelineItem: () => ({ title: "Cantico", number: 10 }),
            mediaOnAir: () => Boolean(state.overlay.visible && state.overlay.mode === "video") };
        vm.createContext(ctx);
        vm.runInContext(`${extract(remote, "guidedStepFor")};this.step = guidedStepFor();`, ctx);
        return ctx.step;
    };
    // [state, panel label, remote label]
    const cases = [
        [makeState("ready", "p1", "p2"), "Ocultar parte", "Ocultar parte"],
        [makeState("ready", "p2", "song1"), "Ocultar parte", "Ocultar parte"],
        [makeState("ready", "study", "closing-comments"), "Ocultar parte", "Ocultar parte"],
        [makeState("ready", "p2", "song1", { selectedPartId: "study" }), "Atualizar", "Atualizar parte"],
        [makeState("idle", "", "", { selectedPartId: "p1", activePartId: "p1" }), "Ocultar parte", "Ocultar parte"],
        [makeState("complete", "", "", { selectedPartId: "study", activePartId: "study" }), "Ocultar parte", "Ocultar parte"],
        // Off-overlay counting: next-step offers return.
        [makeState("running", "p2", "song1", { visible: false }), "Exibir mídia", "Exibir mídia"],
        [makeState("running", "study", "closing-comments", { visible: false }),
            "Avançar para comentários finais", "Avançar para comentários finais"],
        [makeState("ready", "p1", "p2", { visible: false }), "Mostrar próxima parte", "Mostrar próxima parte"],
        [makeState("running", "closing-comments", "song2", { visible: false }), "Exibir mídia", "Exibir mídia"],
        [makeState("running", "opening-comments", "p1", { visible: false, mode: "cover" }),
            "Mostrar próxima parte", "Mostrar próxima parte"],
    ];
    // Bloco 15: p1 counting off-overlay -> "Mostrar próxima parte"
    // targets p2 (expected), never re-shows the counting p1.
    const counting = makeState("running", "p1", "p2", { visible: false });
    assert.equal(panelLabel(counting).label, "Mostrar próxima parte");
    assert.equal(panelLabel(counting).advanceTitle, "p2");
    assert.equal(remoteLabel(counting).label, "Mostrar próxima parte");
    assert.equal(remoteLabel(counting).sub, "p2");
    for (const [state, panelExpected, remoteExpected] of cases) {
        const where = `${state.operation.timeline.phase}/${state.operation.timeline.activeItemId}`
            + `->${state.operation.timeline.expectedItemId} visible=${state.overlay.visible}`
            + ` sel=${state.overlay.selectedPartId}`;
        assert.equal(panelLabel(state).label, panelExpected, `panel timeline button: ${where}`);
        assert.equal(remoteLabel(state).label, remoteExpected, `remote guided button: ${where}`);
    }
}

console.log("panel-presentation-static ok");

// 6. Overlay sem semana (meeting=null): capa/lower/timer/QR/mídia são do
// overlay e continuam no ar; render() não pode retornar antes de
// renderSpeakers/visibilidade (bug: branco/is-hidden com lower ativo).
{
    const overlay = fs.readFileSync(path.join(__dirname, "..", "src/web/overlay.js"), "utf8");
    assert(!overlay.includes("if (!meeting) {\n        setPresentationVisibility(false"),
        "meeting=null nao apaga a saida");
    const renderAt = overlay.indexOf("function render(nextState)");
    const speakersAt = overlay.indexOf("renderSpeakers(display", renderAt);
    assert(renderAt >= 0 && speakersAt > renderAt, "renderSpeakers alcancavel sem meeting");
    assert(overlay.includes("renderTimerScene(nextState.timer || {}, meeting?.type);"),
        "timer sem meeting nao quebra");
    assert(overlay.includes("setPresentationVisibility(Boolean(display.visible), mode,"),
        "visibilidade segue display.visible, nao a semana");
}

// 7. Bloco 15 ack: commandId + compact ack nos comandos operacionais,
// set-state absoluto de lower third, sem stop de vídeo redundante.
{
    has("function commandBody(body)");
    has("function renderCommandAck(payload)");
    has('ack: "compact"');
    lacks('await videoActionNow("stop");\n        }\n        const endpoint',
        "stop de vídeo redundante antes da ação voltou");
    has('commandBody({ action: "set", indices })');
    lacks('commandBody({ action: "toggle", index })', "toggle relativo de LT voltou");
    const remote = fs.readFileSync(path.join(__dirname, "..", "src/web/remote.html"), "utf8");
    assert(remote.includes('ack: "compact"'), "remote sem ack compacto");
    assert(!remote.includes('body: { action: "toggle"'), "remote toggle relativo voltou");
    // Miniplayer web (referência): controles completos no painel.
    const html = fs.readFileSync(path.join(__dirname, "..", "src/web/panel.html"), "utf8");
    for (const id of ["videoMiniPlayer", "miniPlayPause", "miniRewind10",
        "miniForward15", "miniProgressInput", "miniVolume", "miniExpand", "miniClose"]) {
        assert(html.includes(`id="${id}"`), `miniplayer sem ${id}`);
    }
    has("function renderVideoHud()");
}
