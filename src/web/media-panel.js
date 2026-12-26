const mediaElements = Object.fromEntries([
    "mediaSource","mediaTitle","mediaUrl","mediaPoster","mediaDialog","mediaForm","mediaSave",
    "mediaPrevious","mediaNext","mediaEdit","mediaDelete","mediaOverview","mediaTitleToggle","mediaTitleLabel","mediaPreview","mediaPreviewTitle","mediaPreviewSource","mediaPreviewToggle","mediaPreviewDetails","mediaDetailsDialog","mediaDetailsTitle","mediaDetailsClose","mediaDetailsCancel","mediaPreviewVisual","mediaPreviewImage","mediaPreviewVideo","mediaShowBtn","mediaShowLabel","mediaShowHint","mediaShowTitleBtn","mediaShowTitleLabel","mediaShowTitleHint",
    "mediaEditorPreview","mediaEditorImagePreview","mediaType","mediaCommonFields","mediaPlaylistFields","mediaRestoreFields","mediaRestoreList","playlistFileInput","mediaImportFileBtn","mediaImportPath","mediaImportBtn","mediaUploadProgress","mediaUploadStatus","mediaOverviewDialog","mediaOverviewForm","mediaOverviewList","mediaOverviewSearch","mediaOverviewSummary","mediaOverviewView","mediaOverviewListView","mediaOverviewGridView","mediaOverviewPagination","mediaOverviewPrevious","mediaOverviewNext","mediaOverviewPageLabel","mediaOverviewRefresh","mediaOverviewSelectDelete","mediaOverviewDeleteCancel","mediaOverviewDelete","mediaOverviewCancel","mediaDeleteConfirm","mediaDeleteConfirmForm","mediaDeleteConfirmSummary","mediaDeleteConfirmCancel","mediaDeleteConfirmClose"
].map(id => [id, document.getElementById(id)]));
let editingMedia = null;
let mediaPreviewTimer;
let mediaEditorSession = 0;
let mediaUploadRequest = null;
let mediaListSignature = "";
let mediaPreviewSelectionId = null;
let playlistReviewItems = [];
let playlistReviewToken = "";
let mediaOverviewDeleteMode = false;
let pendingMediaDeleteIds = [];
let mediaOverviewPage = 0;
const mediaOverviewPageSize = 24;
let mediaOverviewSelectedIds = new Set();
let mediaOverviewViewMode = "list";
let mediaOverviewViewBeforeDelete = "list";
let mediaOverviewRenderSignature = "";
let mediaOverviewQuery = "";
let mediaOverviewTypeFilter = "all";
let mediaOverviewLoadError = false;
let mediaOverviewSession = 0;
let mediaPreviewDetailsSignature = "";
// Group collapse/expand animates the live DOM; a render that rebuilds the
// list mid-animation would cut it (and drop heading focus), so renders
// requested while a group animates are deferred and coalesced until the
// last animation finishes. Keyed by group so several groups can animate
// at once without cutting each other.
const mediaOverviewGroupAnimations = new Map();
let mediaOverviewGroupAnimationToken = 0;
let mediaOverviewRenderDeferred = false;

function mediaPart(item) {
    const program = state?.meeting?.program || [];
    return program.find(part => part?.id === item?.partId)
        || (item?.partId === "weekend-study" ? program.find(part => /-study$/.test(part?.id || "")) : null)
        || null;
}

function mediaContext(item) {
    const part = mediaPart(item);
    const study = part?.study || null;
    const section = item?.sectionTitle || part?.section || "";
    const partTitle = item?.partTitle || part?.title || "";
    const partNumber = item?.partNumber || part?.number || "";
    const partLabel = partNumber && !String(partTitle).trim().startsWith(`${partNumber}.`)
        ? `${partNumber}. ${partTitle}`
        : partTitle;
    const book = item?.bookTitle || study?.book || item?.publicationTitle || "";
    const context = [section, partLabel, book].filter(Boolean);
    const reference = item?.referenceText || "";
    return {
        section,
        part: partTitle,
        partNumber,
        partLabel,
        book,
        reference,
        label: context.join(" · "),
        sectionKey: mediaSectionKey(item),
        group: (item?.role === "song" ? uiText("songs", "Cânticos") : section || item?.groupTitle || book || partTitle || "").trim()
    };
}

function mediaSectionKey(item) {
    if (item?.role === "song") return "songs";
    const part = mediaPart(item);
    const key = String(item?.sectionKey || part?.sectionKey || "neutral").trim().toLowerCase();
    return ["treasures", "ministry", "life", "neutral", "songs"].includes(key) ? key : "neutral";
}

function mediaGroupKey(item) {
    const sectionKey = mediaSectionKey(item);
    if (sectionKey === "songs") return "songs";
    return `section:${sectionKey}`;
}

function mediaGroupStorageKey() {
    const meeting = state?.meeting || {};
    const language = meeting.language || state?.settings?.sourceLanguage || "pt";
    return `panel.media-overview.groups.${language}.${meeting.year || "unknown"}-${meeting.week || "unknown"}-${meeting.type || "unknown"}`;
}

function readCollapsedMediaGroups() {
    try {
        const value = JSON.parse(window.localStorage.getItem(mediaGroupStorageKey()) || "{}");
        return value && typeof value === "object" ? value : {};
    }
    catch (_) { return {}; }
}

function writeCollapsedMediaGroups(groups) {
    try { window.localStorage.setItem(mediaGroupStorageKey(), JSON.stringify(groups)); }
    catch (_) {}
}

function mediaViewStorageKey() {
    return `${mediaGroupStorageKey()}.view.v1`;
}

function readMediaViewMode() {
    try {
        const value = window.localStorage.getItem(mediaViewStorageKey());
        return value === "grid" ? "grid" : "list";
    }
    catch (_) { return "list"; }
}

function writeMediaViewMode(mode) {
    try { window.localStorage.setItem(mediaViewStorageKey(), mode === "grid" ? "grid" : "list"); }
    catch (_) {}
}

function syncMediaViewControls() {
    const forcedList = mediaOverviewDeleteMode;
    const mode = forcedList ? "list" : mediaOverviewViewMode;
    if (mediaElements.mediaOverviewView) mediaElements.mediaOverviewView.hidden = forcedList;
    if (mediaElements.mediaOverviewList) mediaElements.mediaOverviewList.dataset.viewMode = mode;
    for (const button of [mediaElements.mediaOverviewListView, mediaElements.mediaOverviewGridView]) {
        if (!button) continue;
        const active = button.dataset.mediaView === mode;
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
    }
}

const CHEVRON_SVG = '<svg class="ui-collapsible-chevron" viewBox="0 0 16 16" aria-hidden="true"><path d="m4 6 4 4 4-4"/></svg>';

function appendOverviewDetail(container, label, value, rowClass = "") {
    const text = String(value || "").trim();
    if (!container || !text) return;
    const row = document.createElement("div");
    row.className = `media-overview-detail-row ${rowClass}`.trim();
    const name = document.createElement("span");
    name.className = "media-overview-detail-label";
    name.textContent = label;
    const content = document.createElement("span");
    content.className = "media-overview-detail-value";
    content.textContent = text;
    row.append(name, content);
    container.append(row);
}

function mediaIdentity(item) {
    const type = item?.type === "image" ? "image" : "video";
    const url = item?.canonicalUrl || item?.url || item?.sourceId || item?.id || "";
    // A repeated song is a real occurrence, not a duplicate. Other official
    // records can safely collapse when they point to the same media in a part.
    if (item?.role === "song") return `${type}|song|${item.sourceId || item.id || url}`;
    return `${type}|${url}`;
}

// Poster may arrive under different field names depending on the source
// (library, opening song, playlist, fallback part media).
function mediaPosterOf(item) {
    return String(item?.poster || item?.videoPoster || item?.thumbnail
        || item?.thumbnailUrl || item?.posterUrl || item?.image || "").trim();
}

function mediaControlToken(value, fallback = "item") {
    const token = String(value || "").trim().replace(/[^a-zA-Z0-9_-]+/g, "-").replace(/^-+|-+$/g, "");
    return token || fallback;
}

function sortMediaItems(items) {
    return [...items].sort((a, b) => {
        const orderA = Number.isFinite(Number(a?.sortOrder)) ? Number(a.sortOrder) : Number.MAX_SAFE_INTEGER;
        const orderB = Number.isFinite(Number(b?.sortOrder)) ? Number(b.sortOrder) : Number.MAX_SAFE_INTEGER;
        if (orderA !== orderB) return orderA - orderB;
        const sourceA = Number.isFinite(Number(a?.sourceOrder)) ? Number(a.sourceOrder) : Number.MAX_SAFE_INTEGER;
        const sourceB = Number.isFinite(Number(b?.sourceOrder)) ? Number(b.sourceOrder) : Number.MAX_SAFE_INTEGER;
        return sourceA - sourceB;
    });
}

// Playlists and manual media belong to the week (and meeting type) where they were added,
// and to the congregation that added/modified them. Official media/info is
// shared between profiles (same week cache); a custom item with a
// profileId shows only for its owner, so another congregation sees the
// untouched official original instead of the modified copy. Legacy items
// without profileId stay visible until edited (then they gain an owner).
function mediaItemsForActiveWeek(items, meeting, profileId = "") {
    const scope = meeting ? `${String(meeting.year).padStart(4, "0")}-${String(meeting.week).padStart(2, "0")}` : "";
    const type = meeting ? (meeting.type || "midweek") : "";
    return (Array.isArray(items) ? items : []).filter(item => item
        && (!item.scope || !scope || item.scope === scope)
        && (!item.meetingType || !type || item.meetingType === type)
        && (!item.profileId || !profileId || item.profileId === profileId));
}

// Standard song name (Andrey): "Cântico 22. Que venha o reino de Deus!".
function songNumberOfMedia(item) {
    const direct = Number(item?.number) || 0;
    if (direct > 0) return direct;
    const ref = String(item?.sourceId || item?.id || "").match(/^(?:official-)?song:(\d+):(\d+)$/);
    if (ref) return Number(ref[2]) || 0;
    const titled = String(item?.title || "").trim().match(/^(?:cântico|cantico|song)\s+(\d+)/i);
    return titled ? Number(titled[1]) || 0 : 0;
}
function standardSongTitle(item) {
    const number = songNumberOfMedia(item);
    const raw = String(item?.title || "").trim();
    if (!number) return raw;
    const label = /^song\b/i.test(raw) ? "Song" : uiText("song", "Cântico");
    const name = raw
        .replace(/^(?:cântico|cantico|song)\b\s*/i, "")
        .replace(/^\d+\s*(?:[.\-:) ]\s*)?/, "")
        .trim();
    return !name || name.toLowerCase() === label.toLowerCase()
        ? `${label} ${number}`
        : `${label} ${number}. ${name}`;
}
function withStandardSongTitle(item) {
    const songLike = item?.role === "song" || songNumberOfMedia(item) > 0
        && /^(?:cântico|cantico|song)\b/i.test(String(item?.title || "").trim());
    return songLike ? { ...item, title: standardSongTitle(item) } : item;
}

