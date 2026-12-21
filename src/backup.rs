//! Backup export/restore + diagnostics. Localhost-only (auth.rs).
//! Backup carries settings, media items and speakers — never secrets:
//! OBS password and pairing sessions live outside state.json and are
//! never read here. Restore validates, snapshots the current state to
//! storage/runtime/pre-restore.json (undo), then applies settings
//! through the same validated path as the settings screen.

use crate::AppState;
use axum::{
    body::Bytes,
    extract::State,
    http::StatusCode,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::sync::Arc;

fn error(message: &str) -> Response {
    (
        StatusCode::BAD_REQUEST,
        Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})),
    )
        .into_response()
}

pub(crate) fn backup_of(state: &Value) -> Value {
    json!({
        "app": "meetingpanel",
        "kind": "backup",
        "version": env!("CARGO_PKG_VERSION"),
        "createdAt": crate::clock::now_iso_frac(),
        "settings": state["settings"].clone(),
        "profiles": state["profiles"].clone(),
        "activeProfileId": state["activeProfileId"].clone(),
        "mediaItems": state["mediaItems"].clone(),
        "speakers": state["overlay"]["speakers"].clone(),
        "meetingHistory": state["meetingHistory"].clone(),
    })
}

/// Automatic rotating backups (docs/PLANO-B.md): profiles/settings/
/// speakers/media metadata snapshot in `storage/backups/`, newest
/// `AUTO_BACKUP_KEEP` kept. Written at boot, once a day while running
/// and before every self-update apply (all channels — the pre-dev
/// backup below only covered stable -> Teste/Alpha). Same shape as
/// the manual export, so Configurações → Restaurar reads them as-is.
/// Identical content to the newest one is skipped (boot loops and
/// daily ticks must not rotate real history away).
pub(crate) const AUTO_BACKUP_KEEP: usize = 7;

fn auto_backup_dir(root: &std::path::Path) -> std::path::PathBuf {
    root.join("storage/backups")
}

fn auto_backups(root: &std::path::Path) -> Vec<std::path::PathBuf> {
    let mut files: Vec<std::path::PathBuf> = std::fs::read_dir(auto_backup_dir(root))
        .map(|entries| {
            entries
                .flatten()
                .map(|entry| entry.path())
                .filter(|path| {
                    path.file_name()
                        .and_then(|name| name.to_str())
                        .is_some_and(|name| name.starts_with("auto-") && name.ends_with(".json"))
                })
                .collect()
        })
        .unwrap_or_default();
    // Oldest first by mtime, tie-broken by the name stamp and the
    // numeric same-second suffix (-2, -10 do not sort lexically):
    // Windows timestamp granularity can tie rapid writes, and
    // rotation must still drop the truly oldest, never the newest.
    files.sort_by_key(|path| {
        let mtime = std::fs::metadata(path)
            .and_then(|meta| meta.modified())
            .unwrap_or(std::time::SystemTime::UNIX_EPOCH);
        let name = path
            .file_name()
            .map(|name| name.to_string_lossy().into_owned())
            .unwrap_or_default();
        // auto-YYYYMMDD-HHMMSS-<reason>[-N].json
        let stamp = name.get(5..20).unwrap_or_default().to_string();
        let suffix = name
            .trim_end_matches(".json")
            .rsplit('-')
            .next()
            .and_then(|tail| tail.parse::<u32>().ok())
            .unwrap_or(1);
        (mtime, stamp, suffix, name)
    });
    files
}

/// Content identity ignoring the creation stamp: two snapshots of the
/// same profiles/settings are the same backup.
fn backup_content_key(backup: &Value) -> String {
    let mut copy = backup.clone();
    if let Some(object) = copy.as_object_mut() {
        object.remove("createdAt");
    }
    copy.to_string()
}

