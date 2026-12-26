//! POST /api/video — mirrors Invoke-VideoCommand (src/server/Media.ps1).
//! Legacy success and stale-session guards return the raw state, no
//! wrapper. Bloco 16: operational commands (play/stop/pause/resume/
//! seek/volume/setTitle) accept the same `commandId` /
//! `Idempotency-Key` dedupe as /api/action|timer|speaker — a retry
//! after a timeout must not restart the song with a fresh session,
//! bump `commandRevision` again (invalidating owner telemetry) or
//! re-close the timeline segment. Sending a command id (or
//! `ack:"compact"`) opts into the ack body; telemetry reports
//! (sync/ended/error, session+revision guarded) and resolve stay
//! outside dedupe, as before.

use crate::{ops::stop_video, timeline, AppState};
use axum::{
    body::Bytes,
    extract::State,
    http::StatusCode,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::sync::Arc;

fn error(message: &str, code: &str, source_id: &str) -> Response {
    (
        StatusCode::BAD_REQUEST,
        Json(json!({
            "ok": false, "error": message, "errorCode": code,
            "code": code, "field": "media", "sourceId": source_id,
        })),
    )
        .into_response()
}

fn text(value: &Value) -> String {
    value.as_str().unwrap_or("").to_string()
}

fn number(value: &Value) -> f64 {
    value.as_f64().unwrap_or(0.0)
}

fn guid() -> String {
    crate::ids::guid()
}

/// Test-MediaUrl (Media.ps1): `/cache/...` must be a real file under
/// root/cache (no traversal, no symlink escape); anything else must be
/// absolute HTTPS.
fn valid_media_url(root: &std::path::Path, url: &str) -> bool {
    if let Some(rest) = url.strip_prefix("/cache/") {
        if rest.is_empty()
            || !rest
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '/' | '-'))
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
    if state["settings"]["sourceLanguage"] == "en" {
        "E"
    } else {
        "T"
    }
}

fn find_reference<'a>(state: &'a Value, body: &Value) -> Option<&'a Value> {
    let id = text(&body["id"]);
    let source_id = text(&body["sourceId"]);
    let items: Vec<&Value> = state["mediaItems"]
        .as_array()
        .into_iter()
        .flatten()
        .chain(
            state["meeting"]["mediaLibrary"]
                .as_array()
                .into_iter()
                .flatten(),
        )
        .filter(|item| item.is_object())
        .collect();
    // Id exato primeiro (bloco 25): uma cópia custom com
    // sourceId = id do oficial casava antes do item tocado, o play
    // nascia com a identidade da cópia e app/painel não reconheciam
    // a pré-selecionada como no ar (título divergia do overlay).
    if !id.is_empty() {
        if let Some(item) = items.iter().find(|item| text(&item["id"]) == id) {
            return Some(item);
        }
    }
    if source_id.is_empty() {
        return None;
    }
    items
        .into_iter()
        .find(|item| text(&item["sourceId"]) == source_id || text(&item["id"]) == source_id)
}

/// Overlay telemetry guard: same session + command revision, and only
/// "error" may report for an image (sync/ended have no image meaning).
fn telemetry_stale(video: &Value, action: &str, session: &str, command_revision: i64) -> bool {
    text(&video["url"]).is_empty()
        || (video["mediaType"] == "image" && action != "error")
        || session != text(&video["sessionId"])
        || command_revision != video["commandRevision"].as_i64().unwrap_or(0)
}

/// A report cannot teleport: position is bounded by the last seek
/// target plus real elapsed time since the session started (small
/// slack for clock/buffer jitter). This rejects a stale preview
/// element reporting the previous song's clock/ended into a fresh
/// session. Sessions without a start stamp (legacy/tests) pass.
fn telemetry_position_plausible(video: &Value, position: f64, now_ms: i64) -> bool {
    let started = video["sessionStartedAt"].as_i64().unwrap_or(0);
    if started <= 0 || position <= 0.0 {
        return true;
    }
    let age = ((now_ms - started) as f64 / 1000.0).max(0.0);
    let seek = number(&video["seekPosition"]).max(0.0);
    position <= seek + age + 2.0
}

/// Anchor stamp for a telemetry sample: the owner's own sampling
/// instant (`sampledAt`, its wall clock) when it is plausibly in
/// the server's frame — overlay/panel normally run on the same PC,
/// so this removes the POST transit that used to age every sample
/// (clients extrapolated from receipt time and sat behind the
/// overlay by that transit). A skewed owner clock (|diff| > 2 s)
/// falls back to server receipt time, the old behavior.
fn telemetry_anchor_ms(sampled_at_ms: i64, now_ms: i64) -> i64 {
    // Narrow window: same-PC/LAN transit is milliseconds, so a
    // sample stamped far from receipt is a skewed owner clock,
    // not transit — trusting it would offset every follower by
    // the skew. Future stamps are skew by definition.
    if sampled_at_ms > 0 && sampled_at_ms <= now_ms && now_ms - sampled_at_ms <= 300 {
        sampled_at_ms
    } else {
        now_ms
    }
}

