//! Phase 2 operation routes: timer, notification, speaker, video/state.
//! Semantics mirror the PowerShell handlers (see docs/API-INVENTORY.md).

use crate::AppState;
use axum::{body::Bytes, extract::State, http::StatusCode, response::IntoResponse, Json};
use serde_json::{json, Value};
use std::sync::Arc;

fn ack(
    outcome: &crate::store::CommandOutcome,
    command_id: Option<&str>,
    body: &Value,
) -> axum::response::Response {
    use axum::response::IntoResponse as _;
    Json(crate::store::ack_body(
        &outcome.state,
        command_id,
        outcome.duplicate,
        outcome.applied_revision,
        crate::store::compact_ack(body),
    ))
    .into_response()
}

fn error(message: &str) -> impl IntoResponse {
    (
        StatusCode::BAD_REQUEST,
        Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})),
    )
}

fn now_iso() -> String {
    crate::clock::now_iso_frac()
}

fn guid() -> String {
    crate::ids::guid()
}

fn timer_reset(timer: &mut Value) {
    let duration = timer["durationSeconds"].as_i64().unwrap_or(300);
    timer["status"] = json!("idle");
    timer["remainingSeconds"] = json!(duration);
    timer["elapsedSeconds"] = json!(0);
    timer["elapsedMillis"] = json!(0);
    timer["startedAt"] = json!("");
    timer["zeroAt"] = json!("");
}

fn timer_elapsed_ms(timer: &Value, now: &jiff::ZonedDateTime) -> Option<i64> {
    let started = crate::clock::parse_iso(timer["startedAt"].as_str().unwrap_or(""))?;
    Some(
        now.timestamp()
            .duration_since(started.timestamp())
            .as_millis() as i64,
    )
}

/// Retroactive startedAt: resume keeps elapsed/remaining.
pub(crate) fn timer_start(timer: &mut Value, mode: &str, now: &jiff::ZonedDateTime) {
    // Already running: keep the anchor (re-anchoring from the integer
    // display value would drop the sub-second fraction).
    if timer["status"] == "running" && timer_elapsed_ms(timer, now).is_some() {
        timer["zeroAt"] = json!("");
        return;
    }
    // A countdown that already hit zero (waiting, or paused/idle with
    // remaining <= 0) restarts from the full duration: the stale
    // elapsedMillis of the finished run must not win over the reset
    // (it re-anchored in the past and the timer was born expired).
    if mode == "timer"
        && (timer["status"] == "waiting" || timer["remainingSeconds"].as_i64().unwrap_or(0) <= 0)
    {
        timer["remainingSeconds"] = timer["durationSeconds"].clone();
        timer["elapsedSeconds"] = json!(0);
        timer["elapsedMillis"] = json!(0);
    }
    // Resume from the precise paused count when present (elapsedMillis,
    // additive field); legacy state falls back to the integer seconds.
    // Countdown elapsed may be negative (+1 min added before 1 min had
    // elapsed): the anchor sits in the future and remaining exceeds the
    // duration until it catches up. Clamping it lost part of the adjust.
    let already_ms = match timer["elapsedMillis"].as_i64() {
        Some(ms) => ms,
        None => {
            (if mode == "stopwatch" {
                timer["elapsedSeconds"].as_i64().unwrap_or(0)
            } else {
                timer["durationSeconds"].as_i64().unwrap_or(0)
                    - timer["remainingSeconds"].as_i64().unwrap_or(0)
            }) * 1000
        }
    };
    let already_ms = if mode == "stopwatch" {
        already_ms.max(0)
    } else {
        already_ms
    };
    timer["startedAt"] = json!(crate::clock::iso_frac(
        &(now - jiff::SignedDuration::from_millis(already_ms))
    ));
    timer["elapsedMillis"] = json!(already_ms);
    timer["zeroAt"] = json!("");
    timer["status"] = json!("running");
}

pub(crate) fn timer_pause(timer: &mut Value, mode: &str, now: &jiff::ZonedDateTime) {
    if timer["status"] != "running" {
        return;
    }
    // Consolidate from startedAt keeping the precise millisecond count
    // for resume; flooring to integer seconds here would hand back up
    // to 1 s on every pause, accumulating over a long meeting.
    if let Some(elapsed_ms) = timer_elapsed_ms(timer, now) {
        let elapsed_ms = if mode == "stopwatch" {
            elapsed_ms.max(0)
        } else {
            elapsed_ms
        };
        timer["elapsedMillis"] = json!(elapsed_ms);
        let elapsed = elapsed_ms.div_euclid(1000);
        if mode == "stopwatch" {
            timer["elapsedSeconds"] = json!(elapsed);
            timer["remainingSeconds"] = json!(elapsed);
        } else if mode == "timer" {
            let duration = timer["durationSeconds"].as_i64().unwrap_or(300);
            timer["elapsedSeconds"] = json!(elapsed);
            timer["remainingSeconds"] = json!((duration - elapsed).max(0));
        }
    }
    timer["status"] = json!("paused");
    timer["startedAt"] = json!("");
}

/// ±adjust. While running, shift the startedAt anchor itself instead of
/// re-anchoring from the integer elapsedSeconds: the old path dropped
/// the sub-second fraction on every ±1 min (and used a tick-stale
/// integer), so repeated adjustments drifted the count.
fn timer_adjust(timer: &mut Value, mode: &str, v: i64, now: &jiff::ZonedDateTime) {
    let running = timer["status"] == "running";
    let duration = timer["durationSeconds"].as_i64().unwrap_or(300);
    if running {
        if let Some(elapsed_ms) = timer_elapsed_ms(timer, now) {
            // Stopwatch: +v means more elapsed. Countdown: +v means more
            // remaining, i.e. less elapsed.
            let delta_ms = if mode == "stopwatch" {
                v * 1000
            } else {
                -v * 1000
            };
            let new_elapsed_ms = if mode == "stopwatch" {
                (elapsed_ms + delta_ms).max(0)
            } else {
                (elapsed_ms + delta_ms).min(duration * 1000)
            };
            timer["startedAt"] = json!(crate::clock::iso_frac(
                &(now - jiff::SignedDuration::from_millis(new_elapsed_ms))
            ));
            timer["elapsedMillis"] = json!(new_elapsed_ms);
            timer["elapsedSeconds"] = json!(new_elapsed_ms.div_euclid(1000));
            timer["remainingSeconds"] = json!(if mode == "stopwatch" {
                new_elapsed_ms / 1000
            } else {
                ((duration * 1000 - new_elapsed_ms).max(0) + 999) / 1000
            });
            return;
        }
    }
    // Paused/idle: adjust the precise count too, so resume stays exact.
    let base_ms = timer["elapsedMillis"]
        .as_i64()
        .unwrap_or_else(|| timer["elapsedSeconds"].as_i64().unwrap_or(0) * 1000);
    if mode == "stopwatch" {
        let elapsed_ms = (base_ms + v * 1000).max(0);
        timer["elapsedMillis"] = json!(elapsed_ms);
        timer["elapsedSeconds"] = json!(elapsed_ms / 1000);
        timer["remainingSeconds"] = json!(elapsed_ms / 1000);
    } else if mode == "timer" {
        let remaining_ms = (duration * 1000 - base_ms + v * 1000).max(0);
        timer["elapsedMillis"] = json!(duration * 1000 - remaining_ms);
        timer["elapsedSeconds"] = json!(timer["elapsedMillis"]
            .as_i64()
            .unwrap_or(0)
            .div_euclid(1000));
        timer["remainingSeconds"] = json!((remaining_ms + 999) / 1000);
    }
}