/// Write one rotating backup; Ok(false) when identical to the newest.
/// `reason` is a short tag in the file name (boot/daily/pre-update).
pub(crate) fn write_auto_backup(
    root: &std::path::Path,
    state: &Value,
    reason: &str,
) -> std::io::Result<bool> {
    let backup = backup_of(state);
    if let Some(newest) = auto_backups(root).last() {
        let same = std::fs::read_to_string(newest)
            .ok()
            .and_then(|text| serde_json::from_str::<Value>(&text).ok())
            .is_some_and(|old| backup_content_key(&old) == backup_content_key(&backup));
        if same {
            return Ok(false);
        }
    }
    let dir = auto_backup_dir(root);
    std::fs::create_dir_all(&dir)?;
    let stamp = crate::clock::now().strftime("%Y%m%d-%H%M%S").to_string();
    let reason: String = reason
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .take(24)
        .collect();
    // Same-second writes (boot + pre-update) get a suffix, never an
    // overwrite of the snapshot taken moments before.
    let mut path = dir.join(format!("auto-{stamp}-{reason}.json"));
    let mut suffix = 2;
    while path.exists() {
        path = dir.join(format!("auto-{stamp}-{reason}-{suffix}.json"));
        suffix += 1;
    }
    let tmp = dir.join(format!(
        ".{}.tmp",
        path.file_name().unwrap().to_string_lossy()
    ));
    std::fs::write(
        &tmp,
        serde_json::to_string_pretty(&backup).unwrap_or_default(),
    )?;
    std::fs::rename(&tmp, &path)?;
    let files = auto_backups(root);
    if files.len() > AUTO_BACKUP_KEEP {
        for old in &files[..files.len() - AUTO_BACKUP_KEEP] {
            let _ = std::fs::remove_file(old);
        }
    }
    Ok(true)
}

/// Newest automatic backup file name, for diagnostics/PLANO-B.
pub(crate) fn newest_auto_backup(root: &std::path::Path) -> Option<String> {
    auto_backups(root)
        .last()
        .and_then(|path| path.file_name().map(|n| n.to_string_lossy().into_owned()))
}

/// Boot + daily automatic backup. Failures only log: a full disk must
/// never block the meeting (pre-update is the fail-closed caller).
pub fn spawn_auto_backup(app: Arc<AppState>) {
    tokio::spawn(async move {
        loop {
            let state = app.store.snapshot().await;
            let root = app.root.clone();
            let reason = if newest_auto_backup(&root).is_none() {
                "boot"
            } else {
                "daily"
            };
            let result =
                tokio::task::spawn_blocking(move || write_auto_backup(&root, &state, reason)).await;
            if let Ok(Err(error)) = result {
                crate::log_line(
                    &app.root,
                    &format!("backup automático falhou ({error}); seguindo sem ele."),
                );
            }
            tokio::time::sleep(std::time::Duration::from_secs(24 * 60 * 60)).await;
        }
    });
}

/// Backup written before the first non-stable apply (Teste or Alpha)
/// coming from a stable install, so returning to stable never depends
/// on the test build behaving. Written once: later non-stable applies
/// never overwrite the original. Atomic temp+rename; the caller fails
/// closed when this cannot be written.
/// An existing pre-dev backup only counts when its content is a valid
/// backup of a stable-channel state. A corrupt/forged file (truncated
/// write, hand edit, another app's JSON) must not block a fresh
/// snapshot: it is rotated aside for inspection and replaced.
fn pre_dev_backup_is_valid(path: &std::path::Path) -> bool {
    std::fs::read_to_string(path)
        .ok()
        .and_then(|text| serde_json::from_str::<Value>(&text).ok())
        .is_some_and(|backup| {
            valid_backup(&backup) && backup["settings"]["updateChannel"].as_str() == Some("stable")
        })
}

pub(crate) fn write_pre_dev_backup(root: &std::path::Path, state: &Value) -> std::io::Result<()> {
    let runtime = root.join("storage/runtime");
    std::fs::create_dir_all(&runtime)?;
    let existing = runtime.join("pre-dev-backup.json");
    if existing.exists() {
        if pre_dev_backup_is_valid(&existing) {
            return Ok(());
        }
        // Rotate the invalid file aside (one kept copy); if that fails,
        // fail closed instead of applying without a trustworthy backup.
        let rotated = runtime.join("pre-dev-backup.invalid.json");
        let _ = std::fs::remove_file(&rotated);
        std::fs::rename(&existing, &rotated)?;
    }
    // The snapshot is taken after the operator switched the channel to
    // dev; restoring this backup after returning to stable must not
    // silently flip the channel back to dev.
    let mut state = state.clone();
    if let Some(settings) = state["settings"].as_object_mut() {
        settings.insert("updateChannel".into(), json!("stable"));
    }
    let tmp = runtime.join("pre-dev-backup.json.tmp");
    std::fs::write(
        &tmp,
        serde_json::to_string_pretty(&backup_of(&state)).unwrap_or_default(),
    )?;
    std::fs::rename(&tmp, runtime.join("pre-dev-backup.json"))
}

