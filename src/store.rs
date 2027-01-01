//! Single-writer state store: in-memory JSON, monotonic revision,
//! write-behind persistence (ENG-02): mutations only queue the latest
//! snapshot; one background writer coalesces bursts, writes atomically
//! (temp file + fsync + rename, previous file kept as `state.json.bak`)
//! and logs failures instead of swallowing them. `flush()` waits for
//! the queued revision to land (shutdown/tray/supervisor paths).
//!
//! SSE clients never clone the state: every mutation publishes one
//! shared, pre-serialized snapshot on a `watch` channel (full state for
//! revision bumps, a small video payload for quiet telemetry), and all
//! clients read the same `Arc`. A slow client simply coalesces to the
//! latest revision instead of queueing stale snapshots.

use serde_json::{json, Value};
use std::{path::PathBuf, sync::Arc, time::Duration};
use tokio::sync::{watch, Mutex, Notify, RwLock};

/// One published snapshot, serialized once and shared by every client.
pub struct Published {
    pub revision: i64,
    /// Full state JSON (sent as the `state` SSE event).
    pub state_json: Arc<str>,
    /// `{"revision":N,"video":{...}}` (sent as the small `video` event
    /// when only telemetry moved, without a revision bump).
    pub video_json: Arc<str>,
    /// Reduced projection for the paired "view" role (see
    /// `view_projection`): same revision, only what remote.html renders.
    pub view_state_json: Arc<str>,
    /// Reduced `video` event matching `view_state_json`'s overlay.video.
    pub view_video_json: Arc<str>,
    video_fingerprint: String,
    /// Only the fields the OBS watcher cares about (settings.obs* +
    /// overlay visible/mode), so it can skip parsing the full state
    /// on irrelevant revisions (timer ticks bump it every second).
    pub obs_fingerprint: String,
}

fn video_fingerprint(state: &Value) -> String {
    let video = &state["overlay"]["video"];
    if video.is_null() || video["url"].as_str().unwrap_or("").is_empty() {
        // Presence still matters with nothing on air: the panel must
        // learn the overlay closed before the next play starts.
        return format!(
            "idle|{}|{}|{}",
            video["audioOwner"].as_str().unwrap_or(""),
            video["audioOwnerClientId"].as_str().unwrap_or(""),
            video["overlayClients"].as_u64().unwrap_or(0)
        );
    }
    format!(
        "{}|{}|{}|{}|{}|{}|{}|{}|{}|{}",
        video["sessionId"].as_str().unwrap_or(""),
        video["commandRevision"].as_i64().unwrap_or(0),
        video["status"].as_str().unwrap_or(""),
        video["playing"].as_bool().unwrap_or(false),
        // Quarter-second buckets: telemetry at 250 ms must reach the
        // panel preview, not coalesce into 1 s steps.
        (video["currentTime"].as_f64().unwrap_or(0.0) * 4.0).floor() as i64,
        video["duration"].as_f64().unwrap_or(0.0).floor() as i64,
        video["volume"].as_i64().unwrap_or(0),
        video["audioOwner"].as_str().unwrap_or(""),
        video["audioOwnerClientId"].as_str().unwrap_or(""),
        video["overlayClients"].as_u64().unwrap_or(0),
    )
}

/// Copy only `fields` present on `value` (non-object -> empty object).
fn pick(value: &Value, fields: &[&str]) -> Value {
    let mut out = serde_json::Map::new();
    if let Some(map) = value.as_object() {
        for field in fields {
            if let Some(v) = map.get(*field) {
                out.insert((*field).to_string(), v.clone());
            }
        }
    }
    Value::Object(out)
}

fn pick_list(value: &Value, fields: &[&str]) -> Value {
    Value::Array(
        value
            .as_array()
            .map(|items| items.iter().map(|item| pick(item, fields)).collect())
            .unwrap_or_default(),
    )
}

/// Reduced snapshot for the paired "view" (só-ver) role, served by
/// `/api/state` and the SSE `state` event instead of the full state.
///
/// Allowlist, fail-closed: a field not listed here never reaches a view
/// device, including fields added to the state later. The list is exactly
/// what `src/web/remote.html` renders (meeting label, program, songs,
/// media list, speakers, timer, on-air/rehearsal seals, active profile
/// name/color). Deliberately absent: `settings` (OBS host/port/scenes,
/// LAN/mDNS toggles, congregation guid/id, circuit/dates, QR items,
/// shortcuts, cache/source options), non-active profiles and every
/// profile's guid/dates/times, `mediaItems` (operator uploads),
/// `sourceDiagnostics`, `activity`, `notifications`, `lastError`,
/// `startup`, `mediaDownload`, `operation.timeline`, `overlay.resource`
/// (QR/study URLs), and the meeting's source URLs, cover/image paths,
/// study material and media candidates. No secret lives in the state
/// today (the OBS password and pairing tokens are stored elsewhere);
/// the allowlist keeps it that way for view devices even if one lands
/// in the state later. Operate and loopback keep the full snapshot.
pub fn view_projection(state: &Value) -> Value {
    const SONG: &[&str] = &[
        "id",
        "sourceId",
        "number",
        "occurrence",
        "title",
        "url",
        "videoUrl",
        "poster",
        "videoPoster",
        "duration",
    ];
    const MEDIA: &[&str] = &[
        "id",
        "sourceId",
        "role",
        "number",
        "occurrence",
        "title",
        "name",
        "partTitle",
        "url",
        "videoUrl",
        "poster",
        "videoPoster",
        "duration",
        "type",
        "available",
        "official",
    ];
    let active_id = state["activeProfileId"].as_str().unwrap_or("");
    // Only the active profile, and only its display identity: the other
    // congregations on this PC are none of a view device's business.
    let profiles: Vec<Value> = state["profiles"]
        .as_array()
        .and_then(|list| list.iter().find(|p| p["id"].as_str() == Some(active_id)))
        .map(|profile| {
            let mut reduced = pick(profile, &["id", "name", "color"]);
            reduced["congregation"] = pick(&profile["congregation"], &["name"]);
            vec![reduced]
        })
        .unwrap_or_default();
    let meeting = &state["meeting"];
    let meeting = if meeting.is_object() {
        json!({
            "year": meeting["year"],
            "week": meeting["week"],
            "type": meeting["type"],
            "dateRange": meeting["dateRange"],
            "publication": pick(&meeting["publication"], &["label", "title"]),
            "program": pick_list(&meeting["program"],
                &["id", "title", "duration", "section", "detail"]),
            "openingSong": if meeting["openingSong"].is_object() {
                pick(&meeting["openingSong"], SONG)
            } else {
                Value::Null
            },
            "songs": pick_list(&meeting["songs"], SONG),
            "watchtower": {"songs": pick_list(&meeting["watchtower"]["songs"], SONG)},
            "mediaLibrary": pick_list(&meeting["mediaLibrary"], MEDIA),
        })
    } else {
        Value::Null
    };
    let overlay = &state["overlay"];
    json!({
        "version": state["version"],
        "revision": state["revision"],
        // Interface language follows the server until the device
        // picks its own (remote.html); not the settings object.
        "language": state["settings"]["sourceLanguage"],
        "activeProfileId": state["activeProfileId"],
        "profiles": profiles,
        "meeting": meeting,
        "operation": {"rehearsal": state["operation"]["rehearsal"] == true},
        // Visit week only, so the view calendar can mark it like the
        // panel does; the rest of settings stays off the projection.
        "visitWeek": state["settings"]["circuitVisitWeek"],
        "overlay": {
            "visible": overlay["visible"],
            "mode": overlay["mode"],
            "selectedPartId": overlay["selectedPartId"],
            "activePartId": overlay["activePartId"],
            "speakers": pick_list(&overlay["speakers"],
                &["name", "description", "showDescription"]),
            "resource": pick(&overlay["resource"], &["title"]),
            "activeSpeakerIndices": overlay["activeSpeakerIndices"],
            "video": view_video(state),
        },
        "timer": pick(&state["timer"], &["displayMode", "durationSeconds",
            "remainingSeconds", "elapsedSeconds", "elapsedMillis",
            "status", "startedAt"]),
    })
}

/// The overlay video as a view device may see it (title/playing for the
/// on-air seal and song list; no poster/description/volume). A âncora
/// de posição (currentTime/duration/status/desiredPlaying) VAI junto:
/// sem ela o miniplayer só-ver nascia em 0:00, nunca confirmava
/// reprodução e tocava dessincronizado do painel (bloco 22).
fn view_video(state: &Value) -> Value {
    pick(
        &state["overlay"]["video"],
        &[
            "url",
            "title",
            "playing",
            "sourceId",
            "sessionId",
            "showTitle",
            "mediaType",
            "telemetryAt",
            "seekRevision",
            "currentTime",
            "duration",
            "status",
            "desiredPlaying",
        ],
    )
}

/// Evento SSE `video` sempre com a âncora completa (bloco 19):
/// estado legado/parado pode não ter telemetryAt/seekRevision e o
/// cliente interpolava sem âncora. Ausente vira 0 (sem âncora
/// válida), nunca "agora" — carimbar agora a cada publish congelaria
/// a posição interpolada.
fn video_with_anchor_defaults(video: &Value) -> Value {
    let mut video = if video.is_object() {
        video.clone()
    } else {
        json!({})
    };
    if video.get("telemetryAt").is_none() {
        video["telemetryAt"] = json!(0);
    }
    if video.get("seekRevision").is_none() {
        video["seekRevision"] = json!(0);
    }
    video
}

/// Snapshot without the meeting history: past reports are served only
/// by `GET /api/history` (paired read, filtered by role in history.rs),
/// never streamed in `/api/state`/SSE — not even to "operate", whose
/// snapshot is otherwise full.
pub fn without_history(state: &Value) -> Value {
    let mut snapshot = state.clone();
    if let Some(object) = snapshot.as_object_mut() {
        object.remove("meetingHistory");
    }
    snapshot
}

/// Recompute the running timer's elapsed/remaining from its
/// `startedAt` anchor (NET-02): the quiet per-second tick keeps the
/// in-memory fields current, but a snapshot built between flips — or
/// the first one a client anchors on — must carry the exact sample,
/// not one up to a second stale.
pub fn refresh_timer_fields(state: &mut Value) {
    let timer = &state["timer"];
    if timer["status"] != "running" {
        return;
    }
    let Some(started) = crate::clock::parse_iso(timer["startedAt"].as_str().unwrap_or("")) else {
        return;
    };
    let elapsed_ms = crate::clock::steady_now()
        .timestamp()
        .duration_since(started.timestamp())
        .as_millis() as i64;
    let mode = timer["displayMode"].as_str().unwrap_or("timer").to_string();
    let duration = timer["durationSeconds"].as_i64().unwrap_or(300);
    let elapsed = if mode == "stopwatch" {
        (elapsed_ms / 1000).max(0)
    } else {
        elapsed_ms.div_euclid(1000)
    };
    let timer = &mut state["timer"];
    timer["elapsedMillis"] = json!(elapsed_ms);
    timer["elapsedSeconds"] = json!(elapsed);
    timer["remainingSeconds"] = json!(if mode == "stopwatch" {
        elapsed
    } else {
        (duration - elapsed).max(0)
    });
}

fn publish_snapshot(state: &Value) -> Published {
    let revision = state["revision"].as_i64().unwrap_or(0);
    let mut full = without_history(state);
    refresh_timer_fields(&mut full);
    // Bloco 18: relógio do servidor no snapshot p/ o app aprender o
    // offset e ancorar cronômetro/temporizador no startedAt exato —
    // sem isso ele ancorava na amostra já velha e ficava 1–2 s atrás
    // do painel. Aditivo: clientes antigos ignoram.
    full["serverNow"] = json!(crate::clock::now_ms());
    let mut view = view_projection(state);
    refresh_timer_fields(&mut view);
    view["serverNow"] = json!(crate::clock::now_ms());
    Published {
        revision,
        state_json: serde_json::to_string(&full)
            .unwrap_or_else(|_| "{}".into())
            .into(),
        video_json: serde_json::to_string(&json!({
            "revision": revision,
            // Server clock at publish: clients interpolate the
            // position anchor (currentTime @ telemetryAt) against
            // their learned offset, never their raw wall clock.
            "serverNow": crate::clock::now_ms(),
            "video": video_with_anchor_defaults(&state["overlay"]["video"]),
        }))
        .unwrap_or_else(|_| "{}".into())
        .into(),
        view_state_json: serde_json::to_string(&view)
            .unwrap_or_else(|_| "{}".into())
            .into(),
        view_video_json: serde_json::to_string(&json!({
            "revision": revision,
            "serverNow": crate::clock::now_ms(),
            "video": video_with_anchor_defaults(&view_video(state)),
        }))
        .unwrap_or_else(|_| "{}".into())
        .into(),
        video_fingerprint: video_fingerprint(state),
        obs_fingerprint: obs_fingerprint(state),
    }
}

