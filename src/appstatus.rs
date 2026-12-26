//! Status for the exe's own page (/app): version, uptime, active
//! week, downloads and recent log lines. Read-only; the page's actions
//! reuse the existing update/shutdown routes with their CSRF guard.

use axum::{extract::State, Json};
use serde_json::{json, Value};
use std::{
    io::{Read, Seek, SeekFrom},
    path::Path,
    sync::Arc,
};

/// Only the tail is ever read: the log rotates at 1 MiB, but even an
/// unrotated legacy log must not be loaded whole on every status poll.
const LOG_TAIL_BYTES: u64 = 64 * 1024;

fn read_log_tail(path: &Path) -> String {
    let Ok(mut file) = std::fs::File::open(path) else {
        return String::new();
    };
    let len = file.metadata().map(|m| m.len()).unwrap_or(0);
    let start = len.saturating_sub(LOG_TAIL_BYTES);
    if start > 0 && file.seek(SeekFrom::Start(start)).is_err() {
        return String::new();
    }
    let mut bytes = Vec::with_capacity((len - start) as usize);
    if file.read_to_end(&mut bytes).is_err() {
        return String::new();
    }
    let text = String::from_utf8_lossy(&bytes).into_owned();
    if start > 0 {
        // Drop the partial first line cut by the seek.
        match text.find('\n') {
            Some(at) => text[at + 1..].to_string(),
            None => String::new(),
        }
    } else {
        text
    }
}

fn text(value: &Value, key: &str) -> String {
    value[key].as_str().unwrap_or("").to_string()
}

/// Last `count` non-empty lines, each capped so one huge line cannot
/// bloat the response.
fn log_tail(raw: &str, count: usize) -> Vec<String> {
    let mut lines: Vec<String> = raw
        .lines()
        .filter(|line| !line.trim().is_empty())
        .map(|line| line.chars().take(300).collect())
        .collect();
    if lines.len() > count {
        lines.drain(..lines.len() - count);
    }
    lines
}

/// Display identity only (id/name/color + congregation name), the
/// same reduction the view projection applies: the app page is
/// localhost-only, but it never needs profile settings or secrets.
fn profiles_summary(snapshot: &Value) -> Value {
    let list = snapshot["profiles"].as_array().cloned().unwrap_or_default();
    Value::Array(
        list.iter()
            .map(|profile| {
                json!({
                    "id": text(profile, "id"),
                    "name": text(profile, "name"),
                    "color": text(profile, "color"),
                    "congregation": {"name": text(&profile["congregation"], "name")},
                })
            })
            .collect(),
    )
}

fn meeting_summary(snapshot: &Value) -> Value {
    let meeting = &snapshot["meeting"];
    json!({
        "type": text(meeting, "type"),
        "year": meeting["year"].as_i64().unwrap_or(0),
        "week": meeting["week"].as_i64().unwrap_or(0),
        "dateRange": text(meeting, "dateRange"),
        "publicationTitle": text(&meeting["publication"], "title"),
        "publicationPeriod": text(&meeting["publication"], "period"),
        "fetchedAt": text(meeting, "fetchedAt"),
    })
}

