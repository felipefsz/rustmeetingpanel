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
    "return enqueuePresentation(() => togglePresentationNow(mode));",
    "return enqueuePresentation(() => timerActionNow(action, value));",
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

// 4. Rehearsal toggle uses its response, guards double-clicks, and
// reports errors instead of failing silently.
has("let rehearsalTogglePending = false;");
has("if (rehearsalTogglePending) return;");
has('const payload = await request("/api/rehearsal"');
has("renderState(nextState);\n            document.getElementById(\"rehearsalBadge\").hidden = !(nextState.operation?.rehearsal);");

console.log("panel-presentation-static ok");
