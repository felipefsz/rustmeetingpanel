(function installPanelMotion(window, document) {
    "use strict";

    const motion = window.Motion;
    const tracked = new WeakMap();
    const cleanupTimers = new WeakMap();
    const targetTokens = new WeakMap();
    const dialogOrigins = new WeakMap();
    const POLICY = Object.freeze({
        easing: "cubic-bezier(0.22, 0.72, 0.28, 1)",
        exitEasing: "cubic-bezier(0.55, 0, 0.75, 0.25)",
        quick: 0.15,
        standard: 0.24,
        scene: 0.46,
        exit: 0.30,
        dialogExit: 0.18,
        // Entrada e saída da lower third/título: mesma velocidade
        // rápida, um pouco mais suave, total 0.38s nas duas
        // (card 0.28 + cauda 0.10).
        lowerThirdEnter: 0.38,
        lowerThirdExit: 0.38,
        lowerThirdCard: 0.28,
        coverCrossfade: 0.76,
        // Lower-third build easing: smooth settle, monotonic — no
        // spring, no overshoot/bounce (Andrey). Same curve in CSS.
        lowerBuildEasing: "cubic-bezier(0.25, 0.55, 0.25, 1)",
        lowerExitEasing: "cubic-bezier(0.75, 0, 0.75, 0.45)",
        mobileScale: 0.8,
        reducedScale: 0.55,
        maxStagger: 16
    });
    const ALLOWED_PROPERTIES = new Set(["opacity", "transform", "clipPath"]);

    if (document.body) {
        document.body.dataset.motionEngine = motion?.animate ? "motion" : "css";
    }

    function reducedPreference() {
        // The overlay is broadcast output rendered by OBS, which inherits the Windows
        // "animation effects" setting. The operator's explicit animation level
        // (data-motion) is the source of truth there; only the control panel honors the OS flag.
        if (document.body?.dataset.surface === "overlay") return false;
        return window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    }

    function motionDisabled() {
        return document.body?.dataset.motion === "off" || reducedPreference();
    }

    function compactMotion() {
        return document.body?.dataset.motion === "reduced";
    }

    function mobileViewport() {
        return window.matchMedia?.("(max-width: 760px)").matches;
    }

    function canAnimate() {
        return Boolean(motion?.animate && !motionDisabled());
    }

    function scaledDuration(value) {
        const scale = compactMotion()
            ? POLICY.reducedScale
            : mobileViewport()
                ? POLICY.mobileScale
                : 1;
        return value * scale;
    }

    function activeTargets(target) {
        return target
            ? [target, ...(target.querySelectorAll?.('[data-motion-active="true"]') || [])]
            : [];
    }

    function invalidate(target) {
        if (!target) return 0;
        const timer = cleanupTimers.get(target);
        if (timer) window.clearTimeout(timer);
        cleanupTimers.delete(target);
        const token = (targetTokens.get(target) || 0) + 1;
        targetTokens.set(target, token);
        return token;
    }

    function clearVisualState(target) {
        if (!target?.style) return;
        target.style.removeProperty("opacity");
        target.style.removeProperty("transform");
        target.style.removeProperty("clip-path");
    }

    function release(target, animation) {
        const animations = tracked.get(target);
        if (!animations) return;
        animations.delete(animation);
        if (!animations.size) {
            tracked.delete(target);
            delete target.dataset.motionActive;
        }
    }

    function track(target, animation) {
        const animations = tracked.get(target) || new Set();
        animations.add(animation);
        tracked.set(target, animations);
        target.dataset.motionActive = "true";
        animation.finished?.then?.(() => release(target, animation), () => release(target, animation));
    }

    function cancel(target) {
        for (const element of activeTargets(target)) {
            const token = invalidate(element);
            const rendered = isRenderable(element);
            for (const animation of tracked.get(element) || []) {
                try {
                    // Never stop(): it commits the current frame, and a
                    // cancel racing an entrance (scene change, sync tick)
                    // committed the initial frame (opacity 0 / scaleY 0),
                    // leaving lower thirds as empty white boxes in OBS.
                    // cancel() drops the fill; clearVisualState below
                    // returns the element to its natural, visible state.
                    animation.cancel?.();
                }
                catch (_) { /* already finished */ }
            }
            tracked.delete(element);
            delete element.dataset.motionActive;
            element.getAnimations?.().forEach((animation) => animation.cancel());
            clearVisualState(element);
            // Motion can re-apply a frame on its next render tick, after
            // the clear above. Clear again next frame unless a newer
            // animation claimed the element (animate() invalidates via
            // cancel, bumping the token).
            window.requestAnimationFrame?.(() => {
                if (targetTokens.get(element) === token && !tracked.has(element)) clearVisualState(element);
            });
        }
    }

    function motionKeyframes(keyframes) {
        const result = { ...keyframes };
        if (compactMotion() || reducedPreference()) { delete result.transform; delete result.clipPath; }
        return result;
    }

    function validKeyframes(keyframes) {
        return Boolean(keyframes && typeof keyframes === "object"
            && Object.keys(keyframes).every((property) => ALLOWED_PROPERTIES.has(property)));
    }

    function isRenderable(target) {
        if (!target || target.hidden) return false;
        const style = window.getComputedStyle?.(target);
        return style?.display !== "none" && style?.visibility !== "hidden";
    }

    function animate(target, keyframes, options = {}) {
        const nativeFallback = options.fallback && !motionDisabled() && typeof target?.animate === "function";
        if (!validKeyframes(keyframes) || !isRenderable(target) || (!canAnimate() && !nativeFallback)) return false;
        cancel(target);
        try {
            const timing = {
                duration: scaledDuration(options.duration ?? POLICY.standard),
                delay: scaledDuration(options.delay ?? 0),
                easing: options.easing || POLICY.easing,
                ...(options.times ? { times: options.times } : {})
            };
            // Motion names the easing option `ease`; passing only `easing` silently fell back to its
            // default ease-out for every animation. WAAPI (fallback) keeps using `easing`.
            const animation = canAnimate()
                ? motion.animate(target, motionKeyframes(keyframes), { ...timing, ease: timing.easing })
                : target.animate(motionKeyframes(keyframes), { ...timing, duration: timing.duration * 1000, delay: timing.delay * 1000 });
            track(target, animation);
            return true;
        }
        catch (_) {
            return false;
        }
    }

    function animateExit(target, keyframes, duration, options = {}) {
        if (!target || !canAnimate()) return 0;
        const animated = animate(target, keyframes, {
            duration,
            easing: options.easing || POLICY.exitEasing
        });
        if (!animated) return 0;
        const durationMs = Math.round(scaledDuration(duration) * 1000);
        const token = targetTokens.get(target) || 0;
        const timer = window.setTimeout(() => {
            if (targetTokens.get(target) !== token) return;
            cleanupTimers.delete(target);
            clearVisualState(target);
            options.cleanup?.();
        }, durationMs + 24);
        cleanupTimers.set(target, timer);
        return durationMs;
    }

    // Astryx springs (ui-kit) drive entrances; exits stay short fades so they never compete
    // with the action that dismissed the surface.
    function springTiming(name, fallbackDuration) {
        const spring = window.UIKit?.spring?.(name);
        return spring ? { duration: spring.duration / 1000, easing: spring.easing } : { duration: fallbackDuration, easing: POLICY.easing };
    }

    function isBottomSheet(dialog) {
        return mobileViewport() && dialog.dataset.uiRole !== "alert" && !dialog.classList.contains("confirm-modal");
    }

    function dialogContent(dialog) {
        return dialog?.querySelector(":scope > form") || dialog?.firstElementChild || dialog;
    }

    function openDialog(dialog, source) {
        const content = dialogContent(dialog);
        cancel(content);
        clearVisualState(content);
        if (dialog.dataset.uiRole === "alert" && window.UIKit && canAnimate()) {
            // Alert dialogs (confirmations) use the Astryx alert spring instead of growing from the trigger.
            const spring = window.UIKit.spring("alert");
            return animate(content, { opacity: [0, 1], transform: ["scale(1.2)", "scale(1)"] }, { duration: spring.duration / 1000, easing: spring.easing });
        }
        if (isBottomSheet(dialog)) {
            dialogOrigins.set(dialog, "translateY(28px) scale(.99)");
            const timing = springTiming("settle", POLICY.standard);
            return animate(content, {
                opacity: [0, 1],
                transform: ["translateY(28px) scale(.99)", "translate(0, 0) scale(1)"]
            }, timing);
        }
        const start = source?.isConnected && !dialog.contains(source) ? source.getBoundingClientRect() : null;
        const end = content?.getBoundingClientRect();
        const clamp = (value, limit) => Math.max(-limit, Math.min(limit, value));
        const origin = start?.width && end?.width
            ? `translate(${clamp(start.x + start.width / 2 - end.x - end.width / 2, Math.min(72, end.width * 0.04))}px, ${clamp(start.y + start.height / 2 - end.y - end.height / 2, Math.min(52, end.height * 0.04))}px) scale(.92)`
            : "translateY(6px) scale(.98)";
        dialogOrigins.set(dialog, origin);
        return animate(content, {
            opacity: [0, 1],
            transform: [origin, "translate(0, 0) scale(1)"]
        }, springTiming("menuOpen", POLICY.standard));
    }

    function closeDialog(dialog) {
        if (dialog.dataset.uiRole === "alert") return animateExit(dialogContent(dialog), { opacity: [1, 0] }, POLICY.dialogExit);
        return animateExit(dialogContent(dialog), {
            opacity: [1, 0],
            transform: ["translate(0, 0) scale(1)", dialogOrigins.get(dialog) || "translateY(3px)"]
        }, POLICY.dialogExit);
    }

    function revealList(container) {
        if (!container || !canAnimate()) return false;
        // Selectable cards may be nested inside group blocks (media overview):
        // animate the visible cards, not just the direct children.
        const cards = Array.from(container.querySelectorAll("[data-media-card]"))
            .filter((element) => !element.hidden && !element.closest("[hidden]"));
        const all = cards.length
            ? cards
            : Array.from(container.children).filter((element) => !element.hidden);
        // Cap by what is actually on screen: animating hundreds of off-screen
        // cards is pure jank on the operator PC. Visible ones all animate.
        const box = container.getBoundingClientRect();
        const view = {
            top: Math.max(box.top, 0), bottom: Math.min(box.bottom, window.innerHeight),
            left: Math.max(box.left, 0), right: Math.min(box.right, window.innerWidth)
        };
        const elements = all.filter((element) => {
            const rect = element.getBoundingClientRect();
            return rect.bottom > view.top && rect.top < view.bottom && rect.right > view.left && rect.left < view.right;
        }).slice(0, 32);
        if (!elements.length) return false;
        const animated = elements.map((element, index) => animate(element, {
            opacity: [0, 1],
            transform: ["translateY(4px)", "translateY(0)"]
        }, { duration: POLICY.standard, delay: Math.min(index, POLICY.maxStagger) * 0.02 })).filter(Boolean);
        return animated.length > 0;
    }

    function mediaSelection(preview) {
        return animate(preview, {
            opacity: [0.72, 1],
            transform: ["translateY(5px)", "translateY(0)"]
        }, { duration: POLICY.standard });
    }

    function expandCard(target, expanded = true) {
        if (!target) return 0;
        if (!expanded) return collapseCard(target);
        cancel(target);
        return animate(target, {
            opacity: [0, 1],
            transform: ["translateY(-12px) scale(.97)", "translateY(0) scale(1)"]
        }, { duration: POLICY.standard, fallback: true });
    }

    function collapseCard(target) {
        if (!target) return 0;
        const duration = animateExit(target, {
            opacity: [1, 0],
            transform: ["translateY(0) scale(1)", "translateY(-3px) scale(.99)"]
        }, POLICY.exit, { cleanup: () => { target.hidden = true; } });
        if (!duration) {
            cancel(target);
            target.hidden = true;
        }
        return duration;
    }

    function layoutShift(target, delta = {}, options = {}) {
        if (!target) return false;
        const dx = Number.isFinite(Number(delta.x)) ? Number(delta.x) : 0;
        const dy = Number.isFinite(Number(delta.y)) ? Number(delta.y) : 0;
        const scaleX = options.scale === false || !Number.isFinite(Number(delta.scaleX)) ? 1 : Number(delta.scaleX);
        const scaleY = options.scale === false || !Number.isFinite(Number(delta.scaleY)) ? 1 : Number(delta.scaleY);
        const from = `translate3d(${dx}px, ${dy}px, 0) scale(${scaleX}, ${scaleY})`;
        if (Math.abs(dx) < 1 && Math.abs(dy) < 1 && Math.abs(scaleX - 1) < 0.01 && Math.abs(scaleY - 1) < 0.01) return false;
        return animate(target, {
            transform: [from, "translate3d(0, 0, 0) scale(1, 1)"]
        }, {
            duration: Number.isFinite(Number(options.duration)) ? Number(options.duration) : POLICY.standard,
            easing: options.easing || POLICY.easing,
            fallback: true
        });
    }

    function sceneTargets(scene, mode) {
        const selectors = {
            part: [".section-heading", ".part-copy", ".part-image-wrap"],
            timer: [".timer-layout"],
            qr: [".qr-layout"],
            yeartext: [".yeartext-label", ".yeartext-quote", ".yeartext-reference"],
            cover: [".cover-copy", ".cover-art-wrap"],
            image: ["#mediaImage"],
            video: []
        }[mode] || [];
        const elements = selectors.flatMap((selector) => Array.from(scene?.querySelectorAll(selector) || []));
        return elements.length ? elements : (scene ? [scene] : []);
    }

    function sceneEnter(scene, mode) {
        // Video must become visible immediately; Motion never gates playback.
        if (!scene || mode === "video" || !canAnimate()) return false;
        cancel(scene);
        const targets = sceneTargets(scene, mode);
        // Cover <-> year text: long opacity-only crossfade of the whole
        // white scene (background included) in the lower-third easing
        // family. No slide, no spring/bounce.
        if (mode === "cover" || mode === "yeartext") {
            const sceneFade = animate(scene, { opacity: [0, 1] }, {
                duration: POLICY.coverCrossfade, easing: POLICY.lowerBuildEasing
            });
            const childFades = targets.map((target, index) => animate(target, {
                opacity: [0, 1]
            }, {
                duration: POLICY.scene, delay: 0.08 + index * 0.04,
                easing: POLICY.lowerBuildEasing
            })).filter(Boolean);
            return Boolean(sceneFade || childFades.length);
        }
        const timing = springTiming("settle", POLICY.scene);
        const animated = targets.map((target, index) => animate(target, {
            opacity: [0, 1],
            transform: ["translateY(10px)", "translateY(0)"]
        }, { ...timing, delay: Math.min(index * 0.05, 0.15) })).filter(Boolean);
        return animated.length > 0;
    }

    function sceneExit(scene) {
        // Cover/year-text exit matches the soft crossfade entrance.
        if (scene?.classList.contains("cover-scene") || scene?.classList.contains("yeartext-scene")) {
            return animateExit(scene, { opacity: [1, 0] }, POLICY.coverCrossfade, {
                easing: POLICY.lowerBuildEasing
            });
        }
        return animateExit(scene, {
            opacity: [1, 0],
            transform: ["translateY(0)", "translateY(-4px)"]
        }, POLICY.exit);
    }

    function partChange(scene) {
        if (!scene || !canAnimate()) return false;
        cancel(scene);
        const targets = [scene.querySelector(".part-copy"), scene.querySelector(".part-image-wrap")].filter(Boolean);
        const animated = targets.map((target, index) => animate(target, {
            opacity: [0.35, 1],
            transform: [index ? "scale(.985)" : "translateY(5px)", "none"]
        }, { duration: POLICY.scene, delay: index * 0.04 })).filter(Boolean);
        return animated.length > 0;
    }

    // Lower-third choreography (Andrey): the colored bar grows from the
    // middle to both ends first, then the rest of the card is revealed
    // left-to-right out of the bar; exit runs the exact reverse path.
    function lowerThirdParts(target) {
        return {
            accent: target?.querySelector(".speaker-accent, .media-title-accent"),
            copy: target?.querySelector(".speaker-copy, .media-title-copy"),
            rule: target?.querySelector(".speaker-rule, .media-title-rule")
        };
    }

    function lowerThirdEnter(target) {
        if (!target || !canAnimate()) return false;
        const { accent, copy, rule } = lowerThirdParts(target);
        if (!accent || !copy) return false;
        cancel(target);
        accent.style.transformOrigin = "50% 50%";
        // Card clip first: animate() cancels active descendants of its
        // target, so starting the bar before the card killed the bar
        // animation in the same tick. Clip the whole card (background
        // included) so only the bar shows first; the last keyframe expands
        // past the box so the shadow is not clipped once settled.
        const accentWidth = Math.max(1, Math.round(accent.getBoundingClientRect().width) || 12);
        // Same synchronized build as the CSS speaker lower: rounded
        // bar middle-to-ends overlapping the left-to-right clip reveal.
        // Espelho exato da saída (total POLICY.lowerThirdEnter =
        // lowerThirdExit): barra 0.15, card 0.28 a partir de 0.10,
        // texto e régua dentro da revelação, tudo fechando em 0.38.
        const body = animate(target, {
            clipPath: [`inset(0 calc(100% - ${accentWidth}px) 0 0)`, "inset(0 0% 0 0)", "inset(-60px -60px -60px -60px)"]
        }, { duration: POLICY.lowerThirdCard, delay: 0.1, times: [0, 0.88, 1], easing: POLICY.lowerBuildEasing });
        const bar = animate(accent, {
            opacity: [1, 1],
            transform: ["scaleY(0)", "scaleY(1)"]
        }, { duration: POLICY.quick });
        animate(copy, {
            opacity: [0, 1],
            transform: ["translateX(-10px)", "translateX(0)"]
        }, { duration: POLICY.quick, delay: 0.1, easing: POLICY.lowerBuildEasing });
        if (rule) {
            rule.style.transformOrigin = "0 50%";
            animate(rule, {
                opacity: [1, 1],
                transform: ["scaleX(0)", "scaleX(1)"]
            }, { duration: POLICY.quick, delay: 0.23, easing: POLICY.lowerBuildEasing });
        }
        // No settle teardown: clearing the committed final frames
        // (clip-path/opacity/transform) forced a layer repaint in OBS
        // and the card blinked right after entering. Final frames are
        // fully visible; exit/cancel paths clear them when needed.
        return Boolean(bar || body);
    }

    function lowerThirdExit(target) {
        if (!target || !canAnimate()) return 0;
        const { accent, copy } = lowerThirdParts(target);
        if (!accent || !copy) return 0;
        cancel(target);
        accent.style.transformOrigin = "50% 50%";
        const accentWidth = Math.max(1, Math.round(accent.getBoundingClientRect().width) || 12);
        animate(target, {
            clipPath: ["inset(-60px -60px -60px -60px)", "inset(0 0% 0 0)", `inset(0 calc(100% - ${accentWidth}px) 0 0)`]
        }, { duration: POLICY.lowerThirdCard, easing: POLICY.lowerExitEasing, times: [0, 0.12, 1] });
        animate(copy, {
            opacity: [1, 0],
            transform: ["translateX(0)", "translateX(-10px)"]
        }, { duration: 0.24, easing: POLICY.lowerExitEasing });
        animate(accent, {
            opacity: [1, 1],
            transform: ["scaleY(1)", "scaleY(0)"]
        }, { duration: POLICY.quick, delay: 0.23, easing: POLICY.lowerExitEasing });
        return Math.round(scaledDuration(POLICY.lowerThirdExit) * 1000);
    }

    // Speaker lower thirds are CSS-owned (overlay.css is-entering /
    // is-exiting / is-updating): no Motion frames are ever committed on
    // them, so a cancel/sync/scene change mid-entrance cannot leave an
    // empty white box. Returning false makes overlay.js add the class.
    // The media title keeps the Motion choreography above.
    function speakerEnter() {
        return false;
    }

    function speakerUpdate() {
        return false;
    }

    window.PanelMotion = Object.freeze({
        available: Boolean(motion?.animate),
        cancel,
        openDialog,
        closeDialog,
        revealList,
        mediaSelection,
        expandCard,
        collapseCard,
        layoutShift,
        sceneEnter,
        sceneExit,
        partChange,
        lowerThirdEnter,
        lowerThirdExit,
        speakerEnter,
        speakerUpdate,
        policy: POLICY
    });
}(window, document));
