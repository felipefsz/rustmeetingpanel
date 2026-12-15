//! LAN pairing (WhatsApp-style QR), per docs/RUST-MIGRATION.md.
//!
//! Flow: the PC panel calls `POST /api/pair/token` and renders a QR code
//! (frontend) with the returned URL. The PC picks the role when creating
//! the token (`POST /api/pair/token {role?}`, default "view"); the phone
//! calls `POST /api/pair/claim {token, deviceName}` (any client-sent role
//! is ignored) and the one-time token
//! (5 min, single use) is exchanged for a device session. Only SHA-256
//! hashes of tokens are kept: pending tokens in memory, device sessions in
//! `storage/runtime/devices.json`. `GET /api/pair/devices` lists paired
//! devices (no hashes); `DELETE /api/pair/devices/{id}` revokes one.
//!
//! Integration: main.rs binds the LAN only when `settings.lanEnabled`
//! is on and gates remote requests through auth.rs (roles "operate" |
//! "view"; pairing admin, shutdown, update and uploads stay
//! localhost-only).

use crate::AppState;
use axum::{
    body::Bytes,
    extract::{ConnectInfo, Extension, Path, State},
    http::{header, StatusCode},
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::{
    collections::HashMap,
    path::PathBuf,
    sync::{Arc, Mutex, OnceLock},
    time::{Duration, SystemTime, UNIX_EPOCH},
};

const TOKEN_TTL: Duration = Duration::from_secs(300);
const MAX_PENDING: usize = 8;
/// "view" sessions may last 30 days; "operate" is powerful and the LAN
/// transport is plain HTTP, so it expires after 12 hours.
const VIEW_SESSION_TTL_SECS: u64 = 30 * 24 * 60 * 60;
const OPERATE_SESSION_TTL_SECS: u64 = 12 * 60 * 60;

fn session_ttl_secs(role: &str) -> u64 {
    if role == "operate" { OPERATE_SESSION_TTL_SECS } else { VIEW_SESSION_TTL_SECS }
}

/// Effective expiry, capping legacy "operate" sessions issued with the
/// old 30-day TTL (no createdUnix: issued = expiry - 30 days).
fn session_expiry(device: &Value) -> u64 {
    let stored = device["sessionExpiresAt"].as_u64().unwrap_or(0);
    if device["role"].as_str() != Some("operate") {
        return stored;
    }
    let issued = device["createdUnix"].as_u64()
        .unwrap_or_else(|| stored.saturating_sub(VIEW_SESSION_TTL_SECS));
    stored.min(issued + OPERATE_SESSION_TTL_SECS)
}
const CLAIM_LIMIT: usize = 5;
const CLAIM_WINDOW_SECS: u64 = 60;

fn now_secs() -> u64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_secs()).unwrap_or(0)
}

fn now_iso() -> String {
    crate::clock::now_iso_frac()
}

