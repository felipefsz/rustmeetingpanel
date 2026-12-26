//! Self-update from GitHub (felipefsz/rustmeetingpanel), three channels:
//! `stable` = latest stable Release, `dev` = newest pre-release
//! `vX.Y.Z-dev.N`, `alpha` = the `meetingpanel-windows-latest` artifact
//! of the newest green `rust.yml` run on `main` (push). Check is
//! read-only; apply downloads the binary, verifies the SHA-256 digest
//! published by the GitHub API (fail closed without one — for alpha the
//! ZIP comes through the public nightly.link proxy, since artifact
//! downloads need auth and no token is ever embedded), health-checks the
//! staged binary on a throwaway port, swaps it beside the running exe
//! (old kept as `.old.exe` for rollback) and restarts. Supervised
//! installs hand off through a marker file: the old supervisor
//! relaunches the new exe in the same front-door mode and exits on
//! its own, so nobody closes/reopens anything by hand and the
//! `.old.exe` image lock is released. Once the new version is bound
//! and serving, `cleanup_after_update` removes the rollback/staged
//! copies so they do not linger.
//! No update ever runs without the operator pressing the button in
//! Settings, and apply/shutdown reject cross-site requests (CSRF guard).

use axum::{
    extract::State,
    http::{HeaderMap, StatusCode},
    response::IntoResponse,
    Json,
};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};

/// One list request serves BOTH stable and dev (stable = newest
/// non-prerelease in the list): half the API calls of the old
/// latest+list pair, and one shared cache entry.
const RELEASES_LIST_URL: &str =
    "https://api.github.com/repos/felipefsz/rustmeetingpanel/releases?per_page=50";
/// Unauthenticated GitHub API allows 60 requests/hour per IP; the app
/// window checks on open, so an uncached check burns the quota fast
/// (shared/NAT IPs sooner). Cached answers are reused for this long,
/// then revalidated with ETag (304), and a rate-limit answer starts a
/// backoff during which the stale cache is served instead of asking
/// again. No token is ever embedded to raise the limit.
const UPDATE_CACHE_TTL_SECS: u64 = 300;
/// Alpha metadata: public repo, no token. The workflow file name in the
/// path pins the runs to `rust.yml`; branch/event/status filters are
/// re-checked in code (`select_alpha_runs`).
const ACTIONS_RUNS_URL: &str = "https://api.github.com/repos/felipefsz/rustmeetingpanel/actions/workflows/rust.yml/runs?branch=main&event=push&status=success&per_page=10";
const ALPHA_ARTIFACT: &str = "meetingpanel-windows-latest";
const ASSET_NAME: &str = "meetingpanel.exe";
const MAX_EXE_BYTES: u64 = 200 * 1024 * 1024;

/// Build identity stamped by GitHub Actions (absent in local builds).
/// `build.rs` emits `rerun-if-env-changed` so a new run never reuses a
/// cached binary with the previous run's identity.
pub(crate) fn build_sha() -> Option<&'static str> {
    option_env!("GITHUB_SHA")
        .filter(|sha| sha.len() >= 7 && sha.bytes().all(|b| b.is_ascii_hexdigit()))
}

pub(crate) fn build_run_id() -> Option<u64> {
    option_env!("GITHUB_RUN_ID").and_then(|raw| raw.trim().parse().ok())
}

/// CSRF guard for the destructive local endpoints (update apply, shutdown):
/// a cross-site form/fetch cannot set a custom header, and browsers send
/// the real Origin/Referer. Accept either proof of same-site intent.
pub(crate) fn csrf_ok(headers: &HeaderMap) -> bool {
    if headers
        .get("x-meetingpanel-action")
        .is_some_and(|v| !v.is_empty())
    {
        return true;
    }
    ["origin", "referer"].iter().any(|name| {
        headers
            .get(*name)
            .and_then(|v| v.to_str().ok())
            .is_some_and(loopback_url)
    })
}

fn loopback_url(raw: &str) -> bool {
    let Some((scheme, rest)) = raw.split_once("://") else {
        return false;
    };
    if scheme != "http" && scheme != "https" {
        return false;
    }
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    // Strip userinfo and port; keep [::1] intact.
    let host = authority.rsplit('@').next().unwrap_or("");
    let host = if let Some(end) = host.find(']') {
        &host[..=end]
    } else {
        host.split(':').next().unwrap_or(host)
    };
    matches!(host, "127.0.0.1" | "localhost" | "[::1]")
}

pub(crate) fn csrf_rejected() -> axum::response::Response {
    (
        StatusCode::FORBIDDEN,
        Json(json!({
            "ok": false,
            "error": "Pedido recusado: origem não local.",
            "errorCode": "csrfRejected",
        })),
    )
        .into_response()
}

/// Download client: no total timeout (a slow link needs >30 s for the
/// exe), only connect + per-read stalls. The wait for the response
/// headers / first body byte gets its own, longer budget
/// (`UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECS`): the Alpha ZIP comes
/// through nightly.link, which resolves the artifact and redirects to
/// Azure before any byte flows, and that hop can be slow without the
/// download being dead.
fn download_client() -> reqwest::Client {
    reqwest::Client::builder()
        .connect_timeout(std::time::Duration::from_secs(20))
        .read_timeout(std::time::Duration::from_secs(60))
        .redirect(reqwest::redirect::Policy::limited(5))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default()
}

/// Transient download failures (the nightly.link hop failing inside
/// `send()` before any HTTP answer is the known one) retry the whole
/// download this many attempts in total, with backoff between them.
/// The digest gate makes a restarted download safe: partial bytes are
/// discarded and only a full, hash-matching file is ever installed.
/// Mirrored in Android `UpdatePolicy.kt` — change both together.
const UPDATE_DOWNLOAD_MAX_ATTEMPTS: u32 = 3;
const UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECS: u64 = 90;

/// Pause after a failed attempt (1-based): 1 s, then 3 s. Zero when
/// no further attempt follows.
fn update_download_backoff(failed_attempt: u32) -> std::time::Duration {
    match failed_attempt {
        1 => std::time::Duration::from_secs(1),
        2 => std::time::Duration::from_secs(3),
        _ => std::time::Duration::ZERO,
    }
}

/// Why a download attempt failed, classified so the operator (and the
/// retry policy) can tell a dead proxy hop from a refused artifact.
/// `code` is the stable machine name; `label` is the PT explanation.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum DownloadFailureKind {
    Dns,
    Connect,
    Timeout,
    Tls,
    TlsCertificate,
    Http(u16),
    Redirect,
    Body,
    TooLarge,
    LocalIo,
    Unknown,
}

impl DownloadFailureKind {
    fn code(self) -> &'static str {
        match self {
            Self::Dns => "updateDownloadDns",
            Self::Connect => "updateDownloadConnect",
            Self::Timeout => "updateDownloadTimeout",
            Self::Tls => "updateDownloadTls",
            Self::TlsCertificate => "updateDownloadTlsCertificate",
            Self::Http(_) => "updateDownloadHttp",
            Self::Redirect => "updateDownloadRedirect",
            Self::Body => "updateDownloadBody",
            Self::TooLarge => "updateDownloadTooLarge",
            Self::LocalIo => "updateDownloadLocalIo",
            Self::Unknown => "updateDownloadUnknown",
        }
    }

    fn label(self) -> String {
        match self {
            Self::Dns => "não consegui resolver o endereço do servidor de atualização (DNS)".into(),
            Self::Connect => "não consegui conectar ao servidor de atualização".into(),
            Self::Timeout => "o servidor de atualização demorou demais para responder".into(),
            Self::Tls => "a conexão segura (TLS) com o servidor de atualização falhou".into(),
            Self::TlsCertificate => {
                "o certificado do servidor de atualização não foi aceito".into()
            }
            Self::Http(status) => format!("o servidor de atualização respondeu HTTP {status}"),
            Self::Redirect => "o download foi redirecionado de forma recusada".into(),
            Self::Body => "o download foi interrompido no meio".into(),
            Self::TooLarge => "o arquivo de atualização é grande demais".into(),
            Self::LocalIo => "não consegui gravar o arquivo baixado neste computador".into(),
            Self::Unknown => "o download da atualização falhou".into(),
        }
    }

    /// Only transient causes retry: network/DNS/timeout, a body cut
    /// mid-stream, and HTTP 429/5xx (proxy/rate-limit hiccups). A 404
    /// (artifact gone), a bad redirect, an oversize file or a local
    /// disk error would fail identically on every retry.
    fn retryable(self) -> bool {
        match self {
            Self::Dns | Self::Connect | Self::Timeout | Self::Tls | Self::Body => true,
            Self::Http(status) => status == 429 || status >= 500,
            Self::TlsCertificate
            | Self::Redirect
            | Self::TooLarge
            | Self::LocalIo
            | Self::Unknown => false,
        }
    }
}

struct DownloadFailure {
    kind: DownloadFailureKind,
    /// Underlying cause chain, URL-free (redirect targets carry
    /// signed query strings that must never reach the UI/log).
    cause: String,
}

impl DownloadFailure {
    fn new(kind: DownloadFailureKind, cause: impl Into<String>) -> Self {
        Self {
            kind,
            cause: cause.into(),
        }
    }

    fn message(&self, host: &str, attempts: u32) -> String {
        let tried = if attempts > 1 {
            format!(" (tentei {attempts} vezes)")
        } else {
            String::new()
        };
        let cause = if self.cause.is_empty() {
            String::new()
        } else {
            format!(" Causa: {}.", self.cause)
        };
        format!(
            "Falha ao baixar a atualização de {host}: {}{tried}.{cause} Confira a internet e tente de novo; nada foi alterado. [{}]",
            self.kind.label(),
            self.kind.code()
        )
    }
}

/// Strip URLs (and anything after them) from an error string:
/// reqwest appends " for url (…)" and Azure redirect URLs carry a
/// signed `sig=` query that is a credential-like token.
fn sanitize_error_text(raw: &str) -> String {
    let mut out = String::new();
    for token in raw.split_whitespace() {
        if token.contains("://") || token.starts_with("sig=") {
            continue;
        }
        if !out.is_empty() {
            out.push(' ');
        }
        out.push_str(token.trim_matches(|c| c == '(' || c == ')'));
    }
    out.trim_end_matches(" for url").trim().to_string()
}

/// Full cause chain of an error ("error sending request" alone hides
/// whether DNS, TLS or a reset connection killed the nightly.link
/// hop), sanitized and capped.
fn error_cause_chain(error: &dyn std::error::Error) -> String {
    let mut parts: Vec<String> = Vec::new();
    let mut current: Option<&dyn std::error::Error> = Some(error);
    while let Some(err) = current {
        let text = sanitize_error_text(&err.to_string());
        if !text.is_empty() && parts.last() != Some(&text) {
            parts.push(text);
        }
        current = err.source();
    }
    let joined = parts.join(": ");
    if joined.chars().count() > 300 {
        format!("{}…", joined.chars().take(300).collect::<String>())
    } else {
        joined
    }
}

/// Pure classification from the cause text + reqwest's own flags, so
/// tests can pin every branch without a network. A `send()` failure
/// before any HTTP answer (the nightly.link case) lands in
/// Dns/Connect/Timeout/Tls/Body by its cause, never in a bare
/// "error sending request".
fn classify_download_cause(
    cause: &str,
    is_timeout: bool,
    is_connect: bool,
    is_redirect: bool,
    is_body: bool,
) -> DownloadFailureKind {
    let text = cause.to_ascii_lowercase();
    if is_redirect {
        return DownloadFailureKind::Redirect;
    }
    if text.contains("certificate")
        || text.contains("certificado")
        || text.contains("invalid peer")
        || text.contains("unknown issuer")
    {
        return DownloadFailureKind::TlsCertificate;
    }
    if text.contains("dns")
        || text.contains("failed to lookup")
        || text.contains("name or service not known")
        || text.contains("no such host")
        || text.contains("nodename nor servname")
        || text.contains("temporary failure in name resolution")
    {
        return DownloadFailureKind::Dns;
    }
    if is_timeout
        || text.contains("timed out")
        || text.contains("timeout")
        || text.contains("deadline has elapsed")
    {
        return DownloadFailureKind::Timeout;
    }
    if text.contains("tls")
        || text.contains("ssl")
        || text.contains("handshake")
        || text.contains("rustls")
    {
        return DownloadFailureKind::Tls;
    }
    if is_body
        || text.contains("incomplete message")
        || text.contains("connection closed")
        || text.contains("connection reset")
        || text.contains("broken pipe")
        || text.contains("unexpected eof")
    {
        // Cut before/while the body flowed: a fresh attempt restarts
        // from byte zero and the digest gate proves the result.
        return DownloadFailureKind::Body;
    }
    if is_connect
        || text.contains("connection refused")
        || text.contains("network is unreachable")
        || text.contains("error sending request")
        || text.contains("error trying to connect")
    {
        return DownloadFailureKind::Connect;
    }
    DownloadFailureKind::Unknown
}

fn classify_reqwest_error(error: &reqwest::Error) -> DownloadFailure {
    if let Some(status) = error.status() {
        return DownloadFailure::new(
            DownloadFailureKind::Http(status.as_u16()),
            error_cause_chain(error),
        );
    }
    let cause = error_cause_chain(error);
    let kind = classify_download_cause(
        &cause,
        error.is_timeout(),
        error.is_connect(),
        error.is_redirect(),
        error.is_body() || error.is_decode(),
    );
    // A request-kind error with no recognizable cause still failed
    // before an HTTP answer existed: treat it as the transient
    // connect hop it is, not as an unknown permanent failure.
    let kind = if kind == DownloadFailureKind::Unknown && error.is_request() {
        DownloadFailureKind::Connect
    } else {
        kind
    };
    DownloadFailure::new(kind, cause)
}

fn client() -> reqwest::Client {
    reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(30))
        .redirect(reqwest::redirect::Policy::limited(5))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default()
}

/// Full SemVer for the two channels: "v2.6.0" and "2.6.0-dev.3".
/// Ordering: 2.5.0 < 2.6.0-dev.1 < 2.6.0-dev.2 < 2.6.0. Anything else
/// (legacy "v1.1.0-ps1", partial "1.2", junk) does not parse, so it can
/// never be selected or offered as an update.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
struct SemVer {
    core: (u64, u64, u64),
    dev: Option<u64>,
}

fn parse_semver(raw: &str) -> Option<SemVer> {
    let raw = raw.trim().trim_start_matches('v');
    let (core, dev) = match raw.split_once("-dev.") {
        Some((core, n)) => {
            let n: u64 = n.parse().ok()?;
            if n == 0 || n.to_string() != raw.split("-dev.").nth(1)? {
                return None;
            }
            (core, Some(n))
        }
        None => {
            if raw.contains('-') {
                return None;
            }
            (raw, None)
        }
    };
    let mut parts = core.split('.');
    let mut next = || {
        let part = parts.next()?;
        if part.is_empty() || !part.bytes().all(|b| b.is_ascii_digit()) {
            return None;
        }
        part.parse::<u64>().ok()
    };
    let core = (next()?, next()?, next()?);
    if parts.next().is_some() {
        return None;
    }
    Some(SemVer { core, dev })
}

