// deny (não forbid): a macro do Slint gera `allow(unsafe_code)` no código
// dela e `forbid` rejeita até isso. O allow fica só no módulo gerado
// dentro de native_ui.rs (feature `native`); unsafe escrito à mão em
// qualquer lugar do crate continua erro.
#![deny(unsafe_code)]
// No console window on Windows: the panel opens in the browser and logs go
// to storage/meetingpanel.log.
#![cfg_attr(windows, windows_subsystem = "windows")]
#![recursion_limit = "512"]
//! Meeting Panel backend (Rust migration, phase 1 skeleton).
//! Contract frozen: same routes/JSON as the PowerShell server.

mod action;
mod ids;

#[derive(rust_embed::RustEmbed)]
#[folder = "src/web"]
struct WebAssets;
mod appstatus;
mod auth;
mod autostart;
mod backup;
mod calendar;
mod clock;
mod download;
mod events;
mod history;
mod icons;
mod instance;
mod keepawake;
mod mdns;
mod media;
mod meeting_data;
#[cfg(feature = "native")]
mod native_client;
#[cfg(feature = "native")]
mod native_ui;
mod obs;
mod ops;
mod pairing;
mod playlist;
mod preflight;
mod profiles;
mod program;
mod refresh;
mod selfupdate;
mod sources;
mod static_assets;
mod store;
mod supervisor;
mod theme;
mod timeline;
mod tray;
mod update;
mod upload;
mod video;
mod weekcache;

use axum::{
    extract::{DefaultBodyLimit, Request, State},
    http::StatusCode,
    response::{IntoResponse, Redirect},
    routing::{get, post},
    Json, Router,
};
use serde_json::{json, Value};
use std::{net::SocketAddr, path::PathBuf, sync::Arc};
use tower_http::services::ServeDir;

struct AppState {
    root: PathBuf,
    port: u16,
    /// True when bound to the LAN (settings.lanEnabled at startup).
    lan_bound: bool,
    /// True when the mDNS responder actually bound UDP 5353.
    mdns_bound: bool,
    store: store::Store,
    obs: Arc<dyn obs::ObsControl>,
    started: std::time::Instant,
    started_at: String,
}

impl AppState {
    fn new(
        root: PathBuf,
        port: u16,
        lan_bound: bool,
        mdns_bound: bool,
        store: store::Store,
    ) -> Self {
        let obs = obs::spawn(root.clone(), &store);
        Self {
            root,
            port,
            lan_bound,
            mdns_bound,
            store,
            obs,
            started: std::time::Instant::now(),
            started_at: crate::clock::now_iso_secs(),
        }
    }
}

async fn health(State(state): State<Arc<AppState>>) -> Json<Value> {
    // Filho do supervisor prova a identidade sem revelar o segredo:
    // só o SHA-256 dele. Sem env (uso normal/web), campo ausente.
    let supervisor_proof = std::env::var(supervisor::ENV_SECRET)
        .ok()
        .filter(|secret| !secret.is_empty())
        .map(|secret| supervisor::proof_of(&secret));
    Json(json!({
        "ok": true,
        "appId": "meetingpanel",
        "appName": "Meeting Panel",
        "port": state.port,
        "releaseVersion": env!("CARGO_PKG_VERSION"),
        "buildSha": selfupdate::build_sha(),
        "buildRunId": selfupdate::build_run_id(),
        "supervisorProof": supervisor_proof,
        "nativeWindow": instance::native_window(),
        "apiVersion": 3,
        "schemaVersion": 9,
        "capabilities": {
            "languages": true,
            "sourceFallbacks": true,
            "cacheLayout": "week-language-type",
            "videoEngines": ["native", "plyr"],
            "wolCatalog": true,
            "operation": ["search", "nextCue", "timeline", "multiview", "preflight", "touch-gestures"]
        }
    }))
}

/// PS1 Get-ErrorCode (State.ps1): stable code for known failure messages,
/// empty when unmapped. Matching is case-insensitive like the PS1 regexes.
pub(crate) fn error_code(message: &str) -> &'static str {
    let text = message.to_lowercase();
    let has = |needles: &[&str]| needles.iter().any(|n| text.contains(n));
    if has(&[
        "formatar uma cadeia",
        "índice (baseado em zero)",
        "lista de argumentos",
    ]) {
        "weekReadFailed"
    } else if text.contains("semana iso inválida") {
        "invalidWeek"
    } else if (text.contains("servidor remoto retornou") && text.contains("404"))
        || text.contains("não localizado")
    {
        "remoteNotFound"
    } else if text.contains("servidor remoto retornou") {
        "remoteError"
    } else if has(&["nenhuma rota oficial respondeu", "fonte online"]) {
        "sourceUnavailable"
    } else if has(&["não trouxe o programa", "formato da página"]) {
        "programNotFound"
    } else if has(&["dados de outra semana"])
        || (text.contains("reunião") && text.contains("não foi substituída"))
    {
        "wrongWeek"
    } else if text.contains("link da miniatura") && text.contains("inválido") {
        "thumbnailInvalid"
    } else if text.contains("referência oficial não possui uma mídia reproduzível") {
        "officialMediaUnavailable"
    } else if has(&[
        "selecione uma mídia válida",
        "mídia selecionada não",
        "pertence a outra congregação",
    ]) {
        "mediaInvalid"
    } else if text.contains("comando de vídeo inválido") {
        "invalidVideoCommand"
    } else if text.contains("nenhum vídeo foi selecionado") {
        "noVideoSelected"
    } else if has(&[
        "deve ter até",
        "excede o limite de tamanho",
        "é muito grande",
        "deve ter no máximo",
    ]) {
        "mediaTooLarge"
    } else if has(&[
        "assinatura do arquivo",
        "não corresponde a uma imagem",
        "não corresponde ao tipo selecionado",
        "não corresponde a um vídeo válido",
        "arquivo enviado está vazio",
    ]) {
        "mediaCorrupt"
    } else if has(&[
        "url da imagem deve usar https",
        "domínio da imagem não é permitido",
        "link https válido",
    ]) {
        "mediaLinkInvalid"
    } else if has(&[
        "não foi possível baixar uma imagem",
        "mídia oficial não pôde ser recuperada",
        "arquivo oficial ausente",
    ]) {
        "mediaDownloadFailed"
    } else if has(&["use vídeo mp4", "use um arquivo mp4", "imagem deve ser jpg"]) {
        "mediaTypeUnsupported"
    } else if has(&["sem conexão com o hub", "sem conexão com o site oficial"]) {
        "hubOffline"
    } else if has(&["recusou a identificação", "senha errada"]) {
        "obsAuthFailed"
    } else if text.contains("guardar a senha do obs") {
        "obsPasswordSaveFailed"
    } else if text.contains("obs")
        && has(&[
            "não respondeu",
            "inacessível",
            "encerrou a conexão",
            "recusou a conexão",
            "parou de responder",
            "não confirmou",
        ])
    {
        "obsUnreachable"
    } else if text.contains("limite de perfis") {
        "profileLimit"
    } else if text.contains("perfil não encontrado") {
        "profileNotFound"
    } else if text.contains("não é um backup válido") {
        "backupInvalid"
    } else if text.contains("não há restauração para desfazer") {
        "backupUndoEmpty"
    } else {
        ""
    }
}

/// SEC-01: the CSRF signal is a real JSON media type, not a substring.
/// `text/plain; application/json` is a CORS-safelisted simple request a
/// cross-site page can send without preflight; only the exact essence
/// `application/json` (parameters allowed) forces the preflight we
/// never answer.
fn is_json_content_type(value: &str) -> bool {
    value
        .split(';')
        .next()
        .is_some_and(|essence| essence.trim().eq_ignore_ascii_case("application/json"))
}

