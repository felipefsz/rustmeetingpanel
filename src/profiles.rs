//! Congregation profiles ("who's watching" picker): 2+ congregations on
//! the same PC. Profiles live at the state root; the live singleton
//! (meeting/overlay/timer/timeline) is shared. The legacy flat settings
//! fields mirror the active profile, so every existing reader keeps
//! working and an older build downgrades cleanly.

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

pub const PROFILE_COLORS: [&str; 6] = [
    "#2a6b77", "#942924", "#ab7800", "#577375", "#4f2b0f", "#345050",
];
const MAX_PROFILES: usize = 8;

fn trunc(value: &Value, max: usize) -> String {
    value
        .as_str()
        .unwrap_or("")
        .trim()
        .chars()
        .take(max)
        .collect()
}

/// Real ISO week: shape alone accepted phantom weeks (2027-W53, a
/// 52-week year) that later badge/sort as a week that never happens.
pub(crate) fn valid_week(value: &str) -> bool {
    let bytes = value.as_bytes();
    if bytes.len() != 8
        || bytes[4] != b'-'
        || bytes[5] != b'W'
        || !value[..4].bytes().all(|b| b.is_ascii_digit())
        || !value[6..].bytes().all(|b| b.is_ascii_digit())
    {
        return false;
    }
    let (Ok(year), Ok(week)) = (value[..4].parse::<i16>(), value[6..].parse::<i8>()) else {
        return false;
    };
    year >= 1 && jiff::civil::ISOWeekDate::new(year, week, jiff::civil::Weekday::Monday).is_ok()
}

fn valid_date(value: &str) -> bool {
    value.parse::<jiff::civil::Date>().is_ok()
}

fn sanitize_congregation(value: &Value) -> Value {
    if !value.is_object()
        || trunc(&value["guid"], 64).is_empty() && trunc(&value["name"], 120).is_empty()
    {
        return Value::Null;
    }
    // Country (BRA/USA/…) and meeting-place coordinates come from the
    // official donate details when the congregation is picked; they let
    // the calendar search the right region (BR UF vs US state codes
    // collide: AL/MA/PA/SC) without tiling a whole state. Absent on
    // profiles saved before bloco 34 — readers must fall back.
    let country = trunc(&value["country"], 3).to_uppercase();
    let coord = |field: &str, limit: f64| {
        value[field]
            .as_f64()
            .filter(|v| v.is_finite() && v.abs() <= limit && *v != 0.0)
            .map(|v| json!((v * 1e6).round() / 1e6))
            .unwrap_or(Value::Null)
    };
    json!({
        "guid": trunc(&value["guid"], 64),
        "id": value["id"].as_i64().unwrap_or(0),
        "name": trunc(&value["name"], 120),
        "country": if country.len() == 3 && country.bytes().all(|b| b.is_ascii_alphabetic()) { country } else { String::new() },
        "latitude": coord("latitude", 90.0),
        "longitude": coord("longitude", 180.0),
    })
}