impl Ord for SemVer {
    fn cmp(&self, other: &Self) -> std::cmp::Ordering {
        self.core
            .cmp(&other.core)
            .then(match (self.dev, other.dev) {
                (None, None) => std::cmp::Ordering::Equal,
                // A dev build precedes its own stable release.
                (Some(_), None) => std::cmp::Ordering::Less,
                (None, Some(_)) => std::cmp::Ordering::Greater,
                (Some(a), Some(b)) => a.cmp(&b),
            })
    }
}
impl PartialOrd for SemVer {
    fn partial_cmp(&self, other: &Self) -> Option<std::cmp::Ordering> {
        Some(self.cmp(other))
    }
}

fn is_newer(latest: &str, current: &str) -> bool {
    match (parse_semver(latest), parse_semver(current)) {
        (Some(latest), Some(current)) => latest > current,
        _ => false,
    }
}

/// Release tags the updater may ever select: vX.Y.Z or vX.Y.Z-dev.N.
fn valid_release_tag(tag: &str) -> bool {
    tag.starts_with('v') && parse_semver(tag).is_some()
}

/// Only GitHub's own hosts may serve the binary (initial URL +
/// redirects), plus nightly.link for the alpha artifact ZIP and the
/// Azure blob host GitHub/nightly.link redirect artifact downloads to.
/// The SHA-256 digest from the GitHub API is the real gate; this
/// allowlist just keeps a compromised redirect from pointing elsewhere.
fn allowed_download_host(url: &reqwest::Url) -> bool {
    if url.scheme() != "https" {
        return false;
    }
    let Some(host) = url.host_str() else {
        return false;
    };
    matches!(
        host,
        "github.com"
            | "api.github.com"
            | "nightly.link"
            | "objects.githubusercontent.com"
            | "release-assets.githubusercontent.com"
    ) || host.ends_with(".githubusercontent.com")
        || host.ends_with(".blob.core.windows.net")
}

/// GitHub asset digest: "sha256:<64 hex>". Anything else is unusable.
fn parse_digest(raw: Option<&str>) -> Option<String> {
    let hex = raw?.strip_prefix("sha256:")?.trim().to_ascii_lowercase();
    (hex.len() == 64 && hex.bytes().all(|b| b.is_ascii_hexdigit())).then_some(hex)
}

/// One installable build offered by a channel. `version` is empty for
/// alpha when the Cargo.toml version at that commit could not be read
/// (display/health then fall back to run + sha identity).
struct Offer {
    source: &'static str, // "stable" | "dev" | "alpha"
    version: String,
    prerelease: bool,
    asset_url: String,
    asset_size: u64,
    asset_digest: Option<String>,
    published_at: Option<String>,
    sha: Option<String>,
    run_id: Option<u64>,
    /// Alpha downloads a ZIP (artifact) and extracts only the exe.
    zip: bool,
}

fn release_from_value(value: &Value) -> Option<Offer> {
    let version = value["tag_name"].as_str().unwrap_or("").trim().to_string();
    if version.is_empty() {
        return None;
    }
    let asset = value["assets"].as_array().and_then(|assets| {
        assets
            .iter()
            .find(|a| a["name"].as_str() == Some(ASSET_NAME))
    })?;
    let dev = parse_semver(&version).is_some_and(|v| v.dev.is_some());
    Some(Offer {
        source: if dev { "dev" } else { "stable" },
        version,
        prerelease: value["prerelease"] == json!(true) || dev,
        asset_url: asset["browser_download_url"]
            .as_str()
            .unwrap_or("")
            .to_string(),
        asset_size: asset["size"].as_u64().unwrap_or(0),
        asset_digest: parse_digest(asset["digest"].as_str()),
        published_at: value["published_at"].as_str().map(str::to_string),
        sha: None,
        run_id: None,
        zip: false,
    })
}

/// Fetch failure: `empty` means the channel simply has nothing to offer
/// yet (distinct message per channel, shown as a normal check result,
/// not an error); anything else is a real failure (network/GitHub).
struct FetchError {
    message: String,
    empty: bool,
    stable_version: Option<String>,
    /// Seconds until GitHub will accept API calls again, when the
    /// failure is a rate limit (drives the friendly message and the
    /// `retryAfterSeconds`/`errorCode` fields of the response).
    retry_after_secs: Option<u64>,
    /// The answer came from a stale cache (empty channel included):
    /// the UI must not present it as confirmed current.
    stale: bool,
}

impl FetchError {
    fn failed(message: String) -> Self {
        Self {
            message,
            empty: false,
            stable_version: None,
            retry_after_secs: None,
            stale: false,
        }
    }
    fn empty(message: String, stable_version: Option<String>) -> Self {
        Self {
            message,
            empty: true,
            stable_version,
            retry_after_secs: None,
            stale: false,
        }
    }
    fn empty_stale(message: String, stable_version: Option<String>, stale: bool) -> Self {
        Self {
            stale,
            ..Self::empty(message, stable_version)
        }
    }
    fn rate_limited(retry_after_secs: u64) -> Self {
        Self {
            message: rate_limit_message(retry_after_secs),
            empty: false,
            stable_version: None,
            retry_after_secs: Some(retry_after_secs),
            stale: false,
        }
    }
}

/// Friendly rate-limit text (the raw reqwest error dumped the API URL
/// and "403 rate limit exceeded" at the operator). PT like the other
/// server messages; `errorCode: "githubRateLimited"` +
/// `retryAfterSeconds` ride along for the panel to localize.
fn rate_limit_message(retry_after_secs: u64) -> String {
    let wait = if retry_after_secs <= 90 {
        "cerca de 1 minuto".to_string()
    } else {
        format!("cerca de {} minutos", retry_after_secs.div_ceil(60))
    };
    format!(
        "O GitHub limitou as consultas de atualização deste computador por um tempo (limite de consultas sem login). Tente de novo em {wait}; a reunião não é afetada.")
}

impl From<String> for FetchError {
    fn from(message: String) -> Self {
        Self::failed(message)
    }
}

fn now_epoch() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

/// On-disk update cache (`storage/runtime/update-cache.json`): survives
/// restarts, so reopening the app does not re-ask GitHub. Shape:
/// `{ "rateLimitedUntil": epoch, "entries": { url: {etag, fetchedAt,
/// body} } }`. Any read/parse failure is just a cold cache.
fn update_cache_path(root: &Path) -> PathBuf {
    root.join("storage/runtime/update-cache.json")
}

fn load_update_cache(root: &Path) -> Value {
    std::fs::read_to_string(update_cache_path(root))
        .ok()
        .and_then(|text| serde_json::from_str(&text).ok())
        .filter(Value::is_object)
        .unwrap_or_else(|| json!({ "entries": {} }))
}

/// Serializes whole cache read-modify-write cycles (fetch_json holds
/// it across the request): two concurrent checks must not lose each
/// other's entries or fight over the same tmp file.
fn update_cache_lock() -> &'static tokio::sync::Mutex<()> {
    static LOCK: std::sync::OnceLock<tokio::sync::Mutex<()>> = std::sync::OnceLock::new();
    LOCK.get_or_init(|| tokio::sync::Mutex::new(()))
}

/// Bound the cache: the two fixed URLs (releases list, runs list) plus
/// the newest per-run Alpha artifact entries. Without this every run
/// ever checked left an entry behind forever. A future `fetchedAt`
/// (clock moved) counts as now, never as eternal freshness.
fn prune_update_cache(cache: &mut Value, now: u64) {
    const KEEP_ARTIFACT_ENTRIES: usize = 8;
    let Some(entries) = cache["entries"].as_object_mut() else {
        return;
    };
    let mut artifacts: Vec<(u64, String)> = entries
        .iter()
        .filter(|(url, _)| url.contains("/actions/runs/") && url.ends_with("/artifacts"))
        .map(|(url, entry)| {
            (
                entry["fetchedAt"].as_u64().unwrap_or(0).min(now),
                url.clone(),
            )
        })
        .collect();
    artifacts.sort();
    let excess = artifacts.len().saturating_sub(KEEP_ARTIFACT_ENTRIES);
    for (_, url) in artifacts.into_iter().take(excess) {
        entries.remove(&url);
    }
}

fn save_update_cache(root: &Path, cache: &Value) {
    let path = update_cache_path(root);
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    let mut cache = cache.clone();
    prune_update_cache(&mut cache, now_epoch());
    // Unique tmp per writer: a fixed name let concurrent saves rename
    // each other's half-written file into place.
    static TMP_COUNTER: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let unique = TMP_COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    let nanos = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_nanos())
        .unwrap_or(0);
    let tmp = path.with_extension(format!("json.tmp-{}-{nanos}-{unique}", std::process::id()));
    if std::fs::write(&tmp, cache.to_string()).is_ok() && std::fs::rename(&tmp, &path).is_err() {
        let _ = std::fs::remove_file(&tmp);
    }
}

/// Only a real rate limit earns the long backoff: 429 always, 403 only
/// with GitHub's rate-limit signals (remaining=0, Retry-After, or the
/// "rate limit" body). A plain 403 (abuse/permission) is a normal
/// error and must not mute checks for an hour.
fn is_rate_limit(
    status: reqwest::StatusCode,
    headers: &reqwest::header::HeaderMap,
    body: &str,
) -> bool {
    if status == reqwest::StatusCode::TOO_MANY_REQUESTS {
        return true;
    }
    if status != reqwest::StatusCode::FORBIDDEN {
        return false;
    }
    header_str(headers, "x-ratelimit-remaining") == Some("0")
        || headers.contains_key("retry-after")
        || body.to_ascii_lowercase().contains("rate limit")
}

/// Wait demanded by a 403/429, pure for tests: `Retry-After` (seconds)
/// wins, else `X-RateLimit-Reset` (epoch) minus now, else a sane
/// default. Capped so a bogus header cannot mute checks for a day.
fn rate_limit_wait(retry_after: Option<&str>, reset: Option<&str>, now: u64) -> u64 {
    let from_retry = retry_after.and_then(|v| v.trim().parse::<u64>().ok());
    let from_reset = reset
        .and_then(|v| v.trim().parse::<u64>().ok())
        .map(|epoch| epoch.saturating_sub(now));
    from_retry.or(from_reset).unwrap_or(600).clamp(30, 3600)
}

fn header_str<'a>(headers: &'a reqwest::header::HeaderMap, name: &str) -> Option<&'a str> {
    headers.get(name).and_then(|v| v.to_str().ok())
}

/// Cached GitHub JSON: fresh cache answers without a request; stale
/// cache revalidates with `If-None-Match` (a 304 refreshes the entry
/// without a body download); a rate-limit answer (or an active
/// backoff) serves the stale cache when there is one and only errors
/// — friendly, with the wait — when there is nothing cached.
/// Returns the body plus whether it is a stale cache answer (served
/// because GitHub could not be asked: rate limit, network, 5xx). A
/// stale answer must never be presented as "already up to date" —
/// that is exactly how an Alpha install sat on an old run while a
/// newer green run existed. `force` (the operator pressed check, or
/// apply) skips the TTL window and revalidates with ETag right away;
/// a 304 still costs no body and does not burn the quota the way a
/// full answer does.
async fn fetch_json(root: &Path, url: &str, force: bool) -> Result<(Value, bool), FetchError> {
    let _guard = update_cache_lock().lock().await;
    let mut cache = load_update_cache(root);
    let now = now_epoch();
    let entry = cache["entries"][url].clone();
    let cached_body = entry["body"].clone();
    let has_cache = !cached_body.is_null();
    // Clamp a future fetchedAt (clock moved backwards / hand-edited
    // cache): it must age from now, not freeze the entry as fresh.
    let fetched_at = entry["fetchedAt"]
        .as_u64()
        .filter(|at| *at <= now)
        .unwrap_or(0);
    if !force && has_cache && fetched_at > 0 && now - fetched_at < UPDATE_CACHE_TTL_SECS {
        return Ok((cached_body, false));
    }
    // Same clamp for the backoff: never longer than the 1h cap.
    // A backoff further out than the 1h cap is a moved clock or a
    // hand-edited cache: ignoring it beats a backoff that re-clamps
    // to now+1h on every read and never ends.
    let limited_until = cache["rateLimitedUntil"]
        .as_u64()
        .filter(|until| *until <= now + 3600)
        .unwrap_or(0);
    if limited_until > now {
        if has_cache {
            return Ok((cached_body, true));
        }
        return Err(FetchError::rate_limited(limited_until - now));
    }
    let mut request = client()
        .get(url)
        .header("Accept", "application/vnd.github+json");
    if let Some(etag) = entry["etag"].as_str().filter(|etag| !etag.is_empty()) {
        request = request.header("If-None-Match", etag);
    }
    let response = match request.send().await {
        Ok(response) => response,
        Err(e) => {
            if has_cache {
                return Ok((cached_body, true));
            }
            return Err(FetchError::failed(format!(
                "Sem conexão com o GitHub: {}",
                error_cause_chain(&e)
            )));
        }
    };
    let status = response.status();
    if status == reqwest::StatusCode::NOT_MODIFIED && has_cache {
        cache["entries"][url]["fetchedAt"] = json!(now);
        save_update_cache(root, &cache);
        return Ok((cached_body, false));
    }
    if status == reqwest::StatusCode::FORBIDDEN || status == reqwest::StatusCode::TOO_MANY_REQUESTS
    {
        let headers = response.headers().clone();
        let body_text = response.text().await.unwrap_or_default();
        if is_rate_limit(status, &headers, &body_text) {
            let wait = rate_limit_wait(
                header_str(&headers, "retry-after"),
                header_str(&headers, "x-ratelimit-reset"),
                now,
            );
            cache["rateLimitedUntil"] = json!(now + wait);
            save_update_cache(root, &cache);
            if has_cache {
                return Ok((cached_body, true));
            }
            return Err(FetchError::rate_limited(wait));
        }
        // Plain 403: no backoff, stale cache still serves.
        if has_cache {
            return Ok((cached_body, true));
        }
        return Err(FetchError::failed(
            "GitHub respondeu erro (HTTP 403). Tente de novo em alguns minutos.".into(),
        ));
    }
    if !status.is_success() {
        if has_cache && status.is_server_error() {
            return Ok((cached_body, true));
        }
        return Err(FetchError::failed(format!(
            "GitHub respondeu erro (HTTP {}). Tente de novo em alguns minutos.",
            status.as_u16()
        )));
    }
    let etag = header_str(response.headers(), "etag").map(str::to_string);
    let text = response
        .text()
        .await
        .map_err(|e| FetchError::failed(format!("Resposta inválida do GitHub: {e}")))?;
    let body: Value = serde_json::from_str(&text)
        .map_err(|e| FetchError::failed(format!("Resposta inválida do GitHub: {e}")))?;
    cache["entries"][url] = json!({
        "etag": etag, "fetchedAt": now, "body": body.clone(),
    });
    if let Some(object) = cache.as_object_mut() {
        object.remove("rateLimitedUntil");
    }
    save_update_cache(root, &cache);
    Ok((body, false))
}