fn obs_fingerprint(state: &Value) -> String {
    let s = &state["settings"];
    let overlay = &state["overlay"];
    format!(
        "{}|{}|{}|{}|{}|{}|{}|{}|{}",
        s["obsEnabled"].as_bool().unwrap_or(false),
        s["obsHost"].as_str().unwrap_or(""),
        s["obsPort"].as_u64().unwrap_or(0),
        s["obsSceneCover"].as_str().unwrap_or(""),
        s["obsScenePart"].as_str().unwrap_or(""),
        s["obsSceneHidden"].as_str().unwrap_or(""),
        overlay["visible"].as_bool().unwrap_or(false),
        overlay["mode"].as_str().unwrap_or(""),
        // Rehearsal gates scene switching (obs::desired_scene): toggling
        // it alone must recalculate, or scenes switch during rehearsal.
        state["operation"]["rehearsal"].as_bool().unwrap_or(false),
    )
}

/// Complete fresh state, mirroring PS1 `New-DefaultState` (State.ps1), so
/// a first run never serves `{}` and the panel never sits on state=null.
pub fn default_state() -> Value {
    let now = crate::clock::now_iso_frac();
    let speaker = json!({"name": "", "description": "", "showDescription": true});
    json!({
        "version": 10,
        "profiles": [],
        "activeProfileId": "",
        "revision": 0,
        "meeting": null,
        "mediaItems": [],
        "operation": {"timeline": {
            "startedAt": "", "anchorPartId": "", "sessionId": "", "phase": "idle",
            "activeItemId": "", "expectedItemId": "", "elapsedSeconds": 0,
            "completedSeconds": 0, "actualCompletedSeconds": 0,
            "unknownSegmentCount": 0, "schedule": [], "activeStartedAt": "",
            "segmentElapsedSeconds": 0, "lastCompletedItemId": "",
            "pendingPartId": "", "pendingPrepareAt": "", "pendingCoverAt": "",
            "lastTransitionAt": "", "lastCompletedPartId": "",
            "mediaSessionId": "", "completedItemIds": []
        }},
        "overlay": {
            "visible": false, "mode": "cover", "coverDisplay": "", "selectedPartId": "",
            "activePartId": "", "performanceMode": "full",
            "speaker": speaker,
            "speakers": [speaker, speaker, speaker, speaker],
            "activeSpeakerIndex": 0, "activeSpeakerIndices": [],
            "studyMaterialIndex": 0,
            "resource": {"label": "Material para leitura", "title": "",
                "subtitle": "", "url": "", "caption": "Leia no site"},
            "video": {"url": "", "poster": "", "sourceId": "", "duration": 0,
                "playing": false, "title": "", "description": "",
                "currentTime": 0, "volume": 100, "desiredPlaying": false,
                "observedStatus": "idle", "showTitle": false,
                "sectionKey": "neutral", "partId": "",
                "overlayClients": 0, "audioOwner": "panel",
                "audioOwnerClientId": "panel"}
        },
        "timer": {"displayMode": "timer", "durationSeconds": 300,
            "remainingSeconds": 300, "elapsedSeconds": 0, "elapsedMillis": 0,
            "status": "idle",
            "autoCover": true, "startedAt": "", "zeroAt": ""},
        "settings": {
            "sourceLanguage": "pt", "panelScale": "normal",
            "legalTermsVersion": "", "onboardingDone": false,
            "overlayScale": "normal",
            "sectionOrder": ["presentation", "program", "timer", "media",
                "resource", "speakers", "settings"],
            "lowerThirdLayout": "split", "lowerThirdTwoLayout": "content",
            "speakerPositions": ["left", "center", "right", "right"],
            "speakerSlotCount": 2, "lowerThirdLongName": "shrink",
            "panelTheme": "dark", "cacheWeeks": 3, "cacheMaxGb": 8, "videoQuality": "720p",
            "videoQualityChosen": false,
            "outputResolution": "auto", "panelVideoEngine": "plyr",
            "overlayVideoEngine": "plyr",
            "sourceOptions": {"officialFirst": true, "allowPlaylist": true,
                "jwLibraryMode": "off", "cacheRevalidateHours": 72,
                "wolCatalogMode": "suggest", "wolCatalogRefreshDays": 7},
            "meetingMode": "auto", "coverSourceMidweek": "publication",
            "coverSourceWeekend": "publication", "weekendOpeningSongs": {},
            "coverDisplayMode": "cover-yeartext", "coverYearTextEnabled": true,
            "coverYearTextDelaySeconds": 10, "coverYearTextManual": "",
            "coverYearTextLogoUrl": "",
            "nextCueBehavior": "preview", "timelineEnabled": true,
            "timelineAutomatic": true, "timelineOpeningSeconds": 300, "openingCommentsSeconds": 0,
            "closingCommentsSeconds": 180, "timelineTimerStepEnabled": true,
            "timelineAutoStartMode": "off", "meetingTimeSource": "hub",
            "meetingTimeManual": "", "timelineAutoStartLeadSeconds": 60,
            "timelineAutoPrepare": true, "timelineAutoStartOnHide": true,
            "mediaDownloadEnabled": true, "timelinePrepareLeadSeconds": 15,
            "timelineSongCompletePercent": 90,
            "timelinePrepareAfterHideSeconds": 300,
            "timelineUnknownPolicy": "exclude",
            "timelinePacingToleranceSeconds": 30,
            "timelinePacingWarningSeconds": 120, "multiviewEnabled": true,
            "preflightEnabled": true, "keepAwakeEnabled": true, "touchGestures": false,
            "touchLongPressMs": 1000, "touchSwipeThreshold": 72,
            "waveformMarkers": "auto", "autoCoverDelaySeconds": 5,
            "gridColumns": 3, "liveIndicatorStyle": "dot",
            "liveIndicatorPosition": "top-right",
            "performanceOptions": {"animations": "full", "onlineFonts": true,
                "fastUpdates": true},
            "qrPanelEnabled": true, "qrSelectionMode": "all",
            "qrDisplayMode": "detailed", "qrCustomItems": [], "qrPartIds": [],
            "qrInPartEnabled": true, "lanEnabled": false, "autostartEnabled": false,
            "obsEnabled": false, "obsHost": "127.0.0.1", "obsPort": 4455,
            "obsSceneCover": "", "obsScenePart": "", "obsSceneHidden": "",
            "studyMaterialRotationMode": "manual",
            "studyMaterialRotationSeconds": 5, "partQrIds": [],
            "partImageHiddenIds": [], "partStudyDetailsIds": [],
            "sectionVisibility": {"presentation": true, "timer": true,
                "program": true, "media": true, "resource": true,
                "speakers": true, "settings": true},
            "sectionLayout": {"presentation": "1", "timer": "1",
                "program": "1", "media": "1", "speakers": "2",
                "settings": "1", "resource": "1"},
            "sectionHeight": {"presentation": "auto", "timer": "auto",
                "program": "auto", "media": "auto", "speakers": "auto",
                "settings": "auto", "resource": "auto"},
            "shortcuts": [
                {"id": "cover", "action": "cover", "key": "C"},
                {"id": "part", "action": "part", "key": "P"},
                {"id": "previous-part", "action": "previousPart", "key": "ArrowLeft"},
                {"id": "next-part", "action": "nextPart", "key": "ArrowRight"},
                {"id": "timer", "action": "timer", "key": "T"},
                {"id": "timer-play", "action": "timerPlayPause", "key": "Space"},
                {"id": "speaker-1", "action": "speaker1", "key": "1"},
                {"id": "speaker-2", "action": "speaker2", "key": "2"},
                {"id": "speaker-3", "action": "speaker3", "key": "3"},
                {"id": "speaker-4", "action": "speaker4", "key": "4"},
                {"id": "hide", "action": "hide", "key": "Escape"},
                {"id": "next-cue", "action": "nextCue", "key": "Enter"},
                {"id": "open-search", "action": "openSearch", "key": "Ctrl+K"},
                {"id": "timeline-reset", "action": "timelineReset", "key": "Ctrl+Alt+R"},
                {"id": "open-preflight", "action": "openPreflight", "key": "Ctrl+Alt+P"},
                {"id": "toggle-multiview", "action": "toggleMultiview", "key": "Ctrl+Alt+M"},
                {"id": "media-play-pause", "action": "mediaPlayPause", "key": ""},
                {"id": "media-rewind-10", "action": "mediaRewind10", "key": ""},
                {"id": "media-forward-15", "action": "mediaForward15", "key": ""},
                {"id": "media-stop", "action": "mediaStop", "key": ""},
                {"id": "media-title", "action": "mediaTitle", "key": ""}
            ]
        },
        "sourceDiagnostics": [],
        "activity": {"onlineStatus": "unknown", "lastOnlineSuccess": "",
            "lastOnlineAttempt": "", "lastOnlineError": "",
            "lastLocalSave": now, "lastOperatorChange": "",
            "lastOperatorAction": ""},
        "notifications": [],
        "lastError": "",
        "startup": {"status": "idle", "progress": 100,
            "message": "Servidor pronto."},
        "lastUpdated": now
    })
}

/// Fill missing/null branches from the defaults, keeping every value the
/// saved state already has (heals a `{}` written by an early Rust run).
/// A branch saved with a divergent type (e.g. `"overlay": "x"` or
/// `"settings": []`) is replaced by the default branch instead of being
/// kept: normalize_state assigns into those branches and indexing a
/// string/number/array by key panics.
fn seed_missing(state: &mut Value, defaults: &Value) {
    match defaults {
        Value::Object(base) => {
            if !state.is_object() {
                *state = defaults.clone();
                return;
            }
            let current = state.as_object_mut().unwrap();
            for (key, base_value) in base {
                match current.get_mut(key) {
                    // A saved shortcuts list is authoritative: zip-healing
                    // it against defaults would resurrect deleted rows.
                    Some(value) if key == "shortcuts" && value.is_array() => {}
                    Some(value) if !value.is_null() || base_value.is_null() => {
                        seed_missing(value, base_value);
                    }
                    _ => {
                        current.insert(key.clone(), base_value.clone());
                    }
                }
            }
        }
        Value::Array(base) => {
            if !state.is_array() {
                *state = defaults.clone();
                return;
            }
            // Heal divergent entries too (e.g. speakers: ["x", 42, ...]).
            for (value, base_value) in state.as_array_mut().unwrap().iter_mut().zip(base) {
                seed_missing(value, base_value);
            }
        }
        // `meeting` defaults to null: keep null or a real meeting object,
        // heal anything else (string/number/array) back to null.
        Value::Null if !state.is_null() && !state.is_object() => {
            *state = Value::Null;
        }
        _ => {}
    }
}

fn as_i64(value: &Value) -> i64 {
    value
        .as_i64()
        .or_else(|| value.as_f64().map(|v| v as i64))
        .or_else(|| value.as_str().and_then(|v| v.parse().ok()))
        .unwrap_or(0)
}

fn valid_clock_time(text: &str) -> bool {
    let mut parts = text.trim().split(':');
    let (Some(h), Some(m), None) = (parts.next(), parts.next(), parts.next()) else {
        return text.trim().is_empty();
    };
    h.len() == 2
        && m.len() == 2
        && h.parse::<i64>().is_ok_and(|v| (0..24).contains(&v))
        && m.parse::<i64>().is_ok_and(|v| (0..60).contains(&v))
}

fn clamp_field(object: &mut Value, field: &str, min: i64, max: i64) {
    let value = as_i64(&object[field]).clamp(min, max);
    object[field] = json!(value);
}

fn enum_field(object: &mut Value, field: &str, allowed: &[&str], fallback: &str) {
    if !allowed.contains(&object[field].as_str().unwrap_or("")) {
        object[field] = json!(fallback);
    }
}

fn bool_field(object: &mut Value, field: &str) {
    let value = match &object[field] {
        Value::Bool(v) => *v,
        Value::Number(v) => v.as_i64().unwrap_or(0) != 0,
        Value::String(v) => matches!(v.to_lowercase().as_str(), "true" | "1"),
        _ => false,
    };
    object[field] = json!(value);
}

