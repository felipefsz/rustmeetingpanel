//! GET /api/events — Server-Sent Events state stream.
//!
//! The store publishes one shared, pre-serialized snapshot per mutation
//! on a `watch` channel; each client just waits for the next revision
//! (no polling, no per-client state clone/serialize, slow clients
//! coalesce to the latest). Revision bumps send the full `state` event;
//! quiet video telemetry (no revision bump) sends the small `video`
//! event `{"revision":N,"video":{...}}` at most once per played second.
//! The running timer does not bump the revision per second (NET-02):
//! clients extrapolate from the `startedAt` anchor, and the snapshot
//! sent on connect is built fresh so its timer fields are current.
//! On connect the current snapshot is sent immediately, so reconnects
//! need no replay buffer. A named `ping` event every 15 s (data:
//! `{"serverTime":<ms>}`) doubles as
//! keepalive and as the clients' frozen-stream watchdog signal (an SSE
//! comment heartbeat would be invisible to JS). Polling
//! `/api/state` remains the fallback for backends without SSE.

use crate::AppState;
use axum::{
    extract::{ConnectInfo, Extension, State},
    http::header,
    response::{
        sse::{Event, Sse},
        IntoResponse, Response,
    },
};
use std::{
    convert::Infallible,
    sync::{
        atomic::{AtomicUsize, Ordering},
        Arc,
    },
    time::Duration,
};

/// Hard cap on simultaneous SSE clients (panel + overlay + remotes).
const MAX_SSE_CLIENTS: usize = 64;
static SSE_CLIENTS: AtomicUsize = AtomicUsize::new(0);

/// Live overlay (OBS browser source) streams, identified by
/// `?client=overlay&clientId=<random per page load>`. Exactly one
/// client owns audio: the earliest eligible overlay still connected;
/// every other overlay is a muted follower, and with no eligible
/// overlay the panel preview owns it. Presence is only trusted from
/// loopback with full snapshot access (the overlay page itself is
/// localhost-only), so a paired view/operate device on the LAN can
/// never steal audio by claiming `client=overlay`.
#[derive(Clone)]
struct OverlayClient {
    id: String,
    refs: usize,
}

static OVERLAY_CLIENTS: std::sync::LazyLock<std::sync::Mutex<Vec<OverlayClient>>> =
    std::sync::LazyLock::new(|| std::sync::Mutex::new(Vec::new()));
/// Local panels (`?client=panel&clientId=...`), same election: with no
/// overlay, exactly ONE panel tab/window owns preview audio; a second
/// panel is a muted follower instead of doubling the sound.
static PANEL_CLIENTS: std::sync::LazyLock<std::sync::Mutex<Vec<OverlayClient>>> =
    std::sync::LazyLock::new(|| std::sync::Mutex::new(Vec::new()));
static PRESENCE_GENERATION: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);

#[derive(Clone)]
pub struct AudioPresence {
    pub clients: usize,
    /// Elected overlay id, or "panel" when no overlay is eligible.
    pub owner_client_id: String,
    generation: u64,
}

impl AudioPresence {
    pub fn owner(&self) -> &'static str {
        // clients counts eligible overlays; owner_client_id may be a
        // panel page id when no overlay is connected.
        if self.clients > 0 {
            "overlay"
        } else {
            "panel"
        }
    }
}

fn presence_snapshot(generation: u64) -> AudioPresence {
    let clients = OVERLAY_CLIENTS
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner);
    let panels = PANEL_CLIENTS
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner);
    AudioPresence {
        clients: clients.len(),
        owner_client_id: clients
            .first()
            .map(|client| client.id.clone())
            .or_else(|| panels.first().map(|client| client.id.clone()))
            .unwrap_or_else(|| "panel".to_string()),
        generation,
    }
}

pub fn audio_presence() -> AudioPresence {
    presence_snapshot(PRESENCE_GENERATION.load(Ordering::SeqCst))
}

pub fn overlay_clients() -> usize {
    audio_presence().clients
}

pub fn panel_clients() -> usize {
    PANEL_CLIENTS
        .lock()
        .unwrap_or_else(std::sync::PoisonError::into_inner)
        .len()
}