function availableMedia({ includeUnavailable = false } = {}) {
    const custom = sortMediaItems(mediaItemsForActiveWeek(state?.mediaItems, state?.meeting, state?.activeProfileId || ""));
    const overridden = new Set(custom.map(item => item.sourceId).filter(Boolean));
    const derived = Array.isArray(state?.meeting?.mediaLibrary) ? state.meeting.mediaLibrary : [];
    // Chosen opening song: older saved states may have it only in
    // meeting.openingSong, not yet in mediaLibrary — surface it anyway.
    // Same id/sourceId as the library item, so it dedupes when present.
    const opening = state?.meeting?.openingSong;
    const openingUrl = opening?.videoUrl || opening?.url || "";
    const openingItem = opening && Number(opening.number) > 0 && openingUrl ? [{
        id: `official-song:0:${Number(opening.number)}`,
        sourceId: `song:0:${Number(opening.number)}`,
        title: opening.title || `Cântico ${Number(opening.number)}`,
        url: openingUrl,
        poster: opening.videoPoster || opening.poster || "",
        type: "video",
        source: "official",
        role: "song",
        partId: "songs",
        groupId: "songs",
        groupTitle: "Cânticos",
        occurrence: 0,
        duration: Number(opening.duration) || 0,
        editorialOrder: -100,
        sourceOrder: -100,
        sortOrder: -1,
        available: true
    }] : [];
    const fallback = (state?.meeting?.program || []).flatMap((part, index) => {
        const records = Array.isArray(part.media) && part.media.length
            ? part.media
            : [ ...(part.images || []).map(image => ({ ...image, type: "image" })), ...(part.videoUrl ? [{ type: "video", url: part.videoUrl, poster: part.videoPoster }] : []) ];
        const mapped = records.filter(Boolean).map((media, mediaIndex) => {
            const url = media.url || media.path || media.imagePath || "";
            return {
                ...media,
                id: `official-${part.id}:fallback:${mediaIndex}`,
                sourceId: media.sourceId || `${part.id}:fallback:${mediaIndex}`,
                title: media.title || media.description || part.title,
                url,
                poster: media.poster || (media.type === "image" ? url : ""),
                type: media.type === "image" ? "image" : "video",
                source: "official",
                partId: media.partId || part.id,
                sectionKey: media.sectionKey || part.sectionKey || "neutral",
                sortOrder: Number.isFinite(Number(media.sortOrder)) ? Number(media.sortOrder) : index * 100 + mediaIndex,
                available: media.available !== false && Boolean(url),
                warning: media.warning || ""
            };
        });
        if (mapped.length) return mapped;
        const image = part.study?.imagePath || part.imagePath || "";
        return image ? [{ id: `official-${part.id}:image`, sourceId: `${part.id}:image`, title: part.title, url: image, poster: image, type: "image", source: "official", partId: part.id, sortOrder: index * 100, available: true }] : [];
    });
    const official = [];
    const known = new Set();
    const knownIds = new Set();
    // A manually added copy of an official song (same file + number, no
    // sourceId link) must not list the song twice in the overview.
    const customSongKeys = new Set(custom
        .filter(item => songNumberOfMedia(item) > 0)
        .map(item => `${songNumberOfMedia(item)}|${item.canonicalUrl || item.url || ""}`));
    const openingUrlKey = openingUrl && Number(opening?.number) > 0
        ? `${Number(opening.number)}|${openingUrl}` : "";
    for (const item of [...derived, ...openingItem, ...fallback]) {
        if (!item || (!item.id && !item.url) || overridden.has(item.sourceId)) continue;
        // The opening song now syncs into mediaLibrary (same id/sourceId);
        // older library rows may lack sourceId, so dedupe by id and by the
        // occurrence-0 song slot too — never list it twice.
        const key = mediaIdentity(item);
        const idKey = item.id ? String(item.id) : "";
        const openingSlot = item.role === "song" && Number(item.occurrence) === 0;
        // Older libraries list the midweek opening song twice (occurrence
        // 0 + songs[0] at occurrence 1, same number). Weekend Watchtower
        // songs are genuine repeats and stay.
        const openingDuplicate = item.role === "song"
            && state?.meeting?.type !== "weekend"
            && Number(item.occurrence) === 1
            && Number(opening?.number) > 0
            && songNumberOfMedia(item) === Number(opening.number);
        if (openingDuplicate) continue;
        // Same opening song arriving without occurrence/sourceId (older
        // library rows, fallback part media): one listing only. Genuine
        // later repeats carry occurrence >= 2 or a different file.
        const songNumber = songNumberOfMedia(item);
        const itemUrl = item.canonicalUrl || item.url || "";
        if (songNumber > 0 && customSongKeys.has(`${songNumber}|${itemUrl}`)) continue;
        if (openingUrlKey && `${songNumber}|${itemUrl}` === openingUrlKey
            && item !== openingItem[0]
            && Number(item.occurrence) !== 0
            && !(Number(item.occurrence) >= 2)) continue;
        if (known.has(key) || (idKey && knownIds.has(idKey)) || (openingSlot && known.has("opening-song"))) continue;
        known.add(key);
        if (idKey) knownIds.add(idKey);
        if (openingSlot) known.add("opening-song");
        official.push({ ...item, official: true, available: item.available !== false && Boolean(item.url) });
    }
    const officialFirst = state?.settings?.sourceOptions?.officialFirst !== false;
    const visibleOfficial = includeUnavailable ? official : official.filter(item => item.available !== false);
    const ordered = officialFirst
        ? [...sortMediaItems(visibleOfficial), ...custom]
        : [...custom, ...sortMediaItems(visibleOfficial)];
    return ordered.map(withStandardSongTitle);
}

function selectedMedia() {
    return availableMedia().find(item => item.id === mediaElements.mediaSource.value);
}

// Media really on air: visible video/image scene with a live session.
// A residual url (hidden / scene switched) must not turn Exibir into
// Atualizar nor mark an item active.
function mediaOnAir() {
    const ov = state?.overlay || {};
    const video = ov.video || {};
    return Boolean(ov.visible && (ov.mode === "video" || ov.mode === "image")
        && video.url && video.sessionId
        && !["idle", "ended", "error"].includes(String(video.status || "")));
}

function isSelectedMediaActive() {
    const item = selectedMedia();
    const active = state?.overlay?.video;
    if (!item || !mediaOnAir()) return false;
    return active.sourceId ? active.sourceId === item.id : active.url === item.url;
}

function isMediaItemActive(item) {
    const active = state?.overlay?.video;
    if (!item || !mediaOnAir()) return false;
    return active.sourceId ? active.sourceId === item.id : active.url === item.url;
}

function isActiveImage(item) {
    return Boolean(item && item.type === "image" && isMediaItemActive(item));
}

// Heading toggles are state indicators only: the floating show bar is
// the single primary action (Exibir / Exibir título), so the heading
// switch mirrors state without being a second, competing control.
function renderMediaTitleToggle() {
    const toggle = mediaElements.mediaTitleToggle;
    const label = mediaElements.mediaTitleLabel;
    if (!toggle) return;
    const item = selectedMedia();
    const visible = isActiveImage(item) && state?.overlay?.video?.showTitle === true;
    toggle.disabled = true;
    toggle.checked = visible;
    toggle.setAttribute("aria-checked", String(visible));
    if (label) label.textContent = visible ? uiText("imageTitleOn", "Título visível") : uiText("imageTitleOff", "Título oculto");
}

// Finder (lank) links resolve on selection, not on play: warm the
// server cache and keep the direct URL/poster for the visual preview.
// Warm cache: 30 min TTL (signed URLs expire), keyed by language +
// quality (the server resolves per written language/quality, so a
// settings change must not reuse the old file), and a failure cooldown
// so a broken link is not re-POSTed on every render.
const LANK_WARM_TTL_MS = 30 * 60 * 1000;
const LANK_WARM_COOLDOWN_MS = 60 * 1000;
const resolvedLankMedia = new Map(); // key -> { resolved, at }
const pendingLankMedia = new Set();
const failedLankMedia = new Map(); // key -> failedAt
function isFinderLink(url) {
    return /[?&]lank=/.test(String(url || ""));
}
function lankWarmKey(url) {
    const language = state?.settings?.sourceLanguage || state?.meeting?.language || "pt";
    const quality = state?.settings?.videoQuality || "720p";
    return `${language}|${quality}|${url}`;
}
function freshLankResolved(url) {
    const key = lankWarmKey(url);
    const entry = resolvedLankMedia.get(key);
    if (!entry) return null;
    if (Date.now() - entry.at > LANK_WARM_TTL_MS) {
        resolvedLankMedia.delete(key);
        return null;
    }
    return entry.resolved;
}
function warmSelectedLank(item) {
    const url = String(item?.url || "");
    if (!isFinderLink(url)) return;
    const key = lankWarmKey(url);
    if (freshLankResolved(url) || pendingLankMedia.has(key)) return;
    if (Date.now() - (failedLankMedia.get(key) || 0) < LANK_WARM_COOLDOWN_MS) return;
    pendingLankMedia.add(key);
    request("/api/video", { method: "POST", body: JSON.stringify({ action: "resolve", url }) })
        .then((result) => {
            if (result?.resolved?.url) {
                resolvedLankMedia.set(key, { resolved: result.resolved, at: Date.now() });
                failedLankMedia.delete(key);
                if (selectedMedia()?.url === url) renderMediaSource();
            } else {
                failedLankMedia.set(key, Date.now());
            }
        })
        .catch(() => { failedLankMedia.set(key, Date.now()); })
        .finally(() => pendingLankMedia.delete(key));
}

// Visual preview of the selected media (image, or muted video metadata
// frame/poster). Preloads the selected file before it goes on air.
function renderMediaPreviewVisual(item) {
    const visual = mediaElements.mediaPreviewVisual;
    const image = mediaElements.mediaPreviewImage;
    const video = mediaElements.mediaPreviewVideo;
    if (!visual || !image || !video) return;
    visual.title = uiText("mediaPreviewDblClickHint", "Clique duas vezes para exibir no OBS");
    const resolved = item ? freshLankResolved(String(item.url || "")) : null;
    // Local copy wins over online in the preview too (backend exposes
    // playbackUrl/localUrl when the file was downloaded).
    const url = item?.localUrl || item?.playbackUrl || resolved?.url || item?.url || "";
    const poster = resolved?.poster || item?.poster || "";
    const usable = Boolean(item && item.available !== false && url && !isFinderLink(url));
    visual.hidden = !usable;
    if (!usable) {
        image.hidden = true; image.removeAttribute("src");
        video.hidden = true; video.removeAttribute("src"); video.removeAttribute("poster");
        return;
    }
    if (item.type === "image") {
        video.hidden = true; video.removeAttribute("src"); video.removeAttribute("poster");
        image.hidden = false;
        if (image.getAttribute("src") !== url) image.src = url;
        image.alt = item.title || "";
    } else {
        image.hidden = true; image.removeAttribute("src");
        video.hidden = false;
        if (poster && video.getAttribute("poster") !== poster) video.poster = poster;
        else if (!poster) video.removeAttribute("poster");
        if (video.getAttribute("src") !== url) { video.src = url; video.load(); }
    }
}