/// Repair-MojibakeText (State.ps1): only known UTF-8-as-Latin-1 sequences,
/// applied to every string in the state.
fn repair_mojibake(value: &mut Value) {
    const REPLACEMENTS: &[(&str, &str)] = &[
        ("\u{c3}\u{a3}", "\u{e3}"),
        ("\u{c3}\u{a1}", "\u{e1}"),
        ("\u{c3}\u{a9}", "\u{e9}"),
        ("\u{c3}\u{ad}", "\u{ed}"),
        ("\u{c3}\u{b3}", "\u{f3}"),
        ("\u{c3}\u{ba}", "\u{fa}"),
        ("\u{c3}\u{a7}", "\u{e7}"),
        ("\u{c3}\u{aa}", "\u{ea}"),
        ("\u{c3}\u{b4}", "\u{f4}"),
        ("\u{c3}\u{b5}", "\u{f5}"),
        ("\u{c3}\u{a2}", "\u{e2}"),
        ("\u{c3}\u{80}", "\u{c0}"),
        ("\u{c3}\u{89}", "\u{c9}"),
        ("\u{c3}\u{93}", "\u{d3}"),
        ("\u{c3}\u{9a}", "\u{da}"),
        ("\u{c3}\u{87}", "\u{c7}"),
        ("\u{c3}\u{82}", "\u{c2}"),
        ("\u{c2}\u{ba}", "\u{ba}"),
        ("\u{c2}\u{aa}", "\u{aa}"),
        ("\u{c2}\u{a0}", " "),
        ("\u{e2}\u{20ac}\u{93}", "\u{201c}"),
        ("\u{e2}\u{20ac}\u{94}", "\u{201d}"),
        ("\u{e2}\u{20ac}\u{99}", "\u{2019}"),
        ("\u{e2}\u{20ac}\u{a6}", "\u{2026}"),
        ("\u{e2}\u{80}\u{93}", "\u{2013}"),
        ("\u{e2}\u{80}\u{94}", "\u{2014}"),
    ];
    match value {
        Value::String(text) => {
            for (from, to) in REPLACEMENTS {
                if text.contains(from) {
                    *text = text.replace(from, to);
                }
            }
        }
        Value::Array(items) => items.iter_mut().for_each(repair_mojibake),
        Value::Object(map) => map.values_mut().for_each(repair_mojibake),
        _ => {}
    }
}

/// PS1 Initialize-State (State.ps1) after seeding defaults: enum/clamp
/// normalization, legacy migrations, and clearing the previous session
/// (notifications, lower thirds, on-air scene, video, stale timeline).
/// Runs once at load; `loaded_version` is the version found on disk,
/// before seeding raised it.
/// Facts about the on-disk state that seeding would erase (a field that
/// was missing vs. one saved with the default value migrate differently).
struct LoadedFacts {
    version: i64,
    legacy_cover_source: Option<String>,
    cover_midweek_missing: bool,
    cover_weekend_missing: bool,
    speaker_slot_count_missing: bool,
    panel_scale_present: bool,
    overlay_scale_present: bool,
}

fn normalize_state(state: &mut Value, root: &std::path::Path, loaded: &LoadedFacts) {
    // Rehearsal never survives a restart.
    if state["operation"].is_object() {
        state["operation"]["rehearsal"] = json!(false);
    }
    if !state.is_object() {
        *state = default_state();
    }
    // Heal divergent branches even if seeding was bypassed: every branch
    // below is assigned into by key, which panics on a non-object.
    seed_missing(state, &default_state());
    let loaded_version = loaded.version;
    repair_mojibake(state);
    // Notification history belongs to this server session only.
    state["notifications"] = json!([]);
    // Bloco 19: presets de fonte deslocados um degrau. Quem tinha
    // salvo small/normal/large/xlarge passa a xsmall/small/normal/
    // large — mesmo tamanho absoluto de antes; xsmall fica (piso
    // novo maior). Só campo presente no disco: ausente recebe o
    // novo padrão "normal" (maior), sem mapear o seed.
    if loaded_version < 10 {
        let shift = |value: &Value| match value.as_str() {
            Some("small") => Some("xsmall"),
            Some("normal") => Some("small"),
            Some("large") => Some("normal"),
            Some("xlarge") => Some("large"),
            _ => None,
        };
        if loaded.panel_scale_present {
            if let Some(mapped) = shift(&state["settings"]["panelScale"]) {
                state["settings"]["panelScale"] = json!(mapped);
            }
        }
        if loaded.overlay_scale_present {
            if let Some(mapped) = shift(&state["settings"]["overlayScale"]) {
                state["settings"]["overlayScale"] = json!(mapped);
            }
        }
    }
    if as_i64(&state["version"]) < 10 {
        state["version"] = json!(10);
    }

    let program_ids: Vec<String> = state["meeting"]["program"]
        .as_array()
        .map(|parts| {
            parts
                .iter()
                .filter_map(|part| part["id"].as_str().map(str::to_string))
                .collect()
        })
        .unwrap_or_default();

    // Timeline fields, phase enum and non-negative counters.
    {
        let timeline = crate::timeline::ensure_timeline(state);
        enum_field(
            timeline,
            "phase",
            &[
                "idle", "running", "paused", "waiting", "ready", "media", "complete",
            ],
            "idle",
        );
        for field in [
            "elapsedSeconds",
            "completedSeconds",
            "actualCompletedSeconds",
            "unknownSegmentCount",
            "segmentElapsedSeconds",
        ] {
            clamp_field(timeline, field, 0, i64::MAX);
        }
        if !timeline["schedule"].is_array() {
            timeline["schedule"] = json!([]);
        }
        let anchor = timeline["anchorPartId"].as_str().unwrap_or("").to_string();
        if !anchor.is_empty() && !program_ids.is_empty() && !program_ids.contains(&anchor) {
            timeline["anchorPartId"] = json!("");
        }
    }

    // Overlay: selection must exist in the program; speakers padded to 4.
    if !program_ids.is_empty() {
        let selected = state["overlay"]["selectedPartId"]
            .as_str()
            .unwrap_or("")
            .to_string();
        if !program_ids.contains(&selected) {
            state["overlay"]["selectedPartId"] = json!(program_ids[0]);
        }
        let selected = state["overlay"]["selectedPartId"].clone();
        let active = state["overlay"]["activePartId"]
            .as_str()
            .unwrap_or("")
            .to_string();
        if !program_ids.contains(&active) {
            state["overlay"]["activePartId"] = selected;
        }
    }
    {
        let overlay = &mut state["overlay"];
        if !overlay["speakers"].is_array() {
            let legacy = overlay["speaker"].clone();
            overlay["speakers"] = json!([
                {"name": legacy["name"].as_str().unwrap_or(""),
                 "description": legacy["description"].as_str().unwrap_or(""),
                 "showDescription": legacy["showDescription"].as_bool().unwrap_or(true)},
                {"name": "", "description": "", "showDescription": true},
                {"name": "", "description": "", "showDescription": true},
                {"name": "", "description": "", "showDescription": true},
            ]);
        }
        let mut speakers = overlay["speakers"].as_array().cloned().unwrap_or_default();
        while speakers.len() < 4 {
            speakers.push(json!({"name": "", "description": "", "showDescription": true}));
        }
        speakers.truncate(4);
        overlay["speakers"] = Value::Array(speakers);
        if !(0..=3).contains(&as_i64(&overlay["activeSpeakerIndex"])) {
            overlay["activeSpeakerIndex"] = json!(0);
        }
        clamp_field(overlay, "studyMaterialIndex", 0, i64::MAX);
        // Session clear: lower thirds and the on-air scene never resurrect
        // after a restart without an explicit operator click.
        overlay["activeSpeakerIndices"] = json!([]);
        overlay["visible"] = json!(false);
        if overlay["mode"] == "video" {
            overlay["mode"] = json!("cover");
        }
        if overlay["mode"] == "part" {
            overlay["resource"] = json!({"label": "", "title": "", "subtitle": "",
                "url": "", "caption": "", "items": []});
        }
        // Stale video cleared; sectionKey/partId survive (PS1 keeps them).
        let video = &mut overlay["video"];
        for field in ["url", "poster", "title", "description"] {
            video[field] = json!("");
        }
        video["duration"] = json!(0);
        video["playing"] = json!(false);
        video["currentTime"] = json!(0);
        video["volume"] = json!(100);
        video["desiredPlaying"] = json!(false);
        video["observedStatus"] = json!("idle");
        video["showTitle"] = json!(false);
        // No overlay stream survives a restart; presence re-registers
        // (and re-elects) when the OBS source reconnects.
        video["overlayClients"] = json!(0);
        video["audioOwner"] = json!("panel");
        video["audioOwnerClientId"] = json!("panel");
        // Former "Padrão" (balanced) is the new complete profile.
        if overlay["performanceMode"] == "balanced" {
            overlay["performanceMode"] = json!("full");
        }
        enum_field(
            overlay,
            "performanceMode",
            &["low", "normal", "full", "custom"],
            "full",
        );
        if overlay["resource"]["label"].is_null() {
            overlay["resource"]["label"] = json!("Material para leitura");
        }
        if overlay["resource"]["caption"].is_null() {
            overlay["resource"]["caption"] = json!("Leia no site");
        }
    }

    // Timer enums (session status itself is kept, like the PS1).
    {
        let timer = &mut state["timer"];
        enum_field(
            timer,
            "displayMode",
            &["timer", "stopwatch", "clock"],
            "timer",
        );
        enum_field(
            timer,
            "status",
            &["idle", "running", "waiting", "paused"],
            "idle",
        );
    }

    // Settings: migrations, enums and clamps.
    {
        let defaults = default_state();
        let settings = &mut state["settings"];
        if !settings["weekendOpeningSongs"].is_object() {
            settings["weekendOpeningSongs"] = json!({});
        }
        // Legacy single coverSource seeds both per-type choices.
        let legacy_cover = loaded
            .legacy_cover_source
            .clone()
            .unwrap_or_else(|| "publication".to_string());
        for (field, missing) in [
            ("coverSourceMidweek", loaded.cover_midweek_missing),
            ("coverSourceWeekend", loaded.cover_weekend_missing),
        ] {
            if missing {
                settings[field] = json!(legacy_cover);
            }
            enum_field(settings, field, &["publication", "banner"], "publication");
        }
        enum_field(settings, "nextCueBehavior", &["preview", "air"], "preview");
        for field in [
            "timelineEnabled",
            "timelineAutomatic",
            "timelineTimerStepEnabled",
            "timelineAutoPrepare",
            "timelineAutoStartOnHide",
            "mediaDownloadEnabled",
            "multiviewEnabled",
            "preflightEnabled",
            "keepAwakeEnabled",
            "touchGestures",
        ] {
            bool_field(settings, field);
        }
        clamp_field(settings, "timelineOpeningSeconds", 30, 3600);
        // 0 opening = official program duration (1 min); 0 closing hides
        // the closing-comments block.
        clamp_field(settings, "openingCommentsSeconds", 0, 900);
        clamp_field(settings, "closingCommentsSeconds", 0, 900);
        enum_field(settings, "timelineAutoStartMode", &["off", "auto"], "off");
        enum_field(settings, "meetingTimeSource", &["hub", "manual"], "hub");
        clamp_field(settings, "timelineAutoStartLeadSeconds", 0, 3600);
        if !valid_clock_time(settings["meetingTimeManual"].as_str().unwrap_or("")) {
            settings["meetingTimeManual"] = json!("");
        }
        clamp_field(settings, "timelinePrepareLeadSeconds", 0, 300);
        clamp_field(settings, "timelineSongCompletePercent", 50, 100);
        clamp_field(settings, "timelinePrepareAfterHideSeconds", 0, 3600);
        enum_field(
            settings,
            "timelineUnknownPolicy",
            &["exclude", "indeterminate"],
            "exclude",
        );
        clamp_field(settings, "timelinePacingToleranceSeconds", 5, 300);
        let tolerance = as_i64(&settings["timelinePacingToleranceSeconds"]);
        clamp_field(settings, "timelinePacingWarningSeconds", tolerance, 1800);
        clamp_field(settings, "touchLongPressMs", 500, 3000);
        clamp_field(settings, "touchSwipeThreshold", 48, 180);
        enum_field(settings, "waveformMarkers", &["auto", "off"], "auto");
        if settings["sourceLanguage"].as_str().unwrap_or("").is_empty() {
            settings["sourceLanguage"] = json!("pt");
        }
        enum_field(
            settings,
            "panelScale",
            &["xsmall", "small", "normal", "large", "xlarge"],
            "normal",
        );
        enum_field(
            settings,
            "overlayScale",
            &["xsmall", "small", "normal", "large", "xlarge"],
            "normal",
        );
        if let Some(order) = settings["sectionOrder"].as_array_mut() {
            if !order.iter().any(|id| id == "resource") {
                order.push(json!("resource"));
            }
        }
        enum_field(settings, "lowerThirdLayout", &["split", "manual"], "split");
        enum_field(
            settings,
            "lowerThirdTwoLayout",
            &["content", "grid"],
            "content",
        );
        {
            let mut positions: Vec<Value> = settings["speakerPositions"]
                .as_array()
                .cloned()
                .unwrap_or_default();
            while positions.len() < 4 {
                positions.push(json!("center"));
            }
            positions.truncate(4);
            for position in &mut positions {
                if !matches!(position.as_str(), Some("left" | "center" | "right")) {
                    *position = json!("center");
                }
            }
            settings["speakerPositions"] = Value::Array(positions);
        }
        // PS1: missing migrates to 4; a fresh default state keeps its 2
        // because the field exists there.
        if loaded.speaker_slot_count_missing
            || !matches!(as_i64(&settings["speakerSlotCount"]), 2 | 4)
        {
            settings["speakerSlotCount"] = json!(4);
        }
        enum_field(
            settings,
            "lowerThirdLongName",
            &["shrink", "grow"],
            "shrink",
        );
        enum_field(settings, "panelTheme", &["light", "dark"], "dark");
        clamp_field(settings, "cacheWeeks", 1, 52);
        if settings["cacheMaxGb"].is_null() {
            settings["cacheMaxGb"] = json!(8);
        }
        clamp_field(settings, "cacheMaxGb", 2, 64);
        clamp_field(settings, "autoCoverDelaySeconds", 0, 120);
        enum_field(
            settings,
            "coverDisplayMode",
            &["cover-yeartext", "cover", "yeartext"],
            "cover-yeartext",
        );
        bool_field(settings, "coverYearTextEnabled");
        clamp_field(settings, "coverYearTextDelaySeconds", 3, 120);
        for key in ["coverYearTextManual", "coverYearTextLogoUrl"] {
            if !settings[key].is_string() {
                settings[key] = json!("");
            }
        }
        clamp_field(settings, "gridColumns", 2, 6);
        enum_field(
            settings,
            "liveIndicatorStyle",
            &["dot", "vivo", "live"],
            "dot",
        );
        enum_field(
            settings,
            "liveIndicatorPosition",
            &["top-right", "top-left", "bottom-right", "bottom-left"],
            "top-right",
        );
        for section in [
            "presentation",
            "timer",
            "program",
            "media",
            "resource",
            "speakers",
            "settings",
        ] {
            let height = settings["sectionHeight"][section]
                .as_str()
                .unwrap_or("")
                .to_string();
            if height != "auto" && !matches!(height.as_str(), "1" | "2" | "3" | "4") {
                settings["sectionHeight"][section] = json!("auto");
            }
            bool_field(&mut settings["sectionVisibility"], section);
            // Pre-grid layouts (< v7) restart balanced; invalid sizes reset.
            let default_size = defaults["settings"]["sectionLayout"][section].clone();
            let size = settings["sectionLayout"][section]
                .as_str()
                .unwrap_or("")
                .to_string();
            if loaded_version < 7
                || !(matches!(size.as_str(), "1" | "2" | "3" | "4" | "5" | "6" | "full"))
            {
                settings["sectionLayout"][section] = default_size;
            }
        }
        enum_field(
            &mut settings["performanceOptions"],
            "animations",
            &["off", "reduced", "full"],
            "full",
        );
        enum_field(settings, "qrSelectionMode", &["all", "selected"], "all");
        enum_field(
            settings,
            "qrDisplayMode",
            &["simple", "detailed"],
            "detailed",
        );
        enum_field(
            settings,
            "studyMaterialRotationMode",
            &["manual", "auto"],
            "manual",
        );
        clamp_field(settings, "studyMaterialRotationSeconds", 2, 120);
        // Shortcuts: a saved list is the operator's list — a deleted
        // shortcut stays deleted on boot (re-adding missing defaults
        // resurrected it). Defaults only seed a missing/non-list value
        // (seed_missing normally already did).
        {
            let items: Vec<Value> = settings["shortcuts"]
                .as_array()
                .map(|list| {
                    list.iter()
                        .filter(|item| item["action"].is_string())
                        .cloned()
                        .collect()
                })
                .unwrap_or_else(|| {
                    defaults["settings"]["shortcuts"]
                        .as_array()
                        .cloned()
                        .unwrap_or_default()
                });
            settings["shortcuts"] = Value::Array(items);
        }
        enum_field(
            settings,
            "videoQuality",
            &["1080p", "720p", "480p", "360p", "240p"],
            "720p",
        );
        // One-shot migration: the PS1 seeded 1080p for everyone, but
        // downloads were always 720p — honoring the seed now would
        // silently double download size. An unchosen 1080p becomes
        // the 720p that was really downloaded; choosing 1080p in
        // settings sets videoQualityChosen and sticks.
        if settings["videoQuality"] == "1080p" && settings["videoQualityChosen"] != json!(true) {
            settings["videoQuality"] = json!("720p");
            settings["videoQualityChosen"] = json!(true);
        }
        enum_field(
            settings,
            "outputResolution",
            &["auto", "720p", "1080p", "4k"],
            "auto",
        );
        enum_field(settings, "panelVideoEngine", &["native", "plyr"], "plyr");
        enum_field(settings, "overlayVideoEngine", &["native", "plyr"], "plyr");
        {
            let options = &mut settings["sourceOptions"];
            enum_field(options, "jwLibraryMode", &["off", "fallback"], "off");
            clamp_field(options, "cacheRevalidateHours", 1, 720);
            enum_field(options, "wolCatalogMode", &["off", "suggest"], "suggest");
            clamp_field(options, "wolCatalogRefreshDays", 1, 30);
        }
    }

    crate::profiles::normalize_profiles(state);
    crate::history::normalize_history(state);

    // A saved week is usable offline, honestly labeled as local cache.
    if state["meeting"].is_object() && state["activity"]["onlineStatus"] == "unknown" {
        state["activity"]["onlineStatus"] = json!("cached");
    }
    // Publication theme re-sampled from the cover on every load (PS1).
    if state["meeting"]["publication"].is_object() {
        let cover = state["meeting"]["publication"]["coverPath"]
            .as_str()
            .unwrap_or("")
            .to_string();
        let editorial = state["meeting"]["publication"]["editorialColor"]
            .as_str()
            .unwrap_or("")
            .to_string();
        state["meeting"]["publication"]["theme"] =
            crate::theme::publication_theme(root, &cover, &editorial);
    }
    // A download running when the server stopped is not running any more.
    if state.get("mediaDownload").is_some() {
        state["mediaDownload"] = json!({"status": "idle", "percent": 0,
            "etaSeconds": -1, "fileIndex": 0, "fileCount": 0, "title": "",
            "message": "",
            "updatedAt": crate::clock::now_iso_frac()});
    }
    // Diagnostics older than 24h only confuse the sources screen.
    if let Some(diagnostics) = state["sourceDiagnostics"].as_array() {
        let cutoff = crate::clock::now() - jiff::SignedDuration::from_hours(24);
        let kept: Vec<Value> = diagnostics
            .iter()
            .filter(|entry| {
                entry["at"]
                    .as_str()
                    .and_then(crate::clock::parse_iso)
                    .is_some_and(|at| at.timestamp() >= cutoff.timestamp())
            })
            .cloned()
            .collect();
        state["sourceDiagnostics"] = Value::Array(kept);
    }
    // A timeline session from an earlier day would report absurd delays.
    {
        let timeline = state["operation"]["timeline"].clone();
        let phase = timeline["phase"].as_str().unwrap_or("");
        if !matches!(phase, "" | "idle") {
            let last_activity = ["lastTransitionAt", "activeStartedAt", "startedAt"]
                .iter()
                .filter_map(|field| timeline[field].as_str())
                .filter_map(crate::clock::parse_iso)
                .max();
            let stale = last_activity.is_none_or(|at| {
                crate::clock::steady_now().timestamp().as_second() - at.timestamp().as_second()
                    >= 8 * 3600
            });
            if stale {
                crate::timeline::reset(state);
            }
        }
    }
    if state["meeting"].is_object() {
        crate::timeline::sync_schedule(state, &[], "Comentários iniciais");
    }
}