/// Stable selection from the shared releases list, pure for tests:
/// newest non-draft, non-prerelease vX.Y.Z with the exe attached. A dev
/// build can never be picked here, even if published as "latest" by
/// mistake.
fn select_stable_release(list: &Value) -> Option<Offer> {
    list.as_array()?
        .iter()
        .filter(|value| value["draft"] != json!(true) && value["prerelease"] != json!(true))
        .filter(|value| valid_release_tag(value["tag_name"].as_str().unwrap_or("")))
        .filter_map(release_from_value)
        .filter(|offer| offer.source == "stable")
        .max_by_key(|offer| parse_semver(&offer.version))
}

async fn fetch_latest(root: &Path, force: bool) -> Result<(Offer, bool), FetchError> {
    let (list, stale) = fetch_json(root, RELEASES_LIST_URL, force).await?;
    select_stable_release(&list)
        .map(|offer| (offer, stale))
        .ok_or_else(|| {
            FetchError::empty_stale(
                "Nenhuma versão estável publicada no GitHub ainda.".into(),
                None,
                stale,
            )
        })
}

/// Dev channel selection, pure for tests: ignore drafts and tags outside
/// vX.Y.Z(-dev.N)?, require the exe asset, pick the greatest SemVer —
/// never by publish date. Stable releases compete too, so a dev install
/// is offered the stable release as soon as it passes the dev build.
/// Returns (best offer, newest stable version, any dev pre-release?).
fn select_dev_release(list: &Value) -> (Option<Offer>, Option<String>, bool) {
    let offers: Vec<Offer> = list
        .as_array()
        .map(|items| {
            items
                .iter()
                .filter(|value| value["draft"] != json!(true))
                .filter(|value| valid_release_tag(value["tag_name"].as_str().unwrap_or("")))
                .filter_map(release_from_value)
                .collect()
        })
        .unwrap_or_default();
    let any_dev = offers.iter().any(|offer| offer.source == "dev");
    let stable_version = offers
        .iter()
        .filter(|offer| offer.source == "stable")
        .max_by_key(|offer| parse_semver(&offer.version))
        .map(|offer| offer.version.trim_start_matches('v').to_string());
    let best = offers
        .into_iter()
        .max_by_key(|offer| parse_semver(&offer.version));
    (best, stable_version, any_dev)
}

async fn fetch_dev(root: &Path, current: &str, force: bool) -> Result<(Offer, bool), FetchError> {
    let (list, stale) = fetch_json(root, RELEASES_LIST_URL, force).await?;
    let (best, stable_version, any_dev) = select_dev_release(&list);
    // No pre-release published yet: say so plainly (with the stable
    // version and where newer code builds live) instead of a generic
    // "up to date" — unless the stable release itself is newer than
    // the install, which is still offered as the way forward.
    if !any_dev {
        if let Some(offer) = best.filter(|offer| is_newer(&offer.version, current)) {
            return Ok((offer, stale));
        }
        let stable = stable_version.clone().unwrap_or_else(|| "?".into());
        return Err(FetchError::empty_stale(format!(
            "Nenhuma versão de teste (pre-release) publicada ainda. A estável mais recente é v{stable}; builds mais novos do código estão no canal Alpha (Actions/main)."),
            stable_version, stale));
    }
    best.map(|offer| (offer, stale)).ok_or_else(|| {
        FetchError::empty_stale(
            "Nenhuma versão de teste publicada no GitHub ainda.".into(),
            stable_version,
            stale,
        )
    })
}

struct AlphaRun {
    id: u64,
    sha: String,
    created_at: Option<String>,
}

/// Alpha run selection, pure for tests: only completed, successful
/// `push` runs of `rust.yml` on `main`, newest (greatest run id) first.
/// The API query already filters; re-checking here means a changed or
/// spoofed response shape cannot smuggle a PR/fork/manual run in.
fn select_alpha_runs(list: &Value) -> Vec<AlphaRun> {
    let mut runs: Vec<AlphaRun> = list["workflow_runs"]
        .as_array()
        .map(|items| {
            items
                .iter()
                .filter_map(|run| {
                    let id = run["id"].as_u64()?;
                    let sha = run["head_sha"].as_str().unwrap_or("").trim().to_string();
                    if sha.len() < 7 || !sha.bytes().all(|b| b.is_ascii_hexdigit()) {
                        return None;
                    }
                    if run["head_branch"].as_str() != Some("main")
                        || run["event"].as_str() != Some("push")
                        || run["conclusion"].as_str() != Some("success")
                        || run["status"].as_str().is_some_and(|s| s != "completed")
                        || run["path"]
                            .as_str()
                            .is_some_and(|p| !p.ends_with("rust.yml"))
                    {
                        return None;
                    }
                    Some(AlphaRun {
                        id,
                        sha,
                        created_at: run["created_at"].as_str().map(str::to_string),
                    })
                })
                .collect()
        })
        .unwrap_or_default();
    runs.sort_by_key(|run| std::cmp::Reverse(run.id));
    runs.dedup_by_key(|run| run.id);
    runs
}

/// The Windows artifact of one run, pure for tests: exact name, not
/// expired, non-empty. Digest may be absent (older API shape) — the
/// offer is still shown, but apply refuses it fail-closed.
fn alpha_artifact(list: &Value) -> Option<(u64, Option<String>)> {
    let artifact = list["artifacts"]
        .as_array()?
        .iter()
        .find(|a| a["name"].as_str() == Some(ALPHA_ARTIFACT))?;
    if artifact["expired"] == json!(true) {
        return None;
    }
    let size = artifact["size_in_bytes"].as_u64().unwrap_or(0);
    if size == 0 {
        return None;
    }
    Some((size, parse_digest(artifact["digest"].as_str())))
}

/// Cargo.toml `[package] version` at a commit, for display + the
/// health-check expectation. Fail-soft: alpha identity is run+sha.
fn parse_cargo_version(text: &str) -> Option<String> {
    let mut in_package = false;
    for line in text.lines() {
        let line = line.trim();
        if line.starts_with('[') {
            in_package = line == "[package]";
            continue;
        }
        if in_package && line.starts_with("version") {
            let version = line.split('=').nth(1)?.trim().trim_matches('"');
            if parse_semver(version).is_some() {
                return Some(version.to_string());
            }
            return None;
        }
    }
    None
}

async fn fetch_alpha(root: &Path, force: bool) -> Result<(Offer, bool), FetchError> {
    let (list, mut stale) = fetch_json(root, ACTIONS_RUNS_URL, force).await?;
    let runs = select_alpha_runs(&list);
    // Newest green run whose Windows artifact is still alive; expired
    // artifacts (GitHub keeps them ~90 days) fall back to older runs.
    let mut fallback: Option<Offer> = None;
    let newest_run = runs.first().map(|run| run.id);
    for run in runs.iter().take(5) {
        let url = format!(
            "https://api.github.com/repos/felipefsz/rustmeetingpanel/actions/runs/{}/artifacts",
            run.id
        );
        let artifacts = match fetch_json(root, &url, force).await {
            Ok((artifacts, artifacts_stale)) => {
                stale |= artifacts_stale;
                artifacts
            }
            // Rate limited with nothing cached for this run: stop
            // instead of walking the remaining runs (the backoff in
            // fetch_json already prevents new requests, but the
            // operator needs the wait, not a generic empty channel).
            Err(failure) if failure.retry_after_secs.is_some() && fallback.is_none() => {
                return Err(failure);
            }
            Err(_) => continue,
        };
        let Some((size, digest)) = alpha_artifact(&artifacts) else {
            continue;
        };
        let offer = Offer {
            source: "alpha",
            version: String::new(),
            prerelease: true,
            // nightly.link is a public proxy that turns the run+artifact
            // into a direct ZIP download without any token; the digest
            // above (from api.github.com) is verified against the ZIP.
            asset_url: format!(
                "https://nightly.link/felipefsz/rustmeetingpanel/actions/runs/{}/{ALPHA_ARTIFACT}.zip",
                run.id),
            asset_size: size,
            asset_digest: digest,
            published_at: run.created_at.clone(),
            sha: Some(run.sha.clone()),
            run_id: Some(run.id),
            zip: true,
        };
        if offer.asset_digest.is_some() {
            // An older run standing in for the newest (its artifact
            // errored/expired/has no digest) is not confirmation
            // that nothing newer exists.
            stale |= offer.run_id != newest_run;
            return Ok((with_alpha_version(offer).await, stale));
        }
        fallback.get_or_insert(offer);
    }
    match fallback {
        Some(offer) => {
            let stale = stale || offer.run_id != newest_run;
            Ok((with_alpha_version(offer).await, stale))
        }
        None => Err(FetchError::empty_stale(
            "Nenhum build Alpha disponível: nenhuma execução verde recente da main com o artefato do Windows (pode ter expirado). Use o canal Estável ou baixe manualmente no GitHub.".into(),
            None, stale)),
    }
}

async fn with_alpha_version(mut offer: Offer) -> Offer {
    if let Some(sha) = &offer.sha {
        let url = format!(
            "https://raw.githubusercontent.com/felipefsz/rustmeetingpanel/{sha}/Cargo.toml"
        );
        if let Ok(text) = client()
            .get(&url)
            .send()
            .await
            .and_then(|r| r.error_for_status())
            .map(|r| r.text())
        {
            if let Ok(text) = text.await {
                if let Some(version) = parse_cargo_version(&text) {
                    offer.version = version;
                }
            }
        }
    }
    offer
}

/// The server decides the channel from the saved preference; the client
/// never picks a tag or channel in the check/apply request.
async fn fetch_for_channel(
    root: &Path,
    channel: &str,
    current: &str,
    force: bool,
) -> Result<(Offer, bool), FetchError> {
    match channel {
        "dev" => fetch_dev(root, current, force).await,
        "alpha" => fetch_alpha(root, force).await,
        _ => fetch_latest(root, force).await,
    }
}

/// What is installed right now: the marker written after the last apply
/// (`storage/runtime/installed-build.json`), falling back to the build
/// identity stamped by Actions, then to the version suffix. A dev
/// version always means a non-stable install, marker or not.
struct Installed {
    source: &'static str,
    run_id: Option<u64>,
    sha: Option<String>,
}

/// A marker only describes THIS binary when every identity field it
/// carries agrees with the running build: version must equal the
/// compiled version, and sha/run must match the Actions stamp when
/// both sides know them. A divergent marker (manual exe swap, rollback
/// to `.old.exe`, marker written before a swap that then failed) is
/// ignored instead of misreporting the installed source/run.
fn marker_matches_binary(marker: &Value, current: &str) -> bool {
    if !marker.is_object() {
        return false;
    }
    let version = marker["version"]
        .as_str()
        .unwrap_or("")
        .trim_start_matches('v');
    if !version.is_empty() && version != current {
        return false;
    }
    if let (Some(marker_sha), Some(binary_sha)) = (marker["sha"].as_str(), build_sha()) {
        let matches = marker_sha.len() >= 7
            && (binary_sha.starts_with(marker_sha) || marker_sha.starts_with(binary_sha));
        if !matches {
            return false;
        }
    }
    if let (Some(marker_run), Some(binary_run)) = (marker["runId"].as_u64(), build_run_id()) {
        if marker_run != binary_run {
            return false;
        }
    }
    // Nothing verifiable at all (no version, sha or run): not evidence.
    !version.is_empty()
        || marker["sha"].as_str().is_some_and(|sha| sha.len() >= 7)
        || marker["runId"].as_u64().is_some()
}

fn installed_identity(root: &Path, current: &str) -> Installed {
    let marker: Value = std::fs::read_to_string(root.join("storage/runtime/installed-build.json"))
        .ok()
        .and_then(|text| serde_json::from_str(&text).ok())
        .filter(|marker| marker_matches_binary(marker, current))
        .unwrap_or(Value::Null);
    let source = if parse_semver(current).is_some_and(|v| v.dev.is_some()) {
        "dev"
    } else {
        match marker["installedSource"].as_str() {
            Some("dev") => "dev",
            Some("alpha") => "alpha",
            _ => "stable",
        }
    };
    Installed {
        source,
        run_id: marker["runId"].as_u64().or_else(build_run_id),
        sha: marker["sha"]
            .as_str()
            .map(str::to_string)
            .or_else(|| build_sha().map(str::to_string)),
    }
}

/// Written BEFORE the exe swap, and a failure aborts the apply while
/// nothing has changed yet — never a silent success with no marker.
/// If the swap/restart then fails and rolls back, the marker diverges
/// from the restored binary and `marker_matches_binary` ignores it.
fn write_installed_marker(root: &Path, offer: &Offer) -> std::io::Result<()> {
    let runtime = root.join("storage/runtime");
    std::fs::create_dir_all(&runtime)?;
    let body = json!({
        "installedSource": offer.source,
        "runId": offer.run_id,
        "sha": offer.sha,
        "version": offer.version.trim_start_matches('v'),
        "installedAt": crate::clock::now_iso_frac(),
    })
    .to_string();
    let tmp = runtime.join("installed-build.json.tmp");
    std::fs::write(&tmp, body)?;
    std::fs::rename(&tmp, runtime.join("installed-build.json"))
}

/// Handoff marker (`storage/runtime/update-handoff.json`): written by
/// a supervised apply right after the exe swap, before the old child
/// exits. The old supervisor polls it, relaunches the new exe in the
/// same mode (native window or headless) and exits by itself — the
/// operator never closes/reopens by hand, and exiting releases the
/// Windows image lock on `.old.exe` so cleanup can remove it.
/// Freshness-bounded and deleted on consume/startup, so a stale
/// marker can never relaunch anything on a later crash.
pub(crate) struct Handoff {
    pub version: String,
    pub native: bool,
}

fn handoff_path(root: &Path) -> PathBuf {
    root.join("storage/runtime/update-handoff.json")
}

fn write_handoff_marker(root: &Path, offer: &Offer, native: bool) -> std::io::Result<()> {
    let runtime = root.join("storage/runtime");
    std::fs::create_dir_all(&runtime)?;
    let body = json!({
        "version": offer.version.trim_start_matches('v'),
        "mode": if native { "native" } else { "supervisor" },
        "atEpoch": now_epoch(),
    })
    .to_string();
    let tmp = runtime.join("update-handoff.json.tmp");
    std::fs::write(&tmp, body)?;
    std::fs::rename(&tmp, handoff_path(root))
}

