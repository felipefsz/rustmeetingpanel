//! Optional obs-websocket (v5) scene switching, off by default.
//!
//! Behind the [`ObsControl`] interface: the rest of the app only reads
//! status; a background task watches the published state and, when
//! `settings.obsEnabled` is on, keeps a WebSocket to OBS and switches
//! the program scene as the overlay shows cover / part / hidden
//! (scene names configurable, empty = do nothing for that state).
//!
//! No new dependency: the WebSocket client is hand-rolled over tokio
//! TCP (client-masked text frames), auth is SHA-256 + base64 (sha2 is
//! already in the tree for self-update). The OBS password never enters
//! state.json: it lives in `storage/runtime/obs-password.txt`
//! (0600 on Unix; on Windows an icacls ACL granting only the current
//! user — DPAPI/CryptProtectData would need unsafe FFI, which this
//! crate forbids, and a direct windows-sys dep; icacls needs neither),
//! written only via POST /api/obs/password (localhost + CSRF, see
//! auth.rs). The OBS host must be loopback or a private/link-local IP
//! (or "localhost"): the password is never sent to a public host.

use axum::{extract::State, http::StatusCode, response::IntoResponse, Json};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::{
    path::{Path, PathBuf},
    sync::{Arc, Mutex},
    time::Duration,
};
use tokio::{
    io::{AsyncReadExt, AsyncWriteExt},
    net::TcpStream,
};

/// What the app needs from OBS control; the websocket impl is one
/// possible backend, tests/future backends implement the same trait.
pub trait ObsControl: Send + Sync {
    fn status(&self) -> Value;
}

#[derive(Clone, Default)]
struct ObsStatus {
    enabled: bool,
    connected: bool,
    host: String,
    port: u16,
    scene: String,
    error: String,
}

pub struct ObsHandle {
    status: Arc<Mutex<ObsStatus>>,
}

impl ObsControl for ObsHandle {
    fn status(&self) -> Value {
        let s = self.status.lock().unwrap();
        json!({
            "enabled": s.enabled, "connected": s.connected,
            "host": s.host, "port": s.port,
            "scene": s.scene, "error": s.error,
            "errorCode": crate::error_code(&s.error),
        })
    }
}

#[derive(Clone, PartialEq)]
struct Config {
    enabled: bool,
    host: String,
    port: u16,
    scene_cover: String,
    scene_part: String,
    scene_hidden: String,
    password: String,
}

fn config_from(state: &Value, root: &Path) -> Config {
    let s = &state["settings"];
    let text = |key: &str, fallback: &str| {
        let v = s[key].as_str().unwrap_or("").trim().to_string();
        if v.is_empty() {
            fallback.to_string()
        } else {
            v
        }
    };
    Config {
        enabled: s["obsEnabled"].as_bool().unwrap_or(false),
        host: text("obsHost", "127.0.0.1"),
        port: s["obsPort"]
            .as_u64()
            .filter(|p| (1..=65535).contains(p))
            .unwrap_or(4455) as u16,
        scene_cover: s["obsSceneCover"].as_str().unwrap_or("").trim().to_string(),
        scene_part: s["obsScenePart"].as_str().unwrap_or("").trim().to_string(),
        scene_hidden: s["obsSceneHidden"]
            .as_str()
            .unwrap_or("")
            .trim()
            .to_string(),
        password: read_password(root),
    }
}

/// Scene the overlay state maps to; None = leave OBS alone.
fn desired_scene(state: &Value, config: &Config) -> Option<String> {
    if state["operation"]["rehearsal"] == true {
        return None;
    }
    let overlay = &state["overlay"];
    let scene = if !overlay["visible"].as_bool().unwrap_or(false) {
        &config.scene_hidden
    } else if overlay["mode"].as_str() == Some("cover") {
        &config.scene_cover
    } else {
        &config.scene_part
    };
    (!scene.is_empty()).then(|| scene.clone())
}

/// Loopback, private (RFC 1918 / unique-local) or link-local only.
fn valid_obs_host(host: &str) -> bool {
    let host = host.trim();
    if host.eq_ignore_ascii_case("localhost") {
        return true;
    }
    match host.parse::<std::net::IpAddr>() {
        Ok(std::net::IpAddr::V4(ip)) => ip.is_loopback() || ip.is_private() || ip.is_link_local(),
        Ok(std::net::IpAddr::V6(ip)) => {
            let seg = ip.segments();
            ip.is_loopback()
                || (seg[0] & 0xfe00) == 0xfc00 // unique-local fc00::/7
                || (seg[0] & 0xffc0) == 0xfe80 // link-local fe80::/10
        }
        Err(_) => false,
    }
}

