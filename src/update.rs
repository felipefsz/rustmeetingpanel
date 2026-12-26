//! POST /api/state and POST /api/settings, mirroring
//! Update-StateFromRequest / Update-SettingsFromRequest (StateUpdates.ps1).
//! Left out (noted for later phases): reset 'all' cache deletion,
//! Sync-TimelineSchedule, language-change rebuild
//! (Start-ManualMeetingPreparation) and Set-SourceLanguageProfile.

use crate::AppState;
use axum::{
    body::Bytes,
    extract::{Extension, State},
    http::StatusCode,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::sync::Arc;

fn error(message: &str) -> Response {
    (
        StatusCode::BAD_REQUEST,
        Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})),
    )
        .into_response()
}

fn parse(raw: &Bytes) -> Result<Value, Response> {
    serde_json::from_slice(raw).map_err(|_| error("Corpo da solicitação inválido."))
}

fn has(v: &Value, key: &str) -> bool {
    v.get(key).is_some()
}
fn s(v: &Value) -> String {
    match v {
        Value::String(x) => x.clone(),
        Value::Null => String::new(),
        other => other.to_string(),
    }
}
fn b(v: &Value) -> bool {
    match v {
        Value::Bool(x) => *x,
        Value::Null => false,
        Value::Number(n) => n.as_f64() != Some(0.0),
        Value::String(x) => !x.is_empty(),
        _ => true,
    }
}
fn i(v: &Value) -> i64 {
    match v {
        Value::Number(n) => n.as_f64().map(|f| f.round() as i64).unwrap_or(0),
        Value::String(x) => x
            .trim()
            .parse::<f64>()
            .map(|f| f.round() as i64)
            .unwrap_or(0),
        Value::Bool(x) => i64::from(*x),
        _ => 0,
    }
}
fn clamp(v: i64, lo: i64, hi: i64) -> i64 {
    v.max(lo).min(hi)
}
fn trunc(text: &str, limit: usize) -> String {
    text.chars().take(limit).collect()
}
fn guid10() -> String {
    crate::ids::guid()[..10].to_string()
}
fn enum_field(settings: &Value, state: &mut Value, key: &str, allowed: &[&str]) {
    if let Some(v) = settings.get(key).and_then(Value::as_str) {
        if allowed.contains(&v) {
            state["settings"][key] = json!(v);
        }
    }
}
fn int_field(settings: &Value, state: &mut Value, key: &str, lo: i64, hi: i64) {
    if has(settings, key) {
        state["settings"][key] = json!(clamp(i(&settings[key]), lo, hi));
    }
}
fn part_ids(state: &Value) -> Option<Vec<String>> {
    state["meeting"]["program"]
        .as_array()
        .map(|p| p.iter().map(|x| s(&x["id"])).collect())
}
fn filter_part_ids(settings: &Value, state: &mut Value, key: &str) {
    if has(settings, key) {
        if let Some(valid) = part_ids(state) {
            let mut seen = Vec::new();
            if let Some(items) = settings[key].as_array() {
                for item in items {
                    let id = s(item);
                    if valid.contains(&id) && !seen.contains(&id) {
                        seen.push(id);
                    }
                }
            }
            state["settings"][key] = json!(seen);
        }
    }
}

