//! POST /api/action — dispatch mirroring Routes.ps1 + Operation.ps1 +
//! StateUpdates.ps1 (Invoke-PresentationAction / Invoke-SpeakerToggle).
//!
//! Timeline hooks wired to crate::timeline (part/hide/timelineStart/Reset).
//! Left out:
//! - `nextCue` air: no Set-TimelineActiveEvent yet.
//! - Save-State action labels / activity (store has no label parameter yet).
//! - GUIDs are time/pid based, like ops.rs (not random).

use crate::ops::stop_video;
use crate::timeline;
use crate::AppState;
use axum::{
    body::Bytes,
    extract::State,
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

fn ok(state: Value) -> Response {
    Json(json!({"ok": true, "state": state})).into_response()
}

fn guid() -> String {
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    format!("{:032x}", nanos ^ (std::process::id() as u128) << 64)
}

fn parts(state: &Value) -> Vec<Value> {
    state["meeting"]["program"]
        .as_array()
        .map(|a| a.iter().filter(|p| !p.is_null()).cloned().collect())
        .unwrap_or_default()
}

fn part_index(state: &Value, part_id: &str) -> i64 {
    if state["meeting"].is_null() {
        return -1;
    }
    parts(state)
        .iter()
        .position(|p| p["id"].as_str().unwrap_or("") == part_id)
        .map(|i| i as i64)
        .unwrap_or(-1)
}

fn timeline(state: &mut Value) -> &mut Value {
    if !state["operation"].is_object() {
        state["operation"] = json!({});
    }
    if !state["operation"]["timeline"].is_object() {
        state["operation"]["timeline"] = json!({});
    }
    &mut state["operation"]["timeline"]
}

/// Set-OverlayResource: trim + truncate fields, validate QR url.
fn set_resource(state: &mut Value, resource: &Value) -> Result<(), Response> {
    for field in ["label", "title", "subtitle", "url", "caption"] {
        let value = resource[field].as_str().unwrap_or("").trim().to_string();
        let limit = match field {
            "url" => 900,
            "label" | "caption" => 100,
            _ => 180,
        };
        if field == "url"
            && !value.is_empty()
            && !value.starts_with("http://")
            && !value.starts_with("https://")
        {
            return Err(error(
                "O link do código QR deve começar com http:// ou https://.",
            ));
        }
        let truncated: String = value.chars().take(limit).collect();
        state["overlay"]["resource"][field] = json!(truncated);
    }
    Ok(())
}

/// Get-ProgramResource: explicit resourceUrl or study document finder link.
fn program_resource(part: &Value) -> Value {
    let url = part["resourceUrl"].as_str().unwrap_or("");
    if url.starts_with("http://") || url.starts_with("https://") {
        return json!({
            "label": part.get("resourceLabel").cloned().unwrap_or(json!("Material para leitura")),
            "title": part.get("resourceTitle").cloned().unwrap_or_else(|| part["title"].clone()),
            "subtitle": part.get("resourceSubtitle").cloned().unwrap_or(json!("")),
            "url": url,
            "caption": part.get("resourceCaption").cloned().unwrap_or(json!("Leia no site")),
        });
    }
    let study = &part["study"];
    let doc = study["documentId"].as_str().unwrap_or("");
    if !doc.is_empty() && doc.chars().all(|c| c.is_ascii_digit()) {
        let book = study["book"].as_str().unwrap_or("");
        let subtitle = ["chapter", "subject", "title"]
            .iter()
            .filter_map(|f| study[*f].as_str())
            .filter(|s| !s.trim().is_empty())
            .collect::<Vec<_>>()
            .join(" · ");
        return json!({
            "label": "Material para leitura",
            "title": if book.trim().is_empty() { part["title"].clone() } else { json!(book) },
            "subtitle": subtitle,
            "url": format!("https://www.jw.org/finder?srcid=jwlshare&wtlocale=T&prefer=lang&docid={doc}"),
            "caption": "Leia no site",
        });
    }
    json!({})
}

/// POST /api/rehearsal {enabled} — localhost only (auth.rs).
pub async fn rehearsal(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = serde_json::from_slice(&raw).unwrap_or(json!({}));
    let enabled = body["enabled"].as_bool().unwrap_or(false);
    let state = app
        .store
        .update(|state| {
            stop_video(state);
            state["overlay"]["visible"] = json!(false);
            state["overlay"]["activeSpeakerIndices"] = json!([]);
            state["operation"]["rehearsal"] = json!(enabled);
        })
        .await;
    ok(state)
}

pub async fn action(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(v) => v,
        Err(_) => return error("Corpo da solicitação inválido."),
    };
    let name = body["action"].as_str().unwrap_or("").to_string();

    // timer-* -> Invoke-TimerAction with the prefix stripped (Routes.ps1).
    if let Some(stripped) = name.strip_prefix("timer-") {
        let mut delegated = body.clone();
        delegated["action"] = json!(stripped);
        let bytes = Bytes::from(serde_json::to_vec(&delegated).unwrap_or_default());
        return crate::ops::timer(State(app), bytes).await.into_response();
    }

    let snapshot = app.store.snapshot().await;

    match name.as_str() {
        "speaker-toggle" | "toggle-speaker" => {
            // Invoke-SpeakerToggle: stops video first, even on error.
            app.store.update_quiet(stop_video).await;
            let Some(index) = body.get("index").and_then(Value::as_i64) else {
                return error("O slot do lower third não foi informado.");
            };
            if !(0..=3).contains(&index) {
                return error("O slot do lower third deve estar entre 0 e 3.");
            }
            let state = app
                .store
                .update(|state| {
                    let mut active: Vec<i64> = state["overlay"]["activeSpeakerIndices"]
                        .as_array()
                        .map(|a| {
                            a.iter()
                                .filter_map(Value::as_i64)
                                .filter(|i| (0..=3).contains(i))
                                .collect()
                        })
                        .unwrap_or_default();
                    active.sort_unstable();
                    active.dedup();
                    if active.contains(&index) {
                        active.retain(|i| *i != index);
                    } else {
                        active.push(index);
                        active.sort_unstable();
                    }
                    state["overlay"]["activeSpeakerIndices"] = json!(active);
                    state["overlay"]["activeSpeakerIndex"] = json!(index);
                    if !active.is_empty() {
                        state["overlay"]["visible"] = json!(false);
                    }
                })
                .await;
            ok(state)
        }

        "nextCue" => {
            if snapshot["meeting"].is_null() {
                return error("Não há uma reunião carregada.");
            }
            let program = parts(&snapshot);
            if program.is_empty() {
                return error("A reunião não possui partes para avançar.");
            }
            let current = part_index(
                &snapshot,
                snapshot["overlay"]["selectedPartId"].as_str().unwrap_or(""),
            );
            let next = (current + 1).max(0) as usize;
            if next >= program.len() {
                return error("Você já está na última parte da reunião.");
            }
            let next_part = program[next].clone();
            let air = snapshot["settings"]["nextCueBehavior"] == "air";
            let state = app
                .store
                .update(|state| {
                    state["overlay"]["selectedPartId"] = next_part["id"].clone();
                    state["overlay"]["studyMaterialIndex"] = json!(0);
                    let tl = timeline(state);
                    tl["pendingPartId"] = json!("");
                    tl["pendingPrepareAt"] = json!("");
                    if tl["phase"] == "waiting" {
                        tl["phase"] = json!("ready");
                    }
                    if air {
                        stop_video(state);
                        let show_qr = state["settings"]["qrInPartEnabled"] != false
                            && state["settings"]["partQrIds"]
                                .as_array()
                                .map(|ids| ids.iter().any(|id| *id == next_part["id"]))
                                .unwrap_or(false);
                        let resource = if show_qr {
                            program_resource(&next_part)
                        } else {
                            json!({})
                        };
                        let _ = set_resource(state, &resource);
                        state["overlay"]["visible"] = json!(true);
                        state["overlay"]["mode"] = json!("part");
                        state["overlay"]["activePartId"] = next_part["id"].clone();
                        state["overlay"]["activeSpeakerIndices"] = json!([]);
                    }
                })
                .await;
            ok(state)
        }

        "timelineStart" | "timelineReset" => {
            if snapshot["settings"]["timelineEnabled"] == false {
                return error("A linha do tempo está desativada nas configurações.");
            }
            let anchor = body
                .get("partId")
                .and_then(Value::as_str)
                .unwrap_or_else(|| snapshot["overlay"]["selectedPartId"].as_str().unwrap_or(""))
                .to_string();
            if name == "timelineStart" && part_index(&snapshot, &anchor) < 0 {
                return error("Selecione uma parte válida para iniciar a linha do tempo.");
            }
            let state = app
                .store
                .update(|state| {
                    if !state["meeting"].is_null() {
                        timeline::sync_schedule(state, &[], "Comentários iniciais");
                    }
                    if name == "timelineStart" {
                        let expected_id = timeline::next_event(state, &anchor)
                            .map(|e| e["id"].as_str().unwrap_or("").to_string())
                            .unwrap_or_default();
                        let tl = timeline(state);
                        let now_utc = crate::clock::steady_utc_iso_frac();
                        let now_local = crate::clock::steady_now_iso_frac();
                        tl["startedAt"] = json!(now_utc);
                        tl["anchorPartId"] = json!(anchor);
                        tl["sessionId"] = json!(guid());
                        tl["phase"] = json!("running");
                        tl["activeStartedAt"] = json!(now_local);
                        tl["segmentElapsedSeconds"] = json!(0);
                        tl["activeItemId"] = json!(anchor);
                        tl["expectedItemId"] = json!(expected_id);
                        tl["pendingPartId"] = json!("");
                        tl["pendingPrepareAt"] = json!("");
                        tl["lastTransitionAt"] = json!(now_local.to_string());
                    } else {
                        timeline::reset(state);
                    }
                })
                .await;
            ok(state)
        }

        // Invoke-PresentationAction (default branch in Routes.ps1).
        "cover" | "part" | "timer" | "qr" | "speaker" | "hide" => {
            // Stop-ActiveVideo runs before the switch, even on error.
            app.store.update_quiet(stop_video).await;
            if name == "qr"
                && snapshot["overlay"]["resource"]["url"]
                    .as_str()
                    .unwrap_or("")
                    .trim()
                    .is_empty()
            {
                return error("Informe um link válido antes de exibir o código QR.");
            }
            if name == "part" {
                if let Some(resource) = body.get("resource") {
                    // Validate URL before mutating (PS mutates field by field).
                    let url = resource["url"].as_str().unwrap_or("").trim();
                    if !url.is_empty()
                        && !url.starts_with("http://")
                        && !url.starts_with("https://")
                    {
                        return error(
                            "O link do código QR deve começar com http:// ou https://.",
                        );
                    }
                }
            }
            let state = app
                .store
                .update(|state| {
                    stop_video(state);
                    match name.as_str() {
                        "cover" | "timer" | "qr" => {
                            state["overlay"]["visible"] = json!(true);
                            state["overlay"]["mode"] = json!(name);
                            state["overlay"]["activeSpeakerIndices"] = json!([]);
                        }
                        "part" => {
                            let mut valid: Option<Value> = None;
                            if let Some(part_id) = body.get("partId").and_then(Value::as_str) {
                                valid = parts(state)
                                    .into_iter()
                                    .find(|p| p["id"].as_str().unwrap_or("") == part_id);
                                if let Some(part) = &valid {
                                    state["overlay"]["selectedPartId"] = part["id"].clone();
                                    state["overlay"]["activePartId"] = part["id"].clone();
                                    // On the TV the part does not count yet;
                                    // it starts when it leaves the overlay.
                                    let part_id = part["id"].as_str().unwrap_or("").to_string();
                                    timeline::set_active_event(
                                        state, &part_id, Some("ready"), true,
                                        crate::clock::steady_now(), &guid(),
                                    );
                                }
                            }
                            if let Some(resource) = body.get("resource") {
                                let _ = set_resource(state, resource);
                            } else if let Some(part) = &valid {
                                let resource = program_resource(part);
                                let _ = set_resource(state, &resource);
                            }
                            if let Some(index) =
                                body.get("studyMaterialIndex").and_then(Value::as_i64)
                            {
                                state["overlay"]["studyMaterialIndex"] = json!(index.max(0));
                            }
                            state["overlay"]["visible"] = json!(true);
                            state["overlay"]["mode"] = json!("part");
                            state["overlay"]["activeSpeakerIndices"] = json!([]);
                        }
                        "speaker" => {
                            if let Some(index) = body.get("index").and_then(Value::as_i64) {
                                if (0..=3).contains(&index) {
                                    state["overlay"]["activeSpeakerIndex"] = json!(index);
                                    state["overlay"]["activeSpeakerIndices"] = json!([index]);
                                    state["overlay"]["visible"] = json!(false);
                                }
                            }
                        }
                        "hide" => {
                            let previous_mode = state["overlay"]["mode"].as_str().unwrap_or("").to_string();
                            state["overlay"]["visible"] = json!(false);
                            state["overlay"]["activeSpeakerIndices"] = json!([]);
                            let now = crate::clock::steady_now();
                            if previous_mode == "cover" {
                                // Cover removed: opening comments start counting.
                                timeline::start_opening_comments(state, now, &guid());
                            } else if !timeline::start_part_timer_after_hide(state, now.clone(), &guid()) {
                                timeline::schedule_preparation_after_hide(state, now);
                            }
                        }
                        _ => {}
                    }
                })
                .await;
            ok(state)
        }

        _ => {
            // Default branch still stops the video before throwing.
            app.store.update_quiet(stop_video).await;
            error("Ação de apresentação inválida.")
        }
    }
}