fn password_path(root: &Path) -> PathBuf {
    root.join("storage/runtime/obs-password.txt")
}

pub fn password_set(root: &Path) -> bool {
    !read_password(root).is_empty()
}

fn read_password(root: &Path) -> String {
    std::fs::read_to_string(password_path(root))
        .map(|text| text.trim_end_matches(['\r', '\n']).to_string())
        .unwrap_or_default()
}

/// POST /api/obs/password {password}: set (or clear with "") the OBS
/// password. Localhost-only (auth.rs) + CSRF header/Origin, like
/// shutdown/update. The value is never echoed back or put in state.
/// GET /api/obs/scenes — scene names from OBS (localhost-only), so the
/// settings screen can offer them instead of free typing.
pub async fn scenes(State(app): State<Arc<crate::AppState>>) -> axum::response::Response {
    let state = app.store.snapshot().await;
    let config = config_from(&state, &app.root);
    if !config.enabled {
        // Off means no network: the app page polls this, and probing a
        // disabled OBS every few seconds is noise the operator opted out of.
        return Json(json!({"ok": true, "scenes": [], "enabled": false})).into_response();
    }
    let result = async {
        let mut ws = WsClient::connect(&config).await?;
        ws.scene_list().await
    }
    .await;
    match result {
        Ok(scenes) => Json(json!({"ok": true, "scenes": scenes})).into_response(),
        Err(error) => (
            StatusCode::BAD_GATEWAY,
            Json(json!({"ok": false, "error": error, "errorCode": crate::error_code(&error)})),
        )
            .into_response(),
    }
}

