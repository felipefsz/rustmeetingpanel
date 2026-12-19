//! Phase 5 playlist import: POST /api/import-playlist (preview by path),
//! /api/import-playlist/upload (raw body + X-Filename) and
//! /api/import-playlist/commit. Ports Playlist.ps1 + JW-LIBRARY-NOTES.md:
//! .jwlplaylist is a ZIP with userData.db (SQLite); thumbnails are GUID
//! files without extension reached via PlaylistItem.ThumbnailFilePath ->
//! IndependentMedia.FilePath, extension derived from MimeType; Label may
//! carry simple HTML, stripped here. Staging lives under
//! storage/runtime/<scope>/playlist-staging/<token>/ (Playlist.ps1:8-18);
//! the /cache static route only serves root/cache (main.rs), so staged
//! media is mirrored (hardlink, copy fallback) into
//! cache/external/staged/<token>/ to keep the public preview URL
//! /cache/external/staged/<token>/... working without touching main.rs.
//! Commit moves media+poster from staging into
//! cache/external/<week-scope>/<playlist-name>/ and saves to mediaItems.
//!
//! Official Location references (KeySymbol/Track/IssueTagNumber) resolve
//! via GETPUBMEDIALINKS after parsing (Resolve-JwMedia, Playlist.ps1);
//! unresolved ones keep the PowerShell warning and extracted thumbnail.
//! Left out: WOL catalog labeling (catalogReference stays null).
//! - JW Library local-cache fallback by hash (Find-JwLibraryMediaByHash)
//!   when the asset is not inside the ZIP.
//! - Reconcile-MediaLibrary after commit (warnings/diagnostic returned
//!   empty); staging is removed after every commit attempt, like Routes.ps1.

use crate::AppState;
use axum::{
    body::Bytes,
    extract::{Request, State},
    http::StatusCode,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Map, Value};
use std::{
    collections::HashMap,
    io::{Read, Write},
    path::{Path, PathBuf},
    sync::Arc,
};

const MAX_UPLOAD_BYTES: usize = 536_870_912; // 512 MiB
const MAX_DB_BYTES: u64 = 52_428_800; // 50 MiB
const MAX_ENTRIES: usize = 25_000;
const MAX_UNCOMPRESSED: u64 = 4_294_967_296; // 4 GiB
const MAX_ASSET_BYTES: u64 = 2_147_483_648; // 2 GiB
const ALLOWED_EXTS: &[&str] = &[
    ".mp4", ".m4v", ".webm", ".ogg", ".ogv", ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg",
];
const IMAGE_EXTS: &[&str] = &[".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg"];

fn error(message: &str) -> Response {
    (
        StatusCode::BAD_REQUEST,
        Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})),
    )
        .into_response()
}

fn guid() -> String {
    crate::ids::guid()
}

fn s(value: &Value) -> String {
    match value {
        Value::String(text) => text.clone(),
        Value::Number(number) => number.to_string(),
        _ => String::new(),
    }
}

fn prop<'a>(row: &'a Value, names: &[&str]) -> &'a Value {
    for name in names {
        if let Some(value) = row.get(name) {
            if !value.is_null() {
                return value;
            }
        }
    }
    &Value::Null
}

fn strip_html(label: &str) -> String {
    let mut out = String::with_capacity(label.len());
    let mut in_tag = false;
    for ch in label.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => in_tag = false,
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    out.trim().to_string()
}

/// Signature kind from the first bytes, mirroring Get-FileSignatureKind.
fn signature_kind(head: &[u8]) -> &'static str {
    if head.starts_with(&[0xFF, 0xD8, 0xFF])
        || head.starts_with(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A])
        || head.starts_with(b"GIF8")
        || (head.len() >= 12 && &head[0..4] == b"RIFF" && &head[8..12] == b"WEBP")
    {
        return "image";
    }
    if head.starts_with(&[0x1A, 0x45, 0xDF, 0xA3]) || (head.len() >= 12 && &head[4..8] == b"ftyp") {
        return "video";
    }
    if head.starts_with(b"OggS") || head.starts_with(b"ID3") || head.starts_with(&[0xFF, 0xFB]) {
        return "audio";
    }
    let text = String::from_utf8_lossy(head);
    let text = text.trim_start_matches(['\u{feff}', '\0', ' ', '\t', '\r', '\n']);
    let lower = text.to_lowercase();
    if (lower.starts_with("<svg") || (lower.starts_with("<?xml") && lower.contains("<svg")))
        && !lower.contains("<script")
    {
        return "image";
    }
    "unknown"
}

fn expected_kind(extension: &str) -> &'static str {
    if IMAGE_EXTS.contains(&extension) {
        "image"
    } else if extension == ".ogg" {
        "audio" // PowerShell Get-AssetKindFromExtension quirk, kept for parity
    } else {
        "video"
    }
}

fn extension_of(name: &str) -> String {
    Path::new(name)
        .extension()
        .map(|ext| format!(".{}", ext.to_string_lossy().to_lowercase()))
        .unwrap_or_default()
}

fn mime_extension(mime: &str) -> &'static str {
    match mime.to_lowercase().as_str() {
        "image/jpeg" => ".jpg",
        "image/png" => ".png",
        "image/webp" => ".webp",
        "image/gif" => ".gif",
        "image/svg+xml" => ".svg",
        "video/mp4" => ".mp4",
        "video/webm" => ".webm",
        "video/ogg" => ".ogg",
        _ => "",
    }
}

/// week-AAAA-SS/<lang>/<midweek|weekend> or "unassigned" (Get-PlaylistRuntimeScope).
fn runtime_scope(state: &Value) -> String {
    let year = state["meeting"]["year"].as_i64().unwrap_or(0);
    let week = state["meeting"]["week"].as_i64().unwrap_or(0);
    if year == 0 || week == 0 {
        return "unassigned".to_string();
    }
    let language: String = state["settings"]["sourceLanguage"]
        .as_str()
        .unwrap_or("pt")
        .to_lowercase()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .collect();
    let language = if language.is_empty() {
        "pt".to_string()
    } else {
        language
    };
    let mode = state["settings"]["meetingMode"].as_str().unwrap_or("auto");
    let kind = match mode {
        "weekend" => "weekend",
        "midweek" => "midweek",
        _ => {
            if crate::clock::is_weekend_now() {
                "weekend"
            } else {
                "midweek"
            }
        }
    };
    format!("week-{year}-{week:02}/{language}/{kind}")
}