// Floating show bar: the single primary media action (scene-button
// pattern, same model as the remote). Labels name the current state.
function renderMediaShowBar(item, active) {
    const show = mediaElements.mediaShowBtn;
    const title = mediaElements.mediaShowTitleBtn;
    if (!show || !title) return;
    show.disabled = !item || item.available === false || !item.url;
    show.classList.toggle("is-active", active);
    show.setAttribute("aria-pressed", String(active));
    // Arrows/select only choose while something is on air (lower-third
    // pattern): Exibir becomes Atualizar and swaps the output on click.
    const pendingUpdate = Boolean(!active && item && mediaOnAir());
    show.classList.toggle("is-pending-update", pendingUpdate);
    if (mediaElements.mediaShowLabel) {
        mediaElements.mediaShowLabel.textContent = active
            ? uiText("onAir", "No ar")
            : pendingUpdate ? uiText("updateOnAir", "Atualizar") : uiText("show", "Exibir");
    }
    if (mediaElements.mediaShowHint) {
        mediaElements.mediaShowHint.textContent = active
            ? uiText("clickToHide", "Clique para tirar do ar")
            : pendingUpdate
                ? uiText("clickToUpdateOnAir", "Clique para trocar o que está no ar")
                : item?.title || uiText("selectedMediaOnObs", "Mídia selecionada no OBS");
    }
    const isImage = item?.type === "image" && item.available !== false && Boolean(item.url);
    const titleOn = Boolean(active && isImage && state?.overlay?.video?.showTitle === true);
    title.disabled = !isImage;
    title.classList.toggle("is-active", titleOn);
    title.setAttribute("aria-pressed", String(titleOn));
    if (mediaElements.mediaShowTitleLabel) {
        mediaElements.mediaShowTitleLabel.textContent = titleOn
            ? uiText("imageTitleOn", "Título visível") : uiText("showMediaTitle", "Exibir título");
    }
    if (mediaElements.mediaShowTitleHint) {
        mediaElements.mediaShowTitleHint.textContent = !isImage
            ? uiText("titleOnlyForImages", "Só para imagens")
            : titleOn ? uiText("imageTitleOn", "Título visível") : uiText("imageTitleOff", "Título oculto");
    }
}

async function setActiveImageTitle(visible, item = selectedMedia()) {
    if (!item || item.type !== "image" || item.available === false || !item.url) return null;
    if (!isMediaItemActive(item)) {
        const next = await videoAction("play", item);
        if (!next?.overlay?.video?.sessionId) return null;
    }
    const sessionId = state?.overlay?.video?.sessionId;
    if (!sessionId || state?.overlay?.video?.mediaType !== "image") return null;
    return videoAction("setTitle", { visible: Boolean(visible), sessionId });
}

function renderMediaSource() {
    // Called during initial polling after this script has initialized.
    const items = availableMedia();
    const signature = JSON.stringify(items);
    if (signature !== mediaListSignature) {
        const previous = mediaElements.mediaSource.value;
        const options = items.map(item => {
            const context = mediaContext(item);
            const label = [context.label, item.title || uiText("untitled", "Sem título")].filter(Boolean).join(" · ");
            const option = new Option(`${item.type === "image" ? uiText("image", "Imagem") : uiText("video", "Vídeo")} · ${label}`, item.id);
            option.disabled = item.official && item.available === false;
            if (item.warning) option.textContent += ` · ${item.warning}`;
            return option;
        });
        mediaElements.mediaSource.replaceChildren(...options);
        if (items.some(item => item.id === previous)) mediaElements.mediaSource.value = previous;
        mediaListSignature = signature;
    }
    const item = selectedMedia();
    const selectionChanged = mediaPreviewSelectionId !== null && mediaPreviewSelectionId !== (item?.id || "");
    mediaPreviewSelectionId = item?.id || "";
    const itemUrl = String(item?.url || "");
    const context = item ? mediaContext(item) : null;
    mediaElements.mediaPreview.dataset.section = context?.sectionKey || "neutral";
    mediaElements.mediaPreviewTitle.textContent = item?.title || uiText("noMedia", "Nenhuma mídia selecionada");
    mediaElements.mediaPreviewSource.textContent = item ? (item.warning || [context.label, itemUrl.startsWith("/cache/") ? uiText("localFileReady", "Arquivo local · pronto para uso") : item.official ? uiText("officialMaterial", "Material oficial") : item.type === "image" ? uiText("imageLink", "Link de imagem") : uiText("videoLink", "Link de vídeo")].filter(Boolean).join(" · ")) : uiText("addMediaHelp", "Adicione uma mídia ou escolha um material oficial.");
    mediaElements.mediaEdit.disabled = !item;
    mediaElements.mediaDelete.disabled = !item;
    mediaElements.mediaPrevious.disabled = items.length < 2;
    mediaElements.mediaNext.disabled = items.length < 2;
    const active = isSelectedMediaActive();
    renderMediaTitleToggle();
    renderMediaShowBar(item, active);
    renderMediaPreviewVisual(item);
    warmSelectedLank(item);
    renderMediaPreviewDetails(item, context, selectionChanged);
    if (selectionChanged && mediaElements.mediaPreview) {
        if (!window.PanelMotion?.mediaSelection(mediaElements.mediaPreview)) {
            mediaElements.mediaPreview.classList.remove("is-changing");
            void mediaElements.mediaPreview.offsetWidth;
            mediaElements.mediaPreview.classList.add("is-changing");
            window.setTimeout(() => mediaElements.mediaPreview.classList.remove("is-changing"), 240);
        }
    }
}

function fillMediaDetails(item, context) {
    const details = mediaElements.mediaPreviewDetails;
    if (!details) return;
    details.replaceChildren();
    if (mediaElements.mediaDetailsTitle) {
        mediaElements.mediaDetailsTitle.textContent = item?.title || uiText("noMedia", "Nenhuma mídia selecionada");
    }
    if (!item) return;
    appendMediaDetailVisual(details, item);
    appendOverviewDetail(details, uiText("mediaDetails", "Media details"), item.description || item.title);
    appendOverviewDetail(details, uiText("mediaAvailability", "Availability"), mediaAvailabilityText(item));
    appendOverviewDetail(details, uiText("mediaTypeLabel", "Type"), item.type === "image" ? uiText("image", "Image") : uiText("video", "Video"));
    appendOverviewDetail(details, uiText("mediaPublication", "Publication"), context?.book || item.publicationTitle);
    appendOverviewDetail(details, uiText("mediaReference", "Reference"), context?.reference);
    const origin = item.sourceUrl || item.canonicalUrl || item.url || "";
    const isPath = /^\/(cache|storage)\//.test(origin) || /^[a-z]:\\/i.test(origin);
    appendOverviewDetail(details, uiText("mediaOrigin", "Origin"), origin, isPath ? "is-path" : "");
}

function mediaAvailabilityText(item) {
    if (item.available === false) return uiText("unavailable", "Unavailable");
    if (item.downloaded || item.localUrl) return uiText("localCopyReady", "Cópia local pronta");
    return item.warning || uiText("available", "Available");
}

// Image/poster large, together with the description — same pairing the
// selected-media preview already offers outside the overview.
function appendMediaDetailVisual(container, item) {
    const src = item.type === "image"
        ? (item.localUrl || item.playbackUrl || item.url)
        : item.poster;
    if (!src) return;
    const figure = document.createElement("figure");
    figure.className = "media-detail-visual";
    figure.style.cssText = "grid-column:1/-1;margin:0";
    const img = document.createElement("img");
    img.src = src;
    img.alt = item.title || "";
    img.loading = "lazy";
    img.decoding = "async";
    img.style.cssText = "display:block;width:100%;max-height:min(46vh,520px);object-fit:contain;border-radius:10px;background:rgba(0,0,0,.18)";
    img.addEventListener("error", () => figure.remove(), { once: true });
    figure.append(img);
    container.append(figure);
}

function renderMediaPreviewDetails(item, context, selectionChanged) {
    const details = mediaElements.mediaPreviewDetails;
    const toggle = mediaElements.mediaPreviewToggle;
    if (!details || !toggle) return;
    const detailsSignature = item ? JSON.stringify([item.id, item.description, item.title, item.type, item.warning, item.available, context?.book, context?.reference, item.sourceUrl, item.canonicalUrl, item.url]) : "";
    if (detailsSignature === mediaPreviewDetailsSignature && !selectionChanged) return;
    mediaPreviewDetailsSignature = detailsSignature;
    toggle.disabled = !item;
    fillMediaDetails(item, context);
}

function openOverviewMediaDetails(item, context, trigger) {
    if (!mediaElements.mediaDetailsDialog) return;
    // The modal is shared with the selected-media details: invalidate
    // its signature so reopening the selected details re-renders that
    // item instead of showing this overview item.
    mediaPreviewDetailsSignature = "";
    fillMediaDetails(item, context);
    showDialog(mediaElements.mediaDetailsDialog, trigger);
}

function toggleMediaPreviewDetails(event) {
    // Detalhes é modal padrão do app (X/Esc/backdrop, foco devolvido),
    // não um expansível dentro do card: descrição longa não empurra
    // mais a barra Exibir para fora do card.
    const item = selectedMedia();
    if (!item || !mediaElements.mediaDetailsDialog) return;
    renderMediaPreviewDetails(item, mediaContext(item), true);
    showDialog(mediaElements.mediaDetailsDialog, event?.currentTarget || mediaElements.mediaPreviewToggle);
}

const foldSearch = (value) => String(value || "").normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "").toLocaleLowerCase();
function mediaOverviewFilteredItems() {
    const query = foldSearch(mediaOverviewQuery.trim());
    return availableMedia().filter(item => {
        if (mediaOverviewTypeFilter !== "all" && item.type !== mediaOverviewTypeFilter) return false;
        if (!query) return true;
        const context = mediaContext(item);
        return foldSearch([item.title, item.description, context.label, context.reference].join(" ")).includes(query);
    });
}

function cancelMediaOverviewGroupAnimations() {
    mediaOverviewGroupAnimationToken += 1;
    mediaOverviewGroupAnimations.clear();
    mediaOverviewRenderDeferred = false;
}

function toggleMediaOverviewGroup(groupKey) {
    const list = mediaElements.mediaOverviewList;
    if (!list) return;
    const nextGroups = readCollapsedMediaGroups();
    const collapsing = nextGroups[groupKey] !== true;
    nextGroups[groupKey] = collapsing;
    writeCollapsedMediaGroups(nextGroups);
    const selector = `[data-media-group="${CSS.escape(groupKey)}"]`;
    const headings = [...list.querySelectorAll(`button.media-overview-group${selector}`)];
    // Search/filter ignores collapsed groups so matches are never hidden:
    // persist the preference only and keep aria-expanded matching the
    // visible (expanded) state until the filter clears and a render applies it.
    if (mediaOverviewQuery || mediaOverviewTypeFilter !== "all") {
        headings.forEach(heading => heading.setAttribute("aria-expanded", "true"));
        // Nothing visibly changes while filtering, so say the preference
        // was saved and applies once the search/filter clears.
        const english = String(interfaceLocale()).toLowerCase().startsWith("en");
        const hint = collapsing
            ? (english ? "Section collapsed: applies once the search/filter clears."
                       : "Seção recolhida: vale quando a busca/filtro limpar.")
            : (english ? "Section expanded: applies once the search/filter clears."
                       : "Seção expandida: vale quando a busca/filtro limpar.");
        // Kit tooltip strips title into _uiTooltipText at render:
        // update both, or the tooltip stays the generic toggle hint.
        headings.forEach(heading => {
            heading.title = hint;
            heading.dataset.uiTooltip = hint;
            heading._uiTooltipText = hint;
        });
        notify(hint, "info");
        return;
    }
    headings.forEach(heading => heading.setAttribute("aria-expanded", String(!collapsing)));
    // Toggle in place instead of rebuilding: rebuilding (now, or from a
    // concurrent SSE/search render) replaces the animating nodes and cuts
    // the collapse/expand. Renders are deferred while this runs (see
    // renderMediaOverview) and applied once, with the latest state, after.
    const blocks = [...list.querySelectorAll(`${selector} .media-overview-group-items`)];
    const token = ++mediaOverviewGroupAnimationToken;
    mediaOverviewGroupAnimations.set(groupKey, token);
    let duration = 0;
    if (collapsing) {
        for (const block of blocks) {
            // Inert from the first frame: content leaving the screen must
            // not stay focusable/clickable during the exit animation.
            block.inert = true;
            duration = Math.max(duration, window.PanelMotion?.collapseCard(block) || 0);
            if (!window.PanelMotion) block.hidden = true;
        }
    } else {
        for (const block of blocks) {
            block.inert = false;
            block.hidden = false;
            block.querySelectorAll("[data-media-card]").forEach(row => {
                row.hidden = false;
                row.classList.remove("is-collapsed");
            });
            if (window.PanelMotion?.expandCard(block, true)) {
                duration = Math.max(duration, Math.round((window.PanelMotion.policy?.standard || 0.24) * 1000));
            }
        }
    }
    window.setTimeout(() => {
        if (mediaOverviewGroupAnimations.get(groupKey) !== token) return; // re-toggled
        mediaOverviewGroupAnimations.delete(groupKey);
        if (collapsing) {
            list.querySelectorAll(`${selector} .media-overview-group-items`).forEach(block => {
                block.hidden = true;
                block.querySelectorAll("[data-media-card]").forEach(row => {
                    row.hidden = true;
                    row.classList.add("is-collapsed");
                });
            });
        }
        if (!mediaOverviewGroupAnimations.size && mediaOverviewRenderDeferred) {
            mediaOverviewRenderDeferred = false;
            renderMediaOverview();
        }
    }, duration ? duration + 32 : 0);
}