/// 32 random bytes as hex from the OS CSPRNG (getrandom, all platforms
/// including Windows). Fail closed: no predictable fallback token.
fn random_token() -> Option<String> {
    let mut bytes = [0u8; 32];
    getrandom::fill(&mut bytes).ok()?;
    Some(hex(&bytes))
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

fn token_hash(token: &str) -> String {
    hex(&sha256(token.as_bytes()))
}

/// Minimal SHA-256 (no new dependency for one hash use).
fn sha256(input: &[u8]) -> [u8; 32] {
    const K: [u32; 64] = [
        0x428a2f98, 0x71374491, 0xb5c0fbcf, 0xe9b5dba5, 0x3956c25b, 0x59f111f1, 0x923f82a4, 0xab1c5ed5,
        0xd807aa98, 0x12835b01, 0x243185be, 0x550c7dc3, 0x72be5d74, 0x80deb1fe, 0x9bdc06a7, 0xc19bf174,
        0xe49b69c1, 0xefbe4786, 0x0fc19dc6, 0x240ca1cc, 0x2de92c6f, 0x4a7484aa, 0x5cb0a9dc, 0x76f988da,
        0x983e5152, 0xa831c66d, 0xb00327c8, 0xbf597fc7, 0xc6e00bf3, 0xd5a79147, 0x06ca6351, 0x14292967,
        0x27b70a85, 0x2e1b2138, 0x4d2c6dfc, 0x53380d13, 0x650a7354, 0x766a0abb, 0x81c2c92e, 0x92722c85,
        0xa2bfe8a1, 0xa81a664b, 0xc24b8b70, 0xc76c51a3, 0xd192e819, 0xd6990624, 0xf40e3585, 0x106aa070,
        0x19a4c116, 0x1e376c08, 0x2748774c, 0x34b0bcb5, 0x391c0cb3, 0x4ed8aa4a, 0x5b9cca4f, 0x682e6ff3,
        0x748f82ee, 0x78a5636f, 0x84c87814, 0x8cc70208, 0x90befffa, 0xa4506ceb, 0xbef9a3f7, 0xc67178f2,
    ];
    let mut h: [u32; 8] = [
        0x6a09e667, 0xbb67ae85, 0x3c6ef372, 0xa54ff53a, 0x510e527f, 0x9b05688c, 0x1f83d9ab, 0x5be0cd19,
    ];
    let bit_len = (input.len() as u64) * 8;
    let mut msg = input.to_vec();
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());
    for chunk in msg.as_chunks::<64>().0 {
        let mut w = [0u32; 64];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([chunk[i * 4], chunk[i * 4 + 1], chunk[i * 4 + 2], chunk[i * 4 + 3]]);
        }
        for i in 16..64 {
            let s0 = w[i - 15].rotate_right(7) ^ w[i - 15].rotate_right(18) ^ (w[i - 15] >> 3);
            let s1 = w[i - 2].rotate_right(17) ^ w[i - 2].rotate_right(19) ^ (w[i - 2] >> 10);
            w[i] = w[i - 16].wrapping_add(s0).wrapping_add(w[i - 7]).wrapping_add(s1);
        }
        let (mut a, mut b, mut c, mut d, mut e, mut f, mut g, mut hh) =
            (h[0], h[1], h[2], h[3], h[4], h[5], h[6], h[7]);
        for i in 0..64 {
            let s1 = e.rotate_right(6) ^ e.rotate_right(11) ^ e.rotate_right(25);
            let ch = (e & f) ^ ((!e) & g);
            let t1 = hh.wrapping_add(s1).wrapping_add(ch).wrapping_add(K[i]).wrapping_add(w[i]);
            let s0 = a.rotate_right(2) ^ a.rotate_right(13) ^ a.rotate_right(22);
            let maj = (a & b) ^ (a & c) ^ (b & c);
            let t2 = s0.wrapping_add(maj);
            hh = g; g = f; f = e; e = d.wrapping_add(t1);
            d = c; c = b; b = a; a = t1.wrapping_add(t2);
        }
        for (slot, value) in h.iter_mut().zip([a, b, c, d, e, f, g, hh]) {
            *slot = slot.wrapping_add(value);
        }
    }
    let mut out = [0u8; 32];
    for (i, value) in h.iter().enumerate() {
        out[i * 4..i * 4 + 4].copy_from_slice(&value.to_be_bytes());
    }
    out
}

/// Pending one-time tokens: hash -> (expiry unix seconds, role chosen by
/// the PC at token creation). Memory only.
fn pending() -> &'static Mutex<HashMap<String, (u64, &'static str)>> {
    static PENDING: OnceLock<Mutex<HashMap<String, (u64, &'static str)>>> = OnceLock::new();
    PENDING.get_or_init(|| Mutex::new(HashMap::new()))
}

/// Claim attempts per client IP (unix seconds), for rate limiting.
fn claim_attempts() -> &'static Mutex<HashMap<String, Vec<u64>>> {
    static ATTEMPTS: OnceLock<Mutex<HashMap<String, Vec<u64>>>> = OnceLock::new();
    ATTEMPTS.get_or_init(|| Mutex::new(HashMap::new()))
}

/// Record a claim attempt; false when over CLAIM_LIMIT within the window.
fn claim_allowed(ip: &str, now: u64) -> bool {
    let mut attempts = claim_attempts().lock().unwrap_or_else(|e| e.into_inner());
    attempts.retain(|_, times| times.iter().any(|t| now - t < CLAIM_WINDOW_SECS));
    let times = attempts.entry(ip.to_string()).or_default();
    times.retain(|t| now - t < CLAIM_WINDOW_SECS);
    if times.len() >= CLAIM_LIMIT {
        return false;
    }
    times.push(now);
    true
}

/// Serializes devices.json read-modify-write.
fn devices_lock() -> &'static Mutex<()> {
    static LOCK: OnceLock<Mutex<()>> = OnceLock::new();
    LOCK.get_or_init(|| Mutex::new(()))
}

