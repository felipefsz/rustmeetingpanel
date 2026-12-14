//! GET /api/preflight — mirrors Get-PreflightReport (Operation.ps1).
//! Read-only summary over the current state; no disk/network probes,
//! exactly like the PowerShell original (OBS stays "unknown").

use crate::AppState;
use axum::{extract::State, response::{IntoResponse, Response}, Json};
use serde_json::{json, Value};
use std::sync::Arc;

fn items(value: &Value) -> Vec<&Value> {
    value
        .as_array()
        .map(|array| array.iter().filter(|item| !item.is_null()).collect())
        .unwrap_or_default()
}

fn text(value: &Value) -> &str {
    value.as_str().unwrap_or("")
}

pub async fn preflight(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    let meeting = &state["meeting"];
    let has_meeting = meeting.is_object();
    let program = items(&meeting["program"]);
    let official_media = items(&meeting["mediaLibrary"]);
    let missing_media = official_media
        .iter()
        .filter(|item| item["available"] == json!(false) || text(&item["url"]).trim().is_empty())
        .count();
    let speakers = items(&state["overlay"]["speakers"]);
    let named_speakers = speakers
        .iter()
        .filter(|speaker| !text(&speaker["name"]).trim().is_empty())
        .count();
    let online = {
        let status = text(&state["activity"]["onlineStatus"]);
        if status.is_empty() { "unknown" } else { status }
    };
    let source_status = match online {
        "online" => "ok",
        "cached" => "warning",
        "offline" => "error",
        _ => "unknown",
    };

    let checks = json!([
        {
            "id": "meeting",
            "status": if has_meeting && !program.is_empty() { "ok" } else { "error" },
            "label": "Dados da reunião",
            "detail": if has_meeting {
                format!("Semana {}/{} pronta", meeting["week"], meeting["year"])
                    .replace('"', "")
            } else {
                "Nenhuma semana carregada".to_string()
            },
        },
        {
            "id": "cache",
            "status": if official_media.is_empty() {
                "unknown"
            } else if missing_media > 0 {
                "warning"
            } else {
                "ok"
            },
            "label": "Mídias oficiais",
            "detail": if missing_media > 0 {
                format!("{missing_media} mídia(s) ainda indisponível(is)")
            } else {
                format!("{} mídia(s) disponível(is)", official_media.len())
            },
        },
        {
            "id": "source",
            "status": source_status,
            "label": "Fonte e cache",
            "detail": match online {
                "cached" => "Usando cópia local validada",
                "online" => "Fonte online confirmada",
                _ => "Estado da fonte ainda não confirmado",
            },
        },
        {
            "id": "speakers",
            "status": if named_speakers > 0 { "ok" } else { "warning" },
            "label": "Oradores",
            "detail": if named_speakers > 0 {
                format!("{named_speakers} pessoa(s) cadastrada(s)")
            } else {
                "Nenhuma pessoa cadastrada".to_string()
            },
        },
        {
            "id": "server",
            "status": "ok",
            "label": "Servidor local",
            "detail": "Painel e API disponíveis",
        },
        {
            "id": "obs",
            "status": "unknown",
            "label": "OBS Studio",
            "detail": "A conexão do OBS não é verificável por esta instalação",
        },
    ]);

    // Per-item readiness at opening: local copy = ready offline, online-only
    // = warning, unavailable = error. Songs and part media alike.
    let items: Vec<Value> = official_media
        .iter()
        .map(|item| {
            let url = text(&item["url"]).trim();
            let (status, detail) = if item["available"] == json!(false) || url.is_empty() {
                ("error", "Indisponível")
            } else if url.starts_with("/cache/") {
                ("ok", "Cópia local pronta")
            } else {
                ("warning", "Só online — sem cópia local")
            };
            json!({
                "id": text(&item["id"]),
                "title": text(&item["title"]),
                "status": status,
                "detail": detail,
            })
        })
        .collect();

    Json(json!({
        "ok": true,
        "items": items,
        "checkedAt": crate::clock::utc_iso_micros_z(),
        "checks": checks,
    }))
    .into_response()
}
