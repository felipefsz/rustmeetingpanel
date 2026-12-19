//! Opt-in "start with the system" (off by default, never enabled by the
//! installer or by a backup restore). Windows: HKCU Run value written
//! through `reg.exe` (zero new dependencies, no unsafe). Linux: XDG
//! autostart `.desktop` file. Other systems report `supported: false`.
//!
//! `settings.autostartEnabled` is the desired state; the real state is
//! probed at boot and after every toggle and cached for
//! `/api/app/status`. Boot reconciliation is conservative: a stale path
//! (exe moved) is rewritten when the desired state is on, but a missing
//! entry is never recreated and an entry the user removed/disabled in
//! the OS stays removed/disabled — the app page shows the divergence
//! and the operator decides. The entry always launches with
//! `--autostart`, which starts only the tray/server (no window, no
//! browser).

use crate::AppState;
use axum::{
    body::Bytes,
    extract::State,
    http::{HeaderMap, StatusCode},
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex, OnceLock};

pub const FLAG: &str = "--autostart";

pub fn supported() -> bool {
    cfg!(windows) || cfg!(target_os = "linux")
}

/// Real state as last probed (boot reconcile + toggles). The status
/// poll must not spawn `reg.exe`/read the desktop file every 5 s.
fn cache() -> &'static Mutex<Option<bool>> {
    static CACHE: OnceLock<Mutex<Option<bool>>> = OnceLock::new();
    CACHE.get_or_init(|| Mutex::new(None))
}

pub fn cached_active() -> bool {
    cache()
        .lock()
        .map(|value| value.unwrap_or(false))
        .unwrap_or(false)
}

fn set_cached(active: bool) {
    if let Ok(mut value) = cache().lock() {
        *value = Some(active);
    }
}

/// The binary the entry must launch. Inside an AppImage `current_exe`
/// is the ephemeral mount; `APPIMAGE` is the file the user keeps.
fn exe_path() -> Result<PathBuf, String> {
    #[cfg(target_os = "linux")]
    if let Some(appimage) = std::env::var_os("APPIMAGE").filter(|v| !v.is_empty()) {
        return Ok(PathBuf::from(appimage));
    }
    std::env::current_exe()
        .map_err(|_| "Não foi possível localizar o executável do Meeting Panel.".to_string())
}

#[cfg(any(windows, target_os = "linux", test))]
fn exe_string(exe: &Path) -> Result<String, String> {
    let text = exe.to_string_lossy().into_owned();
    if text.is_empty() || text.contains(['\n', '\r']) {
        return Err("Caminho do executável inválido para a inicialização automática.".into());
    }
    Ok(text)
}

/// Windows Run value: quoted exe + flag.
#[cfg(any(windows, test))]
fn command_value(exe: &Path) -> Result<String, String> {
    Ok(format!("\"{}\" {FLAG}", exe_string(exe)?))
}

/// Desktop Entry `Exec` value: the argument is double-quoted and the
/// reserved characters `"`, `` ` ``, `$`, `\` are backslash-escaped
/// inside the quotes; `%` is doubled so it is not read as a field code.
#[cfg(any(target_os = "linux", test))]
fn desktop_exec(exe: &Path) -> Result<String, String> {
    let raw = exe_string(exe)?;
    let mut escaped = String::with_capacity(raw.len() + 16);
    for ch in raw.chars() {
        match ch {
            '"' | '`' | '$' | '\\' => {
                escaped.push('\\');
                escaped.push(ch);
            }
            '%' => escaped.push_str("%%"),
            _ => escaped.push(ch),
        }
    }
    Ok(format!("\"{escaped}\" {FLAG}"))
}

#[cfg(any(target_os = "linux", test))]
fn desktop_content(exe: &Path) -> Result<String, String> {
    Ok(format!(
        "[Desktop Entry]\n\
         Type=Application\n\
         Name=Meeting Panel\n\
         Comment=Local meeting panel for OBS Studio\n\
         Exec={}\n\
         Terminal=false\n\
         X-GNOME-Autostart-enabled=true\n",
        desktop_exec(exe)?
    ))
}

