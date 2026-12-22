//! POST /api/program and /api/meeting-type.
//! Semantics mirror Update-ProgramFromRequest (StateUpdates.ps1) and the
//! meeting-type route + Switch-MeetingType (Routes.ps1/Meetings.ps1).
//!
//! imageData/imageUrl save into the manual folder as
//! custom-part-<guid>.<ext>/external-part-<guid>.<ext> and fill imagePath
//! (Save-LocalImage/Save-ExternalImageFromUrl, Cache.ps1:451/473).
//!
//! Program edits persist the week snapshot (Save-MeetingCache).
//! - meeting-type: stores the mode and, like Switch-MeetingType, activates
//!   the already-loaded meeting or starts async preparation of the other
//!   type for the same week (no manual "atualizar agora" needed).
//! - sectionKey uses built-in pt/en patterns instead of the source profile.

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

fn parse(raw: &Bytes) -> Result<Value, Response> {
    serde_json::from_slice(raw).map_err(|_| error("Corpo da solicitação inválido."))
}

fn text(body: &Value, field: &str) -> Option<String> {
    body.get(field).map(|v| {
        v.as_str()
            .map(str::to_string)
            .unwrap_or_else(|| v.to_string())
            .trim()
            .to_string()
    })
}

fn clip(value: &str, max: usize) -> String {
    value.chars().take(max).collect()
}

fn guid() -> String {
    crate::ids::guid()
}

fn section_key(section: &str) -> &'static str {
    let s = section.to_lowercase();
    if s.contains("tesouro") || s.contains("treasure") {
        "treasures"
    } else if s.contains("minist") {
        "ministry"
    } else if s.contains("vida") || s.contains("life") {
        "life"
    } else {
        "neutral"
    }
}

fn display_from(body: &Value, base: Value) -> Value {
    let mut display = base;
    if let Some(incoming) = body.get("display") {
        for field in ["title", "duration", "detail", "image", "qr", "study"] {
            if let Some(v) = incoming.get(field) {
                display[field] = json!(v.as_bool().unwrap_or(false));
            }
        }
    }
    display
}

fn study_from(body: &Value, mut study: Value) -> Value {
    if let Some(incoming) = body.get("study") {
        if let Some(v) = text(incoming, "book") {
            study["book"] = json!(clip(&v, 300));
        }
        if let Some(v) = text(incoming, "context") {
            // Strip leading numbering like "1 2 " (PowerShell regex ^\s*(?:\d+\s*)+).
            let stripped = v.trim_start_matches(|c: char| c.is_ascii_digit() || c.is_whitespace());
            study["subject"] = json!(clip(stripped.trim(), 300));
        }
        if let Some(v) = text(incoming, "title") {
            study["title"] = json!(clip(&v, 300));
        }
    }
    study
}

fn qr_fields(body: &Value) -> (String, String, String, String, bool) {
    let qr = body.get("qr").cloned().unwrap_or(json!({}));
    let custom = qr
        .get("custom")
        .map(|v| {
            v.as_bool().unwrap_or_else(|| {
                v.as_str()
                    .map(|s| s.eq_ignore_ascii_case("true"))
                    .unwrap_or(false)
            })
        })
        .unwrap_or(false);
    (
        text(&qr, "title").unwrap_or_default(),
        text(&qr, "url").unwrap_or_default(),
        text(&qr, "subtitle").unwrap_or_default(),
        text(&qr, "caption").unwrap_or_default(),
        custom,
    )
}

fn sync_id_list(state: &mut Value, field: &str, id: &str, include: bool) {
    let mut ids: Vec<Value> = state["settings"][field]
        .as_array()
        .map(|a| {
            a.iter()
                .filter(|v| v.as_str() != Some(id))
                .cloned()
                .collect()
        })
        .unwrap_or_default();
    if include {
        ids.push(json!(id));
    }
    state["settings"][field] = Value::Array(ids);
}

