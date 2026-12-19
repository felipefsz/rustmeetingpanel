//! Phase 4 source-status routes: languages, WOL catalog, JW Library, songs.
//! Mirrors Routes.ps1 + SourceRegistry/WolCatalog/JwLibrary/Meetings.
//! Song catalog is fetched from GETPUBMEDIALINKS (pub=sjjm) when missing or
//! stale, like PS1 Get-MeetingSongCatalog + background refresh.
//! `catalog_refresh` runs the real WOL catalog rebuild in background
//! (Refresh-WolCatalog) plus a forced song-catalog fetch, single-flight
//! per language; `refreshing` reflects that job (or a legacy PS1 worker
//! result file).

use crate::AppState;
use axum::{
    body::Bytes,
    extract::State,
    http::StatusCode,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::{
    collections::{HashMap, HashSet},
    path::PathBuf,
    sync::{
        atomic::{AtomicU64, Ordering},
        Arc, Mutex,
    },
};

const RESOLVER_VERSION: &str = "2026.09.8.2";
const WOL_CATALOG_SCHEMA: i64 = 1;
const SONG_FRESH_MINUTES: u64 = 360;
static SONG_PART: AtomicU64 = AtomicU64::new(0);
/// One in-flight song-catalog fetch per language; concurrent callers wait on
/// the lock and then reuse the freshly written cache instead of refetching.
static SONG_FETCH_LOCKS: Mutex<Option<HashMap<String, Arc<tokio::sync::Mutex<()>>>>> =
    Mutex::new(None);

fn song_fetch_lock(language: &str) -> Arc<tokio::sync::Mutex<()>> {
    let mut locks = SONG_FETCH_LOCKS.lock().unwrap_or_else(|e| e.into_inner());
    locks
        .get_or_insert_with(HashMap::new)
        .entry(language.to_string())
        .or_default()
        .clone()
}

fn song_cache_fresh(path: &PathBuf) -> bool {
    std::fs::metadata(path)
        .and_then(|m| m.modified())
        .ok()
        .and_then(|modified| modified.elapsed().ok())
        .map(|age| age.as_secs() / 60 < SONG_FRESH_MINUTES)
        .unwrap_or(false)
}

fn read_json(path: &PathBuf) -> Option<Value> {
    let text = std::fs::read_to_string(path).ok()?;
    serde_json::from_str(text.trim_start_matches('\u{feff}')).ok()
}

fn language_config(app: &AppState) -> Option<Value> {
    // Disk config wins; embedded copy keeps the packaged exe working
    // without a config/ folder beside it.
    read_json(&app.root.join("config/source-languages.json"))
        .or_else(|| serde_json::from_str(include_str!("../config/source-languages.json")).ok())
}

static CATALOG_IN_FLIGHT: Mutex<Option<HashSet<String>>> = Mutex::new(None);

fn configured_languages(config: &Option<Value>) -> Vec<String> {
    match config.as_ref().and_then(|c| c["profiles"].as_object()) {
        Some(profiles) => profiles.keys().cloned().collect(),
        None => vec!["pt".into()],
    }
}

fn default_language(config: &Option<Value>) -> String {
    let candidate = config
        .as_ref()
        .and_then(|c| c["defaultLanguage"].as_str())
        .unwrap_or("pt")
        .to_string();
    if configured_languages(config).contains(&candidate) {
        candidate
    } else {
        "pt".into()
    }
}

async fn selected_language(app: &AppState, config: &Option<Value>) -> String {
    let state = app.store.snapshot().await;
    state["settings"]["sourceLanguage"]
        .as_str()
        .map(|s| s.to_lowercase())
        .unwrap_or_else(|| default_language(config))
}

fn profile(config: &Option<Value>, code: &str) -> Value {
    config
        .as_ref()
        .and_then(|c| c["profiles"].get(code).cloned())
        .unwrap_or(json!({}))
}

async fn source_options(app: &AppState) -> Value {
    let state = app.store.snapshot().await;
    let options = &state["settings"]["sourceOptions"];
    if options.is_object() {
        options.clone()
    } else {
        json!({"officialFirst": true, "allowPlaylist": true, "jwLibraryMode": "off",
               "cacheRevalidateHours": 72, "wolCatalogMode": "suggest", "wolCatalogRefreshDays": 7})
    }
}

fn refreshing(app: &AppState) -> bool {
    if CATALOG_IN_FLIGHT
        .lock()
        .unwrap_or_else(|e| e.into_inner())
        .as_ref()
        .map(|set| !set.is_empty())
        .unwrap_or(false)
    {
        return true;
    }
    // PowerShell: $script:CatalogRefreshResultPath set while worker runs.
    let runtime = app.root.join("storage/runtime");
    std::fs::read_dir(runtime)
        .map(|entries| {
            entries.flatten().any(|e| {
                let name = e.file_name().to_string_lossy().to_string();
                name.starts_with("wol-catalog-result-") && name.ends_with(".json")
            })
        })
        .unwrap_or(false)
}

fn wol_catalog(app: &AppState, language: &str) -> Option<Value> {
    let code: String = language
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .collect();
    let catalog = read_json(
        &app.root
            .join(format!("cache/shared/wol-catalog/{code}.json")),
    )?;
    if catalog["language"].as_str() != Some(language) {
        return None;
    }
    if catalog["schemaVersion"].as_i64() != Some(WOL_CATALOG_SCHEMA) {
        return None;
    }
    Some(catalog)
}

fn catalog_fresh(catalog: &Option<Value>, refresh_days: i64) -> bool {
    let Some(last) = catalog.as_ref().and_then(|c| c["lastSuccess"].as_str()) else {
        return false;
    };
    // Stored as ISO 'o' or locale string; accept both, else not fresh.
    // Ambiguous/nonexistent local times stay unparseable, as with
    // chrono's `and_local_timezone(..).single()`.
    let parsed = crate::clock::parse_iso(last).or_else(|| {
        jiff::fmt::strtime::parse("%m/%d/%Y %H:%M:%S", last)
            .ok()
            .and_then(|tm| tm.to_datetime().ok())
            .and_then(|dt| {
                jiff::tz::TimeZone::system()
                    .to_ambiguous_zoned_datetime(dt)
                    .unambiguous()
                    .ok()
            })
    });
    parsed
        .map(|when| {
            crate::clock::now()
                .timestamp()
                .duration_since(when.timestamp())
                .as_secs()
                / 86400
                < refresh_days.max(1)
        })
        .unwrap_or(false)
}

async fn catalog_status_value(app: &AppState, language: &str, refreshing: bool) -> Value {
    let options = source_options(app).await;
    let refresh_days = options["wolCatalogRefreshDays"].as_i64().unwrap_or(7);
    let catalog = wol_catalog(app, language);
    let diagnostics = catalog
        .as_ref()
        .and_then(|c| c["diagnostics"].as_array().cloned())
        .unwrap_or_default();
    let tail: Vec<Value> = diagnostics.iter().rev().take(10).rev().cloned().collect();
    json!({
        "ok": true,
        "available": catalog.is_some(),
        "fresh": catalog_fresh(&catalog, refresh_days),
        "refreshing": refreshing,
        "language": language,
        "lastSuccess": catalog.as_ref().and_then(|c| c["lastSuccess"].as_str()).unwrap_or(""),
        "lastError": catalog.as_ref().and_then(|c| c["lastError"].as_str()).unwrap_or(""),
        "publicationCount": catalog.as_ref().and_then(|c| c["publications"].as_array()).map(|a| a.len()).unwrap_or(0),
        "indexCount": catalog.as_ref().and_then(|c| c["indexes"].as_object()).map(|o| o.len()).unwrap_or(0),
        "refreshDays": refresh_days.clamp(1, 30),
        // PowerShell serializes an empty @() as null here (see fixture).
        "diagnostics": if tail.is_empty() { Value::Null } else { Value::Array(tail) },
    })
}

fn jw_library_status(options: &Value) -> Value {
    // Get-AppxPackage is Windows-only; elsewhere report unavailable with 200
    // (the PowerShell 400 leak outside Windows is not part of the contract).
    #[cfg(windows)]
    {
        if let Some(found) = windows_jw_library(options) {
            return found;
        }
    }
    let _ = options;
    json!({"available": false, "enabled": false,
           "message": "JW Library não foi encontrada neste computador."})
}

#[cfg(windows)]
fn windows_jw_library(options: &Value) -> Option<Value> {
    let local_app_data = std::env::var_os("LOCALAPPDATA")?;
    let packages = PathBuf::from(local_app_data).join("Packages");
    let entry = std::fs::read_dir(&packages).ok()?.flatten().find(|e| {
        e.file_name()
            .to_string_lossy()
            .starts_with("WatchtowerBibleandTractSo.45909CDBADF3C_")
    })?;
    let local_state = entry.path().join("LocalState");
    let mode = options["jwLibraryMode"].as_str().unwrap_or("off");
    Some(json!({
        "available": true,
        "enabled": mode == "fallback",
        "mode": mode,
        "version": "",
        "localState": local_state.to_string_lossy(),
        "userDataAvailable": local_state.join("Userdata/userData.db").is_file(),
        "catalogAvailable": local_state.join("Catalog/Production/catalog.db").is_file(),
        "schema": Value::Null,
        "message": if mode == "fallback" {
            "Cache local será consultado apenas como fallback."
        } else {
            "Cache local detectado, mas desativado por configuração."
        },
    }))
}

/// Hub language check (Camada 2 leftover): is the configured content
/// language in the hub's official list? Cached a week on disk, offline
/// falls back to the last good list, and "unknown" never blocks anything
/// — the panel only shows a discreet note in Settings > Sources.
fn hub_language_codes(value: &Value, out: &mut Vec<String>, depth: usize) {
    if depth > 4 {
        return;
    }
    const KEYS: [&str; 10] = [
        "code",
        "languageCode",
        "langCode",
        "symbol",
        "locale",
        "writtenLanguage",
        "mepsCode",
        "language",
        "lang",
        "id",
    ];
    match value {
        Value::Array(items) => items
            .iter()
            .for_each(|i| hub_language_codes(i, out, depth + 1)),
        Value::Object(map) => {
            for (key, item) in map {
                if KEYS.contains(&key.as_str()) {
                    if let Some(text) = item.as_str() {
                        let text = text.trim().to_lowercase();
                        if !text.is_empty() && text.len() <= 12 {
                            out.push(text);
                        }
                    }
                }
                hub_language_codes(item, out, depth + 1);
            }
        }
        _ => {}
    }
}

fn hub_language_status(codes: &[String], candidates: &[String]) -> &'static str {
    if codes.is_empty() {
        return "unknown";
    }
    let hit = candidates.iter().any(|c| {
        let c = c.trim().to_lowercase();
        !c.is_empty()
            && codes.iter().any(|code| {
                code == &c
                    || code.split(['-', '_']).next() == Some(c.as_str())
                    || c.split(['-', '_']).next() == Some(code.as_str())
            })
    });
    if hit {
        "ok"
    } else {
        "mismatch"
    }
}