struct Probe {
    /// Stored command (Windows Run value / Linux Exec line), if readable.
    value: Option<String>,
    /// Will actually launch this exe at logon.
    active: bool,
    /// Entry exists but the user turned it off in the OS
    /// (StartupApproved / Hidden / X-GNOME-Autostart-enabled=false).
    /// Reconciliation must never reactivate it, stale path or not.
    disabled: bool,
}

impl Probe {
    fn absent() -> Self {
        Self {
            value: None,
            active: false,
            disabled: false,
        }
    }
}

/// Boot reconciliation decision (pure): only a present-but-stale entry
/// with desired=on is rewritten. Missing entry, OS-disabled entry and
/// desired=off are all left exactly as the user/OS left them.
#[derive(Debug, PartialEq, Eq)]
enum Reconcile {
    Nothing,
    RewriteStale,
}

fn reconcile_action(
    desired: bool,
    stored: Option<&str>,
    expected: &str,
    disabled_in_os: bool,
) -> Reconcile {
    match stored {
        Some(value) if desired && !disabled_in_os && value != expected => Reconcile::RewriteStale,
        _ => Reconcile::Nothing,
    }
}

// ---------------------------------------------------------------- Linux

#[cfg(any(target_os = "linux", test))]
fn linux_entry_path(config_home: Option<PathBuf>, home: Option<PathBuf>) -> Option<PathBuf> {
    let base = config_home
        .filter(|path| path.is_absolute())
        .or_else(|| home.map(|home| home.join(".config")))?;
    Some(base.join("autostart").join("meetingpanel.desktop"))
}

#[cfg(target_os = "linux")]
fn entry_path() -> Result<PathBuf, String> {
    linux_entry_path(
        std::env::var_os("XDG_CONFIG_HOME").map(PathBuf::from),
        std::env::var_os("HOME").map(PathBuf::from),
    )
    .ok_or_else(|| "Não foi possível localizar a pasta de configuração do usuário.".to_string())
}

/// Parse the keys that decide whether a desktop entry launches.
#[cfg(any(target_os = "linux", test))]
fn parse_desktop(content: &str) -> (Option<String>, bool) {
    let mut exec = None;
    let mut enabled = true;
    for line in content.lines() {
        let Some((key, value)) = line.split_once('=') else {
            continue;
        };
        match key.trim() {
            "Exec" => exec = Some(value.trim().to_string()),
            "X-GNOME-Autostart-enabled" | "Hidden" => {
                let off = value.trim().eq_ignore_ascii_case("false");
                let hidden = value.trim().eq_ignore_ascii_case("true");
                if (key.trim() == "X-GNOME-Autostart-enabled" && off)
                    || (key.trim() == "Hidden" && hidden)
                {
                    enabled = false;
                }
            }
            _ => {}
        }
    }
    (exec, enabled)
}

#[cfg(any(target_os = "linux", test))]
fn linux_probe_at(path: &Path, exe: &Path) -> Probe {
    let Ok(content) = std::fs::read_to_string(path) else {
        return Probe::absent();
    };
    let (exec, enabled) = parse_desktop(&content);
    let active = enabled
        && desktop_exec(exe).is_ok_and(|expected| exec.as_deref() == Some(expected.as_str()));
    Probe {
        value: exec,
        active,
        disabled: !enabled,
    }
}

#[cfg(any(target_os = "linux", test))]
fn linux_enable_at(path: &Path, exe: &Path) -> Result<(), String> {
    let content = desktop_content(exe)?;
    let dir = path.parent().ok_or("Caminho de inicialização inválido.")?;
    std::fs::create_dir_all(dir)
        .map_err(|_| "Não foi possível criar a pasta de inicialização automática.".to_string())?;
    // Temp + rename in the same folder: a crash mid-write must not
    // leave a half-written entry that launches nothing (or worse).
    // Unique per process+call so concurrent toggles never share a temp.
    static SEQ: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    let seq = SEQ.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    let tmp = dir.join(format!(
        ".meetingpanel.desktop.{}.{seq}.tmp",
        std::process::id()
    ));
    let result = std::fs::write(&tmp, content).and_then(|()| std::fs::rename(&tmp, path));
    if result.is_err() {
        let _ = std::fs::remove_file(&tmp);
    }
    result.map_err(|_| "Não foi possível gravar a inicialização automática.".to_string())
}