/// Only the elected audio owner reports position/end. Panel
/// fallback: the elected panel page whose SSE dropped (polling
/// fallback, no panel registered anymore) still owns preview audio,
/// so its matching id reports keep the anchor fresh for a later
/// overlay handoff; a second registered panel never matches. An
/// overlay in polling fallback does NOT get this pass — presence
/// already handed audio to the panel, and both reporting would
/// fight over the anchor.
fn telemetry_is_owner(
    source: &str,
    source_client: &str,
    owner_client: &str,
    source_registered: bool,
    panel_clients: usize,
) -> bool {
    match source {
        "panel" => {
            owner_client == "panel"
                || (!source_client.is_empty()
                    && source_client == owner_client
                    && (source_registered
                        || (panel_clients == 0 && owner_client.starts_with("panel-"))))
        }
        "overlay" => {
            !source_client.is_empty() && source_client == owner_client && source_registered
        }
        _ => false,
    }
}

/// A stop/ended naming a session that is no longer current must
/// not close the session that replaced it. The snapshot guard at
/// request start is not enough: an ended retry (or the throttled
/// ended re-report) can land after the operator already started
/// the next media, so this is re-checked inside the store lock.
/// No session named (legacy/app stop) still applies.
fn stop_session_stale(video: &Value, session: &str) -> bool {
    !session.is_empty() && session != text(&video["sessionId"])
}

/// Plain-language playback failure (PT source + stable i18n code).
fn playback_error(media_type: &str) -> (&'static str, &'static str) {
    if media_type == "image" {
        ("Não foi possível exibir esta imagem. O arquivo pode estar danificado ou ser grande demais. Escolha outra imagem.",
         "imageDisplayFailed")
    } else {
        (
            "Não foi possível reproduzir este vídeo. Verifique o arquivo, o formato e a conexão.",
            "mediaPlaybackFailed",
        )
    }
}

/// Apply a playback-error report. Returns false when this session
/// already carries the error: a corrupt image re-firing `error` on
/// every SSE re-render must not bump the revision / persist forever
/// (the overlay also stops re-setting src; this is the server half).
fn apply_playback_error(video: &mut Value) -> bool {
    if video["status"] == "error" && !text(&video["errorCode"]).is_empty() {
        return false;
    }
    let (message, code) = playback_error(&text(&video["mediaType"]));
    video["playing"] = json!(false);
    video["desiredPlaying"] = json!(false);
    video["status"] = json!("error");
    video["observedStatus"] = json!("error");
    video["error"] = json!(message);
    video["errorCode"] = json!(code);
    true
}

/// Seek command (Frente A): the target is NOT playing yet — the
/// owner element still has to seek/buffer, so status drops to
/// "loading" (anchor frozen at the target, followers held) until
/// the owner's seeked/playing report confirms. Keeping "playing"
/// extrapolated the anchor ahead of the real element and the
/// seeked telemetry then pulled panel/app sliders backwards.
/// Paused seek stays "paused" at the exact target.
fn apply_seek(video: &mut Value, position: f64, now_ms: i64) {
    let mut position = position.max(0.0);
    let duration = number(&video["duration"]);
    if duration > 0.0 {
        position = position.min(duration);
    }
    video["currentTime"] = json!(position);
    video["seekPosition"] = json!(position);
    // Anchor the target at now (bloco 16): with the old
    // telemetryAt, clients interpolated target + up to 6 s of
    // sample age and the preview/HUD jumped ahead of the seek
    // until the next sync.
    video["telemetryAt"] = json!(now_ms);
    video["seekRevision"] = json!(video["seekRevision"].as_i64().unwrap_or(0) + 1);
    let status = if video["playing"] == true || video["desiredPlaying"] == true {
        "loading"
    } else {
        "paused"
    };
    video["status"] = json!(status);
    video["observedStatus"] = json!(status);
}

