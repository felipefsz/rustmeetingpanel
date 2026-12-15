//! Backup export/restore + diagnostics. Localhost-only (auth.rs).
//! Backup carries settings, media items and speakers — never secrets:
//! OBS password and pairing sessions live outside state.json and are
//! never read here. Restore validates, snapshots the current state to
//! storage/runtime/pre-restore.json (undo), then applies settings
//! through the same validated path as the settings screen.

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

fn backup_of(state: &Value) -> Value {
    json!({
        "app": "meetingpanel",
        "kind": "backup",
        "version": env!("CARGO_PKG_VERSION"),
        "createdAt": crate::clock::now_iso_frac(),
        "settings": state["settings"].clone(),
        "profiles": state["profiles"].clone(),
        "activeProfileId": state["activeProfileId"].clone(),
        "mediaItems": state["mediaItems"].clone(),
        "speakers": state["overlay"]["speakers"].clone(),
    })
}

/// POST /api/cache/prune — free space now (never the active week).
pub async fn cache_prune(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    let before = crate::weekcache::cache_bytes(&app.root);
    let removed = crate::weekcache::prune_for_state(&app.root, &state);
    let after = crate::weekcache::cache_bytes(&app.root);
    Json(json!({
        "ok": true,
        "removed": removed.len(),
        "freedBytes": before.saturating_sub(after),
        "cacheBytes": after,
    }))
    .into_response()
}

pub async fn export(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    Json(json!({"ok": true, "backup": backup_of(&state)})).into_response()
}

fn valid_backup(value: &Value) -> bool {
    value["app"] == json!("meetingpanel")
        && value["kind"] == json!("backup")
        && value["settings"].is_object()
        && value["mediaItems"].as_array().is_some_and(|items| items.len() <= 5000)
}

pub async fn restore(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => return error("Este arquivo não é um backup válido do Meeting Panel."),
    };
    let backup = if body["backup"].is_object() { &body["backup"] } else { &body };
    if !valid_backup(backup) {
        return error("Este arquivo não é um backup válido do Meeting Panel.");
    }
    if body["confirm"] != json!(true) {
        let current = app.store.snapshot().await;
        return Json(json!({
            "ok": true, "needsConfirm": true,
            "liveReasons": crate::profiles::live_reasons(&current),
            "summary": {
                "createdAt": backup["createdAt"].clone(),
                "version": backup["version"].clone(),
                "mediaCount": backup["mediaItems"].as_array().map_or(0, Vec::len),
                "speakerCount": backup["speakers"].as_array().map_or(0, Vec::len),
            }
        }))
        .into_response();
    }
    // Same live gate as profile switch: restore swaps profiles/settings
    // wholesale and must not slip past a meeting on air unconfirmed.
    let current = app.store.snapshot().await;
    let reasons = crate::profiles::live_reasons(&current);
    if !reasons.is_empty() && body["confirmLive"] != json!(true) {
        return (
            StatusCode::CONFLICT,
            Json(json!({"ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                "reasons": reasons,
                "error": "Há uma reunião em andamento. Confirme para restaurar mesmo assim."})),
        ).into_response();
    }
    let is_undo = body["undo"] == json!(true);
    // Undo point: current state as a backup, before touching anything.
    // Undo itself must not overwrite it (that made undo a toggle).
    let runtime = app.root.join("storage/runtime");
    if !is_undo && (std::fs::create_dir_all(&runtime).is_err()
        || std::fs::write(
            runtime.join("pre-restore.json"),
            serde_json::to_string_pretty(&backup_of(&current)).unwrap_or_default(),
        )
        .is_err())
    {
        return error("Não foi possível guardar o estado atual antes de restaurar.");
    }
    if is_undo {
        // Consume the undo point so a second undo cannot re-apply.
        let _ = std::fs::remove_file(runtime.join("pre-restore.json"));
    }
    let media_items = backup["mediaItems"].clone();
    let speakers = backup["speakers"].clone();
    let profiles = backup["profiles"].clone();
    let active_profile = backup["activeProfileId"].clone();
    app.store
        .update(|state| {
            state["mediaItems"] = media_items;
            if speakers.is_array() {
                state["overlay"]["speakers"] = speakers;
            }
            if profiles.is_array() {
                state["profiles"] = profiles;
                state["activeProfileId"] = active_profile;
                crate::profiles::normalize_profiles(state);
            } else {
                state["profiles"] = json!([]);
                state["activeProfileId"] = json!("");
            }
        })
        .await;
    // Settings through the validated settings path.
    let payload = json!({"settings": backup["settings"].clone()});
    crate::update::settings_post(
        State(app),
        Bytes::from(serde_json::to_vec(&payload).unwrap_or_default()),
    )
    .await
}

pub async fn undo_restore(State(app): State<Arc<AppState>>) -> Response {
    let path = app.root.join("storage/runtime/pre-restore.json");
    let Ok(text) = std::fs::read_to_string(&path) else {
        return error("Não há restauração para desfazer.");
    };
    let Ok(backup) = serde_json::from_str::<Value>(&text) else {
        return error("Não há restauração para desfazer.");
    };
    // The operator explicitly clicked Desfazer; confirmLive rides along.
    let body = json!({"backup": backup, "confirm": true, "confirmLive": true, "undo": true});
    restore(
        State(app),
        Bytes::from(serde_json::to_vec(&body).unwrap_or_default()),
    )
    .await
}

/// Redacted diagnostics text the user can read before copying.
pub async fn diagnostics(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    let cache = crate::weekcache::cache_bytes(&app.root);
    let quota = state["settings"]["cacheMaxGb"].as_i64().unwrap_or(8).clamp(2, 64) as u64
        * 1024 * 1024 * 1024;
    let text = format!(
        "Meeting Panel {}\nSistema: {}\nSemana ativa: {}-{:02}\nCache: {:.1} GB de {:.1} GB\nLAN: {}\nOBS: {}\n",
        env!("CARGO_PKG_VERSION"),
        std::env::consts::OS,
        state["meeting"]["year"].as_i64().unwrap_or(0),
        state["meeting"]["week"].as_i64().unwrap_or(0),
        cache as f64 / 1073741824.0,
        quota as f64 / 1073741824.0,
        if state["settings"]["lanEnabled"] == json!(true) { "ligada" } else { "desligada" },
        if state["settings"]["obsEnabled"] == json!(true) { "ativado" } else { "desativado" },
    );
    Json(json!({"ok": true, "diagnostics": text})).into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn backup_never_carries_secrets() {
        let state = json!({"settings": {"obsHost": "127.0.0.1"}, "mediaItems": [],
            "overlay": {"speakers": []}});
        let backup = backup_of(&state);
        assert!(valid_backup(&backup));
        assert!(backup.get("obsPassword").is_none());
        assert!(!valid_backup(&json!({"app": "other"})));
    }
}