#[cfg(any(target_os = "linux", test))]
fn linux_disable_at(path: &Path) -> Result<(), String> {
    match std::fs::remove_file(path) {
        Ok(()) => Ok(()),
        Err(error) if error.kind() == std::io::ErrorKind::NotFound => Ok(()),
        Err(_) => Err("Não foi possível remover a inicialização automática.".into()),
    }
}

// -------------------------------------------------------------- Windows

#[cfg(windows)]
const RUN_KEY: &str = r"HKCU\Software\Microsoft\Windows\CurrentVersion\Run";
#[cfg(windows)]
const APPROVED_KEY: &str =
    r"HKCU\Software\Microsoft\Windows\CurrentVersion\Explorer\StartupApproved\Run";
#[cfg(any(windows, test))]
const VALUE_NAME: &str = "MeetingPanel";

/// Value data from `reg query <key> /v MeetingPanel` output, e.g.
/// `    MeetingPanel    REG_SZ    "C:\...\meetingpanel.exe" --autostart`.
#[cfg(any(windows, test))]
fn parse_reg_query(output: &str) -> Option<String> {
    for line in output.lines() {
        let line = line.trim();
        let Some(rest) = line.strip_prefix(VALUE_NAME) else {
            continue;
        };
        let rest = rest.trim_start();
        for kind in ["REG_SZ", "REG_EXPAND_SZ", "REG_BINARY"] {
            if let Some(data) = rest.strip_prefix(kind) {
                return Some(data.trim().to_string());
            }
        }
    }
    None
}

/// StartupApproved payload: first byte 0x02 = enabled, 0x03 = disabled
/// by the user in Task Manager/Settings (0x06/0x07 are the same pair
/// written by some Windows builds). Absent value = enabled.
#[cfg(any(windows, test))]
fn approved_disabled(data: Option<&str>) -> bool {
    let Some(data) = data else { return false };
    let hex: String = data.chars().filter(|c| c.is_ascii_hexdigit()).collect();
    u8::from_str_radix(hex.get(..2).unwrap_or(""), 16).is_ok_and(|first| first % 2 == 1)
}

/// `reg.exe` writes redirected stdout in the OEM codepage (CP850 on
/// pt-BR Windows), not UTF-8: an accented user folder ("José",
/// "Reunião") would never match the expected UTF-8 path and the probe
/// would report inactive/stale forever. Valid UTF-8 (or pure ASCII)
/// passes through; anything else is decoded as CP850.
#[cfg(any(windows, test))]
fn decode_reg_output(bytes: &[u8]) -> String {
    if let Ok(text) = std::str::from_utf8(bytes) {
        return text.to_string();
    }
    // CP850 high half (0x80..=0xFF), Latin range included.
    const HIGH: [char; 128] = [
        '\u{c7}', '\u{fc}', '\u{e9}', '\u{e2}', '\u{e4}', '\u{e0}', '\u{e5}', '\u{e7}', '\u{ea}',
        '\u{eb}', '\u{e8}', '\u{ef}', '\u{ee}', '\u{ec}', '\u{c4}', '\u{c5}', '\u{c9}', '\u{e6}',
        '\u{c6}', '\u{f4}', '\u{f6}', '\u{f2}', '\u{fb}', '\u{f9}', '\u{ff}', '\u{d6}', '\u{dc}',
        '\u{f8}', '\u{a3}', '\u{d8}', '\u{d7}', '\u{192}', '\u{e1}', '\u{ed}', '\u{f3}', '\u{fa}',
        '\u{f1}', '\u{d1}', '\u{aa}', '\u{ba}', '\u{bf}', '\u{ae}', '\u{ac}', '\u{bd}', '\u{bc}',
        '\u{a1}', '\u{ab}', '\u{bb}', '\u{2591}', '\u{2592}', '\u{2593}', '\u{2502}', '\u{2524}',
        '\u{c1}', '\u{c2}', '\u{c0}', '\u{a9}', '\u{2563}', '\u{2551}', '\u{2557}', '\u{255d}',
        '\u{a2}', '\u{a5}', '\u{2510}', '\u{2514}', '\u{2534}', '\u{252c}', '\u{251c}', '\u{2500}',
        '\u{253c}', '\u{e3}', '\u{c3}', '\u{255a}', '\u{2554}', '\u{2569}', '\u{2566}', '\u{2560}',
        '\u{2550}', '\u{256c}', '\u{a4}', '\u{f0}', '\u{d0}', '\u{ca}', '\u{cb}', '\u{c8}',
        '\u{131}', '\u{cd}', '\u{ce}', '\u{cf}', '\u{2518}', '\u{250c}', '\u{2588}', '\u{2584}',
        '\u{a6}', '\u{cc}', '\u{2580}', '\u{d3}', '\u{df}', '\u{d4}', '\u{d2}', '\u{f5}', '\u{d5}',
        '\u{b5}', '\u{fe}', '\u{de}', '\u{da}', '\u{db}', '\u{d9}', '\u{fd}', '\u{dd}', '\u{af}',
        '\u{b4}', '\u{ad}', '\u{b1}', '\u{2017}', '\u{be}', '\u{b6}', '\u{a7}', '\u{f7}', '\u{b8}',
        '\u{b0}', '\u{a8}', '\u{b7}', '\u{b9}', '\u{b3}', '\u{b2}', '\u{25a0}', '\u{a0}',
    ];
    bytes
        .iter()
        .map(|&byte| match byte {
            0x00..=0x7F => byte as char,
            _ => HIGH[(byte - 0x80) as usize],
        })
        .collect()
}