function renderMediaOverview() {
    const list = mediaElements.mediaOverviewList;
    if (!list) return;
    if (mediaOverviewGroupAnimations.size) {
        mediaOverviewRenderDeferred = true;
        return;
    }
    const selectedIds = mediaOverviewSelectedIds;
    mediaElements.mediaOverviewDialog.dataset.mode = mediaOverviewDeleteMode ? "delete" : "browse";
    if (!mediaOverviewDeleteMode && mediaOverviewViewMode !== "grid") mediaOverviewViewMode = "list";
    syncMediaViewControls();
    const allItems = availableMedia();
    const items = mediaOverviewFilteredItems();
    const removableIds = new Set(items.filter(item => !item.official && item.available !== false && item.url).map(item => item.id));
    // Selection only ever covers what the current filter shows: hidden
    // selections are dropped so counter, button and deletion agree.
    for (const id of [...selectedIds]) if (!removableIds.has(id)) selectedIds.delete(id);
    const selectedRemovableCount = [...selectedIds].filter(id => removableIds.has(id)).length;
    const summaryKey = mediaOverviewDeleteMode ? "mediaOverviewDeleteMode" : "mediaOverviewSummary";
    const summaryFallback = mediaOverviewDeleteMode ? "Selecione somente mídias externas para excluir." : "{count} mídia(s) disponível(is). Abra a exclusão para selecionar itens externos.";
    mediaElements.mediaOverviewSummary.textContent = uiTextFormat(summaryKey, summaryFallback, { count: items.length });
    mediaElements.mediaOverviewSelectDelete.hidden = mediaOverviewDeleteMode;
    mediaElements.mediaOverviewDeleteCancel.hidden = !mediaOverviewDeleteMode;
    mediaElements.mediaOverviewDelete.hidden = !mediaOverviewDeleteMode;
    mediaElements.mediaOverviewDelete.disabled = !mediaOverviewDeleteMode || selectedRemovableCount === 0;
    const pageCount = Math.max(1, Math.ceil(items.length / mediaOverviewPageSize));
    mediaOverviewPage = Math.max(0, Math.min(mediaOverviewPage, pageCount - 1));
    const pageStart = mediaOverviewPage * mediaOverviewPageSize;
    const pageItems = items.slice(pageStart, pageStart + mediaOverviewPageSize);
    if (mediaElements.mediaOverviewPagination) {
        mediaElements.mediaOverviewPagination.hidden = pageCount <= 1;
        mediaElements.mediaOverviewPrevious.disabled = mediaOverviewPage <= 0;
        mediaElements.mediaOverviewNext.disabled = mediaOverviewPage >= pageCount - 1;
        mediaElements.mediaOverviewPageLabel.textContent = uiTextFormat("pageOf", `Página ${mediaOverviewPage + 1} de ${pageCount}`, { page: mediaOverviewPage + 1, pages: pageCount });
    }
    // Search/filter ignores collapsed groups so matches are never hidden.
    const collapsedGroups = (mediaOverviewQuery || mediaOverviewTypeFilter !== "all")
        ? {} : readCollapsedMediaGroups();
    const renderSignature = JSON.stringify({
        meeting: [state?.meeting?.year, state?.meeting?.week, state?.meeting?.type, state?.activeProfileId],
        mode: mediaOverviewDeleteMode ? "delete" : "browse",
        view: mediaOverviewDeleteMode ? "list" : mediaOverviewViewMode,
        page: mediaOverviewPage,
        selected: [...selectedIds].sort(),
        query: mediaOverviewQuery,
        typeFilter: mediaOverviewTypeFilter,
        loadError: mediaOverviewLoadError,
        total: allItems.length,
        collapsed: collapsedGroups,
        items: pageItems.map(item => [
            item.id,
            item.type,
            item.url,
            item.poster,
            item.title,
            item.available,
            item.warning,
            item.official,
            isMediaItemActive(item),
            item.type === "image" && isMediaItemActive(item) ? state?.overlay?.video?.showTitle === true : false
        ])
    });
    if (renderSignature === mediaOverviewRenderSignature) return;
    // Rebuilding the list (e.g. after "Exibir no OBS") must not throw the
    // operator back to the top or drop focus from the button they pressed.
    const preservedScrollTop = list.scrollTop;
    const preservedFocusId = list.contains(document.activeElement) ? document.activeElement.id || "" : "";
    const firstRender = !mediaOverviewRenderSignature;
    const restoreListPosition = () => {
        if (preservedScrollTop && Math.abs(list.scrollTop - preservedScrollTop) > 1) {
            list.scrollTop = preservedScrollTop;
        }
        if (preservedFocusId && (document.activeElement === document.body || !document.activeElement)) {
            document.getElementById(preservedFocusId)?.focus({ preventScroll: true });
        }
    };
    if (!pageItems.length) {
        const empty = document.createElement("div");
        empty.className = "ui-empty-state media-overview-empty";
        empty.setAttribute("role", mediaOverviewLoadError ? "alert" : "status");
        const icon = document.createElementNS("http://www.w3.org/2000/svg", "svg");
        icon.setAttribute("viewBox", "0 0 16 16");
        icon.setAttribute("aria-hidden", "true");
        icon.innerHTML = mediaOverviewLoadError
            ? '<circle cx="8" cy="8" r="6"/><path d="M8 5v3.5M8 11h.01"/>'
            : '<rect x="2" y="3" width="12" height="10" rx="1"/><circle cx="5.5" cy="6.5" r="1.2"/><path d="m3 12 3.5-3.5 2.5 2.5 2-2L14 12"/>';
        const text = document.createElement("p");
        text.textContent = mediaOverviewLoadError
            ? uiText("mediaOverviewError", "Não foi possível verificar os arquivos. Tente novamente.")
            : allItems.length
                ? uiText("mediaOverviewNoResults", "Nenhuma mídia encontrada para essa busca.")
                : uiText("mediaOverviewEmpty", "Nenhuma mídia nesta reunião ainda.");
        empty.append(icon, text);
        list.replaceChildren(empty);
        mediaOverviewRenderSignature = renderSignature;
        restoreListPosition();
        return;
    }
    const fragment = document.createDocumentFragment();
    const renderedGroupHeadings = new Set();
    const groupsBeforePage = new Set(items.slice(0, pageStart).map(mediaGroupKey));
    let currentGroupBlock = null;
    let groupRun = 0;
    for (const item of pageItems) {
        const context = mediaContext(item);
        const sectionKey = context.sectionKey;
        const groupKey = mediaGroupKey(item);
        const isSong = item?.role === "song";
        if (!currentGroupBlock || currentGroupBlock.dataset.mediaGroup !== groupKey) {
            const groupBlock = document.createElement("section");
            groupBlock.className = "media-overview-group-block";
            groupBlock.dataset.section = sectionKey;
            groupBlock.dataset.mediaGroup = groupKey;
            groupBlock.dataset.mediaGroupRun = String(groupRun++);
            groupBlock.setAttribute("aria-label", context.section || context.group || uiText("section", "Seção"));
            const groupItems = document.createElement("div");
            groupItems.className = "media-overview-group-items";
            groupItems.id = `media-overview-group-items-${mediaControlToken(groupKey)}-${groupRun}`;
            const continuation = groupsBeforePage.has(groupKey) && !renderedGroupHeadings.has(groupKey);
            if (!renderedGroupHeadings.has(groupKey)) {
                // Astryx Collapsible header for every group (songs included):
                // label + centered chevron SVG, aria-expanded/controls, persisted.
                const heading = document.createElement("button");
                heading.className = "media-overview-group";
                heading.dataset.section = sectionKey;
                heading.dataset.mediaGroup = groupKey;
                // Stable id so a rebuild restores focus to the heading
                // (renderMediaOverview preserves focus by element id).
                heading.id = `media-overview-group-toggle-${mediaControlToken(groupKey)}`;
                const collapsed = collapsedGroups[groupKey] === true;
                heading.type = "button";
                heading.setAttribute("aria-expanded", String(!collapsed));
                heading.setAttribute("aria-controls", groupItems.id);
                heading.title = uiText("toggleMediaGroup", "Expandir ou recolher seção");
                if (continuation) heading.classList.add("is-continuation");
                const headingLabel = document.createElement("span");
                headingLabel.className = "media-overview-group-label";
                headingLabel.textContent = [isSong ? (context.group || uiText("songs", "Cânticos")) : (context.section || context.group || uiText("section", "Seção")), continuation ? uiText("continued", "continuação") : ""].filter(Boolean).join(" · ");
                heading.append(headingLabel);
                heading.insertAdjacentHTML("beforeend", CHEVRON_SVG);
                renderedGroupHeadings.add(groupKey);
                heading.addEventListener("click", event => {
                    event.stopPropagation();
                    toggleMediaOverviewGroup(groupKey);
                });
                groupBlock.append(heading);
            }
            groupItems.hidden = collapsedGroups[groupKey] === true;
            groupItems.inert = groupItems.hidden;
            groupBlock.append(groupItems);
            fragment.append(groupBlock);
            currentGroupBlock = groupBlock;
        }
        const groupItems = currentGroupBlock.querySelector(".media-overview-group-items");
        const row = document.createElement("article");
        row.className = "media-overview-item";
        row.dataset.mediaCard = "true";
        row.dataset.mediaId = String(item.id);
        row.dataset.section = sectionKey;
        row.dataset.mediaGroup = groupKey;
        const collapsed = collapsedGroups[groupKey] === true;
        row.hidden = collapsed;
        row.classList.toggle("is-collapsed", collapsed);
        row.classList.toggle("is-active", isMediaItemActive(item));
        const check = document.createElement("input");
        check.type = "checkbox";
        check.id = `media-overview-item-${mediaControlToken(item.id)}`;
        check.name = "mediaOverviewSelection";
        check.value = item.id;
        check.hidden = !mediaOverviewDeleteMode;
        check.disabled = !mediaOverviewDeleteMode || Boolean(item.official || item.available === false || !item.url);
        check.checked = mediaOverviewDeleteMode && !check.disabled && selectedIds.has(item.id);
        // Multi-selection keeps the styled native checkbox (no switch).
        check.setAttribute("data-ui-native", "");
        check.setAttribute("aria-label", uiTextFormat("selectMediaForDeletion",
            `Selecionar ${item.title || uiText("untitled", "Sem título")} para exclusão`,
            { title: item.title || uiText("untitled", "Sem título") }));
        check.addEventListener("click", event => event.stopPropagation());
        check.addEventListener("change", event => {
            if (event.currentTarget.checked) selectedIds.add(item.id);
            else selectedIds.delete(item.id);
            mediaElements.mediaOverviewDelete.disabled = !mediaOverviewDeleteMode || [...selectedIds].some(id => removableIds.has(id)) === false;
        });
        const poster = mediaPosterOf(item);
        const localVideo = item.type !== "image"
            ? (item.localUrl || item.playbackUrl || (String(item.url || "").startsWith("/cache/") ? item.url : ""))
            : "";
        const preview = item.url && (item.type === "image" || poster)
            ? document.createElement("img")
            : localVideo ? document.createElement("video") : document.createElement("span");
        preview.className = "media-overview-preview";
        if (preview instanceof HTMLVideoElement) {
            // No poster: show a real frame from the local copy instead of
            // a placeholder. Metadata only, muted, never plays.
            preview.classList.add("is-video-thumb");
            preview.muted = true;
            preview.playsInline = true;
            preview.preload = "metadata";
            preview.setAttribute("aria-hidden", "true");
            preview.tabIndex = -1;
            preview.src = `${localVideo}#t=0.1`;
            preview.addEventListener("error", () => {
                const fallback = document.createElement("span");
                fallback.className = "media-overview-preview is-placeholder";
                fallback.innerHTML = '<svg viewBox="0 0 16 16" aria-hidden="true"><rect x="2" y="3.5" width="12" height="9" rx="1"/><path d="m6.8 6 3.4 2-3.4 2Z"/></svg>';
                preview.replaceWith(fallback);
            }, { once: true });
        }
        else if (preview instanceof HTMLImageElement) {
            preview.src = item.type === "image" ? (item.localUrl || item.playbackUrl || item.url || poster) : poster;
            preview.alt = item.title || context.reference || "";
            preview.loading = "lazy";
            preview.decoding = "async";
            preview.addEventListener("error", () => {
                const fallback = document.createElement("span");
                fallback.className = "media-overview-preview";
                fallback.classList.add("is-placeholder");
                fallback.innerHTML = '<svg viewBox="0 0 16 16" aria-hidden="true"><rect x="2" y="3" width="12" height="10" rx="1"/><path d="m4 12 8-8"/></svg>';
                fallback.title = uiText("unavailable", "Indisponível");
                preview.replaceWith(fallback);
            }, { once: true });
        }
        else {
            preview.classList.add("is-placeholder");
            preview.innerHTML = item.type === "video"
                ? '<svg viewBox="0 0 16 16" aria-hidden="true"><rect x="2" y="3.5" width="12" height="9" rx="1"/><path d="m6.8 6 3.4 2-3.4 2Z"/></svg>'
                : '<svg viewBox="0 0 16 16" aria-hidden="true"><rect x="2" y="3" width="12" height="10" rx="1"/><circle cx="5.5" cy="6.5" r="1.2"/><path d="m3 12 3.5-3.5 2.5 2.5 2-2L14 12"/></svg>';
            preview.title = item.type === "video" ? uiText("videoNoPoster", "Vídeo sem miniatura") : uiText("unavailable", "Indisponível");
        }
        const copy = document.createElement("span");
        copy.className = "media-overview-copy";
        if (context.section || context.partLabel || context.book) {
            const contextLine = document.createElement("small");
            contextLine.className = "media-overview-context";
            contextLine.dataset.section = sectionKey;
            const contextValues = new Set();
            for (const [className, value] of [["media-overview-section", context.section], ["media-overview-part", context.partLabel], ["media-overview-book", context.book]]) {
                const text = String(value || "").trim();
                if (!text || contextValues.has(text)) continue;
                contextValues.add(text);
                const piece = document.createElement("span");
                piece.className = className;
                piece.textContent = text;
                contextLine.append(piece);
            }
            copy.append(contextLine);
        }
        const title = document.createElement("strong");
        title.className = "media-overview-title";
        title.textContent = item.title || uiText("untitled", "Sem título");
        const detail = document.createElement("small");
        detail.className = "media-overview-detail";
        detail.textContent = item.warning || `${item.type === "image" ? uiText("image", "Imagem") : uiText("video", "Vídeo")} · ${item.source || uiText("official", "Oficial")}`;
        copy.append(title);
        if (context.reference && context.reference !== item.title) {
            const reference = document.createElement("small");
            reference.className = "media-overview-reference";
            reference.textContent = `(${context.reference})`;
            copy.append(reference);
        }
        copy.append(detail);
        const badges = document.createElement("span");
        badges.className = "media-overview-badges";
        const badgeTexts = [
            isMediaItemActive(item) ? uiText("mediaBadgeActive", "No ar") : "",
            item.official ? uiText("mediaBadgeOfficial", "Oficial") : uiText("mediaBadgeExternal", "Externa"),
            item.available === false ? uiText("unavailable", "Indisponível") : ""
        ].filter(Boolean);
        for (const badgeText of badgeTexts) {
            const badge = document.createElement("span");
            badge.className = "media-overview-badge";
            if (badgeText === uiText("mediaBadgeActive", "No ar")) badge.classList.add("is-active");
            badge.textContent = badgeText;
            badges.append(badge);
        }
        copy.append(badges);
        const trigger = document.createElement("button");
        trigger.type = "button";
        trigger.className = "media-overview-card-trigger";
        trigger.id = `media-overview-trigger-${mediaControlToken(item.id)}`;
        trigger.dataset.mediaCardTrigger = "true";
        trigger.setAttribute("aria-haspopup", "dialog");
        trigger.setAttribute("aria-label", `${uiText("expandMediaDetails", "View details")}: ${item.title || uiText("untitled", "Untitled")}`);
        if (mediaOverviewDeleteMode) trigger.tabIndex = -1;
        trigger.append(preview, copy);
        // One path to details: the modal (image + description), like
        // Mostrar mídias. Single click opens it, double click plays —
        // hold the single click briefly so a double click does not
        // flash the modal first. Keyboard (detail 0) is immediate.
        let overviewClickTimer = 0;
        trigger.addEventListener("click", event => {
            event.stopPropagation();
            if (mediaOverviewDeleteMode) return;
            if (event.detail === 0) { openOverviewMediaDetails(item, context, trigger); return; }
            if (event.detail > 1) { window.clearTimeout(overviewClickTimer); return; }
            window.clearTimeout(overviewClickTimer);
            overviewClickTimer = window.setTimeout(
                () => openOverviewMediaDetails(item, context, trigger), 280);
        });
        trigger.addEventListener("dblclick", event => {
            event.stopPropagation();
            window.clearTimeout(overviewClickTimer);
            if (!mediaOverviewDeleteMode && item.available !== false && item.url) void videoAction("play", item);
        });
        const active = isMediaItemActive(item);
        const actions = document.createElement("span");
        actions.className = "media-overview-actions";
        if (!mediaOverviewDeleteMode) {
            const show = document.createElement("button");
            show.type = "button";
            show.className = "button button-modal-save media-overview-show";
            show.classList.toggle("is-active", active);
            show.setAttribute("aria-pressed", String(active));
            show.textContent = active
                ? uiText("onAirClickHide", "No ar · clique para ocultar")
                : mediaOnAir()
                    ? uiText("updateOnObs", "Atualizar no OBS")
                    : uiText("showOnObs", "Exibir no OBS");
            show.disabled = item.available === false || !item.url;
            show.addEventListener("click", async event => {
                event.stopPropagation();
                await videoAction(active ? "stop" : "play", item);
                renderMediaOverview();
            });
            actions.append(show);
            if (item.type === "image") {
                const titleToggle = document.createElement("button");
                titleToggle.type = "button";
                titleToggle.className = "button button-secondary media-overview-title-toggle";
                const titleActive = isActiveImage(item) && state?.overlay?.video?.showTitle === true;
                titleToggle.setAttribute("aria-pressed", String(titleActive));
                titleToggle.textContent = titleActive
                    ? uiText("imageTitleOn", "Título visível")
                    : isActiveImage(item)
                        ? uiText("imageTitleOff", "Título oculto")
                        : uiText("showMediaTitle", "Exibir título");
                titleToggle.title = uiText("toggleImageTitle", "Mostrar ou ocultar o título da imagem");
                // Same as outside the modal: title works off air too
                // (setActiveImageTitle puts the image on, then titles).
                titleToggle.disabled = item.available === false || !item.url;
                titleToggle.addEventListener("click", async event => {
                    event.stopPropagation();
                    titleToggle.disabled = true;
                    titleToggle.setAttribute("aria-busy", "true");
                    try {
                        await setActiveImageTitle(!titleActive, item);
                    }
                    finally {
                        titleToggle.removeAttribute("aria-busy");
                        renderMediaOverview();
                    }
                });
                actions.append(titleToggle);
            }
            const detailsButton = document.createElement("button");
            detailsButton.type = "button";
            detailsButton.className = "button button-secondary media-overview-details-button";
            detailsButton.textContent = uiText("expandPreview", "Detalhes");
            detailsButton.setAttribute("aria-haspopup", "dialog");
            detailsButton.addEventListener("click", event => {
                event.stopPropagation();
                openOverviewMediaDetails(item, context, detailsButton);
            });
            actions.append(detailsButton);
        }
        row.append(check, trigger);
        if (actions.childElementCount) row.append(actions);
        groupItems.append(row);
    }
    list.replaceChildren(fragment);
    mediaOverviewRenderSignature = renderSignature;
    restoreListPosition();
    // Stagger only on open; re-renders after an action stay put and still.
    if (firstRender) window.PanelMotion?.revealList(list);
}