/// SEC-03: `/cache` serves media only. The raw ServeDir also exposed
/// sidecar JSON, `.part` downloads and any other file that landed in
/// the cache tree to paired devices; an extension allowlist (the same
/// media kinds upload/download produce, plus the icon font) closes
/// that without touching the per-profile scoping planned for 2.8.
const CACHE_EXTENSIONS: &[&str] = &[
    "mp4", "m4v", "webm", "ogv", "ogg", "mp3", "m4a", "aac", "wav", "jpg", "jpeg", "png", "webp",
    "gif", "svg", "avif", "woff", "woff2",
];

fn cache_path_allowed(path: &str) -> bool {
    let Some(rest) = path.strip_prefix("/cache/") else {
        return false;
    };
    // Judge the name ServeDir will open: percent-decoded last segment.
    let segment = rest.rsplit('/').next().unwrap_or("");
    let decoded = percent_decode(segment);
    if decoded.chars().any(|c| c.is_control()) {
        return false;
    }
    let Some((stem, extension)) = decoded.rsplit_once('.') else {
        return false;
    };
    !stem.is_empty()
        && CACHE_EXTENSIONS
            .iter()
            .any(|allowed| extension.eq_ignore_ascii_case(allowed))
}

/// SVG judgement on the percent-decoded last segment (the name the
/// file server will open): `icone%2Esvg` is an SVG document too and
/// must get the sandbox CSP, not slip past a raw-suffix check.
fn is_svg_path(path: &str) -> bool {
    let segment = path.rsplit('/').next().unwrap_or("");
    percent_decode(segment)
        .to_ascii_lowercase()
        .ends_with(".svg")
}

fn percent_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        let decoded_byte = if bytes[index] == b'%' && index + 2 < bytes.len() {
            u8::from_str_radix(&value[index + 1..index + 3], 16).ok()
        } else {
            None
        };
        if let Some(byte) = decoded_byte {
            out.push(byte);
            index += 3;
        } else {
            out.push(bytes[index]);
            index += 1;
        }
    }
    String::from_utf8_lossy(&out).into_owned()
}

/// Route/method contract for 405s: PS1 $script:ApiRouteContract
/// (Start-Panel.ps1) plus the Rust-only routes.
const API_ROUTES: &[(&str, &[&str])] = &[
    ("/api/health", &["GET", "HEAD"]),
    ("/api/app/status", &["GET"]),
    ("/api/app/focus", &["POST"]),
    ("/api/autostart", &["POST"]),
    ("/api/events", &["GET"]),
    ("/api/pair/token", &["POST"]),
    ("/api/pair/claim", &["POST"]),
    ("/api/pair/devices", &["GET"]),
    ("/api/pair/devices/{id}", &["DELETE"]),
    ("/api/session", &["GET"]),
    ("/api/shutdown", &["POST"]),
    ("/api/state", &["GET", "HEAD", "POST"]),
    ("/api/video/state", &["GET", "HEAD"]),
    ("/api/preflight", &["GET"]),
    ("/api/sources/status", &["GET"]),
    ("/api/catalog/status", &["GET"]),
    ("/api/catalog/refresh", &["POST"]),
    ("/api/languages", &["GET"]),
    ("/api/calendar", &["GET"]),
    ("/api/congregations", &["GET"]),
    ("/api/song-catalog", &["GET"]),
    ("/api/notification", &["POST"]),
    ("/api/settings", &["POST"]),
    ("/api/profiles", &["POST"]),
    ("/api/profiles/switch", &["POST"]),
    ("/api/history", &["GET", "POST"]),
    ("/api/backup", &["GET"]),
    ("/api/backup/restore", &["POST"]),
    ("/api/backup/undo", &["POST"]),
    ("/api/diagnostics", &["GET"]),
    ("/api/timer", &["POST"]),
    ("/api/speaker", &["POST"]),
    ("/api/program", &["POST"]),
    ("/api/action", &["POST"]),
    ("/api/rehearsal", &["POST"]),
    ("/api/cache/prune", &["POST"]),
    ("/api/obs/scenes", &["GET"]),
    ("/api/refresh", &["POST"]),
    ("/api/video", &["POST"]),
    ("/api/media", &["POST"]),
    ("/api/video/upload", &["POST"]),
    ("/api/media/upload", &["POST"]),
    ("/api/meeting-type", &["POST"]),
    ("/api/weekend-opening-song", &["POST"]),
    ("/api/import-playlist", &["POST"]),
    ("/api/import-playlist/upload", &["POST"]),
    ("/api/import-playlist/commit", &["POST"]),
    ("/api/obs/password", &["POST"]),
    ("/api/update/check", &["GET"]),
    ("/api/update/apply", &["POST"]),
];

fn api_route(path: &str) -> Option<&'static [&'static str]> {
    // SEC-10a: "{id}" routes match one non-empty trailing segment.
    API_ROUTES.iter().find_map(|(route, allowed)| {
        let matches = match route.strip_suffix("{id}") {
            Some(prefix) => path
                .strip_prefix(prefix)
                .is_some_and(|rest| !rest.is_empty() && !rest.contains('/')),
            None => *route == path,
        };
        matches.then_some(*allowed)
    })
}

fn method_not_allowed(path: &str) -> Option<axum::response::Response> {
    let allowed = api_route(path)?;
    Some(
        (
            StatusCode::METHOD_NOT_ALLOWED,
            Json(json!({
                "ok": false, "code": "methodNotAllowed", "errorCode": "methodNotAllowed",
                "error": "O método HTTP não é permitido nesta rota.",
                "allowedMethods": allowed,
            })),
        )
            .into_response(),
    )
}

/// The overlay's official icon font is an optional cache asset: refresh
/// downloads it into cache/shared/runtime (refresh.rs), so a clean or
/// offline install legitimately has no file yet. Absence is a normal
/// state, not an error — answer 204 (no-store via the /cache middleware)
/// instead of the ServeDir 404, and the overlay keeps its SVG fallback
/// (document.fonts.load resolves empty). Once the file lands, the next
/// overlay load gets the real font. A corrupt/partial file is treated
/// as absent for the same reason: signature alone is not enough, since
/// a truncated download would be served 200 and cached for an hour —
/// the WOFF header's length field (big-endian u32 at offset 8, header
/// is 44 bytes) must equal the actual file size.
async fn jw_icons_font(State(app): State<Arc<AppState>>) -> axum::response::Response {
    let path = app
        .root
        .join("cache/shared/runtime/jw-icons-all-ad2eb6a.woff");
    jw_icons_font_response(tokio::fs::read(&path).await.ok())
}

fn woff_intact(bytes: &[u8]) -> bool {
    bytes.len() >= 44
        && bytes.starts_with(b"wOFF")
        && u32::from_be_bytes(bytes[8..12].try_into().unwrap()) as usize == bytes.len()
}

fn jw_icons_font_response(bytes: Option<Vec<u8>>) -> axum::response::Response {
    match bytes {
        Some(bytes) if woff_intact(&bytes) => {
            ([(axum::http::header::CONTENT_TYPE, "font/woff")], bytes).into_response()
        }
        _ => StatusCode::NO_CONTENT.into_response(),
    }
}