/// Pure marker validation: known mode and written within the last
/// 10 minutes (a small future skew from a moved clock still counts).
fn handoff_from_value(value: &Value, now: u64) -> Option<Handoff> {
    let native = match value["mode"].as_str() {
        Some("native") => true,
        Some("supervisor") => false,
        _ => return None,
    };
    let at = value["atEpoch"].as_u64()?;
    if at > now + 60 || now.saturating_sub(at) > 600 {
        return None;
    }
    Some(Handoff {
        version: value["version"]
            .as_str()
            .unwrap_or("")
            .trim_start_matches('v')
            .to_string(),
        native,
    })
}

pub(crate) fn read_handoff_marker(root: &Path) -> Option<Handoff> {
    let value: Value = std::fs::read_to_string(handoff_path(root))
        .ok()
        .and_then(|text| serde_json::from_str(&text).ok())?;
    handoff_from_value(&value, now_epoch())
}

pub(crate) fn clear_handoff_marker(root: &Path) {
    let _ = std::fs::remove_file(handoff_path(root));
}

/// Rollback restored the old exe: the installed marker now describes
/// a build that is not on disk, so drop it (otherwise the supervisor
/// would keep trying to hand off to a version that is not there).
pub(crate) fn clear_installed_marker(root: &Path) {
    let _ = std::fs::remove_file(root.join("storage/runtime/installed-build.json"));
}

fn load_installed_marker(root: &Path) -> Value {
    std::fs::read_to_string(root.join("storage/runtime/installed-build.json"))
        .ok()
        .and_then(|text| serde_json::from_str(&text).ok())
        .filter(Value::is_object)
        .unwrap_or(Value::Null)
}

/// Is the server answering health the build our last apply installed
/// (orphan `--server` from an unsupervised apply, adopted by the
/// supervisor)? Version must agree when the marker carries one, and
/// sha/run must not contradict; a sha or run match alone also proves
/// it (alpha keeps the same version across builds). A foreign
/// Meeting Panel on the port matches none of this and is never
/// shut down or adopted.
fn installed_matches_health(
    marker: &Value,
    health_version: &str,
    health_sha: Option<&str>,
    health_run: Option<u64>,
) -> bool {
    if !marker.is_object() {
        return false;
    }
    let marker_sha = marker["sha"].as_str();
    let marker_run = marker["runId"].as_u64();
    if sha_differs(marker_sha, health_sha) {
        return false;
    }
    if let (Some(marker_run), Some(health_run)) = (marker_run, health_run) {
        if marker_run != health_run {
            return false;
        }
    }
    if sha_matches(marker_sha, health_sha) || (marker_run.is_some() && marker_run == health_run) {
        return true;
    }
    let version = marker["version"]
        .as_str()
        .unwrap_or("")
        .trim_start_matches('v');
    !version.is_empty() && version == health_version
}

pub(crate) fn installed_build_matches_health(
    root: &Path,
    health_version: &str,
    health_sha: Option<&str>,
    health_run: Option<u64>,
) -> bool {
    installed_matches_health(
        &load_installed_marker(root),
        health_version,
        health_sha,
        health_run,
    )
}

/// The exe on disk is a different build than this supervisor process
/// (apply swapped it): label for the handoff status, or `None` when
/// the marker agrees with this build / says nothing verifiable.
fn marker_differs_from_build(
    marker: &Value,
    own_version: &str,
    own_sha: Option<&str>,
    own_run: Option<u64>,
) -> Option<String> {
    if !marker.is_object() {
        return None;
    }
    let version = marker["version"]
        .as_str()
        .unwrap_or("")
        .trim_start_matches('v');
    let differs = (!version.is_empty() && version != own_version)
        || sha_differs(marker["sha"].as_str(), own_sha)
        || matches!(
            (marker["runId"].as_u64(), own_run),
            (Some(marker_run), Some(own_run)) if marker_run != own_run
        );
    differs.then(|| {
        if version.is_empty() {
            own_version.to_string()
        } else {
            version.to_string()
        }
    })
}

/// Health build is not this process's build (version, sha or run).
pub(crate) fn build_differs_from_own(
    version: &str,
    sha: Option<&str>,
    run_id: Option<u64>,
) -> bool {
    version != env!("CARGO_PKG_VERSION")
        || sha_differs(sha, build_sha())
        || matches!(
            (run_id, build_run_id()),
            (Some(run), Some(own)) if run != own
        )
}

pub(crate) fn exe_build_differs(root: &Path) -> Option<String> {
    marker_differs_from_build(
        &load_installed_marker(root),
        env!("CARGO_PKG_VERSION"),
        build_sha(),
        build_run_id(),
    )
}

/// Alpha identity is run+sha, never the SemVer: the version stays
/// 2.7.0 across many main builds, so equal versions say nothing.
/// Offered when the newest green run is newer than the installed
/// one, when the installed run is unknown, or when the run matches
/// but the commit differs (rebuilt/re-run) — never a downgrade to
/// an older run, even if its sha differs (that is a stale answer).
fn sha_matches(a: Option<&str>, b: Option<&str>) -> bool {
    match (a, b) {
        (Some(a), Some(b)) if a.len() >= 7 && b.len() >= 7 => {
            let (a, b) = (a.to_ascii_lowercase(), b.to_ascii_lowercase());
            a.starts_with(&b) || b.starts_with(&a)
        }
        _ => false,
    }
}

fn sha_differs(a: Option<&str>, b: Option<&str>) -> bool {
    a.is_some_and(|a| a.len() >= 7) && b.is_some_and(|b| b.len() >= 7) && !sha_matches(a, b)
}

fn alpha_offered(
    run_id: Option<u64>,
    installed_run: Option<u64>,
    offer_sha: Option<&str>,
    installed_sha: Option<&str>,
) -> bool {
    match (run_id, installed_run) {
        (Some(run), Some(installed)) if run > installed => true,
        (Some(run), Some(installed)) if run == installed => sha_differs(offer_sha, installed_sha),
        (Some(_), None) => !sha_matches(offer_sha, installed_sha),
        _ => false,
    }
}

/// Offered = newer in the chosen channel, a newer alpha run, or the
/// way back: on the stable channel, a non-stable install (Teste or
/// Alpha) is offered the latest stable even when it is the same or a
/// lower number (returning is always possible; the pre-dev backup
/// already exists from the first non-stable apply).
fn update_offered(offer: &Offer, current: &str, channel: &str, installed: &Installed) -> bool {
    match channel {
        "alpha" => alpha_offered(
            offer.run_id,
            installed.run_id,
            offer.sha.as_deref(),
            installed.sha.as_deref(),
        ),
        "dev" => is_newer(&offer.version, current),
        _ => {
            is_newer(&offer.version, current)
                || (installed.source != "stable"
                    && parse_semver(&offer.version).is_some_and(|v| v.dev.is_none()))
        }
    }
}

/// Backup before the first non-stable apply coming from a stable
/// install (Teste or Alpha); later non-stable applies never overwrite
/// it (enforced in `backup::write_pre_dev_backup`).
fn needs_pre_dev_backup(channel: &str, installed_source: &str) -> bool {
    channel != "stable" && installed_source == "stable"
}

/// Saved preference migration: "dev" stays Teste, "alpha" is Alpha,
/// "stable" and anything unknown fall back to Estável.
pub(crate) fn channel_of(state: &Value) -> &'static str {
    match state["settings"]["updateChannel"].as_str() {
        Some("dev") => "dev",
        Some("alpha") => "alpha",
        _ => "stable",
    }
}

fn error(status: StatusCode, message: String) -> axum::response::Response {
    (
        status,
        Json(json!({ "ok": false, "error": message, "errorCode": crate::error_code(&message) })),
    )
        .into_response()
}

/// Check failure as JSON: rate limits carry a stable code + wait so
/// the panel can localize instead of showing the raw server text.
fn fetch_error_response(failure: &FetchError) -> axum::response::Response {
    let mut body = json!({
        "ok": false,
        "error": failure.message,
        "errorCode": if failure.retry_after_secs.is_some() {
            "githubRateLimited"
        } else {
            crate::error_code(&failure.message)
        },
    });
    if let Some(wait) = failure.retry_after_secs {
        body["retryAfterSeconds"] = json!(wait);
    }
    (StatusCode::BAD_GATEWAY, Json(body)).into_response()
}

pub async fn check(
    State(app): State<Arc<crate::AppState>>,
    headers: HeaderMap,
    axum::extract::Query(params): axum::extract::Query<std::collections::HashMap<String, String>>,
) -> axum::response::Response {
    // The operator pressing "Verificar atualização" passes force=1:
    // answer from GitHub now (ETag revalidation), not from the TTL
    // cache — a cached run list from before the newest green run
    // finished otherwise reports "already on the latest Alpha".
    // Force needs same-site proof (a cross-site <img> must not burn
    // the GitHub quota) and is debounced: repeated presses inside
    // 30s reuse the just-revalidated cache.
    static LAST_FORCE: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let force =
        params.get("force").is_some_and(|v| v == "1" || v == "true") && csrf_ok(&headers) && {
            let now = now_epoch();
            let last = LAST_FORCE.load(Ordering::SeqCst);
            now.saturating_sub(last) >= 30
                && LAST_FORCE
                    .compare_exchange(last, now, Ordering::SeqCst, Ordering::SeqCst)
                    .is_ok()
        };
    let current = env!("CARGO_PKG_VERSION");
    let snapshot = app.store.snapshot().await;
    let channel = channel_of(&snapshot);
    let installed = installed_identity(&app.root, current);
    let base = json!({
        "ok": true,
        "channel": channel,
        "currentVersion": current,
        "installedSource": installed.source,
        "installedRunId": installed.run_id,
        "installedSha": installed.sha,
        "buildSha": build_sha(),
        "buildRunId": build_run_id(),
    });
    match fetch_for_channel(&app.root, channel, current, force).await {
        Ok((offer, stale)) => {
            let available = update_offered(&offer, current, channel, &installed);
            let mut body = base;
            body["prerelease"] = json!(offer.prerelease);
            body["source"] = json!(offer.source);
            body["latestVersion"] = if offer.version.is_empty() {
                Value::Null
            } else {
                json!(offer.version.trim_start_matches('v'))
            };
            body["updateAvailable"] = json!(available);
            body["returnToStable"] = json!(
                available
                    && channel == "stable"
                    && installed.source != "stable"
                    && !is_newer(&offer.version, current)
            );
            body["assetSize"] = json!(offer.asset_size);
            body["publishedAt"] = json!(offer.published_at);
            body["sha"] = json!(offer.sha);
            body["runId"] = json!(offer.run_id);
            body["digestAvailable"] = json!(offer.asset_digest.is_some());
            body["staleCache"] = json!(stale);
            body["empty"] = json!(false);
            Json(body).into_response()
        }
        Err(failure) if failure.empty => {
            let mut body = base;
            body["updateAvailable"] = json!(false);
            body["empty"] = json!(true);
            body["message"] = json!(failure.message);
            body["stableVersion"] = json!(failure.stable_version);
            body["staleCache"] = json!(failure.stale);
            Json(body).into_response()
        }
        Err(failure) => fetch_error_response(&failure),
    }
}

/// One apply at a time: a second click (or a second tab) gets 409 instead
/// of racing the same staged/backup files.
static APPLYING: AtomicBool = AtomicBool::new(false);

struct ApplyLock;
impl Drop for ApplyLock {
    fn drop(&mut self) {
        APPLYING.store(false, Ordering::SeqCst);
    }
}

/// Real apply progress for the native window (and any status reader):
/// phase + bytes actually written vs the asset size the GitHub API
/// published. `percent` is null while the total is unknown — the UI
/// shows an honest indeterminate bar then, never a fake percentage.
/// Phases: idle | checking | downloading | verifying | installing |
/// done | failed. A retry restarts `written` from 0 (the partial file
/// is deleted), so the bar honestly goes back instead of freezing.
#[derive(Clone, Copy)]
struct UpdateProgress {
    phase: &'static str,
    written: u64,
    total: u64,
}

static UPDATE_PROGRESS: Mutex<UpdateProgress> = Mutex::new(UpdateProgress {
    phase: "idle",
    written: 0,
    total: 0,
});

fn set_update_progress(phase: &'static str, written: u64, total: u64) {
    if let Ok(mut progress) = UPDATE_PROGRESS.lock() {
        *progress = UpdateProgress {
            phase,
            written,
            total,
        };
    }
}

fn update_progress_percent(progress: &UpdateProgress) -> Option<u64> {
    match progress.phase {
        "done" => Some(100),
        "downloading" if progress.total > 0 => {
            Some((progress.written.saturating_mul(100) / progress.total).min(100))
        }
        _ => None,
    }
}

pub fn update_progress_json() -> Value {
    let progress = UPDATE_PROGRESS
        .lock()
        .map(|guard| *guard)
        .unwrap_or(UpdateProgress {
            phase: "idle",
            written: 0,
            total: 0,
        });
    json!({
        "phase": progress.phase,
        "percent": update_progress_percent(&progress),
        "writtenBytes": progress.written,
        "totalBytes": progress.total,
    })
}

pub async fn apply(
    State(state): State<Arc<crate::AppState>>,
    headers: HeaderMap,
) -> axum::response::Response {
    if !csrf_ok(&headers) {
        return csrf_rejected();
    }
    if APPLYING.swap(true, Ordering::SeqCst) {
        return error(
            StatusCode::CONFLICT,
            "Uma atualização já está em andamento.".into(),
        );
    }
    let _lock = ApplyLock;
    set_update_progress("checking", 0, 0);
    match apply_inner(&state).await {
        Ok(version) => {
            set_update_progress("done", 0, 0);
            Json(json!({ "ok": true, "version": version, "restarting": true })).into_response()
        }
        Err(message) => {
            set_update_progress("failed", 0, 0);
            error(StatusCode::BAD_GATEWAY, message)
        }
    }
}

/// Unique, freshly created temp dir for the health check: a predictable
/// name in the shared temp folder could be pre-planted (symlink/junction)
/// by another local user, and remove_dir_all + create_dir_all would
/// follow it. create_dir fails closed on a planted/colliding name; a
/// collision just retries under a new unique name (never reuses or
/// deletes the existing entry), and any other error aborts the update.
fn create_update_check_dir() -> std::io::Result<PathBuf> {
    create_unique_dir(&std::env::temp_dir(), |attempt| {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        format!(
            "meetingpanel-update-check-{}-{nanos}-{attempt}",
            std::process::id()
        )
    })
}

