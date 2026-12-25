(function (window, document) {
    "use strict";

    const observers = new WeakMap();
    // Per-root scale override (overlay portrait): render/ResizeObserver
    // must reuse it, never fall back to the full canvas scale and
    // overwrite the portrait fit overlay.js just applied.
    const scaleOverrides = new WeakMap();

    function fit(root) {
        const frame = root?.querySelector("[data-cover-frame]");
        const layout = frame?.querySelector(":scope > .cover-layout");
        if (!frame || !layout) return;
        const width = frame.clientWidth;
        const height = frame.clientHeight;
        if (!width || !height) return;
        const scale = Math.min(width / 1920, height / 1080);
        layout.style.setProperty("--cover-scale", String(Math.max(0.01, scale)));
    }

    function observe(root) {
        if (!root || observers.has(root)) return;
        const frame = root.querySelector("[data-cover-frame]");
        if (!frame || typeof ResizeObserver !== "function") return;
        const observer = new ResizeObserver(() => { fit(root); fitText(root); });
        observer.observe(frame);
        observers.set(root, observer);
    }

    function coverScale(root) {
        const value = Number.parseFloat(
            window.getComputedStyle?.(root)?.getPropertyValue("--cover-type-scale"));
        return Number.isFinite(value) && value > 0 ? value : 0.94;
    }

    // Text fit shared by the OBS cover and the panel preview (parity:
    // same canvas, same inline sizes — the preview used to clip the
    // long Watchtower citation the overlay had shrunk). Midweek
    // shrinks uniformly, preserving hierarchy. Weekend (Sentinela):
    // ONLY the theme citation shrinks — date, labels and publication
    // keep their size, however long the quoted text is.
    // scaleOverride: overlay portrait stacks at real viewport size
    // instead of the 1920 canvas, so overlay.js passes its scale.
    function fitText(root, scaleOverride) {
        if (root && Number.isFinite(scaleOverride) && scaleOverride > 0) {
            scaleOverrides.set(root, scaleOverride);
        }
        const copy = root?.querySelector(".cover-copy");
        if (!copy || !copy.clientHeight) return;
        const scale = scaleOverrides.get(root) || coverScale(root);
        const weekend = root.dataset.coverType === "weekend";
        const citationElement = root.querySelector("[data-cover-scripture]");
        const targets = [
            [root.querySelector("[data-cover-label]"), 38 * scale, 26 * scale],
            [root.querySelector("[data-cover-date]"), 100 * scale, 42 * scale],
            [root.querySelector("[data-cover-reading-label]"), 36 * scale, 24 * scale],
            [citationElement, 72 * scale, (weekend ? 22 : 32) * scale],
            [root.querySelector("[data-cover-publication]"), 36 * scale, 24 * scale]
        ].filter(([element]) => element);
        targets.forEach(([element, size]) => { element.style.fontSize = `${size}px`; });
        const overflows = () => copy.scrollHeight > copy.clientHeight + 2;
        let guard = 0;
        if (weekend) {
            const citation = targets.find(([element]) => element === citationElement);
            while (overflows() && citation && citation[1] > citation[2] && guard++ < 220) {
                citation[1] = Math.max(citation[2], citation[1] * 0.98);
                citation[0].style.fontSize = `${citation[1]}px`;
            }
            return;
        }
        while (overflows() && guard++ < 180) {
            if (!targets.some(([element, size, min]) => element.textContent.trim() && size > min)) break;
            targets.forEach((target) => {
                target[1] = Math.max(target[2], target[1] * 0.98);
                target[0].style.fontSize = `${target[1]}px`;
            });
        }
    }

    function setText(root, selector, value) {
        const element = root?.querySelector(selector);
        if (element) element.textContent = String(value || "");
    }

    const FAILURE_TTL_MS = 30000;
    const failures = new Map();
    const bindings = new WeakMap();

    function recentlyFailed(source) {
        const failedAt = failures.get(source);
        if (failedAt === undefined) return false;
        if (Date.now() - failedAt < FAILURE_TTL_MS) return true;
        failures.delete(source);
        return false;
    }

    // Ordered, de-duplicated list of images that can stand in for the cover:
    // the publication cover first, then the Watchtower article images.
    function coverCandidates(meeting) {
        const watchtower = meeting?.watchtower || {};
        const raw = [
            meeting?.publication?.coverPath,
            watchtower.imagePath,
            ...(Array.isArray(watchtower.images) ? watchtower.images.map((item) => item?.path) : [])
        ];
        return [...new Set(raw.map((value) => String(value || "").trim()).filter(Boolean))];
    }

    function showFirstUsable(image) {
        const binding = bindings.get(image);
        const next = binding?.candidates.find((candidate) => !recentlyFailed(candidate));
        if (!next) {
            image.removeAttribute("src");
            image.hidden = true;
            return;
        }
        image.hidden = false;
        if (image.getAttribute("src") !== next) image.setAttribute("src", next);
    }

    function bindImage(image) {
        if (bindings.has(image)) return bindings.get(image);
        const binding = { candidates: [] };
        bindings.set(image, binding);
        image.addEventListener("error", () => {
            const failed = image.getAttribute("src");
            if (failed) failures.set(failed, Date.now());
            showFirstUsable(image);
        });
        return binding;
    }

    function render(root, meeting, labels = {}, scaleOverride) {
        if (!root || !meeting) return;
        if (Number.isFinite(scaleOverride) && scaleOverride > 0) {
            scaleOverrides.set(root, scaleOverride);
        }
        observe(root);
        const weekend = meeting.type === "weekend";
        root.dataset.coverType = weekend ? "weekend" : "midweek";
        setText(root, "[data-cover-label]", weekend ? labels.weekendLabel : labels.midweekLabel);
        setText(root, "[data-cover-reading-label]", weekend ? labels.studyText : labels.bibleReading);
        setText(root, "[data-cover-date]", meeting.dateRange);
        setText(root, "[data-cover-scripture]", meeting.bibleReading);
        setText(root, "[data-cover-publication]", meeting.publication?.period || (meeting.type === "weekend" ? (labels.watchtowerStudy || "ESTUDO DE A SENTINELA") : labels.meetingWorkbook));

        const image = root.querySelector("[data-cover-image]");
        if (image) {
            const binding = bindImage(image);
            binding.candidates = coverCandidates(meeting);
            image.alt = weekend ? "Capa da reunião do fim de semana" : "Capa da apostila da reunião";
            showFirstUsable(image);
        }
        fit(root);
        fitText(root);
        window.requestAnimationFrame?.(() => { fit(root); fitText(root); });
    }

    window.MeetingCoverRenderer = Object.freeze({ render, fitText });
}(window, document));