/// PS1 Send-StateResponse: ETag from the revision, 304 on If-None-Match.
/// A paired "view" device (or any unknown remote role) receives the
/// reduced projection instead of the full snapshot; its ETag carries a
/// `view-` marker so a cached full/reduced body can never answer for
/// the other after a role change. Missing extension = reduced
/// (fail-closed); the auth middleware always inserts one.
async fn state(
    State(app): State<Arc<AppState>>,
    access: Option<axum::Extension<auth::SnapshotAccess>>,
    headers: axum::http::HeaderMap,
) -> axum::response::Response {
    let reduced = access.map(|axum::Extension(a)| a) != Some(auth::SnapshotAccess::Full);
    // ENG-03: revision first — a 304 poll must not clone/serialize the
    // whole state. The body path still snapshots fresh, so timer
    // fields are current after a quiet run (NET-02).
    let revision = app.store.revision().await;
    let etag = if reduced {
        format!("\"state-view-{revision}\"")
    } else {
        format!("\"state-{revision}\"")
    };
    let if_none_match = headers
        .get("if-none-match")
        .and_then(|value| value.to_str().ok())
        .unwrap_or("");
    if if_none_match == etag || if_none_match == "*" {
        return (
            StatusCode::NOT_MODIFIED,
            [
                (axum::http::header::ETAG, etag),
                (
                    axum::http::header::CONTENT_TYPE,
                    "application/json; charset=utf-8".to_string(),
                ),
            ],
            "",
        )
            .into_response();
    }
    let snapshot = app.store.snapshot().await;
    let mut body = if reduced {
        store::view_projection(&snapshot)
    } else {
        store::without_history(&snapshot)
    };
    store::refresh_timer_fields(&mut body);
    // Polling também carrega serverNow (bloco 22, crítico): sem ele
    // a âncora de mídia nascia atrás pela idade do heartbeat.
    body["serverNow"] = serde_json::json!(crate::clock::now_ms());
    ([(axum::http::header::ETAG, etag)], Json(body)).into_response()
}

/// Clean exit (tray "Sair", status page): flush state before leaving.
async fn shutdown(
    State(state): State<Arc<AppState>>,
    headers: axum::http::HeaderMap,
) -> axum::response::Response {
    if !selfupdate::csrf_ok(&headers) {
        return selfupdate::csrf_rejected();
    }
    tokio::spawn(async move {
        state.store.flush().await;
        tokio::time::sleep(std::time::Duration::from_millis(200)).await;
        std::process::exit(0);
    });
    Json(json!({"ok": true})).into_response()
}

/// Acquire the single-instance lock, or show the running instance
/// and exit. Self-update restart (MEETINGPANEL_RESTART) retries while
/// the old process exits; a plain second launch waits briefly for the
/// first to answer health, then focuses it (instance.rs).
async fn acquire_instance(
    root: &std::path::Path,
    port: u16,
    autostart_launch: bool,
) -> Option<instance::InstanceLock> {
    let restarting = std::env::var_os("MEETINGPANEL_RESTART").is_some();
    let mut attempt = 0;
    loop {
        match instance::acquire(root, port) {
            instance::Acquire::Held(lock) => return Some(lock),
            instance::Acquire::Unavailable => return None,
            instance::Acquire::Taken(other_port) => {
                attempt += 1;
                if restarting && attempt < 50 {
                    tokio::time::sleep(std::time::Duration::from_millis(200)).await;
                    continue;
                }
                if restarting {
                    eprintln!("meetingpanel: a instância anterior não encerrou; fechando esta.");
                    std::process::exit(2);
                }
                if autostart_launch {
                    std::process::exit(0);
                }
                let other = other_port.unwrap_or(port);
                // First instance may still be booting: give it a few
                // seconds to answer before focusing/opening.
                for _ in 0..20 {
                    if instance::health(other).is_some() {
                        break;
                    }
                    tokio::time::sleep(std::time::Duration::from_millis(250)).await;
                }
                instance::focus_existing(other);
                std::process::exit(0);
            }
        }
    }
}

/// Plain-language reason shown/logged when the port is taken.
pub(crate) fn port_busy_message(port: u16) -> String {
    format!("Porta {port} ocupada por outro programa. Feche o outro programa ou reinicie o computador e abra o Meeting Panel de novo.")
}

/// How this launch behaves. Native window is the default front door
/// (2026-12-19: WebView2 cost ~150 MB on the operator PC); WebView is
/// an explicit fallback, server-only stays for headless/health-check.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum LaunchMode {
    ServerChild,
    HeadlessSupervisor,
    Native,
    WebView,
    ServerOnly,
}

fn launch_mode(args: &[String], no_tray_env: bool, has_display: bool) -> LaunchMode {
    let has = |flag: &str| args.iter().any(|arg| arg == flag);
    if has(supervisor::FLAG_SERVER_CHILD) {
        return LaunchMode::ServerChild;
    }
    if has(supervisor::FLAG_SUPERVISOR) {
        return LaunchMode::HeadlessSupervisor;
    }
    if has(supervisor::FLAG_WEBVIEW) {
        return LaunchMode::WebView;
    }
    // Health-check do self-update e CI sobem com NO_TRAY: nunca janela.
    if has(supervisor::FLAG_SERVER) || no_tray_env {
        return LaunchMode::ServerOnly;
    }
    if has(supervisor::FLAG_NATIVE) || has_display {
        return LaunchMode::Native;
    }
    // Linux sem display (serviço/SSH): servidor puro, sem tentar janela.
    LaunchMode::ServerOnly
}

fn has_display() -> bool {
    #[cfg(windows)]
    {
        true
    }
    #[cfg(not(windows))]
    {
        std::env::var_os("DISPLAY").is_some() || std::env::var_os("WAYLAND_DISPLAY").is_some()
    }
}

fn main() {
    // Launched by the OS autostart entry: tray/server only, never a
    // window or browser tab at logon (also when already running).
    let args: Vec<String> = std::env::args().collect();
    let autostart = args.iter().any(|arg| arg == autostart::FLAG);
    let port: u16 = std::env::var("MEETINGPANEL_PORT")
        .ok()
        .and_then(|value| value.parse().ok())
        .unwrap_or(9387);
    // Só a flag liga o modo filho. O env é só marcador: ele é herdado
    // por processos que o servidor lança (self-update relança o exe
    // novo) e, se ligasse o modo filho, o servidor atualizado nasceria
    // vigiando o pipe do supervisor antigo e morreria com ele.
    let mode = launch_mode(
        &args,
        std::env::var_os("MEETINGPANEL_NO_TRAY").is_some(),
        has_display(),
    );
    if mode == LaunchMode::ServerChild {
        // Filho do supervisor: sem instância-única/bandeja/navegador
        // próprios; encerra quando o pipe do pai fechar (anti-órfão).
        supervisor::watch_parent_pipe();
        run_server(port, autostart);
        return;
    }
    if matches!(mode, LaunchMode::Native | LaunchMode::HeadlessSupervisor) {
        // Segunda abertura: foca a janela existente, não sobe outra.
        if std::env::var_os("MEETINGPANEL_RESTART").is_none() && instance::health(port).is_some() {
            if !autostart {
                instance::focus_existing(port);
            }
            return;
        }
        let config = supervisor::Config {
            exe: std::env::current_exe().unwrap_or_else(|_| PathBuf::from("meetingpanel")),
            port,
            root: resolve_root(),
            autostart,
            native: mode == LaunchMode::Native,
        };
        let code = if mode == LaunchMode::Native {
            #[cfg(feature = "native")]
            {
                native_ui::run(config)
            }
            #[cfg(not(feature = "native"))]
            {
                // Build só-servidor (--no-default-features): sem janela
                // nativa compilada, o supervisor headless mantém o
                // servidor no ar em vez de falhar a abertura.
                eprintln!("meetingpanel: esta build não tem a janela nativa; subindo só o servidor (painel no navegador).");
                supervisor::run_headless(config)
            }
        } else {
            supervisor::run_headless(config)
        };
        std::process::exit(code);
    }
    if std::env::var_os("MEETINGPANEL_RESTART").is_none() && instance::health(port).is_some() {
        if autostart {
            return;
        }
        instance::focus_existing(port);
        return;
    }
    // --webview (fallback explícito): Windows abre a janela WebView
    // antiga; fora do Windows não há WebView, só o servidor.
    #[cfg(windows)]
    if mode == LaunchMode::WebView {
        std::thread::spawn(move || {
            if std::panic::catch_unwind(move || run_server(port, autostart)).is_err() {
                eprintln!(
                    "meetingpanel: o servidor parou com erro; veja storage/meetingpanel.log."
                );
            }
            std::process::exit(1);
        });
        tray::run(port, autostart);
        return;
    }
    run_server(port, autostart);
}