async fn hub_language_check(app: &AppState, candidates: Vec<String>) -> Value {
    let path = app.root.join("storage/runtime/hub-languages.json");
    let cache = read_json(&path);
    let today = crate::clock::now().date();
    let cache_fresh = cache
        .as_ref()
        .and_then(|c| c["fetchedOn"].as_str())
        .and_then(|d| d.parse::<jiff::civil::Date>().ok())
        .is_some_and(|d| (today - d).get_days() < 7);
    let mut codes: Vec<String> = cache
        .as_ref()
        .and_then(|c| c["codes"].as_array())
        .map(|a| {
            a.iter()
                .filter_map(|v| v.as_str().map(str::to_string))
                .collect()
        })
        .unwrap_or_default();
    let mut source = if codes.is_empty() { "none" } else { "cache" };
    if !cache_fresh {
        let fetched = async {
            let client = reqwest::Client::builder()
                .user_agent("MeetingPanel")
                .build()
                .ok()?;
            let mut response = client
                .get("https://hub.jw.org/meetings/api/languages")
                .timeout(std::time::Duration::from_secs(5))
                .send()
                .await
                .ok()?
                .error_for_status()
                .ok()?;
            let mut body: Vec<u8> = Vec::new();
            while let Some(chunk) = response.chunk().await.ok()? {
                body.extend_from_slice(&chunk);
                if body.len() > 2 * 1024 * 1024 {
                    return None;
                }
            }
            serde_json::from_slice::<Value>(&body).ok()
        }
        .await;
        if let Some(value) = fetched {
            let mut fresh_codes = Vec::new();
            hub_language_codes(&value, &mut fresh_codes, 0);
            fresh_codes.sort();
            fresh_codes.dedup();
            if !fresh_codes.is_empty() {
                codes = fresh_codes;
                source = "hub";
                if let Some(parent) = path.parent() {
                    let _ = tokio::fs::create_dir_all(parent).await;
                }
                let record = json!({"fetchedOn": today.to_string(), "codes": codes});
                if let Ok(text) = serde_json::to_string(&record) {
                    let _ = tokio::fs::write(&path, text).await;
                }
            }
        }
    }
    json!({
        "status": hub_language_status(&codes, &candidates),
        "source": source,
        "checkedOn": cache.as_ref().and_then(|c| c["fetchedOn"].as_str()).unwrap_or(""),
    })
}