/// A card duration/adjust only becomes the pre-meeting countdown plan
/// when the operator sets it before the meeting (idle/complete, or the
/// countdown segment itself). Mid-meeting card use (a part timer, the
/// closing-comments card) must never rewrite next meeting's countdown:
/// it clears any stale explicit flag instead.
fn pre_meeting_explicit_applies(state: &Value) -> bool {
    let timeline = &state["operation"]["timeline"];
    matches!(
        timeline["phase"].as_str(),
        None | Some("" | "idle" | "complete")
    ) || timeline["activeItemId"].as_str() == Some("pre-meeting-timer")
}

pub async fn timer(
    State(app): State<Arc<AppState>>,
    headers: axum::http::HeaderMap,
    raw: Bytes,
) -> impl IntoResponse {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(v) => v,
        Err(_) => return error("Corpo da solicitação inválido.").into_response(),
    };
    let action = body["action"].as_str().unwrap_or("reset").to_string();
    let value = body.get("value").cloned();
    // Validate before mutating, mirroring PowerShell error messages.
    match action.as_str() {
        "start" | "pause" | "reset" | "autoCover" => {}
        "displayMode" => {
            if !matches!(
                value.as_ref().and_then(Value::as_str),
                Some("timer" | "stopwatch" | "clock")
            ) {
                return error("Modo de relógio inválido.").into_response();
            }
        }
        "setDuration" => match value.as_ref().and_then(Value::as_i64) {
            Some(v) if (1..=86400).contains(&v) => {}
            _ => return error("Duração inválida.").into_response(),
        },
        "adjust" => match value.as_ref().and_then(Value::as_i64) {
            Some(v) if (-86400..=86400).contains(&v) => {}
            _ => return error("Ajuste inválido.").into_response(),
        },
        _ => return error("Ação de temporizador inválida.").into_response(),
    }
    let command_id = crate::store::command_id_from(&body, &headers);
    let outcome = app
        .store
        .update_command_if("timer", command_id.as_deref(), |state| {
            let now = crate::clock::steady_now();
            // Only the first stopwatch start arms the timeline (and shows the
            // cover). Card-timer pause/reset/duration never touch the timeline.
            if action == "start" {
                crate::timeline::start_for_timer(state, now.clone(), &guid());
            }
            // Pausing/resetting before the delayed cover appears cancels it.
            if matches!(
                action.as_str(),
                "pause" | "reset" | "displayMode" | "setDuration"
            ) {
                crate::timeline::cancel_pending_cover(state);
            }
            let explicit_applies = pre_meeting_explicit_applies(state);
            let timer = &mut state["timer"];
            let mode = timer["displayMode"].as_str().unwrap_or("timer").to_string();
            match action.as_str() {
                "start" => {
                    if mode == "clock" {
                        timer["status"] = json!("idle");
                    } else {
                        timer_start(timer, &mode, &now);
                    }
                }
                "pause" => {
                    timer_pause(timer, &mode, &now);
                }
                "reset" => timer_reset(timer),
                "displayMode" => {
                    timer["displayMode"] = value.clone().unwrap_or(json!("timer"));
                    timer_reset(timer);
                }
                "setDuration" => {
                    let v = value.as_ref().and_then(Value::as_i64).unwrap_or(300);
                    timer["durationSeconds"] = json!(v);
                    if body["explicit"] == true {
                        timer["preMeetingExplicit"] = json!(explicit_applies);
                    } else if body["explicit"] == false {
                        timer["preMeetingExplicit"] = json!(false);
                    }
                    timer_reset(timer);
                }
                "adjust" => {
                    let v = value.as_ref().and_then(Value::as_i64).unwrap_or(0);
                    if body["explicit"] == true {
                        timer["preMeetingExplicit"] = json!(explicit_applies);
                    } else if body["explicit"] == false {
                        timer["preMeetingExplicit"] = json!(false);
                    }
                    timer_adjust(timer, &mode, v, &now);
                }
                "autoCover" => {
                    if let Some(v) = &value {
                        timer["autoCover"] = json!(v.as_bool().unwrap_or(false));
                    }
                }
                _ => {}
            }
            // The timeline segment must show the explicit countdown
            // right away (panel/remote label), not the stale plan.
            if matches!(action.as_str(), "setDuration" | "adjust")
                && explicit_applies
                && !state["meeting"].is_null()
            {
                crate::timeline::sync_schedule(state, &[], "Comentários iniciais");
            }
            true
        })
        .await;
    ack(&outcome, command_id.as_deref(), &body)
}

pub async fn notification(State(app): State<Arc<AppState>>, raw: Bytes) -> impl IntoResponse {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(v) => v,
        Err(_) => return error("Corpo da solicitação inválido.").into_response(),
    };
    let message: String = body["message"]
        .as_str()
        .unwrap_or("")
        .trim()
        .chars()
        .take(220)
        .collect();
    if message.is_empty() {
        return error("A notificação precisa ter uma mensagem.").into_response();
    }
    let id_raw: String = body["id"]
        .as_str()
        .unwrap_or("")
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-')
        .take(80)
        .collect();
    let entry = json!({
        "id": if id_raw.is_empty() { guid() } else { id_raw },
        "message": message,
        "tone": if body["tone"] == "error" { "error" } else { "info" },
        "code": body["code"].as_str().unwrap_or("").trim(),
        "params": body.get("params").cloned().unwrap_or(json!({})),
        "timestamp": now_iso(),
    });
    let entry_clone = entry.clone();
    app.store
        .update(|state| {
            let list = state["notifications"]
                .as_array_mut()
                .cloned()
                .unwrap_or_default();
            let mut list: Vec<Value> = list
                .into_iter()
                .filter(|n| n["id"] != entry_clone["id"])
                .collect();
            list.push(entry_clone);
            let start = list.len().saturating_sub(100);
            state["notifications"] = Value::Array(list[start..].to_vec());
        })
        .await;
    Json(json!({"ok": true, "notification": entry})).into_response()
}

fn trunc_text(value: &Value, max: usize) -> String {
    value
        .as_str()
        .unwrap_or("")
        .trim()
        .chars()
        .take(max)
        .collect()
}

/// A lower-third slot with neither name nor description is a blank
/// card on the TV: it never goes on air.
pub fn speaker_slot_has_text(state: &Value, index: i64) -> bool {
    let slot = &state["overlay"]["speakers"][index as usize];
    ["name", "description"]
        .iter()
        .any(|field| slot[field].as_str().is_some_and(|v| !v.trim().is_empty()))
}

/// Resulting on-air lower thirds for a toggle/set, blank slots
/// filtered out. `newly_aired` tells whether a card actually enters
/// the air — only then may the video stop (hiding lower thirds, or
/// tapping a blank slot, must never kill the song/media on air).
pub fn speaker_air_indices(
    state: &Value,
    requested: Option<&[i64]>,
    toggle: Option<i64>,
) -> (Vec<i64>, bool) {
    let current: Vec<i64> = state["overlay"]["activeSpeakerIndices"]
        .as_array()
        .map(|a| {
            a.iter()
                .filter_map(Value::as_i64)
                .filter(|i| (0..=3).contains(i))
                .collect()
        })
        .unwrap_or_default();
    let mut indices: Vec<i64> = match (requested, toggle) {
        (Some(list), _) => list
            .iter()
            .copied()
            .filter(|i| (0..=3).contains(i) && speaker_slot_has_text(state, *i))
            .collect(),
        (None, Some(idx)) => {
            let mut v = current.clone();
            if v.contains(&idx) {
                v.retain(|i| *i != idx);
            } else if speaker_slot_has_text(state, idx) {
                v.push(idx);
            }
            v
        }
        (None, None) => current.clone(),
    };
    indices.sort_unstable();
    indices.dedup();
    let newly_aired = indices.iter().any(|i| !current.contains(i));
    (indices, newly_aired)
}