fn devices_path(app: &AppState) -> PathBuf {
    app.root.join("storage/runtime/devices.json")
}

/// In-memory devices cache keyed by path, validated by file stamp
/// (mtime + length): authenticate() runs per remote request and must
/// not re-read/parse devices.json every time. Our own writes refresh
/// the cache in save_devices, so revocation is immediate; external
/// edits are picked up when the stamp changes.
type DevicesStamp = Option<(u128, u64)>;

fn devices_stamp(path: &std::path::Path) -> DevicesStamp {
    let meta = std::fs::metadata(path).ok()?;
    let modified = meta.modified().ok()?
        .duration_since(UNIX_EPOCH).ok()?.as_nanos();
    Some((modified, meta.len()))
}

type DevicesCache = Mutex<HashMap<PathBuf, (DevicesStamp, Arc<Vec<Value>>)>>;

fn devices_cache() -> &'static DevicesCache {
    static CACHE: OnceLock<DevicesCache> = OnceLock::new();
    CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn cached_devices(app: &AppState) -> Arc<Vec<Value>> {
    let path = devices_path(app);
    let stamp = devices_stamp(&path);
    if let Some((cached_stamp, devices)) =
        devices_cache().lock().unwrap_or_else(|e| e.into_inner()).get(&path)
    {
        if *cached_stamp == stamp {
            return Arc::clone(devices);
        }
    }
    let devices = Arc::new(
        std::fs::read_to_string(&path)
            .ok()
            .and_then(|text| serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).ok())
            .and_then(|value| value["devices"].as_array().cloned())
            .unwrap_or_default(),
    );
    // Only cache when the file did not change under the read.
    if devices_stamp(&path) == stamp {
        devices_cache().lock().unwrap_or_else(|e| e.into_inner())
            .insert(path, (stamp, Arc::clone(&devices)));
    }
    devices
}

fn load_devices(app: &AppState) -> Vec<Value> {
    (*cached_devices(app)).clone()
}

fn save_devices(app: &AppState, devices: &[Value]) -> bool {
    let path = devices_path(app);
    if let Some(parent) = path.parent() {
        if std::fs::create_dir_all(parent).is_err() {
            return false;
        }
    }
    let tmp = path.with_extension("json.tmp");
    let body = json!({ "devices": devices }).to_string();
    if !(std::fs::write(&tmp, body).is_ok() && std::fs::rename(&tmp, &path).is_ok()) {
        return false;
    }
    devices_cache().lock().unwrap_or_else(|e| e.into_inner())
        .insert(path.clone(), (devices_stamp(&path), Arc::new(devices.to_vec())));
    true
}

fn error(status: StatusCode, message: &str, code: &str) -> Response {
    (status, Json(json!({"ok": false, "error": message, "errorCode": code}))).into_response()
}

/// Best-effort LAN address for the QR URL (no packet is sent).
pub(crate) fn lan_ip() -> String {
    std::net::UdpSocket::bind("0.0.0.0:0")
        .and_then(|socket| {
            socket.connect("8.8.8.8:80")?;
            socket.local_addr()
        })
        .map(|addr| addr.ip().to_string())
        .unwrap_or_else(|_| "127.0.0.1".into())
}

/// POST /api/pair/token {role?} — localhost panel only (enforced by
/// caller/bind). The role is fixed here by the PC; default "view".
pub async fn pair_token(State(app): State<std::sync::Arc<AppState>>, raw: Bytes) -> Response {
    if !app.lan_bound {
        return error(
            StatusCode::CONFLICT,
            "A rede local está desligada. Ligue na tela do servidor e reinicie o programa.",
            "lanDisabled",
        );
    }
    let body: Value = serde_json::from_slice(&raw).unwrap_or_else(|_| json!({}));
    let role: &'static str = match body["role"].as_str() {
        Some("operate") => "operate",
        _ => "view",
    };
    let Some(token) = random_token() else {
        return error(StatusCode::INTERNAL_SERVER_ERROR, "Não foi possível gerar o código de pareamento.", "rngUnavailable");
    };
    {
        let mut pending = pending().lock().unwrap_or_else(|e| e.into_inner());
        let now = now_secs();
        pending.retain(|_, (expiry, _)| *expiry > now);
        if pending.len() >= MAX_PENDING {
            pending.clear();
        }
        pending.insert(token_hash(&token), (now + TOKEN_TTL.as_secs(), role));
    }
    Json(json!({
        "ok": true,
        "role": role,
        "token": token,
        "url": format!("http://{}:{}/pair?token={}", lan_ip(), app.port, token),
        "expiresInSeconds": TOKEN_TTL.as_secs(),
    }))
    .into_response()
}