async function openMediaOverview(deleteMode = false, source = document.activeElement) {
    const session = ++mediaOverviewSession;
    cancelMediaOverviewGroupAnimations();
    if (deleteMode) {
        mediaOverviewViewBeforeDelete = mediaOverviewViewMode;
        mediaOverviewViewMode = "list";
    }
    else mediaOverviewViewMode = readMediaViewMode();
    mediaOverviewDeleteMode = deleteMode;
    mediaOverviewPage = 0;
    mediaOverviewSelectedIds = new Set();
    mediaOverviewRenderSignature = "";
    mediaOverviewQuery = "";
    mediaOverviewTypeFilter = "all";
    mediaOverviewLoadError = false;
    if (mediaElements.mediaOverviewSearch) mediaElements.mediaOverviewSearch.value = "";
    document.querySelectorAll("[data-media-filter]").forEach(button => {
        const active = button.dataset.mediaFilter === "all";
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
    });
    mediaElements.mediaOverviewDialog.classList.remove("is-compact");
    mediaElements.mediaOverviewList.scrollTop = 0;
    showDialog(mediaElements.mediaOverviewDialog, source);
    mediaElements.mediaOverviewList.setAttribute("aria-busy", "true");
    mediaElements.mediaOverviewList.replaceChildren(...Array.from({ length: 4 }, () => {
        const row = document.createElement("div");
        row.className = "ui-skeleton ui-skeleton-row media-overview-skeleton";
        row.setAttribute("aria-hidden", "true");
        return row;
    }));
    try {
        const result = await request("/api/media", { method: "POST", body: JSON.stringify({ action: "reconcile" }) });
        if (session !== mediaOverviewSession || !mediaElements.mediaOverviewDialog.open) return;
        // Automatic removal of items whose file vanished is announced,
        // never silent (also recorded in the notification history).
        if (result.removedIds?.length) {
            notifyKey("mediaMissingRemoved", `${result.removedIds.length} mídia(s) removida(s) da lista porque o arquivo não existe mais no computador.`, "warning", { count: result.removedIds.length });
        }
        renderState(result.state);
    } catch (error) {
        if (session !== mediaOverviewSession || !mediaElements.mediaOverviewDialog.open) return;
        mediaOverviewLoadError = true; notify(error, "error");
    }
    if (session !== mediaOverviewSession) return;
    mediaElements.mediaOverviewList.removeAttribute("aria-busy");
    if (!deleteMode) {
        const activeId = String(state?.overlay?.video?.sourceId || "");
        const activeIndex = activeId ? availableMedia().findIndex(item => String(item?.id || "") === activeId) : -1;
        mediaOverviewPage = activeIndex >= 0 ? Math.floor(activeIndex / mediaOverviewPageSize) : 0;
    }
    renderMediaOverview();
}