pub async fn speaker(
    State(app): State<Arc<AppState>>,
    headers: axum::http::HeaderMap,
    raw: Bytes,
) -> impl IntoResponse {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(v) => v,
        Err(_) => return error("Corpo da solicitação inválido.").into_response(),
    };
    let is_set = body["action"] == "set";
    // Editing a slot (mobile 1:1 with the panel editors) and the LT
    // layout preferences never touch the air: no stop_video, no
    // visibility change. Same limits as the panel state patch
    // (update.rs): name 90, description 160, enums validated.
    if body["action"] == "update" || body["action"] == "layout" {
        let index = body["index"].as_i64();
        if body["action"] == "update" && !matches!(index, Some(0..=3)) {
            return error("O slot do lower third é inválido.").into_response();
        }
        let state = app
            .store
            .update(|state| {
                if body["action"] == "layout" {
                    let settings = &mut state["settings"];
                    if matches!(body["speakerSlotCount"].as_i64(), Some(2 | 4)) {
                        settings["speakerSlotCount"] = body["speakerSlotCount"].clone();
                    }
                    if matches!(body["lowerThirdLayout"].as_str(), Some("split" | "manual")) {
                        settings["lowerThirdLayout"] = body["lowerThirdLayout"].clone();
                    }
                    if matches!(body["lowerThirdLongName"].as_str(), Some("shrink" | "grow")) {
                        settings["lowerThirdLongName"] = body["lowerThirdLongName"].clone();
                    }
                    if let Some(positions) = body["speakerPositions"].as_array() {
                        let normalized: Vec<Value> = (0..4)
                            .map(|i| match positions.get(i).and_then(Value::as_str) {
                                Some(p @ ("left" | "center" | "right")) => json!(p),
                                _ => json!("center"),
                            })
                            .collect();
                        settings["speakerPositions"] = json!(normalized);
                    }
                    return;
                }
                let idx = index.unwrap_or(0) as usize;
                if !state["overlay"]["speakers"].is_array() {
                    state["overlay"]["speakers"] = json!([{}, {}, {}, {}]);
                }
                while state["overlay"]["speakers"]
                    .as_array()
                    .is_some_and(|a| a.len() < 4)
                {
                    state["overlay"]["speakers"]
                        .as_array_mut()
                        .expect("array")
                        .push(json!({}));
                }
                let slot = &mut state["overlay"]["speakers"][idx];
                if body.get("name").is_some() {
                    slot["name"] = json!(trunc_text(&body["name"], 90));
                }
                if body.get("description").is_some() {
                    slot["description"] = json!(trunc_text(&body["description"], 160));
                }
                if let Some(show) = body["showDescription"].as_bool() {
                    slot["showDescription"] = json!(show);
                }
                // Keep the legacy single-speaker mirror in step when the
                // edited slot is the active one (update.rs does the same).
                if state["overlay"]["activeSpeakerIndex"].as_i64() == Some(idx as i64) {
                    for field in ["name", "description", "showDescription"] {
                        state["overlay"]["speaker"][field] =
                            state["overlay"]["speakers"][idx][field].clone();
                    }
                }
            })
            .await;
        // Edit/layout replies stay full-state: the compact applied
        // projection does not carry speakers/settings.
        let revision = state["revision"].as_i64().unwrap_or(0);
        return Json(crate::store::ack_body(&state, None, false, revision, false)).into_response();
    }
    let index = body["index"].as_i64();
    if !is_set && !matches!(index, Some(0..=3)) {
        return error("O slot do lower third é inválido.").into_response();
    }
    let requested: Vec<i64> = body["indices"]
        .as_array()
        .map(|a| a.iter().filter_map(Value::as_i64).collect())
        .unwrap_or_default();
    let command_id = crate::store::command_id_from(&body, &headers);
    let outcome = app
        .store
        .update_command_if("speaker", command_id.as_deref(), |state| {
            let (indices, newly_aired) = if is_set {
                speaker_air_indices(state, Some(&requested), None)
            } else {
                speaker_air_indices(state, None, Some(index.unwrap_or(0)))
            };
            // Only a card entering the air takes the scene (and stops
            // the video); hiding lower thirds never kills the media.
            if newly_aired {
                stop_video(state);
            }
            let active = if is_set {
                *indices.last().unwrap_or(&0)
            } else {
                index.unwrap_or(0)
            };
            let overlay = &mut state["overlay"];
            overlay["activeSpeakerIndices"] = json!(indices);
            overlay["activeSpeakerIndex"] = json!(active);
            if !indices.is_empty() {
                overlay["visible"] = json!(false);
            }
            true
        })
        .await;
    ack(&outcome, command_id.as_deref(), &body)
}

pub fn stop_video(state: &mut Value) {
    let volume = state["overlay"]["video"]["volume"].clone();
    let mode = state["overlay"]["mode"].as_str().unwrap_or("").to_string();
    state["overlay"]["video"] = json!({
        "url": "", "title": "", "description": "", "poster": "", "duration": 0,
        "currentTime": 0, "playing": false, "mediaType": "video", "sourceId": "",
        "volume": if volume.is_null() { json!(100) } else { volume },
        "sessionId": "", "commandRevision": 0, "status": "idle",
        "desiredPlaying": false, "observedStatus": "idle", "error": "",
        "showTitle": false, "sectionKey": "neutral", "partId": "",
        "seekRevision": 0, "seekPosition": 0,
        "telemetryAt": crate::clock::now_ms(),
        "overlayClients": crate::events::overlay_clients(),
        "audioOwner": crate::events::audio_owner(),
        "audioOwnerClientId": crate::events::audio_owner_client_id(),
        "displacedOwnerClientId": ""
    });
    if mode == "video" || mode == "image" {
        state["overlay"]["visible"] = json!(false);
    }
}

/// PS1 Send-VideoStateResponse: ETag over the telemetry payload, 304 on
/// If-None-Match (serverNow excluded so an unchanged video stays cached).
pub async fn video_state(
    State(app): State<Arc<AppState>>,
    headers: axum::http::HeaderMap,
) -> axum::response::Response {
    let state = app.store.snapshot().await;
    let payload = json!({
        "ok": true,
        "revision": state["revision"],
        "video": state["overlay"]["video"],
        "visible": state["overlay"]["visible"],
        "mode": state["overlay"]["mode"],
    });
    use std::hash::{Hash, Hasher};
    let mut hasher = std::collections::hash_map::DefaultHasher::new();
    payload.to_string().hash(&mut hasher);
    let etag = format!("\"video-{:x}\"", hasher.finish());
    let if_none_match = headers
        .get("if-none-match")
        .and_then(|value| value.to_str().ok())
        .unwrap_or("");
    if if_none_match == etag || if_none_match == "*" {
        return (
            StatusCode::NOT_MODIFIED,
            [
                (axum::http::header::ETAG, etag),
                (
                    axum::http::header::CONTENT_TYPE,
                    "application/json; charset=utf-8".to_string(),
                ),
            ],
            "",
        )
            .into_response();
    }
    let server_now = crate::clock::now_ms();
    let mut payload = payload;
    payload["serverNow"] = json!(server_now);
    ([(axum::http::header::ETAG, etag)], Json(payload)).into_response()
}