fn default_settings() -> Value {
    json!({
        "sourceLanguage": "pt", "panelScale": "normal", "overlayScale": "normal",
        "legalTermsVersion": "", "onboardingDone": false,
        "sectionOrder": ["presentation","program","timer","media","resource","speakers","settings"],
        "lowerThirdLayout": "split", "lowerThirdTwoLayout": "content", "speakerPositions": ["left","center","right","right"],
        "speakerSlotCount": 2, "lowerThirdLongName": "shrink", "panelTheme": "dark",
        "cacheWeeks": 3, "cacheMaxGb": 8, "videoQuality": "720p", "videoQualityChosen": false, "outputResolution": "auto",
        "panelVideoEngine": "plyr", "overlayVideoEngine": "plyr",
        "sourceOptions": {"officialFirst": true, "allowPlaylist": true, "jwLibraryMode": "off",
            "cacheRevalidateHours": 72, "wolCatalogMode": "suggest", "wolCatalogRefreshDays": 7},
        "meetingMode": "auto", "coverSourceMidweek": "publication", "coverSourceWeekend": "publication", "weekendOpeningSongs": {}, "nextCueBehavior": "preview",
        "coverDisplayMode": "cover-yeartext", "coverYearTextEnabled": true, "coverYearTextDelaySeconds": 10, "coverYearTextManual": "", "coverYearTextLogoUrl": "",
        "timelineEnabled": true, "timelineAutomatic": true, "timelineOpeningSeconds": 300,
        "openingCommentsSeconds": 0, "closingCommentsSeconds": 180,
        "timelineTimerStepEnabled": true, "timelineAutoStartMode": "off",
        "meetingTimeSource": "hub", "meetingTimeManual": "",
        "timelineAutoStartLeadSeconds": 60,
        "timelineAutoPrepare": true, "timelineAutoStartOnHide": true, "mediaDownloadEnabled": true,
        "timelinePrepareLeadSeconds": 15, "timelineSongCompletePercent": 90,
        "timelinePrepareAfterHideSeconds": 300, "timelineUnknownPolicy": "exclude",
        "timelinePacingToleranceSeconds": 30, "timelinePacingWarningSeconds": 120,
        "multiviewEnabled": true, "preflightEnabled": true, "keepAwakeEnabled": true, "touchGestures": false,
        "touchLongPressMs": 1000, "touchSwipeThreshold": 72, "waveformMarkers": "auto",
        "autoCoverDelaySeconds": 5, "gridColumns": 3, "liveIndicatorStyle": "dot",
        "liveIndicatorPosition": "top-right",
        "performanceOptions": {"animations": "full", "onlineFonts": true, "fastUpdates": true},
        "qrPanelEnabled": true, "qrSelectionMode": "all", "qrDisplayMode": "detailed",
        "qrCustomItems": [], "qrPartIds": [], "qrInPartEnabled": true,
        "studyMaterialRotationMode": "manual", "studyMaterialRotationSeconds": 5, "lanEnabled": false, "mdnsEnabled": false, "autostartEnabled": false,
        "updateChannel": "stable", "obsEnabled": false, "obsHost": "127.0.0.1", "obsPort": 4455,
        "obsSceneCover": "", "obsScenePart": "", "obsSceneHidden": "",
        "partQrIds": [], "partImageHiddenIds": [], "partStudyDetailsIds": [],
        "sectionVisibility": {"presentation": true, "timer": true, "program": true, "media": true,
            "resource": true, "speakers": true, "settings": true},
        "sectionLayout": {"presentation": "1", "timer": "1", "program": "1", "media": "1",
            "speakers": "2", "settings": "1", "resource": "1"},
        "sectionHeight": {"presentation": "auto", "timer": "auto", "program": "auto", "media": "auto",
            "speakers": "auto", "settings": "auto", "resource": "auto"},
        "shortcuts": [
            {"id":"cover","action":"cover","key":"C"},{"id":"part","action":"part","key":"P"},
            {"id":"previous-part","action":"previousPart","key":"ArrowLeft"},
            {"id":"next-part","action":"nextPart","key":"ArrowRight"},
            {"id":"timer","action":"timer","key":"T"},
            {"id":"timer-play","action":"timerPlayPause","key":"Space"},
            {"id":"speaker-1","action":"speaker1","key":"1"},{"id":"speaker-2","action":"speaker2","key":"2"},
            {"id":"speaker-3","action":"speaker3","key":"3"},{"id":"speaker-4","action":"speaker4","key":"4"},
            {"id":"hide","action":"hide","key":"Escape"},{"id":"next-cue","action":"nextCue","key":"Enter"},
            {"id":"open-search","action":"openSearch","key":"Ctrl+K"},
            {"id":"timeline-reset","action":"timelineReset","key":"Ctrl+Alt+R"},
            {"id":"open-preflight","action":"openPreflight","key":"Ctrl+Alt+P"},
            {"id":"toggle-multiview","action":"toggleMultiview","key":"Ctrl+Alt+M"},
            {"id":"media-play-pause","action":"mediaPlayPause","key":""},
            {"id":"media-rewind-10","action":"mediaRewind10","key":""},
            {"id":"media-forward-15","action":"mediaForward15","key":""},
            {"id":"media-stop","action":"mediaStop","key":""},
            {"id":"media-title","action":"mediaTitle","key":""},
            {"id":"opening-song-flow","action":"openingSongFlow","key":""}]
    })
}

/// Settings keys a paired "operate" phone may change (bloco 11,
/// Andrey): only the live-meeting display/QR/timeline keys the
/// native app actually sends. System keys — lanEnabled, mdns,
/// autostart, obs*, updateChannel, cache, sourceLanguage, reset —
/// stay PC-only even though the route itself is operate now.
const REMOTE_SETTINGS_KEYS: &[&str] = &[
    "qrCustomItems",
    "coverSourceMidweek",
    "coverSourceWeekend",
    "nextCueBehavior",
    "autoCoverDelaySeconds",
    "qrPanelEnabled",
    "qrInPartEnabled",
    "qrSelectionMode",
    "qrDisplayMode",
    "timelineEnabled",
    "timelineAutomatic",
    "timelineAutoPrepare",
    "timelineAutoStartOnHide",
    "lowerThirdTwoLayout",
    // Bloco 14: capa/texto do ano ao vivo (validação enum/int já existe
    // no settings_post; sistema segue fora).
    "coverDisplayMode",
    "coverYearTextEnabled",
    "coverYearTextDelaySeconds",
    // Bloco 18 paridade: ritmo/comentários + partes do QR (validação
    // já existe no settings_post; sistema segue fora).
    "timelineTimerStepEnabled",
    "timelineOpeningSeconds",
    "openingCommentsSeconds",
    "closingCommentsSeconds",
    "timelinePacingToleranceSeconds",
    "timelinePacingWarningSeconds",
    "qrPartIds",
];

fn remote_settings_allowed(settings: &Value) -> bool {
    settings.as_object().is_some_and(|obj| {
        obj.keys()
            .all(|k| REMOTE_SETTINGS_KEYS.contains(&k.as_str()))
    })
}

