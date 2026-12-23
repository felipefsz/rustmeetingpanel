//! Phase 3 media routes: POST /api/media and /api/weekend-opening-song.
//! Semantics mirror Update-MediaLibrary/Reconcile-MediaLibrary (Media.ps1)
//! and Set-WeekendOpeningSong (Meetings.ps1).
//!
//! Remote https images/posters download into
//! cache/external/week-.../<lang>/<type>/manual/<guid>.<ext>
//! (Save-RemoteImageToExternalCache) and restoreOfficial re-downloads
//! official-<sourceId>.<ext> into cache/weeks/... (Save-OfficialImageToCache),
//! both with public-https-host (SSRF guard: no private/loopback/link-local
//! destination, redirects included, DNS pinned after validation), size
//! (16 MiB) and signature validation. User URL imports also respect the
//! cache quota (`settings.cacheMaxGb`).
//!
//! Left out (noted for integration):
//! - Full rebuild of meeting.mediaLibrary from the meeting
//!   (Update-OfficialMediaLibrary) happens in refresh; reconcile only
//!   refreshes available/warning, and the weekend opening-song choice
//!   syncs its occurrence-0 item into the library immediately.
//! - Weekend opening song resolves via the official catalog cache +
//!   GETPUBMEDIALINKS (sjjm), like Set-WeekendOpeningSong.
//! - Save-MeetingCache after weekend song change.
//!
//! Disk access uses MEETINGPANEL_ROOT (AppState has no root yet).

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
    net::{IpAddr, SocketAddr},
    path::{Path, PathBuf},
    sync::Arc,
};
use tokio::io::AsyncWriteExt;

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
    value.as_str().unwrap_or("").to_string()
}

fn i(value: &Value) -> i64 {
    value
        .as_i64()
        .or_else(|| value.as_f64().map(|v| v as i64))
        .unwrap_or(0)
}

/// Local path for a /cache/... URL, rejecting traversal outside cache/.
fn local_cache_path(root: &Path, url: &str) -> Option<PathBuf> {
    let rest = url.strip_prefix("/cache/")?;
    if rest.is_empty()
        || !rest
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '/' | '-'))
        || rest
            .split('/')
            .any(|part| part.is_empty() || part == "." || part == "..")
    {
        return None;
    }
    // Build segment by segment so no component can reset the path.
    let mut path = root.join("cache");
    for part in rest.split('/') {
        path.push(part);
    }
    Some(path)
}

fn test_media_url(root: &Path, url: &str) -> bool {
    if url.starts_with("/cache/") {
        return local_cache_path(root, url)
            .map(|p| p.is_file())
            .unwrap_or(false);
    }
    url.starts_with("https://")
        && url.len() > "https://".len()
        && !url.contains(char::is_whitespace)
}

fn item_available(root: &Path, item: &Value) -> bool {
    test_media_url(root, &s(&item["url"]))
}

fn remove_item_file(root: &Path, item: &Value) {
    if s(&item["source"]) == "official" {
        return;
    }
    if let Some(path) = local_cache_path(root, &s(&item["url"])) {
        if path.components().any(|c| c.as_os_str() == "external") {
            let _ = std::fs::remove_file(path);
        }
    }
}

pub(crate) fn meeting_type(state: &Value) -> &'static str {
    let program = state["meeting"]["program"].as_array();
    let midweek = program
        .map(|parts| {
            parts.iter().any(|p| {
                matches!(
                    s(&p["sectionKey"]).as_str(),
                    "treasures" | "ministry" | "life"
                )
            })
        })
        .unwrap_or(false);
    if midweek {
        "midweek"
    } else if s(&state["meeting"]["type"]) == "weekend" {
        "weekend"
    } else {
        "midweek"
    }
}

/// Remote image/poster cap: generous for a photo/poster, far below the
/// old 128 MiB an operate device could pull repeatedly by URL.
pub(crate) const MAX_IMAGE_BYTES: u64 = 16 * 1024 * 1024; // 16 MiB

/// Image extension from signature (Get-FileSignatureExtension), SVG only
/// without <script>. None = not a valid image.
pub(crate) fn image_signature_ext(head: &[u8]) -> Option<&'static str> {
    if head.starts_with(&[0xFF, 0xD8, 0xFF]) {
        Some(".jpg")
    } else if head.starts_with(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]) {
        Some(".png")
    } else if head.starts_with(b"GIF8") {
        Some(".gif")
    } else if head.len() >= 12 && &head[0..4] == b"RIFF" && &head[8..12] == b"WEBP" {
        Some(".webp")
    } else {
        let text = String::from_utf8_lossy(head);
        let text = text.trim_start_matches(['\u{feff}', '\0', ' ', '\t', '\r', '\n']);
        let lower = text.to_lowercase();
        let svg =
            lower.starts_with("<svg") || (lower.starts_with("<?xml") && lower.contains("<svg"));
        (svg && !lower.contains("<script")).then_some(".svg")
    }
}

/// A destination the panel may fetch an image from: a public unicast IP.
/// Private, loopback, link-local, CGNAT, documentation, benchmarking,
/// multicast, broadcast and reserved ranges are all refused — an operate
/// device (or a redirect) must never turn the PC into a LAN scanner.
pub(crate) fn public_ip(ip: IpAddr) -> bool {
    match ip {
        IpAddr::V4(v4) => {
            let o = v4.octets();
            !(v4.is_private()
                || v4.is_loopback()
                || v4.is_link_local()
                || v4.is_multicast()
                || v4.is_broadcast()
                || v4.is_documentation()
                || v4.is_unspecified()
                || o[0] == 0 // "this host on this network" 0.0.0.0/8
                || (o[0] == 100 && (64..128).contains(&o[1])) // CGNAT 100.64/10
                || (o[0] == 192 && o[1] == 0 && o[2] == 0) // 192.0.0.0/24
                || (o[0] == 198 && (18..20).contains(&o[1])) // benchmarking 198.18/15
                || o[0] >= 240) // reserved 240/4 (incl. 255.255.255.255)
        }
        IpAddr::V6(v6) => {
            if let Some(mapped) = v6.to_ipv4_mapped() {
                return public_ip(IpAddr::V4(mapped));
            }
            let seg = v6.segments();
            !(v6.is_loopback()
                || v6.is_unicast_link_local()
                || v6.is_unique_local()
                || v6.is_multicast()
                || v6.is_unspecified()
                || (seg[0] == 0x2001 && seg[1] == 0x0db8) // documentation
                || (seg[0] & 0xffc0) == 0xfe80 // link-local fe80::/10
                || seg[0] == 0x0100) // discard-only 100::/64 (first segment)
        }
    }
}

fn host_ip(host: &str) -> Option<IpAddr> {
    host.trim_start_matches('[')
        .trim_end_matches(']')
        .parse()
        .ok()
}

/// Intranet-style names never resolve to a public image host.
fn blocked_host_name(host: &str) -> bool {
    // A trailing dot would also defeat the DNS pin (map key mismatch).
    if host.ends_with('.') {
        return true;
    }
    let host = host.to_lowercase();
    host == "localhost"
        || !host.contains('.') // single-label intranet name
        || [".localhost", ".local", ".internal", ".home.arpa", ".lan"]
            .iter()
            .any(|suffix| host.ends_with(suffix))
}