pub async fn video(
    State(app): State<Arc<AppState>>,
    headers: axum::http::HeaderMap,
    raw: Bytes,
) -> Response {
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
    // Dedupe scope: operational commands only. Telemetry is already
    // session+commandRevision guarded and idempotent; resolve has
    // no state to apply twice.
    let operational = matches!(
        action.as_str(),
        "play" | "stop" | "pause" | "resume" | "seek" | "volume" | "setTitle"
    );
    let command_id = if operational {
        crate::store::command_id_from(&body, &headers)
    } else {
        None
    };
    let ack = command_id.is_some() || crate::store::compact_ack(&body);
    let current = app.store.snapshot().await;
    // Retry of an applied command: ack as duplicate before the
    // stale-session guard (a retried stop's session is already
    // cleared) and before play validation/resolve (network work a
    // duplicate must not redo, and whose failure must not turn an
    // applied play into an error). The locked check in
    // update_command_if remains authoritative for races.
    if let Some(id) = &command_id {
        if let Some(applied) = app.store.command_applied_revision("video", id) {
            return Json(crate::store::ack_body(
                &current,
                Some(id),
                true,
                applied,
                crate::store::compact_ack(&body),
            ))
            .into_response();
        }
    }
    let video = &current["overlay"]["video"];
    let session = text(&body["sessionId"]);

    // Stale-session guard: silent 200 with unchanged state.
    if matches!(
        action.as_str(),
        "stop" | "setTitle" | "pause" | "resume" | "seek" | "volume"
    ) && !session.is_empty()
        && session != text(&video["sessionId"])
    {
        return Json(current).into_response();
    }
    if matches!(action.as_str(), "sync" | "ended" | "error") {
        // sync/ended are video-only; error must also accept images, or a
        // corrupt image leaves the overlay blank while the panel still
        // says "image on air" (dead screen, no plain-language warning).
        let stale = telemetry_stale(
            video,
            &action,
            &session,
            body["commandRevision"].as_i64().unwrap_or(0),
        );
        // Only the elected audio owner reports position/end: a muted
        // follower overlay (or the muted panel) must never fight the
        // owner's clock or close the segment. Overlay reports carry
        // the per-page clientId elected in events.rs; a second overlay
        // is rejected even though audioOwner == "overlay". Image
        // errors are the exception: any registered overlay (or a
        // legacy loopback report) may surface a corrupt image.
        let source = text(&body["source"]);
        let source_client = text(&body["sourceClientId"]);
        let presence = crate::events::audio_presence();
        let owner_client = text(&video["audioOwnerClientId"]);
        let owner_client = if owner_client.is_empty() {
            presence.owner_client_id.clone()
        } else {
            owner_client
        };
        let source_registered = match source.as_str() {
            "panel" => crate::events::is_panel_client(&source_client),
            "overlay" => crate::events::is_overlay_client(&source_client),
            _ => false,
        };
        let is_owner = telemetry_is_owner(
            &source,
            &source_client,
            &owner_client,
            source_registered,
            crate::events::panel_clients(),
        );
        // Displaced-owner reclaim (bloco 24): the incapable owner
        // the virtual clock displaced (autoplay unblocked, element
        // revived) takes the clock back by reporting real playing
        // at the anchor it was following muted — or its real end
        // when duration was unknown to the server. A report far
        // behind the anchor is the old local clock, not a reclaim.
        let displaced = text(&video["displacedOwnerClientId"]);
        let reclaim = owner_client == "server"
            && !displaced.is_empty()
            && source_client == displaced
            && source_registered
            && (action == "ended"
                || (action == "sync"
                    && text(&body["status"]) == "playing"
                    && number(&body["currentTime"]) + 2.0
                        >= timeline::anchored_video_position(video, crate::clock::now_ms())));
        let image_error = action == "error"
            && video["mediaType"] == "image"
            && (source.is_empty()
                || (source == "overlay" && crate::events::is_overlay_client(&source_client)));
        if stale || !(is_owner || image_error || reclaim) {
            return Json(current).into_response();
        }
        // A stale preview element can fire `ended` for the previous
        // song after a new session started. Reject an end that is
        // nowhere near this session's duration; a real end reports
        // currentTime/duration at (or past) the finish.
        if matches!(action.as_str(), "sync" | "ended") {
            let now_ms = crate::clock::now_ms();
            if !telemetry_position_plausible(video, number(&body["currentTime"]), now_ms) {
                return Json(current).into_response();
            }
        }
        if action == "ended" {
            let duration = number(&video["duration"]).max(number(&body["duration"]));
            let position = number(&body["currentTime"]);
            if duration > 0.0 && position > 0.0 && position < duration * 0.9 {
                return Json(current).into_response();
            }
        }
        // A just-opened owner still sits at 0 before its join seek
        // lands; that report must not overwrite the frozen position
        // (the panel then seeks back and the song repeats). Real
        // positions never regress seconds without a seek command,
        // and a seek command already moved state currentTime.
        if action == "sync"
            && video["playing"] == true
            && number(&body["currentTime"]) + 2.0 < number(&video["currentTime"])
        {
            return Json(current).into_response();
        }
        if action == "sync" {
            // Telemetry only (Media.ps1): update position/status in place,
            // no revision bump, no save. Discarding it left the panel
            // preview (mini + maximized) frozen at 0:00. NET-01: the
            // reply is a small ack, not the whole state — senders ignore
            // it and state flows over SSE.
            let session_id = session.clone();
            let command_revision = body["commandRevision"].as_i64().unwrap_or(0);
            let sampled_at = body["sampledAt"].as_i64().unwrap_or(0);
            let duration = number(&body["duration"]).max(0.0);
            let mut current_time = number(&body["currentTime"]).max(0.0);
            if duration > 0.0 {
                current_time = current_time.min(duration);
            }
            let status = text(&body["status"]);
            let reclaim_owner = if reclaim {
                Some((source.clone(), source_client.clone()))
            } else {
                None
            };
            let state = app
                .store
                .update_quiet(|state| {
                    let video = &mut state["overlay"]["video"];
                    if text(&video["sessionId"]) != session_id
                        || video["commandRevision"].as_i64().unwrap_or(0) != command_revision
                    {
                        return;
                    }
                    // Anti-flap (bloco 23): dip de buffer do dono não
                    // rebaixa playing->loading; loading só no início.
                    let status = if status == "loading"
                        && text(&video["status"]) == "playing"
                        && current_time > number(&video["currentTime"]) + 0.25
                    {
                        "playing".to_string()
                    } else {
                        status
                    };
                    video["currentTime"] = json!(current_time);
                    if duration > 0.0 {
                        video["duration"] = json!(duration);
                    }
                    video["status"] = json!(status);
                    video["observedStatus"] = json!(status);
                    // Anchor stamp: currentTime was true at
                    // telemetryAt (owner sampling instant when in
                    // the server frame, else receipt); clients
                    // interpolate from the pair (blocos 16/20).
                    video["telemetryAt"] =
                        json!(telemetry_anchor_ms(sampled_at, crate::clock::now_ms()));
                    if let Some((kind, id)) = &reclaim_owner {
                        if video["audioOwnerClientId"] == "server" {
                            video["audioOwner"] = json!(kind);
                            video["audioOwnerClientId"] = json!(id);
                            video["displacedOwnerClientId"] = json!("");
                        }
                    }
                })
                .await;
            return Json(json!({"ok": true, "revision": state["revision"]})).into_response();
        }
        if action == "error" {
            // Idempotent inside the lock: repeats of the same session's
            // error return the state untouched (no bump, no persist).
            let session_id = session.clone();
            let command_revision = body["commandRevision"].as_i64().unwrap_or(0);
            let (state, _) = app
                .store
                .update_if(|state| {
                    let video = &mut state["overlay"]["video"];
                    if text(&video["sessionId"]) != session_id
                        || video["commandRevision"].as_i64().unwrap_or(0) != command_revision
                    {
                        return false;
                    }
                    apply_playback_error(video)
                })
                .await;
            return Json(state).into_response();
        }
    }

    // Selection warm-up: resolve a finder (lank) link ahead of play so
    // the click does not wait on GETPUBMEDIALINKS. No state change;
    // resolve_lank only accepts jw.org finder URLs and caches the
    // result, so the later play reuses it. Operate-role only, like
    // every /api/video POST (auth.rs).
    if action == "resolve" {
        let url = text(&body["url"]);
        let client = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(20))
            .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
            .build()
            .unwrap_or_default();
        let quality = current["settings"]["videoQuality"]
            .as_str()
            .unwrap_or("720p")
            .to_string();
        return match crate::refresh::resolve_lank(
            &client,
            &url,
            written_language(&current),
            &quality,
        )
        .await
        {
            Some(resolved) => Json(json!({"ok": true, "resolved": {
                "url": resolved.url, "poster": resolved.poster,
                "duration": resolved.duration, "title": resolved.title
            }}))
            .into_response(),
            None => error(
                "Não foi possível resolver esse vídeo JW no idioma selecionado.",
                "mediaInvalid",
                &source_id,
            ),
        };
    }

    // Validate play before mutating.
    let mut play: Option<Value> = None;
    let mut play_media: Value = json!({});
    // Bloco 19: pôster resolvido de item salvo sem pôster volta
    // gravado no item — em spawn DEPOIS do play (id, pôster https):
    // baixar antes atrasava o play até o timeout do download.
    let mut poster_backfill: Option<(String, String)> = None;
    if action == "play" {
        let reference = find_reference(&current, &body).cloned();
        let field = |name: &str| -> String {
            reference
                .as_ref()
                .map(|r| text(&r[name]))
                .filter(|v| !v.is_empty())
                .unwrap_or_else(|| text(&body[name]))
        };
        let mut url = reference
            .as_ref()
            .map(|r| text(&r["url"]))
            .filter(|v| !v.is_empty())
            .unwrap_or_else(|| text(&body["url"]));
        if !valid_media_url(&app.root, &url) {
            return error(
                "Selecione uma mídia válida antes de exibir.",
                "mediaInvalid",
                &source_id,
            );
        }
        // Prefer the copy saved on this computer: exact URL, canonical
        // URL, same item id in a download sidecar, or the same video
        // downloaded at another quality. Local always beats online.
        let canonical = reference
            .as_ref()
            .map(|r| text(&r["canonicalUrl"]))
            .unwrap_or_default();
        let local_url = reference
            .as_ref()
            .map(|r| text(&r["localUrl"]))
            .filter(|v| valid_media_url(&app.root, v));
        if let Some(local) = local_url.or_else(|| {
            crate::download::local_media_for(&app.root, &[&url, &canonical], &source_id)
        }) {
            url = local;
        }
        let mut title = field("title");
        let mut poster = field("poster");
        let mut duration = reference
            .as_ref()
            .map(|r| number(&r["duration"]).max(number(&r["Duration"])))
            .filter(|v| *v > 0.0)
            .unwrap_or_else(|| number(&body["duration"]).max(number(&body["Duration"])));
        // Finder link (jw.org ...?lank=pub-...) resolves to the direct file;
        // a malformed lank is an error, never a playable page.
        let finder_link = reqwest::Url::parse(&url)
            .map(|parsed| {
                parsed
                    .host_str()
                    .map(|host| host == "jw.org" || host.ends_with(".jw.org"))
                    .unwrap_or(false)
                    && parsed.query_pairs().any(|(key, _)| key == "lank")
            })
            .unwrap_or(false);
        if finder_link {
            let client = reqwest::Client::builder()
                .timeout(std::time::Duration::from_secs(20))
                .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
                .build()
                .unwrap_or_default();
            let quality = current["settings"]["videoQuality"]
                .as_str()
                .unwrap_or("720p")
                .to_string();
            match crate::refresh::resolve_lank(&client, &url, written_language(&current), &quality)
                .await
            {
                Some(resolved) => {
                    url = crate::download::local_media_for(
                        &app.root,
                        &[&resolved.url, &canonical],
                        &source_id,
                    )
                    .unwrap_or(resolved.url);
                    duration = resolved.duration;
                    if title.is_empty() {
                        title = resolved.title;
                    }
                    if poster.is_empty() {
                        poster = resolved.poster.clone();
                        // Item já salvo sem pôster: backfill em spawn
                        // pós-play (abaixo); o play já sai com o https.
                        if let Some(item) =
                            reference.as_ref().filter(|r| !text(&r["id"]).is_empty())
                        {
                            if !resolved.poster.is_empty() {
                                poster_backfill =
                                    Some((text(&item["id"]), resolved.poster.clone()));
                            }
                        }
                    }
                }
                None => {
                    return error(
                        "Não foi possível resolver esse vídeo JW no idioma selecionado.",
                        "mediaInvalid",
                        &source_id,
                    )
                }
            }
        }
        play_media = reference.clone().unwrap_or_else(|| body.clone());
        let section = field("sectionKey");
        let media_type = if field("type") == "image" {
            "image"
        } else {
            "video"
        };
        // Identidade = item tocado (bloco 25): painel compara
        // sourceId === item.id e o app id/sourceId; nascer com o id
        // da referência (cópia/outra ocorrência) fazia a selecionada
        // não ser reconhecida como no ar.
        let play_source_id = [text(&body["id"])]
            .into_iter()
            .chain(reference.as_ref().map(|r| text(&r["id"])))
            .chain([text(&body["sourceId"])])
            .find(|v| !v.is_empty())
            .unwrap_or_default();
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
            "sourceId": play_source_id,
            "volume": video["volume"].clone(),
            "mediaType": media_type,
            "sessionId": guid(),
            "commandRevision": 1,
            "seekRevision": 0,
            "seekPosition": 0,
            "status": "loading",
            "error": "",
            "errorCode": "",
            // showTitle atômico no play (bloco 19, só imagem como
            // no setTitle): sem o segundo comando, que podia pousar
            // em outra sessão/mídia.
            "showTitle": media_type == "image"
                && body["showTitle"].as_bool().unwrap_or(false),
            "sectionKey": if matches!(section.as_str(), "treasures" | "ministry" | "life" | "neutral") { section } else { "neutral".into() },
            "partId": field("partId"),
            "overlayClients": crate::events::overlay_clients(),
            "audioOwner": crate::events::audio_owner(),
            "audioOwnerClientId": crate::events::audio_owner_client_id(),
            "displacedOwnerClientId": "",
            "telemetryAt": crate::clock::now_ms(),
            "sessionStartedAt": crate::clock::now_ms(),
        }));
    }
    match action.as_str() {
        "play" | "stop" | "ended" | "error" => {}
        "setTitle" if text(&video["url"]).is_empty() => {
            return error("Nenhuma mídia está em exibição.", "", &source_id);
        }
        "pause" | "resume" | "seek" | "volume" if text(&video["url"]).is_empty() => {
            return error(
                "Nenhum vídeo foi selecionado.",
                "noVideoSelected",
                &source_id,
            );
        }
        "setTitle" | "pause" | "resume" | "seek" | "volume" => {}
        _ => {
            return error(
                "Comando de vídeo inválido.",
                "invalidVideoCommand",
                &source_id,
            )
        }
    }

    // One locked pass with dedupe (bloco 16): a duplicate commandId
    // runs nothing — no fresh play session, no second commandRevision
    // bump, no re-closed song segment.
    let outcome = app
        .store
        .update_command_if("video", command_id.as_deref(), |state| {
            match action.as_str() {
                "play" => {
                    let new_video = play.clone().unwrap_or(json!({}));
                    let media_type = text(&new_video["mediaType"]);
                    state["overlay"]["video"] = new_video;
                    timeline::set_automatic_media(
                        state,
                        &play_media,
                        crate::clock::steady_now(),
                        &guid(),
                    );
                    state["overlay"]["visible"] = json!(true);
                    state["overlay"]["mode"] = json!(if media_type == "image" {
                        "image"
                    } else {
                        "video"
                    });
                    state["overlay"]["activeSpeakerIndices"] = json!([]);
                }
                "stop" | "ended" => {
                    if stop_session_stale(&state["overlay"]["video"], &session) {
                        return false;
                    }
                    // Close song segment before video state is wiped.
                    let video_before = state["overlay"]["video"].clone();
                    timeline::close_song_media(
                        state,
                        &video_before,
                        action == "ended",
                        crate::clock::steady_now(),
                    );
                    stop_video(state);
                }
                "error" => {
                    apply_playback_error(&mut state["overlay"]["video"]);
                }
                "setTitle" => {
                    let v = &mut state["overlay"]["video"];
                    let show =
                        v["mediaType"] == "image" && body["visible"].as_bool().unwrap_or(false);
                    v["showTitle"] = json!(show);
                    v["commandRevision"] = json!(v["commandRevision"].as_i64().unwrap_or(0) + 1);
                }
                _ => {
                    let v = &mut state["overlay"]["video"];
                    match action.as_str() {
                        "pause" => {
                            // Freeze the anchor at the interpolated
                            // position (bloco 16): the last sample can
                            // be ~5 s old, and pausing on it made the
                            // displayed position jump backwards until
                            // the owner's paused sync landed.
                            let now_ms = crate::clock::now_ms();
                            v["currentTime"] = json!(timeline::anchored_video_position(v, now_ms));
                            v["telemetryAt"] = json!(now_ms);
                            v["playing"] = json!(false);
                            v["desiredPlaying"] = json!(false);
                            v["status"] = json!("paused");
                            v["observedStatus"] = json!("paused");
                        }
                        "resume" => {
                            // Re-anchor: position stands until the
                            // owner reports playing again; without
                            // the stamp, interpolation would add the
                            // whole paused/loading age on top.
                            v["telemetryAt"] = json!(crate::clock::now_ms());
                            v["playing"] = json!(true);
                            v["desiredPlaying"] = json!(true);
                            v["status"] = json!("loading");
                            v["observedStatus"] = json!("loading");
                            v["error"] = json!("");
                            v["errorCode"] = json!("");
                        }
                        "volume" => {
                            // Reancora igual ao pause (bloco 19): sem
                            // isto o evento de volume carregava a
                            // posição velha com telemetryAt velho e
                            // os clientes interpolavam um salto.
                            let now_ms = crate::clock::now_ms();
                            v["currentTime"] = json!(timeline::anchored_video_position(v, now_ms));
                            v["telemetryAt"] = json!(now_ms);
                            v["volume"] = json!(number(&body["volume"]).clamp(0.0, 100.0));
                        }
                        "seek" => {
                            apply_seek(v, number(&body["position"]), crate::clock::now_ms());
                        }
                        _ => {}
                    }
                    v["commandRevision"] = json!(v["commandRevision"].as_i64().unwrap_or(0) + 1);
                }
            }
            true
        })
        .await;
    // Backfill do pôster fora do caminho do play: download curto
    // (8 s) em spawn; falha grava o https, que a lista já exibe.
    // Só preenche item ainda sem pôster (edição no meio vence).
    if action == "play" && !outcome.duplicate {
        if let Some((item_id, https_poster)) = poster_backfill.take() {
            let app = app.clone();
            let snapshot = outcome.state.clone();
            tokio::spawn(async move {
                let saved = if https_poster.starts_with("https://") {
                    crate::media::save_remote_image(&app.root, &snapshot, &https_poster, "", 8)
                        .await
                        .unwrap_or_else(|_| https_poster.clone())
                } else {
                    https_poster.clone()
                };
                if saved.is_empty() {
                    return;
                }
                app.store
                    .update_if(|state| {
                        let mut changed = false;
                        if let Some(items) = state["mediaItems"].as_array_mut() {
                            for item in items.iter_mut().filter(|item| {
                                text(&item["id"]) == item_id && text(&item["poster"]).is_empty()
                            }) {
                                item["poster"] = json!(saved);
                                changed = true;
                            }
                        }
                        if let Some(items) = state["meeting"]["mediaLibrary"].as_array_mut() {
                            for item in items.iter_mut().filter(|item| {
                                (text(&item["id"]) == item_id || text(&item["sourceId"]) == item_id)
                                    && text(&item["poster"]).is_empty()
                            }) {
                                item["poster"] = json!(saved);
                                changed = true;
                            }
                        }
                        changed
                    })
                    .await;
            });
        }
    }
    if ack {
        Json(crate::store::ack_body(
            &outcome.state,
            command_id.as_deref(),
            outcome.duplicate,
            outcome.applied_revision,
            crate::store::compact_ack(&body),
        ))
        .into_response()
    } else {
        // Legacy contract: raw state, no wrapper.
        Json(outcome.state).into_response()
    }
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

    #[test]
    fn reference_prefers_exact_id_over_custom_copy_source() {
        // Cópia custom (sourceId = id do oficial) vem antes na lista:
        // tocar no oficial tem de resolver o oficial, não a cópia.
        let state = json!({
            "mediaItems": [{"id": "custom-1", "sourceId": "official-1", "title": "Cópia"}],
            "meeting": {"mediaLibrary": [
                {"id": "official-1", "sourceId": "src-1", "title": "Oficial"}
            ]}
        });
        let body = json!({"id": "official-1", "sourceId": "official-1"});
        let found = find_reference(&state, &body).expect("referência");
        assert_eq!(found["id"], "official-1");
        // Sem id, sourceId casa sourceId ou id do item.
        let by_source = find_reference(&state, &json!({"sourceId": "src-1"})).expect("source");
        assert_eq!(by_source["id"], "official-1");
        let by_id = find_reference(&state, &json!({"sourceId": "custom-1"})).expect("id");
        assert_eq!(by_id["id"], "custom-1");
        assert!(find_reference(&state, &json!({})).is_none());
    }

    #[test]
    fn image_error_telemetry_accepted_sync_rejected() {
        let image = json!({"url": "/cache/x.png", "mediaType": "image",
                           "sessionId": "s1", "commandRevision": 3});
        assert!(!telemetry_stale(&image, "error", "s1", 3));
        assert!(telemetry_stale(&image, "sync", "s1", 3));
        assert!(telemetry_stale(&image, "ended", "s1", 3));
        assert!(telemetry_stale(&image, "error", "old", 3));
        assert!(telemetry_stale(&image, "error", "s1", 2));
        let video = json!({"url": "/cache/x.mp4", "mediaType": "video",
                           "sessionId": "s1", "commandRevision": 3});
        assert!(!telemetry_stale(&video, "sync", "s1", 3));
        assert_eq!(playback_error("image").1, "imageDisplayFailed");
        assert_eq!(playback_error("video").1, "mediaPlaybackFailed");
    }

    #[test]
    fn stop_or_ended_for_replaced_session_is_stale() {
        // Ended retry/re-report of the previous song landing after
        // the next media started must not stop the new session.
        let video = json!({"sessionId": "new-session"});
        assert!(stop_session_stale(&video, "old-session"));
        assert!(!stop_session_stale(&video, "new-session"));
        // Legacy/app stop naming no session still applies.
        assert!(!stop_session_stale(&video, ""));
    }

    #[test]
    fn stale_element_cannot_teleport_into_fresh_session() {
        let video = json!({"seekPosition": 0, "sessionStartedAt": 1_000_000});
        // 1 s into the session, previous song's 100 s clock/ended: no.
        assert!(!telemetry_position_plausible(&video, 100.0, 1_001_000));
        assert!(telemetry_position_plausible(&video, 1.5, 1_001_000));
        // After an explicit seek near the end, ended there is real.
        let seeked = json!({"seekPosition": 110, "sessionStartedAt": 1_000_000});
        assert!(telemetry_position_plausible(&seeked, 120.0, 1_011_000));
        // Legacy session without a start stamp passes.
        assert!(telemetry_position_plausible(&json!({}), 100.0, 1_001_000));
    }

    #[test]
    fn telemetry_anchor_uses_owner_sampling_instant_when_in_frame() {
        // Same-PC owner: sample stamped 80 ms before receipt wins,
        // so followers extrapolate from the true sampling instant.
        assert_eq!(telemetry_anchor_ms(999_920, 1_000_000), 999_920);
        // Future stamp = skewed clock ahead: receipt wins.
        assert_eq!(telemetry_anchor_ms(1_000_100, 1_000_000), 1_000_000);
        // 1.5 s old is skew behind, not transit: receipt wins.
        assert_eq!(telemetry_anchor_ms(998_500, 1_000_000), 1_000_000);
        // Skewed owner clock or legacy payload: receipt time.
        assert_eq!(telemetry_anchor_ms(900_000, 1_000_000), 1_000_000);
        assert_eq!(telemetry_anchor_ms(1_100_000, 1_000_000), 1_000_000);
        assert_eq!(telemetry_anchor_ms(0, 1_000_000), 1_000_000);
    }

    #[test]
    fn telemetry_only_from_elected_owner() {
        // Elected panel/overlay with registered id: reports land.
        assert!(telemetry_is_owner(
            "panel",
            "panel-abc",
            "panel-abc",
            true,
            1
        ));
        assert!(telemetry_is_owner("overlay", "ov-abc", "ov-abc", true, 1));
        // Missing id (the old panel telemetry bug) and followers: no.
        assert!(!telemetry_is_owner("panel", "", "panel-abc", false, 1));
        assert!(!telemetry_is_owner(
            "panel",
            "panel-xyz",
            "panel-abc",
            true,
            2
        ));
        assert!(!telemetry_is_owner("overlay", "ov-xyz", "ov-abc", true, 1));
        assert!(!telemetry_is_owner("overlay", "", "ov-abc", false, 1));
        // Generic panel owner (no election): legacy report passes.
        assert!(telemetry_is_owner("panel", "panel-abc", "panel", false, 0));
        // Elected panel in polling fallback (SSE dropped, nobody
        // registered): matching id still reports; with another
        // panel registered it does not, and an overlay never gets
        // the fallback pass against a panel owner.
        assert!(telemetry_is_owner(
            "panel",
            "panel-abc",
            "panel-abc",
            false,
            0
        ));
        assert!(!telemetry_is_owner(
            "panel",
            "panel-abc",
            "panel-abc",
            false,
            1
        ));
        assert!(!telemetry_is_owner("panel", "ov-abc", "ov-abc", false, 0));
        assert!(!telemetry_is_owner("overlay", "ov-abc", "ov-abc", false, 0));
        assert!(!telemetry_is_owner("", "panel-abc", "panel-abc", true, 1));
    }

    #[test]
    fn seek_marks_loading_until_owner_confirms() {
        // Playing seek: anchor frozen at target (status loading),
        // never extrapolated ahead of the seeking owner element.
        let mut video = json!({"playing": true, "desiredPlaying": true,
            "status": "playing", "observedStatus": "playing",
            "currentTime": 45.0, "duration": 190, "seekRevision": 2,
            "telemetryAt": 900_000});
        apply_seek(&mut video, 60.0, 1_000_000);
        assert_eq!(video["currentTime"], 60.0);
        assert_eq!(video["seekPosition"], 60.0);
        assert_eq!(video["seekRevision"], 3);
        assert_eq!(video["status"], "loading");
        assert_eq!(video["observedStatus"], "loading");
        assert_eq!(
            crate::timeline::anchored_video_position(&video, 1_005_000),
            60.0,
            "loading anchor must not run ahead of the owner"
        );
        // Paused seek: exact target, stays paused. Clamp to duration.
        let mut paused = json!({"playing": false, "desiredPlaying": false,
            "status": "paused", "duration": 90, "seekRevision": 0});
        apply_seek(&mut paused, 120.0, 1_000_000);
        assert_eq!(paused["currentTime"], 90.0);
        assert_eq!(paused["status"], "paused");
        assert_eq!(paused["observedStatus"], "paused");
    }

    #[test]
    fn playback_error_repeat_is_idempotent() {
        let mut video = json!({"mediaType": "image", "status": "loading",
            "playing": false, "error": "", "errorCode": ""});
        assert!(apply_playback_error(&mut video));
        assert_eq!(video["status"], "error");
        assert_eq!(video["errorCode"], "imageDisplayFailed");
        // Every repeat (SSE re-render re-firing the image error) is a
        // no-op, so update_if declines: no revision bump, no persist.
        let settled = video.clone();
        for _ in 0..5 {
            assert!(!apply_playback_error(&mut video));
        }
        assert_eq!(video, settled);
    }
}
