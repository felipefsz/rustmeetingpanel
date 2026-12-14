//! POST /api/video — mirrors Invoke-VideoCommand (src/server/Media.ps1).
//! Success and stale-session guards return the raw state, no wrapper.

use crate::{ops::stop_video, timeline, AppState};
use axum::{body::Bytes, extract::State, http::StatusCode, response::{IntoResponse, Response}, Json};
use serde_json::{json, Value};
use std::sync::Arc;

fn error(message: &str, code: &str, source_id: &str) -> Response {
    (StatusCode::BAD_REQUEST, Json(json!({
        "ok": false, "error": message, "errorCode": code,
        "code": code, "field": "media", "sourceId": source_id,
    }))).into_response()
}

fn text(value: &Value) -> String {
    value.as_str().unwrap_or("").to_string()
}

fn number(value: &Value) -> f64 {
    value.as_f64().unwrap_or(0.0)
}

fn guid() -> String {
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    format!("{:032x}", nanos ^ (std::process::id() as u128) << 64)
}

/// Test-MediaUrl (Media.ps1): `/cache/...` must be a real file under
/// root/cache (no traversal, no symlink escape); anything else must be
/// absolute HTTPS.
fn valid_media_url(root: &std::path::Path, url: &str) -> bool {
    if let Some(rest) = url.strip_prefix("/cache/") {
        if rest.is_empty()
            || !rest.chars().all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '/' | '-'))
            || rest.split('/').any(|part| part == ".." || part.is_empty())
        {
            return false;
        }
        let cache_root = root.join("cache");
        let target = cache_root.join(rest);
        return match (cache_root.canonicalize(), target.canonicalize()) {
            (Ok(base), Ok(real)) => real.starts_with(&base) && real.is_file(),
            _ => false,
        };
    }
    reqwest::Url::parse(url)
        .map(|parsed| parsed.scheme() == "https" && parsed.host_str().is_some())
        .unwrap_or(false)
}

fn written_language(state: &Value) -> &'static str {
    if state["settings"]["sourceLanguage"] == "en" { "E" } else { "T" }
}

fn find_reference<'a>(state: &'a Value, body: &Value) -> Option<&'a Value> {
    let id = text(&body["id"]);
    let source_id = text(&body["sourceId"]);
    let items = state["mediaItems"].as_array().into_iter().flatten()
        .chain(state["meeting"]["mediaLibrary"].as_array().into_iter().flatten());
    items.filter(|item| item.is_object()).find(|item| {
        (!id.is_empty() && text(&item["id"]) == id)
            || (!source_id.is_empty() && text(&item["sourceId"]) == source_id)
    })
}