/// Get-PlaylistStagingPath: storage/runtime/<scope>/playlist-staging/<token>.
fn staging_dir(root: &Path, state: &Value, token: &str) -> PathBuf {
    root.join("storage/runtime")
        .join(runtime_scope(state))
        .join("playlist-staging")
        .join(token)
}

/// Public mirror so /cache/external/staged/<token>/... resolves through the
/// existing /cache route, which cannot reach storage/ (see header note).
fn public_dir(root: &Path, token: &str) -> PathBuf {
    root.join("cache/external/staged").join(token)
}

fn mirror_file(source: &Path, target: &Path) -> std::io::Result<()> {
    if let Some(parent) = target.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let _ = std::fs::remove_file(target);
    std::fs::hard_link(source, target).or_else(|_| std::fs::copy(source, target).map(|_| ()))
}

/// Locate staging by manifest: current scope first, then any scope under
/// storage/runtime (scope may change between import and commit, as in
/// Get-PlaylistStagingPath), then the legacy cache/external/staged layout.
fn find_staging(root: &Path, state: &Value, token: &str) -> PathBuf {
    let manifest = format!("playlist-import-{token}.json");
    let current = staging_dir(root, state, token);
    if current.join(&manifest).is_file() {
        return current;
    }
    fn search(dir: &Path, manifest: &str, depth: usize) -> Option<PathBuf> {
        if depth == 0 {
            return None;
        }
        for entry in std::fs::read_dir(dir).ok()?.flatten() {
            let path = entry.path();
            if path.is_dir() {
                if path.join(manifest).is_file() {
                    return Some(path);
                }
                if let Some(found) = search(&path, manifest, depth - 1) {
                    return Some(found);
                }
            }
        }
        None
    }
    if let Some(found) = search(&root.join("storage/runtime"), &manifest, 6) {
        return found;
    }
    let legacy = public_dir(root, token);
    if legacy.join(&manifest).is_file() {
        return legacy;
    }
    current
}

fn remove_staging(root: &Path, state: &Value, token: &str) {
    let staging = find_staging(root, state, token);
    // Only ever delete a playlist-staging/<token> (or legacy staged/<token>).
    let name_ok = staging.file_name().map(|n| n == token).unwrap_or(false);
    if name_ok {
        let _ = std::fs::remove_dir_all(&staging);
    }
    let _ = std::fs::remove_dir_all(public_dir(root, token));
}

fn valid_token(token: &str) -> bool {
    token.len() == 32 && token.chars().all(|c| c.is_ascii_hexdigit())
}

struct Asset {
    url: String,
    staged_file: String,
    kind: &'static str,
}

/// Copy one IndependentMedia asset from the ZIP into staging
/// (Copy-PlaylistAssetToStaging). Thumb GUIDs have no extension:
/// it is derived from MimeType.
fn copy_asset(
    zip: &mut zip::ZipArchive<std::fs::File>,
    media: &Value,
    staging: &Path,
    public: &Path,
    token: &str,
) -> Option<Asset> {
    let relative = s(prop(media, &["FilePath", "filePath", "Path", "path"]));
    let relative = relative.trim().replace('\\', "/");
    if relative.split('/').any(|part| part == "..") || relative.starts_with('/') {
        return None;
    }
    let name = s(prop(
        media,
        &[
            "OriginalFilename",
            "originalFilename",
            "FileName",
            "fileName",
        ],
    ));
    let mut extension = extension_of(&name);
    if extension.is_empty() {
        extension = extension_of(&relative);
    }
    if extension.is_empty() {
        extension = mime_extension(&s(prop(media, &["MimeType", "mimeType"]))).to_string();
    }
    if !ALLOWED_EXTS.contains(&extension.as_str()) {
        return None;
    }
    let mut entry = zip.by_name(&relative).ok()?;
    if entry.size() == 0 || entry.size() > MAX_ASSET_BYTES {
        return None;
    }
    std::fs::create_dir_all(staging).ok()?;
    let file_name = format!("{}{}", guid(), extension);
    let part_path = staging.join(format!("{file_name}.part"));
    let copied = (|| -> Option<()> {
        let mut out = std::fs::File::create(&part_path).ok()?;
        let mut limited = entry.by_ref().take(MAX_ASSET_BYTES + 1);
        let mut head = [0u8; 512];
        let mut head_len = 0usize;
        let mut total: u64 = 0;
        let mut buffer = [0u8; 64 * 1024];
        loop {
            let read = limited.read(&mut buffer).ok()?;
            if read == 0 {
                break;
            }
            if head_len < head.len() {
                let take = (head.len() - head_len).min(read);
                head[head_len..head_len + take].copy_from_slice(&buffer[..take]);
                head_len += take;
            }
            total = total.checked_add(read as u64)?;
            if total > MAX_ASSET_BYTES {
                return None;
            }
            out.write_all(&buffer[..read]).ok()?;
        }
        if signature_kind(&head[..head_len]) != expected_kind(&extension) {
            return None;
        }
        out.flush().ok()?;
        drop(out);
        std::fs::rename(&part_path, staging.join(&file_name)).ok()
    })();
    if copied.is_none() {
        let _ = std::fs::remove_file(&part_path);
        return None;
    }
    if mirror_file(&staging.join(&file_name), &public.join(&file_name)).is_err() {
        let _ = std::fs::remove_file(staging.join(&file_name));
        return None;
    }
    Some(Asset {
        url: format!("/cache/external/staged/{token}/{file_name}"),
        staged_file: file_name,
        kind: if IMAGE_EXTS.contains(&extension.as_str()) {
            "image"
        } else {
            "video"
        },
    })
}

/// Official reference awaiting GETPUBMEDIALINKS resolution (async, so it
/// runs after the blocking parse; item index into the preview list).
struct PendingLocation {
    index: usize,
    pub_code: String,
    track: i64,
    issue: String,
}