/// What one timer tick changed (see `Store::update_tick`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum TickOutcome {
    None,
    /// Only elapsed/remaining second fields moved.
    Quiet,
    /// Only the video position anchor moved (virtual clock
    /// re-anchor): publish the quiet `video` event like owner
    /// telemetry, no revision bump, no persist.
    Video,
    /// Anything a client must see now (zero, cover, timeline, song).
    Full,
}

/// Write-behind queue shared with the background writer task.
struct PersistQueue {
    /// Newest snapshot not yet on disk (older queued ones coalesce away).
    pending: Option<Arc<Value>>,
    /// Newest revision known to be on disk.
    persisted_revision: i64,
    /// A flush is waiting: skip the coalescing debounce.
    flush_requested: bool,
}

pub struct Store {
    path: PathBuf,
    state: RwLock<Value>,
    persist: Arc<Mutex<PersistQueue>>,
    persist_notify: Arc<Notify>,
    loaded_ok: bool,
    published: watch::Sender<Arc<Published>>,
    /// Applied operational command ids (ack/idempotency, bloco 15):
    /// commandId -> (revision it produced, when). Checked and recorded
    /// only while the state write lock is held, so a retry racing the
    /// original can never apply twice (speaker-toggle flipping back,
    /// nextCue advancing twice). In-memory only: a server restart
    /// forgets ids, which is safe — the client re-reads state on
    /// reconnect before issuing new commands.
    commands: std::sync::Mutex<std::collections::HashMap<String, (i64, std::time::Instant)>>,
}

/// Outcome of `Store::update_command_if`.
pub struct CommandOutcome {
    pub state: Value,
    /// The mutation ran and bumped the revision.
    pub changed: bool,
    /// This commandId had already been applied; nothing ran again.
    pub duplicate: bool,
    /// Revision the command produced (for a duplicate, the revision
    /// of the original application — the client confirms against it
    /// and the SSE stream, which carries the same revision).
    pub applied_revision: i64,
}

/// A client command id worth deduplicating: bounded, opaque token.
/// Anything else is treated as "no id" (legacy clients keep working,
/// just without dedupe) instead of failing the command.
fn valid_command_id(id: &str) -> bool {
    (8..=64).contains(&id.len())
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_'))
}

pub fn command_id(body: &Value) -> Option<String> {
    body.get("commandId")
        .and_then(Value::as_str)
        .filter(|id| valid_command_id(id))
        .map(str::to_string)
}

/// Body `commandId` or the standard `Idempotency-Key` header
/// (external controllers / Stream Deck): same dedupe registry, TTL
/// 10 min, checked+recorded under the state lock.
pub fn command_id_from(body: &Value, headers: &axum::http::HeaderMap) -> Option<String> {
    command_id(body).or_else(|| {
        headers
            .get("idempotency-key")
            .and_then(|value| value.to_str().ok())
            .filter(|id| valid_command_id(id))
            .map(str::to_string)
    })
}