fn run_server(port: u16, autostart: bool) {
    tokio::runtime::Runtime::new()
        .expect("runtime")
        .block_on(serve(port, autostart));
}

/// Embedded page through the static-asset pipeline (gzip + strong ETag +
/// no-cache revalidation, see static_assets.rs).
fn page_asset(name: &str, headers: &axum::http::HeaderMap) -> axum::response::Response {
    match WebAssets::get(name) {
        Some(page) => static_assets::respond(
            page.data,
            "text/html; charset=utf-8",
            StatusCode::OK,
            headers,
        ),
        None => StatusCode::NOT_FOUND.into_response(),
    }
}

/// Where operator data (storage/, cache/) lives. Portable first: the
/// folder of the exe, as always. Installed copies cannot write there
/// (AppImage mount is read-only, .deb puts the binary in /usr/bin), so
/// fall back to the per-user data folder instead of failing to save.
fn choose_root(exe_dir: PathBuf, exe_dir_writable: bool, fallback: PathBuf) -> PathBuf {
    if exe_dir_writable {
        exe_dir
    } else {
        fallback
    }
}

fn dir_writable(dir: &std::path::Path) -> bool {
    let probe = dir.join(".meetingpanel-write-test");
    match std::fs::File::create(&probe) {
        Ok(_) => {
            let _ = std::fs::remove_file(&probe);
            true
        }
        Err(_) => false,
    }
}

fn user_data_root() -> PathBuf {
    #[cfg(windows)]
    let base = std::env::var_os("LOCALAPPDATA").map(PathBuf::from);
    #[cfg(not(windows))]
    let base = std::env::var_os("XDG_DATA_HOME")
        .map(PathBuf::from)
        .filter(|path| path.is_absolute())
        .or_else(|| std::env::var_os("HOME").map(|home| PathBuf::from(home).join(".local/share")));
    base.map(|path| path.join("meetingpanel"))
        .unwrap_or_else(|| PathBuf::from("."))
}

/// Portable folder became read-only (or portable -> installer): the
/// fallback root would open empty and look like data loss. Copy the
/// existing storage/ over once, when the fallback has no state yet.
fn migrate_storage_if_needed(exe_dir: &std::path::Path, root: &std::path::Path) -> bool {
    if exe_dir == root
        || root.join("storage/state.json").exists()
        || !exe_dir.join("storage/state.json").exists()
    {
        return false;
    }
    fn copy_dir(from: &std::path::Path, to: &std::path::Path) -> bool {
        if std::fs::create_dir_all(to).is_err() {
            return false;
        }
        let Ok(entries) = std::fs::read_dir(from) else {
            return false;
        };
        entries.flatten().all(|entry| {
            let dest = to.join(entry.file_name());
            if entry.path().is_dir() {
                copy_dir(&entry.path(), &dest)
            } else {
                std::fs::copy(entry.path(), &dest).is_ok()
            }
        })
    }
    copy_dir(&exe_dir.join("storage"), &root.join("storage"))
}

fn resolve_root() -> PathBuf {
    if let Ok(root) = std::env::var("MEETINGPANEL_ROOT") {
        return PathBuf::from(root);
    }
    // AppRoot = folder of the exe (Start-Panel.ps1: Split-Path of the
    // script), never the cwd a shortcut/terminal happened to launch from.
    let exe_dir = std::env::current_exe()
        .ok()
        .and_then(|exe| exe.parent().map(PathBuf::from))
        .unwrap_or_else(|| PathBuf::from("."));
    // Inside an AppImage the exe folder is a read-only mount.
    let writable = std::env::var_os("APPIMAGE").is_none() && dir_writable(&exe_dir);
    let root = choose_root(exe_dir.clone(), writable, user_data_root());
    let _ = std::fs::create_dir_all(&root);
    if migrate_storage_if_needed(&exe_dir, &root) {
        eprintln!(
            "meetingpanel: dados migrados de {} para {}",
            exe_dir.display(),
            root.display()
        );
    }
    root
}