fn sanitize_profile(raw: &Value, index: usize, fallback_id: &str) -> Value {
    let mut id: String = trunc(&raw["id"], 40)
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .collect();
    if id.is_empty() {
        id = fallback_id.to_string();
    }
    let congregation = sanitize_congregation(&raw["congregation"]);
    let mut name = trunc(&raw["name"], 60);
    if name.is_empty() {
        name = congregation["name"].as_str().unwrap_or("").to_string();
    }
    if name.is_empty() {
        name = format!("Congregação {}", index + 1);
    }
    let color = raw["color"].as_str().unwrap_or("");
    let color = if PROFILE_COLORS.contains(&color) {
        color
    } else {
        PROFILE_COLORS[index % PROFILE_COLORS.len()]
    };
    let group = raw["circuitGroup"].as_str().unwrap_or("").to_uppercase();
    let visit = trunc(&raw["circuitVisitWeek"], 8);
    let convention = trunc(&raw["conventionDate"], 10);
    let assembly = trunc(&raw["assemblyDate"], 10);
    let memorial = trunc(&raw["memorialDate"], 10);
    let cover = |field: &str| {
        if raw[field].as_str() == Some("banner") {
            "banner"
        } else {
            "publication"
        }
    };
    let times = &raw["meetingTimes"];
    let day = |field: &str| times[field].as_i64().filter(|d| (0..=6).contains(d));
    let time = |field: &str| {
        let t = trunc(&times[field], 5);
        let ok = t.len() == 5
            && t.as_bytes()[2] == b':'
            && t[..2].parse::<u32>().is_ok_and(|h| h < 24)
            && t[3..].parse::<u32>().is_ok_and(|m| m < 60);
        if ok {
            json!(t)
        } else {
            Value::Null
        }
    };
    json!({
        "id": id,
        "name": name,
        "color": color,
        "congregation": congregation,
        "circuitSection": trunc(&raw["circuitSection"], 16).to_uppercase(),
        "circuitGroup": if group == "A" || group == "B" { group } else { String::new() },
        "circuitVisitWeek": if valid_week(&visit) { visit } else { String::new() },
        "conventionDate": if valid_date(&convention) { convention } else { String::new() },
        "assemblyDate": if valid_date(&assembly) { assembly } else { String::new() },
        "memorialDate": if valid_date(&memorial) { memorial } else { String::new() },
        "coverSourceMidweek": cover("coverSourceMidweek"),
        "coverSourceWeekend": cover("coverSourceWeekend"),
        // Capped: a bloated/adulterated backup must not inflate every
        // state snapshot forever.
        "weekendOpeningSongs": raw["weekendOpeningSongs"].as_object()
            .map(|map| Value::Object(map.iter().take(64)
                .filter(|(k, v)| k.len() <= 40
                    && (v.is_number() || v.as_str().is_some_and(|s| s.len() <= 40)))
                .map(|(k, v)| (k.clone(), v.clone())).collect()))
            .unwrap_or_else(|| json!({})),
        "meetingTimes": {
            "midweekDay": day("midweekDay"), "midweekTime": time("midweekTime"),
            "weekendDay": day("weekendDay"), "weekendTime": time("weekendTime"),
        },
    })
}

/// Build a profile from the legacy flat settings (migration / reset).
fn profile_from_settings(settings: &Value, index: usize) -> Value {
    sanitize_profile(
        &json!({
            "id": format!("p{}", index + 1),
            "name": settings["congregation"]["name"].clone(),
            "congregation": settings["congregation"].clone(),
            "circuitSection": settings["circuitSection"].clone(),
            "circuitGroup": settings["circuitGroup"].clone(),
            "circuitVisitWeek": settings["circuitVisitWeek"].clone(),
            "conventionDate": settings["conventionDate"].clone(),
            "assemblyDate": settings["assemblyDate"].clone(),
            "memorialDate": settings["memorialDate"].clone(),
            "coverSourceMidweek": settings["coverSourceMidweek"].clone(),
            "coverSourceWeekend": settings["coverSourceWeekend"].clone(),
            "weekendOpeningSongs": settings["weekendOpeningSongs"].clone(),
        }),
        index,
        &format!("p{}", index + 1),
    )
}

/// Mirror the active profile into the legacy flat settings fields.
pub fn apply_active(state: &mut Value) {
    let active_id = state["activeProfileId"].as_str().unwrap_or("").to_string();
    let Some(profile) = state["profiles"]
        .as_array()
        .and_then(|list| {
            list.iter()
                .find(|p| p["id"].as_str() == Some(active_id.as_str()))
        })
        .cloned()
    else {
        return;
    };
    let settings = &mut state["settings"];
    for field in [
        "congregation",
        "circuitSection",
        "circuitGroup",
        "circuitVisitWeek",
        "conventionDate",
        "assemblyDate",
        "memorialDate",
        "coverSourceMidweek",
        "coverSourceWeekend",
        "weekendOpeningSongs",
    ] {
        settings[field] = profile[field].clone();
    }
}

