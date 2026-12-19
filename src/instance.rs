//! Single instance + focus the existing window (docs/PLANO-B.md).
//!
//! The port health-check alone had holes: two launches racing at boot
//! (neither answering yet), a second launch on a different
//! MEETINGPANEL_PORT sharing the same storage, and a second launch
//! while the native window was open (it opened a browser tab instead
//! of focusing the window). Now the server holds an OS file lock
//! (`storage/instance.lock`, released by the OS if it dies) and
//! publishes its port in the unlocked sibling `storage/instance.port`
//! — on Windows the byte-range lock is mandatory, so a second launch
//! cannot read content inside the locked file. It reads the sibling,
//! asks the running instance to focus (native window) or opens the
//! panel in the browser, and exits. The supervisor keeps its own
//! lock on top.

use crate::AppState;
use axum::{extract::State, http::StatusCode, response::IntoResponse, Json};
use serde_json::json;
use std::io::{Read, Write};
use std::net::SocketAddr;
use std::sync::Arc;

/// Env the supervisor sets on its child when the native window is the
/// front door, so /api/health can tell a second launch to focus the
/// window instead of opening a browser tab.
pub const ENV_NATIVE_WINDOW: &str = "MEETINGPANEL_NATIVE_WINDOW";

pub fn native_window() -> bool {
    std::env::var_os(ENV_NATIVE_WINDOW).is_some_and(|v| v == "1")
}

fn lock_path(root: &std::path::Path) -> std::path::PathBuf {
    root.join("storage/instance.lock")
}

fn port_path(root: &std::path::Path) -> std::path::PathBuf {
    root.join("storage/instance.port")
}

/// Port published by the lock holder. Brief retry: a second launch
/// racing the first at boot may arrive between lock and publish.
fn published_port(root: &std::path::Path) -> Option<u16> {
    for attempt in 0..10 {
        if attempt > 0 {
            std::thread::sleep(std::time::Duration::from_millis(20));
        }
        if let Some(port) = std::fs::read_to_string(port_path(root))
            .ok()
            .and_then(|text| text.trim().parse::<u16>().ok())
            .filter(|port| *port > 0)
        {
            return Some(port);
        }
    }
    None
}

/// Held for the server's whole life; dropping (or dying) releases it.
pub struct InstanceLock {
    _file: std::fs::File,
}

pub enum Acquire {
    Held(InstanceLock),
    /// Another instance holds it; its port when readable.
    Taken(Option<u16>),
    /// Lock machinery itself failed (read-only storage?): caller
    /// proceeds without it — the port bind still guards the common
    /// case, and refusing to start would be worse.
    Unavailable,
}

pub fn acquire(root: &std::path::Path, port: u16) -> Acquire {
    let path = lock_path(root);
    if std::fs::create_dir_all(path.parent().unwrap_or(root)).is_err() {
        return Acquire::Unavailable;
    }
    let file = match std::fs::OpenOptions::new()
        .create(true)
        .read(true)
        .write(true)
        .truncate(false)
        .open(&path)
    {
        Ok(file) => file,
        Err(_) => return Acquire::Unavailable,
    };
    match file.try_lock() {
        Ok(()) => {
            // Publish our port in the unlocked sibling (best effort:
            // the lock, not the content, is the guarantee). Atomic
            // tmp+rename so a racing launch never reads a torn port.
            let tmp = port_path(root).with_extension("port.tmp");
            if std::fs::write(&tmp, format!("{port}\n")).is_ok() {
                let _ = std::fs::rename(&tmp, port_path(root));
            }
            Acquire::Held(InstanceLock { _file: file })
        }
        Err(std::fs::TryLockError::WouldBlock) => Acquire::Taken(published_port(root)),
        Err(std::fs::TryLockError::Error(_)) => Acquire::Unavailable,
    }
}