/// IssueTagNumber (20261000 / 202610) -> GETPUBMEDIALINKS issue (202610).
fn normalize_issue(raw: &str) -> String {
    let raw = raw.trim();
    if raw.is_empty() || raw == "0" {
        return String::new();
    }
    if raw.len() == 8 && raw.bytes().all(|b| b.is_ascii_digit()) {
        return raw[..6].to_string();
    }
    raw.to_string()
}

fn review_item(
    id: String,
    title: &str,
    source_id: String,
    sort_order: i64,
    asset: Option<&Asset>,
    thumbnail: Option<&Asset>,
    warning: &str,
) -> Value {
    let url = asset.map(|a| a.url.clone()).unwrap_or_default();
    let kind = asset.map(|a| a.kind).unwrap_or("unknown");
    let poster = if let Some(thumb) = thumbnail {
        thumb.url.clone()
    } else if kind == "image" {
        url.clone()
    } else {
        String::new()
    };
    json!({
        "id": id, "title": title, "url": url, "poster": poster,
        "posterStagedFile": thumbnail.map(|t| t.staged_file.clone()).unwrap_or_default(),
        "type": kind, "source": "playlist", "sourceId": source_id,
        "sortOrder": sort_order, "available": !url.is_empty(), "warning": warning,
        "stagedFile": asset.map(|a| a.staged_file.clone()).unwrap_or_default(),
        "sourceUrl": "", "canonicalUrl": url, "resolvedAt": "",
        "catalogReference": null, "resolverVersion": "",
        "partId": "", "documentId": "", "paragraph": "", "role": "playlist"
    })
}

fn query_table(conn: &rusqlite::Connection, table: &str) -> Vec<Value> {
    let Ok(mut stmt) = conn.prepare(&format!("SELECT * FROM \"{table}\"")) else {
        return Vec::new();
    };
    let columns: Vec<String> = stmt.column_names().map(str::to_string).collect();
    let Ok(rows) = stmt.query_map([], |row| {
        let mut map = Map::new();
        for (index, column) in columns.iter().enumerate() {
            let value = match row.get_ref(index)? {
                rusqlite::types::ValueRef::Null => Value::Null,
                rusqlite::types::ValueRef::Integer(n) => json!(n),
                rusqlite::types::ValueRef::Real(n) => json!(n),
                rusqlite::types::ValueRef::Text(text) => {
                    json!(String::from_utf8_lossy(text).into_owned())
                }
                rusqlite::types::ValueRef::Blob(_) => Value::Null,
            };
            map.insert(column.clone(), value);
        }
        Ok(Value::Object(map))
    }) else {
        return Vec::new();
    };
    rows.filter_map(Result::ok).collect()
}

/// Import-JwlPlaylist: parse + stage, return the preview payload.
fn import_playlist_file(
    root: &Path,
    state: &Value,
    file_path: &Path,
    playlist_name: &str,
) -> Result<(Value, Vec<PendingLocation>, PathBuf, String), String> {
    if state["settings"]["sourceOptions"]["allowPlaylist"] == json!(false) {
        return Err("A importação de playlists está desativada em Configurações > Fontes.".into());
    }
    if extension_of(&file_path.to_string_lossy()) != ".jwlplaylist" || !file_path.is_file() {
        return Err("Selecione um arquivo .jwlplaylist existente.".into());
    }
    let file = std::fs::File::open(file_path)
        .map_err(|_| "Selecione um arquivo .jwlplaylist existente.".to_string())?;
    let mut zip = zip::ZipArchive::new(file)
        .map_err(|_| "A playlist não possui itens reconhecíveis.".to_string())?;
    if zip.len() > MAX_ENTRIES {
        return Err("A playlist possui entradas demais para ser analisada com segurança.".into());
    }
    let mut uncompressed: u64 = 0;
    for index in 0..zip.len() {
        let entry = zip
            .by_index(index)
            .map_err(|_| "A playlist contém um caminho de arquivo inválido.".to_string())?;
        let name = entry
            .name()
            .map_err(|_| "A playlist contém um caminho de arquivo inválido.".to_string())?
            .replace('\\', "/");
        if name.split('/').any(|part| part == "..") || name.starts_with('/') {
            return Err("A playlist contém um caminho de arquivo inválido.".into());
        }
        uncompressed = uncompressed.saturating_add(entry.size());
        if uncompressed > MAX_UNCOMPRESSED {
            return Err("A playlist excede o limite de descompactação de 4 GB.".into());
        }
    }
    let schema_version = zip
        .by_name("manifest.json")
        .ok()
        .and_then(|mut entry| {
            let mut text = String::new();
            entry
                .by_ref()
                .take(1024 * 1024)
                .read_to_string(&mut text)
                .ok()?;
            serde_json::from_str::<Value>(&text).ok()
        })
        .and_then(|manifest| {
            prop(&manifest, &["userDataBackup", "UserDataBackup"])
                .get("schemaVersion")
                .and_then(Value::as_i64)
        })
        .unwrap_or(0);
    let schema_warning = if schema_version != 0 && ![14, 15, 16].contains(&schema_version) {
        format!(
            "Schema {schema_version} não foi validado; os itens foram lidos com o adaptador compatível."
        )
    } else {
        String::new()
    };
    let db_bytes = {
        let mut entry = zip
            .by_name("userData.db")
            .map_err(|_| "Banco de dados da playlist ausente ou muito grande.".to_string())?;
        if entry.size() > MAX_DB_BYTES {
            return Err("Banco de dados da playlist ausente ou muito grande.".into());
        }
        let mut bytes = Vec::with_capacity(entry.size() as usize);
        entry
            .by_ref()
            .take(MAX_DB_BYTES + 1)
            .read_to_end(&mut bytes)
            .map_err(|_| "Banco de dados da playlist ausente ou muito grande.".to_string())?;
        if bytes.len() as u64 > MAX_DB_BYTES {
            return Err("Banco de dados da playlist ausente ou muito grande.".into());
        }
        bytes
    };
    let runtime = root.join("storage/runtime").join(runtime_scope(state));
    std::fs::create_dir_all(&runtime).map_err(|e| e.to_string())?;
    let db_path = runtime.join(format!("playlist-{}.db", guid()));
    std::fs::write(&db_path, &db_bytes).map_err(|e| e.to_string())?;
    let result = parse_database(&mut zip, &db_path, root, state);
    let _ = std::fs::remove_file(&db_path);
    let (token, items, skipped, pending) = result?;
    if items.is_empty() {
        return Err("A playlist não possui itens reconhecíveis.".into());
    }
    let name = if playlist_name.is_empty() {
        file_path
            .file_stem()
            .map(|stem| stem.to_string_lossy().into_owned())
            .unwrap_or_else(|| "playlist".into())
    } else {
        playlist_name.to_string()
    };
    let staging = staging_dir(root, state, &token);
    std::fs::create_dir_all(&staging).map_err(|e| e.to_string())?;
    let manifest = json!({
        "createdAt": crate::clock::now_iso_frac(),
        "playlistName": name, "items": items
    });
    let manifest_path = staging.join(format!("playlist-import-{token}.json"));
    std::fs::write(
        &manifest_path,
        serde_json::to_string_pretty(&manifest).unwrap_or_default(),
    )
    .map_err(|e| e.to_string())?;
    let available = manifest["items"]
        .as_array()
        .map(|items| {
            items
                .iter()
                .filter(|item| item["available"] == json!(true))
                .count()
        })
        .unwrap_or(0);
    let payload = json!({
        "ok": true, "token": token, "items": manifest["items"].clone(),
        "itemCount": available,
        "skipped": skipped, "schemaVersion": schema_version, "schemaWarning": schema_warning
    });
    Ok((payload, pending, manifest_path, name))
}