/// Fold legacy flat settings edits back into the active profile
/// (settings screen still edits the flat fields).
pub fn fold_settings_into_active(state: &mut Value) {
    let active_id = state["activeProfileId"].as_str().unwrap_or("").to_string();
    let settings = state["settings"].clone();
    let old_cong_name = state["profiles"]
        .as_array()
        .and_then(|list| {
            list.iter()
                .find(|p| p["id"].as_str() == Some(active_id.as_str()))
        })
        .map(|p| p["congregation"]["name"].as_str().unwrap_or("").to_string())
        .unwrap_or_default();
    if let Some(profile) = state["profiles"].as_array_mut().and_then(|list| {
        list.iter_mut()
            .find(|p| p["id"].as_str() == Some(active_id.as_str()))
    }) {
        for field in [
            "congregation",
            "circuitSection",
            "circuitGroup",
            "circuitVisitWeek",
            "conventionDate",
            "assemblyDate",
            "memorialDate",
            "coverSourceMidweek",
            "coverSourceWeekend",
            "weekendOpeningSongs",
        ] {
            if !settings[field].is_null() || field == "congregation" {
                profile[field] = settings[field].clone();
            }
        }
        // Keep the display name in sync until the operator renames it:
        // only while it still equals the congregation name or default.
        let cong_name = profile["congregation"]["name"].as_str().unwrap_or("");
        let current = profile["name"].as_str().unwrap_or("").to_string();
        if !cong_name.is_empty()
            && (current.is_empty()
                || current.starts_with("Congregação ")
                || current == old_cong_name)
        {
            profile["name"] = json!(cong_name);
        }
    }
    normalize_profiles(state);
}

/// Sanitize/migrate profiles and re-mirror. Idempotent.
pub fn normalize_profiles(state: &mut Value) {
    let raw = state["profiles"].as_array().cloned().unwrap_or_default();
    let mut profiles: Vec<Value> = Vec::new();
    for (index, item) in raw.iter().take(MAX_PROFILES).enumerate() {
        if !item.is_object() {
            continue;
        }
        let mut profile = sanitize_profile(item, profiles.len(), &format!("p{}", index + 1));
        // Dedupe ids deterministically.
        let base = profile["id"].as_str().unwrap_or("p1").to_string();
        let mut id = base.clone();
        let mut suffix = 2;
        while profiles
            .iter()
            .any(|p| p["id"].as_str() == Some(id.as_str()))
        {
            id = format!("{base}-{suffix}");
            suffix += 1;
        }
        profile["id"] = json!(id);
        profiles.push(profile);
    }
    if profiles.is_empty() {
        profiles.push(profile_from_settings(&state["settings"].clone(), 0));
    }
    let active = state["activeProfileId"].as_str().unwrap_or("").to_string();
    state["activeProfileId"] = json!(if profiles
        .iter()
        .any(|p| p["id"].as_str() == Some(active.as_str()))
    {
        active
    } else {
        profiles[0]["id"].as_str().unwrap_or("p1").to_string()
    });
    state["profiles"] = Value::Array(profiles);
    apply_active(state);
}

/// Reasons a profile switch must be confirmed (something is live).
pub fn live_reasons(state: &Value) -> Vec<&'static str> {
    let mut reasons = Vec::new();
    if state["overlay"]["visible"].as_bool() == Some(true) {
        reasons.push("overlay");
    }
    if matches!(
        state["timer"]["status"].as_str(),
        Some("running" | "paused" | "waiting")
    ) {
        reasons.push("timer");
    }
    if matches!(
        state["operation"]["timeline"]["phase"].as_str(),
        Some("running" | "media" | "waiting" | "paused" | "ready")
    ) {
        reasons.push("timeline");
    }
    if state["overlay"]["video"]["playing"].as_bool() == Some(true) {
        reasons.push("video");
    }
    reasons
}

fn error(status: StatusCode, code: &str, message: &str) -> Response {
    (
        status,
        Json(json!({"ok": false, "code": code, "errorCode": code, "error": message})),
    )
        .into_response()
}