/// Server virtual playback clock (bloco 24, grave): play pressed
/// only in the app — no eligible overlay/panel page live — left
/// the elected owner as the generic "panel" with nobody behind
/// it: status stayed "loading" forever, followers (app included)
/// held on the frozen anchor, and the timeline never ended. The
/// same freeze happened with a live but incapable owner
/// (autoplay blocked / element paused / dead element, SSE still
/// up). Now the server itself becomes the clock
/// (`audioOwnerClientId: "server"`): it confirms "playing",
/// re-anchors the position every 2 s (quiet video event, inside
/// the clients' 6 s extrapolation cap) so the app/panel/overlay
/// followers track the anchor, and at the duration it closes the
/// song segment exactly like a real owner `ended`. A new live
/// owner takes over from the anchor frozen at the handoff
/// instant, followers holding until it confirms; the displaced
/// incapable owner can reclaim by reporting real playing near
/// the anchor (video.rs). Pure over (state, now, presence) so
/// the whole lifecycle is unit-testable without sockets.
fn virtual_clock_tick(
    state: &mut Value,
    now_ms: i64,
    live_owner: Option<&str>,
    live_owner_kind: &str,
    overlay_clients: usize,
) -> crate::store::TickOutcome {
    use crate::store::TickOutcome;
    let video = &state["overlay"]["video"];
    if video["playing"] != true
        || video["mediaType"] == "image"
        || video["url"].as_str().unwrap_or("").is_empty()
        || video["sessionId"].as_str().unwrap_or("").is_empty()
        || video["status"] == "error"
    {
        return TickOutcome::None;
    }
    let status = video["status"].as_str().unwrap_or("").to_string();
    let owner_id = video["audioOwnerClientId"]
        .as_str()
        .unwrap_or("")
        .to_string();
    let displaced = video["displacedOwnerClientId"]
        .as_str()
        .unwrap_or("")
        .to_string();
    let duration = video["duration"].as_f64().unwrap_or(0.0);
    let telemetry_at = video["telemetryAt"].as_i64().unwrap_or(0);
    let age_ms = if telemetry_at > 0 {
        now_ms - telemetry_at
    } else {
        i64::MAX / 2
    };
    let position = crate::timeline::anchored_video_position(video, now_ms);

    if owner_id == "server" {
        // Handoff to a NEW live owner (not the displaced
        // incapable one): freeze the anchor here; the incoming
        // owner seeks to it and followers hold (status loading)
        // until it confirms playing from that exact position.
        if let Some(live) = live_owner {
            if live != displaced {
                let video = &mut state["overlay"]["video"];
                video["currentTime"] = json!(position);
                video["telemetryAt"] = json!(now_ms);
                video["status"] = json!("loading");
                video["observedStatus"] = json!("loading");
                video["audioOwner"] = json!(live_owner_kind);
                video["audioOwnerClientId"] = json!(live);
                video["displacedOwnerClientId"] = json!("");
                video["overlayClients"] = json!(overlay_clients);
                return TickOutcome::Full;
            }
        }
        if duration > 0.0 && position >= duration {
            let video_before = state["overlay"]["video"].clone();
            crate::timeline::close_song_media(
                state,
                &video_before,
                true,
                crate::clock::steady_now(),
            );
            stop_video(state);
            return TickOutcome::Full;
        }
        let video = &mut state["overlay"]["video"];
        if live_owner.is_none() && !displaced.is_empty() {
            // Displaced owner left for good; if the same page
            // reconnects it counts as a new owner again.
            video["displacedOwnerClientId"] = json!("");
        }
        if status != "playing" {
            // Resume while virtual: position stands, clock runs.
            video["currentTime"] = json!(position);
            video["telemetryAt"] = json!(now_ms);
            video["status"] = json!("playing");
            video["observedStatus"] = json!("playing");
            return TickOutcome::Full;
        }
        if age_ms >= 2_000 {
            video["currentTime"] = json!(position);
            video["telemetryAt"] = json!(now_ms);
            return TickOutcome::Video;
        }
        return TickOutcome::None;
    }

    // Engage? No live eligible owner at all (app-only play, every
    // page closed, stored owner stale/ineligible): short grace
    // so a page opening right at play still owns normally. Live
    // owner but incapable: explicit autoplay-blocked/paused
    // reports, a loading element that never confirms, or a
    // playing owner whose telemetry died — each with a grace
    // well past normal heartbeat/buffering, and only when the
    // stored owner IS that live owner (a just-registered owner
    // whose presence publish is still in flight must not be
    // displaced before it ever got the clock).
    let engage = match live_owner {
        None => age_ms >= 1_000,
        Some(live) if live == owner_id => match status.as_str() {
            "awaiting-autoplay" | "paused" => age_ms >= 3_000,
            "loading" => age_ms >= 15_000,
            "playing" => age_ms >= 12_000,
            _ => false,
        },
        Some(_) => false,
    };
    if !engage {
        return TickOutcome::None;
    }
    if duration > 0.0 && position >= duration {
        let video_before = state["overlay"]["video"].clone();
        crate::timeline::close_song_media(state, &video_before, true, crate::clock::steady_now());
        stop_video(state);
        return TickOutcome::Full;
    }
    let video = &mut state["overlay"]["video"];
    video["currentTime"] = json!(position);
    video["telemetryAt"] = json!(now_ms);
    video["status"] = json!("playing");
    video["observedStatus"] = json!("playing");
    video["audioOwner"] = json!("server");
    video["audioOwnerClientId"] = json!("server");
    video["displacedOwnerClientId"] = json!(live_owner.unwrap_or(""));
    video["overlayClients"] = json!(overlay_clients);
    TickOutcome::Full
}

fn expire_stale_playing(state: &mut Value, now_ms: i64) -> bool {
    let video = &state["overlay"]["video"];
    if video["playing"].as_bool() != Some(true) {
        return false;
    }
    let telemetry_at = video["telemetryAt"].as_i64().unwrap_or(0);
    if telemetry_at <= 0 {
        return false;
    }
    let stale_ms = now_ms - telemetry_at;
    if stale_ms < 90_000 {
        return false;
    }
    let duration = video["duration"].as_f64().unwrap_or(0.0);
    let position = video["currentTime"].as_f64().unwrap_or(0.0);
    let extrapolated = position + stale_ms as f64 / 1000.0;
    // Só expira com prova: posição extrapolada passou do fim (+30s).
    // Telemetria caída com vídeo longo vivo NUNCA mata a reunião.
    if duration > 0.0 && extrapolated <= duration + 30.0 {
        return false;
    }
    // Duração desconhecida: só sem nenhum overlay conectado há 10 min
    // (app morto); com overlay vivo, quem manda é ele.
    if duration <= 0.0 && (stale_ms < 600_000 || crate::events::overlay_clients() > 0) {
        return false;
    }
    let video_before = state["overlay"]["video"].clone();
    crate::timeline::close_song_media(state, &video_before, true, crate::clock::steady_now());
    stop_video(state);
    true
}

