//! LAN pairing (WhatsApp-style QR), per docs/RUST-MIGRATION.md.
//!
//! Flow: the PC panel calls `POST /api/pair/token` and renders a QR code
//! (frontend) with the returned `url`: a `meetingpanel://pair?host=<ip>&
//! token=<token>` deep link, so the phone camera opens the Android app
//! (intent-filter + parser there) and pairing completes in-app. The
//! response also carries `browserUrl` (`http://<ip>:<port>/pair?token=…`),
//! shown as a copyable fallback for phones without the app. The PC picks
//! the role when creating the token (`POST /api/pair/token {role?}`, default "view"); the phone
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
/// transport is plain HTTP, so it expires after 12 hours *idle*
/// (bloco 36): authenticated use renews the idle window, but never
/// past an absolute cap of 30 days from pairing — after that, or
/// after 12 h without use, only a fresh QR pairs again. "Use" is any
/// authenticated request through `authenticate` — an app left
/// connected (SSE/polling/session revalidation) counts as use and
/// keeps sliding the idle window; only a phone that stops talking
/// to the PC for 12 h, or hits the 30-day cap, needs a fresh QR.
/// Sessions live
/// in `storage/runtime/devices.json`, so a server/app update or
/// restart alone never drops a pairing inside those windows.
const VIEW_SESSION_TTL_SECS: u64 = 30 * 24 * 60 * 60;
const OPERATE_SESSION_TTL_SECS: u64 = 12 * 60 * 60;
const OPERATE_ABSOLUTE_TTL_SECS: u64 = 30 * 24 * 60 * 60;

fn session_ttl_secs(role: &str) -> u64 {
    if role == "operate" {
        OPERATE_SESSION_TTL_SECS
    } else {
        VIEW_SESSION_TTL_SECS
    }
}

/// When the pairing was issued. Legacy "operate" sessions (old 30-day
/// TTL, no createdUnix) were issued 30 days before their stored expiry.
fn session_issued(device: &Value) -> u64 {
    let stored = device["sessionExpiresAt"].as_u64().unwrap_or(0);
    device["createdUnix"]
        .as_u64()
        .unwrap_or_else(|| stored.saturating_sub(VIEW_SESSION_TTL_SECS))
}

/// Effective expiry. A renewed "operate" session (createdUnix stamped)
/// may run past issued+12 h up to the absolute cap; a legacy one that
/// was never renewed keeps the old issued+12 h cap.
fn session_expiry(device: &Value) -> u64 {
    let stored = device["sessionExpiresAt"].as_u64().unwrap_or(0);
    if device["role"].as_str() != Some("operate") {
        return stored;
    }
    let issued = session_issued(device);
    if device["createdUnix"].as_u64().is_some() {
        stored.min(issued.saturating_add(OPERATE_ABSOLUTE_TTL_SECS))
    } else {
        stored.min(issued.saturating_add(OPERATE_SESSION_TTL_SECS))
    }
}

/// Sliding renewal for "operate": once half the idle window is spent,
/// authenticated use pushes expiry to now+12 h, bounded by the
/// absolute cap. None = no renewal due (view, fresh, expired, capped).
fn renewed_expiry(device: &Value, now: u64) -> Option<u64> {
    if device["role"].as_str() != Some("operate") {
        return None;
    }
    let expiry = session_expiry(device);
    if expiry <= now || expiry - now > OPERATE_SESSION_TTL_SECS / 2 {
        return None;
    }
    let cap = session_issued(device).saturating_add(OPERATE_ABSOLUTE_TTL_SECS);
    let target = now.saturating_add(OPERATE_SESSION_TTL_SECS).min(cap);
    (target > expiry).then_some(target)
}
const CLAIM_LIMIT: usize = 5;
/// SEC-06b: devices.json is pruned (expired out) and capped; a hall
/// never legitimately pairs more phones than this.
const MAX_DEVICES: usize = 32;

/// Drop expired sessions, then evict least-recently-seen beyond the cap.
fn prune_devices(devices: &mut Vec<Value>, now: u64) {
    devices.retain(|device| session_expiry(device) > now);
    while devices.len() > MAX_DEVICES {
        let oldest = devices
            .iter()
            .enumerate()
            .min_by_key(|(_, d)| d["lastSeenUnix"].as_u64().unwrap_or(0))
            .map(|(index, _)| index)
            .unwrap_or(0);
        devices.remove(oldest);
    }
}
const CLAIM_WINDOW_SECS: u64 = 60;