/// Resolve pending official references (Resolve-JwMedia) and patch the
/// preview payload + staging manifest in place. Failures keep the item
/// unavailable with the PowerShell warning and count as skipped.
async fn resolve_pending_locations(
    state: &Value,
    mut payload: Value,
    pending: Vec<PendingLocation>,
    manifest_path: &Path,
    playlist_name: &str,
) -> Value {
    if pending.is_empty() {
        return payload;
    }
    let lang = if state["settings"]["sourceLanguage"] == "en" {
        "E"
    } else {
        "T"
    };
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(20))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default();
    let mut cache: HashMap<(String, String, i64), Option<crate::refresh::ResolvedMedia>> =
        HashMap::new();
    let mut failures: i64 = 0;
    for reference in &pending {
        let key = (
            reference.pub_code.clone(),
            reference.issue.clone(),
            reference.track,
        );
        if !cache.contains_key(&key) {
            let quality = state["settings"]["videoQuality"].as_str().unwrap_or("720p");
            let resolved = crate::refresh::resolve_media(
                &client,
                &reference.pub_code,
                &reference.issue,
                reference.track,
                lang,
                lang,
                quality,
            )
            .await;
            cache.insert(key.clone(), resolved);
        }
        let Some(resolved) = cache.get(&key).and_then(|value| value.as_ref()) else {
            failures += 1;
            continue;
        };
        if let Some(item) = payload["items"]
            .as_array_mut()
            .and_then(|items| items.get_mut(reference.index))
        {
            item["url"] = json!(resolved.url);
            item["type"] = json!("video");
            if !resolved.poster.is_empty() {
                item["poster"] = json!(resolved.poster);
            }
            item["sourceUrl"] = json!(resolved.api);
            item["canonicalUrl"] = json!(resolved.url);
            item["resolvedAt"] = json!(crate::clock::now_iso_frac());
            item["available"] = json!(true);
            item["warning"] = json!("");
        }
    }
    let items = payload["items"].clone();
    payload["itemCount"] = json!(items
        .as_array()
        .map(|items| items
            .iter()
            .filter(|item| item["available"] == json!(true))
            .count())
        .unwrap_or(0));
    payload["skipped"] = json!(payload["skipped"].as_i64().unwrap_or(0) + failures);
    let manifest = json!({
        "createdAt": crate::clock::now_iso_frac(),
        "playlistName": playlist_name, "items": items
    });
    let _ = std::fs::write(
        manifest_path,
        serde_json::to_string_pretty(&manifest).unwrap_or_default(),
    );
    payload
}