/// POST /api/pair/claim {token, deviceName} -> device session. Role comes
/// from the token (set by the PC); any client-sent role is ignored.
/// Rate-limited to CLAIM_LIMIT attempts/min/IP (needs ConnectInfo wired in
/// main.rs via into_make_service_with_connect_info; without it all clients
/// share the "unknown" bucket).
pub async fn pair_claim(
    State(app): State<std::sync::Arc<AppState>>,
    connect: Option<Extension<ConnectInfo<std::net::SocketAddr>>>,
    raw: Bytes,
) -> Response {
    let ip = connect
        .map(|Extension(ConnectInfo(addr))| addr.ip().to_string())
        .unwrap_or_else(|| "unknown".into());
    if !claim_allowed(&ip, now_secs()) {
        return error(StatusCode::TOO_MANY_REQUESTS, "Muitas tentativas de pareamento. Aguarde um minuto.", "rateLimited");
    }
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => return error(StatusCode::BAD_REQUEST, "Corpo da solicitação inválido.", ""),
    };
    let token = body["token"].as_str().unwrap_or("");
    let name: String = body["deviceName"].as_str().unwrap_or("Celular").trim().chars().take(60).collect();
    let hash = token_hash(token);
    let role = {
        let mut pending = pending().lock().unwrap_or_else(|e| e.into_inner());
        match pending.remove(&hash) {
            Some((expiry, role)) if expiry > now_secs() => Some(role),
            _ => None,
        }
    };
    let Some(role) = role.filter(|_| !token.is_empty()) else {
        return error(StatusCode::UNAUTHORIZED, "Código de pareamento inválido ou expirado.", "pairingInvalid");
    };
    let (Some(session), Some(device_token)) = (random_token(), random_token()) else {
        return error(StatusCode::INTERNAL_SERVER_ERROR, "Não foi possível criar a sessão.", "rngUnavailable");
    };
    let ttl = session_ttl_secs(role);
    let device = json!({
        "id": &device_token[..16],
        "name": if name.is_empty() { "Celular".into() } else { name },
        "role": role,
        "createdAt": now_iso(),
        "lastSeenAt": now_iso(),
        "sessionHash": token_hash(&session),
        "sessionExpiresAt": now_secs() + ttl,
        "createdUnix": now_secs(),
        "lastSeenUnix": now_secs(),
    });
    let device_id = device["id"].as_str().unwrap_or("").to_string();
    {
        let _guard = devices_lock().lock().unwrap_or_else(|e| e.into_inner());
        let mut devices = load_devices(&app);
        devices.push(device);
        if !save_devices(&app, &devices) {
            return error(StatusCode::INTERNAL_SERVER_ERROR, "Não foi possível salvar o dispositivo.", "");
        }
    }
    let cookie = format!("meetingpanel_session={session}; Path=/; HttpOnly; SameSite=Lax; Max-Age={ttl}");
    (
        [(header::SET_COOKIE, cookie)],
        Json(json!({"ok": true, "deviceId": device_id, "sessionToken": session, "role": role,
                    "sessionExpiresAt": now_secs() + ttl})),
    )
        .into_response()
}

/// GET /api/pair/devices — paired devices without session hashes.
pub async fn pair_devices(State(app): State<std::sync::Arc<AppState>>) -> Response {
    let devices: Vec<Value> = load_devices(&app)
        .iter()
        .map(|device| json!({
            "id": device["id"], "name": device["name"], "role": device["role"],
            "createdAt": device["createdAt"], "lastSeenAt": device["lastSeenAt"],
            "sessionExpiresAt": session_expiry(device),
        }))
        .collect();
    Json(json!({"ok": true, "devices": devices})).into_response()
}