/// Absolute `%SystemRoot%\System32\reg.exe`: never resolve through
/// PATH/CWD, where a planted reg.exe could run instead.
#[cfg(any(windows, test))]
fn reg_exe_path(system_root: Option<&str>) -> PathBuf {
    let root = system_root
        .filter(|root| !root.trim().is_empty())
        .unwrap_or(r"C:\Windows");
    PathBuf::from(root).join("System32").join("reg.exe")
}

#[cfg(windows)]
fn reg(args: &[&str]) -> Result<std::process::Output, String> {
    use std::os::windows::process::CommandExt;
    // CREATE_NO_WINDOW: reg.exe must not flash a console at logon/boot.
    let system_root = std::env::var("SystemRoot")
        .or_else(|_| std::env::var("windir"))
        .ok();
    std::process::Command::new(reg_exe_path(system_root.as_deref()))
        .args(args)
        .creation_flags(0x0800_0000)
        .output()
        .map_err(|_| "Não foi possível executar o reg.exe do Windows.".to_string())
}

#[cfg(windows)]
fn reg_query(key: &str) -> Option<String> {
    let output = reg(&["query", key, "/v", VALUE_NAME]).ok()?;
    if !output.status.success() {
        return None;
    }
    parse_reg_query(&decode_reg_output(&output.stdout))
}

#[cfg(windows)]
fn windows_probe(exe: &Path) -> Probe {
    let value = reg_query(RUN_KEY);
    let approved = reg_query(APPROVED_KEY);
    let disabled = approved_disabled(approved.as_deref());
    let active = !disabled
        && command_value(exe).is_ok_and(|expected| value.as_deref() == Some(expected.as_str()));
    Probe {
        value,
        active,
        disabled,
    }
}

#[cfg(windows)]
fn windows_enable(exe: &Path) -> Result<(), String> {
    let command = command_value(exe)?;
    let output = reg(&[
        "add", RUN_KEY, "/v", VALUE_NAME, "/t", "REG_SZ", "/d", &command, "/f",
    ])?;
    if !output.status.success() {
        return Err("O Windows recusou gravar a inicialização automática.".into());
    }
    // Clear a previous "disabled in Task Manager" mark, otherwise the
    // Run value exists but Windows silently never launches it.
    let _ = reg(&["delete", APPROVED_KEY, "/v", VALUE_NAME, "/f"]);
    Ok(())
}