fn parse_database(
    zip: &mut zip::ZipArchive<std::fs::File>,
    db_path: &Path,
    root: &Path,
    state: &Value,
) -> Result<(String, Vec<Value>, i64, Vec<PendingLocation>), String> {
    let conn =
        rusqlite::Connection::open_with_flags(db_path, rusqlite::OpenFlags::SQLITE_OPEN_READ_ONLY)
            .map_err(|_| "A playlist não possui itens reconhecíveis.".to_string())?;
    let tables: Vec<String> = query_table(&conn, "sqlite_master")
        .iter()
        .filter(|row| s(&row["type"]) == "table")
        .map(|row| s(&row["name"]))
        .collect();
    if !tables.iter().any(|table| table == "PlaylistItem") {
        return Err("A playlist não possui itens reconhecíveis.".into());
    }
    let mut rows = query_table(&conn, "PlaylistItem");
    rows.sort_by_key(|row| row["PlaylistItemId"].as_i64().unwrap_or(0));
    let local_media = query_table(&conn, "IndependentMedia");
    let local_map = query_table(&conn, "PlaylistItemIndependentMediaMap");
    let location_map = query_table(&conn, "PlaylistItemLocationMap");
    let locations = query_table(&conn, "Location");
    let mut pending: Vec<PendingLocation> = Vec::new();
    let token = guid();
    let staging = staging_dir(root, state, &token);
    let public = public_dir(root, &token);
    let mut items: Vec<Value> = Vec::new();
    let mut sort_order: i64 = 0;
    let mut skipped: i64 = 0;
    let mut thumbnail_cache: HashMap<String, Option<Asset>> = HashMap::new();
    for row in &rows {
        let playlist_id = s(prop(row, &["PlaylistItemId", "playlistItemId"]));
        let mut title = strip_html(&s(prop(row, &["Label", "label"])));
        if title.is_empty() {
            title = format!("Item da playlist {playlist_id}");
        }
        let thumbnail_path = s(prop(row, &["ThumbnailFilePath", "thumbnailFilePath"]));
        if !thumbnail_path.is_empty() && !thumbnail_cache.contains_key(&thumbnail_path) {
            let asset = local_media
                .iter()
                .find(|media| s(&media["FilePath"]) == thumbnail_path)
                .and_then(|media| copy_asset(zip, media, &staging, &public, &token));
            thumbnail_cache.insert(thumbnail_path.clone(), asset);
        }
        let thumbnail = thumbnail_cache
            .get(&thumbnail_path)
            .and_then(|asset| asset.as_ref());
        let mut created = 0;
        let mut local_added = false;
        for map in local_map
            .iter()
            .filter(|map| s(&map["PlaylistItemId"]) == playlist_id)
        {
            let media_id = s(prop(map, &["IndependentMediaId", "independentMediaId"]));
            let asset = local_media
                .iter()
                .find(|media| s(&media["IndependentMediaId"]) == media_id)
                .and_then(|media| copy_asset(zip, media, &staging, &public, &token));
            if let Some(asset) = asset {
                items.push(review_item(
                    format!("playlist-{playlist_id}-media-{media_id}"),
                    &title,
                    format!("playlist:{playlist_id}:media:{media_id}"),
                    sort_order,
                    Some(&asset),
                    thumbnail,
                    "",
                ));
                sort_order += 1;
                created += 1;
                local_added = true;
            }
        }
        if !local_added {
            for map in location_map
                .iter()
                .filter(|map| s(&map["PlaylistItemId"]) == playlist_id)
            {
                let location_id = s(prop(map, &["LocationId", "locationId"]));
                let location = locations
                    .iter()
                    .find(|row| s(prop(row, &["LocationId", "locationId"])) == location_id);
                let pub_code = location
                    .map(|row| s(prop(row, &["KeySymbol", "keySymbol"])))
                    .unwrap_or_default();
                let track = location
                    .map(|row| {
                        prop(row, &["Track", "track"])
                            .as_i64()
                            .or_else(|| s(prop(row, &["Track", "track"])).parse().ok())
                            .unwrap_or(0)
                    })
                    .unwrap_or(0);
                let issue = location
                    .map(|row| {
                        normalize_issue(&s(prop(row, &["IssueTagNumber", "issueTagNumber"])))
                    })
                    .unwrap_or_default();
                if pub_code.is_empty() || track <= 0 {
                    skipped += 1;
                } else {
                    pending.push(PendingLocation {
                        index: items.len(),
                        pub_code,
                        track,
                        issue,
                    });
                }
                items.push(review_item(
                    format!("playlist-{playlist_id}-location-{location_id}"),
                    &title,
                    format!("playlist:{playlist_id}:location:{location_id}"),
                    sort_order,
                    None,
                    thumbnail,
                    "A referência oficial não possui uma mídia reproduzível no momento.",
                ));
                sort_order += 1;
                created += 1;
            }
        }
        if created == 0 {
            skipped += 1;
            items.push(review_item(
                format!("playlist-{playlist_id}"),
                &title,
                format!("playlist:{playlist_id}"),
                sort_order,
                None,
                thumbnail,
                "Este item não contém uma mídia nem uma referência oficial reconhecida.",
            ));
            sort_order += 1;
        }
    }
    Ok((token, items, skipped, pending))
}

/// FormD + strip combining marks (ConvertTo-ExternalFolderName,
/// Playlist.ps1:42), without a normalization dependency: precomposed Latin
/// letters map to their base letter, combining marks are dropped, so
/// "Reunião" -> "Reuniao" (not "Reuni-o").
fn strip_accents(name: &str) -> String {
    let mut out = String::with_capacity(name.len());
    for ch in name.chars() {
        let base = match ch {
            '\u{0300}'..='\u{036f}' => continue,
            'à'..='å' | 'À'..='Å' | 'ā' | 'ă' | 'ą' | 'Ā' | 'Ă' | 'Ą' => "a",
            'æ' | 'Æ' => "ae",
            'ç' | 'ć' | 'ĉ' | 'ċ' | 'č' | 'Ç' | 'Ć' | 'Ĉ' | 'Ċ' | 'Č' => "c",
            'ď' | 'đ' | 'ð' | 'Ď' | 'Đ' | 'Ð' => "d",
            'è'..='ë' | 'È'..='Ë' | 'ē' | 'ĕ' | 'ė' | 'ę' | 'ě' | 'Ē' | 'Ĕ' | 'Ė' | 'Ę' | 'Ě' => {
                "e"
            }
            'ĝ' | 'ğ' | 'ġ' | 'ģ' | 'Ĝ' | 'Ğ' | 'Ġ' | 'Ģ' => "g",
            'ĥ' | 'ħ' | 'Ĥ' | 'Ħ' => "h",
            'ì'..='ï' | 'Ì'..='Ï' | 'ĩ' | 'ī' | 'ĭ' | 'į' | 'ı' | 'Ĩ' | 'Ī' | 'Ĭ' | 'Į' | 'İ' => {
                "i"
            }
            'ĵ' | 'Ĵ' => "j",
            'ķ' | 'Ķ' => "k",
            'ĺ' | 'ļ' | 'ľ' | 'ŀ' | 'ł' | 'Ĺ' | 'Ļ' | 'Ľ' | 'Ŀ' | 'Ł' => "l",
            'ñ' | 'ń' | 'ņ' | 'ň' | 'Ñ' | 'Ń' | 'Ņ' | 'Ň' => "n",
            'ò'..='ö' | 'ø' | 'Ò'..='Ö' | 'Ø' | 'ō' | 'ŏ' | 'ő' | 'Ō' | 'Ŏ' | 'Ő' => {
                "o"
            }
            'œ' | 'Œ' => "oe",
            'ŕ' | 'ŗ' | 'ř' | 'Ŕ' | 'Ŗ' | 'Ř' => "r",
            'ś' | 'ŝ' | 'ş' | 'š' | 'ș' | 'Ś' | 'Ŝ' | 'Ş' | 'Š' | 'Ș' => "s",
            'ß' => "ss",
            'ţ' | 'ť' | 'ŧ' | 'ț' | 'Ţ' | 'Ť' | 'Ŧ' | 'Ț' => "t",
            'ù'..='ü'
            | 'Ù'..='Ü'
            | 'ũ'
            | 'ū'
            | 'ŭ'
            | 'ů'
            | 'ű'
            | 'ų'
            | 'Ũ'
            | 'Ū'
            | 'Ŭ'
            | 'Ů'
            | 'Ű'
            | 'Ų' => "u",
            'ý' | 'ÿ' | 'ŷ' | 'Ý' | 'Ŷ' | 'Ÿ' => "y",
            'þ' | 'Þ' => "th",
            'ź' | 'ż' | 'ž' | 'Ź' | 'Ż' | 'Ž' => "z",
            _ => {
                out.push(ch);
                continue;
            }
        };
        // Preserve case of the first letter for multi-letter bases.
        if ch.is_uppercase() {
            let mut chars = base.chars();
            if let Some(first) = chars.next() {
                out.extend(first.to_uppercase());
                out.push_str(chars.as_str());
            }
        } else {
            out.push_str(base);
        }
    }
    out
}