pub async fn languages(State(app): State<Arc<AppState>>) -> Response {
    let config = language_config(&app);
    let mut codes = configured_languages(&config);
    codes.sort();
    if codes.is_empty() {
        codes = vec!["pt".into(), "en".into()];
    }
    let languages: Vec<Value> = codes.iter().map(|code| {
        let profile = profile(&config, code);
        let normalized = code.to_lowercase();
        let interface_locale = profile["interfaceLocale"].as_str().unwrap_or("");
        let workbook = ["meetingWorkbookPaths", "legacyMeetingWorkbookPaths"].iter()
            .any(|key| profile[key].as_array().map(|a| !a.is_empty()).unwrap_or(false));
        let watchtower = profile["semantic"]["watchtowerStudyPatterns"]
            .as_array().map(|a| !a.is_empty()).unwrap_or(false);
        json!({
            "code": normalized,
            "name": profile["displayName"].as_str().unwrap_or(code),
            "interfaceLocale": interface_locale,
            "writtenLanguage": profile["writtenLanguage"].as_str().unwrap_or(""),
            "locale": if interface_locale.is_empty() {
                if normalized == "en" { "en-US" } else { "pt-BR" }
            } else { interface_locale },
            "catalog": if normalized == "pt" || normalized == "en" { "local" } else { "official-content" },
            "status": "available",
            "workbook": workbook,
            "watchtower": watchtower,
        })
    }).collect();
    let selected = selected_language(&app, &config).await;
    let selected_profile = profile(&config, &selected);
    let candidates = vec![
        selected.clone(),
        selected_profile["writtenLanguage"]
            .as_str()
            .unwrap_or("")
            .to_string(),
        selected_profile["interfaceLocale"]
            .as_str()
            .unwrap_or("")
            .to_string(),
        selected_profile["jwPath"]
            .as_str()
            .unwrap_or("")
            .to_string(),
    ];
    Json(json!({
        "ok": true,
        "defaultLanguage": default_language(&config),
        "selectedLanguage": selected,
        "languages": languages,
        "hubLanguageCheck": hub_language_check(&app, candidates).await,
    }))
    .into_response()
}

pub async fn catalog_status(State(app): State<Arc<AppState>>) -> Response {
    let config = language_config(&app);
    let language = selected_language(&app, &config).await;
    Json(catalog_status_value(&app, &language, refreshing(&app)).await).into_response()
}