#[cfg(windows)]
fn windows_disable() -> Result<(), String> {
    for key in [RUN_KEY, APPROVED_KEY] {
        // Delete only what exists, so a real failure is not masked by
        // the expected "value not found" of the other key.
        if reg_query(key).is_some() {
            let output = reg(&["delete", key, "/v", VALUE_NAME, "/f"])?;
            if !output.status.success() {
                return Err("O Windows recusou remover a inicialização automática.".into());
            }
        }
    }
    Ok(())
}

// ------------------------------------------------------------- dispatch

fn probe() -> Probe {
    if !supported() {
        return Probe::absent();
    }
    let Ok(exe) = exe_path() else {
        return Probe::absent();
    };
    #[cfg(windows)]
    {
        windows_probe(&exe)
    }
    #[cfg(target_os = "linux")]
    {
        entry_path()
            .map(|path| linux_probe_at(&path, &exe))
            .unwrap_or_else(|_| Probe::absent())
    }
    #[cfg(not(any(windows, target_os = "linux")))]
    {
        let _ = exe;
        Probe::absent()
    }
}

fn apply(enabled: bool) -> Result<(), String> {
    if !supported() {
        return Err("A inicialização automática não é suportada neste sistema.".into());
    }
    let exe = exe_path()?;
    #[cfg(windows)]
    {
        if enabled {
            windows_enable(&exe)
        } else {
            windows_disable()
        }
    }
    #[cfg(target_os = "linux")]
    {
        let path = entry_path()?;
        if enabled {
            linux_enable_at(&path, &exe)
        } else {
            linux_disable_at(&path)
        }
    }
    #[cfg(not(any(windows, target_os = "linux")))]
    {
        let _ = (enabled, exe);
        Err("A inicialização automática não é suportada neste sistema.".into())
    }
}

/// Effect first, verify by probing again; the caller persists the
/// desired state only when this returns Ok.
fn set_enabled(enabled: bool) -> Result<bool, String> {
    apply(enabled)?;
    let active = probe().active;
    set_cached(active);
    if active != enabled {
        return Err(if enabled {
            "A inicialização automática foi gravada, mas o sistema não a confirmou ativa.".into()
        } else {
            "A inicialização automática continua ativa no sistema.".into()
        });
    }
    Ok(active)
}

/// Boot: probe the real state into the cache and repair only a stale
/// path (see module docs). Never creates or deletes an entry.
pub fn reconcile_at_boot(desired: bool) {
    if !supported() {
        set_cached(false);
        return;
    }
    let before = probe();
    let expected = exe_path().ok().and_then(|exe| {
        #[cfg(windows)]
        {
            command_value(&exe).ok()
        }
        #[cfg(target_os = "linux")]
        {
            desktop_exec(&exe).ok()
        }
        #[cfg(not(any(windows, target_os = "linux")))]
        {
            let _ = exe;
            None
        }
    });
    if let Some(expected) = expected {
        if reconcile_action(desired, before.value.as_deref(), &expected, before.disabled)
            == Reconcile::RewriteStale
        {
            match apply(true) {
                Ok(()) => eprintln!(
                    "meetingpanel: inicialização automática atualizada para o caminho atual do executável."
                ),
                Err(message) => eprintln!("meetingpanel: {message}"),
            }
        }
    }
    set_cached(probe().active);
}

/// Status block for `/api/app/status`: desired (settings) vs real
/// (cached probe). Divergence is data for the UI, not an error.
pub fn status_json(desired: bool) -> Value {
    json!({
        "supported": supported(),
        "enabled": desired,
        "active": cached_active(),
        // The UI wording differs: Windows has a tray, Linux does not.
        "os": if cfg!(windows) { "windows" } else if cfg!(target_os = "linux") { "linux" } else { "other" },
    })
}