fn http(port: u16, request: &str) -> Option<String> {
    let addr = SocketAddr::from(([127, 0, 0, 1], port));
    let mut stream =
        std::net::TcpStream::connect_timeout(&addr, std::time::Duration::from_millis(400)).ok()?;
    let _ = stream.set_read_timeout(Some(std::time::Duration::from_millis(800)));
    let _ = stream.set_write_timeout(Some(std::time::Duration::from_millis(400)));
    stream.write_all(request.as_bytes()).ok()?;
    let mut body = String::new();
    let _ = stream.read_to_string(&mut body);
    Some(body)
}

/// True when a Meeting Panel answers health on the port; also reports
/// whether its native window is the front door.
pub fn health(port: u16) -> Option<bool> {
    let body = http(port, "GET /api/health HTTP/1.0\r\nHost: 127.0.0.1\r\n\r\n")?;
    if !body.contains("\"appId\":\"meetingpanel\"") {
        return None;
    }
    Some(body.contains("\"nativeWindow\":true"))
}

/// Second launch: focus the existing native window when there is one,
/// otherwise open the panel in the browser. Never starts a server.
pub fn focus_existing(port: u16) {
    match health(port) {
        Some(true) => {
            eprintln!("meetingpanel: já está aberto — trazendo a janela para a frente.");
            let _ = http(
                port,
                "POST /api/app/focus HTTP/1.0\r\nHost: 127.0.0.1\r\n\
                 X-MeetingPanel-Action: focus\r\nContent-Length: 0\r\n\r\n",
            );
        }
        _ => {
            eprintln!(
                "meetingpanel: já está aberto em http://127.0.0.1:{port}/panel — abrindo no navegador."
            );
            crate::open_browser(port);
        }
    }
}

fn focus_request_path(root: &std::path::Path) -> std::path::PathBuf {
    root.join("storage/runtime/focus-request")
}

/// POST /api/app/focus — localhost-only (auth.rs). Records a focus
/// request the native window polls (it also runs hidden in the tray,
/// where the /app status poll is paused). Content is just a stamp;
/// any change means "show yourself".
pub async fn focus(State(app): State<Arc<AppState>>) -> axum::response::Response {
    let path = focus_request_path(&app.root);
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let stamp = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis())
        .unwrap_or(0);
    match std::fs::write(&path, stamp.to_string()) {
        Ok(()) => Json(json!({"ok": true})).into_response(),
        Err(_) => (
            StatusCode::INTERNAL_SERVER_ERROR,
            Json(json!({"ok": false, "error": "Não consegui pedir o foco da janela."})),
        )
            .into_response(),
    }
}

/// Current focus stamp (native window side); empty when never asked.
#[cfg_attr(not(feature = "native"), allow(dead_code))]
pub fn focus_stamp(root: &std::path::Path) -> String {
    std::fs::read_to_string(focus_request_path(root))
        .unwrap_or_default()
        .trim()
        .to_string()
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_root(tag: &str) -> std::path::PathBuf {
        let root = std::env::temp_dir().join(format!(
            "mp-instance-{tag}-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        std::fs::create_dir_all(&root).unwrap();
        root
    }

    #[test]
    fn second_acquire_is_taken_with_first_port() {
        let root = temp_root("lock");
        let first = acquire(&root, 9387);
        assert!(matches!(first, Acquire::Held(_)));
        // Different port, same storage: still one instance.
        match acquire(&root, 9999) {
            Acquire::Taken(port) => assert_eq!(port, Some(9387)),
            _ => panic!("segunda instância deveria ser recusada"),
        }
        drop(first);
        // Released on drop (and by the OS on death): next one enters.
        assert!(matches!(acquire(&root, 9999), Acquire::Held(_)));
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn focus_stamp_roundtrip() {
        let root = temp_root("focus");
        assert_eq!(focus_stamp(&root), "");
        let path = focus_request_path(&root);
        std::fs::create_dir_all(path.parent().unwrap()).unwrap();
        std::fs::write(&path, "12345").unwrap();
        assert_eq!(focus_stamp(&root), "12345");
        let _ = std::fs::remove_dir_all(&root);
    }
}