pub async fn status(State(state): State<Arc<crate::AppState>>) -> Json<Value> {
    let snapshot = state.store.snapshot().await;
    let log = read_log_tail(&state.root.join("storage/meetingpanel.log"));
    // Full cache walk off the async worker (big libraries made the
    // app page poll stall every other request).
    let cache_root = state.root.clone();
    let cache_bytes =
        tokio::task::spawn_blocking(move || crate::weekcache::cache_bytes(&cache_root))
            .await
            .unwrap_or(0);
    Json(json!({
        "ok": true,
        "appName": "Meeting Panel",
        "version": env!("CARGO_PKG_VERSION"),
        "port": state.port,
        "pid": std::process::id(),
        "startedAt": state.started_at,
        "uptimeSeconds": state.started.elapsed().as_secs(),
        "tray": cfg!(windows),
        "sourceLanguage": text(&snapshot["settings"], "sourceLanguage"),
        "lanEnabled": snapshot["settings"]["lanEnabled"].as_bool().unwrap_or(false),
        // Só o enum do canal (validado, sem segredo): a janela nativa
        // mostra/troca o canal sem ler o snapshot inteiro.
        "updateChannel": crate::selfupdate::channel_of(&snapshot),
        // Progresso real do apply (fase + bytes/total; percent null =
        // indeterminado honesto) para a barra da janela nativa.
        "updateProgress": crate::selfupdate::update_progress_json(),
        "mdnsEnabled": snapshot["settings"]["mdnsEnabled"].as_bool().unwrap_or(false),
        "autostart": crate::autostart::status_json(
            snapshot["settings"]["autostartEnabled"].as_bool().unwrap_or(false)),
        "lanBound": state.lan_bound,
        "mdnsBound": state.mdns_bound,
        "lanIpValid": crate::pairing::lan_ip().is_some(),
        "lanUrl": if state.lan_bound {
            crate::pairing::lan_ip()
                .map(|ip| format!("http://{ip}:{}/panel", state.port))
                .unwrap_or_default()
        } else { String::new() },
        "revision": snapshot["revision"].as_i64().unwrap_or(0),
        "activeProfileId": text(&snapshot, "activeProfileId"),
        "profiles": profiles_summary(&snapshot),
        "operation": {"rehearsal": snapshot["operation"]["rehearsal"] == true},
        "overlay": {"visible": snapshot["overlay"]["visible"] == true},
        "meeting": meeting_summary(&snapshot),
        "startup": snapshot["startup"].clone(),
        "mediaDownload": snapshot["mediaDownload"].clone(),
        "obs": state.obs.status(),
        "obsConfig": {
            "enabled": snapshot["settings"]["obsEnabled"].as_bool().unwrap_or(false),
            "host": text(&snapshot["settings"], "obsHost"),
            "port": snapshot["settings"]["obsPort"].as_u64().unwrap_or(4455),
            "sceneCover": text(&snapshot["settings"], "obsSceneCover"),
            "scenePart": text(&snapshot["settings"], "obsScenePart"),
            "sceneHidden": text(&snapshot["settings"], "obsSceneHidden"),
            "passwordSet": crate::obs::password_set(&state.root),
        },
        "cacheBytes": cache_bytes,
        "cacheMaxBytes": snapshot["settings"]["cacheMaxGb"].as_i64().unwrap_or(8).clamp(2, 64) as u64 * 1024 * 1024 * 1024,
        "logLines": log_tail(&log, 50),
    }))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn log_tail_keeps_last_lines_capped() {
        let raw = (0..80)
            .map(|i| format!("linha {i}"))
            .collect::<Vec<_>>()
            .join("\n");
        let tail = log_tail(&raw, 50);
        assert_eq!(tail.len(), 50);
        assert_eq!(tail[0], "linha 30");
        assert_eq!(log_tail(&"x".repeat(500), 5)[0].chars().count(), 300);
        assert!(log_tail("", 5).is_empty());
    }

    #[test]
    fn read_log_tail_reads_only_the_end() {
        let dir = std::env::temp_dir().join(format!("mp-log-test-{}", std::process::id()));
        let _ = std::fs::create_dir_all(&dir);
        let path = dir.join("meetingpanel.log");
        let mut raw = "x".repeat((LOG_TAIL_BYTES as usize) + 5000);
        raw.push_str("\nultima linha\n");
        std::fs::write(&path, &raw).unwrap();
        let tail = read_log_tail(&path);
        assert!(tail.len() <= LOG_TAIL_BYTES as usize);
        assert!(tail.ends_with("ultima linha\n"));
        assert!(!tail.starts_with('x'), "partial first line dropped");
        assert_eq!(read_log_tail(&dir.join("missing.log")), "");
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn profiles_summary_keeps_display_identity_only() {
        let summary = profiles_summary(&json!({"profiles": [{
            "id": "p1", "name": "Banguê", "color": "#942924",
            "congregation": {"name": "Banguê - Pacajus CE", "guid": "secret-guid"},
            "settings": {"obsPassword": "nope"},
        }]}));
        assert_eq!(summary[0]["name"], "Banguê");
        assert_eq!(summary[0]["congregation"]["name"], "Banguê - Pacajus CE");
        assert!(summary[0]["congregation"].get("guid").is_none());
        assert!(summary[0].get("settings").is_none());
        assert_eq!(profiles_summary(&json!({})), json!([]));
    }

    #[test]
    fn meeting_summary_tolerates_empty_state() {
        let summary = meeting_summary(&json!({}));
        assert_eq!(summary["type"], "");
        assert_eq!(summary["week"], 0);
    }
}
