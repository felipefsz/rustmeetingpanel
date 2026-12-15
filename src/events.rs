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
            match map.get_mut(&self.ip) {
                Some(count) => {
                    *count = count.saturating_sub(1);
                    if *count == 0 {
                        map.remove(&self.ip);
                    }
                }
                None => {}
            }
        }
    }
}

static SSE_PER_IP: std::sync::LazyLock<
    std::sync::Mutex<std::collections::HashMap<std::net::IpAddr, usize>>,
> = std::sync::LazyLock::new(|| std::sync::Mutex::new(std::collections::HashMap::new()));

pub async fn events(
    State(app): State<Arc<AppState>>,
    connect: Option<Extension<ConnectInfo<std::net::SocketAddr>>>,
) -> Response {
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
            match map.get_mut(&ip) {
                Some(count) => *count = count.saturating_sub(1),
                None => {}
            }
        }
        return (axum::http::StatusCode::TOO_MANY_REQUESTS, "Muitas conexões ao vivo.").into_response();
    }
    let guard = SseGuard { ip };
    // (receiver, last revision sent, first emission pending)
    let stream = futures_util::stream::unfold(
        (app.store.subscribe(), None::<i64>, true, guard),
        |(mut rx, mut last, first, guard)| async move {
            if !first && rx.changed().await.is_err() {
                return None;
            }
            let published = rx.borrow_and_update().clone();
            let event = if first || last != Some(published.revision) {
                last = Some(published.revision);
                Event::default()
                    .event("state")
                    .id(published.revision.to_string())
                    .data(published.state_json.as_ref())
            } else {
                Event::default()
                    .event("video")
                    .id(published.revision.to_string())
                    .data(published.video_json.as_ref())
            };
            Some((Ok::<Event, Infallible>(event), (rx, last, false, guard)))
        },
    );

    let pings = futures_util::stream::unfold((), |()| async {
        tokio::time::sleep(Duration::from_secs(15)).await;
        let ping = Event::default().event("ping").data("heartbeat");
        Some((Ok::<Event, Infallible>(ping), ()))
    });
    let mut response = Sse::new(futures_util::stream::select(stream, pings)).into_response();
    let headers = response.headers_mut();
    headers.insert(header::CACHE_CONTROL, "no-cache".parse().unwrap());
    headers.insert("x-accel-buffering", "no".parse().unwrap());
    response
}