async fn import_profile(app: &Arc<AppState>, body: &Value, before: &Value) -> Response {
    let Some(incoming) = parse_profile_file(&body["profileFile"]) else {
        return error(StatusCode::BAD_REQUEST, "profileFileInvalid",
            "Este arquivo não é um perfil de congregação válido do Meeting Panel; nada foi alterado.");
    };
    let profiles = before["profiles"].as_array().cloned().unwrap_or_default();
    let collision = import_collision(&profiles, &incoming).cloned();
    if let Some(existing) = &collision {
        if body["confirmOverwrite"] != json!(true) {
            return (StatusCode::CONFLICT, Json(json!({
                "ok": false, "code": "profileExists", "errorCode": "profileExists",
                "needsConfirm": true,
                "existingId": existing["id"].clone(),
                "existingName": existing["name"].clone(),
                "error": "Já existe um perfil desta congregação neste computador. Confirme para substituir.",
            }))).into_response();
        }
        let active = before["activeProfileId"].as_str().unwrap_or("");
        if existing["id"].as_str() == Some(active)
            && body["confirmLive"] != json!(true)
            && !live_reasons(before).is_empty()
        {
            return (StatusCode::CONFLICT, Json(json!({
                "ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                "reasons": live_reasons(before),
                "error": "Há uma reunião em andamento. Confirme para substituir o perfil ativo mesmo assim.",
            }))).into_response();
        }
    } else if profiles.len() >= MAX_PROFILES {
        return error(
            StatusCode::BAD_REQUEST,
            "profileLimit",
            "Limite de perfis atingido.",
        );
    }
    let confirm_live = body["confirmLive"] == json!(true);
    let confirm_overwrite = body["confirmOverwrite"] == json!(true);
    let rejected: std::sync::Arc<std::sync::Mutex<Option<Response>>> =
        std::sync::Arc::new(std::sync::Mutex::new(None));
    let rejected_in = rejected.clone();
    let state = app.store.update(|state| {
        normalize_profiles(state);
        let list = state["profiles"].as_array().cloned().unwrap_or_default();
        // Revalidate inside the lock: a concurrent create/import/switch
        // must not turn this import into a silent overwrite (collision
        // that appeared after the snapshot, still unconfirmed), a live
        // replacement, or a 9th profile.
        let collision_now = import_collision(&list, &incoming).cloned();
        let active = state["activeProfileId"].as_str().unwrap_or("").to_string();
        let reject = if let (Some(existing), false) = (&collision_now, confirm_overwrite) {
            Some((StatusCode::CONFLICT, Json(json!({
                "ok": false, "code": "profileExists", "errorCode": "profileExists",
                "needsConfirm": true,
                "existingId": existing["id"].clone(),
                "existingName": existing["name"].clone(),
                "error": "Já existe um perfil desta congregação neste computador. Confirme para substituir.",
            }))).into_response())
        } else if collision_now.is_none() && list.len() >= MAX_PROFILES {
            Some(error(StatusCode::BAD_REQUEST, "profileLimit", "Limite de perfis atingido."))
        } else if collision_now.as_ref().is_some_and(|e| e["id"].as_str() == Some(active.as_str()))
            && !confirm_live && !live_reasons(state).is_empty()
        {
            Some((StatusCode::CONFLICT, Json(json!({
                "ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                "reasons": live_reasons(state),
                "error": "Há uma reunião em andamento. Confirme para substituir o perfil ativo mesmo assim.",
            }))).into_response())
        } else {
            None
        };
        if let Some(response) = reject {
            *rejected_in.lock().unwrap_or_else(|e| e.into_inner()) = Some(response);
            return;
        }
        match collision_now {
            Some(existing) => {
                let existing_id = existing["id"].as_str().unwrap_or("").to_string();
                if let Some(profile) = state["profiles"].as_array_mut()
                    .and_then(|l| l.iter_mut().find(|p| p["id"].as_str() == Some(existing_id.as_str())))
                {
                    *profile = incoming.clone();
                    profile["id"] = json!(existing_id);
                }
            }
            None => {
                let index = state["profiles"].as_array().map_or(0, Vec::len);
                let mut profile = incoming.clone();
                profile["id"] = json!(format!("p{}-{}",
                    index + 1,
                    crate::clock::now().timestamp().as_millisecond() % 100_000));
                if let Some(list) = state["profiles"].as_array_mut() {
                    list.push(profile);
                }
            }
        }
        normalize_profiles(state);
    }).await;
    if let Some(response) = rejected.lock().unwrap_or_else(|e| e.into_inner()).take() {
        return response;
    }
    Json(json!({
        "ok": true,
        "profiles": state["profiles"].clone(),
        "activeProfileId": state["activeProfileId"].clone(),
    }))
    .into_response()
}