/// One tick against `state`, mirroring Update-Timer (Timer.ps1) order:
/// timer count / zero (completing the timeline segment) / auto-cover,
/// then preparation-if-due, song sync and song preparation on every tick,
/// whatever the timer status. Returns what changed: only the displayed
/// second (`Quiet`, no revision/SSE/persist — NET-02) or anything a
/// client must see now (`Full`).
/// Status and timestamps are read from the state passed in, so calling
/// this inside `store.update` revalidates against operator actions
/// (pause/reset) that landed after the snapshot was taken.
fn tick_once(
    state: &mut Value,
    now: jiff::ZonedDateTime,
    session_id: &str,
) -> crate::store::TickOutcome {
    use crate::store::TickOutcome;
    let mut changed = false;
    let mut quiet = false;
    let mut video_quiet = false;
    let status = state["timer"]["status"].as_str().unwrap_or("").to_string();
    if status == "running" {
        let started = state["timer"]["startedAt"]
            .as_str()
            .unwrap_or("")
            .to_string();
        match crate::clock::parse_iso(&started) {
            Some(started_at) => {
                let mode = state["timer"]["displayMode"]
                    .as_str()
                    .unwrap_or("timer")
                    .to_string();
                let duration = state["timer"]["durationSeconds"].as_i64().unwrap_or(300);
                // Countdown elapsed can be negative after a +adjust
                // early on; remaining then exceeds the duration.
                let elapsed_ms = now
                    .timestamp()
                    .duration_since(started_at.timestamp())
                    .as_millis() as i64;
                let elapsed = if mode == "stopwatch" {
                    (elapsed_ms / 1000).max(0)
                } else {
                    elapsed_ms.div_euclid(1000)
                };
                let remaining = if mode == "stopwatch" {
                    elapsed
                } else {
                    (duration - elapsed).max(0)
                };
                if state["timer"]["remainingSeconds"].as_i64() != Some(remaining)
                    || state["timer"]["elapsedSeconds"].as_i64() != Some(elapsed)
                {
                    state["timer"]["remainingSeconds"] = json!(remaining);
                    state["timer"]["elapsedSeconds"] = json!(elapsed);
                    // Ms-precise base for overlay/remote anchors; only
                    // written on the per-second change, no extra bumps.
                    state["timer"]["elapsedMillis"] = json!(elapsed_ms);
                    quiet = true;
                }
                if remaining <= 0 && mode == "timer" {
                    state["timer"]["status"] = json!("waiting");
                    state["timer"]["zeroAt"] = json!(crate::clock::iso_frac(&now));
                    state["timer"]["startedAt"] = json!("");
                    state["timer"]["remainingSeconds"] = json!(0);
                    state["timer"]["elapsedSeconds"] = json!(elapsed);
                    state["timer"]["elapsedMillis"] = json!(elapsed_ms);
                    // Card timer reaching zero does not complete timeline
                    // segments; they complete on the next operational
                    // trigger (song play, next part, hide).
                    changed = true;
                }
            }
            None => {
                timer_reset(&mut state["timer"]);
                changed = true;
            }
        }
    } else if status == "waiting" {
        let delay = state["settings"]["autoCoverDelaySeconds"]
            .as_i64()
            .unwrap_or(5)
            .clamp(0, 120);
        let zero_at = state["timer"]["zeroAt"].as_str().unwrap_or("").to_string();
        // Missing/unparseable zeroAt (legacy state) restarts the wait
        // instead of showing the cover immediately.
        let due = match crate::clock::parse_iso(&zero_at) {
            Some(zero) => now.timestamp().duration_since(zero.timestamp()).as_secs() >= delay,
            None => {
                state["timer"]["zeroAt"] = json!(crate::clock::iso_frac(&now));
                changed = true;
                delay <= 0
            }
        };
        if due {
            // Auto-cover only replaces the timer itself (or a hidden
            // overlay). If the operator put an image/video/part/QR on air
            // during the wait, opening a dialog must not flip it to cover.
            let overlay_mode = state["overlay"]["mode"].as_str().unwrap_or("");
            let overlay_visible = state["overlay"]["visible"].as_bool().unwrap_or(false);
            if state["timer"]["autoCover"].as_bool().unwrap_or(true)
                && (!overlay_visible || overlay_mode == "timer" || overlay_mode == "cover")
            {
                state["overlay"]["visible"] = json!(true);
                state["overlay"]["mode"] = json!("cover");
                state["overlay"]["activeSpeakerIndices"] = json!([]);
            }
            timer_reset(&mut state["timer"]);
            changed = true;
        }
    }
    // Bloco 18 watchdog: playing órfão (app/overlay morreu sem
    // reportar ended) ficava "ao vivo" p/ sempre e travava trocar
    // de semana até reiniciar o servidor. Telemetria do dono vem a
    // cada poucos segundos; 90 s sem ela + posição extrapolada além
    // da duração (ou 10 min sem telemetria) = sessão morta: fecha
    // como ended.
    // Virtual clock first: it re-anchors/ends ownerless playback
    // long before the stale watchdog below would expire it.
    let presence = crate::events::audio_presence();
    let live_owner =
        (presence.owner_client_id != "panel").then(|| presence.owner_client_id.clone());
    let virtual_outcome = virtual_clock_tick(
        state,
        crate::clock::now_ms(),
        live_owner.as_deref(),
        presence.owner(),
        presence.clients,
    );
    match virtual_outcome {
        TickOutcome::Full => changed = true,
        TickOutcome::Video => video_quiet = true,
        _ => {}
    }
    if expire_stale_playing(state, crate::clock::now_ms()) {
        changed = true;
    }
    let now_fixed = now;
    changed |= crate::timeline::apply_pending_cover_if_due(state, now_fixed.clone());
    changed |= crate::timeline::apply_preparation_if_due(state, now_fixed.clone(), session_id);
    changed |= crate::timeline::sync_song_with_video(state, now_fixed.clone());
    changed |= crate::timeline::apply_song_preparation(state, now_fixed);
    if changed {
        TickOutcome::Full
    } else if video_quiet {
        TickOutcome::Video
    } else if quiet {
        TickOutcome::Quiet
    } else {
        TickOutcome::None
    }
}