pub fn audio_owner() -> &'static str {
    if overlay_clients() > 0 {
        "overlay"
    } else {
        "panel"
    }
}

pub fn audio_owner_client_id() -> String {
    audio_presence().owner_client_id
}

pub fn is_panel_client(id: &str) -> bool {
    !id.is_empty()
        && PANEL_CLIENTS
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .iter()
            .any(|client| client.id == id)
}

pub fn is_overlay_client(id: &str) -> bool {
    !id.is_empty()
        && OVERLAY_CLIENTS
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .iter()
            .any(|client| client.id == id)
}

fn valid_overlay_client_id(id: &str) -> bool {
    (8..=64).contains(&id.len())
        && id
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '-' | '_'))
}

/// Overlay presence counts only from the local OBS/browser source:
/// loopback, full snapshot, no paired session. Anything else (view or
/// operate on the LAN, missing identity) is just a normal SSE client.
fn overlay_eligible(
    client: Option<&str>,
    client_id: Option<&str>,
    ip: Option<std::net::IpAddr>,
    full_access: bool,
    has_session: bool,
) -> Option<String> {
    if !matches!(client, Some("overlay") | Some("panel"))
        || !full_access
        || has_session
        || !ip.is_some_and(|ip| ip.is_loopback())
    {
        return None;
    }
    client_id
        .filter(|id| valid_overlay_client_id(id))
        .map(str::to_string)
}

fn register_client(
    list: &std::sync::LazyLock<std::sync::Mutex<Vec<OverlayClient>>>,
    id: &str,
) -> AudioPresence {
    {
        let mut clients = list
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        // Same page reconnecting (EventSource retry) keeps its place
        // in line; refcount covers old/new stream overlap.
        if let Some(client) = clients.iter_mut().find(|client| client.id == id) {
            client.refs += 1;
        } else {
            clients.push(OverlayClient {
                id: id.to_string(),
                refs: 1,
            });
        }
    }
    let generation = PRESENCE_GENERATION.fetch_add(1, Ordering::SeqCst) + 1;
    presence_snapshot(generation)
}

fn unregister_client(
    list: &std::sync::LazyLock<std::sync::Mutex<Vec<OverlayClient>>>,
    id: &str,
) -> AudioPresence {
    {
        let mut clients = list
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        if let Some(pos) = clients.iter().position(|client| client.id == id) {
            clients[pos].refs = clients[pos].refs.saturating_sub(1);
            if clients[pos].refs == 0 {
                clients.remove(pos);
            }
        }
    }
    let generation = PRESENCE_GENERATION.fetch_add(1, Ordering::SeqCst) + 1;
    presence_snapshot(generation)
}

/// Freeze the shared position anchor on a real owner transition:
/// extrapolated from the outgoing owner's last telemetry while it
/// was actually playing, standing still otherwise (loading/paused/
/// awaiting-autoplay), and always re-stamped at the handoff instant
/// so the incoming owner and every follower seek/resume from the
/// same timestamp instead of a stale sample age. Images/idle have
/// no clock to freeze.
fn freeze_anchor_on_handoff(
    video: &mut serde_json::Value,
    previous_owner: &str,
    next_owner: &str,
    now_ms: i64,
) {
    if previous_owner == next_owner
        || video["url"].as_str().unwrap_or("").is_empty()
        || video["mediaType"] == "image"
    {
        return;
    }
    video["currentTime"] =
        serde_json::json!(crate::timeline::anchored_video_position(video, now_ms));
    video["telemetryAt"] = serde_json::json!(now_ms);
}