fn external_folder_name(name: &str) -> String {
    let mut safe: String = strip_accents(name.trim())
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-') {
                c
            } else {
                '-'
            }
        })
        .collect();
    while safe.contains("--") {
        safe = safe.replace("--", "-");
    }
    let safe = safe
        .trim_matches(['-', '.'])
        .chars()
        .take(80)
        .collect::<String>();
    let safe = safe.trim_matches(['-', '.', ' ']).to_string();
    if safe.is_empty() {
        "playlist".to_string()
    } else {
        safe
    }
}

fn move_file(source: &Path, target: &Path) -> std::io::Result<()> {
    if std::fs::rename(source, target).is_err() {
        std::fs::copy(source, target)?;
        std::fs::remove_file(source)?;
    }
    Ok(())
}

/// Only plain GUID-style basenames may be joined into staging (manifest is
/// untrusted input at commit time).
fn safe_staged_name(name: &str) -> Option<String> {
    let valid = !name.is_empty()
        && name.len() <= 80
        && name
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-'))
        && !name.contains("..");
    valid.then(|| name.to_string())
}

pub async fn import_playlist(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => return error("Corpo da solicitação inválido."),
    };
    let path = PathBuf::from(s(&body["path"]));
    let state = app.store.snapshot().await;
    let root = app.root.clone();
    let state_clone = state.clone();
    match tokio::task::spawn_blocking(move || import_playlist_file(&root, &state_clone, &path, ""))
        .await
    {
        Ok(Ok((payload, pending, manifest_path, name))) => {
            Json(resolve_pending_locations(&state, payload, pending, &manifest_path, &name).await)
                .into_response()
        }
        Ok(Err(message)) => error(&message),
        Err(_) => error("A playlist não possui itens reconhecíveis."),
    }
}

static IMPORT_PERMIT: std::sync::LazyLock<tokio::sync::Semaphore> =
    std::sync::LazyLock::new(|| tokio::sync::Semaphore::new(1));

pub async fn import_playlist_upload(
    State(app): State<Arc<AppState>>,
    request: Request,
) -> Response {
    use axum::body::HttpBody;
    use tokio::io::AsyncWriteExt;
    let filename = request
        .headers()
        .get("x-filename")
        .and_then(|value| value.to_str().ok())
        .unwrap_or("")
        .to_string();
    let filename = percent_decode(&filename);
    if extension_of(&filename) != ".jwlplaylist" {
        return error("Selecione um arquivo .jwlplaylist.");
    }
    let Ok(_permit) = IMPORT_PERMIT.try_acquire() else {
        return error("Outra playlist já está sendo importada. Aguarde terminar.");
    };
    let state = app.store.snapshot().await;
    let root = app.root.clone();
    let runtime = root.join("storage/runtime").join(runtime_scope(&state));
    if tokio::fs::create_dir_all(&runtime).await.is_err() {
        return error("Não foi possível gravar a playlist enviada.");
    }
    let temporary = runtime.join(format!("playlist-upload-{}.jwlplaylist", guid()));
    let part_path = runtime.join(format!(
        "{}.part",
        temporary.file_name().unwrap_or_default().to_string_lossy()
    ));
    let mut output = match tokio::fs::OpenOptions::new()
        .write(true)
        .create_new(true)
        .open(&part_path)
        .await
    {
        Ok(file) => file,
        Err(_) => return error("Não foi possível gravar a playlist enviada."),
    };
    let mut body = request.into_body();
    let mut size: u64 = 0;
    loop {
        let frame = std::future::poll_fn(|cx| std::pin::Pin::new(&mut body).poll_frame(cx)).await;
        let data = match frame {
            None => break,
            Some(Err(_)) => {
                drop(output);
                let _ = tokio::fs::remove_file(&part_path).await;
                return error("Não foi possível gravar a playlist enviada.");
            }
            Some(Ok(frame)) => match frame.into_data() {
                Ok(data) => data,
                Err(_) => continue,
            },
        };
        size += data.len() as u64;
        if size > MAX_UPLOAD_BYTES as u64 {
            drop(output);
            let _ = tokio::fs::remove_file(&part_path).await;
            return error("A playlist deve ter até 512 MB.");
        }
        if output.write_all(&data).await.is_err() {
            drop(output);
            let _ = tokio::fs::remove_file(&part_path).await;
            return error("Não foi possível gravar a playlist enviada.");
        }
    }
    if size == 0 || output.flush().await.is_err() {
        drop(output);
        let _ = tokio::fs::remove_file(&part_path).await;
        return error("A playlist deve ter até 512 MB.");
    }
    drop(output);
    if tokio::fs::rename(&part_path, &temporary).await.is_err() {
        let _ = tokio::fs::remove_file(&part_path).await;
        return error("Não foi possível gravar a playlist enviada.");
    }
    let playlist_name = Path::new(&filename)
        .file_stem()
        .map(|stem| stem.to_string_lossy().into_owned())
        .unwrap_or_default();
    let state_clone = state.clone();
    let result = tokio::task::spawn_blocking(move || {
        let result = import_playlist_file(&root, &state_clone, &temporary, &playlist_name);
        let _ = std::fs::remove_file(&temporary);
        result
    })
    .await;
    match result {
        Ok(Ok((payload, pending, manifest_path, name))) => {
            Json(resolve_pending_locations(&state, payload, pending, &manifest_path, &name).await)
                .into_response()
        }
        Ok(Err(message)) => error(&message),
        Err(_) => error("A playlist não possui itens reconhecíveis."),
    }
}