/// Absolute https URL (no embedded credentials, port 443 only) whose host
/// is a public IP literal or a public-looking domain. Domain destinations
/// are additionally DNS-validated and pinned in `download_image`.
pub(crate) fn https_url_ok(url: &str) -> bool {
    reqwest::Url::parse(url)
        .map(|u| {
            if u.scheme() != "https"
                || !u.username().is_empty()
                || u.password().is_some()
                || u.port().is_some_and(|port| port != 443)
            {
                return false;
            }
            match u.host_str() {
                Some(host) if !host.is_empty() => match host_ip(host) {
                    Some(ip) => public_ip(ip),
                    None => !blocked_host_name(host),
                },
                _ => false,
            }
        })
        .unwrap_or(false)
}

/// Resolve a domain host and require EVERY answer to be public (a mixed
/// answer is DNS rebinding); the caller pins these addresses so the
/// connection cannot be rebound between validation and connect.
/// `Ok(None)` = IP-literal host, already validated by `https_url_ok`.
async fn resolve_public_host(
    url: &reqwest::Url,
) -> Result<Option<(String, Vec<SocketAddr>)>, String> {
    let host = url.host_str().unwrap_or_default();
    if host_ip(host).is_some() {
        return Ok(None);
    }
    let addrs: Vec<SocketAddr> = tokio::net::lookup_host((host, 443))
        .await
        .map_err(|_| "Não foi possível baixar uma imagem válida da URL informada.".to_string())?
        .collect();
    if addrs.is_empty() {
        return Err("Não foi possível baixar uma imagem válida da URL informada.".into());
    }
    if addrs.iter().any(|addr| !public_ip(addr.ip())) {
        return Err("O domínio da imagem não é permitido.".into());
    }
    Ok(Some((host.to_string(), addrs)))
}

/// One redirect hop: relative locations resolve against the current URL,
/// and the target must pass the same public-https validation (no
/// downgrade to http, no hop into the LAN).
fn redirect_target(current: &reqwest::Url, location: &str) -> Result<reqwest::Url, String> {
    let next = current
        .join(location)
        .map_err(|_| "O domínio da imagem não é permitido.".to_string())?;
    if !https_url_ok(next.as_str()) {
        return Err("O domínio da imagem não é permitido.".into());
    }
    Ok(next)
}

pub(crate) fn source_language(state: &Value) -> String {
    let language: String = s(&state["settings"]["sourceLanguage"])
        .to_lowercase()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .collect();
    if language.is_empty() {
        "pt".to_string()
    } else {
        language
    }
}

/// Effective type for cache folders (Get-EffectiveMeetingType, as upload.rs).
pub(crate) fn effective_kind(state: &Value) -> &'static str {
    match s(&state["settings"]["meetingMode"]).as_str() {
        "weekend" => "weekend",
        "midweek" => "midweek",
        _ => {
            if crate::clock::is_weekend_now() {
                "weekend"
            } else {
                "midweek"
            }
        }
    }
}

/// Resolve-ImageTargetLocation: cache/external/week-<y>-<w>/<lang>/<type>/manual
/// (scope without the cache/external prefix), else cache/external/manual.
pub(crate) fn manual_location(root: &Path, state: &Value) -> (PathBuf, String) {
    let year = i(&state["meeting"]["year"]);
    let week = i(&state["meeting"]["week"]);
    if year > 0 && week > 0 {
        let scope = format!(
            "week-{year}-{week:02}/{}/{}/manual",
            source_language(state),
            effective_kind(state)
        );
        (root.join("cache/external").join(&scope), scope)
    } else {
        (root.join("cache/external/manual"), "manual".to_string())
    }
}

/// Stream an https image into `dir`, validating every hop's public https
/// host (DNS resolved, checked and pinned per hop; redirects are followed
/// manually so an internal redirect target is refused before connecting),
/// size cap and signature; publish by rename. `fixed_name` keeps that exact name
/// (official-<sourceId>.<ext>); otherwise `<prefix><guid><signature ext>`.
/// A valid existing fixed-name file is reused (Save-RemoteAsset).
pub(crate) async fn download_image(
    url: &str,
    dir: &Path,
    prefix: &str,
    fixed_name: Option<&str>,
    timeout_secs: u64,
) -> Result<String, String> {
    if !https_url_ok(url) {
        return Err("A URL da imagem deve usar HTTPS.".into());
    }
    tokio::fs::create_dir_all(dir)
        .await
        .map_err(|e| e.to_string())?;
    if let Some(name) = fixed_name {
        let target = dir.join(name);
        if let Ok(meta) = tokio::fs::metadata(&target).await {
            if meta.is_file() && meta.len() > 0 && meta.len() <= MAX_IMAGE_BYTES {
                if let Ok(head) = tokio::fs::read(&target).await {
                    if image_signature_ext(&head[..head.len().min(512)]).is_some() {
                        return Ok(name.to_string());
                    }
                }
            }
        }
    }
    let mut current =
        reqwest::Url::parse(url).map_err(|_| "A URL da imagem deve usar HTTPS.".to_string())?;
    let mut response = None;
    for hop in 0..=5 {
        let mut builder = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(timeout_secs))
            .redirect(reqwest::redirect::Policy::none())
            .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")));
        if let Some((host, addrs)) = resolve_public_host(&current).await? {
            builder = builder.resolve_to_addrs(&host, &addrs);
        }
        let client = builder.build().map_err(|e| e.to_string())?;
        let resp = client
            .get(current.clone())
            .header(reqwest::header::ACCEPT, "image/*")
            .send()
            .await
            .map_err(|_| {
                "Não foi possível baixar uma imagem válida da URL informada.".to_string()
            })?;
        if resp.status().is_redirection() {
            if hop == 5 {
                return Err("Não foi possível baixar uma imagem válida da URL informada.".into());
            }
            let location = resp
                .headers()
                .get(reqwest::header::LOCATION)
                .and_then(|value| value.to_str().ok())
                .ok_or_else(|| {
                    "Não foi possível baixar uma imagem válida da URL informada.".to_string()
                })?;
            current = redirect_target(&current, location)?;
            continue;
        }
        if !resp.status().is_success() {
            return Err("Não foi possível baixar uma imagem válida da URL informada.".into());
        }
        response = Some(resp);
        break;
    }
    let mut response = response
        .ok_or_else(|| "Não foi possível baixar uma imagem válida da URL informada.".to_string())?;
    if response
        .content_length()
        .map(|len| len > MAX_IMAGE_BYTES)
        .unwrap_or(false)
    {
        return Err("A imagem excede o limite de tamanho.".into());
    }
    let temporary = dir.join(format!(".download-{}", guid()));
    let result = async {
        let mut file = tokio::fs::File::create(&temporary)
            .await
            .map_err(|e| e.to_string())?;
        let (mut written, mut head) = (0u64, Vec::new());
        while let Some(chunk) = response.chunk().await.map_err(|e| e.to_string())? {
            written += chunk.len() as u64;
            if written > MAX_IMAGE_BYTES {
                return Err("A imagem excede o limite de tamanho.".to_string());
            }
            if head.len() < 512 {
                head.extend_from_slice(&chunk[..chunk.len().min(512 - head.len())]);
            }
            file.write_all(&chunk).await.map_err(|e| e.to_string())?;
        }
        file.flush().await.map_err(|e| e.to_string())?;
        drop(file);
        let extension = image_signature_ext(&head)
            .ok_or_else(|| "A assinatura do arquivo não corresponde a uma imagem.".to_string())?;
        let name = match fixed_name {
            Some(name) => name.to_string(),
            None => format!("{prefix}{}{extension}", guid()),
        };
        tokio::fs::rename(&temporary, dir.join(&name))
            .await
            .map_err(|e| e.to_string())?;
        Ok(name)
    }
    .await;
    if result.is_err() {
        let _ = tokio::fs::remove_file(&temporary).await;
    }
    result
}