async fn serve(port: u16, autostart_launch: bool) {
    let root = resolve_root();
    // Stale port-busy marker from a previous boot must not accuse this
    // one: clear it now, before the bind that may write a fresh one.
    let _ = std::fs::remove_file(root.join("storage/port-busy.txt"));
    install_log_hook(&root);
    log_line(
        &root,
        &format!(
            "start version={} os={} port={port}",
            env!("CARGO_PKG_VERSION"),
            std::env::consts::OS
        ),
    );
    // Single instance (instance.rs): the OS file lock closes the
    // boot race and the different-port-same-storage hole the health
    // check alone missed. Held until this process exits.
    let _instance_lock = acquire_instance(&root, port, autostart_launch).await;
    sweep_part_files(&root);
    let store = store::Store::load(&root).await;
    // Real autostart state into the status cache; repairs only a stale
    // exe path, never creates/deletes the entry (autostart.rs).
    autostart::reconcile_at_boot(
        store.snapshot().await["settings"]["autostartEnabled"]
            .as_bool()
            .unwrap_or(false),
    );
    // LAN is opt-in (settings.lanEnabled, toggled on the app page; takes
    // effect on restart). MEETINGPANEL_LAN=1/0 overrides for tests/dev.
    let lan_bound = match std::env::var("MEETINGPANEL_LAN").ok().as_deref() {
        Some("1") => true,
        Some("0") => false,
        _ => store.snapshot().await["settings"]["lanEnabled"]
            .as_bool()
            .unwrap_or(false),
    };
    let mdns_bound = lan_bound
        && store.snapshot().await["settings"]["mdnsEnabled"]
            .as_bool()
            .unwrap_or(false)
        && mdns::spawn(port, &root);
    // Pre-compress embedded assets off the request path: the first LAN
    // load used to pay ~125 ms of gzip on tokio workers. Dev checkouts
    // serve the disk copy instead; those misses stay lazy (cached).
    tokio::task::spawn_blocking(|| {
        for name in WebAssets::iter() {
            if let Some(asset) = WebAssets::get(&name) {
                static_assets::warm(&asset.data, static_assets::mime_for(&name));
            }
        }
    });
    let app_state = Arc::new(AppState::new(
        root.clone(),
        port,
        lan_bound,
        mdns_bound,
        store,
    ));
    let app = Router::new()
        .route("/", get(|| async { Redirect::permanent("/panel") }))
        .route("/remote", get(|headers: axum::http::HeaderMap| async move {
            page_asset("remote.html", &headers)
        }))
        .route("/panel", get(|headers: axum::http::HeaderMap| async move {
            page_asset("panel.html", &headers)
        }))
        // Quick guide: single source in docs/guide.html, embedded so it
        // works offline in the exe and on the download site alike.
        .route("/guide", get(|headers: axum::http::HeaderMap| async move {
            static_assets::respond(
                std::borrow::Cow::Borrowed(include_bytes!("../docs/guide.html").as_slice()),
                "text/html; charset=utf-8", StatusCode::OK, &headers)
        }))
        .route("/overlay", get(|headers: axum::http::HeaderMap| async move {
            page_asset("overlay.html", &headers)
        }))
        .route("/app", get(|headers: axum::http::HeaderMap| async move {
            page_asset("app.html", &headers)
        }))
        .route("/favicon.ico", get(icons::favicon))
        .route("/pair", get(|headers: axum::http::HeaderMap| async move {
            page_asset("pair.html", &headers)
        }))
        .route("/icons/{name}", get(icons::icon))
        .route("/api/health", get(health))
        .route("/api/app/status", get(appstatus::status))
        .route("/api/app/focus", post(instance::focus))
        .route("/api/autostart", post(autostart::autostart_post))
        .route("/api/events", get(events::events))
        .route("/api/pair/token", post(pairing::pair_token))
        .route("/api/pair/claim", post(pairing::pair_claim))
        .route("/api/pair/devices", get(pairing::pair_devices))
        .route("/api/session", get(pairing::session_info))
        .route("/api/pair/devices/{id}", axum::routing::delete(pairing::pair_revoke))
        .route("/api/state", get(state).post(update::state_post).layer(DefaultBodyLimit::max(4 * 1024 * 1024)))
        .route("/api/timer", post(ops::timer))
        .route("/api/notification", post(ops::notification))
        .route("/api/speaker", post(ops::speaker))
        .route("/api/video/state", get(ops::video_state))
        .route("/api/video", post(video::video))
        .route("/api/settings", post(update::settings_post).layer(DefaultBodyLimit::max(4 * 1024 * 1024)))
        .route("/api/profiles", post(profiles::profiles_post).layer(DefaultBodyLimit::max(4 * 1024 * 1024)))
        .route("/api/profiles/switch", post(profiles::profiles_switch))
        .route("/api/history", get(history::history_get).post(history::history_post).layer(DefaultBodyLimit::max(4 * 1024 * 1024)))
        .route("/api/backup", get(backup::export))
        .route("/api/backup/restore", post(backup::restore).layer(DefaultBodyLimit::max(32 * 1024 * 1024)))
        .route("/api/backup/undo", post(backup::undo_restore))
        .route("/api/diagnostics", get(backup::diagnostics))
        .route("/api/action", post(action::action))
        .route("/api/rehearsal", post(action::rehearsal))
        .route("/api/cache/prune", post(backup::cache_prune))
        .route("/api/obs/scenes", get(obs::scenes))
        .route("/api/program", post(program::program).layer(DefaultBodyLimit::max(4 * 1024 * 1024)))
        .route("/api/meeting-type", post(program::meeting_type))
        .route("/api/media", post(media::media).layer(DefaultBodyLimit::max(16 * 1024 * 1024)))
        .route("/api/media/upload", post(upload::media_upload).layer(DefaultBodyLimit::max(2 * 1024 * 1024 * 1024)))
        .route("/api/video/upload", post(upload::video_upload).layer(DefaultBodyLimit::max(2 * 1024 * 1024 * 1024)))
        .route("/api/weekend-opening-song", post(media::weekend_opening_song))
        .route("/api/calendar", get(calendar::calendar))
        .route("/api/congregations", get(calendar::congregations))
        .route("/api/languages", get(sources::languages))
        .route("/api/catalog/status", get(sources::catalog_status))
        .route("/api/sources/status", get(sources::sources_status))
        .route("/api/song-catalog", get(sources::song_catalog))
        .route("/api/catalog/refresh", post(sources::catalog_refresh))
        .route("/api/refresh", post(refresh::refresh))
        .route("/api/import-playlist", post(playlist::import_playlist))
        .route("/api/import-playlist/upload", post(playlist::import_playlist_upload).layer(DefaultBodyLimit::max(512 * 1024 * 1024)))
        .route("/api/import-playlist/commit", post(playlist::import_playlist_commit).layer(DefaultBodyLimit::max(16 * 1024 * 1024)))
        .route("/api/preflight", get(preflight::preflight))
        .route("/api/obs/password", post(obs::set_password))
        .route("/api/update/check", get(selfupdate::check))
        .route("/api/update/apply", post(selfupdate::apply))
        .route("/api/shutdown", post(shutdown))
        // Exact route wins over the /cache ServeDir below (see jw_icons_font).
        .route("/cache/shared/runtime/jw-icons-all-ad2eb6a.woff", get(jw_icons_font))
        .nest_service("/cache", ServeDir::new(root.join("cache")))
        .method_not_allowed_fallback(|request: Request| async move {
            method_not_allowed(request.uri().path())
                .unwrap_or_else(|| StatusCode::METHOD_NOT_ALLOWED.into_response())
        })
        .fallback(move |request: Request| {
            // Static assets: the on-disk src/web copy wins in a dev
            // checkout (edit + reload), the embedded copy serves the
            // packaged exe. Both go through static_assets (gzip, strong
            // ETag, no-cache revalidation) instead of ServeDir/no-store.
            let web_root = root.join("src/web");
            let method = request.method().clone();
            let headers = request.headers().clone();
            let url_path = request.uri().path().to_string();
            async move {
                if url_path.starts_with("/api/") {
                    if let Some(response) = method_not_allowed(&url_path) {
                        return response;
                    }
                    return (StatusCode::NOT_FOUND, Json(json!({
                        "ok": false, "code": "notFound", "errorCode": "notFound",
                        "error": "A rota solicitada não existe."
                    }))).into_response();
                }
                if method != axum::http::Method::GET
                    && method != axum::http::Method::HEAD
                {
                    return StatusCode::METHOD_NOT_ALLOWED.into_response();
                }
                if let Some(rel) = static_assets::rel_path(&url_path) {
                    let mime = static_assets::mime_for(&url_path);
                    if let Some(file) = static_assets::disk_file(&web_root, &rel) {
                        if let Ok(bytes) = tokio::fs::read(&file).await {
                            return static_assets::respond(
                                std::borrow::Cow::Owned(bytes), mime,
                                StatusCode::OK, &headers);
                        }
                    }
                    let key = rel.iter()
                        .map(|part| part.to_string_lossy())
                        .collect::<Vec<_>>().join("/");
                    if let Some(asset) = WebAssets::get(&key) {
                        return static_assets::respond(
                            asset.data, mime, StatusCode::OK, &headers);
                    }
                }
                // PS1 Send-NotFoundResponse: the styled 404 page.
                match WebAssets::get("not-found.html") {
                    Some(page) => static_assets::respond(
                        page.data, "text/html; charset=utf-8",
                        StatusCode::NOT_FOUND, &headers),
                    None => (StatusCode::NOT_FOUND, "Recurso não encontrado.")
                        .into_response(),
                }
            }
        })
        // SEC-03: /cache is media-only (see cache_path_allowed). Inside
        // the auth layer, so unpaired devices still get 401 first.
        .layer(axum::middleware::from_fn(|request: Request, next: axum::middleware::Next| async move {
            let path = request.uri().path();
            if path.starts_with("/cache/") && !cache_path_allowed(path) {
                return StatusCode::NOT_FOUND.into_response();
            }
            let svg = is_svg_path(path);
            let mut response = next.run(request).await;
            if svg {
                // An official SVG opened as a document must not run
                // script in this origin; as <img> it never could.
                response.headers_mut().insert(
                    "content-security-policy",
                    "sandbox".parse().unwrap(),
                );
            }
            response
        }))
        .layer(axum::middleware::from_fn_with_state(app_state.clone(), auth_middleware))
        .layer(axum::middleware::from_fn(|request: Request, next: axum::middleware::Next| async move {
            let cache_path = request.uri().path().starts_with("/cache/");
            let req_path = request.uri().path().to_string();
            let mut response = next.run(request).await;
            let status = response.status();
            let headers = response.headers_mut();
            headers.insert("x-content-type-options", "nosniff".parse().unwrap());
            headers.insert("referrer-policy", "no-referrer".parse().unwrap());
            headers.insert("permissions-policy",
                "camera=(), microphone=(), geolocation=()".parse().unwrap());
            // SEC-04 (partial): panel/overlay must stay frameable (OBS
            // custom dock / browser source), so frame-ancestors 'none'
            // covers only the surfaces never legitimately framed and
            // the JSON API. Strict CSP waits for inline removal (3.0).
            if req_path.starts_with("/api/")
                || matches!(req_path.as_str(),
                    "/pair" | "/pair.html" | "/app" | "/app.html"
                    | "/remote" | "/remote.html")
            {
                headers.insert("content-security-policy",
                    "frame-ancestors 'none'".parse().unwrap());
                headers.insert("x-frame-options", "DENY".parse().unwrap());
            }
            if cache_path {
                // Only a real 200 file may be cached: a 404/206/5xx under
                // /cache/ cached for an hour would keep serving the error
                // after the file lands.
                headers.insert("cache-control",
                    cache_control_for(status).parse().unwrap());
            } else if !headers.contains_key("cache-control") {
                headers.insert("cache-control", "no-store".parse().unwrap());
            }
            response
        }))
        // SEC-02: small default body limit; the routes that legitimately
        // carry more (backup restore, media data URL, playlist commit,
        // streaming uploads with their own caps) raise it per route.
        .layer(DefaultBodyLimit::max(1024 * 1024))
        .with_state(app_state.clone());
    tokio::spawn(ops::timer_tick(app_state.clone()));
    keepawake::spawn(app_state.clone());
    backup::spawn_auto_backup(app_state.clone());
    // WOL catalog: background auto-refresh when missing/stale; fresh
    // catalog or mode off means zero network and boot never waits.
    sources::spawn_catalog_auto_refresh(app_state.clone());
    let addr = if lan_bound {
        SocketAddr::from(([0, 0, 0, 0], port))
    } else {
        SocketAddr::from(([127, 0, 0, 1], port))
    };
    log_line(
        &app_state.root,
        &format!(
            "Meeting Panel (Rust) em http://127.0.0.1:{port}/panel{}",
            if lan_bound {
                " (rede local ligada: aparelhos pareados podem entrar)"
            } else {
                ""
            }
        ),
    );
    // Self-update restart: the old process exits ~600 ms after spawning us,
    // so retry the bind briefly instead of panicking on the busy port.
    let listener = {
        // Self-update restart retries briefly (old process exiting);
        // a port held by another program is a clear, final error —
        // never a panic, never a tray window waiting on health forever.
        // The marker file lets the tray shell show the reason and exit.
        let mut attempt = 0;
        loop {
            match tokio::net::TcpListener::bind(addr).await {
                Ok(listener) => break listener,
                Err(_) if attempt < 50 => {
                    attempt += 1;
                    tokio::time::sleep(std::time::Duration::from_millis(200)).await;
                }
                Err(e) => {
                    let message = port_busy_message(port);
                    log_line(&app_state.root, &format!("{message} ({e})"));
                    eprintln!("meetingpanel: {message}");
                    let _ = std::fs::write(app_state.root.join("storage/port-busy.txt"), &message);
                    std::process::exit(2);
                }
            }
        }
    };
    // Windows with tray: the app window is the front door, no browser
    // tab on top of it. Elsewhere (and MEETINGPANEL_NO_TRAY) the panel
    // opens in the browser like the PS1 menu did.
    if !autostart_launch {
        #[cfg(windows)]
        if std::env::var_os("MEETINGPANEL_NO_TRAY").is_some() {
            open_browser(port);
        }
        #[cfg(not(windows))]
        open_browser(port);
    }
    // Bound and about to serve: if this boot came from a self-update, the
    // new version proved itself — clear the `.old.exe` rollback copy.
    selfupdate::cleanup_after_update();
    axum::serve(
        listener,
        app.into_make_service_with_connect_info::<std::net::SocketAddr>(),
    )
    .await
    .expect("serve");
}