fn create_unique_dir(
    parent: &Path,
    mut name: impl FnMut(u32) -> String,
) -> std::io::Result<PathBuf> {
    let mut last = None;
    for attempt in 0..8 {
        let dir = parent.join(name(attempt));
        match std::fs::create_dir(&dir) {
            Ok(()) => return Ok(dir),
            Err(e) if e.kind() == std::io::ErrorKind::AlreadyExists => last = Some(e),
            Err(e) => return Err(e),
        }
    }
    Err(last.expect("collision recorded"))
}

/// Health body acceptance, pure for tests: our app, the expected
/// version when known (alpha may not know it — then any parseable
/// version), and the expected build sha when the binary reports one
/// (alpha builds from before build identity existed report none).
fn health_accepted(body: &Value, offer: &Offer) -> bool {
    if body["appId"].as_str() != Some("meetingpanel") {
        return false;
    }
    let version = body["releaseVersion"].as_str().unwrap_or("");
    let version_ok = if offer.version.is_empty() {
        parse_semver(version).is_some()
    } else {
        version == offer.version.trim_start_matches('v')
    };
    if !version_ok {
        return false;
    }
    match (&offer.sha, body["buildSha"].as_str()) {
        (Some(expected), Some(reported)) => {
            expected.starts_with(reported) || reported.starts_with(expected.as_str())
        }
        _ => true,
    }
}

/// Run the staged binary on a throwaway port/root and require its health
/// endpoint to answer as the expected build before it replaces the
/// running exe. A broken download never reaches the swap.
async fn health_check_staged(staged: &Path, offer: &Offer) -> Result<(), String> {
    let port = std::net::TcpListener::bind(("127.0.0.1", 0))
        .and_then(|listener| listener.local_addr())
        .map(|addr| addr.port())
        .map_err(|e| format!("Sem porta livre para testar a atualização: {e}"))?;
    let root = create_update_check_dir()
        .map_err(|e| format!("Sem pasta temporária para testar a atualização: {e}"))?;
    // Windows App Control (os error 4551) sometimes blocks a brand-new
    // exe on the first launch and lets it through seconds later, so
    // retry the spawn a few times before giving up.
    let mut child = None;
    let mut last_error = None;
    for attempt in 0..4 {
        match std::process::Command::new(staged)
            .env_remove(crate::supervisor::ENV_SUPERVISED)
            .env_remove(crate::supervisor::ENV_SECRET)
            .stdin(std::process::Stdio::null())
            .env("MEETINGPANEL_NO_BROWSER", "1")
            .env("MEETINGPANEL_NO_TRAY", "1")
            .env("MEETINGPANEL_PORT", port.to_string())
            .env("MEETINGPANEL_ROOT", &root)
            .stdout(std::process::Stdio::null())
            .stderr(std::process::Stdio::null())
            .spawn()
        {
            Ok(spawned) => {
                child = Some(spawned);
                break;
            }
            Err(error) => {
                let blocked = error.raw_os_error() == Some(4551);
                last_error = Some(error);
                if !blocked || attempt == 3 {
                    break;
                }
                tokio::time::sleep(std::time::Duration::from_secs(3)).await;
            }
        }
    }
    let mut child = match child {
        Some(child) => child,
        None => {
            let _ = std::fs::remove_dir_all(&root);
            let error = last_error.expect("spawn error recorded");
            return Err(if error.raw_os_error() == Some(4551) {
                "O Windows bloqueou a nova versão no teste (Controle de Aplicativo). Tente atualizar de novo em alguns segundos; nada foi alterado.".into()
            } else {
                format!("A nova versão não abriu no teste: {error}")
            });
        }
    };
    let probe = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(2))
        .build()
        .unwrap_or_default();
    let url = format!("http://127.0.0.1:{port}/api/health");
    let mut healthy = false;
    for _ in 0..50 {
        if let Ok(Some(_)) = child.try_wait() {
            break; // exited on its own: broken binary
        }
        if let Ok(value) = probe
            .get(&url)
            .send()
            .await
            .and_then(|r| r.error_for_status())
        {
            if let Ok(body) = value
                .text()
                .await
                .ok()
                .and_then(|t| serde_json::from_str::<Value>(&t).ok())
                .ok_or(())
            {
                healthy = health_accepted(&body, offer);
                if healthy {
                    break;
                }
            }
        }
        tokio::time::sleep(std::time::Duration::from_millis(200)).await;
    }
    let _ = child.kill();
    let _ = child.wait();
    let _ = std::fs::remove_dir_all(&root);
    if healthy {
        Ok(())
    } else {
        Err("A nova versão não passou no teste de abertura; nada foi alterado.".into())
    }
}

/// Stale siblings left by a previous update: `.old.exe` (rollback copy)
/// and `.new.exe` (staged download). Empty when the running binary is
/// itself one of those (health-check staged run, or the operator opened
/// the old copy by hand) — never delete the running image or its pair.
fn stale_update_files(exe: &Path) -> Vec<PathBuf> {
    let stem = exe.file_stem().and_then(|s| s.to_str()).unwrap_or("");
    if stem.ends_with(".old") || stem.ends_with(".new") {
        return Vec::new();
    }
    ["old.exe", "new.exe", "new.zip"]
        .iter()
        .map(|ext| exe.with_extension(ext))
        .filter(|path| path != exe)
        .collect()
}

/// Remove stale update files; true when none remain. A file still locked
/// by the exiting old process (Windows locks the running image, and the
/// old process is still alive for a moment after the restart) reports
/// false so the caller retries instead of giving up.
fn remove_stale_update_files(exe: &Path) -> bool {
    stale_update_files(exe)
        .iter()
        .all(|path| !path.exists() || std::fs::remove_file(path).is_ok())
}

/// Called once the (possibly just-updated) server is bound and serving:
/// the new version proved itself, so the rollback copy has done its job
/// and should not linger in the folder forever. Retries in the
/// background while the old process finishes exiting; if it never frees
/// up, the next boot tries again.
pub(crate) fn cleanup_after_update() {
    // Windows-only: on Linux `meetingpanel.old.exe` would be a same-named
    // file the operator kept in the portable folder, not our rollback.
    if !cfg!(windows) {
        return;
    }
    let Ok(exe) = std::env::current_exe() else {
        return;
    };
    // Only a recent update's rollback: a months-old .old.exe the operator
    // kept on purpose stays. The restart marker also counts as recent.
    let recent = std::env::var_os("MEETINGPANEL_RESTART").is_some()
        || stale_update_files(&exe).iter().any(|path| {
            std::fs::metadata(path)
                .and_then(|m| m.modified())
                .ok()
                .and_then(|t| t.elapsed().ok())
                .is_some_and(|age| age.as_secs() < 7 * 24 * 3600)
        });
    if !recent {
        return;
    }
    if stale_update_files(&exe).iter().all(|path| !path.exists()) {
        return;
    }
    std::thread::spawn(move || {
        // The old supervisor/child image is `.old.exe` itself and
        // Windows locks it until those processes finish exiting
        // (handoff relaunch included): keep retrying for minutes,
        // not seconds, or the rollback copy lingers in the folder.
        for _ in 0..150 {
            if remove_stale_update_files(&exe) {
                return;
            }
            std::thread::sleep(std::time::Duration::from_secs(2));
        }
    });
}

/// Undo the swap: drop the new exe and put `.old.exe` back under the
/// real name. Do NOT relaunch: this process IS the old binary (renamed
/// during the swap) and is still serving — spawning another copy only
/// created a duplicate that died on the busy port.
/// Supervisor-side rollback after a failed handoff relaunch:
/// `.old.exe` back under the real name (see `rollback`).
pub(crate) fn rollback_exe(exe: &Path) -> bool {
    rollback(exe, &exe.with_extension("old.exe"))
}

fn rollback(exe: &Path, backup: &Path) -> bool {
    // Antivirus may hold the just-spawned exe for a moment; retry
    // briefly and report honestly instead of claiming success.
    for attempt in 0..20 {
        if attempt > 0 {
            std::thread::sleep(std::time::Duration::from_millis(300));
        }
        let _ = std::fs::remove_file(exe);
        if std::fs::rename(backup, exe).is_ok() {
            return true;
        }
    }
    false
}

/// Args do relançamento pós-update: `--server` explícito. Sem flag o
/// exe novo nasce supervisor nativo (padrão Windows), bate no lock do
/// supervisor antigo, sai com código 0 e o apply fazia rollback
/// ("erro 0", bloco 23). ServerOnly assume porta/instância com retry
/// enquanto o antigo sai; supervisor antigo declara handoff.
fn relaunch_args() -> [&'static str; 1] {
    [crate::supervisor::FLAG_SERVER]
}
fn spawn_panel(exe: &Path, state: &crate::AppState) -> std::io::Result<std::process::Child> {
    std::process::Command::new(exe)
        .args(relaunch_args())
        .env_remove(crate::supervisor::ENV_SUPERVISED)
        .env_remove(crate::supervisor::ENV_SECRET)
        .env_remove(crate::supervisor::ENV_HANDOFF_FROM)
        .env_remove(crate::instance::ENV_NATIVE_WINDOW)
        .env_remove("MEETINGPANEL_NO_TRAY")
        .stdin(std::process::Stdio::null())
        .env("MEETINGPANEL_NO_BROWSER", "1")
        .env("MEETINGPANEL_RESTART", "1")
        .env("MEETINGPANEL_PORT", state.port.to_string())
        .env("MEETINGPANEL_ROOT", &state.root)
        .spawn()
}

/// Digest gate, pure for tests: the downloaded bytes must hash to the
/// digest the GitHub API published. No digest or a mismatch refuses.
fn verify_digest(bytes_sha256_hex: &str, expected: Option<&str>) -> Result<(), String> {
    match expected {
        None => {
            Err("O GitHub não publicou o resumo SHA-256 desta versão; atualização recusada.".into())
        }
        Some(expected) if expected == bytes_sha256_hex => Ok(()),
        Some(_) => Err("O arquivo baixado não confere com o SHA-256 publicado; recusado.".into()),
    }
}

/// Extract only `meetingpanel.exe` from the alpha artifact ZIP. The
/// entry name is never used as a path (zip-slip impossible: output is
/// the fixed staged path), other entries are ignored, a second exe
/// entry is ambiguous and refused, and the uncompressed size is capped
/// while streaming so a zip bomb cannot fill the disk.
fn extract_alpha_exe(zip_path: &Path, staged: &Path) -> Result<u64, String> {
    let file = std::fs::File::open(zip_path)
        .map_err(|e| format!("Não consegui abrir o pacote Alpha baixado: {e}"))?;
    let mut archive = zip::ZipArchive::new(file)
        .map_err(|_| "O pacote Alpha baixado não é um ZIP válido; recusado.".to_string())?;
    let mut found: Option<usize> = None;
    for index in 0..archive.len() {
        let entry = archive
            .by_index(index)
            .map_err(|_| "O pacote Alpha baixado está corrompido; recusado.".to_string())?;
        let raw_name = entry
            .name()
            .map_err(|_| "O pacote Alpha baixado está corrompido; recusado.".to_string())?;
        if raw_name.trim_start_matches("./") == ASSET_NAME {
            if found.is_some() {
                return Err("O pacote Alpha tem mais de um executável; recusado.".into());
            }
            found = Some(index);
        }
    }
    let index =
        found.ok_or_else(|| format!("O pacote Alpha não contém {ASSET_NAME}; recusado."))?;
    let mut entry = archive
        .by_index(index)
        .map_err(|_| "O pacote Alpha baixado está corrompido; recusado.".to_string())?;
    if entry.size() > MAX_EXE_BYTES {
        return Err("Arquivo de atualização grande demais; recusado.".into());
    }
    let mut out = std::fs::File::create(staged)
        .map_err(|e| format!("Sem permissão para gravar ao lado do exe: {e}"))?;
    use std::io::Read;
    let mut limited = (&mut entry).take(MAX_EXE_BYTES + 1);
    let written = std::io::copy(&mut limited, &mut out)
        .map_err(|e| format!("Falha ao extrair a atualização Alpha: {e}"))?;
    drop(out);
    if written > MAX_EXE_BYTES {
        let _ = std::fs::remove_file(staged);
        return Err("Arquivo de atualização grande demais; recusado.".into());
    }
    Ok(written)
}

fn exe_head_is_mz(path: &Path) -> bool {
    use std::io::Read;
    let mut head = [0u8; 2];
    std::fs::File::open(path)
        .and_then(|mut file| file.read_exact(&mut head))
        .is_ok_and(|()| &head == b"MZ")
}

/// One download attempt: fresh client (no pooled connection to a
/// proxy hop that just died), generous first-byte budget for the
/// headers and for the first body chunk, then the client's per-read
/// stall timeout. Returns bytes written + SHA-256 hex.
async fn download_update_attempt(
    url: &reqwest::Url,
    download_path: &Path,
    expected_size: u64,
) -> Result<(u64, String), DownloadFailure> {
    let first_byte = std::time::Duration::from_secs(UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECS);
    let mut response = match tokio::time::timeout(first_byte, download_client().get(url.clone()).send()).await {
        Ok(Ok(response)) => response,
        Ok(Err(e)) => return Err(classify_reqwest_error(&e)),
        Err(_) => {
            return Err(DownloadFailure::new(
                DownloadFailureKind::Timeout,
                format!(
                    "sem resposta em {UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECS}s (esperando o redirecionamento/primeiro byte)"
                ),
            ))
        }
    };
    let status = response.status();
    if !status.is_success() {
        return Err(DownloadFailure::new(
            DownloadFailureKind::Http(status.as_u16()),
            format!("HTTP {}", status.as_u16()),
        ));
    }
    if !allowed_download_host(response.url()) {
        let host = response.url().host_str().unwrap_or("?").to_string();
        return Err(DownloadFailure::new(
            DownloadFailureKind::Redirect,
            format!("redirecionado para {host}, fora da lista permitida"),
        ));
    }
    let mut file = std::fs::File::create(download_path).map_err(|e| {
        DownloadFailure::new(
            DownloadFailureKind::LocalIo,
            format!("sem permissão para gravar ao lado do exe: {e}"),
        )
    })?;
    // Real progress: published asset size wins; Content-Length is the
    // fallback when the API size is missing (0 = unknown, UI stays
    // indeterminate). Each attempt restarts from 0 bytes.
    let total = if expected_size > 0 {
        expected_size
    } else {
        response.content_length().unwrap_or(0)
    };
    set_update_progress("downloading", 0, total);
    let mut written: u64 = 0;
    let mut hasher = Sha256::new();
    let mut first_chunk = true;
    loop {
        let chunk = if first_chunk {
            match tokio::time::timeout(first_byte, response.chunk()).await {
                Ok(chunk) => chunk,
                Err(_) => {
                    return Err(DownloadFailure::new(
                        DownloadFailureKind::Timeout,
                        format!(
                            "sem o primeiro byte em {UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECS}s depois da resposta"
                        ),
                    ))
                }
            }
        } else {
            response.chunk().await
        };
        let Some(chunk) = chunk.map_err(|e| classify_reqwest_error(&e))? else {
            break;
        };
        first_chunk = false;
        written += chunk.len() as u64;
        if written > MAX_EXE_BYTES {
            return Err(DownloadFailure::new(
                DownloadFailureKind::TooLarge,
                format!("passou do teto de {} MB", MAX_EXE_BYTES / (1024 * 1024)),
            ));
        }
        hasher.update(&chunk);
        use std::io::Write;
        file.write_all(&chunk).map_err(|e| {
            DownloadFailure::new(
                DownloadFailureKind::LocalIo,
                format!("falha ao gravar: {e}"),
            )
        })?;
        set_update_progress("downloading", written, total);
    }
    drop(file);
    if written == 0 {
        return Err(DownloadFailure::new(
            DownloadFailureKind::Body,
            "resposta vazia (0 bytes)",
        ));
    }
    let digest: String = hasher
        .finalize()
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    Ok((written, digest))
}