/// Save-RemoteImageToExternalCache / Save-ExternalImageFromUrl: https image
/// into the manual folder; returns its /cache/external/... URL. A /cache/
/// URL passes through unchanged.
/// Bytes under `dir`, stopping as soon as the count passes `cap`
/// (symlinks are not followed).
fn dir_bytes_capped(dir: &Path, cap: u64) -> u64 {
    let mut total = 0u64;
    let mut stack = vec![dir.to_path_buf()];
    while let Some(path) = stack.pop() {
        let Ok(entries) = std::fs::read_dir(&path) else {
            continue;
        };
        for entry in entries.flatten() {
            let Ok(kind) = entry.file_type() else {
                continue;
            };
            if kind.is_dir() {
                stack.push(entry.path());
            } else if kind.is_file() {
                total += entry.metadata().map(|m| m.len()).unwrap_or(0);
                if total > cap {
                    return total;
                }
            }
        }
    }
    total
}

/// A URL import must fit the cache quota (`settings.cacheMaxGb`, the same
/// budget the prune enforces) with room for one max-size image.
pub(crate) fn remote_import_quota_ok(root: &Path, state: &Value) -> bool {
    let quota = state["settings"]["cacheMaxGb"]
        .as_i64()
        .unwrap_or(8)
        .clamp(2, 64) as u64
        * 1024
        * 1024
        * 1024;
    dir_bytes_capped(&root.join("cache"), quota) + MAX_IMAGE_BYTES <= quota
}

/// URL imports run one at a time so the quota check above cannot be
/// raced by parallel operate/PC saves.
static REMOTE_IMPORT_LOCK: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());

pub(crate) async fn save_remote_image(
    root: &Path,
    state: &Value,
    url: &str,
    prefix: &str,
    timeout_secs: u64,
) -> Result<String, String> {
    if url.starts_with("/cache/") {
        return Ok(url.to_string());
    }
    let _guard = REMOTE_IMPORT_LOCK.lock().await;
    if !remote_import_quota_ok(root, state) {
        return Err(
            "A imagem excede o limite de tamanho do cache. Libere espaço e tente novamente.".into(),
        );
    }
    let (folder, scope) = manual_location(root, state);
    let name = download_image(url, &folder, prefix, None, timeout_secs).await?;
    Ok(format!("/cache/external/{scope}/{name}"))
}

fn base64_decode(data: &str) -> Option<Vec<u8>> {
    fn value(byte: u8) -> Option<u32> {
        match byte {
            b'A'..=b'Z' => Some((byte - b'A') as u32),
            b'a'..=b'z' => Some((byte - b'a' + 26) as u32),
            b'0'..=b'9' => Some((byte - b'0' + 52) as u32),
            b'+' => Some(62),
            b'/' => Some(63),
            _ => None,
        }
    }
    let bytes = data.as_bytes();
    if bytes.is_empty() || !bytes.len().is_multiple_of(4) {
        return None;
    }
    let padding = bytes.iter().rev().take_while(|b| **b == b'=').count();
    if padding > 2 {
        return None;
    }
    let mut out = Vec::with_capacity(bytes.len() / 4 * 3);
    for chunk in bytes.chunks(4) {
        let mut acc = 0u32;
        for (index, byte) in chunk.iter().enumerate() {
            acc <<= 6;
            if *byte != b'=' {
                acc |= value(*byte)?;
            } else if index < 4 - padding {
                return None;
            }
        }
        out.extend_from_slice(&acc.to_be_bytes()[1..]);
    }
    out.truncate(out.len() - padding);
    Some(out)
}

/// Save-LocalImage (Cache.ps1:451): data:image/(jpeg|png|webp);base64 part
/// image -> custom-part-<guid>.<ext> in the manual folder. Signature must
/// match the declared type; 12M chars / 8 MiB caps as in PowerShell.
pub(crate) fn save_local_image(
    root: &Path,
    state: &Value,
    data_url: &str,
) -> Result<String, String> {
    if data_url.len() > 12_000_000 {
        return Err("A imagem selecionada é muito grande.".into());
    }
    let lower = data_url.to_lowercase();
    let (kind, extension, expected) = if lower.starts_with("data:image/jpeg;base64,") {
        ("jpeg", "jpg", ".jpg")
    } else if lower.starts_with("data:image/png;base64,") {
        ("png", "png", ".png")
    } else if lower.starts_with("data:image/webp;base64,") {
        ("webp", "webp", ".webp")
    } else {
        return Err("A imagem deve ser JPG, PNG ou WebP.".into());
    };
    let data = &data_url["data:image/".len() + kind.len() + ";base64,".len()..];
    let bytes = base64_decode(data)
        .ok_or_else(|| "Não foi possível interpretar a imagem selecionada.".to_string())?;
    if bytes.len() > 8_388_608 {
        return Err("A imagem selecionada deve ter no máximo 8 MB.".into());
    }
    // Same cache quota as URL imports (bloco 11 critic): a paired
    // operate phone repeating program image saves must not fill the
    // disk outside cacheMaxGb.
    if !remote_import_quota_ok(root, state) {
        return Err(
            "A imagem excede o limite de tamanho do cache. Libere espaço e tente novamente.".into(),
        );
    }
    if image_signature_ext(&bytes[..bytes.len().min(512)]) != Some(expected) {
        return Err("A assinatura do arquivo não corresponde a uma imagem.".into());
    }
    let (folder, scope) = manual_location(root, state);
    std::fs::create_dir_all(&folder).map_err(|e| e.to_string())?;
    let name = format!("custom-part-{}.{extension}", guid());
    std::fs::write(folder.join(&name), &bytes).map_err(|e| e.to_string())?;
    Ok(format!("/cache/external/{scope}/{name}"))
}

/// official-<safe sourceId>.<ext from URL> (Save-OfficialImageToCache).
pub(crate) fn official_image_name(url: &str, source_id: &str) -> String {
    let extension = reqwest::Url::parse(url)
        .ok()
        .and_then(|u| {
            Path::new(u.path())
                .extension()
                .map(|ext| format!(".{}", ext.to_string_lossy().to_lowercase()))
        })
        .filter(|ext| {
            matches!(
                ext.as_str(),
                ".jpg" | ".jpeg" | ".png" | ".webp" | ".gif" | ".svg"
            )
        })
        .unwrap_or_else(|| ".jpg".to_string());
    let mut safe = String::new();
    for ch in source_id.to_lowercase().chars() {
        if ch.is_ascii_alphanumeric() || matches!(ch, '.' | '_' | '-') {
            safe.push(ch);
        } else if !safe.ends_with('-') {
            safe.push('-');
        }
    }
    if safe.is_empty() {
        safe = guid();
    }
    format!(
        "official-{}{extension}",
        safe.chars().take(100).collect::<String>()
    )
}