fn now_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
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
    // SEC-06a: sha2 is already a dependency; no hand-rolled SHA-256.
    use sha2::Digest;
    hex(&sha2::Sha256::digest(token.as_bytes()))
}

/// Pending one-time tokens: hash -> (expiry unix seconds, role chosen by
/// the PC at token creation, claimed). `claimed` is the atomic
/// reservation: the first claim to flip it under the lock owns the
/// token; a parallel claim with the same QR is refused instead of
/// pairing a second device. Released only if saving/RNG fails, so the
/// same QR can retry. Memory only.
type Pending = HashMap<String, (u64, &'static str, bool)>;
fn pending() -> &'static Mutex<Pending> {
    static PENDING: OnceLock<Mutex<Pending>> = OnceLock::new();
    PENDING.get_or_init(|| Mutex::new(HashMap::new()))
}

/// Reserve a token atomically. None: unknown, expired (removed), or
/// already claimed by a parallel request.
fn reserve_token(hash: &str, now: u64) -> Option<&'static str> {
    let mut pending = pending().lock().unwrap_or_else(|e| e.into_inner());
    let (expiry, role, claimed) = pending.get_mut(hash)?;
    if *expiry <= now {
        pending.remove(hash);
        return None;
    }
    if *claimed {
        return None;
    }
    *claimed = true;
    Some(*role)
}

/// Give a reserved token back after a save/RNG failure.
fn release_token(hash: &str) {
    if let Some((_, _, claimed)) = pending()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get_mut(hash)
    {
        *claimed = false;
    }
}

/// Claim attempts per client IP: recent failure timestamps plus the
/// attempts in flight right now. In-flight attempts count against the
/// limit too — checking first and recording later let a parallel burst
/// all pass the gate before any failure landed.
#[derive(Default)]
struct ClaimBucket {
    failures: Vec<u64>,
    in_flight: usize,
}
fn claim_attempts() -> &'static Mutex<HashMap<String, ClaimBucket>> {
    static ATTEMPTS: OnceLock<Mutex<HashMap<String, ClaimBucket>>> = OnceLock::new();
    ATTEMPTS.get_or_init(|| Mutex::new(HashMap::new()))
}

#[derive(Clone, Copy, PartialEq, Eq)]
enum ClaimOutcome {
    /// Server-side failure (RNG/save): not the client's fault.
    Neutral,
    Failure,
    Success,
}

/// RAII slot in the rate-limit bucket: taken before any work, released
/// exactly once with an outcome (Drop = neutral, so an early return or
/// panic can never leak the in-flight count).
struct ClaimSlot {
    ip: String,
    done: bool,
}
impl ClaimSlot {
    fn finish(mut self, outcome: ClaimOutcome, now: u64) {
        self.done = true;
        finish_claim(&self.ip, outcome, now);
    }
}
impl Drop for ClaimSlot {
    fn drop(&mut self) {
        if !self.done {
            finish_claim(&self.ip, ClaimOutcome::Neutral, now_secs());
        }
    }
}

/// Take a slot, or seconds to wait when failures + in-flight hit the
/// limit. A success decrements its slot and clears past failures, so
/// pairing several phones is never locked out by wins.
fn begin_claim(ip: &str, now: u64) -> Result<ClaimSlot, u64> {
    let mut attempts = claim_attempts().lock().unwrap_or_else(|e| e.into_inner());
    attempts.retain(|_, bucket| {
        bucket.in_flight > 0
            || bucket
                .failures
                .iter()
                .any(|t| now.saturating_sub(*t) < CLAIM_WINDOW_SECS)
    });
    let bucket = attempts.entry(ip.to_string()).or_default();
    bucket
        .failures
        .retain(|t| now.saturating_sub(*t) < CLAIM_WINDOW_SECS);
    if bucket.failures.len() + bucket.in_flight >= CLAIM_LIMIT {
        let oldest = bucket.failures.iter().min().copied().unwrap_or(now);
        return Err((oldest + CLAIM_WINDOW_SECS).saturating_sub(now).max(1));
    }
    bucket.in_flight += 1;
    Ok(ClaimSlot {
        ip: ip.to_string(),
        done: false,
    })
}