/// SEC-10b: strict Origin/Referer authority check. Only http(s),
/// no userinfo (a "@" would make the real host the part after it),
/// authority compared whole (host:port, case-insensitive) to Host.
fn origin_same_host(value: &str, host: &str) -> bool {
    let Some(rest) = value
        .strip_prefix("http://")
        .or_else(|| value.strip_prefix("https://"))
    else {
        return false;
    };
    let authority = rest.split(['/', '?', '#']).next().unwrap_or("");
    !authority.is_empty() && !authority.contains('@') && authority.eq_ignore_ascii_case(host.trim())
}

/// LAN access control (auth.rs): loopback keeps full access; remote
/// clients need the LAN opt-in plus a paired session, by role.
async fn auth_middleware(
    State(app): State<Arc<AppState>>,
    mut request: Request,
    next: axum::middleware::Next,
) -> axum::response::Response {
    let client_is_loopback = request
        .extensions()
        .get::<axum::extract::ConnectInfo<SocketAddr>>()
        .is_some_and(|info| info.0.ip().is_loopback());
    let headers = request.headers();
    let header = |name: &str| headers.get(name).and_then(|v| v.to_str().ok());
    let host = header("host").unwrap_or("").to_string();
    let session = if client_is_loopback {
        None
    } else {
        auth::session_token(header("cookie"), header("authorization"))
    };
    let role = session
        .as_deref()
        .and_then(|token| pairing::authenticate(&app, token))
        .and_then(|device| device["role"].as_str().map(str::to_string));
    let csrf_signal = header("x-meetingpanel-action").is_some()
        || header("content-type").is_some_and(is_json_content_type);
    let origin_ok = match header("origin").or_else(|| header("referer")) {
        None => true,
        Some(value) => origin_same_host(value, &host),
    };
    let info = auth::RequestInfo {
        method: request.method().as_str(),
        path: request.uri().path(),
        client_is_loopback,
        lan_bound: app.lan_bound,
        host: &host,
        role: role.as_deref(),
        csrf_signal,
        origin_ok,
        // Panel/app same-origin fetch/XHR always carries a loopback
        // Origin; app calls also send X-MeetingPanel-Action.
        local_csrf_ok: selfupdate::csrf_ok(headers),
        accept_html: header("accept").is_some_and(|v| v.contains("text/html")),
        sec_fetch_cross_site: header("sec-fetch-site")
            .is_some_and(|v| v.trim().eq_ignore_ascii_case("cross-site")),
    };
    match auth::authorize(&info) {
        auth::Access::Allow => {
            // Snapshot consumers (/api/state, /api/events) read this to
            // decide full vs. reduced projection for the paired role.
            request
                .extensions_mut()
                .insert(auth::snapshot_access(client_is_loopback, role.as_deref()));
            request
                .extensions_mut()
                .insert(auth::RemoteClient(!client_is_loopback));
            if let Some(token) = session {
                request.extensions_mut().insert(auth::SessionToken(token));
            }
            next.run(request).await
        }
        auth::Access::Redirect(location) => (
            StatusCode::FOUND,
            [
                (axum::http::header::LOCATION, location),
                (axum::http::header::CACHE_CONTROL, "no-store"),
            ],
        )
            .into_response(),
        auth::Access::Deny(status, code, message) => (
            StatusCode::from_u16(status).unwrap_or(StatusCode::FORBIDDEN),
            Json(json!({"ok": false, "error": message, "errorCode": code})),
        )
            .into_response(),
    }
}

