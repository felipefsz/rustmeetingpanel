//! GET /api/events — Server-Sent Events state stream.
//!
//! The store publishes one shared, pre-serialized snapshot per mutation
//! on a `watch` channel; each client just waits for the next revision
//! (no polling, no per-client state clone/serialize, slow clients
//! coalesce to the latest). Revision bumps send the full `state` event;
//! quiet video telemetry (no revision bump) sends the small `video`
//! event `{"revision":N,"video":{...}}` at most once per played second.
//! On connect the current snapshot is sent immediately, so reconnects
//! need no replay buffer. A named `ping` event every 15 s doubles as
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

struct SseGuard {
    ip: std::net::IpAddr,
}
impl Drop for SseGuard {
    fn drop(&mut self) {
        SSE_CLIENTS.fetch_sub(1, Ordering::SeqCst);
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
    connect: Option<Extension<ConnectInfo<std::net::SocketAddr>>>,
    access: Option<Extension<crate::auth::SnapshotAccess>>,
    session: Option<Extension<crate::auth::SessionToken>>,
) -> Response {
    // Paired "view" (or unknown role / missing extension, fail-closed)
    // streams the reduced projection; operate/loopback the full state.
    let reduced = access.map(|Extension(a)| a) != Some(crate::auth::SnapshotAccess::Full);
    let ip = connect.map_or(std::net::IpAddr::from([127, 0, 0, 1]), |Extension(ConnectInfo(addr))| {
        addr.ip()
    });
    let per_ip_cap = if ip.is_loopback() { 32 } else { 8 };
    {
        let mut map = SSE_PER_IP
            .lock()
            .unwrap_or_else(std::sync::PoisonError::into_inner);
        let count = map.entry(ip).or_insert(0);
        if *count >= per_ip_cap {
            return (axum::http::StatusCode::TOO_MANY_REQUESTS, "Muitas conexões ao vivo deste aparelho.").into_response();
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
        return (axum::http::StatusCode::TOO_MANY_REQUESTS, "Muitas conexões ao vivo.").into_response();
    }
    let guard = SseGuard { ip };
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
                            let ping = Event::default().event("ping").data("heartbeat");
                            return Some((Ok::<Event, Infallible>(ping), (rx, last, false, reduced, guard)));
                        }
                    }
                }
                if session.is_some() {
                    let role = session.as_deref()
                        .and_then(|token| crate::pairing::authenticate(&app, token))
                        .and_then(|device| device["role"].as_str().map(str::to_string));
                    reduced = reauth(session.as_deref(), role.as_deref(), reduced)?;
                }
                let published = rx.borrow_and_update().clone();
                let event = if first || last != Some(published.revision) {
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
                Some((Ok::<Event, Infallible>(event), (rx, last, false, reduced, guard)))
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
    use super::reauth;

    #[test]
    fn reauth_ends_revoked_and_downgrades_role() {
        assert_eq!(reauth(None, None, false), Some(false));
        assert_eq!(reauth(None, None, true), Some(true));
        assert_eq!(reauth(Some("tok"), Some("operate"), true), Some(false));
        assert_eq!(reauth(Some("tok"), Some("view"), false), Some(true));
        assert_eq!(reauth(Some("tok"), Some("admin"), false), Some(true));
        assert_eq!(reauth(Some("tok"), None, false), None, "revoked/expired ends stream");
    }
}