fn finish_claim(ip: &str, outcome: ClaimOutcome, now: u64) {
    let mut attempts = claim_attempts().lock().unwrap_or_else(|e| e.into_inner());
    let Some(bucket) = attempts.get_mut(ip) else {
        return;
    };
    bucket.in_flight = bucket.in_flight.saturating_sub(1);
    match outcome {
        ClaimOutcome::Failure => {
            bucket
                .failures
                .retain(|t| now.saturating_sub(*t) < CLAIM_WINDOW_SECS);
            bucket.failures.push(now);
        }
        ClaimOutcome::Success => bucket.failures.clear(),
        ClaimOutcome::Neutral => {}
    }
    if bucket.in_flight == 0 && bucket.failures.is_empty() {
        attempts.remove(ip);
    }
}

/// Evict only the oldest pending tokens so at most MAX_PENDING remain
/// (the old clear-all killed every QR on screen when a 9th was made).
fn evict_oldest_pending(pending: &mut Pending) {
    while pending.len() >= MAX_PENDING {
        let Some(oldest) = pending
            .iter()
            .min_by_key(|(_, (expiry, _, _))| *expiry)
            .map(|(hash, _)| hash.clone())
        else {
            break;
        };
        pending.remove(&oldest);
    }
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
    let modified = meta
        .modified()
        .ok()?
        .duration_since(UNIX_EPOCH)
        .ok()?
        .as_nanos();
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
    if let Some((cached_stamp, devices)) = devices_cache()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .get(&path)
    {
        if *cached_stamp == stamp {
            return Arc::clone(devices);
        }
    }
    let devices = Arc::new(
        std::fs::read_to_string(&path)
            .ok()
            .and_then(|text| {
                serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).ok()
            })
            .and_then(|value| value["devices"].as_array().cloned())
            .unwrap_or_default(),
    );
    // Only cache when the file did not change under the read.
    if devices_stamp(&path) == stamp {
        devices_cache()
            .lock()
            .unwrap_or_else(|e| e.into_inner())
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
    devices_cache()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .insert(
            path.clone(),
            (devices_stamp(&path), Arc::new(devices.to_vec())),
        );
    true
}

fn error(status: StatusCode, message: &str, code: &str) -> Response {
    (
        status,
        Json(json!({"ok": false, "error": message, "errorCode": code})),
    )
        .into_response()
}

/// A QR/LAN address is only useful on a private or link-local
/// network. Loopback (no network), a public address (VPN/tunnel
/// default route) or an unspecified address would print a QR the
/// phone can never reach — refuse instead of lying.
pub(crate) fn valid_lan_ip(ip: std::net::IpAddr) -> bool {
    match ip {
        std::net::IpAddr::V4(ip) => ip.is_private() || ip.is_link_local(),
        std::net::IpAddr::V6(ip) => {
            (ip.segments()[0] & 0xfe00) == 0xfc00 || (ip.segments()[0] & 0xffc0) == 0xfe80
        }
    }
}

/// Best-effort LAN address for the QR URL (no packet is sent).
/// None when there is no usable private/link-local address.
pub(crate) fn lan_ip() -> Option<String> {
    let ip = std::net::UdpSocket::bind("0.0.0.0:0")
        .and_then(|socket| {
            socket.connect("8.8.8.8:80")?;
            socket.local_addr()
        })
        .ok()?
        .ip();
    valid_lan_ip(ip).then(|| ip.to_string())
}