/// Returning to stable completed: archive the pre-dev backup so the
/// next Teste/Alpha trip snapshots the then-current state instead of
/// reusing this cycle's backup. One archived copy is kept; a missing
/// backup is fine (nothing to rotate).
pub(crate) fn rotate_pre_dev_backup(root: &std::path::Path) -> std::io::Result<()> {
    let runtime = root.join("storage/runtime");
    let current = runtime.join("pre-dev-backup.json");
    if !current.exists() {
        return Ok(());
    }
    let archived = runtime.join("pre-dev-backup.returned.json");
    let _ = std::fs::remove_file(&archived);
    std::fs::rename(&current, &archived)
}

/// POST /api/cache/prune — free space now (never the active week).
pub async fn cache_prune(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    let root = app.root.clone();
    let (report, after) = tokio::task::spawn_blocking(move || {
        let report = crate::weekcache::prune_for_state_report(&root, &state);
        let after = crate::weekcache::cache_bytes(&root);
        (report, after)
    })
    .await
    .unwrap_or_default();
    if !report.is_empty() {
        let report = report.clone();
        app.store
            .update(|state| {
                crate::weekcache::drop_media_items(state, &report.expired_ids);
                crate::weekcache::push_notification(state, report.notification());
            })
            .await;
    }
    Json(json!({
        "ok": true,
        "removed": report.expired_ids.len(),
        "removedWeeks": report.removed_weeks,
        "freedBytes": report.freed_bytes,
        "cacheBytes": after,
    }))
    .into_response()
}

pub async fn export(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    Json(json!({"ok": true, "backup": backup_of(&state)})).into_response()
}

/// Shape + size caps: a forged backup must not inflate state.json or
/// OOM the restore. Legit backups are settings + metadata (media files
/// themselves are not carried), far below these ceilings.
fn valid_backup(value: &Value) -> bool {
    let bounded_array = |v: &Value, max: usize| {
        v.is_null()
            || v.as_array().is_some_and(|items| {
                items.len() <= max
                    && items.iter().all(|item| {
                        item.is_object()
                            && serde_json::to_string(item).is_ok_and(|s| s.len() <= 65_536)
                    })
            })
    };
    value["app"] == json!("meetingpanel")
        && value["kind"] == json!("backup")
        && value["settings"].is_object()
        && serde_json::to_string(&value["settings"]).is_ok_and(|s| s.len() <= 262_144)
        && bounded_array(&value["mediaItems"], 5000)
        && value["mediaItems"].is_array()
        && bounded_array(&value["speakers"], 128)
        && bounded_array(&value["profiles"], 64)
        && bounded_array(&value["meetingHistory"], 416)
}

/// Settings a backup may carry: `reset` is a settings-screen command,
/// never data — a forged `reset:"all"` would wipe the just-restored
/// profiles. Strip it and pre-validate the only hard-error field, so
/// restore cannot fail halfway after mutating media/profiles.
fn sanitized_settings(backup: &Value) -> Option<Value> {
    let mut settings = backup["settings"].clone();
    if let Some(object) = settings.as_object_mut() {
        object.remove("reset");
    }
    if let Some(lang) = settings.get("sourceLanguage") {
        let lang = lang.as_str().unwrap_or("").to_lowercase();
        if !["pt", "en"].contains(&lang.as_str()) {
            return None;
        }
    }
    Some(settings)
}