/// Portable profile file: identity + calendar only. No secrets exist in
/// a profile (OBS password/sessions live elsewhere), and sanitize on the
/// way out guarantees nothing extra rides along.
fn profile_file(profile: &Value) -> Value {
    json!({
        "app": "meetingpanel",
        "kind": "congregation-profile",
        "version": env!("CARGO_PKG_VERSION"),
        "exportedAt": crate::clock::now_iso_frac(),
        "profile": sanitize_profile(profile, 0, "p1"),
    })
}

/// Validate an imported profile file. Forged/oversized files refuse.
fn parse_profile_file(value: &Value) -> Option<Value> {
    if value["app"] != json!("meetingpanel")
        || value["kind"] != json!("congregation-profile")
        || !value["profile"].is_object()
        || serde_json::to_string(&value["profile"]).is_ok_and(|s| s.len() > 65_536)
    {
        return None;
    }
    // No identity at all (empty/forged profile): sanitize would invent
    // a generic "Congregação 1" — refuse instead of importing a ghost.
    let profile = &value["profile"];
    if trunc(&profile["name"], 60).is_empty()
        && trunc(&profile["congregation"]["guid"], 64).is_empty()
        && trunc(&profile["congregation"]["name"], 120).is_empty()
    {
        return None;
    }
    Some(sanitize_profile(&value["profile"], 0, "p1"))
}

/// Existing profile an import would collide with: same congregation guid
/// (strong identity) or same display name.
fn import_collision<'a>(profiles: &'a [Value], incoming: &Value) -> Option<&'a Value> {
    let guid = incoming["congregation"]["guid"].as_str().unwrap_or("");
    profiles.iter().find(|p| {
        (!guid.is_empty() && p["congregation"]["guid"].as_str() == Some(guid))
            || p["name"] == incoming["name"]
    })
}

/// POST /api/profiles/switch {id, confirmLive?} — operate pelo celular
/// (Andrey): força action=switch, nunca cria/edita/exclui/exporta.
pub async fn profiles_switch(
    State(app): State<Arc<AppState>>,
    headers: HeaderMap,
    raw: Bytes,
) -> Response {
    let mut body: Value = serde_json::from_slice(&raw).unwrap_or_else(|_| json!({}));
    if let Some(obj) = body.as_object_mut() {
        obj.insert("action".into(), json!("switch"));
        obj.remove("profile");
    }
    let forced = Bytes::from(serde_json::to_vec(&body).unwrap_or_default());
    profiles_post(State(app), headers, forced).await
}

