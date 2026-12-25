//! POST /api/action — dispatch mirroring Routes.ps1 + Operation.ps1 +
//! StateUpdates.ps1 (Invoke-PresentationAction / Invoke-SpeakerToggle).
//!
//! Every action runs through `apply_action` inside the store lock
//! (`update_if`): validation reads the locked state (no stale snapshot
//! races for nextCue/part/cover/qr) and happens BEFORE any mutation, so
//! an error never stops the video nor touches the overlay — `stop_video`
//! only runs on the success path. `select` only changes the selected
//! part (remote Anterior/preview): no air, no video stop, no timeline.
//!
//! Left out:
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

const PART_NOT_FOUND: &str = "A parte informada não existe na reunião carregada.";
const QR_URL_INVALID: &str = "O link do código QR deve começar com http:// ou https://.";

fn error(message: &str) -> Response {
    (
        StatusCode::BAD_REQUEST,
        Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})),
    )
        .into_response()
}

fn ok(state: Value) -> Response {
    let revision = state["revision"].as_i64().unwrap_or(0);
    Json(crate::store::ack_body(&state, None, false, revision, false)).into_response()
}

fn guid() -> String {
    crate::ids::guid()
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

fn find_part(state: &Value, part_id: &str) -> Option<Value> {
    parts(state)
        .into_iter()
        .find(|p| p["id"].as_str().unwrap_or("") == part_id)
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

/// A resource is valid when absent/null (clears the fields, as before),
/// an object, and its url is empty or http(s). Checked before mutating.
fn validate_resource(resource: &Value) -> Result<(), &'static str> {
    if resource.is_null() {
        return Ok(());
    }
    if !resource.is_object() {
        return Err("O recurso informado é inválido.");
    }
    let url = resource["url"].as_str().unwrap_or("").trim();
    if !url.is_empty() && !url.starts_with("http://") && !url.starts_with("https://") {
        return Err(QR_URL_INVALID);
    }
    Ok(())
}

/// Set-OverlayResource: trim + truncate fields, validate QR url first so
/// an invalid resource mutates nothing.
fn set_resource(state: &mut Value, resource: &Value) -> Result<(), &'static str> {
    validate_resource(resource)?;
    for field in ["label", "title", "subtitle", "url", "caption"] {
        let value = resource[field].as_str().unwrap_or("").trim().to_string();
        let limit = match field {
            "url" => 900,
            "label" | "caption" => 100,
            _ => 180,
        };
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

fn speaker_index(body: &Value) -> Result<i64, &'static str> {
    let Some(index) = body.get("index").and_then(Value::as_i64) else {
        return Err("O slot do lower third não foi informado.");
    };
    if !(0..=3).contains(&index) {
        return Err("O slot do lower third deve estar entre 0 e 3.");
    }
    Ok(index)
}

/// Apply one action to the locked state. On `Err` the state is exactly as
/// it was (validation precedes every mutation, `stop_video` included);
/// the caller relies on this because `update_if` declining does not roll
/// back in-place writes.
fn apply_action(state: &mut Value, body: &Value) -> Result<(), &'static str> {
    let name = body["action"].as_str().unwrap_or("");
    match name {
        "speaker-toggle" | "toggle-speaker" => {
            let index = speaker_index(body)?;
            // Blank slot never airs; hiding never stops the video —
            // only a card entering the air takes the scene.
            let (active, newly_aired) = crate::ops::speaker_air_indices(state, None, Some(index));
            if newly_aired {
                stop_video(state);
            }
            state["overlay"]["activeSpeakerIndices"] = json!(active);
            state["overlay"]["activeSpeakerIndex"] = json!(index);
            if !active.is_empty() {
                state["overlay"]["visible"] = json!(false);
            }
            Ok(())
        }

        // Cancel an armed automation (pending cover / pending prepare)
        // without touching the running segment or what is on air.
        "cancelPendingAutomation" => {
            match body.get("kind").and_then(Value::as_str) {
                Some("cover") => timeline::cancel_pending_cover(state),
                Some("prepare") => {
                    let tl = timeline(state);
                    tl["pendingPartId"] = json!("");
                    tl["pendingPrepareAt"] = json!("");
                    if tl["phase"] == "waiting" {
                        tl["phase"] = json!("ready");
                    }
                }
                _ => return Err("Automação inválida."),
            }
            Ok(())
        }

        // Remote Anterior/preview: select only — never airs the part,
        // stops the video or moves the timeline.
        "select" => {
            let Some(part_id) = body
                .get("partId")
                .and_then(Value::as_str)
                .filter(|id| !id.is_empty())
            else {
                return Err("Informe a parte a selecionar.");
            };
            let part = find_part(state, part_id).ok_or(PART_NOT_FOUND)?;
            state["overlay"]["selectedPartId"] = part["id"].clone();
            state["overlay"]["studyMaterialIndex"] = json!(0);
            Ok(())
        }

        "nextCue" => {
            // Next part is decided from the locked state, not a snapshot
            // taken before the lock (a concurrent select/part wins).
            if state["meeting"].is_null() {
                return Err("Não há uma reunião carregada.");
            }
            let program = parts(state);
            if program.is_empty() {
                return Err("A reunião não possui partes para avançar.");
            }
            let current = part_index(
                state,
                state["overlay"]["selectedPartId"].as_str().unwrap_or(""),
            );
            let next = (current + 1).max(0) as usize;
            if next >= program.len() {
                return Err("Você já está na última parte da reunião.");
            }
            let next_part = program[next].clone();
            let air = state["settings"]["nextCueBehavior"] == "air";
            state["overlay"]["selectedPartId"] = next_part["id"].clone();
            state["overlay"]["studyMaterialIndex"] = json!(0);
            if air {
                stop_video(state);
                // On air like the `part` path: timeline moves to the part
                // in `ready` (it counts once it leaves the overlay).
                let next_id = next_part["id"].as_str().unwrap_or("").to_string();
                if !timeline::set_active_event(
                    state,
                    &next_id,
                    Some("ready"),
                    true,
                    crate::clock::steady_now(),
                    &guid(),
                ) {
                    let tl = timeline(state);
                    tl["pendingPartId"] = json!("");
                    tl["pendingPrepareAt"] = json!("");
                    if tl["phase"] == "waiting" {
                        tl["phase"] = json!("ready");
                    }
                }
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
            } else {
                let tl = timeline(state);
                tl["pendingPartId"] = json!("");
                tl["pendingPrepareAt"] = json!("");
                if tl["phase"] == "waiting" {
                    tl["phase"] = json!("ready");
                }
            }
            Ok(())
        }

        "timelineOpeningStart" => {
            if state["settings"]["timelineEnabled"] == false {
                return Err("A linha do tempo está desativada nas configurações.");
            }
            if state["meeting"].is_null() {
                return Err("Não há uma reunião carregada.");
            }
            if !timeline::start_opening_comments_manual(state, crate::clock::steady_now(), &guid())
            {
                return Err("Comentários iniciais indisponíveis agora.");
            }
            Ok(())
        }

        "timelineClosingStart" => {
            if state["settings"]["timelineEnabled"] == false {
                return Err("A linha do tempo está desativada nas configurações.");
            }
            if state["meeting"].is_null() {
                return Err("Não há uma reunião carregada.");
            }
            if !timeline::start_closing_comments(state, crate::clock::steady_now(), &guid()) {
                return Err("Comentários finais só depois do estudo bíblico.");
            }
            Ok(())
        }

        "timelineStart" | "timelineReset" => {
            if state["settings"]["timelineEnabled"] == false {
                return Err("A linha do tempo está desativada nas configurações.");
            }
            let anchor = body
                .get("partId")
                .and_then(Value::as_str)
                .unwrap_or_else(|| state["overlay"]["selectedPartId"].as_str().unwrap_or(""))
                .to_string();
            if name == "timelineStart" && part_index(state, &anchor) < 0 {
                return Err("Selecione uma parte válida para iniciar a linha do tempo.");
            }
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
                tl["insertion"] = Value::Null;
                tl["lastTransitionAt"] = json!(now_local.to_string());
            } else {
                timeline::reset(state);
            }
            Ok(())
        }

        // Invoke-PresentationAction (default branch in Routes.ps1).
        "cover" | "part" | "timer" | "qr" | "speaker" | "hide" => {
            // Validate everything against the locked state first; only
            // the success path below stops the video.
            let mut valid: Option<Value> = None;
            let mut speaker: Option<i64> = None;
            match name {
                "qr" => {
                    // Bloco 28: o app remoto não pode POST /api/state
                    // (localhost-only), então o resource vem no corpo da
                    // própria ação, atômico — igual "part" já fazia.
                    if let Some(resource) = body.get("resource") {
                        validate_resource(resource)?;
                        // Resource presente sem URL válida não pode
                        // apagar o salvo e pôr QR em branco no ar.
                        let url = resource["url"].as_str().unwrap_or("").trim();
                        if !url.starts_with("http://") && !url.starts_with("https://") {
                            return Err("Informe um link válido antes de exibir o código QR.");
                        }
                    }
                    let effective_url = body
                        .get("resource")
                        .and_then(|r| r["url"].as_str())
                        .map(str::trim)
                        .filter(|u| !u.is_empty())
                        .unwrap_or_else(|| {
                            state["overlay"]["resource"]["url"]
                                .as_str()
                                .unwrap_or("")
                                .trim()
                        });
                    if effective_url.is_empty() {
                        return Err("Informe um link válido antes de exibir o código QR.");
                    }
                }
                "part" => {
                    // partId informed but unknown is an error, never the
                    // stale part; no partId airs the selected one.
                    match body.get("partId") {
                        None | Some(Value::Null) => {}
                        Some(value) => {
                            let Some(part_id) = value.as_str().filter(|id| !id.is_empty()) else {
                                return Err(PART_NOT_FOUND);
                            };
                            valid = Some(find_part(state, part_id).ok_or(PART_NOT_FOUND)?);
                        }
                    }
                    if let Some(resource) = body.get("resource") {
                        validate_resource(resource)?;
                    }
                }
                "speaker" => speaker = Some(speaker_index(body)?),
                "cover" => {
                    if let Some(value) = body.get("coverDisplay") {
                        match value.as_str() {
                            Some("cover-yeartext" | "cover" | "yeartext") => {}
                            _ => return Err("Exibição da capa inválida."),
                        }
                    }
                }
                _ => {}
            }

            // Arrow browsing while a part is on air: swap what is
            // shown only. Timeline accounting (active/expected/anchor,
            // booked or completed segments) must not move.
            let display_only = name == "part"
                && body.get("displayOnly").and_then(Value::as_bool) == Some(true)
                && state["overlay"]["visible"] == true
                && state["overlay"]["mode"] == "part"
                && valid.is_some();
            if !display_only {
                stop_video(state);
            }
            match name {
                "cover" | "timer" | "qr" => {
                    state["overlay"]["visible"] = json!(true);
                    state["overlay"]["mode"] = json!(name);
                    state["overlay"]["activeSpeakerIndices"] = json!([]);
                    if name == "qr" {
                        if let Some(resource) = body.get("resource") {
                            let _ = set_resource(state, resource);
                        }
                        if let Some(index) = body.get("studyMaterialIndex").and_then(Value::as_i64)
                        {
                            state["overlay"]["studyMaterialIndex"] = json!(index.max(0));
                        }
                    }
                    if name == "cover" {
                        // Transient quick-action variant; absent = the
                        // configured default (settings.coverDisplayMode).
                        match body.get("coverDisplay").and_then(Value::as_str) {
                            Some(value) => state["overlay"]["coverDisplay"] = json!(value),
                            None => {
                                if let Some(overlay) = state["overlay"].as_object_mut() {
                                    overlay.remove("coverDisplay");
                                }
                            }
                        }
                    }
                }
                "part" => {
                    if let Some(part) = &valid {
                        state["overlay"]["selectedPartId"] = part["id"].clone();
                        state["overlay"]["activePartId"] = part["id"].clone();
                        // On the TV the part does not count yet;
                        // it starts when it leaves the overlay.
                        let part_id = part["id"].as_str().unwrap_or("").to_string();
                        if display_only {
                            // Atualizar over an insertion retargets the
                            // inserted part; the paused return segment
                            // and its clock stay exactly as frozen.
                            // Atualizar back to the return part itself
                            // ends the insertion (frozen elapsed kept).
                            if let Some(record) = timeline::insertion(state) {
                                if record["returnItemId"].as_str() == Some(part_id.as_str()) {
                                    timeline::set_active_event(
                                        state,
                                        &part_id,
                                        Some("ready"),
                                        true,
                                        crate::clock::steady_now(),
                                        &guid(),
                                    );
                                } else {
                                    timeline::begin_part_insertion(
                                        state,
                                        &part_id,
                                        crate::clock::steady_now(),
                                    );
                                }
                            }
                        } else if timeline::begin_part_insertion(
                            state,
                            &part_id,
                            crate::clock::steady_now(),
                        ) {
                            // Insertion over a counting segment: pause
                            // the card stopwatch too, resume it when
                            // the inserted part is hidden again.
                            if state["timer"]["status"] == "running" {
                                let mode = state["timer"]["displayMode"]
                                    .as_str()
                                    .unwrap_or("timer")
                                    .to_string();
                                if mode != "clock" {
                                    let now = crate::clock::steady_now();
                                    crate::ops::timer_pause(&mut state["timer"], &mode, &now);
                                    state["operation"]["timeline"]["insertion"]
                                        ["cardTimerPaused"] = json!(true);
                                }
                            }
                        } else {
                            // Normal show / advance to the expected next
                            // part (completes the counting segment with
                            // its real elapsed — no waiting for the
                            // planned time to end).
                            timeline::set_active_event(
                                state,
                                &part_id,
                                Some("ready"),
                                true,
                                crate::clock::steady_now(),
                                &guid(),
                            );
                        }
                    }
                    if let Some(resource) = body.get("resource") {
                        let _ = set_resource(state, resource);
                    } else if let Some(part) = &valid {
                        let resource = program_resource(part);
                        let _ = set_resource(state, &resource);
                    }
                    if let Some(index) = body.get("studyMaterialIndex").and_then(Value::as_i64) {
                        state["overlay"]["studyMaterialIndex"] = json!(index.max(0));
                    }
                    state["overlay"]["visible"] = json!(true);
                    state["overlay"]["mode"] = json!("part");
                    state["overlay"]["activeSpeakerIndices"] = json!([]);
                }
                "speaker" => {
                    // A hidden song's frozen time is booked before the
                    // lower third takes over; it must not vanish.
                    timeline::book_frozen_segment(state, crate::clock::steady_now(), true);
                    let index = speaker.unwrap_or(0);
                    state["overlay"]["activeSpeakerIndex"] = json!(index);
                    state["overlay"]["activeSpeakerIndices"] = json!([index]);
                    state["overlay"]["visible"] = json!(false);
                }
                "hide" => {
                    let previous_mode = state["overlay"]["mode"].as_str().unwrap_or("").to_string();
                    let hidden_part_id = if previous_mode == "part" {
                        state["overlay"]["activePartId"]
                            .as_str()
                            .filter(|id| !id.is_empty())
                            .unwrap_or_else(|| {
                                state["overlay"]["selectedPartId"].as_str().unwrap_or("")
                            })
                            .to_string()
                    } else {
                        String::new()
                    };
                    state["overlay"]["visible"] = json!(false);
                    state["overlay"]["activeSpeakerIndices"] = json!([]);
                    if let Some(overlay) = state["overlay"].as_object_mut() {
                        overlay.remove("coverDisplay");
                    }
                    let now = crate::clock::steady_now();
                    if let Some(record) = timeline::finish_part_insertion(state, now.clone()) {
                        // Inserted part hidden (or cover/media shown
                        // over it hidden): back to the same part,
                        // segment + card stopwatch resume where paused.
                        timeline::resume_insertion_card_timer(state, &record, &now);
                    } else if previous_mode == "cover" {
                        // Cover removed: opening comments start counting.
                        timeline::start_opening_comments(state, now, &guid());
                    } else {
                        if !timeline::start_part_timer_after_hide(state, now.clone(), &guid()) {
                            timeline::schedule_preparation_after_hide(state, now);
                        }
                        // Next step selected at once (all clients agree);
                        // showing it does not wait for this part's time.
                        timeline::select_next_after_hide(state, &hidden_part_id);
                    }
                }
                _ => {}
            }
            Ok(())
        }

        _ => Err("Ação de apresentação inválida."),
    }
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