pub async fn restore(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    if raw.len() > 32 * 1024 * 1024 {
        return error("Este arquivo não é um backup válido do Meeting Panel; nada foi alterado. Confira se é o arquivo exportado em Configurações → Restaurar.");
    }
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => return error("Este arquivo não é um backup válido do Meeting Panel; nada foi alterado. Confira se é o arquivo exportado em Configurações → Restaurar."),
    };
    let backup = if body["backup"].is_object() {
        &body["backup"]
    } else {
        &body
    };
    if !valid_backup(backup) || sanitized_settings(backup).is_none() {
        return error("Este arquivo não é um backup válido do Meeting Panel; nada foi alterado. Confira se é o arquivo exportado em Configurações → Restaurar.");
    }
    if body["confirm"] != json!(true) {
        let current = app.store.snapshot().await;
        return Json(json!({
            "ok": true, "needsConfirm": true,
            "liveReasons": crate::profiles::live_reasons(&current),
            "summary": {
                "createdAt": backup["createdAt"].clone(),
                "version": backup["version"].clone(),
                "mediaCount": backup["mediaItems"].as_array().map_or(0, Vec::len),
                "speakerCount": backup["speakers"].as_array().map_or(0, Vec::len),
                // Honest summary: metadata only, media files stay on
                // the PC that made the backup.
                "mediaFilesIncluded": false,
            }
        }))
        .into_response();
    }
    // Same live gate as profile switch: restore swaps profiles/settings
    // wholesale and must not slip past a meeting on air unconfirmed.
    let current = app.store.snapshot().await;
    let reasons = crate::profiles::live_reasons(&current);
    if !reasons.is_empty() && body["confirmLive"] != json!(true) {
        return (
            StatusCode::CONFLICT,
            Json(
                json!({"ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                "reasons": reasons,
                "error": "Há uma reunião em andamento. Confirme para restaurar mesmo assim."}),
            ),
        )
            .into_response();
    }
    let is_undo = body["undo"] == json!(true);
    // Undo point: current state as a backup, before touching anything.
    // Undo itself must not overwrite it (that made undo a toggle).
    let runtime = app.root.join("storage/runtime");
    if !is_undo {
        // Atomic undo point (temp + rename): a crash mid-write must not
        // corrupt the only way back.
        let tmp = runtime.join("pre-restore.json.tmp");
        let written = std::fs::create_dir_all(&runtime).is_ok()
            && std::fs::write(
                &tmp,
                serde_json::to_string_pretty(&backup_of(&current)).unwrap_or_default(),
            )
            .is_ok()
            && std::fs::rename(&tmp, runtime.join("pre-restore.json")).is_ok();
        if !written {
            return error("Não foi possível guardar o estado atual antes de restaurar.");
        }
    }
    let media_items = backup["mediaItems"].clone();
    let speakers = backup["speakers"].clone();
    let profiles = backup["profiles"].clone();
    let active_profile = backup["activeProfileId"].clone();
    let backup_history = backup["meetingHistory"].clone();
    app.store
        .update(|state| {
            state["mediaItems"] = media_items;
            if speakers.is_array() {
                state["overlay"]["speakers"] = speakers;
            }
            if profiles.is_array() {
                state["profiles"] = profiles;
                state["activeProfileId"] = active_profile;
                crate::profiles::normalize_profiles(state);
            }
            if backup_history.is_array() {
                state["meetingHistory"] = backup_history;
                crate::history::normalize_history(state);
            }
            // Profiles absent (old backup): keep the current ones, the
            // same merge rule speakers/settings already followed.
        })
        .await;
    // Settings through the validated settings path (reset stripped and
    // language pre-validated above, so this cannot fail halfway).
    let payload = json!({"settings": sanitized_settings(backup).unwrap_or_default()});
    // Restore is localhost-only (auth.rs): explicit local, full settings.
    let response = crate::update::settings_post(
        State(app.clone()),
        axum::extract::Extension(crate::auth::RemoteClient(false)),
        Bytes::from(serde_json::to_vec(&payload).unwrap_or_default()),
    )
    .await;
    if is_undo && response.status().is_success() {
        // Consume the undo point only after it applied: a failed undo
        // must not lose the way back, a successful one must not toggle.
        let _ = std::fs::remove_file(runtime.join("pre-restore.json"));
    }
    response
}