/// Publish a presence change. Rapid open/close spawns several of
/// these; the generation check inside the store lock makes every
/// stale one a no-op, so an old "panel owns" can never land after a
/// newer "overlay owns" (or vice versa).
fn publish_audio_owner(app: Arc<AppState>, presence: AudioPresence) {
    tokio::spawn(async move {
        app.store
            .update_quiet(|state| {
                if presence.generation != PRESENCE_GENERATION.load(Ordering::SeqCst) {
                    return;
                }
                let video = &mut state["overlay"]["video"];
                if !video.is_object() {
                    *video = serde_json::json!({});
                }
                let previous_owner = video["audioOwnerClientId"]
                    .as_str()
                    .filter(|id| !id.is_empty())
                    .map(str::to_string)
                    .unwrap_or_else(|| {
                        if video["audioOwner"] == "overlay" {
                            String::new()
                        } else {
                            "panel".to_string()
                        }
                    });
                // Server virtual clock owns playback (no live or
                // incapable owner, ops.rs): a presence change that
                // brings no NEW live owner — the displaced owner
                // leaving, a follower joining behind it — must not
                // hand the clock back to nobody/incapable and
                // freeze the app again. Only a different live
                // owner takes over, from the frozen anchor, and
                // followers hold until it confirms playing.
                if previous_owner == "server"
                    && (presence.owner_client_id == "panel"
                        || presence.owner_client_id
                            == video["displacedOwnerClientId"].as_str().unwrap_or(""))
                {
                    video["overlayClients"] = serde_json::json!(presence.clients);
                    return;
                }
                freeze_anchor_on_handoff(
                    video,
                    &previous_owner,
                    &presence.owner_client_id,
                    crate::clock::now_ms(),
                );
                if previous_owner == "server"
                    && video["playing"] == true
                    && video["mediaType"] != "image"
                    && !video["url"].as_str().unwrap_or("").is_empty()
                {
                    video["status"] = serde_json::json!("loading");
                    video["observedStatus"] = serde_json::json!("loading");
                    video["displacedOwnerClientId"] = serde_json::json!("");
                }
                video["overlayClients"] = serde_json::json!(presence.clients);
                video["audioOwner"] = serde_json::json!(presence.owner());
                video["audioOwnerClientId"] = serde_json::json!(presence.owner_client_id);
            })
            .await;
    });
}

struct SseGuard {
    ip: std::net::IpAddr,
    overlay_id: Option<String>,
    panel_id: Option<String>,
    app: Option<Arc<AppState>>,
}
impl Drop for SseGuard {
    fn drop(&mut self) {
        SSE_CLIENTS.fetch_sub(1, Ordering::SeqCst);
        if let Some(id) = self.overlay_id.take() {
            let presence = unregister_client(&OVERLAY_CLIENTS, &id);
            if let Some(app) = self.app.take() {
                publish_audio_owner(app, presence);
            }
        }
        if let Some(id) = self.panel_id.take() {
            let presence = unregister_client(&PANEL_CLIENTS, &id);
            if let Some(app) = self.app.take() {
                publish_audio_owner(app, presence);
            }
        }
        if let Ok(mut map) = SSE_PER_IP.lock() {
            if let Some(count) = map.get_mut(&self.ip) {
                *count = count.saturating_sub(1);
                if *count == 0 {
                    map.remove(&self.ip);
                }
            }
        }
    }
}

static SSE_PER_IP: std::sync::LazyLock<
    std::sync::Mutex<std::collections::HashMap<std::net::IpAddr, usize>>,
> = std::sync::LazyLock::new(|| std::sync::Mutex::new(std::collections::HashMap::new()));

/// Re-authentication verdict for a live stream: `None` ends it (device
/// revoked or session expired), `Some(reduced)` continues with the
/// projection matching the *current* role. Loopback (no session) never
/// ends and keeps the full snapshot.
fn reauth(session: Option<&str>, role: Option<&str>, current_reduced: bool) -> Option<bool> {
    match session {
        // Loopback: keep whatever connect-time access decided.
        None => Some(current_reduced),
        Some(_) => role.map(|role| role != "operate"),
    }
}