/// Download with retry/backoff on transient failures only. Partial
/// files from failed attempts are removed before the next try (and
/// after the last), so a truncated ZIP/exe never lingers as if it
/// were the staged update.
async fn download_update_file(
    url: reqwest::Url,
    download_path: &Path,
    expected_size: u64,
) -> Result<(u64, String), String> {
    let host = url
        .host_str()
        .unwrap_or("servidor de atualização")
        .to_string();
    let mut attempt = 0;
    loop {
        attempt += 1;
        match download_update_attempt(&url, download_path, expected_size).await {
            Ok(done) => return Ok(done),
            Err(failure) => {
                let _ = std::fs::remove_file(download_path);
                if !failure.kind.retryable() || attempt >= UPDATE_DOWNLOAD_MAX_ATTEMPTS {
                    return Err(failure.message(&host, attempt));
                }
                tokio::time::sleep(update_download_backoff(attempt)).await;
            }
        }
    }
}

async fn apply_inner(state: &crate::AppState) -> Result<String, String> {
    // The release/artifact asset is the Windows exe; on Linux/AppImage
    // the swap would install a binary that cannot run here. Update by
    // downloading the new Linux binary/AppImage/.deb instead.
    if !cfg!(windows) || std::env::var_os("APPIMAGE").is_some() {
        return Err("Atualização automática é só no Windows; no Linux baixe a versão nova na página de download.".into());
    }
    let current = env!("CARGO_PKG_VERSION");
    let snapshot = state.store.snapshot().await;
    let channel = channel_of(&snapshot);
    let installed = installed_identity(&state.root, current);
    let (offer, stale) = fetch_for_channel(&state.root, channel, current, true)
        .await
        .map_err(|failure| failure.message)?;
    if !update_offered(&offer, current, channel, &installed) {
        return Err(if stale {
            "Não consegui confirmar agora no GitHub se há build mais novo (limite de consultas ou rede); a última consulta guardada não mostra atualização. Tente de novo daqui a pouco.".into()
        } else if channel == "alpha" {
            "Você já está no build Alpha mais recente da main.".into()
        } else {
            format!("Já está na versão mais recente ({current}).")
        });
    }
    // Fail closed before downloading: without the digest published by
    // the GitHub API there is no way to prove the download (for alpha,
    // served by the nightly.link proxy) is the CI-built binary.
    if offer.asset_digest.is_none() {
        return Err(verify_digest("", None).unwrap_err());
    }
    // First step onto a non-stable channel (stable -> Teste/Alpha):
    // keep a backup of settings/profiles/media metadata before anything
    // changes, never overwriting an earlier one, and fail closed if it
    // cannot be written. Non-stable -> non-stable and the way back to
    // stable keep the original backup untouched.
    // Every channel: rotating snapshot before anything changes,
    // fail closed (the pre-dev backup below is the stable-return
    // anchor; this one also covers stable -> stable).
    crate::backup::write_auto_backup(&state.root, &snapshot, "pre-update").map_err(|e| {
        format!("Não consegui guardar o backup antes da atualização; atualização recusada: {e}")
    })?;
    if needs_pre_dev_backup(channel, installed.source) {
        crate::backup::write_pre_dev_backup(&state.root, &snapshot).map_err(|e| {
            format!(
                "Não consegui guardar o backup antes da versão de teste; atualização recusada: {e}"
            )
        })?;
    }
    let url = reqwest::Url::parse(&offer.asset_url)
        .map_err(|_| "Endereço de download inválido.".to_string())?;
    if !allowed_download_host(&url) {
        return Err("Endereço de download fora do GitHub; atualização recusada.".into());
    }
    let exe = std::env::current_exe().map_err(|e| format!("Não achei o executável atual: {e}"))?;
    // Keep a real .exe suffix so the staged file can be executed for the
    // health check on Windows. Alpha downloads land in `.new.zip` first.
    let staged: PathBuf = exe.with_extension("new.exe");
    let download_path: PathBuf = if offer.zip {
        exe.with_extension("new.zip")
    } else {
        staged.clone()
    };
    let backup: PathBuf = exe.with_extension("old.exe");

    // Download streamed to disk, capped, host re-checked after
    // redirects, SHA-256 computed while streaming; transient hops
    // (nightly.link failing before any HTTP answer) retry with
    // backoff inside `download_update_file`.
    set_update_progress("downloading", 0, offer.asset_size);
    let (written, digest) = download_update_file(url, &download_path, offer.asset_size).await?;
    set_update_progress("verifying", written, offer.asset_size);
    if let Err(message) = verify_digest(&digest, offer.asset_digest.as_deref()) {
        let _ = std::fs::remove_file(&download_path);
        return Err(message);
    }
    if offer.asset_size > 0 && written != offer.asset_size {
        let _ = std::fs::remove_file(&download_path);
        return Err("Download incompleto; atualização recusada.".into());
    }
    // Alpha: the verified ZIP yields only meetingpanel.exe. Releases
    // download the exe directly.
    let exe_bytes = if offer.zip {
        let extracted = extract_alpha_exe(&download_path, &staged);
        let _ = std::fs::remove_file(&download_path);
        match extracted {
            Ok(bytes) => bytes,
            Err(message) => {
                let _ = std::fs::remove_file(&staged);
                return Err(message);
            }
        }
    } else {
        written
    };
    if exe_bytes < 1024 * 1024 || !exe_head_is_mz(&staged) {
        let _ = std::fs::remove_file(&staged);
        return Err("Arquivo baixado não parece um executável válido.".into());
    }
    // Health check + swap: no byte progress exists here, the UI bar
    // goes indeterminate with this phase's text.
    set_update_progress("installing", written, offer.asset_size);
    if let Err(message) = health_check_staged(&staged, &offer).await {
        let _ = std::fs::remove_file(&staged);
        return Err(message);
    }

    // Marker first, fail closed: without it the next check cannot tell
    // an Alpha/Teste install from stable (return-to-stable, alpha run
    // comparison), so a write failure aborts before the swap.
    write_installed_marker(&state.root, &offer).map_err(|e| {
        let _ = std::fs::remove_file(&staged);
        format!("Não consegui registrar a nova versão antes de instalar; atualização recusada: {e}")
    })?;
    // Swap: running exe can be renamed on Windows; keep `.old.exe` for rollback.
    let _ = std::fs::remove_file(&backup);
    if let Err(e) = std::fs::rename(&exe, &backup) {
        // Marcador já gravado descreve build que não entrou: sem
        // limpar, o supervisor relançaria o exe antigo a cada
        // abertura (exe_build_differs) para sempre.
        clear_installed_marker(&state.root);
        return Err(format!("Não consegui reservar o exe atual: {e}"));
    }
    if let Err(e) = std::fs::rename(&staged, &exe) {
        let _ = std::fs::rename(&backup, &exe);
        clear_installed_marker(&state.root);
        return Err(format!("Não consegui instalar a atualização: {e}"));
    }
    // Flush state BEFORE spawning the new binary: it reads
    // state.json on boot, and this process exits right after, so a
    // debounced persist still queued here would be lost (or, if
    // flushed after the spawn, could overwrite the new process).
    state.store.flush().await;
    // Supervised (native window / headless supervisor): do NOT spawn
    // an orphan `--server` — that left the old supervisor holding
    // `.old.exe` locked, actions paused and the operator told to
    // close/reopen by hand. Write the handoff marker and exit; the
    // supervisor relaunches the new exe in the same mode and exits
    // itself. If the marker cannot be written, fall through to the
    // orphan spawn below (the supervisor then adopts it via the
    // installed-build marker), so the update still completes alone.
    let supervised =
        std::env::var(crate::supervisor::ENV_SUPERVISED).is_ok_and(|value| value == "1");
    if supervised
        && write_handoff_marker(&state.root, &offer, crate::instance::native_window()).is_ok()
    {
        return finish_apply(state, &offer, channel, &installed);
    }
    // Restart the new binary without reopening a browser tab; this process
    // exits right after so the port frees for the new one. If the new
    // process dies immediately, roll back to `.old.exe` and relaunch it.
    let mut child = match spawn_panel(&exe, state) {
        Ok(child) => child,
        Err(e) => {
            let back = rollback(&exe, &backup);
            if back {
                clear_installed_marker(&state.root);
            }
            return Err(if back {
                format!("Não consegui reiniciar a nova versão; voltei à anterior: {e}")
            } else {
                format!("Não consegui reiniciar a nova versão nem restaurar a anterior automaticamente ({e}); feche o programa e renomeie meetingpanel.old.exe para meetingpanel.exe.")
            });
        }
    };
    tokio::time::sleep(std::time::Duration::from_millis(800)).await;
    if let Ok(Some(status)) = child.try_wait() {
        let back = rollback(&exe, &backup);
        if back {
            clear_installed_marker(&state.root);
        }
        return Err(if back {
            format!("A nova versão fechou ao abrir ({status}); voltei à anterior.")
        } else {
            format!("A nova versão fechou ao abrir ({status}) e não consegui restaurar a anterior automaticamente; feche o programa e renomeie meetingpanel.old.exe para meetingpanel.exe.")
        });
    }
    finish_apply(state, &offer, channel, &installed)
}