/// Command ack body (additive over the frozen contract): the classic
/// `{ok,state}` plus top-level `revision`/`commandId`/`duplicate`, or
/// with `ack:"compact"` in the request a small `applied` projection
/// (what the operator just changed) instead of the whole state — the
/// full snapshot still arrives over SSE at the same revision, so the
/// click confirms fast even with a large meeting on a slow LAN.
pub fn ack_body(
    state: &Value,
    command_id: Option<&str>,
    duplicate: bool,
    applied_revision: i64,
    compact: bool,
) -> Value {
    // `revision` always describes the state/projection in THIS body
    // (a duplicate returns the current state, which may be newer than
    // the original application); `appliedRevision` is the revision
    // the command itself produced. Clients confirm convergence
    // against `revision`/SSE and never merge a projection labelled
    // with an older revision than its contents.
    let revision = state["revision"].as_i64().unwrap_or(applied_revision);
    let mut body = json!({
        "ok": true,
        "revision": revision,
        "appliedRevision": applied_revision,
        "duplicate": duplicate,
        // Bloco 16: server clock for the media position anchor —
        // clients learn their offset from this (and from the SSE
        // video event / ping) instead of comparing `telemetryAt`
        // against a possibly skewed device wall clock.
        "serverNow": crate::clock::now_ms(),
    });
    if let Some(id) = command_id {
        body["commandId"] = json!(id);
    }
    if compact {
        let overlay = &state["overlay"];
        let timeline = &state["operation"]["timeline"];
        body["applied"] = json!({
            "revision": revision,
            "overlay": {
                "visible": overlay["visible"],
                "mode": overlay["mode"],
                "selectedPartId": overlay["selectedPartId"],
                "activePartId": overlay["activePartId"],
                "activeSpeakerIndex": overlay["activeSpeakerIndex"],
                "activeSpeakerIndices": overlay["activeSpeakerIndices"],
                "studyMaterialIndex": overlay["studyMaterialIndex"],
                "coverDisplay": overlay["coverDisplay"],
                "resource": overlay["resource"],
                // Position anchor pair (currentTime @ telemetryAt)
                // plus the fields the panel preview keys on, so a
                // compact ack interpolates exactly like the SSE
                // snapshot that follows it (bloco 16).
                "video": pick(&overlay["video"], &[
                    "url", "title", "description", "poster", "playing",
                    "desiredPlaying", "status", "observedStatus",
                    "sessionId", "commandRevision", "seekRevision",
                    "seekPosition", "mediaType", "duration",
                    "currentTime", "telemetryAt", "volume", "showTitle",
                    "sourceId", "sectionKey", "partId", "error",
                    "errorCode", "audioOwner", "audioOwnerClientId",
                    "overlayClients",
                ]),
            },
            "timeline": pick(timeline, &[
                "phase", "activeItemId", "expectedItemId", "anchorPartId",
                "segmentElapsedSeconds", "activeStartedAt",
                "pendingPartId", "pendingPrepareAt", "insertion",
                "completedItemIds", "lastCompletedItemId",
            ]),
            "timer": pick(&state["timer"], &[
                "status", "displayMode", "durationSeconds",
                "remainingSeconds", "elapsedSeconds", "elapsedMillis",
                "startedAt",
            ]),
        });
    } else {
        body["state"] = state.clone();
    }
    body
}

/// `ack:"compact"` opt-in from the request body.
pub fn compact_ack(body: &Value) -> bool {
    body.get("ack").and_then(Value::as_str) == Some("compact")
}

/// Coalescing window: a burst of mutations (drag, tick + action) lands
/// as one write. Short enough that a crash loses <1 s of state, and
/// the timer/timeline anchors in the last write still recover the rest.
const PERSIST_DEBOUNCE: Duration = Duration::from_millis(250);
/// Disk-full / locked-file retry cadence (RES-06): state stays in
/// memory, the failure is logged, and the write retries until it lands.
const PERSIST_RETRY: Duration = Duration::from_secs(5);

impl Store {
    pub async fn load(root: &std::path::Path) -> Self {
        let path = root.join("storage/state.json");
        let raw = tokio::fs::read_to_string(&path).await.ok();
        let parsed = raw.as_deref().and_then(|text| {
            serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).ok()
        });
        let mut parsed = parsed;
        let mut loaded_ok = parsed.is_some() || raw.is_none();
        if !loaded_ok {
            // Quarantine corrupt state instead of overwriting it, then
            // fall back to the last good write (`state.json.bak`, kept
            // by every persist) instead of starting from defaults.
            let backup = path.with_extension("json.corrupt");
            let _ = tokio::fs::rename(&path, &backup).await;
            eprintln!("estado ilegível movido para {}", backup.display());
            let bak = path.with_extension("json.bak");
            parsed = tokio::fs::read_to_string(&bak).await.ok().and_then(|text| {
                serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).ok()
            });
            if parsed.is_some() {
                loaded_ok = true;
                eprintln!("estado recuperado de {}", bak.display());
            }
        }
        let mut state = parsed.unwrap_or_else(|| json!({}));
        if !state.is_object() {
            state = json!({});
        }
        let loaded = LoadedFacts {
            version: as_i64(&state["version"]),
            legacy_cover_source: match state["settings"]["coverSource"].as_str() {
                Some(value @ ("publication" | "banner")) => Some(value.to_string()),
                _ => None,
            },
            cover_midweek_missing: state["settings"].get("coverSourceMidweek").is_none(),
            cover_weekend_missing: state["settings"].get("coverSourceWeekend").is_none(),
            speaker_slot_count_missing: raw.is_some()
                && state["settings"].get("speakerSlotCount").is_none(),
            panel_scale_present: state["settings"].get("panelScale").is_some(),
            overlay_scale_present: state["settings"].get("overlayScale").is_some(),
        };
        seed_missing(&mut state, &default_state());
        normalize_state(&mut state, root, &loaded);
        let (published, _) = watch::channel(Arc::new(publish_snapshot(&state)));
        let store = Self {
            path,
            state: RwLock::new(state),
            persist: Arc::new(Mutex::new(PersistQueue {
                pending: None,
                persisted_revision: -1,
                flush_requested: false,
            })),
            persist_notify: Arc::new(Notify::new()),
            loaded_ok,
            published,
            commands: std::sync::Mutex::new(std::collections::HashMap::new()),
        };
        if loaded_ok {
            tokio::spawn(persist_writer(
                store.path.clone(),
                store.persist.clone(),
                store.persist_notify.clone(),
            ));
        }
        if loaded_ok {
            // PS1 Initialize-State ends in Save-State: the normalized,
            // session-cleared state is what lands back on disk.
            store.flush().await;
        }
        store
    }

    pub async fn snapshot(&self) -> Value {
        self.state.read().await.clone()
    }

    /// Subscribe to published snapshots (SSE); no state clone per client.
    pub fn subscribe(&self) -> watch::Receiver<Arc<Published>> {
        self.published.subscribe()
    }

    fn publish(&self, state: &Value, force: bool) {
        // ENG-03: fingerprint first — quiet telemetry that did not move
        // the rendered video must not pay four serializations of the
        // whole state just to be discarded.
        if !force {
            let revision = state["revision"].as_i64().unwrap_or(0);
            let current = self.published.borrow();
            if current.revision == revision && current.video_fingerprint == video_fingerprint(state)
            {
                return;
            }
            drop(current);
        }
        let _ = self.published.send(Arc::new(publish_snapshot(state)));
    }

    /// Current revision without cloning the state (ETag checks).
    pub async fn revision(&self) -> i64 {
        self.state.read().await["revision"].as_i64().unwrap_or(0)
    }

    /// Fresh serialized snapshot for a new SSE client: unlike the
    /// published one, its timer fields are current even when the
    /// timer has been running quietly without revision bumps
    /// (NET-02) — the client's monotonic anchor starts from it.
    pub async fn snapshot_json(&self, reduced: bool) -> (i64, Arc<str>) {
        let snapshot = self.snapshot().await;
        let published = publish_snapshot(&snapshot);
        (
            published.revision,
            if reduced {
                published.view_state_json
            } else {
                published.state_json
            },
        )
    }

    /// Apply a mutation, bump revision, persist atomically. Returns snapshot.
    pub async fn update<F: FnOnce(&mut Value)>(&self, mutate: F) -> Value {
        self.update_if(|state| {
            mutate(state);
            true
        })
        .await
        .0
    }

    /// Like `update`, but the closure may decline (return false) after
    /// inspecting the locked state: no revision bump, no publish, no
    /// persist. For idempotent reports (repeated playback error) where
    /// a pre-check outside the lock would race a concurrent duplicate.
    pub async fn update_if<F: FnOnce(&mut Value) -> bool>(&self, mutate: F) -> (Value, bool) {
        let outcome = self.update_command_if("", None, mutate).await;
        (outcome.state, outcome.changed)
    }

    /// Applied revision for an already-applied command id, if any.
    /// Advisory peek for routes with expensive pre-validation
    /// (/api/video play resolves finder links over the network): a
    /// retry can ack as duplicate without redoing that work. The
    /// authoritative check stays inside `update_command_if` under
    /// the state lock, so a peek racing the original is harmless —
    /// it simply misses and the locked check decides.
    pub fn command_applied_revision(&self, scope: &str, command_id: &str) -> Option<i64> {
        let commands = self
            .commands
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        commands
            .get(&format!("{scope}:{command_id}"))
            .filter(|(_, at)| at.elapsed() < Duration::from_secs(600))
            .map(|(revision, _)| *revision)
    }

    /// `update_if` with command idempotency: a `command_id` already
    /// applied (retry after a timeout, double tap re-sent by the
    /// queue) returns the current state with `duplicate: true` and
    /// runs nothing — no second toggle/advance, no revision bump.
    /// The check and the record happen under the state write lock,
    /// so concurrent duplicates serialize instead of racing. A
    /// declined mutation (validation error) does NOT burn the id:
    /// the client may fix the request and reuse it.
    pub async fn update_command_if<F: FnOnce(&mut Value) -> bool>(
        &self,
        scope: &str,
        command_id: Option<&str>,
        mutate: F,
    ) -> CommandOutcome {
        // Registry keys are scoped per endpoint: the same id sent to
        // /api/timer and /api/action is two commands, not a duplicate
        // of the wrong one (the ack still echoes the client's id).
        let registry_key = command_id.map(|id| format!("{scope}:{id}"));
        let command_id = registry_key.as_deref();
        let (snapshot, changed, duplicate, applied_revision) = {
            let mut guard = self.state.write().await;
            if let Some(id) = command_id {
                let mut commands = self
                    .commands
                    .lock()
                    .unwrap_or_else(std::sync::PoisonError::into_inner);
                // TTL enforced on read too: an id reused after 10 min
                // (e.g. a fixed Stream Deck key) applies again instead
                // of being a duplicate forever until the next insert
                // happens to prune it.
                if commands
                    .get(id)
                    .is_some_and(|(_, at)| at.elapsed() >= Duration::from_secs(600))
                {
                    commands.remove(id);
                }
                if let Some((revision, _)) = commands.get(id) {
                    let applied = *revision;
                    return CommandOutcome {
                        state: guard.clone(),
                        changed: false,
                        duplicate: true,
                        applied_revision: applied,
                    };
                }
            }
            if !mutate(&mut guard) {
                let revision = guard["revision"].as_i64().unwrap_or(0);
                return CommandOutcome {
                    state: guard.clone(),
                    changed: false,
                    duplicate: false,
                    applied_revision: revision,
                };
            }
            // Rehearsal gate: nothing reaches the real overlay, whoever
            // wrote visible=true (action, timeline, video, auto-cover).
            if guard["operation"]["rehearsal"] == true {
                guard["overlay"]["visible"] = json!(false);
                guard["overlay"]["activeSpeakerIndices"] = json!([]);
            }
            let revision = guard.get("revision").and_then(Value::as_i64).unwrap_or(0) + 1;
            guard["revision"] = Value::from(revision);
            if let Some(id) = command_id {
                let mut commands = self
                    .commands
                    .lock()
                    .unwrap_or_else(std::sync::PoisonError::into_inner);
                // Bounded registry: 10 min is far beyond any retry
                // window; cap keeps a hostile/buggy client from
                // growing it without limit.
                let now = std::time::Instant::now();
                commands.retain(|_, (_, at)| now.duration_since(*at) < Duration::from_secs(600));
                if commands.len() >= 512 {
                    if let Some(oldest) = commands
                        .iter()
                        .min_by_key(|(_, (_, at))| *at)
                        .map(|(key, _)| key.clone())
                    {
                        commands.remove(&oldest);
                    }
                }
                commands.insert(id.to_string(), (revision, now));
            }
            (guard.clone(), true, false, revision)
        };
        self.publish(&snapshot, true);
        self.queue_persist(&snapshot).await;
        CommandOutcome {
            state: snapshot,
            changed,
            duplicate,
            applied_revision,
        }
    }

    /// Mutate without revision bump or persistence (video telemetry sync).
    /// Publishes only when the rendered telemetry actually moved.
    pub async fn update_quiet<F: FnOnce(&mut Value)>(&self, mutate: F) -> Value {
        let snapshot = {
            let mut guard = self.state.write().await;
            mutate(&mut guard);
            // Rehearsal gate: nothing reaches the real overlay, whoever
            // wrote visible=true (action, timeline, video, auto-cover).
            if guard["operation"]["rehearsal"] == true {
                guard["overlay"]["visible"] = json!(false);
                guard["overlay"]["activeSpeakerIndices"] = json!([]);
            }
            guard.clone()
        };
        self.publish(&snapshot, false);
        snapshot
    }

    /// Timer tick under the write lock (ENG-03/NET-02): no probe clone
    /// of the whole state four times a second. `Quiet` means only the
    /// displayed timer second moved — clients extrapolate from the
    /// `startedAt` anchor, so no revision bump, no SSE state event and
    /// no persist; the fields still update in memory for snapshots.
    pub async fn update_tick<F: FnOnce(&mut Value) -> TickOutcome>(&self, tick: F) {
        let snapshot = {
            let mut guard = self.state.write().await;
            let outcome = tick(&mut guard);
            match outcome {
                TickOutcome::None | TickOutcome::Quiet => return,
                TickOutcome::Video => {
                    let snapshot = guard.clone();
                    drop(guard);
                    self.publish(&snapshot, false);
                    return;
                }
                TickOutcome::Full => {}
            }
            if guard["operation"]["rehearsal"] == true {
                guard["overlay"]["visible"] = json!(false);
                guard["overlay"]["activeSpeakerIndices"] = json!([]);
            }
            let revision = guard.get("revision").and_then(Value::as_i64).unwrap_or(0) + 1;
            guard["revision"] = Value::from(revision);
            guard.clone()
        };
        self.publish(&snapshot, true);
        self.queue_persist(&snapshot).await;
    }

    /// Queue the newest snapshot for the background writer (ENG-02).
    /// Never blocks the request on disk; bursts coalesce to one write.
    async fn queue_persist(&self, snapshot: &Value) {
        if !self.loaded_ok {
            return;
        }
        let revision = snapshot["revision"].as_i64().unwrap_or(0);
        {
            let mut queue = self.persist.lock().await;
            let queued = queue
                .pending
                .as_ref()
                .map(|pending| pending["revision"].as_i64().unwrap_or(0));
            if revision < queue.persisted_revision || queued.is_some_and(|queued| revision < queued)
            {
                return;
            }
            queue.pending = Some(Arc::new(snapshot.clone()));
        }
        self.persist_notify.notify_waiters();
    }

    /// Persist the current in-memory state and wait until it is on
    /// disk (clean shutdown from the tray/supervisor, boot normalize).
    /// Bounded: a permanently failing disk must not hang shutdown —
    /// the failure is logged by the writer and state stays in memory.
    pub async fn flush(&self) {
        if !self.loaded_ok {
            return;
        }
        let snapshot = self.snapshot().await;
        let revision = snapshot["revision"].as_i64().unwrap_or(0);
        {
            let mut queue = self.persist.lock().await;
            if queue.persisted_revision >= revision && queue.pending.is_none() {
                return;
            }
            // Never overwrite a newer queued snapshot with this
            // (possibly older) one; the newer write also satisfies
            // this flush (persisted_revision ends >= revision).
            let queued = queue
                .pending
                .as_ref()
                .map(|pending| pending["revision"].as_i64().unwrap_or(0));
            if queued.is_none_or(|queued| queued <= revision) {
                queue.pending = Some(Arc::new(snapshot));
            }
            queue.flush_requested = true;
        }
        self.persist_notify.notify_waiters();
        let deadline = tokio::time::Instant::now() + Duration::from_secs(10);
        loop {
            // Register the waiter BEFORE checking (notify_waiters
            // stores no permit; checking first can miss the wakeup).
            let notified = self.persist_notify.notified();
            tokio::pin!(notified);
            notified.as_mut().enable();
            {
                let queue = self.persist.lock().await;
                if queue.persisted_revision >= revision {
                    return;
                }
            }
            if tokio::time::Instant::now() >= deadline {
                eprintln!(
                    "flush do estado não confirmou em 10 s (revisão {revision}); \
                     seguindo mesmo assim"
                );
                return;
            }
            let _ = tokio::time::timeout(Duration::from_millis(100), notified).await;
        }
    }
}

