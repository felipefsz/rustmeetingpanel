//! Self-update from GitHub Releases (felipefsz/rustmeetingpanel).
//! Check is read-only; apply downloads `meetingpanel.exe` from the latest
//! release, verifies the SHA-256 digest published by the GitHub API,
//! health-checks the staged binary on a throwaway port, swaps it beside
//! the running exe (old kept as `.old.exe` for rollback) and restarts.
//! Once the new version is bound and serving, `cleanup_after_update`
//! removes the rollback/staged copies so they do not linger.
//! No update ever runs without the operator pressing the button in
//! Settings, and apply/shutdown reject cross-site requests (CSRF guard).

use axum::{extract::State, http::{HeaderMap, StatusCode}, response::IntoResponse, Json};
use serde_json::{json, Value};
use sha2::{Digest, Sha256};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;

const RELEASES_URL: &str =
    "https://api.github.com/repos/felipefsz/rustmeetingpanel/releases/latest";
const RELEASES_LIST_URL: &str =
    "https://api.github.com/repos/felipefsz/rustmeetingpanel/releases?per_page=30";
const ASSET_NAME: &str = "meetingpanel.exe";
const MAX_EXE_BYTES: u64 = 200 * 1024 * 1024;

/// CSRF guard for the destructive local endpoints (update apply, shutdown):
/// a cross-site form/fetch cannot set a custom header, and browsers send
/// the real Origin/Referer. Accept either proof of same-site intent.
pub(crate) fn csrf_ok(headers: &HeaderMap) -> bool {
    if headers.get("x-meetingpanel-action").is_some_and(|v| !v.is_empty()) {
        return true;
    }
    ["origin", "referer"].iter().any(|name| {
        headers.get(*name).and_then(|v| v.to_str().ok())
            .is_some_and(loopback_url)
    })
}

fn loopback_url(raw: &str) -> bool {
    let Some((scheme, rest)) = raw.split_once("://") else { return false };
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
    (StatusCode::FORBIDDEN, Json(json!({
        "ok": false,
        "error": "Pedido recusado: origem não local.",
        "errorCode": "csrfRejected",
    }))).into_response()
}

