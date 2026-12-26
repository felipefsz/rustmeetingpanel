const elements = {
    connectionStatus: document.querySelector("#connectionStatus"),
    connectionLabel: document.querySelector("#connectionLabel"),
    onAirRibbon: document.querySelector("#onAirRibbon"),
    onAirRibbonLabel: document.querySelector("#onAirRibbonLabel"),
    onAirRibbonTitle: document.querySelector("#onAirRibbonTitle"),
    meetingTitle: document.querySelector("#meetingTitle"),
    meetingScripture: document.querySelector("#meetingScripture"),
    meetingPublication: document.querySelector("#meetingPublication"),
    startupStatus: document.querySelector("#startupStatus"),
    startupStatusMessage: document.querySelector("#startupStatusMessage"),
    startupStatusPercent: document.querySelector("#startupStatusPercent"),
    startupProgress: document.querySelector("#startupProgress"),
    startupProgressBar: document.querySelector("#startupProgressBar"),
    startupRetry: document.querySelector("#startupRetry"),
    onlineStatusText: document.querySelector("#onlineStatusText"),
    lastOnlineUpdate: document.querySelector("#lastOnlineUpdate"),
    lastOperatorChange: document.querySelector("#lastOperatorChange"),
    lastLocalUpdate: document.querySelector("#lastLocalUpdate"),
    sourceLink: document.querySelector("#sourceLink"),
    lastUpdated: document.querySelector("#lastUpdated"),
    projectNotice: document.querySelector("#projectNotice"),
    themeToggle: document.querySelector("#themeToggle"),
    openSearch: document.querySelector("#openSearch"),
    openSearchRail: document.querySelector("#openSearchRail"),
    liveIndicator: document.querySelector("#liveIndicator"),
    liveIndicatorLabel: document.querySelector("#liveIndicatorLabel"),
    historyCount: document.querySelector("#historyCount"),
    headerMoreTrigger: document.querySelector("#headerMoreTrigger"),
    headerMoreCount: document.querySelector("#headerMoreCount"),
    headerMoreProfile: document.querySelector("#headerMoreProfile"),
    headerMoreProfileName: document.querySelector("#headerMoreProfileName"),
    headerMoreSearch: document.querySelector("#headerMoreSearch"),
    headerMoreSettings: document.querySelector("#headerMoreSettings"),
    headerMoreHistory: document.querySelector("#headerMoreHistory"),
    headerMoreHistoryCount: document.querySelector("#headerMoreHistoryCount"),
    headerMoreTheme: document.querySelector("#headerMoreTheme"),
    headerMoreGuide: document.querySelector("#headerMoreGuide"),
    headerThemeLabel: document.querySelector("#headerThemeLabel"),
    headerThemeDesc: document.querySelector("#headerThemeDesc"),
    historyTrigger: document.querySelector(".history-trigger"),
    guideTrigger: document.querySelector(".guide-trigger"),
    notificationHistoryList: document.querySelector("#notificationHistoryList"),
    weekPicker: document.querySelector(".week-picker"),
    weekYear: document.querySelector("#weekYear"),
    weekNumber: document.querySelector("#weekNumber"),
    weekDate: document.querySelector("#weekDate"),
    weekDateResult: document.querySelector("#weekDateResult"),
    weekModeButtons: [...document.querySelectorAll("[data-week-mode]")],
    weekPanes: [...document.querySelectorAll("[data-week-pane]")],
    meetingModeButtons: [...document.querySelectorAll("[data-meeting-mode]")],
    meetingMode: document.querySelector("#meetingMode"),
    chooseWeekendSong: document.querySelector("#chooseWeekendSong"),
    weekendSongSummary: document.querySelector("#weekendSongSummary"),
    weekendSongDialog: document.querySelector("#weekendSongDialog"),
    weekendSongForm: document.querySelector("#weekendSongForm"),
    weekendSongClose: document.querySelector("#weekendSongClose"),
    weekendSongCancel: document.querySelector("#weekendSongCancel"),
    weekendSongClear: document.querySelector("#weekendSongClear"),
    weekendSongSearch: document.querySelector("#weekendSongSearch"),
    weekendSongCurrent: document.querySelector("#weekendSongCurrent"),
    weekendSongList: document.querySelector("#weekendSongList"),
    weekendSongSelection: document.querySelector("#weekendSongSelection"),
    weekendSongSave: document.querySelector("#weekendSongSave"),
    meetingCoverPreview: document.querySelector("#meetingCoverPreview"),
    operationStrip: document.querySelector("#operationStrip"),
    smartNextCue: document.querySelector("#smartNextCue"),
    toggleMultiview: document.querySelector("#toggleMultiview"),
    openPreflight: document.querySelector("#openPreflight"),
    meetingTimeline: document.querySelector("#meetingTimeline"),
    timelineToggle: document.querySelector("#timelineToggle"),
    timelinePanelBody: document.querySelector("#timelinePanelBody"),
    timelineTrack: document.querySelector("#timelineTrack"),
    pendingAutomation: document.querySelector("#pendingAutomation"),
    pendingAutomationText: document.querySelector("#pendingAutomationText"),
    pendingAutomationCancel: document.querySelector("#pendingAutomationCancel"),
    timelinePacing: document.querySelector("#timelinePacing"),
    timelineStatus: document.querySelector("#timelineStatus"),
    timelineReset: document.querySelector("#timelineReset"),
    timelineNextPart: document.querySelector("#timelineNextPart"),
    waveformMarkers: document.querySelector("#waveformMarkers"),
    multiviewPanel: document.querySelector("#multiviewPanel"),
    multiviewStatus: document.querySelector("#multiviewStatus"),
    multiviewPreviewImage: document.querySelector("#multiviewPreviewImage"),
    multiviewPreviewTitle: document.querySelector("#multiviewPreviewTitle"),
    multiviewPreviewMeta: document.querySelector("#multiviewPreviewMeta"),
    multiviewProgramImage: document.querySelector("#multiviewProgramImage"),
    multiviewProgramTitle: document.querySelector("#multiviewProgramTitle"),
    multiviewProgramMeta: document.querySelector("#multiviewProgramMeta"),
    multiviewTake: document.querySelector("#multiviewTake"),
    refreshCurrent: document.querySelector("#refreshCurrent"),
    loadWeek: document.querySelector("#loadWeek"),
    visibilityToggle: document.querySelector("#visibilityToggle"),
    visibilityLabel: document.querySelector("#visibilityLabel"),
    showCover: document.querySelector("#showCover"),
    coverDisplayButtons: [...document.querySelectorAll("[data-cover-display]")],
    coverYearTextEnabled: document.querySelector("#coverYearTextEnabled"),
    coverDisplayMode: document.querySelector("#coverDisplayMode"),
    coverYearTextDelaySeconds: document.querySelector("#coverYearTextDelaySeconds"),
    coverYearTextManual: document.querySelector("#coverYearTextManual"),
    showSelectedPart: document.querySelector("#showSelectedPart"),
    showProgramPart: document.querySelector("#showProgramPart"),
    programVisibilityToggle: document.querySelector("#programVisibilityToggle"),
    programVisibilityLabel: document.querySelector("#programVisibilityLabel"),
    hideOverlay: document.querySelector("#hideOverlay"),
    showTimer: document.querySelector("#showTimer"),
    previousPart: document.querySelector("#previousPart"),
    nextPart: document.querySelector("#nextPart"),
    programSelect: document.querySelector("#programSelect"),
    addProgramPart: document.querySelector("#addProgramPart"),
    editProgramPart: document.querySelector("#editProgramPart"),
    deleteProgramPart: document.querySelector("#deleteProgramPart"),
    programQrControl: document.querySelector("#programQrControl"),
    programQrToggle: document.querySelector("#programQrToggle"),
    programQrLabel: document.querySelector("#programQrLabel"),
    programMediaControls: document.querySelector("#programMediaControls"),
    programImageControl: document.querySelector("#programImageControl"),
    programImageToggle: document.querySelector("#programImageToggle"),
    programImageLabel: document.querySelector("#programImageLabel"),
    programStudyControl: document.querySelector("#programStudyControl"),
    programStudyToggle: document.querySelector("#programStudyToggle"),
    programStudyLabel: document.querySelector("#programStudyLabel"),
    partPreview: document.querySelector("#partPreview"),
    partSection: document.querySelector("#partSection"),
    partTitle: document.querySelector("#partTitle"),
    partDuration: document.querySelector("#partDuration"),
    partDetail: document.querySelector("#partDetail"),
    partPreviewToggle: document.querySelector("#partPreviewToggle"),
    partPreviewDetails: document.querySelector("#partPreviewDetails"),
    onAirPreview: document.querySelector("#onAirPreview"),
    onAirPreviewStage: document.querySelector("#onAirPreviewStage"),
    onAirPreviewLabel: document.querySelector("#onAirPreviewLabel"),
    onAirPreviewTitle: document.querySelector("#onAirPreviewTitle"),
    onAirPreviewMeta: document.querySelector("#onAirPreviewMeta"),
    onAirPreviewText: document.querySelector("#onAirPreviewText"),
    onAirPreviewJump: document.querySelector("#onAirPreviewJump"),
    speakerSlots: [...document.querySelectorAll(".speaker-slot")],
    speakerFields: [...document.querySelectorAll("[data-speaker-field]")],
    slotAirButtons: [...document.querySelectorAll("[data-slot-action]")],
    slotUpdateButtons: [...document.querySelectorAll("[data-slot-update]")],
    speakerBatchOptions: [...document.querySelectorAll("[data-batch-index]")],
    showSelectedSpeakers: document.querySelector("#showSelectedSpeakers"),
    speakersVisibilityToggle: document.querySelector("#speakersVisibilityToggle"),
    speakersVisibilityLabel: document.querySelector("#speakersVisibilityLabel"),
    speakerPositionFields: [...document.querySelectorAll("[data-speaker-position]")],
    speakerSlotCount: document.querySelector("#speakerSlotCount"),
    lowerThirdLongName: document.querySelector("#lowerThirdLongName"),
    lowerThirdTwoLayout: document.querySelector("#lowerThirdTwoLayout"),
    slotCountLabel: document.querySelector(".slot-count"),
    speakerHeading: document.querySelector("#speakerHeading"),
    lowerThirdLayout: document.querySelector("#lowerThirdLayout"),
    applySpeakerPosition: document.querySelector("#applySpeakerPosition"),
    applySpeakerPositionToAll: document.querySelector("#applySpeakerPositionToAll"),
    applySpeakerPositionField: document.querySelector("#applySpeakerPositionField"),
    settingsProfileSummary: document.querySelector("#settingsProfileSummary"),
    settingsThemeSummary: document.querySelector("#settingsThemeSummary"),
    settingsGridSummary: document.querySelector("#settingsGridSummary"),
    dockSections: document.querySelector("#dockSections"),
    sectionRail: document.querySelector("#sectionRail"),
    sectionRailList: document.querySelector("#sectionRail .section-rail-list"),
    sectionRailMarker: document.querySelector("#sectionRail .section-rail-marker"),
    sectionRailButtons: [...document.querySelectorAll("#sectionRail [data-section-target]")],
    timerDisplayMode: document.querySelector("#timerDisplayMode"),
    timerDuration: document.querySelector("#timerDuration"),
    timerApplyDuration: document.querySelector("#timerApplyDuration"),
    durationField: document.querySelector("#durationField"),
    timerDisplay: document.querySelector("#timerDisplay"),
    timerVisibilityToggle: document.querySelector("#timerVisibilityToggle"),
    timerVisibilityLabel: document.querySelector("#timerVisibilityLabel"),
    timerStart: document.querySelector("#timerStart"),
    timerPause: document.querySelector("#timerPause"),
    timerReset: document.querySelector("#timerReset"),
    timerPresets: document.querySelector("#timerPresets"),
    timerAutoOption: document.querySelector("#timerAutoOption"),
    timerAutoCover: document.querySelector("#timerAutoCover"),
    timerAutoCoverLabel: document.querySelector("#timerAutoCoverLabel"),
    timerModeHelp: document.querySelector("#timerModeHelp"),
    resourceVisibilityToggle: document.querySelector("#resourceVisibilityToggle"),
    resourceVisibilityLabel: document.querySelector("#resourceVisibilityLabel"),
    toastRegion: document.querySelector("#toastRegion"),
    programDialog: document.querySelector("#programDialog"),
    programForm: document.querySelector("#programForm"),
    programDialogTitle: document.querySelector("#programDialogTitle"),
    programEditId: document.querySelector("#programEditId"),
    programSection: document.querySelector("#programSection"),
    programTitle: document.querySelector("#programTitle"),
    programTime: document.querySelector("#programTime"),
    programDetail: document.querySelector("#programDetail"),
    programShowTitle: document.querySelector("#programShowTitle"),
    programShowDuration: document.querySelector("#programShowDuration"),
    programShowDetail: document.querySelector("#programShowDetail"),
    programShowImage: document.querySelector("#programShowImage"),
    programShowQr: document.querySelector("#programShowQr"),
    programShowStudy: document.querySelector("#programShowStudy"),
    editorStudyFields: document.querySelector("#editorStudyFields"),
    programStudyBook: document.querySelector("#programStudyBook"),
    programStudyContext: document.querySelector("#programStudyContext"),
    programStudyTitle: document.querySelector("#programStudyTitle"),
    programImageFile: document.querySelector("#programImageFile"),
    programImageField: document.querySelector("#programImageField"),
    programImageUrlField: document.querySelector("#programImageUrlField"),
    programImageUrl: document.querySelector("#programImageUrl"),
    programQrSource: document.querySelector("#programQrSource"),
    programQrTitle: document.querySelector("#programQrTitle"),
    programQrUrl: document.querySelector("#programQrUrl"),
    programPreviewTitle: document.querySelector("#programPreviewTitle"),
    programPreviewStudy: document.querySelector("#programPreviewStudy"),
    programPreviewMeta: document.querySelector("#programPreviewMeta"),
    programPreviewDetail: document.querySelector("#programPreviewDetail"),
    programPreviewMedia: document.querySelector("#programPreviewMedia"),
    programPreviewImage: document.querySelector("#programPreviewImage"),
    programPreviewQr: document.querySelector("#programPreviewQr"),
    programPreviewQrCard: document.querySelector("#programPreviewQrCard"),
    programPreviewQrTitle: document.querySelector("#programPreviewQrTitle"),
    programPreviewQrUrl: document.querySelector("#programPreviewQrUrl"),
    confirmDialog: document.querySelector("#confirmDialog"),
    confirmTitle: document.querySelector("#confirmTitle"),
    confirmMessage: document.querySelector("#confirmMessage"),
    confirmAction: document.querySelector("#confirmAction"),
    confirmCancel: document.querySelector("#confirmCancel"),
    openSettings: document.querySelector("#openSettings"),
    openSettingsPanel: document.querySelector("#openSettingsPanel"),
    settingsDialog: document.querySelector("#settingsDialog"),
    settingsForm: document.querySelector("#settingsForm"),
    closeSettings: document.querySelector("#closeSettings"),
    cancelSettings: document.querySelector("#cancelSettings"),
    finishSettings: document.querySelector("#finishSettings"),
    quickPerformanceMode: document.querySelector("#quickPerformanceMode"),
    quickPanelScale: document.querySelector("#quickPanelScale"),
    quickOverlayScale: document.querySelector("#quickOverlayScale"),
    quickPanelTheme: document.querySelector("#quickPanelTheme"),
    quickCacheWeeks: document.querySelector("#quickCacheWeeks"),
    quickCacheMaxGb: document.querySelector("#quickCacheMaxGb"),
    cacheStorageMeter: document.querySelector("#cacheStorageMeter"),
    videoQuality: document.querySelector("#videoQuality"),
    outputResolution: document.querySelector("#outputResolution"),
    panelVideoEngine: document.querySelector("#panelVideoEngine"),
    overlayVideoEngine: document.querySelector("#overlayVideoEngine"),
    sourceLanguage: document.querySelector("#sourceLanguage"),
    officialFirst: document.querySelector("#officialFirst"),
    allowPlaylist: document.querySelector("#allowPlaylist"),
    jwLibraryMode: document.querySelector("#jwLibraryMode"),
    cacheRevalidateHours: document.querySelector("#cacheRevalidateHours"),
    jwLibraryStatus: document.querySelector("#jwLibraryStatus"),
    wolCatalogMode: document.querySelector("#wolCatalogMode"),
    wolCatalogRefreshDays: document.querySelector("#wolCatalogRefreshDays"),
    wolCatalogStatus: document.querySelector("#wolCatalogStatus"),
    refreshWolCatalog: document.querySelector("#refreshWolCatalog"),
    quickAutoCoverDelay: document.querySelector("#quickAutoCoverDelay"),
    coverSourceMidweek: document.querySelector("#coverSourceMidweek"),
    coverSourceWeekend: document.querySelector("#coverSourceWeekend"),
    performanceAnimations: document.querySelector("#performanceAnimations"),
    performanceOnlineFonts: document.querySelector("#performanceOnlineFonts"),
    performanceFastUpdates: document.querySelector("#performanceFastUpdates"),
    nextCueBehavior: document.querySelector("#nextCueBehavior"),
    timelineEnabled: document.querySelector("#timelineEnabled"),
    timelineAutomatic: document.querySelector("#timelineAutomatic"),
    timelineOpeningSeconds: document.querySelector("#timelineOpeningSeconds"),
    openingCommentsSeconds: document.querySelector("#openingCommentsSeconds"),
    closingCommentsSeconds: document.querySelector("#closingCommentsSeconds"),
    timelineTimerStepEnabled: document.querySelector("#timelineTimerStepEnabled"),
    timelineAutoStartMode: document.querySelector("#timelineAutoStartMode"),
    meetingTimeSource: document.querySelector("#meetingTimeSource"),
    meetingTimeManual: document.querySelector("#meetingTimeManual"),
    timelineAutoStartLeadSeconds: document.querySelector("#timelineAutoStartLeadSeconds"),
    timelineAutoPrepare: document.querySelector("#timelineAutoPrepare"),
    timelineAutoStartOnHide: document.querySelector("#timelineAutoStartOnHide"),
    mediaDownloadEnabled: document.querySelector("#mediaDownloadEnabled"),
    timelineSongCompletePercent: document.querySelector("#timelineSongCompletePercent"),
    timelinePrepareLeadSeconds: document.querySelector("#timelinePrepareLeadSeconds"),
    timelinePrepareAfterHideSeconds: document.querySelector("#timelinePrepareAfterHideSeconds"),
    timelineUnknownPolicy: document.querySelector("#timelineUnknownPolicy"),
    timelinePacingToleranceSeconds: document.querySelector("#timelinePacingToleranceSeconds"),
    timelinePacingWarningSeconds: document.querySelector("#timelinePacingWarningSeconds"),
    multiviewEnabled: document.querySelector("#multiviewEnabled"),
    preflightEnabled: document.querySelector("#preflightEnabled"),
    keepAwakeEnabled: document.querySelector("#keepAwakeEnabled"),
    touchGestures: document.querySelector("#touchGestures"),
    touchLongPressMs: document.querySelector("#touchLongPressMs"),
    touchSwipeThreshold: document.querySelector("#touchSwipeThreshold"),
    waveformMarkersSetting: document.querySelector("#waveformMarkersSetting"),
    qrPanelEnabled: document.querySelector("#qrPanelEnabled"),
    qrSelectionMode: document.querySelector("#qrSelectionMode"),
    qrDisplayMode: document.querySelector("#qrDisplayMode"),
    qrInPartEnabled: document.querySelector("#qrInPartEnabled"),
    studyMaterialRotationMode: document.querySelector("#studyMaterialRotationMode"),
    studyMaterialRotationSeconds: document.querySelector("#studyMaterialRotationSeconds"),
    qrPartList: document.querySelector("#qrPartList"),
    partVisualList: document.querySelector("#partVisualList"),
    sectionVisibilityFields: [...document.querySelectorAll("[data-section-visibility]")],
    settingsMetrics: document.querySelector("#settingsMetrics"),
    graphAnimations: document.querySelector("#graphAnimations"),
    graphFonts: document.querySelector("#graphFonts"),
    graphUpdates: document.querySelector("#graphUpdates"),
    resourceSource: document.querySelector("#resourceSource"),
    resourceTitle: document.querySelector("#resourceTitle"),
    resourceUrl: document.querySelector("#resourceUrl"),
    showResource: document.querySelector("#showResource"),
    resourcePrevious: document.querySelector("#resourcePrevious"),
    resourceNext: document.querySelector("#resourceNext"),
    resourceAdd: document.querySelector("#resourceAdd"),
    resourceEdit: document.querySelector("#resourceEdit"),
    resourceDelete: document.querySelector("#resourceDelete"),
    resourceDialog: document.querySelector("#resourceDialog"),
    resourceForm: document.querySelector("#resourceForm"),
    resourceDialogTitle: document.querySelector("#resourceDialogTitle"),
    resourceEditId: document.querySelector("#resourceEditId"),
    resourceDialogLabel: document.querySelector("#resourceDialogLabel"),
    resourceDialogName: document.querySelector("#resourceDialogName"),
    resourceDialogSubtitle: document.querySelector("#resourceDialogSubtitle"),
    resourceDialogUrl: document.querySelector("#resourceDialogUrl"),
    resourceDialogCaption: document.querySelector("#resourceDialogCaption"),
    quickSpeakerSlotCount: document.querySelector("#quickSpeakerSlotCount"),
    quickLowerThirdLayout: document.querySelector("#quickLowerThirdLayout"),
    quickLowerThirdLongName: document.querySelector("#quickLowerThirdLongName"),
    quickLowerThirdTwoLayout: document.querySelector("#quickLowerThirdTwoLayout"),
    quickSpeakerPositions: document.querySelector("#quickSpeakerPositions"),
    quickSpeakerPositionFields: [...document.querySelectorAll("[data-quick-speaker-position]")],
    gridColumns: document.querySelector("#gridColumns"),
    liveIndicatorStyle: document.querySelector("#liveIndicatorStyle"),
    liveIndicatorPosition: document.querySelector("#liveIndicatorPosition"),
    sectionSizeFields: [...document.querySelectorAll("[data-section-size]")],
    sectionHeightFields: [...document.querySelectorAll("[data-section-height]")],
    settingsNavButtons: [...document.querySelectorAll("[data-settings-page]")],
    settingsPages: [...document.querySelectorAll("[data-settings-panel]")],
    settingsDraftStatus: document.querySelector("#settingsDraftStatus"),
    shortcutList: document.querySelector("#shortcutList"),
    addShortcut: document.querySelector("#addShortcut"),
    resetShortcuts: document.querySelector("#resetShortcuts"),
    resetLayout: document.querySelector("#resetLayout"),
    resetAllSettings: document.querySelector("#resetAllSettings"),
    loadingLayer: document.querySelector("#loadingLayer"),
    loadingTitle: document.querySelector("#loadingTitle"),
    loadingMessage: document.querySelector("#loadingMessage"),
    loadingProgressBar: document.querySelector("#loadingProgressBar"),
    loadingProgress: document.querySelector("#loadingProgress"),
    commandPaletteDialog: document.querySelector("#commandPaletteDialog"),
    commandPaletteForm: document.querySelector("#commandPaletteForm"),
    commandPaletteClose: document.querySelector("#commandPaletteClose"),
    commandPaletteCancel: document.querySelector("#commandPaletteCancel"),
    commandPaletteInput: document.querySelector("#commandPaletteInput"),
    commandPaletteResults: document.querySelector("#commandPaletteResults"),
    commandPaletteEmpty: document.querySelector("#commandPaletteEmpty"),
    preflightDialog: document.querySelector("#preflightDialog"),
    preflightForm: document.querySelector("#preflightForm"),
    preflightClose: document.querySelector("#preflightClose"),
    preflightCancel: document.querySelector("#preflightCancel"),
    preflightRefresh: document.querySelector("#preflightRefresh"),
    preflightList: document.querySelector("#preflightList"),
    preflightCheckedAt: document.querySelector("#preflightCheckedAt"),
    mediaVisibilityToggle: document.querySelector("#mediaVisibilityToggle"),
    mediaVisibilityLabel: document.querySelector("#mediaVisibilityLabel"),
    audioOwnerChip: document.querySelector("#audioOwnerChip")
};

const priorityElements = {
    hud: document.querySelector("#priorityHud")
};
let overviewActiveIdentity = "";
const openDialogStack = [];
// A dialog may consume the first Escape itself (e.g. media overview closes
// expanded details); returning true keeps the dialog open.
const dialogCancelInterceptors = new Map();
const dialogCloseTimers = new WeakMap();
const dialogTransitionTokens = new WeakMap();
let priorityResizeObserver = null;

let onAirAnnounced = null; // null = baseline not established yet
// The bar pill never says VIVO/LIVE in rehearsal: nothing is on air, so it
// reads ENSAIO/REHEARSAL in amber (class drives the color in panel.css).
function syncLiveIndicatorLabel() {
    const rehearsal = Boolean(state?.operation?.rehearsal);
    const style = document.body?.dataset.liveIndicatorStyle || "vivo";
    elements.liveIndicator?.classList.toggle("is-rehearsal", rehearsal);
    if (!elements.liveIndicatorLabel) return;
    elements.liveIndicatorLabel.textContent = rehearsal
        ? uiText("rehearsalShort", "ENSAIO")
        : style === "live" ? "LIVE" : uiText("live", "VIVO");
    elements.liveIndicatorLabel.hidden = style === "dot" && !rehearsal;
}
function syncPriorityHud() {
    // Visual VIVO pill + its priority-HUD mirror (above modal dialogs)
    // are aria-hidden; screen readers get the state change once, from
    // the visually-hidden #onAirLive status region. The initial state
    // is never announced: only a real transition speaks.
    const live = Boolean(elements.liveIndicator?.classList.contains("is-visible"));
    const mirror = document.getElementById("priorityLiveIndicator");
    if (mirror) {
        mirror.hidden = !live;
        mirror.classList.toggle("is-visible", live);
        mirror.classList.toggle("is-rehearsal", Boolean(elements.liveIndicator?.classList.contains("is-rehearsal")));
        const label = document.getElementById("priorityLiveLabel");
        if (label) {
            label.textContent = elements.liveIndicatorLabel?.textContent || uiText("live", "VIVO");
            label.hidden = Boolean(elements.liveIndicatorLabel?.hidden);
        }
    }
    const atBottom = String(document.body?.dataset.liveIndicatorPosition || "").startsWith("bottom");
    document.documentElement.style.setProperty("--live-hud-top", live && !atBottom ? "54px" : "0px");
    document.documentElement.style.setProperty("--live-hud-bottom", live && atBottom ? "54px" : "0px");
    if (onAirAnnounced === null) { onAirAnnounced = live; return; }
    if (live === onAirAnnounced) return;
    onAirAnnounced = live;
    const announcer = document.getElementById("onAirLive");
    if (announcer) {
        announcer.textContent = live
            ? uiText("contentOnAir", "Há conteúdo no ar")
            : uiText("nothingOnAir", "Nenhum conteúdo no ar");
    }
}

function setupPriorityHud() {
    const hud = priorityElements.hud;
    if (!hud) return;
    try {
        if (typeof hud.showPopover === "function" && !hud.matches(":popover-open")) hud.showPopover();
        else hud.hidden = false;
    }
    catch (_) { hud.hidden = false; }
    const mini = document.getElementById("videoMiniPlayer");
    if (mini && !priorityResizeObserver) {
        priorityResizeObserver = new ResizeObserver(() => {
            document.documentElement.style.setProperty("--media-hud-height", `${mini.hidden ? 0 : Math.ceil(mini.getBoundingClientRect().height)}px`);
        });
        priorityResizeObserver.observe(mini);
    }
    syncPriorityHud();
}

function bringPriorityHudToFront() {
    const hud = priorityElements.hud;
    if (!hud) return;
    if (typeof hud.hidePopover === "function" && hud.matches(":popover-open")) hud.hidePopover();
    // Popovers escape stacking, but only modal descendants escape native inertness.
    const host = openDialogStack.filter(dialog => dialog.open).at(-1) || document.body;
    if (hud.parentElement !== host) host.append(hud);
    requestAnimationFrame(() => {
        try {
            if (typeof hud.showPopover === "function") hud.showPopover();
            else hud.hidden = false;
        }
        catch (_) { hud.hidden = false; }
        syncPriorityHud();
    });
}

function uiText(key, fallback = "") {
    return window.PanelI18n?.t(key, fallback) || fallback;
}

function uiTextFormat(key, fallback = "", values = {}) {
    return window.PanelI18n?.format?.(key, fallback, values)
        || Object.entries(values || {}).reduce((text, [name, value]) => text.replaceAll(`{${name}}`, String(value)), fallback);
}

function interfaceLocale() {
    return window.PanelI18n?.locale() || document.documentElement.lang || "pt-BR";
}

function controlToken(value, fallback = "field") {
    const token = String(value || "").trim().replace(/[^a-zA-Z0-9_-]+/g, "-").replace(/^-+|-+$/g, "");
    return token || fallback;
}

function isStateObject(value) {
    return Boolean(value && typeof value === "object" && !Array.isArray(value)
        && Object.prototype.hasOwnProperty.call(value, "revision")
        && Number.isFinite(Number(value.revision)));
}

function ensureFormControlMetadata() {
    const groups = [
        ["[data-speaker-position]", "speaker-position", "speakerPosition"],
        ["[data-section-visibility]", "section-visibility", "sectionVisibility"],
        ["[data-section-size]", "section-size", "sectionSize"],
        ["[data-section-height]", "section-height", "sectionHeight"],
        ["[data-quick-speaker-position]", "quick-speaker-position", "quickSpeakerPosition"]
    ];
    groups.forEach(([selector, idPrefix, name]) => {
        document.querySelectorAll(selector).forEach((control, index) => {
            const value = Object.values(control.dataset).find(Boolean) || String(index);
            if (!control.id) control.id = `${idPrefix}-${controlToken(value, String(index))}`;
            if (!control.name) control.name = name;
        });
    });
}

function localizeLoadingMessage(message) {
    const raw = String(message || "");
    if (interfaceLocale() !== "en-US") return raw;
    const patterns = [
        [/^Iniciando a atualização da semana (\d+\/\d+)\.\.\.$/i, "Starting the update for week $1..."],
        [/^Consultando a página da semana (\d+\/\d+)\.\.\.$/i, "Checking the page for week $1..."],
        [/^Localizando a programação oficial\.\.\.$/i, "Finding the official program..."],
        [/^Lendo partes, durações e referências\.\.\.$/i, "Reading parts, durations and references..."],
        [/^Preparando a parte (\d+) da programação\.\.\.$/i, "Preparing program part $1..."],
        [/^Preparando os dados oficiais\.?$/i, "Preparing official data."],
        [/^Consultando os dados e preparando as imagens para o painel\.?$/i, "Fetching data and preparing panel images."],
        [/^Organizando o painel e salvando suas preferências\.?$/i, "Organizing the panel and saving your preferences."]
    ];
    for (const [pattern, replacement] of patterns) {
        if (pattern.test(raw)) return raw.replace(pattern, replacement);
    }
    return window.PanelI18n?.translateValue(raw) || raw;
}

function localizeSourceDiagnostic(message) {
    const raw = String(message || "");
    if (!raw) return raw;
    const translated = window.PanelI18n?.translateValue(raw);
    if (translated && translated !== raw) return translated;
    if (interfaceLocale() !== "en-US") return raw;
    const incompatible = raw.match(/^A fonte retornou uma reunião incompatível com (\d+)\/(\d+) no idioma ([^.]+)\. Os dados válidos foram preservados\.$/i);
    if (incompatible) return uiTextFormat("sourceIncompatible", "The source returned an incompatible meeting for {week}/{year} in language {language}. Valid data was preserved.", { week: incompatible[1], year: incompatible[2], language: incompatible[3] });
    if (/^Cache local será consultado apenas como fallback\.$/i.test(raw)) return uiText("jwLibraryFallback", "Local cache will only be consulted as a backup.");
    if (/^Cache local detectado, mas desativado por configuração\.$/i.test(raw)) return uiText("jwLibraryDisabled", "Local cache detected but disabled by configuration.");
    return raw;
}

let state = null;
let pollTimer = null;
let eventSource = null;
let sseConnected = false;
let sseEverOpened = false;
let sseRetryTimer = null;
let sseFallbackTimer = null;
let sseWatchdogTimer = null;
let sseFirstStatePending = false;
let lowerRevisionPolls = 0;
let fallbackPolling = false;
let clockTimer = null;
let lastKnownRevision = -1;
let weekPickerMode = "number";
let reorderState = null;
let sectionResizeState = null;
let dockLayoutFrame = null;
let dockLayoutInitialized = false;
let dockResizeObserver = null;
let sectionRailResizeObserver = null;
let sectionNavigationFrame = null;
let pinnedSectionId = "";
let pinnedSectionUntil = 0;
let reorderAutoScrollFrame = null;
let loadingShowTimer = null;
let loadingHideTimer = null;
let loadingVisibleAt = 0;
let loadingOperation = 0;
let loadingScope = "";
let videoStateEtag = "";
let renderedPartId = "";
let programPreviewTimer = 0;
let shortcutSignature = "";
let programSignature = "";
let timelineTrackSignature = "";
let timelinePreselectedId = ""; // single-click pre-selection (dashed)
let partPreviewDetailsSignature = "";
let waveformMarkersSignature = "";
let settingsGraphsSignature = "";
let mediaDownloadSignature = "";
let mediaDownloadAnnouncedAt = 0;
let lastI18nAppliedLocale = "";
let pollFailureCount = 0;
let timelineElapsedFloor = { key: "", seconds: 0 };
let timelineSegmentAnchor = null;
const recentToasts = new Map();
let pendingDeleteId = "";
let pendingSettingsReset = "";
let pendingResourceDeleteId = "";
let pendingDiscardAction = null;
let pendingConfirmAction = null;
const dirtyDialogHandlers = new Map();
const dirtyDialogSnapshots = new WeakMap();
let settingsDraft = null;
let pendingSpecialWeek = null;
// Operator edited the week selector: streamed state must not overwrite
// the choice until the picker is reopened or the week is loaded.
let weekPickerDirty = false;
let specialWeekNotifiedFor = "";
let settingsDraftDirty = false;
let sourceLanguages = [];
let settingsSaveQueue = Promise.resolve();
let weekendSongCatalog = [];
let weekendSongCatalogStatus = "idle";
let weekendSongSelectedNumber = 0;
// One FIFO for every presentation mutation (overlay patch, output
// show/hide, operation/nextCue, speaker, timer, rehearsal, video
// play/stop): click order is execution order, so nextCue -> Ocultar
// can never land inverted. Code already running inside the queue
// must call the *Now variants, never re-enqueue (that would deadlock).
let presentationQueue = Promise.resolve();
function enqueuePresentation(taskFn) {
    const task = presentationQueue.then(taskFn);
    presentationQueue = task.catch(() => null);
    return task;
}
// Overlay patches applied optimistically but not yet confirmed by the
// server. Streamed/loaded states re-apply only these fields instead
// of the whole local overlay, so a cover/lower third hidden from the
// phone is not resurrected on screen (or sent back) by a local write.
const pendingOverlayPatches = new Set();
function overlayWithPendingPatches(serverOverlay) {
    let overlay = serverOverlay;
    for (const prepared of pendingOverlayPatches) {
        overlay = { ...overlay, ...prepared.overlayPatch };
    }
    return overlay;
}
const textSaveTimers = [null, null, null, null];
const speakerDraftDirty = new Set();
let speakerBatchSelection = new Set();
let notificationHistory = [];
let notificationSignature = "";
const toastTimers = new WeakMap();
let presentationInViewport = true;
let presentationObserver = null;
let multiviewOpen = false;
let timelineClockTimer = 0;
let commandPaletteResults = [];
let commandPaletteIndex = -1;
let commandPaletteSearchTimer = 0;
let commandPaletteIndexCache = { key: "", entries: [] };
let multiviewTransitionToken = 0;
let preflightRequest = null;
let preflightPendingCount = 0;
let lastPreflightReport = null;
let touchGestureBindings = [];
let timelineCollapseToken = 0;
let timelineCollapseInitialized = false;
let pendingVolumeValue = null;
let pendingVolumeTimer = 0;

window.PanelI18n?.onChange(() => {
    if (state) renderState(state);
});

const defaultShortcuts = () => [
    { id: "cover", action: "cover", key: "C" },
    { id: "part", action: "part", key: "P" },
    { id: "previous-part", action: "previousPart", key: "ArrowLeft" },
    { id: "next-part", action: "nextPart", key: "ArrowRight" },
    { id: "timer", action: "timer", key: "T" },
    { id: "timer-play", action: "timerPlayPause", key: "Space" },
    { id: "speaker-1", action: "speaker1", key: "1" },
    { id: "speaker-2", action: "speaker2", key: "2" },
    { id: "speaker-3", action: "speaker3", key: "3" },
    { id: "speaker-4", action: "speaker4", key: "4" },
    { id: "hide", action: "hide", key: "Escape" },
    { id: "next-cue", action: "nextCue", key: "Enter" },
    { id: "open-search", action: "openSearch", key: "Ctrl+K" },
    { id: "timeline-reset", action: "timelineReset", key: "Ctrl+Alt+R" },
    { id: "open-preflight", action: "openPreflight", key: "Ctrl+Alt+P" },
    { id: "toggle-multiview", action: "toggleMultiview", key: "Ctrl+Alt+M" },
    { id: "media-play-pause", action: "mediaPlayPause", key: "" },
    { id: "media-rewind-10", action: "mediaRewind10", key: "" },
    { id: "media-forward-15", action: "mediaForward15", key: "" },
    { id: "media-stop", action: "mediaStop", key: "" },
    { id: "media-title", action: "mediaTitle", key: "" },
    { id: "opening-song-flow", action: "openingSongFlow", key: "" }
];

function cloneValue(value) {
    return typeof structuredClone === "function" ? structuredClone(value) : JSON.parse(JSON.stringify(value));
}

function defaultPanelSettings() {
    return {
        meetingMode: "auto",
        panelScale: "normal",
        overlayScale: "normal",
        sectionOrder: ["presentation", "program", "timer", "media", "resource", "speakers", "settings"],
        lowerThirdLayout: "split",
        speakerPositions: ["left", "center", "right", "right"],
        speakerSlotCount: 2,
        lowerThirdLongName: "shrink",
        lowerThirdTwoLayout: "content",
        panelTheme: "dark",
        cacheWeeks: 3,
        cacheMaxGb: 8,
        videoQuality: "720p",
        videoQualityChosen: false,
        updateChannel: "stable",
        outputResolution: "auto",
        panelVideoEngine: "plyr",
        overlayVideoEngine: "plyr",
        sourceLanguage: "pt",
        sourceOptions: { officialFirst: true, allowPlaylist: true, jwLibraryMode: "off", cacheRevalidateHours: 72, wolCatalogMode: "suggest", wolCatalogRefreshDays: 7 },
        autoCoverDelaySeconds: 5,
        coverDisplayMode: "cover-yeartext", coverYearTextEnabled: true, coverYearTextDelaySeconds: 10, coverYearTextManual: "",
        coverSourceMidweek: "publication",
        coverSourceWeekend: "publication",
        gridColumns: 3,
        liveIndicatorStyle: "dot",
        liveIndicatorPosition: "top-right",
        performanceOptions: { animations: "full", onlineFonts: true, fastUpdates: true },
        nextCueBehavior: "preview",
        timelineEnabled: true,
        timelineAutomatic: true,
        timelineOpeningSeconds: 300,
        openingCommentsSeconds: 0,
        closingCommentsSeconds: 180,
        timelineTimerStepEnabled: true,
        timelineAutoStartMode: "off",
        meetingTimeSource: "hub",
        meetingTimeManual: "",
        timelineAutoStartLeadSeconds: 60,
        timelineAutoPrepare: true,
        timelineAutoStartOnHide: true,
        mediaDownloadEnabled: true,
        timelineSongCompletePercent: 90,
        timelinePrepareLeadSeconds: 15,
        timelinePrepareAfterHideSeconds: 300,
        timelineUnknownPolicy: "exclude",
        timelinePacingToleranceSeconds: 30,
        timelinePacingWarningSeconds: 120,
        multiviewEnabled: true,
        preflightEnabled: true,
        keepAwakeEnabled: true,
        touchGestures: false,
        touchLongPressMs: 1000,
        touchSwipeThreshold: 72,
        waveformMarkers: "auto",
        qrPanelEnabled: true,
        qrSelectionMode: "all",
        qrDisplayMode: "detailed",
        qrInPartEnabled: true,
        studyMaterialRotationMode: "manual",
        studyMaterialRotationSeconds: 5,
        partQrIds: [],
        partImageHiddenIds: [],
        partStudyDetailsIds: [],
        qrCustomItems: [],
        qrPartIds: [],
        sectionVisibility: { presentation: true, timer: true, program: true, media: true, resource: true, speakers: true, settings: true },
        sectionLayout: { presentation: "1", timer: "1", program: "1", media: "1", resource: "1", speakers: "2", settings: "1" },
        sectionHeight: { presentation: "auto", timer: "auto", program: "auto", media: "auto", resource: "auto", speakers: "auto", settings: "auto" },
        shortcuts: defaultShortcuts()
    };
}

const formButtonLabels = new WeakMap();
const editorFormSessions = new WeakMap();
function resetEditorForm(form) {
    editorFormSessions.set(form, (editorFormSessions.get(form) || 0) + 1);
    setFormBusy(form, false);
    setFormFeedback(form);
}
function setFormBusy(form, busy) {
    const wasBusy = form.getAttribute("aria-busy") === "true";
    form.setAttribute("aria-busy", String(busy));
    for (const button of form.querySelectorAll('button[type="submit"]')) {
        if (!wasBusy || !formButtonLabels.has(button)) formButtonLabels.set(button, button.textContent);
        button.disabled = busy;
        button.textContent = busy ? uiText("savingForm", "Salvando...") : formButtonLabels.get(button);
    }
}

function setFormFeedback(form, message = "", tone = "error") {
    let feedback = form.querySelector(".form-feedback");
    if (!feedback && message) {
        feedback = document.createElement("p");
        feedback.className = "form-feedback";
        feedback.id = `${form.id}-feedback`;
        feedback.setAttribute("role", "status");
        form.setAttribute("aria-describedby", feedback.id);
        (form.querySelector(".modal-body") || form).append(feedback);
    }
    if (!feedback) return;
    feedback.textContent = message;
    feedback.dataset.tone = tone;
    feedback.hidden = !message;
    if (message) feedback.scrollIntoView({ block: "nearest" });
}

const dialogReturnFocus = new WeakMap();
const dialogReturnScroll = new WeakMap();

function dialogFormSnapshot(dialog) {
    return [...dialog.querySelectorAll("input, select, textarea")].map((field) => [
        field.id || field.name || field.type,
        field.type === "checkbox" || field.type === "radio" ? field.checked : field.value,
        field.type === "file" ? [...field.files].map((file) => `${file.name}:${file.size}`).join(",") : ""
    ].join("\u0001")).join("\u0002");
}
function dialogIsDirty(dialog) {
    if (dialog === elements.settingsDialog) return settingsDraftDirty;
    if (!dirtyDialogHandlers.has(dialog)) return false;
    const snapshot = dirtyDialogSnapshots.get(dialog);
    return snapshot !== undefined && snapshot !== dialogFormSnapshot(dialog);
}
const dirtyDialogTouched = new WeakSet();
function registerDirtyDialog(dialog, discard) {
    if (!dialog) return;
    dirtyDialogHandlers.set(dialog, discard);
    if (!dialog.dataset.dirtyGuardWired) {
        dialog.dataset.dirtyGuardWired = "1";
        dialog.addEventListener("input", () => dirtyDialogTouched.add(dialog), true);
        dialog.addEventListener("change", () => dirtyDialogTouched.add(dialog), true);
    }
}
window.PanelDialogGuard = { register: registerDirtyDialog, requestClose: (dialog) => requestDialogClose(dialog) };

function showDialog(dialog, source = document.activeElement) {
    if (!dialog) return;
    if (source?.isConnected && !dialog.contains(source)) dialogReturnFocus.set(dialog, source);
    // Closing must land exactly where the operator opened the dialog,
    // even if re-renders/masonry moved the page behind it meanwhile.
    if (!dialog.open) dialogReturnScroll.set(dialog, { x: window.scrollX, y: window.scrollY });
    const pageScroll = { x: window.scrollX, y: window.scrollY };
    const restorePageScroll = () => window.scrollTo(pageScroll.x, pageScroll.y);
    const pendingClose = dialogCloseTimers.get(dialog);
    if (pendingClose) window.clearTimeout(pendingClose);
    dialogCloseTimers.delete(dialog);
    dialogTransitionTokens.set(dialog, (dialogTransitionTokens.get(dialog) || 0) + 1);
    window.PanelMotion?.cancel(dialog);
    if (!dialog.open) dialog.showModal();
    restorePageScroll();
    dialog.classList.remove("is-closing");
    dialog.classList.add("is-open");
    if (!openDialogStack.includes(dialog)) openDialogStack.push(dialog);
    if (dirtyDialogHandlers.has(dialog)) {
        dirtyDialogTouched.delete(dialog);
        dirtyDialogSnapshots.set(dialog, dialogFormSnapshot(dialog));
        // Editors populate fields right after opening (render/poll); that is
        // not a user edit. Re-baseline until the operator actually types.
        const rebaseline = () => {
            if (dialog.open && !dirtyDialogTouched.has(dialog)) {
                dirtyDialogSnapshots.set(dialog, dialogFormSnapshot(dialog));
            }
        };
        window.requestAnimationFrame(rebaseline);
        window.setTimeout(rebaseline, 350);
    }
    bringPriorityHudToFront();
    window.PanelMotion?.openDialog(dialog, source);
    if (dialog.id === "settingsDialog") dialog.querySelector(".settings-pages")?.scrollTo({ top: 0 });
    if (!dialog.contains(document.activeElement) || document.activeElement === dialog) {
        // Land on the first field (or the title), never on the close X:
        // a screen reader should hear what the dialog is, not "Fechar".
        const titleId = dialog.getAttribute("aria-labelledby");
        const title = titleId ? document.getElementById(titleId) : dialog.querySelector("h2");
        if (title && !title.hasAttribute("tabindex")) title.setAttribute("tabindex", "-1");
        // First VISIBLE field: hidden settings pages/panels must not
        // swallow the initial focus (it would land nowhere audible).
        const isVisible = (el) => Boolean(el) && !el.disabled
            && (typeof el.checkVisibility === "function"
                ? el.checkVisibility({ checkOpacity: true, checkVisibilityCSS: true })
                : el.getClientRects().length > 0);
        const fields = dialog.querySelectorAll(
            "[autofocus], input:not([type=hidden]):not([disabled]), select:not([disabled]), textarea:not([disabled])");
        const initial = [...fields].find(isVisible)
            || title
            || [...dialog.querySelectorAll("button:not([disabled]):not(.modal-close)")].find(isVisible);
        initial?.focus?.({ preventScroll: true });
    }
    window.requestAnimationFrame(restorePageScroll);
}

function closeDialog(dialog) {
    if (!dialog?.open || dialog.classList.contains("is-closing")) return;
    const token = (dialogTransitionTokens.get(dialog) || 0) + 1;
    dialogTransitionTokens.set(dialog, token);
    const pendingClose = dialogCloseTimers.get(dialog);
    if (pendingClose) window.clearTimeout(pendingClose);
    const motionDuration = window.PanelMotion?.closeDialog(dialog) || 0;
    dialog.classList.add("is-closing");
    dialog.classList.remove("is-open");
    const reduced = document.body?.dataset.motion === "reduced"
        || document.body?.dataset.motion === "off"
        || window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    const closeDelay = motionDuration || (reduced ? 0 : Math.round((window.PanelMotion?.policy?.dialogExit || 0.18) * 1000));
    const timer = window.setTimeout(() => {
        if (dialogTransitionTokens.get(dialog) !== token || !dialog.classList.contains("is-closing")) return;
        dialog.close();
        dialog.classList.remove("is-closing");
        dialogCloseTimers.delete(dialog);
        syncPriorityHud();
        const returnTo = dialogReturnFocus.get(dialog);
        dialogReturnFocus.delete(dialog);
        const returnScroll = dialogReturnScroll.get(dialog);
        dialogReturnScroll.delete(dialog);
        if (!document.querySelector("dialog[open]")) {
            // A narrow-bar proxy's original is display:none; focus
            // would vanish, so land on the visible More trigger.
            const narrowOriginals = [document.getElementById("profileTrigger"), elements.openSearch, elements.openSettings];
            const target = returnTo?.isConnected && returnTo.checkVisibility?.() !== false
                ? returnTo
                : narrowOriginals.includes(returnTo) ? elements.headerMoreTrigger : null;
            target?.focus?.({ preventScroll: true });
            if (returnScroll && (Math.abs(window.scrollY - returnScroll.y) > 1 || Math.abs(window.scrollX - returnScroll.x) > 1)) {
                window.scrollTo(returnScroll.x, returnScroll.y);
                window.requestAnimationFrame(() => window.scrollTo(returnScroll.x, returnScroll.y));
            }
        }
    }, closeDelay);
    dialogCloseTimers.set(dialog, timer);
}

function closeDialogsForFullscreen() {
    settingsDraft = null;
    settingsDraftDirty = false;
    applyPanelFontScale(state?.settings?.panelScale, { persist: true });
    for (const dialog of document.querySelectorAll("dialog[open]")) {
        const pendingClose = dialogCloseTimers.get(dialog);
        if (pendingClose) window.clearTimeout(pendingClose);
        dialogCloseTimers.delete(dialog);
        dialogTransitionTokens.set(dialog, (dialogTransitionTokens.get(dialog) || 0) + 1);
        window.PanelMotion?.cancel(dialog);
        dialog.classList.remove("is-open", "is-closing");
        dialog.close();
    }
    for (const disclosure of document.querySelectorAll("details[open]")) disclosure.open = false;
}

// Week/meeting switch and panel startup: Astryx skeleton for the
// content that changes (summary, timeline, program, media, with text
// and button shapes). The nav/topbar and week toolbar do not change
// on a week switch, so they stay real and functional above it.
// One polite status announces the load.
function skeletonShape(className) {
    const node = document.createElement("div");
    node.className = `ui-skeleton ${className}`;
    return node;
}
function skeletonRow(className, shapes) {
    const row = document.createElement("div");
    row.className = className;
    for (const shape of shapes) row.append(skeletonShape(shape));
    return row;
}
function clearWeekSkeleton() {
    const shell = document.querySelector(".app-shell");
    shell?.classList.remove("is-week-loading");
    shell?.removeAttribute("aria-busy");
    document.body.classList.remove("is-page-loading");
    document.querySelector(".page-skeleton")?.remove();
    document.querySelector("#weekLoadingStatus")?.remove();
}
function showWeekSkeleton(title, message) {
    clearWeekSkeleton();
    const shell = document.querySelector(".app-shell");
    shell?.classList.add("is-week-loading");
    shell?.setAttribute("aria-busy", "true");
    // Old-week content is display:none via .is-week-loading; the
    // header/toolbar stay operable (they do not change with the week).
    document.body.classList.add("is-page-loading");
    const status = document.createElement("span");
    status.id = "weekLoadingStatus";
    status.className = "visually-hidden";
    status.setAttribute("role", "status");
    status.textContent = title;
    document.body.append(status);

    const root = document.createElement("div");
    root.className = "week-skeleton page-skeleton";
    root.setAttribute("aria-hidden", "true");
    const page = document.createElement("div");
    page.className = "page-skeleton-inner";

    // Summary card: label, title, description lines, buttons, cover.
    const summary = document.createElement("section");
    summary.className = "page-skeleton-card page-skeleton-summary week-skeleton-summary";
    const summaryMain = document.createElement("div");
    summaryMain.className = "page-skeleton-stack is-loose";
    summaryMain.append(
        skeletonShape("ui-skeleton-text week-skeleton-label"),
        skeletonShape("page-skeleton-title"),
        skeletonShape("ui-skeleton-text page-skeleton-line"),
        skeletonShape("ui-skeleton-text page-skeleton-line is-short"),
        skeletonRow("page-skeleton-actions", ["page-skeleton-button is-wide", "page-skeleton-button"]));
    const note = document.createElement("div");
    note.className = "week-skeleton-note";
    const strong = document.createElement("strong");
    strong.className = "week-skeleton-status-title";
    strong.textContent = title;
    const text = document.createElement("span");
    text.className = "week-skeleton-status-message";
    text.textContent = message;
    const progress = document.createElement("div");
    progress.className = "loading-progress week-skeleton-progress";
    progress.append(document.createElement("span"));
    note.append(strong, text, progress);
    summaryMain.append(note);
    summary.append(summaryMain, skeletonShape("page-skeleton-cover"));
    page.append(summary);

    // Timeline card: heading text + button, segments, time labels.
    const timeline = document.createElement("section");
    timeline.className = "page-skeleton-card";
    timeline.append(skeletonRow("page-skeleton-heading",
        ["page-skeleton-h2", "page-skeleton-button is-small"]));
    timeline.append(skeletonRow("page-skeleton-timeline",
        ["page-skeleton-seg is-wide", "page-skeleton-seg", "page-skeleton-seg is-narrow",
         "page-skeleton-seg", "page-skeleton-seg is-wide"]));
    timeline.append(skeletonRow("page-skeleton-times",
        ["ui-skeleton-text page-skeleton-time", "ui-skeleton-text page-skeleton-time",
         "ui-skeleton-text page-skeleton-time"]));
    page.append(timeline);

    // Program card: heading + tools, part rows (dot, texts, button).
    const program = document.createElement("section");
    program.className = "page-skeleton-card";
    program.append(skeletonRow("page-skeleton-heading",
        ["page-skeleton-h2", "page-skeleton-button", "page-skeleton-button is-small"]));
    for (let i = 0; i < 4; i += 1) {
        const row = document.createElement("div");
        row.className = "page-skeleton-part";
        const texts = document.createElement("div");
        texts.className = "page-skeleton-stack";
        texts.append(skeletonShape("ui-skeleton-text page-skeleton-part-title"),
            skeletonShape("ui-skeleton-text page-skeleton-line is-short"));
        row.append(skeletonShape("ui-skeleton-circle page-skeleton-dot"), texts,
            skeletonShape("page-skeleton-button"));
        program.append(row);
    }
    page.append(program);

    // Media card: heading + thumbnail grid with captions.
    const media = document.createElement("section");
    media.className = "page-skeleton-card";
    media.append(skeletonRow("page-skeleton-heading",
        ["page-skeleton-h2 is-short", "page-skeleton-button is-wide"]));
    const grid = document.createElement("div");
    grid.className = "page-skeleton-media-grid";
    for (let i = 0; i < 4; i += 1) {
        const item = document.createElement("div");
        item.className = "page-skeleton-stack";
        item.append(skeletonShape("page-skeleton-thumb"),
            skeletonShape("ui-skeleton-text page-skeleton-line is-short"));
        grid.append(item);
    }
    media.append(grid);
    page.append(media);

    root.append(page);
    const anchor = shell?.querySelector(".meeting-toolbar") || shell?.querySelector(".app-header");
    if (anchor) anchor.after(root);
    else document.body.append(root);
    requestAnimationFrame(() => root.classList.add("is-visible"));
}

function showLoading(title, message, options = {}) {
    const operation = ++loadingOperation;
    window.clearTimeout(loadingShowTimer);
    window.clearTimeout(loadingHideTimer);
    loadingScope = options.scope || "";
    const shownTitle = window.PanelI18n?.translateValue(title) || title;
    const shownMessage = localizeLoadingMessage(message);
    if (loadingScope === "week") {
        elements.loadingLayer.hidden = true;
        elements.loadingLayer.classList.remove("is-visible");
        showWeekSkeleton(shownTitle, shownMessage);
        loadingVisibleAt = performance.now();
        return operation;
    }
    clearWeekSkeleton();
    elements.loadingTitle.textContent = shownTitle;
    elements.loadingMessage.textContent = shownMessage;
    delete elements.loadingLayer.dataset.status;
    elements.loadingProgressBar.style.setProperty("--loading-level", "0%");
    elements.loadingProgress?.setAttribute("aria-valuenow", "0");
    elements.loadingLayer.hidden = false;
    loadingVisibleAt = performance.now();
    requestAnimationFrame(() => {
        if (operation === loadingOperation) {
            elements.loadingLayer.classList.add("is-visible");
        }
    });
    return operation;
}

function updateLoadingProgress(progress, message = "") {
    const safeProgress = Math.max(0, Math.min(100, Number(progress) || 0));
    elements.loadingProgressBar.style.setProperty("--loading-level", `${safeProgress}%`);
    elements.loadingProgress?.setAttribute("aria-valuenow", String(Math.round(safeProgress)));
    if (message) elements.loadingMessage.textContent = localizeLoadingMessage(message);
    const weekBar = document.querySelector(".week-skeleton-progress span");
    if (weekBar) weekBar.style.setProperty("--loading-level", `${safeProgress}%`);
    const weekMessage = document.querySelector(".week-skeleton-status-message");
    if (weekMessage && message) weekMessage.textContent = localizeLoadingMessage(message);
}

function hideLoading(operation) {
    if (operation && operation !== loadingOperation) return;
    window.clearTimeout(loadingShowTimer);
    window.clearTimeout(loadingHideTimer);
    const elapsed = loadingVisibleAt ? performance.now() - loadingVisibleAt : 800;
    const delay = Math.max(0, 800 - elapsed);
    if (loadingScope === "week") {
        const weekBar = document.querySelector(".week-skeleton-progress span");
        if (weekBar) weekBar.style.setProperty("--loading-level", "100%");
        loadingHideTimer = window.setTimeout(() => {
            if (operation && operation !== loadingOperation) return;
            for (const node of document.querySelectorAll(".week-skeleton")) node.classList.add("is-leaving");
            window.setTimeout(() => {
                if (operation && operation !== loadingOperation) return;
                clearWeekSkeleton();
                loadingScope = "";
                loadingVisibleAt = 0;
            }, 160);
        }, delay);
        return;
    }
    const layerDelay = elements.loadingLayer.hidden ? 0 : delay;
    elements.loadingProgressBar.style.setProperty("--loading-level", "100%");
    elements.loadingProgress?.setAttribute("aria-valuenow", "100");
    loadingHideTimer = window.setTimeout(() => {
        if (operation && operation !== loadingOperation) return;
        elements.loadingLayer.classList.remove("is-visible");
        window.setTimeout(() => {
            if (!elements.loadingLayer.classList.contains("is-visible")) {
                elements.loadingLayer.hidden = true;
                loadingVisibleAt = 0;
            }
        }, 180);
    }, layerDelay);
}

function showLoadingError(operation, error) {
    if (operation && operation !== loadingOperation) return;
    window.clearTimeout(loadingShowTimer);
    window.clearTimeout(loadingHideTimer);
    const elapsed = loadingVisibleAt ? performance.now() - loadingVisibleAt : 0;
    if (loadingScope === "week") {
        const summary = document.querySelector(".page-skeleton");
        if (summary) {
            summary.classList.add("is-error", "is-visible");
            const title = summary.querySelector(".week-skeleton-status-title");
            const text = summary.querySelector(".week-skeleton-status-message");
            if (title) title.textContent = uiText("operationFailed", "Falha na operação.");
            if (text) text.textContent = error?.message || uiText("operationFailed", "Falha na operação.");
            const status = document.querySelector("#weekLoadingStatus");
            if (status) {
                status.setAttribute("role", "alert");
                status.textContent = `${uiText("operationFailed", "Falha na operação.")} ${error?.message || ""}`.trim();
            }
        }
        loadingHideTimer = window.setTimeout(() => hideLoading(operation), Math.max(2200 - elapsed, 0));
        return;
    }
    elements.loadingLayer.dataset.status = "error";
    elements.loadingTitle.textContent = uiText("operationFailed", "Falha na operação.");
    elements.loadingMessage.textContent = error?.message || uiText("operationFailed", "Falha na operação.");
    elements.loadingProgressBar.style.setProperty("--loading-level", "100%");
    elements.loadingProgress?.setAttribute("aria-valuenow", "100");
    elements.loadingLayer.hidden = false;
    elements.loadingLayer.classList.add("is-visible");
    loadingHideTimer = window.setTimeout(() => hideLoading(operation), Math.max(2200 - elapsed, 0));
}

// Server messages name the size limit ("até 128 MB", "até 2 GB"); the
// generic catalog text drops it, so surface it when it is known.
function errorDisplayText(code, raw, params = {}) {
    if (code === "mediaTooLarge" && !params?.limit) {
        const match = String(raw || "").match(/(\d+(?:[.,]\d+)?)\s*(KB|MB|GB)\b/i);
        if (match) {
            return uiTextFormat("mediaTooLargeLimit",
                "O arquivo é grande demais (limite: {limit}). Escolha um arquivo menor.",
                { ...params, limit: `${match[1]} ${match[2].toUpperCase()}` });
        }
    }
    return uiTextFormat(code, raw, params || {});
}

function friendlyError(error, fallback = uiText("unableAction", "Não foi possível concluir a ação.")) {
    const raw = String(error?.message || error || "").trim();
    if (!raw) return fallback;
    if (error?.code) return errorDisplayText(error.code, raw, error.params || {});
    const inferred = inferErrorCode(raw, "error");
    if (inferred && inferred !== "serverRequestFailed") return errorDisplayText(inferred, raw, {});
    if (/formatar uma cadeia|índice \(baseado em zero\)|lista de argumentos/i.test(raw)) {
        return uiText("weekReadFailed", "Não foi possível ler essa semana. Tente atualizar novamente.");
    }
    if (/failed to fetch|networkerror|servidor indisponível/i.test(raw)) {
        return uiText("serverUnavailable", "Servidor local indisponível. Abra o painel novamente.");
    }
    if (interfaceLocale() === "en-US" && /[À-ÿ]|não|erro|fonte|semana|servidor/i.test(raw)) {
        return uiText("serverRequestFailed", "O servidor não conseguiu concluir a solicitação.");
    }
    return window.PanelI18n?.translateValue(raw) || (raw.length > 150 ? `${raw.slice(0, 147)}...` : raw);
}

function setConnection(status, label) {
    elements.connectionStatus.classList.toggle("is-online", status === "online");
    elements.connectionStatus.classList.toggle("is-error", status === "error");
    // Error labels may carry a raw server message: route through
    // friendlyError so EN never shows raw PT and the text is actionable.
    const text = status === "error"
        ? friendlyError(label || uiText("serverUnavailable", "Servidor indisponível"))
        : (label || "");
    if (text && elements.connectionLabel.textContent !== text) elements.connectionLabel.textContent = text;
    // The accessible name always carries the state: at narrow widths the
    // visible label collapses to the dot, so the button must not go nameless.
    const statusText = elements.connectionLabel.textContent.trim()
        || uiText("connecting", "Conectando");
    elements.connectionStatus.setAttribute("aria-label",
        uiTextFormat("connectionStatusLabel", "Conexão: {status}. Ver estado das atualizações", { status: statusText }));
    elements.connectionStatus.title = statusText;
}

// The More menu proxies the hidden history/theme/guide originals; keep its
// badge, accessible name and theme copy in sync with them.
function syncHeaderMore() {
    const count = Number(elements.historyCount?.textContent) || 0;
    const show = count > 0 && !elements.historyCount?.hidden;
    for (const badge of [elements.headerMoreCount, elements.headerMoreHistoryCount]) {
        if (!badge) continue;
        badge.textContent = String(count);
        badge.hidden = !show;
    }
    if (elements.headerMoreTrigger) {
        elements.headerMoreTrigger.setAttribute("aria-label", show
            ? uiTextFormat("headerMoreNotifications", "Mais ações — {count} no histórico de notificações", { count })
            : uiText("headerMore", "Mais ações"));
    }
    if (elements.headerMoreProfileName) {
        elements.headerMoreProfileName.textContent =
            document.getElementById("profileTriggerName")?.textContent || "";
    }
    const dark = document.body.dataset.panelTheme !== "light";
    if (elements.headerThemeLabel) {
        elements.headerThemeLabel.textContent = dark
            ? uiText("enableLight", "Ativar modo claro")
            : uiText("enableDark", "Ativar modo escuro");
    }
    if (elements.headerThemeDesc) {
        elements.headerThemeDesc.textContent = dark
            ? uiText("headerThemeDescDark", "Atual: escuro")
            : uiText("headerThemeDescLight", "Atual: claro");
    }
}

function renderNotificationHistory(entries = notificationHistory) {
    const merged = new Map();
    for (const entry of [...notificationHistory, ...(Array.isArray(entries) ? entries : [])]) {
        if (entry?.id) merged.set(entry.id, entry);
    }
    const normalized = [...merged.values()].slice(-100);
    const signature = JSON.stringify([interfaceLocale(), normalized.map((entry) => [entry.id, entry.timestamp, entry.message, entry.code, entry.params, entry.tone])]);
    if (signature === notificationSignature) return;
    notificationSignature = signature;
    notificationHistory = normalized;
    elements.notificationHistoryList.replaceChildren();
    if (!normalized.length) {
        const empty = document.createElement("p");
        empty.className = "notification-history-empty ui-empty-state";
        empty.textContent = uiText("noNotifications", "Nenhuma notificação nesta sessão.");
        elements.notificationHistoryList.append(empty);
    }
    else {
        for (const entry of [...normalized].reverse()) {
            const item = document.createElement("article");
            item.className = `notification-history-item is-${entry.tone === "error" ? "error" : "info"}`;
            const date = new Date(entry.timestamp);
            const time = Number.isNaN(date.getTime()) ? uiText("now", "Agora") : date.toLocaleString(interfaceLocale(), { year: "2-digit", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit" });
            const timeElement = document.createElement("time");
            const messageElement = document.createElement("p");
            timeElement.textContent = time;
            messageElement.textContent = entry.code
                ? errorDisplayText(entry.code, entry.message || "", entry.params || {})
                : (window.PanelI18n?.translateValue(entry.message) || entry.message);
            item.append(timeElement, messageElement);
            elements.notificationHistoryList.append(item);
        }
    }
    elements.historyCount.textContent = String(Math.min(normalized.length, 99));
    elements.historyCount.hidden = normalized.length === 0;
    syncHeaderMore();
}

function recordNotification(entry) {
    notificationHistory = [...notificationHistory.filter((item) => item.id !== entry.id), entry].slice(-100);
    notificationSignature = "";
    renderNotificationHistory();
    fetch("/api/notification", {
        method: "POST",
        cache: "no-store",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(entry)
    }).catch(() => {});
}

const keyedToasts = new Map();
const toastState = new WeakMap();
const recordedToastHistoryKeys = new Set();

function syncToastTopLayer() {
    const region = elements.toastRegion;
    if (!region?.showPopover) return;
    const modalOpen = Boolean(document.querySelector("dialog[open]"));
    const showing = region.matches(":popover-open");
    try {
        if (modalOpen && region.children.length && !showing) region.showPopover();
        else if ((!modalOpen || !region.children.length) && showing) region.hidePopover();
    } catch { /* popover unsupported: toasts keep the fixed layer */ }
}
function dismissToast(toast, { user = false } = {}) {
    if (!toast || !toast.isConnected || toast.dataset.closing === "true") return;
    const entry = toastState.get(toast);
    const timer = toastTimers.get(toast);
    if (timer) window.clearTimeout(timer);
    toastTimers.delete(toast);
    toast.dataset.closing = "true";
    toast.classList.add("is-closing");
    toast.classList.remove("is-timing");
    if (user) entry?.onDismiss?.();
    const reduced = document.body?.dataset.motion === "reduced"
        || document.body?.dataset.motion === "off"
        || window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    // A keyed toast stays registered while it animates out: a notify() with
    // the same key in that window reopens this element (cancelling the
    // removal below) instead of stacking a second toast with the same id.
    const removeTimer = window.setTimeout(() => {
        if (toast.dataset.closing !== "true") return;
        const key = toast.dataset.toastKey || "";
        if (key && keyedToasts.get(key) === toast) keyedToasts.delete(key);
        toast.remove();
        syncToastTopLayer();
    }, reduced ? 0 : Math.round((window.PanelMotion?.policy?.quick || 0.15) * 1000));
    if (entry) entry.removeTimer = removeTimer;
}

function armToast(toast, duration) {
    const entry = toastState.get(toast);
    if (!entry) return;
    entry.duration = duration;
    window.clearTimeout(toastTimers.get(toast));
    toastTimers.delete(toast);
    toast.classList.remove("is-timing");
    if (!duration || entry.paused) return;
    toast.style.setProperty("--toast-duration", `${duration}ms`);
    void toast.offsetWidth;
    toast.classList.add("is-timing");
    toastTimers.set(toast, window.setTimeout(() => dismissToast(toast), duration));
}

const TOAST_ICONS = {
    info: '<svg viewBox="0 0 20 20"><circle cx="10" cy="10" r="7.5"/><path d="M10 9v4.5M10 6.6v.1"/></svg>',
    success: '<svg viewBox="0 0 20 20"><circle cx="10" cy="10" r="7.5"/><path d="m6.8 10.2 2.2 2.2 4.2-4.6"/></svg>',
    warning: '<svg viewBox="0 0 20 20"><path d="M10 3.2 17.4 16H2.6L10 3.2ZM10 8v3.6M10 13.6v.1"/></svg>',
    error: '<svg viewBox="0 0 20 20"><circle cx="10" cy="10" r="7.5"/><path d="M10 6v4.6M10 13.4v.1"/></svg>'
};

// One toast system for every notice. A keyed toast (options.key) is updated
// in place instead of stacking duplicates: progress notices pass
// duration: 0 + progress + record: false while running, then a final
// tone/duration with record: true so the result lands in the history once.
function notify(message, tone = "info", options = {}) {
    const originalMessage = String(message?.message || message);
    const messageCode = message?.code || inferErrorCode(originalMessage, tone);
    const rawMessage = tone === "error" ? friendlyError(message) : originalMessage;
    const displayMessage = messageCode
        ? errorDisplayText(messageCode, originalMessage, message?.params || {})
        : (window.PanelI18n?.translateValue(rawMessage) || rawMessage);
    const key = options.key || "";
    let toast = key ? keyedToasts.get(key) : null;
    const isNew = !toast?.isConnected;
    if (!isNew && toast.dataset.closing === "true") {
        // Reopen the toast that is still animating out: same element, same
        // id/progress ids, no duplicate in the region.
        const entry = toastState.get(toast);
        if (entry?.removeTimer) window.clearTimeout(entry.removeTimer);
        if (entry) entry.removeTimer = 0;
        delete toast.dataset.closing;
        toast.classList.remove("is-closing");
        window.UIKit?.toastIn(toast);
    }
    if (!key) {
        const toastKey = `${tone}|${displayMessage}`;
        const nowMs = Date.now();
        if (nowMs - (recentToasts.get(toastKey) || 0) < 10000) return null;
        recentToasts.set(toastKey, nowMs);
    }
    if (isNew) {
        while (elements.toastRegion.children.length >= 3) {
            const victim = [...elements.toastRegion.children].find((child) => !child.dataset.toastKey)
                || elements.toastRegion.firstElementChild;
            if (!victim) break;
            if (victim.dataset.toastKey && keyedToasts.get(victim.dataset.toastKey) === victim) {
                keyedToasts.delete(victim.dataset.toastKey);
            }
            victim.remove();
        }
        toast = document.createElement("div");
        const icon = document.createElement("span");
        icon.className = "toast-icon";
        icon.setAttribute("aria-hidden", "true");
        const content = document.createElement("div");
        content.className = "toast-content";
        const text = document.createElement("span");
        text.className = "toast-message";
        const detail = document.createElement("div");
        detail.className = "toast-detail";
        detail.hidden = true;
        const progress = document.createElement("div");
        progress.className = "toast-progress";
        // Decorative for AT: the toast itself (role=status/alert)
        // announces the message; a live progressbar would chatter %.
        progress.setAttribute("aria-hidden", "true");
        progress.hidden = true;
        progress.append(document.createElement("span"));
        const action = document.createElement("button");
        action.type = "button";
        action.className = "toast-action";
        action.hidden = true;
        content.append(text, detail, progress, action);
        const close = document.createElement("button");
        close.type = "button";
        close.className = "toast-close";
        close.setAttribute("aria-label", uiText("toastClose", "Fechar"));
        close.innerHTML = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="m4 4 8 8M12 4l-8 8"/></svg>';
        close.addEventListener("click", () => dismissToast(toast, { user: true }));
        toast.append(icon, content, close);
        toastState.set(toast, { duration: 0, paused: false, onDismiss: null, removeTimer: 0 });
        // Hovering or focusing a toast pauses its timer so it can be read.
        const pauseToast = () => {
            const entry = toastState.get(toast);
            if (!entry) return;
            entry.paused = true;
            window.clearTimeout(toastTimers.get(toast));
            toast.classList.remove("is-timing");
        };
        const resumeToast = () => {
            const entry = toastState.get(toast);
            if (!entry) return;
            entry.paused = false;
            if (entry.duration) armToast(toast, Math.min(entry.duration, 1800));
        };
        toast.addEventListener("pointerenter", pauseToast);
        toast.addEventListener("focusin", pauseToast);
        toast.addEventListener("pointerleave", resumeToast);
        toast.addEventListener("focusout", resumeToast);
        if (key) keyedToasts.set(key, toast);
        elements.toastRegion.append(toast);
        window.UIKit?.toastIn(toast);
        syncToastTopLayer();
    }
    if (options.id) toast.id = options.id;
    toast.className = `toast toast-${tone}${options.className ? ` ${options.className}` : ""}`;
    toast.dataset.toastKey = key;
    toast.setAttribute("role", tone === "error" ? "alert" : "status");
    const entry = toastState.get(toast);
    entry.onDismiss = options.onDismiss || null;
    const icon = toast.querySelector(".toast-icon");
    icon.innerHTML = options.spinner
        ? '<span class="ui-spinner" aria-hidden="true"></span>'
        : (TOAST_ICONS[tone] || TOAST_ICONS.info);
    toast.querySelector(".toast-message").textContent = displayMessage;
    const detail = toast.querySelector(".toast-detail");
    detail.textContent = options.detail || "";
    detail.hidden = !options.detail;
    // Progress detail (%/ETA) updates constantly inside role=status:
    // keep it visual-only so screen readers hear start/finish, not %.
    // announceDetail opts out when the detail is an instruction, not a %.
    if (!options.announceDetail
        && Number.isFinite(Number(options.progress)) && options.progress != null) {
        detail.setAttribute("aria-hidden", "true");
    } else detail.removeAttribute("aria-hidden");
    // Persistent working state (installing): no close button to lose
    // the only visible state; visibility keeps the grid column.
    toast.querySelector(".toast-close").style.visibility =
        options.hideClose ? "hidden" : "";
    const actionButton = toast.querySelector(".toast-action");
    if (actionButton) {
        const action = options.action;
        actionButton.hidden = !action?.label;
        actionButton.textContent = action?.label || "";
        actionButton.onclick = action?.onClick ? () => { dismissToast(toast, { user: true }); action.onClick(); } : null;
    }
    const progress = toast.querySelector(".toast-progress");
    const hasProgress = Number.isFinite(Number(options.progress)) && options.progress != null;
    progress.hidden = !hasProgress;
    if (hasProgress) {
        const percent = Math.max(0, Math.min(100, Number(options.progress) || 0));
        if (options.progressId) progress.id = options.progressId;
        // aria-valuenow="0" is the ui-kit indeterminate state (bar travels
        // instead of sitting empty); the bar itself stays aria-hidden.
        progress.setAttribute("aria-valuenow", String(Math.round(percent)));
        progress.firstElementChild.style.width = `${percent}%`;
    } else {
        progress.removeAttribute("aria-valuenow");
    }
    // Reading time scales with length; errors stay long enough to
    // read (history keeps them after). Same corner always.
    const toastChars = String(originalMessage || "").length
        + String(options.detail || "").length;
    const toastDuration = options.duration
        ?? Math.max(tone === "error" ? 12000 : 6000,
            Math.min(20000, 4000 + toastChars * 45));
    armToast(toast, toastDuration);
    if (options.record !== false) {
        const historyKey = options.historyKey || "";
        if (!historyKey || !recordedToastHistoryKeys.has(historyKey)) {
            if (historyKey) recordedToastHistoryKeys.add(historyKey);
            recordNotification({
                id: historyKey ? `toast-${historyKey}` : `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
                timestamp: new Date().toISOString(),
                message: options.historyMessage || originalMessage,
                code: options.historyCode ?? messageCode,
                params: message?.params || {},
                tone
            });
        }
    }
    return toast;
}

function notifyKey(key, fallback, tone = "info", params = {}) {
    notify({ code: key, message: fallback, params }, tone);
}

function inferErrorCode(message, tone) {
    if (tone !== "error") return "";
    if (/formatar uma cadeia|índice \(baseado em zero\)|lista de argumentos/i.test(message)) return "weekReadFailed";
    if (/semana ISO inválida/i.test(message)) return "invalidWeek";
    if (/servidor remoto retornou.*404|não localizado/i.test(message)) return "remoteNotFound";
    if (/servidor remoto retornou/i.test(message)) return "remoteError";
    if (/nenhuma rota oficial respondeu|fonte online/i.test(message)) return "sourceUnavailable";
    if (/não trouxe o programa|formato da página/i.test(message)) return "programNotFound";
    if (/dados de outra semana|reunião .* não foi substituída/i.test(message)) return "wrongWeek";
    if (/link da miniatura.*inválido/i.test(message)) return "thumbnailInvalid";
    if (/referência oficial não possui uma mídia reproduzível/i.test(message)) return "officialMediaUnavailable";
    if (/sem conexão com o (hub|site oficial)/i.test(message)) return "hubOffline";
    if (/recusou a identificação|senha errada/i.test(message)) return "obsAuthFailed";
    if (/guardar a senha do OBS/i.test(message)) return "obsPasswordSaveFailed";
    if (/OBS/i.test(message) && /não respondeu|inacessível|encerrou a conexão|recusou a conexão|parou de responder|não confirmou/i.test(message)) return "obsUnreachable";
    if (/limite de perfis/i.test(message)) return "profileLimit";
    if (/perfil não encontrado/i.test(message)) return "profileNotFound";
    if (/não é um backup válido/i.test(message)) return "backupInvalid";
    if (/não há restauração para desfazer/i.test(message)) return "backupUndoEmpty";
    if (/não é um perfil de congregação válido/i.test(message)) return "profileFileInvalid";
    if (/canal estável não a oferece/i.test(message)) return "stableChannelDevLatest";
    return interfaceLocale() === "en-US" && /[À-ÿ]|não|erro|fonte|semana|servidor/i.test(message) ? "serverRequestFailed" : "";
}

function formatUpdatedAt(value) {
    if (!value) return uiText("noUpdate", "Sem atualização registrada");
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return uiText("updatedLocally", "Atualizado localmente");
    return `${uiText("updated", "Atualizado")}: ${date.toLocaleString(interfaceLocale(), { dateStyle: "short", timeStyle: "short" })}`;
}

function formatTimestamp(value, empty = uiText("notRecorded", "Ainda não registrado")) {
    if (!value) return empty;
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return empty;
    return date.toLocaleString(interfaceLocale(), { dateStyle: "short", timeStyle: "short" });
}

function formatCacheAge(value) {
    const time = value ? new Date(value).getTime() : NaN;
    if (!Number.isFinite(time)) return "";
    const minutes = Math.max(0, Math.round((Date.now() - time) / 60000));
    if (minutes < 2) return uiText("cacheAgeNow", "atualizada agora");
    if (minutes < 60) return uiTextFormat("cacheAgeMinutes", "há {count} min", { count: minutes });
    const hours = Math.round(minutes / 60);
    if (hours < 48) return uiTextFormat("cacheAgeHours", "há {count} h", { count: hours });
    return uiTextFormat("cacheAgeDays", "há {count} dias", { count: Math.round(hours / 24) });
}

function setCssColor(name, value) {
    if (/^#[0-9a-f]{6}$/i.test(String(value || ""))) document.documentElement.style.setProperty(name, value);
}

function blendHexColor(color, target = "#ffffff", amount = 0.68) {
    const source = String(color || "").match(/^#([0-9a-f]{6})$/i);
    const destination = String(target || "").match(/^#([0-9a-f]{6})$/i);
    if (!source || !destination) return color;
    const sourceRgb = [0, 2, 4].map((offset) => Number.parseInt(source[1].slice(offset, offset + 2), 16));
    const targetRgb = [0, 2, 4].map((offset) => Number.parseInt(destination[1].slice(offset, offset + 2), 16));
    const channels = sourceRgb.map((value, index) => Math.round(value + ((targetRgb[index] - value) * amount)));
    return `#${channels.map((value) => value.toString(16).padStart(2, "0")).join("")}`;
}

function applyMeetingTheme(meeting) {
    const theme = meeting?.publication?.theme || {};
    const title = theme.title || theme.primary || "#4f2b0f";
    const line = theme.line || "#577375";
    const accent = theme.accent || line;
    const lineSoft = theme.lineSoft || "#d9e0df";
    const accentSoft = theme.accentSoft || lineSoft;
    const meta = theme.meta || "#686868";
    setCssColor("--month-title", title);
    setCssColor("--month-primary", title);
    setCssColor("--month-line", line);
    setCssColor("--month-line-soft", lineSoft);
    setCssColor("--month-accent", accent);
    setCssColor("--month-accent-soft", accentSoft);
    setCssColor("--month-meta", meta);
    setCssColor("--month-soft", theme.soft || "#f7efe8");
    setCssColor("--month-muted", theme.muted || "#d5c2af");
    setCssColor("--month-ink", theme.ink || title);
    setCssColor("--month-title-dark", blendHexColor(title, "#ffffff", 0.46));
    setCssColor("--month-line-dark", blendHexColor(line, "#ffffff", 0.27));
    setCssColor("--month-line-soft-dark", blendHexColor(lineSoft, "#202526", 0.5));
    setCssColor("--month-accent-dark", blendHexColor(accent, "#ffffff", 0.27));
    setCssColor("--month-accent-soft-dark", blendHexColor(accentSoft, "#202526", 0.48));
    setCssColor("--month-meta-dark", blendHexColor(meta, "#ffffff", 0.48));
}

function normalizePerformance(value) {
    return ["low", "normal", "full", "custom"].includes(value) ? value : "low";
}

function performanceOptionsFor(mode, settings = {}) {
    const presets = {
        low: { animations: "off", onlineFonts: false, fastUpdates: false },
        normal: { animations: "reduced", onlineFonts: true, fastUpdates: false },
        full: { animations: "full", onlineFonts: true, fastUpdates: true }
    };
    const custom = { animations: "reduced", onlineFonts: false, fastUpdates: false, ...(settings.performanceOptions || {}) };
    return mode === "custom" ? custom : (presets[mode] || presets.low);
}

function normalizeSpeakers(speakers, legacySpeaker) {
    const source = Array.isArray(speakers) ? speakers : [];
    return Array.from({ length: 4 }, (_, index) => {
        const speaker = source[index] || (index === 0 ? legacySpeaker : null) || {};
        return { name: speaker.name || "", description: speaker.description || "", showDescription: speaker.showDescription !== false };
    });
}

function getActiveSpeakerIndices() {
    const rawIndices = state?.overlay?.activeSpeakerIndices;
    const indices = rawIndices == null
        ? []
        : Array.isArray(rawIndices)
            ? rawIndices
            : rawIndices && typeof rawIndices === "object"
                ? Object.values(rawIndices)
                : [rawIndices];
    return [...new Set(indices.map(Number).filter((index) => index >= 0 && index < 4))];
}

function ensureExternalFonts(enabled) {
    const existing = document.querySelector("#jwRemoteFonts");
    if (enabled && !existing) {
        const stylesheet = document.createElement("link");
        stylesheet.id = "jwRemoteFonts";
        stylesheet.rel = "stylesheet";
        stylesheet.href = "/jw-remote.css";
        document.head.append(stylesheet);
    }
    else if (!enabled && existing) {
        existing.remove();
    }
}

function renderPerformanceProfile(performance) {
    const options = performanceOptionsFor(performance, state?.settings);
    document.body.dataset.performance = performance;
    document.body.dataset.motion = options.animations;
    document.body.dataset.onlineFonts = String(options.onlineFonts);
    const labels = {
        low: uiText("lightPerformance", "Leve"),
        normal: uiText("normal", "Normal"),
        full: uiText("complete", "Completo"),
        custom: uiText("custom", "Personalizado")
    };
    elements.settingsProfileSummary.textContent = labels[performance] || uiText("lightPerformance", "Leve");
    if (!elements.settingsDialog.open) elements.quickPerformanceMode.value = performance;
    ensureExternalFonts(options.onlineFonts);
}

const bibleBooks = new Map([
    ["gen", [1, "Gênesis"]], ["exo", [2, "Êxodo"]], ["lev", [3, "Levítico"]], ["num", [4, "Números"]], ["deut", [5, "Deuteronômio"]],
    ["jos", [6, "Josué"]], ["jui", [7, "Juízes"]], ["rute", [8, "Rute"]], ["1 sam", [9, "1 Samuel"]], ["2 sam", [10, "2 Samuel"]],
    ["1 reis", [11, "1 Reis"]], ["2 reis", [12, "2 Reis"]], ["1 cro", [13, "1 Crônicas"]], ["2 cro", [14, "2 Crônicas"]], ["esd", [15, "Esdras"]],
    ["nee", [16, "Neemias"]], ["ester", [17, "Ester"]], ["jo", [18, "Jó"]], ["sal", [19, "Salmos"]], ["pro", [20, "Provérbios"]],
    ["ecl", [21, "Eclesiastes"]], ["can", [22, "Cântico de Salomão"]], ["isa", [23, "Isaías"]], ["jer", [24, "Jeremias"]], ["lam", [25, "Lamentações"]],
    ["eze", [26, "Ezequiel"]], ["dan", [27, "Daniel"]], ["ose", [28, "Oseias"]], ["joel", [29, "Joel"]], ["amo", [30, "Amós"]],
    ["oba", [31, "Obadias"]], ["jon", [32, "Jonas"]], ["miq", [33, "Miqueias"]], ["nau", [34, "Naum"]], ["hab", [35, "Habacuque"]],
    ["sof", [36, "Sofonias"]], ["age", [37, "Ageu"]], ["zac", [38, "Zacarias"]], ["mal", [39, "Malaquias"]], ["mat", [40, "Mateus"]],
    ["mar", [41, "Marcos"]], ["luc", [42, "Lucas"]], ["joao", [43, "João"]], ["atos", [44, "Atos"]], ["rom", [45, "Romanos"]],
    ["1 cor", [46, "1 Coríntios"]], ["2 cor", [47, "2 Coríntios"]], ["gal", [48, "Gálatas"]], ["efe", [49, "Efésios"]], ["fil", [50, "Filipenses"]],
    ["col", [51, "Colossenses"]], ["1 tes", [52, "1 Tessalonicenses"]], ["2 tes", [53, "2 Tessalonicenses"]], ["1 tim", [54, "1 Timóteo"]], ["2 tim", [55, "2 Timóteo"]],
    ["tito", [56, "Tito"]], ["file", [57, "Filemom"]], ["heb", [58, "Hebreus"]], ["tia", [59, "Tiago"]], ["1 ped", [60, "1 Pedro"]],
    ["2 ped", [61, "2 Pedro"]], ["1 joao", [62, "1 João"]], ["2 joao", [63, "2 João"]], ["3 joao", [64, "3 João"]], ["jud", [65, "Judas"]], ["apo", [66, "Apocalipse"]]
]);

function normalizedReferenceKey(value) {
    return String(value || "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").replace(/\./g, "").replace(/\s+/g, " ").trim().toLowerCase();
}

function selectedContentLanguage() {
    const code = String(state?.settings?.sourceLanguage || "pt").toLowerCase();
    return sourceLanguages.find((language) => String(language.code).toLowerCase() === code) || { code, writtenLanguage: code === "en" ? "E" : "T" };
}

function selectedJwLocale() {
    return String(selectedContentLanguage().writtenLanguage || (selectedContentLanguage().code === "en" ? "E" : "T"));
}

function resourceForPart(part) {
    if (!part) return null;
    if (part.resourceCustom && part.resourceUrl) return { id: part.id, label: part.resourceLabel || "Material para leitura", title: part.resourceTitle || part.title, subtitle: part.resourceSubtitle || "Leia no JW.ORG", url: part.resourceUrl, caption: part.resourceCaption || "Leia no site" };
    if (/^https?:\/\//i.test(String(part.resourceUrl || ""))) {
        return {
            id: part.id,
            label: uiText("materialForReading", "Material para leitura"),
            title: part.resourceTitle || part.title || uiText("bibleStudy", "Estudo bíblico"),
            subtitle: part.resourceSubtitle || uiText("congregationBibleStudy", "Estudo bíblico de congregação"),
            url: String(part.resourceUrl),
            caption: part.resourceCaption || uiText("readOnSite", "Leia no site")
        };
    }
    const detail = String(part.detail || "");
    const bible = detail.match(/^\s*([1-3]?\s*[A-Za-zÀ-ÿ.]+)\s+(\d+):(\d+)(?:\s*[-–]\s*(?:(\d+):)?(\d+))?/i);
    if (bible) {
        const book = bibleBooks.get(normalizedReferenceKey(bible[1]));
        if (book) {
            const chapter = Number(bible[2]);
            const firstVerse = Number(bible[3]);
            const lastChapter = Number(bible[4] || chapter);
            const lastVerse = Number(bible[5] || firstVerse);
            const encodeVerse = (bookNumber, chapterNumber, verse) => `${String(bookNumber).padStart(2, "0")}${String(chapterNumber).padStart(3, "0")}${String(verse).padStart(3, "0")}`;
            const range = `${encodeVerse(book[0], chapter, firstVerse)}-${encodeVerse(book[0], lastChapter, lastVerse)}`;
            const reference = `${book[1]} ${chapter}:${firstVerse}${lastVerse !== firstVerse ? `-${lastVerse}` : ""}`;
            return { id: part.id, label: uiText("materialForReading", "Material para leitura"), title: `${uiText("bibleReadingTitle", "Leitura da Bíblia")} — ${reference}`, subtitle: uiText("newWorldTranslation", "Tradução do Novo Mundo"), url: `https://www.jw.org/finder?srcid=jwlshare&wtlocale=${encodeURIComponent(selectedJwLocale())}&prefer=lang&bible=${range}&pub=nwtsty`, caption: uiText("readOnSite", "Leia no site") };
        }
    }
    const study = part.study || {};
    const documentId = String(study.documentId || "").match(/^\d+$/)?.[0];
    if (documentId) return { id: part.id, label: uiText("materialForReading", "Material para leitura"), title: study.book || part.title || uiText("bibleStudy", "Estudo bíblico"), subtitle: [study.chapter, study.subject, study.title].filter(Boolean).join(" · ") || uiText("congregationBibleStudy", "Estudo bíblico de congregação"), url: `https://www.jw.org/finder?srcid=jwlshare&wtlocale=${encodeURIComponent(selectedJwLocale())}&prefer=lang&docid=${documentId}`, caption: uiText("readOnSite", "Leia no site") };
    return null;
}

function resourcesForPart(part) {
    if (!part) return [];
    const materials = Array.isArray(part.study?.materials) ? part.study.materials : [];
    const studyMaterials = materials.map((material, index) => {
        const documentId = String(material?.documentId || "").match(/^\d+$/)?.[0];
        if (!documentId) return null;
        return {
            id: index === 0 ? part.id : `${part.id}::study-${index}`,
            partId: part.id,
            materialIndex: index,
            label: uiText("materialForReading", "Material para leitura"),
            title: material.book || part.study?.book || part.title || uiText("bibleStudy", "Estudo bíblico"),
            subtitle: [material.chapter, material.subject, material.title].filter(Boolean).join(" · ") || uiText("congregationBibleStudy", "Estudo bíblico de congregação"),
            url: `https://www.jw.org/finder?srcid=jwlshare&wtlocale=${encodeURIComponent(selectedJwLocale())}&prefer=lang&docid=${documentId}`,
            caption: uiText("readOnSite", "Leia no site")
        };
    }).filter(Boolean);
    return studyMaterials.length ? studyMaterials : (resourceForPart(part) ? [resourceForPart(part)] : []);
}

function recognizedResources() {
    return (state?.meeting?.program || []).flatMap(resourcesForPart);
}

function availableResources(settings = state?.settings || {}) {
    const resources = recognizedResources();
    const custom = Array.isArray(settings.qrCustomItems) ? settings.qrCustomItems.filter((item) => item?.id && item?.title && item?.url).map((item) => ({ id: item.id, label: item.label || "Material para leitura", title: item.title, subtitle: item.subtitle || "", url: item.url, caption: item.caption || "Leia no site" })) : [];
    if (settings.qrSelectionMode !== "selected") return [...resources, ...custom];
    const selected = new Set(settings.qrPartIds || []);
    return [...resources.filter((resource) => selected.has(resource.id) || selected.has(resource.partId)), ...custom];
}

function getSelectedPart() {
    if (!state?.meeting?.program?.length) return null;
    const controlId = elements.programSelect?.value || "";
    return state.meeting.program.find((part) => part.id === controlId)
        || state.meeting.program.find((part) => part.id === state.overlay.selectedPartId)
        || state.meeting.program[0];
}

function getActivePart() {
    if (!state?.meeting?.program?.length) return null;
    const activeId = state.overlay?.activePartId || state.overlay?.selectedPartId || "";
    return state.meeting.program.find((part) => part.id === activeId) || null;
}

function renderProgramOptions() {
    const selectedId = state?.overlay?.selectedPartId || "";
    const signature = JSON.stringify({ selectedId, program: (state?.meeting?.program || []).map((part) => [part.id, part.title, part.duration]) });
    if (signature === programSignature) return;
    programSignature = signature;
    elements.programSelect.replaceChildren();
    for (const part of state?.meeting?.program || []) {
        const option = document.createElement("option");
        option.value = part.id;
        option.textContent = `${part.title} (${part.duration || uiText("notAvailable", "-" )})`;
        option.selected = part.id === selectedId;
        elements.programSelect.append(option);
    }
    const hasPart = Boolean(getSelectedPart());
    elements.editProgramPart.disabled = !hasPart;
    elements.deleteProgramPart.disabled = !hasPart;
}

function appendPreviewDetail(container, label, value) {
    const text = String(value || "").trim();
    if (!container || !text) return;
    const row = document.createElement("div");
    row.className = "preview-detail-row";
    const name = document.createElement("span");
    name.className = "preview-detail-label";
    name.textContent = label;
    const content = document.createElement("span");
    content.className = "preview-detail-value";
    content.textContent = text;
    row.append(name, content);
    container.append(row);
}

function renderPartPreviewDetails(part) {
    const details = elements.partPreviewDetails;
    const toggle = elements.partPreviewToggle;
    if (!details || !toggle) return;
    const signature = JSON.stringify([interfaceLocale(), part?.id, part?.section, part?.title,
        part?.publicationTitle || part?.study?.book, part?.reference || part?.scripture || part?.detail,
        Array.isArray(part?.study?.materials) ? part.study.materials.length : 0]);
    if (signature === partPreviewDetailsSignature) return;
    partPreviewDetailsSignature = signature;
    details.replaceChildren();
    const title = document.getElementById("partDetailsTitle");
    if (title) title.textContent = part?.title || uiText("partTitle", "Título da parte");
    if (!part) return;
    appendPreviewDetail(details, uiText("section", "Section"), part.section);
    appendPreviewDetail(details, uiText("partTitle", "Part title"), part.title);
    appendPreviewDetail(details, uiText("mediaPublication", "Publication"), part.publicationTitle || part.study?.book);
    appendPreviewDetail(details, uiText("mediaReference", "Reference"), part.reference || part.scripture || part.detail);
    const materials = Array.isArray(part.study?.materials) ? part.study.materials : [];
    appendPreviewDetail(details, uiText("mediaDetails", "Details"), materials.length > 1 ? `${materials.length} ${uiText("media", "media")}` : "");
}

function togglePartPreviewDetails(event) {
    // Detalhes dos cards = modal igual ao Mostrar mídias/visão geral.
    // A animação de estender (PanelMotion.expandCard) continua no
    // banco: outros lugares ainda usam.
    const part = getSelectedPart();
    const dialog = document.getElementById("partDetailsDialog");
    if (!part || !dialog) return;
    renderPartPreviewDetails(part);
    showDialog(dialog, event?.currentTarget || elements.partPreviewToggle);
}

function renderPartPreview() {
    const part = getSelectedPart();
    if (!part) {
        elements.partPreview.dataset.section = "neutral";
        elements.partSection.textContent = "-";
        elements.partTitle.textContent = uiText("noPart", "Nenhuma parte carregada");
        elements.partDuration.textContent = "";
        elements.partDetail.textContent = "";
        renderPartPreviewDetails(null);
        elements.programQrControl.hidden = true;
        return;
    }
    elements.partPreview.dataset.section = part.sectionKey || "neutral";
    elements.partSection.textContent = part.section || uiText("program", "Programa");
    elements.partTitle.textContent = part.title;
    elements.partDuration.textContent = part.duration ? `(${part.duration})` : "";
    elements.partDetail.textContent = part.detail || "";
    renderPartPreviewDetails(part);
    if (renderedPartId && renderedPartId !== part.id) {
        elements.partPreview.classList.remove("is-changing");
        elements.programSelect.classList.remove("is-changing");
        void elements.partPreview.offsetWidth;
        elements.partPreview.classList.add("is-changing");
        elements.programSelect.classList.add("is-changing");
        window.setTimeout(() => {
            elements.partPreview.classList.remove("is-changing");
            elements.programSelect.classList.remove("is-changing");
        }, 420);
    }
    renderedPartId = part.id;
    renderProgramQrControl(part);
}

function renderProgramQrControl(part = getSelectedPart()) {
    const resource = resourceForPart(part);
    const display = part?.display || {};
    const enabled = state?.settings?.qrInPartEnabled !== false;
    const selected = new Set(state?.settings?.partQrIds || []);
    const hiddenImages = new Set(state?.settings?.partImageHiddenIds || []);
    const studyDetails = new Set(state?.settings?.partStudyDetailsIds || []);
    const hasImage = Boolean(part?.study?.imagePath || part?.imagePath);
    const hasStudy = Boolean(part?.study?.title || part?.study?.book || part?.study?.subject);
    elements.programMediaControls.hidden = !hasImage && !hasStudy && !enabled;
    elements.programImageControl.hidden = false;
    elements.programImageToggle.checked = hasImage && display.image !== false && !hiddenImages.has(part?.id);
    elements.programImageLabel.textContent = elements.programImageToggle.checked ? uiText("officialImageOnAir", "Imagem oficial será exibida") : uiText("showImageInPart", "Mostrar imagem nesta parte");
    elements.programStudyControl.hidden = !hasStudy;
    elements.programStudyToggle.checked = hasStudy && studyDetails.has(part?.id);
    elements.programStudyLabel.textContent = elements.programStudyToggle.checked ? uiText("optionalDataOnAir", "Dados opcionais serão exibidos") : uiText("showStudyDetails", "Mostrar dados opcionais do estudo");
    elements.programQrControl.hidden = !enabled;
    elements.programQrToggle.checked = Boolean(resource && selected.has(part?.id));
    elements.programQrLabel.textContent = elements.programQrToggle.checked ? uiText("qrOnAir", "QR será exibido nesta parte") : uiText("qrHidden", "Mostrar QR nesta parte");
}

async function syncProgramDisplay(part, changes) {
    if (!part) return;
    const display = { title: true, duration: true, detail: true, image: true, qr: false, study: true, ...(part.display || {}), ...changes };
    const payload = await request("/api/program", {
        method: "POST",
        body: JSON.stringify({
            action: "update",
            id: part.id,
            section: part.section,
            title: part.title,
            duration: part.duration,
            detail: part.detail,
            display
        })
    });
    const nextState = requireStatePayload(payload);
    renderState(nextState);
    return nextState;
}

async function setProgramQrForSelected() {
    const part = getSelectedPart();
    const resource = resourceForPart(part);
    const checked = elements.programQrToggle.checked;
    if (!part) return;
    if (!resource && checked) {
        openProgramDialog(part);
        elements.programShowQr.value = "true";
        syncProgramEditorSources(part);
        notifyKey("qrLinkRequired", "Informe o link do QR no editor para ativar esta parte", "error");
        return;
    }
    if (!resource) return;
    try {
        const updatedState = await syncProgramDisplay(part, { qr: checked });
        const currentPart = updatedState?.meeting?.program?.find((item) => item.id === part.id) || getSelectedPart();
        const currentResource = resourceForPart(currentPart);
        if (checked) {
            if (!await saveOverlay({ resource: { label: currentResource?.label || resource.label, title: currentResource?.title || resource.title, subtitle: currentResource?.subtitle || resource.subtitle, url: currentResource?.url || resource.url, caption: currentResource?.caption || resource.caption } })) return;
        }
        else if (state?.overlay?.mode === "part" && state.overlay.selectedPartId === part.id) {
            if (!await saveOverlay({ resource: { label: "", title: "", subtitle: "", url: "", caption: "" } })) return;
        }
        renderProgramQrControl(getSelectedPart());
        notifyKey(checked ? "qrActivated" : "qrRemoved", checked ? "QR ativado nesta parte" : "QR removido desta parte");
    }
    catch (error) {
        renderProgramQrControl(getSelectedPart());
        setConnection("error", error.message);
        notify(error, "error");
    }
}

async function setProgramImageForSelected() {
    const part = getSelectedPart();
    const checked = elements.programImageToggle.checked;
    if (!part) return;
    if (!(part.study?.imagePath || part.imagePath) && checked) {
        openProgramDialog(part);
        elements.programShowImage.value = "true";
        syncProgramEditorSources(part);
        notifyKey("imageRequired", "Escolha uma imagem ou informe um link no editor para ativar esta parte", "error");
        return;
    }
    if (!(part.study?.imagePath || part.imagePath)) return;
    try {
        await syncProgramDisplay(part, { image: checked });
        renderProgramQrControl(getSelectedPart());
        notifyKey(checked ? "imageActivated" : "imageRemoved", checked ? "Imagem ativada nesta parte" : "Imagem removida nesta parte");
    }
    catch (error) {
        renderProgramQrControl(getSelectedPart());
        setConnection("error", error.message);
        notify(error, "error");
    }
}

async function setProgramStudyForSelected() {
    const part = getSelectedPart();
    const checked = elements.programStudyToggle.checked;
    if (!part?.study) return;
    try {
        await syncProgramDisplay(part, { study: checked });
        renderProgramQrControl(getSelectedPart());
        notifyKey(checked ? "optionalDataActivated" : "optionalDataRemoved", checked ? "Dados opcionais ativados" : "Dados opcionais removidos");
    }
    catch (error) {
        renderProgramQrControl(getSelectedPart());
        setConnection("error", error.message);
        notify(error, "error");
    }
}

function syncResourceFields() {
    const selected = availableResources().find((resource) => resource.id === elements.resourceSource.value);
    const custom = !selected || String(selected.id).startsWith("custom-");
    elements.resourceTitle.readOnly = !custom;
    elements.resourceUrl.readOnly = !custom;
    if (selected) {
        elements.resourceTitle.value = selected.title;
        elements.resourceUrl.value = selected.url;
    }
    else if (document.activeElement !== elements.resourceTitle && document.activeElement !== elements.resourceUrl) {
        elements.resourceTitle.value = state?.overlay?.resource?.title || "";
        elements.resourceUrl.value = state?.overlay?.resource?.url || "";
    }
    updateResourceControls();
}

function selectedResource() {
    return availableResources().find((resource) => resource.id === elements.resourceSource.value) || null;
}

function updateResourceControls() {
    const selectedId = String(elements.resourceSource.value || "");
    const isCustom = selectedId.startsWith("custom-");
    const hasOptions = elements.resourceSource.options.length > 1;
    elements.resourcePrevious.disabled = !hasOptions;
    elements.resourceNext.disabled = !hasOptions;
    elements.resourceEdit.disabled = !isCustom;
    elements.resourceDelete.disabled = !isCustom;
}

function selectResourceByOffset(offset) {
    const options = [...elements.resourceSource.options];
    if (!options.length) return;
    const current = Math.max(0, options.findIndex((option) => option.value === elements.resourceSource.value));
    const next = (current + offset + options.length) % options.length;
    elements.resourceSource.value = options[next].value;
    syncResourceFields();
    if (state?.overlay?.visible && (state.overlay.mode === "qr" || state.overlay.mode === "part")) toggleResourceContent();
}

async function toggleResourceContent() {
    const resource = selectedResource();
    if (!resource) return;
    const simple = state?.settings?.qrDisplayMode === "simple";
    const materialIndex = resource.partId === state?.overlay?.selectedPartId ? Number(resource.materialIndex) : 0;
    await saveOverlay({ studyMaterialIndex: Number.isInteger(materialIndex) ? materialIndex : 0, resource: {
        label: simple ? "" : resource.label,
        title: resource.title,
        subtitle: simple ? "" : (resource.subtitle || "Aponte a câmera para abrir no site"),
        url: resource.url,
        caption: simple ? "" : resource.caption
    } });
}

// QR card: qrPanelEnabled and sectionVisibility.resource are two controls
// for the same card; either one showing it wins, and changing one syncs both.
function qrCardVisible(settings = state?.settings || {}) {
    return settings.qrPanelEnabled !== false || settings.sectionVisibility?.resource !== false;
}
function renderResourcePanel() {
    const section = elements.resourceSource.closest(".resource-block");
    section.hidden = !qrCardVisible();
    if (section.hidden) return;
    const previous = elements.resourceSource.value;
    elements.resourceSource.replaceChildren();
    for (const resource of availableResources()) {
        const option = document.createElement("option");
        option.value = resource.id;
        option.textContent = resource.title;
        elements.resourceSource.append(option);
    }
    const custom = document.createElement("option");
    custom.value = "custom";
    custom.textContent = uiText("custom", "Personalizado");
    elements.resourceSource.append(custom);
    elements.resourceSource.value = [...elements.resourceSource.options].some((option) => option.value === previous) ? previous : (elements.resourceSource.options[0]?.value || "custom");
    syncResourceFields();
    updateResourceControls();
}

function syncMeetingModeControls(value = "auto") {
    const mode = ["auto", "midweek", "weekend"].includes(value) ? value : "auto";
    if (elements.meetingMode) elements.meetingMode.value = mode;
    elements.meetingModeButtons.forEach((button) => {
        const active = button.dataset.meetingMode === mode;
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
    });
}

async function setMeetingMode(mode) {
    const nextMode = ["auto", "midweek", "weekend"].includes(mode) ? mode : "auto";
    const previousMode = ["auto", "midweek", "weekend"].includes(state?.settings?.meetingMode)
        ? state.settings.meetingMode
        : "auto";
    const operation = showLoading(
        "Alterando reunião",
        nextMode === "auto"
            ? "Resolvendo automaticamente o tipo da reunião e preparando os dados."
            : "Preparando o programa para o tipo de reunião escolhido.",
        { scope: "week" }
    );
    syncMeetingModeControls(nextMode);
    elements.meetingModeButtons.forEach((button) => { button.disabled = true; });
    if (elements.meetingMode) elements.meetingMode.disabled = true;
    let completed = false;
    try {
        const payload = await request("/api/meeting-type", {
            method: "POST",
            body: JSON.stringify({ mode: nextMode })
        });
        if (!isStateObject(payload?.state)) {
            throw new Error(uiText("invalidServerResponse", "O servidor enviou uma resposta inválida. Tente novamente."));
        }
        renderState(requireStatePayload(payload));
        const finalState = await waitForPreparation(operation, payload.state);
        if (!isStateObject(finalState)) {
            throw new Error(uiText("invalidServerResponse", "O servidor enviou uma resposta incompleta. Tente novamente."));
        }
        renderState(finalState);
        completed = true;
        notifyKey("meetingTypeChanged", "Tipo de reunião atualizado");
    }
    catch (error) {
        syncMeetingModeControls(previousMode);
        setConnection("error", friendlyError(error));
        notify(error, "error");
        showLoadingError(operation, error);
    }
    finally {
        elements.meetingModeButtons.forEach((button) => { button.disabled = false; });
        if (elements.meetingMode) elements.meetingMode.disabled = false;
        if (completed) hideLoading(operation);
    }
}

function weekendOpeningSong() {
    const song = state?.meeting?.openingSong;
    return song && Number(song.number) > 0 ? song : null;
}

// Standard song name everywhere (Andrey): "Cântico 22. Que venha o
// reino de Deus!" — label + number + ". " + name, from any raw shape.
function songDisplayTitle(song) {
    const number = Number(song?.number) || 0;
    const title = String(song?.title || "").trim();
    if (!number) return title;
    const label = /^song\b/i.test(title) ? "Song" : uiText("song", "Cântico");
    const name = title
        .replace(/^(?:cântico|cantico|song)\b\s*/i, "")
        .replace(/^\d+\s*(?:[.\-:) ]\s*)?/, "")
        .trim();
    return !name || name.toLowerCase() === label.toLowerCase()
        ? `${label} ${number}`
        : `${label} ${number}. ${name}`;
}

function renderWeekendSongControl() {
    const meetingIsWeekend = state?.meeting?.type === "weekend";
    if (!elements.chooseWeekendSong) return;
    elements.chooseWeekendSong.hidden = !meetingIsWeekend;
    if (!meetingIsWeekend) return;
    const current = weekendOpeningSong();
    elements.weekendSongSummary.textContent = current
        ? songDisplayTitle(current)
        : uiText("chooseSong", "Escolher cântico");
    elements.chooseWeekendSong.classList.toggle("has-selection", Boolean(current));
}

function updateWeekendSongPicker() {
    const selected = weekendSongCatalog.find(song => Number(song.number) === Number(weekendSongSelectedNumber)) || null;
    const current = weekendOpeningSong();
    if (elements.weekendSongCurrent) {
        elements.weekendSongCurrent.hidden = !current;
        if (current) elements.weekendSongCurrent.textContent = `Atual: ${songDisplayTitle(current)}`;
    }
    if (elements.weekendSongSelection) {
        elements.weekendSongSelection.textContent = selected
            ? songDisplayTitle(selected)
            : current
                ? "Restaurar programação da semana"
                : "Nenhum cântico selecionado";
    }
    if (elements.weekendSongSave) {
        const changed = Number(weekendSongSelectedNumber) !== Number(current?.number || 0);
        elements.weekendSongSave.disabled = !changed;
        elements.weekendSongClear.disabled = !current;
    }
}

function renderWeekendSongList() {
    const list = elements.weekendSongList;
    if (!list) return;
    const query = String(elements.weekendSongSearch?.value || "").trim().toLocaleLowerCase(interfaceLocale());
    const filtered = weekendSongCatalog.filter(song => {
        const haystack = `${song.number} ${song.title || ""}`.toLocaleLowerCase(interfaceLocale());
        return !query || haystack.includes(query);
    });
    const fragment = document.createDocumentFragment();
    if (!filtered.length && weekendSongCatalogStatus === "loading" && !query) {
        for (let index = 0; index < 6; index++) {
            const skeleton = document.createElement("div");
            skeleton.className = "ui-skeleton ui-skeleton-row";
            skeleton.setAttribute("aria-hidden", "true");
            fragment.append(skeleton);
        }
    }
    else if (!filtered.length) {
        const empty = document.createElement("p");
        empty.className = "song-picker-empty ui-empty-state";
        empty.textContent = weekendSongCatalog.length
            ? "Nenhum cântico encontrado para esta busca."
            : weekendSongCatalogStatus === "loading"
                ? "Carregando o catálogo oficial de cânticos…"
                : "Não foi possível carregar o catálogo oficial de cânticos. Verifique a conexão e abra novamente.";
        fragment.append(empty);
    }
    const hadFocusInList = list.contains(document.activeElement);
    const anySelected = filtered.some(song => Number(song.number) === Number(weekendSongSelectedNumber));
    filtered.forEach((song, index) => {
        const button = document.createElement("button");
        const selected = Number(song.number) === Number(weekendSongSelectedNumber);
        button.type = "button";
        button.className = "song-picker-row";
        button.dataset.songNumber = String(song.number);
        button.setAttribute("role", "radio");
        button.setAttribute("aria-checked", String(selected));
        // Roving tabindex: one Tab stop for the whole radiogroup.
        button.tabIndex = selected || (!anySelected && index === 0) ? 0 : -1;
        const number = document.createElement("span");
        number.className = "song-picker-number";
        number.textContent = String(song.number);
        const title = document.createElement("strong");
        title.textContent = songDisplayTitle({ ...song, number: 0 });
        const duration = document.createElement("small");
        duration.textContent = formatTime(Number(song.duration) || 0);
        button.append(number, title, duration);
        button.addEventListener("click", () => {
            weekendSongSelectedNumber = Number(song.number);
            renderWeekendSongList();
            updateWeekendSongPicker();
        });
        fragment.append(button);
    });
    list.replaceChildren(fragment);
    // Re-render must not drop keyboard focus to <body>: restore it on
    // the selected radio when focus was inside the list.
    if (hadFocusInList) {
        // Selected radio, or the first one when the filter hid it:
        // focus must never fall back to <body> mid-list.
        (list.querySelector('[role="radio"][aria-checked="true"]')
            || list.querySelector('[role="radio"]'))?.focus({ preventScroll: true });
    }
    list.setAttribute("aria-busy", String(weekendSongCatalogStatus === "loading" && !filtered.length));
}

async function openWeekendSongPicker(source = document.activeElement, preselectedNumber = 0) {
    if (state?.meeting?.type !== "weekend") return;
    weekendSongSelectedNumber = Number(preselectedNumber) || Number(weekendOpeningSong()?.number || 0);
    if (elements.weekendSongSearch) elements.weekendSongSearch.value = "";
    if (elements.weekendSongList) {
        elements.weekendSongList.setAttribute("aria-busy", "true");
        elements.weekendSongList.replaceChildren();
    }
    updateWeekendSongPicker();
    showDialog(elements.weekendSongDialog, source);
    // The server answers at once from its disk cache and refreshes in the background, so an
    // empty list usually means "still downloading": keep asking instead of reporting an error.
    weekendSongCatalogStatus = "loading";
    const loadCatalog = async (attempt) => {
        if (!elements.weekendSongDialog?.open) return;
        try {
            const payload = await request("/api/song-catalog");
            weekendSongCatalog = Array.isArray(payload?.songs)
                ? payload.songs.filter(song => Number(song?.number) > 0 && song?.title).sort((a, b) => Number(a.number) - Number(b.number))
                : [];
            const waiting = !weekendSongCatalog.length && attempt < 20;
            weekendSongCatalogStatus = weekendSongCatalog.length ? "ready" : (waiting ? "loading" : "failed");
            renderWeekendSongList();
            updateWeekendSongPicker();
            if (attempt === 0) elements.weekendSongSearch?.focus({ preventScroll: true });
            if (waiting) window.setTimeout(() => { void loadCatalog(attempt + 1); }, 3000);
        }
        catch (error) {
            weekendSongCatalog = [];
            weekendSongCatalogStatus = "failed";
            renderWeekendSongList();
            notify(error, "error");
        }
    };
    await loadCatalog(0);
}

async function submitWeekendSongPicker(event) {
    event.preventDefault();
    const current = Number(weekendOpeningSong()?.number || 0);
    if (Number(weekendSongSelectedNumber) === current) return;
    elements.weekendSongSave.disabled = true;
    elements.weekendSongSave.setAttribute("aria-busy", "true");
    try {
        const payload = await request("/api/weekend-opening-song", {
            method: "POST",
            body: JSON.stringify({ number: Number(weekendSongSelectedNumber) || 0 })
        });
        if (!isStateObject(payload?.state)) throw new Error(uiText("invalidServerResponse", "O servidor enviou uma resposta incompleta. Tente novamente."));
        renderState(requireStatePayload(payload));
        closeDialog(elements.weekendSongDialog);
        notify(Number(weekendSongSelectedNumber) ? "Cântico de abertura atualizado." : "A programação voltou a ser usada no início.", "success");
    }
    catch (error) {
        notify(error, "error");
        updateWeekendSongPicker();
    }
    finally {
        elements.weekendSongSave.removeAttribute("aria-busy");
    }
}

function renderQrPartSettings() {
    if (!settingsDraft) return;
    const selected = new Set(settingsDraft.settings.qrPartIds || []);
    elements.qrPartList.replaceChildren();
    const resources = recognizedResources();
    if (!resources.length) {
        const empty = document.createElement("p");
        empty.className = "settings-note ui-empty-state";
        empty.textContent = uiText("noAutomaticReferences", "Nenhuma referência automática foi reconhecida nesta semana. O modo personalizado continuará disponível.");
        elements.qrPartList.append(empty);
        return;
    }
    resources.forEach((resource) => {
        const label = document.createElement("label");
        label.className = "qr-part-option";
        const input = document.createElement("input");
        input.type = "checkbox";
        input.id = `qr-part-${controlToken(resource.id || resource.partId)}`;
        input.name = "qrPartIds";
        input.checked = selected.has(resource.id) || selected.has(resource.partId);
        input.disabled = settingsDraft.settings.qrSelectionMode !== "selected";
        // Multi-selection keeps the styled native checkbox (no switch).
        input.setAttribute("data-ui-native", "");
        input.setAttribute("aria-label", uiTextFormat("selectQrPart",
            `Selecionar ${resource.title} para o QR`, { title: resource.title }));
        input.addEventListener("change", () => {
            const ids = new Set(settingsDraft.settings.qrPartIds || []);
            const selectionId = resource.partId || resource.id;
            input.checked ? ids.add(selectionId) : ids.delete(selectionId);
            settingsDraft.settings.qrPartIds = [...ids];
            markSettingsDraft();
        });
        label.append(input, document.createTextNode(resource.title));
        elements.qrPartList.append(label);
    });
}

function renderPartVisualSettings() {
    if (!settingsDraft) return;
    const hiddenImages = new Set(settingsDraft.settings.partImageHiddenIds || []);
    const detailIds = new Set(settingsDraft.settings.partStudyDetailsIds || []);
    const qrIds = new Set(settingsDraft.settings.partQrIds || []);
    const candidates = (state?.meeting?.program || []).filter((part) => part?.imagePath || part?.study?.imagePath || part?.study || resourceForPart(part));
    elements.partVisualList.replaceChildren();
    if (!candidates.length) return;
    const heading = document.createElement("p");
    heading.className = "eyebrow part-visual-heading";
    heading.textContent = uiText("mediaByPart", "Mídia por parte");
    elements.partVisualList.append(heading);
    candidates.forEach((part) => {
        const row = document.createElement("article");
        row.className = "part-visual-option";
        const title = document.createElement("strong");
        title.textContent = part.title;
        row.append(title);
        const controls = document.createElement("div");
        controls.className = "part-visual-selects";
        const addControl = (controlKey, labelText, value, options, onChange) => {
            const label = document.createElement("label");
            label.textContent = labelText;
            const select = document.createElement("select");
            select.id = `part-${controlKey}-${controlToken(part.id)}`;
            select.name = `part-${controlKey}`;
            options.forEach(([optionValue, optionLabel]) => {
                const option = document.createElement("option");
                option.value = optionValue;
                option.textContent = optionLabel;
                option.selected = optionValue === value;
                select.append(option);
            });
            select.addEventListener("change", () => { onChange(select.value); markSettingsDraft(); });
            label.append(select);
            controls.append(label);
        };
        if (part.imagePath || part.study?.imagePath) {
            addControl("image", uiText("image", "Imagem"), hiddenImages.has(part.id) ? "hide" : "show", [["show", uiText("show", "Mostrar")], ["hide", uiText("hide", "Ocultar")]], (value) => {
                value === "hide" ? hiddenImages.add(part.id) : hiddenImages.delete(part.id);
                settingsDraft.settings.partImageHiddenIds = [...hiddenImages];
            });
        }
        if (part.study) {
            addControl("study", uiText("optionalData", "Dados opcionais"), detailIds.has(part.id) ? "show" : "hide", [["hide", uiText("hide", "Ocultar")], ["show", uiText("show", "Mostrar")]], (value) => {
                value === "show" ? detailIds.add(part.id) : detailIds.delete(part.id);
                settingsDraft.settings.partStudyDetailsIds = [...detailIds];
            });
        }
        if (resourceForPart(part)) {
            addControl("qr", uiText("qrCode", "QR"), qrIds.has(part.id) ? "show" : "hide", [["hide", uiText("hide", "Ocultar")], ["show", uiText("show", "Mostrar")]], (value) => {
                value === "show" ? qrIds.add(part.id) : qrIds.delete(part.id);
                settingsDraft.settings.partQrIds = [...qrIds];
            });
        }
        row.append(controls);
        elements.partVisualList.append(row);
    });
}

function renderSpeakerSlots() {
    const speakers = normalizeSpeakers(state?.overlay?.speakers, state?.overlay?.speaker);
    const activeIndices = getActiveSpeakerIndices();
    const slotCount = Number(state?.settings?.speakerSlotCount) === 4 ? 4 : 2;
    if (!speakerBatchSelection.size && activeIndices.length) speakerBatchSelection = new Set(activeIndices);
    speakerBatchSelection = new Set([...speakerBatchSelection].filter((index) => index < slotCount));
    elements.speakerBatchOptions.forEach((button) => {
        const index = Number(button.dataset.batchIndex);
        const selected = speakerBatchSelection.has(index);
        button.hidden = index >= slotCount;
        button.classList.toggle("is-selected", selected);
        button.setAttribute("aria-pressed", String(selected));
    });
    elements.slotCountLabel.textContent = `${slotCount} ${uiText(slotCount === 1 ? "space" : "spaces", slotCount === 1 ? "espaço" : "espaços")}`;
    elements.speakerHeading.textContent = slotCount === 2 ? uiText("twoLowerThirds", "Dois lower thirds") : uiText("upToFourPeople", "Até quatro pessoas");
    elements.speakerSlots.forEach((slot, index) => {
        slot.hidden = index >= slotCount;
        const speaker = speakers[index];
        const nameField = slot.querySelector('[data-speaker-field="name"]');
        const descriptionField = slot.querySelector('[data-speaker-field="description"]');
        const descriptionToggle = slot.querySelector('[data-speaker-field="showDescription"]');
        const hasDraft = speakerDraftDirty.has(index);
        if (!hasDraft && document.activeElement !== nameField) nameField.value = speaker.name;
        if (!hasDraft && document.activeElement !== descriptionField) descriptionField.value = speaker.description;
        if (!hasDraft && document.activeElement !== descriptionToggle) descriptionToggle.checked = speaker.showDescription;
        const active = activeIndices.includes(index);
        slot.classList.toggle("is-active", active);
        slot.classList.toggle("is-dirty", hasDraft);
        const updateButton = slot.querySelector("[data-slot-update]");
        if (updateButton) updateButton.hidden = !active || !hasDraft;
        const position = state?.settings?.speakerPositions?.[index] || "center";
        const positionField = slot.querySelector("[data-speaker-position]");
        if (positionField && document.activeElement !== positionField) positionField.value = position;
    });
}

function formatTimer(seconds) {
    const safeSeconds = Math.max(0, Math.floor(Number(seconds) || 0));
    const minutes = Math.floor(safeSeconds / 60);
    const remainder = safeSeconds % 60;
    return `${minutes}:${String(remainder).padStart(2, "0")}`;
}

// Precise server base when exposed (elapsedMillis, additive); the
// integer elapsedSeconds floor left the panel up to ~1 s behind.
function serverElapsedSeconds(timer) {
    const ms = Number(timer?.elapsedMillis);
    return Number.isFinite(ms) ? ms / 1000 : Number(timer?.elapsedSeconds) || 0;
}

// Wall-clock anchors (startedAt/telemetryAt vs Date.now()) are only
// exact when panel and server share this PC. Over the LAN another
// device's clock skew would jump the count, so there the server
// sample (monotonic anchor) is the only base.
function isLoopbackHost() {
    return ["127.0.0.1", "localhost", "[::1]", "::1"].includes(window.location.hostname);
}

let panelTimerAnchor = null;
// Elapsed seconds now, anchored on performance.now() (monotonic: a PC
// clock step must not jump the count). The server no longer bumps the
// revision per second (NET-02), so between events the sample is frozen
// while the anchor keeps counting: snap forward only when a fresher
// sample proves the anchor behind, never backward on a stale one.
function timerElapsedNow(timer) {
    if (timer?.status !== "running" || !timer.startedAt) {
        panelTimerAnchor = null;
        return serverElapsedSeconds(timer);
    }
    // On loopback, startedAt gives the exact elapsed without the
    // receipt/render latency baked into an elapsedMillis sample. The
    // sample can be up to ~1 s stale (per-second tick), so wall may
    // legitimately run ahead of it by that age plus latency — but
    // never behind it: a wall behind the sample means the local clock
    // stepped/skewed and the sample wins. Off loopback, sample only.
    const sampled = serverElapsedSeconds(timer);
    const wall = (Date.now() - Date.parse(timer.startedAt)) / 1000;
    const wallAge = wall - sampled;
    const serverElapsed = isLoopbackHost() && Number.isFinite(wall)
        && wallAge >= -0.25 && wallAge <= 1.75 ? wall : sampled;
    const predicted = panelTimerAnchor && panelTimerAnchor.key === timer.startedAt
        ? panelTimerAnchor.base + (performance.now() - panelTimerAnchor.at) / 1000
        : null;
    if (predicted === null || serverElapsed - predicted > 0.04) {
        panelTimerAnchor = { key: timer.startedAt, base: serverElapsed, at: performance.now() };
        return serverElapsed;
    }
    return predicted;
}

function timerDisplayText(timer) {
    const mode = timer?.displayMode || "timer";
    if (mode === "clock") return formatClock();
    if (timer?.status === "running" && timer.startedAt) {
        const elapsed = Math.floor(timerElapsedNow(timer));
        return formatTimer(mode === "stopwatch" ? elapsed : Number(timer.durationSeconds || 0) - elapsed);
    }
    return formatTimer(mode === "stopwatch" ? timer?.elapsedSeconds : timer?.remainingSeconds);
}

// Delay to just after the next displayed-second flip (elapsed boundary
// while running, wall boundary in clock mode), so panel and overlay
// flip together instead of each on its own 1 s interval phase.
function nextTimerTickDelay(timer, nowMs = Date.now()) {
    const mode = timer?.displayMode || "timer";
    if (mode === "clock") return 1005 - (nowMs % 1000);
    if (timer?.status === "running" && timer.startedAt) {
        const frac = timerElapsedNow(timer) % 1;
        return Math.max(30, Math.min(1050, (1 - (frac < 0 ? frac + 1 : frac)) * 1000 + 5));
    }
    return 250;
}

function formatClock() {
    return new Intl.DateTimeFormat(interfaceLocale(), { hour: "2-digit", minute: "2-digit", second: "2-digit" }).format(new Date());
}

function renderTimer() {
    const timer = state?.timer || {};
    const mode = timer.displayMode || "timer";
    const savedCoverDelay = Number(state?.settings?.autoCoverDelaySeconds);
    const coverDelay = Math.max(0, Math.min(120, Number.isFinite(savedCoverDelay) ? savedCoverDelay : 5));
    const delayUnit = coverDelay === 1 ? uiText("second", "segundo") : uiText("seconds", "segundos");
    elements.timerDisplayMode.value = mode;
    // Card padrão = temporizador pré-reunião (5 min configurado): um
    // valor velho guardado no card (ex. 3:00 dos comentários finais)
    // nunca aparece enquanto ninguém mexeu no card explicitamente.
    const plannedCard = mode === "timer" && timer.status !== "running"
        && state?.timer?.preMeetingExplicit !== true
        ? timerStepSeconds() : null;
    elements.timerDisplay.textContent = plannedCard !== null
        && (timer.status === "idle" || !timer.status)
        ? formatTimer(plannedCard) : timerDisplayText(timer);
    if (document.activeElement !== elements.timerDuration) {
        elements.timerDuration.value = formatTimer(plannedCard ?? timer.durationSeconds ?? 300);
    }
    elements.durationField.hidden = mode === "clock";
    elements.timerPresets.hidden = mode === "clock";
    elements.timerAutoOption.hidden = mode !== "timer";
    elements.timerAutoCover.checked = timer.autoCover !== false;
    elements.timerAutoCoverLabel.textContent = `${uiText("afterDelay", "Após")} ${coverDelay} ${delayUnit} ${uiText("atZeroShowCover", "em 0:00, mostrar a capa")}`;
    elements.timerStart.disabled = mode === "clock" || timer.status === "running";
    elements.timerPause.disabled = mode === "clock" || timer.status !== "running";
    elements.timerReset.disabled = mode === "clock" || (timer.status === "idle" && Number(timer.remainingSeconds) === Number(timer.durationSeconds || 300) && Number(timer.elapsedSeconds || 0) === 0);
    elements.timerModeHelp.textContent = mode === "stopwatch"
        ? uiText("stopwatchHelp", "O cronômetro conta para cima. Os atalhos acrescentam ou retiram tempo do visor.")
        : mode === "clock"
            ? uiText("clockHelp", "A hora atual acompanha o relógio deste computador e não precisa ser iniciada.")
            : uiText("timerHelp", "O temporizador conta para trás. Altere a duração ou adicione tempo com os atalhos.");
}

function renderActionState() {
    const visible = Boolean(state?.overlay?.visible);
    const mode = state?.overlay?.mode || "";
    const activeIndices = getActiveSpeakerIndices();
    const timerVisible = visible && mode === "timer";
    const programVisible = visible && mode === "part";
    const resourceVisible = visible && mode === "qr";
    const speakersVisible = activeIndices.length > 0;
    const anythingOnAir = visible || activeIndices.length > 0;
    const mediaVisible = visible && ["video", "image"].includes(mode) && Boolean(state?.overlay?.video?.url);
    elements.mediaVisibilityToggle.checked = mediaVisible;
    elements.mediaVisibilityLabel.textContent = mediaVisible ? uiText("onAir", "No ar") : uiText("hidden", "Oculto");
    if (elements.audioOwnerChip) {
        const owner = state?.overlay?.video?.audioOwner === "overlay" ? "overlay" : "panel";
        const overlayClients = Number(state?.overlay?.video?.overlayClients) || 0;
        elements.audioOwnerChip.textContent = owner !== "overlay"
            ? uiText("audioOwnerPanel", "Som: painel")
            : overlayClients > 1
                ? uiTextFormat("audioOwnerOverlayCount", "Som: overlay ({count} conectados)", { count: overlayClients })
                : uiText("audioOwnerOverlay", "Som: overlay");
        elements.audioOwnerChip.dataset.owner = owner;
    }
    elements.visibilityToggle.checked = visible;
    elements.visibilityLabel.textContent = visible ? uiText("onAir", "No ar") : uiText("hidden", "Oculto");
    elements.timerVisibilityToggle.checked = timerVisible;
    elements.timerVisibilityLabel.textContent = timerVisible ? uiText("onAir", "No ar") : uiText("hidden", "Oculto");
    elements.programVisibilityToggle.checked = programVisible;
    elements.programVisibilityLabel.textContent = programVisible ? uiText("onAir", "No ar") : uiText("hidden", "Oculta");
    elements.speakersVisibilityToggle.checked = speakersVisible;
    elements.speakersVisibilityLabel.textContent = speakersVisible ? uiText("onAir", "No ar") : uiText("hidden", "Ocultas");
    elements.resourceVisibilityToggle.checked = resourceVisible;
    elements.resourceVisibilityLabel.textContent = resourceVisible ? uiText("onAir", "No ar") : uiText("hidden", "Oculto");
    elements.liveIndicator.classList.toggle("is-visible", anythingOnAir);
    syncLiveIndicatorLabel();
    syncPriorityHud();
    [elements.showCover, elements.showSelectedPart, elements.showTimer, elements.showProgramPart, elements.showResource].forEach((button) => {
        if (!button) return;
        const active = visible && mode === button.dataset.mode;
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
        const partPending = button === elements.showProgramPart && active
            && state?.overlay?.activePartId
            && state.overlay.selectedPartId !== state.overlay.activePartId;
        if (button === elements.showTimer || button === elements.showProgramPart || button === elements.showResource) button.textContent = partPending ? uiText("updateOnAir", "Atualizar") : active ? uiText("onAirClickHide", "No ar · clique para ocultar") : button === elements.showResource ? uiText("showQrOnObs", "Exibir QR no OBS") : uiText("showOnObs", "Exibir no OBS");
        if (button === elements.showCover || button === elements.showSelectedPart) {
            const label = button.querySelector(".scene-button-label");
            const hint = button.querySelector(".scene-button-hint");
            const scenePending = button.dataset.mode === "part" && active
                && state?.overlay?.activePartId
                && state.overlay.selectedPartId !== state.overlay.activePartId;
            if (label) label.textContent = scenePending ? uiText("updateOnAir", "Atualizar") : active ? uiText("onAir", "No ar") : button.dataset.mode === "cover" ? uiText("showCover", "Exibir capa") : uiText("showPart", "Exibir parte");
            if (hint) hint.textContent = scenePending ? uiText("selectedProgram", "Programa selecionado") : active ? uiText("clickToHide", "Clique para tirar do ar") : button.dataset.mode === "cover" ? uiText("dateAndReading", "Data e leitura") : uiText("selectedProgram", "Programa selecionado");
        }
    });
    const effectiveCoverDisplay = state?.settings?.coverYearTextEnabled === false ? "cover"
        : state?.overlay?.coverDisplay || state?.settings?.coverDisplayMode || "cover-yeartext";
    elements.coverDisplayButtons?.forEach((button) => {
        const active = visible && mode === "cover" && button.dataset.coverDisplay === effectiveCoverDisplay;
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
    });
    elements.hideOverlay.classList.toggle("is-active", !visible);
    elements.hideOverlay.setAttribute("aria-pressed", String(!visible));
    const hideLabel = elements.hideOverlay.querySelector(".scene-button-label");
    const hideHint = elements.hideOverlay.querySelector(".scene-button-hint");
    if (hideLabel) hideLabel.textContent = visible
        ? uiText("hideScene", "Ocultar") : uiText("hiddenScene", "Oculto");
    if (hideHint) hideHint.textContent = visible
        ? uiText("transparentScreen", "Tela transparente")
        : uiText("nothingOnAir", "Nada no ar");
    if (elements.showSelectedSpeakers) {
        const selected = [...speakerBatchSelection].sort((a, b) => a - b);
        const sameSelection = activeIndices.length > 0 && activeIndices.length === selected.length && activeIndices.every((index) => selected.includes(index));
        elements.showSelectedSpeakers.textContent = sameSelection ? uiText("onAirClickHide", "No ar · clique para ocultar") : uiText("showSelected", "Exibir selecionadas");
        elements.showSelectedSpeakers.classList.toggle("is-active", sameSelection);
        elements.showSelectedSpeakers.setAttribute("aria-pressed", String(sameSelection));
    }
    elements.slotAirButtons.forEach((button) => {
        const index = Number(button.dataset.slotAction);
        const active = activeIndices.includes(index);
        button.classList.toggle("is-active", active);
        button.textContent = active ? uiText("remove", "Remover") : uiText("show", "Exibir");
        button.setAttribute("aria-pressed", String(active));
    });
    renderOnAirPreview(visible, mode, activeIndices);
    renderOnAirRibbon(visible, mode, activeIndices);
}

function getOnAirDescriptor(visible, mode, activeIndices) {
    const hasSpeakers = activeIndices.length > 0;
    let label = uiText("onAir", "No ar");
    let title = "";
    let meta = "";
    if (hasSpeakers) {
        const names = activeIndices.map((index) => state?.overlay?.speakers?.[index]?.name || `LT ${index + 1}`);
        label = activeIndices.length === 1 ? uiText("lowerThird", "Lower third") : `${activeIndices.length} ${uiText("lowerThirds", "lower thirds")}`;
        title = names.join(" · ");
        meta = uiText("peopleIdentification", "Identificação de pessoas");
    }
    else if (mode === "cover") {
        label = uiText("weekCover", "Capa da semana");
        title = state?.meeting?.dateRange || uiText("currentWeek", "Semana atual");
        meta = state?.meeting?.bibleReading || "";
    }
    else if (mode === "part") {
        const part = getActivePart() || getSelectedPart();
        label = uiText("programPart", "Parte do programa");
        title = part?.title || uiText("selectedPart", "Parte selecionada");
        meta = [part?.duration, part?.section].filter(Boolean).join(" · ");
    }
    else if (mode === "timer") {
        const timer = state?.timer || {};
        label = timer.displayMode === "clock" ? uiText("currentTime", "Hora atual") : timer.displayMode === "stopwatch" ? uiText("stopwatch", "Cronômetro") : uiText("timer", "Temporizador");
        title = timerDisplayText(timer);
        meta = uiText("meetingClock", "Relógio da reunião");
    }
    else if (mode === "video" || mode === "image") {
        const media = state?.overlay?.video || {};
        const isImage = media.mediaType === "image" || mode === "image";
        label = isImage ? uiText("image", "Imagem") : uiText("media", "Mídia");
        title = media.title || (isImage ? uiText("image", "Imagem") : uiText("video", "Vídeo"));
        meta = media.error
            ? uiText(media.errorCode || "mediaPlaybackFailed", media.error)
            : isImage
            ? uiText("imageOnAir", "Imagem em exibição")
            : media.playing ? uiText("playing", "Reproduzindo") : uiText("paused", "Pausado");
    }
    else if (mode === "qr") {
        label = uiText("qrCode", "Código QR");
        title = state?.overlay?.resource?.title || uiText("materialForReading", "Material para leitura");
        meta = state?.overlay?.resource?.subtitle || uiText("readOnSite", "Leia no site");
    }
    return { hasOutput: visible || hasSpeakers, hasSpeakers, label, title, meta };
}

function renderOnAirPreview(visible, mode, activeIndices) {
    const output = getOnAirDescriptor(visible, mode, activeIndices);
    elements.onAirPreview.hidden = !output.hasOutput;
    if (elements.onAirPreview.hidden) return;
    const { hasSpeakers, label, title, meta } = output;
    elements.onAirPreviewStage.dataset.mode = hasSpeakers ? "speaker" : mode;
    elements.onAirPreviewLabel.textContent = label;
    elements.onAirPreviewTitle.textContent = title;
    elements.onAirPreviewMeta.textContent = meta;
    elements.onAirPreviewText.textContent = `${label}: ${title}`;
}

function renderOnAirRibbon(visible, mode, activeIndices) {
    if (!elements.onAirRibbon) return;
    const output = getOnAirDescriptor(visible, mode, activeIndices);
    const showRibbon = output.hasOutput && !presentationInViewport;
    elements.onAirRibbon.hidden = !showRibbon;
    elements.onAirRibbon.classList.toggle("is-visible", showRibbon);
    document.body.classList.toggle("has-on-air-ribbon", showRibbon);
    scheduleSectionNavigationUpdate();
    if (!showRibbon) return;
    elements.onAirRibbonLabel.textContent = output.label;
    elements.onAirRibbonTitle.textContent = output.title || uiText("activeContent", "Conteúdo ativo");
}

let mediaDownloadSeenKey = "";
let mediaDownloadDismissedKey = "";

function formatDownloadEta(seconds) {
    const value = Number(seconds);
    if (!Number.isFinite(value) || value < 0) return "";
    if (value < 60) return uiTextFormat("mediaDownloadEtaSeconds", "{count} s restantes", { count: Math.max(1, Math.round(value)) });
    return uiTextFormat("mediaDownloadEtaMinutes", "cerca de {count} min restantes", { count: Math.max(1, Math.round(value / 60)) });
}

// Background download of the meeting videos, through the same notify()
// toast as every other notice: one keyed toast updated in place while
// running (spinner, percent, progress bar, X), then the final result
// with its tone, auto-dismiss and a single history entry.
function renderMediaDownload(download) {
    const status = download?.status || "idle";
    if (status === "idle") {
        const toast = keyedToasts.get("media-download");
        if (toast) dismissToast(toast);
        mediaDownloadSignature = "";
        mediaDownloadDismissedKey = "";
        return;
    }
    const percent = Math.max(0, Math.min(100, Number(download.percent) || 0));
    const signature = JSON.stringify([status, percent, download.fileIndex, download.fileCount,
        download.title, download.etaSeconds, download.message, download.updatedAt, interfaceLocale()]);
    if (signature === mediaDownloadSignature) return;
    if (status === "running") {
        const runKey = `running|${download.fileCount || 0}`;
        // The operator closed the progress toast: stay quiet until the
        // result, which is announced as a fresh toast.
        if (mediaDownloadDismissedKey === runKey) { mediaDownloadSignature = signature; return; }
        mediaDownloadSignature = signature;
        const counter = download.fileCount > 0
            ? uiTextFormat("mediaDownloadCounter", "{index} de {count}", { index: Math.max(1, download.fileIndex || 1), count: download.fileCount })
            : "";
        notify({ code: "mediaDownloadTitle", message: "Baixando mídias" }, "info", {
            key: "media-download",
            id: "mediaDownloadToast",
            className: "toast-download",
            spinner: true,
            duration: 0,
            record: false,
            progress: percent,
            progressId: "mediaDownloadProgress",
            progressLabel: uiText("mediaDownloadTitle", "Baixando mídias"),
            detail: [`${Math.round(percent)}%`, counter, download.title, formatDownloadEta(download.etaSeconds)].filter(Boolean).join(" · "),
            onDismiss: () => { mediaDownloadDismissedKey = runKey; }
        });
        return;
    }
    if (status !== "done" && status !== "error") return;
    // A finished download is announced once. The result stays in the state
    // until the server resets it, and every state refresh used to show the
    // card again and restart its timer. A result that is already old when
    // the panel opens is not news either.
    const key = `${status}|${download.fileCount || 0}|${download.title || ""}|${download.message || ""}|${download.updatedAt || ""}`;
    const age = Date.now() - Date.parse(download.updatedAt || "");
    const existingToast = keyedToasts.get("media-download");
    const runningToast = existingToast && !existingToast.dataset.closing ? existingToast : null;
    if ((key === mediaDownloadSeenKey && Date.now() - mediaDownloadAnnouncedAt < 60000)
        || (!runningToast && Number.isFinite(age) && age > 20000)) {
        mediaDownloadSignature = signature;
        return;
    }
    mediaDownloadSeenKey = key;
    mediaDownloadAnnouncedAt = Date.now();
    mediaDownloadSignature = signature;
    mediaDownloadDismissedKey = "";
    const done = status === "done";
    const title = done
        ? uiText("mediaDownloadDone", "Mídias salvas neste computador")
        : uiText("mediaDownloadBatchFailed", "Download das mídias incompleto. Confira a conexão e atualize a semana para tentar de novo.");
    const detail = done ? "" : String(download.message || "");
    notify({ code: done ? "mediaDownloadDone" : "mediaDownloadBatchFailed", message: title },
        done ? "success" : "error", {
            key: "media-download",
            id: "mediaDownloadToast",
            className: "toast-download",
            duration: done ? 6000 : 12000,
            progress: 100,
            progressId: "mediaDownloadProgress",
            progressLabel: title,
            detail,
            historyKey: `media-download|${key}`,
            historyMessage: detail ? `${title} — ${detail}` : title,
            historyCode: detail ? "" : undefined
        });
}

function renderStartupStatus(startup = {}) {
    const status = startup.status || "idle";
    const visible = status === "preparing" || status === "error";
    elements.startupStatus.hidden = !visible;
    if (!visible) return;
    const progress = Math.max(0, Math.min(100, Number(startup.progress) || 0));
    elements.startupStatusMessage.textContent = localizeLoadingMessage(startup.message || uiText("preparingData", "Preparando dados..."));
    elements.startupStatusPercent.textContent = `${progress}%`;
    elements.startupProgressBar.style.setProperty("--startup-level", `${progress}%`);
    elements.startupProgress?.setAttribute("aria-valuenow", String(Math.round(progress)));
    if (!elements.loadingLayer.hidden && status === "preparing") updateLoadingProgress(progress, startup.message);
    elements.startupStatus.classList.toggle("is-error", status === "error");
    if (elements.startupRetry) elements.startupRetry.hidden = status !== "error";
    elements.startupStatusPercent.hidden = status === "error";
    elements.startupStatus.setAttribute("role", status === "error" ? "alert" : "status");
}

function searchNormalize(value) {
    return String(value || "")
        .normalize("NFD")
        .replace(/[\u0300-\u036f]/g, "")
        .toLocaleLowerCase(interfaceLocale());
}

function addSearchEntry(entries, entry) {
    const title = String(entry.title || "").trim();
    if (!title) return;
    entries.push({
        ...entry,
        title,
        titleSearch: searchNormalize(title),
        search: searchNormalize([title, entry.meta, entry.keywords, entry.category].filter(Boolean).join(" "))
    });
}

function buildCommandPaletteIndex() {
    const entries = [];
    const parts = Array.isArray(state?.meeting?.program) ? state.meeting.program : [];
    parts.forEach((part, index) => {
        addSearchEntry(entries, {
            id: `part:${part.id || index}`,
            kind: "program",
            refId: part.id,
            title: part.title || uiText("partTitle", "Título da parte"),
            meta: [part.section, part.detail, part.duration].filter(Boolean).join(" · "),
            keywords: [part.number, part.reference, part.study?.book, part.study?.chapter, part.study?.subject].filter(Boolean).join(" "),
            category: "program"
        });
    });

    const mediaItems = typeof availableMedia === "function"
        ? availableMedia({ includeUnavailable: true })
        : (typeof mediaItemsForActiveWeek === "function" ? mediaItemsForActiveWeek(state?.mediaItems, state?.meeting) : (Array.isArray(state?.mediaItems) ? state.mediaItems : []));
    mediaItems.forEach((item, index) => {
        const context = typeof mediaContext === "function" ? mediaContext(item) : {};
        addSearchEntry(entries, {
            id: `media:${item.id || index}`,
            kind: "media",
            refId: item.id,
            title: item.title || uiText("untitled", "Sem título"),
            meta: [context.section, context.partLabel, item.type === "image" ? uiText("image", "Imagem") : uiText("video", "Vídeo"), item.warning].filter(Boolean).join(" · "),
            keywords: [context.book, context.reference, item.description, item.sourceUrl, item.url].filter(Boolean).join(" "),
            category: "media"
        });
    });

    const resourceEntries = [];
    if (typeof recognizedResources === "function") resourceEntries.push(...recognizedResources());
    const customResources = Array.isArray(state?.settings?.qrCustomItems) ? state.settings.qrCustomItems : [];
    resourceEntries.push(...customResources);
    const resourceIds = new Set();
    resourceEntries.forEach((resource, index) => {
        const id = String(resource?.id || `resource-${index}`);
        if (resourceIds.has(id)) return;
        resourceIds.add(id);
        addSearchEntry(entries, {
            id: `resource:${id}`,
            kind: "resource",
            refId: id,
            title: resource?.title || uiText("qrCode", "Código QR"),
            meta: [resource?.label, resource?.subtitle].filter(Boolean).join(" · "),
            keywords: [resource?.url, resource?.caption].filter(Boolean).join(" "),
            category: "qrCode"
        });
    });

    const speakers = normalizeSpeakers(state?.overlay?.speakers, state?.overlay?.speaker);
    speakers.forEach((speaker, index) => {
        if (!speaker.name && !speaker.description) return;
        addSearchEntry(entries, {
            id: `speaker:${index}`,
            kind: "speaker",
            refId: String(index),
            title: speaker.name || `${uiText("lowerThird", "Lower third")} ${index + 1}`,
            meta: speaker.description || uiText("peopleIdentification", "Identificação de pessoas"),
            keywords: `${index + 1} ${uiText("lowerThird", "Lower third")}`,
            category: "lowerThird"
        });
    });

    const pages = [
        ["congregation", uiText("settingsPageCongregation", "Congregação"), "congregacao congregation perfil profile circuito circuit visita visit congresso convention assembleia assembly celebracao memorial datas dates"],
        ["general", uiText("settingsPageGeneral", "Geral"), "geral general aparencia appearance tema theme desempenho performance capa cover indicador indicator player resolucao resolution atualizacao update"],
        ["operation", uiText("operationEyebrow", "Operação"), "operacao operation linha tempo timeline checklist multiview toque touch"],
        ["home", uiText("settingsPageHome", "Tela inicial"), "tela inicial home paineis panels cartoes cards grade grid layout mostrar ocultar show hide largura width altura height"],
        ["obs", uiText("settingsPageObs", "Saída OBS"), "saida obs lower thirds nomes names oradores speakers qr codigo code materiais materials estudo study"],
        ["media", uiText("settingsPageMedia", "Mídia e fontes"), "midia media fontes sources cache qualidade quality idioma language download catalogo wol"],
        ["shortcuts", uiText("settingsPageShortcuts", "Atalhos"), "atalhos shortcuts teclado keyboard teclas keys"],
        ["backup", uiText("settingsPageBackup", "Backup e restaurar"), "backup restaurar restore padrao defaults relatorio report diagnostico diagnostics"]
    ];
    pages.forEach(([page, label, keywords]) => addSearchEntry(entries, {
        id: `settings:${page}`,
        kind: "settings",
        refId: page,
        title: label,
        meta: "",
        keywords: `${keywords} configuracoes settings preferencias preferences`,
        category: "settings"
    }));

    // Every settings field by its visible label (+ id words), so the
    // palette is also "search inside settings": activating opens the
    // page and focuses the field, preserving any dirty draft.
    document.querySelectorAll("#settingsDialog [data-settings-panel]").forEach((panel) => {
        const page = panel.dataset.settingsPanel;
        panel.querySelectorAll("label").forEach((label) => {
            const field = label.querySelector("input[id], select[id], button[id]");
            if (!field || field.type === "hidden" || field.type === "file") return;
            const labelClone = label.cloneNode(true);
            labelClone.querySelectorAll("input, select, button, small, .ui-selector, .ui-switch, .settings-number-field")
                .forEach((node) => node.remove());
            const title = labelClone.textContent.replace(/\s+/g, " ").trim();
            if (!title) return;
            addSearchEntry(entries, {
                id: `settings-field:${field.id}`,
                kind: "settings-field",
                refId: field.id,
                page,
                title,
                meta: "",
                keywords: `${field.id.replace(/([a-z])([A-Z])/g, "$1 $2")} configuracoes settings`,
                category: "settings"
            });
        });
    });

    const settingsNow = state?.settings || {};
    const commands = [
        ["nextCue", uiText("nextCue", "Próxima deixa"), uiText("nextCueSearchMeta", "Preparar a próxima parte"), "proxima deixa next cue parte part"],
        ["openSettings", uiText("settings", "Configurações"), uiText("settingsSearchMeta", "Personalizar o painel"), "configuracoes settings preferencias preferences"],
        ["openProfiles", uiText("commandProfiles", "Perfis de congregação"), "", "perfis profiles congregacao congregation trocar switch conta account exportar importar perfil"],
        ["openHistory", uiText("commandHistory", "Histórico de reuniões"), "", "historico history reunioes meetings relatorios reports passados past"],
        ["openGuide", uiText("commandGuide", "Guia rápido"), "", "guia guide ajuda help manual tutorial"],
        ["copyReport", uiText("commandReport", "Copiar relatório da reunião"), "", "relatorio report tempos times copiar copy"],
        ["printReport", uiText("commandPrintReport", "Imprimir relatório e checklist"), "", "imprimir print relatorio report checklist papel paper pdf"],
        ["exportReport", uiText("commandExportReport", "Exportar relatório em .txt"), "", "exportar export relatorio report txt arquivo file baixar download"],
        ["toggleTheme", uiText("commandTheme", "Alternar tema claro/escuro"), "", "tema theme claro escuro light dark modo mode"],
        ["exportBackup", uiText("commandBackup", "Exportar backup"), "", "backup exportar export salvar save copia copy"],
        ["restoreBackup", uiText("commandRestoreBackup", "Restaurar backup de arquivo"), "", "backup restaurar restore importar import arquivo file"],
        ["openServerScreen", uiText("commandLanObs", "Rede local, celular e OBS (tela do servidor)"), "", "rede local lan celular phone parear pair qr obs servidor server wifi"],
        ["openAutostart", uiText("commandAutostart", "Iniciar com o sistema"), "", "iniciar sistema autostart automatico logon boot bandeja tray servidor server"],
        ["refreshWeek", uiText("commandRefreshWeek", "Atualizar a semana"), "", "atualizar refresh semana week recarregar reload baixar download"]
    ];
    // Dead commands are not listed: disabled features stay out.
    if (settingsNow.preflightEnabled !== false) {
        commands.push(["openPreflight", uiText("preflight", "Checklist"), uiText("preflightSearchMeta", "Verificar a reunião antes de começar"), "checklist verificar check antes reuniao preflight"]);
    }
    if (settingsNow.multiviewEnabled !== false) {
        commands.push(["toggleMultiview", uiText("multiview", "Multiview"), uiText("multiviewSearchMeta", "Abrir prévia e programa"), "multiview previa preview programa program"]);
    }
    // Identity/date commands open Congregação and focus the field.
    const sourceCommands = [
        ["congregationSearch", uiText("commandCongregation", "Buscar congregação"), "congregacao congregation buscar find nome name"],
        ["circuitVisitTrigger", uiText("commandCircuitVisit", "Semana da visita do viajante"), "visita visit viajante overseer circuito circuit semana week"],
        ["conventionTrigger", uiText("commandConvention", "Data do congresso"), "congresso convention data date"],
        ["assemblyTrigger", uiText("commandAssembly", "Data da assembleia"), "assembleia assembly data date"],
        ["memorialTrigger", uiText("commandMemorial", "Data da Celebração"), "celebracao memorial data date"],
        ["circuitSection", uiText("commandCircuit", "Circuito (ex.: CE-021)"), "circuito circuit secao section grupo group"]
    ];
    sourceCommands.forEach(([fieldId, title, keywords]) => addSearchEntry(entries, {
        id: `settings-field:${fieldId}`,
        kind: "settings-field",
        refId: fieldId,
        page: "congregation",
        title,
        meta: uiText("settingsPageCongregation", "Congregação"),
        keywords,
        category: "settings"
    }));
    if (!elements.timelineReset?.disabled) {
        commands.push(["timelineReset", uiText("timelineReset", "Reiniciar linha do tempo"), uiText("timelineResetSearchMeta", "Limpar o marco de início")]);
    }
    if (state?.overlay?.video?.url) {
        commands.push(
            ["mediaPlayPause", uiText("mediaPlayPauseShortcut", "Reproduzir ou pausar mídia"), uiText("mediaShortcutSearchMeta", "Controle da mídia ativa")],
            ["mediaRewind10", uiText("mediaRewind10Shortcut", "Voltar 10 segundos"), uiText("mediaShortcutSearchMeta", "Controle da mídia ativa")],
            ["mediaForward15", uiText("mediaForward15Shortcut", "Avançar 15 segundos"), uiText("mediaShortcutSearchMeta", "Controle da mídia ativa")],
            ["mediaStop", uiText("mediaStopShortcut", "Parar mídia"), uiText("mediaShortcutSearchMeta", "Controle da mídia ativa")]
        );
        // Image title exists only while an image is actually on air.
        if (state.overlay.video.mediaType === "image") {
            commands.push(["mediaTitle", uiText("mediaTitleShortcut", "Alternar título da imagem"), uiText("mediaShortcutSearchMeta", "Disponível para imagem ativa")]);
        }
    }
    commands.forEach(([action, title, meta, keywords]) => addSearchEntry(entries, {
        id: `command:${action}`,
        kind: "command",
        refId: action,
        title,
        meta,
        keywords: [action, keywords || "", "Enter"].join(" "),
        category: "command"
    }));

    const openingSong = state?.meeting?.openingSong;
    if (openingSong?.number || openingSong?.title) addSearchEntry(entries, {
        id: `song:${openingSong.number || "opening"}`,
        kind: "song",
        refId: String(openingSong.number || ""),
        title: songDisplayTitle(openingSong),
        meta: state?.meeting?.type === "weekend"
            ? uiText("songSelectMeta", "Selecionar como cântico de abertura")
            : uiText("songOpenMeta", "Abrir o seletor de cântico de abertura"),
        keywords: uiText("songs", "Cânticos"),
        category: "songs"
    });
    weekendSongCatalog.slice(0, 150).forEach((song) => addSearchEntry(entries, {
        id: `song:${song.number}`,
        kind: "song",
        refId: String(song.number),
        title: songDisplayTitle(song),
        meta: state?.meeting?.type === "weekend"
            ? uiText("songSelectMeta", "Selecionar como cântico de abertura")
            : uiText("songOpenMeta", "Abrir o seletor de cântico de abertura"),
        keywords: `${song.number} ${song.title || ""}`,
        category: "songs"
    }));
    return entries;
}

function searchCategoryLabel(entry) {
    const labels = {
        program: uiText("program", "Programa"),
        media: uiText("media", "Mídia"),
        qrCode: uiText("qrCode", "Código QR"),
        lowerThird: uiText("lowerThird", "Lower third"),
        settings: uiText("settings", "Configurações"),
        command: uiText("command", "Comando"),
        songs: uiText("songs", "Cânticos")
    };
    return labels[entry.category] || uiText("searchResult", "Resultado");
}

function focusOperationControl(id) {
    closeDialog(elements.commandPaletteDialog);
    window.setTimeout(() => document.getElementById(id)?.focus({ preventScroll: true }), 190);
}

function activateCommandPaletteResult(entry) {
    if (!entry) return;
    const dialog = elements.commandPaletteDialog;
    if (entry.kind === "program") {
        const part = (state?.meeting?.program || []).find((item) => String(item.id) === String(entry.refId));
        closeDialog(dialog);
        if (part) selectProgramPart(part);
        window.setTimeout(() => locateDockSection("program", "center"), 190);
        return;
    }
    if (entry.kind === "media") {
        const mediaSource = document.getElementById("mediaSource");
        if (mediaSource) mediaSource.value = entry.refId;
        if (typeof renderMediaSource === "function") renderMediaSource();
        closeDialog(dialog);
        window.setTimeout(() => locateDockSection("media", "center"), 190);
        return;
    }
    if (entry.kind === "speaker") {
        closeDialog(dialog);
        window.setTimeout(() => {
            locateDockSection("speakers", "center");
            document.querySelector(`[data-speaker-field="name"][data-index="${controlToken(entry.refId, "0")}"]`)?.focus({ preventScroll: true });
        }, 190);
        return;
    }
    if (entry.kind === "resource") {
        closeDialog(dialog);
        window.setTimeout(() => locateDockSection("resource", "center"), 190);
        return;
    }
    if (entry.kind === "song") {
        closeDialog(dialog);
        // The picked song arrives pre-selected in the picker (the
        // operator confirms with Salvar), not a bare list to hunt in.
        window.setTimeout(() => openWeekendSongPicker(document.activeElement, Number(entry.refId) || 0), 190);
        return;
    }
    if (entry.kind === "settings" || entry.kind === "settings-field") {
        closeDialog(dialog);
        window.setTimeout(() => {
            // Reuses a dirty draft instead of discarding it (Ctrl+K
            // over Configurações, then picking a page/field).
            openSettingsDialog(entry.kind === "settings" ? entry.refId : entry.page);
            if (entry.kind === "settings-field") {
                const field = document.getElementById(entry.refId);
                const trigger = field?._uiSelector?.trigger
                    || field?.closest("label")?.querySelector(".ui-selector-trigger");
                (trigger || field)?.focus?.({ preventScroll: false });
                (trigger || field)?.scrollIntoView?.({ block: "center" });
            }
        }, 60);
        return;
    }
    if (entry.kind === "command") {
        closeDialog(dialog);
        switch (entry.refId) {
            case "nextCue": focusOperationControl("smartNextCue"); break;
            case "openPreflight": openPreflightDialog(); break;
            case "toggleMultiview": toggleMultiviewPanel(); break;
            case "timelineReset": focusOperationControl("timelineReset"); break;
            case "openSettings": window.setTimeout(() => openSettingsDialog(), 60); break;
            case "openProfiles": window.setTimeout(() => openProfilesDialog(), 60); break;
            case "openHistory": window.setTimeout(() => openHistoryDialog(), 60); break;
            case "openGuide": window.open("/guide", "_blank", "noopener"); break;
            case "copyReport": document.getElementById("copyReport")?.click(); break;
            case "printReport": void printMeetingReport(); break;
            case "exportReport": void exportMeetingReportTxt(); break;
            case "toggleTheme": elements.themeToggle?.click(); break;
            case "exportBackup": document.getElementById("exportBackup")?.click(); break;
            case "restoreBackup": window.setTimeout(() => { openSettingsDialog("backup"); document.getElementById("restoreBackup")?.focus({ preventScroll: true }); }, 60); break;
            case "openServerScreen": window.open("/app", "_blank", "noopener"); break;
            case "openAutostart": window.open("/app#autostart", "_blank", "noopener"); break;
            case "refreshWeek": refreshWeek(activeWeekPayload()); break;
            case "mediaPlayPause": runShortcut("mediaPlayPause"); break;
            case "mediaRewind10": runShortcut("mediaRewind10"); break;
            case "mediaForward15": runShortcut("mediaForward15"); break;
            case "mediaStop": runShortcut("mediaStop"); break;
            case "mediaTitle": runShortcut("mediaTitle"); break;
            default: break;
        }
    }
}

function renderCommandPaletteResults(query = "") {
    if (!elements.commandPaletteResults) return;
    const normalizedQuery = searchNormalize(query.trim());
    const cacheKey = [state?.revision || 0, interfaceLocale(), state?.settings?.meetingMode || "auto", state?.overlay?.video?.url ? `media-${state.overlay.video.mediaType || ""}` : "no-media", weekendSongCatalog.length, state?.settings?.preflightEnabled !== false, state?.settings?.multiviewEnabled !== false].join("|");
    if (commandPaletteIndexCache.key !== cacheKey) {
        commandPaletteIndexCache = { key: cacheKey, entries: buildCommandPaletteIndex() };
    }
    const entries = commandPaletteIndexCache.entries;
    // Token AND matching with ranking: every token must hit, title
    // hits (prefix > inside) outrank keyword/meta hits.
    const tokens = normalizedQuery.split(/\s+/).filter(Boolean);
    const matches = tokens.length
        ? entries
            .map((entry, order) => {
                let score = 0;
                for (const token of tokens) {
                    if (entry.titleSearch.startsWith(token)) score += 40;
                    else if (entry.titleSearch.includes(token)) score += 25;
                    else if (entry.search.includes(token)) score += 8;
                    else return null;
                }
                return { entry, score, order };
            })
            .filter(Boolean)
            .sort((a, b) => b.score - a.score || a.order - b.order)
            .slice(0, 30)
            .map((hit) => hit.entry)
        : entries.filter((entry) => entry.kind === "command").slice(0, 12);
    commandPaletteResults = matches;
    commandPaletteIndex = matches.length ? Math.min(Math.max(commandPaletteIndex, 0), matches.length - 1) : -1;
    elements.commandPaletteInput?.setAttribute("aria-expanded", String(matches.length > 0));
    const paletteCount = document.getElementById("commandPaletteCount");
    if (paletteCount) {
        paletteCount.textContent = matches.length === 1
            ? uiText("paletteResultsOne", "1 resultado")
            : uiTextFormat("paletteResultsMany", "{count} resultados", { count: matches.length });
    }
    elements.commandPaletteResults.replaceChildren();
    elements.commandPaletteEmpty.hidden = matches.length > 0;
    elements.commandPaletteEmpty.textContent = normalizedQuery
        ? uiText("searchNoResults", "Nenhum resultado encontrado.")
        : uiText("searchEmpty", "Digite uma palavra para começar.");
    const fragment = document.createDocumentFragment();
    matches.forEach((entry, index) => {
        const result = document.createElement("button");
        result.type = "button";
        result.className = "command-palette-result";
        result.id = `command-palette-result-${controlToken(entry.id, String(index))}`;
        result.dataset.commandIndex = String(index);
        result.tabIndex = -1;
        result.setAttribute("role", "option");
        result.setAttribute("aria-selected", String(index === commandPaletteIndex));
        const category = document.createElement("span");
        category.className = "command-palette-result-category";
        category.textContent = searchCategoryLabel(entry);
        const copy = document.createElement("span");
        copy.className = "command-palette-result-copy";
        const title = document.createElement("strong");
        title.textContent = entry.title;
        const meta = document.createElement("small");
        // No chip/meta echo ("Cânticos" chip + "Cânticos" meta,
        // "Comando" + "Comando"): the chip already says it.
        const metaText = entry.meta || "";
        meta.textContent = searchNormalize(metaText) === searchNormalize(searchCategoryLabel(entry))
            ? "" : metaText;
        copy.append(title, meta);
        const arrow = document.createElement("span");
        arrow.className = "command-palette-result-arrow";
        arrow.setAttribute("aria-hidden", "true");
        arrow.textContent = "›";
        result.append(category, copy, arrow);
        fragment.append(result);
    });
    elements.commandPaletteResults.append(fragment);
    updateCommandPaletteActiveResult();
}

function updateCommandPaletteActiveResult(scroll = true) {
    let activeId = "";
    elements.commandPaletteResults?.querySelectorAll("[data-command-index]").forEach((result) => {
        const active = Number(result.dataset.commandIndex) === commandPaletteIndex;
        result.setAttribute("aria-selected", String(active));
        if (active) { activeId = result.id; if (scroll) result.scrollIntoView({ block: "nearest" }); }
    });
    if (activeId) elements.commandPaletteInput?.setAttribute("aria-activedescendant", activeId);
    else elements.commandPaletteInput?.removeAttribute("aria-activedescendant");
}

function openCommandPalette(source = document.activeElement) {
    const dialog = elements.commandPaletteDialog;
    if (!dialog) return;
    commandPaletteIndex = -1;
    if (elements.commandPaletteInput) elements.commandPaletteInput.value = "";
    renderCommandPaletteResults("");
    showDialog(dialog, source);
    window.setTimeout(() => elements.commandPaletteInput?.focus({ preventScroll: true }), 0);
}

function scheduleCommandPaletteSearch() {
    window.clearTimeout(commandPaletteSearchTimer);
    commandPaletteSearchTimer = window.setTimeout(() => {
        commandPaletteIndex = -1;
        renderCommandPaletteResults(elements.commandPaletteInput?.value || "");
    }, 80);
}

function operationSettings(settings = state?.settings || {}) {
    const numberOr = (value, fallback) => {
        if (value === null || value === undefined || value === "") return fallback;
        const parsed = Number(value);
        return Number.isFinite(parsed) ? parsed : fallback;
    };
    return {
        timelineEnabled: settings.timelineEnabled !== false,
        timelineAutomatic: settings.timelineAutomatic !== false,
        timelineOpeningSeconds: Math.max(30, Math.min(3600, numberOr(settings.timelineOpeningSeconds, 300))),
        timelineTimerStepEnabled: settings.timelineTimerStepEnabled !== false,
        timelineAutoStartMode: settings.timelineAutoStartMode === "auto" ? "auto" : "off",
        meetingTimeSource: settings.meetingTimeSource === "manual" ? "manual" : "hub",
        meetingTimeManual: /^\d{2}:\d{2}$/.test(String(settings.meetingTimeManual || "")) ? settings.meetingTimeManual : "",
        timelineAutoStartLeadSeconds: Math.max(0, Math.min(3600, numberOr(settings.timelineAutoStartLeadSeconds, 60))),
        timelineAutoPrepare: settings.timelineAutoPrepare !== false,
        timelineAutoStartOnHide: settings.timelineAutoStartOnHide !== false,
        mediaDownloadEnabled: settings.mediaDownloadEnabled !== false,
        timelineSongCompletePercent: Math.max(50, Math.min(100, numberOr(settings.timelineSongCompletePercent, 90))),
        timelinePrepareLeadSeconds: Math.max(0, Math.min(300, numberOr(settings.timelinePrepareLeadSeconds, 15))),
        timelinePrepareAfterHideSeconds: Math.max(0, Math.min(3600, numberOr(settings.timelinePrepareAfterHideSeconds, 300))),
        timelineUnknownPolicy: settings.timelineUnknownPolicy === "indeterminate" ? "indeterminate" : "exclude",
        timelinePacingToleranceSeconds: Math.max(5, Math.min(300, numberOr(settings.timelinePacingToleranceSeconds, 30))),
        timelinePacingWarningSeconds: Math.max(30, Math.min(1800, Math.max(numberOr(settings.timelinePacingWarningSeconds, 120), numberOr(settings.timelinePacingToleranceSeconds, 30)))),
        multiviewEnabled: settings.multiviewEnabled !== false,
        preflightEnabled: settings.preflightEnabled !== false,
        touchGestures: settings.touchGestures === true,
        touchLongPressMs: Math.max(500, Math.min(3000, Number(settings.touchLongPressMs) || 1000)),
        touchSwipeThreshold: Math.max(48, Math.min(180, Number(settings.touchSwipeThreshold) || 72)),
        waveformMarkers: settings.waveformMarkers === "off" ? "off" : "auto"
    };
}

function operationPreviewUrl(value) {
    const url = String(value || "").trim();
    if (/^https:\/\//i.test(url)) return url;
    if (/^\/(?:cache|media|assets)\//i.test(url)) return url;
    return "";
}

const failedOperationImages = new Map();
const OPERATION_IMAGE_RETRY_MS = 30000;

function setOperationImage(image, url, alt = "") {
    if (!image) return;
    const safeUrl = operationPreviewUrl(url);
    if (!safeUrl) {
        image.hidden = true;
        image.removeAttribute("src");
        image.alt = "";
        return;
    }
    const failedAt = failedOperationImages.get(safeUrl);
    if (failedAt !== undefined && Date.now() - failedAt < OPERATION_IMAGE_RETRY_MS) {
        image.hidden = true;
        image.removeAttribute("src");
        image.alt = "";
        return;
    }
    image.alt = alt;
    image.hidden = false;
    image.onerror = () => {
        failedOperationImages.set(safeUrl, Date.now());
        image.hidden = true;
        image.removeAttribute("src");
    };
    if (image.getAttribute("src") !== safeUrl) image.setAttribute("src", safeUrl);
}

function timelinePartLabel(part, index) {
    const number = part?.number || part?.partNumber || index + 1;
    const title = String(part?.title || uiText("partTitle", "Título da parte"));
    return title.startsWith(`${number}.`) ? title : `${number}. ${title}`;
}

function timelineSongItems() {
    const meeting = state?.meeting || {};
    const candidates = [];
    const catalogByNumber = new Map((Array.isArray(weekendSongCatalog) ? weekendSongCatalog : [])
        .filter((song) => Number(song?.number) > 0)
        .map((song) => [String(song.number), song]));
    const add = (song, source = "official") => {
        if (!song) return;
        // Library rows may carry the number only inside id/sourceId.
        const ref = String(song.sourceId || song.id || "").match(/^(?:official-)?song:(\d+):(\d+)$/);
        const number = Number(song.number) || (ref ? Number(ref[2]) : 0);
        if (!number && !song.title) return;
        const catalogSong = catalogByNumber.get(String(number || ""));
        const duration = Number(song.duration) > 0 ? Number(song.duration) : Number(catalogSong?.duration) || 0;
        candidates.push({
            ...song,
            number: number || song.number,
            source,
            duration,
            title: song.title || catalogSong?.title || ""
        });
    };
    add(meeting.openingSong, "opening");
    (Array.isArray(meeting.songs) ? meeting.songs : []).forEach((song) => add(song));
    (Array.isArray(meeting.watchtower?.songs) ? meeting.watchtower.songs : []).forEach((song) => add(song));
    (Array.isArray(meeting.mediaLibrary) ? meeting.mediaLibrary : [])
        .filter((item) => String(item?.role || "").toLowerCase().includes("song"))
        .forEach((song) => add(song));
    const unique = new Map();
    candidates.forEach((song, index) => {
        const number = String(song.number || "").trim();
        const occurrence = String(song.occurrence ?? "").trim();
        const canonicalIdentity = number
            ? `official-song:${/^[0-9]+$/.test(occurrence) ? Number(occurrence) : 0}:${number}`
            : `song:${index}`;
        const identity = String(song.id || song.sourceId || canonicalIdentity);
        const key = number ? `number:${number}:${occurrence}` : identity;
        // Midweek opening song repeats as songs[0] (occurrence 1): once.
        // Weekend Watchtower repeats are genuine and stay.
        const openingNumber = Number(meeting.openingSong?.number) || 0;
        if (meeting.type !== "weekend" && openingNumber > 0
            && Number(number) === openingNumber && occurrence === "1"
            && song.source !== "opening") return;
        if (!unique.has(key)) unique.set(key, { ...song, id: identity });
    });
    return [...unique.values()].sort((left, right) => {
        const a = Number(left.sourceOrder ?? left.editorialOrder ?? left.displayOrder ?? 0);
        const b = Number(right.sourceOrder ?? right.editorialOrder ?? right.displayOrder ?? 0);
        return (Number.isFinite(a) ? a : 0) - (Number.isFinite(b) ? b : 0);
    });
}

// Pre-meeting countdown: the configured duration (default 5 min) is
// authoritative. The card only overrides it when the operator changed
// the card explicitly (preMeetingExplicit); a stale card value left by
// an old build (closing comments used to borrow the card: 3:00) never
// rewrites the plan.
function timerStepSeconds() {
    const phase = String(state?.operation?.timeline?.phase || "idle");
    const activeId = String(state?.operation?.timeline?.activeItemId || "");
    const card = Number(state?.timer?.durationSeconds);
    if ((phase === "idle" || activeId === "pre-meeting-timer")
        && state?.timer?.preMeetingExplicit === true
        && Number.isFinite(card) && card > 0) {
        return Math.max(1, Math.min(3600, Math.round(card)));
    }
    const planned = (state?.operation?.timeline?.schedule || [])
        .find((item) => item?.id === "pre-meeting-timer")?.durationSeconds;
    if (phase !== "idle" && activeId !== "pre-meeting-timer" && Number(planned) > 0) {
        return Math.round(Number(planned));
    }
    return operationSettings().timelineOpeningSeconds;
}

function openingCommentsSeconds() {
    // Settings override wins over the official program duration,
    // exactly like the backend schedule.
    return Number(state?.settings?.openingCommentsSeconds)
        || Number(state?.meeting?.openingCommentsSeconds) || 60;
}

function timelineShortTitle(item) {
    const title = String(item.title || "").trim();
    if (item.id === "opening-comments") return uiText("timelineOpeningTitle", "Comentários iniciais");
    if (item.id === "closing-comments") return uiText("timelineClosingTitle", "Comentários finais");
    if (item.kind === "song") {
        const match = title.match(/^((?:Cântico|Song)\s+\d+)/i);
        if (match) return match[1];
    }
    // The number already has its own line; don't repeat "6. " in title.
    return title.replace(/^\d+[.)]\s*/, "");
}

function timelineItems() {
    const settings = operationSettings();
    const parts = Array.isArray(state?.meeting?.program) ? state.meeting.program : [];
    const songs = timelineSongItems();
    const serverSchedule = Array.isArray(state?.operation?.timeline?.schedule)
        ? state.operation.timeline.schedule.filter((item) => item && item.id)
        : [];
    if (serverSchedule.length) {
        return serverSchedule.map((item, index) => {
            const part = parts.find((candidate) => String(candidate?.id || "") === String(item.partId || item.id)) || null;
            const song = songs.find((candidate) => String(candidate?.id || "") === String(item.id)) || null;
            const duration = item.id === "pre-meeting-timer"
                ? timerStepSeconds()
                : item.id === "opening-comments"
                    ? openingCommentsSeconds()
                    : Math.max(0, Number(item.durationSeconds) || 0);
            return {
                ...item,
                id: String(item.id),
                kind: String(item.kind || "part"),
                title: item.id === "missing-opening-song"
                    ? uiText("timelineMissingOpeningSong", "Sem cântico inicial selecionado")
                    : item.id === "pre-meeting-timer" || item.id === "pre-meeting-timer-disabled"
                    ? uiText("timelineTimerTitle", "Temporizador")
                    : item.id === "closing-comments" || item.id === "closing-comments-disabled"
                    ? uiText("timelineClosingTitle", "Comentários finais")
                    : item.id === "opening-comments"
                        ? uiText("timelineOpeningTitle", "Comentários iniciais")
                        : String(item.title || part?.title || songDisplayTitle(song) || uiText("partTitle", "Título da parte")),
                duration,
                known: item.durationKnown === true || duration > 0,
                part,
                song,
                index,
                sectionKey: String(item.sectionKey || part?.sectionKey || (song ? "song" : "neutral"))
            };
        });
    }
    const openingSong = songs.find((song) => song.source === "opening" || Number(song.occurrence) === 0 || Number(song.sourceOrder) < 0);
    const items = [];
    if (openingSong) items.push({
        id: String(openingSong.id || "opening-song"),
        kind: "song",
        defaultSelected: true,
        title: songDisplayTitle(openingSong),
        duration: Number(openingSong.duration) || parseDuration(openingSong.duration),
        known: Boolean(Number(openingSong.duration) || parseDuration(openingSong.duration)),
        song: openingSong
    });
    items.push({
        id: "opening-comments",
        kind: "opening",
        title: uiText("timelineOpeningTitle", "Comentários iniciais"),
        duration: openingCommentsSeconds(),
        known: true
    });

    const unplacedSongs = songs.filter((song) => song !== openingSong);
    const hasEditorialParts = parts.some((part) => {
        const value = part?.editorialOrder ?? part?.sourceOrder;
        return value !== null && value !== undefined && String(value).trim() !== "" && Number.isFinite(Number(value));
    });
    const hasEditorialSongs = unplacedSongs.some((song) => {
        const value = song?.sourceOrder ?? song?.editorialOrder;
        return value !== null && value !== undefined && String(value).trim() !== "" && Number.isFinite(Number(value));
    });
    if (hasEditorialParts && hasEditorialSongs) {
        const events = [];
        parts.forEach((part, index) => {
            const value = part?.editorialOrder ?? part?.sourceOrder;
            const order = Number(value);
            events.push({ kind: "part", value: Number.isFinite(order) ? order : Number.MAX_SAFE_INTEGER - parts.length + index, index, part });
        });
        unplacedSongs.forEach((song, index) => {
            const value = song?.sourceOrder ?? song?.editorialOrder;
            const order = Number(value);
            events.push({ kind: "song", value: Number.isFinite(order) ? order : Number.MAX_SAFE_INTEGER - unplacedSongs.length + index, index, song });
        });
        events.sort((left, right) => left.value - right.value
            || (left.kind === right.kind ? left.index - right.index : left.kind === "part" ? -1 : 1));
        events.forEach((event) => {
            if (event.kind === "part") {
                const duration = parseDuration(event.part?.duration);
                items.push({
                    id: String(event.part?.id || `part-${event.index}`),
                    kind: "part",
                    title: timelinePartLabel(event.part, event.index),
                    duration,
                    known: duration > 0,
                    part: event.part,
                    index: event.index
                });
                return;
            }
            const duration = Number(event.song?.duration) || parseDuration(event.song?.duration);
            items.push({
                id: String(event.song?.id || event.song?.sourceId || `song-${event.index}`),
                kind: "song",
                title: songDisplayTitle(event.song),
                duration,
                known: Boolean(duration),
                song: event.song
            });
        });
        return items;
    }

    const songsAfterPart = new Map();
    let fallbackPartIndex = 0;
    unplacedSongs.forEach((song) => {
        const explicitPartIndex = parts.findIndex((part) =>
            String(part?.id || "") === String(song?.partId || "")
            || (String(song?.partId || "") === "weekend-study" && /-study$/i.test(String(part?.id || "")))
        );
        const occurrence = Number(song?.occurrence);
        const targetIndex = explicitPartIndex >= 0
            ? explicitPartIndex
            : Number.isInteger(occurrence) && occurrence > 0
                ? Math.min(parts.length - 1, occurrence - 1)
                : Math.min(parts.length - 1, fallbackPartIndex++);
        const bucket = songsAfterPart.get(targetIndex) || [];
        bucket.push(song);
        songsAfterPart.set(targetIndex, bucket);
    });

    parts.forEach((part, index) => {
        const duration = parseDuration(part?.duration);
        items.push({
            id: String(part?.id || `part-${index}`),
            kind: "part",
            title: timelinePartLabel(part, index),
            duration,
            known: duration > 0,
            part,
            index
        });
        (songsAfterPart.get(index) || []).forEach((song, songIndex) => items.push({
            id: String(song.id || song.sourceId || `song-${index}-${songIndex}`),
            kind: "song",
            title: songDisplayTitle(song),
            duration: Number(song.duration) || parseDuration(song.duration),
            known: Boolean(Number(song.duration) || parseDuration(song.duration)),
            song
        }));
    });
    if (!parts.length) unplacedSongs.forEach((song, index) => items.push({
        id: String(song.id || song.sourceId || `song-${index}`),
        kind: "song",
        title: songDisplayTitle(song),
        duration: Number(song.duration) || parseDuration(song.duration),
        known: Boolean(Number(song.duration) || parseDuration(song.duration)),
        song
    }));
    return items;
}

function timelineSongMedia(item) {
    const items = typeof availableMedia === "function" ? availableMedia() : [];
    return items.find((candidate) => candidate.id === item.id)
        || items.find((candidate) => item.song?.id && candidate.id === item.song.id)
        || items.find((candidate) => candidate.role === "song"
            && Number(candidate.occurrence) === Number(item.occurrence ?? item.song?.occurrence)
            && String(candidate.title || "").includes(String(item.song?.number || "\u0000")))
        || null;
}

function selectTimelineSongMedia(item) {
    const media = timelineSongMedia(item);
    if (!media) {
        notifyKey("timelineMediaNotFound", "Mídia deste item não encontrada.", "error");
        return null;
    }
    if (typeof mediaElements !== "undefined" && mediaElements.mediaSource
        && [...mediaElements.mediaSource.options].some((option) => option.value === media.id)) {
        mediaElements.mediaSource.value = media.id;
        if (typeof renderMediaSource === "function") renderMediaSource();
    }
    return media;
}

// Double-click on a timeline item: confirmation popup (same dialog
// family as week picking), then the item goes on air — song media,
// part scene, cover, timer or closing comments.
function openTimelineAirConfirm(item) {
    if (pendingConfirmAction || elements.confirmDialog.open) return;
    const run = async () => {
        if (item.kind === "part" && item.part) {
            selectProgramPart(item.part);
            if (!(state?.overlay?.visible && state.overlay.mode === "part"
                && state.overlay.activePartId === item.part.id)) {
                await togglePresentation("part");
            }
        } else if (item.kind === "song") {
            const media = selectTimelineSongMedia(item);
            if (media) await videoAction("play", media);
        } else if (item.id === "pre-meeting-timer") {
            await runTimerStepFlow();
        } else if (item.id === "closing-comments") {
            await startClosingComments();
        } else if (item.id === "opening-comments") {
            await startOpeningComments();
        }
    };
    pendingConfirmAction = () => { restoreConfirmLabels(); void run(); };
    const comments = item.id === "opening-comments" || item.id === "closing-comments";
    elements.confirmTitle.textContent = comments
        ? item.title : uiText("timelineAirConfirmTitle", "Pôr no ar?");
    elements.confirmMessage.textContent = comments
        ? uiTextFormat("timelineCommentsConfirmMessage",
            "Iniciar o timer de “{title}” agora?", { title: item.title })
        : uiTextFormat("timelineAirConfirmMessage",
            "“{title}” vai para o OBS agora.", { title: item.title });
    if (elements.confirmAction) {
        elements.confirmAction.textContent = comments
            ? uiText("timelineCommentsConfirmAction", "Iniciar timer")
            : uiText("timelineAirConfirmAction", "Pôr no ar");
        elements.confirmAction.classList.remove("button-modal-danger");
    }
    if (elements.confirmCancel) {
        elements.confirmCancel.textContent = uiText("cancel", "Cancelar");
    }
    showDialog(elements.confirmDialog);
    elements.confirmDialog.addEventListener("close", () => {
        if (pendingConfirmAction) pendingConfirmAction = null;
        restoreConfirmLabels();
    }, { once: true });
}

function preselectTimelineItem(id) {
    timelinePreselectedId = String(id || "");
    timelineTrackSignature = "";
    renderTimelineTrack();
}

// Next real timeline step after a part (placeholders never count).
function nextTimelineItemAfter(id) {
    const items = timelineItems();
    const index = items.findIndex((item) => item.id === String(id || ""));
    if (index < 0) return null;
    return items.slice(index + 1).find((item) => item.kind !== "placeholder") || null;
}
// Showing a part auto-selects the NEXT step on the timeline (dashed
// pre-selection only: selectedPartId must stay on the part on air, or
// Exibir would flip to Atualizar and hiding would swap instead).
function autoSelectNextAfterPartShown(partId) {
    const next = nextTimelineItemAfter(partId);
    if (next) preselectTimelineItem(next.id);
}
// Hiding a part auto-selects the next step for real: a part becomes
// the selected part; a song/closing comments is pre-selected dashed
// (never select the part beyond them).
function autoSelectNextAfterPartHidden(partId) {
    const next = nextTimelineItemAfter(partId);
    if (!next) return;
    if (next.kind === "part" && next.part) selectProgramPart(next.part);
    else preselectTimelineItem(next.id);
}

// Closing comments unlock only while the Bible study segment (the one
// right before them) is running, or once it is completed — exact
// mirror of the backend gate (timeline::closing_comments_unlocked).
// A skipped study (final song active/completed, expected past
// closing), the study merely prepared/paused, or the closing segment
// itself sitting ready/paused never unlock.
function closingCommentsUnlocked() {
    const timeline = state?.operation?.timeline || {};
    if (timeline.activeItemId === "closing-comments" && timeline.phase === "running") return true;
    const items = timelineItems();
    const closingIndex = items.findIndex((item) => item.id === "closing-comments");
    if (closingIndex <= 0) return false;
    const predecessorId = items[closingIndex - 1].id;
    return (timeline.activeItemId === predecessorId && timeline.phase === "running")
        || (timeline.completedItemIds || []).includes(predecessorId);
}

// Armed automation (pending cover / pending prepare) is visible and
// cancellable; cancelling never touches the running segment.
function renderPendingAutomation() {
    const box = elements.pendingAutomation;
    if (!box) return;
    const tl = state?.operation?.timeline || {};
    const cover = Boolean(String(tl.pendingCoverAt || "").trim());
    const prepareId = String(tl.pendingPartId || "").trim();
    if (!cover && !prepareId) { box.hidden = true; return; }
    const part = (state?.meeting?.program || []).find((item) => item?.id === prepareId);
    elements.pendingAutomationText.textContent = cover
        ? uiText("pendingAutoCover", "A seguir automático: capa")
        : uiTextFormat("pendingAutoPrepare", "A seguir automático: preparar {title}",
            { title: part?.title || prepareId });
    elements.pendingAutomationCancel.dataset.kind = cover ? "cover" : "prepare";
    box.hidden = false;
}

function renderTimelineTrack() {
    renderPendingAutomation();
    const track = elements.timelineTrack;
    if (!track) return;
    const items = timelineItems();
    const selectedId = String(state?.overlay?.selectedPartId || "");
    const timelinePhase = String(state?.operation?.timeline?.phase || "idle");
    // selectedItemId is the pre-meeting default only: outside idle it is
    // stale and must not paint a segment as selected.
    const timelineSelectedId = timelinePhase === "idle"
        ? String(state?.operation?.timeline?.selectedItemId || "") : "";
    const activeId = String(state?.operation?.timeline?.activeItemId || "");
    const expectedId = String(state?.operation?.timeline?.expectedItemId || "");
    if (timelinePreselectedId && (timelinePreselectedId === activeId || timelinePhase === "complete")) timelinePreselectedId = "";
    const signature = JSON.stringify([interfaceLocale(), selectedId, timelineSelectedId, activeId, expectedId, timelinePhase, timerStepSeconds(), timelinePreselectedId,
        Boolean(state?.overlay?.visible), state?.overlay?.mode || "", state?.overlay?.activePartId || "",
        state?.overlay?.video?.url || "", state?.overlay?.video?.sessionId || "",
        timerStepShown,
        (state?.operation?.timeline?.completedItemIds || []).join(","),
        state?.operation?.timeline?.lastCompletedItemId || "", closingCommentsUnlocked(),
        items.map((item) => [item.id, item.kind, item.title, item.duration, item.known, item.sectionKey || item.part?.sectionKey])]);
    if (signature === timelineTrackSignature && track.children.length) {
        track.hidden = !items.some((item) => item.kind === "part" || item.kind === "song");
        return;
    }
    timelineTrackSignature = signature;
    track.replaceChildren();
    const fragment = document.createDocumentFragment();
    items.forEach((item) => {
        const openingFlow = item.kind === "song" && item.defaultSelected === true;
        const timerFlow = item.id === "pre-meeting-timer";
        const closingFlow = item.id === "closing-comments";
        const songFlow = item.kind === "song" && !openingFlow;
        const commentsFlow = item.id === "opening-comments";
        const placeholderFlow = item.kind === "placeholder";
        const interactive = item.kind === "part" || openingFlow || timerFlow
            || closingFlow || songFlow || commentsFlow || placeholderFlow;
        const segment = interactive ? document.createElement("button") : document.createElement("div");
        // A button cannot be a listitem; non-interactive segments are
        // labelled images so their aria-label is actually exposed.
        if (interactive) segment.type = "button";
        else segment.setAttribute("role", "img");
        segment.className = "timeline-segment";
        segment.dataset.section = String(item.sectionKey || item.part?.sectionKey || (item.kind === "song" ? "song" : "neutral"));
        segment.dataset.kind = String(item.kind || "part");
        segment.dataset.durationKnown = String(Boolean(item.known));
        segment.dataset.timelineId = item.id;
        if (item.kind === "part") segment.dataset.partId = item.id;
        segment.style.setProperty("--timeline-weight", String(Math.max(1, item.duration || 1)));
        // One solid (active) + one dashed (pre-selected) at most:
        // operator's single-click pick wins, then expected, then the
        // idle default, then the prepared part. The prepared part is
        // never painted solid alongside the active segment.
        // While a segment is active the dashed pre-selection is only the
        // operator's explicit pick or the expected next step — never the
        // prepared part as well (two colored segments read as a bug).
        const dashedId = timelinePreselectedId
            || expectedId
            || (activeId ? "" : timelineSelectedId)
            || (timelinePhase === "idle" && !activeId
                ? (items.find((candidate) => candidate.defaultSelected)?.id || "") : "")
            || (activeId ? "" : selectedId);
        if (item.id === activeId) {
            segment.setAttribute("aria-current", "step");
            segment.dataset.active = "true";
        }
        else if (item.id === dashedId) {
            segment.dataset.expected = "true";
            segment.dataset.selected = "true";
        }
        segment.title = item.title;
        segment.setAttribute("aria-label", `${item.title}${item.known ? `, ${formatTime(item.duration)}` : ""}${item.id === activeId ? `, ${uiText("timelineOnAir", "no ar")}` : item.id === dashedId ? `, ${uiText("timelinePreselected", "pré-selecionado")}` : ""}`);
        const number = document.createElement("span");
        number.className = "timeline-segment-number";
        number.textContent = item.kind === "part"
            ? String(item.part?.number || item.part?.partNumber || item.index + 1)
            : item.kind === "song" ? "S" : "•";
        const title = document.createElement("span");
        title.className = "timeline-segment-title";
        title.textContent = timelineShortTitle(item);
        const duration = document.createElement("small");
        duration.textContent = item.kind === "placeholder" ? ""
            : item.known ? formatTime(item.duration) : uiText("timelineUnknownDuration", "-");
        segment.append(number, title, duration);
        let singleAction = null;
        if (item.kind === "part") singleAction = () => selectProgramPart(item.part);
        else if (openingFlow) {
            segment.classList.add("is-opening-flow");
            segment.title = uiText("openingSongFlow", "Cântico inicial no OBS + temporizador pré-reunião");
            segment.setAttribute("aria-label",
                `${item.title} — ${uiText("openingSongFlow", "Cântico inicial no OBS + temporizador pré-reunião")}`);
            const hint = document.createElement("span");
            hint.className = "timeline-segment-hint";
            hint.textContent = `▶ ${uiText("openingSongFlowHint", "Exibir cântico + temporizador")}`;
            segment.append(hint);
            singleAction = () => void runOpeningSongFlow();
        }
        else if (timerFlow) {
            segment.classList.add("is-opening-flow");
            segment.title = uiText("timelineTimerFlow", "Mostrar temporizador e iniciar a contagem regressiva");
            const hint = document.createElement("span");
            hint.className = "timeline-segment-hint";
            const shown = (timerStepShown)
                || (state?.overlay?.visible && state.overlay.mode === "timer");
            hint.textContent = shown
                ? `▶ ${uiText("timelineStartTimer", "Iniciar temporizador")}`
                : `▶ ${uiText("timelineShowTimer", "Mostrar temporizador")}`;
            segment.append(hint);
            singleAction = () => void runTimerStepFlow();
        }
        else if (placeholderFlow) {
            segment.classList.add("is-placeholder-flow");
            const hint = document.createElement("span");
            hint.className = "timeline-segment-hint";
            if (item.id === "missing-opening-song") {
                hint.textContent = `⚠ ${uiText("timelineMissingOpeningSongHint", "Escolher cântico inicial")}`;
                singleAction = () => elements.chooseWeekendSong?.click();
            } else {
                hint.textContent = uiText("timelineDisabledStepHint", "Desativado nas configurações");
                singleAction = () => openSettingsDialog("operation");
            }
            segment.append(hint);
        }
        else if (closingFlow) {
            segment.classList.add("is-opening-flow", "is-closing-flow");
            segment.dataset.counting = String(item.id === activeId && timelinePhase === "running");
            segment.title = uiText("timelineClosingManual", "Comentários finais: clique duplo inicia o timer (manual, após o estudo)");
            const hint = document.createElement("span");
            hint.className = "timeline-segment-hint";
            hint.textContent = item.id === activeId && timelinePhase === "running"
                ? `● ${uiText("timelineClosingCounting", "Contando")}`
                : closingCommentsUnlocked()
                    ? `▶ ${uiText("timelineStartClosingComments", "Iniciar comentários finais")}`
                    : uiText("timelineClosingAfterStudy", "Após o estudo bíblico");
            segment.append(hint);
            singleAction = () => preselectTimelineItem(item.id);
        }
        else if (songFlow) {
            segment.title = uiText("timelineSongHint", "Clique seleciona a mídia; clique duplo põe no ar");
            singleAction = () => selectTimelineSongMedia(item);
        }
        else if (commentsFlow) {
            segment.title = uiText("timelineOpeningHint", "Clique seleciona; clique duplo inicia o timer dos comentários iniciais");
            const hint = document.createElement("span");
            hint.className = "timeline-segment-hint";
            hint.textContent = item.id === activeId && timelinePhase === "running"
                ? `● ${uiText("timelineClosingCounting", "Contando")}`
                : `▶ ${uiText("timelineStartOpeningComments", "Iniciar comentários iniciais")}`;
            segment.append(hint);
            singleAction = () => preselectTimelineItem(item.id);
        }
        if (item.id === activeId && !segment.querySelector(".timeline-segment-hint")) {
            const hint = document.createElement("span");
            hint.className = "timeline-segment-hint is-counting";
            // "Em exibição" only when it is really on the overlay:
            // song media playing/shown, part scene, or timer scene.
            // Armed behind the cover (waiting) is just "Preparado".
            const overlay = state?.overlay || {};
            const reallyOnAir = Boolean(overlay.visible && (
                (item.kind === "song" && overlay.mode === "video" && overlay.video?.url)
                || (item.kind === "part" && overlay.mode === "part"
                    && overlay.activePartId === item.id)
                || (item.id === "pre-meeting-timer" && overlay.mode === "timer")));
            hint.textContent = timelinePhase === "running" || timelinePhase === "media"
                ? `● ${uiText("timelineClosingCounting", "Contando")}`
                : reallyOnAir
                    ? `● ${uiText("onAirStatus", "Em exibição")}`
                    : uiText("timelinePrepared", "Preparado");
            if (!reallyOnAir && timelinePhase !== "running" && timelinePhase !== "media") {
                hint.classList.remove("is-counting");
            }
            segment.append(hint);
        } else if (item.id === activeId
            && (timelinePhase === "running" || timelinePhase === "media")) {
            segment.querySelector(".timeline-segment-hint")?.classList.add("is-counting");
        }
        if (interactive && singleAction) {
            // Single click waits out the double-click window: a double
            // click must never fire the single action first (selecting
            // a part, toggling the cover, starting closing comments).
            // Keyboard activation (detail 0) stays immediate.
            let clickTimer = 0;
            segment.addEventListener("click", (event) => {
                if (event.detail === 0) { singleAction(); return; }
                if (event.detail > 1) { window.clearTimeout(clickTimer); return; }
                window.clearTimeout(clickTimer);
                clickTimer = window.setTimeout(singleAction, 280);
            });
            segment.addEventListener("dblclick", (event) => {
                event.preventDefault();
                window.clearTimeout(clickTimer);
                openTimelineAirConfirm(item);
            });
        }
        fragment.append(segment);
    });
    track.append(fragment);
    track.hidden = !items.some((item) => item.kind === "part" || item.kind === "song");
}


function timelineOffsetLabel(seconds) {
    const amount = Math.abs(Number(seconds) || 0);
    if (amount < 1) return "0";
    const rounded = Math.round(amount);
    const value = rounded >= 60 ? formatTimer(rounded) : `${rounded}s`;
    return seconds >= 0 ? `+${value}` : `-${value}`;
}


// Song seek detection for pacing: the counted segment total vs the
// video's own position. A seek (panel/remote/native controls) moves
// currentTime without moving the monotonic anchor, and the server
// re-anchor carry-over kept the pre-seek total. Returns the position
// to rebase to, or null when counting already agrees (<= 2 s, the
// same drift threshold the server uses). Pure for tests.
function songSeekPosition(phase, video, timeline, segmentElapsed) {
    if (phase !== "media" || video?.status !== "playing") return null;
    if (!video.sessionId || video.sessionId !== timeline?.mediaSessionId) return null;
    const position = Number(video.currentTime);
    if (!Number.isFinite(position) || position < 0) return null;
    return Math.abs(position - segmentElapsed) > 2 ? position : null;
}

let studyFinishedNotifiedKey = "";
let pacingBandAnnounced = ""; // "" = baseline not established yet
let pacingBandPending = { band: "", since: 0 };
function announcePacingBand(band) {
    // Screen readers hear band changes (on time / attention / critical),
    // never the per-second offset ticking in #timelinePacing. The first
    // band is a silent baseline, and a new band must hold ~10 s before
    // it speaks, so a boundary flicker never announces back and forth.
    if (!band || band === pacingBandAnnounced) { pacingBandPending.band = ""; return; }
    if (!pacingBandAnnounced) { pacingBandAnnounced = band; return; }
    const now = Date.now();
    if (pacingBandPending.band !== band) {
        pacingBandPending = { band, since: now };
        return;
    }
    if (now - pacingBandPending.since < 10000) return;
    pacingBandPending.band = "";
    pacingBandAnnounced = band;
    const announcer = document.getElementById("pacingLive");
    if (!announcer) return;
    const labels = {
        onTime: uiText("pacingBandOnTime", "Ritmo da reunião: no ritmo"),
        early: uiText("pacingBandEarly", "Ritmo da reunião: adiantado"),
        attention: uiText("pacingBandAttention", "Ritmo da reunião: atenção, atrasando"),
        critical: uiText("pacingBandCritical", "Ritmo da reunião: crítico, bem atrasado"),
        unknown: uiText("pacingBandUnknown", "Ritmo da reunião: indeterminado")
    };
    announcer.textContent = labels[band] || "";
}

function updateTimelinePacing() {
    const settings = operationSettings();
    if (!elements.timelinePacing || !elements.timelineStatus) return;
    if (!settings.timelineEnabled) {
        elements.timelinePacing.className = "operation-status is-unknown";
        const text = uiText("disabled", "Desativada");
        if (elements.timelinePacing.textContent !== text) elements.timelinePacing.textContent = text;
        const status = uiText("timelineDisabled", "A linha do tempo esta desativada nas configuracoes.");
        if (elements.timelineStatus.textContent !== status) elements.timelineStatus.textContent = status;
        elements.timelineReset.disabled = true;
        pacingBandAnnounced = ""; pacingBandPending.band = "";
        return;
    }
    const timeline = state?.operation?.timeline || {};
    const phase = String(timeline.phase || "idle");
    const hasSession = Boolean(String(timeline.sessionId || "").trim()) && phase !== "idle";
    if (!settings.timelineAutomatic) {
        elements.timelinePacing.className = "operation-status is-unknown";
        const text = uiText("timelineAutomaticDisabled", "Ritmo automático desativado");
        if (elements.timelinePacing.textContent !== text) elements.timelinePacing.textContent = text;
        const status = uiText("timelineAutoHint", "O ritmo começa quando o primeiro temporizador é iniciado.");
        if (elements.timelineStatus.textContent !== status) elements.timelineStatus.textContent = status;
        elements.timelineReset.disabled = true;
        pacingBandAnnounced = ""; pacingBandPending.band = "";
        return;
    }
    if (!hasSession) {
        elements.timelinePacing.className = "operation-status";
        const text = uiText("timelineNotStarted", "Nao iniciada");
        if (elements.timelinePacing.textContent !== text) elements.timelinePacing.textContent = text;
        const status = uiText("timelineWaitingForTimer", "Aguardando o primeiro temporizador.");
        if (elements.timelineStatus.textContent !== status) elements.timelineStatus.textContent = status;
        elements.timelineReset.disabled = true;
        pacingBandAnnounced = ""; pacingBandPending.band = "";
        return;
    }
    const items = timelineItems();
    const active = items.find((item) => item.id === String(timeline.activeItemId || ""));
    const expected = items.find((item) => item.id === String(timeline.expectedItemId || ""));
    const baseActual = Math.max(0, Number(timeline.actualCompletedSeconds) || 0);
    const basePlanned = Math.max(0, Number(timeline.completedSeconds) || 0);
    const unknownSegments = Math.max(0, Number(timeline.unknownSegmentCount) || 0);
    let segmentElapsed = Math.max(0, Number(timeline.segmentElapsedSeconds) || 0);
    if (["running", "media"].includes(phase) && timeline.activeStartedAt) {
        // Monotonic anchor: a PC clock step must not jump pacing. The
        // wall-clock difference is read once, when the segment anchor
        // first appears; after that performance.now() drives it.
        const anchorKey = `${timeline.sessionId || ""}|${timeline.activeItemId || ""}`;
        if (!timelineSegmentAnchor || timelineSegmentAnchor.key !== anchorKey) {
            const started = Date.parse(String(timeline.activeStartedAt));
            // Wall clock only on loopback (panel and server share the
            // PC): off loopback a skewed device clock would jump the
            // pacing, so the anchor starts at the frozen server base
            // and counts monotonically from receipt. Sessions from
            // another day never count as "delay".
            const wallElapsed = isLoopbackHost() && Number.isFinite(started)
                && Date.now() - started >= 0 && Date.now() - started < 8 * 3600 * 1000
                ? (Date.now() - started) / 1000 : 0;
            timelineSegmentAnchor = { key: anchorKey, startedAt: timeline.activeStartedAt, base: wallElapsed, segBase: segmentElapsed, at: performance.now() };
        } else if (timelineSegmentAnchor.startedAt !== timeline.activeStartedAt) {
            // Server re-anchored the same segment (song drift correction):
            // carry the counted total over instead of re-reading the wall
            // clock, which may have stepped since the segment began.
            const total = timelineSegmentAnchor.segBase + timelineSegmentAnchor.base
                + Math.max(0, (performance.now() - timelineSegmentAnchor.at) / 1000);
            timelineSegmentAnchor = { key: anchorKey, startedAt: timeline.activeStartedAt, base: Math.max(0, total - segmentElapsed), segBase: segmentElapsed, at: performance.now() };
        }
        segmentElapsed += timelineSegmentAnchor.base + Math.max(0, (performance.now() - timelineSegmentAnchor.at) / 1000);
        const seekPosition = songSeekPosition(phase, state?.overlay?.video, timeline, segmentElapsed);
        if (seekPosition !== null) {
            // Rebase the monotonic anchor on the video position and let
            // the elapsed floor drop too (seeking back is real).
            timelineSegmentAnchor = { key: anchorKey, startedAt: timeline.activeStartedAt,
                base: seekPosition - (Number(timeline.segmentElapsedSeconds) || 0),
                segBase: Number(timeline.segmentElapsedSeconds) || 0, at: performance.now() };
            segmentElapsed = seekPosition;
            timelineElapsedFloor = { key: "", seconds: 0 };
        }
    } else {
        timelineSegmentAnchor = null;
    }
    segmentElapsed = Math.max(0, Math.floor(segmentElapsed));
    // Never let a jumping activeStartedAt make elapsed/pacing alternate backwards.
    const floorKey = `${timeline.sessionId || ""}|${timeline.activeItemId || ""}|${phase}`;
    if (floorKey !== timelineElapsedFloor.key) timelineElapsedFloor = { key: floorKey, seconds: 0 };
    if (["running", "media"].includes(phase)) {
        timelineElapsedFloor.seconds = Math.max(timelineElapsedFloor.seconds, segmentElapsed);
        segmentElapsed = timelineElapsedFloor.seconds;
    }
    const actualCompleted = baseActual + segmentElapsed;
    const plannedCompleted = basePlanned + (active?.known ? Math.min(segmentElapsed, active.duration) : 0);
    const canPace = Boolean(active?.known) || (phase === "ready" && basePlanned > 0);
    // Study counts like every other part: once its planned time ends,
    // every extra second is overrun in pacing (no closing-comments
    // buffer absorbing it).
    const delta = actualCompleted - plannedCompleted;
    const closingItem = items.find((item) => item.id === "closing-comments");
    const closingIndex = closingItem ? items.indexOf(closingItem) : -1;
    const activeIndexForClosing = active ? items.indexOf(active) : -1;
    // Notify once when the study clock finishes.
    if (closingItem && activeIndexForClosing === closingIndex - 1
        && active?.known && segmentElapsed >= active.duration) {
        const key = `${timeline.sessionId || ""}|${active.id}`;
        if (studyFinishedNotifiedKey !== key) {
            studyFinishedNotifiedKey = key;
            notifyKey("timelineStudyFinished",
                "Estudo bíblico concluído — comentários finais disponíveis.");
        }
    }
    if ((active?.id === "opening-comments" || active?.id === "closing-comments")
        && active?.known && segmentElapsed >= active.duration) {
        const key = `${timeline.sessionId || ""}|${active.id}|done`;
        if (studyFinishedNotifiedKey !== key) {
            studyFinishedNotifiedKey = key;
            notifyKey(active.id === "opening-comments"
                ? "timelineOpeningFinished" : "timelineClosingFinished",
                active.id === "opening-comments"
                    ? "Comentários iniciais concluídos." : "Comentários finais concluídos.");
        }
    }
    const tolerance = settings.timelinePacingToleranceSeconds;
    const warning = Math.max(tolerance, settings.timelinePacingWarningSeconds);
    const phaseLabels = {
        running: uiText("timelineRunningStatus", "Em andamento"),
        paused: uiText("timelinePausedStatus", "Pausada"),
        ready: uiText("timelineReadyStatus", "Pronta para o proximo bloco"),
        waiting: uiText("timelineWaitingStatus", "Aguardando preparacao"),
        media: uiText("timelineMediaStatus", "Midia em andamento"),
        complete: uiText("timelineCompleteStatus", "Sequencia concluida")
    };
    elements.timelineReset.disabled = false;
    const unknownPolicyAllowsPacing = settings.timelineUnknownPolicy === "exclude" && unknownSegments === 0;
    const canPaceSafely = canPace && unknownPolicyAllowsPacing;
    const paceClass = !canPaceSafely
        ? "is-unknown"
        : delta > warning
            ? "is-late is-critical"
            : delta > tolerance
                ? "is-attention"
                : delta < -tolerance ? "is-early" : "is-on-time";
    const pacingClass = `operation-status ${paceClass}`;
    if (elements.timelinePacing.className !== pacingClass) elements.timelinePacing.className = pacingClass;
    const pacingText = canPaceSafely
        ? delta > tolerance
            ? uiTextFormat("timelineLate", "Atrasada {offset}", { offset: timelineOffsetLabel(delta) })
            : delta < -tolerance
                ? uiTextFormat("timelineEarly", "Adiantada {offset}", { offset: timelineOffsetLabel(delta) })
                : uiText("timelineOnTime", "No ritmo")
        : uiText("timelineNoDurations", "Ritmo indeterminado");
    if (elements.timelinePacing.textContent !== pacingText) {
        elements.timelinePacing.textContent = pacingText;
    }
    announcePacingBand(!canPaceSafely ? "unknown"
        : delta > warning ? "critical"
        : delta > tolerance ? "attention"
        : delta < -tolerance ? "early" : "onTime");
    const statusText = uiTextFormat("timelineActiveExpected", "{phase} - Atual: {active} - Proximo: {expected}", {
        phase: phaseLabels[phase] || uiText("timelineRunningStatus", "Em andamento"),
        active: active?.title || uiText("timelineActiveLabel", "Nenhum bloco ativo"),
        expected: expected?.title || uiText("timelineExpectedLabel", "Fim da sequencia")
    }) + (active?.id === "pre-meeting-timer"
        // Counting lives here (synced with the timer card); the
        // segment itself only shows the planned duration.
        ? ` · ${timerDisplayText(state?.timer || {})}`
        : active?.known ? ` · ${formatTime(segmentElapsed)}/${formatTime(active.duration)}` : "");
    if (elements.timelineStatus.textContent !== statusText) elements.timelineStatus.textContent = statusText;
    const activeIndex = active ? items.indexOf(active) : -1;
    elements.timelineTrack?.querySelectorAll("[data-timeline-id]").forEach((segment) => {
        const itemIndex = items.findIndex((item) => item.id === String(segment.dataset.timelineId));
        const item = items[itemIndex];
        const progress = itemIndex === activeIndex
            ? (item?.known ? Math.min(100, (segmentElapsed / Math.max(1, item.duration)) * 100) : 0)
            : itemIndex >= 0 && activeIndex >= 0 && itemIndex < activeIndex && item?.known ? 100 : 0;
        const progressValue = String(Math.round(Math.max(0, Math.min(100, progress))) / 100);
        if (segment.style.getPropertyValue("--segment-progress") !== progressValue) {
            segment.style.setProperty("--segment-progress", progressValue);
        }
        const pace = itemIndex === activeIndex ? paceClass.replace("is-", "") : "";
        if (segment.dataset.pace !== pace) segment.dataset.pace = pace;
    });
}

function renderWaveformMarkers() {
    const container = elements.waveformMarkers;
    if (!container) return;
    const settings = operationSettings();
    const markers = state?.overlay?.video?.markers || videoState?.markers;
    const usable = settings.waveformMarkers !== "off" && Array.isArray(markers)
        ? markers.filter((marker) => marker && Number.isFinite(Number(marker.time)) && String(marker.label || "").trim()).slice(0, 32)
        : [];
    const signature = JSON.stringify(usable.map((marker) => [marker.time, marker.label]));
    if (signature === waveformMarkersSignature) { container.hidden = usable.length === 0; return; }
    waveformMarkersSignature = signature;
    container.replaceChildren();
    container.hidden = usable.length === 0;
    usable.forEach((marker) => {
        const item = document.createElement("span");
        item.className = "waveform-marker";
        item.textContent = `${formatTime(Number(marker.time))} · ${String(marker.label).trim()}`;
        container.append(item);
    });
}

function renderMultiview() {
    const settings = operationSettings();
    const panel = elements.multiviewPanel;
    if (!panel) return;
    if (!settings.multiviewEnabled) {
        multiviewOpen = false;
        panel.closest(".operation-grid")?.classList.remove("has-multiview");
        panel.classList.remove("is-closing");
        panel.hidden = true;
        elements.toggleMultiview.disabled = true;
        elements.toggleMultiview.setAttribute("aria-pressed", "false");
        return;
    }
    elements.toggleMultiview.disabled = false;
    elements.toggleMultiview.setAttribute("aria-pressed", String(multiviewOpen));
    panel.closest(".operation-grid")?.classList.toggle("has-multiview", multiviewOpen);
    if (multiviewOpen) panel.hidden = false;
    else if (!panel.classList.contains("is-closing")) panel.hidden = true;

    const part = getSelectedPart();
    const selectedItem = typeof selectedMedia === "function" ? selectedMedia() : null;
    const previewImage = selectedItem?.type === "image" ? selectedItem.url : selectedItem?.poster || part?.study?.imagePath || part?.imagePath || state?.meeting?.publication?.coverPath;
    setOperationImage(elements.multiviewPreviewImage, previewImage, selectedItem?.title || part?.title || "");
    elements.multiviewPreviewTitle.textContent = selectedItem?.title || part?.title || uiText("noMedia", "Nenhuma mídia selecionada");
    elements.multiviewPreviewMeta.textContent = [part?.section, part?.duration, selectedItem?.type === "image" ? uiText("image", "Imagem") : selectedItem ? uiText("video", "Vídeo") : ""].filter(Boolean).join(" · ");

    const active = getOnAirDescriptor(Boolean(state?.overlay?.visible), state?.overlay?.mode || "", getActiveSpeakerIndices());
    const overlayVideo = state?.overlay?.video || {};
    const activePart = getActivePart();
    const activeMode = state?.overlay?.mode || (overlayVideo.mediaType === "image" ? "image" : overlayVideo.mediaType === "video" ? "video" : "cover");
    const mediaMode = activeMode === "video" || activeMode === "image";
    const sameSession = !overlayVideo.sessionId || !videoState?.sessionId || String(videoState.sessionId) === String(overlayVideo.sessionId);
    const activeMedia = mediaMode
        ? (videoState?.url && sameSession ? videoState : overlayVideo)
        : {};
    const programImage = activeMode === "cover"
        ? state?.meeting?.publication?.coverPath
        : activeMode === "part"
            ? activePart?.study?.imagePath || activePart?.imagePath
            : activeMedia.mediaType === "image" ? activeMedia.url : activeMedia.poster;
    const programTitle = activeMedia.title || active.title || "";
    const programMeta = [active.label, active.meta, activeMedia.sessionId ? `sessão ${String(activeMedia.sessionId).slice(0, 6)}` : "", activeMedia.mediaType === "video" ? `${formatTime(activeMedia.currentTime)}/${formatTime(activeMedia.duration)}` : ""].filter(Boolean).join(" · ");
    setOperationImage(elements.multiviewProgramImage, programImage, programTitle);
    elements.multiviewProgramTitle.textContent = active.hasOutput ? programTitle : uiText("nothingOnAir", "Nenhum conteúdo no ar");
    elements.multiviewProgramMeta.textContent = active.hasOutput ? programMeta : uiText("offAir", "Fora do ar");
    elements.multiviewStatus.textContent = active.hasOutput
        ? (activeMedia.url ? uiText("programSynchronized", "Programa sincronizado") : uiText("programOnAir", "Programa"))
        : uiText("nothingOnAir", "Nenhum conteúdo no ar");
    const previewCanTakeMedia = Boolean(selectedItem?.url && selectedItem.available !== false);
    elements.multiviewTake.disabled = !part && !previewCanTakeMedia;
    elements.multiviewTake.textContent = previewCanTakeMedia
        ? uiText("takeMedia", "Levar mídia ao ar")
        : uiText("take", "Levar parte ao ar");
    elements.multiviewTake.dataset.previewKind = previewCanTakeMedia ? "media" : "part";
}

function timelineCollapseStorageKey() {
    const meeting = state?.meeting || {};
    const type = String(meeting.type || meeting.meetingType || state?.settings?.meetingMode || "auto");
    const year = String(meeting.year || "current");
    const week = String(meeting.week || "current");
    const language = String(state?.settings?.sourceLanguage || interfaceLocale() || "default");
    return `panel.timeline.collapsed.v1:${type}:${year}:${week}:${language}`;
}

function setTimelineCollapsed(collapsed, { persist = true, animate = true } = {}) {
    const panel = elements.meetingTimeline;
    const body = elements.timelinePanelBody;
    const toggle = elements.timelineToggle;
    if (!panel || !body || !toggle) return;
    const token = ++timelineCollapseToken;
    const next = Boolean(collapsed);
    panel.dataset.collapsed = String(next);
    toggle.setAttribute("aria-expanded", String(!next));
    const labelKey = next ? "timelineExpand" : "timelineCollapse";
    const label = uiText(labelKey, next ? "Abrir ritmo da reunião" : "Recolher ritmo da reunião");
    toggle.setAttribute("aria-label", label);
    toggle.title = label;
    if (persist) {
        try { window.localStorage.setItem(timelineCollapseStorageKey(), String(next)); } catch (_) { }
    }
    if (!animate) {
        body.hidden = next;
        body.classList.remove("is-closing");
        return;
    }
    if (next) {
        body.classList.add("is-closing");
        const duration = window.PanelMotion?.collapseCard(body) || 0;
        window.setTimeout(() => {
            if (token === timelineCollapseToken && panel.dataset.collapsed === "true") {
                body.hidden = true;
                body.classList.remove("is-closing");
            }
        }, duration || 0);
    }
    else {
        body.hidden = false;
        body.classList.remove("is-closing");
        window.PanelMotion?.expandCard(body, true);
    }
}

function restoreTimelineCollapse() {
    if (!elements.meetingTimeline) return;
    const key = timelineCollapseStorageKey();
    if (elements.meetingTimeline.dataset.timelineKey === key && timelineCollapseInitialized) return;
    elements.meetingTimeline.dataset.timelineKey = key;
    timelineCollapseInitialized = true;
    let collapsed = window.matchMedia?.("(max-width: 760px)").matches === true;
    try {
        const saved = window.localStorage.getItem(key);
        if (saved === "true" || saved === "false") collapsed = saved === "true";
    } catch (_) { }
    setTimelineCollapsed(collapsed, { persist: false, animate: false });
}

function renderOperationUi() {
    if (!elements.operationStrip) return;
    const meeting = state?.meeting;
    elements.operationStrip.hidden = !meeting;
    if (!meeting) return;
    const settings = operationSettings();
    const parts = Array.isArray(meeting.program) ? meeting.program : [];
    elements.smartNextCue.disabled = parts.length < 2;
    const cueIndex = Math.max(0, parts.findIndex((part) => part.id === state.overlay?.selectedPartId));
    const cuePart = parts[cueIndex + 1] || null;
    const cueLabel = cuePart
        ? uiTextFormat("nextCueNamed", "Próxima deixa: {title}", { title: cuePart.title || "" })
        : uiText("nextCueLast", "Última parte do programa");
    elements.smartNextCue.title = parts.length < 2 ? uiText("nextCueUnavailable", "Sem próxima parte") : cueLabel;
    elements.smartNextCue.setAttribute("aria-label", elements.smartNextCue.title);
    elements.meetingTimeline.hidden = !settings.timelineEnabled;
    elements.timelineReset.hidden = !settings.timelineEnabled;
    renderTimelineNextPart(settings.timelineEnabled);
    elements.openPreflight.hidden = !settings.preflightEnabled;
    restoreTimelineCollapse();
    renderTimelineTrack();
    updateTimelinePacing();
    renderMultiview();
    renderWaveformMarkers();
}

async function sendOperationAction(action, extra = {}) {
    const task = enqueuePresentation(async () => {
        const payload = await request("/api/action", { method: "POST", body: JSON.stringify(commandBody({ action, ...extra })) });
        if (!isStateObject(payload?.state) && !payload?.applied) throw new Error(uiText("invalidServerResponse", "O servidor enviou uma resposta inválida. Tente novamente."));
        return renderCommandAck(payload);
    });
    try {
        return await task;
    }
    catch (error) {
        setConnection("error", error.message);
        notify(error, "error");
        return null;
    }
}

async function performNextCue() {
    if (!state?.meeting?.program?.length) return;
    const behavior = state.settings?.nextCueBehavior === "air" ? "air" : "preview";
    const nextState = await sendOperationAction("nextCue");
    if (!nextState) return;
    notifyKey(behavior === "air" ? "nextCueOnAir" : "nextCuePrepared", behavior === "air" ? "Próxima parte no ar" : "Próxima parte preparada");
}

// Opening flow: countdown -> cover -> operator starts the song media
// here; when the song ends the opening comments auto-start (backend).
let openingSongFlowRunning = false;
async function runOpeningSongFlow() {
    if (openingSongFlowRunning) return null;
    openingSongFlowRunning = true;
    try {
        return await runOpeningSongFlowOnce();
    } finally {
        openingSongFlowRunning = false;
    }
}
async function runOpeningSongFlowOnce() {
    const phase = String(state?.operation?.timeline?.phase || "idle");
    const selectedId = phase === "idle"
        ? String(state?.operation?.timeline?.selectedItemId || "") : "";
    const items = typeof availableMedia === "function" ? availableMedia() : [];
    const item = items.find((candidate) => selectedId && candidate.id === selectedId)
        || items.find((candidate) => candidate.role === "song" && Number(candidate.occurrence) === 0)
        || null;
    if (!item?.url) {
        notifyKey("openingSongNotFound", "Cântico inicial não encontrado nesta semana.", "error");
        return null;
    }
    if (typeof mediaElements !== "undefined" && mediaElements.mediaSource
        && [...mediaElements.mediaSource.options].some((option) => option.value === item.id)) {
        mediaElements.mediaSource.value = item.id;
        if (typeof renderMediaSource === "function") renderMediaSource();
    }
    const played = await videoAction("play", item);
    return played || null;
}

// ---- Pre-meeting countdown step + generic next-step flow ----
// Order: Mostrar temporizador -> Iniciar temporizador (agora ou no horário
// previsto) -> Iniciar mídia (cântico) -> capa/comentários -> parte ->
// ... -> comentários finais (manual) -> cântico final. The song alone
// also starts the meeting session (backend set_automatic_media).
let timerStepShown = false;
let scheduledCountdownAt = 0; // epoch ms; 0 = none armed by the modal
let timerStepBusy = false; // reentry lock: double click/interval overlap
let timerStepDay = ""; // day the shown/scheduled state belongs to
function resetTimerStepState() {
    timerStepShown = false;
    scheduledCountdownAt = 0;
    timerStepDay = "";
}
function timerClockMode() {
    return state?.timer?.displayMode === "clock";
}
async function showTimerStep() {
    if (timerStepBusy) return;
    timerStepBusy = true;
    try {
        // Sync the card to the planned countdown (settings/explicit),
        // clearing any stale duration from a previous meeting.
        if (!timerClockMode()
            && Number(state?.timer?.durationSeconds) !== timerStepSeconds()) {
            await timerAction("setDuration", timerStepSeconds());
        }
        if (!(state?.overlay?.visible && state.overlay.mode === "timer")) {
            await togglePresentation("timer");
        }
        timerStepShown = true;
        timerStepDay = new Date().toDateString();
        renderTimelineNextPart(operationSettings().timelineEnabled);
    } finally { timerStepBusy = false; }
}
async function startCountdownNow(remainingSeconds) {
    if (timerStepBusy) return;
    timerStepBusy = true;
    try {
        scheduledCountdownAt = 0; // manual start cancels any schedule
        if (timerClockMode()) {
            // Clock mode never counts: just show it, step is done.
            if (!(state?.overlay?.visible && state.overlay.mode === "timer")) {
                await togglePresentation("timer");
            }
            timerStepShown = true;
            timerStepDay = new Date().toDateString();
            return;
        }
        const seconds = Math.max(1, Math.round(remainingSeconds
            || timerStepSeconds()));
        await timerAction("setDuration", seconds);
        if (!(state?.overlay?.visible && state.overlay.mode === "timer")) {
            await togglePresentation("timer");
        }
        timerStepShown = true;
        timerStepDay = new Date().toDateString();
        await timerAction("start");
    } finally { timerStepBusy = false; }
}
// Meeting start TODAY only: hub picks by today's weekday (never the
// loaded week's type); manual time only fires on a configured meeting
// day (hub/profile days), never every day.
function meetingStartToday() {
    const settings = operationSettings();
    const today = new Date().getDay();
    const mt = lastCalendarData?.meetingTimes;
    const isMeetingDay = mt
        && (Number(mt.midweekDay) === today || Number(mt.weekendDay) === today);
    let time = "";
    if (settings.meetingTimeSource === "manual") {
        if (!isMeetingDay) return null;
        time = settings.meetingTimeManual;
    } else {
        if (!mt || !isMeetingDay) return null;
        time = String((Number(mt.weekendDay) === today
            ? mt.weekendTime : mt.midweekTime) || "").slice(0, 5);
    }
    const match = /^(\d{2}):(\d{2})$/.exec(time);
    if (!match) return null;
    const at = new Date();
    at.setHours(Number(match[1]), Number(match[2]), 0, 0);
    return at;
}
let timerModalSchedule = null; // {at, label} while the choice modal is open
function restoreConfirmLabels() {
    if (elements.confirmAction) {
        elements.confirmAction.textContent = uiText("confirm", "Confirmar");
        elements.confirmAction.classList.add("button-modal-danger");
    }
    if (elements.confirmCancel) {
        elements.confirmCancel.textContent = uiText("cancel", "Cancelar");
    }
}
async function runTimerStepFlow() {
    if (timerStepBusy) return;
    const phase = String(state?.operation?.timeline?.phase || "idle");
    const activeId = String(state?.operation?.timeline?.activeItemId || "");
    if (activeId === "pre-meeting-timer" && phase === "running") return;
    if (timerClockMode()) { await showTimerStep(); return; }
    if (!timerStepShown && !(state?.overlay?.visible && state.overlay.mode === "timer")) {
        await showTimerStep();
        return;
    }
    // Shown, not counting: explicit choice now vs scheduled time.
    const startAt = meetingStartToday();
    if (!startAt || startAt.getTime() <= Date.now()) {
        await startCountdownNow();
        return;
    }
    if (pendingConfirmAction || elements.confirmDialog.open) return;
    const timeLabel = startAt.toLocaleTimeString(interfaceLocale(),
        { hour: "2-digit", minute: "2-digit" });
    timerModalSchedule = { at: startAt.getTime(), label: timeLabel };
    pendingConfirmAction = () => { timerModalSchedule = null; void startCountdownNow(); };
    elements.confirmTitle.textContent = uiText("timelineStartCountdownTitle", "Iniciar temporizador?");
    elements.confirmMessage.textContent = uiTextFormat("timelineStartCountdownMessage",
        "Iniciar agora começa a contagem já. Programar deixa para zerar às {time} (horário da reunião). Fechar não faz nada.",
        { time: timeLabel });
    if (elements.confirmAction) {
        elements.confirmAction.textContent = uiText("timelineStartNow", "Iniciar agora");
        elements.confirmAction.classList.remove("button-modal-danger");
    }
    if (elements.confirmCancel) {
        elements.confirmCancel.textContent = uiTextFormat("timelineScheduleFor",
            "Programar para {time}", { time: timeLabel });
    }
    showDialog(elements.confirmDialog);
    elements.confirmDialog.addEventListener("close", () => {
        // X/Esc/backdrop: only closes, never schedules.
        timerModalSchedule = null;
        pendingConfirmAction = null;
        restoreConfirmLabels();
    }, { once: true });
}
async function startOpeningComments() {
    if (timerStepBusy) return;
    const phase = String(state?.operation?.timeline?.phase || "idle");
    const activeId = String(state?.operation?.timeline?.activeItemId || "");
    if (phase === "complete") {
        notifyKey("timelineOpeningComplete", "Reunião concluída; reinicie a linha do tempo para usar os comentários iniciais.", "error");
        return;
    }
    if (activeId === "opening-comments" && phase === "running") {
        notifyKey("timelineOpeningAlready", "Comentários iniciais já estão contando.");
        return;
    }
    timerStepBusy = true;
    try {
        // Timeline segment counts on its own; never borrow the
        // pre-meeting timer card.
        const armed = await sendOperationAction("timelineOpeningStart");
        if (!armed) return;
        notifyKey("timelineOpeningStarted", "Comentários iniciais contando.");
    } finally { timerStepBusy = false; }
}
async function startClosingComments() {
    if (timerStepBusy) return;
    const phase = String(state?.operation?.timeline?.phase || "idle");
    const activeId = String(state?.operation?.timeline?.activeItemId || "");
    if (phase === "complete") {
        notifyKey("timelineClosingComplete", "Reunião concluída; reinicie a linha do tempo para usar os comentários finais.", "error");
        return;
    }
    if (!closingCommentsUnlocked()) {
        notifyKey("timelineClosingLocked", "Comentários finais só depois do estudo bíblico.", "error");
        return;
    }
    if (activeId === "closing-comments" && phase === "running") {
        notifyKey("timelineClosingAlready", "Comentários finais já estão contando.");
        return;
    }
    timerStepBusy = true;
    try {
        // Manual only: nothing automatic ever starts this segment, but
        // the operator's click works from any phase — the backend
        // books the previous segment and activates closing-comments,
        // so time lands on the right row.
        if (!(activeId === "closing-comments" && phase === "running")) {
            const armed = await sendOperationAction("timelineClosingStart");
            if (!armed) return;
        }
        // Timeline segment counts on its own; never borrow the card.
        notifyKey("timelineClosingStarted", "Comentários finais contando.");
    } finally { timerStepBusy = false; }
}
// Auto mode: show the countdown leadSeconds before it must start so it
// zeroes exactly at the meeting time; cover then follows (auto-cover).
let autoCountdownDoneFor = "";
function checkAutoCountdown() {
    const settings = operationSettings();
    const phase = String(state?.operation?.timeline?.phase || "idle");
    const now = Date.now();
    // Expiry/reset: state from another day, a finished meeting, or a
    // schedule long past never fires late.
    if (timerStepDay && timerStepDay !== new Date().toDateString()) resetTimerStepState();
    if (phase === "complete") resetTimerStepState();
    if (scheduledCountdownAt && phase !== "idle") scheduledCountdownAt = 0;
    if (scheduledCountdownAt && now > scheduledCountdownAt + 120000) {
        scheduledCountdownAt = 0;
    }
    if (timerClockMode()) return;
    if (scheduledCountdownAt && phase === "idle") {
        const startAt = scheduledCountdownAt - timerStepSeconds() * 1000;
        if (now >= startAt) {
            const remaining = Math.max(1, (scheduledCountdownAt - now) / 1000);
            scheduledCountdownAt = 0;
            void startCountdownNow(remaining);
        }
        return;
    }
    if (settings.timelineAutoStartMode !== "auto" || !settings.timelineTimerStepEnabled) return;
    if (phase !== "idle") return;
    const startAt = meetingStartToday();
    if (!startAt) return;
    const key = startAt.toISOString();
    if (autoCountdownDoneFor === key) return;
    const showAt = startAt.getTime()
        - (timerStepSeconds() + settings.timelineAutoStartLeadSeconds) * 1000;
    const countAt = startAt.getTime() - timerStepSeconds() * 1000;
    if (now >= countAt && now < startAt.getTime()) {
        autoCountdownDoneFor = key;
        void startCountdownNow((startAt.getTime() - now) / 1000);
    } else if (now >= showAt && now < countAt && !timerStepShown) {
        void showTimerStep();
    }
}
window.setInterval(checkAutoCountdown, 15000);
// Generic "next step" for the timeline button: works for timer, song,
// comments, parts and closing comments alike.
function nextTimelineStep() {
    // A part scene ON AIR always wins over the next-step offers below:
    // expectedItemId is the FOLLOWING item, so a part before a song
    // offered "Exibir mídia" and the study offered "Avançar para
    // comentários finais" instead of "Ocultar parte" (and after a
    // timeline reset it offered the timer/media). Those offers are
    // for after the part leaves the overlay and starts counting.
    // Selected != on air is "Atualizar", same rule as the scene card.
    if (state?.overlay?.visible && state.overlay.mode === "part") {
        const pending = state.overlay.activePartId
            && state.overlay.selectedPartId !== state.overlay.activePartId;
        return pending
            ? { label: uiText("updateOnAir", "Atualizar"),
                run: () => togglePresentation("part") }
            : { label: uiText("timelineHidePart", "Ocultar parte"),
                run: hidePartAndSelectNext };
    }
    const settings = operationSettings();
    const timeline = state?.operation?.timeline || {};
    const phase = String(timeline.phase || "idle");
    const activeId = String(timeline.activeItemId || "");
    const expectedId = String(timeline.expectedItemId || "");
    const items = timelineItems();
    const hasTimerStep = settings.timelineTimerStepEnabled
        && items.some((item) => item.id === "pre-meeting-timer");
    if (phase === "idle" || phase === "complete") {
        if (hasTimerStep && phase === "idle") {
            const shown = timerStepShown
                || (state?.overlay?.visible && state.overlay.mode === "timer");
            if (shown && timerClockMode()) {
                return { label: uiText("timelineStartMedia", "Iniciar mídia"), advance: true, run: runOpeningSongFlow };
            }
            return shown
                ? { label: uiText("timelineStartTimer", "Iniciar temporizador"), run: runTimerStepFlow }
                : { label: uiText("timelineShowTimer", "Mostrar temporizador"), run: runTimerStepFlow };
        }
        return { label: uiText("timelineStartMedia", "Iniciar mídia"), advance: true, run: runOpeningSongFlow };
    }
    if (activeId === "pre-meeting-timer") {
        return phase === "running"
            ? { label: uiText("timelineStartMedia", "Iniciar mídia"), advance: true, run: runOpeningSongFlow }
            : { label: uiText("timelineStartTimer", "Iniciar temporizador"), run: runTimerStepFlow };
    }
    if (phase === "waiting" && items.find((item) => item.id === activeId)?.kind === "song") {
        // Cover on screen after the countdown: operator starts media.
        return { label: uiText("timelineStartMedia", "Iniciar mídia"), advance: true, run: runOpeningSongFlow };
    }
    if (activeId === "opening-comments" && phase === "waiting") {
        return { label: uiText("timelineStartOpeningComments", "Iniciar comentários iniciais"),
            advance: true, run: startOpeningComments };
    }
    if (activeId === "closing-comments" && phase !== "running" && closingCommentsUnlocked()) {
        return { label: uiText("timelineStartClosingComments", "Iniciar comentários finais"),
            advance: true, run: startClosingComments };
    }
    if (expectedId === "closing-comments" && closingCommentsUnlocked()
        && !(activeId === "closing-comments" && phase === "running")) {
        const activeIndex = items.findIndex((item) => item.id === activeId);
        const closingIndex = items.findIndex((item) => item.id === "closing-comments");
        const fromStudy = activeIndex >= 0 && activeIndex === closingIndex - 1;
        return { label: fromStudy
                ? uiText("timelineAdvanceClosing", "Avançar para comentários finais")
                : uiText("timelineStartClosingComments", "Iniciar comentários finais"),
            advance: true, run: startClosingComments };
    }
    if (items.some((item) => item.id === "missing-opening-song")
        && (phase === "waiting" || activeId === "opening-comments")) {
        return { label: uiText("timelineMissingOpeningSongHint", "Escolher cântico inicial"),
            run: () => elements.chooseWeekendSong?.click() };
    }
    // Next step is a song (mid/final): the button offers its media,
    // not "Mostrar próxima parte".
    const expectedItem = items.find((item) => item.id === expectedId)
        || items.find((item) => item.id === activeId);
    const songOnAir = Boolean(state?.overlay?.visible
        && state.overlay.mode === "video" && state?.overlay?.video?.url);
    if (expectedItem?.kind === "song" && !songOnAir) {
        return { label: uiText("timelineShowMedia", "Exibir mídia"),
            advance: true, advanceTitle: expectedItem.title,
            run: async () => {
                const media = selectTimelineSongMedia(expectedItem);
                if (media) await videoAction("play", media);
            } };
    }
    // Part on air already returned above; here nothing of the part
    // scene is on the overlay.
    const nextPartItem = timelineNextPartItem(items, timeline);
    return { label: uiText("timelineShowNextPart", "Mostrar próxima parte"),
        advance: true, advanceTitle: nextPartItem?.title || "",
        run: showTimelineNextPart };
}

// Passing to the next step asks first (a stray click must not skip a
// part/song/comments); showing/hiding/updating the current step does
// not. Same confirm dialog as the timeline double-click.
function openNextStepConfirm(step) {
    if (pendingConfirmAction || elements.confirmDialog.open) return;
    const stepKey = `${step.label}|${step.advanceTitle || ""}`;
    pendingConfirmAction = () => {
        restoreConfirmLabels();
        const fresh = nextTimelineStep();
        if (!fresh.advance || `${fresh.label}|${fresh.advanceTitle || ""}` !== stepKey) return;
        void fresh.run();
    };
    elements.confirmTitle.textContent =
        uiText("timelineAdvanceConfirmTitle", "Passar para a próxima etapa?");
    elements.confirmMessage.textContent = uiTextFormat("timelineAdvanceConfirmMessage",
        "“{title}” é a próxima etapa da reunião. Passar agora?",
        { title: step.advanceTitle || step.label });
    if (elements.confirmAction) {
        elements.confirmAction.textContent =
            uiText("timelineAdvanceConfirmAction", "Passar agora");
        elements.confirmAction.classList.remove("button-modal-danger");
    }
    if (elements.confirmCancel) {
        elements.confirmCancel.textContent = uiText("cancel", "Cancelar");
    }
    showDialog(elements.confirmDialog);
    elements.confirmDialog.addEventListener("close", () => {
        if (pendingConfirmAction) pendingConfirmAction = null;
        restoreConfirmLabels();
    }, { once: true });
}
function runNextTimelineStep() {
    const step = nextTimelineStep();
    if (step.advance) openNextStepConfirm(step);
    else void step.run();
}

// Hiding the on-air part from the generic button immediately selects
// the next part, so "Mostrar próxima parte" really shows the next one.
// "Mostrar próxima parte" targets the timeline's next part (active
// ready part, expected part, or first part after the active/expected
// segment) — never the stale selected part. After the middle song
// that is the study, not the talk again (which cycled back to the song).
// The part "Mostrar próxima parte" airs: while a segment is
// counting off-overlay (phase running/media) the ACTIVE part is
// the one already happening, so the next is the expected step —
// showing it advances without waiting for the planned time. When
// a part is merely prepared (ready/waiting) it is the active one.
function timelineNextPartItem(items, timeline) {
    const active = items.find((item) => item.id === timeline.activeItemId);
    const expected = items.find((item) => item.id === timeline.expectedItemId);
    const counting = ["running", "media"].includes(String(timeline.phase || ""));
    const ordered = counting ? [expected, active] : [active, expected];
    return ordered.find((item) => item?.kind === "part" && item.part)
        || items.slice(Math.max(items.findIndex((item) => item.id === timeline.activeItemId),
            items.findIndex((item) => item.id === timeline.expectedItemId)) + 1)
            .find((item) => item.kind === "part" && item.part)
        || null;
}

async function showTimelineNextPart() {
    const timeline = state?.operation?.timeline || {};
    const target = timelineNextPartItem(timelineItems(), timeline);
    if (target?.part) selectProgramPart(target.part);
    await togglePresentation("part");
}

async function hidePartAndSelectNext() {
    // sendOutputActionNow auto-selects the next timeline step on hide.
    await sendOutputAction("hide");
}

function toggleMultiviewPanel() {
    const settings = operationSettings();
    if (!settings.multiviewEnabled || !elements.multiviewPanel) return;
    multiviewOpen = !multiviewOpen;
    if (multiviewOpen) {
        elements.multiviewPanel.classList.remove("is-closing");
        elements.multiviewPanel.hidden = false;
        window.PanelMotion?.expandCard(elements.multiviewPanel, true);
    }
    else {
        elements.multiviewPanel.classList.add("is-closing");
        const duration = window.PanelMotion?.collapseCard(elements.multiviewPanel) || 0;
        window.setTimeout(() => {
            if (!multiviewOpen) {
                elements.multiviewPanel.hidden = true;
                elements.multiviewPanel.classList.remove("is-closing");
            }
        }, duration || 0);
    }
    renderMultiview();
}

// Every check/item carries labelKey/detailKey from the server; the PT
// label/detail are only the fallback. Dialog, print sheet and .txt
// export all go through these so EN never leaks PT in one of them.
function preflightEntryLabel(entry) {
    return entry.labelKey
        ? uiText(entry.labelKey, entry.label || uiText("check", "Verificação"))
        : entry.label || entry.title || uiText("check", "Verificação");
}
function preflightEntryDetail(entry) {
    return entry.detailKey
        ? uiTextFormat(entry.detailKey, entry.detail || "", entry.detailParams || {})
        : entry.detail || "";
}
function preflightStatusLabel(status) {
    return status === "ok" ? uiText("checkOk", "Pronto") : status === "warning" ? uiText("checkWarning", "Atenção") : status === "error" ? uiText("checkError", "Corrigir") : uiText("checkUnknown", "Não verificável");
}

function renderPreflightReport(report) {
    if (report) lastPreflightReport = report;
    const list = elements.preflightList;
    if (!list) return;
    list.replaceChildren();
    const checks = Array.isArray(report?.checks) ? report.checks : [];
    const fragment = document.createDocumentFragment();
    checks.forEach((check, index) => {
        const item = document.createElement("article");
        const dot = document.createElement("span");
        dot.className = "preflight-status-dot";
        const copy = document.createElement("div");
        const title = document.createElement("strong");
        title.textContent = preflightEntryLabel(check);
        const detail = document.createElement("p");
        detail.textContent = preflightEntryDetail(check);
        copy.append(title, detail);
        const status = document.createElement("span");
        status.className = "preflight-status-label";
        status.textContent = preflightStatusLabel(check.status);
        item.className = `preflight-item is-${["ok", "warning", "error", "unknown"].includes(check.status) ? check.status : "unknown"}`;
        item.id = `preflight-check-${controlToken(check.id, String(index))}`;
        item.append(dot, copy, status);
        fragment.append(item);
    });
    if (!checks.length) {
        const empty = document.createElement("p");
        empty.className = "control-help ui-empty-state";
        empty.textContent = uiText("preflightUnavailable", "Nenhuma verificação disponível agora.");
        fragment.append(empty);
    }
    list.append(fragment);
    const items = Array.isArray(report?.items) ? report.items : [];
    if (items.length) {
        const heading = document.createElement("h3");
        heading.className = "preflight-items-heading";
        heading.textContent = uiText("readinessByItem", "Prontidão por item");
        list.append(heading);
        items.forEach((entry) => {
            const item = document.createElement("article");
            const dot = document.createElement("span");
            dot.className = "preflight-status-dot";
            const copy = document.createElement("div");
            const title = document.createElement("strong");
            title.textContent = entry.title || uiText("untitled", "Sem título");
            const detail = document.createElement("p");
            detail.textContent = preflightEntryDetail(entry);
            copy.append(title, detail);
            const status = document.createElement("span");
            status.className = "preflight-status-label";
            status.textContent = preflightStatusLabel(entry.status);
            item.className = `preflight-item is-${["ok", "warning", "error", "unknown"].includes(entry.status) ? entry.status : "unknown"}`;
            item.append(dot, copy, status);
            list.append(item);
        });
    }
    elements.preflightCheckedAt.textContent = report?.checkedAt ? uiTextFormat("checkedAt", "Verificado às {time}", { time: formatTimestamp(report.checkedAt) }) : "";
    updatePreflightBadge(report);
}

async function refreshPreflight() {
    if (!elements.preflightList || preflightRequest) return preflightRequest;
    elements.preflightList.setAttribute("aria-busy", "true");
    elements.preflightRefresh.disabled = true;
    preflightRequest = request("/api/preflight")
        .then((report) => renderPreflightReport(report))
        .catch((error) => {
            elements.preflightList.replaceChildren();
            const message = document.createElement("p");
            message.className = "form-feedback";
            message.textContent = friendlyError(error, uiText("preflightFailed", "Não foi possível atualizar o checklist."));
            elements.preflightList.append(message);
        })
        .finally(() => {
            elements.preflightList.setAttribute("aria-busy", "false");
            elements.preflightRefresh.disabled = false;
            preflightRequest = null;
        });
    return preflightRequest;
}

function preflightPendingText(pending) {
    return pending === 1
        ? uiText("preflightPendingOne", "1 item para verificar antes de começar.")
        : uiTextFormat("preflightPendingMany", "{count} itens para verificar antes de começar.", { count: pending });
}

function updatePreflightBadge(report) {
    if (report) lastPreflightReport = report;
    const checks = Array.isArray(report?.checks) ? report.checks : [];
    const items = Array.isArray(report?.items) ? report.items : [];
    const pending = [...checks, ...items]
        .filter((entry) => entry.status === "warning" || entry.status === "error").length;
    preflightPendingCount = pending;
    if (elements.openPreflight) {
        elements.openPreflight.textContent = pending
            ? `${uiText("preflight", "Checklist")} (${pending})`
            : uiText("preflight", "Checklist");
        elements.openPreflight.classList.toggle("has-pending", pending > 0);
    }
    const summary = document.getElementById("preflightSummary");
    if (summary) {
        summary.textContent = !checks.length && !items.length
            ? uiText("preflightUnavailable", "Nenhuma verificação disponível agora.")
            : pending
                ? preflightPendingText(pending)
                : uiText("preflightAllReady", "Tudo pronto para começar.");
    }
    return pending;
}

async function refreshPreflightBadge() {
    if (!elements.openPreflight || !operationSettings().preflightEnabled) return;
    try {
        updatePreflightBadge(await request("/api/preflight"));
    } catch { /* badge is advisory only */ }
}

function openPreflightDialog(source = document.activeElement) {
    if (!operationSettings().preflightEnabled || !elements.preflightDialog) return;
    showDialog(elements.preflightDialog, source);
    refreshPreflight();
}

function setupTouchGestures() {
    const targets = [elements.partPreview, document.getElementById("mediaPreview")].filter(Boolean);
    targets.forEach((target) => {
        const gesture = { pointerId: null, startX: 0, startY: 0, longPress: false, timer: 0 };
        const clear = () => {
            window.clearTimeout(gesture.timer);
            gesture.timer = 0;
            gesture.pointerId = null;
        };
        const isInteractive = (event) => Boolean(event.target.closest("button, input, select, textarea, a, [contenteditable='true']"));
        const onDown = (event) => {
            if (!operationSettings().touchGestures || !["touch", "pen"].includes(event.pointerType) || isInteractive(event)) return;
            gesture.pointerId = event.pointerId;
            gesture.startX = event.clientX;
            gesture.startY = event.clientY;
            gesture.longPress = false;
            gesture.timer = window.setTimeout(() => {
                if (gesture.pointerId !== event.pointerId) return;
                gesture.longPress = true;
                timerAction("adjust", 60);
                target.dataset.gestureFeedback = "long";
                window.setTimeout(() => { if (target.dataset.gestureFeedback === "long") delete target.dataset.gestureFeedback; }, 240);
            }, operationSettings().touchLongPressMs);
        };
        const onUp = (event) => {
            if (gesture.pointerId !== event.pointerId) return;
            window.clearTimeout(gesture.timer);
            const dx = event.clientX - gesture.startX;
            const dy = event.clientY - gesture.startY;
            const threshold = operationSettings().touchSwipeThreshold;
            const horizontal = Math.abs(dx) >= threshold && Math.abs(dx) > Math.abs(dy) * 1.2;
            if (!gesture.longPress && horizontal) {
                event.preventDefault();
                target.dataset.gestureFeedback = dx > 0 ? "right" : "left";
                window.setTimeout(() => delete target.dataset.gestureFeedback, 240);
                if (dx > 0) {
                    if (target === elements.partPreview) togglePresentation("part");
                    else if (typeof playSelectedMedia === "function") playSelectedMedia();
                }
                else sendOutputAction("hide");
            }
            clear();
        };
        const onCancel = () => clear();
        target.addEventListener("pointerdown", onDown);
        target.addEventListener("pointerup", onUp);
        target.addEventListener("pointercancel", onCancel);
        target.addEventListener("lostpointercapture", onCancel);
        touchGestureBindings.push({ target, onDown, onUp, onCancel });
    });
}

function jumpToOnAirPanel() {
    if (!state) return;
    const activeIndices = getActiveSpeakerIndices();
    const mode = state.overlay?.mode;
    const sectionId = activeIndices.length > 0 ? "speakers" : mode === "timer" ? "timer" : mode === "video" ? "media" : mode === "qr" ? "resource" : mode === "part" ? "program" : "presentation";
    locateDockSection(sectionId, "center");
}

function setupOnAirRibbon() {
    const presentation = elements.dockSections?.querySelector('[data-section-id="presentation"]');
    if (!presentation || !("IntersectionObserver" in window)) return;
    presentationObserver = new IntersectionObserver((entries) => {
        const entry = entries[0];
        const nextValue = Boolean(entry?.isIntersecting && entry.intersectionRatio > 0.32);
        if (nextValue === presentationInViewport) return;
        presentationInViewport = nextValue;
        renderActionState();
    }, { threshold: [0, 0.32, 0.8] });
    presentationObserver.observe(presentation);
}

const shortcutActions = {
    cover: ["showCover", "Exibir capa"],
    part: ["showSelectedPart", "Exibir parte selecionada"],
    previousPart: ["previousPart", "Parte anterior"],
    nextPart: ["nextPart", "Próxima parte"],
    timer: ["showTimer", "Exibir relógio"],
    timerPlayPause: ["timerPlayPause", "Play ou pausa do relógio"],
    speaker1: ["toggleSpeaker1", "Alternar LT 1"],
    speaker2: ["toggleSpeaker2", "Alternar LT 2"],
    speaker3: ["toggleSpeaker3", "Alternar LT 3"],
    speaker4: ["toggleSpeaker4", "Alternar LT 4"],
    hide: ["hideAll", "Ocultar tudo"],
    nextCue: ["nextCue", "Próxima deixa"],
    openSearch: ["openSearch", "Abrir busca"],
    timelineReset: ["timelineReset", "Reiniciar linha do tempo"],
    openPreflight: ["openPreflight", "Abrir checklist"],
    toggleMultiview: ["toggleMultiview", "Alternar multiview"],
    mediaPlayPause: ["mediaPlayPauseShortcut", "Reproduzir ou pausar mídia"],
    mediaRewind10: ["mediaRewind10Shortcut", "Voltar 10 segundos"],
    mediaForward15: ["mediaForward15Shortcut", "Avançar 15 segundos"],
    mediaStop: ["mediaStopShortcut", "Parar mídia"],
    mediaTitle: ["mediaTitleShortcut", "Alternar título da imagem"],
    openingSongFlow: ["openingSongFlowShortcut", "Cântico inicial + temporizador"]
};

function shortcutActionText(action) {
    const [key, fallback] = shortcutActions[action] || ["shortcutAction", "ação"];
    return uiText(key, fallback);
}

function normalizedShortcutKey(event) {
    if (["Control", "Alt", "Shift", "Meta"].includes(event.key)) return "";
    const base = event.key === " " ? "Space" : event.key.length === 1 ? event.key.toUpperCase() : event.key;
    const modifiers = [];
    if (event.ctrlKey) modifiers.push("Ctrl");
    if (event.altKey) modifiers.push("Alt");
    // Shift counts even for single characters: Shift+C must not fire
    // the plain "C" shortcut while typing capitals elsewhere.
    if (event.shiftKey) modifiers.push("Shift");
    if (event.metaKey) modifiers.push("Meta");
    return [...modifiers, base].join("+");
}

function shortcutKeyForEvent(event) {
    return normalizedShortcutKey(event).toLowerCase();
}

let settingsPageIndex = 0;
function syncSettingsNavIndicator() {
    const nav = document.querySelector(".settings-nav");
    const active = elements.settingsNavButtons.find((button) => button.classList.contains("is-active"));
    if (!nav || !active || !active.offsetWidth) return;
    nav.classList.toggle("is-horizontal", getComputedStyle(nav).flexDirection.startsWith("row"));
    nav.style.setProperty("--settings-nav-x", `${active.offsetLeft}px`);
    nav.style.setProperty("--settings-nav-y", `${active.offsetTop}px`);
    nav.style.setProperty("--settings-nav-w", `${active.offsetWidth}px`);
    nav.style.setProperty("--settings-nav-h", `${active.offsetHeight}px`);
}
function setSettingsPage(page) {
    const selected = elements.settingsPages.some((panel) => panel.dataset.settingsPanel === page) ? page : "congregation";
    const nextIndex = elements.settingsPages.findIndex((panel) => panel.dataset.settingsPanel === selected);
    const pagesBox = document.querySelector(".settings-pages");
    if (pagesBox) pagesBox.dataset.settingsDirection = nextIndex < settingsPageIndex ? "back" : "forward";
    settingsPageIndex = nextIndex;
    elements.settingsNavButtons.forEach((button) => {
        const active = button.dataset.settingsPage === selected;
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
    });
    elements.settingsPages.forEach((panel) => {
        const active = panel.dataset.settingsPanel === selected;
        panel.hidden = !active;
        panel.classList.toggle("is-active", active);
        if (active) {
            panel.querySelectorAll(".settings-dialog-grid > *, .settings-reset-panel > *, .shortcut-list > *")
                .forEach((row, index) => row.style.setProperty("--settings-row-index", String(index)));
            panel.classList.remove("is-entering");
            void panel.offsetWidth;
            panel.classList.add("is-entering");
            window.setTimeout(() => panel.classList.remove("is-entering"), 700);
        }
    });
    requestAnimationFrame(syncSettingsNavIndicator);
}
// Dependents sit indented under their parent and dim while disabled.
// Values only: no settings key or default changes here.
function syncSettingsDependents() {
    const setDependent = (field, disabled) => {
        if (!field) return;
        field.disabled = disabled;
        const row = field.closest("label");
        row?.classList.add("settings-dependent");
        row?.classList.toggle("is-dependent-disabled", disabled);
    };
    const timelineOff = elements.timelineEnabled?.value !== "true";
    for (const field of [elements.timelineAutomatic, elements.timelineOpeningSeconds,
        elements.openingCommentsSeconds, elements.closingCommentsSeconds,
        elements.timelineAutoPrepare, elements.timelineAutoStartOnHide,
        elements.timelineTimerStepEnabled, elements.timelineAutoStartMode,
        elements.meetingTimeSource, elements.meetingTimeManual,
        elements.timelineAutoStartLeadSeconds,
        elements.timelinePrepareLeadSeconds, elements.timelinePrepareAfterHideSeconds,
        elements.timelineSongCompletePercent, elements.timelineUnknownPolicy,
        elements.timelinePacingToleranceSeconds, elements.timelinePacingWarningSeconds]) {
        setDependent(field, timelineOff);
    }
    const touchOff = elements.touchGestures?.value !== "true";
    setDependent(elements.touchLongPressMs, touchOff);
    setDependent(elements.touchSwipeThreshold, touchOff);
    setDependent(elements.studyMaterialRotationSeconds,
        elements.studyMaterialRotationMode?.value !== "auto");
    setDependent(document.getElementById("wolCatalogRefreshDays"),
        elements.wolCatalogMode?.value === "off");
    elements.qrPartList?.classList.toggle("is-dependent-disabled",
        elements.qrSelectionMode?.value !== "selected");
    document.getElementById("performanceCustom")?.classList.toggle("is-dependent-disabled",
        elements.quickPerformanceMode?.value !== "custom");
    const positions = elements.quickSpeakerPositions;
    if (positions) {
        const show = elements.quickLowerThirdLayout?.value === "manual";
        if (show && positions.hidden) {
            positions.hidden = false;
            window.PanelMotion?.expandCard(positions, true);
        } else if (!show) positions.hidden = true;
    }
}

function markSettingsDraft() {
    settingsDraftDirty = true;
    elements.settingsDraftStatus.textContent = uiText("pendingChanges", "Alterações pendentes");
    elements.settingsDraftStatus.classList.add("is-dirty");
}

function updateSectionSizeFields() {
    if (!settingsDraft) return;
    const columns = Math.max(2, Math.min(6, Number(settingsDraft.settings.gridColumns) || 3));
    for (const field of elements.sectionSizeFields) {
        const sectionId = field.dataset.sectionSize;
        let selected = String(settingsDraft.settings.sectionLayout?.[sectionId] || "1");
        if (selected !== "full") selected = String(Math.max(1, Math.min(columns, Number(selected) || 1)));
        field.replaceChildren();
        for (let span = 1; span <= columns; span += 1) {
            const option = document.createElement("option");
            option.value = String(span);
            option.textContent = `${span} ${uiText(span === 1 ? "division" : "divisions", span === 1 ? "divisão" : "divisões")}`;
            field.append(option);
        }
        const full = document.createElement("option");
        full.value = "full";
        full.textContent = uiText("fullWidth", "Largura inteira");
        field.append(full);
        field.value = selected;
        settingsDraft.settings.sectionLayout[sectionId] = selected;
    }
    for (const field of elements.sectionHeightFields) {
        const sectionId = field.dataset.sectionHeight;
        const selected = /^(?:auto|[1-4])$/.test(String(settingsDraft.settings.sectionHeight?.[sectionId]))
            ? String(settingsDraft.settings.sectionHeight[sectionId])
            : "auto";
        field.replaceChildren();
        const automatic = document.createElement("option");
        automatic.value = "auto";
        automatic.textContent = uiText("automaticContent", "Automática: conteúdo");
        field.append(automatic);
        for (let rows = 1; rows <= 4; rows += 1) {
            const option = document.createElement("option");
            option.value = String(rows);
            option.textContent = rows === 1
                ? uiText("minimumBlock", "1 bloco mínimo")
                : uiTextFormat("minimumBlocks", `${rows} blocos mínimos`, { rows });
            field.append(option);
        }
        field.value = selected;
        settingsDraft.settings.sectionHeight[sectionId] = selected;
    }
}

function syncSettingsDraftForm() {
    if (!settingsDraft) return;
    const settings = settingsDraft.settings;
    elements.quickPerformanceMode.value = settingsDraft.performanceMode;
    elements.quickPanelScale.value = settings.panelScale;
    applyPanelFontScale(settings.panelScale);
    elements.quickOverlayScale.value = settings.overlayScale;
    elements.quickPanelTheme.value = settings.panelTheme;
    elements.quickCacheWeeks.value = String(settings.cacheWeeks);
    elements.quickCacheMaxGb.value = String([2, 4, 8, 16, 32, 64].includes(Number(settings.cacheMaxGb)) ? Number(settings.cacheMaxGb) : 8);
    refreshCacheMeter();
    document.getElementById("circuitSection").value = settings.circuitSection || "";
    syncProfileDateFields(settings);
    document.getElementById("congregationCurrent").textContent = settings.congregation?.name || "";
    elements.videoQuality.value = settings.videoQuality || "720p";
    document.getElementById("updateChannel").value =
        ["dev", "alpha"].includes(settings.updateChannel) ? settings.updateChannel : "stable";
    syncUpdateChannelWarnings(document.getElementById("updateChannel").value);
    elements.outputResolution.value = settings.outputResolution || "auto";
    elements.panelVideoEngine.value = settings.panelVideoEngine || "plyr";
    elements.overlayVideoEngine.value = settings.overlayVideoEngine || "plyr";
    elements.sourceLanguage.value = settings.sourceLanguage || "pt";
    const sourceOptions = settings.sourceOptions || {};
    elements.officialFirst.value = String(sourceOptions.officialFirst !== false);
    elements.allowPlaylist.value = String(sourceOptions.allowPlaylist !== false);
    elements.jwLibraryMode.value = sourceOptions.jwLibraryMode === "fallback" ? "fallback" : "off";
    elements.cacheRevalidateHours.value = String(Math.max(1, Math.min(720, Number(sourceOptions.cacheRevalidateHours) || 72)));
    elements.wolCatalogMode.value = sourceOptions.wolCatalogMode === "off" ? "off" : "suggest";
    elements.wolCatalogRefreshDays.value = String(Math.max(1, Math.min(30, Number(sourceOptions.wolCatalogRefreshDays) || 7)));
    elements.quickAutoCoverDelay.value = String(Math.max(0, Math.min(120, Number(settings.autoCoverDelaySeconds) || 0)));
    elements.coverSourceMidweek.value = (settings.coverSourceMidweek ?? settings.coverSource) === "banner" ? "banner" : "publication";
    elements.coverSourceWeekend.value = (settings.coverSourceWeekend ?? settings.coverSource) === "banner" ? "banner" : "publication";
    if (elements.coverYearTextEnabled) elements.coverYearTextEnabled.value = String(settings.coverYearTextEnabled !== false);
    if (elements.coverDisplayMode) elements.coverDisplayMode.value = ["cover-yeartext", "cover", "yeartext"].includes(settings.coverDisplayMode) ? settings.coverDisplayMode : "cover-yeartext";
    if (elements.coverYearTextDelaySeconds) elements.coverYearTextDelaySeconds.value = String(Math.max(3, Math.min(120, Number(settings.coverYearTextDelaySeconds) || 10)));
    if (elements.coverYearTextManual) elements.coverYearTextManual.value = settings.coverYearTextManual || "";
    const performanceOptions = performanceOptionsFor(settingsDraft.performanceMode, settings);
    if (elements.performanceAnimations) elements.performanceAnimations.value = performanceOptions.animations;
    if (elements.performanceOnlineFonts) elements.performanceOnlineFonts.value = String(performanceOptions.onlineFonts);
    if (elements.performanceFastUpdates) elements.performanceFastUpdates.value = String(performanceOptions.fastUpdates);
    if (elements.qrPanelEnabled) elements.qrPanelEnabled.value = String(qrCardVisible(settings));
    elements.qrSelectionMode.value = settings.qrSelectionMode === "selected" ? "selected" : "all";
    elements.qrDisplayMode.value = settings.qrDisplayMode === "simple" ? "simple" : "detailed";
    elements.qrInPartEnabled.value = String(settings.qrInPartEnabled !== false);
    elements.studyMaterialRotationMode.value = settings.studyMaterialRotationMode === "auto" ? "auto" : "manual";
    elements.studyMaterialRotationSeconds.value = String(Math.max(2, Math.min(120, Number(settings.studyMaterialRotationSeconds) || 5)));
    elements.sectionVisibilityFields.forEach((field) => {
        field.value = String(field.dataset.sectionVisibility === "resource" ? qrCardVisible(settings) : settings.sectionVisibility?.[field.dataset.sectionVisibility] !== false);
    });
    elements.gridColumns.value = String(settings.gridColumns || 3);
    elements.liveIndicatorStyle.value = settings.liveIndicatorStyle || "vivo";
    elements.liveIndicatorPosition.value = settings.liveIndicatorPosition || "top-right";
    elements.quickSpeakerSlotCount.value = String(Number(settings.speakerSlotCount) === 4 ? 4 : 2);
    elements.quickLowerThirdLayout.value = settings.lowerThirdLayout === "manual" ? "manual" : "split";
    elements.quickLowerThirdLongName.value = settings.lowerThirdLongName === "grow" ? "grow" : "shrink";
    if (elements.quickLowerThirdTwoLayout) elements.quickLowerThirdTwoLayout.value = settings.lowerThirdTwoLayout === "grid" ? "grid" : "content";
    elements.quickSpeakerPositionFields.forEach((field, index) => { field.value = settings.speakerPositions?.[index] || "center"; });
    elements.nextCueBehavior.value = settings.nextCueBehavior === "air" ? "air" : "preview";
    elements.timelineEnabled.value = String(settings.timelineEnabled !== false);
    elements.timelineAutomatic.value = String(settings.timelineAutomatic !== false);
    elements.timelineOpeningSeconds.value = String(Math.max(30, Math.min(3600, Number(settings.timelineOpeningSeconds) || 300)));
    if (elements.openingCommentsSeconds) elements.openingCommentsSeconds.value = String(Math.max(0, Math.min(900, Number(settings.openingCommentsSeconds) || 0)));
    if (elements.closingCommentsSeconds) elements.closingCommentsSeconds.value = String(Math.max(0, Math.min(900, settings.closingCommentsSeconds === undefined ? 180 : Number(settings.closingCommentsSeconds) || 0)));
    elements.timelineAutoPrepare.value = String(settings.timelineAutoPrepare !== false);
    if (elements.timelineTimerStepEnabled) elements.timelineTimerStepEnabled.value = String(settings.timelineTimerStepEnabled !== false);
    if (elements.timelineAutoStartMode) elements.timelineAutoStartMode.value = settings.timelineAutoStartMode === "auto" ? "true" : "false";
    if (elements.meetingTimeSource) elements.meetingTimeSource.value = settings.meetingTimeSource === "manual" ? "manual" : "hub";
    { const row = document.querySelector("#meetingTimeManualRow"); if (row) row.hidden = elements.meetingTimeSource?.value !== "manual"; }
    if (elements.meetingTimeManual) elements.meetingTimeManual.value = /^\d{2}:\d{2}$/.test(String(settings.meetingTimeManual || "")) ? settings.meetingTimeManual : "";
    if (elements.timelineAutoStartLeadSeconds) elements.timelineAutoStartLeadSeconds.value = String(Math.max(0, Math.min(3600, settings.timelineAutoStartLeadSeconds === undefined ? 60 : Number(settings.timelineAutoStartLeadSeconds) || 0)));
    elements.timelineAutoStartOnHide.value = String(settings.timelineAutoStartOnHide !== false);
    elements.mediaDownloadEnabled.value = String(settings.mediaDownloadEnabled !== false);
    elements.timelineSongCompletePercent.value = String(Math.max(50, Math.min(100, Number(settings.timelineSongCompletePercent) || 90)));
    elements.timelinePrepareLeadSeconds.value = String(Math.max(0, Math.min(300, Number(settings.timelinePrepareLeadSeconds) || 15)));
    elements.timelinePrepareAfterHideSeconds.value = String(Math.max(0, Math.min(3600, Number(settings.timelinePrepareAfterHideSeconds) || 300)));
    elements.timelineUnknownPolicy.value = settings.timelineUnknownPolicy === "indeterminate" ? "indeterminate" : "exclude";
    elements.timelinePacingToleranceSeconds.value = String(Math.max(5, Math.min(300, Number(settings.timelinePacingToleranceSeconds) || 30)));
    elements.timelinePacingWarningSeconds.value = String(Math.max(Number(settings.timelinePacingToleranceSeconds) || 30, Math.min(1800, Number(settings.timelinePacingWarningSeconds) || 120)));
    elements.multiviewEnabled.value = String(settings.multiviewEnabled !== false);
    elements.preflightEnabled.value = String(settings.preflightEnabled !== false);
    if (elements.keepAwakeEnabled) elements.keepAwakeEnabled.value = String(settings.keepAwakeEnabled !== false);
    elements.touchGestures.value = String(settings.touchGestures === true);
    elements.touchLongPressMs.value = String(Math.max(500, Math.min(3000, Number(settings.touchLongPressMs) || 1000)));
    elements.touchSwipeThreshold.value = String(Math.max(48, Math.min(180, Number(settings.touchSwipeThreshold) || 72)));
    elements.waveformMarkersSetting.value = settings.waveformMarkers === "off" ? "off" : "auto";
    elements.quickSpeakerPositions.hidden = elements.quickLowerThirdLayout.value !== "manual";
    updateSectionSizeFields();
    renderQrPartSettings();
    renderPartVisualSettings();
    shortcutSignature = "";
    renderShortcutRows(settings.shortcuts || []);
    const profileName = document.getElementById("settingsProfileName");
    if (profileName) profileName.textContent = activeProfileOf(state)?.name || settings.congregation?.name || "—";
    syncSettingsDependents();
}

async function loadSourceLanguages() {
    const fallback = window.PanelI18n?.baseLanguages?.() || [
        { code: "pt", name: "Português (Brasil)" },
        { code: "en", name: "English" }
    ];
    const selected = state?.settings?.sourceLanguage || "pt";
    const renderOptions = (languages) => {
        const normalized = languages
            .filter((language) => language?.code)
            .map((language) => ({ ...language, code: String(language.code).toLowerCase(), name: language.name || language.displayName || language.code }));
        if (!normalized.length) return;
        const previous = elements.sourceLanguage.value;
        sourceLanguages = normalized;
        elements.sourceLanguage.replaceChildren(...normalized.map((language) => {
            const option = new Option(language.name, language.code);
            option.dataset.interfaceLocale = language.interfaceLocale || language.locale || "";
            return option;
        }));
        const preferred = normalized.some((language) => language.code === selected) ? selected : previous;
        elements.sourceLanguage.value = normalized.some((language) => language.code === preferred) ? preferred : normalized[0].code;
    };
    try {
        const payload = await request("/api/languages");
        const help = document.getElementById("sourceLanguageHelp");
        if (help) {
            help.textContent = payload.hubLanguageCheck?.status === "mismatch"
                ? uiText("hubLanguageMismatch", "Aviso: este idioma não apareceu na lista oficial do site. A reunião não é bloqueada; confira o idioma do conteúdo.")
                : uiText("sourceLanguageHelp", "Altera a fonte usada na próxima atualização da semana.");
        }
        const remote = Array.isArray(payload.languages) ? payload.languages : [];
        renderOptions(remote.length ? remote : (sourceLanguages.length ? sourceLanguages : fallback));
    } catch {
        // A legacy server may not expose /api/languages. Never erase a valid
        // list because a transient request failed.
        renderOptions(sourceLanguages.length ? sourceLanguages : fallback);
    }
}

function openSettingsDialog(page = "congregation") {
    // Already open (or a draft survived, e.g. palette over the dialog):
    // keep the draft exactly as-is, only switch page. Recreating it
    // here silently discarded unsaved changes.
    if (settingsDraft && elements.settingsDialog.open) {
        setSettingsPage(page);
        return;
    }
    if (settingsDraft) {
        setSettingsPage(page);
        showDialog(elements.settingsDialog);
        return;
    }
    const defaults = defaultPanelSettings();
    const draftSettings = { ...defaults, ...cloneValue(state?.settings || {}), performanceOptions: { ...defaults.performanceOptions, ...cloneValue(state?.settings?.performanceOptions || {}) }, sourceOptions: { ...defaults.sourceOptions, ...cloneValue(state?.settings?.sourceOptions || {}) }, sectionLayout: { ...defaults.sectionLayout, ...cloneValue(state?.settings?.sectionLayout || {}) }, sectionHeight: { ...defaults.sectionHeight, ...cloneValue(state?.settings?.sectionHeight || {}) } };
    settingsDraft = {
        settings: draftSettings,
        // Snapshot at open: Apply diffs draft x base, never draft x
        // live — a concurrent change (theme, LAN, another tab) made
        // while the dialog is open is not "reverted" by stale fields.
        baseSettings: cloneValue(draftSettings),
        performanceMode: normalizePerformance(state?.overlay?.performanceMode),
        basePerformanceMode: normalizePerformance(state?.overlay?.performanceMode)
    };
    settingsDraftDirty = false;
    elements.settingsDraftStatus.textContent = uiText("noPendingChanges", "Nenhuma alteração pendente");
    elements.settingsDraftStatus.classList.remove("is-dirty");
    syncSettingsDraftForm();
    setSettingsPage(page);
    showDialog(elements.settingsDialog);
    requestAnimationFrame(syncSettingsNavIndicator);
    refreshJwLibraryStatus();
    refreshWolCatalogStatus();
}

async function refreshJwLibraryStatus() {
    try {
        const result = await request("/api/sources/status");
        const local = result.jwLibrary || {};
        const jwLibraryOff = (settingsDraft?.settings?.sourceOptions?.jwLibraryMode ?? "off") === "off";
        // The local JW Library is optional: when it is switched off, its absence is not a problem.
        const localMessage = !local.available && jwLibraryOff
            ? uiText("jwLibraryOptionalOff", "JW Library não é usada (desativada). O painel usa as fontes oficiais online.")
            : localizeSourceDiagnostic(local.message || uiText("jwLibraryNotFound", "JW Library não foi encontrada neste computador."));
        const problems = (result.diagnostics || []).filter((item) => item && item.severity !== "info");
        const diagnostic = problems.at(-1)?.message;
        elements.jwLibraryStatus.textContent = [localMessage, localizeSourceDiagnostic(diagnostic)].filter(Boolean).join(" ");
    } catch {
        elements.jwLibraryStatus.textContent = uiText("jwLibraryCheckFailed", "Não foi possível verificar o cache local agora.");
    }
}

async function refreshWolCatalogStatus() {
    try {
        const result = await request("/api/catalog/status");
        if (result.refreshing) {
            elements.wolCatalogStatus.textContent = uiText("wolCatalogStatusRefreshing", "Atualizando o catálogo WOL em segundo plano...");
        } else if (!result.available) {
            elements.wolCatalogStatus.textContent = uiText("wolCatalogStatusMissing", "O catálogo WOL ainda não foi atualizado.");
        } else if (result.lastError) {
            elements.wolCatalogStatus.textContent = uiTextFormat("wolCatalogStatusError", "Catálogo disponível com aviso: {message}", { message: result.lastError });
        } else {
            elements.wolCatalogStatus.textContent = uiTextFormat("wolCatalogStatusReady", "Catálogo WOL: {count} publicações, atualizado em {date}.", { count: Number(result.publicationCount) || 0, date: formatTimestamp(result.lastSuccess, "-") });
        }
        elements.refreshWolCatalog.disabled = result.refreshing || (settingsDraft?.settings?.sourceOptions?.wolCatalogMode === "off");
    } catch {
        elements.wolCatalogStatus.textContent = uiText("wolCatalogStatusCheckFailed", "Não foi possível verificar o catálogo WOL agora.");
    }
}

async function refreshWolCatalog() {
    elements.refreshWolCatalog.disabled = true;
    try {
        await request("/api/catalog/refresh", { method: "POST", body: "{}" });
        await refreshWolCatalogStatus();
        window.setTimeout(refreshWolCatalogStatus, 1200);
    } catch (error) {
        notify(error, "error");
    }
}

// After restore/undo the open draft is stale: rebuild it from the
// restored state instead of letting Aplicar overwrite the restore.
function resyncSettingsDraft(nextState) {
    if (!settingsDraft || !elements.settingsDialog.open) return;
    const defaults = defaultPanelSettings();
    const draftSettings = { ...defaults, ...cloneValue(nextState?.settings || {}),
            performanceOptions: { ...defaults.performanceOptions, ...cloneValue(nextState?.settings?.performanceOptions || {}) },
            sourceOptions: { ...defaults.sourceOptions, ...cloneValue(nextState?.settings?.sourceOptions || {}) },
            sectionLayout: { ...defaults.sectionLayout, ...cloneValue(nextState?.settings?.sectionLayout || {}) },
            sectionHeight: { ...defaults.sectionHeight, ...cloneValue(nextState?.settings?.sectionHeight || {}) } };
    settingsDraft = {
        settings: draftSettings,
        baseSettings: cloneValue(draftSettings),
        performanceMode: normalizePerformance(nextState?.overlay?.performanceMode),
        basePerformanceMode: normalizePerformance(nextState?.overlay?.performanceMode)
    };
    settingsDraftDirty = false;
    elements.settingsDraftStatus.textContent = uiText("noPendingChanges", "Nenhuma alteração pendente");
    elements.settingsDraftStatus.classList.remove("is-dirty");
    shortcutSignature = "";
    syncSettingsDraftForm();
    notifyKey("draftResynced", "Configurações restauradas; o rascunho foi atualizado com os valores restaurados.");
}

function discardSettingsDialog() {
    settingsDraft = null;
    settingsDraftDirty = false;
    // Font-size preview ends with the draft: back to the saved value.
    applyPanelFontScale(state?.settings?.panelScale, { persist: true });
    closeDialog(elements.settingsDialog);
}

async function applySettingsDialog(event) {
    event.preventDefault();
    if (!settingsDraft || !settingsDraftDirty) {
        discardSettingsDialog();
        return;
    }
    elements.finishSettings.disabled = true;
    elements.finishSettings.textContent = uiText("applying", "Aplicando...");
    const loading = showLoading("Aplicando configurações", "Organizando o painel e salvando suas preferências.");
    let completed = false;
    try {
        // Send only what the operator changed vs the base snapshot
        // taken when the dialog opened. Diffing vs live settings
        // would "change back" every concurrent edit (theme toggle,
        // LAN switch on /app, another tab) the draft never touched.
        const base = settingsDraft.baseSettings || {};
        const diff = {};
        for (const [key, value] of Object.entries(settingsDraft.settings)) {
            if (JSON.stringify(value) !== JSON.stringify(base[key])) diff[key] = value;
        }
        const body = { settings: diff };
        if (settingsDraft.performanceMode !== settingsDraft.basePerformanceMode) {
            body.performanceMode = settingsDraft.performanceMode;
        }
        const settingsPayload = await request("/api/settings", {
            method: "POST",
            body: JSON.stringify(body)
        });
        const nextState = requireStatePayload(settingsPayload);
        settingsDraft = null;
        settingsDraftDirty = false;
        renderState(nextState);
        if (nextState.overlay?.visible && nextState.overlay.mode === "qr") await toggleResourceContent();
        closeDialog(elements.settingsDialog);
        notifyKey("settingsApplied", "Configurações aplicadas");
        completed = true;
    }
    catch (error) {
        notify(error, "error");
        showLoadingError(loading, error);
    }
    finally {
        if (completed) hideLoading(loading);
        elements.finishSettings.disabled = false;
        elements.finishSettings.textContent = uiText("apply", "Aplicar");
    }
}

function updateShortcut(id, patch) {
    if (!settingsDraft) return;
    settingsDraft.settings.shortcuts = (settingsDraft.settings.shortcuts || []).map((shortcut) => shortcut.id === id ? { ...shortcut, ...patch } : shortcut);
    markSettingsDraft();
    shortcutSignature = "";
    renderShortcutRows(settingsDraft.settings.shortcuts);
}

function renderShortcutRows(shortcuts = []) {
    const normalized = Array.isArray(shortcuts) ? shortcuts : [];
    // Media rows always listed: hiding them until a video played made
    // them impossible to configure ahead of the meeting.
    const visible = normalized.filter((shortcut) => shortcut.action !== "timelineStart");
    const signature = JSON.stringify({ shortcuts: visible });
    if (signature === shortcutSignature) return;
    shortcutSignature = signature;
    elements.shortcutList.replaceChildren();
    visible.forEach((shortcut) => {
        const row = document.createElement("div");
        row.className = "shortcut-row";
        row.dataset.shortcutId = shortcut.id;
        const action = document.createElement("select");
        action.id = `shortcut-action-${controlToken(shortcut.id)}`;
        action.name = "shortcutAction";
        action.setAttribute("aria-label", uiText("shortcutAction", "Ação do atalho"));
        Object.entries(shortcutActions).forEach(([value]) => {
            const option = document.createElement("option");
            option.value = value;
            option.textContent = shortcutActionText(value);
            option.selected = value === shortcut.action;
            action.append(option);
        });
        const key = document.createElement("input");
        key.className = "shortcut-key";
        key.type = "text";
        key.id = `shortcut-key-${controlToken(shortcut.id)}`;
        key.name = "shortcutKey";
        key.readOnly = true;
        key.value = shortcut.key || "";
        key.placeholder = uiText("pressKey", "Pressione uma tecla");
        key.setAttribute("aria-label", uiTextFormat("shortcutKey", `Tecla para ${shortcutActionText(shortcut.action)}`, { action: shortcutActionText(shortcut.action) }));
        const remove = document.createElement("button");
        remove.type = "button";
        remove.className = "shortcut-remove";
        remove.innerHTML = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="m4 4 8 8M12 4l-8 8"/></svg>';
        remove.setAttribute("aria-label", uiText("removeShortcut", "Remover atalho"));
        action.addEventListener("change", () => updateShortcut(shortcut.id, { action: action.value }));
        key.addEventListener("keydown", (event) => {
            event.preventDefault();
            event.stopPropagation();
            const nextKey = ["Backspace", "Delete"].includes(event.key) ? "" : normalizedShortcutKey(event);
            // Reserved browser/system keys can never work as shortcuts;
            // refuse at capture instead of saving a dead binding.
            const reserved = ["Tab", "F5", "Escape"].includes(event.key)
                || (event.ctrlKey && ["w", "t", "n"].includes(event.key.toLowerCase()));
            if (reserved && nextKey) {
                notifyKey("reservedKey", `A tecla ${nextKey} é reservada do navegador/sistema e não pode ser atalho. Escolha outra.`, "error", { key: nextKey });
                return;
            }
            if (!nextKey && !["Backspace", "Delete"].includes(event.key)) return;
            const duplicate = (settingsDraft?.settings?.shortcuts || []).find((item) => item.id !== shortcut.id && String(item.key).toLowerCase() === nextKey.toLowerCase() && nextKey);
            if (duplicate) {
                notifyKey("keyInUse", `A tecla ${nextKey} já está em uso.`, "error", { key: nextKey });
                return;
            }
            key.value = nextKey;
            updateShortcut(shortcut.id, { key: nextKey });
        });
        remove.addEventListener("click", () => {
            if (!settingsDraft) return;
            settingsDraft.settings.shortcuts = settingsDraft.settings.shortcuts.filter((item) => item.id !== shortcut.id);
            markSettingsDraft();
            shortcutSignature = "";
            renderShortcutRows(settingsDraft.settings.shortcuts);
        });
        row.append(action, key, remove);
        elements.shortcutList.append(row);
    });
}

function runShortcut(action) {
    if (action === "cover" || action === "part" || action === "timer") return togglePresentation(action);
    if (action === "previousPart") return movePart(-1);
    if (action === "nextPart") return movePart(1);
    if (action === "hide") return sendOutputAction("hide");
    if (action === "timerPlayPause") return timerAction("playPause");
    if (action === "nextCue") return performNextCue();
    if (action === "openingSongFlow") return runOpeningSongFlow();
    if (action === "openSearch") return openCommandPalette();
    if (action === "timelineStart") return sendOperationAction("timelineStart");
    if (action === "timelineReset") return sendOperationAction("timelineReset");
    if (action === "openPreflight") return openPreflightDialog();
    if (action === "toggleMultiview") return toggleMultiviewPanel();
    // Imagem no ar não tem pausa nem posição: só vídeo.
    if (action === "mediaPlayPause") {
        if (videoState.mediaType === "image") return;
        return videoAction(videoState.playing ? "pause" : "resume");
    }
    if (action === "mediaRewind10") return seekRelative(-10);
    if (action === "mediaForward15") return seekRelative(15);
    if (action === "mediaStop") return videoAction("stop");
    if (action === "mediaTitle" && typeof setActiveImageTitle === "function") {
        const item = typeof selectedMedia === "function" ? selectedMedia() : null;
        if (item?.type === "image" && typeof isActiveImage === "function" && isActiveImage(item)) return setActiveImageTitle(state?.overlay?.video?.showTitle !== true, item);
    }
    const speakerMatch = /^speaker([1-4])$/.exec(action);
    if (speakerMatch) return toggleSpeaker(Number(speakerMatch[1]) - 1);
}

function captureDockPositions(sections) {
    return {
        rects: new Map(sections.map((section) => [section.dataset.sectionId, section.getBoundingClientRect()]))
    };
}

function animateDockChange(before, sections, options = {}) {
    const previousRects = before?.rects || before;
    for (const section of sections) {
        const previous = previousRects?.get(section.dataset.sectionId);
        const next = section.getBoundingClientRect();
        if (!previous || (!next.width && !next.height)) continue;
        const dx = previous.left - next.left;
        const dy = previous.top - next.top;
        const scaleX = next.width ? previous.width / next.width : 1;
        const scaleY = next.height ? previous.height / next.height : 1;
        if (Math.abs(dx) < 1 && Math.abs(dy) < 1 && Math.abs(scaleX - 1) < 0.01 && Math.abs(scaleY - 1) < 0.01) continue;
        window.PanelMotion?.layoutShift?.(section, {
            x: dx,
            y: dy,
            scaleX,
            scaleY
        }, {
            duration: options.duration || 0.24,
            scale: options.scale !== false
        });
    }
}

function measureSectionContentHeight(section) {
    // Layout offsets only: getBoundingClientRect/scrollHeight include the
    // FLIP scale and the stretched grid area, so whitespace was measured as
    // content and cards grew on every resize cycle.
    const style = getComputedStyle(section);
    const paddingBottom = Number.parseFloat(style.paddingBottom) || 0;
    const paddingTop = Number.parseFloat(style.paddingTop) || 0;
    let contentBottom = paddingTop;
    for (const child of section.children) {
        if (child.classList.contains("section-resize-handle")) continue;
        const childStyle = getComputedStyle(child);
        if (childStyle.position === "absolute" || childStyle.position === "fixed") continue;
        if (childStyle.display === "none") continue;
        const marginBottom = Number.parseFloat(childStyle.marginBottom) || 0;
        // A sticky child's offsetTop is its stuck position, not its place
        // in flow: the Exibir bar measured near the card top, so the span
        // came up one bar-height short and the bar spilled over the next
        // card. Its natural top is right after the previous content.
        const marginTop = Number.parseFloat(childStyle.marginTop) || 0;
        const naturalTop = childStyle.position === "sticky"
            ? contentBottom + (Number.isFinite(marginTop) ? marginTop : 0)
            : child.offsetTop;
        contentBottom = Math.max(contentBottom,
            naturalTop + Math.max(child.offsetHeight, child.scrollHeight || 0) + marginBottom);
    }
    return Math.ceil(contentBottom + paddingBottom);
}

function applyDockRowSpan(section, span) {
    const safeSpan = Math.max(1, Math.ceil(Number(span) || 1));
    section.dataset.heightRows = String(safeSpan);
    section.style.setProperty("--section-height-rows", String(safeSpan));
    section.style.gridRowEnd = `span ${safeSpan}`;
}

function equalizeDockRows(sections) {
    // Cards that begin on the same visual row share its tallest grid area.
    // A few bounded passes are enough when dense placement moves a later row.
    for (let pass = 0; pass < 3; pass += 1) {
        const rows = new Map();
        sections.forEach((section) => {
            const top = Math.round(section.offsetTop);
            const row = rows.get(top) || [];
            row.push(section);
            rows.set(top, row);
        });
        let changed = false;
        for (const row of rows.values()) {
            if (row.length < 2) continue;
            const tallest = Math.max(...row.map(section => Number(section.dataset.heightRows) || 1));
            row.forEach((section) => {
                if ((Number(section.dataset.heightRows) || 1) === tallest) return;
                applyDockRowSpan(section, tallest);
                changed = true;
            });
        }
        if (!changed) break;
        void elements.dockSections.offsetHeight;
    }
}

function layoutDockMasonry(before = null) {
    window.cancelAnimationFrame(dockLayoutFrame);
    dockLayoutFrame = window.requestAnimationFrame(() => {
        if (reorderState?.active) return;
        const sections = [...elements.dockSections.querySelectorAll(":scope > .dock-section:not([hidden])")];
        if (window.matchMedia("(max-width: 760px)").matches) {
            sections.forEach((section) => {
                section.style.gridRowEnd = "";
                section.style.minHeight = "";
                section.style.height = "";
                section.style.removeProperty("--section-height-rows");
                delete section.dataset.heightRows;
            });
            if (before) animateDockChange(before, sections);
            syncSectionNavigation();
            return;
        }
        const anchorSection = sections.find((section) => section.getBoundingClientRect().bottom > 80);
        const anchorTop = anchorSection?.getBoundingClientRect().top;
        const style = getComputedStyle(elements.dockSections);
        const row = Number.parseFloat(style.gridAutoRows) || 8;
        const gap = Number.parseFloat(style.rowGap) || 18;
        // Measure every card from natural content, never from a previous grid span.
        // This stops whitespace from being interpreted as content after a resize.
        sections.forEach((section) => {
            section.style.minHeight = "0px";
            section.style.height = "auto";
            section.style.gridRowEnd = "auto";
        });
        void elements.dockSections.offsetHeight;
        sections.forEach((section) => {
            const naturalHeight = measureSectionContentHeight(section);
            const minimumHeight = section.dataset.heightSize === "auto"
                ? 0
                : (Number(section.dataset.heightSize) || 1) * 180;
            const span = Math.max(1, Math.ceil((Math.max(naturalHeight, minimumHeight) + gap) / (row + gap)));
            applyDockRowSpan(section, span);
            section.style.height = "";
        });
        void elements.dockSections.offsetHeight;
        equalizeDockRows(sections);
        if (anchorSection && anchorTop !== undefined && !before) {
            const delta = anchorSection.getBoundingClientRect().top - anchorTop;
            if (Math.abs(delta) > 1) window.scrollBy(0, delta);
        }
        if (before) window.requestAnimationFrame(() => animateDockChange(before, sections));
        syncSectionNavigation();
    });
}

function setupDockHeightTracking() {
    const sections = [...elements.dockSections.querySelectorAll(":scope > .dock-section")];
    if (typeof ResizeObserver === "function") {
        dockResizeObserver = new ResizeObserver(() => layoutDockMasonry());
        sections.forEach((section) => {
            dockResizeObserver.observe(section);
            // The section box is grid-stretched, so content growing inside
            // it (longer media description, preview image) never resizes
            // the section itself: observe the children or the masonry span
            // goes stale and content (the Exibir bar) spills over the
            // next card, worse at half-screen widths.
            [...section.children].forEach((child) => dockResizeObserver.observe(child));
        });
    }
    let resizeFrame = 0;
    let resizeSettingsTimer = 0;
    window.addEventListener("resize", () => {
        window.cancelAnimationFrame(resizeFrame);
        resizeFrame = window.requestAnimationFrame(() => { layoutDockMasonry(); syncSectionNavigation(); });
        // Effective columns depend on viewport width, but applySettings
        // is the whole settings sync: debounce it instead of running it
        // on every resize frame.
        window.clearTimeout(resizeSettingsTimer);
        resizeSettingsTimer = window.setTimeout(() => {
            if (state?.settings) applySettings(state.settings);
            layoutDockMasonry();
        }, 180);
    });
    layoutDockMasonry();
}

function visibleDockSections() {
    return [...elements.dockSections.querySelectorAll(":scope > .dock-section:not([hidden])")];
}

function setSectionNavigationActive(sectionId, visibleSectionIds = null) {
    const activeButton = elements.sectionRailButtons.find(button => !button.hidden && button.dataset.sectionTarget === sectionId)
        || elements.sectionRailButtons.find(button => !button.hidden);
    elements.sectionRailButtons.forEach((button) => {
        const active = button === activeButton;
        button.classList.toggle("is-active", active);
        // Every card on screen gets its color in the rail; the clicked /
        // located one (is-active) is the distinct "selected" highlight.
        if (visibleSectionIds) {
            button.classList.toggle("is-visible",
                !button.hidden && visibleSectionIds.has(button.dataset.sectionTarget));
        }
        if (active) button.setAttribute("aria-current", "location");
        else button.removeAttribute("aria-current");
    });
    if (!elements.sectionRailMarker) return;
    elements.sectionRailMarker.hidden = !activeButton;
    if (activeButton) {
        const activeColor = getComputedStyle(activeButton).getPropertyValue("--rail-accent").trim();
        elements.sectionRailMarker.style.setProperty("--section-rail-active-color", activeColor || "var(--month-line)");
        elements.sectionRailMarker.style.setProperty("--section-rail-marker-y", `${activeButton.offsetTop}px`);
    }
}

function updateSectionNavigationActive(preferredSectionId = "") {
    const sections = visibleDockSections();
    if (!sections.length) {
        setSectionNavigationActive("");
        return;
    }
    if (preferredSectionId && sections.some(section => section.dataset.sectionId === preferredSectionId)) {
        setSectionNavigationActive(preferredSectionId);
        return;
    }
    const anchor = Math.min(190, Math.max(86, window.innerHeight * 0.28));
    const candidates = sections
        .map(section => ({ section, rect: section.getBoundingClientRect() }))
        .filter(item => item.rect.bottom > 64 && item.rect.top < window.innerHeight);
    // A card counts as on screen when a meaningful slice is visible,
    // not a 1px sliver at the edge.
    const visibleIds = new Set(candidates
        .filter(item => Math.min(item.rect.bottom, window.innerHeight) - Math.max(item.rect.top, 64) >= 48)
        .map(item => item.section.dataset.sectionId));
    if (pinnedSectionId && visibleIds.has(pinnedSectionId)) {
        setSectionNavigationActive(pinnedSectionId, visibleIds);
        return;
    }
    // Smooth scroll takes a while to bring the pinned card into view:
    // don't kill the pin on the first scroll frames before it settles.
    if (pinnedSectionId && Date.now() < pinnedSectionUntil) {
        setSectionNavigationActive(pinnedSectionId, visibleIds);
        return;
    }
    pinnedSectionId = "";
    const pool = candidates.length ? candidates : sections.map(section => ({ section, rect: section.getBoundingClientRect() }));
    pool.sort((a, b) => {
        const aContains = a.rect.top <= anchor && a.rect.bottom >= anchor;
        const bContains = b.rect.top <= anchor && b.rect.bottom >= anchor;
        if (aContains !== bContains) return aContains ? -1 : 1;
        return Math.abs(a.rect.top - anchor) - Math.abs(b.rect.top - anchor);
    });
    let activeItem = pool[0];
    const currentId = elements.sectionRailButtons.find(button => button.getAttribute("aria-current") === "location")?.dataset.sectionTarget;
    const currentItem = currentId ? pool.find(item => item.section.dataset.sectionId === currentId) : null;
    // Cards in the same visual row are equally current. Preserve an explicit
    // shortcut choice instead of snapping the marker back to the first card.
    if (currentItem && activeItem && Math.abs(currentItem.rect.top - activeItem.rect.top) <= 4) activeItem = currentItem;
    setSectionNavigationActive(activeItem?.section.dataset.sectionId || sections[0].dataset.sectionId, visibleIds);
}

function scheduleSectionNavigationUpdate(preferredSectionId = "") {
    window.cancelAnimationFrame(sectionNavigationFrame);
    sectionNavigationFrame = window.requestAnimationFrame(() => updateSectionNavigationActive(preferredSectionId));
}

function syncSectionNavigation() {
    if (!elements.sectionRailList) return;
    const sections = [...elements.dockSections.querySelectorAll(":scope > .dock-section")];
    sections.forEach((section) => {
        const heading = section.querySelector("h2")?.textContent?.trim() || section.dataset.sectionId || "";
        const handle = section.querySelector(":scope .section-drag-handle");
        if (handle) {
            handle.setAttribute("aria-label",
                uiTextFormat("reorderSectionNamed", "Reorganizar seção {section}", { section: heading }));
            handle.setAttribute("aria-describedby", "sectionHandleHint");
            handle.title = uiText("reorderSectionHint", "Arraste ou use as setas para reorganizar");
            handle.dataset.uiShortcut = "↑ ↓ Home End";
        }
        const resize = section.querySelector(":scope > .section-resize-handle");
        if (resize) {
            resize.setAttribute("aria-label",
                uiTextFormat("resizeSectionNamed", "Redimensionar seção {section}", { section: heading }));
            resize.setAttribute("aria-describedby", "sectionHandleHint");
        }
    });
    document.querySelectorAll("[data-speaker-field='showDescription']").forEach((input) => {
        input.setAttribute("aria-label", uiTextFormat("showDescriptionSlot",
            "Mostrar descrição da LT {index}", { index: Number(input.dataset.index) + 1 }));
    });
    const buttons = new Map(elements.sectionRailButtons.map(button => [button.dataset.sectionTarget, button]));
    // Dock order = real visual order of the cards in the masonry (row by
    // row, left to right), not DOM order: Preferências can sit visually
    // above Lower thirds while coming later in the DOM. Layout offsets,
    // not getBoundingClientRect: the rect includes the in-flight FLIP
    // transform, so a sync during the reorder animation scrambled the
    // rail (timer before speakers) until the next tick repaired it.
    const layoutPosition = (section) => {
        let top = 0;
        let left = 0;
        let node = section;
        while (node && node !== elements.dockSections) {
            top += node.offsetTop || 0;
            left += node.offsetLeft || 0;
            node = node.offsetParent;
        }
        return { top, left };
    };
    const positions = new Map(sections.map(section => [section, layoutPosition(section)]));
    const visualSections = [...sections].sort((a, b) => {
        if (a.hidden !== b.hidden) return a.hidden ? 1 : -1;
        if (!a.offsetHeight || !b.offsetHeight) return 0;
        const pa = positions.get(a);
        const pb = positions.get(b);
        if (Math.abs(pa.top - pb.top) > 40) return pa.top - pb.top;
        return pa.left - pb.left;
    });
    const orderedButtons = visualSections.map(section => buttons.get(section.dataset.sectionId)).filter(Boolean);
    const currentOrder = [...elements.sectionRailList.querySelectorAll(":scope > [data-section-target]")]
        .map(button => button.dataset.sectionTarget);
    const nextOrder = orderedButtons.map(button => button.dataset.sectionTarget);
    if (currentOrder.join("|") !== nextOrder.join("|")) orderedButtons.forEach(button => elements.sectionRailList.append(button));
    sections.forEach((section) => {
        const button = buttons.get(section.dataset.sectionId);
        if (button) button.hidden = section.hidden;
    });
    elements.sectionRail.hidden = orderedButtons.every(button => button.hidden);
    const halfHeight = Math.ceil((elements.sectionRailList.getBoundingClientRect().height || 0) / 2);
    elements.sectionRail.style.setProperty("--section-rail-half-height", `${halfHeight}px`);
    scheduleSectionNavigationUpdate();
}

function locateDockSection(sectionId, block = "start", { focusHeading = false } = {}) {
    const target = elements.dockSections.querySelector(`[data-section-id="${sectionId}"]`);
    if (!target || target.hidden) return;
    const reduced = document.body.dataset.motion !== "full"
        || window.matchMedia?.("(prefers-reduced-motion: reduce)").matches;
    pinnedSectionId = sectionId;
    pinnedSectionUntil = Date.now() + 2600;
    setSectionNavigationActive(sectionId);
    scheduleSectionNavigationUpdate();
    target.classList.remove("is-located");
    void target.offsetWidth;
    target.classList.add("is-located");
    target.scrollIntoView({ behavior: reduced ? "auto" : "smooth", block, inline: "nearest" });
    window.setTimeout(() => target.classList.remove("is-located"), 650);
    if (focusHeading) {
        const heading = target.querySelector("h2");
        if (heading) {
            if (!heading.hasAttribute("tabindex")) heading.setAttribute("tabindex", "-1");
            heading.focus({ preventScroll: true });
        }
    }
}

function setupSectionNavigation() {
    elements.sectionRailButtons.forEach((button) => {
        // Keyboard activation (detail 0) moves focus to the heading so
        // the next Tab lands inside the section, not back on the rail.
        button.addEventListener("click", (event) =>
            locateDockSection(button.dataset.sectionTarget, "start", { focusHeading: event.detail === 0 }));
    });
    document.getElementById("skipLink")?.addEventListener("click", (event) => {
        event.preventDefault();
        document.getElementById("operationHeading")?.focus({ preventScroll: false });
        document.getElementById("operationStrip")?.scrollIntoView({ block: "start" });
    });
    window.addEventListener("scroll", () => scheduleSectionNavigationUpdate(), { passive: true });
    // Manual scrolling releases the clicked/located pin; the smooth
    // scroll from a rail click does not fire wheel/touchmove.
    window.addEventListener("wheel", () => { pinnedSectionId = ""; pinnedSectionUntil = 0; }, { passive: true });
    window.addEventListener("touchmove", () => { pinnedSectionId = ""; pinnedSectionUntil = 0; }, { passive: true });
    window.addEventListener("scrollend", () => scheduleSectionNavigationUpdate(), { passive: true });
    document.addEventListener("focusin", (event) => {
        const section = event.target.closest?.(".dock-section");
        if (section && !section.hidden) {
            pinnedSectionId = section.dataset.sectionId;
            setSectionNavigationActive(section.dataset.sectionId);
            scheduleSectionNavigationUpdate();
        }
    });
    elements.dockSections.addEventListener("pointerdown", (event) => {
        const section = event.target.closest?.(":scope > .dock-section");
        if (section && !section.hidden) {
            pinnedSectionId = section.dataset.sectionId;
            setSectionNavigationActive(section.dataset.sectionId);
            scheduleSectionNavigationUpdate();
        }
    });
    if (typeof ResizeObserver === "function" && elements.sectionRailList) {
        sectionRailResizeObserver = new ResizeObserver(() => {
            const halfHeight = Math.ceil((elements.sectionRailList.getBoundingClientRect().height || 0) / 2);
            elements.sectionRail?.style.setProperty("--section-rail-half-height", `${halfHeight}px`);
        });
        sectionRailResizeObserver.observe(elements.sectionRailList);
    }
    syncSectionNavigation();
}

// Panel font size: a real root font-size scale (rem everywhere, dialogs
// included), replacing the old zoom. The head script mirrors the saved
// choice from localStorage before first paint, like the theme.
// Bloco 19: presets deslocados um degrau (o tamanho absoluto de
// quem já tinha salvo é preservado pela migração v9->v10 no
// servidor); "normal" agora é maior que o antigo padrão.
const PANEL_FONT_SCALES = { xsmall: 0.9, small: 1, normal: 1.125, large: 1.25, xlarge: 1.375 };
const OVERLAY_FONT_SCALES = { xsmall: 0.84, small: 1, normal: 1.15, large: 1.32, xlarge: 1.48 };
const COVER_TYPE_SCALES = { xsmall: 0.7, small: 0.82, normal: 0.94, large: 1.08, xlarge: 1.22 };
function normalizePanelScale(value) {
    return Object.hasOwn(PANEL_FONT_SCALES, value) ? value : "normal";
}
function applyPanelFontScale(value, { persist = false } = {}) {
    const scale = normalizePanelScale(value);
    document.documentElement.style.setProperty("--mp-font-scale", String(PANEL_FONT_SCALES[scale]));
    document.body.dataset.panelScale = scale;
    if (persist) {
        try { localStorage.setItem("mp-panel-font-scale-v2", scale); } catch (_) {}
    }
    return scale;
}

function applySettings(settings = {}) {
    const resourceSection = elements.dockSections.querySelector('[data-section-id="resource"]');
    if (resourceSection) resourceSection.hidden = !qrCardVisible(settings);
    const panelScale = normalizePanelScale(settings.panelScale);
    const overlayScale = ["xsmall", "small", "normal", "large", "xlarge"].includes(settings.overlayScale) ? settings.overlayScale : "normal";
    // Prévia da capa fiel ao overlay (bloco 19): mesmas variáveis que
    // applyAutoResolution põe no body do overlay, conforme o
    // overlayScale (rascunho aberto pré-visualiza ao vivo).
    if (elements.meetingCoverPreview) {
        const previewScale = settingsDraft && elements.settingsDialog.open
            && Object.hasOwn(OVERLAY_FONT_SCALES, settingsDraft.settings.overlayScale)
            ? settingsDraft.settings.overlayScale : overlayScale;
        elements.meetingCoverPreview.style.setProperty("--user-type-scale", String(OVERLAY_FONT_SCALES[previewScale]));
        elements.meetingCoverPreview.style.setProperty("--cover-type-scale", String(COVER_TYPE_SCALES[previewScale]));
    }
    // While the settings draft is open the font size previews live; a
    // state tick must not stomp the preview back to the saved value.
    const previewingFont = Boolean(settingsDraft && elements.settingsDialog.open);
    const effectivePanelScale = previewingFont
        ? applyPanelFontScale(settingsDraft.settings.panelScale)
        : applyPanelFontScale(panelScale, { persist: true });
    const panelTheme = settings.panelTheme === "light" ? "light" : "dark";
    document.body.dataset.panelTheme = panelTheme;
    try { localStorage.setItem("mp-panel-theme", panelTheme); } catch (_) {}
    elements.settingsThemeSummary.textContent = panelTheme === "dark" ? uiText("dark", "Escuro") : uiText("light", "Claro");
    elements.themeToggle.dataset.nextTheme = panelTheme === "dark" ? "light" : "dark";
    elements.themeToggle.setAttribute("aria-label", panelTheme === "dark" ? uiText("enableLight", "Ativar modo claro") : uiText("enableDark", "Ativar modo escuro"));
    elements.themeToggle.title = panelTheme === "dark" ? uiText("enableLight", "Ativar modo claro") : uiText("enableDark", "Ativar modo escuro");
    syncHeaderMore();
    const indicatorStyle = ["dot", "vivo", "live"].includes(settings.liveIndicatorStyle) ? settings.liveIndicatorStyle : "dot";
    const indicatorPosition = ["top-right", "top-left", "bottom-right", "bottom-left"].includes(settings.liveIndicatorPosition) ? settings.liveIndicatorPosition : "top-right";
    document.body.dataset.liveIndicatorStyle = indicatorStyle;
    document.body.dataset.liveIndicatorPosition = indicatorPosition;
    syncLiveIndicatorLabel();

    const requestedColumns = Math.max(2, Math.min(6, Number(settings.gridColumns) || 3));
    const gridWidth = Math.max(320, elements.dockSections.clientWidth || window.innerWidth);
    const scaleFactor = PANEL_FONT_SCALES[effectivePanelScale];
    const minimumCardWidth = 165 * scaleFactor;
    const columnsThatFit = Math.max(1, Math.floor((gridWidth + 18) / (minimumCardWidth + 18)));
    const viewportWidth = window.innerWidth;
    const responsiveLimit = viewportWidth <= 760 ? 1 : viewportWidth <= 980 ? 2 : requestedColumns;
    const effectiveColumns = Math.max(1, Math.min(requestedColumns, columnsThatFit, responsiveLimit));
    const gridChanged = elements.dockSections.dataset.effectiveColumns !== String(effectiveColumns);
    elements.dockSections.style.setProperty("--grid-columns", String(effectiveColumns));
    elements.dockSections.dataset.requestedColumns = String(requestedColumns);
    elements.dockSections.dataset.effectiveColumns = String(effectiveColumns);
    elements.settingsGridSummary.textContent = `${requestedColumns} ${uiText(requestedColumns === 1 ? "division" : "divisions", requestedColumns === 1 ? "divisão" : "divisões")}`;

    if (!elements.settingsDialog.open) {
        elements.quickPanelScale.value = panelScale;
        elements.quickOverlayScale.value = overlayScale;
        elements.quickPanelTheme.value = panelTheme;
        elements.quickCacheWeeks.value = String([3, 5, 8, 12, 26, 52].includes(Number(settings.cacheWeeks)) ? Number(settings.cacheWeeks) : 3);
        elements.gridColumns.value = String(requestedColumns);
        elements.liveIndicatorStyle.value = indicatorStyle;
        elements.liveIndicatorPosition.value = indicatorPosition;
    }
    const lowerThirdLayout = settings.lowerThirdLayout === "manual" ? "manual" : "split";
    document.body.dataset.lowerThirdLayout = lowerThirdLayout;
    elements.lowerThirdLayout.value = lowerThirdLayout;
    elements.applySpeakerPositionField.hidden = lowerThirdLayout !== "manual";
    const slotCount = Number(settings.speakerSlotCount) === 4 ? 4 : 2;
    elements.speakerSlotCount.value = String(slotCount);
    elements.lowerThirdLongName.value = settings.lowerThirdLongName === "grow" ? "grow" : "shrink";
    if (elements.lowerThirdTwoLayout) elements.lowerThirdTwoLayout.value = settings.lowerThirdTwoLayout === "grid" ? "grid" : "content";
    const order = Array.isArray(settings.sectionOrder) ? settings.sectionOrder : [];
    const sections = [...elements.dockSections.querySelectorAll(":scope > .dock-section")];
    const visibility = settings.sectionVisibility || {};
    sections.forEach((section) => {
        if (section.dataset.sectionId === "resource") return;
        section.hidden = visibility[section.dataset.sectionId] === false;
    });
    const desired = [...sections].sort((a, b) => {
        const aPosition = order.indexOf(a.dataset.sectionId);
        const bPosition = order.indexOf(b.dataset.sectionId);
        return (aPosition < 0 ? 99 : aPosition) - (bPosition < 0 ? 99 : bPosition);
    });
    const sectionLayout = settings.sectionLayout && typeof settings.sectionLayout === "object" ? settings.sectionLayout : {};
    const sectionHeight = settings.sectionHeight && typeof settings.sectionHeight === "object" ? settings.sectionHeight : {};
    const layoutChanged = sections.some((section) => {
        const fallback = section.dataset.sectionId === "speakers" ? "2" : "1";
        const size = /^(?:[1-6]|full)$/.test(String(sectionLayout[section.dataset.sectionId])) ? String(sectionLayout[section.dataset.sectionId]) : fallback;
        const span = size === "full" ? effectiveColumns : Math.min(effectiveColumns, Number(size));
        const height = /^(?:auto|[1-4])$/.test(String(sectionHeight[section.dataset.sectionId])) ? String(sectionHeight[section.dataset.sectionId]) : "auto";
        return section.dataset.size !== size || section.dataset.heightSize !== height || section.style.getPropertyValue("--section-span") !== String(span);
    });
    const orderChanged = sections.some((section, index) => section !== desired[index]);
    if (!layoutChanged && !orderChanged && !gridChanged) {
        syncSectionNavigation();
        if (!dockLayoutInitialized) {
            dockLayoutInitialized = true;
            layoutDockMasonry();
        }
        return;
    }
    const before = captureDockPositions(sections);
    for (const section of sections) {
        const fallback = section.dataset.sectionId === "speakers" ? "2" : "1";
        const size = /^(?:[1-6]|full)$/.test(String(sectionLayout[section.dataset.sectionId])) ? String(sectionLayout[section.dataset.sectionId]) : fallback;
        const span = size === "full" ? effectiveColumns : Math.min(effectiveColumns, Number(size));
        section.dataset.size = size;
        section.dataset.heightSize = /^(?:auto|[1-4])$/.test(String(sectionHeight[section.dataset.sectionId])) ? String(sectionHeight[section.dataset.sectionId]) : "auto";
        section.style.setProperty("--section-span", String(span));
    }
    if (orderChanged) desired.forEach((section) => elements.dockSections.append(section));
    syncSectionNavigation();
    dockLayoutInitialized = true;
    layoutDockMasonry(before);
}

function renderSettingsGraphs() {
    if (!elements.settingsMetrics || !state) return;
    const options = performanceOptionsFor(normalizePerformance(state.overlay?.performanceMode), state.settings || {});
    const online = state.activity?.onlineStatus === "online";
    const metricItems = [
        [uiText("source", "Fonte"), online ? uiText("online", "Online") : uiText("local", "Local")],
        [uiText("onAirScenes", "Cenas no ar"), state.overlay?.visible ? uiText("oneActive", "1 ativa") : uiText("none", "Nenhuma")],
        [uiText("lowerThirds", "Lower thirds"), uiTextFormat("activeCount", "{count} ativos", { count: (state.overlay?.activeSpeakerIndices || []).length })],
        [uiText("profile", "Perfil"), ({ low: uiText("lightPerformance", "Leve"), normal: uiText("normal", "Normal"), full: uiText("full", "Completo"), custom: uiText("custom", "Personalizado") })[normalizePerformance(state.overlay?.performanceMode)] || uiText("full", "Completo")]
    ];
    const graphsSignature = JSON.stringify([metricItems, options.animations, options.onlineFonts, options.fastUpdates]);
    if (graphsSignature === settingsGraphsSignature) return;
    settingsGraphsSignature = graphsSignature;
    elements.settingsMetrics.replaceChildren(...metricItems.map(([label, value]) => {
        const item = document.createElement("div");
        const labelElement = document.createElement("span");
        const valueElement = document.createElement("strong");
        labelElement.textContent = label;
        valueElement.textContent = value;
        item.append(labelElement, valueElement);
        return item;
    }));
}


// Actions re-render from server state; the operator must stay exactly where
// they were — same page scroll, same inner lists, same focused control.
function captureViewAnchor() {
    const containers = new Map();
    document.querySelectorAll(".settings-pages, .media-overview-list, .song-picker-list, .command-palette-results, .playlist-review-list")
        .forEach((el) => { if (el.scrollTop) containers.set(el, el.scrollTop); });
    const active = document.activeElement;
    return {
        x: window.scrollX, y: window.scrollY, containers,
        activeId: active && active !== document.body ? active.id || "" : ""
    };
}
let viewAnchorRestoreToken = 0;
function restoreViewAnchor(anchor) {
    if (!anchor) return;
    const apply = () => {
        anchor.containers.forEach((top, el) => {
            if (el.isConnected && Math.abs(el.scrollTop - top) > 1) el.scrollTop = top;
        });
        if (Math.abs(window.scrollY - anchor.y) > 1 || Math.abs(window.scrollX - anchor.x) > 1) {
            window.scrollTo(anchor.x, anchor.y);
        }
    };
    apply();
    // Layout assíncrono (masonry, mídia) pode mover a página depois do
    // render: restaura de novo nos próximos frames — mas nunca briga
    // com o operador. Qualquer intenção nova de rolar/navegar (roda,
    // toque, arrastar a barra, teclado, clique) ou um modal aberto
    // cancela as restaurações diferidas; o modal cuida do próprio
    // scroll/foco e a página atrás dele não deve ser puxada.
    const token = ++viewAnchorRestoreToken;
    let cancelled = false;
    const scrollKeys = new Set(["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight",
        "PageUp", "PageDown", "Home", "End", " ", "Tab"]);
    const onKey = (event) => { if (scrollKeys.has(event.key)) cancel(); };
    const cancel = () => { cancelled = true; cleanup(); };
    const cleanup = () => {
        window.removeEventListener("wheel", cancel);
        window.removeEventListener("touchmove", cancel);
        window.removeEventListener("touchstart", cancel);
        window.removeEventListener("pointerdown", cancel);
        window.removeEventListener("keydown", onKey, true);
    };
    window.addEventListener("wheel", cancel, { passive: true });
    window.addEventListener("touchmove", cancel, { passive: true });
    window.addEventListener("touchstart", cancel, { passive: true });
    // pointerdown cobre arrastar a barra de rolagem e clicar p/ navegar.
    window.addEventListener("pointerdown", cancel, { passive: true });
    window.addEventListener("keydown", onKey, true);
    const again = () => {
        if (cancelled || token !== viewAnchorRestoreToken) return;
        if (document.querySelector("dialog[open], .week-picker[open]")) { cancel(); return; }
        apply();
    };
    window.requestAnimationFrame(again);
    window.setTimeout(again, 120);
    window.setTimeout(() => { again(); cleanup(); }, 380);
    if (anchor.activeId && !document.querySelector("dialog[open]")
        && (document.activeElement === document.body || !document.activeElement)) {
        const target = document.getElementById(anchor.activeId);
        if (target && !target.disabled) target.focus({ preventScroll: true });
    }
}

function renderState(nextState) {
    if (!isStateObject(nextState) || !nextState.overlay || typeof nextState.overlay !== "object") return state;
    // A slow response (e.g. media reconcile on overview open) must never
    // rewind the panel to an older snapshot and flip what looks on air.
    const nextRevision = Number(nextState.revision);
    if (Number.isFinite(nextRevision) && lastKnownRevision >= 0 && nextRevision < lastKnownRevision) return state;
    const viewAnchor = captureViewAnchor();
    state = nextState;
    renderProfileTrigger(state);
    const settings = state.settings && typeof state.settings === "object" ? state.settings : {};
    lastKnownRevision = Number(state.revision || 0);
    window.PanelI18n?.sync(state.settings?.sourceLanguage || "pt");
    // Search tooltip names the (remappable) shortcut, not a fixed Ctrl+K.
    const searchKey = (settings.shortcuts || []).find((item) => item.action === "openSearch")?.key || "Ctrl+K";
    const searchTip = uiTextFormat("searchTooltip", "Buscar no painel ({key})", { key: searchKey });
    for (const button of [elements.openSearch, elements.openSearchRail]) {
        if (!button) continue;
        // ui-kit moves title into its own tooltip; write there.
        button.dataset.uiTooltip = searchTip;
        button.removeAttribute("title");
    }
    const meeting = state.meeting;
    applyMeetingTheme(meeting);
    if (meeting) {
        elements.meetingTitle.textContent = meeting.dateRange;
        elements.meetingScripture.textContent = meeting.bibleReading;
        elements.meetingPublication.textContent = [meeting.publication?.symbol, meeting.publication?.period]
            .filter(Boolean).join(" · ")
            || meeting.publication?.title
            || (meeting.type === "weekend" ? uiText("watchtowerStudy", "ESTUDO DE A SENTINELA") : "");
        elements.sourceLink.href = meeting.sourceUrl || "#";
        elements.sourceLink.hidden = !meeting.sourceUrl;
        // Never stomp the selector while it is open or holds an edited
        // choice: every SSE snapshot used to reset it to the active week
        // between choosing and loading. Opening/loading clears the flag.
        if (!weekPickerDirty && !elements.weekPicker?.hasAttribute("open")) {
            syncWeekPickerFields(meeting);
        }
    }
    else {
        elements.meetingTitle.textContent = state.lastError || uiText("noWeek", "Não há uma semana disponível.");
        elements.meetingScripture.textContent = "";
        elements.meetingPublication.textContent = "";
    }
    renderPerformanceProfile(normalizePerformance(state.overlay?.performanceMode));
    applySettings(settings);
    renderProgramOptions();
    renderPartPreview();
    renderResourcePanel();
    renderSpeakerSlots();
    renderActionState();
    renderOperationUi();
    renderTimer();
    renderNotificationHistory(state.notifications || []);
    renderSettingsGraphs();
    ensurePanelPlayerEngine(state.settings || {});
    // Video state sync
    if (state?.overlay?.video) {
        videoState = adoptVideoState(state.overlay.video);
        renderVideoPlayer();
    }
    renderMediaSource();
    // Week/profile identity included: switching week or congregation
    // with "Mostrar mídias" open must re-render for that week/profile
    // even when item ids/titles coincide across weeks.
    const overviewActive = JSON.stringify([state?.overlay?.video?.sourceId, state?.overlay?.video?.url,
        state?.overlay?.video?.showTitle, mediaListSignature, state?.settings?.sourceLanguage,
        state?.meeting?.year, state?.meeting?.week, state?.meeting?.type, state?.activeProfileId]);
    if (document.getElementById("mediaOverviewDialog")?.open && typeof renderMediaOverview === "function" && overviewActive !== overviewActiveIdentity) {
        overviewActiveIdentity = overviewActive;
        renderMediaOverview();
    }
    syncMeetingModeControls(settings.meetingMode || "auto");
    const meetingModeStatus = document.getElementById("meetingModeStatus");
    const autoMode = (settings.meetingMode || "auto") === "auto";
    meetingModeStatus.hidden = !autoMode;
    meetingModeStatus.textContent = autoMode
        ? (meeting?.type === "weekend" && meeting.program?.some(p => p.id.startsWith("weekend-")) ? uiText("weekend", "Fim de semana") : uiText("midweek", "Meio de semana"))
        : "";
    renderWeekendSongControl();
    if (elements.meetingCoverPreview) {
        elements.meetingCoverPreview.hidden = !meeting;
        if (meeting) {
            const labels = {
                midweekLabel: uiText("midweekMeeting", "Reunião do meio de semana"),
                weekendLabel: uiText("weekendMeeting", "Reunião do fim de semana"),
                bibleReading: uiText("bibleReading", "Leitura bíblica"),
                studyText: uiText("studyText", "Texto de estudo"),
                meetingWorkbook: uiText("meetingWorkbook", "Apostila da Reunião"),
                watchtowerStudy: uiText("watchtowerStudy", "ESTUDO DE A SENTINELA")
            };
            if (window.MeetingCoverRenderer) window.MeetingCoverRenderer.render(elements.meetingCoverPreview, meeting, labels);
            else {
                const root = elements.meetingCoverPreview;
                root.querySelector("[data-cover-label]").textContent = meeting.type === "weekend" ? labels.weekendLabel : labels.midweekLabel;
                root.querySelector("[data-cover-reading-label]").textContent = meeting.type === "weekend" ? labels.studyText : labels.bibleReading;
                root.querySelector("[data-cover-date]").textContent = meeting.dateRange || "";
                root.querySelector("[data-cover-scripture]").textContent = meeting.bibleReading || "";
                root.querySelector("[data-cover-publication]").textContent = meeting.publication?.period || (meeting.type === "weekend" ? uiText("watchtowerStudy", "ESTUDO DE A SENTINELA") : labels.meetingWorkbook);
                const image = root.querySelector("[data-cover-image]");
                const source = String(meeting.publication?.coverPath || "").trim();
                image.hidden = !source;
                if (source) image.src = source;
                else image.removeAttribute("src");
            }
        }
    }
    renderStartupStatus(state.startup);
    renderMediaDownload(state.mediaDownload);
    elements.lastUpdated.textContent = formatUpdatedAt(state.lastUpdated);
    const activity = state.activity || {};
    const onlineStatus = activity.onlineStatus || "unknown";
    const sourceLabels = {
        online: uiText("officialOnline", "Dados oficiais online"),
        cached: uiText("localCopy", "Cópia local em uso"),
        offline: uiText("noOnlineSource", "Sem fonte online")
    };
    const cacheAge = onlineStatus === "online" ? "" : formatCacheAge(state.meeting?.fetchedAt || activity.lastOnlineSuccess);
    elements.onlineStatusText.textContent = (sourceLabels[onlineStatus] || uiText("statusUnknown", "Estado ainda não verificado")) + (cacheAge ? ` · ${cacheAge}` : "");
    elements.lastOnlineUpdate.textContent = formatTimestamp(activity.lastOnlineSuccess, uiText("neverOnline", "Ainda não houve sincronização online"));
    elements.lastOperatorChange.textContent = activity.lastOperatorAction
        ? `${formatTimestamp(activity.lastOperatorChange)} · ${window.PanelI18n?.translateValue(activity.lastOperatorAction) || activity.lastOperatorAction}`
        : uiText("noOperatorChange", "Nenhuma alteração do operador");
    elements.lastLocalUpdate.textContent = formatTimestamp(activity.lastLocalSave);
    const connectionLabel = onlineStatus === "online"
        ? uiText("panelOnline", "Painel local · fonte online")
        : onlineStatus === "cached"
            ? uiText("panelCached", "Painel local · cópia salva") + (cacheAge ? ` (${cacheAge})` : "")
            : uiText("panelOffline", "Painel local · sem fonte online");
    setConnection(onlineStatus === "offline" ? "error" : "online", connectionLabel);
    const readiness = document.getElementById("readinessBadge");
    if (readiness) {
        const startupStatus = state.startup?.status;
        const label = startupStatus === "preparing" ? uiText("statusUpdating", "Atualizando…")
            : startupStatus === "error" ? uiText("statusFailed", "Falhou — tente de novo")
            : onlineStatus === "online" ? uiText("statusReady", "Pronto")
            : onlineStatus === "cached" ? `${uiText("statusCache", "Cache")}${cacheAge ? ` · ${cacheAge}` : ""}`
            : uiText("statusOffline", "Sem fonte online");
        readiness.textContent = label;
        const rehearsalBadge = document.getElementById("rehearsalBadge"); if (rehearsalBadge) rehearsalBadge.hidden = !(state.operation?.rehearsal);
        readiness.hidden = false;
    }
    // Walking/rewriting every text node on each poll (260-650ms) flickers the
    // screen; dynamic strings already go through uiText, so only re-apply
    // the static catalog when the interface locale actually changes.
    const locale = interfaceLocale();
    if (locale !== lastI18nAppliedLocale) {
        lastI18nAppliedLocale = locale;
        window.PanelI18n?.apply(document);
        if (preflightPendingCount > 0 && elements.openPreflight) {
            elements.openPreflight.textContent = `${uiText("preflight", "Checklist")} (${preflightPendingCount})`;
        }
    }
    restoreViewAnchor(viewAnchor);
}

async function request(url, options = {}) {
    const controller = new AbortController();
    const timeoutMs = url === "/api/update/apply" ? 180000 : url.startsWith("/api/update/check") ? 60000 : url === "/api/refresh" ? 60000 : ["/api/program", "/api/video", "/api/import-playlist"].includes(url) ? 90000 : 12000;
    const timeoutId = window.setTimeout(() => controller.abort(), timeoutMs);
    try {
        const headers = { "Content-Type": "application/json", ...(options.headers || {}) };
        // Destructive local endpoints require this custom header (CSRF guard).
        if (url === "/api/update/apply" || url === "/api/shutdown" || url.startsWith("/api/update/check")) {
            headers["X-MeetingPanel-Action"] = "1";
        }
        if (url === "/api/state" && (!options.method || options.method === "GET") && lastKnownRevision >= 0 && options.cache !== "reload") {
            headers["If-None-Match"] = `"state-${lastKnownRevision}"`;
        }
        if (url === "/api/video/state" && (!options.method || options.method === "GET") && videoStateEtag && options.cache !== "reload") {
            headers["If-None-Match"] = videoStateEtag;
        }
        const response = await fetch(url, {
            cache: "no-store",
            ...options,
            signal: controller.signal,
            headers
        });
        if (response.status === 304) return null;
        if (url === "/api/video/state" && response.headers.get("ETag")) {
            videoStateEtag = response.headers.get("ETag");
        }
        const raw = await response.text();
        let payload = null;
        if (raw.trim()) {
            try { payload = JSON.parse(raw); }
            catch (_) { throw new Error(uiText("invalidServerResponse", "O servidor enviou uma resposta inválida. Tente novamente.")); }
        }
        if (!payload) throw new Error(uiText("emptyServerResponse", "O servidor encerrou a conexão antes de concluir a ação. Tente novamente."));
        if (!response.ok || payload.ok === false) {
            const error = new Error(payload.error || uiText("unableAction", "Não foi possível concluir a ação."));
            error.code = payload.errorCode || payload.code || "";
            error.params = payload.params || {};
            error.payload = payload;
            throw error;
        }
        return payload;
    }
    catch (error) {
        if (error?.name === "AbortError") throw new Error(uiText("serverTimeout", "O servidor demorou para responder. Tente novamente."));
        throw error;
    }
    finally {
        window.clearTimeout(timeoutId);
    }
}

function requireStatePayload(payload) {
    if (!isStateObject(payload?.state)) {
        throw new Error(uiText("invalidServerResponse", "O servidor enviou uma resposta incompleta. Tente novamente."));
    }
    return payload.state;
}

// Command ack (bloco 15): operational commands carry a unique
// commandId (server applies each id once — a retry after timeout
// cannot toggle/advance twice) and ask for the compact ack: the
// applied overlay/timeline/timer projection + revision, instead of
// the whole state. The full snapshot still arrives over SSE at the
// same revision; merging the ack confirms the click immediately
// without waiting for it, and keeping the old local revision lets
// that SSE frame render in full when it lands.
let commandSeq = 0;
// Server-clock offset (bloco 16): the media anchor (currentTime @
// telemetryAt, server steady frame) is interpolated against server
// time, never this device's possibly skewed wall clock. Learned
// from every serverNow (ack, SSE video event, /api/video/state) and
// the SSE ping serverTime; between samples the local clock only
// measures elapsed time, which skew cannot distort.
let serverClockOffsetMs = null;
function noteServerNow(serverNow) {
    const ms = Number(serverNow) || 0;
    if (!ms) return;
    const offset = ms - Date.now();
    if (Math.abs(offset) < 7 * 24 * 3600 * 1000) serverClockOffsetMs = offset;
}
function serverNowMs() {
    return serverClockOffsetMs === null ? 0 : Date.now() + serverClockOffsetMs;
}
function commandBody(body) {
    commandSeq += 1;
    return { ...body, ack: "compact",
        commandId: `panel-${Date.now().toString(36)}-${commandSeq}-${Math.random().toString(36).slice(2, 8)}` };
}
function renderCommandAck(payload) {
    noteServerNow(payload?.serverNow);
    if (isStateObject(payload?.state)) {
        renderState(payload.state);
        return state;
    }
    const applied = payload?.applied;
    if (!applied || !state) return state;
    const revision = Number(payload.revision);
    if (Number.isFinite(revision) && revision < lastKnownRevision) return state;
    const overlay = { ...state.overlay, ...(applied.overlay || {}) };
    if (applied.overlay && !("coverDisplay" in applied.overlay)) delete overlay.coverDisplay;
    if (applied.overlay?.video) {
        overlay.video = { ...(state.overlay?.video || {}), ...applied.overlay.video };
    }
    const merged = { ...state, overlay,
        operation: { ...(state.operation || {}),
            timeline: { ...(state.operation?.timeline || {}), ...(applied.timeline || {}) } },
        timer: { ...(state.timer || {}), ...(applied.timer || {}) } };
    renderState(merged);
    return state;
}

async function loadProjectNotice() {
    try {
        const response = await fetch("/project-notice.txt", { cache: "no-store" });
        if (!response.ok) return;
        const notice = (await response.text()).trim();
        if (notice) elements.projectNotice.textContent = notice;
    }
    catch (_) {
        // The HTML fallback remains visible if the shared notice is unavailable.
    }
}

async function loadVideoState() {
    if (!state?.overlay?.video?.url) return state;
    const payload = await request("/api/video/state");
    if (payload?.video) {
        videoState = adoptVideoState(payload.video, payload.serverNow);
        if (state?.overlay) {
            state = {
                ...state,
                overlay: {
                    ...state.overlay,
                    video: { ...payload.video },
                    visible: Boolean(payload.visible),
                    mode: payload.mode || state.overlay.mode
                }
            };
        }
        renderVideoHud();
        syncPanelPreview();
        if (typeof renderMediaTitleToggle === "function") renderMediaTitleToggle();
        renderMultiview();
    }
    return state;
}

// Name and version come from the server (config/app.json), never from this file.
async function loadAppInfo() {
    try {
        const health = await request("/api/health", { cache: "no-store" });
        if (health?.releaseVersion) {
            const label = document.getElementById("appVersion");
            if (label) label.textContent = `v${health.releaseVersion}`;
        }
        if (health?.appName) document.querySelector('meta[name="application-name"]')?.setAttribute("content", health.appName);
    }
    catch { /* the static fallback in panel.html stays */ }
}

async function loadState({ force = false, polling = false } = {}) {
    try {
        const nextState = await request("/api/state", { cache: force ? "reload" : "no-store" });
        pollFailureCount = 0;
        if (!nextState) {
            await loadVideoState();
            return state;
        }
        const nextRevision = Number(nextState.revision || 0);
        if (!force && nextRevision < lastKnownRevision) {
            // One lower revision is a stale response; three sequential
            // fallback polls agreeing the server is behind means it
            // restarted/reset while SSE was down — accept its snapshot.
            if (polling && ++lowerRevisionPolls >= 3) {
                lowerRevisionPolls = 0;
                lastKnownRevision = -1;
                renderState(nextState);
            }
            return nextState;
        }
        lowerRevisionPolls = 0;
        // A GET started before a local POST may finish afterwards. Never let
        // that stale response roll the controls back to an older revision.
        if (force || nextRevision > lastKnownRevision) {
            const previousVideo = state?.overlay?.video;
            const nextVideo = nextState?.overlay?.video;
            if (previousVideo?.sessionId !== nextVideo?.sessionId || previousVideo?.sourceId !== nextVideo?.sourceId) {
                videoStateEtag = "";
            }
            if (pendingOverlayPatches.size > 0) {
                nextState.overlay = overlayWithPendingPatches(nextState.overlay);
            }
            renderState(nextState);
        } else if (nextRevision === lastKnownRevision && nextState?.overlay?.video) {
            videoState = adoptVideoState(nextState.overlay.video);
            renderVideoHud();
            syncPanelPreview();
            renderMultiview();
        }
        return nextState;
    }
    catch (error) {
        // One transient poll failure must not flip the header to an error and
        // back on the next poll; only report after consecutive failures.
        pollFailureCount += 1;
        if (force || pollFailureCount >= 3) {
            setConnection("error", uiText("serverUnavailable", "Servidor indisponível"));
        }
        return null;
    }
}



// Live updates ride one SSE connection (/api/events); polling /api/state is
// only a fallback for backends without SSE (PowerShell) or a dropped stream,
// so the network tab stays quiet like a normal web app.
function applyStreamedState(nextState, { authoritative = false, serverNow = 0 } = {}) {
    noteServerNow(serverNow);
    if (!isStateObject(nextState)) return;
    pollFailureCount = 0;
    const nextRevision = Number(nextState.revision || 0);
    // The first snapshot on a fresh (re)connection is authoritative: after
    // a server restart/reset its revision may regress (or repeat with new
    // content), and it must replace what we have. Later events and plain
    // responses keep the stale guard below.
    if (authoritative && nextRevision <= lastKnownRevision) lastKnownRevision = -1;
    if (nextRevision < lastKnownRevision) return;
    lowerRevisionPolls = 0;
    if (nextRevision === lastKnownRevision) {
        // Same revision: only video telemetry moved (quiet update server-side).
        if (nextState.overlay?.video) {
            videoState = adoptVideoState(nextState.overlay.video, serverNow);
            if (state?.overlay) state = { ...state, overlay: { ...state.overlay, video: { ...nextState.overlay.video } } };
            renderVideoHud();
            syncPanelPreview();
            renderMultiview();
        }
        return;
    }
    const previousVideo = state?.overlay?.video;
    const nextVideo = nextState.overlay?.video;
    if (previousVideo?.sessionId !== nextVideo?.sessionId || previousVideo?.sourceId !== nextVideo?.sourceId) {
        videoStateEtag = "";
    }
    if (pendingOverlayPatches.size > 0) {
        nextState.overlay = overlayWithPendingPatches(nextState.overlay);
    }
    renderState(nextState);
}

function startFallbackPolling() {
    if (fallbackPolling) return;
    fallbackPolling = true;
    const poll = async () => {
        if (!fallbackPolling) return;
        const result = await loadState({ polling: true });
        if (!fallbackPolling) return;
        const features = performanceOptionsFor(normalizePerformance(state?.overlay?.performanceMode), state?.settings);
        let delay = document.hidden ? 2500 : features.fastUpdates ? 260 : 650;
        // NET-03: server down/unreachable backs off exponentially with
        // jitter (cap 5 s) instead of hammering every 260 ms; the
        // first success returns to the normal cadence.
        if (!result) {
            delay = Math.min(5000, delay * 2 ** Math.min(4, pollFailureCount))
                * (0.8 + Math.random() * 0.4);
        }
        pollTimer = window.setTimeout(poll, delay);
    };
    pollTimer = window.setTimeout(poll, 250);
}

function stopFallbackPolling() {
    fallbackPolling = false;
    window.clearTimeout(pollTimer);
    pollTimer = null;
}

// The server sends a named `ping` every 15 s; 35 s without any event
// means the stream is frozen half-open (no error fires), so drop to
// polling and reconnect from scratch.
function armSseWatchdog(source) {
    window.clearTimeout(sseWatchdogTimer);
    sseWatchdogTimer = window.setTimeout(() => {
        if (eventSource !== source) return;
        sseConnected = false;
        sseFirstStatePending = false;
        source.close();
        eventSource = null;
        startFallbackPolling();
        window.clearTimeout(sseRetryTimer);
        sseRetryTimer = window.setTimeout(connectEventStream, 2000);
    }, 35000);
}
function noteSseActivity(source) {
    if (eventSource !== source) return;
    sseConnected = true;
    window.clearTimeout(sseFallbackTimer);
    stopFallbackPolling();
    armSseWatchdog(source);
}

function connectEventStream() {
    if (typeof window.EventSource !== "function") { startFallbackPolling(); return; }
    window.clearTimeout(sseRetryTimer);
    eventSource?.close();
    const source = new window.EventSource(
        `/api/events?client=panel&clientId=${encodeURIComponent(panelClientId)}`);
    eventSource = source;
    armSseWatchdog(source);
    source.addEventListener("open", () => {
        sseConnected = true;
        sseEverOpened = true;
        sseFirstStatePending = true;
        window.clearTimeout(sseFallbackTimer);
        armSseWatchdog(source);
        // Polling stops on the first event, not on open: a stream that
        // opens then freezes must not silence the fallback.
    });
    source.addEventListener("state", (event) => {
        noteSseActivity(source);
        const authoritative = sseFirstStatePending;
        sseFirstStatePending = false;
        try { applyStreamedState(JSON.parse(event.data), { authoritative }); } catch (_) { /* next snapshot heals */ }
    });
    source.addEventListener("video", (event) => {
        noteSseActivity(source);
        try {
            const payload = JSON.parse(event.data);
            applyStreamedState({ revision: payload.revision, overlay: { video: payload.video } },
                { serverNow: payload.serverNow });
        } catch (_) { /* next snapshot heals */ }
    });
    source.addEventListener("ping", (event) => {
        noteSseActivity(source);
        try { noteServerNow(JSON.parse(event.data)?.serverTime); } catch (_) { /* keepalive only */ }
    });
    source.addEventListener("error", () => {
        sseConnected = false;
        if (!sseEverOpened) {
            window.clearTimeout(sseWatchdogTimer);
            // Backend without SSE (PowerShell 404s): stop hammering the route,
            // poll as before, and probe again in a minute (e.g. Rust took over).
            source.close();
            if (eventSource === source) eventSource = null;
            startFallbackPolling();
            sseRetryTimer = window.setTimeout(connectEventStream, 60000);
            return;
        }
        // Stream dropped: EventSource reconnects by itself; only fall back to
        // polling if it stays down, and stop again as soon as it reopens.
        window.clearTimeout(sseFallbackTimer);
        sseFallbackTimer = window.setTimeout(() => { if (!sseConnected) startFallbackPolling(); }, 4000);
        if (source.readyState === window.EventSource.CLOSED) {
            sseRetryTimer = window.setTimeout(connectEventStream, 10000);
        }
    });
}

// Patch-only write: the server (update.rs state_post) applies just the
// fields present in `overlay`, so sending the whole local overlay
// would resurrect a cover/lower third the phone just hid. The
// optimistic apply happens at click time; the request runs in the
// presentation queue and carries only the changed fields.
function prepareOverlayPatch(patch) {
    const { expectedStudyMaterialIndex, ...overlayPatch } = patch;
    const previousOverlay = state.overlay || {};
    const optimisticOverlay = { ...previousOverlay, ...overlayPatch };
    delete optimisticOverlay.speaker;
    state = { ...state, overlay: optimisticOverlay };
    renderSpeakerSlots();
    renderActionState();
    const prepared = { overlayPatch, expectedStudyMaterialIndex, previousOverlay };
    pendingOverlayPatches.add(prepared);
    return prepared;
}

async function saveOverlayNow(prepared) {
    const { overlayPatch, expectedStudyMaterialIndex, previousOverlay } = prepared;
    const body = JSON.stringify(expectedStudyMaterialIndex === undefined
        ? { overlay: overlayPatch }
        : { overlay: overlayPatch, expectedStudyMaterialIndex });
    try {
        const responseState = await request("/api/state", { method: "POST", body });
        const nextState = requireStatePayload({ state: responseState });
        pendingOverlayPatches.delete(prepared);
        nextState.overlay = overlayWithPendingPatches(nextState.overlay);
        renderState(nextState);
        return nextState;
    }
    catch (error) {
        pendingOverlayPatches.delete(prepared);
        // Roll back only fields still holding our optimistic value (a
        // newer patch or a streamed state may have replaced them),
        // then heal from the server before the next queued action.
        if (state?.overlay) {
            const rolledBack = { ...state.overlay };
            for (const key of Object.keys(overlayPatch)) {
                if (rolledBack[key] !== overlayPatch[key]) continue;
                if (key in previousOverlay) rolledBack[key] = previousOverlay[key];
                else delete rolledBack[key];
            }
            state = { ...state, overlay: rolledBack };
            renderSpeakerSlots();
            renderActionState();
        }
        setConnection("error", error.message);
        notify(error, "error");
        await loadState({ force: true });
        return null;
    }
}

function saveOverlay(patch) {
    if (!state) return Promise.resolve(null);
    const prepared = prepareOverlayPatch(patch);
    return enqueuePresentation(() => saveOverlayNow(prepared));
}

async function sendOutputActionNow(action, extra = {}) {
    const hidingPartId = action === "hide" && state?.overlay?.visible
        && state.overlay.mode === "part"
        ? String(state.overlay.activePartId || state.overlay.selectedPartId || "") : "";
    const hidingInsertion = Boolean(hidingPartId
        && state?.operation?.timeline?.insertion?.insertedItemId === hidingPartId);
    try {
        // No separate video-stop round trip first: the server stops
        // the video atomically inside the same command/revision
        // (speaker-set only when a card enters the air), so one
        // request + one SSE frame confirms the click.
        const endpoint = action === "speaker-set" ? "/api/speaker" : "/api/action";
        const requestAction = action === "speaker-set" ? "set" : action;
        const payload = await request(endpoint, { method: "POST", body: JSON.stringify(commandBody({ action: requestAction, ...extra })) });
        const nextState = renderCommandAck(payload);
        if (action === "part") {
            // An inserted part does not pre-select its successor:
            // hiding it returns to the paused segment.
            if (nextState?.operation?.timeline?.insertion?.insertedItemId
                !== (extra.partId || nextState.overlay?.activePartId)) {
                autoSelectNextAfterPartShown(extra.partId
                    || nextState.overlay?.activePartId || nextState.overlay?.selectedPartId);
            }
        } else if (hidingPartId) {
            if (hidingInsertion) preselectTimelineItem("");
            else autoSelectNextAfterPartHidden(hidingPartId);
        }
        return nextState;
    }
    catch (error) {
        setConnection("error", error.message);
        notify(error, "error");
        return null;
    }
}

function sendOutputAction(action, extra = {}) {
    return enqueuePresentation(() => sendOutputActionNow(action, extra));
}

// Shortcut to the "Parte selecionada" scene, placed on the timeline: show the prepared part,
// and hide it again when the speaker starts (which is what starts that part's clock).
function renderTimelineNextPart(timelineEnabled) {
    const button = elements.timelineNextPart;
    if (!button) return;
    const step = nextTimelineStep();
    button.hidden = !timelineEnabled;
    button.disabled = !state?.meeting;
    button.setAttribute("aria-pressed", "false");
    button.classList.remove("is-active");
    button.textContent = step.label;
    button.title = step.label;
}

async function togglePresentationNow(mode, coverDisplay) {
    if (mode === "part" && state?.overlay?.visible && state.overlay.mode === "part"
        && state.overlay.activePartId
        && state.overlay.selectedPartId !== state.overlay.activePartId) {
        // Atualizar: swap the shown part only, no timeline booking.
        const part = getSelectedPart();
        const resource = resourceForPart(part);
        const showQr = state?.settings?.qrInPartEnabled !== false && (state?.settings?.partQrIds || []).includes(part?.id);
        const shown = await sendOutputActionNow("part", {
            partId: part?.id || "",
            studyMaterialIndex: 0,
            resource: resource && showQr
                ? { label: resource.label, title: resource.title, subtitle: resource.subtitle, url: resource.url, caption: resource.caption }
                : { label: "", title: "", subtitle: "", url: "", caption: "" },
            displayOnly: true
        });
        if (shown) notifyKey("partOnAir", "Parte no ar");
        return shown;
    }
    const sameCover = mode !== "cover" || !coverDisplay
        || (state?.overlay?.coverDisplay || state?.settings?.coverDisplayMode || "cover-yeartext") === coverDisplay;
    if (state?.overlay?.visible && state.overlay.mode === mode && sameCover) {
        const hidden = await sendOutputActionNow("hide");
        if (hidden) notifyKey("presentationHidden", "Apresentação ocultada");
        return hidden;
    }
    let outputExtra = mode === "cover" && coverDisplay ? { coverDisplay } : {};
    if (mode === "part") {
        const part = getSelectedPart();
        const materialResources = resourcesForPart(part);
        const requestedMaterialIndex = Number(state?.overlay?.studyMaterialIndex) || 0;
        const resource = materialResources.find((item) => item.materialIndex === requestedMaterialIndex) || resourceForPart(part);
        const showQr = state?.settings?.qrInPartEnabled !== false && (state?.settings?.partQrIds || []).includes(part?.id);
        outputExtra = {
            partId: part?.id || "",
            studyMaterialIndex: resource?.materialIndex || 0,
            resource: resource && showQr
                ? { label: resource.label, title: resource.title, subtitle: resource.subtitle, url: resource.url, caption: resource.caption }
                : { label: "", title: "", subtitle: "", url: "", caption: "" }
        };
    }
    const shown = await sendOutputActionNow(mode, outputExtra);
    if (!shown) return null;
    const outputNotice = mode === "cover"
        ? ["coverOnAir", "Capa no ar"]
        : mode === "part"
            ? ["partOnAir", "Parte no ar"]
            : mode === "qr"
                ? ["qrOnAirToast", "Código QR no ar"]
                : ["timerOnAir", "Relógio no ar"];
    notifyKey(outputNotice[0], outputNotice[1]);
    return shown;
}

function togglePresentation(mode, coverDisplay) {
    return enqueuePresentation(() => togglePresentationNow(mode, coverDisplay));
}

// Study-material rotation (Materiais múltiplos do estudo = Automático):
// while a part with several study materials is on air (part or QR
// scene), advance the shown material every N seconds. Manual mode
// keeps the operator's pick. Any manual change of part/material
// resets the clock so rotation never fights the operator.
let studyRotationKey = "";
let studyRotationAt = 0;
// Leader lease: with two panel tabs open only one advances the
// rotation. A visible tab steals the lease from a hidden/throttled
// leader (background timers can stall to 1/min), and the server
// guard (expectedStudyMaterialIndex) makes a double advance
// impossible even across browsers.
const studyRotationTabId = Math.random().toString(36).slice(2);
// Per-page identity for the server audio election: exactly one panel
// tab/window owns preview audio when no overlay is connected.
const panelClientId = "panel-" + Math.random().toString(36).slice(2, 14);
function studyRotationIsLeader() {
    const now = Date.now();
    const visible = document.visibilityState === "visible";
    try {
        const lease = JSON.parse(localStorage.getItem("mp-rotation-leader") || "null");
        const mine = lease?.id === studyRotationTabId;
        const fresh = lease && now - lease.at < 3500;
        if (fresh && !mine && (lease.visible || !visible)) return false;
        if (fresh && !mine && !lease.visible && visible && now - lease.at < 1500) return false;
        localStorage.setItem("mp-rotation-leader",
            JSON.stringify({ id: studyRotationTabId, at: now, visible }));
        return true;
    } catch {
        return true; // no storage: server guard still prevents doubles
    }
}
function studyRotationTick() {
    if (document.hidden) return;
    if (!studyRotationIsLeader()) return;
    const settings = state?.settings || {};
    if (settings.studyMaterialRotationMode !== "auto") { studyRotationKey = ""; return; }
    if (!state?.overlay?.visible || !["part", "qr"].includes(state.overlay.mode)) {
        studyRotationKey = ""; return;
    }
    // Rotation acts on the part ON AIR, never the merely selected
    // one (selecting != updating).
    const part = (state.meeting?.program || [])
        .find((item) => item.id === state.overlay.activePartId);
    const materials = part ? resourcesForPart(part) : [];
    if (materials.length < 2) { studyRotationKey = ""; return; }
    const currentIndex = Number(state.overlay.studyMaterialIndex) || 0;
    const key = `${part.id}|${state.overlay.mode}|${currentIndex}`;
    const seconds = Math.max(2, Math.min(120, Number(settings.studyMaterialRotationSeconds) || 5));
    if (key !== studyRotationKey) {
        studyRotationKey = key;
        studyRotationAt = Date.now();
        return;
    }
    if (Date.now() - studyRotationAt < seconds * 1000) return;
    const next = materials.find((item) => item.materialIndex > currentIndex) || materials[0];
    studyRotationKey = "";
    const simple = settings.qrDisplayMode === "simple";
    saveOverlay({ studyMaterialIndex: next.materialIndex || 0,
        expectedStudyMaterialIndex: currentIndex, resource: {
        label: simple ? "" : next.label,
        title: next.title,
        subtitle: simple ? "" : (next.subtitle || ""),
        url: next.url,
        caption: simple ? "" : next.caption
    } });
}
window.setInterval(studyRotationTick, 1000);

function toggleResource() {
    // Capture and validate the form at click time; decide show vs
    // hide at execution time, in queue order with the other actions.
    const wasQrVisible = Boolean(state?.overlay?.visible && state.overlay.mode === "qr");
    const selected = availableResources().find((resource) => resource.id === elements.resourceSource.value);
    const title = elements.resourceTitle.value.trim();
    const url = elements.resourceUrl.value.trim();
    let resourcePatch = null;
    if (title && /^https?:\/\//i.test(url)) {
        const simple = state?.settings?.qrDisplayMode === "simple";
        resourcePatch = {
            label: simple ? "" : (selected?.label || "Material para leitura"),
            title,
            subtitle: simple ? "" : (selected?.subtitle || "Aponte a câmera para abrir no site"),
            url,
            caption: simple ? "" : (selected?.caption || "Leia no site")
        };
    }
    else if (!wasQrVisible) {
        if (!title) notifyKey("titleRequired", "Informe o título do material.", "error");
        else notifyKey("validLinkRequired", "Informe um link válido começando com https://.", "error");
        return Promise.resolve(null);
    }
    return enqueuePresentation(async () => {
        if (!state) return null;
        if (state.overlay?.visible && state.overlay.mode === "qr") return togglePresentationNow("qr");
        if (!resourcePatch) return null;
        // A failed save must not put the previous resource on air.
        if (!await saveOverlayNow(prepareOverlayPatch({ resource: resourcePatch }))) return null;
        return togglePresentationNow("qr");
    });
}

function speakerSlotHasText(index) {
    const name = document.getElementById(`speakerName${index}`)?.value || "";
    const description = document.getElementById(`speakerDescription${index}`)?.value || "";
    const saved = state?.overlay?.speakers?.[index] || {};
    return Boolean(name.trim() || description.trim()
        || String(saved.name || "").trim() || String(saved.description || "").trim());
}
function toggleSpeaker(index) {
    // A blank slot is a white card on the TV: guide to the field
    // instead of airing it (the server filters blanks too).
    if (!getActiveSpeakerIndices().includes(index) && !speakerSlotHasText(index)) {
        notifyKey("lowerThirdEmpty",
            "Escreva o nome ou a descrição da lower third antes de exibir.", "error");
        document.getElementById(`speakerName${index}`)?.focus({ preventScroll: false });
        return Promise.resolve(null);
    }
    return enqueuePresentation(async () => {
        const wasActive = getActiveSpeakerIndices().includes(index);
        if (!wasActive && speakerDraftDirty.has(index)) await saveSpeakerNowInQueue(index);
        try {
            // Absolute set-state (computed inside the queue), never a
            // relative toggle: a retry cannot flip the card back.
            const current = getActiveSpeakerIndices();
            const indices = current.includes(index)
                ? current.filter((item) => item !== index)
                : [...current, index].sort((a, b) => a - b);
            const payload = await request("/api/speaker", { method: "POST", body: JSON.stringify(commandBody({ action: "set", indices })) });
            renderCommandAck(payload);
            const active = getActiveSpeakerIndices();
            if (active.includes(index)) notifyKey("lowerThirdOnAir", `Lower third ${index + 1} no ar`, "info", { index: index + 1 });
            else notifyKey("lowerThirdRemoved", "Lower third removida");
        }
        catch (error) {
            setConnection("error", error.message);
            notify(error, "error");
        }
    });
}

function showSelectedSpeakers() {
    const selected = [...speakerBatchSelection].sort((a, b) => a - b);
    const indices = selected.filter((index) => speakerSlotHasText(index));
    if (selected.length && !indices.length) {
        notifyKey("lowerThirdEmpty",
            "Escreva o nome ou a descrição da lower third antes de exibir.", "error");
        return Promise.resolve(null);
    }
    if (!indices.length) {
        notifyKey("selectLowerThird", "Selecione pelo menos uma lower third.", "error");
        return Promise.resolve(null);
    }
    return enqueuePresentation(async () => {
        const active = getActiveSpeakerIndices();
        const sameSelection = active.length === indices.length && active.every((index) => indices.includes(index));
        const result = await sendOutputActionNow("speaker-set", { indices: sameSelection ? [] : indices });
        if (!result) return null;
        if (sameSelection) notifyKey("lowerThirdsRemoved", "Lower thirds removidas");
        else notifyKey("lowerThirdsOnAir", `${indices.length} lower third${indices.length === 1 ? "" : "s"} no ar`, "info", { count: indices.length, suffix: indices.length === 1 ? "" : "s" });
        return result;
    });
}

function selectProgramPart(part) {
    if (!part) return;
    const patch = { selectedPartId: part.id, studyMaterialIndex: 0 };
    // Reflect the operator's selection before the server round trip completes.
    // This prevents a following QR/image click from acting on the previous part.
    state.overlay.selectedPartId = part.id;
    state.overlay.studyMaterialIndex = 0;
    renderPartPreview();
    renderMultiview();
    const resource = resourceForPart(part);
    const showQr = state?.settings?.qrInPartEnabled !== false && (state?.settings?.partQrIds || []).includes(part.id);
    patch.resource = resource && showQr
        ? { label: resource.label, title: resource.title, subtitle: resource.subtitle, url: resource.url, caption: resource.caption }
        : { label: "", title: "", subtitle: "", url: "", caption: "" };
    const onAirPart = Boolean(state?.overlay?.visible && state.overlay.mode === "part");
    if (onAirPart && state.overlay.activePartId !== part.id) {
        // Arrow/menu only selects while a part is on air (like lower
        // thirds): the OBS keeps showing the active part until the
        // operator presses Atualizar. Resource/material of the active
        // part must not change either, so patch selection only.
        saveOverlay({ selectedPartId: part.id });
        renderActionState();
        return;
    }
    saveOverlay(patch);
}

function movePart(direction) {
    const parts = state?.meeting?.program || [];
    if (!parts.length) return;
    const currentIndex = Math.max(0, parts.findIndex((part) => part.id === state.overlay.selectedPartId));
    const nextIndex = Math.min(parts.length - 1, Math.max(0, currentIndex + direction));
    selectProgramPart(parts[nextIndex]);
}

function markSpeakerDraft(index) {
    speakerDraftDirty.add(index);
    renderSpeakerSlots();
}

async function saveSpeakerNowInQueue(index) {
    // Built at execution time from the freshest speakers, so a queued
    // save never sends back a stale slot another device changed.
    const speakers = normalizeSpeakers(state.overlay.speakers, state.overlay.speaker);
    const slot = elements.speakerSlots[index];
    speakers[index] = {
        name: slot.querySelector('[data-speaker-field="name"]').value,
        description: slot.querySelector('[data-speaker-field="description"]').value,
        showDescription: slot.querySelector('[data-speaker-field="showDescription"]').checked
    };
    const saved = await saveOverlayNow(prepareOverlayPatch({ speakers }));
    if (saved) {
        speakerDraftDirty.delete(index);
        renderSpeakerSlots();
    }
    return saved;
}

function saveSpeakerNow(index) {
    if (!state) return Promise.resolve(null);
    return enqueuePresentation(() => saveSpeakerNowInQueue(index));
}

function parseDuration(value) {
    const normalized = String(value || "").trim().replace(",", ".");
    if (/^\d+(?::\d{1,2}){0,2}$/.test(normalized)) {
        const pieces = normalized.split(":").map(Number);
        if (pieces.length === 1) return pieces[0] * 60;
        if (pieces.length === 2) return pieces[0] * 60 + pieces[1];
        return pieces[0] * 3600 + pieces[1] * 60 + pieces[2];
    }
    return 0;
}

async function timerActionNow(action, value, options = {}) {
    // Resolve play/pause at execution time: two fast shortcut presses
    // must toggle twice, not send the same action twice.
    if (action === "playPause") action = state?.timer?.status === "running" ? "pause" : "start";
    try {
        const body = value === undefined ? { action } : { action, value };
        if (options.explicit) body.explicit = true;
        const payload = await request("/api/timer", { method: "POST", body: JSON.stringify(commandBody(body)) });
        renderCommandAck(payload);
        if (action === "start") notifyKey("clockStarted", "Relógio iniciado");
        if (action === "pause") notifyKey("clockPaused", "Relógio pausado");
        if (action === "reset") notifyKey("clockReset", "Relógio zerado");
    }
    catch (error) {
        setConnection("error", error.message);
        notify(error, "error");
    }
}

function timerAction(action, value, options) {
    return enqueuePresentation(() => timerActionNow(action, value, options));
}

async function refreshWeek(payload = {}) {
    const button = payload.week ? elements.loadWeek : elements.refreshCurrent;
    const previousLabel = button.textContent;
    button.disabled = true;
    button.textContent = uiText("refreshing", "Atualizando...");
    const loading = showLoading("Carregando semana", "Consultando os dados e preparando as imagens para o painel.", { scope: "week" });
    let completed = false;
    try {
        const result = await request("/api/refresh", { method: "POST", body: JSON.stringify(payload) });
        renderState(result.state);
        const finalState = await waitForPreparation(loading, result.state);
        renderState(finalState);
        notifyKey("programUpdated", "Programa atualizado");
        if (payload.force && payload.year && payload.week) {
            weekPickerDirty = false;
            // Re-warn after loading an atypical week; the own key bypasses
            // the 10s toast dedupe that swallowed the selection warning.
            notifySpecialWeek(specialDatesInWeek(payload),
                `special-week-loaded-${payload.year}-${payload.week}`);
        }
        completed = true;
    }
    catch (error) {
        if (error?.code === "liveMeeting" && !payload.confirmLive
            && !pendingConfirmAction && !elements.confirmDialog.open) {
            // Other week mid-meeting: nothing loaded yet; the operator
            // confirms (or not) with the meeting untouched.
            hideLoading(loading);
            pendingConfirmAction = () => {
                restoreConfirmLabels();
                void refreshWeek({ ...payload, confirmLive: true });
            };
            elements.confirmTitle.textContent = uiText("liveWeekLoadTitle", "Reunião em andamento");
            elements.confirmMessage.textContent = uiText("liveWeekLoadMessage",
                "Carregar outra semana agora troca o programa no meio da reunião. Continuar mesmo assim?");
            if (elements.confirmAction) {
                elements.confirmAction.textContent = uiText("liveWeekLoadAction", "Carregar outra semana");
            }
            if (elements.confirmCancel) {
                elements.confirmCancel.textContent = uiText("cancel", "Cancelar");
            }
            showDialog(elements.confirmDialog);
            elements.confirmDialog.addEventListener("close", () => {
                if (pendingConfirmAction) pendingConfirmAction = null;
                restoreConfirmLabels();
            }, { once: true });
            return;
        }
        setConnection("error", error.message);
        notify(error, "error", { duration: 12000, action: { label: uiText("retry", "Tentar novamente"), onClick: () => refreshWeek(payload) } });
        showLoadingError(loading, error);
    }
    finally {
        if (completed) hideLoading(loading);
        button.disabled = false;
        button.textContent = previousLabel;
    }
}

async function waitForPreparation(loading, initialState) {
    let currentState = initialState;
    const deadline = Date.now() + 180000;
    while (Date.now() < deadline) {
        const startup = currentState?.startup || {};
        updateLoadingProgress(startup.progress, startup.message);
        if (startup.status === "ready") return currentState;
        if (startup.status === "error") throw new Error(startup.message || uiText("weekLoadFailed", "Não foi possível carregar a semana."));
        await new Promise((resolve) => window.setTimeout(resolve, 260));
        if (sseConnected && isStateObject(state) && Number(state.revision || 0) >= Number(currentState.revision || 0)) {
            currentState = state;
            continue;
        }
        const nextState = await request("/api/state", { cache: "reload" });
        if (isStateObject(nextState)) {
            currentState = nextState;
            renderState(currentState);
        }
    }
    throw new Error(uiText("refreshTimeout", "A atualização demorou mais que o esperado. Tente novamente."));
}

async function saveSettings(patch, { propagateError = false } = {}) {
    state = { ...state, settings: { ...(state.settings || {}), ...patch } };
    applySettings(state.settings);
    const task = settingsSaveQueue.then(async () => {
        try {
            const settings = { ...(state.settings || {}) };
            const payload = await request("/api/settings", { method: "POST", body: JSON.stringify({ settings }) });
            if (!isStateObject(payload?.state)) throw new Error(uiText("invalidServerResponse", "Resposta inválida do servidor."));
            renderState(requireStatePayload(payload));
        }
        catch (error) {
            setConnection("error", error.message);
            notify(error, "error");
            if (propagateError) throw error;
        }
    });
    settingsSaveQueue = task.catch(() => null);
    return task;
}

function openProgramDialog(part = null, source = document.activeElement) {
    resetEditorForm(elements.programDialog.querySelector("form"));
    elements.programDialogTitle.textContent = part ? uiText("editPart", "Editar parte") : uiText("addPart", "Adicionar parte");
    elements.programEditId.value = part?.id || "";
    elements.programSection.value = part?.section || "TESOUROS DA PALAVRA DE DEUS";
    elements.programTitle.value = part?.title || "";
    elements.programTime.value = part?.duration || "";
    elements.programDetail.value = part?.detail || "";
    const display = part?.display || {};
    elements.programShowTitle.value = String(display.title !== false);
    elements.programShowDuration.value = String(display.duration !== false);
    elements.programShowDetail.value = String(display.detail !== false);
    elements.programShowImage.value = String(part ? display.image !== false : false);
    elements.programShowQr.value = String(display.qr === true || (state?.settings?.partQrIds || []).includes(part?.id));
    elements.programShowStudy.value = String(part ? display.study !== false : false);
    elements.programStudyBook.value = part?.study?.book || "";
    const studyChapter = part?.study?.chapter || "";
    elements.programStudyContext.value = [studyChapter, cleanStudyContext(part?.study?.subject, studyChapter)].filter(Boolean).join(" ");
    elements.programStudyTitle.value = part?.study?.title || "";
    elements.programImageFile.value = "";
    elements.programImageUrl.value = part?.imageSourceUrl || "";
    elements.programQrTitle.value = part?.resourceTitle || "";
    elements.programQrUrl.value = part?.resourceUrl || "";
    syncProgramEditorSources(part);
    updateProgramDialogPreview();
    showDialog(elements.programDialog, source);
    window.setTimeout(() => elements.programTitle.focus({ preventScroll: true }), 0);
}

function updateProgramDialogPreview() {
    window.clearTimeout(programPreviewTimer);
    programPreviewTimer = window.setTimeout(() => {
        elements.programPreviewTitle.textContent = elements.programShowTitle.value === "false" ? uiText("titleHidden", "Título oculto") : (elements.programTitle.value.trim() || uiText("partTitle", "Título da parte"));
        elements.programPreviewStudy.textContent = elements.programShowStudy.value === "false" ? "" : [elements.programStudyBook.value.trim(), elements.programStudyContext.value.trim(), elements.programStudyTitle.value.trim()].filter(Boolean).join(" · ");
        elements.programPreviewMeta.textContent = elements.programShowDuration.value === "false" ? "" : (elements.programTime.value.trim() ? `(${elements.programTime.value.trim()})` : "");
        elements.programPreviewDetail.textContent = elements.programShowDetail.value === "false" ? uiText("descriptionHidden", "Descrição oculta") : (elements.programDetail.value.trim() || uiText("descriptionPlaceholder", "A descrição aparecerá aqui."));
        renderProgramDialogPreviewMedia();
    }, 650);
}

function currentEditorPart() {
    const id = elements.programEditId.value;
    return id ? (state?.meeting?.program || []).find((part) => part.id === id) || null : null;
}

function syncProgramEditorSources(part = currentEditorPart()) {
    const resource = resourceForPart(part);
    const showImage = elements.programShowImage.value === "true";
    const showQr = elements.programShowQr.value === "true";
    elements.editorStudyFields.hidden = elements.programShowStudy.value !== "true";
    const hasImage = Boolean(part?.study?.imagePath || part?.imagePath);
    elements.programImageField.hidden = !showImage;
    elements.programImageUrlField.hidden = false;
    elements.programQrSource.hidden = !showQr;
    if (resource?.url && !elements.programQrUrl.value) {
        elements.programQrTitle.value = resource.title || "";
        elements.programQrUrl.value = resource.url || "";
    }
    renderProgramDialogPreviewMedia();
}

let programPreviewObjectUrl = "";
elements.programPreviewImage?.addEventListener("error", () => {
    // A missing or unreadable file must not leave a broken-image icon in the editor preview.
    elements.programPreviewImage.hidden = true;
    elements.programPreviewImage.removeAttribute("src");
    if (elements.programPreviewMedia) elements.programPreviewMedia.hidden = elements.programPreviewQrCard.hidden;
});
function renderProgramDialogPreviewMedia() {
    const showImage = elements.programShowImage.value === "true";
    const showQr = elements.programShowQr.value === "true";
    const file = elements.programImageFile.files?.[0];
    const editorPart = currentEditorPart();
    const qrUrl = elements.programQrUrl.value.trim() || resourceForPart(editorPart)?.url || "";
    const imageUrl = file ? URL.createObjectURL(file) : elements.programImageUrl.value.trim() || editorPart?.study?.imagePath || editorPart?.imagePath || "";
    if (programPreviewObjectUrl) URL.revokeObjectURL(programPreviewObjectUrl);
    programPreviewObjectUrl = file ? imageUrl : "";
    elements.programPreviewImage.hidden = !showImage || !imageUrl;
    if (elements.programPreviewImage.hidden) elements.programPreviewImage.removeAttribute("src");
    else elements.programPreviewImage.src = imageUrl;
    elements.programPreviewQr.replaceChildren();
    elements.programPreviewQrCard.hidden = true;
    elements.programPreviewQrTitle.textContent = elements.programQrTitle.value.trim() || uiText("materialForReading", "Material para leitura");
    elements.programPreviewQrUrl.textContent = qrUrl.length > 76 ? `${qrUrl.slice(0, 73)}...` : qrUrl;
    if (showQr && qrUrl && typeof window.qrcode === "function") {
        try {
            const code = window.qrcode(0, "M");
            code.addData(qrUrl);
            code.make();
            elements.programPreviewQr.innerHTML = code.createSvgTag(3, 0);
            elements.programPreviewQrCard.hidden = false;
        }
        catch (_) { /* The final overlay validates and renders the same URL. */ }
    }
    elements.programPreviewMedia.hidden = elements.programPreviewImage.hidden && elements.programPreviewQrCard.hidden;
}

function cleanStudyContext(value, chapter = "") {
    let context = String(value || "").trim().replace(/^(?:\d+\s*)+/, "").trim();
    const chapterValue = String(chapter || "").trim();
    if (chapterValue && context === chapterValue) context = "";
    return context;
}

function readImageForUpload(file) {
    return new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => {
            const source = String(reader.result || "");
            const image = new Image();
            image.onload = () => {
                const limit = 2400;
                const ratio = Math.min(1, limit / Math.max(image.naturalWidth || limit, image.naturalHeight || limit));
                const canvas = document.createElement("canvas");
                canvas.width = Math.max(1, Math.round((image.naturalWidth || limit) * ratio));
                canvas.height = Math.max(1, Math.round((image.naturalHeight || limit) * ratio));
                canvas.getContext("2d").drawImage(image, 0, 0, canvas.width, canvas.height);
                resolve(canvas.toDataURL("image/jpeg", 0.88));
            };
            image.onerror = () => reject(new Error("Não foi possível ler a imagem selecionada."));
            image.src = source;
        };
        reader.onerror = () => reject(new Error("Não foi possível ler a imagem selecionada."));
        reader.readAsDataURL(file);
    });
}

function openResourceDialog(resource = null, source = document.activeElement) {
    resetEditorForm(elements.resourceDialog.querySelector("form"));
    const isEdit = resource && String(resource.id).startsWith("custom-");
    elements.resourceDialogTitle.textContent = isEdit ? uiText("editResource", "Editar material") : uiText("addResource", "Adicionar material");
    elements.resourceEditId.value = isEdit ? resource.id : "";
    elements.resourceDialogLabel.value = isEdit ? resource.label : "Material para leitura";
    elements.resourceDialogName.value = isEdit ? resource.title : "";
    elements.resourceDialogSubtitle.value = isEdit ? resource.subtitle : "";
    elements.resourceDialogUrl.value = isEdit ? resource.url : "";
    elements.resourceDialogCaption.value = isEdit ? resource.caption : "Leia no site";
    showDialog(elements.resourceDialog, source);
    window.setTimeout(() => elements.resourceDialogName.focus({ preventScroll: true }), 0);
}

async function submitResourceDialog(event) {
    event.preventDefault();
    const form = event.currentTarget;
    if (form.getAttribute("aria-busy") === "true") return;
    const session = editorFormSessions.get(form);
    setFormFeedback(form);
    const title = elements.resourceDialogName.value.trim();
    const url = elements.resourceDialogUrl.value.trim();
    if (!title || !/^https?:\/\//i.test(url)) {
        setFormFeedback(form, uiText("resourceFieldsRequired", "Informe um título e um link válido começando com https://."));
        notifyKey("resourceFieldsRequired", "Informe um título e um link válido começando com https://.", "error");
        return;
    }
    const id = elements.resourceEditId.value || `custom-${Date.now().toString(36)}`;
    const item = { id, label: elements.resourceDialogLabel.value.trim() || "Material para leitura", title, subtitle: elements.resourceDialogSubtitle.value.trim(), url, caption: elements.resourceDialogCaption.value.trim() || "Leia no site" };
    const items = [...(state?.settings?.qrCustomItems || [])].filter((entry) => entry.id !== id);
    items.push(item);
    setFormBusy(form, true);
    try {
        await saveSettings({ qrCustomItems: items }, { propagateError: true });
        if (editorFormSessions.get(form) !== session || !elements.resourceDialog.open) return;
        closeDialog(elements.resourceDialog);
        window.setTimeout(() => {
            elements.resourceSource.value = id;
            syncResourceFields();
        }, 0);
        notifyKey(elements.resourceEditId.value ? "resourceEdited" : "resourceAdded", elements.resourceEditId.value ? "Material editado" : "Material adicionado");
    }
    catch (error) {
        if (editorFormSessions.get(form) !== session) return;
        setFormFeedback(form, friendlyError(error));
        notify(error, "error");
    }
    finally { if (editorFormSessions.get(form) === session) setFormBusy(form, false); }
}

function openResourceDeleteDialog() {
    const resource = selectedResource();
    if (!resource || !String(resource.id).startsWith("custom-")) return;
    pendingResourceDeleteId = resource.id;
    elements.confirmTitle.textContent = uiText("deleteResourceConfirm", "Excluir este material?");
    elements.confirmMessage.textContent = uiTextFormat("deleteResourceMessage", `“${resource.title}” será removido dos materiais QR personalizados.`, { title: resource.title });
    showDialog(elements.confirmDialog);
}

async function submitProgramDialog(event) {
    event.preventDefault();
    const form = event.currentTarget;
    if (form.getAttribute("aria-busy") === "true") return;
    const session = editorFormSessions.get(form);
    setFormBusy(form, true);
    setFormFeedback(form);
    const id = elements.programEditId.value;
    const action = id ? "update" : "add";
    try {
        const currentPart = action === "update" ? currentEditorPart() : null;
        const recognizedResource = resourceForPart(currentPart);
        const imageFile = elements.programImageFile.files?.[0];
        const imageUrl = elements.programImageUrl.value.trim();
        const qrTitle = elements.programQrTitle.value.trim();
        const qrUrl = elements.programQrUrl.value.trim() || recognizedResource?.url || "";
        const studyContext = cleanStudyContext(elements.programStudyContext.value, currentPart?.study?.chapter);
        if (elements.programShowQr.value === "true" && !qrUrl) throw new Error(uiText("qrMaterialRequired", "Para mostrar o QR, informe o link do material."));
        if (elements.programShowImage.value === "true" && !currentPart?.imagePath && !currentPart?.study?.imagePath && !imageFile && !imageUrl) throw new Error(uiText("imageMaterialRequired", "Para mostrar a imagem, escolha um arquivo ou informe o link da imagem."));
        if (imageUrl && !/^https?:\/\//i.test(imageUrl)) throw new Error(uiText("imageUrlInvalid", "O link da imagem deve começar com https://."));
        let imageData = "";
        if (imageFile) {
            if (!/^image\/(?:jpeg|png|webp)$/i.test(imageFile.type)) throw new Error(uiText("imageTypeInvalid", "Escolha uma imagem JPG, PNG ou WebP."));
            if (imageFile.size > 24 * 1024 * 1024) throw new Error(uiText("imageTooLarge", "A imagem deve ter no máximo 24 MB antes da otimização."));
            imageData = await readImageForUpload(imageFile);
        }
        if (editorFormSessions.get(form) !== session || !elements.programDialog.open) return;
        const payload = await request("/api/program", {
            method: "POST",
            body: JSON.stringify({
                action,
                id,
                section: elements.programSection.value,
                title: elements.programTitle.value,
                duration: elements.programTime.value,
                detail: elements.programDetail.value,
                display: {
                    title: elements.programShowTitle.value === "true",
                    duration: elements.programShowDuration.value === "true",
                    detail: elements.programShowDetail.value === "true",
                    image: elements.programShowImage.value === "true",
                    qr: elements.programShowQr.value === "true",
                    study: elements.programShowStudy.value === "true"
                },
                qr: {
                    title: qrTitle || recognizedResource?.title || "Material para leitura",
                    url: qrUrl,
                    custom: Boolean(qrUrl && (!recognizedResource || qrUrl !== recognizedResource.url || (qrTitle && qrTitle !== recognizedResource.title))),
                    subtitle: recognizedResource?.subtitle || "",
                    caption: recognizedResource?.caption || "Leia no site"
                },
                study: {
                    book: elements.programStudyBook.value,
                    context: studyContext,
                    title: elements.programStudyTitle.value
                },
                imageData,
                imageName: imageFile?.name || "",
                imageUrl: imageFile ? "" : imageUrl
            })
        });
        if (editorFormSessions.get(form) !== session || !elements.programDialog.open) return;
        if (!isStateObject(payload?.state)) throw new Error(uiText("invalidServerResponse", "Resposta inválida do servidor."));
        closeDialog(elements.programDialog);
        renderState(requireStatePayload(payload));
        const updatedPart = payload.state.meeting?.program?.find((part) => part.id === (id || payload.state.overlay?.selectedPartId));
        if (updatedPart && payload.state.overlay?.visible && updatedPart.id === payload.state.overlay.selectedPartId) {
            const updatedResource = resourceForPart(updatedPart);
            const qrEnabled = payload.state.settings?.qrInPartEnabled !== false && payload.state.settings?.partQrIds?.includes(updatedPart.id);
            await saveOverlay({ resource: qrEnabled && updatedResource?.url ? { label: updatedResource.label, title: updatedResource.title, subtitle: updatedResource.subtitle, url: updatedResource.url, caption: updatedResource.caption } : { label: "", title: "", subtitle: "", url: "", caption: "" } });
        }
        notifyKey(id ? "partEdited" : "partAdded", id ? "Parte editada" : "Parte adicionada");
    }
    catch (error) {
        if (editorFormSessions.get(form) !== session) return;
        setFormFeedback(form, friendlyError(error));
        notify(error, "error");
    }
    finally { if (editorFormSessions.get(form) === session) setFormBusy(form, false); }
}

function openDeleteDialog() {
    const part = getSelectedPart();
    if (!part) return;
    pendingDeleteId = part.id;
    elements.confirmTitle.textContent = uiText("deletePartConfirm", "Apagar esta parte?");
    elements.confirmMessage.textContent = uiTextFormat("deletePartMessage", `“${part.title}” será removida do programa local desta semana.`, { title: part.title });
    showDialog(elements.confirmDialog);
}

function openSettingsResetDialog(target) {
    const labels = {
        shortcuts: uiText("resetShortcutsLabel", "os atalhos"),
        layout: uiText("resetLayoutLabel", "a ordem e o tamanho do painel"),
        all: uiText("resetAllLabel", "todas as configurações")
    };
    if (!labels[target]) return;
    pendingSettingsReset = target;
    elements.confirmTitle.textContent = uiTextFormat("resetConfirm", `Redefinir ${labels[target]}?`, { label: labels[target] });
    elements.confirmMessage.textContent = target === "all"
        ? uiText("resetAllHonest", "Apaga já as preferências do painel, sem esperar o Aplicar. Preserva congregação, circuito e datas, perfis, QR personalizados, rede local/OBS, a semana carregada e os arquivos em cache.")
            + (settingsDraftDirty ? " " + uiText("resetDraftDiscarded", "Alterações ainda não aplicadas nesta janela serão descartadas.") : "")
        : target === "shortcuts"
            ? uiText("resetScopeShortcuts", "Só as teclas de atalho voltam ao padrão, como rascunho até o Aplicar.")
            : uiText("resetScopeLayout", "Só ordem, largura, altura, visibilidade e grade voltam ao padrão, como rascunho até o Aplicar.");
    showDialog(elements.confirmDialog);
}

const PAGE_DEFAULT_KEYS = {
    general: ["panelTheme", "panelScale", "overlayScale", "coverSourceMidweek",
        "coverSourceWeekend", "autoCoverDelaySeconds", "coverDisplayMode",
        "coverYearTextEnabled", "coverYearTextDelaySeconds", "coverYearTextManual", "updateChannel",
        "liveIndicatorStyle", "liveIndicatorPosition", "outputResolution",
        "panelVideoEngine", "overlayVideoEngine", "performanceOptions"],
    operation: ["nextCueBehavior", "timelineEnabled", "timelineAutomatic",
        "timelineOpeningSeconds", "openingCommentsSeconds", "closingCommentsSeconds",
        "timelineAutoPrepare", "timelineAutoStartOnHide", "timelineTimerStepEnabled",
        "timelineAutoStartMode", "meetingTimeSource", "meetingTimeManual",
        "timelineAutoStartLeadSeconds",
        "timelineSongCompletePercent",
        "timelinePrepareLeadSeconds", "timelinePrepareAfterHideSeconds",
        "timelineUnknownPolicy", "timelinePacingToleranceSeconds",
        "timelinePacingWarningSeconds", "multiviewEnabled", "preflightEnabled", "keepAwakeEnabled",
        "touchGestures", "touchLongPressMs", "touchSwipeThreshold", "waveformMarkers"],
    home: ["sectionVisibility", "sectionOrder", "sectionLayout", "sectionHeight",
        "gridColumns"],
    obs: ["lowerThirdLayout", "speakerPositions", "speakerSlotCount",
        "lowerThirdLongName", "lowerThirdTwoLayout", "qrPanelEnabled", "qrInPartEnabled", "qrSelectionMode",
        "qrDisplayMode", "studyMaterialRotationMode", "studyMaterialRotationSeconds",
        "qrPartIds", "partQrIds", "partImageHiddenIds", "partStudyDetailsIds"],
    // Identity/dates are the profile's (no page default on Congregação);
    // only the media/source options reset here.
    media: ["sourceOptions", "mediaDownloadEnabled", "videoQuality",
        "cacheWeeks", "cacheMaxGb"],
    shortcuts: ["shortcuts"]
};
function restorePageDefaults(page) {
    if (!settingsDraft || !PAGE_DEFAULT_KEYS[page]) return;
    const defaults = defaultPanelSettings();
    for (const key of PAGE_DEFAULT_KEYS[page]) {
        settingsDraft.settings[key] = cloneValue(defaults[key]);
    }
    if (page === "general") settingsDraft.performanceMode = "full";
    if (page === "obs") {
        settingsDraft.settings.sectionVisibility = {
            ...(settingsDraft.settings.sectionVisibility || {}), resource: true };
    }
    markSettingsDraft();
    syncSettingsDraftForm();
    notifyKey("pageDefaultsLoaded", "Padrões da página carregados; clique em Aplicar para confirmar.");
}

function applySettingsResetToDraft(target) {
    if (!settingsDraft) return;
    const defaults = defaultPanelSettings();
    if (target === "shortcuts") settingsDraft.settings.shortcuts = defaults.shortcuts;
    if (target === "layout") {
        settingsDraft.settings.sectionOrder = defaults.sectionOrder;
        settingsDraft.settings.sectionLayout = defaults.sectionLayout;
        settingsDraft.settings.sectionHeight = defaults.sectionHeight;
        settingsDraft.settings.sectionVisibility = defaults.sectionVisibility;
        settingsDraft.settings.gridColumns = defaults.gridColumns;
    }
    markSettingsDraft();
    syncSettingsDraftForm();
}

async function confirmDelete(event) {
    event.preventDefault();
    if (pendingConfirmAction) {
        const action = pendingConfirmAction;
        pendingConfirmAction = null;
        closeDialog(elements.confirmDialog);
        action();
        return;
    }
    if (pendingDiscardAction) {
        const discard = pendingDiscardAction;
        pendingDiscardAction = null;
        closeDialog(elements.confirmDialog);
        discard();
        return;
    }
    if (pendingSettingsReset) {
        const target = pendingSettingsReset;
        pendingSettingsReset = "";
        closeDialog(elements.confirmDialog);
        if (target === "all") {
            // The real server reset, not a draft simulation: one
            // semantics (profile fold included), applied now, and
            // the open draft resyncs from the returned state.
            try {
                const payload = await request("/api/settings", {
                    method: "POST",
                    body: JSON.stringify({ settings: { reset: "all" } })
                });
                const nextState = requireStatePayload(payload);
                renderState(nextState);
                resyncSettingsDraft(nextState);
                notifyKey("resetAllDone", "Preferências redefinidas no servidor.");
            } catch (error) {
                notify(error, "error");
            }
            return;
        }
        applySettingsResetToDraft(target);
        notifyKey("defaultsLoaded", "Padrões carregados; clique em Aplicar para confirmar");
        return;
    }
    if (pendingResourceDeleteId) {
        const id = pendingResourceDeleteId;
        pendingResourceDeleteId = "";
        try {
            await saveSettings({ qrCustomItems: (state?.settings?.qrCustomItems || []).filter((item) => item.id !== id) });
            closeDialog(elements.confirmDialog);
            notifyKey("resourceRemoved", "Material excluído");
        }
        catch (error) {
            notify(error, "error");
        }
        return;
    }
    try {
        const payload = await request("/api/program", { method: "POST", body: JSON.stringify({ action: "delete", id: pendingDeleteId }) });
        closeDialog(elements.confirmDialog);
        renderState(requireStatePayload(payload));
        notifyKey("partRemoved", "Parte apagada");
    }
    catch (error) {
        notify(error, "error");
    }
}

function isoWeekForDate(value) {
    // Pure UTC arithmetic on the calendar date: local noon/midnight mixes
    // (and DST) shifted the result by a week for whole years whose
    // Jan 1 is Fri/Sat/Sun (e.g. 2027-01-04 came out as 2027-W02).
    const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value || "");
    if (!match) return null;
    const date = new Date(Date.UTC(+match[1], +match[2] - 1, +match[3]));
    if (date.getUTCFullYear() !== +match[1] || date.getUTCMonth() !== +match[2] - 1
        || date.getUTCDate() !== +match[3]) return null;
    const weekday = date.getUTCDay() || 7;
    date.setUTCDate(date.getUTCDate() + 4 - weekday);
    const year = date.getUTCFullYear();
    const week = Math.ceil((((date - Date.UTC(year, 0, 1)) / 86400000) + 1) / 7);
    return { year, week };
}

function syncWeekPickerFields(meeting = state?.meeting) {
    if (!meeting?.year || !meeting?.week) return;
    elements.weekYear.value = meeting.year;
    elements.weekNumber.value = meeting.week;
    const monday = isoWeekMonday(meeting.year, meeting.week);
    // Assigning a calendar input re-renders its whole month grid (ui-kit
    // value setter), so skip the write when the week did not change.
    if (monday && elements.weekDate.value !== monday) elements.weekDate.value = monday;
}

function setWeekPickerMode(mode) {
    weekPickerMode = mode === "date" ? "date" : "number";
    elements.weekModeButtons.forEach((button) => {
        const active = button.dataset.weekMode === weekPickerMode;
        button.classList.toggle("is-active", active);
        button.setAttribute("aria-pressed", String(active));
    });
    elements.weekPanes.forEach((pane) => { pane.hidden = pane.dataset.weekPane !== weekPickerMode; });
    if (weekPickerMode === "date") { updateWeekDateResult(); void refreshCalendarMarks(); }
}

function positionWeekPicker() {
    const picker = document.querySelector(".week-picker");
    if (!picker?.hasAttribute("open")) return;
    const summary = picker.querySelector(":scope > [data-ui-trigger]");
    const viewportHeight = Math.floor(window.visualViewport?.height || window.innerHeight || 844);
    const bottom = Math.ceil(summary?.getBoundingClientRect().bottom || 142);
    const top = Math.max(12, Math.min(bottom + 8, viewportHeight - 172));
    picker.style.setProperty("--week-picker-top", `${top}px`);
    picker.style.setProperty("--week-picker-max-height", `${Math.max(160, viewportHeight - top - 12)}px`);
}

function updateWeekDateResult() {
    const identity = isoWeekForDate(elements.weekDate.value);
    const base = identity
        ? uiTextFormat("dateWeekResult", `A data escolhida pertence à semana ${identity.week} de ${identity.year}. A troca automática ocorre na segunda-feira.`, { week: identity.week, year: identity.year })
        : uiText("chooseDate", "Escolha uma data para identificar automaticamente a semana.");
    const special = identity ? specialDatesInWeek(identity) : [];
    elements.weekDateResult.textContent = special.length
        ? `${base} ${special.map(m => m.label).join(" ")}` : base;
}

function setupDragOrdering() {
    const orderedSections = () => [...elements.dockSections.querySelectorAll(":scope > .dock-section")];
    const visibleSections = () => orderedSections().filter(section => !section.hidden);

    const stopAutoScroll = () => {
        window.cancelAnimationFrame(reorderAutoScrollFrame);
        reorderAutoScrollFrame = null;
    };

    const animatePlaceholderChange = (before) => {
        window.requestAnimationFrame(() => animateDockChange(before, visibleSections(), { duration: 0.18, scale: false }));
    };

    const updatePlaceholder = (current, clientX, clientY) => {
        const candidates = visibleSections().filter(section => section !== current.section);
        if (!candidates.length || !current.placeholder?.isConnected) return;
        const scored = candidates.map((section) => {
            const rect = section.getBoundingClientRect();
            const dx = clientX < rect.left ? rect.left - clientX : clientX > rect.right ? clientX - rect.right : 0;
            const dy = clientY < rect.top ? rect.top - clientY : clientY > rect.bottom ? clientY - rect.bottom : 0;
            const centerX = rect.left + rect.width / 2;
            const centerY = rect.top + rect.height / 2;
            const centerBias = Math.hypot((clientX - centerX) / Math.max(rect.width, 1), (clientY - centerY) / Math.max(rect.height, 1));
            return { section, rect, score: (dx * dx) + (dy * dy) + centerBias };
        }).sort((a, b) => a.score - b.score);
        const target = scored[0];
        if (!target) return;
        const dockRect = elements.dockSections.getBoundingClientRect();
        const columns = Math.max(1, Number(elements.dockSections.dataset.effectiveColumns) || 1);
        const inTargetBand = clientY >= target.rect.top - 12 && clientY <= target.rect.bottom + 12;
        const useHorizontalAxis = columns > 1 && inTargetBand && target.rect.width < dockRect.width * 0.86;
        const after = useHorizontalAxis
            ? clientX >= target.rect.left + target.rect.width / 2
            : clientY >= target.rect.top + target.rect.height / 2;
        let anchor = target.section;
        if (after) {
            anchor = target.section.nextElementSibling;
            while (anchor && (anchor === current.placeholder || anchor === current.section)) {
                anchor = anchor.nextElementSibling;
            }
        }
        const dropKey = `${target.section.dataset.sectionId}:${after ? "after" : "before"}`;
        if (dropKey === current.dropKey) return;
        const before = captureDockPositions(candidates);
        current.dropKey = dropKey;
        elements.dockSections.insertBefore(current.placeholder, anchor);
        animatePlaceholderChange(before);
    };

    const runAutoScroll = () => {
        reorderAutoScrollFrame = null;
        const current = reorderState;
        if (!current?.active) return;
        const edge = Math.min(96, Math.max(64, window.innerHeight * 0.14));
        let velocity = 0;
        if (current.clientY < edge) velocity = -Math.ceil((edge - current.clientY) / 7);
        else if (current.clientY > window.innerHeight - edge) velocity = Math.ceil((current.clientY - (window.innerHeight - edge)) / 7);
        velocity = Math.max(-18, Math.min(18, velocity));
        if (!velocity) return;
        window.scrollBy(0, velocity);
        updatePlaceholder(current, current.clientX, current.clientY);
        reorderAutoScrollFrame = window.requestAnimationFrame(runAutoScroll);
    };

    const scheduleAutoScroll = () => {
        if (!reorderAutoScrollFrame) reorderAutoScrollFrame = window.requestAnimationFrame(runAutoScroll);
    };

    const finishReorder = (commit = true) => {
        const current = reorderState;
        if (!current) return;
        stopAutoScroll();
        const beforeSections = current.active ? [...visibleSections(), current.section] : [];
        const before = current.active ? captureDockPositions(beforeSections) : null;
        if (!commit && current.active) {
            current.placeholder?.remove();
            const nextId = current.originalOrder[current.originalIndex + 1];
            const originalAnchor = nextId
                ? elements.dockSections.querySelector(`:scope > .dock-section[data-section-id="${nextId}"]`)
                : null;
            elements.dockSections.insertBefore(current.section, originalAnchor);
        }
        else if (current.placeholder?.isConnected) {
            elements.dockSections.insertBefore(current.section, current.placeholder);
            current.placeholder.remove();
        }
        for (const property of ["position", "left", "top", "width", "height", "margin", "pointerEvents", "zIndex", "willChange", "transform"]) {
            current.section.style[property] = "";
        }
        current.section.classList.remove("is-dragging");
        document.body.classList.remove("is-reordering");
        current.handle.releasePointerCapture?.(current.pointerId);
        const sectionOrder = orderedSections().map(item => item.dataset.sectionId);
        const changed = commit && current.active && sectionOrder.join("|") !== current.originalOrder.join("|");
        reorderState = null;
        current.handle.focus({ preventScroll: true });
        if (current.active) {
            syncSectionNavigation();
            layoutDockMasonry(before);
        }
        if (changed) {
            saveSettings({ sectionOrder });
            notifyKey("sectionOrderSaved", "Ordem das seções salva");
        }
    };

    elements.dockSections.addEventListener("pointerdown", (event) => {
        const handle = event.target.closest(".section-drag-handle");
        if (!handle || event.button !== 0 || reorderState) return;
        const section = handle.closest(".dock-section");
        if (!section) return;
        event.preventDefault();
        handle.focus({ preventScroll: true });
        const originalOrder = orderedSections().map(item => item.dataset.sectionId);
        reorderState = {
            section,
            handle,
            startX: event.clientX,
            startY: event.clientY,
            clientX: event.clientX,
            clientY: event.clientY,
            active: false,
            pointerId: event.pointerId,
            placeholder: null,
            originalOrder,
            originalIndex: originalOrder.indexOf(section.dataset.sectionId),
            dropKey: ""
        };
        handle.setPointerCapture?.(event.pointerId);
    });

    elements.dockSections.addEventListener("keydown", (event) => {
        const handle = event.target.closest(".section-drag-handle");
        if (!handle || !["ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight", "Home", "End"].includes(event.key)) return;
        const section = handle.closest(".dock-section");
        const sections = visibleSections();
        const index = sections.indexOf(section);
        if (!section || index < 0) return;
        event.preventDefault();
        event.stopPropagation();
        const before = captureDockPositions(sections);
        if (event.key === "Home") elements.dockSections.insertBefore(section, sections[0]);
        else if (event.key === "End") elements.dockSections.append(section);
        else {
            const direction = ["ArrowUp", "ArrowLeft"].includes(event.key) ? -1 : 1;
            const target = sections[index + direction];
            if (!target) return;
            if (direction < 0) elements.dockSections.insertBefore(section, target);
            else elements.dockSections.insertBefore(section, target.nextElementSibling);
        }
        const sectionOrder = orderedSections().map(item => item.dataset.sectionId);
        syncSectionNavigation();
        layoutDockMasonry(before);
        saveSettings({ sectionOrder });
        notifyKey("sectionOrderSaved", "Ordem das seções salva");
        handle.focus({ preventScroll: true });
    });

    window.addEventListener("pointermove", (event) => {
        const current = reorderState;
        if (!current || event.pointerId !== current.pointerId) return;
        current.clientX = event.clientX;
        current.clientY = event.clientY;
        const distance = Math.hypot(event.clientX - current.startX, event.clientY - current.startY);
        if (!current.active && distance < 8) return;
        if (!current.active) {
            current.active = true;
            const sectionBox = current.section.getBoundingClientRect();
            current.pointerOffsetX = event.clientX - sectionBox.left;
            current.pointerOffsetY = event.clientY - sectionBox.top;
            current.fixedLeft = sectionBox.left;
            current.fixedTop = sectionBox.top;
            const placeholder = document.createElement("div");
            placeholder.className = "dock-placeholder";
            placeholder.dataset.size = current.section.dataset.size || "1";
            placeholder.style.setProperty("--section-span", current.section.style.getPropertyValue("--section-span") || "1");
            placeholder.style.gridRowEnd = `span ${Math.max(1, Number(current.section.dataset.heightRows) || 1)}`;
            current.placeholder = placeholder;
            elements.dockSections.insertBefore(placeholder, current.section);
            current.section.classList.add("is-dragging");
            document.body.classList.add("is-reordering");
            Object.assign(current.section.style, {
                position: "fixed",
                left: `${sectionBox.left}px`,
                top: `${sectionBox.top}px`,
                width: `${sectionBox.width}px`,
                height: `${sectionBox.height}px`,
                margin: "0",
                pointerEvents: "none",
                zIndex: "100",
                willChange: "transform"
            });
            document.body.append(current.section);
        }
        const dragX = event.clientX - current.pointerOffsetX - current.fixedLeft;
        const dragY = event.clientY - current.pointerOffsetY - current.fixedTop;
        current.section.style.transform = `translate3d(${dragX}px, ${dragY}px, 0) scale(1.012)`;
        updatePlaceholder(current, event.clientX, event.clientY);
        scheduleAutoScroll();
    });

    window.addEventListener("pointerup", (event) => {
        if (reorderState && event.pointerId === reorderState.pointerId) finishReorder(true);
    });
    window.addEventListener("pointercancel", (event) => {
        if (reorderState && event.pointerId === reorderState.pointerId) finishReorder(false);
    });
    window.addEventListener("keydown", (event) => {
        if (event.key === "Escape" && reorderState?.active) { event.preventDefault(); finishReorder(false); }
    });
}

function setupSectionResizing() {
    const applyPreviewSize = (section, size) => {
        const columns = Math.max(1, Number(elements.dockSections.dataset.effectiveColumns) || 1);
        const span = size === "full" ? columns : Math.max(1, Math.min(columns, Number(size) || 1));
        section.dataset.size = size;
        section.style.setProperty("--section-span", String(span));
    };

    const finishResize = () => {
        const current = sectionResizeState;
        if (!current) return;
        const sections = [...elements.dockSections.querySelectorAll(":scope > .dock-section")];
        const before = captureDockPositions(sections);
        current.handle.classList.remove("is-resizing");
        const requestedColumns = Math.max(1, Number(elements.dockSections.dataset.effectiveColumns) || 1);
        let finalSize = current.section.dataset.size;
        if (!current.didDrag) {
            const currentSpan = current.initial === "full" ? requestedColumns : Number(current.initial) || 1;
            finalSize = currentSpan >= requestedColumns ? "1" : String(currentSpan + 1);
            applyPreviewSize(current.section, finalSize);
        }
        sectionResizeState = null;
        if (finalSize !== current.initial) {
            layoutDockMasonry(before);
            const sectionLayout = { ...(state?.settings?.sectionLayout || {}), [current.section.dataset.sectionId]: finalSize };
            saveSettings({ sectionLayout });
            notify(`${uiText("sectionWith", "Seção com")} ${finalSize} ${uiText(finalSize === "1" ? "division" : "divisions", finalSize === "1" ? "divisão" : "divisões")}`);
        }
    };

    elements.dockSections.querySelectorAll(":scope > .dock-section").forEach((section) => {
        const handle = document.createElement("button");
        handle.type = "button";
        handle.className = "section-resize-handle";
        handle.title = uiText("resizeHint", "Arraste ou clique para alternar o tamanho");
        handle.setAttribute("aria-label", uiTextFormat("resizeSectionNamed", "Redimensionar seção {section}",
            { section: section.querySelector("h2")?.textContent?.trim() || section.dataset.sectionId || "" }));
        handle.setAttribute("aria-describedby", "sectionHandleHint");
        handle.innerHTML = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M5 4 2 8l3 4M11 4l3 4-3 4"/></svg>';
        section.append(handle);
        handle.dataset.uiShortcut = "← → Home End";
        handle.addEventListener("keydown", (event) => {
            if (!["ArrowLeft", "ArrowRight", "ArrowUp", "ArrowDown", "Home", "End"].includes(event.key)) return;
            event.preventDefault();
            event.stopPropagation();
            const columns = Math.max(1, Number(elements.dockSections.dataset.effectiveColumns) || 1);
            const currentSpan = section.dataset.size === "full" ? columns : Number(section.dataset.size) || 1;
            const nextSpan = event.key === "Home" ? 1
                : event.key === "End" ? columns
                : Math.max(1, Math.min(columns, currentSpan + (["ArrowRight", "ArrowDown"].includes(event.key) ? 1 : -1)));
            if (nextSpan === currentSpan && section.dataset.size !== "full") return;
            const before = captureDockPositions([...elements.dockSections.querySelectorAll(":scope > .dock-section")]);
            applyPreviewSize(section, String(nextSpan));
            layoutDockMasonry(before);
            const sectionLayout = { ...(state?.settings?.sectionLayout || {}), [section.dataset.sectionId]: String(nextSpan) };
            saveSettings({ sectionLayout });
            notify(`${uiText("sectionWith", "Seção com")} ${nextSpan} ${uiText(nextSpan === 1 ? "division" : "divisions", nextSpan === 1 ? "divisão" : "divisões")}`);
            handle.focus({ preventScroll: true });
        });
        handle.addEventListener("pointerdown", (event) => {
            event.preventDefault();
            event.stopPropagation();
            handle.focus({ preventScroll: true });
            const initial = section.dataset.size || "1";
            const columns = Math.max(1, Number(elements.dockSections.dataset.effectiveColumns) || 1);
            const gridStyle = getComputedStyle(elements.dockSections);
            const gap = Number.parseFloat(gridStyle.columnGap) || 18;
            const columnWidth = Math.max(48, (elements.dockSections.clientWidth - (gap * (columns - 1))) / columns);
            sectionResizeState = {
                section,
                handle,
                pointerId: event.pointerId,
                startX: event.clientX,
                initial,
                didDrag: false,
                columnStep: columnWidth + gap
            };
            handle.classList.add("is-resizing");
            handle.setPointerCapture?.(event.pointerId);
        });
    });

    window.addEventListener("pointermove", (event) => {
        const current = sectionResizeState;
        if (!current || event.pointerId !== current.pointerId) return;
        const delta = event.clientX - current.startX;
        current.didDrag = current.didDrag || Math.abs(delta) > 8;
        const requestedColumns = Math.max(1, Number(elements.dockSections.dataset.effectiveColumns) || 1);
        const initialSpan = current.initial === "full" ? requestedColumns : Number(current.initial) || 1;
        const columnDelta = current.didDrag ? Math.round(delta / Math.max(60, current.columnStep)) : 0;
        const nextSpan = Math.max(1, Math.min(requestedColumns, initialSpan + columnDelta));
        const nextSize = current.didDrag && current.initial === "full" && nextSpan === requestedColumns
            ? "full"
            : String(nextSpan);
        if (current.section.dataset.size !== nextSize) {
            const before = captureDockPositions([...elements.dockSections.querySelectorAll(":scope > .dock-section")]);
            applyPreviewSize(current.section, nextSize);
            layoutDockMasonry(before);
        }
    });
    window.addEventListener("pointerup", finishResize);
    window.addEventListener("pointercancel", () => {
        const current = sectionResizeState;
        if (!current) return;
        applyPreviewSize(current.section, current.initial);
        current.handle.classList.remove("is-resizing");
        sectionResizeState = null;
    });
}

function activeWeekPayload() {
    const meeting = state?.meeting;
    return meeting?.year && meeting?.week ? { year: meeting.year, week: meeting.week } : {};
}
elements.refreshCurrent.addEventListener("click", () => refreshWeek(activeWeekPayload()));
elements.startupRetry?.addEventListener("click", () => refreshWeek(activeWeekPayload()));
elements.openSearch?.addEventListener("click", (event) => openCommandPalette(event.currentTarget));
elements.openSearchRail?.addEventListener("click", (event) => openCommandPalette(event.currentTarget));
elements.commandPaletteInput?.addEventListener("input", scheduleCommandPaletteSearch);
// Pointer and keyboard share one active result: hovering moves the selection, so
// Enter always opens the item that looks highlighted (never two lit rows).
elements.commandPaletteResults?.addEventListener("pointermove", (event) => {
    if (event.pointerType === "touch") return;
    const result = event.target.closest?.("[data-command-index]");
    if (!result || !elements.commandPaletteResults.contains(result)) return;
    const index = Number(result.dataset.commandIndex);
    if (index !== commandPaletteIndex) {
        commandPaletteIndex = index;
        updateCommandPaletteActiveResult(false);
    }
});
elements.commandPaletteResults?.addEventListener("click", (event) => {
    const result = event.target.closest?.("[data-command-index]");
    if (!result || !elements.commandPaletteResults.contains(result)) return;
    activateCommandPaletteResult(commandPaletteResults[Number(result.dataset.commandIndex)]);
});
elements.commandPaletteForm?.addEventListener("submit", (event) => {
    event.preventDefault();
    const entry = commandPaletteResults[commandPaletteIndex >= 0 ? commandPaletteIndex : 0];
    if (entry) activateCommandPaletteResult(entry);
});
elements.commandPaletteClose?.addEventListener("click", () => closeDialog(elements.commandPaletteDialog));
elements.commandPaletteCancel?.addEventListener("click", () => closeDialog(elements.commandPaletteDialog));
elements.commandPaletteDialog?.addEventListener("keydown", (event) => {
    // Chrome consumes the first Escape to clear a search input; the palette
    // convention is Escape closes, like every other modal.
    if (event.key === "Escape") { event.preventDefault(); requestDialogClose(elements.commandPaletteDialog); return; }
    if (!commandPaletteResults.length || !["ArrowDown", "ArrowUp", "Home", "End", "PageDown", "PageUp"].includes(event.key)) return;
    // Home/End move the text caret while there is a query; they only
    // jump in the result list when the input is empty.
    if (["Home", "End"].includes(event.key) && elements.commandPaletteInput?.value) return;
    event.preventDefault();
    const last = commandPaletteResults.length - 1;
    if (event.key === "Home") commandPaletteIndex = 0;
    else if (event.key === "End") commandPaletteIndex = last;
    else if (event.key === "PageDown") commandPaletteIndex = Math.min(last, Math.max(0, commandPaletteIndex) + 5);
    else if (event.key === "PageUp") commandPaletteIndex = Math.max(0, commandPaletteIndex - 5);
    else {
        const step = event.key === "ArrowDown" ? 1 : -1;
        commandPaletteIndex = (commandPaletteIndex + step + commandPaletteResults.length) % commandPaletteResults.length;
    }
    updateCommandPaletteActiveResult();
});
elements.smartNextCue?.addEventListener("click", performNextCue);
elements.toggleMultiview?.addEventListener("click", toggleMultiviewPanel);
elements.openPreflight?.addEventListener("click", (event) => openPreflightDialog(event.currentTarget));
elements.timelineToggle?.addEventListener("click", () => {
    setTimelineCollapsed(elements.meetingTimeline?.dataset.collapsed !== "true");
});
elements.timelineReset?.addEventListener("click", () => sendOperationAction("timelineReset"));
elements.pendingAutomationCancel?.addEventListener("click", async (event) => {
    const kind = event.currentTarget.dataset.kind || "cover";
    if (await sendOperationAction("cancelPendingAutomation", { kind })) {
        notifyKey("pendingAutoCancelled", "Automação cancelada.", "success");
    }
});
elements.timelineNextPart?.addEventListener("click", runNextTimelineStep);
elements.multiviewTake?.addEventListener("click", () => {
    if (elements.multiviewTake.dataset.previewKind === "media" && typeof playSelectedMedia === "function") void playSelectedMedia();
    else togglePresentation("part");
});
elements.preflightRefresh?.addEventListener("click", refreshPreflight);
elements.preflightClose?.addEventListener("click", () => closeDialog(elements.preflightDialog));
elements.preflightCancel?.addEventListener("click", () => closeDialog(elements.preflightDialog));
elements.preflightForm?.addEventListener("submit", (event) => event.preventDefault());
elements.meetingModeButtons.forEach((button) => button.addEventListener("click", () => setMeetingMode(button.dataset.meetingMode)));
elements.meetingMode.addEventListener("change", () => setMeetingMode(elements.meetingMode.value));
elements.chooseWeekendSong?.addEventListener("click", event => void openWeekendSongPicker(event.currentTarget));
elements.weekendSongSearch?.addEventListener("input", () => renderWeekendSongList());
elements.weekendSongList?.addEventListener("keydown", (event) => {
    if (!["ArrowDown", "ArrowRight", "ArrowUp", "ArrowLeft", "Home", "End"].includes(event.key)) return;
    const radios = [...elements.weekendSongList.querySelectorAll('[role="radio"]')];
    const index = radios.indexOf(document.activeElement);
    if (index < 0 || !radios.length) return;
    event.preventDefault();
    const next = event.key === "Home" ? 0
        : event.key === "End" ? radios.length - 1
        : (index + (["ArrowDown", "ArrowRight"].includes(event.key) ? 1 : -1) + radios.length) % radios.length;
    weekendSongSelectedNumber = Number(radios[next].dataset.songNumber) || 0;
    renderWeekendSongList();
    updateWeekendSongPicker();
});
elements.weekendSongClear?.addEventListener("click", () => {
    weekendSongSelectedNumber = 0;
    renderWeekendSongList();
    updateWeekendSongPicker();
});
elements.weekendSongClose?.addEventListener("click", () => closeDialog(elements.weekendSongDialog));
elements.weekendSongCancel?.addEventListener("click", () => closeDialog(elements.weekendSongDialog));
elements.weekendSongForm?.addEventListener("submit", submitWeekendSongPicker);
elements.loadWeek.addEventListener("click", () => {
    const identity = weekPickerMode === "date" ? isoWeekForDate(elements.weekDate.value) : { year: Number(elements.weekYear.value), week: Number(elements.weekNumber.value) };
    if (!identity?.year || !identity?.week) { notifyKey("validWeekRequired", "Informe uma data ou uma semana válida.", "error"); return; }
    const special = specialDatesInWeek(identity);
    if (special.length) {
        // Visible confirmation before loading an atypical week, over the
        // still-open selector: cancelling returns to the untouched choice
        // (and leaves the warning as a notification); confirming closes
        // both and loads the captured identity.
        pendingSpecialWeek = { identity, marks: special, labels: special.map((mark) => mark.label) };
        document.getElementById("specialWeekMessage").textContent =
            `${special.map(m => m.label).join(" ")} ${uiText("specialWeekLoadAnyway", "Carregar esta semana mesmo assim?")}`;
        showDialog(document.getElementById("specialWeekDialog"), elements.loadWeek);
        return;
    }
    elements.weekPicker?._uiPopover?.close({ restoreFocus: false });
    // Explicit week load revalidates the official source (force), so
    // "Mostrar mídias" reflects that week instead of a stale snapshot.
    refreshWeek({ ...identity, force: true });
});
document.getElementById("specialWeekConfirm")?.addEventListener("click", () => {
    const pending = pendingSpecialWeek;
    pendingSpecialWeek = null;
    closeDialog(document.getElementById("specialWeekDialog"));
    elements.weekPicker?._uiPopover?.close({ restoreFocus: false });
    if (pending) refreshWeek({ ...pending.identity, force: true });
});
function cancelSpecialWeek() {
    const pending = pendingSpecialWeek;
    if (!pending) return;
    pendingSpecialWeek = null;
    // Selector stays open with the choice intact; own key so the warning
    // shows even if the selection toast fired seconds ago (10s dedupe).
    notifySpecialWeek(pending.marks || [],
        `special-week-cancel-${pending.identity.year}-${pending.identity.week}`);
}
for (const id of ["specialWeekCancel", "specialWeekClose"]) {
    document.getElementById(id)?.addEventListener("click", () => {
        closeDialog(document.getElementById("specialWeekDialog"));
        cancelSpecialWeek();
    });
}
// Escape/backdrop close the dialog without the buttons: same cancel.
document.getElementById("specialWeekDialog")?.addEventListener("close", cancelSpecialWeek);
elements.weekModeButtons.forEach((button) => button.addEventListener("click", () => setWeekPickerMode(button.dataset.weekMode)));
[elements.weekYear, elements.weekNumber, elements.weekDate].forEach((field) =>
    field.addEventListener("input", () => { weekPickerDirty = true; }));
[elements.weekYear, elements.weekNumber].forEach((field) =>
    field.addEventListener("change", () => {
        // Same immediate warning as the date mode, before any load.
        const identity = { year: Number(elements.weekYear.value),
            week: Number(elements.weekNumber.value) };
        if (!identity.year || !identity.week) return;
        const special = specialDatesInWeek(identity);
        const key = `${identity.year}-W${identity.week}|${special.map((m) => `${m.kind}:${m.date}`).join(",")}`;
        if (!special.length || specialWeekNotifiedFor === key) return;
        specialWeekNotifiedFor = key;
        notifySpecialWeek(special, `special-week-select-${key}`);
    }));
elements.weekDate.addEventListener("change", () => {
    weekPickerDirty = true;
    updateWeekDateResult();
    // Selecting an atypical date warns right away, before any load;
    // the confirmation screen comes on "Carregar semana".
    const identity = isoWeekForDate(elements.weekDate.value);
    if (!identity) return;
    const special = specialDatesInWeek(identity);
    const key = `${elements.weekDate.value}|${special.map((m) => `${m.kind}:${m.date}`).join(",")}`;
    if (!special.length || specialWeekNotifiedFor === key) return;
    specialWeekNotifiedFor = key;
    notifySpecialWeek(special, `special-week-select-${key}`);
});
elements.weekPicker?.addEventListener("ui-popover-open", () => {
    // Reopening starts from the active week again and refreshes the
    // atypical marks (assembly may only reach /api/calendar after boot).
    weekPickerDirty = false;
    syncWeekPickerFields();
    if (weekPickerMode === "date") updateWeekDateResult();
    void refreshCalendarMarks();
    window.requestAnimationFrame(positionWeekPicker);
});
window.visualViewport?.addEventListener("resize", positionWeekPicker);
window.visualViewport?.addEventListener("scroll", positionWeekPicker);
elements.visibilityToggle.addEventListener("change", () => {
    if (elements.visibilityToggle.checked) sendOutputAction(state?.overlay?.mode || "cover");
    else sendOutputAction("hide");
});
elements.timerVisibilityToggle.addEventListener("change", () => {
    const timerIsVisible = Boolean(state?.overlay?.visible) && state.overlay.mode === "timer";
    if (elements.timerVisibilityToggle.checked && !timerIsVisible) togglePresentation("timer");
    else if (!elements.timerVisibilityToggle.checked && timerIsVisible) sendOutputAction("hide");
});
elements.programVisibilityToggle.addEventListener("change", () => {
    const programIsVisible = Boolean(state?.overlay?.visible) && state.overlay.mode === "part";
    if (elements.programVisibilityToggle.checked && !programIsVisible) togglePresentation("part");
    else if (!elements.programVisibilityToggle.checked && programIsVisible) sendOutputAction("hide");
});
elements.speakersVisibilityToggle.addEventListener("change", async () => {
    const hasActiveSpeakers = getActiveSpeakerIndices().length > 0;
    if (elements.speakersVisibilityToggle.checked && !hasActiveSpeakers) await showSelectedSpeakers();
    else if (!elements.speakersVisibilityToggle.checked && hasActiveSpeakers) await sendOutputAction("speaker-set", { indices: [] });
    renderActionState();
});
elements.resourceVisibilityToggle.addEventListener("change", () => {
    const resourceIsVisible = Boolean(state?.overlay?.visible) && state.overlay.mode === "qr";
    if (elements.resourceVisibilityToggle.checked && !resourceIsVisible) toggleResource();
    else if (!elements.resourceVisibilityToggle.checked && resourceIsVisible) sendOutputAction("hide");
});
elements.coverDisplayButtons?.forEach((button) => button.addEventListener("click", () => togglePresentation("cover", button.dataset.coverDisplay)));
elements.showSelectedPart.addEventListener("click", () => togglePresentation("part"));
elements.showProgramPart.addEventListener("click", () => togglePresentation("part"));
elements.showTimer.addEventListener("click", () => togglePresentation("timer"));
elements.showResource.addEventListener("click", toggleResource);
elements.onAirPreviewJump.addEventListener("click", jumpToOnAirPanel);
elements.onAirRibbon.addEventListener("click", jumpToOnAirPanel);
elements.hideOverlay.addEventListener("click", async () => {
    if (await sendOutputAction("hide")) notifyKey("hideScreen", "Tela ocultada");
});
elements.previousPart.addEventListener("click", () => movePart(-1));
elements.nextPart.addEventListener("click", () => movePart(1));
elements.programSelect.addEventListener("change", () => selectProgramPart((state?.meeting?.program || []).find((part) => part.id === elements.programSelect.value)));
elements.programQrToggle.addEventListener("change", setProgramQrForSelected);
elements.programImageToggle.addEventListener("change", setProgramImageForSelected);
elements.programStudyToggle.addEventListener("change", setProgramStudyForSelected);
elements.resourceSource.addEventListener("change", () => { syncResourceFields(); toggleResourceContent(); });
elements.resourcePrevious.addEventListener("click", () => selectResourceByOffset(-1));
elements.resourceNext.addEventListener("click", () => selectResourceByOffset(1));
elements.resourceAdd.addEventListener("click", event => openResourceDialog(null, event.currentTarget));
elements.resourceEdit.addEventListener("click", event => openResourceDialog(selectedResource(), event.currentTarget));
elements.resourceDelete.addEventListener("click", openResourceDeleteDialog);
elements.addProgramPart.addEventListener("click", event => openProgramDialog(null, event.currentTarget));
elements.editProgramPart.addEventListener("click", event => openProgramDialog(getSelectedPart(), event.currentTarget));
elements.deleteProgramPart.addEventListener("click", openDeleteDialog);
[
    elements.programTitle, elements.programTime, elements.programDetail,
    elements.programShowTitle, elements.programShowDuration, elements.programShowDetail,
    elements.programStudyBook, elements.programStudyContext, elements.programStudyTitle
].forEach((field) => field.addEventListener("input", updateProgramDialogPreview));
[
    elements.programShowTitle, elements.programShowDuration, elements.programShowDetail,
    elements.programShowStudy
].forEach((field) => field.addEventListener("change", updateProgramDialogPreview));
elements.programShowImage.addEventListener("change", () => syncProgramEditorSources());
elements.programShowQr.addEventListener("change", () => syncProgramEditorSources());
elements.programShowStudy.addEventListener("change", () => syncProgramEditorSources());
elements.programImageFile.addEventListener("change", () => { syncProgramEditorSources(); updateProgramDialogPreview(); });
elements.programImageUrl.addEventListener("input", updateProgramDialogPreview);
elements.programQrUrl.addEventListener("input", updateProgramDialogPreview);
elements.programQrTitle.addEventListener("input", updateProgramDialogPreview);
elements.lowerThirdLayout.addEventListener("change", () => saveSettings({ lowerThirdLayout: elements.lowerThirdLayout.value }));
elements.speakerSlotCount.addEventListener("change", () => saveSettings({ speakerSlotCount: Number(elements.speakerSlotCount.value) }));
elements.lowerThirdLongName.addEventListener("change", () => saveSettings({ lowerThirdLongName: elements.lowerThirdLongName.value }));
elements.lowerThirdTwoLayout?.addEventListener("change", () => saveSettings({ lowerThirdTwoLayout: elements.lowerThirdTwoLayout.value }));
elements.themeToggle.addEventListener("click", () => saveSettings({ panelTheme: elements.themeToggle.dataset.nextTheme || "dark" }));
// More-menu proxies: click the hidden originals so ids, listeners and the
// history popover stay exactly as they were. The kit closes the menu and
// returns focus to the More trigger; for the history popover (whose own
// trigger is display:none) focus must land back on More when it closes.
let headerMoreReturnFocus = false;
// Narrow bar (<=599px): profile/search/settings live in the More menu as
// rich items; the originals stay in the bar, hidden by CSS, ids and
// listeners intact. The hidden attribute (not just CSS) keeps the kit's
// keyboard navigation off them at wider widths.
const narrowBarQuery = window.matchMedia("(max-width: 599px)");
function syncNarrowHeaderItems() {
    for (const item of document.querySelectorAll(".header-more-narrow")) {
        item.hidden = !narrowBarQuery.matches;
    }
}
narrowBarQuery.addEventListener?.("change", syncNarrowHeaderItems);
syncNarrowHeaderItems();
elements.headerMoreProfile?.addEventListener("click", () => document.getElementById("profileTrigger")?.click());
elements.headerMoreSearch?.addEventListener("click", () => elements.openSearch?.click());
elements.headerMoreSettings?.addEventListener("click", () => elements.openSettings?.click());
elements.headerMoreHistory?.addEventListener("click", () => {
    headerMoreReturnFocus = true;
    elements.historyTrigger?.click();
});
elements.headerMoreTheme?.addEventListener("click", () => elements.themeToggle?.click());
elements.headerMoreGuide?.addEventListener("click", () => elements.guideTrigger?.click());
document.querySelector(".notification-menu")?.addEventListener("ui-popover-close", () => {
    if (!headerMoreReturnFocus) return;
    headerMoreReturnFocus = false;
    elements.headerMoreTrigger?.focus({ preventScroll: true });
});
elements.openSettings.addEventListener("click", openSettingsDialog);
elements.openSettingsPanel.addEventListener("click", openSettingsDialog);
elements.closeSettings.addEventListener("click", () => requestDialogClose(elements.settingsDialog));
elements.cancelSettings.addEventListener("click", () => requestDialogClose(elements.settingsDialog));
elements.settingsForm.addEventListener("submit", applySettingsDialog);
elements.settingsNavButtons.forEach((button) => button.addEventListener("click", () => setSettingsPage(button.dataset.settingsPage)));
window.addEventListener("resize", syncSettingsNavIndicator);
elements.settingsDialog.addEventListener("change", syncSettingsDependents);
// Whole settings row is the target: clicking the title opens the selector
// (native label focus lands on the hidden source select) or toggles the switch.
elements.settingsDialog.addEventListener("click", (event) => {
    const label = event.target.closest?.(".settings-dialog-grid label, .settings-subcontrol");
    if (!label || event.target.closest("button, input, select, textarea, a, .ui-selector, .ui-switch, .settings-number-field")) return;
    const trigger = label.querySelector(".ui-selector-trigger:not(:disabled)");
    if (trigger) { event.preventDefault(); trigger.click(); return; }
    const toggle = label.querySelector(".ui-switch:not(:disabled)");
    if (toggle) { event.preventDefault(); toggle.click(); }
});
document.getElementById("settingsOpenProfiles")?.addEventListener("click", () => {
    closeDialog(elements.settingsDialog);
    openProfilesDialog();
});
elements.quickPerformanceMode.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.performanceMode = elements.quickPerformanceMode.value;
    settingsDraft.settings.performanceOptions = { ...performanceOptionsFor(settingsDraft.performanceMode, settingsDraft.settings) };
    syncSettingsDraftForm();
    markSettingsDraft();
});
function customizePerformance() {
    if (!settingsDraft) return;
    settingsDraft.performanceMode = "custom";
    settingsDraft.settings.performanceOptions = {
        animations: elements.performanceAnimations?.value || "full",
        onlineFonts: elements.performanceOnlineFonts ? elements.performanceOnlineFonts.value === "true" : true,
        fastUpdates: elements.performanceFastUpdates ? elements.performanceFastUpdates.value === "true" : true
    };
    elements.quickPerformanceMode.value = "custom";
    markSettingsDraft();
}
elements.performanceAnimations?.addEventListener("change", customizePerformance);
elements.performanceOnlineFonts?.addEventListener("change", customizePerformance);
elements.performanceFastUpdates?.addEventListener("change", customizePerformance);
elements.nextCueBehavior?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.nextCueBehavior = elements.nextCueBehavior.value === "air" ? "air" : "preview"; markSettingsDraft(); } });
elements.timelineEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineEnabled = elements.timelineEnabled.value === "true"; markSettingsDraft(); } });
elements.timelineAutomatic?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineAutomatic = elements.timelineAutomatic.value === "true"; markSettingsDraft(); } });
elements.timelineOpeningSeconds?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineOpeningSeconds = Math.max(30, Math.min(3600, Number(elements.timelineOpeningSeconds.value) || 300)); elements.timelineOpeningSeconds.value = String(settingsDraft.settings.timelineOpeningSeconds); markSettingsDraft(); } });
for (const [field, key, fallback] of [
    [elements.openingCommentsSeconds, "openingCommentsSeconds", 0],
    [elements.closingCommentsSeconds, "closingCommentsSeconds", 180]
]) {
    field?.addEventListener("change", () => {
        if (!settingsDraft) return;
        const raw = Number(field.value);
        settingsDraft.settings[key] = Math.max(0, Math.min(900,
            Number.isFinite(raw) ? raw : fallback));
        field.value = String(settingsDraft.settings[key]);
        markSettingsDraft();
    });
}
elements.timelineAutoPrepare?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineAutoPrepare = elements.timelineAutoPrepare.value === "true"; markSettingsDraft(); } });
elements.timelineTimerStepEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineTimerStepEnabled = elements.timelineTimerStepEnabled.value === "true"; markSettingsDraft(); } });
elements.timelineAutoStartMode?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineAutoStartMode = elements.timelineAutoStartMode.value === "true" ? "auto" : "off"; markSettingsDraft(); } });
elements.meetingTimeSource?.addEventListener("change", () => { const row = document.querySelector("#meetingTimeManualRow"); if (row) row.hidden = elements.meetingTimeSource.value !== "manual"; if (settingsDraft) { settingsDraft.settings.meetingTimeSource = elements.meetingTimeSource.value === "manual" ? "manual" : "hub"; markSettingsDraft(); } });
elements.meetingTimeManual?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.meetingTimeManual = /^\d{2}:\d{2}$/.test(elements.meetingTimeManual.value) ? elements.meetingTimeManual.value : ""; markSettingsDraft(); } });
elements.timelineAutoStartLeadSeconds?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineAutoStartLeadSeconds = Math.max(0, Math.min(3600, Number(elements.timelineAutoStartLeadSeconds.value) || 0)); elements.timelineAutoStartLeadSeconds.value = String(settingsDraft.settings.timelineAutoStartLeadSeconds); markSettingsDraft(); } });
elements.timelineAutoStartOnHide?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineAutoStartOnHide = elements.timelineAutoStartOnHide.value === "true"; markSettingsDraft(); } });
elements.mediaDownloadEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.mediaDownloadEnabled = elements.mediaDownloadEnabled.value === "true"; markSettingsDraft(); } });
elements.timelineSongCompletePercent?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineSongCompletePercent = Math.max(50, Math.min(100, Number(elements.timelineSongCompletePercent.value) || 90)); elements.timelineSongCompletePercent.value = String(settingsDraft.settings.timelineSongCompletePercent); markSettingsDraft(); } });
elements.timelinePrepareLeadSeconds?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelinePrepareLeadSeconds = Math.max(0, Math.min(300, Number(elements.timelinePrepareLeadSeconds.value) || 15)); elements.timelinePrepareLeadSeconds.value = String(settingsDraft.settings.timelinePrepareLeadSeconds); markSettingsDraft(); } });
elements.timelinePrepareAfterHideSeconds?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelinePrepareAfterHideSeconds = Math.max(0, Math.min(3600, Number(elements.timelinePrepareAfterHideSeconds.value) || 300)); elements.timelinePrepareAfterHideSeconds.value = String(settingsDraft.settings.timelinePrepareAfterHideSeconds); markSettingsDraft(); } });
elements.timelineUnknownPolicy?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.timelineUnknownPolicy = elements.timelineUnknownPolicy.value === "indeterminate" ? "indeterminate" : "exclude"; markSettingsDraft(); } });
elements.timelinePacingToleranceSeconds?.addEventListener("change", () => {
    if (!settingsDraft) return;
    const value = Math.max(5, Math.min(300, Number(elements.timelinePacingToleranceSeconds.value) || 30));
    settingsDraft.settings.timelinePacingToleranceSeconds = value;
    elements.timelinePacingToleranceSeconds.value = String(value);
    if (Number(settingsDraft.settings.timelinePacingWarningSeconds) < value) {
        settingsDraft.settings.timelinePacingWarningSeconds = value;
        elements.timelinePacingWarningSeconds.value = String(value);
    }
    markSettingsDraft();
});
elements.timelinePacingWarningSeconds?.addEventListener("change", () => {
    if (!settingsDraft) return;
    const minimum = Math.max(30, Number(settingsDraft.settings.timelinePacingToleranceSeconds) || 30);
    const value = Math.max(minimum, Math.min(1800, Number(elements.timelinePacingWarningSeconds.value) || 120));
    settingsDraft.settings.timelinePacingWarningSeconds = value;
    elements.timelinePacingWarningSeconds.value = String(value);
    markSettingsDraft();
});
elements.multiviewEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.multiviewEnabled = elements.multiviewEnabled.value === "true"; markSettingsDraft(); } });
elements.preflightEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.preflightEnabled = elements.preflightEnabled.value === "true"; markSettingsDraft(); } });
elements.keepAwakeEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.keepAwakeEnabled = elements.keepAwakeEnabled.value === "true"; markSettingsDraft(); } });
elements.touchGestures?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.touchGestures = elements.touchGestures.value === "true"; markSettingsDraft(); } });
elements.touchLongPressMs?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.touchLongPressMs = Math.max(500, Math.min(3000, Number(elements.touchLongPressMs.value) || 1000)); elements.touchLongPressMs.value = String(settingsDraft.settings.touchLongPressMs); markSettingsDraft(); } });
elements.touchSwipeThreshold?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.touchSwipeThreshold = Math.max(48, Math.min(180, Number(elements.touchSwipeThreshold.value) || 72)); elements.touchSwipeThreshold.value = String(settingsDraft.settings.touchSwipeThreshold); markSettingsDraft(); } });
elements.waveformMarkersSetting?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.waveformMarkers = elements.waveformMarkersSetting.value === "off" ? "off" : "auto"; markSettingsDraft(); } });
elements.quickPanelScale.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.panelScale = elements.quickPanelScale.value; applyPanelFontScale(elements.quickPanelScale.value); markSettingsDraft(); } });
elements.quickOverlayScale.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.overlayScale = elements.quickOverlayScale.value; markSettingsDraft(); } });
elements.quickPanelTheme.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.panelTheme = elements.quickPanelTheme.value; markSettingsDraft(); } });
elements.quickCacheWeeks.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.cacheWeeks = Number(elements.quickCacheWeeks.value); markSettingsDraft(); } });
elements.quickCacheMaxGb.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.cacheMaxGb = Number(elements.quickCacheMaxGb.value); markSettingsDraft(); } });
async function refreshCacheMeter() {
    try {
        const status = await request("/api/app/status");
        const used = status.cacheBytes / 1073741824;
        const total = status.cacheMaxBytes / 1073741824;
        const percent = total ? Math.round(used / total * 100) : 0;
        const fmt = value => value.toLocaleString(undefined, { maximumFractionDigits: 1 });
        elements.cacheStorageMeter.textContent = `${fmt(used)} GB ${uiText("ofTotal", "de")} ${fmt(total)} GB · ${percent}%${percent >= 85 ? ` — ${uiText("storageAlmostFull", "Espaço quase cheio")}` : ""}`;
    } catch { elements.cacheStorageMeter.textContent = "—"; }
}
elements.videoQuality.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.videoQuality = elements.videoQuality.value; markSettingsDraft(); } });
function syncUpdateChannelWarnings(channel) {
    document.getElementById("updateChannelWarning").hidden = channel !== "dev";
    document.getElementById("updateChannelAlphaWarning").hidden = channel !== "alpha";
}
document.getElementById("updateChannel")?.addEventListener("change", (event) => {
    const previous = settingsDraft?.settings?.updateChannel
        || state?.settings?.updateChannel || "stable";
    if (event.target.value === "alpha" && previous !== "alpha") {
        if (pendingConfirmAction || elements.confirmDialog.open) {
            // Never overwrite a pending confirmation: revert and keep it.
            event.target.value = previous;
            event.target._uiSelector?.sync();
            syncUpdateChannelWarnings(previous);
            return;
        }
        // Standard app confirmation (confirmDialog), never the
        // browser's native confirm. Revert first: cancel/Esc/backdrop
        // keep the previous channel; confirming applies Alpha.
        const select = event.target;
        select.value = previous;
        select._uiSelector?.sync();
        syncUpdateChannelWarnings(previous);
        pendingConfirmAction = () => {
            select.value = "alpha";
            select._uiSelector?.sync();
            syncUpdateChannelWarnings("alpha");
            if (settingsDraft) { settingsDraft.settings.updateChannel = "alpha"; markSettingsDraft(); }
        };
        elements.confirmTitle.textContent = uiText("updateChannelAlphaConfirmTitle", "Usar o canal Alpha?");
        elements.confirmMessage.textContent = uiText("updateChannelAlphaConfirm",
            "Usar o canal Alpha (mais novo, instável)? Ele pode quebrar sem aviso. Antes da primeira instalação o programa guarda um backup, e dá para voltar ao Estável depois.");
        showDialog(elements.confirmDialog);
        return;
    }
    syncUpdateChannelWarnings(event.target.value);
    if (settingsDraft) { settingsDraft.settings.updateChannel = event.target.value; markSettingsDraft(); }
});
elements.coverSourceMidweek.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.coverSourceMidweek = elements.coverSourceMidweek.value === "banner" ? "banner" : "publication"; markSettingsDraft(); } });
elements.coverSourceWeekend.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.coverSourceWeekend = elements.coverSourceWeekend.value === "banner" ? "banner" : "publication"; markSettingsDraft(); } });
elements.coverYearTextEnabled?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.coverYearTextEnabled = elements.coverYearTextEnabled.value === "true"; markSettingsDraft(); } });
elements.coverDisplayMode?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.coverDisplayMode = elements.coverDisplayMode.value; markSettingsDraft(); } });
elements.coverYearTextDelaySeconds?.addEventListener("input", () => { if (settingsDraft) { settingsDraft.settings.coverYearTextDelaySeconds = Math.max(3, Math.min(120, Number(elements.coverYearTextDelaySeconds.value) || 10)); markSettingsDraft(); } });
elements.coverYearTextManual?.addEventListener("input", () => { if (settingsDraft) { settingsDraft.settings.coverYearTextManual = elements.coverYearTextManual.value.slice(0, 400); markSettingsDraft(); } });
elements.outputResolution.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.outputResolution = elements.outputResolution.value; markSettingsDraft(); } });
elements.panelVideoEngine.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.panelVideoEngine = elements.panelVideoEngine.value; markSettingsDraft(); } });
elements.overlayVideoEngine.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.overlayVideoEngine = elements.overlayVideoEngine.value; markSettingsDraft(); } });
elements.sourceLanguage.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceLanguage = elements.sourceLanguage.value; markSettingsDraft(); } });
elements.officialFirst.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceOptions.officialFirst = elements.officialFirst.value === "true"; markSettingsDraft(); } });
elements.allowPlaylist.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceOptions.allowPlaylist = elements.allowPlaylist.value === "true"; markSettingsDraft(); } });
elements.jwLibraryMode.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceOptions.jwLibraryMode = elements.jwLibraryMode.value; markSettingsDraft(); } });
elements.cacheRevalidateHours.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceOptions.cacheRevalidateHours = Math.max(1, Math.min(720, Number(elements.cacheRevalidateHours.value) || 72)); markSettingsDraft(); } });
elements.wolCatalogMode.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceOptions.wolCatalogMode = elements.wolCatalogMode.value === "off" ? "off" : "suggest"; markSettingsDraft(); refreshWolCatalogStatus(); } });
elements.wolCatalogRefreshDays.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.sourceOptions.wolCatalogRefreshDays = Math.max(1, Math.min(30, Number(elements.wolCatalogRefreshDays.value) || 7)); markSettingsDraft(); } });
elements.refreshWolCatalog.addEventListener("click", refreshWolCatalog);
elements.quickAutoCoverDelay.addEventListener("input", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.autoCoverDelaySeconds = Math.max(0, Math.min(120, Number(elements.quickAutoCoverDelay.value) || 0));
    markSettingsDraft();
});
elements.qrPanelEnabled?.addEventListener("change", () => { if (settingsDraft) { const on = elements.qrPanelEnabled.value === "true"; settingsDraft.settings.qrPanelEnabled = on; settingsDraft.settings.sectionVisibility = { ...(settingsDraft.settings.sectionVisibility || {}), resource: on }; elements.sectionVisibilityFields.forEach((f) => { if (f.dataset.sectionVisibility === "resource") f.value = String(on); }); markSettingsDraft(); } });
elements.qrSelectionMode.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.qrSelectionMode = elements.qrSelectionMode.value;
    renderQrPartSettings();
    markSettingsDraft();
});
elements.qrDisplayMode.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.qrDisplayMode = elements.qrDisplayMode.value; markSettingsDraft(); } });
elements.qrInPartEnabled.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.qrInPartEnabled = elements.qrInPartEnabled.value === "true"; markSettingsDraft(); } });
elements.studyMaterialRotationMode.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.studyMaterialRotationMode = elements.studyMaterialRotationMode.value; markSettingsDraft(); } });
elements.studyMaterialRotationSeconds.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.studyMaterialRotationSeconds = Math.max(2, Math.min(120, Number(elements.studyMaterialRotationSeconds.value) || 5));
    elements.studyMaterialRotationSeconds.value = String(settingsDraft.settings.studyMaterialRotationSeconds);
    markSettingsDraft();
});
elements.sectionVisibilityFields.forEach((field) => field.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.sectionVisibility = { ...(settingsDraft.settings.sectionVisibility || {}), [field.dataset.sectionVisibility]: field.value === "true" };
    if (field.dataset.sectionVisibility === "resource") { settingsDraft.settings.qrPanelEnabled = field.value === "true"; if (elements.qrPanelEnabled) elements.qrPanelEnabled.value = field.value; }
    markSettingsDraft();
}));
elements.quickSpeakerSlotCount.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.speakerSlotCount = Number(elements.quickSpeakerSlotCount.value); markSettingsDraft(); } });
elements.quickLowerThirdLayout.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.lowerThirdLayout = elements.quickLowerThirdLayout.value;
    syncSettingsDependents();
    markSettingsDraft();
});
elements.quickLowerThirdLongName.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.lowerThirdLongName = elements.quickLowerThirdLongName.value; markSettingsDraft(); } });
elements.quickLowerThirdTwoLayout?.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.lowerThirdTwoLayout = elements.quickLowerThirdTwoLayout.value; markSettingsDraft(); } });
elements.quickSpeakerPositionFields.forEach((field) => field.addEventListener("change", () => {
    if (!settingsDraft) return;
    const positions = [...(settingsDraft.settings.speakerPositions || ["center", "center", "center", "center"] )];
    positions[Number(field.dataset.quickSpeakerPosition)] = field.value;
    settingsDraft.settings.speakerPositions = positions;
    markSettingsDraft();
}));
elements.gridColumns.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.gridColumns = Number(elements.gridColumns.value);
    updateSectionSizeFields();
    markSettingsDraft();
});
elements.liveIndicatorStyle.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.liveIndicatorStyle = elements.liveIndicatorStyle.value; markSettingsDraft(); } });
elements.liveIndicatorPosition.addEventListener("change", () => { if (settingsDraft) { settingsDraft.settings.liveIndicatorPosition = elements.liveIndicatorPosition.value; markSettingsDraft(); } });
elements.sectionSizeFields.forEach((field) => field.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.sectionLayout[field.dataset.sectionSize] = field.value;
    markSettingsDraft();
}));
elements.sectionHeightFields.forEach((field) => field.addEventListener("change", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.sectionHeight = { ...(settingsDraft.settings.sectionHeight || {}), [field.dataset.sectionHeight]: field.value };
    markSettingsDraft();
}));
elements.addShortcut.addEventListener("click", () => {
    if (!settingsDraft) return;
    settingsDraft.settings.shortcuts = [...(settingsDraft.settings.shortcuts || []), { id: `custom-${Date.now().toString(36)}`, action: "cover", key: "" }];
    markSettingsDraft();
    shortcutSignature = "";
    renderShortcutRows(settingsDraft.settings.shortcuts);
});
document.querySelectorAll("[data-restore-page]").forEach((button) =>
    button.addEventListener("click", () => restorePageDefaults(button.dataset.restorePage)));
elements.resetShortcuts.addEventListener("click", () => openSettingsResetDialog("shortcuts"));
elements.resetLayout.addEventListener("click", () => openSettingsResetDialog("layout"));
elements.resetAllSettings.addEventListener("click", () => openSettingsResetDialog("all"));
document.getElementById("exportBackup").addEventListener("click", async () => {
    try {
        const result = await request("/api/backup");
        const blob = new Blob([JSON.stringify(result.backup, null, 2)], { type: "application/json" });
        const link = document.createElement("a");
        link.href = URL.createObjectURL(blob);
        link.download = `meetingpanel-backup-${new Date().toISOString().slice(0, 10)}.json`;
        link.click();
        URL.revokeObjectURL(link.href);
        notifyKey("backupExported", "Backup exportado. Guarde o arquivo em local seguro.");
    } catch (error) { notify(error, "error"); }
});
document.getElementById("restoreBackup").addEventListener("click", () => document.getElementById("restoreBackupFile").click());
document.getElementById("restoreBackupFile").addEventListener("change", async event => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    try {
        const backup = JSON.parse(await file.text());
        const preview = await request("/api/backup/restore", { method: "POST", body: JSON.stringify({ backup }) });
        const summary = preview.summary || {};
        const when = summary.createdAt ? new Date(summary.createdAt).toLocaleDateString() : "?";
        const liveWarning = preview.liveReasons?.length
            ? ` ${uiText("restoreLiveWarning", "Há uma reunião em andamento; restaurar troca perfis e configurações mesmo assim.")}` : "";
        if (!confirm(`${uiText("restoreSummary", "Backup de")} ${when} · ${summary.mediaCount || 0} ${uiText("mediaCount", "mídias")}, ${summary.speakerCount || 0} ${uiText("speakerCount", "oradores")}. ${uiText("restoreReplaces", "Isto substitui as configurações atuais.")}${liveWarning}`)) return;
        const result = await request("/api/backup/restore", { method: "POST", body: JSON.stringify({ backup, confirm: true, confirmLive: true }) });
        if (result.state) { renderState(result.state); resyncSettingsDraft(result.state); }
        notify(uiText("backupRestored", "Configurações restauradas."), "success", {
            duration: 15000,
            action: {
                label: uiText("undo", "Desfazer"),
                onClick: async () => {
                    const undo = await request("/api/backup/undo", { method: "POST", body: "{}" });
                    if (undo.state) { renderState(undo.state); resyncSettingsDraft(undo.state); }
                    notifyKey("restoreUndone", "Restauração desfeita.");
                }
            }
        });
    } catch (error) { notify(error, "error"); }
});
document.getElementById("circuitSection").addEventListener("change", event => {
    if (settingsDraft) { settingsDraft.settings.circuitSection = event.target.value.trim().toUpperCase(); markSettingsDraft(); }
});
// Visit/convention/assembly dates use the kit calendar (see profile dates below).
// Enter in these fields searches; it must not submit the settings
// form (Aplicar + close) from inside a search box.
for (const [fieldId, buttonId] of [["congregationSearch", "congregationSearchBtn"], ["circuitSection", "congregationSearchBtn"]]) {
    document.getElementById(fieldId)?.addEventListener("keydown", (event) => {
        if (event.key !== "Enter") return;
        event.preventDefault();
        event.stopPropagation();
        if (fieldId === "congregationSearch") document.getElementById(buttonId)?.click();
        else event.target.dispatchEvent(new Event("change", { bubbles: true }));
    });
}
// Picking a congregation auto-fills its circuit (ex.: CE-015 A,
// FL-62-S nos EUA) from the official donate details via the server,
// and lists the possible assembly/convention options around it.
// Everything stays manual-editable: the circuit field/group above and
// the date fields below win over whatever was auto-filled, and a
// failed lookup changes nothing.
let circuitFetchToken = 0;
function applyCircuitDraft(section, group) {
    if (!settingsDraft || !section) return;
    settingsDraft.settings.circuitSection = section;
    settingsDraft.settings.circuitGroup = group || "";
    document.getElementById("circuitSection").value = section;
    document.querySelectorAll("[data-circuit-group]").forEach(button =>
        button.setAttribute("aria-pressed", String(button.dataset.circuitGroup === (group || ""))));
    markSettingsDraft();
}
function renderCircuitOptions(options) {
    const box = document.getElementById("circuitOptions");
    if (!box) return;
    box.replaceChildren();
    const addGroup = (titleKey, titleFallback, list, onPick, isPicked) => {
        if (!list?.length) return;
        const heading = document.createElement("p");
        heading.className = "circuit-options-heading";
        heading.textContent = uiText(titleKey, titleFallback);
        box.append(heading);
        list.forEach((option, index) => {
            const button = document.createElement("button");
            button.type = "button";
            button.className = "congregation-result";
            button.style.setProperty("--settings-row-index", String(index));
            if (isPicked(option)) button.classList.add("is-selected");
            const check = document.createElement("span");
            check.className = "congregation-check";
            check.setAttribute("aria-hidden", "true");
            check.innerHTML = '<svg viewBox="0 0 16 16"><path d="m3 8.5 3.2 3L13 4.5"/></svg>';
            const text = document.createElement("span");
            const range = option.endDate && option.endDate !== option.date
                ? `${dateLabel(option.date)} → ${dateLabel(option.endDate)}`
                : dateLabel(option.date);
            text.textContent = [option.label, range, option.venue].filter(Boolean).join(" · ");
            button.append(check, text);
            button.addEventListener("click", () => {
                onPick(option);
                box.querySelectorAll(".congregation-result").forEach(row =>
                    row.classList.toggle("is-selected", row === button));
            });
            box.append(button);
        });
    };
    addGroup("assemblyOptions", "Assembleia do circuito (toque para gravar a data no perfil)",
        options?.assemblies,
        option => {
            if (option.section) applyCircuitDraft(option.section, option.group || "");
            draftDateChange("assemblyDate", option.date);
            if (settingsDraft) syncProfileDateFields(settingsDraft.settings);
        },
        option => settingsDraft?.settings?.assemblyDate === option.date);
    addGroup("conventionOptions", "Congresso — opções possíveis (toque para gravar no perfil)",
        options?.conventions,
        option => {
            draftDateChange("conventionDate", option.date);
            if (settingsDraft) syncProfileDateFields(settingsDraft.settings);
        },
        option => settingsDraft?.settings?.conventionDate === option.date);
    if (options?.conventions?.length) {
        const note = document.createElement("p");
        note.className = "circuit-options-note";
        note.textContent = uiText("conventionOptionsNote",
            "O site oficial não diz qual fim de semana é o da sua congregação; confira e toque no seu. Dá para alterar ou limpar depois.");
        box.append(note);
    }
}
async function fetchCircuitOptions(item) {
    const status = document.getElementById("circuitAutoStatus");
    if (!item?.guid) return;
    const token = ++circuitFetchToken;
    if (status) status.textContent = uiText("circuitFetching", "Buscando o circuito no site oficial…");
    try {
        const name = item.formattedName || item.name || "";
        const result = await request(`/api/congregations?details=${encodeURIComponent(item.guid)}&name=${encodeURIComponent(name)}`);
        // Stale answer (another congregation picked meanwhile): drop it.
        if (token !== circuitFetchToken) return;
        if (settingsDraft?.settings?.congregation?.guid !== item.guid) return;
        if (settingsDraft && result.congregation) {
            Object.assign(settingsDraft.settings.congregation, {
                country: result.congregation.country || "",
                latitude: result.congregation.latitude ?? null,
                longitude: result.congregation.longitude ?? null,
            });
            markSettingsDraft();
        }
        if (result.circuit?.section) {
            applyCircuitDraft(result.circuit.section, result.circuit.group || "");
            if (status) status.textContent = uiTextFormat("circuitAutoFound",
                "Circuito {circuit} — veio do site oficial ao escolher a congregação. Pode alterar manualmente acima.",
                { circuit: result.circuit.name || result.circuit.section });
        } else if (status) {
            status.textContent = uiText("circuitAutoMissing",
                "O site oficial não informou o circuito desta congregação. Escolha uma assembleia abaixo ou informe manualmente.");
        }
        renderCircuitOptions(result.options);
    } catch (error) {
        if (token !== circuitFetchToken) return;
        if (status) status.textContent = error?.message
            || uiText("hubOffline", "Sem conexão com o site oficial. Confira a internet e tente de novo.");
    }
}
document.getElementById("circuitFetchBtn")?.addEventListener("click", () => {
    const current = settingsDraft?.settings?.congregation || state?.settings?.congregation;
    const status = document.getElementById("circuitAutoStatus");
    if (!current?.guid) {
        if (status) status.textContent = uiText("circuitPickFirst",
            "Escolha primeiro a congregação na busca acima.");
        return;
    }
    fetchCircuitOptions(current);
});
document.getElementById("congregationSearchBtn").addEventListener("click", async () => {
    const query = document.getElementById("congregationSearch").value.trim();
    const box = document.getElementById("congregationResults");
    const status = document.getElementById("congregationStatus");
    box.replaceChildren();
    box.classList.remove("is-collapsing");
    if (query.length < 3) return;
    for (let index = 0; index < 3; index += 1) {
        const skeleton = document.createElement("div");
        skeleton.className = "ui-skeleton ui-skeleton-row";
        skeleton.setAttribute("aria-hidden", "true");
        box.append(skeleton);
    }
    if (status) status.textContent = uiText("congregationSearching", "Buscando congregações…");
    try {
        const result = await request(`/api/congregations?q=${encodeURIComponent(query)}`);
        const list = result.congregations || [];
        if (status) {
            status.textContent = !list.length
                ? uiText("congregationNotFound", "Nenhuma congregação encontrada. Confira o nome ou ID.")
                : list.length === 1
                    ? uiText("congregationResultsOne", "1 congregação encontrada")
                    : uiTextFormat("congregationResultsMany", "{count} congregações encontradas", { count: list.length });
        }
        box.replaceChildren();
        if (!list.length) { box.textContent = uiText("congregationNotFound", "Nenhuma congregação encontrada. Confira o nome ou ID."); return; }
        list.forEach((item, index) => {
            const button = document.createElement("button");
            button.type = "button";
            button.className = "congregation-result";
            button.style.setProperty("--settings-row-index", String(index));
            const currentGuid = settingsDraft?.settings?.congregation?.guid;
            if (item.guid && item.guid === currentGuid) button.classList.add("is-selected");
            const check = document.createElement("span");
            check.className = "congregation-check";
            check.setAttribute("aria-hidden", "true");
            check.innerHTML = '<svg viewBox="0 0 16 16"><path d="m3 8.5 3.2 3L13 4.5"/></svg>';
            const name = document.createElement("span");
            name.textContent = item.formattedName || item.name;
            button.append(check, name);
            button.addEventListener("click", () => {
                if (settingsDraft) {
                    settingsDraft.settings.congregation = { guid: item.guid, id: item.id, name: item.name };
                    markSettingsDraft();
                }
                document.getElementById("congregationCurrent").textContent = item.formattedName || item.name;
                box.querySelectorAll(".congregation-result").forEach((row) =>
                    row.classList.toggle("is-selected", row === button));
                fetchCircuitOptions(item);
                const collapseMs = document.body.dataset.motion === "off" ? 0
                    : Math.round((window.PanelMotion?.policy?.quick || 0.15) * 1000) + 180;
                if (!collapseMs) { box.replaceChildren(); return; }
                window.setTimeout(() => {
                    box.classList.add("is-collapsing");
                    window.setTimeout(() => { box.replaceChildren(); box.classList.remove("is-collapsing"); }, collapseMs);
                }, 220);
            });
            box.append(button);
        });
    } catch (error) {
        box.replaceChildren();
        box.textContent = error?.message || uiText("hubOffline", "Sem conexão com o site oficial. Confira a internet e tente de novo.");
        if (status) status.textContent = box.textContent;
    }
});
document.getElementById("cachePrune").addEventListener("click", async () => {
    // Warn before any deletion: this removes old weeks/expired media.
    if (!window.confirm(uiText("cachePruneConfirm", "Liberar espaço agora? Semanas antigas do cache e mídias expiradas serão excluídas. A semana ativa não é apagada."))) return;
    const result = await request("/api/cache/prune", { method: "POST", body: "{}" });
    notify(uiTextFormat("spaceFreed", "Espaço liberado: {mb} MB.", { mb: Math.round((result.freedBytes || 0) / 1048576) }), "success");
    refreshCacheMeter();
});
function buildMeetingReportText(timeline, dateRange) {
    const schedule = Array.isArray(timeline?.schedule) ? timeline.schedule : [];
    if (!schedule.length) return "";
    const completed = new Set(Array.isArray(timeline.completedItemIds) ? timeline.completedItemIds : []);
    const actualByItem = timeline.actualSecondsByItemId && typeof timeline.actualSecondsByItemId === "object"
        ? timeline.actualSecondsByItemId : {};
    const seconds = (value) => Math.max(0, Math.floor(Number(value) || 0));
    const fmt = (value) => `${Math.floor(seconds(value) / 60)}:${String(seconds(value) % 60).padStart(2, "0")}`;
    const signed = (value) => `${value > 0 ? "+" : value < 0 ? "-" : ""}${fmt(Math.abs(value))}`;
    // Done counts only ids still in the schedule (stale ids from an older
    // week must not inflate it past the total).
    // Placeholders (disabled/missing steps) and the pre-meeting
    // countdown never enter the report totals or lines.
    const reportSchedule = schedule.filter((item) => item.kind !== "placeholder"
        && item.countsInPacing !== false);
    const doneItems = reportSchedule.filter((item) => completed.has(item.id));
    // Items with no planned duration (durationKnown:false, e.g. a song
    // whose length is unknown) cannot enter planned sums or the delta:
    // counting their real time against 0 planned would fake an overrun.
    // They stay in the real total and per-item lines, with a note saying
    // how many were left out of the planned side.
    const known = (item) => item.durationKnown !== false;
    const unknownTotal = reportSchedule.filter((item) => !known(item)).length;
    const unknownDone = doneItems.filter((item) => !known(item)).length;
    const unknownNote = (count) => !count ? ""
        : count === 1
            ? uiText("reportUnknownExcludedOne", "sem 1 item sem duração planejada")
            : uiTextFormat("reportUnknownExcludedMany",
                "sem {count} itens sem duração planejada", { count });
    const closingUnused = reportSchedule.some((item) => item.id === "closing-comments")
        && !completed.has("closing-comments")
        && timeline.activeItemId !== "closing-comments";
    const plannedTotal = reportSchedule.filter(known)
        .filter((item) => !(closingUnused && timeline.phase === "complete"
            && item.id === "closing-comments"))
        .reduce((sum, item) => sum + seconds(item.durationSeconds), 0);
    const plannedDone = doneItems.filter(known)
        .reduce((sum, item) => sum + seconds(item.durationSeconds), 0);
    // Per-item actuals (recorded by the timeline) sum to the aggregate;
    // sessions from before they existed fall back to the aggregate.
    const hasItemActuals = reportSchedule.some((item) => item.id in actualByItem);
    const actualDone = hasItemActuals
        ? reportSchedule.reduce((sum, item) => sum + seconds(actualByItem[item.id]), 0)
        : seconds(timeline.actualCompletedSeconds);
    // Delta compares like with like: real vs planned of completed items
    // with a known duration only. The legacy aggregate cannot split out
    // an unknown-duration item, so no delta is invented for it.
    const comparable = doneItems.filter(known);
    const canDelta = comparable.length > 0 && (hasItemActuals || !unknownDone);
    const comparableActual = hasItemActuals
        ? comparable.reduce((sum, item) => sum + seconds(actualByItem[item.id]), 0)
        : actualDone;
    // Study overrun counts in the report delta like any other part;
    // unused closing comments are simply not done (never a buffer).
    const delta = comparableActual - plannedDone;
    const lines = [
        `${uiText("reportTitle", "Relatório da reunião")}${dateRange ? ` — ${dateRange}` : ""}`,
        uiTextFormat("reportPartsDone", "Partes concluídas: {done} de {total}", { done: doneItems.length, total: reportSchedule.length }),
        `${uiText("reportPlannedTotal", "Planejado (total)")}: ${fmt(plannedTotal)}${unknownTotal ? ` (${unknownNote(unknownTotal)})` : ""}`,
        `${uiText("reportPlannedDone", "Planejado (concluído)")}: ${fmt(plannedDone)}${unknownDone && !canDelta ? ` (${unknownNote(unknownDone)})` : ""}`,
        `${uiText("reportActualDone", "Tempo real (concluído)")}: ${fmt(actualDone)}`
    ];
    if (canDelta) {
        const note = delta > 0 ? uiText("reportDeltaOver", "acima do planejado")
            : delta < 0 ? uiText("reportDeltaUnder", "abaixo do planejado")
                : uiText("reportDeltaOnTime", "no tempo planejado");
        const excluded = unknownDone ? `; ${unknownNote(unknownDone)}` : "";
        lines.push(`${uiText("reportDelta", "Diferença (concluído)")}: ${signed(delta)} (${note}${excluded})`);
    }
    for (const item of reportSchedule) {
        const planned = seconds(item.durationSeconds);
        const plannedText = item.durationKnown === false ? "—" : fmt(planned);
        const reportTitle = item.id === "closing-comments"
            ? uiText("timelineClosingTitle", "Comentários finais")
            : item.id === "opening-comments"
                ? uiText("timelineOpeningTitle", "Comentários iniciais")
                : item.title || item.id;
        let line = `- ${reportTitle}: ${uiText("reportPlanned", "planejado")} ${plannedText}`;
        if (completed.has(item.id)) {
            if (item.id in actualByItem) {
                const actual = seconds(actualByItem[item.id]);
                line += ` · ${uiText("reportActual", "real")} ${fmt(actual)}`;
                if (item.durationKnown !== false) line += ` · ${signed(actual - planned)}`;
            }
            line += " ✓";
        } else if (item.id === "closing-comments" && closingUnused
            && timeline.phase === "complete") {
            line += ` · ${uiText("reportNotUsed", "não usado")}`;
        } else if (item.id === timeline.activeItemId
            && seconds(timeline.segmentElapsedSeconds) > 0) {
            // Part in progress: partial real time, clearly labelled;
            // it stays out of the completed totals above.
            line += ` · ${uiText("reportActualPartial", "real parcial")} ${fmt(timeline.segmentElapsedSeconds)}`
                + ` · ${uiText("reportStatusRunning", "Em andamento")}`;
        }
        lines.push(line);
    }
    return lines.join("\n");
}
async function copyTextWithFallback(text) {
    try {
        if (navigator.clipboard?.writeText) {
            await navigator.clipboard.writeText(text);
            return true;
        }
    } catch { /* insecure context / denied: fall through to the legacy path */ }
    try {
        const area = document.createElement("textarea");
        area.value = text;
        area.setAttribute("readonly", "");
        area.style.position = "fixed";
        area.style.opacity = "0";
        document.body.append(area);
        area.select();
        const copied = document.execCommand("copy");
        area.remove();
        return copied;
    } catch { return false; }
}

document.getElementById("copyReport").addEventListener("click", async () => {
    const text = buildMeetingReportText(state?.operation?.timeline, state?.meeting?.dateRange || "");
    if (!text) {
        notify(uiText("reportEmpty", "Sem reunião carregada: nada para relatar ainda."), "info");
        return;
    }
    if (await copyTextWithFallback(text)) notify(uiText("reportCopied", "Relatório copiado."), "success");
    else notify(uiText("reportCopyFailed", "Não foi possível copiar o relatório."), "error");
});

// ---- Print / export -------------------------------------------------
// One sheet (#printSheet, screen-hidden) with the meeting report table
// and the pre-meeting checklist. Built with textContent only; the print
// CSS forces light ink on white in either theme. window.print() inside
// the wry/WebView2 window still needs confirming on the operator PC;
// the .txt export is the always-available fallback.
function buildChecklistText(report) {
    const checks = Array.isArray(report?.checks) ? report.checks : [];
    const items = Array.isArray(report?.items) ? report.items : [];
    if (!checks.length && !items.length) return "";
    const lines = [uiText("preflightTitle", "Checklist pré-reunião")];
    if (report?.checkedAt) {
        lines.push(uiTextFormat("checkedAt", "Verificado às {time}",
            { time: formatTimestamp(report.checkedAt) }));
    }
    for (const entry of [...checks, ...items]) {
        const text = preflightEntryDetail(entry);
        const detail = text ? ` — ${text}` : "";
        lines.push(`- ${preflightEntryLabel(entry)}: ${preflightStatusLabel(entry.status)}${detail}`);
    }
    return lines.join("\n");
}

async function freshPreflightReport() {
    // Re-check before printing/exporting; offline or server error falls
    // back to the last report we already have instead of blocking.
    try {
        const report = await request("/api/preflight");
        renderPreflightReport(report);
        return report;
    } catch {
        return lastPreflightReport;
    }
}

function buildPrintSheet(report) {
    const sheet = document.getElementById("printSheet");
    if (!sheet) return false;
    sheet.replaceChildren();
    const timeline = state?.operation?.timeline;
    const schedule = Array.isArray(timeline?.schedule) ? timeline.schedule : [];
    const checks = Array.isArray(report?.checks) ? report.checks : [];
    const items = Array.isArray(report?.items) ? report.items : [];
    if (!schedule.length && !checks.length && !items.length) {
        document.body.classList.remove("print-has-sheet");
        return false;
    }
    const el = (tag, text, className) => {
        const node = document.createElement(tag);
        if (text != null) node.textContent = text;
        if (className) node.className = className;
        return node;
    };
    const dateRange = state?.meeting?.dateRange || "";
    sheet.append(el("h1",
        `${uiText("reportTitle", "Relatório da reunião")}${dateRange ? ` — ${dateRange}` : ""}`));
    const congregation = state?.settings?.congregation?.name || "";
    const generated = uiTextFormat("printGeneratedAt", "Gerado em {time}",
        { time: new Date().toLocaleString(interfaceLocale()) });
    sheet.append(el("p", [congregation, generated].filter(Boolean).join(" · "), "print-meta"));

    if (schedule.length) {
        // Summary lines come from the same builder as copy/.txt so the
        // numbers can never drift between outputs.
        const reportLines = buildMeetingReportText(timeline, dateRange).split("\n");
        const summary = el("ul", null, "print-summary");
        for (const line of reportLines.slice(1)) {
            if (line.startsWith("- ")) break;
            summary.append(el("li", line));
        }
        sheet.append(summary);
        const completed = new Set(Array.isArray(timeline.completedItemIds)
            ? timeline.completedItemIds : []);
        const actualByItem = timeline.actualSecondsByItemId
            && typeof timeline.actualSecondsByItemId === "object"
            ? timeline.actualSecondsByItemId : {};
        const seconds = (value) => Math.max(0, Math.floor(Number(value) || 0));
        const fmt = (value) => `${Math.floor(seconds(value) / 60)}:${String(seconds(value) % 60).padStart(2, "0")}`;
        const table = el("table");
        const head = el("thead");
        const headRow = el("tr");
        headRow.append(
            el("th", uiText("printColumnPart", "Parte")),
            el("th", uiText("printColumnPlanned", "Planejado (min:s)"), "print-num"),
            el("th", uiText("printColumnActual", "Real (min:s)"), "print-num"),
            el("th", uiText("printColumnDelta", "Diferença (min:s)"), "print-num"),
            el("th", uiText("printColumnStatus", "Estado")));
        head.append(headRow);
        const body = el("tbody");
        for (const item of schedule) {
            const done = completed.has(item.id);
            const running = !done && item.id === timeline.activeItemId
                && seconds(timeline.segmentElapsedSeconds) > 0;
            const hasActual = done && item.id in actualByItem;
            const planned = seconds(item.durationSeconds);
            const row = el("tr");
            row.append(el("td", item.title || item.id));
            row.append(el("td", item.durationKnown === false ? "—" : fmt(planned), "print-num"));
            row.append(el("td", hasActual ? fmt(actualByItem[item.id])
                : running ? fmt(timeline.segmentElapsedSeconds) : "—", "print-num"));
            let deltaText = "—";
            let deltaClass = "print-num";
            if (hasActual && item.durationKnown !== false) {
                const delta = seconds(actualByItem[item.id]) - planned;
                deltaText = `${delta > 0 ? "+" : delta < 0 ? "-" : ""}${fmt(Math.abs(delta))}`;
                if (delta > 0) deltaClass += " print-delta-over";
                else if (delta < 0) deltaClass += " print-delta-under";
            }
            row.append(el("td", deltaText, deltaClass));
            row.append(el("td", done
                ? uiText("reportStatusDone", "Concluída")
                : running
                    ? uiText("reportStatusRunning", "Em andamento")
                    : uiText("reportStatusPending", "Pendente")));
            body.append(row);
        }
        table.append(head, body);
        sheet.append(table);
    }

    if (checks.length || items.length) {
        sheet.append(el("h2", uiText("preflightTitle", "Checklist pré-reunião")));
        if (report?.checkedAt) {
            sheet.append(el("p", uiTextFormat("checkedAt", "Verificado às {time}",
                { time: formatTimestamp(report.checkedAt) }), "print-meta"));
        }
        const table = el("table");
        const head = el("thead");
        const headRow = el("tr");
        headRow.append(
            el("th", uiText("printCheckColumn", "Verificação")),
            el("th", uiText("printDetailColumn", "Detalhe")),
            el("th", uiText("printColumnStatus", "Estado")));
        head.append(headRow);
        const body = el("tbody");
        for (const entry of [...checks, ...items]) {
            const row = el("tr");
            row.append(el("td", preflightEntryLabel(entry)));
            row.append(el("td", preflightEntryDetail(entry), "print-detail"));
            const status = ["ok", "warning", "error"].includes(entry.status)
                ? entry.status : "unknown";
            row.append(el("td", preflightStatusLabel(entry.status),
                `print-status-${status}`));
            body.append(row);
        }
        table.append(head, body);
        sheet.append(table);
    }
    document.body.classList.add("print-has-sheet");
    return true;
}

let reportActionBusy = false;
function setReportBusy(busy) {
    reportActionBusy = busy;
    for (const id of ["printReport", "exportReport", "printChecklist", "exportChecklist"]) {
        const button = document.getElementById(id);
        if (!button) continue;
        button.disabled = busy;
        if (busy) button.setAttribute("aria-busy", "true");
        else button.removeAttribute("aria-busy");
    }
}

async function printMeetingReport() {
    if (reportActionBusy) return;
    setReportBusy(true);
    try {
        const report = await freshPreflightReport();
        if (!buildPrintSheet(report)) {
            notify(uiText("reportEmpty", "Sem reunião carregada: nada para relatar ainda."), "info");
            return;
        }
        window.print();
    } finally {
        setReportBusy(false);
    }
}

async function exportMeetingReportTxt() {
    if (reportActionBusy) return;
    setReportBusy(true);
    try {
    const report = await freshPreflightReport();
    const parts = [
        buildMeetingReportText(state?.operation?.timeline, state?.meeting?.dateRange || ""),
        buildChecklistText(report)
    ].filter(Boolean);
    if (!parts.length) {
        notify(uiText("reportEmpty", "Sem reunião carregada: nada para relatar ainda."), "info");
        return;
    }
    const blob = new Blob([`${parts.join("\n\n")}\n`],
        { type: "text/plain;charset=utf-8" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    // Local date (not UTC) and a filename in the interface language.
    const now = new Date();
    const stamp = [now.getFullYear(), now.getMonth() + 1, now.getDate()]
        .map((part, index) => index ? String(part).padStart(2, "0") : String(part)).join("-");
    link.download = interfaceLocale() === "en-US"
        ? `meetingpanel-report-${stamp}.txt`
        : `meetingpanel-relatorio-${stamp}.txt`;
    // In the DOM for the click (some WebViews ignore detached anchors),
    // revoked on a timeout so the download can actually start.
    document.body.append(link);
    link.click();
    link.remove();
    window.setTimeout(() => URL.revokeObjectURL(link.href), 4000);
    notify(uiText("reportExported", "Relatório exportado em .txt."), "success");
    } finally {
        setReportBusy(false);
    }
}

document.getElementById("printReport")?.addEventListener("click", () => void printMeetingReport());
document.getElementById("exportReport")?.addEventListener("click", () => void exportMeetingReportTxt());
document.getElementById("printChecklist")?.addEventListener("click", () => void printMeetingReport());
document.getElementById("exportChecklist")?.addEventListener("click", () => void exportMeetingReportTxt());
// Ctrl+P / browser menu: populate synchronously with what we have.
window.addEventListener("beforeprint", () => buildPrintSheet(lastPreflightReport));
window.addEventListener("afterprint", () => document.body.classList.remove("print-has-sheet"));

document.getElementById("copyDiagnostics").addEventListener("click", async () => {
    try {
        const result = await request("/api/diagnostics");
        if (await copyTextWithFallback(result.diagnostics)) {
            notifyKey("diagnosticsCopied", "Diagnóstico copiado. Cole onde pedir ajuda.");
        } else {
            notifyKey("copyFailed", "Não deu para copiar automaticamente.", "error");
        }
    } catch (error) { notify(error, "error"); }
});
elements.speakerPositionFields.forEach((field) => field.addEventListener("change", () => {
    const positions = [...elements.speakerPositionFields].map((item) => item.value);
    saveSettings({ speakerPositions: positions });
}));
elements.applySpeakerPositionToAll.addEventListener("click", () => {
    const positions = Array.from({ length: 4 }, () => elements.applySpeakerPosition.value);
    saveSettings({ speakerPositions: positions });
    notifyKey("positionApplied", "Posição aplicada a todos os lower thirds");
});
elements.slotAirButtons.forEach((button) => button.addEventListener("click", () => toggleSpeaker(Number(button.dataset.slotAction))));
elements.speakerBatchOptions.forEach((button) => button.addEventListener("click", () => {
    const index = Number(button.dataset.batchIndex);
    speakerBatchSelection.has(index) ? speakerBatchSelection.delete(index) : speakerBatchSelection.add(index);
    renderSpeakerSlots();
}));
elements.showSelectedSpeakers.addEventListener("click", showSelectedSpeakers);
elements.slotUpdateButtons.forEach((button) => button.addEventListener("click", async () => {
    const index = Number(button.dataset.slotUpdate);
    if (await saveSpeakerNow(index)) notifyKey("lowerThirdUpdated", `Lower third ${index + 1} atualizada`, "info", { index: index + 1 });
}));
elements.speakerFields.forEach((field) => field.addEventListener("input", () => markSpeakerDraft(Number(field.dataset.index))));
elements.speakerFields.forEach((field) => field.addEventListener("change", () => {
    const index = Number(field.dataset.index);
    if (!getActiveSpeakerIndices().includes(index)) saveSpeakerNow(index);
}));
elements.timerDisplayMode.addEventListener("change", () => timerAction("displayMode", elements.timerDisplayMode.value));
elements.timerApplyDuration.addEventListener("click", () => {
    const seconds = parseDuration(elements.timerDuration.value);
    if (seconds < 1 || seconds > 86400) { notifyKey("invalidDuration", "Digite uma duração entre 00:01 e 24:00:00.", "error"); return; }
    timerAction("setDuration", seconds, { explicit: true });
});
elements.timerDuration.addEventListener("keydown", (event) => {
    if (event.key !== "Enter") return;
    event.preventDefault();
    elements.timerApplyDuration.click();
});
elements.timerStart.addEventListener("click", () => timerAction("start"));
elements.timerPause.addEventListener("click", () => timerAction("pause"));
elements.timerReset.addEventListener("click", () => timerAction("reset"));
elements.timerPresets.querySelectorAll(".timer-adjust").forEach((button) => button.addEventListener("click", () => timerAction("adjust", Number(button.dataset.seconds), { explicit: true })));
elements.timerAutoCover.addEventListener("change", () => timerAction("autoCover", elements.timerAutoCover.checked));
elements.programForm.addEventListener("submit", submitProgramDialog);
elements.resourceForm.addEventListener("submit", submitResourceDialog);
elements.confirmDialog.querySelector("form").addEventListener("submit", confirmDelete);
elements.programDialog.querySelectorAll('button[value="cancel"]').forEach((button) => button.addEventListener("click", () => requestDialogClose(elements.programDialog)));
elements.resourceDialog.querySelectorAll('button[value="cancel"]').forEach((button) => button.addEventListener("click", () => requestDialogClose(elements.resourceDialog)));
elements.confirmDialog.querySelectorAll('button[value="cancel"]').forEach((button) => button.addEventListener("click", () => {
    pendingSettingsReset = ""; pendingResourceDeleteId = ""; pendingDiscardAction = null;
    if (button.id === "confirmCancel" && timerModalSchedule) {
        // Explicit "Programar para {hora}" button: arm the schedule.
        scheduledCountdownAt = timerModalSchedule.at;
        timerStepDay = new Date().toDateString();
        notifyKey("timelineCountdownScheduled",
            `Temporizador programado para zerar às ${timerModalSchedule.label}.`);
        timerModalSchedule = null;
    }
    pendingConfirmAction = null; closeDialog(elements.confirmDialog);
}));
elements.sourceLink.addEventListener("click", (event) => {
    if (!elements.sourceLink.href || elements.sourceLink.getAttribute("href") === "#") event.preventDefault();
});

elements.partPreviewToggle?.addEventListener("click", togglePartPreviewDetails);
document.getElementById("partDetailsClose")?.addEventListener("click", () => closeDialog(document.getElementById("partDetailsDialog")));
document.getElementById("partDetailsCancel")?.addEventListener("click", () => closeDialog(document.getElementById("partDetailsDialog")));
document.addEventListener("keydown", (event) => {
    // Open-search reads the configured shortcut (remapping works, and
    // deleting it disables it); the same key toggles the palette shut.
    // It works over other dialogs without discarding their drafts.
    const searchShortcut = (state?.settings?.shortcuts || [])
        .find((item) => item.action === "openSearch");
    const searchKey = searchShortcut ? String(searchShortcut.key || "").toLowerCase() : "ctrl+k";
    if (searchKey && shortcutKeyForEvent(event) === searchKey
        && !event.target.closest?.(".shortcut-key")) {
        event.preventDefault();
        if (elements.commandPaletteDialog?.open) closeDialog(elements.commandPaletteDialog);
        else openCommandPalette(event.target);
        return;
    }
    if (event.defaultPrevented) return;
    // Arrows inside an enhanced selector belong to the selector, never
    // to previous/next part.
    if (document.querySelector("dialog[open]") || event.target.closest("input, select, textarea, [contenteditable], .section-drag-handle, .section-resize-handle, .ui-selector, .ui-switch")) return;
    // Enter/Space on a focused control activates that control; the global
    // next-cue / timer shortcuts must not steal it.
    if ((event.key === "Enter" || event.key === " ") && event.target.closest("button, a, [role='button'], [role='tab'], [role='menuitem'], [role='switch']")) return;
    const pressed = shortcutKeyForEvent(event);
    const shortcut = (state?.settings?.shortcuts || []).find((item) => item.key && String(item.key).toLowerCase() === pressed);
    if (!shortcut) return;
    event.preventDefault();
    event.stopImmediatePropagation();
    runShortcut(shortcut.action);
});

document.addEventListener("pointerup", (event) => {
    if (event.target.closest(".section-drag-handle, .section-resize-handle")) return;
    // Deferred: blur on pointerup ran before click, so showDialog saw
    // activeElement=body and focus return after a modal landed nowhere.
    const button = event.target.closest("button");
    if (button) setTimeout(() => { if (document.activeElement === button) button.blur(); }, 0);
});

const panelDialogs = [...new Set([
    elements.programDialog,
    elements.resourceDialog,
    elements.confirmDialog,
    elements.settingsDialog,
    ...document.querySelectorAll("dialog.modal")
].filter(Boolean))];
// Shared modal convention: every dialog has an X, Escape/backdrop close
// only the top dialog, and cleanup runs on close however it was closed.
function topOpenDialog() {
    return [...openDialogStack].reverse().find((dialog) => dialog.open) || null;
}

registerDirtyDialog(elements.settingsDialog, discardSettingsDialog);
registerDirtyDialog(elements.programDialog, () => closeDialog(elements.programDialog));
registerDirtyDialog(elements.resourceDialog, () => closeDialog(elements.resourceDialog));

function requestDialogClose(dialog) {
    if (!dialog?.open || dialog !== topOpenDialog()) return;
    if (dialogIsDirty(dialog)) {
        // Backdrop/Escape/X never silently discard a dirty draft: confirm on top,
        // cancelling the confirmation returns to the editor untouched.
        if (pendingConfirmAction || pendingDiscardAction) return;
        pendingDiscardAction = () => (dirtyDialogHandlers.get(dialog) || (() => closeDialog(dialog)))();
        elements.confirmTitle.textContent = uiText("discardChangesTitle", "Descartar alterações?");
        elements.confirmMessage.textContent = uiText("discardChangesMessage", "Há alterações não salvas. Fechar agora descarta o rascunho.");
        showDialog(elements.confirmDialog);
        return;
    }
    (dirtyDialogHandlers.get(dialog) || (() => closeDialog(dialog)))();
}

panelDialogs.forEach((dialog) => {
    dialog.addEventListener("close", () => {
        const pendingClose = dialogCloseTimers.get(dialog);
        if (pendingClose) window.clearTimeout(pendingClose);
        dialogCloseTimers.delete(dialog);
        dialogTransitionTokens.set(dialog, (dialogTransitionTokens.get(dialog) || 0) + 1);
        window.PanelMotion?.cancel(dialog);
        dialog.classList.remove("is-open", "is-closing");
        const index = openDialogStack.indexOf(dialog);
        if (index >= 0) openDialogStack.splice(index, 1);
        if (dialog === elements.confirmDialog) {
            pendingDiscardAction = null;
            pendingConfirmAction = null;
            pendingDeleteId = "";
            pendingSettingsReset = "";
            pendingResourceDeleteId = "";
        }
        bringPriorityHudToFront();
    });
    let backdropPointerDown = false;
    dialog.addEventListener("pointerdown", (event) => {
        backdropPointerDown = event.target === dialog;
    });
    dialog.addEventListener("pointerup", (event) => {
        // Dragging a text selection out of the dialog must not close it:
        // only a press that starts and ends on the backdrop counts.
        if (backdropPointerDown && event.target === dialog) requestDialogClose(dialog);
        backdropPointerDown = false;
    });
    dialog.addEventListener("cancel", (event) => {
        event.preventDefault();
        if (dialog !== topOpenDialog()) return;
        // First Escape closes an open popover (calendar/menu) inside the
        // dialog instead of closing the whole dialog.
        if (window.__mpCloseOpenPopover?.()) return;
        if (dialogCancelInterceptors.get(dialog)?.()) return;
        requestDialogClose(dialog);
    });
});

async function start() {
    setupPriorityHud();
    loadProjectNotice();
    void loadAppInfo();
    const initialState = await loadState({ force: true });
    connectEventStream();
    await window.PanelI18n?.sync(initialState?.settings?.sourceLanguage || "pt");
    await loadSourceLanguages();
    if (initialState?.startup?.status === "preparing") {
        const loading = showLoading("Preparando o painel", initialState.startup.message || "Preparando os dados oficiais.", { scope: "week" });
        let completed = false;
        try {
            const finalState = await waitForPreparation(loading, initialState);
            renderState(finalState);
            completed = true;
        }
        catch (error) {
            notify(error, "error");
            showLoadingError(loading, error);
        }
        finally {
            if (completed) hideLoading(loading);
        }
    }
    void showCalendarNotice();
    window.setTimeout(() => {
        if (!state?.settings?.congregation && !state?.settings?.circuitSection) {
            notify(uiText("firstRunHint", "Primeira vez? Configure sua congregação e circuito para ver assembleias e horários oficiais."), "info", {
                duration: 12000,
                action: { label: uiText("settings", "Configurações"), onClick: () => openSettingsDialog() }
            });
        }
    }, 4000);
    window.setTimeout(checkWeekRollover, 3000);
    void refreshPreflightBadge();
    const tickTimerDisplay = () => {
        const timer = state?.timer || {};
        if (timer.displayMode === "clock" || timer.status === "running") {
            const text = timerDisplayText(timer);
            if (elements.timerDisplay.textContent !== text) elements.timerDisplay.textContent = text;
            if (state?.overlay?.visible && state.overlay.mode === "timer"
                && !elements.onAirPreview.hidden
                && elements.onAirPreviewTitle.textContent !== text) {
                elements.onAirPreviewTitle.textContent = text;
                const label = elements.onAirPreviewLabel.textContent;
                elements.onAirPreviewText.textContent = `${label}: ${text}`;
            }
        }
        clockTimer = window.setTimeout(tickTimerDisplay, nextTimerTickDelay(timer));
    };
    tickTimerDisplay();
    // Adaptive pacing tick: 250 ms only while a meeting runs in a
    // visible tab; idle/hidden costs almost nothing on the laptop.
    const tickPacing = () => {
        updateTimelinePacing();
        const phase = state?.operation?.timeline?.phase;
        const delay = document.hidden ? 2000
            : (phase === "running" || phase === "media") ? 250 : 1000;
        timelineClockTimer = window.setTimeout(tickPacing, delay);
    };
    tickPacing();
}

window.addEventListener("beforeunload", () => {
    window.clearTimeout(pollTimer);
    window.clearTimeout(sseRetryTimer);
    window.clearTimeout(sseFallbackTimer);
    window.clearTimeout(sseWatchdogTimer);
    eventSource?.close();
    window.clearTimeout(clockTimer);
    window.clearTimeout(timelineClockTimer);
    window.clearTimeout(commandPaletteSearchTimer);
    textSaveTimers.forEach((timer) => window.clearTimeout(timer));
    window.cancelAnimationFrame(dockLayoutFrame);
    window.cancelAnimationFrame(sectionNavigationFrame);
    window.cancelAnimationFrame(reorderAutoScrollFrame);
    presentationObserver?.disconnect();
    priorityResizeObserver?.disconnect();
    sectionRailResizeObserver?.disconnect();
    touchGestureBindings.forEach(({ target, onDown, onUp, onCancel }) => {
        target.removeEventListener("pointerdown", onDown);
        target.removeEventListener("pointerup", onUp);
        target.removeEventListener("pointercancel", onCancel);
        target.removeEventListener("lostpointercapture", onCancel);
    });
    touchGestureBindings = [];
});

window.addEventListener("resize", () => {
    if (state?.settings) applySettings(state.settings);
    positionWeekPicker();
    layoutDockMasonry();
});


// Wheel deltas arrive as pixels, lines (Firefox) or pages depending on the
// device/browser, and high-resolution mice can fire huge pixel deltas in
// inner lists. Normalize to pixels with a per-notch cap so every scrollable
// region moves at the same, predictable speed. Trackpads (many small
// events) and touch scrolling stay native.
function setupScrollNormalization() {
    const selector = ".media-overview-list, .settings-pages, .song-picker-list, .command-palette-results, .playlist-review-list, .notification-history-list, [data-ui-scrollable]";
    document.addEventListener("wheel", (event) => {
        if (event.ctrlKey || event.defaultPrevented) return;
        const target = event.target.closest?.(selector);
        if (!target) return;
        const lineHeight = 16;
        const unit = event.deltaMode === 1 ? lineHeight
            : event.deltaMode === 2 ? target.clientHeight * 0.9 : 1;
        const cap = 120;
        const deltaY = Math.max(-cap, Math.min(cap, event.deltaY * unit));
        const deltaX = Math.max(-cap, Math.min(cap, event.deltaX * unit));
        if (deltaY === event.deltaY && deltaX === event.deltaX) return;
        const canScrollY = target.scrollHeight > target.clientHeight
            && ((deltaY > 0 && target.scrollTop < target.scrollHeight - target.clientHeight - 1)
                || (deltaY < 0 && target.scrollTop > 0));
        const canScrollX = target.scrollWidth > target.clientWidth
            && ((deltaX > 0 && target.scrollLeft < target.scrollWidth - target.clientWidth - 1)
                || (deltaX < 0 && target.scrollLeft > 0));
        if (!canScrollY && !canScrollX) return;
        event.preventDefault();
        target.scrollBy({ left: canScrollX ? deltaX : 0, top: canScrollY ? deltaY : 0, behavior: "auto" });
    }, { passive: false });
}

setupScrollNormalization();
setupDragOrdering();
setupSectionResizing();
setupDockHeightTracking();
setupSectionNavigation();
setupOnAirRibbon();
setupTouchGestures();
ensureFormControlMetadata();
start();

// === VIDEO / MEDIA SYSTEM ===
// The overlay reports its position a little before the panel hears about it. Remember when
// each report arrived (and how old it already was) so the preview can catch up.
function adoptVideoState(video, serverNow = 0) {
    const next = { ...video };
    const reportedAt = Number(next.telemetryAt) || 0;
    next.receivedAt = performance.now();
    // Anchor age in server time: the serverNow that rode with this
    // sample, else the learned server offset (ack/SSE/ping), else —
    // only on loopback, same PC — the local clock. A LAN device's
    // skewed wall clock must never fake preview lead/lag (bloco 16).
    noteServerNow(serverNow);
    const now = Number(serverNow) || serverNowMs() || (isLoopbackHost() ? Date.now() : 0);
    next.ageSeconds = reportedAt && now ? Math.max(0, Math.min(6, (now - reportedAt) / 1000)) : 0;
    return next;
}

// Overlay position extrapolated to now from the last telemetry sample.
function videoPositionNow(video = videoState) {
    const base = Math.max(0, Number(video?.currentTime) || 0);
    if (!video?.playing || video?.status !== "playing") return base;
    const elapsed = (video.ageSeconds || 0)
        + Math.max(0, (performance.now() - (video.receivedAt || performance.now())) / 1000);
    const duration = Math.max(0, Number(video.duration) || 0);
    const position = base + Math.min(6, elapsed);
    return duration > 0 ? Math.min(position, duration) : position;
}

// Preview drift correction: inside the 0.15 s deadband play at 1x;
// beyond it speed up/slow down 2-5% (muted preview, inaudible) until
// back in sync. Pure for tests.
function previewSyncRate(drift, playing) {
    if (!playing || !Number.isFinite(drift) || Math.abs(drift) <= 0.15) return 1;
    const nudge = Math.min(0.05, Math.max(0.02, Math.abs(drift) * 0.25));
    return drift > 0 ? 1 - nudge : 1 + nudge;
}

let videoState = { url: "", poster: "", duration: 0, playing: false, title: "", currentTime: 0, volume: 100 };
let panelVideoSyncLock = false;
let panelAppliedAudioOwnerId = "panel";
let panelAudioOwnerSince = 0;
let panelAudioUnmuteTimer = 0;
let panelPreviewSessionId = "";
let panelAppliedSeekRevision = -1;
// Last seek this panel requested (slider/±10/15), not yet confirmed
// by a state snapshot: relative seeks and the HUD slider base on it
// instead of the stale telemetry sample (heartbeat ~5 s), which made
// +15 land short and a fast second click repeat the same absolute
// target (no effect). Expires in 3 s; cleared if the command fails.
let pendingSeek = null;
let panelPlyr = null;
let panelPlayerEngine = "";
let panelVideoRetryTimer = 0;
let panelVideoRetrySession = "";
let panelVideoRetryCount = 0;
let panelVideoRetryStableTimer = 0;
// Vídeo preso em "carregando" ao abrir o painel: poucas tentativas com
// orçamento por sessão. canplay/playing NÃO zeram o orçamento (senão
// waiting->canplay->waiting vira loop de load/seek); só reprodução
// estável por alguns segundos ou sessão nova liberam de novo.
function stopPanelVideoRetry(clearCount = false) {
    window.clearTimeout(panelVideoRetryTimer);
    window.clearTimeout(panelVideoRetryStableTimer);
    panelVideoRetryTimer = 0;
    panelVideoRetryStableTimer = 0;
    if (clearCount) panelVideoRetryCount = 0;
}
// Follower hold: desired-playing is not playing until the elected
// owner confirms (status "playing"). A muted follower that runs
// free while the anchor is frozen (owner loading/blocked) counts
// ahead of overlay/app and then seeks back when confirmation lands.
// The owner itself always plays — it is the clock that confirms.
function panelOwnsVideoAudio() {
    const ownerId = videoState.audioOwnerClientId
        || (videoState.audioOwner === "panel" ? "panel" : "");
    return ownerId === panelClientId || (ownerId === "panel" && !sseConnected);
}
function panelVideoHeldForOwner() {
    return Boolean(videoState.playing && videoState.status
        && videoState.status !== "playing" && !panelOwnsVideoAudio());
}
function schedulePanelVideoRetry() {
    const session = videoState.sessionId || "";
    if (!videoState.url || videoState.mediaType === "image" || !videoState.playing
        || panelVideoHeldForOwner()) {
        stopPanelVideoRetry(true);
        panelVideoRetrySession = session;
        return;
    }
    if (panelVideoRetrySession !== session) {
        stopPanelVideoRetry(true);
        panelVideoRetrySession = session;
    }
    if (panelVideoRetryCount >= 3 || panelVideoRetryTimer) return;
    const url = videoState.url;
    panelVideoRetryTimer = window.setTimeout(() => {
        panelVideoRetryTimer = 0;
        // Sessão/fonte trocou enquanto esperava: não mexe no vídeo novo.
        if ((videoState.sessionId || "") !== session || videoState.url !== url
            || !videoState.playing || panelVideoHeldForOwner()) return;
        const video = getPanelVideo();
        if (!video) return;
        if (video.readyState >= 3 && !video.paused) return;
        // Ended is terminal: play() would seek to 0 and replay.
        if (video.ended) return;
        panelVideoRetryCount += 1;
        try {
            // load() só na primeira tentativa e sem dados: repetir
            // load/seek a cada waiting reinicia o buffer e nunca sai
            // do "carregando". Depois, só play (e seek se já há
            // metadados, não está buscando e o desvio é grande).
            if (panelVideoRetryCount === 1 && video.readyState === 0) video.load();
            else if (video.readyState >= 1 && !video.seeking) {
                const target = videoPositionNow();
                if (Number.isFinite(video.duration) && video.duration > 0
                    && Math.abs((video.currentTime || 0) - target) > 2) {
                    video.currentTime = Math.min(target, video.duration);
                }
            }
        } catch (_) {}
        if (!video.ended) video.play()?.catch?.(() => {});
        renderVideoHud();
        schedulePanelVideoRetry();
    }, panelVideoRetryCount === 0 ? 1600 : 3200 * panelVideoRetryCount);
}
function notePanelVideoStable() {
    window.clearTimeout(panelVideoRetryStableTimer);
    const session = videoState.sessionId || "";
    panelVideoRetryStableTimer = window.setTimeout(() => {
        panelVideoRetryStableTimer = 0;
        const video = getPanelVideo();
        if ((videoState.sessionId || "") === session && videoState.playing
            && video && video.readyState >= 3 && !video.paused) {
            panelVideoRetryCount = 0;
        }
    }, 8000);
}

function getPanelVideo() { return document.getElementById("panelVideo"); }

function ensurePanelPlayerEngine(settings = {}) {
    const nextEngine = settings.panelVideoEngine === "native" ? "native" : "plyr";
    const video = getPanelVideo();
    if (!video) return;
    if (nextEngine === panelPlayerEngine && video.dataset.engine === nextEngine) return;
    const wasPlaying = !video.paused;
    const position = Number(video.currentTime) || 0;
    panelPlyr?.destroy();
    panelPlyr = null;
    panelPlayerEngine = nextEngine;
    video.dataset.engine = nextEngine;
    if (nextEngine === "plyr" && typeof window.Plyr === "function") {
        panelPlyr = new window.Plyr(video, {
            controls: [], autoplay: false, clickToPlay: false, muted: true, volume: 0,
            fullscreen: { enabled: false }, keyboard: { focused: false, global: false },
            storage: { enabled: false }, loadSprite: false, iconUrl: "/vendor/plyr/plyr.svg", blankVideo: ""
        });
    }
    video.muted = true;
    video.defaultMuted = true;
    video.volume = 0;
    if (panelPlyr) { panelPlyr.muted = true; panelPlyr.volume = 0; }
    if (position > 0) { try { video.currentTime = position; } catch (_) {} }
    if (wasPlaying && !video.ended && videoState.playing) video.play().catch(() => {});
}



function formatTime(seconds) {
    // Unknown duration (audio/stream without metadata) is Infinity/NaN:
    // show --:-- instead of Infinity:NaN or a misleading 0:00 total.
    if (!Number.isFinite(Number(seconds))) return "--:--";
    const safe = Math.max(0, Number(seconds) || 0);
    const m = Math.floor(safe / 60);
    const s = Math.floor(safe % 60);
    return `${m}:${s.toString().padStart(2, "0")}`;
}

function clearPanelPreview() {
    const panelVideo = getPanelVideo();
    const image = document.getElementById("panelImage");
    const controls = document.querySelector(".fullscreen-controls-bar");
    const playerContainer = panelPlyr?.elements?.container;
    if (playerContainer) playerContainer.hidden = true;
    if (panelVideo) {
        panelVideo.pause();
        panelVideo.playbackRate = 1;
        const hadSource = panelVideo.hasAttribute("src");
        panelVideo.removeAttribute("src");
        panelVideo.removeAttribute("poster");
        panelVideo.dataset.mediaType = "";
        if (hadSource) panelVideo.load();
        panelVideo.hidden = true;
    }
    if (image) {
        image.hidden = true;
        image.removeAttribute("src");
    }
    if (controls) controls.hidden = true;
}

function syncPanelPreview() {
    const panelVideo = getPanelVideo();
    const modal = document.getElementById("videoFullscreenModal");
    if (!panelVideo || !modal || !videoState.url) return;

    const image = document.getElementById("panelImage");
    const controls = document.querySelector(".fullscreen-controls-bar");
    const isImage = videoState.mediaType === "image";
    if (isImage) {
        panelVideo.pause();
        const hadSource = panelVideo.hasAttribute("src");
        panelVideo.removeAttribute("src");
        panelVideo.removeAttribute("poster");
        if (hadSource) panelVideo.load();
        panelVideo.hidden = true;
        const playerContainer = panelPlyr?.elements?.container;
        if (playerContainer) playerContainer.hidden = true;
        if (image) {
            image.hidden = false;
            if (image.src !== new URL(videoState.url, window.location.href).href) image.src = videoState.url;
        }
        if (controls) controls.hidden = true;
        return;
    }
    const playerContainer = panelPlyr?.elements?.container;
    if (playerContainer) playerContainer.hidden = false;
    if (image) {
        image.hidden = true;
        image.removeAttribute("src");
    }
    panelVideo.hidden = false;
    if (controls) controls.hidden = false;

    panelVideoSyncLock = true;
    try {
        // Exactly one audio owner (server-elected
        // overlay.video.audioOwnerClientId): panel sounds only while
        // it is the owner; an elected overlay assumes audio at the
        // same timestamp and this preview goes silent. Unknown owner
        // = silent (fail-safe). On handoff back to the panel, wait a
        // beat muted so the overlay processes its mute first.
        const ownerId = videoState.audioOwnerClientId
            || (videoState.audioOwner === "panel" ? "panel" : "");
        // "panel" generic only in polling fallback (no SSE election);
        // with SSE the elected page id decides, so two panels never
        // sound together.
        const ownsAudio = ownerId === panelClientId
            || (ownerId === "panel" && !sseConnected);
        const ownerChanged = panelAppliedAudioOwnerId !== ownerId;
        if (ownerChanged) {
            panelAppliedAudioOwnerId = ownerId;
            panelAudioOwnerSince = ownsAudio ? Date.now() : 0;
            window.clearTimeout(panelAudioUnmuteTimer);
            if (ownsAudio) {
                panelAudioUnmuteTimer = window.setTimeout(syncPanelPreview, 120);
            }
        }
        const audible = ownsAudio && Date.now() - panelAudioOwnerSince >= 120;
        const audibleVolume = audible
            ? Math.max(0, Math.min(100, Number(videoState.volume ?? 100))) / 100 : 0;
        panelVideo.muted = !audible;
        panelVideo.defaultMuted = !audible;
        panelVideo.volume = audibleVolume;
        if (panelPlyr) { panelPlyr.muted = !audible; panelPlyr.volume = audibleVolume; }
        const sessionChanged = panelPreviewSessionId !== (videoState.sessionId || "");
        const seekChanged = panelAppliedSeekRevision !== -1
            && panelAppliedSeekRevision !== (videoState.seekRevision || 0);
        let sourceChanged = false;
        if (panelVideo.src !== new URL(videoState.url, window.location.href).href) {
            panelVideo.src = videoState.url;
            sourceChanged = true;
            if (videoState.poster) panelVideo.poster = videoState.poster;
            else panelVideo.removeAttribute("poster");
        }
        panelPreviewSessionId = videoState.sessionId || "";
        panelVideo.dataset.sessionId = panelPreviewSessionId;
        panelVideo.dataset.commandRevision = String(videoState.commandRevision || 0);
        if (videoState.poster && panelVideo.getAttribute("poster") !== videoState.poster) panelVideo.poster = videoState.poster;
        // Explicit seek: seekPosition was true at telemetryAt (the
        // seek instant); landing on the raw value puts the preview
        // behind the anchor by the transit age and the slider then
        // jumps back on the owner's seeked telemetry. Extrapolate
        // exactly like the anchor (videoPositionNow), never behind
        // the requested position.
        const target = seekChanged
            ? Math.max(Math.max(0, Number(videoState.seekPosition) || 0), videoPositionNow())
            : videoPositionNow();
        const drift = (panelVideo.currentTime || 0) - target;
        // The audible owner is the clock: never seek it back to its
        // own stale telemetry. Seek for a new session/source, an
        // explicit seek, paused drift, follower drift, or drift
        // correction at the moment ownership returns to the panel.
        // Held follower (owner not confirmed yet): exact anchor,
        // like paused — no running ahead of the frozen position.
        const heldForOwner = Boolean(videoState.playing && videoState.status
            && videoState.status !== "playing" && !ownsAudio);
        const seekThreshold = !videoState.playing || heldForOwner ? 0.15
            : ownerChanged && ownsAudio ? 0.25 : 0.6;
        // Ended same session: anchor drift seek/play would clear
        // ended and replay (tail or whole video). Only an explicit
        // seek / new session / new source may leave the end.
        const elementEnded = panelVideo.ended && !seekChanged
            && !sessionChanged && !sourceChanged;
        const shouldSeek = !elementEnded && (seekChanged || sessionChanged || sourceChanged
            || (!ownsAudio && Math.abs(drift) > seekThreshold)
            || (ownsAudio && ownerChanged && Math.abs(drift) > seekThreshold)
            || (!videoState.playing && Math.abs(drift) > seekThreshold));
        if (sessionChanged || sourceChanged) {
            panelAppliedSeekRevision = videoState.seekRevision || 0;
        }
        if (shouldSeek && Math.abs(drift) > 0.05) {
            panelAppliedSeekRevision = videoState.seekRevision || 0;
            // Big error (seek/start), or paused drift: jump. Small
            // playing drift is nudged with playbackRate below instead
            // of a visible seek stutter.
            const limit = Number.isFinite(panelVideo.duration) && panelVideo.duration > 0
                ? panelVideo.duration : target;
            try { panelVideo.currentTime = Math.min(target, limit); } catch (_) {}
            panelVideo.playbackRate = 1;
        } else {
            // Seek já pousado (drift <= 0,05): conta como aplicado,
            // senão seekChanged ficava eterno e a telemetria do
            // dono (media-panel) nunca liberava o report do seek.
            if (seekChanged) panelAppliedSeekRevision = videoState.seekRevision || 0;
            // Rate nudging is for the muted follower only; the audible
            // owner is the clock and always plays at 1x.
            panelVideo.playbackRate = ownsAudio
                ? 1 : previewSyncRate(drift, Boolean(videoState.playing));
        }
        panelVideo.dataset.seekRevision = String(panelAppliedSeekRevision);
        if (videoState.playing && !heldForOwner && !panelVideo.ended) {
            const promise = panelVideo.play();
            if (promise?.catch) promise.catch(() => schedulePanelVideoRetry());
            if (panelVideo.readyState < 3) schedulePanelVideoRetry();
        } else if (!panelVideo.paused) {
            panelVideo.pause();
        }
    } finally {
        window.setTimeout(() => { panelVideoSyncLock = false; }, 0);
    }
}

function setProgressVisual(input, fill, percent, force = false, refreshValueText = false) {
    if (!force && ["miniProgressInput", "fsProgressInput"].some(id => document.getElementById(id)?.dataset.dragging === "true")) return;
    const pct = Math.max(0, Math.min(100, Number(percent) || 0));
    const wrapper = fill?.parentElement || input?.parentElement;
    if (input) {
        input.dataset.progress = String(pct);
        input.style.setProperty("--progress", `${pct}%`);
        // The fill/thumb move every clock tick, but the range value and its
        // aria-valuetext only move in 5 s buckets (same rule as the remote):
        // a focused slider must not chatter in the screen reader each tick.
        // User-driven input (force) and a paused/seeked render refresh at once.
        const total = Math.max(0, Number(videoState.duration) || 0);
        const position = total > 0 ? (pct / 100) * total : 0;
        const snapped = total > 0
            ? Math.min(Math.round(position / 5) * 5, Math.floor(total) || Math.round(position))
            : Math.round(pct / 5) * 5;
        const bucket = total > 0 ? `s${snapped}/${Math.floor(total)}` : `p${snapped}`;
        if (force || refreshValueText || input.dataset.ariaBucket !== bucket
            || !input.getAttribute("aria-valuetext")) {
            input.dataset.ariaBucket = bucket;
            if (input.dataset.dragging !== "true") {
                input.value = String(force || refreshValueText || total <= 0
                    ? pct : (snapped / total) * 100);
            }
            input.setAttribute("aria-valuetext", total > 0
                ? `${formatTime(force || refreshValueText ? position : snapped)} ${uiText("ofTotal", "de")} ${formatTime(total)}`
                : `${Math.round(pct)}%`);
        }
    }
    // Fill and thumb are laid out by CSS from this single ratio, so the mini player and the
    // fullscreen player always agree, even while one of them is hidden and has no width.
    if (wrapper) {
        wrapper.style.setProperty("--progress", `${pct}%`);
        wrapper.style.setProperty("--progress-ratio", String(pct / 100));
    }
}

// Display clock for the media bars. Telemetry only arrives every ~5 s
// (overlay heartbeat), so without a local tick the time/progress froze
// between heartbeats. The synced local preview element is the live clock
// when it is actually playing this session; otherwise extrapolate from
// the last telemetry sample.
function videoDisplayPosition() {
    const pending = pendingSeekPosition();
    if (pending !== null) return pending;
    const video = getPanelVideo();
    if (videoState.playing && videoState.mediaType !== "image" && video
        && video.dataset.sessionId && video.dataset.sessionId === videoState.sessionId
        && !video.paused && !video.ended && !video.seeking && video.readyState >= 2
        && Number.isFinite(video.currentTime)) {
        const total = Math.max(0, Number(videoState.duration) || 0);
        return total > 0 ? Math.min(Math.max(0, video.currentTime), total)
            : Math.max(0, video.currentTime);
    }
    return videoPositionNow();
}

// Pending-seek position extrapolated to now, or null when there is
// none for this session / it expired (server state has taken over).
function pendingSeekPosition() {
    if (!pendingSeek || pendingSeek.sessionId !== (videoState.sessionId || "")) return null;
    // Pause/resume after the seek: the server anchor is truth again
    // (extrapolating a paused video, or freezing a resumed one,
    // dessyncs the slider until expiry).
    if (pendingSeek.playing !== Boolean(videoState.playing)) { pendingSeek = null; return null; }
    const age = (performance.now() - pendingSeek.at) / 1000;
    if (age > 3) { pendingSeek = null; return null; }
    const position = pendingSeek.position + (pendingSeek.playing ? age : 0);
    const total = Math.max(0, Number(videoState.duration) || 0);
    return total > 0 ? Math.min(Math.max(0, position), total) : Math.max(0, position);
}

function requestSeek(position) {
    const total = Math.max(0, Number(videoState.duration) || 0);
    const target = total > 0
        ? Math.min(Math.max(0, position), total) : Math.max(0, position);
    pendingSeek = {
        sessionId: videoState.sessionId || "", position: target,
        at: performance.now(), playing: Boolean(videoState.playing)
    };
    const pending = pendingSeek;
    return videoAction("seek", { position: target }).then(result => {
        if (!result && pendingSeek === pending) pendingSeek = null;
        return result;
    });
}

// ±10/15 from the live position (preview/anchor/pending seek), never
// from videoState.currentTime: that sample is up to a heartbeat old,
// so +15 netted ~+10 and rapid clicks recomputed the same target.
function seekRelative(deltaSeconds) {
    if (videoState.mediaType === "image") return Promise.resolve(null);
    const base = pendingSeekPosition() ?? videoDisplayPosition();
    return requestSeek(base + deltaSeconds);
}

let videoHudClockTimer = 0;
function updateVideoHudClock() {
    if (!videoState.url || videoState.mediaType === "image") return false;
    const current = videoDisplayPosition();
    const total = Math.max(0, Number(videoState.duration) || 0);
    const pct = total > 0 ? (current / total) * 100 : 0;
    const label = total > 0
        ? `${formatTime(current)}/${formatTime(total)}`
        : `${formatTime(current)}/--:--`;
    // Time labels are aria-hidden: the tick is visual only, position is
    // announced through the slider's bucketed aria-valuetext.
    for (const id of ["miniPlayerTime", "fullscreenTime"]) {
        const element = document.getElementById(id);
        if (element && element.textContent !== label) element.textContent = label;
    }
    setProgressVisual(document.getElementById("miniProgressInput"),
        document.getElementById("miniProgressBar"), pct);
    setProgressVisual(document.getElementById("fsProgressInput"),
        document.getElementById("fsProgressBar"), pct);
    return Boolean(videoState.playing);
}

function syncVideoHudClock() {
    const shouldRun = Boolean(videoState.url && videoState.playing
        && videoState.mediaType !== "image" && !document.hidden);
    if (shouldRun && !videoHudClockTimer) {
        // 250 ms: the second flips on time and the fill moves smoothly,
        // without repainting the whole HUD (title/status/volume) each tick.
        videoHudClockTimer = window.setInterval(() => {
            if (!updateVideoHudClock()) syncVideoHudClock();
        }, 250);
    } else if (!shouldRun && videoHudClockTimer) {
        window.clearInterval(videoHudClockTimer);
        videoHudClockTimer = 0;
    }
}

document.addEventListener("visibilitychange", () => {
    syncVideoHudClock();
    if (!document.hidden) updateVideoHudClock();
});

function renderVideoHud() {
    const mini = document.getElementById("videoMiniPlayer");
    if (!mini) return;
    if (!videoState.url) {
        mini.hidden = true;
        const modal = document.getElementById("videoFullscreenModal");
        if (modal && !modal.hidden) deactivateFullscreenShell(false);
        clearPanelPreview();
        syncVideoHudClock();
        return;
    }

    const fullscreenOpen = !document.getElementById("videoFullscreenModal")?.hidden;
    mini.hidden = fullscreenOpen;
    const isImage = videoState.mediaType === "image";
    mini.dataset.mediaType = isImage ? "image" : "video";
    document.querySelectorAll("[data-video-control]").forEach(control => { control.hidden = isImage; });
    const current = videoDisplayPosition();
    const total = Math.max(0, Number(videoState.duration) || 0);
    const pct = total > 0 ? (current / total) * 100 : 0;
    const volume = Math.max(0, Math.min(100, Number(videoState.volume ?? 100)));

    const title = document.getElementById("miniPlayerTitle");
    const status = document.getElementById("miniPlayerStatus");
    const miniTime = document.getElementById("miniPlayerTime");
    const miniPlay = document.getElementById("miniPlayPause");
    if (title) title.textContent = videoState.title || uiText("playingTitle", "Reproduzindo...");
    if (status) status.textContent = videoState.error
        ? uiText(videoState.errorCode || "mediaPlaybackFailed", videoState.error)
        : isImage
        ? uiText("imageOnAir", "Imagem em exibição")
        : (videoState.status === "awaiting-autoplay" ? uiText("autoplayWaiting", "Aguardando reprodução automática") : videoState.status === "loading"
                && !(getPanelVideo()?.readyState >= 3 && !getPanelVideo()?.paused)
            ? uiText("loadingVideo", "Carregando vídeo...")
            : videoState.playing ? uiText("onAirStatus", "Em exibição") : uiText("paused", "Pausado"));
    if (miniTime) miniTime.textContent = total > 0
        ? `${formatTime(current)}/${formatTime(total)}`
        : `${formatTime(current)}/--:--`;
    if (miniPlay) {
        miniPlay.dataset.playbackState = videoState.playing ? "playing" : "paused";
        miniPlay.title = videoState.playing ? uiText("pause", "Pausar") : uiText("play", "Reproduzir");
        miniPlay.setAttribute("aria-label", miniPlay.title);
    }
    setProgressVisual(document.getElementById("miniProgressInput"), document.getElementById("miniProgressBar"), pct, false, !videoState.playing);
    const miniVol = document.getElementById("miniVolume");
    if (miniVol && document.activeElement !== miniVol) miniVol.value = volume;

    const modal = document.getElementById("videoFullscreenModal");
    if (modal && !modal.hidden) {
        const fsTitle = document.getElementById("fullscreenTitle");
        const fsTime = document.getElementById("fullscreenTime");
        const fsPlay = document.getElementById("fsPlayPause");
        if (fsTitle) fsTitle.textContent = videoState.title || uiText("video", "Vídeo");
        if (fsTime) fsTime.textContent = total > 0
            ? `${formatTime(current)}/${formatTime(total)}`
            : `${formatTime(current)}/--:--`;
        if (fsPlay) {
            fsPlay.dataset.playbackState = videoState.playing ? "playing" : "paused";
            fsPlay.title = videoState.playing ? uiText("pause", "Pausar") : uiText("play", "Reproduzir");
            fsPlay.setAttribute("aria-label", fsPlay.title);
        }
        setProgressVisual(document.getElementById("fsProgressInput"), document.getElementById("fsProgressBar"), pct, false, !videoState.playing);
        const fsVol = document.getElementById("fsVolume");
        if (fsVol && document.activeElement !== fsVol) fsVol.value = volume;
    }
    syncVideoHudClock();
}

function renderVideoPlayer() {
    ensurePanelPlayerEngine(state?.settings || {});
    renderVideoHud();
    syncPanelPreview();
}

let videoCommandQueue = Promise.resolve();
function videoActionNow(action, params = {}) {
    const sessionId = state?.overlay?.video?.sessionId;
    const payload = { action, ...params };
    if (sessionId && action !== "play" && !payload.sessionId) payload.sessionId = sessionId;
    const task = videoCommandQueue.then(async () => {
        try {
            // Bloco 16: same commandId/compact-ack as the other
            // operational routes — a retry cannot restart the song
            // or bump commandRevision twice; the full snapshot
            // follows over SSE at the ack revision.
            const next = await request("/api/video",
                {method:"POST", body:JSON.stringify(commandBody(payload))});
            return renderCommandAck(next);
        } catch (error) {
            notify(error, "error");
            await loadState({force:true});
            return null;
        }
    });
    videoCommandQueue = task.catch(() => null);
    return task;
}

function videoAction(action, params = {}) {
    // Play/stop change what is on air, so they share the presentation
    // queue: Ocultar -> play ends with the video on air, play ->
    // Ocultar ends hidden. Seek/volume/pause stay on the video queue
    // only, so they never wait behind a presentation action.
    if (action === "play" || action === "stop") {
        return enqueuePresentation(() => videoActionNow(action, params));
    }
    return videoActionNow(action, params);
}

function flushPendingVolume() {
    window.clearTimeout(pendingVolumeTimer);
    pendingVolumeTimer = 0;
    if (pendingVolumeValue === null || pendingVolumeValue === undefined) return;
    const volume = pendingVolumeValue;
    pendingVolumeValue = null;
    void videoAction("volume", { volume });
}

function queueVolumeChange(value) {
    pendingVolumeValue = Math.max(0, Math.min(100, Number(value) || 0));
    window.clearTimeout(pendingVolumeTimer);
    pendingVolumeTimer = window.setTimeout(flushPendingVolume, 120);
}

function seekFromRange(input) {
    const total = Math.max(0, Number(videoState.duration) || 0);
    if (!total) {
        delete input.dataset.dragging;
        renderVideoPlayer();
        return Promise.resolve(null);
    }
    const target = total * (Math.max(0, Math.min(100, Number(input.value) || 0)) / 100);
    input.dataset.seeking = "true";
    return requestSeek(target).finally(() => {
        delete input.dataset.seeking;
        delete input.dataset.dragging;
        renderVideoPlayer();
    });
}

function markProgressDragging(event) {
    event.currentTarget.dataset.dragging = "true";
}

function updateProgressFromInput(event) {
    const input = event.currentTarget;
    input.dataset.dragging = "true";
    const pct = Math.max(0, Math.min(100, Number(input.value) || 0));
    for (const [inputId, fillId] of [["miniProgressInput", "miniProgressBar"], ["fsProgressInput", "fsProgressBar"]]) {
        const range = document.getElementById(inputId);
        if (range) setProgressVisual(range, document.getElementById(fillId), pct, true);
    }
    const total = Math.max(0, Number(videoState.duration) || 0);
    if (total > 0) {
        const label = `${formatTime((pct / 100) * total)}/${formatTime(total)}`;
        for (const id of ["miniPlayerTime", "fullscreenTime"]) {
            const element = document.getElementById(id);
            if (element) element.textContent = label;
        }
    }
}

function finishProgressInput(event) {
    if (event.currentTarget.dataset.seeking === "true") return;
    delete event.currentTarget.dataset.dragging;
    renderVideoPlayer();
}

for (const id of ["miniProgressInput", "fsProgressInput"]) {
    const input = document.getElementById(id);
    if (!input) continue;
    input.addEventListener("pointerdown", markProgressDragging);
    input.addEventListener("keydown", event => {
        if (["ArrowLeft", "ArrowRight", "Home", "End", "PageUp", "PageDown"].includes(event.key)) markProgressDragging(event);
    });
    input.addEventListener("input", updateProgressFromInput);
    input.addEventListener("change", event => { void seekFromRange(event.currentTarget); });
    input.addEventListener("blur", finishProgressInput);
    input.addEventListener("pointercancel", finishProgressInput);
}

// Mini-player controls
document.getElementById("miniPlayPause")?.addEventListener("click", () => videoAction(videoState.playing ? "pause" : "resume"));
document.getElementById("miniRewind10")?.addEventListener("click", () => seekRelative(-10));
document.getElementById("miniForward15")?.addEventListener("click", () => seekRelative(15));
document.getElementById("miniExpand")?.addEventListener("click", openFullscreenModal);
document.getElementById("miniClose")?.addEventListener("click", () => videoAction("stop"));
document.getElementById("miniVolume")?.addEventListener("input", (e) => queueVolumeChange(e.target.value));
document.getElementById("miniVolume")?.addEventListener("change", flushPendingVolume);
document.getElementById("miniVolume")?.addEventListener("blur", flushPendingVolume);

// Maximized panel controls follow the configured panel engine and stay muted locally.
document.getElementById("fullscreenBack")?.addEventListener("click", closeFullscreenModal);
document.getElementById("fsPlayPause")?.addEventListener("click", () => videoAction(videoState.playing ? "pause" : "resume"));
document.getElementById("fsRewind10")?.addEventListener("click", () => seekRelative(-10));
document.getElementById("fsForward15")?.addEventListener("click", () => seekRelative(15));
document.getElementById("fsVolume")?.addEventListener("input", (e) => queueVolumeChange(e.target.value));
document.getElementById("fsVolume")?.addEventListener("change", flushPendingVolume);
document.getElementById("fsVolume")?.addEventListener("blur", flushPendingVolume);

document.addEventListener("keydown", (e) => {
    const modal = document.getElementById("videoFullscreenModal");
    if (e.key === "Escape" && modal && !modal.hidden) closeFullscreenModal();
});

const panelVideoElement = getPanelVideo();
if (panelVideoElement) {
    panelVideoElement.muted = true;
    panelVideoElement.defaultMuted = true;
    panelVideoElement.volume = 0;
    // Clicking the preview controls the OBS output; native browser controls are intentionally disabled.
    panelVideoElement.addEventListener("click", () => {
        if (!panelVideoSyncLock) videoAction(videoState.playing ? "pause" : "resume");
    });
    // Local preview audio only while the panel owns it (no overlay
    // client); any other state re-mutes immediately.
    // Panel-owner end: report immediately (source:"panel") so the
    // timeline closes the song and starts opening comments even with
    // no overlay open. Session-bound: a stale element cannot end a
    // newer session (server also sanity-checks the position).
    panelVideoElement.addEventListener("ended", () => {
        if (videoState.audioOwner !== "panel"
            || (videoState.audioOwnerClientId
                && videoState.audioOwnerClientId !== "panel"
                && videoState.audioOwnerClientId !== panelClientId)
            || !panelVideoElement.dataset.sessionId
            || panelVideoElement.dataset.sessionId !== videoState.sessionId) return;
        request("/api/video", { method: "POST", body: JSON.stringify({
            action: "ended", source: "panel", sourceClientId: panelClientId,
            sessionId: panelVideoElement.dataset.sessionId,
            commandRevision: Number(panelVideoElement.dataset.commandRevision || 0),
            currentTime: panelVideoElement.currentTime || 0,
            duration: Number.isFinite(panelVideoElement.duration) ? panelVideoElement.duration : 0,
            status: "ended"
        }) }).then(next => { if (next) renderState(next); }).catch(() => {});
    });
    for (const eventName of ["waiting", "stalled", "error"]) {
        panelVideoElement.addEventListener(eventName, () => schedulePanelVideoRetry());
    }
    // Owner preview stuck paused by autoplay policy: any operator
    // gesture revives it (followers held for the owner stay held).
    document.addEventListener("pointerdown", () => {
        if (videoState.playing && panelVideoElement.paused && !panelVideoElement.ended
            && !panelVideoHeldForOwner()
            && panelVideoElement.dataset.sessionId === videoState.sessionId) {
            panelVideoElement.play()?.catch?.(() => {});
        }
    }, { passive: true });
    for (const eventName of ["canplay", "playing"]) {
        panelVideoElement.addEventListener(eventName, () => {
            notePanelVideoStable();
            renderVideoHud();
        });
    }
    panelVideoElement.addEventListener("volumechange", () => {
        const audible = videoState.audioOwner === "panel"
            && (videoState.audioOwnerClientId === panelClientId
                || (videoState.audioOwnerClientId === "panel" && !sseConnected))
            && Date.now() - panelAudioOwnerSince >= 120;
        if (!audible
            && (!panelVideoElement.muted || panelVideoElement.volume !== 0)) {
            panelVideoSyncLock = true;
            panelVideoElement.muted = true;
            panelVideoElement.volume = 0;
            window.setTimeout(() => { panelVideoSyncLock = false; }, 0);
        }
    });
}

let fullscreenPreviousFocus = null;
function deactivateFullscreenShell(restoreFocus = true) {
    const modal = document.getElementById("videoFullscreenModal");
    if (modal) modal.hidden = true;
    document.querySelector(".app-shell")?.removeAttribute("inert");
    delete document.body.dataset.mediaFullscreen;
    syncPriorityHud();
    const restore = fullscreenPreviousFocus;
    fullscreenPreviousFocus = null;
    if (restoreFocus && restore?.isConnected) window.requestAnimationFrame(() => restore.focus({ preventScroll: true }));
}
function openFullscreenModal() {
    const modal = document.getElementById("videoFullscreenModal");
    if (!modal || !videoState.url) return;
    fullscreenPreviousFocus = document.activeElement;
    closeDialogsForFullscreen();
    document.querySelector(".app-shell")?.setAttribute("inert", "");
    document.body.dataset.mediaFullscreen = "true";
    modal.hidden = false;
    bringPriorityHudToFront();
    renderVideoPlayer();
    syncPanelPreview();
    window.requestAnimationFrame(() => document.getElementById("fullscreenBack")?.focus({ preventScroll: true }));
}

function closeFullscreenModal() {
    deactivateFullscreenShell();
    // Keep the muted preview running in sync while minimized.
    renderVideoHud();
    syncPanelPreview();
}

// Safe automatic week rollover: only when nothing is actually live.
// Deliberately narrower than profiles::live_reasons (profile switch
// keeps its strict gate): a forgotten paused timer or a timeline left
// ready/paused with nothing on air must not block the week forever.
// Overlay visible, video playing, timer running/waiting and timeline
// running/media/waiting still block. The date is LOCAL: toISOString()
// is UTC, so in UTC-3 the week rolled on Sunday at 21:00, mid meeting.
let calendarNoticeDate = "";
function checkWeekRollover() {
    // Badge/daily text are fetched once per load; a panel left open
    // across midnight would keep yesterday's until reload.
    if (calendarNoticeDate && calendarNoticeDate !== localIso(new Date())) {
        void showCalendarNotice();
    }
    const meeting = state?.meeting;
    if (!meeting?.year || !meeting?.week) return;
    if (state?.overlay?.visible || state?.overlay?.video?.playing) return;
    if (["running", "waiting"].includes(state?.timer?.status)) return;
    if (["running", "media", "waiting"]
        .includes(state?.operation?.timeline?.phase)) return;
    const identity = isoWeekForDate(localIso(new Date()));
    if (identity && (identity.year !== meeting.year || identity.week !== meeting.week)) {
        refreshWeek(identity);
    }
}

// One calendar badge: nearest week within 60 days wins; inside the same
// week the priority is Memorial > convention > assembly > visit >
// other circuit event. Pure (today injected) for tests/week-calendar.cjs.
function calendarBadgeText(calendar, visitWeek, todayIso) {
    const horizon = addDaysIso(todayIso, 60);
    const fmt = (iso, year) => new Date(`${iso}T12:00:00`)
        .toLocaleDateString(interfaceLocale(), { weekday: "short", day: "numeric", month: "short", ...(year ? { year: "numeric" } : {}) });
    const candidates = [];
    const push = (priority, date, text) => {
        const identity = isoWeekForDate(date);
        if (identity) candidates.push({ priority, date, monday: isoWeekMonday(identity.year, identity.week), text });
    };
    if (Number.isFinite(calendar?.memorialDays)
        && calendar.memorialDays >= 0 && calendar.memorialDays <= 60
        && isoWeekForDate(calendar.memorialDate)) {
        push(0, calendar.memorialDate, uiTextFormat("badgeMemorial",
            "Celebração · {date} · sem reunião", { date: fmt(calendar.memorialDate, true) }));
    }
    for (const event of calendar?.events || []) {
        const endDate = event.endDate || event.date;
        if (!isoWeekForDate(event.date) || !isoWeekForDate(endDate)
            || endDate < todayIso || event.date > horizon) continue;
        if (event.kind === "convention") {
            // Range reads start → end with the year once, at the end
            // (both ends when the range crosses the year turn).
            const ranged = event.endDate && event.endDate !== event.date;
            const sameYear = ranged && event.date.slice(0, 4) === event.endDate.slice(0, 4);
            const end = ranged ? ` → ${fmt(event.endDate, true)}` : "";
            push(1, event.date, uiTextFormat("badgeConvention",
                "Congresso · {date}{end} · sem reunião local",
                { date: fmt(event.date, !sameYear), end }));
        } else if (event.kind === "assembly") {
            push(2, event.date, uiTextFormat("badgeAssembly",
                "Assembleia {label} · {date} · sem reunião local",
                { label: event.label || "", date: fmt(event.date, true) }));
        } else {
            push(4, event.date, uiTextFormat("badgeCircuit",
                "{label} · {date}", { label: event.label || event.kind || "", date: fmt(event.date, true) }));
        }
    }
    if (/^\d{4}-W\d{2}$/.test(visitWeek || "") && visitWeek >= isoWeekOf(todayIso)) {
        const [year, week] = visitWeek.split("-W").map(Number);
        const monday = isoWeekMonday(year, week);
        // Round-trip rejects phantom weeks (2027-W53 has no Monday).
        if (isoWeekOf(monday) === visitWeek && monday <= horizon) {
            const mondayLabel = new Date(`${monday}T12:00:00`)
                .toLocaleDateString(interfaceLocale(), { day: "numeric", month: "short" });
            push(3, monday, uiTextFormat("badgeVisit",
                "Visita do viajante · semana de {date}", { date: mondayLabel }));
        }
    }
    candidates.sort((a, b) => a.monday.localeCompare(b.monday)
        || a.priority - b.priority || a.date.localeCompare(b.date));
    return candidates[0]?.text || "";
}
// Atypical-week marks for every kit calendar (week picker first):
// official hub data (/api/calendar) + manual profile dates + visit
// week. Pure for tests/week-calendar.cjs; the kit tints the week,
// dots the days and names it in the legend/tap note.
let lastCalendarData = null;
function calendarMarks(calendar, settings) {
    const marks = [];
    const kindLabels = {
        memorial: uiText("markMemorial", "Celebração"),
        convention: uiText("markConvention", "Congresso"),
        assembly: uiText("markAssembly", "Assembleia"),
        visit: uiText("markVisit", "Visita do viajante"),
        circuit: uiText("markCircuit", "Circuito")
    };
    const kindLabel = (kind) => kindLabels[kind] || kind;
    const push = (kind, date, endDate, label) => {
        if (/^\d{4}-\d{2}-\d{2}$/.test(date || "")) {
            marks.push({ kind, date, endDate: endDate || date, label, kindLabel: kindLabel(kind) });
        }
    };
    // Manual dates already past no longer mark anything: the server
    // drops them from /api/calendar, so re-adding them here from the
    // profile settings only revived stale marks (and the load gate).
    const today = localIso(new Date());
    const memorial = calendar?.memorialDate || settings?.memorialDate || "";
    if (memorial && (calendar?.memorialDate || memorial >= today)) push("memorial", memorial, memorial, uiTextFormat("badgeMemorial",
        "Celebração · {date} · sem reunião", { date: dateLabel(memorial) }));
    const seen = new Set();
    for (const event of calendar?.events || []) {
        if (!event?.date) continue;
        const kind = event.kind === "convention" ? "convention"
            : event.kind === "assembly" ? "assembly" : "circuit";
        seen.add(kind + ":" + event.date);
        if (kind === "convention") {
            push(kind, event.date, event.endDate || addDaysIso(event.date, 2),
                uiTextFormat("markConventionRange", "Congresso · {start} → {end} · sem reunião local",
                    { start: dateLabel(event.date), end: dateLabel(event.endDate || addDaysIso(event.date, 2)) }));
        } else if (kind === "assembly") {
            push(kind, event.date, event.endDate || event.date, uiTextFormat("badgeAssembly",
                "Assembleia {label} · {date} · sem reunião local",
                { label: event.label || "", date: dateLabel(event.date) }).replace("  ", " "));
        } else {
            push(kind, event.date, event.endDate || event.date,
                [event.label || event.kind, dateLabel(event.date)].filter(Boolean).join(" · "));
        }
    }
    // Manual profile dates fill in until the hub automation lands.
    if (settings?.conventionDate && !seen.has("convention:" + settings.conventionDate)
        && addDaysIso(settings.conventionDate, 2) >= today) {
        push("convention", settings.conventionDate, addDaysIso(settings.conventionDate, 2),
            uiTextFormat("markConventionRange", "Congresso · {start} → {end} · sem reunião local",
                { start: dateLabel(settings.conventionDate), end: dateLabel(addDaysIso(settings.conventionDate, 2)) }));
    }
    if (settings?.assemblyDate && !seen.has("assembly:" + settings.assemblyDate)
        && settings.assemblyDate >= today) {
        push("assembly", settings.assemblyDate, settings.assemblyDate,
            uiTextFormat("markAssemblyDate", "Assembleia · {date} · sem reunião local",
                { date: dateLabel(settings.assemblyDate) }));
    }
    const visit = settings?.circuitVisitWeek || "";
    if (/^\d{4}-W\d{2}$/.test(visit)) {
        const [year, week] = visit.split("-W").map(Number);
        const monday = isoWeekMonday(year, week);
        if (isoWeekOf(monday) === visit && addDaysIso(monday, 6) >= today) {
            push("visit", monday, addDaysIso(monday, 6), uiTextFormat("badgeVisit",
                "Visita do viajante · semana de {date}", { date: dateLabel(monday) }));
        }
    }
    return marks;
}
let calendarMarksRefresh = null;
// Same /api/calendar fetch the remote does when its week dialog opens,
// without repeating the boot notices (Memorial/year/daily toasts).
function refreshCalendarMarks() {
    if (calendarMarksRefresh) return calendarMarksRefresh;
    calendarMarksRefresh = (async () => {
        try {
            const response = await fetch("/api/calendar");
            const { calendar } = await response.json();
            if (!calendar) return;
            lastCalendarData = calendar;
            applyCalendarMarks();
            updateWeekDateResult();
        } catch { /* calendar is optional; panel works offline */ }
        finally { calendarMarksRefresh = null; }
    })();
    return calendarMarksRefresh;
}
function applyCalendarMarks(settings = state?.settings) {
    const marks = calendarMarks(lastCalendarData, settings || {});
    document.querySelectorAll("[data-ui-calendar]").forEach((host) =>
        window.UIKit?.setCalendarMarks(host, marks));
}
// Marks overlapping a week identity (for the load confirmation and
// the select-date warning). Theme/scripture/venue from the hub ride
// along in the label when /api/calendar provided them. Visit/circuit
// weeks are normal meeting weeks: they stay marked on the calendar
// (calendarMarks) but never gate or warn as "sem reunião local".
function specialDatesInWeek(identity, calendar = lastCalendarData, settings = state?.settings) {
    if (!identity?.year || !identity?.week) return [];
    const monday = isoWeekMonday(identity.year, identity.week);
    const sunday = addDaysIso(monday, 6);
    return calendarMarks(calendar, settings || {})
        .filter(mark => mark.kind !== "visit" && mark.kind !== "circuit")
        .filter(mark => (mark.endDate || mark.date) >= monday && mark.date <= sunday)
        .map(mark => {
            const detail = (calendar?.specialDates || [])
                .find(d => d.kind === mark.kind && d.date === mark.date);
            const extra = [detail?.theme, detail?.scripture, detail?.venue].filter(Boolean).join(" · ");
            return extra ? { ...mark, label: `${mark.label} (${extra})` } : mark;
        });
}
// One summary toast for an atypical week (never a stack): the warning
// tone/icon is reserved for Celebração (sem reunião); assembly and
// convention are information. The class lets CSS keep the toast off
// the open week calendar.
function notifySpecialWeek(marks, key) {
    if (!marks?.length) return;
    const summary = [...new Set(marks.map((mark) => mark.label).filter(Boolean))].join(" · ");
    if (!summary) return;
    notify(summary, marks.some((mark) => mark.kind === "memorial") ? "warning" : "info",
        { key, className: "toast-special-week" });
}
function hubSpecialDate(kind) {
    return (lastCalendarData?.specialDates || []).find(d => d.kind === kind && d.source === "hub") || null;
}

window.setInterval(checkWeekRollover, 5 * 60 * 1000);

// Append the OBS suffix once: showCalendarNotice re-runs at midnight
// and used to stack "· OBS conectado" on every run. Pure for tests.
function obsBadgeText(current, connected) {
    const text = String(current || "");
    if (/OBS (des)?conectado/.test(text)) return text;
    return text + (connected ? " · OBS conectado" : " · OBS desconectado");
}

// Domain calendar notice (Memorial, year text, daily text) once per panel load.
async function showCalendarNotice() {
    try {
        const response = await fetch("/api/calendar");
        const { calendar } = await response.json();
        if (!calendar) return;
        lastCalendarData = calendar;
        applyCalendarMarks();
        if (!settingsDraft && state?.settings) updateProfileDateSummaries(state.settings);
        const badge = document.getElementById("calendarBadge");
        const todayIso = localIso(new Date());
        calendarNoticeDate = todayIso;
        const badgeText = calendarBadgeText(calendar, state?.settings?.circuitVisitWeek, todayIso);
        badge.hidden = !badgeText;
        if (badgeText) badge.textContent = badgeText;
        if (Number.isFinite(calendar.memorialDays) && calendar.memorialDays >= 0 && calendar.memorialDays <= 60
            && isoWeekForDate(calendar.memorialDate)) {
            const date = new Date(`${calendar.memorialDate}T12:00:00`).toLocaleDateString(interfaceLocale(), { weekday: "long", day: "numeric", month: "long" });
            notify(calendar.memorialDays === 0
                ? `Hoje é a Celebração da morte de Jesus (${date}). Não há reunião.`
                : `Celebração da morte de Jesus: ${date} (em ${calendar.memorialDays} dia(s)). Nesse dia não há reunião.`, "warning");
        }
        if (calendar.meetingTimes?.midweekTime) {
            const days = ["domingo", "segunda", "terça", "quarta", "quinta", "sexta", "sábado"];
            const mt = calendar.meetingTimes;
            const current = document.getElementById("congregationCurrent");
            if (current && !current.textContent.includes("·")) {
                current.textContent += ` · ${days[mt.midweekDay]} ${String(mt.midweekTime).slice(0, 5)} · ${days[mt.weekendDay]} ${String(mt.weekendTime).slice(0, 5)}`;
            }
            if (mt.futureFrom) notify(`Horário da reunião muda em ${mt.futureFrom}. Confira no site oficial.`, "warning");
        }
        try {
            const appStatus = await (await fetch("/api/app/status")).json();
            if (appStatus.obs?.enabled) {
                const badge = document.getElementById("readinessBadge");
                if (badge) badge.textContent = obsBadgeText(badge.textContent, appStatus.obs.connected);
            }
        } catch { /* app status optional */ }
        const dailyLabel = calendar.dailyStale ? `Texto diário (de ${calendar.dailyDate}, offline)` : "Texto diário";
        const lines = [calendar.yearText && `Texto do ano: ${calendar.yearText}`, calendar.dailyText && `${dailyLabel}: ${calendar.dailyText}`].filter(Boolean);
        if (lines.length) notify(lines.join(" · "), "info");
    } catch { /* calendar is optional; panel works offline */ }
}

// Self-update (GitHub, 3 channels): check is read-only and shows the
// source/version/date/sha/run/size before anything installs; apply
// only on click. The server decides the channel from the saved setting.
function updateSourceLabel(source) {
    if (source === "alpha") return uiText("updateSourceAlpha", "Alpha (mais novo, instável)");
    if (source === "dev") return uiText("updateSourceDev", "Teste (pre-release)");
    return uiText("updateSourceStable", "Estável (Release)");
}
function renderUpdateDetails(result) {
    const details = document.getElementById("updateDetails");
    if (!details) return;
    if (result.empty || !result.source) { details.hidden = true; return; }
    const date = result.publishedAt
        ? new Date(result.publishedAt).toLocaleDateString()
        : "—";
    const size = result.assetSize
        ? `${(result.assetSize / (1024 * 1024)).toFixed(1)} MB`
        : "—";
    const values = {
        source: updateSourceLabel(result.source),
        version: result.latestVersion || result.currentVersion,
        run: result.runId || "—",
        sha: (result.sha || "").slice(0, 7) || "—",
        date, size,
    };
    let line = result.source === "alpha"
        ? uiTextFormat("updateDetailsAlphaLine",
            `Fonte: ${values.source} · versão v${values.version} · run ${values.run} · commit ${values.sha} · ${date} · ${size}`, values)
        : uiTextFormat("updateDetailsLine",
            `Fonte: ${values.source} · versão v${values.version} · ${date} · ${size}`, values);
    if (result.digestAvailable === false) {
        line += ` ${uiText("updateDetailsNoDigest", "Sem resumo SHA-256 publicado: a instalação será recusada.")}`;
    }
    details.textContent = line;
    details.hidden = false;
}
// The server decides the channel from the SAVED setting: a channel
// changed in the settings draft must be saved before check/apply, or
// the check silently answers for the old channel. Saves only the
// channel (other draft edits stay pending) and rebases the draft so
// Aplicar does not resend it. Returns false (with a clear status)
// when the save fails.
async function ensureUpdateChannelSaved(status) {
    const draftChannel = settingsDraft?.settings?.updateChannel;
    const savedChannel = state?.settings?.updateChannel || "stable";
    if (!draftChannel || draftChannel === savedChannel) return true;
    try {
        const payload = await request("/api/settings", {
            method: "POST",
            body: JSON.stringify({ settings: { updateChannel: draftChannel } })
        });
        const nextState = requireStatePayload(payload);
        if (settingsDraft?.baseSettings) settingsDraft.baseSettings.updateChannel = draftChannel;
        renderState(nextState);
        // renderState re-syncs the form from saved settings; restore
        // the still-pending draft fields other than the channel.
        if (settingsDraft) syncSettingsDraftForm();
        return true;
    } catch (error) {
        status.textContent = uiText("updateChannelSaveFailed",
            "Não consegui salvar o canal escolhido; a verificação foi cancelada para não responder pelo canal antigo. Clique em Aplicar e tente de novo.");
        return false;
    }
}
// Update errors are localized here: the raw server text (URLs, HTTP
// codes) never reaches the screen. Rate limits carry errorCode +
// retryAfterSeconds from the server.
function updateErrorText(error, fallbackKey, fallback) {
    const code = error?.code || error?.payload?.errorCode || "";
    if (code === "githubRateLimited") {
        const wait = Math.max(0, Number(error?.payload?.retryAfterSeconds) || 0);
        if (!wait) return uiText("githubRateLimitedNoWait",
            "O GitHub limitou as consultas agora. Tente de novo daqui a pouco.");
        const label = wait >= 120 ? `${Math.ceil(wait / 60)} min` : `${wait} s`;
        return uiTextFormat("githubRateLimited",
            `O GitHub limitou as consultas agora. Tente de novo em cerca de ${label}.`,
            { wait: label });
    }
    return uiText(fallbackKey, fallback);
}
async function checkForUpdate({ force = true, auto = false } = {}) {
    // Installing: a check would overwrite the installing status/apply.
    // updateApplying is declared below; calls only happen after load.
    if (updateApplying) return null;
    const status = document.getElementById("updateStatus");
    const apply = document.getElementById("updateApply");
    if (!status || !apply) return null;
    if (!auto && !await ensureUpdateChannelSaved(status)) { apply.hidden = true; return null; }
    if (force) status.textContent = uiText("updateChecking", "Verificando…");
    try {
        const result = await request(force ? "/api/update/check?force=1" : "/api/update/check", { cache: "no-store" });
        document.getElementById("updateCurrentVersion").textContent = `v${result.currentVersion}`;
        renderUpdateDetails(result);
        if (result.empty) {
            // Distinct empty state per channel, localized here; the
            // server message is the fallback.
            const key = result.channel === "dev" ? "updateEmptyDev"
                : result.channel === "alpha" ? "updateEmptyAlpha" : "updateEmptyStable";
            status.textContent = uiTextFormat(key, result.message || "",
                { version: result.stableVersion || "?" });
            apply.hidden = true;
        } else if (result.updateAvailable) {
            status.textContent = updateAvailableText(result);
            apply.hidden = false;
        } else if (result.staleCache) {
            // GitHub could not be asked now; the saved answer may
            // predate a newer build, so never claim "already latest".
            status.textContent = uiText("updateStaleCache",
                "Não consegui confirmar agora no GitHub (limite de consultas ou rede). Pela última consulta guardada não há atualização, mas pode ter build mais novo. Tente de novo daqui a pouco.");
            apply.hidden = true;
        } else {
            status.textContent = result.channel === "alpha"
                ? uiText("updateAlreadyAlpha", "Você já está no build Alpha mais recente da main.")
                : uiText("updateLatest", "Você já está na versão mais recente.");
            apply.hidden = true;
        }
        return result;
    } catch (error) {
        if (force) {
            status.textContent = updateErrorText(error, "updateCheckFailed",
                "Não foi possível verificar a atualização agora. Tente de novo daqui a pouco.");
        }
        return null;
    }
}
function updateAvailableText(result) {
    if (result.returnToStable) {
        return uiTextFormat("updateReturnStableVersion",
            `Voltar para a versão estável v${result.latestVersion} (você está numa versão de teste)`,
            { version: result.latestVersion });
    }
    if (result.source === "alpha") {
        return uiTextFormat("updateAlphaAvailableVersion",
            `Novo build Alpha disponível (run ${result.runId})`,
            { run: result.runId });
    }
    return uiTextFormat(result.prerelease ? "updateDevAvailableVersion" : "updateAvailableVersion",
        result.prerelease ? `Nova versão de teste disponível: v${result.latestVersion}` : `Nova versão disponível: v${result.latestVersion}`,
        { version: result.latestVersion });
}
// Installing state after the click: the server downloads, verifies and
// installs in this single request. Real progress comes from polling
// /api/app/status (updateProgress, localhost-only): percent when the
// server knows the total, honest indeterminate otherwise (LAN panel
// gets 403 there and simply keeps the travelling bar).
// Shown both inline in Settings and as a keyed toast (the settings
// dialog may be closed when applying from the update toast), reusing
// the media-download toast pattern; reduced motion is handled by
// ui-kit.css (static bar, slower spinner).
let updateApplying = false;
let updateProgressTimer = 0;
function stopUpdateProgressPoll() {
    window.clearInterval(updateProgressTimer);
    updateProgressTimer = 0;
}
function startUpdateProgressPoll() {
    stopUpdateProgressPoll();
    let inFlight = false;
    const tick = async () => {
        if (inFlight || !updateApplying) return;
        inFlight = true;
        try {
            const response = await fetch("/api/app/status", { cache: "no-store" });
            if (!response.ok) { stopUpdateProgressPoll(); return; }
            const progress = (await response.json())?.updateProgress;
            if (!updateApplying || !progress) return;
            // percent null = sem total/fase sem bytes: 0 = indeterminado
            // no ui-kit (barra viajante), nunca % inventado.
            const percent = Number.isFinite(progress.percent)
                ? Math.max(0, Math.min(100, progress.percent)) : 0;
            // Só o visual (aria-hidden): sem re-notify a cada tick,
            // leitor de tela ouve início/fim, não a porcentagem.
            for (const bar of [
                document.getElementById("updateInstallProgress"),
                document.querySelector("#updateInstallingToast .toast-progress"),
            ]) {
                if (!bar || bar.hidden) continue;
                bar.setAttribute("aria-valuenow", String(Math.round(percent)));
                if (bar.firstElementChild) bar.firstElementChild.style.width = `${percent}%`;
            }
        } catch (_) {
            // Servidor reiniciando no fim do apply: mantém o estado.
        } finally {
            inFlight = false;
        }
    };
    updateProgressTimer = window.setInterval(tick, 500);
    void tick();
}
function renderUpdateInstalling(phase) {
    // phase: "installing" | "reloading" | "failed" | "idle"
    const bar = document.getElementById("updateInstallProgress");
    if (bar) {
        bar.hidden = phase !== "installing" && phase !== "reloading";
        if (!bar.hidden) {
            const percent = phase === "reloading" ? 100 : 0;
            bar.setAttribute("aria-valuenow", String(percent));
            bar.firstElementChild.style.width = `${percent}%`;
        }
    }
    if (phase === "installing" || phase === "reloading") {
        notify(uiText(phase === "reloading" ? "updateInstalledReloading" : "updateInstalling",
            phase === "reloading" ? "Atualizado. Recarregando…"
                : "Baixando e instalando… o painel reinicia sozinho."), "info", {
            key: "app-update",
            id: "updateInstallingToast",
            spinner: true,
            duration: 0,
            hideClose: true,
            announceDetail: true,
            record: false,
            progress: phase === "reloading" ? 100 : 0,
            detail: phase === "installing"
                ? uiText("updateInstallingDetail",
                    "Não feche o painel; quando terminar, ele recarrega sozinho na nova versão.")
                : ""
        });
    }
}
async function applyUpdate() {
    const status = document.getElementById("updateStatus");
    const apply = document.getElementById("updateApply");
    if (!status || !apply || updateApplying) return;
    // Guard before the await: a second click while the channel saves
    // must not start a second apply. Check/channel lock too, so the
    // installing state cannot be overwritten mid-flight.
    updateApplying = true;
    const check = document.getElementById("updateCheck");
    const channel = document.getElementById("updateChannel");
    if (check) check.disabled = true;
    if (channel) channel.disabled = true;
    if (!await ensureUpdateChannelSaved(status)) {
        updateApplying = false;
        if (check) check.disabled = false;
        if (channel) channel.disabled = false;
        return;
    }
    apply.disabled = true;
    status.textContent = uiText("updateInstalling", "Baixando e instalando… o painel reinicia sozinho.");
    renderUpdateInstalling("installing");
    startUpdateProgressPoll();
    try {
        await request("/api/update/apply", { method: "POST" });
        stopUpdateProgressPoll();
        status.textContent = uiText("updateInstalledReloading", "Atualizado. Recarregando…");
        renderUpdateInstalling("reloading");
        setTimeout(() => location.reload(), 2500);
    } catch (error) {
        stopUpdateProgressPoll();
        const message = updateErrorText(error, "updateApplyFailed",
            "A atualização falhou; nada foi alterado. Tente de novo daqui a pouco.");
        status.textContent = message;
        renderUpdateInstalling("failed");
        notify(message, "error", { key: "app-update" });
        apply.disabled = false;
        if (check) check.disabled = false;
        if (channel) channel.disabled = false;
        updateApplying = false;
    }
}
document.getElementById("updateCheck")?.addEventListener("click", () => { void checkForUpdate({ force: true }); });
document.getElementById("updateApply")?.addEventListener("click", () => { void applyUpdate(); });

// ---- Aviso automático de atualização (bloco 14) ----
// Verifica ao abrir o painel e de tempos em tempos (cadência de 6 h,
// mesma do app; o servidor ainda tem cache próprio), e avisa por toast
// com "Baixar e instalar". Nunca durante a reunião: o aviso espera o
// fim. Fechar o toast adia 3 dias (build nova avisa na hora). Nada
// baixa/instala sem clique + confirmação.
const UPDATE_AUTO_CHECK_MS = 6 * 60 * 60 * 1000;
const UPDATE_DISMISS_REOFFER_MS = 3 * 24 * 60 * 60 * 1000;
let pendingUpdateResult = null;
let updateToastActionClicked = false;
function updateMeetingActive() {
    const phase = String(state?.operation?.timeline?.phase || "idle");
    return state?.timer?.status === "running" || (phase !== "idle" && phase !== "complete");
}
function updateIdentityOf(result) {
    return `${result.channel || result.source || "stable"}:${result.runId || result.latestVersion || ""}`;
}
function updateDismissedRecently(result) {
    try {
        const raw = JSON.parse(localStorage.getItem("mpUpdateDismissed") || "null");
        return !!raw && raw.identity === updateIdentityOf(result)
            && Date.now() - Number(raw.at || 0) < UPDATE_DISMISS_REOFFER_MS;
    } catch { return false; }
}
function confirmApplyUpdate(result) {
    if (pendingConfirmAction || elements.confirmDialog.open) {
        openSettingsDialog("general");
        return;
    }
    pendingConfirmAction = () => { restoreConfirmLabels(); void applyUpdate(); };
    elements.confirmTitle.textContent = uiText("updateInstallConfirmTitle", "Baixar e instalar a atualização?");
    elements.confirmMessage.textContent = `${updateAvailableText(result)} `
        + uiText("updateInstallConfirm", "O painel baixa, confere o SHA-256, instala e reinicia sozinho.");
    if (elements.confirmAction) {
        elements.confirmAction.textContent = uiText("updateInstallNow", "Baixar e instalar");
        elements.confirmAction.classList.remove("button-modal-danger");
    }
    if (elements.confirmCancel) {
        elements.confirmCancel.textContent = uiText("cancel", "Cancelar");
    }
    showDialog(elements.confirmDialog);
    elements.confirmDialog.addEventListener("close", () => {
        if (pendingConfirmAction) pendingConfirmAction = null;
        restoreConfirmLabels();
    }, { once: true });
}
function maybeToastUpdate(result) {
    // Installing toast owns the app-update key until reload/failure;
    // keep the pending offer for after.
    if (updateApplying) return;
    if (!result?.updateAvailable) { pendingUpdateResult = null; return; }
    if (updateDismissedRecently(result)) return;
    if (updateMeetingActive()) { pendingUpdateResult = result; return; }
    pendingUpdateResult = null;
    updateToastActionClicked = false;
    notify(updateAvailableText(result), "info", {
        key: "app-update",
        duration: 30000,
        detail: uiTextFormat("updateToastDetail", `Canal ${updateSourceLabel(result.source)} · nada baixa sem o seu clique.`, { channel: updateSourceLabel(result.source) }),
        action: {
            label: uiText("updateInstallNow", "Baixar e instalar"),
            onClick: () => { updateToastActionClicked = true; confirmApplyUpdate(result); }
        },
        onDismiss: () => {
            // O clique na ação também fecha o toast (user): só o fechar
            // manual adia o aviso por 3 dias.
            setTimeout(() => {
                if (updateToastActionClicked) return;
                try {
                    localStorage.setItem("mpUpdateDismissed", JSON.stringify({
                        identity: updateIdentityOf(result), at: Date.now()
                    }));
                } catch { /* sem storage, avisa de novo na próxima */ }
            }, 0);
        }
    });
}
async function checkUpdateAutomatically() {
    // Aviso adiado pela reunião entra assim que ela termina.
    if (pendingUpdateResult && !updateMeetingActive()) {
        maybeToastUpdate(pendingUpdateResult);
        return;
    }
    let last = 0;
    try { last = Number(localStorage.getItem("mpUpdateLastAutoCheck") || 0); } catch { /* segue */ }
    if (Date.now() - last < UPDATE_AUTO_CHECK_MS) return;
    const result = await checkForUpdate({ force: false, auto: true });
    if (result) { try { localStorage.setItem("mpUpdateLastAutoCheck", String(Date.now())); } catch { /* segue */ } }
    if (result) maybeToastUpdate(result);
}
window.setTimeout(() => { void checkUpdateAutomatically(); }, 5000);
window.setInterval(() => { void checkUpdateAutomatically(); }, 60 * 60 * 1000);
document.addEventListener("visibilitychange", () => {
    if (document.visibilityState === "visible") void checkUpdateAutomatically();
});

// ---- Congregation profiles (Netflix-style picker) + profile calendar dates ----
const PROFILE_COLORS = ["#2a6b77", "#942924", "#ab7800", "#577375", "#4f2b0f", "#345050"];
let profilesManageMode = false;
let profileEditingId = null;

function activeProfileOf(source) {
    const list = source?.profiles || [];
    return list.find(p => p.id === source?.activeProfileId) || list[0] || null;
}
function profileInitial(profile) {
    return (profile?.name || "C").trim().charAt(0).toUpperCase() || "C";
}
function renderProfileTrigger(source) {
    const profile = activeProfileOf(source);
    if (!profile) return;
    const avatar = document.getElementById("profileAvatar");
    avatar.textContent = profileInitial(profile);
    avatar.style.background = profile.color || PROFILE_COLORS[0];
    avatar.style.color = profile.color === "#ab7800" ? "#17110b" : "#fff";
    document.getElementById("profileTriggerName").textContent = profile.name;
    const settingsProfileName = document.getElementById("settingsProfileName");
    if (settingsProfileName) settingsProfileName.textContent = profile.name;
    // Narrow widths show only the avatar; the name stays in the accessible
    // name (and tooltip) at every width.
    const profileTrigger = document.getElementById("profileTrigger");
    profileTrigger.setAttribute("aria-label",
        uiTextFormat("profileTriggerLabel", "Congregação atual: {name}. Trocar de congregação", { name: profile.name }));
    profileTrigger.title = profile.name;
    // First open with 2+ profiles: ask who's using the panel (once/session).
    if ((source.profiles || []).length > 1
        && !sessionStorage.getItem("mp-profile-chosen")
        && !document.getElementById("profilesDialog").open) {
        openProfilesDialog();
    }
}
function profileSubtitle(profile) {
    const parts = [];
    if (profile.congregation?.name && profile.congregation.name !== profile.name) parts.push(profile.congregation.name);
    if (profile.circuitSection) parts.push(`${profile.circuitSection}${profile.circuitGroup ? " " + profile.circuitGroup : ""}`);
    return parts.join(" · ");
}
function renderProfilesGrid() {
    const grid = document.getElementById("profilesGrid");
    grid.replaceChildren();
    (state?.profiles || []).forEach((profile, index) => {
        const card = document.createElement("button");
        card.type = "button";
        card.className = "profile-card" + (profile.id === state.activeProfileId ? " is-active" : "");
        card.style.setProperty("--profile-index", index);
        const avatar = document.createElement("span");
        avatar.className = "profile-avatar";
        avatar.setAttribute("aria-hidden", "true");
        avatar.style.background = profile.color || PROFILE_COLORS[index % PROFILE_COLORS.length];
        avatar.style.color = profile.color === "#ab7800" ? "#17110b" : "#fff";
        avatar.textContent = profileInitial(profile);
        const name = document.createElement("strong");
        name.textContent = profile.name;
        card.append(avatar, name);
        const sub = profileSubtitle(profile);
        if (sub) { const small = document.createElement("small"); small.textContent = sub; card.append(small); }
        if (profile.id === state.activeProfileId) {
            const badge = document.createElement("span");
            badge.className = "profile-active-badge";
            badge.textContent = uiText("profileActive", "Em uso");
            card.append(badge);
        }
        card.addEventListener("click", () => {
            if (profilesManageMode) openProfileEditor(profile);
            else switchProfile(profile);
        });
        grid.append(card);
    });
}
function setProfilesManageMode(on, showHint = true) {
    profilesManageMode = on;
    document.getElementById("profilesManage").setAttribute("aria-pressed", String(on));
    if (!on) hideProfileEditor();
    const hint = document.getElementById("profilesHint");
    hint.hidden = !showHint;
    if (showHint) hint.textContent = on
        ? uiText("profilesManageHint", "Selecione um perfil para renomear, mudar a cor ou excluir.")
        : uiText("profilesPickHint", "Selecione um perfil para usar o painel com ele.");
}
function openProfilesDialog() {
    // The picker always opens in pick mode: manage mode left on from a
    // create/edit would turn the next card tap into an edit, not a switch.
    setProfilesManageMode(false, false);
    renderProfilesGrid();
    const dialog = document.getElementById("profilesDialog");
    dialog.classList.add("is-opening");
    window.setTimeout(() => dialog.classList.remove("is-opening"), 900);
    // Explicit return target: a mouse click may not have focused the
    // trigger yet, and auto-open has no opener at all.
    showDialog(document.getElementById("profilesDialog"), document.getElementById("profileTrigger"));
    document.querySelector(".profile-card.is-active")?.focus({ preventScroll: true });
}
let profileEditorLeaveTimer = 0;
function hideProfileEditor() {
    const editor = document.getElementById("profileEditor");
    if (editor.hidden) return;
    if (document.body.dataset.motion === "off") { editor.hidden = true; return; }
    editor.classList.add("is-leaving");
    window.clearTimeout(profileEditorLeaveTimer);
    profileEditorLeaveTimer = window.setTimeout(() => {
        profileEditorLeaveTimer = 0;
        editor.hidden = true;
        editor.classList.remove("is-leaving");
    }, 160);
}
function closeProfileEditor() {
    hideProfileEditor();
    const card = [...document.querySelectorAll(".profile-card")]
        .find((el, i) => state?.profiles?.[i]?.id === profileEditingId)
        || document.querySelector(".profile-card.is-active");
    card?.focus({ preventScroll: true });
}
async function profilesAction(payload) {
    const result = await request("/api/profiles", { method: "POST", body: JSON.stringify(payload) });
    if (state && Array.isArray(result.profiles)) { state.profiles = result.profiles; state.activeProfileId = result.activeProfileId; }
    renderProfileTrigger(state);
    renderProfilesGrid();
    return result;
}
async function switchProfile(profile) {
    sessionStorage.setItem("mp-profile-chosen", "1");
    if (profile.id === state?.activeProfileId) {
        closeDialog(document.getElementById("profilesDialog"));
        return;
    }
    if (settingsDraftDirty) {
        const hint = document.getElementById("profilesHint");
        hint.hidden = false;
        hint.textContent = uiText("profileDraftDirty", "Salve ou descarte as configurações em edição antes de trocar de perfil.");
        return;
    }
    const pendingCard = [...document.querySelectorAll("#profilesGrid .profile-card")]
        .find((el, i) => state?.profiles?.[i]?.id === profile.id);
    pendingCard?.classList.add("is-pending");
    pendingCard?.setAttribute("aria-busy", "true");
    try {
        await profilesAction({ action: "switch", id: profile.id });
    } catch (error) {
        pendingCard?.classList.remove("is-pending");
        pendingCard?.removeAttribute("aria-busy");
        if (error.code !== "liveMeeting") { notify(error, "error"); return; }
        const ok = window.confirm(uiText("profileLiveConfirm",
            "Há uma reunião em andamento. Trocar de congregação mesmo assim? A cena no ar não muda; capa e horários novos valem na próxima atualização."));
        if (!ok) return;
        try { await profilesAction({ action: "switch", id: profile.id, confirmLive: true }); }
        catch (retryError) { notify(retryError, "error"); return; }
    }
    closeDialog(document.getElementById("profilesDialog"));
    notify(uiTextFormat("profileSwitched", "Perfil ativo: {name}.", { name: profile.name }), "success");
    showCalendarNotice?.();
}
function openProfileEditor(profile) {
    profileEditingId = profile.id;
    const editor = document.getElementById("profileEditor");
    // Reopening during the leave animation must cancel the pending
    // hide, or the timer closes the editor the operator just opened.
    window.clearTimeout(profileEditorLeaveTimer);
    profileEditorLeaveTimer = 0;
    editor.classList.remove("is-leaving");
    editor.hidden = false;
    editor.classList.remove("is-entering");
    void editor.offsetWidth;
    editor.classList.add("is-entering");
    document.getElementById("profileEditorName").value = profile.name;
    const colors = document.getElementById("profileEditorColors");
    colors.replaceChildren();
    for (const color of PROFILE_COLORS) {
        const swatch = document.createElement("button");
        swatch.type = "button";
        swatch.className = "profile-color-swatch";
        swatch.style.background = color;
        swatch.dataset.color = color;
        swatch.setAttribute("aria-pressed", String(color === profile.color));
        swatch.setAttribute("aria-label", { "#2a6b77": "Verde-azulado", "#942924": "Vinho", "#ab7800": "Dourado", "#577375": "Cinza-esverdeado", "#4f2b0f": "Marrom", "#345050": "Verde escuro" }[color] || color);
        swatch.addEventListener("click", () => {
            colors.querySelectorAll(".profile-color-swatch").forEach(el =>
                el.setAttribute("aria-pressed", String(el === swatch)));
        });
        colors.append(swatch);
    }
    document.getElementById("profileEditorDelete").disabled =
        profile.id === state?.activeProfileId || (state?.profiles || []).length <= 1;
    document.getElementById("profileEditorName").focus({ preventScroll: true });
}
document.getElementById("profileTrigger").addEventListener("click", openProfilesDialog);
document.getElementById("profilesDialog").addEventListener("close", () => {
    sessionStorage.setItem("mp-profile-chosen", "1");
});
document.getElementById("profilesClose").addEventListener("click", () => {
    sessionStorage.setItem("mp-profile-chosen", "1");
    closeDialog(document.getElementById("profilesDialog"));
});
document.getElementById("profilesManage").addEventListener("click", () => {
    setProfilesManageMode(!profilesManageMode);
});
// Arrow keys walk the picker grid like the Netflix-style picker it mirrors.
document.getElementById("profilesGrid").addEventListener("keydown", event => {
    const steps = { ArrowRight: 1, ArrowLeft: -1 };
    if (!(event.key in steps) && event.key !== "ArrowDown" && event.key !== "ArrowUp") return;
    const cards = [...document.querySelectorAll("#profilesGrid .profile-card")];
    const index = cards.indexOf(document.activeElement);
    if (index < 0) return;
    event.preventDefault();
    if (event.key in steps) {
        cards[Math.min(cards.length - 1, Math.max(0, index + steps[event.key]))]?.focus();
        return;
    }
    const current = cards[index];
    const rows = cards.filter(card => event.key === "ArrowDown"
        ? card.offsetTop > current.offsetTop : card.offsetTop < current.offsetTop);
    const targetRow = event.key === "ArrowDown"
        ? Math.min(...rows.map(card => card.offsetTop)) : Math.max(...rows.map(card => card.offsetTop));
    rows.filter(card => card.offsetTop === targetRow)
        .sort((a, b) => Math.abs(a.offsetLeft - current.offsetLeft) - Math.abs(b.offsetLeft - current.offsetLeft))[0]?.focus();
});
document.getElementById("profileCreate").addEventListener("click", async () => {
    try {
        const result = await profilesAction({ action: "create", profile: {} });
        const created = result.profiles[result.profiles.length - 1];
        setProfilesManageMode(true);
        openProfileEditor(created);
        notify(uiText("profileCreated", "Perfil criado. Renomeie e depois busque a congregação em Configurações › Congregação."));
    } catch (error) { notify(error, "error"); }
});
document.getElementById("profileEditorCancel").addEventListener("click", closeProfileEditor);
document.getElementById("profileEditorDelete").addEventListener("click", async () => {
    if (!profileEditingId) return;
    if (!window.confirm(uiText("profileDeleteConfirm", "Excluir este perfil? A congregação, as datas e o histórico de reuniões dele serão removidos deste computador."))) return;
    try {
        await profilesAction({ action: "delete", id: profileEditingId });
        closeProfileEditor();
    } catch (error) { notify(error, "error"); }
});
document.getElementById("profileEditor").addEventListener("submit", async event => {
    event.preventDefault();
    const color = document.querySelector("#profileEditorColors .profile-color-swatch[aria-pressed='true']")?.dataset.color;
    try {
        await profilesAction({ action: "update", id: profileEditingId, profile: {
            name: document.getElementById("profileEditorName").value.trim(),
            ...(color ? { color } : {})
        } });
        // Saved: back to pick mode so tapping a card switches to it.
        setProfilesManageMode(false);
        closeProfileEditor();
    } catch (error) { notify(error, "error"); }
});


// Export/import one congregation profile (file, no secrets) and the
// per-profile meeting history. Both localhost-only on the server.
function downloadJson(filename, value) {
    const blob = new Blob([JSON.stringify(value, null, 2)], { type: "application/json" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = filename;
    link.click();
    URL.revokeObjectURL(link.href);
}
document.getElementById("profileExport")?.addEventListener("click", async () => {
    try {
        const result = await profilesAction({ action: "export", id: profileEditingId || state?.activeProfileId || "" });
        const name = (result.profileFile?.profile?.name || "perfil").replace(/[^\p{L}\p{N}-]+/gu, "-");
        downloadJson(`meetingpanel-perfil-${name}.json`, result.profileFile);
        notifyKey("profileExported", "Perfil exportado. Leve o arquivo para o outro computador.");
    } catch (error) { notify(error, "error"); }
});
document.getElementById("profileImport")?.addEventListener("click", () =>
    document.getElementById("profileImportFile")?.click());
document.getElementById("profileImportFile")?.addEventListener("change", async event => {
    const file = event.target.files?.[0];
    event.target.value = "";
    if (!file) return;
    try {
        const profileFile = JSON.parse(await file.text());
        let payload = { action: "import", profileFile };
        for (let attempt = 0; attempt < 3; attempt += 1) {
            try {
                await profilesAction(payload);
                notifyKey("profileImported", "Perfil importado.", "success");
                return;
            } catch (error) {
                if (error?.code === "profileExists" || error?.errorCode === "profileExists") {
                    if (!window.confirm(uiTextFormat("profileOverwriteConfirm",
                        "Já existe o perfil {name} neste computador. Substituir pelos dados do arquivo?",
                        { name: error.payload?.existingName || profileFile?.profile?.name || "" }))) return;
                    payload = { ...payload, confirmOverwrite: true };
                } else if (error?.code === "liveMeeting" || error?.errorCode === "liveMeeting") {
                    if (!window.confirm(uiText("profileImportLiveConfirm",
                        "Há uma reunião em andamento e este é o perfil ativo. Substituir mesmo assim?"))) return;
                    payload = { ...payload, confirmOverwrite: true, confirmLive: true };
                } else {
                    throw error;
                }
            }
        }
    } catch (error) { notify(error, "error"); }
});

let historyEntries = [];
function historyEntryText(entry) {
    const fmt = (value) => formatTimer(value);
    const delta = (entry.actualSeconds || 0) - (entry.plannedSeconds || 0);
    const signed = `${delta > 0 ? "+" : delta < 0 ? "-" : ""}${fmt(Math.abs(delta))}`;
    const lines = [
        `${entry.profileName || ""} — ${entry.dateRange || entry.date || ""}`,
        uiTextFormat("historyPlannedActual", "Planejado {planned} · real {actual} · {delta}",
            { planned: fmt(entry.plannedSeconds), actual: fmt(entry.actualSeconds), delta: signed })
    ];
    for (const item of entry.items || []) {
        lines.push(`- ${item.title}: ${fmt(item.plannedSeconds)} · ${fmt(item.actualSeconds)}${item.completed ? " ✓" : ""}`);
    }
    return lines.join("\n");
}
function renderHistory() {
    const list = document.getElementById("historyList");
    list.replaceChildren();
    if (!historyEntries.length) {
        const empty = document.createElement("p");
        empty.className = "control-help";
        empty.textContent = uiText("historyEmpty",
            "Nenhuma reunião arquivada ainda. Ao terminar uma reunião, o relatório entra aqui sozinho.");
        list.append(empty);
        return;
    }
    for (const entry of historyEntries) {
        const card = document.createElement("article");
        card.className = "history-entry";
        const title = document.createElement("strong");
        title.textContent = `${entry.profileName || ""} — ${entry.dateRange || entry.date || ""}`;
        const summary = document.createElement("p");
        summary.className = "control-help";
        summary.textContent = historyEntryText(entry).split("\n")[1] || "";
        const details = document.createElement("details");
        const detailsTitle = document.createElement("summary");
        detailsTitle.textContent = uiText("meetingHistory", "Histórico de reuniões");
        const body = document.createElement("pre");
        body.textContent = historyEntryText(entry);
        details.append(detailsTitle, body);
        const remove = document.createElement("button");
        remove.type = "button";
        remove.className = "button button-secondary";
        remove.textContent = uiText("historyDelete", "Excluir");
        remove.addEventListener("click", () => {
            // Every deletion warns first, history included.
            if (pendingConfirmAction || elements.confirmDialog.open) return;
            pendingConfirmAction = async () => {
                try {
                    const result = await request("/api/history", {
                        method: "POST", body: JSON.stringify({ action: "delete", id: entry.id })
                    });
                    historyEntries = result.history || [];
                    renderHistory();
                    notifyKey("historyDeleted", "Registro excluído do histórico.");
                } catch (error) { notify(error, "error"); }
            };
            elements.confirmTitle.textContent = uiText("historyDeleteConfirm", "Excluir este registro?");
            elements.confirmMessage.textContent = uiTextFormat("historyDeleteMessage",
                `O relatório de ${entry.dateRange || entry.date || ""} será removido do histórico.`,
                { date: entry.dateRange || entry.date || "" });
            showDialog(elements.confirmDialog, remove);
        });
        card.append(title, summary, details, remove);
        list.append(card);
    }
}
async function openHistoryDialog() {
    try {
        const result = await request("/api/history", { cache: "no-store" });
        historyEntries = result.history || [];
        renderHistory();
        showDialog(document.getElementById("historyDialog"));
    } catch (error) { notify(error, "error"); }
}
document.getElementById("openHistory")?.addEventListener("click", openHistoryDialog);
document.getElementById("historyClose")?.addEventListener("click", () =>
    closeDialog(document.getElementById("historyDialog")));
document.getElementById("historyCancel")?.addEventListener("click", () =>
    closeDialog(document.getElementById("historyDialog")));
document.getElementById("historyExport")?.addEventListener("click", () => {
    const text = historyEntries.map(historyEntryText).join("\n\n");
    const blob = new Blob([text], { type: "text/plain;charset=utf-8" });
    const link = document.createElement("a");
    link.href = URL.createObjectURL(blob);
    link.download = `meetingpanel-historico-${new Date().toISOString().slice(0, 10)}.txt`;
    link.click();
    URL.revokeObjectURL(link.href);
});
document.getElementById("historyClear")?.addEventListener("click", async () => {
    const profile = activeProfileOf(state);
    if (!window.confirm(uiTextFormat("historyClearConfirm",
        "Apagar todo o histórico de {name}? Não dá para desfazer.",
        { name: profile?.name || "" }))) return;
    try {
        const result = await request("/api/history", {
            method: "POST",
            body: JSON.stringify({ action: "clear", profileId: state?.activeProfileId || "" })
        });
        historyEntries = result.history || [];
        renderHistory();
    } catch (error) { notify(error, "error"); }
});

// Profile calendar dates: same kit calendar as the meeting week picker.
function localIso(date) {
    return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}
function isoWeekMonday(year, week) {
    const jan4 = new Date(year, 0, 4);
    const monday = new Date(year, 0, 4 - ((jan4.getDay() + 6) % 7) + (week - 1) * 7);
    return localIso(monday);
}
function dateLabel(iso) {
    if (!iso) return "";
    return new Intl.DateTimeFormat(document.documentElement.lang || "pt-BR",
        { weekday: "short", day: "numeric", month: "short", year: "numeric" })
        .format(new Date(iso + "T12:00:00"));
}
function addDaysIso(iso, days) {
    const date = new Date(iso + "T12:00:00");
    date.setDate(date.getDate() + days);
    return localIso(date);
}
function isoWeekOf(iso) {
    const date = new Date(iso + "T12:00:00");
    const monday = new Date(date); monday.setDate(date.getDate() - ((date.getDay() + 6) % 7));
    const thursday = new Date(monday); thursday.setDate(monday.getDate() + 3);
    const first = new Date(thursday.getFullYear(), 0, 4);
    const firstMonday = new Date(first); firstMonday.setDate(first.getDate() - ((first.getDay() + 6) % 7));
    const week = 1 + Math.round((monday - firstMonday) / 604800000);
    return `${thursday.getFullYear()}-W${String(week).padStart(2, "0")}`;
}
function syncProfileDateFields(settings) {
    // Calendar inputs re-render their month grid on every value write
    // (ui-kit setter); only write when the date actually changed.
    const setDate = (id, value) => {
        const input = document.getElementById(id);
        if (input.value !== value) input.value = value;
    };
    const visitWeek = settings.circuitVisitWeek || "";
    if (visitWeek) {
        const [year, week] = visitWeek.split("-W").map(Number);
        setDate("circuitVisitDate", isoWeekMonday(year, week));
    } else setDate("circuitVisitDate", "");
    setDate("conventionDateInput", settings.conventionDate || "");
    setDate("assemblyDateInput", settings.assemblyDate || "");
    setDate("memorialDateInput", settings.memorialDate || "");
    document.querySelectorAll("[data-circuit-group]").forEach(button =>
        button.setAttribute("aria-pressed", String(button.dataset.circuitGroup === (settings.circuitGroup || ""))));
    updateProfileDateSummaries(settings);
    applyCalendarMarks(settings);
}
function hubOriginLine(kind, effect) {
    // Origin/status line for a hub-fed date: found on the official
    // site (with theme/venue when sent), not found there, offline, or
    // circuit not configured yet. Never claims a date it doesn't have.
    const hub = hubSpecialDate(kind);
    const status = lastCalendarData?.hubStatus?.[kind] || "";
    if (hub) {
        const detail = [hub.theme, hub.scripture, hub.venue].filter(Boolean).join(" · ");
        return uiTextFormat("dateFromHub",
            "Veio do site oficial (hub.jw.org/meetings){detail}. {effect}",
            { detail: detail ? ` · ${detail}` : "", effect });
    }
    if (status === "notFound") return uiText("dateNotOnHub",
        "Não achei esta data no site oficial. Você pode informar manualmente; ela é conferida de novo todo dia.");
    if (status === "unavailable") return uiText("dateHubUnavailable",
        "Não deu para conferir no site oficial agora (sem conexão?). A última data conhecida continua valendo.");
    if (status === "ambiguousGroup") return uiText("dateHubAmbiguousGroup",
        "Achei assembleias dos grupos A e B neste circuito. Informe o grupo (A ou B) para eu marcar a data certa.");
    if (status === "notConfigured") return uiText("dateHubNeedsCircuit",
        "Informe o circuito (e o grupo) para buscar esta data no site oficial automaticamente.");
    return "";
}
function updateProfileDateSummaries(settings) {
    const visit = settings.circuitVisitWeek || "";
    document.getElementById("circuitVisitTrigger").textContent = visit
        ? uiTextFormat("visitWeekLabel", "Semana de {date}", { date: dateLabel(document.getElementById("circuitVisitDate").value) })
        : uiText("chooseWeek", "Escolher semana");
    document.getElementById("circuitVisitSummary").textContent = visit
        ? uiText("visitWeekEffect", "A semana aparece marcada no selo do calendário.")
        : "";
    const convention = settings.conventionDate || "";
    const hubConvention = hubSpecialDate("convention");
    document.getElementById("conventionTrigger").textContent = convention
        ? `${dateLabel(convention)} → ${dateLabel(addDaysIso(convention, 2))}`
        : hubConvention
            ? `${dateLabel(hubConvention.date)} → ${dateLabel(hubConvention.endDate || addDaysIso(hubConvention.date, 2))}`
            : uiText("informDate", "Informar data");
    document.getElementById("conventionSummary").textContent = convention
        ? `${uiText("dateManual", "Data manual (informada por você).")} ${uiText("conventionEffect", "Congresso de 3 dias: sem reunião local nesse fim de semana.")}`
        : hubOriginLine("convention", uiText("conventionEffect", "Congresso de 3 dias: sem reunião local nesse fim de semana."))
            || uiText("conventionHint", "Informe o primeiro dia (sexta); os 3 dias são calculados.");
    const assembly = settings.assemblyDate || "";
    const hubAssembly = hubSpecialDate("assembly");
    document.getElementById("assemblyTrigger").textContent = assembly
        ? dateLabel(assembly)
        : hubAssembly ? dateLabel(hubAssembly.date) : uiText("informDate", "Informar data");
    document.getElementById("assemblySummary").textContent = assembly
        ? `${uiText("dateManual", "Data manual (informada por você).")} ${uiText("assemblyEffect", "Sem reunião local nesse fim de semana.")}`
        : hubOriginLine("assembly", uiText("assemblyEffect", "Sem reunião local nesse fim de semana."))
            || uiText("assemblyHint", "Se não informar, a data vem do site oficial pelo circuito e grupo.");
    const memorial = settings.memorialDate || "";
    const hubMemorial = hubSpecialDate("memorial");
    document.getElementById("memorialTrigger").textContent = hubMemorial
        ? dateLabel(hubMemorial.date)
        : memorial ? dateLabel(memorial) : uiText("informDate", "Informar data");
    document.getElementById("memorialSummary").textContent = hubMemorial
        ? hubOriginLine("memorial", uiText("memorialDayEffect", "Nesse dia não há reunião."))
        : memorial
            ? `${uiText("dateManual", "Data manual (informada por você).")} ${uiText("memorialEffect", "Nesse dia não há reunião. A data do site oficial, quando houver, tem precedência.")}`
            : hubOriginLine("memorial", "")
                || uiText("memorialHint", "Opcional: só é usada se o site oficial ainda não tiver a próxima data.");
}
// Editing away from a hub-provided date asks first; clearing back to
// the hub date (empty manual) needs no confirmation.
function confirmHubDateOverride(kind, value) {
    const hub = hubSpecialDate(kind);
    if (!hub || !value || value === hub.date) return true;
    return window.confirm(uiTextFormat("dateOverrideHubConfirm",
        "O site oficial informa {hubDate} para esta data. Usar {date} manualmente mesmo assim?",
        { hubDate: dateLabel(hub.date), date: dateLabel(value) }));
}
function draftDateChange(field, value) {
    if (!settingsDraft) return;
    settingsDraft.settings[field] = value;
    markSettingsDraft();
    updateProfileDateSummaries(settingsDraft.settings);
    applyCalendarMarks(settingsDraft.settings);
}
document.getElementById("circuitVisitDate").addEventListener("change", event => {
    draftDateChange("circuitVisitWeek", event.target.value ? isoWeekOf(event.target.value) : "");
    document.getElementById("circuitVisitResult").textContent = event.target.value
        ? uiTextFormat("visitWeekRange", "{start} a {end}", {
            start: dateLabel(addDaysIso(event.target.value, -((new Date(event.target.value + "T12:00:00").getDay() + 6) % 7))),
            end: dateLabel(addDaysIso(event.target.value, 6 - ((new Date(event.target.value + "T12:00:00").getDay() + 6) % 7))) })
        : "";
});
document.getElementById("conventionDateInput").addEventListener("change", event => {
    if (!confirmHubDateOverride("convention", event.target.value)) {
        event.target.value = settingsDraft?.settings?.conventionDate || state?.settings?.conventionDate || "";
        return;
    }
    draftDateChange("conventionDate", event.target.value);
    const notFriday = event.target.value && new Date(event.target.value + "T12:00:00").getDay() !== 5;
    document.getElementById("conventionResult").textContent = event.target.value
        ? `${dateLabel(event.target.value)} → ${dateLabel(addDaysIso(event.target.value, 2))}`
            + (notFriday ? " · " + uiText("conventionNotFriday", "O congresso costuma começar na sexta — confira a data.") : "")
        : "";
});
document.getElementById("assemblyDateInput").addEventListener("change", event => {
    if (!confirmHubDateOverride("assembly", event.target.value)) {
        event.target.value = settingsDraft?.settings?.assemblyDate || state?.settings?.assemblyDate || "";
        return;
    }
    draftDateChange("assemblyDate", event.target.value);
    document.getElementById("assemblyResult").textContent = dateLabel(event.target.value);
});
document.getElementById("memorialDateInput").addEventListener("change", event => {
    if (!confirmHubDateOverride("memorial", event.target.value)) {
        event.target.value = settingsDraft?.settings?.memorialDate || state?.settings?.memorialDate || "";
        return;
    }
    draftDateChange("memorialDate", event.target.value);
    document.getElementById("memorialResult").textContent = dateLabel(event.target.value);
});
for (const [clearId, inputId, field] of [
    ["circuitVisitClear", "circuitVisitDate", "circuitVisitWeek"],
    ["conventionClear", "conventionDateInput", "conventionDate"],
    ["assemblyClear", "assemblyDateInput", "assemblyDate"],
    ["memorialClear", "memorialDateInput", "memorialDate"]
]) {
    document.getElementById(clearId).addEventListener("click", () => {
        document.getElementById(inputId).value = "";
        draftDateChange(field, "");
    });
}
document.querySelectorAll("[data-circuit-group]").forEach(button => {
    button.addEventListener("click", () => {
        document.querySelectorAll("[data-circuit-group]").forEach(el =>
            el.setAttribute("aria-pressed", String(el === button)));
        draftDateChange("circuitGroup", button.dataset.circuitGroup);
    });
});