/// Background writer: debounce, write the newest queued snapshot,
/// retry failures with backoff. The previous `state.json` becomes
/// `state.json.bak` before each rename, so a corrupt/torn main file
/// always has the last good write beside it (load falls back to it).
async fn persist_writer(path: PathBuf, queue: Arc<Mutex<PersistQueue>>, notify: Arc<Notify>) {
    loop {
        // Wait for work. Register the waiter BEFORE checking the
        // queue: notify_waiters() stores no permit, so a producer
        // notifying between the check and notified() would be lost
        // and the snapshot would sit unwritten until the next one.
        // (notify_one is not an option: flush() waiters share this
        // Notify and could steal the writer's wakeup.)
        loop {
            let notified = notify.notified();
            tokio::pin!(notified);
            notified.as_mut().enable();
            if queue.lock().await.pending.is_some() {
                break;
            }
            notified.await;
        }
        // Coalesce bursts, unless a flush is waiting.
        if !queue.lock().await.flush_requested {
            tokio::time::sleep(PERSIST_DEBOUNCE).await;
        }
        let snapshot = {
            let mut queue = queue.lock().await;
            queue.flush_requested = false;
            queue.pending.take()
        };
        let Some(snapshot) = snapshot else { continue };
        let revision = snapshot["revision"].as_i64().unwrap_or(0);
        match write_state_file(&path, &snapshot).await {
            Ok(()) => {
                let mut queue = queue.lock().await;
                if revision > queue.persisted_revision {
                    queue.persisted_revision = revision;
                }
                drop(queue);
                notify.notify_waiters();
            }
            Err(error) => {
                // RES-06: never swallow — log where the operator (and
                // diagnostics) can see it, keep the snapshot queued
                // (unless a newer one already replaced it) and retry.
                if let Some(root) = path.parent().and_then(|dir| dir.parent()) {
                    crate::log_line(
                        root,
                        &format!(
                            "falha ao gravar o estado (revisão {revision}): {error}; \
                             estado mantido em memória, nova tentativa em {} s",
                            PERSIST_RETRY.as_secs()
                        ),
                    );
                } else {
                    eprintln!("falha ao gravar o estado (revisão {revision}): {error}");
                }
                {
                    let mut queue = queue.lock().await;
                    if queue.pending.is_none() {
                        queue.pending = Some(snapshot);
                    }
                }
                notify.notify_waiters();
                tokio::time::sleep(PERSIST_RETRY).await;
            }
        }
    }
}