function openMediaEditor(item = null, source = document.activeElement) {
    resetMediaEditorSession();
    editingMedia = item;
    document.getElementById("mediaDialogTitle").textContent = item ? uiText("mediaEditor", "Editar mídia") : uiText("addMedia", "Adicionar mídia");
    for (const [field, key] of [["mediaTitle","title"],["mediaUrl","url"],["mediaPoster","poster"]]) mediaElements[field].value = item?.[key] || "";
    mediaElements.mediaType.value = item?.type || "video";
    mediaElements.playlistFileInput.value = "";
    mediaElements.mediaImportPath.value = "";
    document.getElementById("videoFileInput").value = "";
    mediaElements.mediaUploadProgress.hidden = true;
    mediaElements.mediaUploadStatus.textContent = "";
    updateMediaEntryMode();
    updateMediaEditorPreview();
    showDialog(mediaElements.mediaDialog, source);
}
function updateMediaEntryMode() {
    const playlist = mediaElements.mediaType.value === "playlist";
    const restore = mediaElements.mediaType.value === "restore";
    document.getElementById("mediaTitleField").hidden = playlist || restore;
    mediaElements.mediaCommonFields.hidden = playlist || restore;
    mediaElements.mediaPlaylistFields.hidden = !playlist;
    mediaElements.mediaRestoreFields.hidden = !restore;
    mediaElements.mediaSave.hidden = playlist || restore;
    mediaElements.mediaTitle.required = !playlist && !restore;
    if (restore) renderMediaRestoreList();
    if (playlist || restore) {
        mediaElements.mediaEditorPreview.pause();
        mediaElements.mediaEditorPreview.hidden = true;
        mediaElements.mediaEditorImagePreview.hidden = true;
    }
}
function renderMediaRestoreList() {
    const unavailable = availableMedia({ includeUnavailable: true }).filter(item => item.official && item.available === false);
    mediaElements.mediaRestoreList.replaceChildren(...(unavailable.length ? unavailable : [{ empty: true }]).map(item => {
        if (item.empty) { const empty = document.createElement("p"); empty.className = "control-help ui-empty-state"; empty.textContent = uiText("noOfficialMediaToRestore", "Não há mídia oficial indisponível para recuperar."); return empty; }
        const row = document.createElement("div"); row.className = "media-restore-item";
        const copy = document.createElement("span"); copy.textContent = item.title || uiText("untitled", "Sem título");
        const button = document.createElement("button"); button.type = "button"; button.className = "button button-modal-save"; button.textContent = uiText("restore", "Recuperar");
        button.addEventListener("click", async () => {
            button.disabled = true;
            try { const result = await request("/api/media", { method: "POST", body: JSON.stringify({ action: "restoreOfficial", sourceId: item.sourceId }) }); renderState(result.state); renderMediaRestoreList(); notifyKey("mediaRestored", "Mídia oficial recuperada."); }
            catch (error) { notify(error, "error"); }
            finally { button.disabled = false; }
        });
        row.append(copy, button); return row;
    }));
}
function updateMediaEditorPreview() {
    const video = mediaElements.mediaEditorPreview;
    const image = mediaElements.mediaEditorImagePreview;
    if (mediaElements.mediaType.value === "playlist" || mediaElements.mediaType.value === "restore") return;
    const url = mediaElements.mediaUrl.value.trim();
    const isImage = mediaElements.mediaType.value === "image";
    const direct = !isImage && /^\/cache\/|^https?:\/\/.+\.(mp4|m4v|webm|ogv|ogg)(\?|$)/i.test(url);
    video.muted = true;
    video.hidden = isImage || !direct;
    image.hidden = !isImage || !url;
    if (isImage && url && image.getAttribute("src") !== url) image.src = url;
    if (!url) image.removeAttribute("src");
    if (!isImage) image.removeAttribute("src");
    if (direct && video.getAttribute("src") !== url) video.src = url;
    if (!direct) { video.pause(); video.removeAttribute("src"); video.load(); }
    video.poster = mediaElements.mediaPoster.value.trim();
}
function resetMediaEditorSession() {
    mediaEditorSession += 1;
    clearTimeout(mediaPreviewTimer);
    const upload = mediaUploadRequest;
    mediaUploadRequest = null;
    upload?.abort();
    setFormBusy(mediaElements.mediaForm, false);
    setFormFeedback(mediaElements.mediaForm);
    mediaElements.mediaEditorPreview.pause();
    mediaElements.mediaEditorPreview.removeAttribute("src");
    mediaElements.mediaEditorPreview.removeAttribute("poster");
    mediaElements.mediaEditorPreview.load();
    mediaElements.mediaEditorImagePreview.removeAttribute("src");
}
function closeMediaEditor() {
    resetMediaEditorSession();
    closeDialog(mediaElements.mediaDialog);
}
async function playSelectedMedia() {
    const item = selectedMedia();
    if (!item) { notifyKey("selectMedia", "Selecione uma mídia.", "error"); renderActionState(); return; }
    // Immediate loading feedback: a finder link or slow file must not
    // leave the click looking ignored while the server resolves it.
    const buttons = [mediaElements.mediaShowBtn].filter(Boolean);
    buttons.forEach((button) => button.setAttribute("aria-busy", "true"));
    if (mediaElements.mediaShowHint) {
        mediaElements.mediaShowHint.textContent = uiText("loadingVideo", "Carregando vídeo...");
    }
    try { await videoAction("play", item); }
    finally {
        buttons.forEach((button) => button.removeAttribute("aria-busy"));
        renderMediaSource();
    }
}
function changeMedia(offset) {
    const items = availableMedia();
    if (!items.length) return;
    const index = items.findIndex(item => item.id === mediaElements.mediaSource.value);
    mediaElements.mediaSource.value = items[(index + offset + items.length) % items.length].id;
    // Select only: with media on air the show bar becomes Atualizar;
    // nothing swaps until the operator clicks it.
    renderMediaSource();
}

