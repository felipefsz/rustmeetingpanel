//! Keep the PC awake while a meeting is live (docs/PLANO-B.md).
//!
//! A sleeping PC mid-meeting kills the overlay, the remote and the OBS
//! browser source at once, so while the timeline/timer/overlay/video is
//! live — or OBS is connected through obs-websocket — we hold an OS
//! wake lock through the `keepawake` crate (safe wrapper: Windows
//! SetThreadExecutionState, Linux logind inhibitor via zbus). No
//! `unsafe` in this crate; the FFI lives inside the dependency.
//! Opt out with `settings.keepAwakeEnabled = false` (default on).
//!
//! The guard lives on a dedicated thread: creating/dropping it can
//! block on D-Bus, and it must never stall a tokio worker. The async
//! watcher only sends want/don't-want transitions.

use crate::AppState;
use serde_json::Value;
use std::sync::Arc;
use std::time::Duration;

/// Pure decision, unit-tested: hold while anything is live or OBS is
/// connected, unless the operator opted out. Missing setting = on
/// (states saved before this existed get the protection).
pub fn should_hold(state: &Value, obs_connected: bool) -> bool {
    if state["settings"]["keepAwakeEnabled"].as_bool() == Some(false) {
        return false;
    }
    obs_connected || !crate::profiles::live_reasons(state).is_empty()
}

fn create_guard() -> Result<keepawake::KeepAwake, String> {
    keepawake::Builder::default()
        .display(true)
        .idle(true)
        .sleep(true)
        .reason("Reunião ao vivo no Meeting Panel")
        .app_name("Meeting Panel")
        .app_reverse_domain("io.github.meetingpanel")
        .create()
        .map_err(|e| e.to_string())
}

/// Guard-owning thread. Retries a failed create at most once a minute
/// while wanted (no logind session, policy denial) and logs the first
/// failure and the recovery, never a spam loop.
fn guard_thread(root: std::path::PathBuf, rx: std::sync::mpsc::Receiver<bool>) {
    let mut wanted = false;
    let mut guard: Option<keepawake::KeepAwake> = None;
    let mut last_attempt: Option<std::time::Instant> = None;
    let mut failure_logged = false;
    loop {
        match rx.recv_timeout(Duration::from_secs(5)) {
            Ok(want) => wanted = want,
            Err(std::sync::mpsc::RecvTimeoutError::Timeout) => {}
            Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => return,
        }
        // Drain to the latest wish so a burst never toggles the lock.
        while let Ok(want) = rx.try_recv() {
            wanted = want;
        }
        if wanted && guard.is_none() {
            let due = last_attempt.is_none_or(|at| at.elapsed() >= Duration::from_secs(60));
            if due {
                last_attempt = Some(std::time::Instant::now());
                match create_guard() {
                    Ok(created) => {
                        guard = Some(created);
                        if failure_logged {
                            crate::log_line(
                                &root,
                                "keepawake: proteção contra suspensão ativa de novo.",
                            );
                            failure_logged = false;
                        }
                    }
                    Err(error) => {
                        if !failure_logged {
                            failure_logged = true;
                            crate::log_line(&root, &format!(
                                "keepawake: não consegui impedir a suspensão ({error}); a reunião segue, mas confira a energia do PC."));
                        }
                    }
                }
            }
        } else if !wanted && guard.is_some() {
            guard = None; // drop releases the OS lock
            last_attempt = None;
        }
    }
}

/// Spawn the watcher: every 5 s, compare the live state + OBS
/// connection against the last wish and send only transitions.
pub fn spawn(app: Arc<AppState>) {
    let (tx, rx) = std::sync::mpsc::channel::<bool>();
    let root = app.root.clone();
    std::thread::spawn(move || guard_thread(root, rx));
    tokio::spawn(async move {
        let mut last: Option<bool> = None;
        loop {
            let state = app.store.snapshot().await;
            let obs_connected = app.obs.status()["connected"].as_bool().unwrap_or(false);
            let want = should_hold(&state, obs_connected);
            if last != Some(want) {
                last = Some(want);
                if tx.send(want).is_err() {
                    return;
                }
            }
            tokio::time::sleep(Duration::from_secs(5)).await;
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn holds_only_while_live_or_obs_connected() {
        let idle = json!({"settings": {}, "overlay": {"visible": false},
            "timer": {"status": "idle"},
            "operation": {"timeline": {"phase": "idle"}}});
        assert!(!should_hold(&idle, false), "parado: PC pode dormir");
        assert!(should_hold(&idle, true), "OBS conectado segura");
        let mut live = idle.clone();
        live["operation"]["timeline"]["phase"] = json!("running");
        assert!(should_hold(&live, false), "timeline ativa segura");
        let mut timer = idle.clone();
        timer["timer"]["status"] = json!("running");
        assert!(should_hold(&timer, false), "temporizador segura");
        // Opt-out wins over everything; missing setting defaults on.
        let mut off = live.clone();
        off["settings"]["keepAwakeEnabled"] = json!(false);
        assert!(!should_hold(&off, true), "opt-out desliga mesmo ao vivo");
        let mut on = live.clone();
        on["settings"]["keepAwakeEnabled"] = json!(true);
        assert!(should_hold(&on, false));
    }
}