pub async fn video(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => return error("Corpo da solicitação inválido.", "", ""),
    };
    let source_id = if body.get("sourceId").is_some() {
        text(&body["sourceId"])
    } else {
        text(&body["id"])
    };
    let action = text(&body["action"]);
    let current = app.store.snapshot().await;
    let video = &current["overlay"]["video"];
    let session = text(&body["sessionId"]);

    // Stale-session guard: silent 200 with unchanged state.
    if matches!(action.as_str(), "stop" | "setTitle" | "pause" | "resume" | "seek" | "volume")
        && !session.is_empty() && session != text(&video["sessionId"]) {
        return Json(current).into_response();
    }
    if matches!(action.as_str(), "sync" | "ended" | "error") {
        let stale = text(&video["url"]).is_empty()
            || video["mediaType"] == "image"
            || session != text(&video["sessionId"])
            || body["commandRevision"].as_i64().unwrap_or(0)
                != video["commandRevision"].as_i64().unwrap_or(0);
        if stale {
            return Json(current).into_response();
        }
        if action == "sync" {
            // Telemetry only (Media.ps1): update position/status in place,
            // no revision bump, no save. Discarding it left the panel
            // preview (mini + maximized) frozen at 0:00.
            let session_id = session.clone();
            let command_revision = body["commandRevision"].as_i64().unwrap_or(0);
            let current_time = number(&body["currentTime"]).max(0.0);
            let duration = number(&body["duration"]).max(0.0);
            let status = text(&body["status"]);
            let state = app.store.update_quiet(|state| {
                let video = &mut state["overlay"]["video"];
                if text(&video["sessionId"]) != session_id
                    || video["commandRevision"].as_i64().unwrap_or(0) != command_revision {
                    return;
                }
                video["currentTime"] = json!(current_time);
                if duration > 0.0 { video["duration"] = json!(duration); }
                video["status"] = json!(status);
                video["observedStatus"] = json!(status);
                video["telemetryAt"] = json!(std::time::SystemTime::now()
                    .duration_since(std::time::UNIX_EPOCH)
                    .map(|d| d.as_millis() as i64).unwrap_or(0));
            }).await;
            return Json(state).into_response();
        }
    }

    // Validate play before mutating.
    let mut play: Option<Value> = None;
    let mut play_media: Value = json!({});
    if action == "play" {
        let reference = find_reference(&current, &body).cloned();
        let field = |name: &str| -> String {
            reference.as_ref().map(|r| text(&r[name])).filter(|v| !v.is_empty())
                .unwrap_or_else(|| text(&body[name]))
        };
        let mut url = reference.as_ref().map(|r| text(&r["url"]))
            .filter(|v| !v.is_empty()).unwrap_or_else(|| text(&body["url"]));
        if !valid_media_url(&app.root, &url) {
            return error("Selecione uma mídia válida antes de exibir.", "mediaInvalid", &source_id);
        }
        // Prefer the copy saved on this computer (Get-LocalMediaUrl).
        if let Some(local) = crate::download::local_media_url(&app.root, &url) {
            url = local;
        }
        let mut title = field("title");
        let mut poster = field("poster");
        let mut duration = reference.as_ref()
            .map(|r| number(&r["duration"]).max(number(&r["Duration"])))
            .filter(|v| *v > 0.0)
            .unwrap_or_else(|| number(&body["duration"]).max(number(&body["Duration"])));
        // Finder link (jw.org ...?lank=pub-...) resolves to the direct file;
        // a malformed lank is an error, never a playable page.
        let finder_link = reqwest::Url::parse(&url).map(|parsed| {
            parsed.host_str().map(|host| host == "jw.org" || host.ends_with(".jw.org"))
                .unwrap_or(false)
                && parsed.query_pairs().any(|(key, _)| key == "lank")
        }).unwrap_or(false);
        if finder_link {
            let client = reqwest::Client::builder()
                .timeout(std::time::Duration::from_secs(20))
                .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
                .build().unwrap_or_default();
            match crate::refresh::resolve_lank(&client, &url, written_language(&current)).await {
                Some(resolved) => {
                    url = crate::download::local_media_url(&app.root, &resolved.url)
                        .unwrap_or(resolved.url);
                    duration = resolved.duration;
                    if title.is_empty() { title = resolved.title; }
                    if poster.is_empty() { poster = resolved.poster; }
                }
                None => return error(
                    "Não foi possível resolver esse vídeo JW no idioma selecionado.",
                    "mediaInvalid", &source_id),
            }
        }
        play_media = reference.clone().unwrap_or_else(|| body.clone());
        let section = field("sectionKey");
        let media_type = if field("type") == "image" { "image" } else { "video" };
        play = Some(json!({
            "url": url,
            "title": title,
            "description": field("description"),
            "poster": poster,
            "duration": duration,
            "currentTime": 0,
            "playing": media_type == "video",
            "desiredPlaying": media_type == "video",
            "observedStatus": "loading",
            "sourceId": reference.as_ref().map(|r| text(&r["id"]))
                .filter(|v| !v.is_empty()).unwrap_or_else(|| text(&body["id"])),
            "volume": video["volume"].clone(),
            "mediaType": media_type,
            "sessionId": guid(),
            "commandRevision": 1,
            "seekRevision": 0,
            "seekPosition": 0,
            "status": "loading",
            "error": "",
            "showTitle": false,
            "sectionKey": if matches!(section.as_str(), "treasures" | "ministry" | "life" | "neutral") { section } else { "neutral".into() },
            "partId": field("partId"),
        }));
    }
    match action.as_str() {
        "play" | "stop" | "ended" | "error" => {}
        "setTitle" if text(&video["url"]).is_empty() => {
            return error("Nenhuma mídia está em exibição.", "", &source_id);
        }
        "pause" | "resume" | "seek" | "volume" if text(&video["url"]).is_empty() => {
            return error("Nenhum vídeo foi selecionado.", "noVideoSelected", &source_id);
        }
        "setTitle" | "pause" | "resume" | "seek" | "volume" => {}
        _ => return error("Comando de vídeo inválido.", "invalidVideoCommand", &source_id),
    }

    let state = app.store.update(|state| {
        match action.as_str() {
            "play" => {
                let new_video = play.clone().unwrap_or(json!({}));
                let media_type = text(&new_video["mediaType"]);
                state["overlay"]["video"] = new_video;
                timeline::set_automatic_media(
                    state, &play_media, crate::clock::now(), &guid(),
                );
                state["overlay"]["visible"] = json!(true);
                state["overlay"]["mode"] = json!(if media_type == "image" { "image" } else { "video" });
                state["overlay"]["activeSpeakerIndices"] = json!([]);
            }
            "stop" | "ended" => {
                // Close song segment before video state is wiped.
                let video_before = state["overlay"]["video"].clone();
                timeline::close_song_media(
                    state, &video_before, action == "ended",
                    crate::clock::now(),
                );
                stop_video(state);
            }
            "error" => {
                let v = &mut state["overlay"]["video"];
                v["playing"] = json!(false);
                v["desiredPlaying"] = json!(false);
                v["status"] = json!("error");
                v["observedStatus"] = json!("error");
                v["error"] = json!("Não foi possível reproduzir este vídeo. Verifique o arquivo, o formato e a conexão.");
            }
            "setTitle" => {
                let v = &mut state["overlay"]["video"];
                let show = v["mediaType"] == "image" && body["visible"].as_bool().unwrap_or(false);
                v["showTitle"] = json!(show);
                v["commandRevision"] = json!(v["commandRevision"].as_i64().unwrap_or(0) + 1);
            }
            _ => {
                let v = &mut state["overlay"]["video"];
                match action.as_str() {
                    "pause" => {
                        v["playing"] = json!(false);
                        v["desiredPlaying"] = json!(false);
                        v["status"] = json!("paused");
                    }
                    "resume" => {
                        v["playing"] = json!(true);
                        v["desiredPlaying"] = json!(true);
                        v["status"] = json!("loading");
                        v["error"] = json!("");
                    }
                    "volume" => {
                        v["volume"] = json!(number(&body["volume"]).clamp(0.0, 100.0));
                    }
                    "seek" => {
                        let mut position = number(&body["position"]).max(0.0);
                        let duration = number(&v["duration"]);
                        if duration > 0.0 { position = position.min(duration); }
                        v["currentTime"] = json!(position);
                        v["seekPosition"] = json!(position);
                        v["seekRevision"] = json!(v["seekRevision"].as_i64().unwrap_or(0) + 1);
                    }
                    _ => {}
                }
                v["commandRevision"] = json!(v["commandRevision"].as_i64().unwrap_or(0) + 1);
            }
        }
    }).await;
    Json(state).into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn cache_url_must_be_real_file() {
        let root = std::env::temp_dir().join(format!("mp-video-{}", std::process::id()));
        let dir = root.join("cache/shared/media");
        std::fs::create_dir_all(&dir).unwrap();
        std::fs::write(dir.join("a.mp4"), b"x").unwrap();
        assert!(valid_media_url(&root, "/cache/shared/media/a.mp4"));
        assert!(!valid_media_url(&root, "/cache/shared/media/missing.mp4"));
        assert!(!valid_media_url(&root, "/cache/../storage/state.json"));
        assert!(!valid_media_url(&root, "/cache/shared/media"));
        assert!(valid_media_url(&root, "https://b.jw-cdn.org/x.mp4"));
        assert!(!valid_media_url(&root, "http://b.jw-cdn.org/x.mp4"));
        assert!(!valid_media_url(&root, "javascript:alert(1)"));
        let _ = std::fs::remove_dir_all(&root);
    }
}