pub async fn program(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body = match parse(&raw) {
        Ok(v) => v,
        Err(e) => return e,
    };
    let snapshot = app.store.snapshot().await;
    if snapshot["meeting"].is_null() {
        return error("Não há uma reunião carregada para editar.");
    }
    let action = text(&body, "action").unwrap_or_default();
    let parts = snapshot["meeting"]["program"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    // Validate before mutating (PowerShell rolls back on throw).
    match action.as_str() {
        "add" => {
            if parts.len() >= 200 {
                return error("Limite de partes da reunião atingido.");
            }
            if text(&body, "title").unwrap_or_default().is_empty() {
                return error("Informe o título da parte.");
            }
            let (_, url, _, _, _) = qr_fields(&body);
            if !url.is_empty() && !url.starts_with("http://") && !url.starts_with("https://") {
                return error("O link do QR deve começar com http:// ou https://.");
            }
        }
        "update" | "delete" => {
            let id = text(&body, "id").unwrap_or_default();
            if !parts.iter().any(|p| p["id"].as_str() == Some(&id)) {
                return error("A parte selecionada não foi encontrada.");
            }
            if action == "update" {
                if let Some(qr) = body.get("qr") {
                    let url = text(qr, "url").unwrap_or_default();
                    if !url.is_empty()
                        && !url.starts_with("http://")
                        && !url.starts_with("https://")
                    {
                        return error("O link do QR deve começar com http:// ou https://.");
                    }
                }
            }
        }
        _ => return error("Ação de programa inválida."),
    }

    // StateUpdates.ps1:509/595-601: imageData wins over imageUrl; both
    // land in cache/external/week-.../<lang>/<type>/manual/ as imagePath.
    let mut resolved_image: Option<String> = None;
    if matches!(action.as_str(), "add" | "update") {
        let image_data = text(&body, "imageData").unwrap_or_default();
        let image_url = text(&body, "imageUrl").unwrap_or_default();
        let resolved = if !image_data.is_empty() {
            Some(crate::media::save_local_image(
                &app.root,
                &snapshot,
                &image_data,
            ))
        } else if !image_url.is_empty() {
            Some(
                crate::media::save_remote_image(
                    &app.root,
                    &snapshot,
                    &image_url,
                    "external-part-",
                    20,
                )
                .await,
            )
        } else {
            None
        };
        match resolved {
            Some(Ok(url)) => resolved_image = Some(url),
            Some(Err(message)) => return error(&message),
            None => {}
        }
    }

    let state = app
        .store
        .update(|state| {
            let mut program = state["meeting"]["program"]
                .as_array()
                .cloned()
                .unwrap_or_default();
            match action.as_str() {
                "add" => {
                    let section = text(&body, "section").unwrap_or_else(|| "PROGRAMA".into());
                    let display = display_from(
                        &body,
                        json!({
                            "title": true, "duration": true, "detail": true,
                            "image": true, "qr": false, "study": true
                        }),
                    );
                    let study = study_from(
                        &body,
                        json!({
                            "book": "", "chapter": "", "subject": "", "title": "",
                            "sourceUrl": "", "documentId": null, "imagePath": null
                        }),
                    );
                    let (qr_title, qr_url, qr_subtitle, qr_caption, qr_custom) = qr_fields(&body);
                    let id = format!("custom-{}", guid());
                    program.push(json!({
                        "id": id,
                        "number": program.len() + 1,
                        "section": clip(&section, 120).to_uppercase(),
                        "sectionKey": section_key(&section),
                        "title": clip(&text(&body, "title").unwrap_or_default(), 240),
                        "duration": clip(&text(&body, "duration").unwrap_or_default(), 20),
                        "detail": clip(&text(&body, "detail").unwrap_or_default(), 800),
                        "imagePath": resolved_image.clone(),
                        "imageSourceUrl": clip(&text(&body, "imageUrl").unwrap_or_default(), 900),
                        "resourceTitle": clip(&qr_title, 180),
                        "resourceSubtitle": clip(&qr_subtitle, 180),
                        "resourceUrl": clip(&qr_url, 900),
                        "resourceCaption": clip(&qr_caption, 100),
                        "resourceCustom": qr_custom,
                        "display": display,
                        "study": study,
                    }));
                    let part = program.last().unwrap();
                    let (pid, d) = (
                        part["id"].as_str().unwrap_or("").to_string(),
                        part["display"].clone(),
                    );
                    if d["qr"] == true {
                        sync_id_list(state, "partQrIds", &pid, true);
                    }
                    if d["image"] != true {
                        sync_id_list(state, "partImageHiddenIds", &pid, true);
                    }
                    if d["study"] == true {
                        sync_id_list(state, "partStudyDetailsIds", &pid, true);
                    }
                }
                "update" => {
                    let id = text(&body, "id").unwrap_or_default();
                    if let Some(part) = program.iter_mut().find(|p| p["id"].as_str() == Some(&id)) {
                        for (field, max) in [("title", 240), ("duration", 20), ("detail", 800)] {
                            if let Some(v) = text(&body, field) {
                                part[field] = json!(clip(&v, max));
                            }
                        }
                        if let Some(section) = text(&body, "section") {
                            part["section"] = json!(clip(&section, 120).to_uppercase());
                            part["sectionKey"] = json!(section_key(&section));
                        }
                        if body.get("display").is_some() {
                            let base = if part["display"].is_object() {
                                part["display"].clone()
                            } else {
                                json!({})
                            };
                            part["display"] = display_from(&body, base);
                            let d = part["display"].clone();
                            sync_id_list(state, "partQrIds", &id, d["qr"] == true);
                            sync_id_list(state, "partImageHiddenIds", &id, d["image"] != true);
                            sync_id_list(state, "partStudyDetailsIds", &id, d["study"] == true);
                        }
                        if body.get("study").is_some() {
                            let base = if part["study"].is_object() {
                                part["study"].clone()
                            } else {
                                json!({})
                            };
                            part["study"] = study_from(&body, base);
                        }
                        if body.get("qr").is_some() {
                            let (title, url, subtitle, caption, custom) = qr_fields(&body);
                            let qr = body.get("qr").cloned().unwrap_or(json!({}));
                            if qr.get("title").is_some() {
                                part["resourceTitle"] = json!(clip(&title, 180));
                            }
                            if qr.get("subtitle").is_some() {
                                part["resourceSubtitle"] = json!(clip(&subtitle, 180));
                            }
                            if qr.get("caption").is_some() {
                                part["resourceCaption"] = json!(clip(&caption, 100));
                            }
                            if qr.get("url").is_some() {
                                part["resourceUrl"] = json!(clip(&url, 900));
                            }
                            part["resourceCustom"] = json!(custom);
                        }
                        if let Some(url) = &resolved_image {
                            part["imagePath"] = json!(url);
                            // imageData clears the source URL; imageUrl records it.
                            let from_data =
                                !text(&body, "imageData").unwrap_or_default().is_empty();
                            part["imageSourceUrl"] = json!(if from_data {
                                String::new()
                            } else {
                                text(&body, "imageUrl").unwrap_or_default()
                            });
                        }
                    }
                }
                "delete" => {
                    let id = text(&body, "id").unwrap_or_default();
                    program.retain(|p| p["id"].as_str() != Some(&id));
                    let first = program
                        .first()
                        .map(|p| p["id"].clone())
                        .unwrap_or(json!(""));
                    if state["overlay"]["selectedPartId"].as_str() == Some(&id) {
                        state["overlay"]["selectedPartId"] = first.clone();
                    }
                    if state["overlay"]["activePartId"].as_str() == Some(&id) {
                        state["overlay"]["activePartId"] = first;
                    }
                }
                _ => {}
            }
            state["meeting"]["program"] = Value::Array(program);
            // Bloco 16: the timeline schedule/ritmo must follow the
            // program edit now, not on the next restart/refresh. A
            // custom part added mid-meeting was missing from the
            // schedule, so showing it never paused/booked like an
            // official inserted part and its planned time stayed out
            // of the pacing account; an edited duration/title and a
            // deleted part likewise left the schedule stale (phantom
            // planned time). sync_schedule also drops a live
            // insertion whose part just vanished.
            crate::timeline::sync_schedule(state, &[], "Comentários iniciais");
        })
        .await;
    if state["meeting"].is_object() {
        let _ = crate::weekcache::save(&app.root, &state["meeting"]);
    }
    Json(json!({"ok": true, "state": state})).into_response()
}

pub async fn meeting_type(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body = match parse(&raw) {
        Ok(v) => v,
        Err(e) => return e,
    };
    let mode = text(&body, "mode").unwrap_or_default();
    if !matches!(mode.as_str(), "auto" | "midweek" | "weekend") {
        return error("Tipo de reunião inválido.");
    }
    // PS1 Switch-MeetingType: same week, effective type; cached meeting of
    // that type activates at once, otherwise preparation starts by itself.
    let snapshot = app.store.snapshot().await;
    let today = crate::clock::now().date();
    let iso = today.iso_week_date();
    // Target is always the current ISO week: deriving it from the snapshot
    // made already_loaded compare the loaded week with itself, so a stale
    // week never triggered a refresh of the current one.
    let (year, week) = (iso.year() as i64, iso.week() as i64);
    let weekend = match mode.as_str() {
        "weekend" => true,
        "midweek" => false,
        _ => matches!(
            today.weekday(),
            jiff::civil::Weekday::Saturday | jiff::civil::Weekday::Sunday
        ),
    };
    // PS1 Get-MeetingType: midweek sectionKeys win over a stale type label.
    let loaded_weekend = {
        let meeting = &snapshot["meeting"];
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
        !midweek_sections && meeting["type"].as_str() == Some("weekend")
    };
    // The cached/loaded meeting must be in the configured source
    // language: a week loaded in pt does not satisfy an en operator.
    let language = crate::weekcache::sanitize_language(
        snapshot["settings"]["sourceLanguage"]
            .as_str()
            .unwrap_or("pt"),
    );
    let meeting_language = snapshot["meeting"]["language"]
        .as_str()
        .map(crate::weekcache::sanitize_language);
    // Legacy snapshots without a language are pt; anything else must match.
    let language_matches = match &meeting_language {
        Some(loaded) => *loaded == language,
        None => language == "pt",
    };
    let already_loaded = !snapshot["meeting"].is_null()
        && snapshot["meeting"]["year"].as_i64() == Some(year)
        && snapshot["meeting"]["week"].as_i64() == Some(week)
        && loaded_weekend == weekend
        && language_matches
        && snapshot["meeting"]["program"]
            .as_array()
            .map(|p| !p.is_empty())
            .unwrap_or(false);
    // Switch-MeetingType: the other type's snapshot activates at once
    // (clean, like Set-ActiveMeeting) instead of a network preparation.
    let cached = if already_loaded {
        None
    } else {
        crate::weekcache::load_cached(
            &app.root,
            year,
            week,
            &language,
            if weekend { "weekend" } else { "midweek" },
        )
    };
    let activate_cached = cached.is_some();
    app.store.update(|state| {
        state["settings"]["meetingMode"] = json!(mode);
        if let Some(meeting) = cached {
            crate::weekcache::activate(&app.root, state, meeting, "cached");
            state["startup"] = json!({"status": "ready", "progress": 100, "message": "Reunião salva pronta para uso."});
        } else if already_loaded {
            state["startup"] = json!({"status": "ready", "progress": 100, "message": "Reunião salva pronta para uso."});
        }
    }).await;
    let state = if already_loaded || activate_cached {
        app.store.snapshot().await
    } else {
        crate::refresh::start(app.clone(), year, week, weekend).await
    };
    Json(json!({"ok": true, "state": state})).into_response()
}