/// Download client: no total timeout (a slow link needs >30 s for the
/// exe), only connect + per-read stalls.
fn download_client() -> reqwest::Client {
    reqwest::Client::builder()
        .connect_timeout(std::time::Duration::from_secs(15))
        .read_timeout(std::time::Duration::from_secs(30))
        .redirect(reqwest::redirect::Policy::limited(5))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default()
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
        self.core.cmp(&other.core).then(match (self.dev, other.dev) {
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

/// Only GitHub's own hosts may serve the binary (initial URL + redirects).
fn allowed_download_host(url: &reqwest::Url) -> bool {
    if url.scheme() != "https" {
        return false;
    }
    matches!(url.host_str(),
        Some("github.com") | Some("api.github.com")
        | Some("objects.githubusercontent.com")
        | Some("release-assets.githubusercontent.com"))
}

/// GitHub asset digest: "sha256:<64 hex>". Anything else is unusable.
fn parse_digest(raw: Option<&str>) -> Option<String> {
    let hex = raw?.strip_prefix("sha256:")?.trim().to_ascii_lowercase();
    (hex.len() == 64 && hex.bytes().all(|b| b.is_ascii_hexdigit())).then_some(hex)
}

struct Release {
    version: String,
    prerelease: bool,
    asset_url: String,
    asset_size: u64,
    asset_digest: Option<String>,
}

fn release_from_value(value: &Value) -> Option<Release> {
    let version = value["tag_name"].as_str().unwrap_or("").trim().to_string();
    if version.is_empty() {
        return None;
    }
    let asset = value["assets"].as_array().and_then(|assets| {
        assets.iter().find(|a| a["name"].as_str() == Some(ASSET_NAME))
    })?;
    Some(Release {
        version,
        prerelease: value["prerelease"] == json!(true),
        asset_url: asset["browser_download_url"].as_str().unwrap_or("").to_string(),
        asset_size: asset["size"].as_u64().unwrap_or(0),
        asset_digest: parse_digest(asset["digest"].as_str()),
    })
}

async fn fetch_json(url: &str) -> Result<Value, String> {
    let text = client().get(url)
        .header("Accept", "application/vnd.github+json")
        .send().await.map_err(|e| format!("Sem conexão com o GitHub: {e}"))?
        .error_for_status().map_err(|e| format!("GitHub respondeu erro: {e}"))?
        .text().await.map_err(|e| format!("Resposta inválida do GitHub: {e}"))?;
    serde_json::from_str(&text)
        .map_err(|e| format!("Resposta inválida do GitHub: {e}"))
}

async fn fetch_latest() -> Result<Release, String> {
    let value = fetch_json(RELEASES_URL).await?;
    let version = value["tag_name"].as_str().unwrap_or("").trim().to_string();
    if version.is_empty() {
        return Err("Nenhuma versão publicada no GitHub ainda.".into());
    }
    // Stable channel fails closed if a dev build was ever published as
    // the "latest" release by mistake: it must never reach stable
    // installs (GitHub's /latest normally excludes prereleases).
    if parse_semver(&version).is_some_and(|v| v.dev.is_some()) {
        return Err(format!(
            "A versão mais recente publicada ({version}) é de teste; o canal estável não a oferece."));
    }
    release_from_value(&value)
        .ok_or_else(|| format!("A versão {version} não tem {ASSET_NAME} anexado."))
}

/// Dev channel selection, pure for tests: ignore drafts and tags outside
/// vX.Y.Z(-dev.N)?, require the exe asset, pick the greatest SemVer —
/// never by publish date. Stable releases compete too, so a dev install
/// is offered the stable release as soon as it passes the dev build.
fn select_dev_release(list: &Value) -> Option<Release> {
    list.as_array()?.iter()
        .filter(|value| value["draft"] != json!(true))
        .filter(|value| valid_release_tag(value["tag_name"].as_str().unwrap_or("")))
        .filter_map(release_from_value)
        .max_by_key(|release| parse_semver(&release.version))
}

/// The server decides the channel from the saved preference; the client
/// never picks a tag or channel in the check/apply request.
async fn fetch_for_channel(channel: &str) -> Result<Release, String> {
    if channel != "dev" {
        return fetch_latest().await;
    }
    let list = fetch_json(RELEASES_LIST_URL).await?;
    select_dev_release(&list)
        .ok_or_else(|| "Nenhuma versão de teste publicada no GitHub ainda.".into())
}

/// Offered = newer in the chosen channel, or the way back: on the
/// stable channel, a dev install is offered the latest stable even
/// though it is a lower number (returning is always possible; the
/// pre-dev backup already exists from the first dev apply).
fn update_offered(release: &Release, current: &str, channel: &str) -> bool {
    if is_newer(&release.version, current) {
        return true;
    }
    channel != "dev"
        && parse_semver(current).is_some_and(|v| v.dev.is_some())
        && parse_semver(&release.version).is_some_and(|v| v.dev.is_none())
}

fn channel_of(state: &Value) -> &'static str {
    if state["settings"]["updateChannel"] == json!("dev") { "dev" } else { "stable" }
}

fn error(status: StatusCode, message: String) -> axum::response::Response {
    (status, Json(json!({ "ok": false, "error": message, "errorCode": crate::error_code(&message) }))).into_response()
}

pub async fn check(State(app): State<Arc<crate::AppState>>) -> axum::response::Response {
    let current = env!("CARGO_PKG_VERSION");
    let snapshot = app.store.snapshot().await;
    let channel = channel_of(&snapshot);
    match fetch_for_channel(channel).await {
        Ok(release) => Json(json!({
            "ok": true,
            "channel": channel,
            "prerelease": release.prerelease || parse_semver(&release.version).is_some_and(|v| v.dev.is_some()),
            "currentVersion": current,
            "latestVersion": release.version.trim_start_matches('v'),
            "updateAvailable": update_offered(&release, current, channel),
            "assetSize": release.asset_size,
        })).into_response(),
        Err(message) => error(StatusCode::BAD_GATEWAY, message),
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

pub async fn apply(
    State(state): State<Arc<crate::AppState>>,
    headers: HeaderMap,
) -> axum::response::Response {
    if !csrf_ok(&headers) {
        return csrf_rejected();
    }
    if APPLYING.swap(true, Ordering::SeqCst) {
        return error(StatusCode::CONFLICT,
            "Uma atualização já está em andamento.".into());
    }
    let _lock = ApplyLock;
    match apply_inner(&state).await {
        Ok(version) => Json(json!({ "ok": true, "version": version, "restarting": true }))
            .into_response(),
        Err(message) => error(StatusCode::BAD_GATEWAY, message),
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
        format!("meetingpanel-update-check-{}-{nanos}-{attempt}", std::process::id())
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

/// Run the staged binary on a throwaway port/root and require its health
/// endpoint to answer with the expected version before it replaces the
/// running exe. A broken download never reaches the swap.
async fn health_check_staged(staged: &Path, expected_version: &str) -> Result<(), String> {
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
        if let Ok(value) = probe.get(&url).send().await
            .and_then(|r| r.error_for_status())
        {
            if let Ok(body) = value.text().await
                .ok().and_then(|t| serde_json::from_str::<Value>(&t).ok())
                .ok_or(()) {
                healthy = body["appId"].as_str() == Some("meetingpanel")
                    && body["releaseVersion"].as_str()
                        == Some(expected_version.trim_start_matches('v'));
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
    ["old.exe", "new.exe"].iter()
        .map(|ext| exe.with_extension(ext))
        .filter(|path| path != exe)
        .collect()
}

/// Remove stale update files; true when none remain. A file still locked
/// by the exiting old process (Windows locks the running image, and the
/// old process is still alive for a moment after the restart) reports
/// false so the caller retries instead of giving up.
fn remove_stale_update_files(exe: &Path) -> bool {
    stale_update_files(exe).iter().all(|path| {
        !path.exists() || std::fs::remove_file(path).is_ok()
    })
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
    let Ok(exe) = std::env::current_exe() else { return };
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
        for _ in 0..15 {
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
fn rollback(exe: &Path, backup: &Path) -> bool {
    // Antivirus may hold the just-spawned exe for a moment; retry
    // briefly and report honestly instead of claiming success.
    for attempt in 0..10 {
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

fn spawn_panel(exe: &Path, state: &crate::AppState) -> std::io::Result<std::process::Child> {
    std::process::Command::new(exe)
        .env("MEETINGPANEL_NO_BROWSER", "1")
        .env("MEETINGPANEL_RESTART", "1")
        .env("MEETINGPANEL_PORT", state.port.to_string())
        .env("MEETINGPANEL_ROOT", &state.root)
        .spawn()
}

async fn apply_inner(state: &crate::AppState) -> Result<String, String> {
    // The release asset is the Windows exe; on Linux/AppImage the swap
    // would install a binary that cannot run here. Update by downloading
    // the new Linux binary/AppImage/.deb instead.
    if !cfg!(windows) || std::env::var_os("APPIMAGE").is_some() {
        return Err("Atualização automática é só no Windows; no Linux baixe a versão nova na página de download.".into());
    }
    let current = env!("CARGO_PKG_VERSION");
    let snapshot = state.store.snapshot().await;
    let channel = channel_of(&snapshot);
    let release = fetch_for_channel(channel).await?;
    if !update_offered(&release, current, channel) {
        return Err(format!("Já está na versão mais recente ({current})."));
    }
    // Fail closed: without the digest published by the GitHub API there is
    // no way to prove the download is the released binary.
    let expected_digest = release.asset_digest.clone().ok_or_else(|| {
        "O GitHub não publicou o resumo SHA-256 desta versão; atualização recusada.".to_string()
    })?;
    // First step onto the dev channel (stable -> dev): keep a backup of
    // settings/profiles/media metadata before anything changes, and fail
    // closed if it cannot be written. Dev -> dev and dev -> stable keep
    // the original pre-dev backup untouched.
    let going_dev = parse_semver(&release.version).is_some_and(|v| v.dev.is_some())
        && parse_semver(current).is_some_and(|v| v.dev.is_none());
    if going_dev {
        crate::backup::write_pre_dev_backup(&state.root, &snapshot).map_err(|e| {
            format!("Não consegui guardar o backup antes da versão de teste; atualização recusada: {e}")
        })?;
    }
    let url = reqwest::Url::parse(&release.asset_url)
        .map_err(|_| "Endereço de download inválido.".to_string())?;
    if !allowed_download_host(&url) {
        return Err("Endereço de download fora do GitHub; atualização recusada.".into());
    }
    let exe = std::env::current_exe().map_err(|e| format!("Não achei o executável atual: {e}"))?;
    // Keep a real .exe suffix so the staged file can be executed for the
    // health check on Windows.
    let staged: PathBuf = exe.with_extension("new.exe");
    let backup: PathBuf = exe.with_extension("old.exe");

    // Download streamed to the staged file, capped, host re-checked after
    // redirects, SHA-256 computed while streaming.
    let mut response = download_client().get(url).send().await
        .map_err(|e| format!("Falha ao baixar a atualização: {e}"))?
        .error_for_status().map_err(|e| format!("Download recusado: {e}"))?;
    if !allowed_download_host(response.url()) {
        return Err("Download redirecionado para fora do GitHub; recusado.".into());
    }
    let mut file = std::fs::File::create(&staged)
        .map_err(|e| format!("Sem permissão para gravar ao lado do exe: {e}"))?;
    let mut written: u64 = 0;
    let mut head = [0u8; 2];
    let mut head_len = 0usize;
    let mut hasher = Sha256::new();
    while let Some(chunk) = response.chunk().await.map_err(|e| e.to_string())? {
        if head_len < 2 {
            let take = (2 - head_len).min(chunk.len());
            head[head_len..head_len + take].copy_from_slice(&chunk[..take]);
            head_len += take;
        }
        written += chunk.len() as u64;
        if written > MAX_EXE_BYTES {
            drop(file);
            let _ = std::fs::remove_file(&staged);
            return Err("Arquivo de atualização grande demais; recusado.".into());
        }
        hasher.update(&chunk);
        use std::io::Write;
        file.write_all(&chunk).map_err(|e| format!("Falha ao gravar atualização: {e}"))?;
    }
    drop(file);
    let digest: String = hasher.finalize().iter().map(|b| format!("{b:02x}")).collect();
    if digest != expected_digest {
        let _ = std::fs::remove_file(&staged);
        return Err("O arquivo baixado não confere com o SHA-256 publicado; recusado.".into());
    }
    if release.asset_size > 0 && written != release.asset_size {
        let _ = std::fs::remove_file(&staged);
        return Err("Download incompleto; atualização recusada.".into());
    }
    if written < 1024 * 1024 || &head != b"MZ" {
        let _ = std::fs::remove_file(&staged);
        return Err("Arquivo baixado não parece um executável válido.".into());
    }
    if let Err(message) = health_check_staged(&staged, &release.version).await {
        let _ = std::fs::remove_file(&staged);
        return Err(message);
    }

    // Swap: running exe can be renamed on Windows; keep `.old.exe` for rollback.
    let _ = std::fs::remove_file(&backup);
    std::fs::rename(&exe, &backup)
        .map_err(|e| format!("Não consegui reservar o exe atual: {e}"))?;
    if let Err(e) = std::fs::rename(&staged, &exe) {
        let _ = std::fs::rename(&backup, &exe);
        return Err(format!("Não consegui instalar a atualização: {e}"));
    }
    // Restart the new binary without reopening a browser tab; this process
    // exits right after so the port frees for the new one. If the new
    // process dies immediately, roll back to `.old.exe` and relaunch it.
    let mut child = match spawn_panel(&exe, state) {
        Ok(child) => child,
        Err(e) => {
            let back = rollback(&exe, &backup);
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
        return Err(if back {
            format!("A nova versão fechou ao abrir ({status}); voltei à anterior.")
        } else {
            format!("A nova versão fechou ao abrir ({status}) e não consegui restaurar a anterior automaticamente; feche o programa e renomeie meetingpanel.old.exe para meetingpanel.exe.")
        });
    }
    tokio::spawn(async {
        tokio::time::sleep(std::time::Duration::from_millis(200)).await;
        std::process::exit(0);
    });
    Ok(release.version.trim_start_matches('v').to_string())
}

#[cfg(test)]
mod tests {
    use super::*;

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
        let picked = select_dev_release(&list).unwrap();
        assert_eq!(picked.version, "v2.6.0");
        assert!(!picked.prerelease);
        // Without the stable, the greatest dev wins.
        let list = json!([
            {"tag_name": "v2.6.0-dev.2", "draft": false, "prerelease": true, "assets": asset},
            {"tag_name": "v2.5.0", "draft": false, "prerelease": false, "assets": asset}
        ]);
        let picked = select_dev_release(&list).unwrap();
        assert_eq!(picked.version, "v2.6.0-dev.2");
        assert!(picked.prerelease);
        assert_eq!(channel_of(&json!({"settings": {"updateChannel": "dev"}})), "dev");
        assert_eq!(channel_of(&json!({"settings": {}})), "stable");
        assert_eq!(channel_of(&json!({"settings": {"updateChannel": "beta"}})), "stable");
        // Returning to stable is always offered to a dev install.
        let stable = Release { version: "v2.5.0".into(), prerelease: false,
            asset_url: String::new(), asset_size: 0, asset_digest: None };
        assert!(update_offered(&stable, "2.6.0-dev.3", "stable"));
        assert!(!update_offered(&stable, "2.6.0-dev.3", "dev"));
        assert!(!update_offered(&stable, "2.5.0", "stable"));
        assert!(!update_offered(&stable, "2.6.0", "stable"));
        // Channel round-trip matrix: stable->dev offered when dev is
        // newer; dev->its own stable offered; dev channel never
        // downgrades a stable install to that version's dev build.
        let dev = Release { version: "v2.7.0-dev.1".into(), prerelease: true,
            asset_url: String::new(), asset_size: 0, asset_digest: None };
        assert!(update_offered(&dev, "2.6.0", "dev"));
        let own_stable = Release { version: "v2.7.0".into(), prerelease: false,
            asset_url: String::new(), asset_size: 0, asset_digest: None };
        assert!(update_offered(&own_stable, "2.7.0-dev.4", "dev"));
        assert!(update_offered(&own_stable, "2.7.0-dev.4", "stable"));
        let own_dev = Release { version: "v2.7.0-dev.9".into(), prerelease: true,
            asset_url: String::new(), asset_size: 0, asset_digest: None };
        assert!(!update_offered(&own_dev, "2.7.0", "dev"));
    }

    #[test]
    fn download_hosts() {
        let ok = reqwest::Url::parse("https://github.com/felipefsz/rustmeetingpanel/releases/download/v1.2.0/meetingpanel.exe").unwrap();
        assert!(allowed_download_host(&ok));
        let evil = reqwest::Url::parse("https://github.com.evil.example/meetingpanel.exe").unwrap();
        assert!(!allowed_download_host(&evil));
        let http = reqwest::Url::parse("http://github.com/x.exe").unwrap();
        assert!(!allowed_download_host(&http));
    }

    #[test]
    fn digest_parsing() {
        let hex = "a".repeat(64);
        assert_eq!(parse_digest(Some(&format!("sha256:{hex}"))), Some(hex.clone()));
        assert_eq!(parse_digest(Some(&format!("sha256:{}", "A".repeat(64)))), Some(hex));
        assert_eq!(parse_digest(Some("sha256:xyz")), None);
        assert_eq!(parse_digest(Some(&"a".repeat(64))), None);
        assert_eq!(parse_digest(None), None);
    }

    #[test]
    fn stale_update_cleanup() {
        let dir = std::env::temp_dir()
            .join(format!("meetingpanel-cleanup-test-{}", std::process::id()));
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
            "meetingpanel-test-{}-{}", std::process::id(),
            std::time::SystemTime::now().duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_nanos()).unwrap_or(0)));
        std::fs::create_dir(&parent).unwrap();
        // Pre-planted entry with the first candidate name (file, like a
        // planted symlink target would be): retry must skip it, not
        // delete or reuse it.
        std::fs::write(parent.join("taken"), b"planted").unwrap();
        let dir = create_unique_dir(&parent, |attempt| {
            if attempt == 0 { "taken".into() } else { format!("fresh-{attempt}") }
        }).unwrap();
        assert_eq!(dir, parent.join("fresh-1"));
        assert!(dir.is_dir());
        assert_eq!(std::fs::read(parent.join("taken")).unwrap(), b"planted");
        // Every candidate taken: fail closed after the bounded retries.
        assert!(create_unique_dir(&parent, |_| "taken".into()).is_err());
        let _ = std::fs::remove_dir_all(&parent);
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
        headers.insert("referer", "http://localhost:9387/panel.html".parse().unwrap());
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