async fn write_state_file(path: &std::path::Path, snapshot: &Value) -> std::io::Result<()> {
    use tokio::io::AsyncWriteExt;
    let text = serde_json::to_string_pretty(snapshot)
        .map_err(|error| std::io::Error::new(std::io::ErrorKind::InvalidData, error))?;
    if let Some(dir) = path.parent() {
        tokio::fs::create_dir_all(dir).await?;
    }
    let tmp = path.with_extension(format!("json.{}.tmp", std::process::id()));
    let written = async {
        let mut file = tokio::fs::File::create(&tmp).await?;
        file.write_all(text.as_bytes()).await?;
        // tokio::fs::File writes are buffered fire-and-forget: write_all
        // returns once the bytes are queued, and a failure (ENOSPC on a
        // full disk) only surfaces on the next poll_write/flush.
        // sync_all does NOT surface it — without this flush a short
        // write was renamed over state.json, truncating it silently
        // with no log and no retry (fault-injection, disco-cheio).
        file.flush().await?;
        // fsync before rename: a power cut must not leave a renamed
        // but empty/torn state.json behind.
        file.sync_all().await
    }
    .await;
    if let Err(error) = written {
        // Free the partial tmp: on a full disk it is exactly the space
        // the retry (and the log line) needs.
        let _ = tokio::fs::remove_file(&tmp).await;
        return Err(error);
    }
    // Belt and braces: never rename a short tmp over the good state.
    match tokio::fs::metadata(&tmp).await {
        Ok(meta) if meta.len() == text.len() as u64 => {}
        Ok(meta) => {
            let _ = tokio::fs::remove_file(&tmp).await;
            return Err(std::io::Error::new(
                std::io::ErrorKind::WriteZero,
                format!(
                    "gravação curta do estado: {} de {} bytes",
                    meta.len(),
                    text.len()
                ),
            ));
        }
        Err(error) => return Err(error),
    }
    // Keep the last good write as .bak (best effort: if the copy fails
    // the rename below is still the safer outcome).
    if tokio::fs::metadata(path).await.is_ok() {
        let _ = tokio::fs::copy(path, path.with_extension("json.bak")).await;
    }
    tokio::fs::rename(&tmp, path).await?;
    // fsync the directory so the rename itself survives a power cut.
    #[cfg(unix)]
    if let Some(dir) = path.parent() {
        if let Ok(dir_file) = std::fs::File::open(dir) {
            let _ = dir_file.sync_all();
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_state_is_complete() {
        let state = default_state();
        assert_eq!(state["revision"], 0);
        assert_eq!(state["overlay"]["mode"], "cover");
        assert_eq!(state["overlay"]["speakers"].as_array().unwrap().len(), 4);
        assert_eq!(state["timer"]["autoCover"], true);
        assert_eq!(state["settings"]["qrPanelEnabled"], true);
        assert_eq!(
            state["settings"]["autostartEnabled"], false,
            "autostart é opt-in"
        );
        assert_eq!(state["startup"]["status"], "idle");
    }

    #[test]
    fn seed_missing_heals_empty_and_keeps_saved_values() {
        let mut state = json!({"revision": 7, "overlay": null,
            "settings": {"panelTheme": "light"}});
        seed_missing(&mut state, &default_state());
        assert_eq!(state["revision"], 7);
        assert_eq!(state["overlay"]["mode"], "cover");
        assert_eq!(state["settings"]["panelTheme"], "light");
        assert_eq!(state["settings"]["meetingMode"], "auto");
        assert!(state["meeting"].is_null());
    }

    #[test]
    fn font_scale_presets_shift_once_on_v10_migration() {
        let facts = |version, panel, overlay| LoadedFacts {
            version,
            legacy_cover_source: None,
            cover_midweek_missing: false,
            cover_weekend_missing: false,
            speaker_slot_count_missing: false,
            panel_scale_present: panel,
            overlay_scale_present: overlay,
        };
        // Salvo em v9: desloca um degrau, tamanho absoluto preservado.
        for (saved, expected) in [
            ("xsmall", "xsmall"),
            ("small", "xsmall"),
            ("normal", "small"),
            ("large", "normal"),
            ("xlarge", "large"),
        ] {
            let mut state = json!({"version": 9, "settings": {
                "panelScale": saved, "overlayScale": saved}});
            seed_missing(&mut state, &default_state());
            normalize_state(
                &mut state,
                std::path::Path::new("/nonexistent"),
                &facts(9, true, true),
            );
            assert_eq!(state["settings"]["panelScale"], expected, "{saved}");
            assert_eq!(state["settings"]["overlayScale"], expected, "{saved}");
            assert_eq!(state["version"], 10);
        }
        // Campo ausente: novo padrão, sem mapear o seed.
        let mut state = json!({"version": 9, "settings": {}});
        seed_missing(&mut state, &default_state());
        normalize_state(
            &mut state,
            std::path::Path::new("/nonexistent"),
            &facts(9, false, false),
        );
        assert_eq!(state["settings"]["panelScale"], "normal");
        assert_eq!(state["settings"]["overlayScale"], "normal");
        // Já em v10: nunca desloca de novo.
        let mut state = json!({"version": 10, "settings": {
            "panelScale": "normal", "overlayScale": "large"}});
        seed_missing(&mut state, &default_state());
        normalize_state(
            &mut state,
            std::path::Path::new("/nonexistent"),
            &facts(10, true, true),
        );
        assert_eq!(state["settings"]["panelScale"], "normal");
        assert_eq!(state["settings"]["overlayScale"], "large");
    }

    #[test]
    fn seeded_1080p_migrates_once_chosen_1080p_sticks() {
        let facts = LoadedFacts {
            version: 9,
            legacy_cover_source: None,
            cover_midweek_missing: false,
            cover_weekend_missing: false,
            speaker_slot_count_missing: false,
            panel_scale_present: false,
            overlay_scale_present: false,
        };
        // PS1-seeded 1080p, never chosen: becomes the 720p that was
        // really downloaded, exactly once.
        let mut state = json!({"settings": {"videoQuality": "1080p"}});
        seed_missing(&mut state, &default_state());
        normalize_state(&mut state, std::path::Path::new("/nonexistent"), &facts);
        assert_eq!(state["settings"]["videoQuality"], "720p");
        assert_eq!(state["settings"]["videoQualityChosen"], true);
        // Explicitly chosen 1080p is respected.
        let mut state = json!({"settings": {
            "videoQuality": "1080p", "videoQualityChosen": true}});
        seed_missing(&mut state, &default_state());
        normalize_state(&mut state, std::path::Path::new("/nonexistent"), &facts);
        assert_eq!(state["settings"]["videoQuality"], "1080p");
    }

    #[test]
    fn seed_and_normalize_heal_divergent_branch_types() {
        let mut state = json!({
            "version": 8, "revision": 5, "meeting": "bogus",
            "overlay": "bogus", "timer": [1, 2], "settings": 42,
            "operation": "bogus", "activity": [], "mediaItems": "bogus",
            "notifications": "bogus", "sourceDiagnostics": {},
        });
        seed_missing(&mut state, &default_state());
        assert!(state["meeting"].is_null());
        assert_eq!(state["overlay"]["mode"], "cover");
        assert_eq!(state["timer"]["status"], "idle");
        assert_eq!(state["settings"]["sourceLanguage"], "pt");
        assert!(state["operation"]["timeline"].is_object());
        assert!(state["activity"].is_object());
        assert!(state["mediaItems"].is_array());
        // Nested divergent branches and array entries heal too.
        let mut state = json!({
            "version": 8, "meeting": {"program": []},
            "overlay": {"resource": "bogus", "video": 7,
                        "speakers": ["bogus", 42, null, {"name": "Ana"}]},
            "settings": {"sectionHeight": "bogus", "sourceOptions": [],
                         "shortcuts": ["bogus"]},
        });
        seed_missing(&mut state, &default_state());
        normalize_state(
            &mut state,
            std::path::Path::new("/nonexistent"),
            &LoadedFacts {
                version: 8,
                legacy_cover_source: None,
                cover_midweek_missing: false,
                cover_weekend_missing: false,
                speaker_slot_count_missing: false,
                panel_scale_present: false,
                overlay_scale_present: false,
            },
        );
        assert!(state["overlay"]["resource"].is_object());
        assert_eq!(state["overlay"]["video"]["url"], "");
        let speakers = state["overlay"]["speakers"].as_array().unwrap();
        assert_eq!(speakers.len(), 4);
        assert!(speakers.iter().all(|speaker| speaker.is_object()));
        assert_eq!(speakers[3]["name"], "Ana");
        assert!(state["settings"]["sectionHeight"].is_object());
        assert!(state["settings"]["sourceOptions"].is_object());
        // Non-object root never panics normalize.
        let mut state = json!("bogus");
        normalize_state(
            &mut state,
            std::path::Path::new("/nonexistent"),
            &LoadedFacts {
                version: 0,
                legacy_cover_source: None,
                cover_midweek_missing: true,
                cover_weekend_missing: true,
                speaker_slot_count_missing: false,
                panel_scale_present: false,
                overlay_scale_present: false,
            },
        );
        assert_eq!(state["overlay"]["mode"], "cover");
    }

    #[test]
    fn normalize_clamps_migrates_and_clears_session() {
        let mut state = json!({
            "version": 6, "revision": 3,
            "notifications": [{"id": "x"}],
            "meeting": {"program": [{"id": "part-1"}],
                "publication": {"coverPath": "", "editorialColor": "#123456"}},
            "overlay": {"visible": true, "mode": "video",
                "selectedPartId": "gone", "activePartId": "gone",
                "speakers": [{"name": "A"}], "activeSpeakerIndex": 9,
                "activeSpeakerIndices": [1], "studyMaterialIndex": -2,
                "performanceMode": "balanced",
                "video": {"url": "v.mp4", "playing": true, "volume": 40}},
            "timer": {"displayMode": "bogus", "status": "bogus"},
            "settings": {"coverSource": "banner", "gridColumns": 99,
                "cacheWeeks": 0, "panelTheme": "sepia",
                "sectionLayout": {"media": "6"}, "sectionOrder": ["media"],
                "speakerPositions": ["up"], "speakerSlotCount": 3,
                "timelinePacingToleranceSeconds": 999,
                "timelinePacingWarningSeconds": 1,
                "shortcuts": [{"action": "cover", "key": "X"}, {"key": "Y"}]},
            "activity": {"onlineStatus": "unknown"},
            "mediaDownload": {"status": "running"},
            "sourceDiagnostics": [{"at": "2020-01-01T00:00:00+00:00"}],
            "operation": {"timeline": {"phase": "running",
                "elapsedSeconds": -5, "schedule": null,
                "lastTransitionAt": "2020-01-01T00:00:00+00:00"}}
        });
        seed_missing(&mut state, &default_state());
        normalize_state(
            &mut state,
            std::path::Path::new("/nonexistent"),
            &LoadedFacts {
                version: 6,
                legacy_cover_source: Some("banner".into()),
                cover_midweek_missing: true,
                cover_weekend_missing: true,
                speaker_slot_count_missing: false,
                panel_scale_present: false,
                overlay_scale_present: false,
            },
        );
        assert_eq!(state["version"], 10);
        assert_eq!(state["notifications"].as_array().unwrap().len(), 0);
        assert_eq!(state["overlay"]["visible"], false);
        assert_eq!(state["overlay"]["mode"], "cover");
        assert_eq!(state["overlay"]["selectedPartId"], "part-1");
        assert_eq!(state["overlay"]["activePartId"], "part-1");
        assert_eq!(state["overlay"]["speakers"].as_array().unwrap().len(), 4);
        assert_eq!(state["overlay"]["activeSpeakerIndex"], 0);
        assert_eq!(
            state["overlay"]["activeSpeakerIndices"]
                .as_array()
                .unwrap()
                .len(),
            0
        );
        assert_eq!(state["overlay"]["studyMaterialIndex"], 0);
        assert_eq!(state["overlay"]["performanceMode"], "full");
        assert_eq!(state["overlay"]["video"]["url"], "");
        assert_eq!(state["overlay"]["video"]["volume"], 100);
        assert_eq!(state["timer"]["displayMode"], "timer");
        assert_eq!(state["timer"]["status"], "idle");
        assert_eq!(state["settings"]["coverSourceMidweek"], "banner");
        assert_eq!(state["settings"]["coverSourceWeekend"], "banner");
        assert_eq!(state["settings"]["gridColumns"], 6);
        assert_eq!(state["settings"]["cacheWeeks"], 1);
        assert_eq!(state["settings"]["panelTheme"], "dark");
        // Loaded v6: layout restarts balanced, order gains resource.
        assert_eq!(state["settings"]["sectionLayout"]["media"], "1");
        assert!(state["settings"]["sectionOrder"]
            .as_array()
            .unwrap()
            .iter()
            .any(|id| id == "resource"));
        assert_eq!(state["settings"]["speakerPositions"][0], "center");
        assert_eq!(state["settings"]["speakerSlotCount"], 4);
        assert_eq!(state["settings"]["timelinePacingToleranceSeconds"], 300);
        assert_eq!(state["settings"]["timelinePacingWarningSeconds"], 300);
        let shortcuts = state["settings"]["shortcuts"].as_array().unwrap();
        assert!(shortcuts.iter().all(|item| item["action"].is_string()));
        assert_eq!(shortcuts[0]["key"], "X");
        assert_eq!(shortcuts.len(), 1, "deleted shortcuts stay deleted");
        assert_eq!(state["activity"]["onlineStatus"], "cached");
        assert_eq!(state["meeting"]["publication"]["theme"]["line"], "#123456");
        assert_eq!(state["mediaDownload"]["status"], "idle");
        assert_eq!(state["sourceDiagnostics"].as_array().unwrap().len(), 0);
        // Stale timeline session reset, schedule rebuilt from the meeting.
        assert_eq!(state["operation"]["timeline"]["phase"], "idle");
        assert_eq!(state["operation"]["timeline"]["elapsedSeconds"], 0);
    }

    #[test]
    fn view_projection_keeps_remote_fields_and_drops_the_rest() {
        let mut state = default_state();
        state["revision"] = json!(42);
        state["activeProfileId"] = json!("p1");
        state["profiles"] = json!([
            {"id": "p1", "name": "Central", "color": "#2a6b77",
             "congregation": {"guid": "guid-secreto", "id": 123, "name": "Central"},
             "circuitSection": "CE-021", "circuitGroup": "A",
             "circuitVisitWeek": "2026-W52", "conventionDate": "2027-01-01",
             "assemblyDate": "2027-02-01", "memorialDate": "2027-03-01",
             "meetingTimes": {"midweekDay": 3, "midweekTime": "19:30"},
             "weekendOpeningSongs": {"2026-52": 49}},
            {"id": "p2", "name": "Outra Congregação", "color": "#942924",
             "congregation": {"guid": "guid-outra", "id": 456, "name": "Outra"}},
        ]);
        state["settings"]["obsHost"] = json!("192.168.0.99");
        state["settings"]["obsSceneCover"] = json!("Cena Capa");
        state["settings"]["congregation"] =
            json!({"guid": "guid-secreto", "id": 123, "name": "Central"});
        state["settings"]["qrCustomItems"] = json!([{"label": "Pix", "url": "https://x"}]);
        state["mediaItems"] = json!([{"id": "up1", "url": "/cache/upload-secreto.mp4"}]);
        state["sourceDiagnostics"] = json!([{"at": "2026-12-15", "error": "falha interna"}]);
        state["activity"]["lastOperatorAction"] = json!("cover");
        state["notifications"] = json!([{"id": "n1", "text": "aviso"}]);
        state["lastError"] = json!("erro interno");
        state["mediaDownload"] = json!({"status": "running", "title": "video.mp4"});
        state["operation"]["rehearsal"] = json!(true);
        state["operation"]["timeline"]["schedule"] = json!([{"id": "t1"}]);
        state["overlay"]["visible"] = json!(true);
        state["overlay"]["mode"] = json!("part");
        state["overlay"]["selectedPartId"] = json!("part-1");
        state["overlay"]["activePartId"] = json!("part-1");
        state["overlay"]["speakers"][0] =
            json!({"name": "Ana", "description": "Parte 1", "showDescription": true});
        state["overlay"]["activeSpeakerIndices"] = json!([0]);
        state["overlay"]["resource"] = json!({"label": "QR", "url": "https://example.invalid/qr"});
        state["overlay"]["video"] = json!({"url": "/cache/song.mp4",
            "poster": "/cache/poster.jpg", "title": "Cântico 49",
            "description": "descricao", "playing": true, "volume": 80,
            "sourceId": "song:0:49", "sessionId": "sess-1", "currentTime": 12,
            "duration": 217, "status": "playing", "desiredPlaying": true,
            "telemetryAt": 123456, "seekRevision": 3});
        state["timer"]["status"] = json!("running");
        state["timer"]["startedAt"] = json!("2026-12-15T19:30:00-03:00");
        state["meeting"] = json!({
            "type": "weekend", "year": 2026, "week": 52, "language": "pt",
            "dateRange": "19 a 20 dezembro 2026",
            "sourceUrl": "https://wol.example.invalid/fonte",
            "bibleReading": "texto do ano",
            "publication": {"label": "A Sentinela", "title": "A Sentinela",
                "coverPath": "/cache/capa.jpg", "editorialColor": "#123456",
                "sourceUrl": "https://wol.example.invalid/pub"},
            "program": [{"id": "part-1", "title": "Discurso", "duration": "30 min",
                "section": "Discurso público", "detail": "tema",
                "imagePath": "/cache/parte.jpg",
                "study": {"sourceUrl": "https://wol.example.invalid/estudo",
                    "images": [{"path": "/cache/estudo.jpg"}]},
                "resourceUrl": "https://wol.example.invalid/recurso"}],
            "openingSong": {"number": 49, "title": "Cântico 49", "occurrence": 0,
                "url": "/cache/song.mp4", "sourceUrl": "https://wol.example.invalid/cantico"},
            "songs": [{"number": 100, "title": "Cântico 100", "occurrence": 1,
                "url": "/cache/song100.mp4"}],
            "watchtower": {"docId": 2026602, "coverPath": "/cache/capa.jpg",
                "mediaCandidates": [{"url": "https://cdn.example.invalid/v.mp4"}],
                "songs": [{"number": 101, "title": "Cântico 101", "occurrence": 2,
                    "url": "/cache/song101.mp4"}]},
            "mediaLibrary": [{"id": "m1", "sourceId": "s1", "role": "video",
                "title": "Vídeo", "partTitle": "Parte 1", "url": "/cache/v.mp4",
                "poster": "/cache/v.jpg", "duration": 60,
                "canonicalUrl": "https://cdn.example.invalid/v.mp4",
                "warning": "Arquivo oficial ausente no cache."}],
        });
        // A field added to the state tomorrow must not leak by default.
        state["futureSecret"] = json!("nao-vaza");

        let view = view_projection(&state);
        let text = serde_json::to_string(&view).unwrap();
        for leaked in [
            "settings",
            "obsHost",
            "192.168.0.99",
            "Cena Capa",
            "guid-secreto",
            "guid-outra",
            "Outra Congregação",
            "CE-021",
            "circuitVisitWeek",
            "conventionDate",
            "meetingTimes",
            "weekendOpeningSongs",
            "qrCustomItems",
            "mediaItems",
            "upload-secreto",
            "sourceDiagnostics",
            "falha interna",
            "activity",
            "notifications",
            "lastError",
            "erro interno",
            "mediaDownload",
            "timeline",
            "schedule",
            "example.invalid",
            "coverPath",
            "imagePath",
            "study",
            "mediaCandidates",
            "canonicalUrl",
            "warning",
            "futureSecret",
            "nao-vaza",
            "poster.jpg",
            "descricao",
            "volume",
            "startup",
            "sourceUrl",
            "bibleReading",
            "docId",
        ] {
            assert!(!text.contains(leaked), "view vazou {leaked}: {text}");
        }
        // Everything remote.html renders is still there.
        assert_eq!(view["revision"], 42);
        assert_eq!(view["activeProfileId"], "p1");
        assert_eq!(view["profiles"].as_array().unwrap().len(), 1);
        assert_eq!(view["profiles"][0]["name"], "Central");
        assert_eq!(view["profiles"][0]["color"], "#2a6b77");
        assert_eq!(view["profiles"][0]["congregation"]["name"], "Central");
        assert_eq!(view["operation"]["rehearsal"], true);
        assert_eq!(view["meeting"]["dateRange"], "19 a 20 dezembro 2026");
        assert_eq!(view["meeting"]["publication"]["title"], "A Sentinela");
        assert_eq!(view["meeting"]["program"][0]["title"], "Discurso");
        assert_eq!(view["meeting"]["program"][0]["detail"], "tema");
        assert_eq!(view["meeting"]["openingSong"]["number"], 49);
        assert_eq!(view["meeting"]["songs"][0]["url"], "/cache/song100.mp4");
        assert_eq!(view["meeting"]["watchtower"]["songs"][0]["number"], 101);
        assert_eq!(view["meeting"]["mediaLibrary"][0]["title"], "Vídeo");
        assert_eq!(view["meeting"]["mediaLibrary"][0]["url"], "/cache/v.mp4");
        assert_eq!(view["overlay"]["visible"], true);
        assert_eq!(view["overlay"]["selectedPartId"], "part-1");
        assert_eq!(view["overlay"]["speakers"][0]["name"], "Ana");
        assert_eq!(view["overlay"]["speakers"][0]["showDescription"], true);
        assert_eq!(view["meeting"]["year"], 2026);
        assert_eq!(view["meeting"]["week"], 52);
        assert_eq!(view["meeting"]["type"], "weekend");
        assert_eq!(view["overlay"]["activeSpeakerIndices"], json!([0]));
        assert_eq!(view["overlay"]["video"]["title"], "Cântico 49");
        // Âncora completa p/ o miniplayer só-ver sincronizar (bloco 22).
        assert_eq!(view["overlay"]["video"]["currentTime"], 12);
        assert_eq!(view["overlay"]["video"]["duration"], 217);
        assert_eq!(view["overlay"]["video"]["status"], "playing");
        assert_eq!(view["overlay"]["video"]["desiredPlaying"], true);
        assert_eq!(view["overlay"]["video"]["sessionId"], "sess-1");
        assert_eq!(view["timer"]["status"], "running");
        assert_eq!(view["timer"]["startedAt"], "2026-12-15T19:30:00-03:00");

        // The published pair: full snapshot untouched (operate/loopback),
        // reduced one serialized alongside for view SSE clients.
        let published = publish_snapshot(&state);
        assert!(published.state_json.contains("obsHost"));
        assert!(published.state_json.contains("guid-secreto"));
        assert!(!published.view_state_json.contains("obsHost"));
        assert!(published.view_state_json.contains("Discurso"));
        assert!(published.video_json.contains("poster.jpg"));
        assert!(!published.view_video_json.contains("poster"));
        assert!(published.view_video_json.contains("Cântico 49"));
        assert!(published.view_video_json.contains("\"currentTime\":12"));
        assert!(published.view_video_json.contains("\"status\":\"playing\""));

        // No meeting / no profile yet: shape remote.html expects.
        let empty = view_projection(&default_state());
        assert!(empty["meeting"].is_null());
        assert_eq!(empty["profiles"].as_array().unwrap().len(), 0);
        assert_eq!(empty["operation"]["rehearsal"], false);
        assert_eq!(empty["overlay"]["speakers"].as_array().unwrap().len(), 4);
        assert_eq!(empty["timer"]["status"], "idle");
    }

    #[tokio::test]
    async fn publish_coalesces_quiet_telemetry() {
        let dir = std::env::temp_dir().join(format!("mp-store-test-{}", std::process::id()));
        let _ = tokio::fs::remove_dir_all(&dir).await;
        let store = Store::load(&dir).await;
        assert!(dir.join("storage/state.json").exists(), "seed persisted");
        let mut rx = store.subscribe();
        rx.mark_unchanged();
        store
            .update_quiet(|s| s["overlay"]["video"]["currentTime"] = json!(0.4))
            .await;
        assert!(
            !rx.has_changed().unwrap(),
            "sub-second telemetry not published"
        );
        store
            .update_quiet(|s| {
                s["overlay"]["video"]["url"] = json!("v.mp4");
                s["overlay"]["video"]["currentTime"] = json!(3.2);
            })
            .await;
        assert!(rx.has_changed().unwrap());
        assert!(rx.borrow_and_update().video_json.contains("v.mp4"));
        store
            .update(|s| s["overlay"]["mode"] = json!("timer"))
            .await;
        assert_eq!(rx.borrow_and_update().revision, 1);
        let _ = tokio::fs::remove_dir_all(&dir).await;
    }

    #[tokio::test]
    async fn write_behind_flush_lands_and_keeps_bak() {
        let dir = std::env::temp_dir().join(format!("mp-store-persist-{}", std::process::id()));
        let _ = tokio::fs::remove_dir_all(&dir).await;
        let store = Store::load(&dir).await;
        // Burst of mutations coalesces; flush waits for the newest.
        for index in 0..5 {
            store
                .update(|s| s["overlay"]["mode"] = json!(format!("mode-{index}")))
                .await;
        }
        store.flush().await;
        let on_disk: Value = serde_json::from_str(
            &tokio::fs::read_to_string(dir.join("storage/state.json"))
                .await
                .unwrap(),
        )
        .unwrap();
        assert_eq!(on_disk["overlay"]["mode"], "mode-4");
        assert_eq!(on_disk["revision"], 5);
        // The previous good write is beside it as .bak.
        let bak: Value = serde_json::from_str(
            &tokio::fs::read_to_string(dir.join("storage/state.json.bak"))
                .await
                .unwrap(),
        )
        .unwrap();
        assert!(bak["revision"].as_i64().unwrap() < 5);
        let _ = tokio::fs::remove_dir_all(&dir).await;
    }

    #[tokio::test]
    async fn corrupt_state_falls_back_to_bak() {
        let dir = std::env::temp_dir().join(format!("mp-store-corrupt-{}", std::process::id()));
        let _ = tokio::fs::remove_dir_all(&dir).await;
        tokio::fs::create_dir_all(dir.join("storage"))
            .await
            .unwrap();
        tokio::fs::write(dir.join("storage/state.json"), "{quebrado")
            .await
            .unwrap();
        let mut bak_state = default_state();
        bak_state["overlay"]["mode"] = json!("timer");
        bak_state["revision"] = json!(42);
        tokio::fs::write(
            dir.join("storage/state.json.bak"),
            serde_json::to_string(&bak_state).unwrap(),
        )
        .await
        .unwrap();
        let store = Store::load(&dir).await;
        let snapshot = store.snapshot().await;
        assert_eq!(snapshot["overlay"]["mode"], "timer", "veio do .bak");
        assert!(
            dir.join("storage/state.json.corrupt").exists(),
            "corrompido em quarentena"
        );
        // Recovered state persists again (loaded_ok via .bak).
        store.flush().await;
        let on_disk: Value = serde_json::from_str(
            &tokio::fs::read_to_string(dir.join("storage/state.json"))
                .await
                .unwrap(),
        )
        .unwrap();
        assert_eq!(on_disk["overlay"]["mode"], "timer");
        let _ = tokio::fs::remove_dir_all(&dir).await;
    }
    #[tokio::test]
    async fn command_id_applies_once_and_ack_confirms_revision() {
        let dir = std::env::temp_dir().join(format!("mp-store-ack-{}", std::process::id()));
        let _ = tokio::fs::remove_dir_all(&dir).await;
        let store = Store::load(&dir).await;
        let toggle = |state: &mut Value| {
            let on = state["overlay"]["visible"] == true;
            state["overlay"]["visible"] = json!(!on);
            true
        };
        let first = store
            .update_command_if("test", Some("cmd-test-1"), toggle)
            .await;
        assert!(first.changed && !first.duplicate);
        assert_eq!(first.state["overlay"]["visible"], true);
        // Retry with the same id: nothing runs, no revision bump.
        let retry = store
            .update_command_if("test", Some("cmd-test-1"), toggle)
            .await;
        assert!(retry.duplicate && !retry.changed);
        assert_eq!(retry.applied_revision, first.applied_revision);
        assert_eq!(retry.state["overlay"]["visible"], true, "toggle não volta");
        assert_eq!(retry.state["revision"], first.state["revision"]);
        // A declined command does not burn its id.
        let declined = store
            .update_command_if("test", Some("cmd-test-2"), |_| false)
            .await;
        assert!(!declined.changed && !declined.duplicate);
        let applied = store
            .update_command_if("test", Some("cmd-test-2"), toggle)
            .await;
        assert!(applied.changed && !applied.duplicate);
        // Ack shapes: full keeps the frozen {ok,state}; compact swaps
        // state for the small applied projection, same revision.
        let full = ack_body(
            &applied.state,
            Some("cmd-test-2"),
            false,
            applied.applied_revision,
            false,
        );
        assert_eq!(full["ok"], true);
        assert_eq!(full["revision"], applied.applied_revision);
        assert_eq!(full["commandId"], "cmd-test-2");
        assert!(full["state"].is_object());
        let compact = ack_body(
            &applied.state,
            Some("cmd-test-2"),
            false,
            applied.applied_revision,
            true,
        );
        assert!(compact.get("state").is_none());
        assert_eq!(compact["applied"]["revision"], applied.applied_revision);
        assert_eq!(compact["applied"]["overlay"]["visible"], false);
        assert!(
            serde_json::to_string(&compact).unwrap().len()
                < serde_json::to_string(&full).unwrap().len()
        );
        // Duplicate ack: body revision = current state revision,
        // appliedRevision = the revision the command produced.
        let dup = store
            .update_command_if("test", Some("cmd-test-1"), toggle)
            .await;
        assert!(dup.duplicate);
        let dup_ack = ack_body(
            &dup.state,
            Some("cmd-test-1"),
            true,
            dup.applied_revision,
            true,
        );
        assert_eq!(dup_ack["revision"], dup.state["revision"]);
        assert_eq!(dup_ack["appliedRevision"], first.applied_revision);
        assert_eq!(dup_ack["applied"]["revision"], dup.state["revision"]);
        // Same id under another scope is a different command.
        let other = store
            .update_command_if("other", Some("cmd-test-1"), toggle)
            .await;
        assert!(other.changed && !other.duplicate);
        // Invalid ids are "no id", never an error.
        assert_eq!(command_id(&json!({"commandId": "x"})), None);
        assert_eq!(command_id(&json!({"commandId": "bad id!"})), None);
        assert_eq!(
            command_id(&json!({"commandId": "panel-abc123"})).as_deref(),
            Some("panel-abc123")
        );
        let _ = tokio::fs::remove_dir_all(&dir).await;
    }
}