document.getElementById("mediaAdd").addEventListener("click", event => openMediaEditor(null, event.currentTarget));
mediaElements.mediaEdit.addEventListener("click", event => openMediaEditor(selectedMedia(), event.currentTarget));
window.PanelDialogGuard?.register(mediaElements.mediaDialog, closeMediaEditor);
document.getElementById("mediaDialogClose").addEventListener("click", () => window.PanelDialogGuard ? window.PanelDialogGuard.requestClose(mediaElements.mediaDialog) : closeMediaEditor());
document.getElementById("mediaDialogCancel").addEventListener("click", () => window.PanelDialogGuard ? window.PanelDialogGuard.requestClose(mediaElements.mediaDialog) : closeMediaEditor());
mediaElements.mediaDialog.addEventListener("close", () => {
    if (!mediaElements.mediaDialog.open) resetMediaEditorSession();
});
mediaElements.mediaForm.addEventListener("input", () => {
    clearTimeout(mediaPreviewTimer); mediaPreviewTimer = setTimeout(updateMediaEditorPreview, 500);
});
mediaElements.mediaType.addEventListener("change", () => {
    resetMediaEditorSession();
    mediaElements.mediaUploadProgress.hidden = true;
    mediaElements.mediaUploadStatus.textContent = "";
    updateMediaEntryMode(); updateMediaEditorPreview();
});
mediaElements.mediaForm.addEventListener("submit", async event => {
    event.preventDefault();
    if (!["image", "video"].includes(mediaElements.mediaType.value) || mediaElements.mediaForm.getAttribute("aria-busy") === "true") return;
    if (!mediaElements.mediaUrl.value.trim()) {
        setFormFeedback(mediaElements.mediaForm, uiText("mediaSourceRequired", "Escolha um arquivo ou informe o link da mídia."));
        mediaElements.mediaUrl.focus({ preventScroll: true });
        return;
    }
    const session = mediaEditorSession;
    const edited = editingMedia;
    const wasActive = edited && isSelectedMediaActive() && selectedMedia()?.id === edited.id;
    setFormFeedback(mediaElements.mediaForm);
    setFormBusy(mediaElements.mediaForm, true);
    try {
        // Preserve every context field the server save writes from the
        // payload (partId/role/occurrence/description/groupTitle/...):
        // omitting one zeroes it on the edited copy.
        const context = {};
        for (const field of ["sourceOrder", "partId", "materialId", "documentId",
            "paragraph", "referenceText", "description", "groupTitle", "collectionTitle",
            "meetingType", "sectionKey", "sectionTitle", "partNumber", "partTitle",
            "publicationTitle", "bookTitle", "materialTitle", "materialKind",
            "materialIndex", "groupId", "groupOrder", "caption", "paragraphId",
            "sourcePosition", "displayOrder", "occurrence", "role", "number",
            "editorialOrder", "duration", "sourceUrl", "canonicalUrl", "resolvedAt",
            "resolverVersion"]) {
            if (edited && edited[field] !== undefined) context[field] = edited[field];
        }
        const payload = await request("/api/media", {method:"POST", body:JSON.stringify({
            action:"save", id: edited?.official ? "" : edited?.id,
            sourceId: edited?.sourceId || "", source: edited?.source || "manual", type: mediaElements.mediaType.value,
            sortOrder: edited?.sortOrder, title:mediaElements.mediaTitle.value.trim(),
            url:mediaElements.mediaUrl.value.trim(), poster:mediaElements.mediaPoster.value.trim(),
            ...context
        })});
        if (session !== mediaEditorSession || !mediaElements.mediaDialog.open) return;
        if (!isStateObject(payload?.state) || !Array.isArray(payload.state.mediaItems)) throw new Error(uiText("invalidServerResponse", "Resposta inválida do servidor."));
        const items = payload.state.mediaItems;
        const saved = items.find(item => item.id === edited?.id) || items[items.length - 1];
        if (!saved?.id) throw new Error(uiText("invalidServerResponse", "Resposta inválida do servidor."));
        renderState(payload.state);
        mediaElements.mediaSource.value = saved.id;
        renderMediaSource();
        if (wasActive) await playSelectedMedia();
        if (session !== mediaEditorSession) return;
        closeMediaEditor();
    notifyKey("mediaSaved", "Mídia salva.");
    } catch(error) {
        if (session === mediaEditorSession) { setFormFeedback(mediaElements.mediaForm, friendlyError(error)); notify(error,"error"); }
    }
    finally { if (session === mediaEditorSession) setFormBusy(mediaElements.mediaForm, false); }
});
mediaElements.mediaDelete.addEventListener("click", event => openMediaOverview(true, event.currentTarget));
mediaElements.mediaOverviewSearch?.addEventListener("keydown", event => {
    if (event.key === "Enter") event.preventDefault();
});
let mediaOverviewSearchTimer = 0;
mediaElements.mediaOverviewSearch?.addEventListener("input", event => {
    mediaOverviewQuery = event.currentTarget.value;
    mediaOverviewPage = 0;
    mediaOverviewSelectedIds.clear();
    // Big libraries: render once typing pauses, not per keystroke.
    clearTimeout(mediaOverviewSearchTimer);
    mediaOverviewSearchTimer = setTimeout(renderMediaOverview, 120);
});
document.querySelectorAll("[data-media-filter]").forEach(button => {
    button.addEventListener("click", () => {
        mediaOverviewTypeFilter = button.dataset.mediaFilter || "all";
        mediaOverviewPage = 0;
        mediaOverviewSelectedIds.clear();
        document.querySelectorAll("[data-media-filter]").forEach(other => {
            const active = other === button;
            other.classList.toggle("is-active", active);
            other.setAttribute("aria-pressed", String(active));
        });
        renderMediaOverview();
    });
});
mediaElements.mediaOverview.addEventListener("click", event => openMediaOverview(false, event.currentTarget));
mediaElements.mediaOverviewListView?.addEventListener("click", () => {
    if (mediaOverviewDeleteMode || mediaOverviewViewMode === "list") return;
    mediaOverviewViewMode = "list";
    writeMediaViewMode(mediaOverviewViewMode);
    mediaOverviewRenderSignature = "";
    renderMediaOverview();
});
mediaElements.mediaOverviewGridView?.addEventListener("click", () => {
    if (mediaOverviewDeleteMode || mediaOverviewViewMode === "grid") return;
    mediaOverviewViewMode = "grid";
    writeMediaViewMode(mediaOverviewViewMode);
    mediaOverviewRenderSignature = "";
    renderMediaOverview();
});
document.getElementById("mediaOverviewClose").addEventListener("click", () => closeDialog(mediaElements.mediaOverviewDialog));
mediaElements.mediaOverviewCancel.addEventListener("click", () => {
    mediaOverviewDeleteMode = false;
    mediaOverviewViewMode = mediaOverviewViewBeforeDelete;
    mediaOverviewSelectedIds.clear();
    mediaOverviewRenderSignature = "";
    closeDialog(mediaElements.mediaOverviewDialog);
});
mediaElements.mediaOverviewDialog.addEventListener("close", () => { mediaOverviewSession += 1; cancelMediaOverviewGroupAnimations(); });
// Compact header while scrolling the list (hysteresis avoids flicker).
mediaElements.mediaOverviewList.addEventListener("scroll", () => {
    const dialog = mediaElements.mediaOverviewDialog;
    const top = mediaElements.mediaOverviewList.scrollTop;
    if (top > 96) dialog.classList.add("is-compact");
    else if (top < 24) dialog.classList.remove("is-compact");
}, { passive: true });
mediaElements.mediaOverviewRefresh.addEventListener("click", async () => {
    try {
        const result = await request("/api/media", { method: "POST", body: JSON.stringify({ action: "reconcile" }) });
        renderState(result.state); renderMediaOverview();
    } catch (error) { notify(error, "error"); }
});
mediaElements.mediaOverviewSelectDelete.addEventListener("click", () => {
    mediaOverviewViewBeforeDelete = mediaOverviewViewMode;
    mediaOverviewViewMode = "list";
    mediaOverviewDeleteMode = true;
    mediaOverviewSelectedIds.clear();
    mediaOverviewRenderSignature = "";
    renderMediaOverview();
});
mediaElements.mediaOverviewDeleteCancel.addEventListener("click", () => {
    mediaOverviewDeleteMode = false;
    mediaOverviewViewMode = mediaOverviewViewBeforeDelete;
    mediaOverviewSelectedIds.clear();
    mediaOverviewRenderSignature = "";
    renderMediaOverview();
});
mediaElements.mediaOverviewPrevious.addEventListener("click", () => { mediaOverviewPage = Math.max(0, mediaOverviewPage - 1); mediaOverviewRenderSignature = ""; renderMediaOverview(); });
mediaElements.mediaOverviewNext.addEventListener("click", () => { mediaOverviewPage += 1; mediaOverviewRenderSignature = ""; renderMediaOverview(); });
mediaElements.mediaOverviewForm.addEventListener("submit", async event => {
    event.preventDefault();
    // Only the explicit delete button may start deletion (Enter in search
    // or implicit submission must never reach the confirm dialog).
    if (event.submitter !== mediaElements.mediaOverviewDelete) return;
    const removableIds = new Set(mediaOverviewFilteredItems().filter(item => !item.official && item.available !== false && item.url).map(item => item.id));
    const ids = [...mediaOverviewSelectedIds].filter(id => removableIds.has(id));
    if (!ids.length) return notifyKey("selectMediaToDelete", "Selecione pelo menos uma mídia externa.", "error");
    pendingMediaDeleteIds = ids;
    mediaElements.mediaDeleteConfirmSummary.textContent = uiTextFormat("mediaDeleteConfirmSummary", `Excluir ${ids.length} mídia(s) externa(s)?`, { count: ids.length });
    showDialog(mediaElements.mediaDeleteConfirm);
});
// Cleanup on close covers X, Cancel, Escape and backdrop alike.
mediaElements.mediaDeleteConfirm.addEventListener("close", () => { pendingMediaDeleteIds = []; });
mediaElements.mediaDeleteConfirmCancel.addEventListener("click", () => { pendingMediaDeleteIds = []; closeDialog(mediaElements.mediaDeleteConfirm); });
mediaElements.mediaDeleteConfirmClose.addEventListener("click", () => { pendingMediaDeleteIds = []; closeDialog(mediaElements.mediaDeleteConfirm); });
mediaElements.mediaDeleteConfirmForm.addEventListener("submit", async event => {
    event.preventDefault();
    const ids = pendingMediaDeleteIds;
    if (!ids.length) return closeDialog(mediaElements.mediaDeleteConfirm);
    mediaElements.mediaOverviewDelete.disabled = true;
    try {
        const result = await request("/api/media", { method: "POST", body: JSON.stringify({ action: "deleteMany", ids }) });
        renderState(result.state); renderMediaOverview();
        notifyKey("mediaRemovedMany", `${ids.length} mídia(s) removida(s).`, "info", { count: ids.length });
        pendingMediaDeleteIds = [];
        mediaOverviewSelectedIds.clear();
        mediaOverviewPage = 0;
        closeDialog(mediaElements.mediaDeleteConfirm);
    } catch (error) { notify(error, "error"); }
    finally { mediaElements.mediaOverviewDelete.disabled = false; }
});
mediaElements.mediaPrevious.addEventListener("click", () => changeMedia(-1));
mediaElements.mediaNext.addEventListener("click", () => changeMedia(1));
mediaElements.mediaSource.addEventListener("change", () => {
    // Select only, even with media on air: Exibir becomes Atualizar.
    renderMediaSource();
});
function toggleSelectedMediaShow() {
    // Active item: hide. Selected different item with output on air:
    // Atualizar swaps it in. Nothing on air: Exibir puts it on.
    void (isSelectedMediaActive() ? videoAction("stop") : playSelectedMedia());
}
mediaElements.mediaShowBtn?.addEventListener("click", toggleSelectedMediaShow);
mediaElements.mediaShowTitleBtn?.addEventListener("click", async event => {
    const item = selectedMedia();
    if (!item || item.type !== "image") return;
    const button = event.currentTarget;
    const titleOn = isActiveImage(item) && state?.overlay?.video?.showTitle === true;
    button.disabled = true;
    button.setAttribute("aria-busy", "true");
    try { await setActiveImageTitle(!titleOn, item); }
    finally { button.removeAttribute("aria-busy"); renderMediaSource(); }
});
mediaElements.mediaPreviewVisual?.addEventListener("dblclick", () => {
    const item = selectedMedia();
    if (item && item.available !== false && item.url) void playSelectedMedia();
});
mediaElements.mediaPreviewToggle?.addEventListener("click", toggleMediaPreviewDetails);
mediaElements.mediaDetailsClose?.addEventListener("click", () => closeDialog(mediaElements.mediaDetailsDialog));
mediaElements.mediaDetailsCancel?.addEventListener("click", () => closeDialog(mediaElements.mediaDetailsDialog));

window.PanelI18n?.onChange(() => {
    renderMediaSource();
    if (mediaElements.mediaOverviewDialog?.open) renderMediaOverview();
});

// Panel is the audio/position owner only while no overlay client is
// open (server: overlay.video.audioOwner). While owner, report the
// preview clock so an overlay opening mid-song resumes at the same
// timestamp; the server ignores reports from the non-owner. The
// report MUST carry sourceClientId (this page's elected id): without
// it the server rejected every sample once SSE election named a
// panel page as owner, the anchor froze at 0/"loading", the app ran
// unanchored and an overlay opening later seeked back to the start.
let panelTelemetryPending = false;
let panelTelemetryAt = 0;
let panelTelemetryKey = "";
let panelTelemetryFailures = 0;
let panelTelemetryRetryAt = 0;
let panelTelemetryFailedKey = "";
function panelTelemetryTick() {
    const video = state?.overlay?.video;
    const element = document.getElementById("panelVideo");
    // Only the elected panel reports (a second panel tab is a muted
    // follower); "panel" generic counts only in polling fallback.
    const ownerId = video?.audioOwnerClientId
        || (video?.audioOwner === "panel" ? "panel" : "");
    const ownsAudio = ownerId === panelClientId
        || (ownerId === "panel" && !sseConnected);
    if (panelTelemetryPending || !element || !video?.url
        || video.mediaType === "image" || !ownsAudio
        || !video.sessionId
        // Element still bound to the previous session: its clock
        // must never be reported into the new one.
        || element.dataset.sessionId !== video.sessionId
        // Seek do servidor ainda não aplicado ao elemento: reportar
        // agora gravaria a posição pré-seek com a commandRevision
        // nova e rebobinaria todo mundo. syncPanelPreview aplica e
        // o evento seeked chama este tick de novo.
        || element.dataset.seekRevision !== String(video.seekRevision || 0)) return;
    // NET-01: 5 s heartbeat while playing, one report per transition
    // (pause/ended/session change), silence while paused. Consumers
    // extrapolate the position from telemetryAt between heartbeats.
    // A chave inclui seekRevision + status REAL reportado: seek do
    // dono tocando mantinha status "playing" e só reportava no
    // heartbeat (até 5 s de âncora congelada em loading); seek
    // pausado nunca reportava (silêncio pausado). Loading em
    // qualquer posição, igual ao overlay.
    const status = element.ended ? "ended" : element.paused ? "paused"
        : element.seeking || element.readyState < 3 ? "loading" : "playing";
    const key = `${video.sessionId}|${video.seekRevision || 0}|${status}`;
    const transition = key !== panelTelemetryKey;
    // Heartbeat também em "loading": seek/buffer do dono > 15 s sem
    // report fazia o relógio virtual do servidor deslocar o dono
    // (status loading sem telemetria = dono incapaz) e a âncora
    // andava sem o elemento. 5 s, só enquanto carrega.
    // "ended" also heartbeats (5 s): the first report can be
    // rejected (owner election flap) and the single event never
    // refires — without the retry the session stayed "playing"
    // and a render/revive play() on the ended element replayed it.
    if (!transition && ((status !== "playing" && status !== "loading" && status !== "ended")
        || Date.now() - panelTelemetryAt < 5000)) return;
    // A failed transition is retried by this same tick (the key is
    // only stamped after a confirmed send), with short backoff so a
    // down server is not hit every second; a new transition (key
    // change) goes immediately. Pending guard = no duplicates.
    if (key !== panelTelemetryFailedKey) {
        panelTelemetryFailures = 0;
        panelTelemetryRetryAt = 0;
    }
    if (Date.now() < panelTelemetryRetryAt) return;
    panelTelemetryPending = true;
    request("/api/video", { method: "POST", body: JSON.stringify({
        action: element.ended ? "ended" : "sync",
        source: "panel",
        sourceClientId: panelClientId,
        sessionId: video.sessionId,
        commandRevision: video.commandRevision || 0,
        currentTime: element.currentTime || 0,
        sampledAt: Date.now(),
        duration: Number.isFinite(element.duration) ? element.duration : 0,
        status
    }) }).then(() => {
        panelTelemetryKey = key;
        panelTelemetryAt = Date.now();
        panelTelemetryFailures = 0;
        panelTelemetryRetryAt = 0;
        panelTelemetryFailedKey = "";
    }).catch(() => {
        panelTelemetryFailedKey = key;
        panelTelemetryFailures += 1;
        panelTelemetryRetryAt = Date.now()
            + Math.min(8000, 1000 * 2 ** Math.min(3, panelTelemetryFailures - 1));
    }).finally(() => {
        panelTelemetryPending = false;
        // Trailing: seek/transição durante o voo reporta já, sem
        // esperar o tick de 1 s (a chave nova fura o heartbeat).
        panelTelemetryTick();
    });
}
window.setInterval(panelTelemetryTick, 1000);
// Background tab: timers are throttled (up to 1/min) while audible
// media keeps playing, so the heartbeat also rides timeupdate —
// otherwise the anchor went stale and an overlay opening later
// seeked back by the whole throttled stretch. The tick itself
// still gates sends to the 5 s heartbeat / transitions.
document.getElementById("panelVideo")
    ?.addEventListener("timeupdate", panelTelemetryTick);
