//! Meeting history: past post-meeting reports, per congregation profile.
//! Local-only data (never in the view projection, localhost-only route):
//! date, planned vs actual, per-item times. Archived automatically when
//! the timeline completes; the operator can delete one entry or clear a
//! profile's history. Retention is capped so state.json stays small.

use crate::AppState;
use axum::{
    body::Bytes,
    extract::State,
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::sync::Arc;

pub const MAX_PER_PROFILE: usize = 104; // ~2 years of weekly meetings
pub const MAX_TOTAL: usize = 416;

fn trunc(value: &Value, max: usize) -> String {
    value
        .as_str()
        .unwrap_or("")
        .trim()
        .chars()
        .take(max)
        .collect()
}

fn seconds(value: &Value) -> i64 {
    value.as_i64().unwrap_or(0).clamp(0, 24 * 3600)
}

fn sanitize_entry(raw: &Value) -> Option<Value> {
    if !raw.is_object() {
        return None;
    }
    let id = trunc(&raw["id"], 80);
    let profile_id = trunc(&raw["profileId"], 40);
    if id.is_empty() || profile_id.is_empty() {
        return None;
    }
    let items: Vec<Value> = raw["items"]
        .as_array()
        .map(|list| {
            list.iter()
                .take(64)
                .filter(|item| item.is_object())
                .map(|item| {
                    json!({
                        "title": trunc(&item["title"], 160),
                        "plannedSeconds": seconds(&item["plannedSeconds"]),
                        "actualSeconds": seconds(&item["actualSeconds"]),
                        "completed": item["completed"] == json!(true),
                    })
                })
                .collect()
        })
        .unwrap_or_default();
    Some(json!({
        "id": id,
        "profileId": profile_id,
        "profileName": trunc(&raw["profileName"], 60),
        "date": trunc(&raw["date"], 10),
        "dateRange": trunc(&raw["dateRange"], 80),
        "week": raw["week"].as_i64().unwrap_or(0).clamp(0, 53),
        "year": raw["year"].as_i64().unwrap_or(0).clamp(0, 9999),
        "plannedSeconds": seconds(&raw["plannedSeconds"]),
        "actualSeconds": seconds(&raw["actualSeconds"]),
        "completedCount": raw["completedCount"].as_i64().unwrap_or(0).clamp(0, 64),
        "totalCount": raw["totalCount"].as_i64().unwrap_or(0).clamp(0, 64),
        "items": items,
    }))
}

/// Sanitize + cap history in place. Newest first; per-profile cap keeps
/// one busy congregation from evicting another's past.
pub fn normalize_history(state: &mut Value) {
    let raw = state["meetingHistory"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    let mut entries: Vec<Value> = Vec::new();
    for item in &raw {
        let Some(entry) = sanitize_entry(item) else {
            continue;
        };
        if entries.iter().any(|e| e["id"] == entry["id"]) {
            continue;
        }
        let profile_id = entry["profileId"].as_str().unwrap_or("");
        let mine = entries
            .iter()
            .filter(|e| e["profileId"].as_str() == Some(profile_id))
            .count();
        if mine >= MAX_PER_PROFILE || entries.len() >= MAX_TOTAL {
            continue;
        }
        entries.push(entry);
    }
    state["meetingHistory"] = Value::Array(entries);
}

/// Archive the just-completed timeline into the active profile's
/// history. Idempotent per session: completing, re-rendering or
/// restarting never duplicates the entry. Returns true when stored.
pub fn archive_if_complete(state: &mut Value, today: &str) -> bool {
    let timeline = &state["operation"]["timeline"];
    if timeline["phase"] != json!("complete") {
        return false;
    }
    let completed: Vec<String> = timeline["completedItemIds"]
        .as_array()
        .map(|list| {
            list.iter()
                .filter_map(|v| v.as_str().map(str::to_string))
                .collect()
        })
        .unwrap_or_default();
    if completed.is_empty() {
        return false;
    }
    let profile_id = state["activeProfileId"]
        .as_str()
        .unwrap_or("p1")
        .to_string();
    let profile_name = state["profiles"]
        .as_array()
        .and_then(|list| {
            list.iter()
                .find(|p| p["id"].as_str() == Some(profile_id.as_str()))
        })
        .map(|p| p["name"].as_str().unwrap_or("").to_string())
        .unwrap_or_default();
    let session = timeline["sessionId"]
        .as_str()
        .unwrap_or("")
        .trim()
        .to_string();
    let week = state["meeting"]["week"].as_i64().unwrap_or(0);
    let year = state["meeting"]["year"].as_i64().unwrap_or(0);
    let id = if session.is_empty() {
        format!("{profile_id}-{year}-W{week:02}-{today}")
    } else {
        format!("{profile_id}-{session}")
    };
    let actual_by_item = timeline["actualSecondsByItemId"].clone();
    let items: Vec<Value> = timeline["schedule"]
        .as_array()
        .map(|list| {
            list.iter()
                .filter(|item| {
                    item["kind"].as_str() != Some("placeholder")
                        && item["countsInPacing"] != false
                })
                .map(|item| {
                    let item_id = item["id"].as_str().unwrap_or("");
                    json!({
                        "title": item["title"].as_str().unwrap_or(""),
                        "plannedSeconds": item["durationSeconds"].as_i64().unwrap_or(0).max(0),
                        "actualSeconds": actual_by_item[item_id].as_i64().unwrap_or(0).max(0),
                        "completed": completed.iter().any(|done| done == item_id),
                    })
                })
                .collect()
        })
        .unwrap_or_default();
    let entry = json!({
        "id": id,
        "profileId": profile_id,
        "profileName": profile_name,
        "date": today,
        "dateRange": state["meeting"]["dateRange"].as_str().unwrap_or(""),
        "week": week,
        "year": year,
        "plannedSeconds": timeline["completedSeconds"].as_i64().unwrap_or(0).max(0),
        "actualSeconds": timeline["actualCompletedSeconds"].as_i64().unwrap_or(0).max(0),
        "completedCount": completed.len(),
        "totalCount": items.len(),
        "items": items,
    });
    let Some(entry) = sanitize_entry(&entry) else {
        return false;
    };
    if !state["meetingHistory"].is_array() {
        state["meetingHistory"] = json!([]);
    }
    let list = state["meetingHistory"].as_array_mut().unwrap();
    // Same session re-archived (e.g. timeline re-completed): replace.
    list.retain(|e| e["id"] != entry["id"]);
    list.insert(0, entry);
    normalize_history(state);
    true
}

fn error(status: StatusCode, code: &str, message: &str) -> Response {
    (
        status,
        Json(json!({"ok": false, "code": code, "errorCode": code, "error": message})),
    )
        .into_response()
}

/// GET /api/history — localhost-only (auth.rs).
pub async fn history_get(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    Json(json!({
        "ok": true,
        "activeProfileId": state["activeProfileId"].clone(),
        "history": state["meetingHistory"].clone(),
    }))
    .into_response()
}

/// POST /api/history {action: delete|clear, id?, profileId?} — CSRF
/// guard like profiles: loopback alone is not proof of intent.
pub async fn history_post(
    State(app): State<Arc<AppState>>,
    headers: HeaderMap,
    raw: Bytes,
) -> Response {
    if !crate::selfupdate::csrf_ok(&headers) {
        return crate::selfupdate::csrf_rejected();
    }
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => {
            return error(
                StatusCode::BAD_REQUEST,
                "badRequest",
                "Solicitação inválida.",
            )
        }
    };
    let action = body["action"].as_str().unwrap_or("").to_string();
    let id = trunc(&body["id"], 80);
    let profile_id = trunc(&body["profileId"], 40);
    if !matches!(action.as_str(), "delete" | "clear") {
        return error(
            StatusCode::BAD_REQUEST,
            "badAction",
            "Ação de histórico inválida.",
        );
    }
    let state = app
        .store
        .update(|state| {
            normalize_history(state);
            if let Some(list) = state["meetingHistory"].as_array_mut() {
                match action.as_str() {
                    "delete" => list.retain(|e| e["id"].as_str() != Some(id.as_str())),
                    // Clear one profile's past, or everything when no
                    // profile is named (the UI confirms either way).
                    _ if profile_id.is_empty() => list.clear(),
                    _ => list.retain(|e| e["profileId"].as_str() != Some(profile_id.as_str())),
                }
            }
        })
        .await;
    Json(json!({"ok": true, "history": state["meetingHistory"].clone()})).into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn completed_state() -> Value {
        json!({
            "activeProfileId": "p1",
            "profiles": [{"id": "p1", "name": "Banguê"}],
            "meeting": {"week": 51, "year": 2026, "dateRange": "14–20 de dezembro"},
            "operation": {"timeline": {
                "phase": "complete", "sessionId": "s1",
                "completedItemIds": ["a", "b"],
                "completedSeconds": 660, "actualCompletedSeconds": 700,
                "actualSecondsByItemId": {"a": 100, "b": 600},
                "schedule": [
                    {"id": "a", "title": "Cântico", "durationSeconds": 60},
                    {"id": "b", "title": "Parte", "durationSeconds": 600},
                    {"id": "c", "title": "Não feita", "durationSeconds": 300}
                ]
            }}
        })
    }

    #[test]
    fn archive_is_idempotent_and_per_profile() {
        let mut state = completed_state();
        assert!(archive_if_complete(&mut state, "2026-12-20"));
        assert!(archive_if_complete(&mut state, "2026-12-20"));
        let history = state["meetingHistory"].as_array().unwrap();
        assert_eq!(history.len(), 1);
        assert_eq!(history[0]["profileName"], "Banguê");
        assert_eq!(history[0]["plannedSeconds"], 660);
        assert_eq!(history[0]["actualSeconds"], 700);
        assert_eq!(history[0]["completedCount"], 2);
        assert_eq!(history[0]["items"][2]["completed"], false);
    }

    #[test]
    fn incomplete_timeline_never_archives() {
        let mut state = completed_state();
        state["operation"]["timeline"]["phase"] = json!("running");
        assert!(!archive_if_complete(&mut state, "2026-12-20"));
        assert!(state["meetingHistory"].is_null());
    }

    #[test]
    fn normalize_caps_and_sanitizes() {
        let mut entries = Vec::new();
        for n in 0..(MAX_PER_PROFILE + 5) {
            entries.push(json!({"id": format!("p1-{n}"), "profileId": "p1",
                "date": "2026-01-01", "plannedSeconds": -5,
                "items": [{"title": "x".repeat(500), "plannedSeconds": 999999}]}));
        }
        entries.push(json!({"id": "", "profileId": "p1"}));
        entries.push(json!({"id": "p2-1", "profileId": "p2"}));
        let mut state = json!({"meetingHistory": entries});
        normalize_history(&mut state);
        let history = state["meetingHistory"].as_array().unwrap();
        assert_eq!(history.len(), MAX_PER_PROFILE + 1);
        assert_eq!(history[0]["plannedSeconds"], 0);
        assert_eq!(
            history[0]["items"][0]["title"]
                .as_str()
                .unwrap()
                .chars()
                .count(),
            160
        );
        assert_eq!(history[0]["items"][0]["plannedSeconds"], 24 * 3600);
    }
}