/// Remove orphaned partial downloads from a previous crash/close.
/// Exception: cache/shared/media/*.part is the resumable official-video
/// download (download.rs Range resume) — keeping it lets a restart
/// continue instead of re-downloading a large video from zero. It is
/// bounded by the download size cap and the cache quota/prune.
fn sweep_part_files(root: &std::path::Path) {
    fn walk(dir: &std::path::Path, depth: usize) {
        if depth > 6 {
            return;
        }
        let Ok(entries) = std::fs::read_dir(dir) else {
            return;
        };
        for entry in entries.flatten() {
            let path = entry.path();
            if path.is_dir() {
                walk(&path, depth + 1);
            } else if path
                .file_name()
                .and_then(|n| n.to_str())
                .is_some_and(|n| n.contains(".part"))
                && !path
                    .parent()
                    .is_some_and(|parent| parent.ends_with("cache/shared/media"))
            {
                let _ = std::fs::remove_file(&path);
            }
        }
    }
    walk(&root.join("cache"), 0);
    walk(&root.join("storage"), 0);
}

/// Append one line to storage/meetingpanel.log (and stdout when a console
/// exists), rotating at 1 MiB to meetingpanel.log.1 (one generation kept).
pub(crate) fn log_line(root: &std::path::Path, message: &str) {
    println!("{message}");
    let dir = root.join("storage");
    let _ = std::fs::create_dir_all(&dir);
    let path = dir.join("meetingpanel.log");
    if std::fs::metadata(&path).map(|m| m.len()).unwrap_or(0) >= 1024 * 1024 {
        let _ = std::fs::rename(&path, dir.join("meetingpanel.log.1"));
    }
    use std::io::Write;
    if let Ok(mut file) = std::fs::OpenOptions::new()
        .create(true)
        .append(true)
        .open(&path)
    {
        let _ = writeln!(
            file,
            "[{}] {message}",
            crate::clock::now().strftime("%Y-%m-%d %H:%M:%S")
        );
    }
}

/// Panics land in the log file too — with no console window they would
/// otherwise vanish (the lower-thirds crash was only visible in a terminal).
fn install_log_hook(root: &std::path::Path) {
    let root = root.to_path_buf();
    let previous = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        log_line(&root, &format!("panic: {info}"));
        previous(info);
    }));
}

/// Open the panel in the default browser, like the PS1 menu option [1] —
/// automatic here since there is no console menu. Opt out with
/// MEETINGPANEL_NO_BROWSER=1 (tests, CI, self-update restart).
pub(crate) fn open_browser(port: u16) {
    if std::env::var_os("MEETINGPANEL_NO_BROWSER").is_some() {
        return;
    }
    open_url(&format!("http://127.0.0.1:{port}/panel"));
}

/// Abre uma URL local no navegador padrão (janela nativa/supervisor).
pub(crate) fn open_url(url: &str) {
    let url = url.to_string();
    #[cfg(windows)]
    let _ = std::process::Command::new("cmd")
        .args(["/C", "start", "", &url])
        .spawn();
    #[cfg(target_os = "macos")]
    let _ = std::process::Command::new("open").arg(&url).spawn();
    #[cfg(all(unix, not(target_os = "macos")))]
    let _ = std::process::Command::new("xdg-open").arg(&url).spawn();
    // Neither Windows nor Unix: no opener, and `url` would be unused.
    #[cfg(not(any(windows, unix)))]
    let _ = &url;
}

/// Cache-Control for /cache/* responses: cacheable only on 200.
fn cache_control_for(status: StatusCode) -> &'static str {
    if status == StatusCode::OK {
        "public, max-age=3600"
    } else {
        "no-store"
    }
}

#[cfg(test)]
mod tests {
    use super::{
        cache_control_for, cache_path_allowed, choose_root, error_code, is_json_content_type,
        is_svg_path, jw_icons_font_response, launch_mode, migrate_storage_if_needed,
        sweep_part_files, LaunchMode,
    };
    use axum::http::StatusCode;
    use std::path::PathBuf;

    #[test]
    pub(crate) fn port_busy_message_is_plain() {
        let message = super::port_busy_message(9387);
        assert!(message.contains("Porta 9387 ocupada por outro programa"));
    }

    #[test]
    fn json_content_type_is_exact_essence_not_substring() {
        // SEC-01: simple-request smuggling must not count as JSON.
        assert!(is_json_content_type("application/json"));
        assert!(is_json_content_type("application/json; charset=utf-8"));
        assert!(is_json_content_type(" Application/JSON ; charset=utf-8"));
        assert!(!is_json_content_type("text/plain; application/json"));
        assert!(!is_json_content_type("text/plain"));
        assert!(!is_json_content_type("application/jsonx"));
        assert!(!is_json_content_type("application/x-json"));
        assert!(!is_json_content_type(""));
    }

    #[test]
    fn api_route_table_covers_pair_device_delete() {
        // SEC-10a parity: DELETE /api/pair/devices/{id} is in the table.
        assert_eq!(
            super::api_route("/api/pair/devices/abc123"),
            Some(&["DELETE"][..])
        );
        assert_eq!(super::api_route("/api/pair/devices"), Some(&["GET"][..]));
        assert_eq!(super::api_route("/api/pair/devices/"), None);
        assert_eq!(super::api_route("/api/pair/devices/a/b"), None);
        assert!(super::method_not_allowed("/api/pair/devices/abc").is_some());
    }

    #[test]
    fn origin_same_host_is_strict() {
        assert!(super::origin_same_host(
            "http://192.168.0.2:9387",
            "192.168.0.2:9387"
        ));
        assert!(super::origin_same_host(
            "http://127.0.0.1:9387/panel",
            "127.0.0.1:9387"
        ));
        assert!(!super::origin_same_host(
            "http://127.0.0.1:9387@evil.example",
            "127.0.0.1:9387"
        ));
        assert!(!super::origin_same_host(
            "http://evil.example",
            "127.0.0.1:9387"
        ));
        assert!(!super::origin_same_host("null", "127.0.0.1:9387"));
        assert!(!super::origin_same_host(
            "//127.0.0.1:9387",
            "127.0.0.1:9387"
        ));
        assert!(!super::origin_same_host(
            "http://127.0.0.1:9387.evil.example",
            "127.0.0.1:9387"
        ));
    }

    #[test]
    fn cache_serves_media_extensions_only() {
        // SEC-03 allowlist: media/font kinds pass, everything else in
        // the cache tree (sidecars, partials, pages) is a 404.
        for path in [
            "/cache/shared/media/abc-video.mp4",
            "/cache/external/manual/foto.JPG",
            "/cache/external/week-2026-51/pt/midweek/manual/custom-part-x.webp",
            "/cache/shared/runtime/jw-icons-all-ad2eb6a.woff",
            "/cache/shared/images/icone.svg",
            "/cache/shared/media/cantico.m4a",
        ] {
            assert!(cache_path_allowed(path), "{path}");
        }
        for path in [
            "/cache/shared/media/abc-video.mp4.json",
            "/cache/shared/media/abc-video.mp4.part",
            "/cache/week-2026-51.json",
            "/cache/external/manual/index.html",
            "/cache/external/manual/sem-extensao",
            "/cache/external/manual/.jpg",
            "/cache/",
            "/cache",
            "/storage/state.json",
            // Percent-encoded extension is judged decoded.
            "/cache/shared/media/abc%2ejson",
            "/cache/shared/media/abc.json%00.jpg",
        ] {
            assert!(!cache_path_allowed(path), "{path}");
        }
        assert!(cache_path_allowed("/cache/shared/media/foto%2Ejpg"));
    }

    #[test]
    fn svg_csp_judges_decoded_path() {
        assert!(is_svg_path("/cache/shared/images/icone.svg"));
        assert!(is_svg_path("/cache/shared/images/icone%2Esvg"));
        assert!(is_svg_path("/cache/shared/images/icone%2esvg"));
        assert!(is_svg_path("/vendor/plyr/plyr.SVG"));
        assert!(!is_svg_path("/cache/shared/media/foto%2Ejpg"));
        assert!(!is_svg_path("/cache/shared/images/icone.svg.json"));
        assert!(!is_svg_path("/panel"));
    }

