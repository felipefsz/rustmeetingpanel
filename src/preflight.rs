//! GET /api/preflight — mirrors Get-PreflightReport (Operation.ps1).
//! Read-only summary over the current state; no network probes and the
//! only disk probe is stat-ing claimed cache files (OBS stays "unknown").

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
    Json(build_report(&state, &app.root)).into_response()
}

/// A `/cache/...` URL only counts as a local copy when the file really
/// exists under root/cache (no traversal, no symlink escape) — a stale
/// downloaded flag or a pruned file must not report "ready offline".
fn cache_file_exists(root: &std::path::Path, url: &str) -> bool {
    let Some(rest) = url.trim().strip_prefix("/cache/") else { return false };
    if rest.is_empty()
        || !rest.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '/' | '-'))
        || rest.split('/').any(|part| part == ".." || part.is_empty())
    {
        return false;
    }
    let cache_root = root.join("cache");
    let target = cache_root.join(rest);
    match (cache_root.canonicalize(), target.canonicalize()) {
        (Ok(base), Ok(real)) => real.starts_with(&base) && real.is_file(),
        _ => false,
    }
}

/// Checklist over a state snapshot; the only I/O is stat-ing the cache
/// files the items claim to have downloaded.
fn build_report(state: &Value, root: &std::path::Path) -> Value {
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
        "cached" => "ok",
        "offline" => "error",
        _ => "unknown",
    };

    let checks = json!([
        {
            "id": "meeting",
            "status": if has_meeting && !program.is_empty() { "ok" } else { "error" },
            "label": "Dados da reunião",
            "detail": if has_meeting && !program.is_empty() {
                format!("Semana {}/{} pronta", meeting["week"], meeting["year"])
                    .replace('"', "")
            } else if has_meeting {
                "Semana sem partes carregadas".to_string()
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
            "detail": if official_media.is_empty() {
                "Nenhuma mídia oficial nesta semana".to_string()
            } else if missing_media > 0 {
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
                "offline" => "Sem conexão com a fonte; vale o que já está no aparelho",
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
    // Live lookup, not just the fields frozen at refresh time: downloads
    // finish AFTER the library was built, so localUrl in the persisted
    // state is stale (empty) while the file already plays locally.
    let local_index = crate::download::LocalMediaIndex::build(root);
    let items: Vec<Value> = official_media
        .iter()
        .map(|item| {
            let url = text(&item["url"]).trim();
            // Downloaded at the best quality that exists counts as local
            // even when the operator ceiling is higher (song max 720p,
            // chosen 1080p): refresh exposes that copy as
            // localUrl/playbackUrl/downloaded while url stays online.
            let local = [text(&item["localUrl"]), text(&item["playbackUrl"]), url]
                    .iter().any(|u| cache_file_exists(root, u))
                || local_index.local_media_for(
                    root,
                    &[url, text(&item["canonicalUrl"]), text(&item["sourceUrl"])],
                    text(&item["id"]),
                ).is_some();
            let (status, detail) = if item["available"] == json!(false) || (url.is_empty() && !local) {
                ("error", "Indisponível")
            } else if local {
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

    json!({
        "ok": true,
        "items": items,
        "checkedAt": crate::clock::utc_iso_micros_z(),
        "checks": checks,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn check<'a>(report: &'a Value, id: &str) -> &'a Value {
        report["checks"].as_array().unwrap().iter()
            .find(|c| c["id"] == id).unwrap()
    }
    fn temp_root(files: &[&str]) -> std::path::PathBuf {
        let root = std::env::temp_dir().join(format!(
            "mp-preflight-{}-{}", std::process::id(),
            std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH)
                .unwrap().as_nanos()));
        for file in files {
            let path = root.join("cache").join(file);
            std::fs::create_dir_all(path.parent().unwrap()).unwrap();
            std::fs::write(path, b"x").unwrap();
        }
        root
    }
    fn pending(report: &Value) -> usize {
        // Same rule as the panel badge: warning + error, checks and items.
        ["checks", "items"].iter()
            .flat_map(|k| report[k].as_array().unwrap())
            .filter(|e| matches!(e["status"].as_str(), Some("warning" | "error")))
            .count()
    }

    #[test]
    fn empty_state_is_honest() {
        // No meeting at all, and a hollow meeting object: neither may claim
        // a ready week, and the badge must show the pending problems.
        for state in [json!({}), json!({"meeting": {}}),
                      json!({"meeting": {"week": 51, "year": 2026, "program": []}})] {
            let report = build_report(&state, &temp_root(&[]));
            assert_eq!(check(&report, "meeting")["status"], "error");
            let detail = check(&report, "meeting")["detail"].as_str().unwrap();
            assert!(!detail.contains("pronta") && !detail.contains("null"), "{detail}");
            assert_eq!(check(&report, "cache")["status"], "unknown");
            assert!(check(&report, "cache")["detail"].as_str().unwrap()
                .contains("Nenhuma mídia"));
            assert!(report["items"].as_array().unwrap().is_empty());
            assert!(pending(&report) >= 2); // meeting error + speakers warning
        }
    }

    #[test]
    fn all_ready_and_offline_detail() {
        let state = json!({
            "meeting": {"week": 51, "year": 2026,
                "program": [{"id": "p1"}],
                "mediaLibrary": [
                    {"id": "m1", "title": "Vídeo", "available": true, "url": "/cache/m1.mp4"},
                    {"id": "m2", "title": "Imagem", "available": true, "url": "https://x/y.jpg"},
                    {"id": "m3", "title": "Sumiu", "available": false, "url": ""}]},
            "overlay": {"speakers": [{"name": "Ana"}, {"name": " "}]},
            "activity": {"onlineStatus": "online"}});
        let report = build_report(&state, &temp_root(&["m1.mp4"]));
        assert_eq!(check(&report, "meeting")["detail"], "Semana 51/2026 pronta");
        assert_eq!(check(&report, "cache")["status"], "warning"); // 1 missing
        let statuses: Vec<&str> = report["items"].as_array().unwrap().iter()
            .map(|i| i["status"].as_str().unwrap()).collect();
        assert_eq!(statuses, ["ok", "warning", "error"]);
        assert_eq!(pending(&report), 3); // cache + online-only + missing

        // Everything local + online + named: nothing pending (all marked).
        let mut ready = state.clone();
        ready["meeting"]["mediaLibrary"] =
            json!([{"id": "m1", "title": "Vídeo", "available": true, "url": "/cache/m1.mp4"}]);
        assert_eq!(pending(&build_report(&ready, &temp_root(&["m1.mp4"]))), 0);

        // Downloaded at the max quality that exists (720p song, 1080p
        // chosen): url stays online but the local copy is ready.
        let mut capped = ready.clone();
        capped["meeting"]["mediaLibrary"] = json!([
            {"id": "s1", "title": "Cântico", "available": true,
             "url": "https://cdn/song_720p.mp4", "downloaded": true,
             "localUrl": "/cache/shared/media/song_720p.mp4",
             "playbackUrl": "/cache/shared/media/song_720p.mp4"}]);
        let report = build_report(&capped, &temp_root(&["shared/media/song_720p.mp4"]));
        assert_eq!(report["items"][0]["status"], "ok");
        assert_eq!(pending(&report), 0);

        // Downloaded after refresh: state has no localUrl at all (stale),
        // but the 720p file + sidecar are on disk and play locally.
        let mut stale = ready.clone();
        stale["meeting"]["mediaLibrary"] = json!([
            {"id": "official-song49", "title": "Cântico 49", "available": true,
             "url": "https://cdn/song_49_1080p.mp4",
             "canonicalUrl": "https://cdn/song_49_1080p.mp4"}]);
        let root = temp_root(&[]);
        let media_dir = root.join("cache/shared/media");
        std::fs::create_dir_all(&media_dir).unwrap();
        let mut mp4 = vec![0u8; 16]; mp4[4..8].copy_from_slice(b"ftyp");
        std::fs::write(media_dir.join("song_49_720p.mp4"), &mp4).unwrap();
        std::fs::write(media_dir.join("song_49_720p.mp4.json"),
            r#"{"id":"official-song49","sourceUrl":"https://cdn/song_49_720p.mp4"}"#).unwrap();
        let report = build_report(&stale, &root);
        assert_eq!(report["items"][0]["status"], "ok", "{}", report["items"][0]);
        assert_eq!(pending(&report), 0);

        // Stale downloaded flag with the file pruned: not local anymore.
        let report = build_report(&capped, &temp_root(&[]));
        assert_eq!(report["items"][0]["status"], "warning");

        // Validated local copy is ready, never "attention".
        let mut cached = ready.clone();
        cached["activity"]["onlineStatus"] = json!("cached");
        let report = build_report(&cached, &temp_root(&["m1.mp4"]));
        assert_eq!(check(&report, "source")["status"], "ok");
        assert_eq!(pending(&report), 0);

        // Offline is an error with an offline explanation, not "unconfirmed".
        let mut offline = ready.clone();
        offline["activity"]["onlineStatus"] = json!("offline");
        let report = build_report(&offline, &temp_root(&[]));
        assert_eq!(check(&report, "source")["status"], "error");
        assert!(check(&report, "source")["detail"].as_str().unwrap().contains("Sem conexão"));
    }
}