pub async fn undo_restore(State(app): State<Arc<AppState>>) -> Response {
    let path = app.root.join("storage/runtime/pre-restore.json");
    let Ok(text) = std::fs::read_to_string(&path) else {
        return error("Não há restauração para desfazer.");
    };
    let Ok(backup) = serde_json::from_str::<Value>(&text) else {
        return error("Não há restauração para desfazer.");
    };
    // The operator explicitly clicked Desfazer; confirmLive rides along.
    let body = json!({"backup": backup, "confirm": true, "confirmLive": true, "undo": true});
    restore(
        State(app),
        Bytes::from(serde_json::to_vec(&body).unwrap_or_default()),
    )
    .await
}

/// Redacted diagnostics text the user can read before copying.
pub async fn diagnostics(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    let root = app.root.clone();
    let cache = tokio::task::spawn_blocking(move || crate::weekcache::cache_bytes(&root))
        .await
        .unwrap_or(0);
    let quota = state["settings"]["cacheMaxGb"]
        .as_i64()
        .unwrap_or(8)
        .clamp(2, 64) as u64
        * 1024
        * 1024
        * 1024;
    let auto_backup = newest_auto_backup(&app.root).unwrap_or_else(|| "nenhum ainda".to_string());
    let text = format!(
        "Meeting Panel {}\nSistema: {}\nSemana ativa: {}-{:02}\nCache: {:.1} GB de {:.1} GB\nLAN: {}\nOBS: {}\nBackup automático: storage/backups/{auto_backup}\n",
        env!("CARGO_PKG_VERSION"),
        std::env::consts::OS,
        state["meeting"]["year"].as_i64().unwrap_or(0),
        state["meeting"]["week"].as_i64().unwrap_or(0),
        cache as f64 / 1073741824.0,
        quota as f64 / 1073741824.0,
        if state["settings"]["lanEnabled"] == json!(true) { "ligada" } else { "desligada" },
        if state["settings"]["obsEnabled"] == json!(true) { "ativado" } else { "desativado" },
    );
    Json(json!({"ok": true, "diagnostics": text})).into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn backup_never_carries_secrets() {
        let state = json!({"settings": {"obsHost": "127.0.0.1"}, "mediaItems": [],
            "overlay": {"speakers": []}});
        let backup = backup_of(&state);
        assert!(valid_backup(&backup));
        assert!(backup.get("obsPassword").is_none());
        assert!(!valid_backup(&json!({"app": "other"})));
    }

    #[test]
    fn pre_dev_backup_is_atomic_and_restores_to_stable_channel() {
        let root =
            std::env::temp_dir().join(format!("meetingpanel-pre-dev-{}", std::process::id()));
        let _ = std::fs::remove_dir_all(&root);
        let state = json!({"settings": {"updateChannel": "dev", "lanEnabled": true},
            "profiles": [], "activeProfileId": "p1", "mediaItems": [],
            "overlay": {"speakers": []}, "meetingHistory": []});
        write_pre_dev_backup(&root, &state).unwrap();
        let runtime = root.join("storage/runtime");
        assert!(
            !runtime.join("pre-dev-backup.json.tmp").exists(),
            "sem tmp residual"
        );
        let saved: Value = serde_json::from_str(
            &std::fs::read_to_string(runtime.join("pre-dev-backup.json")).unwrap(),
        )
        .unwrap();
        assert!(valid_backup(&saved));
        assert_eq!(saved["settings"]["updateChannel"], "stable");
        assert_eq!(
            saved["settings"]["lanEnabled"], true,
            "resto das settings intacto"
        );
        // Later non-stable applies never overwrite the original backup.
        let later = json!({"settings": {"updateChannel": "alpha", "lanEnabled": false},
            "profiles": [], "activeProfileId": "p1", "mediaItems": [],
            "overlay": {"speakers": []}, "meetingHistory": []});
        write_pre_dev_backup(&root, &later).unwrap();
        let saved: Value = serde_json::from_str(
            &std::fs::read_to_string(runtime.join("pre-dev-backup.json")).unwrap(),
        )
        .unwrap();
        assert_eq!(
            saved["settings"]["lanEnabled"], true,
            "backup original preservado"
        );
        // A corrupt existing backup does not block a fresh snapshot:
        // it is rotated aside and replaced with the current state.
        std::fs::write(runtime.join("pre-dev-backup.json"), "{truncated").unwrap();
        write_pre_dev_backup(&root, &later).unwrap();
        let saved: Value = serde_json::from_str(
            &std::fs::read_to_string(runtime.join("pre-dev-backup.json")).unwrap(),
        )
        .unwrap();
        assert!(valid_backup(&saved));
        assert_eq!(
            saved["settings"]["lanEnabled"], false,
            "snapshot novo apos corrompido"
        );
        assert_eq!(saved["settings"]["updateChannel"], "stable");
        assert!(
            runtime.join("pre-dev-backup.invalid.json").exists(),
            "corrompido rotacionado"
        );
        // Returning to stable archives it; the next trip starts fresh.
        rotate_pre_dev_backup(&root).unwrap();
        assert!(!runtime.join("pre-dev-backup.json").exists());
        assert!(runtime.join("pre-dev-backup.returned.json").exists());
        rotate_pre_dev_backup(&root).unwrap(); // missing is fine
        write_pre_dev_backup(&root, &state).unwrap();
        assert!(
            runtime.join("pre-dev-backup.json").exists(),
            "nova viagem, backup novo"
        );
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn auto_backup_rotates_dedupes_and_keeps_newest() {
        let root = std::env::temp_dir().join(format!(
            "mp-auto-backup-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        let state = |name: &str| {
            json!({"settings": {"lanEnabled": true},
                "profiles": [{"id": "p1", "name": name}], "activeProfileId": "p1",
                "mediaItems": [], "overlay": {"speakers": []}, "meetingHistory": []})
        };
        assert!(write_auto_backup(&root, &state("A"), "boot").unwrap());
        // Identical content: skipped, history is not rotated away.
        assert!(!write_auto_backup(&root, &state("A"), "daily").unwrap());
        assert_eq!(auto_backups(&root).len(), 1);
        for i in 0..(AUTO_BACKUP_KEEP + 3) {
            assert!(write_auto_backup(&root, &state(&format!("P{i}")), "daily").unwrap());
        }
        let files = auto_backups(&root);
        assert_eq!(
            files.len(),
            AUTO_BACKUP_KEEP,
            "rotação mantém os mais novos"
        );
        let newest: Value =
            serde_json::from_str(&std::fs::read_to_string(files.last().unwrap()).unwrap()).unwrap();
        assert!(valid_backup(&newest), "restaurável pelo caminho normal");
        assert_eq!(
            newest["profiles"][0]["name"],
            format!("P{}", AUTO_BACKUP_KEEP + 2)
        );
        assert!(newest_auto_backup(&root).is_some());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn forged_backup_is_refused_and_reset_is_stripped() {
        let mut backup = backup_of(&json!({"settings": {"reset": "all"},
            "mediaItems": [], "overlay": {"speakers": []}}));
        assert!(valid_backup(&backup));
        let settings = sanitized_settings(&backup).unwrap();
        assert!(
            settings.get("reset").is_none(),
            "reset nunca viaja no backup"
        );
        backup["settings"] = json!({"sourceLanguage": "xx"});
        assert!(sanitized_settings(&backup).is_none());
        backup["settings"] = json!({"sourceLanguage": "en"});
        assert!(sanitized_settings(&backup).is_some());
        // Autostart: only the desired flag may travel. Restore applies
        // settings through settings_post, which never touches the OS
        // entry — enabling still needs the toggle in the app page.
        backup["settings"] = json!({"autostartEnabled": true});
        assert_eq!(
            sanitized_settings(&backup).unwrap()["autostartEnabled"],
            json!(true)
        );
        // Oversized/forged shapes fail closed.
        backup["mediaItems"] = json!(vec![json!({"x": "y".repeat(70_000)})]);
        assert!(!valid_backup(&backup));
        backup["mediaItems"] = json!([]);
        backup["profiles"] = json!(vec![json!({}); 65]);
        assert!(!valid_backup(&backup));
        backup["profiles"] = json!([]);
        backup["speakers"] = json!("nao-e-lista");
        assert!(!valid_backup(&backup));
    }
}