/// POST /api/autostart {enabled} — localhost-only + CSRF (auth.rs
/// allowlist and the explicit guard below, like shutdown/update).
/// The OS effect runs first; `settings.autostartEnabled` is persisted
/// only on success, so settings never claim what the OS refused.
pub async fn autostart_post(
    State(app): State<Arc<AppState>>,
    headers: HeaderMap,
    raw: Bytes,
) -> Response {
    if !crate::selfupdate::csrf_ok(&headers) {
        return crate::selfupdate::csrf_rejected();
    }
    let body: Value = serde_json::from_slice(&raw).unwrap_or(Value::Null);
    let Some(enabled) = body["enabled"].as_bool() else {
        return (
            StatusCode::BAD_REQUEST,
            Json(json!({"ok": false, "errorCode": "autostartFailed",
                "error": "Informe enabled como verdadeiro ou falso."})),
        )
            .into_response();
    };
    let result = tokio::task::spawn_blocking(move || set_enabled(enabled))
        .await
        .unwrap_or_else(|_| Err("Não foi possível alterar a inicialização automática.".into()));
    match result {
        Ok(_active) => {
            app.store
                .update(|state| state["settings"]["autostartEnabled"] = json!(enabled))
                .await;
            Json(json!({
                "ok": true,
                "autostart": status_json(enabled),
            }))
            .into_response()
        }
        Err(message) => (
            StatusCode::BAD_REQUEST,
            Json(json!({"ok": false, "errorCode": "autostartFailed", "error": message})),
        )
            .into_response(),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn windows_command_is_quoted_with_flag() {
        let exe = Path::new(r"C:\Users\Ana Maria\MeetingPanel\meetingpanel.exe");
        assert_eq!(
            command_value(exe).unwrap(),
            r#""C:\Users\Ana Maria\MeetingPanel\meetingpanel.exe" --autostart"#
        );
        assert!(command_value(Path::new("bad\npath")).is_err());
    }

    #[test]
    fn reg_query_and_approved_parsing() {
        let out = "\r\nHKEY_CURRENT_USER\\Software\\Microsoft\\Windows\\CurrentVersion\\Run\r\n    MeetingPanel    REG_SZ    \"C:\\mp\\meetingpanel.exe\" --autostart\r\n";
        assert_eq!(
            parse_reg_query(out).as_deref(),
            Some(r#""C:\mp\meetingpanel.exe" --autostart"#)
        );
        assert_eq!(parse_reg_query("ERROR: not found"), None);
        let approved = "    MeetingPanel    REG_BINARY    030000000000000000000000";
        assert!(approved_disabled(parse_reg_query(approved).as_deref()));
        assert!(!approved_disabled(Some("020000000000000000000000")));
        assert!(!approved_disabled(None));
    }

    #[test]
    fn desktop_exec_escapes_reserved_chars() {
        let exe = Path::new("/home/ana/meu $painel/100%/meetingpanel");
        assert_eq!(
            desktop_exec(exe).unwrap(),
            r#""/home/ana/meu \$painel/100%%/meetingpanel" --autostart"#
        );
        let content = desktop_content(exe).unwrap();
        assert!(content.contains("X-GNOME-Autostart-enabled=true"));
        let (exec, enabled) = parse_desktop(&content);
        assert!(enabled);
        assert_eq!(exec.as_deref(), Some(desktop_exec(exe).unwrap().as_str()));
        let (_, off) = parse_desktop("Exec=/x --autostart\nX-GNOME-Autostart-enabled=false\n");
        assert!(!off);
        let (_, hidden) = parse_desktop("Exec=/x --autostart\nHidden=true\n");
        assert!(!hidden);
    }

    #[test]
    fn linux_entry_path_xdg_then_home() {
        // Absolute on the host running the test: "/xdg" is rooted but
        // not absolute on Windows, so the XDG branch would be skipped
        // there and this test would fail in the Windows CI job.
        let (xdg, home) = if cfg!(windows) {
            (r"C:\xdg", r"C:\home\a")
        } else {
            ("/xdg", "/home/a")
        };
        assert_eq!(
            linux_entry_path(Some(PathBuf::from(xdg)), Some(PathBuf::from(home))),
            Some(
                PathBuf::from(xdg)
                    .join("autostart")
                    .join("meetingpanel.desktop")
            )
        );
        // Relative XDG_CONFIG_HOME is invalid per spec: fall back.
        assert_eq!(
            linux_entry_path(Some(PathBuf::from("rel")), Some(PathBuf::from(home))),
            Some(
                PathBuf::from(home)
                    .join(".config")
                    .join("autostart")
                    .join("meetingpanel.desktop")
            )
        );
        assert_eq!(linux_entry_path(None, None), None);
    }

    #[test]
    fn reconcile_only_rewrites_stale_when_desired() {
        let expected = "\"/new/meetingpanel\" --autostart";
        assert_eq!(
            reconcile_action(
                true,
                Some("\"/old/meetingpanel\" --autostart"),
                expected,
                false
            ),
            Reconcile::RewriteStale
        );
        assert_eq!(
            reconcile_action(true, Some(expected), expected, false),
            Reconcile::Nothing
        );
        // Removed by the user/OS: never recreated at boot.
        assert_eq!(
            reconcile_action(true, None, expected, false),
            Reconcile::Nothing
        );
        // Desired off: boot never deletes either.
        assert_eq!(
            reconcile_action(
                false,
                Some("\"/old/meetingpanel\" --autostart"),
                expected,
                false
            ),
            Reconcile::Nothing
        );
        // Turned off in the OS (StartupApproved/Hidden/GNOME false):
        // never reactivated at boot, even with a stale path.
        assert_eq!(
            reconcile_action(
                true,
                Some("\"/old/meetingpanel\" --autostart"),
                expected,
                true
            ),
            Reconcile::Nothing
        );
        assert_eq!(
            reconcile_action(true, Some(expected), expected, true),
            Reconcile::Nothing
        );
    }

    #[test]
    fn reg_output_cp850_accented_path_matches_expected() {
        // Bytes as reg.exe emits them on pt-BR Windows (OEM CP850):
        // é=0x82, Á=0xB5, ã=0xC6.
        let raw: &[u8] = b"    MeetingPanel    REG_SZ    \"C:\\Users\\Jos\x82 \xb5vila\\Reuni\xc6o\\meetingpanel.exe\" --autostart\r\n";
        let exe = Path::new(r"C:\Users\José Ávila\Reunião\meetingpanel.exe");
        assert_eq!(
            parse_reg_query(&decode_reg_output(raw)).as_deref(),
            Some(command_value(exe).unwrap().as_str())
        );
        // UTF-8/ASCII output passes through unchanged.
        assert_eq!(decode_reg_output("José".as_bytes()), "José");
        // Join separator is the host's; on Windows: D:\WinNT\System32\reg.exe.
        let reg = reg_exe_path(Some(r"D:\WinNT"));
        assert!(reg.starts_with(r"D:\WinNT") && reg.ends_with("reg.exe"));
        assert!(reg_exe_path(None).ends_with("reg.exe"));
    }

    #[test]
    fn linux_enable_probe_disable_roundtrip_in_tempdir() {
        let base = std::env::temp_dir().join(format!("mp-autostart-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&base);
        let path = base.join("autostart/meetingpanel.desktop");
        let exe = Path::new("/opt/Meeting Panel/meetingpanel");
        assert!(linux_probe_at(&path, exe).value.is_none());
        linux_enable_at(&path, exe).unwrap();
        let probe = linux_probe_at(&path, exe);
        assert!(probe.value.is_some() && probe.active);
        // Stale path (exe moved): present but not active.
        let moved = linux_probe_at(&path, Path::new("/elsewhere/meetingpanel"));
        assert!(moved.value.is_some() && !moved.active);
        // User disabled it in GNOME: present, matching, not active.
        let content = std::fs::read_to_string(&path).unwrap().replace(
            "X-GNOME-Autostart-enabled=true",
            "X-GNOME-Autostart-enabled=false",
        );
        std::fs::write(&path, content).unwrap();
        let disabled = linux_probe_at(&path, exe);
        assert!(!disabled.active && disabled.disabled);
        // Even stale (exe moved), a GNOME-disabled entry is not rewritten.
        let stale_disabled = linux_probe_at(&path, Path::new("/elsewhere/meetingpanel"));
        assert!(stale_disabled.disabled && stale_disabled.value.is_some());
        linux_disable_at(&path).unwrap();
        assert!(!path.exists());
        // Disabling twice is fine (already absent).
        linux_disable_at(&path).unwrap();
        let _ = std::fs::remove_dir_all(&base);
    }
}