/// Reconcile custom items (and official availability unless external_only).
/// Returns (changed, removed_ids).
fn reconcile(root: &Path, state: &mut Value, external_only: bool) -> (bool, Vec<String>) {
    let mut changed = false;
    let mut removed = Vec::new();
    let items = state["mediaItems"].as_array().cloned().unwrap_or_default();
    let mut kept = Vec::new();
    for mut item in items {
        if item.is_null() {
            continue;
        }
        if !item_available(root, &item) {
            removed.push(s(&item["id"]));
            changed = true;
            continue;
        }
        let poster = s(&item["poster"]);
        if poster.starts_with("/cache/")
            && !local_cache_path(root, &poster)
                .map(|p| p.is_file())
                .unwrap_or(false)
        {
            item["poster"] = json!("");
            changed = true;
        }
        kept.push(item);
    }
    if changed {
        state["mediaItems"] = Value::Array(kept);
    }
    if !external_only && !state["meeting"].is_null() {
        if let Some(library) = state["meeting"]["mediaLibrary"].as_array().cloned() {
            let updated: Vec<Value> = library
                .into_iter()
                .map(|mut item| {
                    let available = item_available(root, &item);
                    if item["available"] != json!(available) {
                        changed = true;
                    }
                    item["available"] = json!(available);
                    item["warning"] = json!(if available {
                        ""
                    } else {
                        "Arquivo oficial ausente no cache. Atualize a reunião para baixá-lo novamente."
                    });
                    item
                })
                .collect();
            state["meeting"]["mediaLibrary"] = Value::Array(updated);
        }
    }
    (changed, removed)
}

/// Automatic removal (file vanished from disk) is never silent: record
/// it in the notification history the panel shows.
fn notify_missing_removed(state: &mut Value, count: usize) {
    if count == 0 {
        return;
    }
    crate::weekcache::push_notification(
        state,
        json!({
            "id": format!("media-missing-{}", crate::clock::now_iso_secs()),
            "message": format!("{count} mídia(s) removida(s) da lista porque o arquivo não existe mais no computador."),
            "tone": "info", "code": "mediaMissingRemoved",
            "params": {"count": count},
            "timestamp": crate::clock::now_iso_secs(),
        }),
    );
}

/// Save may only create, or edit an item owned by the active congregation
/// (a legacy item without owner is adopted, like delete). Editing by id
/// must never overwrite another congregation's item.
fn save_target_allowed(items: &[Value], id: &str, active_profile: &str) -> bool {
    if id.is_empty() {
        return true;
    }
    match items.iter().find(|item| s(&item["id"]) == id) {
        None => true,
        Some(item) => {
            let owner = s(&item["profileId"]);
            owner.is_empty() || owner == active_profile
        }
    }
}