/// Shared tail of a successful apply (supervised handoff or orphan
/// spawn): rotate the pre-dev backup on return to stable and exit
/// this (old) process so the port/supervisor handoff can proceed.
fn finish_apply(
    state: &crate::AppState,
    offer: &Offer,
    channel: &str,
    installed: &Installed,
) -> Result<String, String> {
    // The new build proved it starts (marker already written pre-swap).
    // Returning to stable completes the round trip: rotate the pre-dev
    // backup away so the next Teste/Alpha trip snapshots fresh state
    // instead of trusting a backup from a previous cycle. A rotation
    // failure is reported in the result, never silent.
    let mut note = String::new();
    if channel == "stable" && installed.source != "stable" {
        if let Err(e) = crate::backup::rotate_pre_dev_backup(&state.root) {
            note = format!(" (aviso: não consegui arquivar o backup pré-teste: {e})");
        }
    }
    tokio::spawn(async {
        tokio::time::sleep(std::time::Duration::from_millis(200)).await;
        std::process::exit(0);
    });
    Ok(if offer.version.is_empty() {
        match offer.run_id {
            Some(run) => format!("alpha (run {run}){note}"),
            None => format!("alpha{note}"),
        }
    } else {
        format!("{}{note}", offer.version.trim_start_matches('v'))
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn update_progress_percent_is_real_or_null() {
        let downloading = |written, total| UpdateProgress {
            phase: "downloading",
            written,
            total,
        };
        assert_eq!(update_progress_percent(&downloading(0, 200)), Some(0));
        assert_eq!(update_progress_percent(&downloading(50, 200)), Some(25));
        assert_eq!(update_progress_percent(&downloading(250, 200)), Some(100));
        // Total desconhecido e fases sem bytes: null (indeterminado),
        // nunca porcentagem inventada.
        assert_eq!(update_progress_percent(&downloading(50, 0)), None);
        for phase in ["idle", "checking", "verifying", "installing", "failed"] {
            assert_eq!(
                update_progress_percent(&UpdateProgress {
                    phase,
                    written: 50,
                    total: 200,
                }),
                None,
                "{phase}"
            );
        }
        assert_eq!(
            update_progress_percent(&UpdateProgress {
                phase: "done",
                written: 0,
                total: 0,
            }),
            Some(100)
        );
    }

    #[test]
    fn relaunch_is_server_only() {
        // Bloco 23: sem --server o exe novo virava supervisor, batia
        // no lock do antigo, saía 0 e o apply fazia rollback.
        assert_eq!(relaunch_args(), ["--server"]);
    }

    #[test]
    fn handoff_marker_freshness_and_mode() {
        let now = 1_000_000;
        let fresh = json!({"version": "v2.8.0", "mode": "native", "atEpoch": now - 30});
        let handoff = handoff_from_value(&fresh, now).unwrap();
        assert_eq!(handoff.version, "2.8.0");
        assert!(handoff.native);
        let headless = json!({"version": "", "mode": "supervisor", "atEpoch": now});
        assert!(!handoff_from_value(&headless, now).unwrap().native);
        // Stale, far-future and unknown-mode markers never relaunch.
        assert!(
            handoff_from_value(&json!({"mode": "native", "atEpoch": now - 601}), now).is_none()
        );
        assert!(
            handoff_from_value(&json!({"mode": "native", "atEpoch": now + 3600}), now).is_none()
        );
        assert!(handoff_from_value(&json!({"mode": "server", "atEpoch": now}), now).is_none());
        assert!(handoff_from_value(&json!({"mode": "native"}), now).is_none());
    }

    #[test]
    fn installed_marker_adoption_and_differs() {
        let marker = json!({"version": "2.8.0", "sha": "abcdef123456", "runId": 42});
        // Same build answering health: adoptable orphan.
        assert!(installed_matches_health(
            &marker,
            "2.8.0",
            Some("abcdef1"),
            Some(42)
        ));
        // Alpha: same version, sha/run prove it.
        assert!(installed_matches_health(
            &marker,
            "2.7.0",
            Some("abcdef123456"),
            None
        ));
        // Foreign build: version/sha/run contradict the marker.
        assert!(!installed_matches_health(
            &marker,
            "2.8.0",
            Some("9999999"),
            Some(42)
        ));
        assert!(!installed_matches_health(&marker, "2.8.0", None, Some(7)));
        assert!(!installed_matches_health(
            &json!({"version": "2.8.0"}),
            "2.9.0",
            None,
            None
        ));
        assert!(!installed_matches_health(&Value::Null, "2.8.0", None, None));
        // Exe on disk vs this supervisor build.
        assert_eq!(
            marker_differs_from_build(&marker, "2.7.0", None, None).as_deref(),
            Some("2.8.0")
        );
        assert_eq!(
            marker_differs_from_build(&marker, "2.8.0", Some("abcdef1"), Some(42)),
            None
        );
        assert_eq!(
            marker_differs_from_build(
                &json!({"version": "", "sha": "abcdef123456"}),
                "2.8.0",
                Some("9999999"),
                None
            )
            .as_deref(),
            Some("2.8.0")
        );
        assert_eq!(
            marker_differs_from_build(&Value::Null, "2.8.0", None, None),
            None
        );
    }

    #[test]
    fn version_compare() {
        assert!(is_newer("v1.2.0", "1.1.0"));
        assert!(is_newer("1.1.1", "1.1.0"));
        assert!(!is_newer("v1.1.0", "1.1.0"));
        assert!(!is_newer("v1.0.9", "1.1.0"));
        // Dev channel ordering: stable < dev of next < that stable.
        assert!(is_newer("v2.6.0-dev.1", "2.5.0"));
        assert!(is_newer("v2.6.0-dev.4", "2.6.0-dev.3"));
        // Numeric, not lexical: dev.10 passes dev.9.
        assert!(is_newer("v2.6.0-dev.10", "2.6.0-dev.9"));
        assert!(!is_newer("v2.6.0-dev.9", "2.6.0-dev.10"));
        assert!(is_newer("v2.6.0", "2.6.0-dev.9"));
        assert!(!is_newer("v2.6.0-dev.9", "2.6.0"));
        assert!(!is_newer("v2.5.0", "2.6.0-dev.1"));
        // Legacy/junk tags never parse, never offered.
        assert!(!is_newer("v1.1.0-ps1", "1.0.0"));
        assert!(!is_newer("v2.6", "2.5.0"));
        assert!(!is_newer("v2.6.0-dev.0", "2.5.0"));
        assert!(valid_release_tag("v2.6.0-dev.3"));
        assert!(valid_release_tag("v2.6.0"));
        assert!(!valid_release_tag("2.6.0"));
        assert!(!valid_release_tag("v1.1.0-ps1"));
    }

    fn offer(source: &'static str, version: &str) -> Offer {
        Offer {
            source,
            version: version.into(),
            prerelease: source != "stable",
            asset_url: String::new(),
            asset_size: 0,
            asset_digest: None,
            published_at: None,
            sha: None,
            run_id: None,
            zip: source == "alpha",
        }
    }

    fn installed(source: &'static str, run_id: Option<u64>) -> Installed {
        Installed {
            source,
            run_id,
            sha: None,
        }
    }

    #[test]
    fn dev_channel_selection() {
        let asset = json!([{"name": "meetingpanel.exe",
            "browser_download_url": "https://github.com/x/meetingpanel.exe",
            "size": 10, "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}]);
        let list = json!([
            {"tag_name": "v2.6.0-dev.2", "draft": false, "prerelease": true, "assets": asset},
            {"tag_name": "v2.7.0-dev.1", "draft": true, "prerelease": true, "assets": asset},
            {"tag_name": "v1.1.0-ps1", "draft": false, "prerelease": false, "assets": asset},
            {"tag_name": "v2.6.0", "draft": false, "prerelease": false, "assets": asset},
            {"tag_name": "v2.6.0-dev.9", "draft": false, "prerelease": true, "assets": []}
        ]);
        // Stable 2.6.0 beats dev.2; draft dev 2.7 and asset-less dev.9 out.
        let (picked, stable_version, any_dev) = select_dev_release(&list);
        let picked = picked.unwrap();
        assert_eq!(picked.version, "v2.6.0");
        assert!(!picked.prerelease);
        assert_eq!(stable_version.as_deref(), Some("2.6.0"));
        assert!(any_dev);
        // Without the stable, the greatest dev wins.
        let list = json!([
            {"tag_name": "v2.6.0-dev.2", "draft": false, "prerelease": true, "assets": asset},
            {"tag_name": "v2.5.0", "draft": false, "prerelease": false, "assets": asset}
        ]);
        let (picked, _, _) = select_dev_release(&list);
        let picked = picked.unwrap();
        assert_eq!(picked.version, "v2.6.0-dev.2");
        assert!(picked.prerelease);
        // No pre-release at all: flagged, with the stable version named
        // (the empty-channel message), never a silent "up to date".
        let list = json!([
            {"tag_name": "v2.6.0", "draft": false, "prerelease": false, "assets": asset}
        ]);
        let (picked, stable_version, any_dev) = select_dev_release(&list);
        assert!(!any_dev);
        assert_eq!(stable_version.as_deref(), Some("2.6.0"));
        assert_eq!(picked.unwrap().version, "v2.6.0");
        // Channel migration: dev stays Teste, alpha is Alpha, stable and
        // anything unknown fall back to Estável.
        assert_eq!(
            channel_of(&json!({"settings": {"updateChannel": "dev"}})),
            "dev"
        );
        assert_eq!(
            channel_of(&json!({"settings": {"updateChannel": "alpha"}})),
            "alpha"
        );
        assert_eq!(
            channel_of(&json!({"settings": {"updateChannel": "stable"}})),
            "stable"
        );
        assert_eq!(channel_of(&json!({"settings": {}})), "stable");
        assert_eq!(
            channel_of(&json!({"settings": {"updateChannel": "beta"}})),
            "stable"
        );
        // Returning to stable is always offered to a dev install.
        let stable = offer("stable", "v2.5.0");
        let dev_install = installed("dev", None);
        let stable_install = installed("stable", None);
        assert!(update_offered(
            &stable,
            "2.6.0-dev.3",
            "stable",
            &dev_install
        ));
        assert!(!update_offered(&stable, "2.6.0-dev.3", "dev", &dev_install));
        assert!(!update_offered(&stable, "2.5.0", "stable", &stable_install));
        assert!(!update_offered(&stable, "2.6.0", "stable", &stable_install));
        // Channel round-trip matrix: stable->dev offered when dev is
        // newer; dev->its own stable offered; dev channel never
        // downgrades a stable install to that version's dev build.
        let dev = offer("dev", "v2.7.0-dev.1");
        assert!(update_offered(&dev, "2.6.0", "dev", &stable_install));
        let own_stable = offer("stable", "v2.7.0");
        assert!(update_offered(
            &own_stable,
            "2.7.0-dev.4",
            "dev",
            &dev_install
        ));
        assert!(update_offered(
            &own_stable,
            "2.7.0-dev.4",
            "stable",
            &dev_install
        ));
        let own_dev = offer("dev", "v2.7.0-dev.9");
        assert!(!update_offered(&own_dev, "2.7.0", "dev", &stable_install));
    }

    #[test]
    fn installed_marker_must_match_the_running_binary() {
        // Version divergence (manual swap / rollback): ignored.
        assert!(!marker_matches_binary(
            &json!({"installedSource": "alpha", "version": "2.6.0", "sha": "abcdef0123"}),
            "2.7.0"
        ));
        // Positive case must not carry a fake sha: in CI the binary has a
        // real build sha and a made-up one correctly fails the match.
        assert!(marker_matches_binary(
            &json!({"installedSource": "alpha", "version": "v2.7.0"}),
            "2.7.0"
        ));
        if let Some(sha) = build_sha() {
            assert!(marker_matches_binary(
                &json!({"installedSource": "alpha", "version": "v2.7.0", "sha": sha}),
                "2.7.0"
            ));
            assert!(!marker_matches_binary(
                &json!({"installedSource": "alpha", "version": "v2.7.0", "sha": "0000000dead"}),
                "2.7.0"
            ));
        }
        // Nothing verifiable: not evidence of a non-stable install.
        assert!(!marker_matches_binary(
            &json!({"installedSource": "alpha"}),
            "2.7.0"
        ));
        assert!(!marker_matches_binary(&Value::Null, "2.7.0"));
        // Marker write failure is an error, never silent (parent path
        // is a file, so create_dir_all/write must fail).
        let root = std::env::temp_dir().join(format!("meetingpanel-marker-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        std::fs::create_dir_all(&root).unwrap();
        std::fs::write(root.join("storage"), "not a dir").unwrap();
        assert!(write_installed_marker(&root, &offer("alpha", "2.7.0")).is_err());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn alpha_selection_offer_and_return_to_stable() {
        let run = |id: u64, branch: &str, event: &str, conclusion: &str| {
            json!({
            "id": id, "head_branch": branch, "event": event,
            "conclusion": conclusion, "status": "completed",
            "path": ".github/workflows/rust.yml",
            "head_sha": "abcdef0123456789abcdef0123456789abcdef01",
            "created_at": "2026-12-16T20:00:00Z"})
        };
        let list = json!({"workflow_runs": [
            run(100, "main", "push", "success"),
            run(103, "main", "push", "failure"),
            run(102, "feature", "push", "success"),
            run(101, "main", "pull_request", "success"),
            run(104, "main", "workflow_dispatch", "success"),
            run(99, "main", "push", "success")
        ]});
        // Only green push runs on main, newest first.
        let runs = select_alpha_runs(&list);
        assert_eq!(runs.iter().map(|r| r.id).collect::<Vec<_>>(), vec![100, 99]);
        // Artifact: exact name, not expired, digest parsed.
        let artifacts = json!({"artifacts": [
            {"name": "meetingpanel-ubuntu-latest", "expired": false,
             "size_in_bytes": 5, "digest": "sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"},
            {"name": "meetingpanel-windows-latest", "expired": false,
             "size_in_bytes": 42, "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
        ]});
        let (size, digest) = alpha_artifact(&artifacts).unwrap();
        assert_eq!(size, 42);
        assert_eq!(digest.as_deref(), Some("a".repeat(64).as_str()));
        let expired = json!({"artifacts": [
            {"name": "meetingpanel-windows-latest", "expired": true,
             "size_in_bytes": 42, "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}
        ]});
        assert!(alpha_artifact(&expired).is_none());
        // Offer: newer run than installed, or unknown installed run;
        // never the same run, never a downgrade.
        assert!(alpha_offered(Some(101), Some(100), None, None));
        assert!(alpha_offered(Some(101), None, None, None));
        assert!(!alpha_offered(Some(100), Some(100), None, None));
        assert!(!alpha_offered(Some(99), Some(100), None, None));
        assert!(!alpha_offered(None, None, None, None));
        // Print case (2026-12-19): installed Alpha run of 18/12 and a
        // newer green run of 19/12, BOTH version 2.7.0 — SemVer equal
        // must not hide the newer build; identity is run+sha.
        assert!(alpha_offered(
            Some(50550873606),
            Some(50419671165),
            Some("5fc9fd1aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"),
            Some("d8e5133bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"),
        ));
        // Same run, different commit (rebuilt): offered. Same run and
        // sha (short vs full): not. Older run, different sha: stale
        // answer, never a downgrade.
        assert!(alpha_offered(
            Some(100),
            Some(100),
            Some("aaaaaaa1"),
            Some("bbbbbbb2")
        ));
        assert!(!alpha_offered(
            Some(100),
            Some(100),
            Some("d8e5133bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"),
            Some("d8e5133"),
        ));
        assert!(!alpha_offered(
            Some(99),
            Some(100),
            Some("aaaaaaa1"),
            Some("bbbbbbb2")
        ));
        let mut alpha = offer("alpha", "2.7.0");
        alpha.run_id = Some(101);
        assert!(update_offered(
            &alpha,
            "2.7.0",
            "alpha",
            &installed("alpha", Some(100))
        ));
        assert!(!update_offered(
            &alpha,
            "2.7.0",
            "alpha",
            &installed("alpha", Some(101))
        ));
        assert!(update_offered(
            &alpha,
            "2.6.0",
            "alpha",
            &installed("stable", None)
        ));
        // Way back: an Alpha install on the stable channel is offered
        // the latest stable even when it is lower or equal.
        let stable = offer("stable", "v2.6.0");
        assert!(update_offered(
            &stable,
            "2.7.0",
            "stable",
            &installed("alpha", Some(101))
        ));
        assert!(update_offered(
            &stable,
            "2.6.0",
            "stable",
            &installed("alpha", Some(101))
        ));
        assert!(!update_offered(
            &stable,
            "2.6.0",
            "stable",
            &installed("stable", None)
        ));
        // Backup gate: first non-stable apply from stable only.
        assert!(needs_pre_dev_backup("dev", "stable"));
        assert!(needs_pre_dev_backup("alpha", "stable"));
        assert!(!needs_pre_dev_backup("alpha", "alpha"));
        assert!(!needs_pre_dev_backup("dev", "alpha"));
        assert!(!needs_pre_dev_backup("stable", "alpha"));
        // Cargo version parse for alpha display/health.
        assert_eq!(parse_cargo_version(
            "[package]\nname = \"meetingpanel\"\nversion = \"2.7.0\"\n\n[dependencies]\nversion = \"1.0\"\n"
        ).as_deref(), Some("2.7.0"));
        assert_eq!(
            parse_cargo_version("[dependencies]\nversion = \"1.0\"\n"),
            None
        );
        // Health acceptance: sha must match when reported.
        let mut alpha = offer("alpha", "");
        alpha.sha = Some("abcdef0123456789".into());
        assert!(health_accepted(
            &json!({"appId": "meetingpanel",
            "releaseVersion": "2.7.0", "buildSha": "abcdef0123456789"}),
            &alpha
        ));
        assert!(!health_accepted(
            &json!({"appId": "meetingpanel",
            "releaseVersion": "2.7.0", "buildSha": "9999999999999999"}),
            &alpha
        ));
        assert!(health_accepted(
            &json!({"appId": "meetingpanel",
            "releaseVersion": "2.7.0"}),
            &alpha
        ));
        assert!(!health_accepted(
            &json!({"appId": "meetingpanel",
            "releaseVersion": "junk"}),
            &alpha
        ));
    }

    #[test]
    fn alpha_zip_extraction_and_digest_gate() {
        // Digest mismatch / missing digest refuse fail-closed.
        assert!(verify_digest(&"a".repeat(64), Some(&"a".repeat(64))).is_ok());
        assert!(verify_digest(&"b".repeat(64), Some(&"a".repeat(64))).is_err());
        assert!(verify_digest(&"a".repeat(64), None).is_err());
        // ZIP with the exe plus a zip-slip decoy and an extra file:
        // only meetingpanel.exe comes out, at the fixed staged path.
        let dir =
            std::env::temp_dir().join(format!("meetingpanel-alpha-zip-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let zip_path = dir.join("artifact.zip");
        {
            let file = std::fs::File::create(&zip_path).unwrap();
            let mut writer = zip::ZipWriter::new(file);
            let options = zip::write::SimpleFileOptions::default()
                .compression_method(zip::CompressionMethod::Stored);
            use std::io::Write;
            writer.start_file("../evil.exe", options).unwrap();
            writer.write_all(b"MZevil").unwrap();
            writer.start_file("meetingpanel.exe", options).unwrap();
            writer.write_all(b"MZreal-binary").unwrap();
            writer.start_file("notes.txt", options).unwrap();
            writer.write_all(b"hi").unwrap();
            writer.finish().unwrap();
        }
        let staged = dir.join("meetingpanel.new.exe");
        let written = extract_alpha_exe(&zip_path, &staged).unwrap();
        assert_eq!(written, 13);
        assert_eq!(std::fs::read(&staged).unwrap(), b"MZreal-binary");
        assert!(!dir.join("evil.exe").exists());
        // No exe inside: refused.
        let zip_path = dir.join("empty.zip");
        {
            let file = std::fs::File::create(&zip_path).unwrap();
            let mut writer = zip::ZipWriter::new(file);
            let options = zip::write::SimpleFileOptions::default()
                .compression_method(zip::CompressionMethod::Stored);
            use std::io::Write;
            writer.start_file("readme.txt", options).unwrap();
            writer.write_all(b"hi").unwrap();
            writer.finish().unwrap();
        }
        assert!(extract_alpha_exe(&zip_path, &staged).is_err());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn download_hosts() {
        let ok = reqwest::Url::parse("https://github.com/felipefsz/rustmeetingpanel/releases/download/v1.2.0/meetingpanel.exe").unwrap();
        assert!(allowed_download_host(&ok));
        let evil = reqwest::Url::parse("https://github.com.evil.example/meetingpanel.exe").unwrap();
        assert!(!allowed_download_host(&evil));
        let http = reqwest::Url::parse("http://github.com/x.exe").unwrap();
        assert!(!allowed_download_host(&http));
        // Alpha: nightly.link + its GitHub/Azure redirect targets only.
        for good in [
            "https://nightly.link/felipefsz/rustmeetingpanel/actions/runs/1/meetingpanel-windows-latest.zip",
            "https://productionresultssa0.blob.core.windows.net/x.zip?sig=1",
            "https://pipelines.actions.githubusercontent.com/x.zip",
        ] {
            assert!(allowed_download_host(&reqwest::Url::parse(good).unwrap()), "{good}");
        }
        for bad in [
            "https://nightly.link.evil.example/x.zip",
            "https://evilblob.core.windows.net.evil.example/x.zip",
            "http://nightly.link/x.zip",
        ] {
            assert!(
                !allowed_download_host(&reqwest::Url::parse(bad).unwrap()),
                "{bad}"
            );
        }
    }

    #[test]
    fn digest_parsing() {
        let hex = "a".repeat(64);
        assert_eq!(
            parse_digest(Some(&format!("sha256:{hex}"))),
            Some(hex.clone())
        );
        assert_eq!(
            parse_digest(Some(&format!("sha256:{}", "A".repeat(64)))),
            Some(hex)
        );
        assert_eq!(parse_digest(Some("sha256:xyz")), None);
        assert_eq!(parse_digest(Some(&"a".repeat(64))), None);
        assert_eq!(parse_digest(None), None);
    }

    #[test]
    fn stale_update_cleanup() {
        let dir =
            std::env::temp_dir().join(format!("meetingpanel-cleanup-test-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&dir);
        std::fs::create_dir_all(&dir).unwrap();
        let exe = dir.join("meetingpanel.exe");
        let old = dir.join("meetingpanel.old.exe");
        let staged = dir.join("meetingpanel.new.exe");
        for path in [&exe, &old, &staged] {
            std::fs::write(path, b"MZ").unwrap();
        }
        // Healthy new version: rollback + staged copies go, exe stays.
        assert!(remove_stale_update_files(&exe));
        assert!(exe.exists() && !old.exists() && !staged.exists());
        // Idempotent when nothing is stale.
        assert!(remove_stale_update_files(&exe));
        // Running the old/staged copy itself never deletes anything.
        std::fs::write(&old, b"MZ").unwrap();
        std::fs::write(&staged, b"MZ").unwrap();
        assert!(stale_update_files(&old).is_empty());
        assert!(stale_update_files(&staged).is_empty());
        assert!(remove_stale_update_files(&old));
        assert!(exe.exists() && old.exists() && staged.exists());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn update_check_dir_retries_past_collision_without_touching_it() {
        let parent = std::env::temp_dir().join(format!(
            "meetingpanel-test-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos())
                .unwrap_or(0)
        ));
        std::fs::create_dir(&parent).unwrap();
        // Pre-planted entry with the first candidate name (file, like a
        // planted symlink target would be): retry must skip it, not
        // delete or reuse it.
        std::fs::write(parent.join("taken"), b"planted").unwrap();
        let dir = create_unique_dir(&parent, |attempt| {
            if attempt == 0 {
                "taken".into()
            } else {
                format!("fresh-{attempt}")
            }
        })
        .unwrap();
        assert_eq!(dir, parent.join("fresh-1"));
        assert!(dir.is_dir());
        assert_eq!(std::fs::read(parent.join("taken")).unwrap(), b"planted");
        // Every candidate taken: fail closed after the bounded retries.
        assert!(create_unique_dir(&parent, |_| "taken".into()).is_err());
        let _ = std::fs::remove_dir_all(&parent);
    }

    #[test]
    fn rate_limit_wait_and_message() {
        // Retry-After wins; reset epoch is relative; default + clamps.
        assert_eq!(rate_limit_wait(Some("120"), Some("9999999999"), 1000), 120);
        assert_eq!(rate_limit_wait(None, Some("1600"), 1000), 600);
        assert_eq!(rate_limit_wait(None, Some("900"), 1000), 30);
        assert_eq!(rate_limit_wait(None, None, 1000), 600);
        assert_eq!(rate_limit_wait(Some("999999"), None, 1000), 3600);
        assert_eq!(rate_limit_wait(Some("junk"), None, 1000), 600);
        let message = rate_limit_message(1500);
        assert!(message.contains("25 minutos"), "{message}");
        assert!(!message.contains("403") && !message.contains("api.github.com"));
        assert!(rate_limit_message(45).contains("1 minuto"));
        let failure = FetchError::rate_limited(1500);
        assert_eq!(failure.retry_after_secs, Some(1500));
        assert!(!failure.empty);
    }

    #[test]
    fn stable_selection_from_shared_list() {
        let asset = json!([{"name": "meetingpanel.exe",
            "browser_download_url": "https://github.com/x/meetingpanel.exe",
            "size": 10, "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"}]);
        let list = json!([
            {"tag_name": "v2.7.0-dev.3", "draft": false, "prerelease": true, "assets": asset},
            {"tag_name": "v2.7.0", "draft": true, "prerelease": false, "assets": asset},
            {"tag_name": "v2.6.0", "draft": false, "prerelease": false, "assets": asset},
            {"tag_name": "v2.5.0", "draft": false, "prerelease": false, "assets": asset}
        ]);
        // Dev/draft never reach stable; newest stable wins.
        assert_eq!(select_stable_release(&list).unwrap().version, "v2.6.0");
        assert!(select_stable_release(&json!([])).is_none());
    }

    #[test]
    fn update_cache_roundtrip() {
        let root =
            std::env::temp_dir().join(format!("meetingpanel-update-cache-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        std::fs::create_dir_all(&root).unwrap();
        assert!(load_update_cache(&root)["entries"].is_object());
        let cache = json!({
            "rateLimitedUntil": 123,
            "entries": { "https://example.test/x": {
                "etag": "\"abc\"", "fetchedAt": 100, "body": {"ok": true} } }
        });
        save_update_cache(&root, &cache);
        let loaded = load_update_cache(&root);
        assert_eq!(loaded["rateLimitedUntil"], json!(123));
        assert_eq!(
            loaded["entries"]["https://example.test/x"]["body"]["ok"],
            json!(true)
        );
        // Corrupt cache is a cold cache, never a crash.
        std::fs::write(update_cache_path(&root), "not json").unwrap();
        assert!(load_update_cache(&root)["entries"].is_object());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn update_cache_prunes_alpha_entries() {
        let now = 1_000_000u64;
        let mut entries = serde_json::Map::new();
        entries.insert(
            RELEASES_LIST_URL.into(),
            json!({"fetchedAt": 1, "body": {}}),
        );
        for run in 0..12u64 {
            entries.insert(
                format!("https://api.github.com/repos/x/actions/runs/{run}/artifacts"),
                json!({"fetchedAt": now - 100 + run, "body": {}}),
            );
        }
        entries.insert(
            "https://example.test/old".into(),
            json!({"fetchedAt": 1, "body": {}}),
        );
        let mut cache = json!({ "entries": entries });
        prune_update_cache(&mut cache, now);
        let kept = cache["entries"].as_object().unwrap();
        assert!(kept.contains_key(RELEASES_LIST_URL));
        assert!(kept.contains_key("https://example.test/old"));
        let artifacts = kept.keys().filter(|u| u.ends_with("/artifacts")).count();
        assert_eq!(artifacts, 8);
        // Newest runs survive, oldest are pruned.
        assert!(kept.keys().any(|u| u.contains("/runs/11/")));
        assert!(!kept.keys().any(|u| u.contains("/runs/0/")));
    }

    #[test]
    fn only_real_rate_limit_backs_off() {
        use reqwest::header::{HeaderMap, HeaderValue};
        let mut headers = HeaderMap::new();
        assert!(!is_rate_limit(
            reqwest::StatusCode::FORBIDDEN,
            &headers,
            "Forbidden"
        ));
        assert!(is_rate_limit(
            reqwest::StatusCode::FORBIDDEN,
            &headers,
            "API rate limit exceeded"
        ));
        headers.insert("x-ratelimit-remaining", HeaderValue::from_static("0"));
        assert!(is_rate_limit(reqwest::StatusCode::FORBIDDEN, &headers, ""));
        assert!(is_rate_limit(
            reqwest::StatusCode::TOO_MANY_REQUESTS,
            &HeaderMap::new(),
            ""
        ));
        assert!(!is_rate_limit(
            reqwest::StatusCode::NOT_FOUND,
            &HeaderMap::new(),
            "rate limit"
        ));
    }

    #[test]
    fn download_retry_backoff_and_retryable_kinds() {
        assert_eq!(UPDATE_DOWNLOAD_MAX_ATTEMPTS, 3);
        assert_eq!(
            update_download_backoff(1),
            std::time::Duration::from_secs(1)
        );
        assert_eq!(
            update_download_backoff(2),
            std::time::Duration::from_secs(3)
        );
        assert_eq!(update_download_backoff(3), std::time::Duration::ZERO);
        // First-byte budget must outlast a slow nightly.link redirect.
        const { assert!(UPDATE_DOWNLOAD_FIRST_BYTE_TIMEOUT_SECS >= 60) }
        for kind in [
            DownloadFailureKind::Dns,
            DownloadFailureKind::Connect,
            DownloadFailureKind::Timeout,
            DownloadFailureKind::Tls,
            DownloadFailureKind::Body,
            DownloadFailureKind::Http(429),
            DownloadFailureKind::Http(502),
            DownloadFailureKind::Http(503),
        ] {
            assert!(kind.retryable(), "{kind:?}");
        }
        for kind in [
            DownloadFailureKind::TlsCertificate,
            DownloadFailureKind::Http(404),
            DownloadFailureKind::Http(403),
            DownloadFailureKind::Redirect,
            DownloadFailureKind::TooLarge,
            DownloadFailureKind::LocalIo,
            DownloadFailureKind::Unknown,
        ] {
            assert!(!kind.retryable(), "{kind:?}");
        }
    }

    #[test]
    fn download_failure_classification_by_cause() {
        let classify = |cause: &str| classify_download_cause(cause, false, false, false, false);
        assert_eq!(
            classify("error sending request: dns error: failed to lookup address information"),
            DownloadFailureKind::Dns
        );
        assert_eq!(
            classify("error sending request: client error (Connect): connection refused"),
            DownloadFailureKind::Connect
        );
        // The nightly.link send() failure: no HTTP answer, hyper cut it.
        assert_eq!(
            classify("error sending request: connection closed before message completed"),
            DownloadFailureKind::Body
        );
        assert_eq!(
            classify("error sending request"),
            DownloadFailureKind::Connect
        );
        assert_eq!(
            classify("invalid peer certificate: UnknownIssuer"),
            DownloadFailureKind::TlsCertificate
        );
        assert_eq!(classify("tls handshake eof"), DownloadFailureKind::Tls);
        assert_eq!(
            classify_download_cause("operation timed out", true, false, false, false),
            DownloadFailureKind::Timeout
        );
        assert_eq!(
            classify_download_cause("too many redirects", false, false, true, false),
            DownloadFailureKind::Redirect
        );
        assert_eq!(
            classify("something entirely new"),
            DownloadFailureKind::Unknown
        );
    }

    #[test]
    fn download_failure_message_has_cause_and_no_signed_url() {
        let failure = DownloadFailure::new(
            DownloadFailureKind::Connect,
            sanitize_error_text(
                "error sending request for url (https://x.blob.core.windows.net/a.zip?sig=SECRET) : connection refused",
            ),
        );
        let message = failure.message("nightly.link", 3);
        assert!(message.contains("nightly.link"), "{message}");
        assert!(message.contains("tentei 3 vezes"), "{message}");
        assert!(message.contains("connection refused"), "{message}");
        assert!(message.contains("[updateDownloadConnect]"), "{message}");
        assert!(
            !message.contains("SECRET") && !message.contains("sig="),
            "{message}"
        );
        // One attempt (non-retryable) does not claim retries happened.
        let single = DownloadFailure::new(DownloadFailureKind::Http(404), "HTTP 404")
            .message("nightly.link", 1);
        assert!(single.contains("HTTP 404"), "{single}");
        assert!(!single.contains("tentei"), "{single}");
    }

    #[test]
    fn csrf_guard() {
        let mut headers = HeaderMap::new();
        assert!(!csrf_ok(&headers));
        headers.insert("origin", "https://evil.example".parse().unwrap());
        assert!(!csrf_ok(&headers));
        headers.insert("origin", "http://127.0.0.1:9387".parse().unwrap());
        assert!(csrf_ok(&headers));
        headers.remove("origin");
        headers.insert(
            "referer",
            "http://localhost:9387/panel.html".parse().unwrap(),
        );
        assert!(csrf_ok(&headers));
        headers.remove("referer");
        headers.insert("x-meetingpanel-action", "1".parse().unwrap());
        assert!(csrf_ok(&headers));
        // Lookalikes must not pass as loopback.
        assert!(!loopback_url("http://127.0.0.1.evil.example/"));
        assert!(!loopback_url("http://evil.example@127.0.0.1.evil.example/"));
        assert!(loopback_url("http://[::1]:9387/panel.html"));
    }
}
