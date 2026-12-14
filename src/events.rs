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
    extract::State,
    http::header,
    response::{
        sse::{Event, Sse},
        IntoResponse, Response,
    },
};
use std::{convert::Infallible, sync::Arc, time::Duration};

pub async fn events(State(app): State<Arc<AppState>>) -> Response {
    // (receiver, last revision sent, first emission pending)
    let stream = futures_util::stream::unfold(
        (app.store.subscribe(), None::<i64>, true),
        |(mut rx, mut last, first)| async move {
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
            Some((Ok::<Event, Infallible>(event), (rx, last, false)))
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