/// Timer tick (250 ms): startedAt is the source of truth. Runs inside
/// the store lock (ENG-03: no whole-state clone per tick, idle or not);
/// a displayed-second change is quiet (NET-02: no revision bump, no
/// full-state SSE per second, no persist — clients extrapolate from
/// the anchor), anything else publishes and persists as before.
pub async fn timer_tick(app: Arc<AppState>) {
    let mut interval = tokio::time::interval(std::time::Duration::from_millis(250));
    loop {
        interval.tick().await;
        let session_id = guid();
        app.store
            .update_tick(|state| tick_once(state, crate::clock::steady_now(), &session_id))
            .await;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn waiting_state(auto_cover: Value) -> Value {
        let zero =
            crate::clock::iso_frac(&(crate::clock::now() - jiff::SignedDuration::from_secs(6)));
        json!({
            "timer": {"status": "waiting", "zeroAt": zero, "durationSeconds": 60,
                      "remainingSeconds": 0, "elapsedSeconds": 60, "autoCover": auto_cover},
            "settings": {"autoCoverDelaySeconds": 5},
            "overlay": {"visible": false, "mode": "part", "activeSpeakerIndices": [0]}
        })
    }

    fn virtual_state(status: &str, owner: &str, telemetry_at: i64) -> Value {
        json!({"overlay": {"visible": true, "mode": "video", "video": {
            "url": "/cache/x.mp4", "mediaType": "video", "sessionId": "s1",
            "playing": true, "desiredPlaying": true, "status": status,
            "observedStatus": status, "currentTime": 10.0, "duration": 20,
            "telemetryAt": telemetry_at, "audioOwner": "panel",
            "audioOwnerClientId": owner, "displacedOwnerClientId": "",
            "volume": 100, "commandRevision": 1, "seekRevision": 0,
            "seekPosition": 0}}})
    }

    #[test]
    fn virtual_clock_app_only_play_advances_and_ends() {
        use crate::store::TickOutcome;
        // Play only in the app: generic "panel" owner, nobody live.
        // Grace first (a page opening at play still owns), then
        // the server confirms playing from the frozen position.
        let mut state = virtual_state("loading", "panel", 1_000_000);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_000_500, None, "panel", 0),
            TickOutcome::None
        );
        assert_eq!(
            virtual_clock_tick(&mut state, 1_001_000, None, "panel", 0),
            TickOutcome::Full
        );
        let video = &state["overlay"]["video"];
        assert_eq!(video["audioOwnerClientId"], "server");
        assert_eq!(video["status"], "playing");
        assert_eq!(video["currentTime"], 10.0);
        assert_eq!(video["telemetryAt"], 1_001_000);
        // Re-anchor quiet every 2 s: followers extrapolate from a
        // fresh anchor, never hitting the 6 s silence cap.
        assert_eq!(
            virtual_clock_tick(&mut state, 1_002_000, None, "panel", 0),
            TickOutcome::None
        );
        assert_eq!(
            virtual_clock_tick(&mut state, 1_003_000, None, "panel", 0),
            TickOutcome::Video
        );
        assert_eq!(state["overlay"]["video"]["currentTime"], 12.0);
        assert_eq!(state["overlay"]["video"]["telemetryAt"], 1_003_000);
        // End at duration: session closed like a real `ended`
        // (timeline close runs inside), overlay hidden. Stepped
        // in real 2 s re-anchors (extrapolation caps at 6 s).
        for now in [1_005_000, 1_007_000, 1_009_000] {
            assert_eq!(
                virtual_clock_tick(&mut state, now, None, "panel", 0),
                TickOutcome::Video
            );
        }
        assert_eq!(state["overlay"]["video"]["currentTime"], 18.0);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_011_000, None, "panel", 0),
            TickOutcome::Full
        );
        assert_eq!(state["overlay"]["video"]["url"], "");
        assert_eq!(state["overlay"]["video"]["status"], "idle");
        assert_eq!(state["overlay"]["visible"], false);
    }

    #[test]
    fn virtual_clock_handoff_freezes_anchor_for_new_owner() {
        use crate::store::TickOutcome;
        let mut state = virtual_state("playing", "server", 1_000_000);
        // Panel page opens mid-song: anchor frozen at the handoff
        // instant (10 + 3 s), followers hold (loading) until the
        // panel confirms from exactly there — no restart, no run-on.
        assert_eq!(
            virtual_clock_tick(&mut state, 1_003_000, Some("panel-abc"), "panel", 0),
            TickOutcome::Full
        );
        let video = &state["overlay"]["video"];
        assert_eq!(video["currentTime"], 13.0);
        assert_eq!(video["telemetryAt"], 1_003_000);
        assert_eq!(video["status"], "loading");
        assert_eq!(video["audioOwnerClientId"], "panel-abc");
        // Capable live owner loading normally: no re-engage.
        assert_eq!(
            virtual_clock_tick(&mut state, 1_010_000, Some("panel-abc"), "panel", 0),
            TickOutcome::None
        );
    }

    #[test]
    fn virtual_clock_displaces_incapable_owner_only() {
        use crate::store::TickOutcome;
        // Autoplay-blocked overlay: grace for a click, then the
        // server clock takes over and remembers who it displaced.
        let mut state = virtual_state("awaiting-autoplay", "overlay-abc", 1_000_000);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_002_000, Some("overlay-abc"), "overlay", 1),
            TickOutcome::None
        );
        assert_eq!(
            virtual_clock_tick(&mut state, 1_003_000, Some("overlay-abc"), "overlay", 1),
            TickOutcome::Full
        );
        assert_eq!(state["overlay"]["video"]["audioOwnerClientId"], "server");
        assert_eq!(
            state["overlay"]["video"]["displacedOwnerClientId"],
            "overlay-abc"
        );
        assert_eq!(state["overlay"]["video"]["currentTime"], 10.0);
        // The displaced owner still connected is NOT a handoff.
        assert_eq!(
            virtual_clock_tick(&mut state, 1_004_000, Some("overlay-abc"), "overlay", 1),
            TickOutcome::None
        );
        // A different live owner (panel after overlay closed, or a
        // second overlay promoted) does take over, frozen.
        assert_eq!(
            virtual_clock_tick(&mut state, 1_005_000, Some("overlay-xyz"), "overlay", 1),
            TickOutcome::Full
        );
        assert_eq!(
            state["overlay"]["video"]["audioOwnerClientId"],
            "overlay-xyz"
        );
        assert_eq!(state["overlay"]["video"]["currentTime"], 12.0);
        assert_eq!(state["overlay"]["video"]["status"], "loading");
        // Just-registered owner whose presence publish is in
        // flight (stored owner differs) is never displaced.
        let mut state = virtual_state("loading", "panel", 1_000_000);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_060_000, Some("panel-new"), "panel", 0),
            TickOutcome::None
        );
        // Paused by the operator / image / idle: never engages.
        let mut state = virtual_state("paused", "panel", 1_000_000);
        state["overlay"]["video"]["playing"] = json!(false);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_060_000, None, "panel", 0),
            TickOutcome::None
        );
        let mut state = virtual_state("loading", "panel", 1_000_000);
        state["overlay"]["video"]["mediaType"] = json!("image");
        assert_eq!(
            virtual_clock_tick(&mut state, 1_060_000, None, "panel", 0),
            TickOutcome::None
        );
    }

    #[test]
    fn virtual_clock_resume_and_unknown_duration() {
        use crate::store::TickOutcome;
        // Resume while virtual re-confirms immediately, position
        // standing; unknown duration advances without ending.
        let mut state = virtual_state("loading", "server", 1_000_000);
        state["overlay"]["video"]["duration"] = json!(0);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_000_250, None, "panel", 0),
            TickOutcome::Full
        );
        assert_eq!(state["overlay"]["video"]["status"], "playing");
        assert_eq!(state["overlay"]["video"]["currentTime"], 10.0);
        assert_eq!(
            virtual_clock_tick(&mut state, 1_602_250, None, "panel", 0),
            TickOutcome::Video
        );
        // Anchor age capped at 6 s of extrapolation per re-anchor,
        // but the session is alive, never expired by the clock.
        assert_eq!(state["overlay"]["video"]["url"], "/cache/x.mp4");
    }

    #[test]
    fn auto_cover_after_delay_defaults_on() {
        // Absent autoCover (fresh Rust state) behaves like PS1 default $true.
        for auto_cover in [Value::Null, json!(true)] {
            let mut state = waiting_state(auto_cover);
            if state["timer"]["autoCover"].is_null() {
                state["timer"].as_object_mut().unwrap().remove("autoCover");
            }
            assert_ne!(
                tick_once(&mut state, crate::clock::now(), "s"),
                crate::store::TickOutcome::None
            );
            assert_eq!(state["overlay"]["visible"], true);
            assert_eq!(state["overlay"]["mode"], "cover");
            assert_eq!(state["timer"]["status"], "idle");
        }
        // Image on air during the wait: auto-cover must not steal it.
        let mut state = waiting_state(json!(true));
        state["overlay"] = json!({"visible": true, "mode": "image", "activeSpeakerIndices": []});
        assert_ne!(
            tick_once(&mut state, crate::clock::now(), "s"),
            crate::store::TickOutcome::None
        );
        assert_eq!(state["overlay"]["mode"], "image");
        assert_eq!(state["overlay"]["visible"], true);
        assert_eq!(state["timer"]["status"], "idle");
        let mut state = waiting_state(json!(false));
        assert_ne!(
            tick_once(&mut state, crate::clock::now(), "s"),
            crate::store::TickOutcome::None
        );
        assert_eq!(state["overlay"]["visible"], false);
        // Legacy waiting without zeroAt waits the delay, never jumps.
        let mut state = waiting_state(json!(true));
        state["timer"]["zeroAt"] = json!("");
        assert_ne!(
            tick_once(&mut state, crate::clock::now(), "s"),
            crate::store::TickOutcome::None
        );
        assert_eq!(state["overlay"]["visible"], false);
        assert_eq!(state["timer"]["status"], "waiting");
        assert!(!state["timer"]["zeroAt"].as_str().unwrap_or("").is_empty());
    }
    #[test]
    fn explicit_card_only_counts_before_the_meeting() {
        let mk = |phase: &str, active: &str| {
            json!({"operation": {"timeline":
            {"phase": phase, "activeItemId": active}}})
        };
        assert!(pre_meeting_explicit_applies(&mk("idle", "")));
        assert!(pre_meeting_explicit_applies(&mk("complete", "")));
        assert!(pre_meeting_explicit_applies(&mk(
            "running",
            "pre-meeting-timer"
        )));
        assert!(!pre_meeting_explicit_applies(&mk("running", "p1")));
        assert!(!pre_meeting_explicit_applies(&mk(
            "ready",
            "closing-comments"
        )));
        assert!(!pre_meeting_explicit_applies(&mk(
            "media",
            "official-song:0:49"
        )));
    }

    #[test]
    fn blank_lower_third_never_airs_and_hiding_never_stops_video() {
        let state = json!({"overlay": {
            "speakers": [{"name": "Irmao A"}, {"name": "", "description": ""},
                         {"name": " ", "description": "Leitura"}, {}],
            "activeSpeakerIndices": []}});
        // Blank slot toggle: nothing airs, video untouched.
        assert_eq!(speaker_air_indices(&state, None, Some(1)), (vec![], false));
        assert_eq!(speaker_air_indices(&state, None, Some(3)), (vec![], false));
        // Description-only airs; set filters blanks.
        assert_eq!(speaker_air_indices(&state, None, Some(2)), (vec![2], true));
        assert_eq!(
            speaker_air_indices(&state, Some(&[0, 1, 2]), None),
            (vec![0, 2], true)
        );
        // Hiding (set [] / toggle off) airs nothing new: no stop_video.
        let mut on = state.clone();
        on["overlay"]["activeSpeakerIndices"] = json!([0, 2]);
        assert_eq!(speaker_air_indices(&on, Some(&[]), None), (vec![], false));
        assert_eq!(speaker_air_indices(&on, None, Some(0)), (vec![2], false));
        // Re-setting the same cards is not a new airing either.
        assert_eq!(
            speaker_air_indices(&on, Some(&[0, 2]), None),
            (vec![0, 2], false)
        );
    }

    #[test]
    fn stale_playing_video_expires_but_live_one_stays() {
        // Bloco 18: playing órfão (sem telemetria, além da duração)
        // expira; vídeo vivo com telemetria fresca fica.
        let now_ms = crate::clock::now_ms();
        let mut orphan = json!({
            "overlay": {"visible": true, "mode": "video", "video": {
                "url": "/cache/x.mp4", "playing": true, "duration": 180,
                "currentTime": 170, "telemetryAt": now_ms - 120_000}},
            "operation": {"timeline": {"phase": "media"}}
        });
        assert!(expire_stale_playing(&mut orphan, now_ms));
        assert_eq!(orphan["overlay"]["video"]["playing"], json!(false));

        let mut live = json!({
            "overlay": {"visible": true, "mode": "video", "video": {
                "url": "/cache/x.mp4", "playing": true, "duration": 180,
                "currentTime": 10, "telemetryAt": now_ms - 2_000}}
        });
        assert!(!expire_stale_playing(&mut live, now_ms));
        assert_eq!(live["overlay"]["video"]["playing"], json!(true));
    }

    #[test]
    fn tick_second_flip_is_quiet_idle_is_none() {
        use crate::store::TickOutcome;
        // NET-02: a running timer whose displayed second flips is
        // Quiet (no revision/SSE/persist); reaching zero is Full.
        let now = crate::clock::now();
        let started = crate::clock::iso_frac(&(now.clone() - jiff::SignedDuration::from_secs(10)));
        let mut state = json!({
            "timer": {"status": "running", "displayMode": "timer",
                      "durationSeconds": 300, "remainingSeconds": 291,
                      "elapsedSeconds": 9, "elapsedMillis": 9000,
                      "startedAt": started, "zeroAt": ""},
            "settings": {},
            "overlay": {"visible": true, "mode": "timer", "activeSpeakerIndices": []}
        });
        assert_eq!(tick_once(&mut state, now.clone(), "s"), TickOutcome::Quiet);
        assert_eq!(state["timer"]["elapsedSeconds"], 10);
        // Same second again: nothing moves.
        assert_eq!(tick_once(&mut state, now.clone(), "s"), TickOutcome::None);
        // Idle timer, nothing due: None (no clone, no write).
        state["timer"]["status"] = json!("idle");
        assert_eq!(tick_once(&mut state, now, "s"), TickOutcome::None);
    }

    /// Long-meeting simulation on a fake clock: ~2 h of timeline +
    /// card timer with PC clock steps (+1 h, -30 min), pauses and
    /// ±1 min adjustments. Counting must follow monotonic time only.
    #[test]
    fn long_meeting_survives_pc_clock_steps() {
        use crate::clock::SteadyClock;
        use crate::timeline;
        struct Sim {
            steady: SteadyClock,
            base: jiff::ZonedDateTime,
            base_ms: i64,
            wall_ms: i64,
            mono_ms: i64,
        }
        impl Sim {
            fn now(&mut self) -> jiff::ZonedDateTime {
                let corrected = self.steady.observe(self.wall_ms, self.mono_ms);
                &self.base + jiff::SignedDuration::from_millis(corrected - self.base_ms)
            }
            fn advance(&mut self, secs: i64) {
                // 1 s samples, like the 250 ms tick but coarser.
                for _ in 0..secs {
                    self.wall_ms += 1000;
                    self.mono_ms += 1000;
                    self.now();
                }
            }
            fn step_pc_clock(&mut self, secs: i64) {
                self.wall_ms += secs * 1000;
                self.now();
            }
        }
        let base = crate::clock::parse_iso("2026-12-14T19:00:00-03:00").unwrap();
        let base_ms = base.timestamp().as_millisecond();
        let mut sim = Sim {
            steady: SteadyClock::new(base_ms, 0),
            base,
            base_ms,
            wall_ms: base_ms,
            mono_ms: 0,
        };
        let mut st = json!({
            "settings": {"timelineEnabled": true, "timelineAutomatic": true,
                "timelineAutoPrepare": true, "timelineAutoStartOnHide": true,
                "timelinePrepareLeadSeconds": 15, "timelineSongCompletePercent": 90,
                "autoCoverDelaySeconds": 0},
            "timer": {"status": "idle", "displayMode": "stopwatch", "durationSeconds": 300,
                "remainingSeconds": 300, "elapsedSeconds": 0, "autoCover": true, "startedAt": ""},
            "overlay": {"visible": false, "mode": "cover", "selectedPartId": "",
                "video": {"url": "", "mediaType": "video", "sessionId": "",
                    "duration": 0, "currentTime": 0, "playing": false, "status": "idle"}},
            "meeting": {"type": "midweek", "openingCommentsSeconds": 60,
                "openingSong": {"number": 49, "duration": 200, "sourceId": "song-open"},
                "songs": [{"number": 153, "occurrence": 1, "duration": 180}],
                "program": [
                    {"id": "p1", "title": "1. Tesouros", "duration": 600},
                    {"id": "p2", "title": "2. Joias", "duration": 600},
                    {"id": "p3", "title": "Estudo", "duration": 3600}]},
            "mediaItems": []
        });
        timeline::sync_schedule(&mut st, &[], "Comentários iniciais");

        // Start stopwatch: cover shows, nothing counts yet.
        assert!(timeline::start_for_timer(&mut st, sim.now(), "sess"));
        let mut timer = st["timer"].clone();
        timer_start(&mut timer, "stopwatch", &sim.now());
        st["timer"] = timer;
        assert_eq!(st["overlay"]["mode"], "cover");
        sim.advance(120);
        assert_eq!(timeline::elapsed_seconds(&st, &sim.now()), 0);

        // Operator starts the song media; it counts from the play press.
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["video"] = json!({"url": "/cache/song.mp4", "mediaType": "video",
            "sessionId": "vid1", "duration": 200, "currentTime": 0,
            "playing": true, "status": "loading", "sourceId": "song-open"});
        let media = json!({"role": "song", "number": 49, "occurrence": 0, "sourceId": "song-open"});
        assert!(timeline::set_automatic_media(
            &mut st,
            &media,
            sim.now(),
            "sess"
        ));
        sim.advance(200);
        assert_eq!(timeline::elapsed_seconds(&st, &sim.now()), 200);
        st["overlay"]["video"]["currentTime"] = json!(200);
        st["overlay"]["video"]["status"] = json!("playing");
        assert!(timeline::sync_song_with_video(&mut st, sim.now()));
        // Song ended: 1 min opening comments auto-start; PC clock +1 h.
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "opening-comments"
        );
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        sim.advance(30);
        sim.step_pc_clock(3600);
        sim.advance(30);
        assert_eq!(timeline::elapsed_seconds(&st, &sim.now()), 60);
        assert!(timeline::complete_segment(&mut st, sim.now()));
        assert_eq!(st["operation"]["timeline"]["activeItemId"], "p1");
        assert_eq!(st["operation"]["timeline"]["phase"], "ready");

        // Part counts only off-overlay; clock steps -30 min mid-part.
        st["overlay"]["mode"] = json!("part");
        st["overlay"]["selectedPartId"] = json!("p1");
        assert!(timeline::start_part_timer_after_hide(
            &mut st,
            sim.now(),
            "sess"
        ));
        sim.advance(300);
        sim.step_pc_clock(-1800);
        sim.advance(300);
        assert_eq!(timeline::elapsed_seconds(&st, &sim.now()), 600);

        // Card timer ran through both steps untouched: 120+60+200+600.
        tick_once(&mut st, sim.now(), "s");
        assert_eq!(st["timer"]["elapsedSeconds"], 980);

        // Part back on the overlay freezes; off again resumes, and
        // switching to the next part completes it with real elapsed.
        assert!(timeline::set_active_event(
            &mut st,
            "p1",
            Some("ready"),
            true,
            sim.now(),
            "sess"
        ));
        sim.advance(180);
        assert_eq!(timeline::elapsed_seconds(&st, &sim.now()), 600);
        assert!(timeline::set_active_event(
            &mut st,
            "p1",
            Some("running"),
            true,
            sim.now(),
            "sess"
        ));
        sim.advance(60);
        assert_eq!(timeline::elapsed_seconds(&st, &sim.now()), 660);
        assert!(timeline::set_active_event(
            &mut st,
            "p2",
            Some("running"),
            true,
            sim.now(),
            "sess"
        ));
        assert_eq!(
            st["operation"]["timeline"]["actualCompletedSeconds"],
            60 + 200 + 660
        );

        // Pause/resume at a fractional second, 20 cycles: no drift.
        let mut t = json!({"status": "idle", "displayMode": "stopwatch",
            "durationSeconds": 300, "remainingSeconds": 0, "elapsedSeconds": 0, "startedAt": ""});
        timer_start(&mut t, "stopwatch", &sim.now());
        for _ in 0..20 {
            sim.wall_ms += 600;
            sim.mono_ms += 600;
            sim.now();
            timer_pause(&mut t, "stopwatch", &sim.now());
            sim.advance(5); // paused: must not count
            timer_start(&mut t, "stopwatch", &sim.now());
        }
        sim.wall_ms += 400;
        sim.mono_ms += 400;
        sim.now();
        timer_pause(&mut t, "stopwatch", &sim.now());
        assert_eq!(t["elapsedMillis"], 20 * 600 + 400);
        assert_eq!(t["elapsedSeconds"], 12);

        // ±1 min while running preserves the sub-second fraction.
        let mut t = json!({"status": "idle", "displayMode": "timer",
            "durationSeconds": 3600, "remainingSeconds": 3600, "elapsedSeconds": 0, "startedAt": ""});
        timer_start(&mut t, "timer", &sim.now());
        sim.wall_ms += 30_400;
        sim.mono_ms += 30_400;
        sim.now();
        timer_adjust(&mut t, "timer", 60, &sim.now());
        assert_eq!(t["remainingSeconds"], 3630); // 3569.6 + 60, ceil
        sim.wall_ms += 600;
        sim.mono_ms += 600;
        sim.now();
        let mut wrap =
            json!({"timer": t, "settings": {}, "overlay": {"visible": false, "mode": "timer"}});
        tick_once(&mut wrap, sim.now(), "s");
        assert_eq!(wrap["timer"]["remainingSeconds"], 3629);
        assert_eq!(wrap["timer"]["elapsedSeconds"], -29); // 30.4 - 60 + 0.6 = -29 exactly: fraction kept

        // Restarting a finished countdown (waiting / remaining 0) starts
        // from the full duration, not from the stale elapsedMillis.
        for status in ["waiting", "paused", "idle"] {
            let mut t = json!({"status": status, "displayMode": "timer",
                "durationSeconds": 300, "remainingSeconds": 0,
                "elapsedSeconds": 300, "elapsedMillis": 300_400,
                "startedAt": "", "zeroAt": ""});
            timer_start(&mut t, "timer", &sim.now());
            assert_eq!(t["status"], "running", "{status}");
            assert_eq!(t["remainingSeconds"], 300, "{status}");
            assert_eq!(t["elapsedMillis"], 0, "{status}");
            sim.advance(1);
            let mut wrap = json!({"timer": t, "settings": {},
                "overlay": {"visible": false, "mode": "timer"}});
            tick_once(&mut wrap, sim.now(), "s");
            assert_eq!(wrap["timer"]["remainingSeconds"], 299, "{status}");
            assert_eq!(wrap["timer"]["status"], "running", "{status}");
            assert!(
                wrap["timer"]["elapsedMillis"].as_i64().unwrap() >= 1000,
                "{status}: tick keeps elapsedMillis fresh"
            );
        }
        // Paused mid-countdown still resumes from the precise count.
        let mut t = json!({"status": "paused", "displayMode": "timer",
            "durationSeconds": 300, "remainingSeconds": 240,
            "elapsedSeconds": 59, "elapsedMillis": 59_600, "startedAt": ""});
        timer_start(&mut t, "timer", &sim.now());
        assert_eq!(t["elapsedMillis"], 59_600);
    }
}