pub async fn settings_post(
    State(app): State<Arc<AppState>>,
    Extension(remote): Extension<crate::auth::RemoteClient>,
    raw: Bytes,
) -> Response {
    let body = match parse(&raw) {
        Ok(v) => v,
        Err(r) => return r,
    };
    if !has(&body, "settings") {
        return error("O corpo da solicitação precisa conter settings.");
    }
    let settings = body["settings"].clone();
    if remote.0 && (!remote_settings_allowed(&settings) || has(&body, "performanceMode")) {
        return (
            StatusCode::FORBIDDEN,
            Json(json!({"ok": false,
                "error": "Esta configuração só pode ser alterada no computador do servidor.",
                "errorCode": "localhostOnly"})),
        )
            .into_response();
    }
    if has(&settings, "reset")
        && !matches!(
            s(&settings["reset"]).as_str(),
            "shortcuts" | "layout" | "all"
        )
    {
        return error("Tipo de redefinição inválido.");
    }
    if has(&settings, "sourceLanguage") {
        let lang = s(&settings["sourceLanguage"]).to_lowercase();
        if !["pt", "en"].contains(&lang.as_str()) {
            return error("Idioma de fonte inválido.");
        }
    }
    // PS1: language change keeps week/type and rebuilds source data.
    let before = app.store.snapshot().await;
    let previous_language = before["settings"]["sourceLanguage"]
        .as_str()
        .unwrap_or("pt")
        .to_lowercase();
    let requested_language = if has(&settings, "sourceLanguage") && !has(&settings, "reset") {
        s(&settings["sourceLanguage"]).to_lowercase()
    } else {
        previous_language.clone()
    };
    let rebuild = if requested_language != previous_language && !before["meeting"].is_null() {
        let meeting = &before["meeting"];
        let midweek_sections = meeting["program"]
            .as_array()
            .map(|parts| {
                parts.iter().any(|part| {
                    matches!(
                        part["sectionKey"].as_str(),
                        Some("treasures" | "ministry" | "life")
                    )
                })
            })
            .unwrap_or(false);
        let weekend = !midweek_sections && meeting["type"].as_str() == Some("weekend");
        match (meeting["year"].as_i64(), meeting["week"].as_i64()) {
            (Some(year), Some(week))
                if (2000..=2100).contains(&year) && (1..=53).contains(&week) =>
            {
                Some((year, week, weekend))
            }
            _ => None,
        }
    } else {
        None
    };
    let performance = body
        .get("performanceMode")
        .and_then(Value::as_str)
        .filter(|v| ["low", "normal", "full", "custom"].contains(v))
        .map(str::to_string);
    let state = app.store.update(|state| {
        if let Some(mode) = &performance { state["overlay"]["performanceMode"] = json!(mode); }
        if has(&settings, "reset") {
            let defaults = default_settings();
            match s(&settings["reset"]).as_str() {
                "shortcuts" => state["settings"]["shortcuts"] = defaults["shortcuts"].clone(),
                "layout" => for key in ["sectionOrder", "sectionLayout", "sectionHeight",
                                        "sectionVisibility", "gridColumns"] {
                    state["settings"][key] = defaults[key].clone();
                },
                // One reset path, same as the panel's "Tudo": panel
                // preferences back to defaults; identity (congregation,
                // circuit, dates), profiles, custom QR items, LAN/OBS
                // server config, the loaded week and cache files are
                // preserved. (The old server-only wipe of profiles and
                // meeting is gone.)
                "all" => {
                    let preserved: Vec<(&str, Value)> = [
                        "congregation", "circuitSection", "circuitGroup",
                        "circuitVisitWeek", "conventionDate", "assemblyDate",
                        "memorialDate", "qrCustomItems", "lanEnabled", "autostartEnabled",
                        // Profile-owned: reset must not rewrite the
                        // active profile's cover/songs through the
                        // fold while other profiles keep theirs.
                        "coverSourceMidweek", "coverSourceWeekend",
                        "weekendOpeningSongs",
                        "mdnsEnabled", "obsEnabled", "obsHost", "obsPort", "keepAwakeEnabled",
                        "obsSceneCover", "obsScenePart", "obsSceneHidden",
                        "sourceLanguage", "legalTermsVersion", "onboardingDone",
                    ].iter()
                        .filter(|key| has(&state["settings"], key))
                        .map(|key| (*key, state["settings"][*key].clone()))
                        .collect();
                    state["settings"] = defaults;
                    for (key, value) in preserved {
                        state["settings"][key] = value;
                    }
                    state["overlay"]["performanceMode"] = json!("full");
                    crate::profiles::fold_settings_into_active(state);
                }
                _ => {}
            }
            return;
        }
        // Terms acceptance (bloco 34): version string only, e.g.
        // "2026-12-25"; anything else is dropped, never stored raw.
        if let Some(v) = settings["legalTermsVersion"].as_str() {
            let v = v.trim();
            if !v.is_empty() && v.len() <= 16
                && v.bytes().all(|b| b.is_ascii_digit() || b == b'-' || b == b'.')
            {
                state["settings"]["legalTermsVersion"] = json!(v);
            }
        }
        if has(&settings, "onboardingDone") {
            state["settings"]["onboardingDone"] = json!(b(&settings["onboardingDone"]));
        }
        enum_field(&settings, state, "panelScale", &["xsmall", "small", "normal", "large", "xlarge"]);
        enum_field(&settings, state, "overlayScale", &["xsmall", "small", "normal", "large", "xlarge"]);
        enum_field(&settings, state, "panelTheme", &["light", "dark"]);
        enum_field(&settings, state, "updateChannel", &["stable", "dev", "alpha"]);
        if has(&settings, "sourceLanguage") {
            state["settings"]["sourceLanguage"] = json!(s(&settings["sourceLanguage"]).to_lowercase());
        }
        int_field(&settings, state, "cacheWeeks", 1, 52);
        int_field(&settings, state, "cacheMaxGb", 2, 64);
        if has(&settings, "circuitSection") {
            state["settings"]["circuitSection"] = json!(trunc(&s(&settings["circuitSection"]), 16));
        }
        enum_field(&settings, state, "circuitGroup", &["", "A", "B"]);
        for field in ["conventionDate", "assemblyDate", "memorialDate"] {
            if has(&settings, field) {
                let date = s(&settings[field]);
                let valid = date.parse::<jiff::civil::Date>().is_ok();
                state["settings"][field] = json!(if valid { date } else { String::new() });
            }
        }
        if has(&settings, "circuitVisitWeek") {
            let week = s(&settings["circuitVisitWeek"]);
            let valid = crate::profiles::valid_week(&week);
            state["settings"]["circuitVisitWeek"] = json!(if valid { week } else { String::new() });
        }
        if has(&settings, "congregation") {
            let cong = &settings["congregation"];
            // Same shape as profiles::sanitize_congregation: country +
            // coordinates from the official details.
            let country = trunc(&s(&cong["country"]), 3).to_uppercase();
            let country = if country.len() == 3
                && country.bytes().all(|b| b.is_ascii_alphabetic())
            {
                country
            } else {
                String::new()
            };
            state["settings"]["congregation"] = if cong.is_null() {
                Value::Null
            } else {
                json!({
                    "guid": trunc(&s(&cong["guid"]), 64),
                    "id": cong["id"].as_i64().unwrap_or(0),
                    "name": trunc(&s(&cong["name"]), 120),
                    "country": country,
                    "latitude": cong["latitude"].as_f64()
                        .filter(|v| v.is_finite() && v.abs() <= 90.0 && *v != 0.0)
                        .map(|v| json!((v * 1e6).round() / 1e6)).unwrap_or(Value::Null),
                    "longitude": cong["longitude"].as_f64()
                        .filter(|v| v.is_finite() && v.abs() <= 180.0 && *v != 0.0)
                        .map(|v| json!((v * 1e6).round() / 1e6)).unwrap_or(Value::Null),
                })
            };
        }
        enum_field(&settings, state, "videoQuality", &["1080p", "720p", "480p", "360p", "240p"]);
        if has(&settings, "videoQuality") {
            // An explicit choice (even 1080p) survives the one-shot
            // seeded-1080p migration in store.rs.
            state["settings"]["videoQualityChosen"] = json!(true);
        }
        enum_field(&settings, state, "outputResolution", &["auto", "720p", "1080p", "4k"]);
        enum_field(&settings, state, "panelVideoEngine", &["native", "plyr"]);
        enum_field(&settings, state, "overlayVideoEngine", &["native", "plyr"]);
        enum_field(&settings, state, "nextCueBehavior", &["preview", "air"]);
        enum_field(&settings, state, "coverSourceMidweek", &["publication", "banner"]);
        enum_field(&settings, state, "coverSourceWeekend", &["publication", "banner"]);
        enum_field(&settings, state, "coverDisplayMode", &["cover-yeartext", "cover", "yeartext"]);
        if has(&settings, "coverYearTextEnabled") { state["settings"]["coverYearTextEnabled"] = json!(b(&settings["coverYearTextEnabled"])); }
        int_field(&settings, state, "coverYearTextDelaySeconds", 3, 120);
        if has(&settings, "coverYearTextManual") { state["settings"]["coverYearTextManual"] = json!(trunc(s(&settings["coverYearTextManual"]).trim(), 400)); }
        if has(&settings, "coverYearTextLogoUrl") { state["settings"]["coverYearTextLogoUrl"] = json!(trunc(s(&settings["coverYearTextLogoUrl"]).trim(), 500)); }
        // autostartEnabled here only records the desired state (e.g. a
        // backup restore): it never touches the OS entry. The effect
        // lives in POST /api/autostart, which persists only on success.
        for key in ["timelineEnabled","timelineAutomatic","timelineTimerStepEnabled","timelineAutoPrepare","timelineAutoStartOnHide",
                    "mediaDownloadEnabled","multiviewEnabled","preflightEnabled","keepAwakeEnabled","touchGestures","lanEnabled","mdnsEnabled","autostartEnabled","obsEnabled"] {
            if has(&settings, key) { state["settings"][key] = json!(b(&settings[key])); }
        }
        for key in ["obsHost", "obsSceneCover", "obsScenePart", "obsSceneHidden"] {
            if let Some(value) = settings[key].as_str() {
                state["settings"][key] = json!(value.trim().chars().take(120).collect::<String>());
            }
        }
        int_field(&settings, state, "obsPort", 1, 65535);
        int_field(&settings, state, "timelineOpeningSeconds", 30, 3600);
        int_field(&settings, state, "openingCommentsSeconds", 0, 900);
        int_field(&settings, state, "closingCommentsSeconds", 0, 900);
        enum_field(&settings, state, "timelineAutoStartMode", &["off", "auto"]);
        enum_field(&settings, state, "meetingTimeSource", &["hub", "manual"]);
        int_field(&settings, state, "timelineAutoStartLeadSeconds", 0, 3600);
        if let Some(v) = settings["meetingTimeManual"].as_str() {
            let v = v.trim();
            let valid = v.is_empty() || (v.len() == 5 && v.as_bytes()[2] == b':'
                && v[..2].parse::<i64>().is_ok_and(|h| (0..24).contains(&h))
                && v[3..].parse::<i64>().is_ok_and(|m| (0..60).contains(&m)));
            if valid { state["settings"]["meetingTimeManual"] = json!(v); }
        }
        int_field(&settings, state, "timelinePrepareLeadSeconds", 0, 300);
        int_field(&settings, state, "timelineSongCompletePercent", 50, 100);
        int_field(&settings, state, "timelinePrepareAfterHideSeconds", 0, 3600);
        enum_field(&settings, state, "timelineUnknownPolicy", &["exclude", "indeterminate"]);
        int_field(&settings, state, "timelinePacingToleranceSeconds", 5, 300);
        if has(&settings, "timelinePacingWarningSeconds") {
            let lo = i(&state["settings"]["timelinePacingToleranceSeconds"]);
            state["settings"]["timelinePacingWarningSeconds"] =
                json!(clamp(i(&settings["timelinePacingWarningSeconds"]), lo, 1800));
        }
        int_field(&settings, state, "touchLongPressMs", 500, 3000);
        int_field(&settings, state, "touchSwipeThreshold", 48, 180);
        enum_field(&settings, state, "waveformMarkers", &["auto", "off"]);
        if has(&settings, "sourceOptions") {
            let src = &settings["sourceOptions"];
            for key in ["officialFirst", "allowPlaylist"] {
                if has(src, key) { state["settings"]["sourceOptions"][key] = json!(b(&src[key])); }
            }
            if let Some(v) = src.get("jwLibraryMode").and_then(Value::as_str) {
                if ["off", "fallback"].contains(&v) { state["settings"]["sourceOptions"]["jwLibraryMode"] = json!(v); }
            }
            if has(src, "cacheRevalidateHours") {
                state["settings"]["sourceOptions"]["cacheRevalidateHours"] = json!(clamp(i(&src["cacheRevalidateHours"]), 1, 720));
            }
            if let Some(v) = src.get("wolCatalogMode").and_then(Value::as_str) {
                if ["off", "suggest"].contains(&v) { state["settings"]["sourceOptions"]["wolCatalogMode"] = json!(v); }
            }
            if has(src, "wolCatalogRefreshDays") {
                state["settings"]["sourceOptions"]["wolCatalogRefreshDays"] = json!(clamp(i(&src["wolCatalogRefreshDays"]), 1, 30));
            }
        }
        int_field(&settings, state, "autoCoverDelaySeconds", 0, 120);
        int_field(&settings, state, "gridColumns", 2, 6);
        enum_field(&settings, state, "liveIndicatorStyle", &["dot", "vivo", "live"]);
        enum_field(&settings, state, "liveIndicatorPosition",
                   &["top-right", "top-left", "bottom-right", "bottom-left"]);
        if has(&settings, "performanceOptions") {
            let perf = &settings["performanceOptions"];
            if let Some(v) = perf.get("animations").and_then(Value::as_str) {
                if ["off", "reduced", "full"].contains(&v) {
                    state["settings"]["performanceOptions"]["animations"] = json!(v);
                }
            }
            for key in ["onlineFonts", "fastUpdates"] {
                if has(perf, key) { state["settings"]["performanceOptions"][key] = json!(b(&perf[key])); }
            }
        }
        if has(&settings, "qrPanelEnabled") { state["settings"]["qrPanelEnabled"] = json!(b(&settings["qrPanelEnabled"])); }
        enum_field(&settings, state, "qrSelectionMode", &["all", "selected"]);
        enum_field(&settings, state, "qrDisplayMode", &["simple", "detailed"]);
        if has(&settings, "qrCustomItems") {
            let mut items = Vec::new();
            if let Some(list) = settings["qrCustomItems"].as_array() {
                for item in list {
                    if item.is_null() { continue; }
                    let title = s(&item["title"]).trim().to_string();
                    let url = s(&item["url"]).trim().to_string();
                    if title.is_empty() || !(url.starts_with("http://") || url.starts_with("https://")) { continue; }
                    let raw_id = s(&item["id"]).trim().to_string();
                    let valid_id = raw_id.strip_prefix("custom-")
                        .is_some_and(|rest| !rest.is_empty()
                            && rest.chars().all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-'));
                    let label = if has(item, "label") { s(&item["label"]).trim().to_string() } else { "Material para leitura".into() };
                    let caption = if has(item, "caption") { s(&item["caption"]).trim().to_string() } else { "Leia no site".into() };
                    items.push(json!({
                        "id": if valid_id { raw_id } else { format!("custom-{}", guid10()) },
                        "label": trunc(&label, 100), "title": trunc(&title, 180),
                        "subtitle": trunc(s(&item["subtitle"]).trim(), 180),
                        "url": trunc(&url, 900), "caption": trunc(&caption, 100)}));
                    if items.len() >= 30 { break; }
                }
            }
            state["settings"]["qrCustomItems"] = json!(items);
        }
        filter_part_ids(&settings, state, "qrPartIds");
        if has(&settings, "qrInPartEnabled") { state["settings"]["qrInPartEnabled"] = json!(b(&settings["qrInPartEnabled"])); }
        enum_field(&settings, state, "studyMaterialRotationMode", &["manual", "auto"]);
        int_field(&settings, state, "studyMaterialRotationSeconds", 2, 120);
        filter_part_ids(&settings, state, "partQrIds");
        filter_part_ids(&settings, state, "partImageHiddenIds");
        filter_part_ids(&settings, state, "partStudyDetailsIds");
        if has(&settings, "sectionOrder") {
            let allowed = ["presentation","timer","program","media","resource","speakers","settings"];
            let mut order: Vec<String> = Vec::new();
            if let Some(list) = settings["sectionOrder"].as_array() {
                for item in list {
                    let v = s(item);
                    if allowed.contains(&v.as_str()) && !order.contains(&v) { order.push(v); }
                }
            }
            for item in allowed { if !order.iter().any(|x| x == item) { order.push(item.into()); } }
            state["settings"]["sectionOrder"] = json!(order);
        }
        enum_field(&settings, state, "lowerThirdLayout", &["split", "manual"]);
        enum_field(&settings, state, "lowerThirdTwoLayout", &["content", "grid"]);
        if has(&settings, "speakerPositions") {
            let positions = settings["speakerPositions"].as_array().cloned().unwrap_or_default();
            let normalized: Vec<&str> = (0..4).map(|idx| {
                positions.get(idx).and_then(Value::as_str).unwrap_or("center")
            }).collect();
            state["settings"]["speakerPositions"] = json!(normalized);
        }
        if has(&settings, "speakerSlotCount") && [2, 4].contains(&i(&settings["speakerSlotCount"])) {
            let count = i(&settings["speakerSlotCount"]);
            state["settings"]["speakerSlotCount"] = json!(count);
            if let Some(active) = state["overlay"]["activeSpeakerIndices"].as_array() {
                let kept: Vec<Value> = active.iter().filter(|v| i(v) < count).cloned().collect();
                state["overlay"]["activeSpeakerIndices"] = json!(kept);
            }
        }
        enum_field(&settings, state, "lowerThirdLongName", &["shrink", "grow"]);
        const SECTIONS: [&str; 7] = ["presentation","timer","program","media","resource","speakers","settings"];
        if has(&settings, "sectionLayout") {
            for section in SECTIONS {
                let v = s(&settings["sectionLayout"][section]);
                if v == "full" || (v.len() == 1 && ('1'..='6').contains(&v.chars().next().unwrap())) {
                    state["settings"]["sectionLayout"][section] = json!(v);
                }
            }
        }
        if has(&settings, "sectionHeight") {
            for section in SECTIONS {
                let v = s(&settings["sectionHeight"][section]);
                if v == "auto" || (v.len() == 1 && ('1'..='4').contains(&v.chars().next().unwrap())) {
                    state["settings"]["sectionHeight"][section] = json!(v);
                }
            }
        }
        if has(&settings, "sectionVisibility") {
            for section in SECTIONS {
                if has(&settings["sectionVisibility"], section) {
                    state["settings"]["sectionVisibility"][section] =
                        json!(b(&settings["sectionVisibility"][section]));
                }
            }
        }
        if has(&settings, "shortcuts") {
            let allowed = ["cover","part","previousPart","nextPart","timer","timerPlayPause","speaker1",
                "speaker2","speaker3","speaker4","hide","nextCue","openSearch","timelineStart",
                "timelineReset","openPreflight","toggleMultiview","mediaPlayPause","mediaRewind10",
                "mediaForward15","mediaStop","mediaTitle","openingSongFlow"];
            let mut shortcuts = Vec::new();
            if let Some(list) = settings["shortcuts"].as_array() {
                for item in list.iter().take(24) {
                    if item.is_null() || !has(item, "action") { continue; }
                    let action = s(&item["action"]);
                    if !allowed.contains(&action.as_str()) { continue; }
                    let key = trunc(s(&item["key"]).trim(), 40);
                    let id: String = s(&item["id"]).chars()
                        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
                        .collect::<String>().trim().to_string();
                    shortcuts.push(json!({"id": if id.is_empty() { guid10() + &guid10() + &guid10() } else { id },
                                          "action": action, "key": key}));
                }
            }
            state["settings"]["shortcuts"] = json!(shortcuts);
        }
        crate::profiles::fold_settings_into_active(state);
    }).await;
    // Remove-OldWeekCache after every LOCAL settings save (cacheWeeks
    // retention) — disk walk off the async worker. A remote operate
    // save never triggers cache deletion (bloco 11 critic): pruning
    // stays a PC-side effect, with its notification.
    let report = if remote.0 {
        Default::default()
    } else {
        let prune_root = app.root.clone();
        let prune_state = state.clone();
        tokio::task::spawn_blocking(move || {
            crate::weekcache::prune_for_state_report(&prune_root, &prune_state)
        })
        .await
        .unwrap_or_default()
    };
    let state = if report.is_empty() {
        state
    } else {
        // Automatic retention/quota deletion is never silent, on any
        // path: record it in the notification history the panel shows.
        app.store
            .update(|state| {
                crate::weekcache::drop_media_items(state, &report.expired_ids);
                crate::weekcache::push_notification(state, report.notification());
            })
            .await
    };
    let state = match rebuild {
        Some((year, week, weekend)) => {
            crate::refresh::start(app.clone(), year, week, weekend).await
        }
        None => state,
    };
    Json(json!({"ok": true, "state": state})).into_response()
}

fn set_resource(state: &mut Value, resource: &Value) -> Result<(), Response> {
    for (field, limit) in [
        ("label", 100),
        ("title", 180),
        ("subtitle", 180),
        ("url", 900),
        ("caption", 100),
    ] {
        let value = s(&resource[field]).trim().to_string();
        if field == "url"
            && !value.is_empty()
            && !(value.starts_with("http://") || value.starts_with("https://"))
        {
            return Err(error(
                "O link do código QR deve começar com http:// ou https://.",
            ));
        }
        state["overlay"]["resource"][field] = json!(trunc(&value, limit));
    }
    Ok(())
}

fn program_resource(part: &Value, written: &str) -> Value {
    let url = s(&part["resourceUrl"]);
    if url.starts_with("http://") || url.starts_with("https://") {
        return json!({
            "label": if has(part, "resourceLabel") { part["resourceLabel"].clone() } else { json!("Material para leitura") },
            "title": if has(part, "resourceTitle") { part["resourceTitle"].clone() } else { part["title"].clone() },
            "subtitle": if has(part, "resourceSubtitle") { part["resourceSubtitle"].clone() } else { json!("") },
            "url": url,
            "caption": if has(part, "resourceCaption") { part["resourceCaption"].clone() } else { json!("Leia no site") }});
    }
    let study = &part["study"];
    let doc = s(&study["documentId"]);
    if !doc.is_empty() && doc.chars().all(|c| c.is_ascii_digit()) {
        let book = s(&study["book"]);
        let subtitle = ["chapter", "subject", "title"]
            .iter()
            .map(|k| s(&study[*k]))
            .filter(|v| !v.trim().is_empty())
            .collect::<Vec<_>>()
            .join(" · ");
        return json!({"label": "Material para leitura",
            "title": if book.trim().is_empty() { part["title"].clone() } else { json!(book) },
            "subtitle": subtitle,
            "url": format!("https://www.jw.org/finder?srcid=jwlshare&wtlocale={written}&prefer=lang&docid={doc}"),
            "caption": "Leia no site"});
    }
    Value::Null
}

/// Lower thirds need 4 speaker slots; a fresh/legacy state may carry
/// `overlay.speakers: null` (or a short array), and numeric IndexMut on
/// null panics in serde_json. Normalize before any `[idx]` write.
fn ensure_speakers(state: &mut Value) {
    if !state["overlay"].is_object() {
        state["overlay"] = json!({});
    }
    if !state["overlay"]["speaker"].is_object() {
        state["overlay"]["speaker"] =
            json!({"name": "", "description": "", "showDescription": true});
    }
    let mut speakers = state["overlay"]["speakers"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    speakers.truncate(4);
    while speakers.len() < 4 {
        speakers.push(json!({"name": "", "description": "", "showDescription": true}));
    }
    for slot in speakers.iter_mut() {
        if !slot.is_object() {
            *slot = json!({"name": "", "description": "", "showDescription": true});
        }
    }
    state["overlay"]["speakers"] = Value::Array(speakers);
}

/// Rotation advance applies only from the index the tab saw.
fn rotation_applies(current: i64, expected: Option<i64>) -> bool {
    expected.is_none_or(|expected| expected == current)
}

pub async fn state_post(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body = match parse(&raw) {
        Ok(v) => v,
        Err(r) => return r,
    };
    if !has(&body, "overlay") {
        return error("O corpo da solicitação precisa conter overlay.");
    }
    let overlay = body["overlay"].clone();
    // Study-material rotation guard: a tab advancing from a stale
    // index (another tab already advanced) must not advance again.
    let expected_index = body
        .get("expectedStudyMaterialIndex")
        .and_then(Value::as_i64);
    // Validate QR url before mutating (PowerShell throws mid-apply).
    if has(&overlay, "resource") {
        let url = s(&overlay["resource"]["url"]).trim().to_string();
        if !url.is_empty() && !(url.starts_with("http://") || url.starts_with("https://")) {
            return error("O link do código QR deve começar com http:// ou https://.");
        }
    }
    let state = app
        .store
        .update(|state| {
            ensure_speakers(state);
            let rotation_stale =
                !rotation_applies(i(&state["overlay"]["studyMaterialIndex"]), expected_index);
            let ov = &mut state["overlay"];
            if has(&overlay, "visible") {
                ov["visible"] = json!(b(&overlay["visible"]));
            }
            if let Some(v) = overlay.get("mode").and_then(Value::as_str) {
                if ["cover", "part", "timer", "qr", "speaker"].contains(&v) {
                    ov["mode"] = json!(v);
                }
            }
            if let Some(v) = overlay.get("performanceMode").and_then(Value::as_str) {
                if ["low", "normal", "full", "custom"].contains(&v) {
                    ov["performanceMode"] = json!(v);
                }
            }
            let program = state["meeting"]["program"].as_array().cloned();
            if has(&overlay, "activePartId") {
                if let Some(part) = program.as_ref().and_then(|p| {
                    p.iter()
                        .find(|x| s(&x["id"]) == s(&overlay["activePartId"]))
                }) {
                    state["overlay"]["activePartId"] = part["id"].clone();
                }
            }
            if has(&overlay, "selectedPartId") {
                if let Some(part) = program
                    .as_ref()
                    .and_then(|p| {
                        p.iter()
                            .find(|x| s(&x["id"]) == s(&overlay["selectedPartId"]))
                    })
                    .cloned()
                {
                    state["overlay"]["selectedPartId"] = part["id"].clone();
                    let timeline = &mut state["operation"]["timeline"];
                    timeline["pendingPartId"] = json!("");
                    timeline["pendingPrepareAt"] = json!("");
                    if timeline["phase"] == "waiting" {
                        timeline["phase"] = json!("ready");
                    }
                    if !has(&overlay, "resource") {
                        let show_qr = state["settings"]["qrInPartEnabled"] != json!(false)
                            && state["settings"]["partQrIds"]
                                .as_array()
                                .is_some_and(|ids| ids.iter().any(|x| s(x) == s(&part["id"])));
                        let written = if state["settings"]["sourceLanguage"].as_str() == Some("en")
                        {
                            "E"
                        } else {
                            "T"
                        };
                        let resource = if show_qr {
                            program_resource(&part, written)
                        } else {
                            Value::Null
                        };
                        let _ = set_resource(state, &resource);
                    }
                }
            }
            if has(&overlay, "studyMaterialIndex") && !rotation_stale {
                state["overlay"]["studyMaterialIndex"] =
                    json!(i(&overlay["studyMaterialIndex"]).max(0));
            }
            if has(&overlay, "activeSpeakerIndex") {
                let idx = i(&overlay["activeSpeakerIndex"]);
                if (0..=3).contains(&idx) {
                    state["overlay"]["activeSpeakerIndex"] = json!(idx);
                }
            }
            if has(&overlay, "activeSpeakerIndices") {
                let mut indices: Vec<i64> = Vec::new();
                if let Some(list) = overlay["activeSpeakerIndices"].as_array() {
                    for item in list {
                        let idx = i(item);
                        if (0..=3).contains(&idx) && !indices.contains(&idx) {
                            indices.push(idx);
                        }
                    }
                }
                if let Some(first) = indices.first() {
                    state["overlay"]["activeSpeakerIndex"] = json!(first);
                }
                state["overlay"]["activeSpeakerIndices"] = json!(indices);
            }
            if has(&overlay, "speakers") {
                if let Some(list) = overlay["speakers"].as_array() {
                    for (idx, speaker) in list.iter().take(4).enumerate() {
                        if speaker.is_null() {
                            continue;
                        }
                        if has(speaker, "name") {
                            state["overlay"]["speakers"][idx]["name"] =
                                json!(trunc(s(&speaker["name"]).trim(), 90));
                        }
                        if has(speaker, "description") {
                            state["overlay"]["speakers"][idx]["description"] =
                                json!(trunc(s(&speaker["description"]).trim(), 160));
                        }
                        if has(speaker, "showDescription") {
                            state["overlay"]["speakers"][idx]["showDescription"] =
                                json!(b(&speaker["showDescription"]));
                        }
                    }
                }
            }
            if has(&overlay, "resource") && !rotation_stale {
                let _ = set_resource(state, &overlay["resource"]);
            }
            if has(&overlay, "speaker") && !has(&overlay, "speakers") {
                let speaker = &overlay["speaker"];
                if has(speaker, "name") {
                    state["overlay"]["speaker"]["name"] =
                        json!(trunc(s(&speaker["name"]).trim(), 90));
                }
                if has(speaker, "description") {
                    state["overlay"]["speaker"]["description"] =
                        json!(trunc(s(&speaker["description"]).trim(), 160));
                }
                if has(speaker, "showDescription") {
                    state["overlay"]["speaker"]["showDescription"] =
                        json!(b(&speaker["showDescription"]));
                }
                for field in ["name", "description", "showDescription"] {
                    state["overlay"]["speakers"][0][field] =
                        state["overlay"]["speaker"][field].clone();
                }
            }
            let active = i(&state["overlay"]["activeSpeakerIndex"]).clamp(0, 3) as usize;
            for field in ["name", "description", "showDescription"] {
                state["overlay"]["speaker"][field] =
                    state["overlay"]["speakers"][active][field].clone();
            }
            if b(&state["overlay"]["visible"]) {
                state["overlay"]["activeSpeakerIndices"] = json!([]);
            } else if state["overlay"]["activeSpeakerIndices"]
                .as_array()
                .is_some_and(|a| !a.is_empty())
            {
                state["overlay"]["visible"] = json!(false);
            }
        })
        .await;
    Json(state).into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn rotation_advance_is_idempotent_across_tabs() {
        assert!(rotation_applies(0, Some(0)));
        assert!(
            !rotation_applies(1, Some(0)),
            "second tab must not advance again"
        );
        assert!(
            rotation_applies(3, None),
            "manual changes carry no expectation"
        );
    }

    #[test]
    fn ensure_speakers_null_state() {
        // Fresh state {} / legacy null: numeric writes must not panic.
        for mut state in [
            json!({}),
            json!({"overlay": null}),
            json!({"overlay": {"speakers": null, "speaker": null}}),
            json!({"overlay": {"speakers": [{"name": "A"}]}}),
        ] {
            ensure_speakers(&mut state);
            state["overlay"]["speakers"][0]["name"] = json!("X");
            state["overlay"]["speakers"][3]["name"] = json!("Y");
            assert_eq!(
                state["overlay"]["speakers"].as_array().map(Vec::len),
                Some(4)
            );
            assert!(state["overlay"]["speaker"].is_object());
        }
        let mut state = json!({"overlay": {"speakers": [{"name": "A"}]}});
        ensure_speakers(&mut state);
        assert_eq!(state["overlay"]["speakers"][0]["name"], "A");
    }
}

#[cfg(test)]
mod remote_settings_tests {
    use super::*;

    #[test]
    fn remote_settings_allowlist_is_minimal() {
        assert!(remote_settings_allowed(
            &json!({"qrCustomItems": [], "timelineEnabled": true, "lowerThirdTwoLayout": "grid",
                    "coverDisplayMode": "cover", "coverYearTextEnabled": true,
                    "coverYearTextDelaySeconds": 10})
        ));
        for key in [
            "lanEnabled",
            "mdnsEnabled",
            "autostartEnabled",
            "obsEnabled",
            "obsHost",
            "updateChannel",
            "cacheMaxGb",
            "sourceLanguage",
            "reset",
        ] {
            assert!(
                !remote_settings_allowed(&json!({key: true})),
                "{key} segue só no PC"
            );
        }
        assert!(!remote_settings_allowed(&json!([])));
        // Misturar chave boa com proibida recusa o corpo inteiro.
        assert!(!remote_settings_allowed(
            &json!({"qrPanelEnabled": true, "lanEnabled": true})
        ));
    }
}