pub async fn sources_status(State(app): State<Arc<AppState>>) -> Response {
    let config = language_config(&app);
    let language = selected_language(&app, &config).await;
    let options = source_options(&app).await;
    let state = app.store.snapshot().await;
    let diagnostics = state["sourceDiagnostics"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    let tail: Vec<Value> = diagnostics.iter().rev().take(20).rev().cloned().collect();
    Json(json!({
        "ok": true,
        "resolverVersion": RESOLVER_VERSION,
        "sourceLanguage": language,
        "sourceProfile": profile(&config, &language),
        "jwLibrary": jw_library_status(&options),
        "wolCatalog": catalog_status_value(&app, &language, refreshing(&app)).await,
        "diagnostics": tail,
    }))
    .into_response()
}

/// Boot decision for the automatic WOL catalog refresh: pure so the
/// cadence is testable without network. Fresh catalog -> no network;
/// missing/stale -> refresh, but a failed auto attempt is not retried
/// on every boot (24 h negative stamp), and mode "off" never fetches.
fn catalog_auto_due(
    mode: &str,
    fresh: bool,
    last_attempt_unix: Option<i64>,
    now_unix: i64,
) -> bool {
    if mode == "off" || fresh {
        return false;
    }
    match last_attempt_unix {
        Some(at) => now_unix - at >= 24 * 3600,
        None => true,
    }
}

/// Startup/first-run catalog update (Andrey): runs in background after
/// the server is up, never blocks boot, single-flight with the manual
/// button, and does no network at all when the catalog is fresh.
pub fn spawn_catalog_auto_refresh(app: Arc<AppState>) {
    tokio::spawn(async move {
        let options = source_options(&app).await;
        let mode = options["wolCatalogMode"]
            .as_str()
            .unwrap_or("suggest")
            .to_string();
        let refresh_days = options["wolCatalogRefreshDays"].as_i64().unwrap_or(7);
        let config = language_config(&app);
        let language = selected_language(&app, &config).await;
        let fresh = catalog_fresh(&wol_catalog(&app, &language), refresh_days);
        let stamp_path = app.root.join("storage/runtime/wol-catalog-auto.json");
        let last_attempt = read_json(&stamp_path)
            .filter(|stamp| stamp["language"].as_str() == Some(language.as_str()))
            .and_then(|stamp| stamp["attemptedAt"].as_i64());
        let now = crate::clock::now().timestamp().as_second();
        if !catalog_auto_due(&mode, fresh, last_attempt, now) {
            return;
        }
        let started = {
            let mut set = CATALOG_IN_FLIGHT.lock().unwrap_or_else(|e| e.into_inner());
            set.get_or_insert_with(HashSet::new)
                .insert(language.clone())
        };
        if !started {
            return;
        }
        if let Some(parent) = stamp_path.parent() {
            let _ = tokio::fs::create_dir_all(parent).await;
        }
        let stamp = json!({"language": language, "attemptedAt": now});
        let _ = tokio::fs::write(&stamp_path, stamp.to_string()).await;
        let catalog = refresh_wol_catalog(&app, &language);
        let songs = fetch_song_catalog_force(&app, &language, false);
        let (result, _) = tokio::join!(catalog, songs);
        match result {
            Ok(count) => add_diagnostic(&app, "info",
                &format!("Catálogo WOL atualizado automaticamente para o idioma {language} ({count} publicações).")).await,
            Err(message) => add_diagnostic(&app, "warning",
                &format!("A atualização automática do catálogo falhou: {message}")).await,
        }
        CATALOG_IN_FLIGHT
            .lock()
            .unwrap_or_else(|e| e.into_inner())
            .as_mut()
            .map(|set| set.remove(&language));
    });
}

pub async fn catalog_refresh(State(app): State<Arc<AppState>>, _body: Bytes) -> Response {
    let options = source_options(&app).await;
    if options["wolCatalogMode"].as_str() == Some("off") {
        return (StatusCode::BAD_REQUEST, Json(json!({
            "ok": false,
            "error": "O catálogo WOL está desativado nas configurações de fontes.",
            "errorCode": crate::error_code("O catálogo WOL está desativado nas configurações de fontes."),
        }))).into_response();
    }
    let config = language_config(&app);
    let language = selected_language(&app, &config).await;
    // PS1 Start-BackgroundWolCatalogRefresh -Force: WOL tables + songs,
    // one job at a time; a second click just reports refreshing.
    let started = {
        let mut set = CATALOG_IN_FLIGHT.lock().unwrap_or_else(|e| e.into_inner());
        set.get_or_insert_with(HashSet::new)
            .insert(language.clone())
    };
    if started {
        let app = app.clone();
        let language = language.clone();
        tokio::spawn(async move {
            let catalog = refresh_wol_catalog(&app, &language);
            let songs = fetch_song_catalog_force(&app, &language, true);
            let (result, _) = tokio::join!(catalog, songs);
            match result {
                Ok(count) => {
                    add_diagnostic(
                        &app,
                        "info",
                        &format!(
                        "Catálogo WOL atualizado para o idioma {language} ({count} publicações)."
                    ),
                    )
                    .await
                }
                Err(message) => {
                    add_diagnostic(
                        &app,
                        "warning",
                        &format!("A atualização do catálogo falhou: {message}"),
                    )
                    .await
                }
            }
            CATALOG_IN_FLIGHT
                .lock()
                .unwrap_or_else(|e| e.into_inner())
                .as_mut()
                .map(|set| set.remove(&language));
        });
    }
    Json(json!({
        "ok": true,
        "accepted": true,
        "status": catalog_status_value(&app, &language, true).await,
    }))
    .into_response()
}

async fn add_diagnostic(app: &Arc<AppState>, severity: &str, message: &str) {
    let entry = json!({
        "at": crate::clock::now_iso_secs(),
        "source": "wol-catalog", "route": "", "field": "refresh",
        "severity": severity, "message": message,
        "resolverVersion": RESOLVER_VERSION,
    });
    app.store
        .update(|state| {
            let mut items = state["sourceDiagnostics"]
                .as_array()
                .cloned()
                .unwrap_or_default();
            items.push(entry);
            if items.len() > 50 {
                items.drain(..items.len() - 50);
            }
            state["sourceDiagnostics"] = Value::Array(items);
        })
        .await;
}

fn catalog_checksum(value: &Value) -> String {
    use sha2::{Digest, Sha256};
    let bytes = serde_json::to_string(value).unwrap_or_default();
    Sha256::digest(bytes.as_bytes())
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect()
}

fn catalog_identity(html: &str, document_id: &str, jw_path: &str) -> bool {
    let doc_re = regex::Regex::new(
        r#"(?is)<input\b[^>]*\bid\s*=\s*["']docId["'][^>]*\bvalue\s*=\s*["'](\d+)["']"#,
    )
    .unwrap();
    let doc_re2 = regex::Regex::new(
        r#"(?is)<input\b[^>]*\bvalue\s*=\s*["'](\d+)["'][^>]*\bid\s*=\s*["']docId["']"#,
    )
    .unwrap();
    if let Some(cap) = doc_re.captures(html).or_else(|| doc_re2.captures(html)) {
        if &cap[1] != document_id {
            return false;
        }
    }
    let lang_re =
        regex::Regex::new(r#"(?is)<html\b[^>]*\blang\s*=\s*["']([A-Za-z-]+)["']"#).unwrap();
    if let Some(cap) = lang_re.captures(html) {
        if !cap[1].to_lowercase().starts_with(&jw_path.to_lowercase()) {
            return false;
        }
    }
    true
}

/// ConvertFrom-WolCatalogHtml: table rows first, p.sh paragraphs fallback.
fn parse_catalog_entries(html: &str, scope: &str, language: &str, source_url: &str) -> Vec<Value> {
    let mut entries: Vec<Value> = Vec::new();
    let mut seen: HashSet<String> = HashSet::new();
    let year_tail = regex::Regex::new(r"\s+(\d{4}(?:\s*[,;]\s*\d{4})*)$").unwrap();
    let year_strip = regex::Regex::new(r"\s*[-–—−]\s*\d{4}(?:\s*[,;]\s*\d{4})*$").unwrap();
    let header_re =
        regex::Regex::new(r"(?i)^(abbreviation|abreviatura|mnemonic|sigla|símbolo|symbol)$")
            .unwrap();
    let valid_re = regex::Regex::new(r"^[A-Za-z][A-Za-z0-9.-]*(?:-[A-Za-z0-9]+)?$").unwrap();
    let mut add = |mnemonic: &str,
                   short: &str,
                   full: &str,
                   format: &str,
                   copyright: &str,
                   entries: &mut Vec<Value>| {
        let mnemonic = mnemonic.trim();
        let (mut short, mut full, mut copyright) = (
            short.trim().to_string(),
            full.trim().to_string(),
            copyright.trim().to_string(),
        );
        if scope == "historical" && copyright.is_empty() {
            let title = if full.is_empty() { &short } else { &full };
            if let Some(cap) = year_tail.captures(title) {
                copyright = cap[1].to_string();
                short = year_strip.replace(&short, "").trim().to_string();
                full = year_strip.replace(&full, "").trim().to_string();
            }
        }
        if mnemonic.is_empty() || header_re.is_match(mnemonic) || !valid_re.is_match(mnemonic) {
            return;
        }
        if short.is_empty() && full.is_empty() {
            return;
        }
        let normalized = mnemonic.to_lowercase().replace('.', "");
        let key = format!("{scope}|{normalized}|{short}|{full}|{copyright}");
        if !seen.insert(key.clone()) {
            return;
        }
        let identity = &catalog_checksum(&json!(key))[..12];
        let document_id = regex::Regex::new(r"/(\d+)(?:[/?#]|$)")
            .unwrap()
            .captures(source_url)
            .map(|cap| cap[1].to_string())
            .unwrap_or_default();
        entries.push(json!({
            "publicationId": format!("{scope}:{normalized}:{identity}"),
            "language": language, "mnemonic": mnemonic,
            "normalizedMnemonic": normalized, "mediaPubCode": "",
            "documentId": document_id, "shortTitle": short,
            "fullTitle": if full.is_empty() { short.clone() } else { full },
            "format": format, "copyright": copyright, "coverage": scope,
            "kind": "publication", "source": "wol-catalog",
            "sourceUrl": source_url, "resolverVersion": RESOLVER_VERSION,
        }));
    };
    let row_re = regex::Regex::new(r"(?is)<tr\b[^>]*>(.*?)</tr>").unwrap();
    let cell_re = regex::Regex::new(r"(?is)<t[dh]\b[^>]*>(.*?)</t[dh]>").unwrap();
    for row in row_re.captures_iter(html) {
        let cells: Vec<String> = cell_re
            .captures_iter(&row[1])
            .map(|cell| crate::meeting_data::plain_text(&cell[1]))
            .collect();
        if cells.len() < 2 {
            continue;
        }
        add(
            &cells[0],
            &cells[1],
            cells.get(2).map(String::as_str).unwrap_or(""),
            cells.get(3).map(String::as_str).unwrap_or(""),
            "",
            &mut entries,
        );
    }
    if entries.is_empty() {
        let p_re = regex::Regex::new(r"(?is)<p\b([^>]*)>(.*?)</p>").unwrap();
        let sh_re = regex::Regex::new(r#"(?i)class\s*=\s*["'][^"']*\bsh\b[^"']*["']"#).unwrap();
        let line_re =
            regex::Regex::new(r"^([A-Za-z][A-Za-z0-9.-]*(?:-[A-Za-z0-9]+)?)\s*[-–—]\s*(.+)$")
                .unwrap();
        for paragraph in p_re.captures_iter(html) {
            if !sh_re.is_match(&paragraph[1]) {
                continue;
            }
            let text = crate::meeting_data::plain_text(&paragraph[2]);
            let Some(cap) = line_re.captures(&text) else {
                continue;
            };
            let mut rest = cap[2].trim().to_string();
            let mut copyright = String::new();
            if let Some(years) = year_tail.captures(&rest) {
                copyright = years[1].to_string();
                rest = rest[..years.get(0).unwrap().start()].trim().to_string();
                rest = rest
                    .trim_end_matches(['-', '–', '—', '−'])
                    .trim()
                    .to_string();
            }
            add(
                &cap[1],
                &rest.clone(),
                &rest.clone(),
                "Historical",
                &copyright,
                &mut entries,
            );
        }
    }
    entries
}

/// Refresh-WolCatalog: current + historical abbreviation documents via WOL
/// document route, then finder route; previous entries survive a failed
/// scope; writes cache/shared/wol-catalog/{language}.json atomically.
async fn refresh_wol_catalog(app: &Arc<AppState>, language: &str) -> Result<usize, String> {
    let config = language_config(app);
    if !configured_languages(&config)
        .iter()
        .any(|code| code == language)
    {
        return Err("Idioma do catálogo não configurado.".into());
    }
    let profile = crate::meeting_data::SourceProfile::from_config(language, config.as_ref());
    let existing = wol_catalog(app, language);
    let now = crate::clock::now_iso_secs();
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(20))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .map_err(|e| e.to_string())?;
    let mut all_entries: Vec<Value> = Vec::new();
    let mut indexes = serde_json::Map::new();
    let mut diagnostics: Vec<Value> = Vec::new();
    let mut success = 0;
    for scope in ["current", "historical"] {
        let (ids, fallback_ids) = if scope == "current" {
            (&profile.catalog_current_ids, &Vec::new())
        } else {
            (
                &profile.catalog_historical_ids,
                &profile.catalog_historical_fallback_ids,
            )
        };
        // (documentId, priority): abbreviations first, guide only as guideUrls.
        let mut candidates: Vec<(String, i64)> = Vec::new();
        if let Some(id) = ids.first() {
            candidates.push((id.clone(), 0));
        }
        if let Some(id) = fallback_ids.first() {
            if !candidates.iter().any(|(known, _)| known == id) {
                candidates.push((id.clone(), 1));
            }
        }
        let guide_urls: Vec<String> = [ids.get(1), fallback_ids.get(1)]
            .into_iter()
            .flatten()
            .map(|id| profile.document_url(id))
            .collect();
        let mut entries: Vec<Value> = Vec::new();
        let mut selected: Option<(String, String, i64)> = None;
        let mut attempts: Vec<String> = Vec::new();
        for (document_id, priority) in &candidates {
            let urls = [
                profile.document_url(document_id),
                format!("https://www.jw.org/finder?wtlocale={}&docid={document_id}&srctype=wol&srcid=share",
                    profile.written_language),
            ];
            for url in urls {
                let attempt = async {
                    let response = client
                        .get(&url)
                        .send()
                        .await
                        .map_err(|e| e.to_string())?
                        .error_for_status()
                        .map_err(|e| e.to_string())?;
                    let host = response.url().host_str().unwrap_or("").to_lowercase();
                    if !(host == "jw.org" || host.ends_with(".jw.org")) {
                        return Err("redirecionamento fora de jw.org".to_string());
                    }
                    let html = response.text().await.map_err(|e| e.to_string())?;
                    if !catalog_identity(&html, document_id, &profile.jw_path) {
                        return Err(
                            "A página retornada não corresponde ao documento ou idioma solicitado."
                                .into(),
                        );
                    }
                    let parsed = parse_catalog_entries(&html, scope, language, &url);
                    if parsed.is_empty() {
                        return Err("O índice não apresentou abreviaturas reconhecíveis.".into());
                    }
                    Ok::<Vec<Value>, String>(parsed)
                }
                .await;
                match attempt {
                    Ok(parsed) => {
                        entries = parsed;
                        selected = Some((url, document_id.clone(), *priority));
                        break;
                    }
                    Err(message) => attempts.push(format!("{url}: {message}")),
                }
            }
            if selected.is_some() {
                break;
            }
        }
        if let Some((source_url, document_id, priority)) = selected {
            let count = entries.len();
            let checksum = catalog_checksum(&Value::Array(entries.clone()));
            all_entries.extend(entries);
            indexes.insert(
                scope.into(),
                json!({
                    "status": "ready", "sourceUrl": source_url,
                    "sourceDocumentId": document_id, "guideUrls": guide_urls,
                    "fetchedAt": now, "count": count, "checksum": checksum,
                    "fallback": priority > 0, "attempts": attempts,
                }),
            );
            success += 1;
        } else {
            let message = attempts
                .last()
                .cloned()
                .unwrap_or_else(|| "Nenhuma rota WOL foi configurada para este índice.".into());
            let previous: Vec<Value> = existing
                .as_ref()
                .and_then(|catalog| catalog["publications"].as_array().cloned())
                .unwrap_or_default()
                .into_iter()
                .filter(|entry| entry["coverage"].as_str() == Some(scope))
                .collect();
            let count = previous.len();
            all_entries.extend(previous);
            let source_url = candidates
                .first()
                .map(|(id, _)| profile.document_url(id))
                .unwrap_or_default();
            indexes.insert(
                scope.into(),
                json!({
                    "status": if count > 0 { "cached" } else { "error" },
                    "sourceUrl": source_url, "guideUrls": guide_urls, "fetchedAt": "",
                    "count": count, "checksum": "", "error": message, "attempts": attempts,
                }),
            );
            diagnostics.push(json!({
                "at": now, "scope": scope, "source": "wol",
                "route": source_url, "message": message, "attempts": attempts,
            }));
        }
    }
    if success == 0 && existing.is_none() {
        return Err("Nenhum índice WOL pôde ser atualizado.".into());
    }
    let publications = Value::Array(all_entries);
    let catalog = json!({
        "schemaVersion": WOL_CATALOG_SCHEMA, "language": language,
        "resolverVersion": RESOLVER_VERSION, "fetchedAt": now,
        "lastSuccess": if success > 0 { json!(now) }
            else { existing.as_ref().map(|c| c["lastSuccess"].clone()).unwrap_or(json!("")) },
        "lastError": if success > 0 { "" }
            else { diagnostics.first().and_then(|d| d["message"].as_str()).unwrap_or("") },
        "indexes": Value::Object(indexes), "publications": publications,
        "diagnostics": diagnostics,
        "source": {"provider": "wol", "mode": "metadata-only",
                   "indexPath": profile.catalog_index_path},
        "checksum": catalog_checksum(&publications),
    });
    let count = publications.as_array().map(Vec::len).unwrap_or(0);
    let folder = app.root.join("cache/shared/wol-catalog");
    tokio::fs::create_dir_all(&folder)
        .await
        .map_err(|e| e.to_string())?;
    let path = folder.join(format!("{language}.json"));
    let part = folder.join(format!(
        "{language}.json.part-{}-{}",
        std::process::id(),
        SONG_PART.fetch_add(1, Ordering::SeqCst)
    ));
    tokio::fs::write(&part, serde_json::to_string(&catalog).unwrap_or_default())
        .await
        .map_err(|e| e.to_string())?;
    if tokio::fs::rename(&part, &path).await.is_err() {
        let _ = tokio::fs::remove_file(&part).await;
        return Err("Não foi possível gravar o catálogo WOL.".into());
    }
    Ok(count)
}

fn cached_songs(path: &PathBuf) -> Vec<Value> {
    read_json(path)
        .and_then(|v| v.as_array().cloned())
        .unwrap_or_default()
        .into_iter()
        .filter(|song| {
            song["number"].as_i64().unwrap_or(0) >= 1
                && song["title"]
                    .as_str()
                    .map(|t| !t.is_empty())
                    .unwrap_or(false)
        })
        .collect()
}

/// PS1 ConvertTo-MeetingSongCatalog: numbered titles are the real songbook;
/// alternate renditions reuse titles on higher tracks and are dropped.
fn convert_song_catalog(response: &Value, written: &str) -> Vec<Value> {
    let variants = response["files"][written]["MP4"]
        .as_array()
        .or_else(|| response["files"]["T"]["MP4"].as_array())
        .cloned()
        .unwrap_or_default();
    let mut by_track: std::collections::BTreeMap<i64, Value> = std::collections::BTreeMap::new();
    for variant in variants {
        let track = variant["track"].as_i64().unwrap_or(0);
        if !(1..=999).contains(&track) {
            continue;
        }
        // Prefer 720p like the other resolvers, else keep the first seen.
        let better = variant["label"].as_str() == Some("720p");
        match by_track.get(&track) {
            None => {
                by_track.insert(track, variant);
            }
            Some(existing) if better && existing["label"].as_str() != Some("720p") => {
                by_track.insert(track, variant);
            }
            _ => {}
        }
    }
    let entries: Vec<(i64, String, f64, bool)> = by_track
        .into_iter()
        .map(|(track, variant)| {
            let title = variant["title"].as_str().unwrap_or("").to_string();
            let numbered = title
                .trim_start()
                .strip_prefix(&track.to_string())
                .map(|rest| rest.trim_start().starts_with(['.', '-', ':', ')']))
                .unwrap_or(false);
            (
                track,
                title,
                variant["duration"].as_f64().unwrap_or(0.0).max(0.0),
                numbered,
            )
        })
        .collect();
    if entries.is_empty() {
        return Vec::new();
    }
    let strict = entries.iter().filter(|e| e.3).count() * 2 >= entries.len();
    let mut contiguous_max = 0;
    for entry in &entries {
        if entry.0 == contiguous_max + 1 {
            contiguous_max = entry.0;
        } else {
            break;
        }
    }
    entries
        .into_iter()
        .filter(|e| if strict { e.3 } else { e.0 <= contiguous_max })
        .map(|(number, title, duration, _)| {
            json!({
                "number": number,
                "title": crate::timeline::song_display_title(
                    if written == "E" { "Song" } else { "Cântico" }, number, &title),
                "duration": duration,
            })
        })
        .collect()
}

async fn fetch_song_catalog(app: &Arc<AppState>, language: &str) -> Vec<Value> {
    fetch_song_catalog_force(app, language, false).await
}

async fn fetch_song_catalog_force(app: &Arc<AppState>, language: &str, force: bool) -> Vec<Value> {
    let lock = song_fetch_lock(language);
    let _guard = lock.lock().await;
    // Another caller may have refreshed while we waited: reuse, don't refetch.
    let cache_path = app
        .root
        .join(format!("cache/shared/runtime/song-catalog-{language}.json"));
    if !force && song_cache_fresh(&cache_path) {
        let cached = cached_songs(&cache_path);
        if !cached.is_empty() {
            return cached;
        }
    }
    let written = if language == "en" { "E" } else { "T" };
    let url = format!(
        "https://b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS?langwritten={written}&txtCMSLang={written}&alllangs=0&output=json&fileformat=MP4&pub=sjjm"
    );
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(30))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default();
    let Ok(response) = client.get(&url).send().await else {
        return Vec::new();
    };
    let Ok(response) = response.error_for_status() else {
        return Vec::new();
    };
    let Ok(text) = response.text().await else {
        return Vec::new();
    };
    let Ok(value) = serde_json::from_str::<Value>(&text) else {
        return Vec::new();
    };
    let songs = convert_song_catalog(&value, written);
    if !songs.is_empty() {
        let path = app
            .root
            .join(format!("cache/shared/runtime/song-catalog-{language}.json"));
        if let Some(parent) = path.parent() {
            let _ = tokio::fs::create_dir_all(parent).await;
        }
        let part = path.with_extension(format!(
            "json.part-{}-{}",
            std::process::id(),
            SONG_PART.fetch_add(1, Ordering::SeqCst)
        ));
        if tokio::fs::write(&part, serde_json::to_string(&songs).unwrap_or_default())
            .await
            .is_ok()
            && tokio::fs::rename(&part, &path).await.is_err()
        {
            let _ = tokio::fs::remove_file(&part).await;
        }
    }
    songs
}

pub async fn song_catalog(State(app): State<Arc<AppState>>) -> Response {
    let config = language_config(&app);
    let language = selected_language(&app, &config).await;
    let language: String = language
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .collect();
    let path = app
        .root
        .join(format!("cache/shared/runtime/song-catalog-{language}.json"));
    let mut songs = cached_songs(&path);
    let mut fresh = song_cache_fresh(&path);
    let mut refreshing_now = refreshing(&app);
    if songs.is_empty() {
        // Nothing cached: fetch now instead of leaving the picker on
        // skeletons forever (PS1 background worker filled the cache).
        songs = fetch_song_catalog(&app, &language).await;
        fresh = !songs.is_empty() && song_cache_fresh(&path);
    } else if !fresh {
        refreshing_now = true;
        // Spawn only if no fetch for this language is already in flight.
        if song_fetch_lock(&language).try_lock().is_ok() {
            let app = app.clone();
            let language = language.clone();
            tokio::spawn(async move {
                fetch_song_catalog(&app, &language).await;
            });
        }
    }
    Json(json!({
        "ok": true,
        "language": language,
        "songs": songs,
        // Honest freshness: stale cache being refreshed in background is
        // still stale until the fetch lands.
        "fresh": fresh,
        "refreshing": refreshing_now,
    }))
    .into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn catalog_entries_table_and_paragraph() {
        let html = "<table><tr><th>Abbreviation</th><th>Short</th></tr>\
            <tr><td>mwb</td><td>Meeting Workbook</td><td>Life and Ministry Meeting Workbook</td><td>Print</td></tr>\
            <tr><td>w</td><td>The Watchtower</td></tr></table>";
        let entries = parse_catalog_entries(
            html,
            "current",
            "en",
            "https://wol.jw.org/en/wol/d/r1/lp-e/1200270068",
        );
        assert_eq!(entries.len(), 2);
        assert_eq!(entries[0]["normalizedMnemonic"], "mwb");
        assert_eq!(entries[0]["documentId"], "1200270068");
        assert_eq!(entries[0]["language"], "en");
        let historical = "<p class=\"sh\">bi12 - Bíblia de Estudo 2015</p>";
        let entries = parse_catalog_entries(
            historical,
            "historical",
            "pt",
            "https://wol.jw.org/pt/wol/d/r5/lp-t/1200106368",
        );
        assert_eq!(entries.len(), 1);
        assert_eq!(entries[0]["copyright"], "2015");
        assert_eq!(entries[0]["shortTitle"], "Bíblia de Estudo");
    }

    #[test]
    fn catalog_auto_refresh_cadence() {
        let now = 1_800_000_000;
        // First run (no catalog, never attempted): due.
        assert!(catalog_auto_due("suggest", false, None, now));
        // Fresh catalog: no network on boot, ever.
        assert!(!catalog_auto_due("suggest", true, None, now));
        assert!(!catalog_auto_due(
            "suggest",
            true,
            Some(now - 30 * 86400),
            now
        ));
        // Disabled in settings: never.
        assert!(!catalog_auto_due("off", false, None, now));
        // Failed/stale attempt yesterday-ish: wait out the negative day.
        assert!(!catalog_auto_due("suggest", false, Some(now - 3600), now));
        assert!(catalog_auto_due(
            "suggest",
            false,
            Some(now - 24 * 3600),
            now
        ));
    }

    #[test]
    fn hub_language_codes_and_status() {
        let payload = json!({"items": [
            {"code": "PT", "name": "Português"},
            {"languageCode": "E", "locale": "en-US"},
        ]});
        let mut codes = Vec::new();
        hub_language_codes(&payload, &mut codes, 0);
        assert_eq!(hub_language_status(&codes, &["pt".into()]), "ok");
        assert_eq!(
            hub_language_status(&codes, &["en".into(), "E".into()]),
            "ok"
        );
        assert_eq!(hub_language_status(&codes, &["es".into()]), "mismatch");
        assert_eq!(hub_language_status(&[], &["pt".into()]), "unknown");
    }

    #[test]
    fn catalog_identity_checks_doc_and_language() {
        let html = "<html lang=\"en\"><input id=\"docId\" value=\"1200270068\">";
        assert!(catalog_identity(html, "1200270068", "en"));
        assert!(!catalog_identity(html, "999", "en"));
        assert!(!catalog_identity(html, "1200270068", "pt"));
    }
}