pub async fn action(
    State(app): State<Arc<AppState>>,
    headers: axum::http::HeaderMap,
    raw: Bytes,
) -> Response {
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
        return crate::ops::timer(State(app), headers, bytes)
            .await
            .into_response();
    }

    // One locked pass: apply_action validates against the current state
    // and only mutates on success, so declining here leaves no trace
    // (no revision bump, publish or persist, video untouched).
    let mut failure: Option<&'static str> = None;
    let command_id = crate::store::command_id_from(&body, &headers);
    let outcome =
        app.store
            .update_command_if("action", command_id.as_deref(), |state| match apply_action(
                state, &body,
            ) {
                Ok(()) => true,
                Err(message) => {
                    failure = Some(message);
                    false
                }
            })
            .await;
    match failure {
        Some(message) => error(message),
        None => Json(crate::store::ack_body(
            &outcome.state,
            command_id.as_deref(),
            outcome.duplicate,
            outcome.applied_revision,
            crate::store::compact_ack(&body),
        ))
        .into_response(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Video playing on air, p1 selected/active, QR resource without link.
    fn fixture() -> Value {
        let mut state = json!({
            "settings": {"nextCueBehavior": "preview", "timelineEnabled": true,
                "qrInPartEnabled": true, "partQrIds": []},
            "overlay": {"visible": true, "mode": "video",
                "selectedPartId": "p1", "activePartId": "p1",
                "studyMaterialIndex": 3, "activeSpeakerIndices": [],
                "resource": {"label": "", "title": "", "subtitle": "",
                    "url": "", "caption": ""},
                "video": {"url": "/cache/song.mp4", "title": "Cântico",
                    "playing": true, "status": "playing", "volume": 80,
                    "sessionId": "vid1", "currentTime": 42}},
            "meeting": {"type": "midweek", "openingCommentsSeconds": 60,
                "program": [
                    {"id": "p1", "title": "1. Tesouros", "duration": 600},
                    {"id": "p2", "title": "2. Joias", "duration": 600},
                    {"id": "p3", "title": "Estudo", "duration": 3600}]},
            "operation": {},
        });
        timeline::sync_schedule(&mut state, &[], "Comentários iniciais");
        state
    }

    #[test]
    fn qr_with_resource_in_body_airs_atomically() {
        // App remoto (operate) não grava resource via /api/state;
        // a ação qr carrega o resource e põe no ar de uma vez.
        let mut state = fixture();
        apply_action(
            &mut state,
            &json!({"action": "qr", "studyMaterialIndex": 2,
                "resource": {"label": "Material", "title": "Leitura",
                    "subtitle": "", "url": "https://exemplo.org/qr",
                    "caption": "Leia"}}),
        )
        .unwrap();
        assert_eq!(state["overlay"]["visible"], true);
        assert_eq!(state["overlay"]["mode"], "qr");
        assert_eq!(
            state["overlay"]["resource"]["url"],
            "https://exemplo.org/qr"
        );
        assert_eq!(state["overlay"]["resource"]["title"], "Leitura");
        assert_eq!(state["overlay"]["studyMaterialIndex"], 2);
        // Resource vazio com URL já salva: erro, nada apaga.
        let before = state.clone();
        assert!(apply_action(
            &mut state,
            &json!({"action": "qr", "resource": {"url": ""}}),
        )
        .is_err());
        assert_eq!(state, before);
    }

    #[test]
    fn errors_leave_state_and_video_untouched() {
        let bodies = [
            json!({"action": "speaker-toggle"}),
            json!({"action": "speaker-toggle", "index": 9}),
            json!({"action": "speaker", "index": -1}),
            json!({"action": "qr"}),
            json!({"action": "qr", "resource": {"url": "ftp://exemplo"}}),
            json!({"action": "qr", "resource": {"url": "  "}}),
            json!({"action": "part", "partId": "p2",
                "resource": {"url": "ftp://exemplo", "label": "x"}}),
            json!({"action": "part", "partId": "p2", "resource": "x"}),
            json!({"action": "part", "partId": "nope"}),
            json!({"action": "part", "partId": ""}),
            json!({"action": "part", "partId": 123}),
            json!({"action": "select"}),
            json!({"action": "select", "partId": "nope"}),
            json!({"action": "bogus"}),
            json!({"action": ""}),
        ];
        for body in bodies {
            let mut state = fixture();
            let before = state.clone();
            assert!(apply_action(&mut state, &body).is_err(), "{body}");
            assert_eq!(state, before, "error mutated state: {body}");
            assert_eq!(state["overlay"]["video"]["playing"], true);
        }
        // nextCue on the last part / without a meeting: also no mutation.
        let mut state = fixture();
        state["overlay"]["selectedPartId"] = json!("p3");
        let before = state.clone();
        assert!(apply_action(&mut state, &json!({"action": "nextCue"})).is_err());
        assert_eq!(state, before);
        let mut state = fixture();
        state["meeting"] = Value::Null;
        let before = state.clone();
        assert!(apply_action(&mut state, &json!({"action": "nextCue"})).is_err());
        assert_eq!(state, before);
    }

    #[test]
    fn cancel_pending_automation_never_touches_segment() {
        let mut state = fixture();
        let tl = &mut state["operation"]["timeline"];
        tl["phase"] = json!("running");
        tl["activeItemId"] = json!("p1");
        tl["segmentElapsedSeconds"] = json!(120);
        tl["pendingCoverAt"] = json!("2026-12-19T19:00:05-03:00");
        tl["pendingPartId"] = json!("p2");
        tl["pendingPrepareAt"] = json!("2026-12-19T19:01:00-03:00");
        let overlay = state["overlay"].clone();
        apply_action(
            &mut state,
            &json!({"action": "cancelPendingAutomation", "kind": "cover"}),
        )
        .unwrap();
        assert_eq!(state["operation"]["timeline"]["pendingCoverAt"], "");
        assert_eq!(state["operation"]["timeline"]["pendingPartId"], "p2");
        apply_action(
            &mut state,
            &json!({"action": "cancelPendingAutomation", "kind": "prepare"}),
        )
        .unwrap();
        let tl = &state["operation"]["timeline"];
        assert_eq!(tl["pendingPartId"], "");
        assert_eq!(tl["pendingPrepareAt"], "");
        // Running segment and air are exactly as before.
        assert_eq!(tl["phase"], "running");
        assert_eq!(tl["activeItemId"], "p1");
        assert_eq!(tl["segmentElapsedSeconds"], 120);
        assert_eq!(state["overlay"], overlay);
        // Invalid kind: error, no mutation.
        let before = state.clone();
        assert!(apply_action(
            &mut state,
            &json!({"action": "cancelPendingAutomation", "kind": "bogus"})
        )
        .is_err());
        assert_eq!(state, before);
    }

    #[test]
    fn part_without_part_id_airs_selected_and_success_stops_video() {
        let mut state = fixture();
        apply_action(&mut state, &json!({"action": "part"})).unwrap();
        assert_eq!(state["overlay"]["selectedPartId"], "p1");
        assert_eq!(state["overlay"]["visible"], true);
        assert_eq!(state["overlay"]["mode"], "part");
        assert_eq!(state["overlay"]["video"]["url"], "");
        assert_eq!(state["overlay"]["video"]["playing"], false);
    }

    #[test]
    fn part_with_valid_id_moves_timeline_to_ready() {
        let mut state = fixture();
        apply_action(&mut state, &json!({"action": "part", "partId": "p2"})).unwrap();
        assert_eq!(state["overlay"]["selectedPartId"], "p2");
        assert_eq!(state["overlay"]["activePartId"], "p2");
        assert_eq!(state["operation"]["timeline"]["activeItemId"], "p2");
        assert_eq!(state["operation"]["timeline"]["phase"], "ready");
    }

    #[test]
    fn display_only_part_swap_never_moves_timeline() {
        let mut state = fixture();
        // p1 on air and counting in the timeline.
        apply_action(&mut state, &json!({"action": "part", "partId": "p1"})).unwrap();
        state["operation"]["timeline"]["phase"] = json!("running");
        state["operation"]["timeline"]["segmentElapsedSeconds"] = json!(120);
        let operation = state["operation"].clone();
        // Arrow to p2, then p3: display swaps, accounting untouched.
        apply_action(
            &mut state,
            &json!({"action": "part", "partId": "p2",
            "displayOnly": true}),
        )
        .unwrap();
        assert_eq!(state["overlay"]["activePartId"], "p2");
        assert_eq!(state["overlay"]["mode"], "part");
        assert_eq!(state["operation"], operation);
        apply_action(
            &mut state,
            &json!({"action": "part", "partId": "p3",
            "displayOnly": true}),
        )
        .unwrap();
        assert_eq!(state["overlay"]["activePartId"], "p3");
        assert_eq!(state["operation"], operation);
        // Without a part on air, displayOnly is a normal air action.
        state["overlay"]["visible"] = json!(false);
        apply_action(
            &mut state,
            &json!({"action": "part", "partId": "p2",
            "displayOnly": true}),
        )
        .unwrap();
        assert_eq!(state["operation"]["timeline"]["activeItemId"], "p2");
        assert_eq!(state["operation"]["timeline"]["phase"], "ready");
    }

    #[test]
    fn select_only_selects() {
        let mut state = fixture();
        let operation = state["operation"].clone();
        apply_action(&mut state, &json!({"action": "select", "partId": "p2"})).unwrap();
        assert_eq!(state["overlay"]["selectedPartId"], "p2");
        assert_eq!(state["overlay"]["studyMaterialIndex"], 0);
        // Nothing airs, the video keeps playing, timeline does not move.
        assert_eq!(state["overlay"]["activePartId"], "p1");
        assert_eq!(state["overlay"]["visible"], true);
        assert_eq!(state["overlay"]["mode"], "video");
        assert_eq!(state["overlay"]["video"]["url"], "/cache/song.mp4");
        assert_eq!(state["overlay"]["video"]["playing"], true);
        assert_eq!(state["operation"], operation);
    }

    #[test]
    fn next_cue_preview_prepares_without_air_or_video_stop() {
        let mut state = fixture();
        // Selection already moved (concurrent select): next is decided
        // from the current state inside the lock, so p2 -> p3, not p2.
        state["overlay"]["selectedPartId"] = json!("p2");
        apply_action(&mut state, &json!({"action": "nextCue"})).unwrap();
        assert_eq!(state["overlay"]["selectedPartId"], "p3");
        assert_eq!(state["overlay"]["activePartId"], "p1");
        assert_eq!(state["overlay"]["mode"], "video");
        assert_eq!(state["overlay"]["video"]["playing"], true);
    }

    #[test]
    fn next_cue_air_airs_part_and_moves_timeline_to_ready() {
        let mut state = fixture();
        state["settings"]["nextCueBehavior"] = json!("air");
        apply_action(&mut state, &json!({"action": "nextCue"})).unwrap();
        assert_eq!(state["overlay"]["selectedPartId"], "p2");
        assert_eq!(state["overlay"]["activePartId"], "p2");
        assert_eq!(state["overlay"]["visible"], true);
        assert_eq!(state["overlay"]["mode"], "part");
        assert_eq!(state["overlay"]["video"]["url"], "");
        assert_eq!(state["overlay"]["video"]["playing"], false);
        assert_eq!(state["operation"]["timeline"]["activeItemId"], "p2");
        assert_eq!(state["operation"]["timeline"]["phase"], "ready");
    }
    /// p1 shown, hidden (counting), next auto-selected by the backend.
    fn counting_p1() -> Value {
        let mut state = fixture();
        state["timer"] = json!({"status": "idle", "displayMode": "stopwatch",
            "durationSeconds": 600, "elapsedSeconds": 0, "elapsedMillis": 0,
            "remainingSeconds": 600, "startedAt": ""});
        apply_action(&mut state, &json!({"action": "part", "partId": "p1"})).unwrap();
        apply_action(&mut state, &json!({"action": "hide"})).unwrap();
        assert_eq!(state["operation"]["timeline"]["phase"], "running");
        assert_eq!(state["operation"]["timeline"]["activeItemId"], "p1");
        state
    }

    #[test]
    fn hide_auto_selects_next_and_showing_it_advances_without_waiting() {
        let mut state = counting_p1();
        // Hide already selected the next part (backend, all clients).
        assert_eq!(state["overlay"]["selectedPartId"], "p2");
        // Show the next part while p1 still has planned time left:
        // p1 completes with its real elapsed, p2 airs ready.
        apply_action(&mut state, &json!({"action": "part", "partId": "p2"})).unwrap();
        let tl = &state["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "p2");
        assert_eq!(tl["phase"], "ready");
        assert!(tl["completedItemIds"]
            .as_array()
            .unwrap()
            .iter()
            .any(|id| id == "p1"));
        assert!(tl["insertion"].is_null());
        // Hiding p2 starts its clock and selects p3.
        apply_action(&mut state, &json!({"action": "hide"})).unwrap();
        assert_eq!(state["operation"]["timeline"]["phase"], "running");
        assert_eq!(state["operation"]["timeline"]["activeItemId"], "p2");
        assert_eq!(state["overlay"]["selectedPartId"], "p3");
    }

    #[test]
    fn inserted_part_pauses_segment_and_card_timer_and_hide_returns() {
        let mut state = counting_p1();
        // p1 counted 120 s; card stopwatch running alongside.
        let tl = &mut state["operation"]["timeline"];
        tl["segmentElapsedSeconds"] = json!(120);
        tl["activeStartedAt"] = json!(crate::clock::steady_now_iso_frac());
        state["timer"]["status"] = json!("running");
        state["timer"]["startedAt"] = json!(crate::clock::steady_now_iso_frac());
        state["timer"]["elapsedSeconds"] = json!(120);
        state["timer"]["elapsedMillis"] = json!(120000);
        // Insert p3 from the Parts card (expected next is p2).
        apply_action(&mut state, &json!({"action": "part", "partId": "p3"})).unwrap();
        let tl = &state["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "p3");
        assert_eq!(tl["phase"], "ready");
        assert_eq!(tl["insertion"]["returnItemId"], "p1");
        assert_eq!(tl["insertion"]["insertedItemId"], "p3");
        assert!(tl["insertion"]["segmentElapsedSeconds"].as_i64().unwrap() >= 120);
        assert!(
            !tl["completedItemIds"]
                .as_array()
                .unwrap()
                .iter()
                .any(|id| id == "p1"),
            "insertion must not complete the paused segment"
        );
        assert_eq!(state["timer"]["status"], "paused", "card stopwatch pauses");
        // Hide the inserted part: same part back, clocks resume.
        apply_action(&mut state, &json!({"action": "hide"})).unwrap();
        let tl = &state["operation"]["timeline"];
        assert!(tl["insertion"].is_null());
        assert_eq!(tl["activeItemId"], "p1");
        assert_eq!(tl["phase"], "running");
        assert!(tl["segmentElapsedSeconds"].as_i64().unwrap() >= 120);
        assert_eq!(state["overlay"]["selectedPartId"], "p1");
        assert_eq!(
            state["timer"]["status"], "running",
            "card stopwatch resumes"
        );
    }
    /// counting p1 (120 s, card timer running) + p3 inserted over it.
    fn inserted_p3() -> Value {
        let mut state = counting_p1();
        let tl = &mut state["operation"]["timeline"];
        tl["segmentElapsedSeconds"] = json!(120);
        tl["activeStartedAt"] = json!(crate::clock::steady_now_iso_frac());
        state["timer"]["status"] = json!("running");
        state["timer"]["startedAt"] = json!(crate::clock::steady_now_iso_frac());
        state["timer"]["elapsedSeconds"] = json!(120);
        state["timer"]["elapsedMillis"] = json!(120000);
        apply_action(&mut state, &json!({"action": "part", "partId": "p3"})).unwrap();
        assert_eq!(
            state["operation"]["timeline"]["insertion"]["returnItemId"],
            "p1"
        );
        assert_eq!(state["timer"]["status"], "paused");
        state
    }

    #[test]
    fn insertion_escapes_never_leave_a_zombie() {
        // Show the return part itself: insertion ends, frozen kept.
        let mut state = inserted_p3();
        apply_action(&mut state, &json!({"action": "part", "partId": "p1"})).unwrap();
        let tl = &state["operation"]["timeline"];
        assert!(tl["insertion"].is_null(), "return part ends insertion");
        assert_eq!(tl["activeItemId"], "p1");
        assert_eq!(tl["phase"], "ready");
        assert!(tl["segmentElapsedSeconds"].as_i64().unwrap() >= 120);
        assert!(
            !tl["completedItemIds"]
                .as_array()
                .unwrap()
                .iter()
                .any(|id| id == "p1"),
            "returning must not book the paused segment"
        );
        assert_eq!(state["timer"]["status"], "running", "card timer resumes");
        // Hide it: counts again from the frozen elapsed.
        apply_action(&mut state, &json!({"action": "hide"})).unwrap();
        assert_eq!(state["operation"]["timeline"]["phase"], "running");
        assert_eq!(state["operation"]["timeline"]["activeItemId"], "p1");

        // Cover over the inserted part, then hide: still returns.
        let mut state = inserted_p3();
        apply_action(&mut state, &json!({"action": "cover"})).unwrap();
        apply_action(&mut state, &json!({"action": "hide"})).unwrap();
        let tl = &state["operation"]["timeline"];
        assert!(tl["insertion"].is_null());
        assert_eq!(tl["activeItemId"], "p1");
        assert_eq!(tl["phase"], "running");
        assert_eq!(state["timer"]["status"], "running");

        // Move on to the expected next part: paused segment is
        // booked with its frozen elapsed, insertion cleared.
        let mut state = inserted_p3();
        // Retargeting to p2 keeps the insertion; advancing the
        // timeline itself (set_active_event, e.g. song/nextCue-air)
        // abandons it with booking.
        assert!(timeline::set_active_event(
            &mut state,
            "p2",
            Some("ready"),
            true,
            crate::clock::steady_now(),
            "sess-test",
        ));
        let tl = &state["operation"]["timeline"];
        assert!(tl["insertion"].is_null());
        assert_eq!(tl["activeItemId"], "p2");
        assert!(
            tl["completedItemIds"]
                .as_array()
                .unwrap()
                .iter()
                .any(|id| id == "p1"),
            "abandoned return segment is booked, not lost"
        );
        assert!(tl["actualSecondsByItemId"]["p1"].as_i64().unwrap() >= 120);
        assert_eq!(state["timer"]["status"], "running");
    }
}