pub async fn set_password(
    State(app): State<Arc<crate::AppState>>,
    headers: axum::http::HeaderMap,
    Json(body): Json<Value>,
) -> axum::response::Response {
    if !crate::selfupdate::csrf_ok(&headers) {
        return crate::selfupdate::csrf_rejected();
    }
    let password = body["password"].as_str().unwrap_or("");
    let path = password_path(&app.root);
    let result = if password.is_empty() {
        match std::fs::remove_file(&path) {
            Ok(()) => Ok(()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(()),
            Err(e) => Err(e),
        }
    } else {
        path.parent()
            .map(std::fs::create_dir_all)
            .transpose()
            .and_then(|_| std::fs::write(&path, password))
            .and_then(|_| restrict_permissions(&path))
            .inspect_err(|_| {
                // Never leave a plaintext password with a loose ACL.
                let _ = std::fs::remove_file(&path);
            })
    };
    match result {
        Ok(()) => Json(json!({"ok": true, "passwordSet": !password.is_empty()})).into_response(),
        Err(e) => (StatusCode::INTERNAL_SERVER_ERROR, Json(json!({
            "ok": false, "code": "obsPasswordWriteFailed",
            "error": "Não foi possível guardar a senha do OBS neste computador. Tente de novo; se continuar, reinicie o programa.",
            "errorCode": "obsPasswordSaveFailed",
            "detail": format!("{e}"),
        }))).into_response(),
    }
}

#[cfg(unix)]
fn restrict_permissions(path: &Path) -> std::io::Result<()> {
    use std::os::unix::fs::PermissionsExt;
    std::fs::set_permissions(path, std::fs::Permissions::from_mode(0o600))
}

#[cfg(windows)]
fn restrict_permissions(path: &Path) -> std::io::Result<()> {
    // Drop inherited ACLs, grant only the current user. No new
    // dependency and no unsafe FFI (DPAPI would need both).
    let user = std::env::var("USERNAME")
        .map_err(|_| std::io::Error::new(std::io::ErrorKind::NotFound, "USERNAME não definido"))?;
    let principal = match std::env::var("USERDOMAIN") {
        Ok(domain) if !domain.is_empty() => format!("{domain}\\{user}"),
        _ => user,
    };
    let output = std::process::Command::new("icacls")
        .arg(path)
        .args(["/inheritance:r", "/grant:r", &format!("{principal}:(F)")])
        .output()?;
    if output.status.success() {
        Ok(())
    } else {
        Err(std::io::Error::other(format!(
            "icacls falhou: {}",
            String::from_utf8_lossy(&output.stderr).trim()
        )))
    }
}

#[cfg(not(any(unix, windows)))]
fn restrict_permissions(_path: &Path) -> std::io::Result<()> {
    Ok(())
}

/// Cheap change stamp for the password file (mtime + size).
fn password_stamp(root: &Path) -> Option<(std::time::SystemTime, u64)> {
    let meta = std::fs::metadata(password_path(root)).ok()?;
    Some((meta.modified().ok()?, meta.len()))
}

/// Spawn the watcher; returns the status handle for /api/app/status.
pub fn spawn(root: PathBuf, store: &crate::store::Store) -> Arc<ObsHandle> {
    // Harden a password file left by an older build.
    let existing = password_path(&root);
    if existing.exists() {
        let _ = restrict_permissions(&existing);
    }
    let handle = Arc::new(ObsHandle {
        status: Arc::new(Mutex::new(ObsStatus::default())),
    });
    let status = handle.status.clone();
    let mut rx = store.subscribe();
    tokio::spawn(async move {
        let mut client: Option<WsClient> = None;
        let mut active: Option<Config> = None;
        let mut sent_scene = String::new();
        let mut refused_retry_at: Option<tokio::time::Instant> = None;
        let mut retry_at = tokio::time::Instant::now();
        let mut backoff_secs = 5u64;
        let mut next_ping = tokio::time::Instant::now() + Duration::from_secs(20);
        // Parse the full state only when an OBS-relevant field (or the
        // password file) changed; timer ticks bump the revision every
        // second and must not cost a parse + file read each time.
        let mut last_key: Option<String> = None;
        let mut last_stamp = password_stamp(&root);
        let mut cached: Option<(Config, Option<String>)> = None;
        loop {
            let wait = if client.is_some() {
                next_ping
                    .saturating_duration_since(tokio::time::Instant::now())
                    .min(Duration::from_secs(5))
            } else {
                Duration::from_secs(5)
            };
            let _ = tokio::time::timeout(wait, rx.changed()).await;
            let key = rx.borrow().obs_fingerprint.clone();
            let stamp = password_stamp(&root);
            if last_key.as_deref() != Some(&key) || stamp != last_stamp || cached.is_none() {
                last_key = Some(key);
                last_stamp = stamp;
                let state: Value =
                    serde_json::from_str(&rx.borrow().state_json).unwrap_or_else(|_| json!({}));
                let config = config_from(&state, &root);
                let scene = desired_scene(&state, &config);
                cached = Some((config, scene));
            }
            let (config, scene) = cached.clone().unwrap();
            {
                let mut s = status.lock().unwrap();
                s.enabled = config.enabled;
                s.host = config.host.clone();
                s.port = config.port;
                if !config.enabled {
                    s.connected = false;
                    s.scene.clear();
                    s.error.clear();
                }
            }
            if !config.enabled {
                client = None;
                active = None;
                sent_scene.clear();
                continue;
            }
            if !valid_obs_host(&config.host) {
                client = None;
                active = None;
                let mut s = status.lock().unwrap();
                s.connected = false;
                s.error = format!(
                    "host do OBS recusado (só loopback/IP privado): {}",
                    config.host
                );
                continue;
            }
            if active.as_ref() != Some(&config) {
                client = None; // reconnect with the new settings
                active = Some(config.clone());
                sent_scene.clear();
                retry_at = tokio::time::Instant::now();
            }
            if client.is_none() && tokio::time::Instant::now() >= retry_at {
                match WsClient::connect(&config).await {
                    Ok(ws) => {
                        client = Some(ws);
                        backoff_secs = 5;
                        sent_scene.clear();
                        next_ping = tokio::time::Instant::now() + Duration::from_secs(20);
                        let mut s = status.lock().unwrap();
                        s.connected = true;
                        s.error.clear();
                    }
                    Err(e) => {
                        let mut s = status.lock().unwrap();
                        s.connected = false;
                        s.error = e;
                        retry_at = tokio::time::Instant::now() + Duration::from_secs(backoff_secs);
                        backoff_secs = (backoff_secs * 2).min(60);
                    }
                }
            }
            // Periodic ping: a half-open connection (OBS killed, PC
            // slept) is detected here instead of at the next scene.
            if client.is_some() && tokio::time::Instant::now() >= next_ping {
                let ping = client.as_mut().unwrap().ping().await;
                match ping {
                    Ok(()) => {
                        next_ping = tokio::time::Instant::now() + Duration::from_secs(20);
                    }
                    Err(e) => {
                        client = None;
                        sent_scene.clear();
                        let mut s = status.lock().unwrap();
                        s.connected = false;
                        s.scene.clear();
                        s.error = e;
                        retry_at = tokio::time::Instant::now() + Duration::from_secs(backoff_secs);
                        backoff_secs = (backoff_secs * 2).min(60);
                    }
                }
            }
            // A refused scene may appear later (operator creates it in
            // OBS): retry it after a pause instead of never.
            if refused_retry_at.is_some_and(|at| tokio::time::Instant::now() >= at) {
                refused_retry_at = None;
                sent_scene.clear();
            }
            if let (Some(ws), Some(scene)) = (&mut client, scene) {
                if scene != sent_scene {
                    match ws.set_scene(&scene).await {
                        Ok(()) => {
                            sent_scene = scene.clone();
                            refused_retry_at = None;
                            let mut s = status.lock().unwrap();
                            s.scene = scene;
                            s.error.clear();
                        }
                        Err(SceneError::Refused(e)) => {
                            // Scene renamed/deleted in OBS: stay
                            // connected, surface the error, and do not
                            // resend the same scene every loop.
                            sent_scene = scene.clone();
                            refused_retry_at =
                                Some(tokio::time::Instant::now() + Duration::from_secs(30));
                            let mut s = status.lock().unwrap();
                            s.connected = true;
                            s.scene.clear();
                            s.error = e;
                        }
                        Err(SceneError::Transport(e)) => {
                            client = None;
                            sent_scene.clear();
                            let mut s = status.lock().unwrap();
                            s.connected = false;
                            s.scene.clear();
                            s.error = e;
                            retry_at =
                                tokio::time::Instant::now() + Duration::from_secs(backoff_secs);
                            backoff_secs = (backoff_secs * 2).min(60);
                        }
                    }
                }
            }
        }
    });
    handle
}

// --- Minimal WebSocket client (RFC 6455, text frames) ---------------

enum SceneError {
    Refused(String),
    Transport(String),
}

struct WsClient {
    stream: TcpStream,
    buffer: Vec<u8>,
    next_id: u64,
}

fn base64(data: &[u8]) -> String {
    const TABLE: &[u8] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    let mut out = String::new();
    for chunk in data.chunks(3) {
        let b = [
            chunk[0],
            *chunk.get(1).unwrap_or(&0),
            *chunk.get(2).unwrap_or(&0),
        ];
        let n = ((b[0] as u32) << 16) | ((b[1] as u32) << 8) | b[2] as u32;
        out.push(TABLE[(n >> 18) as usize & 63] as char);
        out.push(TABLE[(n >> 12) as usize & 63] as char);
        out.push(if chunk.len() > 1 {
            TABLE[(n >> 6) as usize & 63] as char
        } else {
            '='
        });
        out.push(if chunk.len() > 2 {
            TABLE[n as usize & 63] as char
        } else {
            '='
        });
    }
    out
}

fn sha256_b64(text: &str) -> String {
    base64(&Sha256::digest(text.as_bytes()))
}

/// Close-frame diagnosis: obs-websocket closes with 4009 on bad auth,
/// which used to surface as a generic "OBS encerrou a conexão".
fn close_error(payload: &[u8]) -> String {
    let code = if payload.len() >= 2 {
        u16::from_be_bytes([payload[0], payload[1]])
    } else {
        0
    };
    match code {
        4009 => "senha do OBS recusada (confira a senha do obs-websocket)".into(),
        4006 | 4007 => "OBS recusou a identificação (senha errada?)".into(),
        _ => "OBS encerrou a conexão".into(),
    }
}

/// obs-websocket v5 auth: base64(sha256(base64(sha256(pw+salt))+challenge))
fn auth_string(password: &str, salt: &str, challenge: &str) -> String {
    sha256_b64(&format!(
        "{}{}",
        sha256_b64(&format!("{password}{salt}")),
        challenge
    ))
}

impl WsClient {
    async fn connect(config: &Config) -> Result<Self, String> {
        if !valid_obs_host(&config.host) {
            return Err(format!(
                "host do OBS recusado (só loopback/IP privado): {}",
                config.host
            ));
        }
        let addr = if config.host.contains(':') {
            format!("[{}]:{}", config.host, config.port)
        } else {
            format!("{}:{}", config.host, config.port)
        };
        let mut stream = tokio::time::timeout(Duration::from_secs(3), TcpStream::connect(&addr))
            .await
            .map_err(|_| format!("OBS não respondeu em {addr} (obs-websocket ligado?)"))?
            .map_err(|e| {
                eprintln!("OBS inacessível em {addr}: {e}");
                format!("OBS inacessível em {addr}")
            })?;
        let mut key = [0u8; 16];
        getrandom::fill(&mut key).map_err(|_| "aleatoriedade indisponível".to_string())?;
        let request = format!(
            "GET / HTTP/1.1\r\nHost: {addr}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\
             Sec-WebSocket-Key: {}\r\nSec-WebSocket-Version: 13\r\n\
             Sec-WebSocket-Protocol: obswebsocket.json\r\n\r\n",
            base64(&key)
        );
        stream
            .write_all(request.as_bytes())
            .await
            .map_err(|e| e.to_string())?;
        // Read headers; keep any bytes past them (first frame may follow).
        let mut buffer = Vec::new();
        let mut chunk = [0u8; 2048];
        let header_end = loop {
            if let Some(at) = buffer.windows(4).position(|w| w == b"\r\n\r\n") {
                break at + 4;
            }
            let n = tokio::time::timeout(Duration::from_secs(3), stream.read(&mut chunk))
                .await
                .map_err(|_| "OBS não completou o handshake".to_string())?
                .map_err(|e| e.to_string())?;
            if n == 0 || buffer.len() > 16 * 1024 {
                return Err("OBS recusou a conexão WebSocket".into());
            }
            buffer.extend_from_slice(&chunk[..n]);
        };
        if !buffer[..header_end].windows(3).any(|w| w == b"101") {
            return Err("OBS recusou a conexão WebSocket".into());
        }
        let rest = buffer.split_off(header_end);
        let mut ws = Self {
            stream,
            buffer: rest,
            next_id: 1,
        };
        // Hello (op 0) -> Identify (op 1) -> Identified (op 2).
        let hello = ws.read_message().await?;
        let auth = hello["d"]["authentication"].as_object().map(|a| {
            auth_string(
                &config.password,
                a["salt"].as_str().unwrap_or(""),
                a["challenge"].as_str().unwrap_or(""),
            )
        });
        let mut identify = json!({"op": 1, "d": {"rpcVersion": 1, "eventSubscriptions": 0}});
        if let Some(auth) = auth {
            identify["d"]["authentication"] = json!(auth);
        }
        ws.send_text(&identify.to_string()).await?;
        let identified = ws.read_message().await?;
        if identified["op"].as_u64() != Some(2) {
            return Err("OBS recusou a identificação (senha errada?)".into());
        }
        Ok(ws)
    }

    /// WebSocket ping; expects the pong within 3 s (events in between
    /// are drained). Failure means the connection is dead.
    async fn ping(&mut self) -> Result<(), String> {
        self.send_frame(0x9, b"mp").await?;
        let deadline = tokio::time::Instant::now() + Duration::from_secs(3);
        for _ in 0..32 {
            let remaining = deadline.saturating_duration_since(tokio::time::Instant::now());
            if remaining.is_zero() {
                break;
            }
            let (fin, opcode, payload) = tokio::time::timeout(remaining, self.read_frame())
                .await
                .map_err(|_| "OBS não respondeu ao ping".to_string())??;
            match opcode {
                0xA => return Ok(()), // pong
                0x9 => self.send_frame(0xA, &payload).await?,
                0x8 => return Err(close_error(&payload)),
                _ => {
                    let _ = fin; // events/binary: drain
                }
            }
        }
        Err("OBS não respondeu ao ping".into())
    }

    async fn set_scene(&mut self, scene: &str) -> Result<(), SceneError> {
        let id = self.next_id;
        self.next_id += 1;
        let request = json!({"op": 6, "d": {
            "requestType": "SetCurrentProgramScene",
            "requestId": id.to_string(),
            "requestData": {"sceneName": scene},
        }});
        self.send_text(&request.to_string())
            .await
            .map_err(SceneError::Transport)?;
        // Drain until our response (events may interleave); bounded.
        for _ in 0..16 {
            let message = self.read_message().await.map_err(SceneError::Transport)?;
            if message["op"].as_u64() == Some(7)
                && message["d"]["requestId"].as_str() == Some(&id.to_string())
            {
                let status = &message["d"]["requestStatus"];
                if status["result"].as_bool() == Some(true) {
                    return Ok(());
                }
                // Refused scene (renamed/deleted in OBS): the socket is
                // healthy — caller keeps the connection and does not
                // resend until the desired scene/config changes.
                return Err(SceneError::Refused(format!(
                    "Cena \"{scene}\" não existe no OBS (renomeada ou apagada?): {}",
                    status["comment"].as_str().unwrap_or("erro desconhecido")
                )));
            }
        }
        Err(SceneError::Transport(
            "OBS não confirmou a troca de cena".into(),
        ))
    }

    async fn scene_list(&mut self) -> Result<Vec<String>, String> {
        let id = self.next_id;
        self.next_id += 1;
        let request = json!({"op": 6, "d": {
            "requestType": "GetSceneList",
            "requestId": id.to_string(),
        }});
        self.send_text(&request.to_string()).await?;
        for _ in 0..16 {
            let message = self.read_message().await?;
            if message["op"].as_u64() == Some(7)
                && message["d"]["requestId"].as_str() == Some(&id.to_string())
            {
                if message["d"]["requestStatus"]["result"].as_bool() != Some(true) {
                    return Err(format!(
                        "OBS recusou a lista de cenas: {}",
                        message["d"]["requestStatus"]["comment"]
                            .as_str()
                            .unwrap_or("erro desconhecido")
                    ));
                }
                let scenes = message["d"]["responseData"]["scenes"]
                    .as_array()
                    .map(|list| {
                        list.iter()
                            .filter_map(|s| s["sceneName"].as_str().map(str::to_string))
                            .collect()
                    })
                    .unwrap_or_default();
                return Ok(scenes);
            }
        }
        Err("OBS não respondeu à lista de cenas".into())
    }

    async fn send_text(&mut self, text: &str) -> Result<(), String> {
        self.send_frame(0x1, text.as_bytes()).await
    }

    async fn send_frame(&mut self, opcode: u8, payload: &[u8]) -> Result<(), String> {
        let mut mask = [0u8; 4];
        getrandom::fill(&mut mask).map_err(|_| "aleatoriedade indisponível".to_string())?;
        let mut frame = vec![0x80 | opcode];
        match payload.len() {
            n if n < 126 => frame.push(0x80 | n as u8),
            n if n <= 0xffff => {
                frame.push(0x80 | 126);
                frame.extend_from_slice(&(n as u16).to_be_bytes());
            }
            n => {
                frame.push(0x80 | 127);
                frame.extend_from_slice(&(n as u64).to_be_bytes());
            }
        }
        frame.extend_from_slice(&mask);
        frame.extend(payload.iter().enumerate().map(|(i, b)| b ^ mask[i % 4]));
        self.stream
            .write_all(&frame)
            .await
            .map_err(|e| e.to_string())
    }

    /// Next complete text message as JSON; answers pings, skips binary.
    async fn read_message(&mut self) -> Result<Value, String> {
        let mut assembled: Vec<u8> = Vec::new();
        loop {
            let (fin, opcode, payload) = self.read_frame().await?;
            match opcode {
                0x9 => self.send_frame(0xA, &payload).await?, // ping -> pong
                0x8 => return Err(close_error(&payload)),
                0x1 | 0x0 => {
                    assembled.extend_from_slice(&payload);
                    if fin {
                        return serde_json::from_slice(&assembled)
                            .map_err(|_| "resposta inválida do OBS".to_string());
                    }
                }
                _ => {} // binary/pong: ignore
            }
        }
    }

    async fn read_frame(&mut self) -> Result<(bool, u8, Vec<u8>), String> {
        let head = self.read_exact(2).await?;
        let fin = head[0] & 0x80 != 0;
        let opcode = head[0] & 0x0f;
        let masked = head[1] & 0x80 != 0;
        let mut len = (head[1] & 0x7f) as u64;
        if len == 126 {
            let b = self.read_exact(2).await?;
            len = u16::from_be_bytes([b[0], b[1]]) as u64;
        } else if len == 127 {
            let b = self.read_exact(8).await?;
            len = u64::from_be_bytes(b.try_into().unwrap());
        }
        if len > 1024 * 1024 {
            return Err("quadro grande demais vindo do OBS".into());
        }
        let mask = if masked {
            Some(self.read_exact(4).await?)
        } else {
            None
        };
        let mut payload = self.read_exact(len as usize).await?;
        if let Some(mask) = mask {
            for (i, byte) in payload.iter_mut().enumerate() {
                *byte ^= mask[i % 4];
            }
        }
        Ok((fin, opcode, payload))
    }

    async fn read_exact(&mut self, count: usize) -> Result<Vec<u8>, String> {
        while self.buffer.len() < count {
            let mut chunk = [0u8; 4096];
            let n = tokio::time::timeout(Duration::from_secs(5), self.stream.read(&mut chunk))
                .await
                .map_err(|_| "OBS parou de responder".to_string())?
                .map_err(|e| e.to_string())?;
            if n == 0 {
                return Err("OBS encerrou a conexão".into());
            }
            self.buffer.extend_from_slice(&chunk[..n]);
        }
        Ok(self.buffer.drain(..count).collect())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn base64_and_auth_match_obs_websocket_spec() {
        assert_eq!(base64(b""), "");
        assert_eq!(base64(b"f"), "Zg==");
        assert_eq!(base64(b"fo"), "Zm8=");
        assert_eq!(base64(b"foo"), "Zm9v");
        // Deterministic: same inputs, same auth string; password matters.
        let a = auth_string("senha", "salt", "challenge");
        assert_eq!(a, auth_string("senha", "salt", "challenge"));
        assert_ne!(a, auth_string("outra", "salt", "challenge"));
        assert_eq!(a.len(), 44);
    }

    #[test]
    fn scene_mapping_cover_part_hidden_and_empty() {
        let config = Config {
            enabled: true,
            host: "127.0.0.1".into(),
            port: 4455,
            scene_cover: "Capa".into(),
            scene_part: "Reunião".into(),
            scene_hidden: String::new(),
            password: String::new(),
        };
        let cover = json!({"overlay": {"visible": true, "mode": "cover"}});
        let part = json!({"overlay": {"visible": true, "mode": "part"}});
        let hidden = json!({"overlay": {"visible": false, "mode": "part"}});
        assert_eq!(desired_scene(&cover, &config).as_deref(), Some("Capa"));
        assert_eq!(desired_scene(&part, &config).as_deref(), Some("Reunião"));
        assert_eq!(desired_scene(&hidden, &config), None);
        let rehearsal = json!({"overlay": {"visible": true, "mode": "cover"},
            "operation": {"rehearsal": true}});
        assert_eq!(
            desired_scene(&rehearsal, &config),
            None,
            "ensaio nao troca cena"
        );
    }

    #[test]
    fn close_codes_diagnose_auth() {
        assert!(close_error(&4009u16.to_be_bytes()).contains("senha"));
        assert!(close_error(&1000u16.to_be_bytes()).contains("encerrou"));
        assert!(close_error(&[]).contains("encerrou"));
    }

    #[test]
    fn obs_host_only_loopback_or_private() {
        for ok in [
            "127.0.0.1",
            "localhost",
            "LOCALHOST",
            "::1",
            "192.168.1.10",
            "10.0.0.5",
            "172.16.0.2",
            "169.254.1.1",
            "fd00::1",
            "fe80::1",
        ] {
            assert!(valid_obs_host(ok), "{ok}");
        }
        for bad in [
            "8.8.8.8",
            "203.0.113.1",
            "example.com",
            "obs.local",
            "172.32.0.1",
            "2001:db8::1",
            "",
            "127.0.0.1.evil.com",
        ] {
            assert!(!valid_obs_host(bad), "{bad}");
        }
    }

    #[test]
    fn config_defaults_off_and_password_from_file() {
        let dir = std::env::temp_dir().join(format!("mp-obs-test-{}", std::process::id()));
        let _ = std::fs::create_dir_all(dir.join("storage/runtime"));
        let config = config_from(&json!({"settings": {}}), &dir);
        assert!(!config.enabled);
        assert_eq!(config.port, 4455);
        assert_eq!(config.password, "");
        std::fs::write(password_path(&dir), "segredo\n").unwrap();
        assert_eq!(
            config_from(&json!({"settings": {}}), &dir).password,
            "segredo"
        );
        let _ = std::fs::remove_dir_all(&dir);
    }

    // Minimal obs-websocket mock: handshake, Hello/Identify/Identified,
    // then scripted request responses. No new dependency.
    fn server_frame(opcode: u8, payload: &[u8]) -> Vec<u8> {
        let mut frame = vec![0x80 | opcode];
        match payload.len() {
            n if n < 126 => frame.push(n as u8),
            n if n <= 0xffff => {
                frame.push(126);
                frame.extend_from_slice(&(n as u16).to_be_bytes());
            }
            n => {
                frame.push(127);
                frame.extend_from_slice(&(n as u64).to_be_bytes());
            }
        }
        frame.extend_from_slice(payload);
        frame
    }

    async fn read_client_frame(stream: &mut TcpStream) -> (u8, Vec<u8>) {
        let mut head = [0u8; 2];
        stream.read_exact(&mut head).await.unwrap();
        let opcode = head[0] & 0x0f;
        let masked = head[1] & 0x80 != 0;
        let mut len = (head[1] & 0x7f) as usize;
        if len == 126 {
            let mut b = [0u8; 2];
            stream.read_exact(&mut b).await.unwrap();
            len = u16::from_be_bytes(b) as usize;
        }
        let mut mask = [0u8; 4];
        if masked {
            stream.read_exact(&mut mask).await.unwrap();
        }
        let mut payload = vec![0u8; len];
        stream.read_exact(&mut payload).await.unwrap();
        if masked {
            for (i, byte) in payload.iter_mut().enumerate() {
                *byte ^= mask[i % 4];
            }
        }
        (opcode, payload)
    }

    #[tokio::test]
    async fn mock_obs_refused_scene_keeps_connection_and_bad_auth_diagnosed() {
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let port = listener.local_addr().unwrap().port();
        let server = tokio::spawn(async move {
            // Connection 1: identify ok, scene refused, ping answered.
            let (mut stream, _) = listener.accept().await.unwrap();
            let mut buf = [0u8; 2048];
            let _ = stream.read(&mut buf).await.unwrap();
            stream.write_all(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n").await.unwrap();
            let hello = json!({"op": 0, "d": {"obsWebSocketVersion": "5.x", "rpcVersion": 1}});
            stream
                .write_all(&server_frame(0x1, hello.to_string().as_bytes()))
                .await
                .unwrap();
            let (_, identify) = read_client_frame(&mut stream).await;
            let identify: Value = serde_json::from_slice(&identify).unwrap();
            assert_eq!(identify["d"]["eventSubscriptions"], json!(0));
            let identified = json!({"op": 2, "d": {"negotiatedRpcVersion": 1}});
            stream
                .write_all(&server_frame(0x1, identified.to_string().as_bytes()))
                .await
                .unwrap();
            let (_, request) = read_client_frame(&mut stream).await;
            let request: Value = serde_json::from_slice(&request).unwrap();
            assert_eq!(request["d"]["requestType"], json!("SetCurrentProgramScene"));
            let refused = json!({"op": 7, "d": {
                "requestType": "SetCurrentProgramScene",
                "requestId": request["d"]["requestId"].clone(),
                "requestStatus": {"result": false, "code": 600, "comment": "No scene found"}}});
            stream
                .write_all(&server_frame(0x1, refused.to_string().as_bytes()))
                .await
                .unwrap();
            let (opcode, payload) = read_client_frame(&mut stream).await;
            assert_eq!(opcode, 0x9, "client ping after refusal");
            stream
                .write_all(&server_frame(0xA, &payload))
                .await
                .unwrap();
            // Connection 2: auth close 4009 right after Identify.
            let (mut stream, _) = listener.accept().await.unwrap();
            let _ = stream.read(&mut buf).await.unwrap();
            stream.write_all(b"HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n").await.unwrap();
            let hello = json!({"op": 0, "d": {"rpcVersion": 1,
                "authentication": {"challenge": "c", "salt": "s"}}});
            stream
                .write_all(&server_frame(0x1, hello.to_string().as_bytes()))
                .await
                .unwrap();
            let _ = read_client_frame(&mut stream).await;
            stream
                .write_all(&server_frame(0x8, &4009u16.to_be_bytes()))
                .await
                .unwrap();
        });
        let config = Config {
            enabled: true,
            host: "127.0.0.1".into(),
            port,
            scene_cover: "Capa".into(),
            scene_part: String::new(),
            scene_hidden: String::new(),
            password: String::new(),
        };
        let mut ws = WsClient::connect(&config).await.unwrap();
        match ws.set_scene("Capa").await {
            Err(SceneError::Refused(e)) => assert!(e.contains("não existe"), "{e}"),
            _ => panic!("cena recusada deve ser Refused, nao transporte"),
        }
        ws.ping().await.unwrap(); // connection survived the refusal
        drop(ws);
        let err = WsClient::connect(&config).await.err().unwrap();
        assert!(err.contains("senha"), "{err}");
        server.await.unwrap();
    }
}