pub async fn events(
    State(app): State<Arc<AppState>>,
    axum::extract::Query(params): axum::extract::Query<std::collections::HashMap<String, String>>,
    connect: Option<Extension<ConnectInfo<std::net::SocketAddr>>>,
    access: Option<Extension<crate::auth::SnapshotAccess>>,
    session: Option<Extension<crate::auth::SessionToken>>,
) -> Response {
    // Paired "view" (or unknown role / missing extension, fail-closed)
    // streams the reduced projection; operate/loopback the full state.
    let reduced = access.map(|Extension(a)| a) != Some(crate::auth::SnapshotAccess::Full);
    let connect_ip = connect
        .as_ref()
        .map(|Extension(ConnectInfo(addr))| addr.ip());
    let eligible_id = overlay_eligible(
        params.get("client").map(String::as_str),
        params.get("clientId").map(String::as_str),
        connect_ip,
        !reduced,
        session.is_some(),
    );
    let (overlay_id, panel_id) = match params.get("client").map(String::as_str) {
        Some("panel") => (None, eligible_id),
        _ => (eligible_id, None),
    };
    let ip = connect_ip.unwrap_or_else(|| std::net::IpAddr::from([127, 0, 0, 1]));
    let per_ip_cap = if ip.is_loopback() { 32 } else { 8 };
    {
        let mut map = SSE_PER_IP
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        let count = map.entry(ip).or_insert(0);
        if *count >= per_ip_cap {
            return (
                axum::http::StatusCode::TOO_MANY_REQUESTS,
                [(axum::http::header::RETRY_AFTER, "5")],
                axum::Json(serde_json::json!({"ok": false,
                    "errorCode": "tooManyConnections", "error": "Muitas conexões ao vivo deste aparelho."})),
            )
                .into_response();
        }
        *count += 1;
    }
    if SSE_CLIENTS.fetch_add(1, Ordering::SeqCst) >= MAX_SSE_CLIENTS {
        SSE_CLIENTS.fetch_sub(1, Ordering::SeqCst);
        if let Ok(mut map) = SSE_PER_IP.lock() {
            if let Some(count) = map.get_mut(&ip) {
                *count = count.saturating_sub(1);
            }
        }
        return (
            axum::http::StatusCode::TOO_MANY_REQUESTS,
            [(axum::http::header::RETRY_AFTER, "5")],
            axum::Json(serde_json::json!({"ok": false,
                "errorCode": "tooManyConnections", "error": "Muitas conexões ao vivo."})),
        )
            .into_response();
    }
    if let Some(id) = &overlay_id {
        let presence = register_client(&OVERLAY_CLIENTS, id);
        publish_audio_owner(app.clone(), presence);
    }
    if let Some(id) = &panel_id {
        let presence = register_client(&PANEL_CLIENTS, id);
        publish_audio_owner(app.clone(), presence);
    }
    let guard = SseGuard {
        ip,
        overlay_id,
        panel_id,
        app: Some(app.clone()),
    };
    let session = session.map(|Extension(token)| token.0);
    // (receiver, last revision sent, first emission pending, reduced)
    // One stream: state/video on publish, ping every 15 s of quiet.
    // Every emission re-authenticates a paired session, so revoking a
    // device or expiring its session ends the stream within one ping
    // instead of streaming the connect-time role forever.
    let stream = futures_util::stream::unfold(
        (app.store.subscribe(), None::<i64>, true, reduced, guard),
        move |(mut rx, mut last, first, mut reduced, guard)| {
            let app = app.clone();
            let session = session.clone();
            async move {
                if !first {
                    tokio::select! {
                        changed = rx.changed() => {
                            if changed.is_err() { return None; }
                        }
                        () = tokio::time::sleep(Duration::from_secs(15)) => {
                            let role = session.as_deref()
                                .and_then(|token| crate::pairing::authenticate(&app, token))
                                .and_then(|device| device["role"].as_str().map(str::to_string));
                            reduced = reauth(session.as_deref(), role.as_deref(), reduced)?;
                            let server_time = crate::clock::now_ms();
                            let ping = Event::default().event("ping")
                                .data(format!("{{\"serverTime\":{server_time}}}"));
                            return Some((Ok::<Event, Infallible>(ping), (rx, last, false, reduced, guard)));
                        }
                    }
                }
                if session.is_some() {
                    let role = session
                        .as_deref()
                        .and_then(|token| crate::pairing::authenticate(&app, token))
                        .and_then(|device| device["role"].as_str().map(str::to_string));
                    reduced = reauth(session.as_deref(), role.as_deref(), reduced)?;
                }
                let published = rx.borrow_and_update().clone();
                let event = if first {
                    // Fresh snapshot: timer fields current even after a
                    // long quiet run without revision bumps (NET-02).
                    let (revision, json) = app.store.snapshot_json(reduced).await;
                    last = Some(revision);
                    Event::default()
                        .event("state")
                        .id(revision.to_string())
                        .data(json.as_ref())
                } else if last != Some(published.revision) {
                    last = Some(published.revision);
                    Event::default()
                        .event("state")
                        .id(published.revision.to_string())
                        .data(if reduced {
                            published.view_state_json.as_ref()
                        } else {
                            published.state_json.as_ref()
                        })
                } else {
                    Event::default()
                        .event("video")
                        .id(published.revision.to_string())
                        .data(if reduced {
                            published.view_video_json.as_ref()
                        } else {
                            published.video_json.as_ref()
                        })
                };
                Some((
                    Ok::<Event, Infallible>(event),
                    (rx, last, false, reduced, guard),
                ))
            }
        },
    );

    let mut response = Sse::new(stream).into_response();
    let headers = response.headers_mut();
    headers.insert(header::CACHE_CONTROL, "no-cache".parse().unwrap());
    headers.insert("x-accel-buffering", "no".parse().unwrap());
    response
}
#[cfg(test)]
mod tests {
    use super::{
        overlay_eligible, reauth, register_client, unregister_client, OVERLAY_CLIENTS,
        PANEL_CLIENTS,
    };