/// (QR payload, browser fallback) for a fresh pairing token. The deep
/// link carries no port: the Android parser assumes the default 9387.
/// Token is hex, so no percent-encoding is needed in either URL.
fn pair_urls(ip: &str, port: u16, token: &str) -> (String, String) {
    (
        format!("meetingpanel://pair?host={ip}&token={token}"),
        format!("http://{ip}:{port}/pair?token={token}"),
    )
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
    let Some(ip) = lan_ip() else {
        return error(
            StatusCode::CONFLICT,
            "Este computador não está numa rede local (sem Wi-Fi/cabo, ou só VPN). Conecte na mesma rede do celular e tente de novo.",
            "lanNoAddress",
        );
    };
    let Some(token) = random_token() else {
        return error(
            StatusCode::INTERNAL_SERVER_ERROR,
            "Não foi possível gerar o código de pareamento.",
            "rngUnavailable",
        );
    };
    {
        let mut pending = pending().lock().unwrap_or_else(|e| e.into_inner());
        let now = now_secs();
        pending.retain(|_, (expiry, _, _)| *expiry > now);
        evict_oldest_pending(&mut pending);
        pending.insert(token_hash(&token), (now + TOKEN_TTL.as_secs(), role, false));
    }
    let (url, browser_url) = pair_urls(&ip, app.port, &token);
    Json(json!({
        "ok": true,
        "role": role,
        "token": token,
        "url": url,
        "browserUrl": browser_url,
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
    // The slot counts from the start: a parallel burst cannot all
    // pass the gate before the first failure is recorded.
    let slot = match begin_claim(&ip, now_secs()) {
        Ok(slot) => slot,
        Err(retry_after) => {
            return (
                StatusCode::TOO_MANY_REQUESTS,
                [(header::RETRY_AFTER, retry_after.to_string())],
                Json(json!({"ok": false, "errorCode": "rateLimited",
                    "error": "Muitas tentativas de pareamento. Aguarde um minuto e tente de novo."})),
            ).into_response();
        }
    };
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => {
            slot.finish(ClaimOutcome::Failure, now_secs());
            return error(
                StatusCode::BAD_REQUEST,
                "Corpo da solicitação inválido.",
                "badRequest",
            );
        }
    };
    let token = body["token"].as_str().unwrap_or("");
    let name: String = body["deviceName"]
        .as_str()
        .unwrap_or("Celular")
        .trim()
        .chars()
        .take(60)
        .collect();
    let hash = token_hash(token);
    // Reserve atomically under the lock: exactly one parallel claim
    // owns this QR. The reservation is released (not spent) if RNG or
    // saving the device fails, so the same QR can retry.
    let role = if token.is_empty() {
        None
    } else {
        reserve_token(&hash, now_secs())
    };
    let Some(role) = role else {
        slot.finish(ClaimOutcome::Failure, now_secs());
        return error(
            StatusCode::UNAUTHORIZED,
            "Código de pareamento inválido ou expirado. Gere um novo QR no PC.",
            "pairingInvalid",
        );
    };
    let (Some(session), Some(device_token)) = (random_token(), random_token()) else {
        release_token(&hash);
        slot.finish(ClaimOutcome::Neutral, now_secs());
        return error(
            StatusCode::INTERNAL_SERVER_ERROR,
            "Não foi possível criar a sessão. Tente de novo.",
            "rngUnavailable",
        );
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
        prune_devices(&mut devices, now_secs());
        if !save_devices(&app, &devices) {
            release_token(&hash);
            slot.finish(ClaimOutcome::Neutral, now_secs());
            return error(
                StatusCode::INTERNAL_SERVER_ERROR,
                "Não foi possível salvar o aparelho. Tente de novo com o mesmo QR.",
                "deviceSaveFailed",
            );
        }
    }
    // Device saved: now spend the one-time token; success decrements
    // the slot and clears past failures.
    pending()
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .remove(&hash);
    slot.finish(ClaimOutcome::Success, now_secs());
    let cookie =
        format!("meetingpanel_session={session}; Path=/; HttpOnly; SameSite=Lax; Max-Age={ttl}");
    (
        [(header::SET_COOKIE, cookie)],
        Json(
            json!({"ok": true, "deviceId": device_id, "sessionToken": session, "role": role,
                    "sessionExpiresAt": now_secs() + ttl}),
        ),
    )
        .into_response()
}

/// GET /api/pair/devices — paired devices without session hashes.
pub async fn pair_devices(State(app): State<std::sync::Arc<AppState>>) -> Response {
    let now = now_secs();
    let devices: Vec<Value> = load_devices(&app)
        .iter()
        .filter(|device| session_expiry(device) > now)
        .map(|device| {
            json!({
                "id": device["id"], "name": device["name"], "role": device["role"],
                "createdAt": device["createdAt"], "lastSeenAt": device["lastSeenAt"],
                "sessionExpiresAt": session_expiry(device),
            })
        })
        .collect();
    Json(json!({"ok": true, "devices": devices})).into_response()
}

/// DELETE /api/pair/devices/{id} — revoke one device.
pub async fn pair_revoke(
    State(app): State<std::sync::Arc<AppState>>,
    Path(id): Path<String>,
) -> Response {
    let _guard = devices_lock().lock().unwrap_or_else(|e| e.into_inner());
    let mut devices = load_devices(&app);
    let before = devices.len();
    devices.retain(|device| device["id"].as_str() != Some(id.as_str()));
    if devices.len() == before {
        return error(
            StatusCode::NOT_FOUND,
            "Dispositivo não encontrado.",
            "notFound",
        );
    }
    if !save_devices(&app, &devices) {
        return error(
            StatusCode::INTERNAL_SERVER_ERROR,
            "Não foi possível salvar o dispositivo.",
            "",
        );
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
    let now = now_secs();
    let devices = cached_devices(app);
    let mut device = devices
        .iter()
        .find(|device| {
            device["sessionHash"].as_str() == Some(hash.as_str()) && session_expiry(device) > now
        })?
        .clone();
    // Refresh lastSeenAt at most every 5 min: authenticate runs per
    // request and devices.json must not be rewritten on every poll,
    // but the preflight network self-test needs a fresh "phone seen".
    // The same write carries the sliding "operate" renewal (bloco 36).
    let renewal = renewed_expiry(&device, now);
    if renewal.is_some()
        || device["lastSeenUnix"]
            .as_u64()
            .unwrap_or(0)
            .saturating_add(300)
            < now
    {
        let _guard = devices_lock().lock().unwrap_or_else(|e| e.into_inner());
        let mut devices = load_devices(app);
        prune_devices(&mut devices, now);
        // Re-check under the lock: a device revoked/expired since the
        // cached read must not authenticate (or renew) one last time.
        let entry = devices.iter_mut().find(|entry| {
            entry["id"] == device["id"]
                && entry["sessionHash"].as_str() == Some(hash.as_str())
                && session_expiry(entry) > now
        })?;
        let previous_expiry = session_expiry(entry);
        entry["lastSeenAt"] = json!(now_iso());
        entry["lastSeenUnix"] = json!(now);
        if let Some(target) = renewed_expiry(entry, now) {
            // Stamp createdUnix on legacy entries so the renewed
            // expiry reads against the absolute cap, not the old cap.
            if entry["createdUnix"].as_u64().is_none() {
                entry["createdUnix"] = json!(session_issued(entry));
            }
            entry["sessionExpiresAt"] = json!(target);
        }
        let updated = entry.clone();
        // The renewed expiry is only promised (session_info body +
        // cookie Max-Age) after devices.json actually saved: on a
        // failed save the caller still sees the previous expiry, so
        // a restart never silently reverts a renewal the phone was
        // told about (crítico eng. bloco 36).
        device = if save_devices(app, &devices) {
            updated
        } else {
            let mut reverted = updated;
            reverted["sessionExpiresAt"] = json!(previous_expiry);
            reverted
        };
    }
    Some(json!({
        "id": device["id"], "name": device["name"], "role": device["role"],
        "sessionExpiresAt": session_expiry(&device),
    }))
}

/// (paired device count, newest lastSeenUnix) over unexpired
/// sessions — the preflight network self-test's phone-presence fact.
/// No hashes or names leave this function.
pub(crate) fn device_seen_summary(app: &AppState) -> (usize, Option<u64>) {
    let now = now_secs();
    let devices = cached_devices(app);
    let live: Vec<&Value> = devices
        .iter()
        .filter(|device| session_expiry(device) > now)
        .collect();
    let newest = live
        .iter()
        .filter_map(|device| device["lastSeenUnix"].as_u64())
        .max();
    (live.len(), newest)
}

/// GET /api/session — role and expiry for the calling device (or local).
pub async fn session_info(
    State(app): State<std::sync::Arc<AppState>>,
    headers: axum::http::HeaderMap,
) -> Response {
    let cookie = headers.get(header::COOKIE).and_then(|v| v.to_str().ok());
    let authorization = headers
        .get(header::AUTHORIZATION)
        .and_then(|v| v.to_str().ok());
    let token = crate::auth::session_token(cookie, authorization).unwrap_or_default();
    match authenticate(&app, &token) {
        Some(device) => {
            // Reissue the cookie with the (possibly renewed) expiry:
            // the claim-time Max-Age would otherwise delete a session
            // the server just slid forward (bloco 36). The native app
            // polls this every 60 s and stores the Set-Cookie; the
            // browser remote refreshes it on loadSession.
            let max_age = device["sessionExpiresAt"]
                .as_u64()
                .unwrap_or(0)
                .saturating_sub(now_secs());
            let cookie = format!(
                "meetingpanel_session={token}; Path=/; HttpOnly; SameSite=Lax; Max-Age={max_age}"
            );
            (
                [(header::SET_COOKIE, cookie)],
                Json(json!({
                    "ok": true, "local": false,
                    "role": device["role"], "name": device["name"],
                    "sessionExpiresAt": device["sessionExpiresAt"],
                })),
            )
                .into_response()
        }
        None => Json(
            json!({"ok": true, "local": true, "role": "operate", "sessionExpiresAt": Value::Null}),
        )
        .into_response(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn pair_urls_deep_link_for_qr_http_for_browser() {
        let (url, browser) = pair_urls("192.168.0.10", 9387, "abc123");
        // QR: camera opens the Android app, which parses host+token.
        assert_eq!(url, "meetingpanel://pair?host=192.168.0.10&token=abc123");
        // Fallback shown/copied in the panel: plain browser pairing page.
        assert_eq!(browser, "http://192.168.0.10:9387/pair?token=abc123");
    }

    #[test]
    fn token_hash_known_vector() {
        assert_eq!(
            token_hash("abc"),
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        );
    }

    #[test]
    fn prune_devices_drops_expired_and_caps_oldest() {
        let now = 1_000_000;
        let mut devices: Vec<Value> = (0..40)
            .map(|i| {
                json!({"id": i.to_string(), "role": "view",
                "sessionExpiresAt": now + 1000, "lastSeenUnix": now - 40 + i})
            })
            .collect();
        devices.push(json!({"id": "expired", "role": "view",
            "sessionExpiresAt": now - 1, "lastSeenUnix": now}));
        prune_devices(&mut devices, now);
        assert_eq!(devices.len(), MAX_DEVICES);
        assert!(devices.iter().all(|d| d["id"] != "expired"));
        // Oldest by lastSeen evicted first; newest kept.
        assert!(devices.iter().all(|d| d["id"] != "0"));
        assert!(devices.iter().any(|d| d["id"] == "39"));
    }

    #[test]
    fn claim_rate_limit_counts_in_flight_and_success_clears() {
        let ip = "203.0.113.99";
        // In-flight attempts count: a parallel burst cannot all pass.
        let mut slots = Vec::new();
        for _ in 0..CLAIM_LIMIT {
            slots.push(begin_claim(ip, 1_000).expect("slot"));
        }
        assert!(
            begin_claim(ip, 1_000).is_err(),
            "burst over the limit refused"
        );
        // A neutral finish (server failure) frees its slot, no penalty.
        slots.pop().unwrap().finish(ClaimOutcome::Neutral, 1_000);
        slots.push(begin_claim(ip, 1_000).expect("slot freed"));
        // Failures keep counting after the slot is released.
        for slot in slots {
            slot.finish(ClaimOutcome::Failure, 1_000);
        }
        let retry = begin_claim(ip, 1_000).err().expect("limited");
        assert!((1..=CLAIM_WINDOW_SECS).contains(&retry));
        // Window passes; then a success clears past failures at once.
        let slot = begin_claim(ip, 1_000 + CLAIM_WINDOW_SECS).expect("window passed");
        slot.finish(ClaimOutcome::Failure, 1_000 + CLAIM_WINDOW_SECS);
        let slot = begin_claim(ip, 1_000 + CLAIM_WINDOW_SECS).expect("one failure");
        slot.finish(ClaimOutcome::Success, 1_000 + CLAIM_WINDOW_SECS);
        for _ in 0..CLAIM_LIMIT {
            begin_claim(ip, 1_000 + CLAIM_WINDOW_SECS)
                .expect("cleared")
                .finish(ClaimOutcome::Neutral, 1_000 + CLAIM_WINDOW_SECS);
        }
    }

    #[test]
    fn same_token_reserves_for_exactly_one_parallel_claim() {
        let hash = token_hash("parallel-qr-token");
        pending()
            .lock()
            .unwrap()
            .insert(hash.clone(), (now_secs() + 300, "operate", false));
        let barrier = std::sync::Arc::new(std::sync::Barrier::new(8));
        let winners: Vec<_> = (0..8)
            .map(|_| {
                let (hash, barrier) = (hash.clone(), barrier.clone());
                std::thread::spawn(move || {
                    barrier.wait();
                    reserve_token(&hash, now_secs())
                })
            })
            .collect::<Vec<_>>()
            .into_iter()
            .filter_map(|t| t.join().unwrap())
            .collect();
        assert_eq!(winners, vec!["operate"], "exactly one device wins the QR");
        // Save/RNG failure releases it for the same QR to retry.
        release_token(&hash);
        assert_eq!(reserve_token(&hash, now_secs()), Some("operate"));
        pending().lock().unwrap().remove(&hash);
        assert_eq!(reserve_token(&hash, now_secs()), None);
    }

    #[test]
    fn pending_evicts_only_oldest() {
        let mut pending: Pending = (0..MAX_PENDING)
            .map(|i| (format!("hash{i}"), (1_000 + i as u64, "view", false)))
            .collect();
        evict_oldest_pending(&mut pending);
        assert_eq!(pending.len(), MAX_PENDING - 1);
        assert!(!pending.contains_key("hash0"), "oldest evicted");
        assert!(pending.contains_key(&format!("hash{}", MAX_PENDING - 1)));
    }

    #[test]
    fn lan_ip_must_be_private_or_link_local() {
        use std::net::IpAddr;
        for ok in [
            "192.168.0.10",
            "10.0.0.5",
            "172.16.1.2",
            "169.254.3.4",
            "fd00::1",
            "fe80::1",
        ] {
            assert!(valid_lan_ip(ok.parse::<IpAddr>().unwrap()), "{ok}");
        }
        for bad in ["127.0.0.1", "8.8.8.8", "0.0.0.0", "::1", "2001:db8::1"] {
            assert!(!valid_lan_ip(bad.parse::<IpAddr>().unwrap()), "{bad}");
        }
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
        // A renewed operate session runs past issued+12 h, but never
        // past the 30-day absolute cap from pairing.
        let renewed = json!({"role": "operate", "createdUnix": issued,
                             "sessionExpiresAt": issued + 20 * 24 * 60 * 60});
        assert_eq!(session_expiry(&renewed), issued + 20 * 24 * 60 * 60);
        let over_cap = json!({"role": "operate", "createdUnix": issued,
                              "sessionExpiresAt": issued + 90 * 24 * 60 * 60});
        assert_eq!(
            session_expiry(&over_cap),
            issued + OPERATE_ABSOLUTE_TTL_SECS
        );
    }

    #[test]
    fn operate_renewal_slides_idle_window_with_absolute_cap() {
        let issued = 1_000_000;
        let device = json!({"role": "operate", "createdUnix": issued,
                            "sessionExpiresAt": issued + OPERATE_SESSION_TTL_SECS});
        // Fresh session: no renewal (and no devices.json write) yet.
        assert_eq!(renewed_expiry(&device, issued + 60), None);
        // Half the idle window spent + authenticated use: slides.
        let mid = issued + OPERATE_SESSION_TTL_SECS / 2;
        assert_eq!(
            renewed_expiry(&device, mid),
            Some(mid + OPERATE_SESSION_TTL_SECS)
        );
        // Idle past expiry: dead, renewal never resurrects it.
        assert_eq!(
            renewed_expiry(&device, issued + OPERATE_SESSION_TTL_SECS + 1),
            None
        );
        // Near the absolute cap the slide stops at the cap, then ends.
        let cap = issued + OPERATE_ABSOLUTE_TTL_SECS;
        let late = json!({"role": "operate", "createdUnix": issued,
                          "sessionExpiresAt": cap - 60});
        assert_eq!(renewed_expiry(&late, cap - 120), Some(cap));
        let capped = json!({"role": "operate", "createdUnix": issued,
                            "sessionExpiresAt": cap});
        assert_eq!(renewed_expiry(&capped, cap - 60), None);
        // View never slides.
        let view = json!({"role": "view", "createdUnix": issued,
                          "sessionExpiresAt": issued + 60});
        assert_eq!(renewed_expiry(&view, issued), None);
        // Corrupt far-future timestamps saturate instead of wrapping
        // (overflow panic in debug / tiny expiry in release).
        let corrupt = json!({"role": "operate", "createdUnix": u64::MAX - 10,
                             "sessionExpiresAt": u64::MAX});
        assert_eq!(session_expiry(&corrupt), u64::MAX);
        assert_eq!(renewed_expiry(&corrupt, u64::MAX - 60), None);
    }

    #[test]
    fn tokens_are_unique_and_hashed() {
        let (a, b) = (random_token().unwrap(), random_token().unwrap());
        assert_ne!(a, b);
        assert_eq!(a.len(), 64);
        assert_ne!(token_hash(&a), a);
    }
}