// Dono: seeked/waiting/playing/pause reportam na hora (transição),
// sem esperar heartbeat/tick — é o report que tira o servidor do
// "loading" do seek e solta overlay/app na posição exata.
for (const eventName of ["seeked", "waiting", "playing", "pause"]) {
    document.getElementById("panelVideo")
        ?.addEventListener(eventName, panelTelemetryTick);
}

document.getElementById("videoFileInput").addEventListener("change", event => {
    const file = event.target.files?.[0];
    if (!file) return;
    resetMediaEditorSession();
    const session = mediaEditorSession;
    setFormBusy(mediaElements.mediaForm, true);
    mediaElements.mediaSave.textContent = uiText("uploadingFile", "Enviando arquivo...");
    mediaElements.mediaUploadProgress.hidden = false;
    mediaElements.mediaUploadProgress.value = 0;
    const xhr = new XMLHttpRequest();
    mediaUploadRequest = xhr;
    const isCurrent = () => session === mediaEditorSession && mediaUploadRequest === xhr;
    const fail = message => {
        if (!isCurrent()) return;
        mediaElements.mediaUploadStatus.textContent = message;
        setFormFeedback(mediaElements.mediaForm, message);
    };
    xhr.open("POST","/api/media/upload");
    xhr.timeout = 120000;
    xhr.setRequestHeader("Content-Type","application/octet-stream");
    xhr.setRequestHeader("X-Filename",encodeURIComponent(file.name));
    xhr.upload.onprogress = progress => {
        if (!isCurrent()) return;
        if (progress.lengthComputable) {
            const percent = Math.round(progress.loaded / progress.total * 100);
            mediaElements.mediaUploadProgress.value = percent;
            mediaElements.mediaUploadStatus.textContent = percent < 100
                ? uiTextFormat("uploadFile", `Enviando arquivo: ${percent}%`, { percent })
                : uiText("finishingUpload", "Concluindo gravação...");
        }
    };
    xhr.onload = () => {
        if (!isCurrent()) return;
        try {
            const result = JSON.parse(xhr.responseText);
            if(xhr.status < 200 || xhr.status >= 300 || !result.ok || !/^\/cache\//.test(result.url || "") || !["image", "video"].includes(result.type)) {
                const uploadError = Error(result.error || uiText("uploadFailed", "Falha no envio."));
                uploadError.code = result.errorCode || "";
                throw uploadError;
            }
            mediaElements.mediaUrl.value = result.url;
            mediaElements.mediaType.value = result.type || mediaElements.mediaType.value;
            if(!mediaElements.mediaTitle.value) mediaElements.mediaTitle.value = file.name.replace(/\.[^.]+$/,"");
            mediaElements.mediaUploadStatus.textContent = uiText("fileReady", "Arquivo pronto. Salve a mídia para incluí-la no painel.");
            updateMediaEditorPreview();
        } catch(error) { fail(friendlyError(error)); }
    };
    xhr.onerror = () => fail(uiText("connectionInterrupted", "Conexão interrompida. Tente novamente."));
    xhr.ontimeout = () => fail(uiText("uploadTimedOut", "O envio demorou demais. Tente novamente ou escolha um arquivo menor."));
    xhr.onabort = () => fail(uiText("uploadCancelled", "Envio cancelado. Você pode tentar novamente."));
    xhr.onloadend = () => {
        if (!isCurrent()) return;
        mediaUploadRequest = null;
        mediaElements.mediaUploadProgress.hidden = true;
        setFormBusy(mediaElements.mediaForm, false);
    };
    try { xhr.send(file); }
    catch (error) { fail(friendlyError(error)); xhr.onloadend(); }
});

function showPlaylistReview(result) {
    closeMediaEditor();
    playlistReviewItems = result.items || [];
    playlistReviewToken = result.token || "";
    const list = document.getElementById("playlistReviewList");
    const usable = playlistReviewItems.filter(item => item.available);
    const schemaNote = result.schemaWarning ? ` ${result.schemaWarning}` : "";
    document.getElementById("playlistReviewSummary").textContent = `${uiTextFormat("playlistSummary", "{count} mídia(s) disponível(is). Itens sem arquivo reproduzível ficam visíveis para conferência e não serão adicionados.", { count: usable.length })}${schemaNote}`;
    list.replaceChildren(...playlistReviewItems.map((item, index) => {
        const row = document.createElement("label");
        row.className = "playlist-review-item";
        const checkbox = document.createElement("input");
        checkbox.type = "checkbox";
        checkbox.id = `playlist-review-item-${index}`;
        checkbox.name = "playlistItems";
        checkbox.value = String(index);
        checkbox.checked = Boolean(item.available);
        checkbox.disabled = !item.available;
        // Multi-selection keeps the styled native checkbox (no switch).
        checkbox.setAttribute("data-ui-native", "");
        checkbox.setAttribute("aria-label", uiTextFormat("selectPlaylistItem",
            `Selecionar ${item.title || uiText("untitled", "Sem título")} para adicionar à biblioteca`,
            { title: item.title || uiText("untitled", "Sem título") }));
        const previewSrc = item.type === "image" ? item.localUrl || item.playbackUrl || item.url || item.poster : item.poster;
        const preview = previewSrc ? document.createElement("img") : document.createElement("span");
        preview.className = "playlist-review-preview";
        if (preview instanceof HTMLImageElement) { preview.src = previewSrc; preview.alt = ""; preview.loading = "lazy"; }
        else preview.textContent = item.type === "video" ? uiText("playlistVideo", "VÍDEO") : uiText("warning", "AVISO");
        const copy = document.createElement("span");
        copy.className = "playlist-review-copy";
        const title = document.createElement("strong"); title.textContent = item.title || uiText("untitled", "Sem título");
        const detail = document.createElement("small"); detail.textContent = item.available ? `${item.type === "image" ? uiText("image", "Imagem") : uiText("video", "Vídeo")} · ${item.source}` : item.warning || uiText("unavailable", "Indisponível");
        copy.append(title, detail);
        row.append(checkbox, preview, copy);
        return row;
    }));
    showDialog(document.getElementById("playlistReviewDialog"));
}

function importPlaylistFile(file) {
    if (!file) return notifyKey("choosePlaylistFile", "Escolha um arquivo .jwlplaylist.", "error");
    const button = document.getElementById("mediaImportFileBtn");
    button.disabled = true;
    const progress = mediaElements.mediaUploadProgress;
    const status = mediaElements.mediaUploadStatus;
    progress.hidden = false;
    progress.value = 0;
    status.textContent = uiText("readingPlaylist", "Lendo a playlist...");
    const xhr = new XMLHttpRequest();
    xhr.open("POST", "/api/import-playlist/upload");
    xhr.setRequestHeader("Content-Type", "application/octet-stream");
    xhr.setRequestHeader("X-Filename", encodeURIComponent(file.name));
    xhr.upload.onprogress = event => {
        if (!event.lengthComputable) return;
        const percent = Math.round(event.loaded / event.total * 100);
        progress.value = percent;
        status.textContent = percent < 100
            ? uiTextFormat("uploadFile", `Enviando arquivo: ${percent}%`, { percent })
            : uiText("readingPlaylist", "Lendo a playlist...");
    };
    xhr.onload = () => {
        try {
            const result = JSON.parse(xhr.responseText);
            if (xhr.status < 200 || xhr.status >= 300 || !result.ok) throw Error(result.error || "Não foi possível ler a playlist.");
            status.textContent = "";
            showPlaylistReview(result);
        } catch (error) { status.textContent = ""; notify(error, "error"); }
    };
    xhr.onerror = () => { status.textContent = ""; notifyKey("connectionInterrupted", "Conexão interrompida. Tente novamente.", "error"); };
    xhr.onloadend = () => { progress.hidden = true; button.disabled = false; };
    xhr.send(file);
}

document.getElementById("mediaImportFileBtn").addEventListener("click", () => importPlaylistFile(document.getElementById("playlistFileInput").files?.[0]));
document.getElementById("playlistReviewClose").addEventListener("click", () => closeDialog(document.getElementById("playlistReviewDialog")));
document.getElementById("playlistReviewCancel").addEventListener("click", () => closeDialog(document.getElementById("playlistReviewDialog")));
document.getElementById("playlistReviewForm").addEventListener("submit", async event => {
    event.preventDefault();
    const selected = [...document.querySelectorAll("#playlistReviewList input:checked")].map(input => playlistReviewItems[Number(input.value)]).filter(Boolean);
    if (!selected.length) return notifyKey("selectAvailableMedia", "Selecione pelo menos uma mídia disponível.", "error");
    const save = document.getElementById("playlistReviewSave"); save.disabled = true;
    try {
        if (!playlistReviewToken) throw Error(uiText("playlistExpired", "A revisão da playlist expirou. Importe o arquivo novamente."));
        const payload = await request("/api/import-playlist/commit", { method: "POST", body: JSON.stringify({ token: playlistReviewToken, itemIds: selected.map(item => item.id) }) });
        renderState(payload.state);
        playlistReviewToken = "";
        closeDialog(document.getElementById("playlistReviewDialog"));
        notifyKey("mediaAdded", `${selected.length} mídia(s) adicionada(s) à biblioteca.`, "info", { count: selected.length });
    } catch (error) { notify(error, "error"); }
    finally { save.disabled = false; }
});

document.getElementById("mediaImportBtn").addEventListener("click", async () => {
    const path = document.getElementById("mediaImportPath").value.trim();
    if(!path) return notifyKey("playlistPathRequired", "Informe o caminho da playlist.", "error");
    const button = document.getElementById("mediaImportBtn");
    button.disabled = true;
    try {
        const result = await request("/api/import-playlist",{method:"POST",body:JSON.stringify({path})});
        showPlaylistReview(result);
    } catch(error) {notify(error,"error");}
    finally {button.disabled = false;}
});