pub async fn media(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let mut body: Value = match serde_json::from_slice(&raw) {
        Ok(v) => v,
        Err(_) => return error("Corpo da solicitação inválido."),
    };
    let action = s(&body["action"]);
    let snapshot = app.store.snapshot().await;
    let root = app.root.clone();
    // Resolved local URL for restoreOfficial (official-<sourceId>.<ext>).
    let mut restored_url = String::new();

    if action == "save" {
        // Another congregation's item is refused before downloading
        // anything for it (same profile guard as delete).
        let items = snapshot["mediaItems"]
            .as_array()
            .cloned()
            .unwrap_or_default();
        if !save_target_allowed(&items, &s(&body["id"]), &s(&snapshot["activeProfileId"])) {
            return error("A mídia selecionada pertence a outra congregação.");
        }
        // Media.ps1:656-657: https image/poster download into the manual
        // folder first, then the resulting /cache URL is validated.
        let mut url = s(&body["url"]);
        let mut poster = s(&body["poster"]);
        // Link JW Library/finder (lank=, bloco 19): resolve já no
        // save e preenche pôster/título/duração vazios — antes o
        // item salvo ficava sem miniatura até tocar (e mesmo assim
        // só na sessão). A URL salva continua o finder (o play
        // resolve de novo, com cache); falha de rede não bloqueia
        // o save.
        // Só resolve se algo está vazio (pôster/título/duração):
        // item completo não paga a ida à rede a cada save/edição.
        let needs_resolve = poster.is_empty()
            || s(&body["title"]).trim().is_empty()
            || body["duration"].as_f64().unwrap_or(0.0) <= 0.0;
        let mut poster_from_resolve = false;
        if needs_resolve && crate::refresh::parse_lank(&url).is_some() {
            let client = reqwest::Client::builder()
                .timeout(std::time::Duration::from_secs(20))
                .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
                .build()
                .unwrap_or_default();
            let lang = if snapshot["settings"]["sourceLanguage"] == "en" {
                "E"
            } else {
                "T"
            };
            let quality = snapshot["settings"]["videoQuality"]
                .as_str()
                .unwrap_or("720p")
                .to_string();
            if let Some(resolved) =
                crate::refresh::resolve_lank(&client, &url, lang, &quality).await
            {
                if poster.is_empty() && resolved.poster.starts_with("https://") {
                    poster = resolved.poster;
                    poster_from_resolve = true;
                }
                if s(&body["title"]).trim().is_empty() && !resolved.title.is_empty() {
                    body["title"] = json!(resolved.title);
                }
                if body["duration"].as_f64().unwrap_or(0.0) <= 0.0 && resolved.duration > 0.0 {
                    body["duration"] = json!(resolved.duration);
                }
            }
        }
        if s(&body["type"]) == "image" && url.starts_with("https://") {
            match save_remote_image(&root, &snapshot, &url, "", 35).await {
                Ok(local) => url = local,
                Err(message) => return error(&message),
            }
        }
        if poster.starts_with("https://") {
            match save_remote_image(&root, &snapshot, &poster, "", 35).await {
                Ok(local) => poster = local,
                // Pôster que veio do resolve JW é bônus: erro de
                // download não aborta o save — fica o https (a
                // lista exibe) em vez de perder o item inteiro.
                // Pôster digitado pelo usuário segue erro claro.
                Err(message) => {
                    if !poster_from_resolve {
                        return error(&message);
                    }
                }
            }
        }
        if !test_media_url(&root, &url) {
            return error("Informe um link HTTPS válido ou envie um arquivo de mídia.");
        }
        if !poster.is_empty() && !test_media_url(&root, &poster) {
            return error("O link da miniatura é inválido.");
        }
        let id = s(&body["id"]);
        if !id.is_empty()
            && !id
                .chars()
                .all(|c| c.is_ascii_alphanumeric() || c == '_' || c == '-')
        {
            return error("Identificador de mídia inválido.");
        }
        body["url"] = json!(url);
        body["poster"] = json!(poster);
    } else if !matches!(
        action.as_str(),
        "delete" | "deleteMany" | "reconcile" | "restoreOfficial"
    ) {
        return error("Ação de mídia inválida.");
    }
    if action == "restoreOfficial" {
        if snapshot["meeting"].is_null() {
            return error("Nenhuma reunião está carregada.");
        }
        let source_id = s(&body["sourceId"]);
        let item = snapshot["meeting"]["mediaLibrary"]
            .as_array()
            .and_then(|lib| {
                lib.iter()
                    .find(|item| s(&item["sourceId"]) == source_id)
                    .cloned()
            });
        let Some(item) = item else {
            return error("A mídia oficial selecionada não existe mais na reunião atual.");
        };
        // Restore-OfficialMediaItem: image re-downloads official-<sourceId>
        // into cache/weeks/week-.../<lang>/<type>/; video reuses canonical.
        let canonical = s(&item["canonicalUrl"]);
        if s(&item["type"]) == "image" && canonical.starts_with("https://") {
            let scope = format!(
                "week-{}-{:02}/{}/{}",
                i(&snapshot["meeting"]["year"]),
                i(&snapshot["meeting"]["week"]),
                source_language(&snapshot),
                meeting_type(&snapshot)
            );
            let name = official_image_name(&canonical, &source_id);
            let dir = root.join("cache/weeks").join(&scope);
            match download_image(&canonical, &dir, "", Some(&name), 35).await {
                Ok(name) => restored_url = format!("/cache/weeks/{scope}/{name}"),
                Err(_) => {
                    let warning = s(&item["warning"]);
                    return error(if warning.is_empty() {
                        "A mídia oficial não pôde ser recuperada."
                    } else {
                        &warning
                    });
                }
            }
        } else if !(s(&item["type"]) == "video" && canonical.starts_with("https://"))
            && item["available"] != json!(true)
        {
            let warning = s(&item["warning"]);
            return error(if warning.is_empty() {
                "A mídia oficial não pôde ser recuperada."
            } else {
                &warning
            });
        }
    }

    // File deletions happen outside the state lock, like Remove-MediaItemFile.
    if action == "delete" || action == "deleteMany" {
        let ids: Vec<String> = if action == "delete" {
            vec![s(&body["id"])]
        } else {
            body["ids"]
                .as_array()
                .map(|a| a.iter().map(s).filter(|v| !v.is_empty()).collect())
                .unwrap_or_default()
        };
        if let Some(items) = snapshot["mediaItems"].as_array() {
            // Reference count: only unlink a file no surviving item (media
            // list or official library) still points at.
            let library = snapshot["meeting"]["mediaLibrary"]
                .as_array()
                .cloned()
                .unwrap_or_default();
            for item in items.iter().filter(|item| {
                ids.contains(&s(&item["id"]))
                    && (s(&item["profileId"]).is_empty()
                        || s(&item["profileId"]) == s(&snapshot["activeProfileId"]))
            }) {
                let url = s(&item["url"]);
                let still_used = items
                    .iter()
                    .any(|other| !ids.contains(&s(&other["id"])) && s(&other["url"]) == url)
                    || library.iter().any(|other| s(&other["url"]) == url);
                if !still_used {
                    remove_item_file(&root, item);
                }
            }
        }
    }

    let mut removed_ids: Vec<String> = Vec::new();
    let changed: bool;
    let body_clone = body.clone();
    let action_clone = action.clone();
    let root_clone = root.clone();
    let restored_clone = restored_url.clone();
    let apply = |state: &mut Value, removed_ids: &mut Vec<String>, changed: &mut bool| {
        let items = state["mediaItems"].as_array().cloned().unwrap_or_default();
        match action_clone.as_str() {
            "delete" | "deleteMany" => {
                let ids: Vec<String> = if action_clone == "delete" {
                    vec![s(&body_clone["id"])]
                } else {
                    body_clone["ids"]
                        .as_array()
                        .map(|a| a.iter().map(s).filter(|v| !v.is_empty()).collect())
                        .unwrap_or_default()
                };
                let active_profile = s(&state["activeProfileId"]);
                for item in items.iter().filter(|item| {
                    ids.contains(&s(&item["id"]))
                        && (s(&item["profileId"]).is_empty()
                            || s(&item["profileId"]) == active_profile)
                }) {
                    removed_ids.push(s(&item["id"]));
                }
                state["mediaItems"] = Value::Array(
                    items
                        .into_iter()
                        .filter(|item| {
                            !ids.contains(&s(&item["id"]))
                                || (!s(&item["profileId"]).is_empty()
                                    && s(&item["profileId"]) != active_profile)
                        })
                        .collect(),
                );
            }
            "reconcile" => {
                let (c, removed) = reconcile(&root_clone, state, false);
                *changed = c;
                notify_missing_removed(state, removed.len());
                removed_ids.extend(removed);
                return; // no extra external-only pass, like Routes.ps1
            }
            "restoreOfficial" => {
                let source_id = s(&body_clone["sourceId"]);
                if let Some(library) = state["meeting"]["mediaLibrary"].as_array_mut() {
                    for item in library
                        .iter_mut()
                        .filter(|item| s(&item["sourceId"]) == source_id)
                    {
                        let canonical = s(&item["canonicalUrl"]);
                        if s(&item["type"]) == "image" && !restored_clone.is_empty() {
                            item["url"] = json!(restored_clone);
                            item["poster"] = json!(restored_clone);
                            item["available"] = json!(true);
                            item["warning"] = json!("");
                        } else if canonical.starts_with("https://") {
                            item["url"] = json!(canonical);
                            item["available"] = json!(true);
                            item["warning"] = json!("");
                        }
                    }
                }
            }
            "save" => {
                // Re-check under the lock: the active congregation may
                // have changed since the snapshot pre-check.
                if !save_target_allowed(
                    &items,
                    &s(&body_clone["id"]),
                    &s(&state["activeProfileId"]),
                ) {
                    return;
                }
                let mut id = s(&body_clone["id"]);
                if id.is_empty() {
                    id = format!("media-{}", guid());
                }
                let item_type = if matches!(s(&body_clone["type"]).as_str(), "video" | "image") {
                    s(&body_clone["type"])
                } else {
                    "video".to_string()
                };
                let source = if matches!(
                    s(&body_clone["source"]).as_str(),
                    "official" | "playlist" | "manual"
                ) {
                    s(&body_clone["source"])
                } else {
                    "manual".to_string()
                };
                let sort_order = if body_clone
                    .get("sortOrder")
                    .map(|v| !v.is_null())
                    .unwrap_or(false)
                {
                    i(&body_clone["sortOrder"]).max(0)
                } else {
                    items.len() as i64
                };
                let scope = if state["meeting"].is_null() {
                    String::new()
                } else {
                    format!(
                        "{:04}-{:02}",
                        i(&state["meeting"]["year"]),
                        i(&state["meeting"]["week"])
                    )
                };
                let mut meeting_type_value = s(&body_clone["meetingType"]);
                if meeting_type_value.is_empty() && !state["meeting"].is_null() {
                    meeting_type_value = meeting_type(state).to_string();
                }
                let mut item = json!({
                    "id": id, "type": item_type, "source": source,
                    "title": s(&body_clone["title"]).trim(),
                    "duration": body_clone["duration"].as_f64().unwrap_or(0.0).max(0.0),
                    "url": s(&body_clone["url"]), "poster": s(&body_clone["poster"]),
                    "sourceId": s(&body_clone["sourceId"]), "sortOrder": sort_order,
                    "sourceOrder": i(&body_clone["sourceOrder"]),
                    "partId": s(&body_clone["partId"]), "materialId": s(&body_clone["materialId"]),
                    "documentId": s(&body_clone["documentId"]),
                    "paragraph": s(&body_clone["paragraph"]),
                    "referenceText": s(&body_clone["referenceText"]),
                    "description": s(&body_clone["description"]),
                    "groupTitle": s(&body_clone["groupTitle"]),
                    "collectionTitle": s(&body_clone["collectionTitle"]),
                    "meetingType": meeting_type_value,
                    "sectionTitle": s(&body_clone["sectionTitle"]),
                    "partNumber": i(&body_clone["partNumber"]),
                    "partTitle": s(&body_clone["partTitle"]),
                    "publicationTitle": s(&body_clone["publicationTitle"]),
                    "bookTitle": s(&body_clone["bookTitle"]),
                    "materialTitle": s(&body_clone["materialTitle"]),
                    "materialKind": s(&body_clone["materialKind"]),
                    "materialIndex": i(&body_clone["materialIndex"]),
                    "groupId": s(&body_clone["groupId"]),
                    "groupOrder": i(&body_clone["groupOrder"]),
                    "caption": s(&body_clone["caption"]),
                    "paragraphId": s(&body_clone["paragraphId"]),
                    "sourcePosition": i(&body_clone["sourcePosition"]),
                    "displayOrder": i(&body_clone["displayOrder"]),
                    "occurrence": i(&body_clone["occurrence"]),
                    "role": s(&body_clone["role"]),
                    "available": true, "warning": s(&body_clone["warning"]),
                    "sourceUrl": s(&body_clone["sourceUrl"]),
                    "canonicalUrl": s(&body_clone["canonicalUrl"]),
                    "resolvedAt": s(&body_clone["resolvedAt"]),
                    "resolverVersion": s(&body_clone["resolverVersion"]),
                    "scope": scope,
                    // Owner congregation: official media/info is shared
                    // (week cache has no profile), but a manual, playlist
                    // or modified item belongs only to its congregation.
                    "profileId": s(&state["activeProfileId"]),
                });
                let mut items = items;
                if let Some(index) = items.iter().position(|entry| s(&entry["id"]) == id) {
                    // Editing keeps the original week/type/owner; a
                    // legacy item without owner is adopted by the editor.
                    if !s(&items[index]["profileId"]).is_empty() {
                        item["profileId"] = items[index]["profileId"].clone();
                    }
                    if !s(&items[index]["scope"]).is_empty() {
                        item["scope"] = items[index]["scope"].clone();
                    }
                    if !s(&items[index]["meetingType"]).is_empty() {
                        item["meetingType"] = items[index]["meetingType"].clone();
                    }
                    // Editar sem duração no corpo não apaga a salva.
                    if item["duration"].as_f64().unwrap_or(0.0) <= 0.0
                        && items[index]["duration"].as_f64().unwrap_or(0.0) > 0.0
                    {
                        item["duration"] = items[index]["duration"].clone();
                    }
                    items[index] = item;
                } else {
                    items.push(item);
                }
                state["mediaItems"] = Value::Array(items);
            }
            _ => {}
        }
        // Routes.ps1 runs an external-only reconcile after every other action.
        let (c, removed) = reconcile(&root_clone, state, true);
        *changed = *changed || c;
        notify_missing_removed(state, removed.len());
        for id in removed {
            if !removed_ids.contains(&id) {
                removed_ids.push(id);
            }
        }
    };

    // Reconcile without changes must not bump revision (PowerShell parity);
    // every other action always saves. Decide on a probe clone first.
    let state = if action == "reconcile" {
        let mut probe = snapshot.clone();
        let (probe_changed, _) = reconcile(&root, &mut probe, false);
        if probe_changed {
            let mut r = Vec::new();
            let mut c = false;
            let st = app.store.update(|state| apply(state, &mut r, &mut c)).await;
            removed_ids = r;
            changed = c;
            st
        } else {
            changed = false;
            snapshot
        }
    } else {
        let mut r = Vec::new();
        let mut c = true;
        let st = app.store.update(|state| apply(state, &mut r, &mut c)).await;
        removed_ids = r;
        changed = c;
        st
    };

    Json(json!({
        "ok": true, "state": state,
        "removedIds": removed_ids, "deletedIds": removed_ids,
        "changed": changed,
    }))
    .into_response()
}