/// DELETE /api/pair/devices/{id} — revoke one device.
pub async fn pair_revoke(State(app): State<std::sync::Arc<AppState>>, Path(id): Path<String>) -> Response {
    let _guard = devices_lock().lock().unwrap_or_else(|e| e.into_inner());
    let mut devices = load_devices(&app);
    let before = devices.len();
    devices.retain(|device| device["id"].as_str() != Some(id.as_str()));
    if devices.len() == before {
        return error(StatusCode::NOT_FOUND, "Dispositivo não encontrado.", "notFound");
    }
    if !save_devices(&app, &devices) {
        return error(StatusCode::INTERNAL_SERVER_ERROR, "Não foi possível salvar o dispositivo.", "");
    }
    Json(json!({"ok": true})).into_response()
}

/// Resolve a session token (cookie or bearer) to its device, for the
/// remote-access middleware in main.rs. Returns device without the hash.
pub fn authenticate(app: &AppState, session_token: &str) -> Option<Value> {
    if session_token.is_empty() {
        return None;
    }
    let hash = token_hash(session_token);
    let devices = cached_devices(app);
    let device = devices.iter().find(|device| {
        device["sessionHash"].as_str() == Some(hash.as_str())
            && session_expiry(device) > now_secs()
    })?.clone();
    // Refresh lastSeenAt at most hourly: authenticate runs per request
    // and devices.json must not be rewritten on every poll.
    if device["lastSeenUnix"].as_u64().unwrap_or(0) + 3600 < now_secs() {
        let _guard = devices_lock().lock().unwrap_or_else(|e| e.into_inner());
        let mut devices = load_devices(app);
        for entry in devices.iter_mut() {
            if entry["id"] == device["id"] {
                entry["lastSeenAt"] = json!(now_iso());
                entry["lastSeenUnix"] = json!(now_secs());
            }
        }
        let _ = save_devices(app, &devices);
    }
    Some(json!({
        "id": device["id"], "name": device["name"], "role": device["role"],
        "sessionExpiresAt": session_expiry(&device),
    }))
}

/// GET /api/session — role and expiry for the calling device (or local).
pub async fn session_info(
    State(app): State<std::sync::Arc<AppState>>,
    headers: axum::http::HeaderMap,
) -> Response {
    let cookie = headers.get(header::COOKIE).and_then(|v| v.to_str().ok());
    let authorization = headers.get(header::AUTHORIZATION).and_then(|v| v.to_str().ok());
    let token = crate::auth::session_token(cookie, authorization).unwrap_or_default();
    match authenticate(&app, &token) {
        Some(device) => Json(json!({
            "ok": true, "local": false,
            "role": device["role"], "name": device["name"],
            "sessionExpiresAt": device["sessionExpiresAt"],
        }))
        .into_response(),
        None => Json(json!({"ok": true, "local": true, "role": "operate", "sessionExpiresAt": Value::Null}))
            .into_response(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sha256_known_vector() {
        assert_eq!(
            hex(&sha256(b"abc")),
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        );
    }

    #[test]
    fn claim_rate_limit() {
        let ip = "203.0.113.99";
        for _ in 0..CLAIM_LIMIT {
            assert!(claim_allowed(ip, 1_000));
        }
        assert!(!claim_allowed(ip, 1_000));
        assert!(claim_allowed(ip, 1_000 + CLAIM_WINDOW_SECS));
    }

    #[test]
    fn operate_sessions_expire_in_12_hours() {
        assert_eq!(session_ttl_secs("operate"), 12 * 60 * 60);
        assert_eq!(session_ttl_secs("view"), 30 * 24 * 60 * 60);
        let issued = 1_000_000;
        let fresh = json!({"role": "operate", "createdUnix": issued,
                           "sessionExpiresAt": issued + OPERATE_SESSION_TTL_SECS});
        assert_eq!(session_expiry(&fresh), issued + OPERATE_SESSION_TTL_SECS);
        // Legacy operate session issued with the old 30-day TTL is capped.
        let legacy = json!({"role": "operate",
                            "sessionExpiresAt": issued + VIEW_SESSION_TTL_SECS});
        assert_eq!(session_expiry(&legacy), issued + OPERATE_SESSION_TTL_SECS);
        let view = json!({"role": "view", "sessionExpiresAt": issued + VIEW_SESSION_TTL_SECS});
        assert_eq!(session_expiry(&view), issued + VIEW_SESSION_TTL_SECS);
    }

    #[test]
    fn tokens_are_unique_and_hashed() {
        let (a, b) = (random_token().unwrap(), random_token().unwrap());
        assert_ne!(a, b);
        assert_eq!(a.len(), 64);
        assert_ne!(token_hash(&a), a);
    }
}