    #[test]
    fn cache_control_only_on_200() {
        assert_eq!(cache_control_for(StatusCode::OK), "public, max-age=3600");
        for status in [
            StatusCode::PARTIAL_CONTENT,
            StatusCode::NOT_FOUND,
            StatusCode::NOT_MODIFIED,
            StatusCode::NO_CONTENT,
            StatusCode::INTERNAL_SERVER_ERROR,
        ] {
            assert_eq!(cache_control_for(status), "no-store", "{status}");
        }
    }

    #[test]
    fn sweep_keeps_resumable_download_part_only() {
        let root = std::env::temp_dir().join(format!("mp-sweep-{}", std::process::id()));
        let media = root.join("cache/shared/media");
        let external = root.join("cache/external/manual");
        std::fs::create_dir_all(&media).unwrap();
        std::fs::create_dir_all(&external).unwrap();
        std::fs::write(media.join("abc-video.mp4.part"), b"partial").unwrap();
        std::fs::write(media.join("abc-video.mp4"), b"done").unwrap();
        std::fs::write(external.join("upload.mp4.part"), b"orphan").unwrap();
        sweep_part_files(&root);
        assert!(
            media.join("abc-video.mp4.part").is_file(),
            "resume .part kept"
        );
        assert!(media.join("abc-video.mp4").is_file());
        assert!(
            !external.join("upload.mp4.part").exists(),
            "orphan .part swept"
        );
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn jw_icons_font_absent_or_corrupt_is_204_never_404() {
        // Clean/offline install: no cached font yet, overlay falls back.
        assert_eq!(
            jw_icons_font_response(None).status(),
            StatusCode::NO_CONTENT
        );
        assert_eq!(
            jw_icons_font_response(Some(b"<html>".to_vec())).status(),
            StatusCode::NO_CONTENT
        );
        // Minimal intact WOFF: 44-byte header, length field == file size.
        let mut font = vec![0u8; 44];
        font[..4].copy_from_slice(b"wOFF");
        font[8..12].copy_from_slice(&44u32.to_be_bytes());
        let ok = jw_icons_font_response(Some(font.clone()));
        assert_eq!(ok.status(), StatusCode::OK);
        assert_eq!(ok.headers()[axum::http::header::CONTENT_TYPE], "font/woff");
        // Truncated download: header promises more than the file holds —
        // must not be served (and cached) as a valid font.
        let mut truncated = font.clone();
        truncated[8..12].copy_from_slice(&4096u32.to_be_bytes());
        assert_eq!(
            jw_icons_font_response(Some(truncated)).status(),
            StatusCode::NO_CONTENT
        );
        // Length smaller than the file, and a header cut short: also 204.
        let mut padded = font.clone();
        padded.extend_from_slice(b"extra");
        assert_eq!(
            jw_icons_font_response(Some(padded)).status(),
            StatusCode::NO_CONTENT
        );
        assert_eq!(
            jw_icons_font_response(Some(font[..20].to_vec())).status(),
            StatusCode::NO_CONTENT
        );
    }

    #[test]
    fn root_portable_when_writable_fallback_when_not() {
        let exe_dir = PathBuf::from("/opt/meetingpanel");
        let fallback = PathBuf::from("/home/user/.local/share/meetingpanel");
        assert_eq!(
            choose_root(exe_dir.clone(), true, fallback.clone()),
            exe_dir
        );
        assert_eq!(choose_root(exe_dir, false, fallback.clone()), fallback);
    }

    #[test]
    fn storage_migrates_to_empty_fallback_only() {
        let base = std::env::temp_dir().join(format!("mp-root-{}", std::process::id()));
        let exe = base.join("exe");
        let root = base.join("fallback");
        std::fs::create_dir_all(exe.join("storage/runtime")).unwrap();
        std::fs::write(exe.join("storage/state.json"), "{}").unwrap();
        assert!(migrate_storage_if_needed(&exe, &root));
        assert!(root.join("storage/state.json").exists());
        // Second boot: fallback already has state, never overwrite.
        std::fs::write(root.join("storage/state.json"), "{\"keep\":1}").unwrap();
        assert!(!migrate_storage_if_needed(&exe, &root));
        assert_eq!(
            std::fs::read_to_string(root.join("storage/state.json")).unwrap(),
            "{\"keep\":1}"
        );
        let _ = std::fs::remove_dir_all(&base);
    }

    #[test]
    fn error_code_maps_ps1_messages() {
        assert_eq!(error_code("Semana ISO inválida."), "invalidWeek");
        assert_eq!(
            error_code("O servidor remoto retornou um erro: (404) Não Localizado."),
            "remoteNotFound"
        );
        assert_eq!(
            error_code("Nenhuma rota oficial respondeu."),
            "sourceUnavailable"
        );
        assert_eq!(error_code("Selecione uma mídia válida."), "mediaInvalid");
        assert_eq!(
            error_code("Comando de vídeo inválido."),
            "invalidVideoCommand"
        );
        assert_eq!(
            error_code("Nenhum vídeo foi selecionado."),
            "noVideoSelected"
        );
        assert_eq!(error_code("Outra coisa."), "");
        // Hard-media failures get stable codes so EN shows plain language,
        // not the generic server error (i18n media* keys).
        assert_eq!(error_code("A imagem deve ter até 128 MB."), "mediaTooLarge");
        assert_eq!(error_code("O arquivo deve ter até 2 GB."), "mediaTooLarge");
        assert_eq!(
            error_code("A assinatura do arquivo não corresponde a uma imagem."),
            "mediaCorrupt"
        );
        assert_eq!(error_code("O arquivo enviado está vazio."), "mediaCorrupt");
        assert_eq!(
            error_code("A URL da imagem deve usar HTTPS."),
            "mediaLinkInvalid"
        );
        assert_eq!(
            error_code("Não foi possível baixar uma imagem válida da URL informada."),
            "mediaDownloadFailed"
        );
        assert_eq!(
            error_code("Use vídeo MP4, M4V, WebM, Ogg ou imagem JPG, PNG, WebP."),
            "mediaTypeUnsupported"
        );
    }
    #[test]
    fn launch_mode_native_is_default_webview_is_explicit_fallback() {
        let args = |flags: &[&str]| flags.iter().map(|f| f.to_string()).collect::<Vec<_>>();
        // Sem flag, com display: janela nativa (nunca WebView).
        assert_eq!(launch_mode(&args(&[]), false, true), LaunchMode::Native);
        assert_eq!(
            launch_mode(&args(&["--autostart"]), false, true),
            LaunchMode::Native
        );
        assert_eq!(
            launch_mode(&args(&["--native"]), false, false),
            LaunchMode::Native
        );
        // Fallbacks explícitos.
        assert_eq!(
            launch_mode(&args(&["--webview"]), false, true),
            LaunchMode::WebView
        );
        assert_eq!(
            launch_mode(&args(&["--server"]), false, true),
            LaunchMode::ServerOnly
        );
        assert_eq!(
            launch_mode(&args(&["--supervisor"]), false, true),
            LaunchMode::HeadlessSupervisor
        );
        // Health-check/CI (NO_TRAY) e Linux sem display: só servidor.
        assert_eq!(launch_mode(&args(&[]), true, true), LaunchMode::ServerOnly);
        assert_eq!(
            launch_mode(&args(&[]), false, false),
            LaunchMode::ServerOnly
        );
        assert_eq!(
            launch_mode(&args(&["--server-child"]), false, true),
            LaunchMode::ServerChild
        );
    }
}
