//! Phase 2 operation routes: timer, notification, speaker, video/state.
//! Semantics mirror the PowerShell handlers (see docs/API-INVENTORY.md).

use crate::AppState;
use axum::{body::Bytes, extract::State, http::StatusCode, response::IntoResponse, Json};
use serde_json::{json, Value};
use std::sync::Arc;

fn error(message: &str) -> impl IntoResponse {
    (StatusCode::BAD_REQUEST, Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})))
}

fn now_iso() -> String {
    crate::clock::now_iso_frac()
}

fn guid() -> String {
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    format!("{:032x}", nanos ^ (std::process::id() as u128) << 64)
}

fn timer_reset(timer: &mut Value) {
    let duration = timer["durationSeconds"].as_i64().unwrap_or(300);
    timer["status"] = json!("idle");
    timer["remainingSeconds"] = json!(duration);
    timer["elapsedSeconds"] = json!(0);
    timer["startedAt"] = json!("");
    timer["zeroAt"] = json!("");
}

pub async fn timer(State(app): State<Arc<AppState>>, raw: Bytes) -> impl IntoResponse {
    let body: Value = match serde_json::from_slice(&raw) { Ok(v) => v, Err(_) => return error("Corpo da solicitação inválido.").into_response() };
    let action = body["action"].as_str().unwrap_or("reset").to_string();
    let value = body.get("value").cloned();
    // Validate before mutating, mirroring PowerShell error messages.
    match action.as_str() {
        "start" | "pause" | "reset" | "autoCover" => {}
        "displayMode" => {
            if !matches!(value.as_ref().and_then(Value::as_str), Some("timer" | "stopwatch" | "clock")) {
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
    let state = app.store.update(|state| {
        let now = crate::clock::now();
        // Only the first stopwatch start arms the timeline (and shows the
        // cover). Card-timer pause/reset/duration never touch the timeline.
        if action == "start" {
            crate::timeline::start_for_timer(state, now, &guid());
        }
        // Pausing/resetting before the delayed cover appears cancels it.
        if matches!(action.as_str(), "pause" | "reset" | "displayMode" | "setDuration") {
            crate::timeline::cancel_pending_cover(state);
        }
        let timer = &mut state["timer"];
        let mode = timer["displayMode"].as_str().unwrap_or("timer").to_string();
        match action.as_str() {
            "start" => {
                if mode == "clock" {
                    timer["status"] = json!("idle");
                } else {
                    if mode == "timer" {
                        let remaining = timer["remainingSeconds"].as_i64().unwrap_or(0);
                        if timer["status"] == "waiting" || remaining <= 0 {
                            timer["remainingSeconds"] = timer["durationSeconds"].clone();
                        }
                    }
                    // Retroactive startedAt: resume keeps elapsed/remaining.
                    let already = if mode == "stopwatch" {
                        timer["elapsedSeconds"].as_i64().unwrap_or(0)
                    } else {
                        timer["durationSeconds"].as_i64().unwrap_or(0)
                            - timer["remainingSeconds"].as_i64().unwrap_or(0)
                    }.max(0);
                    timer["startedAt"] = json!(crate::clock::iso_frac(
                        &(crate::clock::now() - jiff::SignedDuration::from_secs(already))));
                    timer["zeroAt"] = json!("");
                    timer["status"] = json!("running");
                }
            }
            "pause" => {
                if timer["status"] == "running" {
                    // Consolidate count from startedAt before pausing.
                    if let Some(started) = crate::clock::parse_iso(timer["startedAt"].as_str().unwrap_or("")) {
                        let elapsed = crate::clock::now().timestamp()
                            .duration_since(started.timestamp()).as_secs().max(0);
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
            }
            "reset" => timer_reset(timer),
            "displayMode" => {
                timer["displayMode"] = value.clone().unwrap_or(json!("timer"));
                timer_reset(timer);
            }
            "setDuration" => {
                let v = value.as_ref().and_then(Value::as_i64).unwrap_or(300);
                timer["durationSeconds"] = json!(v);
                timer_reset(timer);
            }
            "adjust" => {
                // Timer.ps1: while running, startedAt shifts with the
                // adjustment or the next tick recomputes from the old
                // anchor and silently undoes it.
                let v = value.as_ref().and_then(Value::as_i64).unwrap_or(0);
                let running = timer["status"] == "running";
                if mode == "stopwatch" {
                    let elapsed = (timer["elapsedSeconds"].as_i64().unwrap_or(0) + v).max(0);
                    timer["elapsedSeconds"] = json!(elapsed);
                    timer["remainingSeconds"] = json!(elapsed);
                    if running {
                        timer["startedAt"] = json!(crate::clock::iso_frac(
                            &(crate::clock::now() - jiff::SignedDuration::from_secs(elapsed))));
                    }
                } else if mode == "timer" {
                    let remaining = (timer["remainingSeconds"].as_i64().unwrap_or(0) + v).max(0);
                    timer["remainingSeconds"] = json!(remaining);
                    if running {
                        let elapsed_base = (timer["durationSeconds"].as_i64().unwrap_or(0)
                            - remaining).max(0);
                        timer["startedAt"] = json!(crate::clock::iso_frac(
                            &(crate::clock::now() - jiff::SignedDuration::from_secs(elapsed_base))));
                    }
                }
            }
            "autoCover" => {
                if let Some(v) = &value {
                    timer["autoCover"] = json!(v.as_bool().unwrap_or(false));
                }
            }
            _ => {}
        }
    }).await;
    Json(json!({"ok": true, "state": state})).into_response()
}

pub async fn notification(State(app): State<Arc<AppState>>, raw: Bytes) -> impl IntoResponse {
    let body: Value = match serde_json::from_slice(&raw) { Ok(v) => v, Err(_) => return error("Corpo da solicitação inválido.").into_response() };
    let message: String = body["message"].as_str().unwrap_or("").trim().chars().take(220).collect();
    if message.is_empty() {
        return error("A notificação precisa ter uma mensagem.").into_response();
    }
    let id_raw: String = body["id"].as_str().unwrap_or("").chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '_' || *c == '-').take(80).collect();
    let entry = json!({
        "id": if id_raw.is_empty() { guid() } else { id_raw },
        "message": message,
        "tone": if body["tone"] == "error" { "error" } else { "info" },
        "code": body["code"].as_str().unwrap_or("").trim(),
        "params": body.get("params").cloned().unwrap_or(json!({})),
        "timestamp": now_iso(),
    });
    let entry_clone = entry.clone();
    app.store.update(|state| {
        let list = state["notifications"].as_array_mut().cloned().unwrap_or_default();
        let mut list: Vec<Value> = list.into_iter().filter(|n| n["id"] != entry_clone["id"]).collect();
        list.push(entry_clone);
        let start = list.len().saturating_sub(100);
        state["notifications"] = Value::Array(list[start..].to_vec());
    }).await;
    Json(json!({"ok": true, "notification": entry})).into_response()
}

pub async fn speaker(State(app): State<Arc<AppState>>, raw: Bytes) -> impl IntoResponse {
    let body: Value = match serde_json::from_slice(&raw) { Ok(v) => v, Err(_) => return error("Corpo da solicitação inválido.").into_response() };
    let is_set = body["action"] == "set";
    let index = body["index"].as_i64();
    if !is_set && !matches!(index, Some(0..=3)) {
        return error("O slot do lower third é inválido.").into_response();
    }
    let state = app.store.update(|state| {
        stop_video(state);
        let overlay = &mut state["overlay"];
        let mut indices: Vec<i64> = if is_set {
            let mut v: Vec<i64> = body["indices"].as_array().map(|a| a.iter()
                .filter_map(Value::as_i64).filter(|i| (0..=3).contains(i)).collect()).unwrap_or_default();
            v.sort_unstable(); v.dedup(); v
        } else {
            let idx = index.unwrap_or(0);
            let mut v: Vec<i64> = overlay["activeSpeakerIndices"].as_array()
                .map(|a| a.iter().filter_map(Value::as_i64).collect()).unwrap_or_default();
            if v.contains(&idx) { v.retain(|i| *i != idx); } else { v.push(idx); }
            v.sort_unstable(); v
        };
        let active = if is_set { *indices.last().unwrap_or(&0) } else { index.unwrap_or(0) };
        overlay["activeSpeakerIndices"] = json!(indices);
        overlay["activeSpeakerIndex"] = json!(active);
        if !indices.is_empty() { overlay["visible"] = json!(false); }
        indices.clear();
    }).await;
    Json(json!({"ok": true, "state": state})).into_response()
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
        "showTitle": false, "sectionKey": "neutral", "partId": ""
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
    let if_none_match = headers.get("if-none-match")
        .and_then(|value| value.to_str().ok()).unwrap_or("");
    if if_none_match == etag || if_none_match == "*" {
        return (StatusCode::NOT_MODIFIED,
            [(axum::http::header::ETAG, etag),
             (axum::http::header::CONTENT_TYPE, "application/json; charset=utf-8".to_string())],
            "").into_response();
    }
    let server_now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis() as i64).unwrap_or(0);
    let mut payload = payload;
    payload["serverNow"] = json!(server_now);
    ([(axum::http::header::ETAG, etag)], Json(payload)).into_response()
}

/// One tick against `state`, mirroring Update-Timer (Timer.ps1) order:
/// timer count / zero (completing the timeline segment) / auto-cover,
/// then preparation-if-due, song sync and song preparation on every tick,
/// whatever the timer status. Returns true when anything changed.
/// Status and timestamps are read from the state passed in, so calling
/// this inside `store.update` revalidates against operator actions
/// (pause/reset) that landed after the snapshot was taken.
fn tick_once(state: &mut Value, now: jiff::ZonedDateTime, session_id: &str) -> bool {
    let mut changed = false;
    let status = state["timer"]["status"].as_str().unwrap_or("").to_string();
    if status == "running" {
        let started = state["timer"]["startedAt"].as_str().unwrap_or("").to_string();
        match crate::clock::parse_iso(&started) {
            Some(started_at) => {
                let elapsed = now.timestamp().duration_since(started_at.timestamp()).as_secs().max(0);
                let mode = state["timer"]["displayMode"].as_str().unwrap_or("timer").to_string();
                let duration = state["timer"]["durationSeconds"].as_i64().unwrap_or(300);
                let remaining = if mode == "stopwatch" { elapsed } else { (duration - elapsed).max(0) };
                if state["timer"]["remainingSeconds"].as_i64() != Some(remaining)
                    || state["timer"]["elapsedSeconds"].as_i64() != Some(elapsed)
                {
                    state["timer"]["remainingSeconds"] = json!(remaining);
                    state["timer"]["elapsedSeconds"] = json!(elapsed);
                    changed = true;
                }
                if remaining <= 0 && mode == "timer" {
                    state["timer"]["status"] = json!("waiting");
                    state["timer"]["zeroAt"] = json!(crate::clock::iso_frac(&now));
                    state["timer"]["startedAt"] = json!("");
                    state["timer"]["remainingSeconds"] = json!(0);
                    state["timer"]["elapsedSeconds"] = json!(elapsed);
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
        let delay = state["settings"]["autoCoverDelaySeconds"].as_i64().unwrap_or(5).clamp(0, 120);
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
    let now_fixed = now;
    changed |= crate::timeline::apply_pending_cover_if_due(state, now_fixed.clone());
    changed |= crate::timeline::apply_preparation_if_due(state, now_fixed.clone(), session_id);
    changed |= crate::timeline::sync_song_with_video(state, now_fixed.clone());
    changed |= crate::timeline::apply_song_preparation(state, now_fixed);
    changed
}

/// Timer tick (250 ms): startedAt is the source of truth; revision bumps
/// only when a displayed second or the timeline changes. The snapshot is
/// preflighted on a clone so idle ticks never write; the real mutation
/// re-runs `tick_once` inside the update lock, revalidating status there.
pub async fn timer_tick(app: Arc<AppState>) {
    let mut interval = tokio::time::interval(std::time::Duration::from_millis(250));
    loop {
        interval.tick().await;
        let now = crate::clock::now();
        let session_id = guid();
        let mut probe = app.store.snapshot().await;
        if !tick_once(&mut probe, now, &session_id) {
            continue;
        }
        app.store.update(|state| {
            tick_once(state, crate::clock::now(), &session_id);
        }).await;
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn waiting_state(auto_cover: Value) -> Value {
        let zero = crate::clock::iso_frac(
            &(crate::clock::now() - jiff::SignedDuration::from_secs(6)));
        json!({
            "timer": {"status": "waiting", "zeroAt": zero, "durationSeconds": 60,
                      "remainingSeconds": 0, "elapsedSeconds": 60, "autoCover": auto_cover},
            "settings": {"autoCoverDelaySeconds": 5},
            "overlay": {"visible": false, "mode": "part", "activeSpeakerIndices": [0]}
        })
    }

    #[test]
    fn auto_cover_after_delay_defaults_on() {
        // Absent autoCover (fresh Rust state) behaves like PS1 default $true.
        for auto_cover in [Value::Null, json!(true)] {
            let mut state = waiting_state(auto_cover);
            if state["timer"]["autoCover"].is_null() {
                state["timer"].as_object_mut().unwrap().remove("autoCover");
            }
            assert!(tick_once(&mut state, crate::clock::now(), "s"));
            assert_eq!(state["overlay"]["visible"], true);
            assert_eq!(state["overlay"]["mode"], "cover");
            assert_eq!(state["timer"]["status"], "idle");
        }
        // Image on air during the wait: auto-cover must not steal it.
        let mut state = waiting_state(json!(true));
        state["overlay"] = json!({"visible": true, "mode": "image", "activeSpeakerIndices": []});
        assert!(tick_once(&mut state, crate::clock::now(), "s"));
        assert_eq!(state["overlay"]["mode"], "image");
        assert_eq!(state["overlay"]["visible"], true);
        assert_eq!(state["timer"]["status"], "idle");
        let mut state = waiting_state(json!(false));
        assert!(tick_once(&mut state, crate::clock::now(), "s"));
        assert_eq!(state["overlay"]["visible"], false);
        // Legacy waiting without zeroAt waits the delay, never jumps.
        let mut state = waiting_state(json!(true));
        state["timer"]["zeroAt"] = json!("");
        assert!(tick_once(&mut state, crate::clock::now(), "s"));
        assert_eq!(state["overlay"]["visible"], false);
        assert_eq!(state["timer"]["status"], "waiting");
        assert!(!state["timer"]["zeroAt"].as_str().unwrap_or("").is_empty());
    }
}