    /// Both election tests drive the process-global client lists and
    /// `presence_snapshot` reads both, so running them in parallel
    /// (cargo's default) makes each see the other's clients — the
    /// run #194 Ubuntu failure. Serialize them and start clean.
    static ELECTION_TEST_LOCK: std::sync::Mutex<()> = std::sync::Mutex::new(());

    fn election_guard() -> std::sync::MutexGuard<'static, ()> {
        let guard = ELECTION_TEST_LOCK
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        OVERLAY_CLIENTS
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .clear();
        PANEL_CLIENTS
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner)
            .clear();
        guard
    }

    #[test]
    fn overlay_election_first_wins_and_refcounts() {
        let _guard = election_guard();
        let a = register_client(&OVERLAY_CLIENTS, "overlay-a-test");
        assert_eq!(a.owner_client_id, "overlay-a-test");
        let b = register_client(&OVERLAY_CLIENTS, "overlay-b-test");
        assert_eq!(
            b.owner_client_id, "overlay-a-test",
            "second overlay is muted follower"
        );
        assert_eq!(b.clients, a.clients + 1);
        // Reconnect overlap of the owner keeps its place.
        let again = register_client(&OVERLAY_CLIENTS, "overlay-a-test");
        assert_eq!(again.owner_client_id, "overlay-a-test");
        let after_one_drop = unregister_client(&OVERLAY_CLIENTS, "overlay-a-test");
        assert_eq!(after_one_drop.owner_client_id, "overlay-a-test");
        let promoted = unregister_client(&OVERLAY_CLIENTS, "overlay-a-test");
        assert_eq!(promoted.owner_client_id, "overlay-b-test");
        let gone = unregister_client(&OVERLAY_CLIENTS, "overlay-b-test");
        assert_eq!(gone.owner_client_id, "panel");
        assert!(gone.generation > promoted.generation);
    }

    #[test]
    fn panel_election_one_panel_owns_preview_audio() {
        let _guard = election_guard();
        let a = register_client(&PANEL_CLIENTS, "panel-a-test");
        assert_eq!(a.owner(), "panel");
        assert_eq!(a.owner_client_id, "panel-a-test");
        let b = register_client(&PANEL_CLIENTS, "panel-b-test");
        assert_eq!(b.owner_client_id, "panel-a-test", "second panel muted");
        let promoted = unregister_client(&PANEL_CLIENTS, "panel-a-test");
        assert_eq!(promoted.owner_client_id, "panel-b-test");
        let gone = unregister_client(&PANEL_CLIENTS, "panel-b-test");
        assert_eq!(gone.owner_client_id, "panel");
    }

    #[test]
    fn overlay_presence_requires_local_full_access() {
        let loopback: std::net::IpAddr = "127.0.0.1".parse().unwrap();
        let lan: std::net::IpAddr = "192.168.1.20".parse().unwrap();
        assert_eq!(
            overlay_eligible(
                Some("overlay"),
                Some("client-123"),
                Some(loopback),
                true,
                false
            )
            .as_deref(),
            Some("client-123")
        );
        // Só-ver / operate on the LAN, paired session, missing identity
        // or missing connect info never steal audio.
        assert!(
            overlay_eligible(Some("overlay"), Some("client-123"), Some(lan), false, true).is_none()
        );
        assert!(
            overlay_eligible(Some("overlay"), Some("client-123"), Some(lan), true, true).is_none()
        );
        assert!(overlay_eligible(Some("overlay"), None, Some(loopback), true, false).is_none());
        assert!(overlay_eligible(Some("overlay"), Some("client-123"), None, true, false).is_none());
        // A local panel is eligible for preview-audio election; a LAN
        // panel claim is not.
        assert_eq!(
            overlay_eligible(
                Some("panel"),
                Some("client-123"),
                Some(loopback),
                true,
                false
            )
            .as_deref(),
            Some("client-123")
        );
        assert!(
            overlay_eligible(Some("panel"), Some("client-123"), Some(lan), true, true).is_none()
        );
    }

    #[test]
    fn handoff_freezes_anchor_in_every_status() {
        use super::freeze_anchor_on_handoff;
        // Playing: extrapolated to the handoff instant.
        let mut video = serde_json::json!({"url": "/cache/x.mp4", "mediaType": "video",
            "playing": true, "status": "playing", "currentTime": 30.0,
            "telemetryAt": 1_000_000, "duration": 190});
        freeze_anchor_on_handoff(&mut video, "panel-a", "overlay-a", 1_002_000);
        assert_eq!(video["currentTime"], 32.0);
        assert_eq!(video["telemetryAt"], 1_002_000);
        // Loading/paused: position stands, stamp still moves to the
        // handoff (stale age must not extrapolate later).
        for status in ["loading", "paused", "awaiting-autoplay"] {
            let mut video = serde_json::json!({"url": "/cache/x.mp4", "mediaType": "video",
                "playing": true, "status": status, "currentTime": 30.0,
                "telemetryAt": 1_000_000, "duration": 190});
            freeze_anchor_on_handoff(&mut video, "overlay-a", "panel-a", 1_060_000);
            assert_eq!(video["currentTime"], 30.0, "{status} stands still");
            assert_eq!(video["telemetryAt"], 1_060_000, "{status} re-stamped");
        }
        // Same owner, image and idle: untouched.
        for (mut video, next) in [
            (
                serde_json::json!({"url": "/cache/x.mp4", "mediaType": "video",
                "playing": true, "status": "playing", "currentTime": 30.0,
                "telemetryAt": 1_000_000}),
                "panel-a",
            ),
            (
                serde_json::json!({"url": "/cache/x.png", "mediaType": "image",
                "currentTime": 0, "telemetryAt": 1_000_000}),
                "overlay-a",
            ),
            (
                serde_json::json!({"url": "", "mediaType": "video",
                "currentTime": 0, "telemetryAt": 1_000_000}),
                "overlay-a",
            ),
        ] {
            let before = video.clone();
            freeze_anchor_on_handoff(&mut video, "panel-a", next, 1_002_000);
            assert_eq!(video, before);
        }
    }

    #[test]
    fn reauth_ends_revoked_and_downgrades_role() {
        assert_eq!(reauth(None, None, false), Some(false));
        assert_eq!(reauth(None, None, true), Some(true));
        assert_eq!(reauth(Some("tok"), Some("operate"), true), Some(false));
        assert_eq!(reauth(Some("tok"), Some("view"), false), Some(true));
        assert_eq!(reauth(Some("tok"), Some("admin"), false), Some(true));
        assert_eq!(
            reauth(Some("tok"), None, false),
            None,
            "revoked/expired ends stream"
        );
    }
}