/// GETPUBMEDIALINKS sjjm track resolution (url, poster, duration, title).
async fn resolve_sjjm(
    number: i64,
    language: &str,
    quality: &str,
) -> Option<(String, String, f64, String)> {
    let written = if language == "en" { "E" } else { "T" };
    let url = format!(
        "https://b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS?langwritten={written}&txtCMSLang={written}&alllangs=0&output=json&fileformat=MP4&pub=sjjm&track={number}"
    );
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(20))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .ok()?;
    let text = client
        .get(&url)
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?
        .text()
        .await
        .ok()?;
    let response: Value = serde_json::from_str(&text).ok()?;
    let variants = response["files"][written]["MP4"]
        .as_array()
        .or_else(|| response["files"]["T"]["MP4"].as_array())?;
    let pick = crate::refresh::pick_variant(variants, quality)?;
    Some((
        pick["file"]["url"].as_str()?.to_string(),
        pick["trackImage"]["url"].as_str().unwrap_or("").to_string(),
        pick["duration"].as_f64().unwrap_or(0.0),
        pick["title"].as_str().unwrap_or("").to_string(),
    ))
}

/// PS1 Set-WeekendOpeningSong calls Update-OfficialMediaLibrary after
/// changing meeting.openingSong; without the equivalent here the chosen
/// song never reached meeting.mediaLibrary, so the media overview (which
/// lists the library) did not show it until the next refresh. Replace the
/// occurrence-0 song item in place, keeping the library's own context
/// fields, then re-sort editorially like official_media_library does.
fn sync_opening_song_library(state: &mut Value, selection: Option<&Value>) {
    let meeting = &mut state["meeting"];
    if !meeting.is_object() {
        return;
    }
    let mut library = meeting["mediaLibrary"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    let template = library
        .iter()
        .find(|item| s(&item["role"]) == "song" && i(&item["occurrence"]) == 0)
        .or_else(|| library.iter().find(|item| s(&item["role"]) == "song"))
        .cloned();
    library.retain(|item| !(s(&item["role"]) == "song" && i(&item["occurrence"]) == 0));
    if let Some(sel) = selection {
        let number = i(&sel["number"]);
        let url = {
            let video = s(&sel["videoUrl"]);
            if video.is_empty() {
                s(&sel["url"])
            } else {
                video
            }
        };
        if number > 0 && !url.is_empty() {
            let title = crate::timeline::song_display_title("Cântico", number, &s(&sel["title"]));
            let poster = {
                let poster = s(&sel["videoPoster"]);
                if poster.is_empty() {
                    s(&sel["poster"])
                } else {
                    poster
                }
            };
            let mut item = template.unwrap_or_else(|| {
                json!({
                    "type": "video", "source": "official", "partId": "songs",
                    "materialId": "", "documentId": "", "paragraph": "",
                    "description": "", "groupTitle": "Cânticos", "referenceText": "",
                    "collectionTitle": "", "meetingType": "weekend",
                    "sectionKey": "", "sectionTitle": "", "partNumber": 0,
                    "partTitle": "", "publicationTitle": "", "bookTitle": "",
                    "materialTitle": "", "materialKind": "", "materialIndex": 0,
                    "groupId": "songs", "groupOrder": 0, "caption": "",
                    "paragraphId": "", "warning": "", "resolvedAt": "",
                    "resolverVersion": "",
                })
            });
            item["id"] = json!(format!("official-song:0:{number}"));
            item["sourceId"] = json!(format!("song:0:{number}"));
            item["type"] = json!("video");
            item["source"] = json!("official");
            item["role"] = json!("song");
            item["partId"] = json!("songs");
            item["groupId"] = json!("songs");
            item["groupTitle"] = json!("Cânticos");
            item["groupOrder"] = json!(0);
            item["title"] = json!(title);
            item["url"] = json!(url);
            item["poster"] = json!(poster);
            item["duration"] = json!(sel["duration"].as_f64().unwrap_or(0.0).max(0.0));
            item["number"] = json!(number);
            item["occurrence"] = json!(0);
            item["editorialOrder"] = json!(-100);
            item["sourceOrder"] = json!(-100);
            item["sourcePosition"] = json!(-100);
            item["sourceUrl"] = sel["sourceUrl"].clone();
            item["canonicalUrl"] = json!(url);
            item["available"] = json!(true);
            item["warning"] = json!("");
            library.push(item);
        }
    }
    library.sort_by_key(|item| (i(&item["editorialOrder"]), i(&item["sortOrder"])));
    for (index, item) in library.iter_mut().enumerate() {
        item["sortOrder"] = json!(index);
        item["displayOrder"] = json!(index);
    }
    meeting["mediaLibrary"] = Value::Array(library);
}

pub async fn weekend_opening_song(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = match serde_json::from_slice(&raw) {
        Ok(v) => v,
        Err(_) => return error("Corpo da solicitação inválido."),
    };
    let snapshot = app.store.snapshot().await;
    if snapshot["meeting"].is_null() || meeting_type(&snapshot) != "weekend" {
        return error(
            "Escolha uma reunião de fim de semana antes de definir o cântico de abertura.",
        );
    }
    let number = if body.get("number").map(|v| !v.is_null()).unwrap_or(false) {
        i(&body["number"])
    } else {
        i(&body["track"])
    };
    let language = {
        let lang = s(&snapshot["settings"]["sourceLanguage"]);
        if lang.is_empty() {
            "pt".to_string()
        } else {
            lang.to_lowercase()
        }
    };
    let key = format!(
        "{}-{:02}-{}",
        i(&snapshot["meeting"]["year"]),
        i(&snapshot["meeting"]["week"]),
        language
    );

    // PS1 Set-WeekendOpeningSong: catalog entry + resolved sjjm media;
    // previous selection/library are only fallbacks.
    let mut selection = if number > 0 {
        let catalog_path = app
            .root
            .join(format!("cache/shared/runtime/song-catalog-{language}.json"));
        let catalog_entry = std::fs::read_to_string(&catalog_path)
            .ok()
            .and_then(|text| {
                serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).ok()
            })
            .and_then(|v| v.as_array().cloned())
            .and_then(|songs| songs.into_iter().find(|song| i(&song["number"]) == number));
        let quality = snapshot["settings"]["videoQuality"]
            .as_str()
            .unwrap_or("720p")
            .to_string();
        let resolved = resolve_sjjm(number, &language, &quality).await;
        if let (Some(entry), Some((url, poster, duration, title))) = (&catalog_entry, &resolved) {
            Some(json!({
                "number": number,
                "title": if title.is_empty() { s(&entry["title"]) } else { title.clone() },
                "duration": if *duration > 0.0 { *duration } else { entry["duration"].as_f64().unwrap_or(0.0) },
                "videoUrl": url, "videoPoster": poster,
                "sourceUrl": format!("https://b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS?pub=sjjm&track={number}"),
                "sourceOrder": -100, "occurrence": 0,
            }))
        } else if catalog_entry.is_some() && resolved.is_none() {
            return error("Não foi possível preparar o cântico escolhido. Tente novamente.");
        } else {
            let known = snapshot["settings"]["weekendOpeningSongs"]
                .as_object()
                .and_then(|selections| {
                    selections
                        .values()
                        .find(|sel| i(&sel["number"]) == number)
                        .cloned()
                })
                .or_else(|| {
                    snapshot["meeting"]["mediaLibrary"]
                        .as_array()
                        .and_then(|lib| {
                            lib.iter()
                        .find(|item| i(&item["number"]) == number && !s(&item["url"]).is_empty())
                        .map(|item| {
                            json!({
                                "number": number, "title": s(&item["title"]),
                                "duration": item["duration"].as_f64().unwrap_or(0.0),
                                "videoUrl": s(&item["url"]), "videoPoster": s(&item["poster"]),
                                "sourceUrl": s(&item["sourceUrl"]),
                                "sourceOrder": -100, "occurrence": 0,
                            })
                        })
                        })
                });
            match known {
                Some(sel) => Some(sel),
                None => {
                    return error(
                        "O cântico escolhido não está disponível no catálogo oficial atual.",
                    )
                }
            }
        }
    } else {
        None
    };
    if let Some(sel) = selection.as_mut() {
        let label = if language == "en" { "Song" } else { "Cântico" };
        sel["title"] = json!(crate::timeline::song_display_title(
            label,
            number,
            &s(&sel["title"])
        ));
    }

    let state = app
        .store
        .update(|state| {
            if !state["settings"]["weekendOpeningSongs"].is_object() {
                state["settings"]["weekendOpeningSongs"] = json!({});
            }
            match &selection {
                Some(sel) => {
                    state["settings"]["weekendOpeningSongs"][&key] = sel.clone();
                    state["meeting"]["openingSong"] = sel.clone();
                }
                None => {
                    if let Some(selections) =
                        state["settings"]["weekendOpeningSongs"].as_object_mut()
                    {
                        selections.remove(&key);
                    }
                    state["meeting"]["openingSong"] = Value::Null;
                }
            }
            crate::profiles::fold_settings_into_active(state);
            // Overview lists mediaLibrary: keep it in sync now, not only
            // on the next refresh (PS1 Update-OfficialMediaLibrary).
            sync_opening_song_library(state, selection.as_ref());
            // Timeline schedule must follow the informed opening song now,
            // not only on the next refresh (the Watchtower middle song
            // was being treated as the opening segment).
            crate::timeline::sync_schedule(state, &[], "Comentários iniciais");
        })
        .await;
    Json(json!({"ok": true, "state": state})).into_response()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn signature_and_https_validation() {
        assert_eq!(image_signature_ext(&[0xFF, 0xD8, 0xFF, 0]), Some(".jpg"));
        assert_eq!(image_signature_ext(b"<svg onload=1></svg>"), Some(".svg"));
        assert_eq!(image_signature_ext(b"<svg><script>x</script></svg>"), None);
        assert_eq!(image_signature_ext(b"not an image"), None);
        assert!(https_url_ok("https://example.com/a.png"));
        assert!(!https_url_ok("http://example.com/a.png"));
        assert!(!https_url_ok("https://user:pass@example.com/a.png"));
    }

    #[test]
    fn remote_image_url_never_points_inside_the_lan() {
        // Public destinations pass the sync gate (DNS is pinned later).
        assert!(https_url_ok("https://example.com/a.png"));
        assert!(https_url_ok("https://8.8.8.8/a.png"));
        assert!(https_url_ok("https://[2606:4700:4700::1111]/a.png"));
        assert!(https_url_ok("https://example.com:443/a.png"));
        for url in [
            "https://127.0.0.1/a.png",
            "https://10.0.0.5/a.png",
            "https://172.16.0.1/a.png",
            "https://192.168.1.1/a.png",
            "https://169.254.169.254/latest/meta-data",
            "https://100.64.0.1/a.png",
            "https://0.0.0.0/a.png",
            "https://[::1]/a.png",
            "https://[fe80::1]/a.png",
            "https://[fd00::1]/a.png",
            "https://[::ffff:127.0.0.1]/a.png",
            "https://localhost/a.png",
            "https://printer.local/a.png",
            "https://router/a.png",
            "https://example.com./a.png",
            "https://example.com:8443/a.png",
            "http://example.com/a.png",
        ] {
            assert!(!https_url_ok(url), "{url}");
        }
        // Redirect hops get the same gate: no downgrade, no LAN hop.
        let current = reqwest::Url::parse("https://example.com/a.png").unwrap();
        assert!(redirect_target(&current, "/b.png").is_ok());
        assert!(redirect_target(&current, "https://cdn.example.com/b.png").is_ok());
        assert!(redirect_target(&current, "https://192.168.1.1/b.png").is_err());
        assert!(redirect_target(&current, "http://example.com/b.png").is_err());
        assert!(redirect_target(&current, "//10.0.0.1/b.png").is_err());
    }

    #[tokio::test]
    async fn download_image_refuses_private_destination_before_connecting() {
        let dir = std::env::temp_dir().join(format!("meetingpanel-media-{}", guid()));
        for url in ["https://127.0.0.1/a.png", "https://[::ffff:10.0.0.1]/a.png"] {
            let err = download_image(url, &dir, "", None, 5).await.unwrap_err();
            assert_eq!(crate::error_code(&err), "mediaLinkInvalid", "{url}");
        }
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn remote_import_respects_cache_quota() {
        let root = std::env::temp_dir().join(format!("meetingpanel-media-{}", guid()));
        let cache = root.join("cache/shared");
        std::fs::create_dir_all(&cache).unwrap();
        let state = json!({"settings": {"cacheMaxGb": 2}});
        assert!(remote_import_quota_ok(&root, &state));
        // Sparse 2 GiB file: the cache is full, one more image must not fit.
        let file = std::fs::File::create(cache.join("big.mp4")).unwrap();
        file.set_len(2 * 1024 * 1024 * 1024).unwrap();
        drop(file);
        assert!(!remote_import_quota_ok(&root, &state));
        assert_eq!(MAX_IMAGE_BYTES, 16 * 1024 * 1024);
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn save_never_crosses_congregation() {
        let items = vec![
            json!({"id": "mine", "profileId": "cong-a"}),
            json!({"id": "theirs", "profileId": "cong-b"}),
            json!({"id": "legacy", "profileId": ""}),
        ];
        assert!(save_target_allowed(&items, "", "cong-a")); // create
        assert!(save_target_allowed(&items, "brand-new", "cong-a"));
        assert!(save_target_allowed(&items, "mine", "cong-a"));
        assert!(save_target_allowed(&items, "legacy", "cong-a")); // adopted
        assert!(!save_target_allowed(&items, "theirs", "cong-a"));
    }

    #[test]
    fn manual_scope_and_official_name() {
        let state = json!({
            "meeting": {"year": 2026, "week": 51},
            "settings": {"sourceLanguage": "pt", "meetingMode": "midweek"}
        });
        let (folder, scope) = manual_location(Path::new("/root"), &state);
        assert_eq!(scope, "week-2026-51/pt/midweek/manual");
        assert!(folder.ends_with("cache/external/week-2026-51/pt/midweek/manual"));
        assert_eq!(
            official_image_name("https://cdn.example.com/x/photo.PNG?v=1", "part:1/image"),
            "official-part-1-image.png"
        );
        assert_eq!(
            official_image_name("https://cdn.example.com/x/photo", "abc"),
            "official-abc.jpg"
        );
    }

    #[test]
    fn opening_song_syncs_into_media_library() {
        let mut state = json!({"meeting": {"type": "weekend", "mediaLibrary": [
            {"id": "official-song:1:143", "sourceId": "song:1:143", "role": "song",
             "occurrence": 1, "title": "Cântico 143", "url": "https://x/143.mp4",
             "editorialOrder": 1000, "sortOrder": 0, "collectionTitle": "A Sentinela",
             "meetingType": "weekend", "groupId": "songs"},
            {"id": "official-song:0:10", "sourceId": "song:0:10", "role": "song",
             "occurrence": 0, "title": "Cântico 10", "url": "https://x/10.mp4",
             "editorialOrder": -100, "sortOrder": 1, "collectionTitle": "A Sentinela",
             "meetingType": "weekend", "groupId": "songs"}
        ]}});
        let sel = json!({"number": 49, "title": "49. Como alegrar a Jeová",
            "duration": 111.0, "videoUrl": "https://x/49.mp4",
            "videoPoster": "https://x/49.jpg", "sourceUrl": "https://x/src",
            "sourceOrder": -100, "occurrence": 0});
        sync_opening_song_library(&mut state, Some(&sel));
        let library = state["meeting"]["mediaLibrary"].as_array().unwrap();
        assert_eq!(library.len(), 2); // old opening replaced, middle kept
        assert_eq!(library[0]["id"], "official-song:0:49");
        assert_eq!(library[0]["sourceId"], "song:0:49");
        assert_eq!(library[0]["title"], "Cântico 49. Como alegrar a Jeová");
        assert_eq!(library[0]["number"], 49);
        assert_eq!(library[0]["url"], "https://x/49.mp4");
        assert_eq!(library[0]["collectionTitle"], "A Sentinela");
        assert_eq!(library[0]["sortOrder"], 0);
        assert_eq!(library[1]["id"], "official-song:1:143");
        // Clearing the choice removes it from the overview too.
        sync_opening_song_library(&mut state, None);
        let library = state["meeting"]["mediaLibrary"].as_array().unwrap();
        assert_eq!(library.len(), 1);
        assert_eq!(library[0]["id"], "official-song:1:143");
        // No library yet (fresh state): item is created from scratch.
        let mut state = json!({"meeting": {"type": "weekend"}});
        sync_opening_song_library(&mut state, Some(&sel));
        assert_eq!(
            state["meeting"]["mediaLibrary"][0]["id"],
            "official-song:0:49"
        );
    }

    #[test]
    fn local_image_custom_part() {
        // 1x1 transparent PNG.
        let png = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=";
        let root = std::env::temp_dir().join(format!("meetingpanel-media-{}", guid()));
        let state = json!({"meeting": {"year": 2026, "week": 51},
                           "settings": {"sourceLanguage": "pt", "meetingMode": "weekend"}});
        let url = save_local_image(&root, &state, &format!("data:image/png;base64,{png}")).unwrap();
        assert!(url.starts_with("/cache/external/week-2026-51/pt/weekend/manual/custom-part-"));
        assert!(url.ends_with(".png"));
        assert!(root.join(url.trim_start_matches('/')).is_file());
        // Declared type must match the signature.
        assert!(save_local_image(&root, &state, &format!("data:image/jpeg;base64,{png}")).is_err());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn corrupt_giant_and_missing_media_never_pass() {
        let root = std::env::temp_dir().join(format!("meetingpanel-media-{}", guid()));
        let state = json!({"meeting": {"year": 2026, "week": 51},
                           "settings": {"sourceLanguage": "pt", "meetingMode": "midweek"}});
        // Corrupt base64 and garbage-with-image-mime are plain errors.
        assert!(save_local_image(&root, &state, "data:image/png;base64,!!!").is_err());
        assert!(save_local_image(&root, &state, "data:image/png;base64,aGVsbG8=").is_err());
        // Giant data URL rejected by length before decoding.
        let giant = format!("data:image/png;base64,{}", "A".repeat(12_000_001));
        let err = save_local_image(&root, &state, &giant).unwrap_err();
        assert_eq!(crate::error_code(&err), "mediaTooLarge");
        // Signature alone: truncated headers are not images.
        assert_eq!(image_signature_ext(&[0x89, b'P', b'N']), None);
        assert_eq!(image_signature_ext(b"RIFF\0\0\0\0WEB"), None);
        // Playlist/manual item whose file vanished: reconcile drops it and
        // reports the id; official item stays, marked unavailable+warning.
        let mut state = json!({
            "mediaItems": [
                {"id": "gone", "type": "video", "source": "playlist",
                 "url": "/cache/external/manual/gone.mp4"},
                {"id": "remote", "type": "video", "source": "manual",
                 "url": "https://example.com/v.mp4", "poster": "/cache/external/manual/gone.jpg"}
            ],
            "meeting": {"mediaLibrary": [
                {"id": "off", "type": "video", "source": "official",
                 "url": "/cache/shared/media/gone.mp4", "available": true, "warning": ""}
            ]}
        });
        let (changed, removed) = reconcile(&root, &mut state, false);
        assert!(changed);
        assert_eq!(removed, vec!["gone".to_string()]);
        assert_eq!(state["mediaItems"].as_array().unwrap().len(), 1);
        assert_eq!(state["mediaItems"][0]["poster"], ""); // dead poster cleared
        assert_eq!(
            state["meeting"]["mediaLibrary"][0]["available"],
            json!(false)
        );
        assert!(!s(&state["meeting"]["mediaLibrary"][0]["warning"]).is_empty());
        let _ = std::fs::remove_dir_all(&root);
    }
}