fn percent_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut index = 0;
    while index < bytes.len() {
        let hex = if bytes[index] == b'%' && index + 2 < bytes.len() {
            u8::from_str_radix(&value[index + 1..index + 3], 16).ok()
        } else {
            None
        };
        if let Some(hex) = hex {
            out.push(hex);
            index += 3;
        } else {
            out.push(bytes[index]);
            index += 1;
        }
    }
    String::from_utf8_lossy(&out).into_owned()
}

pub async fn import_playlist_commit(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(value) => value,
        Err(_) => return error("Corpo da solicitação inválido."),
    };
    let token = s(&body["token"]);
    let item_ids: Vec<String> = body["itemIds"]
        .as_array()
        .map(|ids| ids.iter().map(s).collect())
        .unwrap_or_default();
    let state = app.store.snapshot().await;
    let root = app.root.clone();
    let token_clone = token.clone();
    let state_clone = state.clone();
    let committed =
        tokio::task::spawn_blocking(move || commit(&root, &state_clone, &token_clone, &item_ids))
            .await;
    // Staging is disposable after every commit attempt, like Routes.ps1.
    if valid_token(&token) {
        remove_staging(&app.root, &state, &token);
    }
    let items = match committed {
        Ok(Ok(items)) => items,
        Ok(Err(message)) => return error(&message),
        Err(_) => return error("A revisão da playlist expirou. Importe o arquivo novamente."),
    };
    let state = app
        .store
        .update(|state| {
            let mut media_items = state["mediaItems"].as_array().cloned().unwrap_or_default();
            // Same shape as media save (Media.ps1:664-675): the item belongs
            // to the week/type it was committed in.
            let scope = if state["meeting"].is_null() {
                String::new()
            } else {
                format!(
                    "{:04}-{:02}",
                    state["meeting"]["year"].as_i64().unwrap_or(0),
                    state["meeting"]["week"].as_i64().unwrap_or(0)
                )
            };
            let meeting_type = if state["meeting"].is_null() {
                String::new()
            } else {
                crate::media::meeting_type(state).to_string()
            };
            for item in &items {
                let text = |field: &str| item[field].as_str().unwrap_or("").to_string();
                let number = |field: &str| item[field].as_i64().unwrap_or(0);
                media_items.push(json!({
                    "id": format!("media-{}", guid()),
                    "type": item["type"], "source": "playlist",
                    "title": item["title"], "url": item["url"], "poster": item["poster"],
                    "sourceId": text("sourceId"), "sortOrder": item["sortOrder"],
                    "sourceOrder": number("sourceOrder"),
                    "partId": text("partId"), "materialId": text("materialId"),
                    "documentId": text("documentId"),
                    "paragraph": text("paragraph"), "referenceText": text("referenceText"),
                    "description": text("description"), "groupTitle": text("groupTitle"),
                    "collectionTitle": text("collectionTitle"),
                    "meetingType": if text("meetingType").is_empty() { meeting_type.clone() } else { text("meetingType") },
                    "sectionTitle": text("sectionTitle"),
                    "partNumber": number("partNumber"), "partTitle": text("partTitle"),
                    "publicationTitle": text("publicationTitle"), "bookTitle": text("bookTitle"),
                    "materialTitle": text("materialTitle"), "materialKind": text("materialKind"),
                    "materialIndex": number("materialIndex"),
                    "groupId": text("groupId"), "groupOrder": number("groupOrder"),
                    "caption": text("caption"), "paragraphId": text("paragraphId"),
                    "sourcePosition": number("sourcePosition"),
                    "displayOrder": number("displayOrder"), "occurrence": number("occurrence"),
                    "role": text("role"),
                    "available": true, "warning": item["warning"],
                    "sourceUrl": text("sourceUrl"), "canonicalUrl": text("canonicalUrl"),
                    "resolvedAt": text("resolvedAt"), "resolverVersion": text("resolverVersion"),
                    "scope": scope,
                    // Playlist items belong to the importing congregation
                    // only (official media stays shared between profiles).
                    "profileId": state["activeProfileId"].as_str().unwrap_or("")
                }));
            }
            state["mediaItems"] = Value::Array(media_items);
        })
        .await;
    Json(json!({"ok": true, "state": state, "warnings": [], "diagnostic": null})).into_response()
}