/// POST /api/profiles {action: create|update|delete|switch|export|import, id?, profile?,
/// confirmLive?} — localhost-only (auth.rs), like /api/settings, plus the
/// CSRF guard: loopback alone does not stop a cross-site form/fetch in the
/// operator's browser from switching/deleting profiles (confirmLive is
/// attacker-supplied), so require the custom header or a loopback Origin.
pub async fn profiles_post(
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
    let action = body["action"].as_str().unwrap_or("");
    let id = trunc(&body["id"], 40);
    let before = app.store.snapshot().await;
    if action == "export" {
        let target = if id.is_empty() {
            before["activeProfileId"].as_str().unwrap_or("").to_string()
        } else {
            id.clone()
        };
        let Some(profile) = before["profiles"].as_array().and_then(|list| {
            list.iter()
                .find(|p| p["id"].as_str() == Some(target.as_str()))
        }) else {
            return error(
                StatusCode::NOT_FOUND,
                "profileNotFound",
                "Perfil não encontrado.",
            );
        };
        return Json(json!({"ok": true, "profileFile": profile_file(profile)})).into_response();
    }
    if action == "import" {
        return import_profile(&app, &body, &before).await;
    }
    let profiles = before["profiles"].as_array().cloned().unwrap_or_default();
    let active_id = before["activeProfileId"].as_str().unwrap_or("").to_string();

    match action {
        "create" => {
            if profiles.len() >= MAX_PROFILES {
                return error(
                    StatusCode::BAD_REQUEST,
                    "profileLimit",
                    "Limite de perfis atingido.",
                );
            }
        }
        "update" | "delete" | "switch" => {
            if !profiles
                .iter()
                .any(|p| p["id"].as_str() == Some(id.as_str()))
            {
                return error(
                    StatusCode::NOT_FOUND,
                    "profileNotFound",
                    "Perfil não encontrado.",
                );
            }
            if action == "delete" && (profiles.len() <= 1 || id == active_id) {
                return error(
                    StatusCode::BAD_REQUEST,
                    "profileInUse",
                    "Troque de perfil antes de excluir o ativo; o último perfil não pode ser excluído.",
                );
            }
            if action == "switch" && id != active_id && body["confirmLive"] != json!(true) {
                let reasons = live_reasons(&before);
                if !reasons.is_empty() {
                    return (
                        StatusCode::CONFLICT,
                        Json(json!({
                            "ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                            "reasons": reasons,
                            "error": "Há uma reunião em andamento. Confirme para trocar de perfil mesmo assim.",
                        })),
                    )
                        .into_response();
                }
            }
        }
        _ => {
            return error(
                StatusCode::BAD_REQUEST,
                "badAction",
                "Ação de perfil inválida.",
            )
        }
    }

    let incoming = body["profile"].clone();
    let confirm_live = body["confirmLive"] == json!(true);
    // Revalidate inside the lock: a timer/overlay starting between the
    // snapshot check above and the mutation must not slip past the gate,
    // and a concurrent switch must not let delete remove the new active.
    let rejected: std::sync::Arc<std::sync::Mutex<Option<Response>>> =
        std::sync::Arc::new(std::sync::Mutex::new(None));
    let rejected_in = rejected.clone();
    let state = app
        .store
        .update(|state| {
            normalize_profiles(state);
            let list = state["profiles"].as_array().cloned().unwrap_or_default();
            let active = state["activeProfileId"].as_str().unwrap_or("");
            let live = live_reasons(state);
            let reject = match action {
                "create" if list.len() >= MAX_PROFILES => Some(error(
                    StatusCode::BAD_REQUEST, "profileLimit", "Limite de perfis atingido.")),
                "delete" if list.len() <= 1 || id == active => Some(error(
                    StatusCode::BAD_REQUEST, "profileInUse",
                    "Troque de perfil antes de excluir o ativo; o último perfil não pode ser excluído.")),
                "switch" if id != active && !confirm_live && !live.is_empty() => Some((
                    StatusCode::CONFLICT,
                    Json(json!({"ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                        "reasons": live,
                        "error": "Há uma reunião em andamento. Confirme para trocar de perfil mesmo assim."})),
                ).into_response()),
                // Editing the ACTIVE profile mid-meeting is a disguised switch.
                "update" if id == active && !confirm_live && !live.is_empty() => Some((
                    StatusCode::CONFLICT,
                    Json(json!({"ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                        "reasons": live,
                        "error": "Há uma reunião em andamento. Confirme para alterar o perfil ativo mesmo assim."})),
                ).into_response()),
                _ => None,
            };
            if let Some(response) = reject {
                *rejected_in.lock().unwrap_or_else(|e| e.into_inner()) = Some(response);
                return;
            }
            match action {
                "create" => {
                    let index = state["profiles"].as_array().map_or(0, Vec::len);
                    let mut profile = sanitize_profile(&incoming, index, &format!("p{}", index + 1));
                    if profile["id"].as_str().is_none_or(|pid| {
                        state["profiles"].as_array().is_some_and(|list| {
                            list.iter().any(|p| p["id"].as_str() == Some(pid))
                        })
                    }) {
                        profile["id"] = json!(format!(
                            "p{}-{}",
                            index + 1,
                            crate::clock::now().timestamp().as_millisecond() % 100_000
                        ));
                    }
                    if let Some(list) = state["profiles"].as_array_mut() {
                        list.push(profile);
                    }
                }
                "update" => {
                    if let Some(profile) = state["profiles"].as_array_mut().and_then(|list| {
                        list.iter_mut().find(|p| p["id"].as_str() == Some(id.as_str()))
                    }) {
                        let mut merged = profile.clone();
                        if let (Some(dst), Some(src)) =
                            (merged.as_object_mut(), incoming.as_object())
                        {
                            for (key, value) in src {
                                if key != "id" {
                                    dst.insert(key.clone(), value.clone());
                                }
                            }
                        }
                        *profile = sanitize_profile(&merged, 0, &id);
                        profile["id"] = json!(id);
                    }
                }
                "delete" => {
                    if let Some(list) = state["profiles"].as_array_mut() {
                        list.retain(|p| p["id"].as_str() != Some(id.as_str()));
                    }
                    // The profile's history goes with it: orphan entries
                    // would linger in the list and eat the retention cap,
                    // clearable only one by one.
                    if let Some(list) = state["meetingHistory"].as_array_mut() {
                        list.retain(|e| e["profileId"].as_str() != Some(id.as_str()));
                    }
                }
                "switch" => {
                    state["activeProfileId"] = json!(id);
                }
                _ => {}
            }
            normalize_profiles(state);
        })
        .await;
    if let Some(response) = rejected.lock().unwrap_or_else(|e| e.into_inner()).take() {
        return response;
    }
    Json(json!({
        "ok": true,
        "profiles": state["profiles"].clone(),
        "activeProfileId": state["activeProfileId"].clone(),
    }))
    .into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn legacy_state() -> Value {
        json!({
            "version": 8,
            "settings": {
                "congregation": {"guid": "g1", "id": 10132, "name": "Central"},
                "circuitSection": "CE-021", "circuitVisitWeek": "2026-W50",
                "coverSourceMidweek": "banner", "coverSourceWeekend": "publication",
                "weekendOpeningSongs": {"2026-50": 12}
            }
        })
    }

    #[test]
    fn migrates_legacy_settings_to_first_profile() {
        let mut state = legacy_state();
        normalize_profiles(&mut state);
        assert_eq!(state["profiles"].as_array().unwrap().len(), 1);
        assert_eq!(state["profiles"][0]["name"], "Central");
        assert_eq!(state["activeProfileId"], "p1");
        // Mirror invariant.
        assert_eq!(state["settings"]["congregation"]["guid"], "g1");
        assert_eq!(state["settings"]["coverSourceMidweek"], "banner");
        // Idempotent.
        let once = state.clone();
        normalize_profiles(&mut state);
        assert_eq!(state, once);
    }

    #[test]
    fn corrupt_profiles_heal_and_dedupe() {
        let mut state = legacy_state();
        state["profiles"] = json!([
            {"id": "a", "name": "Um", "circuitGroup": "b", "conventionDate": "2026-13-40"},
            {"id": "a", "name": "Dois"},
            "lixo",
            {"name": ""}
        ]);
        state["activeProfileId"] = json!("sumiu");
        normalize_profiles(&mut state);
        let profiles = state["profiles"].as_array().unwrap();
        assert_eq!(profiles.len(), 3);
        assert_eq!(profiles[0]["circuitGroup"], "B");
        assert_eq!(profiles[0]["conventionDate"], "");
        assert_ne!(profiles[0]["id"], profiles[1]["id"]);
        assert_eq!(state["activeProfileId"], profiles[0]["id"]);
    }

    #[test]
    fn switch_mirrors_active_profile() {
        let mut state = legacy_state();
        normalize_profiles(&mut state);
        state["profiles"].as_array_mut().unwrap().push(json!({
            "id": "p2", "name": "Leste",
            "congregation": {"guid": "g2", "id": 74799, "name": "Leste"},
            "circuitSection": "CE-021", "circuitGroup": "A",
            "circuitVisitWeek": "", "conventionDate": "2027-07-16",
            "assemblyDate": "", "memorialDate": "", "coverSourceMidweek": "publication",
            "coverSourceWeekend": "banner", "weekendOpeningSongs": {}
        }));
        state["activeProfileId"] = json!("p2");
        normalize_profiles(&mut state);
        assert_eq!(state["settings"]["congregation"]["guid"], "g2");
        assert_eq!(state["settings"]["circuitGroup"], "A");
        assert_eq!(state["settings"]["conventionDate"], "2027-07-16");
    }

    #[test]
    fn valid_week_rejects_phantom_iso_weeks() {
        assert!(valid_week("2026-W53")); // 2026 has 53 ISO weeks
        assert!(valid_week("2027-W01"));
        assert!(valid_week("2026-W52"));
        assert!(!valid_week("2027-W53")); // 2027 has only 52
        assert!(!valid_week("2026-W00"));
        assert!(!valid_week("2026-W54"));
        assert!(!valid_week("0000-W01"));
        assert!(!valid_week("abcd-Wef"));
        assert!(!valid_week("2026-W5x"));
        assert!(!valid_week("2026-53"));
        assert!(!valid_week(""));
    }

    #[test]
    fn live_gate_reasons() {
        let mut state = json!({"overlay": {"visible": false, "video": {"playing": false}},
            "timer": {"status": "idle"}, "operation": {"timeline": {"phase": "idle"}}});
        assert!(live_reasons(&state).is_empty());
        state["overlay"]["visible"] = json!(true);
        state["timer"]["status"] = json!("running");
        assert_eq!(live_reasons(&state), vec!["overlay", "timer"]);
    }

    #[test]
    fn weekend_songs_capped_in_sanitize() {
        let mut songs = serde_json::Map::new();
        for i in 0..200 {
            songs.insert(format!("2026-{i}"), json!(i));
        }
        songs.insert("x".repeat(100), json!(1));
        let profile = sanitize_profile(
            &json!({"id": "a", "weekendOpeningSongs": Value::Object(songs)}),
            0,
            "a",
        );
        assert!(profile["weekendOpeningSongs"].as_object().unwrap().len() <= 64);
    }
    #[test]
    fn profile_file_roundtrip_and_forgery() {
        let profile = sanitize_profile(
            &json!({
                "id": "p1", "name": "Banguê", "color": "#2a6b77",
                "congregation": {"guid": "g1", "id": 42, "name": "Banguê"},
                "circuitSection": "CE-015", "circuitGroup": "A",
                "obsPassword": "segredo", "session": "token"
            }),
            0,
            "p1",
        );
        let file = profile_file(&profile);
        let text = serde_json::to_string(&file).unwrap();
        assert!(!text.contains("segredo") && !text.contains("token"));
        let parsed = parse_profile_file(&file).unwrap();
        assert_eq!(parsed["name"], "Banguê");
        assert_eq!(parsed["circuitGroup"], "A");
        assert!(parse_profile_file(&json!({"app": "meetingpanel", "kind": "backup"})).is_none());
        assert!(
            parse_profile_file(&json!({"app": "outro", "kind": "congregation-profile",
            "profile": {}}))
            .is_none()
        );
        // Right envelope, no identity: refuse, never invent a profile.
        assert!(parse_profile_file(&json!({"app": "meetingpanel",
            "kind": "congregation-profile", "profile": {}}))
        .is_none());
        assert!(parse_profile_file(&json!({"app": "meetingpanel",
            "kind": "congregation-profile",
            "profile": {"name": "  ", "congregation": {"guid": "", "name": ""}}}))
        .is_none());
        let existing = vec![profile.clone()];
        assert!(import_collision(&existing, &parsed).is_some());
        let other = sanitize_profile(
            &json!({"name": "Outra",
            "congregation": {"guid": "g2", "name": "Outra"}}),
            1,
            "p2",
        );
        assert!(import_collision(&existing, &other).is_none());
    }
}