fn commit(
    root: &Path,
    state: &Value,
    token: &str,
    item_ids: &[String],
) -> Result<Vec<Value>, String> {
    if !valid_token(token) {
        return Err("A revisão da playlist expirou. Importe o arquivo novamente.".into());
    }
    let staging = find_staging(root, state, token);
    let manifest_text = std::fs::read_to_string(
        staging.join(format!("playlist-import-{token}.json")),
    )
    .map_err(|_| "A revisão da playlist expirou. Importe o arquivo novamente.".to_string())?;
    let manifest: Value = serde_json::from_str(&manifest_text)
        .map_err(|_| "A revisão da playlist expirou. Importe o arquivo novamente.".to_string())?;
    let selected: Vec<Value> = manifest["items"]
        .as_array()
        .map(|items| {
            items
                .iter()
                .filter(|item| {
                    item_ids.contains(&s(&item["id"])) && item["available"] == json!(true)
                })
                .cloned()
                .collect()
        })
        .unwrap_or_default();
    if selected.is_empty() {
        return Err("Selecione pelo menos uma mídia disponível.".into());
    }
    let scope = runtime_scope(state);
    let folder_name = external_folder_name(&s(&manifest["playlistName"]));
    let target_scope = format!("{scope}/{folder_name}");
    let target_folder = root.join("cache/external").join(&target_scope);
    std::fs::create_dir_all(&target_folder).map_err(|e| e.to_string())?;
    let mut result = Vec::new();
    for mut item in selected {
        let staged_file = s(&item["stagedFile"]);
        if !staged_file.is_empty() {
            let Some(staged_file) = safe_staged_name(&staged_file) else {
                continue;
            };
            let source = staging.join(&staged_file);
            if !source.is_file() {
                return Err(
                    "Uma mídia selecionada não está mais disponível na revisão. Importe a playlist novamente."
                        .into(),
                );
            }
            let staged_url = s(&item["url"]);
            let target_name = format!("playlist-{}{}", guid(), extension_of(&staged_file));
            move_file(&source, &target_folder.join(&target_name)).map_err(|e| e.to_string())?;
            item["url"] = json!(format!("/cache/external/{target_scope}/{target_name}"));
            item["canonicalUrl"] = item["url"].clone();
            item["stagedFile"] = json!("");
            if s(&item["type"]) == "image" || s(&item["poster"]) == staged_url {
                item["poster"] = item["url"].clone();
            }
        }
        let poster_file = s(&item["posterStagedFile"]);
        if !poster_file.is_empty() {
            let Some(poster_file) = safe_staged_name(&poster_file) else {
                continue;
            };
            let source = staging.join(&poster_file);
            if source.is_file() {
                let poster_name =
                    format!("playlist-thumb-{}{}", guid(), extension_of(&poster_file));
                move_file(&source, &target_folder.join(&poster_name)).map_err(|e| e.to_string())?;
                item["poster"] = json!(format!("/cache/external/{target_scope}/{poster_name}"));
            }
            item["posterStagedFile"] = json!("");
        }
        if !matches!(s(&item["type"]).as_str(), "image" | "video") || s(&item["url"]).is_empty() {
            return Err("Uma mídia selecionada não passou na validação antes do commit.".into());
        }
        result.push(item);
    }
    Ok(result)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fixture(name: &str) -> Option<PathBuf> {
        let path = std::env::var("PLAYLIST_FIXTURE_DIR")
            .map(PathBuf::from)
            .unwrap_or_else(|_| PathBuf::from("/home/hatch/workspace/user/files"))
            .join(name);
        path.is_file().then_some(path)
    }

    fn temp_root() -> PathBuf {
        let root = std::env::temp_dir().join(format!("meetingpanel-playlist-{}", guid()));
        std::fs::create_dir_all(&root).unwrap();
        root
    }

    #[test]
    fn discurso_teste_preview_and_commit() {
        let Some(path) = fixture("discurso_teste.jwlplaylist") else {
            return;
        };
        let root = temp_root();
        let state = json!({"settings": {"sourceLanguage": "pt", "meetingMode": "midweek"}});
        let (payload, pending, _, _) = import_playlist_file(&root, &state, &path, "").unwrap();
        assert_eq!(pending.len(), 1);
        assert_eq!(pending[0].index, 0);
        assert_eq!(pending[0].pub_code, "sjjm");
        assert!(pending[0].track > 0);
        assert_eq!(payload["schemaVersion"], json!(16));
        let items = payload["items"].as_array().unwrap();
        assert_eq!(items.len(), 4);
        // Item 1 is an official sjjm reference: pending resolution above,
        // but its GUID thumbnail must be extracted as poster.
        assert_eq!(items[0]["available"], json!(false));
        assert!(s(&items[0]["poster"]).ends_with(".jpg"));
        // Label HTML stripped.
        assert_eq!(items[2]["title"], json!("João 9:1-7"));
        assert!(items[1..]
            .iter()
            .all(|item| item["available"] == json!(true)));
        assert!(items[1..]
            .iter()
            .all(|item| s(&item["poster"]).ends_with(".jpg")));
        let token = s(&payload["token"]);
        let ids: Vec<String> = items[1..].iter().map(|item| s(&item["id"])).collect();
        let committed = commit(&root, &state, &token, &ids).unwrap();
        assert_eq!(committed.len(), 3);
        for item in &committed {
            assert!(s(&item["url"]).starts_with("/cache/external/unassigned/discurso_teste/"));
            assert!(s(&item["poster"]).contains("playlist-thumb-"));
            let file = root.join(s(&item["url"]).trim_start_matches('/'));
            assert!(file.is_file(), "missing {}", file.display());
        }
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn issue_normalization() {
        assert_eq!(normalize_issue("20261000"), "202610");
        assert_eq!(normalize_issue("202610"), "202610");
        assert_eq!(normalize_issue("0"), "");
        assert_eq!(normalize_issue(""), "");
    }

    #[test]
    fn folder_name_strips_accents() {
        assert_eq!(external_folder_name("Reunião"), "Reuniao");
        assert_eq!(
            external_folder_name("Reunia\u{0303}o do Meio"),
            "Reuniao-do-Meio"
        );
        assert_eq!(
            external_folder_name("Cânticos & Vídeos!"),
            "Canticos-Videos"
        );
        assert_eq!(external_folder_name(""), "playlist");
    }

    #[test]
    fn staging_layout_and_mirror() {
        let root = temp_root();
        let state = json!({"meeting": {"year": 2026, "week": 51},
                           "settings": {"sourceLanguage": "pt", "meetingMode": "midweek"}});
        let token = guid();
        let staging = staging_dir(&root, &state, &token);
        assert!(staging.ends_with(format!(
            "storage/runtime/week-2026-51/pt/midweek/playlist-staging/{token}"
        )));
        std::fs::create_dir_all(&staging).unwrap();
        std::fs::write(staging.join(format!("playlist-import-{token}.json")), "{}").unwrap();
        std::fs::write(staging.join("a.jpg"), b"x").unwrap();
        mirror_file(
            &staging.join("a.jpg"),
            &public_dir(&root, &token).join("a.jpg"),
        )
        .unwrap();
        assert!(root
            .join(format!("cache/external/staged/{token}/a.jpg"))
            .is_file());
        // Scope change between import and commit still finds the manifest.
        let other = json!({"meeting": {"year": 2027, "week": 1},
                           "settings": {"sourceLanguage": "pt", "meetingMode": "weekend"}});
        assert_eq!(find_staging(&root, &other, &token), staging);
        remove_staging(&root, &other, &token);
        assert!(!staging.exists() && !public_dir(&root, &token).exists());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn single_photo_playlist() {
        let Some(path) = fixture("363.jwlplaylist") else {
            return;
        };
        let root = temp_root();
        let state = json!({"settings": {"sourceLanguage": "pt"}});
        let (payload, pending, _, _) = import_playlist_file(&root, &state, &path, "").unwrap();
        assert!(pending.is_empty());
        let items = payload["items"].as_array().unwrap();
        assert_eq!(items.len(), 1);
        assert_eq!(items[0]["type"], json!("image"));
        assert_eq!(items[0]["available"], json!(true));
        assert!(s(&items[0]["poster"]).ends_with(".jpg"));
        let _ = std::fs::remove_dir_all(&root);
    }
}
