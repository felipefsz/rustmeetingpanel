//! POST /api/refresh: fetch WOL listing + article, parse, activate meeting.
//! Songs, part images and publication cover resolved here (see REFRESH-SPEC.md).

use crate::{meeting_data, weekcache, AppState};
use axum::{
    body::Bytes,
    extract::State,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::io::Read;
use std::{
    collections::HashMap,
    sync::{
        atomic::{AtomicU64, Ordering},
        Arc,
    },
};

type Profile = meeting_data::SourceProfile;

static GENERATION: AtomicU64 = AtomicU64::new(0);
static ASSET_PART: AtomicU64 = AtomicU64::new(0);

/// SSRF guard for refresh downloads: https only, host jw.org/jw-cdn.org or a
/// subdomain (parsed host, so "evil.com/.jw-cdn.org/" and userinfo tricks
/// fail). Applied to the initial URL and to the final URL after redirects.
fn is_allowed_jw_url(url: &reqwest::Url) -> bool {
    if url.scheme() != "https" {
        return false;
    }
    let Some(host) = url.host_str() else {
        return false;
    };
    let host = host.to_ascii_lowercase();
    ["jw.org", "jw-cdn.org"]
        .iter()
        .any(|domain| host == *domain || host.ends_with(&format!(".{domain}")))
}

fn is_allowed_jw_url_str(url: &str) -> bool {
    reqwest::Url::parse(url)
        .map(|parsed| is_allowed_jw_url(&parsed))
        .unwrap_or(false)
}

async fn fetch(client: &reqwest::Client, url: &str) -> Option<String> {
    client
        .get(url)
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?
        .text()
        .await
        .ok()
}

async fn progress(app: &Arc<AppState>, value: i64, message: &str) {
    let message = message.to_string();
    app.store
        .update(|state| {
            state["startup"] =
                json!({"status": "preparing", "progress": value, "message": message});
        })
        .await;
}

fn s<'a>(value: &'a Value, key: &str) -> &'a str {
    value[key].as_str().unwrap_or("")
}

/// Cover signature check (jpg/png/webp only, as before).
fn is_image(bytes: &[u8]) -> Option<&'static str> {
    match image_signature(bytes) {
        Some(ext @ ("jpg" | "png" | "webp")) => Some(ext),
        _ => None,
    }
}
fn n(value: &Value, key: &str) -> i64 {
    value[key]
        .as_i64()
        .or_else(|| value[key].as_f64().map(|v| v as i64))
        .unwrap_or(0)
}

/// Image extension from the payload signature (Save-RemoteAsset corrects the
/// extension the same way), so webp/gif/svg are never saved as .jpg.
fn image_signature(bytes: &[u8]) -> Option<&'static str> {
    if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
        Some("jpg")
    } else if bytes.starts_with(&[0x89, b'P', b'N', b'G']) {
        Some("png")
    } else if bytes.len() >= 12 && &bytes[0..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        Some("webp")
    } else if bytes.starts_with(b"GIF87a") || bytes.starts_with(b"GIF89a") {
        Some("gif")
    } else if valid_official_asset("x.svg", bytes) {
        Some("svg")
    } else {
        None
    }
}

/// Extension hinted by a URL path (Save-OrderedMeetingMedia), .jpg fallback.
fn url_extension(url: &str) -> &'static str {
    let path = url.split(['?', '#']).next().unwrap_or("");
    match path
        .rsplit('.')
        .next()
        .unwrap_or("")
        .to_ascii_lowercase()
        .as_str()
    {
        "jpg" | "jpeg" => "jpg",
        "png" => "png",
        "webp" => "webp",
        "gif" => "gif",
        "svg" => "svg",
        _ => "jpg",
    }
}

/// Save-OfficialImageToCache safe id: lowercase, [^a-z0-9._-] -> '-', 100 max.
fn safe_id(id: &str) -> String {
    let safe: String = id
        .to_ascii_lowercase()
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-') {
                c
            } else {
                '-'
            }
        })
        .take(100)
        .collect();
    if safe.is_empty() {
        "media".into()
    } else {
        safe
    }
}

fn cache_file_size(app: &Arc<AppState>, url: &str) -> u64 {
    url.strip_prefix("/cache/")
        .and_then(|rest| std::fs::metadata(app.root.join("cache").join(rest)).ok())
        .map(|meta| meta.len())
        .unwrap_or(0)
}

/// Download one https image into `rel` (cache/weeks/week-AAAA-SS/pt/{kind})
/// as `{stem}.{signature-ext}`, reusing a valid cached file (Save-RemoteAsset).
/// Returns the /cache URL; failures are None, never fatal.
async fn save_remote_image(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    url: &str,
    rel: &str,
    stem: &str,
) -> Option<String> {
    if url.starts_with("/cache/") {
        return Some(url.to_string());
    }
    if !is_allowed_jw_url_str(url) {
        return None;
    }
    let folder = app.root.join(rel);
    tokio::fs::create_dir_all(&folder).await.ok()?;
    for ext in ["jpg", "png", "webp", "gif", "svg"] {
        let name = format!("{stem}.{ext}");
        if let Ok(bytes) = tokio::fs::read(folder.join(&name)).await {
            if image_signature(&bytes) == Some(ext) {
                return Some(format!("/{rel}/{name}"));
            }
            let _ = tokio::fs::remove_file(folder.join(&name)).await;
        }
    }
    let _ = url_extension(url); // hint only; the signature decides the name
    let response = client.get(url).send().await.ok()?.error_for_status().ok()?;
    if !is_allowed_jw_url(response.url()) {
        return None;
    }
    if response
        .content_length()
        .is_some_and(|len| len > 32 * 1024 * 1024)
    {
        return None;
    }
    let bytes = response.bytes().await.ok()?;
    if bytes.is_empty() || bytes.len() > 32 * 1024 * 1024 {
        return None;
    }
    let ext = image_signature(&bytes)?;
    let name = format!("{stem}.{ext}");
    let part = folder.join(format!(
        "{name}.part-{}",
        ASSET_PART.fetch_add(1, Ordering::SeqCst)
    ));
    if tokio::fs::write(&part, &bytes).await.is_ok()
        && tokio::fs::rename(&part, folder.join(&name)).await.is_ok()
    {
        return Some(format!("/{rel}/{name}"));
    }
    let _ = tokio::fs::remove_file(&part).await;
    None
}

#[derive(Clone)]
pub(crate) struct ResolvedMedia {
    pub(crate) url: String,
    pub(crate) poster: String,
    pub(crate) duration: f64,
    pub(crate) title: String,
    pub(crate) api: String,
}

fn query_escape(value: &str) -> String {
    value
        .bytes()
        .map(|b| match b {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                (b as char).to_string()
            }
            _ => format!("%{b:02X}"),
        })
        .collect()
}

/// Pick the variant at or below the operator's videoQuality ceiling
/// (labels "240p".."1080p"); above-ceiling only when nothing fits
/// (smallest available), unlabeled variants keep the old last pick.
/// This is what makes the Qualidade de vídeo setting real: it used
/// to be stored and ignored, always downloading 720p.
pub(crate) fn pick_variant<'a>(variants: &'a [Value], quality: &str) -> Option<&'a Value> {
    let ceiling: i64 = quality.trim_end_matches('p').parse().unwrap_or(720);
    let height =
        |v: &Value| -> Option<i64> { v["label"].as_str()?.trim_end_matches('p').parse().ok() };
    // Only variants that can actually download count: a labeled
    // variant without file.url used to win and then fail the whole
    // resolve instead of trying the next variant down.
    let usable_all: Vec<&Value> = variants
        .iter()
        .filter(|v| {
            v["file"]["url"]
                .as_str()
                .is_some_and(|url| url.starts_with("https://"))
        })
        .collect();
    // The workbook/finder link plays the plain video; the API also
    // lists a burned-in subtitled rendition (`subtitled: true`) at the
    // same labels, usually after the plain one. Ignoring the flag made
    // max_by_key (last maximum wins) pick the subtitled file — e.g.
    // 2026-12-14..20 part 7 (pub=jwb, issue=201903, track=3, T).
    // Prefer plain renditions; subtitled only when nothing else exists.
    let plain: Vec<&Value> = usable_all
        .iter()
        .filter(|v| v["subtitled"].as_bool() != Some(true))
        .copied()
        .collect();
    let usable: Vec<&Value> = if plain.is_empty() { usable_all } else { plain };
    let labeled: Vec<(i64, &Value)> = usable
        .iter()
        .filter_map(|v| height(v).map(|h| (h, *v)))
        .collect();
    if labeled.is_empty() {
        return usable.last().copied();
    }
    labeled
        .iter()
        .filter(|(h, _)| *h <= ceiling)
        .max_by_key(|(h, _)| *h)
        .or_else(|| labeled.iter().min_by_key(|(h, _)| *h))
        .map(|(_, v)| *v)
}

/// Resolve-JwMedia via GETPUBMEDIALINKS (pub/issue/track/lang; empty lang
/// falls back to the profile written language, T/E).
pub(crate) async fn resolve_media(
    client: &reqwest::Client,
    pub_code: &str,
    issue: &str,
    track: i64,
    lang: &str,
    default_lang: &str,
    quality: &str,
) -> Option<ResolvedMedia> {
    if pub_code.is_empty() || track <= 0 {
        return None;
    }
    let lang = if lang.is_empty() { default_lang } else { lang };
    let mut api = format!(
        "https://b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS?langwritten={}&txtCMSLang={}&alllangs=0&output=json&fileformat=MP4&pub={}&track={track}",
        query_escape(lang), query_escape(lang), query_escape(pub_code));
    if !issue.is_empty() {
        api.push_str(&format!("&issue={}", query_escape(issue)));
    }
    let text = fetch(client, &api).await?;
    let response: Value = serde_json::from_str(&text).ok()?;
    // Never fall back to an arbitrary other language: with several
    // languages present that silently resolved a foreign (often
    // subtitled) rendition. A single-language response is unambiguous.
    let variants = response["files"][lang]["MP4"].as_array().or_else(|| {
        response["files"]
            .as_object()
            .filter(|files| files.len() == 1)
            .and_then(|files| files.values().find_map(|v| v["MP4"].as_array()))
    })?;
    let pick = pick_variant(variants, quality)?;
    let url = pick["file"]["url"]
        .as_str()
        .filter(|u| u.starts_with("https://"))?
        .to_string();
    Some(ResolvedMedia {
        url,
        poster: pick["trackImage"]["url"].as_str().unwrap_or("").to_string(),
        duration: pick["duration"].as_f64().unwrap_or(0.0),
        title: pick["title"].as_str().unwrap_or("").to_string(),
        api,
    })
}

async fn resolve_song(
    client: &reqwest::Client,
    number: i64,
    profile: &Profile,
) -> Option<ResolvedMedia> {
    resolve_media(
        client,
        "sjjm",
        "",
        number,
        &profile.written_language,
        &profile.written_language,
        &profile.video_quality,
    )
    .await
}

/// Resolve-JWLank (MeetingData.ps1): finder URL with
/// lank=pub-<pub>_<track>[_VIDEO] (+ optional wtlocale) -> GETPUBMEDIALINKS.
/// None for non-finder URLs; the caller decides if that is an error.
pub(crate) fn parse_lank(url: &str) -> Option<(String, i64, String)> {
    let parsed = reqwest::Url::parse(url).ok()?;
    let host = parsed.host_str()?;
    if parsed.scheme() != "https" || !(host == "jw.org" || host.ends_with(".jw.org")) {
        return None;
    }
    let (mut lank, mut lang) = (String::new(), String::new());
    for (key, value) in parsed.query_pairs() {
        match key.as_ref() {
            "lank" => lank = value.into_owned(),
            "wtlocale" => lang = value.into_owned(),
            _ => {}
        }
    }
    let rest = lank.strip_prefix("pub-")?;
    let rest = rest.strip_suffix("_VIDEO").unwrap_or(rest);
    let (pub_code, track) = rest.rsplit_once('_')?;
    if pub_code.is_empty() || !pub_code.chars().all(|c| c.is_ascii_alphanumeric()) {
        return None;
    }
    let track: i64 = track.parse().ok()?;
    (track > 0).then(|| (pub_code.to_string(), track, lang))
}

/// Finder-link resolutions cached in memory: selection warms the cache
/// (POST /api/video action=resolve) so play does not wait on
/// GETPUBMEDIALINKS. Short TTL; a stale CDN URL would fail playback and
/// the next resolve (after expiry) heals it.
fn lank_cache(
) -> &'static std::sync::Mutex<std::collections::HashMap<String, (std::time::Instant, ResolvedMedia)>>
{
    static CACHE: std::sync::OnceLock<
        std::sync::Mutex<std::collections::HashMap<String, (std::time::Instant, ResolvedMedia)>>,
    > = std::sync::OnceLock::new();
    CACHE.get_or_init(|| std::sync::Mutex::new(std::collections::HashMap::new()))
}

pub(crate) async fn resolve_lank(
    client: &reqwest::Client,
    url: &str,
    fallback_lang: &str,
    quality: &str,
) -> Option<ResolvedMedia> {
    let (pub_code, track, lang) = parse_lank(url)?;
    let key = format!("{url}|{fallback_lang}|{quality}");
    if let Ok(cache) = lank_cache().lock() {
        if let Some((at, media)) = cache.get(&key) {
            if at.elapsed() < std::time::Duration::from_secs(30 * 60) {
                return Some(media.clone());
            }
        }
    }
    let resolved =
        resolve_media(client, &pub_code, "", track, &lang, fallback_lang, quality).await?;
    if let Ok(mut cache) = lank_cache().lock() {
        if cache.len() >= 64 {
            cache.clear();
        }
        cache.insert(key, (std::time::Instant::now(), resolved.clone()));
    }
    Some(resolved)
}

/// Resolve a video candidate: data-video identity directly, or data-jsonurl
/// first (fetch JSON -> pub/issue/track/lang, Get-OrderedHtmlMediaCandidates).
/// Returns (media, pub, issue, track, referenceUrl).
async fn resolve_candidate_video(
    client: &reqwest::Client,
    candidate: &Value,
    profile: &Profile,
) -> (Option<ResolvedMedia>, String, String, i64, String) {
    let (mut pub_code, mut issue, mut track, mut lang) = (
        s(candidate, "pub").to_string(),
        s(candidate, "issue").to_string(),
        n(candidate, "track"),
        s(candidate, "lang").to_string(),
    );
    let json_url = s(candidate, "jsonUrl");
    let mut reference = json_url.to_string();
    if !json_url.is_empty() && (pub_code.is_empty() || track <= 0) {
        if let Some(data) = fetch(client, json_url)
            .await
            .and_then(|text| serde_json::from_str::<Value>(&text).ok())
        {
            let pick = |keys: &[&str]| {
                keys.iter()
                    .map(|k| s(&data, k))
                    .find(|v| !v.is_empty())
                    .unwrap_or("")
                    .to_string()
            };
            pub_code = pick(&["pub", "publication", "publicationCode"]);
            issue = pick(&["issue", "edition"]);
            track = ["track", "trackNumber", "mediaTrack"]
                .iter()
                .map(|k| {
                    data[*k]
                        .as_i64()
                        .or_else(|| data[*k].as_str().and_then(|v| v.parse().ok()))
                        .unwrap_or(0)
                })
                .find(|v| *v > 0)
                .unwrap_or(0);
            lang = pick(&["langwritten", "language", "lang"]);
        }
    }
    let media = resolve_media(
        client,
        &pub_code,
        &issue,
        track,
        &lang,
        &profile.written_language,
        &profile.video_quality,
    )
    .await;
    if reference.is_empty() {
        reference = media.as_ref().map(|m| m.api.clone()).unwrap_or_default();
    }
    (media, pub_code, issue, track, reference)
}

/// Save-OrderedMeetingMedia: download images as `{base}-{m}.ext` and video
/// posters as `{base}-{m}-poster.jpg` (signature-corrected) into the week
/// folder, resolving videos; every candidate becomes a media item, failed
/// downloads keep an empty url plus a warning.
async fn save_ordered_media(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    candidates: &[Value],
    base: &str,
    rel: &str,
    source_url: &str,
    profile: &Profile,
) -> Vec<Value> {
    let mut result = Vec::new();
    for (index, candidate) in candidates.iter().enumerate() {
        let m = index + 1;
        let kind = if s(candidate, "kind") == "video" || s(candidate, "type") == "video" {
            "video"
        } else {
            "image"
        };
        let (
            mut url,
            mut poster,
            mut title,
            mut item_source,
            mut source_id,
            mut warning,
            mut duration,
        ) = (
            String::new(),
            String::new(),
            s(candidate, "title").to_string(),
            source_url.to_string(),
            format!("{kind}-{m}"),
            String::new(),
            0.0,
        );
        let canonical: String;
        if kind == "image" {
            canonical = s(candidate, "url").to_string();
            match save_remote_image(app, client, &canonical, rel, &format!("{base}-{m}")).await {
                Some(saved) => url = saved,
                None => warning = "Arquivo oficial ausente no cache.".into(),
            }
        } else {
            let (media, pub_code, issue, track, reference) =
                resolve_candidate_video(client, candidate, profile).await;
            source_id = format!("video-{pub_code}-{issue}-{track}-{m}");
            item_source = reference.clone();
            match media {
                Some(media) => {
                    url = media.url.clone();
                    canonical = media.url;
                    duration = media.duration;
                    if !media.title.is_empty() {
                        title = media.title;
                    }
                    poster = if media.poster.is_empty() {
                        s(candidate, "poster").to_string()
                    } else {
                        media.poster
                    };
                }
                None => {
                    canonical = reference;
                    poster = s(candidate, "poster").to_string();
                    warning = "Referência oficial de mídia não pôde ser resolvida.".into();
                }
            }
            if poster.starts_with("https://") {
                poster =
                    save_remote_image(app, client, &poster, rel, &format!("{base}-{m}-poster"))
                        .await
                        .unwrap_or_default();
            }
        }
        let order = n(candidate, "sourceOrder");
        let caption = [
            s(candidate, "caption"),
            s(candidate, "description"),
            s(candidate, "alt"),
        ]
        .into_iter()
        .find(|v| !v.is_empty())
        .unwrap_or("");
        result.push(json!({
            "type": kind, "url": url, "poster": poster, "title": title,
            "role": if kind == "video" { "video" } else { "illustration" },
            "sourceId": source_id, "sourceUrl": item_source, "canonicalUrl": canonical,
            "sourceOrder": order, "editorialOrder": order,
            "paragraph": s(candidate, "paragraph"), "paragraphId": s(candidate, "paragraph"),
            "referenceText": s(candidate, "referenceText"),
            "description": s(candidate, "description"), "alt": s(candidate, "alt"),
            "groupTitle": s(candidate, "groupTitle"), "caption": caption,
            "sourcePosition": order, "displayOrder": order,
            "occurrence": m, "duration": duration, "warning": warning,
        }));
    }
    result
}

/// Reshaped image entries (watchtower/study `images[]` in PowerShell).
fn images_from_media(media: &[Value], role: &str) -> Vec<Value> {
    media
        .iter()
        .filter(|item| s(item, "type") == "image" && !s(item, "url").is_empty())
        .map(|item| {
            json!({
                "path": s(item, "url"), "sourceUrl": s(item, "sourceUrl"),
                "canonicalUrl": s(item, "canonicalUrl"), "title": s(item, "title"),
                "description": s(item, "description"), "groupTitle": s(item, "groupTitle"),
                "paragraph": s(item, "paragraph"), "referenceText": s(item, "referenceText"),
                "caption": s(item, "caption"), "paragraphId": s(item, "paragraphId"),
                "role": role, "sourceOrder": n(item, "sourceOrder"),
                "sourcePosition": n(item, "sourcePosition"),
                "displayOrder": n(item, "displayOrder"), "occurrence": n(item, "occurrence"),
            })
        })
        .collect()
}

fn first_video(media: &[Value]) -> Option<&Value> {
    media
        .iter()
        .find(|item| s(item, "type") == "video" && !s(item, "url").is_empty())
}

fn decode_attr(value: &str) -> String {
    let mut out = value
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&nbsp;", " ");
    out = regex::Regex::new(r"&#(\d+);")
        .unwrap()
        .replace_all(&out, |caps: &regex::Captures| {
            caps[1]
                .parse::<u32>()
                .ok()
                .and_then(char::from_u32)
                .map(|c| c.to_string())
                .unwrap_or_default()
        })
        .into_owned();
    out.replace("&amp;", "&")
}

fn html_attr(attrs: &str, name: &str) -> String {
    regex::Regex::new(&format!(
        r#"(?is)\b{}\s*=\s*(?:"([^"]*)"|'([^']*)')"#,
        regex::escape(name)
    ))
    .unwrap()
    .captures(attrs)
    .map(|cap| decode_attr(cap.get(1).or_else(|| cap.get(2)).map_or("", |v| v.as_str())))
    .unwrap_or_default()
}

fn absolute_url(raw: &str, source_url: &str) -> String {
    if raw.starts_with("https://") || raw.starts_with("http://") {
        raw.to_string()
    } else if let Some(rest) = raw.strip_prefix("//") {
        format!("https://{rest}")
    } else if raw.starts_with('/') {
        format!("https://wol.jw.org{raw}")
    } else if let Some((dir, _)) = source_url.rsplit_once('/') {
        format!("{dir}/{raw}")
    } else {
        raw.to_string()
    }
}

/// Ordered media candidates in a study page (same shape meeting_data emits
/// for parts; Get-OrderedHtmlMediaCandidates without network resolution).
fn html_candidates(html: &str, source_url: &str) -> Vec<Value> {
    let tag_re = regex::Regex::new(r"(?is)<([a-z][a-z0-9:-]*)\b([^>]*)>").unwrap();
    let pid_re = regex::Regex::new(r#"(?i)data-pid\s*=\s*"(\d+)""#).unwrap();
    let caption_re = regex::Regex::new(r"(?is)<figcaption\b[^>]*>(.*?)</figcaption>").unwrap();
    let heading_re = regex::Regex::new(r"(?is)<h[23]\b[^>]*>(.*?)</h[23]>").unwrap();
    let mut candidates: Vec<Value> = Vec::new();
    for caps in tag_re.captures_iter(html) {
        let tag = caps[1].to_ascii_lowercase();
        let attrs = &caps[2];
        let has_media = ["data-video", "data-jsonurl", "data-media", "data-media-url"]
            .iter()
            .any(|name| !html_attr(attrs, name).is_empty());
        if !matches!(tag.as_str(), "img" | "video" | "source") && !has_media {
            continue;
        }
        let start = caps.get(0).unwrap().start();
        let before = &html[..start];
        let mut window = before.len().saturating_sub(4000);
        while !before.is_char_boundary(window) {
            window -= 1;
        }
        let paragraph = pid_re
            .captures_iter(&before[window..])
            .last()
            .map(|cap| cap[1].to_string())
            .unwrap_or_default();
        let mut after_end = html.len().min(start + 2000);
        while !html.is_char_boundary(after_end) {
            after_end -= 1;
        }
        let after = &html[start..after_end];
        let caption = caption_re
            .captures(after)
            .map(|cap| meeting_data::plain_text(&cap[1]))
            .unwrap_or_default();
        let group_title = heading_re
            .captures_iter(before)
            .last()
            .map(|cap| meeting_data::plain_text(&cap[1]))
            .unwrap_or_default();
        let alt = ["alt", "title", "aria-label"]
            .iter()
            .map(|name| html_attr(attrs, name))
            .find(|v| !v.is_empty())
            .unwrap_or_default();
        let description = if !alt.is_empty() {
            alt.clone()
        } else {
            caption.clone()
        };
        let push = |kind: &str, url: &str, extra: Value, candidates: &mut Vec<Value>| {
            let mut value = json!({
                "kind": kind, "url": url, "poster": "", "title": description,
                "description": description, "caption": caption, "alt": alt,
                "paragraph": paragraph, "referenceText": "", "groupTitle": group_title,
                "occurrence": candidates.len() + 1, "sourceOrder": start,
            });
            if let (Some(object), Some(extra)) = (value.as_object_mut(), extra.as_object()) {
                object.extend(extra.clone());
            }
            candidates.push(value);
        };
        if tag == "img" {
            let mut sources: Vec<(i64, String)> = Vec::new();
            for (name, priority) in [
                ("data-img-large-src", 400),
                ("data-img-src", 300),
                ("data-src", 200),
                ("src", 100),
            ] {
                let raw = html_attr(attrs, name);
                if !raw.is_empty() {
                    sources.push((priority, raw));
                }
            }
            for name in ["data-img-srcset", "data-srcset", "srcset"] {
                for entry in html_attr(attrs, name).split(',') {
                    let mut pieces = entry.split_whitespace();
                    if let Some(url) = pieces.next() {
                        let width: i64 = pieces
                            .next()
                            .unwrap_or("")
                            .trim_end_matches('w')
                            .parse()
                            .unwrap_or(0);
                        sources.push((150 + width / 100, url.to_string()));
                    }
                }
            }
            sources.sort_by_key(|(priority, _)| *priority);
            if let Some((_, raw)) = sources.last() {
                let lower = raw.to_ascii_lowercase();
                if !lower.starts_with("data:")
                    && !lower.starts_with("javascript:")
                    && !["spacer", "pixel", "sprite", "logo", "icon", "thumbnail"]
                        .iter()
                        .any(|word| lower.contains(word))
                {
                    let url = absolute_url(raw, source_url);
                    push("image", &url, json!({}), &mut candidates);
                }
            }
        }
        let video_raw = ["data-video", "data-media"]
            .iter()
            .map(|name| html_attr(attrs, name))
            .find(|v| !v.is_empty())
            .unwrap_or_default();
        let mut video_emitted = false;
        if video_raw.to_ascii_lowercase().starts_with("webpubvid://") {
            let query = video_raw.split_once('?').map(|(_, q)| q).unwrap_or("");
            let (mut pub_code, mut issue, mut track, mut lang) =
                (String::new(), String::new(), 0i64, String::new());
            for pair in query.split('&') {
                if let Some((key, raw)) = pair.split_once('=') {
                    let value = percent_decode(raw);
                    match percent_decode(key).to_ascii_lowercase().as_str() {
                        "pub" => pub_code = value,
                        "publication" if pub_code.is_empty() => pub_code = value,
                        "issue" => issue = value,
                        "track" => track = value.parse().unwrap_or(0),
                        "langwritten" | "lang" => lang = value,
                        _ => {}
                    }
                }
            }
            if !pub_code.is_empty() && track > 0 {
                push(
                    "video",
                    "",
                    json!({"pub": pub_code, "issue": issue, "track": track,
                    "lang": lang, "jsonUrl": ""}),
                    &mut candidates,
                );
                video_emitted = true;
            }
        }
        let json_raw = ["data-jsonurl", "data-json-url"]
            .iter()
            .map(|name| html_attr(attrs, name))
            .find(|v| !v.is_empty())
            .unwrap_or_default();
        if !json_raw.is_empty() && !video_emitted {
            let url = absolute_url(&json_raw, source_url);
            push(
                "video",
                "",
                json!({"pub": "", "issue": "", "track": 0, "lang": "",
                "jsonUrl": url}),
                &mut candidates,
            );
        }
    }
    candidates
}

/// Get-StudyDetails header fields: book/documentId/chapter/subject/title.
fn parse_study_header(html: &str) -> (String, String, String, String, String) {
    let input_value = |id: &str| {
        regex::Regex::new(r"(?is)<input\b([^>]*)>")
            .unwrap()
            .captures_iter(html)
            .find(|cap| html_attr(&cap[1], "id") == id)
            .map(|cap| html_attr(&cap[1], "value"))
            .unwrap_or_default()
    };
    let mut book = meeting_data::plain_text(&input_value("documentDescription"));
    if book.is_empty() {
        book = regex::Regex::new(
            r#"(?is)<div\b[^>]*class="[^"]*\bcardLine2\b[^"]*"[^>]*>(.*?)</div>"#,
        )
        .unwrap()
        .captures(html)
        .map(|cap| meeting_data::plain_text(&cap[1]))
        .unwrap_or_default();
    }
    if book.is_empty() {
        book = regex::Regex::new(r"(?is)<meta\b([^>]*)>")
            .unwrap()
            .captures_iter(html)
            .find(|cap| {
                matches!(html_attr(&cap[1], "name").as_str(), "description")
                    || matches!(
                        html_attr(&cap[1], "property").as_str(),
                        "description" | "og:description"
                    )
            })
            .map(|cap| meeting_data::plain_text(&html_attr(&cap[1], "content")))
            .unwrap_or_default();
    }
    let document_id = [
        r#"(?is)href="[^"]*/d/[^/]+/[^/]+/(\d+)#p\d+[^"]*""#,
        r#"(?is)<a\b[^>]*href="[^"]*/d/[^/]+/[^/]+/(\d+)(?:[?#][^"]*)?"[^>]*class="[^"]*\bcardContainer\b"#,
        r"(?i)\bdocId-(\d+)\b",
        r#"(?is)<input\b[^>]*id="docId"[^>]*value="(\d+)""#,
    ].iter().find_map(|pattern| regex::Regex::new(pattern).unwrap()
        .captures(html).map(|cap| cap[1].to_string())).unwrap_or_default();
    let mut chapter = input_value("chapNo").trim().to_string();
    if chapter == "-1" {
        chapter.clear();
    }
    let context = regex::Regex::new(
        r#"(?is)<(?:p|div|span|h2)\b[^>]*class="[^"]*\bcontextTtl\b[^"]*"[^>]*>(.*?)</(?:p|div|span|h2)>"#)
        .unwrap().captures(html)
        .map(|cap| meeting_data::plain_text(&cap[1])).unwrap_or_default();
    let mut title = regex::Regex::new(r"(?is)<article\b.*?<h1\b[^>]*>(.*?)</h1>")
        .unwrap()
        .captures(html)
        .or_else(|| {
            regex::Regex::new(r"(?is)<h1\b[^>]*>(.*?)</h1>")
                .unwrap()
                .captures(html)
        })
        .map(|cap| meeting_data::plain_text(&cap[1]))
        .unwrap_or_default();
    if chapter.is_empty()
        && regex::Regex::new(r"(?i)^Seção\s+\d+")
            .unwrap()
            .is_match(&title)
    {
        chapter = title.clone();
        title.clear();
    }
    let mut subject = regex::Regex::new(r"^\s*(?:\d+\s*)+")
        .unwrap()
        .replace(&context, "")
        .trim()
        .to_string();
    if !chapter.is_empty() && subject.eq_ignore_ascii_case(&format!("capítulo {chapter}")) {
        chapter = subject.clone();
        subject.clear();
    }
    if !chapter.is_empty() && !subject.is_empty() && subject != chapter {
        let escaped = regex::escape(&chapter);
        subject = regex::Regex::new(&format!(r"(?i)\s+{escaped}\s*$"))
            .unwrap()
            .replace(&subject, "")
            .into_owned();
        subject = regex::Regex::new(&format!(r"(?i)^{escaped}\s+"))
            .unwrap()
            .replace(&subject, "")
            .trim()
            .to_string();
    }
    (book, document_id, chapter, subject, title)
}

/// Chapter illustration URLs: /wol/mp/ images in figures that are not the
/// print/flipbook edition (Get-StudyDetails primary-image scan).
fn chapter_image_urls(html: &str, source_url: &str) -> Vec<String> {
    let mut urls = Vec::new();
    let figure_re = regex::Regex::new(r"(?is)<figure\b([^>]*)>(.*?)</figure>").unwrap();
    let source_re =
        regex::Regex::new(r#"(?i)(?:data-img-large-src|data-img-src|\ssrc)\s*=\s*"([^"]+)""#)
            .unwrap();
    for figure in figure_re.captures_iter(html) {
        let mut head = figure[2].len().min(200);
        while !figure[2].is_char_boundary(head) {
            head -= 1;
        }
        let signature = format!("{} {}", &figure[1], &figure[2][..head]).to_ascii_lowercase();
        if ["flipbook", "gallery", "flip-page", "suppresszoom"]
            .iter()
            .any(|word| signature.contains(word))
        {
            continue;
        }
        for cap in source_re.captures_iter(&figure[2]) {
            let raw = decode_attr(&cap[1]);
            let lower = raw.to_ascii_lowercase();
            if lower.contains("/wol/mp/")
                && ![
                    "spacer",
                    "pixel",
                    "sprite",
                    "logo",
                    "icon",
                    "thumbnail",
                    "wp16",
                    "/2016/",
                ]
                .iter()
                .any(|word| lower.contains(word))
            {
                urls.push(absolute_url(&raw, source_url));
            }
        }
    }
    urls
}

/// One study material (Get-StudyDetails without the materials recursion):
/// header, ordered media as study-{part}[-{material}]-{m}.ext, primary image
/// (chapter illustration >= 12 KB, else CDN univ cover > 30 KB, else the
/// document og:image > 5 KB, else first media image, else the JW logo).
/// Network failure yields a stub with whatever identity the link carries.
async fn study_material(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    link: &str,
    part_number: i64,
    suffix: &str,
    rel: &str,
    profile: &Profile,
) -> Value {
    let base = format!("study-{part_number}{suffix}");
    let stub = |document_id: &str| {
        json!({
            "book": "", "chapter": "", "subject": "", "title": "", "sourceUrl": link,
            "documentId": document_id, "imagePath": "", "images": [], "media": [],
        })
    };
    let Some(html) = fetch(client, link).await else {
        let id = regex::Regex::new(r"/(?:d|pc)/(\d+)")
            .unwrap()
            .captures(link)
            .map(|cap| cap[1].to_string())
            .unwrap_or_default();
        return stub(&id);
    };
    let (book, document_id, chapter, subject, title) = parse_study_header(&html);
    let candidates = html_candidates(&html, link);
    let mut media = save_ordered_media(app, client, &candidates, &base, rel, link, profile).await;
    for item in &mut media {
        item["role"] = json!(if s(item, "type") == "video" {
            "study-video"
        } else {
            "study-image"
        });
    }
    let chapter_urls = chapter_image_urls(&html, link);
    let mut image_path = media
        .iter()
        .find(|item| {
            s(item, "type") == "image"
                && !s(item, "url").is_empty()
                && chapter_urls
                    .iter()
                    .any(|url| url == s(item, "canonicalUrl"))
                && cache_file_size(app, s(item, "url")) >= 12_000
        })
        .map(|item| s(item, "url").to_string())
        .unwrap_or_default();
    if image_path.is_empty() {
        let cover_id = regex::Regex::new(r"/(?:d|pc)/(\d+)")
            .unwrap()
            .captures(link)
            .map(|cap| cap[1].to_string())
            .filter(|id| !id.is_empty())
            .unwrap_or_else(|| document_id.clone());
        if !cover_id.is_empty() {
            for host in [
                "https://cms-imgp.jw-cdn.org/img/p",
                "https://assetsnffrgf-a.akamaihd.net/img/p",
            ] {
                let url = format!("{host}/{cover_id}/univ/art/{cover_id}_univ_cnt_1_lg.jpg");
                if let Some(saved) =
                    save_remote_image(app, client, &url, rel, &format!("{base}-cover")).await
                {
                    if cache_file_size(app, &saved) > 30_000 {
                        image_path = saved;
                        break;
                    }
                    if let Some(rest) = saved.strip_prefix("/cache/") {
                        let _ = tokio::fs::remove_file(app.root.join("cache").join(rest)).await;
                    }
                }
            }
        }
    }
    if image_path.is_empty() && !document_id.is_empty() {
        let doc_url = profile.document_url(&document_id);
        if let Some(doc_html) = fetch(client, &doc_url).await {
            if let Some(url) = first_image_uri(&doc_html) {
                if let Some(saved) =
                    save_remote_image(app, client, &url, rel, &format!("{base}-cover-og")).await
                {
                    if cache_file_size(app, &saved) > 5_000 {
                        image_path = saved;
                    }
                }
            }
        }
    }
    if image_path.is_empty() {
        image_path = media
            .iter()
            .find(|item| s(item, "type") == "image" && !s(item, "url").is_empty())
            .map(|item| s(item, "url").to_string())
            .unwrap_or_default();
    }
    if image_path.is_empty()
        && tokio::fs::try_exists(app.root.join("cache/shared/runtime/jw-logo.svg"))
            .await
            .unwrap_or(false)
    {
        image_path = "/cache/shared/runtime/jw-logo.svg".into();
    }
    // images[]: primary first, then the other media images (dedup by path,
    // skipping the media item the primary came from).
    let mut images: Vec<Value> = Vec::new();
    if !image_path.is_empty() {
        images.push(json!({
            "path": image_path, "sourceUrl": link, "title": title,
            "description": title, "caption": title, "groupTitle": book,
            "role": "study-image", "sourceOrder": 0, "sourcePosition": 0,
            "displayOrder": 0, "occurrence": 1,
        }));
    }
    let mut primary_skipped = false;
    for item in media
        .iter()
        .filter(|i| s(i, "type") == "image" && !s(i, "url").is_empty())
    {
        if !primary_skipped && s(item, "url") == image_path {
            primary_skipped = true;
            continue;
        }
        if images
            .iter()
            .any(|image| s(image, "path") == s(item, "url"))
        {
            continue;
        }
        images.push(json!({
            "path": s(item, "url"), "sourceUrl": s(item, "sourceUrl"),
            "canonicalUrl": s(item, "canonicalUrl"), "title": s(item, "title"),
            "description": s(item, "description"), "groupTitle": s(item, "groupTitle"),
            "paragraph": s(item, "paragraph"), "referenceText": s(item, "referenceText"),
            "caption": s(item, "caption"), "paragraphId": s(item, "paragraphId"),
            "role": "study-image", "sourceOrder": n(item, "sourceOrder"),
            "sourcePosition": n(item, "sourcePosition"),
            "displayOrder": n(item, "displayOrder"), "occurrence": n(item, "occurrence"),
        }));
    }
    let mut material = json!({
        "book": book, "chapter": chapter, "subject": subject, "title": title,
        "sourceUrl": link, "documentId": document_id, "imagePath": image_path,
        "images": images, "media": media,
    });
    let video = first_video(material["media"].as_array().unwrap())
        .map(|video| (s(video, "url").to_string(), s(video, "poster").to_string()));
    if let Some((url, poster)) = video {
        material["videoUrl"] = json!(url);
        material["videoPoster"] = json!(poster);
    }
    material
}

/// Get-StudyDetails: first /wol/pc/ link is the primary material, the rest
/// become materials[1..] (study-{part}-{k}-{m}); materials[0] mirrors the
/// primary without recursing.
async fn study_details(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    links: &[String],
    part_number: i64,
    rel: &str,
    profile: &Profile,
) -> Value {
    let mut primary = study_material(app, client, &links[0], part_number, "", rel, profile).await;
    let mut materials = vec![primary.clone()];
    for (index, link) in links.iter().enumerate().skip(1) {
        let mut secondary = study_material(
            app,
            client,
            link,
            part_number,
            &format!("-{}", index + 1),
            rel,
            profile,
        )
        .await;
        if s(&secondary, "book").is_empty() {
            secondary["book"] = primary["book"].clone();
        }
        materials.push(secondary);
    }
    if s(&primary, "title").is_empty() {
        if let Some(title) = materials
            .iter()
            .skip(1)
            .map(|material| s(material, "title"))
            .find(|title| !title.is_empty())
        {
            primary["title"] = json!(title);
        }
    }
    primary["materials"] = Value::Array(materials);
    primary
}

/// Date of an ISO week day; `None` for an invalid week (e.g. week 53
/// of a short year), like chrono's `from_isoywd_opt`.
fn iso_weekday(year: i64, week: i64, weekday: jiff::civil::Weekday) -> Option<jiff::civil::Date> {
    let year = i16::try_from(year).ok()?;
    let week = i8::try_from(week).ok()?;
    jiff::civil::ISOWeekDate::new(year, week, weekday)
        .ok()
        .map(|d| d.date())
}

/// Workbook issue (AAAAMM) from the ISO week's Monday; workbooks are
/// bimonthly, so an even month belongs to the previous odd month's issue.
fn workbook_issue(year: i64, week: i64) -> Option<String> {
    let monday = iso_weekday(year, week, jiff::civil::Weekday::Monday)?;
    let mut month = monday.month();
    if month % 2 == 0 {
        month -= 1;
    }
    Some(format!("{:04}{month:02}", monday.year()))
}

/// Percent-decode a URL completely (PS1 [uri]::UnescapeDataString), so an
/// encoded month like mar%C3%A7o becomes março before matching.
fn percent_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        let hex = |b: u8| (b as char).to_digit(16).map(|d| d as u8);
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let (Some(hi), Some(lo)) = (hex(bytes[i + 1]), hex(bytes[i + 2])) {
                out.push(hi * 16 + lo);
                i += 3;
                continue;
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).into_owned()
}

/// Edition link from the study ARTICLE (Meetings.ps1:354-360): first href
/// under the library prefix mentioning the Watchtower slug (a-sentinela /
/// the-watchtower). The listing is never consulted, so another week's
/// edition cannot leak in.
fn watchtower_issue_url(article: &str, profile: &Profile) -> Option<String> {
    let pattern = format!(
        r#"(?is)href="(/{}[^"]*(?:a-sentinela|the-watchtower)[^"]*)""#,
        regex::escape(&format!(
            "{}/library/{}/",
            profile.wol_path, profile.wol_library
        ))
    );
    let cap = regex::Regex::new(&pattern).unwrap().captures(article)?;
    Some(format!(
        "https://wol.jw.org{}",
        cap[1].replace("&amp;", "&")
    ))
}

/// Watchtower issue (AAAAMM) from the article's edition link, anchored to
/// /<slug>-AAAA/.../month at the very end: December meetings study the
/// October issue, so the week alone is wrong. Month names come from the
/// language profile (outubro / october).
fn watchtower_issue(article: &str, profile: &Profile) -> Option<String> {
    let decoded = percent_decode(&watchtower_issue_url(article, profile)?);
    let cap = regex::Regex::new(r"(?i)/(?:a-sentinela|the-watchtower)-(\d{4})/[^?#]*/([^/?#]+)/?$")
        .unwrap()
        .captures(&decoded)?;
    let month = profile.month_number(&cap[2])?;
    Some(format!("{}{month:02}", &cap[1]))
}

/// Real publication cover from the JWPUB package, mirroring
/// Save-PublicationCover (Covers.ps1): GETPUBMEDIALINKS -> outer zip ->
/// inner "contents" zip -> *_<written>_cvr image. Returns the /cache URL.
async fn jwpub_cover(
    app: &Arc<AppState>,
    pub_code: &str,
    issue: &str,
    profile: &Profile,
) -> Option<String> {
    if issue.len() != 6 || !issue.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    let folder = app.root.join("cache/shared/covers");
    tokio::fs::create_dir_all(&folder).await.ok()?;
    // PS naming: mwb has no pub segment, w does (same issue would collide).
    let name = if pub_code == "mwb" {
        format!("cover-{}-{issue}-jwpub.jpg", profile.code)
    } else {
        format!("cover-{}-{pub_code}-{issue}-jwpub.jpg", profile.code)
    };
    if let Ok(bytes) = tokio::fs::read(folder.join(&name)).await {
        if bytes.len() > 1024 && is_image(&bytes).is_some() {
            return Some(format!("/cache/shared/covers/{name}"));
        }
        let _ = tokio::fs::remove_file(folder.join(&name)).await;
    }
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(60))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .ok()?;
    let api = format!(
        "https://b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS?issue={issue}&output=json&pub={pub_code}&fileformat=JWPUB&alllangs=0&langwritten={}&txtCMSLang={}",
        profile.written_language, profile.written_language
    );
    let api_response = client
        .get(&api)
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?;
    if !is_allowed_jw_url(api_response.url()) {
        return None;
    }
    let text = api_response.text().await.ok()?;
    let response: Value = serde_json::from_str(&text).ok()?;
    let package_url =
        response["files"][&profile.written_language]["JWPUB"][0]["file"]["url"].as_str()?;
    if !is_allowed_jw_url_str(package_url) {
        return None;
    }
    let mut response = client
        .get(package_url)
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?;
    if !is_allowed_jw_url(response.url()) {
        return None;
    }
    if response
        .content_length()
        .is_some_and(|len| len > 512 * 1024 * 1024)
    {
        return None;
    }
    let mut package: Vec<u8> = Vec::new();
    while let Some(chunk) = response.chunk().await.ok()? {
        package.extend_from_slice(&chunk);
        if package.len() > 512 * 1024 * 1024 {
            return None;
        }
    }
    // Zip extraction is CPU work on up to ~512 MB: keep it off the runtime.
    let written = profile.written_language.clone();
    let cover = tokio::task::spawn_blocking(move || extract_jwpub_cover(package, &written))
        .await
        .ok()??;
    if cover.len() <= 1024 || is_image(&cover).is_none() {
        return None;
    }
    let part = folder.join(format!(
        "{name}.part-{}-{}",
        std::process::id(),
        ASSET_PART.fetch_add(1, Ordering::SeqCst)
    ));
    tokio::fs::write(&part, &cover).await.ok()?;
    if tokio::fs::rename(&part, folder.join(&name)).await.is_err() {
        let _ = tokio::fs::remove_file(&part).await;
        return None;
    }
    Some(format!("/cache/shared/covers/{name}"))
}

/// Outer zip holds a "contents" entry that is itself a zip; the cover is
/// the *_T_cvr image inside, with the PS cover|cvr fallback pattern.
fn extract_jwpub_cover(package: Vec<u8>, written: &str) -> Option<Vec<u8>> {
    let mut outer = zip::ZipArchive::new(std::io::Cursor::new(package)).ok()?;
    let mut contents = Vec::new();
    {
        let mut entry = outer.by_name("contents").ok()?;
        if entry.size() > 512 * 1024 * 1024 {
            return None;
        }
        entry.read_to_end(&mut contents).ok()?;
    }
    let mut inner = zip::ZipArchive::new(std::io::Cursor::new(contents)).ok()?;
    let primary = regex::Regex::new(&format!(
        r"(?i)_{}_cvr\.(jpg|jpeg|png)$",
        regex::escape(&written.to_lowercase())
    ))
    .unwrap();
    let fallback =
        regex::Regex::new(r"(?i)(?:^|[_/])(?:cover|cvr)(?:[_./]|$).*\.(jpg|jpeg|png)$").unwrap();
    let mut fallback_index = None;
    for index in 0..inner.len() {
        let entry_name = inner.by_index(index).ok()?.name().ok()?.into_owned();
        if primary.is_match(&entry_name) {
            return read_zip_entry(&mut inner, index);
        }
        if fallback_index.is_none() && fallback.is_match(&entry_name) {
            fallback_index = Some(index);
        }
    }
    read_zip_entry(&mut inner, fallback_index?)
}

fn read_zip_entry(
    archive: &mut zip::ZipArchive<std::io::Cursor<Vec<u8>>>,
    index: usize,
) -> Option<Vec<u8>> {
    let mut entry = archive.by_index(index).ok()?;
    if entry.size() > 16 * 1024 * 1024 {
        return None;
    }
    let mut bytes = Vec::new();
    entry.read_to_end(&mut bytes).ok()?;
    Some(bytes)
}

/// settings.coverSourceMidweek/Weekend, falling back to the legacy
/// settings.coverSource, then "publication" (Covers.ps1 Get-CoverSource).
fn cover_source(settings: &Value, kind: &str) -> String {
    let field = if kind == "weekend" {
        "coverSourceWeekend"
    } else {
        "coverSourceMidweek"
    };
    for key in [field, "coverSource"] {
        if let Some(value) = settings[key].as_str() {
            if value == "publication" || value == "banner" {
                return value.to_string();
            }
        }
    }
    "publication".to_string()
}

async fn save_cover(app: &Arc<AppState>, name: &str, bytes: &[u8]) -> Option<String> {
    let folder = app.root.join("cache/shared/covers");
    tokio::fs::create_dir_all(&folder).await.ok()?;
    let part = folder.join(format!(
        "{name}.part-{}-{}",
        std::process::id(),
        ASSET_PART.fetch_add(1, Ordering::SeqCst)
    ));
    tokio::fs::write(&part, bytes).await.ok()?;
    if tokio::fs::rename(&part, folder.join(name)).await.is_err() {
        let _ = tokio::fs::remove_file(&part).await;
        return None;
    }
    Some(format!("/cache/shared/covers/{name}"))
}

async fn cached_cover(app: &Arc<AppState>, stem: &str, min_bytes: usize) -> Option<String> {
    let folder = app.root.join("cache/shared/covers");
    for ext in ["jpg", "png", "webp"] {
        let name = format!("{stem}.{ext}");
        if let Ok(bytes) = tokio::fs::read(folder.join(&name)).await {
            if bytes.len() > min_bytes && is_image(&bytes).is_some() {
                return Some(format!("/cache/shared/covers/{name}"));
            }
        }
    }
    None
}

/// Week banner (Covers.ps1 Save-WeeklyBannerCover): the article document's
/// univ art; payloads up to 30 KB are the CDN placeholder, cached or fresh.
async fn banner_cover(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    doc_id: &str,
    kind: &str,
    profile: &Profile,
) -> Option<String> {
    if doc_id.is_empty() || !doc_id.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    if let Some(cover) = cached_cover(
        app,
        &format!("cover-{}-{kind}-{doc_id}", profile.code),
        30_000,
    )
    .await
    {
        return Some(cover);
    }
    for host in [
        "https://cms-imgp.jw-cdn.org/img/p",
        "https://assetsnffrgf-a.akamaihd.net/img/p",
    ] {
        let url = format!("{host}/{doc_id}/univ/art/{doc_id}_univ_cnt_1_lg.jpg");
        let Ok(response) = client.get(&url).send().await else {
            continue;
        };
        let Ok(response) = response.error_for_status() else {
            continue;
        };
        let Ok(bytes) = response.bytes().await else {
            continue;
        };
        let Some(ext) = is_image(&bytes) else {
            continue;
        };
        if bytes.len() <= 30_000 || bytes.len() > 16 * 1024 * 1024 {
            continue;
        }
        if let Some(cover) = save_cover(
            app,
            &format!("cover-{}-{kind}-{doc_id}.{ext}", profile.code),
            &bytes,
        )
        .await
        {
            return Some(cover);
        }
    }
    None
}

/// Best image URI in a page, simplified Get-FirstImageUri (MeetingData.ps1):
/// data-img-large-src wins, size breaks ties, og:image only as last resort.
fn first_image_uri(html: &str) -> Option<String> {
    let attr = |attrs: &str, name: &str| {
        regex::Regex::new(&format!(r#"(?i)\b{name}\s*=\s*"([^"]*)""#))
            .unwrap()
            .captures(attrs)
            .map(|cap| cap[1].replace("&amp;", "&"))
    };
    let mut best: Option<(i64, String)> = None;
    for (order, tag) in regex::Regex::new(r"(?is)<img\b([^>]*)>")
        .unwrap()
        .captures_iter(html)
        .enumerate()
    {
        let attrs = &tag[1];
        let width: i64 = attr(attrs, "width")
            .and_then(|v| v.parse().ok())
            .unwrap_or(0);
        let height: i64 = attr(attrs, "height")
            .and_then(|v| v.parse().ok())
            .unwrap_or(0);
        for (name, priority) in [
            ("data-img-large-src", 400_000_000i64),
            ("data-img-src", 300_000_000),
            ("data-src", 200_000_000),
            ("src", 100_000_000),
        ] {
            let Some(uri) = attr(attrs, name) else {
                continue;
            };
            let lower = uri.to_lowercase();
            if lower.starts_with("data:")
                || lower.starts_with("javascript:")
                || ["spacer", "pixel", "sprite", "logo", "icon", "thumbnail"]
                    .iter()
                    .any(|word| lower.contains(word))
            {
                continue;
            }
            let bonus = if width >= 900 && height >= 400 {
                100_000_000
            } else {
                0
            };
            let score = priority + width * height.max(1) + bonus - order as i64;
            if best.as_ref().is_none_or(|(top, _)| score > *top) {
                let uri = if let Some(path) = uri.strip_prefix('/') {
                    format!("https://wol.jw.org/{path}")
                } else {
                    uri
                };
                best = Some((score, uri));
            }
        }
    }
    if let Some((_, uri)) = best {
        return Some(uri);
    }
    regex::Regex::new(
        r#"(?i)<meta[^>]+(?:property|name)="(?:og:image|twitter:image)"[^>]+content="([^"]+)""#,
    )
    .unwrap()
    .captures(html)
    .or_else(|| {
        regex::Regex::new(
            r#"(?i)<meta[^>]+content="([^"]+)"[^>]+(?:property|name)="(?:og:image|twitter:image)""#,
        )
        .unwrap()
        .captures(html)
    })
    .map(|cap| cap[1].replace("&amp;", "&"))
}

/// First image of the linked edition page (Meetings.ps1:379-383), used when
/// there is no issue identity or the JWPUB cover failed.
async fn edition_cover(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    article: &str,
    doc_id: &str,
    profile: &Profile,
) -> Option<String> {
    if doc_id.is_empty() || !doc_id.bytes().all(|b| b.is_ascii_digit()) {
        return None;
    }
    if let Some(cover) = cached_cover(
        app,
        &format!("cover-watchtower-{}-{doc_id}", profile.code),
        1024,
    )
    .await
    {
        return Some(cover);
    }
    let issue_html = fetch(client, &watchtower_issue_url(article, profile)?).await?;
    let url = first_image_uri(&issue_html)?;
    let allowed = [
        "https://wol.jw.org/",
        "https://www.jw.org/",
        "https://cms-imgp.jw-cdn.org/",
        "https://assetsnffrgf-a.akamaihd.net/",
        "https://b.jw-cdn.org/",
    ]
    .iter()
    .any(|host| url.starts_with(host));
    if !allowed {
        return None;
    }
    let bytes = client
        .get(&url)
        .send()
        .await
        .ok()?
        .error_for_status()
        .ok()?
        .bytes()
        .await
        .ok()?;
    let ext = is_image(&bytes)?;
    if bytes.len() <= 1024 || bytes.len() > 16 * 1024 * 1024 {
        return None;
    }
    save_cover(
        app,
        &format!("cover-watchtower-{}-{doc_id}.{ext}", profile.code),
        &bytes,
    )
    .await
}

/// Cover chains, mirroring PowerShell (Meetings.ps1:362-385,429-432;
/// Covers.ps1 Get-PublicationInfo): publication = JWPUB -> edition image
/// (weekend) -> first article image, never univ/og/song poster; banner =
/// univ (>30 KB) -> JWPUB -> edition image -> first article image. A
/// weekend without an issue identity never borrows the workbook issue.
#[allow(clippy::too_many_arguments)]
async fn download_cover(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    article: &str,
    doc_id: &str,
    kind: &str,
    year: i64,
    week: i64,
    first_image: &str,
    cover_source: &str,
    profile: &Profile,
) -> String {
    let (pub_code, issue) = if kind == "weekend" {
        ("w", watchtower_issue(article, profile))
    } else {
        ("mwb", workbook_issue(year, week))
    };
    if cover_source == "banner" {
        if let Some(cover) = banner_cover(app, client, doc_id, kind, profile).await {
            return cover;
        }
    }
    if let Some(issue) = issue {
        if let Some(cover) = jwpub_cover(app, pub_code, &issue, profile).await {
            return cover;
        }
    }
    if kind == "weekend" {
        if let Some(cover) = edition_cover(app, client, article, doc_id, profile).await {
            return cover;
        }
    }
    first_image.to_string()
}

fn valid_official_asset(name: &str, bytes: &[u8]) -> bool {
    if name.ends_with(".woff") {
        bytes.starts_with(b"wOFF")
    } else {
        // SVG image signature (FilePayload.ps1): optional XML prolog, an
        // <svg> root and no script.
        let text = String::from_utf8_lossy(bytes);
        let text = text.trim_start_matches(['\u{feff}', ' ', '\t', '\r', '\n']);
        let lower = text.to_lowercase();
        (lower.starts_with("<svg") || (lower.starts_with("<?xml") && lower.contains("<svg")))
            && !lower.contains("<script")
    }
}

/// Ensure-OfficialVisualAssets (Covers.ps1:201-204): official icon font and
/// logo into cache/shared/runtime, only when absent/invalid. The jw source
/// host is https://www.jw.org (SourceRegistry.ps1). Errors never fail or
/// block the refresh; the overlay falls back without the font.
async fn ensure_official_visual_assets(app: &Arc<AppState>, client: &reqwest::Client) {
    let folder = app.root.join("cache/shared/runtime");
    if tokio::fs::create_dir_all(&folder).await.is_err() {
        return;
    }
    tokio::join!(
        ensure_official_asset(
            &folder,
            client,
            "jw-icons-all-ad2eb6a.woff",
            "https://www.jw.org/assets/ct/28ada02fb0/fonts/jw-icons-all-ad2eb6a.woff"
        ),
        ensure_official_asset(
            &folder,
            client,
            "jw-logo.svg",
            "https://www.jw.org/assets/ct/28ada02fb0/images/siteLogo-jworg-medium.svg"
        )
    );
}

async fn ensure_official_asset(
    folder: &std::path::Path,
    client: &reqwest::Client,
    name: &str,
    url: &str,
) {
    let path = folder.join(name);
    if let Ok(bytes) = tokio::fs::read(&path).await {
        if valid_official_asset(name, &bytes) {
            return;
        }
        let _ = tokio::fs::remove_file(&path).await;
    }
    let Ok(response) = client.get(url).send().await else {
        return;
    };
    let Ok(mut response) = response.error_for_status() else {
        return;
    };
    if response
        .content_length()
        .is_some_and(|len| len > 16 * 1024 * 1024)
    {
        return;
    }
    let mut bytes: Vec<u8> = Vec::new();
    let mut failed = false;
    loop {
        match response.chunk().await {
            Ok(Some(chunk)) => {
                bytes.extend_from_slice(&chunk);
                if bytes.len() > 16 * 1024 * 1024 {
                    failed = true;
                    break;
                }
            }
            Ok(None) => break,
            Err(_) => {
                failed = true;
                break;
            }
        }
    }
    if failed || !valid_official_asset(name, &bytes) {
        return;
    }
    let part = folder.join(format!(
        "{name}.part-{}",
        ASSET_PART.fetch_add(1, Ordering::SeqCst)
    ));
    if tokio::fs::write(&part, &bytes).await.is_ok()
        && tokio::fs::rename(&part, &path).await.is_ok()
    {
        return;
    }
    let _ = tokio::fs::remove_file(&part).await;
}

/// One Add-OfficialMediaItem call (Media.ps1 Get-OfficialMediaLibrary).
struct LibraryItem {
    source_id: String,
    title: String,
    url: String,
    kind: &'static str,
    poster: String,
    part_id: String,
    material_id: String,
    document_id: String,
    role: String,
    source_url: String,
    canonical: String,
    order: i64,
    warning: String,
    paragraph: String,
    description: String,
    group_title: String,
    reference: String,
    context: Value,
    occurrence: i64,
    duration: f64,
    number: i64,
}

impl LibraryItem {
    fn new(source_id: String, title: String, url: String, kind: &'static str) -> Self {
        Self {
            source_id,
            title,
            url,
            kind,
            poster: String::new(),
            part_id: String::new(),
            material_id: String::new(),
            document_id: String::new(),
            role: "illustration".into(),
            source_url: String::new(),
            canonical: String::new(),
            order: i64::MAX,
            warning: String::new(),
            paragraph: String::new(),
            description: String::new(),
            group_title: String::new(),
            reference: String::new(),
            context: json!({}),
            occurrence: 0,
            duration: 0.0,
            number: 0,
        }
    }
}

struct LibraryBuilder<'a> {
    app: &'a Arc<AppState>,
    client: &'a reqwest::Client,
    rel: String,
    fetched_at: String,
    items: Vec<Value>,
    seen: std::collections::HashSet<String>,
    // Downloaded-media sidecars indexed once per refresh, not per item.
    local_media: crate::download::LocalMediaIndex,
}

impl LibraryBuilder<'_> {
    /// Add-OfficialMediaItem: dedupe by canonical/url (songs by id, so every
    /// occurrence stays), retry image/poster downloads as
    /// official-{safe-id}[-poster].ext (Save-OfficialImageToCache), caption
    /// stays empty (the legend lives in description).
    async fn add(&mut self, item: LibraryItem) {
        let dedupe_value = if !item.canonical.is_empty() {
            &item.canonical
        } else if !item.url.is_empty() {
            &item.url
        } else {
            &item.source_id
        };
        let dedupe_key = if item.role == "song" {
            format!("song|{}", item.source_id)
        } else {
            format!("media|{}|{}", item.kind, dedupe_value.to_ascii_lowercase())
        };
        if item.source_id.is_empty() || !self.seen.insert(dedupe_key) {
            return;
        }
        let mut warning = item.warning.clone();
        let mut url = item.url.clone();
        let mut poster = item.poster.clone();
        let download_url = if item.canonical.starts_with("https://") {
            item.canonical.clone()
        } else if url.starts_with("https://") {
            url.clone()
        } else {
            String::new()
        };
        if item.kind == "image" && !download_url.is_empty() && !url.starts_with("/cache/") {
            match save_remote_image(
                self.app,
                self.client,
                &download_url,
                &self.rel,
                &format!("official-{}", safe_id(&item.source_id)),
            )
            .await
            {
                Some(saved) => url = saved,
                None => {
                    url = String::new();
                    if warning.is_empty() {
                        warning = "Arquivo oficial ausente no cache. Atualize a reunião para baixá-lo novamente.".into();
                    }
                }
            }
        }
        if poster.starts_with("https://") {
            poster = save_remote_image(
                self.app,
                self.client,
                &poster,
                &self.rel,
                &format!("official-{}-poster", safe_id(&item.source_id)),
            )
            .await
            .unwrap_or_default();
        }
        if url.is_empty() && warning.is_empty() && download_url.is_empty() && poster.is_empty() {
            return;
        }
        let ctx = &item.context;
        let paragraph = if !item.paragraph.is_empty() {
            item.paragraph.clone()
        } else if !s(ctx, "paragraphId").is_empty() {
            s(ctx, "paragraphId").into()
        } else {
            s(ctx, "paragraph").into()
        };
        let description = if !item.description.is_empty() {
            item.description.clone()
        } else if !s(ctx, "description").is_empty() {
            s(ctx, "description").into()
        } else {
            s(ctx, "caption").into()
        };
        let group_title = if !item.group_title.is_empty() {
            item.group_title.clone()
        } else {
            s(ctx, "groupTitle").into()
        };
        let occurrence = if item.occurrence > 0 {
            item.occurrence
        } else {
            n(ctx, "occurrence")
        };
        let source_position = if ctx.get("sourcePosition").is_some() {
            n(ctx, "sourcePosition")
        } else if ctx.get("sourceOrder").is_some() {
            n(ctx, "sourceOrder")
        } else {
            item.order
        };
        let canonical = if !item.canonical.is_empty() {
            item.canonical.clone()
        } else if !item.url.is_empty() && !item.url.starts_with("/cache/") {
            item.url.clone()
        } else {
            String::new()
        };
        let available = !url.is_empty() || (item.kind == "video" && !item.url.is_empty());
        // A downloaded copy wins over streaming: expose it so the panel
        // preview and play use the local file (url stays the online
        // canonical for the download queue and dedupe).
        let local_url = if item.kind == "video" {
            self.local_media
                .local_media_for(
                    &self.app.root,
                    &[&url, &canonical, &download_url],
                    &format!("official-{}", item.source_id),
                )
                .unwrap_or_default()
        } else {
            String::new()
        };
        let downloaded = !local_url.is_empty();
        let playback_url = if local_url.is_empty() {
            url.clone()
        } else {
            local_url.clone()
        };
        self.items.push(json!({
            "id": format!("official-{}", item.source_id), "type": item.kind,
            "source": "official", "url": url,
            "poster": if !poster.is_empty() { poster }
                else if item.kind == "image" { url.clone() } else { String::new() },
            "title": item.title, "duration": item.duration.max(0.0),
            "sortOrder": self.items.len(), "sourceId": item.source_id,
            "partId": item.part_id, "materialId": item.material_id,
            "documentId": item.document_id, "paragraph": paragraph,
            "description": description, "groupTitle": group_title,
            "referenceText": item.reference,
            "collectionTitle": s(ctx, "collectionTitle"),
            "meetingType": s(ctx, "meetingType"),
            "sectionKey": s(ctx, "sectionKey"), "sectionTitle": s(ctx, "sectionTitle"),
            "partNumber": n(ctx, "partNumber"), "partTitle": s(ctx, "partTitle"),
            "publicationTitle": s(ctx, "publicationTitle"),
            "bookTitle": s(ctx, "bookTitle"), "materialTitle": s(ctx, "materialTitle"),
            "materialKind": s(ctx, "materialKind"), "materialIndex": n(ctx, "materialIndex"),
            "groupId": s(ctx, "groupId"), "groupOrder": n(ctx, "groupOrder"),
            "caption": s(ctx, "caption"), "paragraphId": paragraph,
            "sourcePosition": source_position, "displayOrder": self.items.len(),
            "occurrence": occurrence, "role": item.role, "number": item.number,
            "editorialOrder": item.order, "sourceOrder": item.order,
            "available": available, "warning": warning,
            "sourceUrl": item.source_url, "canonicalUrl": canonical,
            "localUrl": local_url, "playbackUrl": playback_url,
            "downloaded": downloaded,
            "resolvedAt": self.fetched_at, "resolverVersion": "",
        }));
    }
}

fn arr(value: &Value) -> Vec<Value> {
    value.as_array().cloned().unwrap_or_default()
}
fn first_non_empty<'a>(values: &[&'a str]) -> &'a str {
    values.iter().copied().find(|v| !v.is_empty()).unwrap_or("")
}

/// Get-OfficialMediaLibrary: study materials, part media, one song item per
/// occurrence, Watchtower article media and cover, sorted editorially.
async fn official_media_library(
    app: &Arc<AppState>,
    client: &reqwest::Client,
    meeting: &Value,
    kind: &str,
    year: i64,
    week: i64,
    profile: &Profile,
) -> Vec<Value> {
    let publication_title = first_non_empty(&[
        s(&meeting["publication"], "title"),
        s(&meeting["publication"], "period"),
    ])
    .to_string();
    let collection_title = if kind == "weekend" {
        profile.watchtower_name.clone()
    } else {
        publication_title.clone()
    };
    let mut lib = LibraryBuilder {
        app,
        client,
        rel: format!("cache/weeks/week-{year}-{week:02}/{}/{kind}", profile.code),
        fetched_at: s(meeting, "fetchedAt").to_string(),
        items: Vec::new(),
        seen: std::collections::HashSet::new(),
        local_media: crate::download::LocalMediaIndex::build(&app.root),
    };
    let watchtower = &meeting["watchtower"];
    let watchtower_media = arr(&watchtower["media"]);
    let watchtower_images = arr(&watchtower["images"])
        .iter()
        .filter(|image| !s(image, "path").is_empty() || !s(image, "url").is_empty())
        .count();

    for part in arr(&meeting["program"]) {
        let part_id = s(&part, "id").to_string();
        let title = s(&part, "title").to_string();
        let study = &part["study"];
        let document_id = s(study, "documentId").to_string();
        let source_url =
            first_non_empty(&[s(study, "sourceUrl"), s(meeting, "sourceUrl")]).to_string();
        let mut part_media = arr(&part["media"]);
        let materials = arr(&study["materials"]);
        let has_materials = !materials.is_empty();
        let mut study_keys: std::collections::HashSet<String> = std::collections::HashSet::new();
        let part_base = if part.get("editorialOrder").is_some() {
            n(&part, "editorialOrder")
        } else if part.get("sourceOrder").is_some() {
            n(&part, "sourceOrder")
        } else {
            n(&part, "number") * 100_000
        };
        let part_context = json!({
            "collectionTitle": collection_title, "meetingType": kind,
            "sectionKey": s(&part, "sectionKey"), "sectionTitle": s(&part, "section"),
            "partNumber": n(&part, "number"), "partTitle": title,
            "publicationTitle": publication_title,
        });
        if has_materials {
            for (index, material) in materials.iter().enumerate() {
                let k = index + 1;
                let material_id = format!("{part_id}-material-{k}");
                let mut material_title = [
                    s(material, "book"),
                    s(material, "chapter"),
                    s(material, "subject"),
                    s(material, "title"),
                ]
                .into_iter()
                .filter(|v| !v.is_empty())
                .collect::<Vec<_>>()
                .join(" - ");
                if material_title.is_empty() {
                    material_title = title.clone();
                }
                let subject = s(material, "subject").to_ascii_lowercase();
                let material_kind = if subject.contains("hist") || subject.contains("story") {
                    "story"
                } else if !s(material, "chapter").is_empty() {
                    "chapter"
                } else if !s(material, "title").is_empty() {
                    "article"
                } else {
                    "material"
                };
                let context = json!({
                    "collectionTitle": collection_title, "meetingType": kind,
                    "sectionKey": s(&part, "sectionKey"), "sectionTitle": s(&part, "section"),
                    "partNumber": n(&part, "number"), "partTitle": title,
                    "publicationTitle": publication_title,
                    "bookTitle": s(material, "book"), "materialTitle": material_title,
                    "materialKind": material_kind, "materialIndex": k,
                    "groupId": material_id, "groupTitle": material_title, "groupOrder": k,
                });
                let material_url =
                    first_non_empty(&[s(material, "sourceUrl"), &source_url]).to_string();
                let mut material_images = arr(&material["images"]);
                if material_images.is_empty() && !s(material, "imagePath").is_empty() {
                    material_images = vec![json!({"imagePath": s(material, "imagePath"),
                        "sourceUrl": material_url})];
                }
                for (image_index, image) in material_images.iter().enumerate() {
                    let m = image_index + 1;
                    let url = first_non_empty(&[
                        s(image, "path"),
                        s(image, "imagePath"),
                        s(image, "url"),
                    ])
                    .to_string();
                    if url.is_empty() {
                        continue;
                    }
                    study_keys.insert(url.clone());
                    if !s(image, "canonicalUrl").is_empty() {
                        study_keys.insert(s(image, "canonicalUrl").to_string());
                    }
                    let image_title = first_non_empty(&[
                        s(image, "title"),
                        s(image, "caption"),
                        s(image, "description"),
                        &material_title,
                    ]);
                    let mut item = LibraryItem::new(
                        format!("{material_id}:image:{m}"),
                        image_title.into(),
                        url,
                        "image",
                    );
                    item.part_id = part_id.clone();
                    item.material_id = material_id.clone();
                    item.document_id = s(material, "documentId").into();
                    item.role = "study-image".into();
                    item.source_url = material_url.clone();
                    item.canonical = s(image, "canonicalUrl").into();
                    item.order = part_base + (index as i64) * 10_000 + m as i64;
                    item.paragraph = s(image, "paragraph").into();
                    item.description = first_non_empty(&[
                        s(image, "description"),
                        s(image, "caption"),
                        s(image, "alt"),
                    ])
                    .into();
                    item.group_title = material_title.clone();
                    item.reference = s(image, "referenceText").into();
                    item.context = context.clone();
                    item.occurrence = m as i64;
                    lib.add(item).await;
                }
                let mut video_index = 0i64;
                for media_item in arr(&material["media"]) {
                    if s(&media_item, "type") != "video" {
                        continue;
                    }
                    video_index += 1;
                    if !s(&media_item, "url").is_empty() {
                        study_keys.insert(s(&media_item, "url").to_string());
                    }
                    if !s(&media_item, "canonicalUrl").is_empty() {
                        study_keys.insert(s(&media_item, "canonicalUrl").to_string());
                    }
                    let video_title = first_non_empty(&[
                        s(&media_item, "title"),
                        s(&media_item, "description"),
                        &material_title,
                    ]);
                    let mut item = LibraryItem::new(
                        format!("{material_id}:video:{video_index}"),
                        video_title.into(),
                        s(&media_item, "url").into(),
                        "video",
                    );
                    item.poster = s(&media_item, "poster").into();
                    item.part_id = part_id.clone();
                    item.material_id = material_id.clone();
                    item.document_id = s(material, "documentId").into();
                    item.role = "study-video".into();
                    item.source_url = material_url.clone();
                    item.canonical = s(&media_item, "canonicalUrl").into();
                    item.order = part_base + (index as i64) * 10_000 + 5_000 + video_index;
                    item.paragraph = s(&media_item, "paragraph").into();
                    item.description = first_non_empty(&[
                        s(&media_item, "description"),
                        s(&media_item, "caption"),
                    ])
                    .into();
                    item.group_title = material_title.clone();
                    item.reference = s(&media_item, "referenceText").into();
                    item.context = context.clone();
                    item.occurrence = video_index;
                    item.warning = s(&media_item, "warning").into();
                    lib.add(item).await;
                }
                if !s(material, "videoUrl").is_empty() && video_index == 0 {
                    let mut item = LibraryItem::new(
                        format!("{material_id}:video"),
                        material_title.clone(),
                        s(material, "videoUrl").into(),
                        "video",
                    );
                    item.poster = s(material, "videoPoster").into();
                    item.part_id = part_id.clone();
                    item.material_id = material_id.clone();
                    item.document_id = s(material, "documentId").into();
                    item.role = "study-video".into();
                    item.source_url = material_url.clone();
                    item.order = part_base + (index as i64) * 10_000 + 5_000;
                    item.group_title = material_title.clone();
                    item.context = context.clone();
                    item.occurrence = 1;
                    lib.add(item).await;
                }
            }
            part_media.retain(|item| !s(item, "role").starts_with("study-"));
        }
        if part_id.ends_with("-study")
            && part_id.starts_with("weekend")
            && !watchtower_media.is_empty()
        {
            part_media.clear();
        }
        let mut media_index = 0i64;
        for part_item in &part_media {
            media_index += 1;
            let is_video = s(part_item, "type") == "video" || s(part_item, "kind") == "video";
            let url = first_non_empty(&[
                s(part_item, "url"),
                s(part_item, "path"),
                s(part_item, "imagePath"),
                s(part_item, "videoUrl"),
            ])
            .to_string();
            if url.is_empty() && s(part_item, "warning").is_empty() {
                continue;
            }
            let canonical = s(part_item, "canonicalUrl");
            if has_materials
                && (study_keys.contains(&url)
                    || (!canonical.is_empty() && study_keys.contains(canonical)))
            {
                continue;
            }
            let item_title =
                first_non_empty(&[s(part_item, "title"), s(part_item, "description"), &title]);
            let mut item = LibraryItem::new(
                format!("{part_id}:media:{media_index}"),
                item_title.into(),
                url,
                if is_video { "video" } else { "image" },
            );
            item.poster =
                first_non_empty(&[s(part_item, "poster"), s(part_item, "videoPoster")]).into();
            item.part_id = part_id.clone();
            item.document_id = document_id.clone();
            item.role = if is_video {
                "video".into()
            } else {
                "illustration".into()
            };
            item.source_url =
                first_non_empty(&[s(part_item, "sourceUrl"), s(part_item, "source")]).into();
            item.canonical = canonical.into();
            item.order = if part_item.get("sourceOrder").is_some() {
                n(part_item, "sourceOrder")
            } else {
                i64::MAX
            };
            item.paragraph = s(part_item, "paragraph").into();
            item.description =
                first_non_empty(&[s(part_item, "description"), s(part_item, "alt")]).into();
            item.group_title =
                first_non_empty(&[s(part_item, "groupTitle"), s(part_item, "collectionTitle")])
                    .into();
            item.reference = s(part_item, "referenceText").into();
            item.context = part_context.clone();
            item.occurrence = media_index;
            item.warning = s(part_item, "warning").into();
            lib.add(item).await;
        }
        if media_index == 0
            && !has_materials
            && !(part_id.ends_with("study") && watchtower_images > 0)
        {
            let fallback = first_non_empty(&[s(study, "imagePath"), s(&part, "imagePath")]);
            if !fallback.is_empty() {
                let mut item = LibraryItem::new(
                    format!("{part_id}:image"),
                    title.clone(),
                    fallback.into(),
                    "image",
                );
                item.part_id = part_id.clone();
                item.document_id = document_id.clone();
                item.source_url = source_url.clone();
                item.context = part_context.clone();
                item.occurrence = 1;
                lib.add(item).await;
            }
        }
    }

    // Songs: opening + program + Watchtower, one item per occurrence.
    // The midweek opening song repeats as songs[0] — list it once. A
    // Watchtower song sharing the informed opening's number stays (it is
    // sung again in the middle of the weekend meeting).
    let mut song_records: Vec<Value> = Vec::new();
    let opening_number = n(&meeting["openingSong"], "number");
    if meeting["openingSong"].is_object() {
        song_records.push(meeting["openingSong"].clone());
    }
    song_records.extend(
        arr(&meeting["songs"])
            .into_iter()
            .enumerate()
            .filter(|(index, song)| {
                !(*index == 0 && opening_number > 0 && n(song, "number") == opening_number)
            })
            .map(|(_, song)| song),
    );
    song_records.extend(arr(&watchtower["songs"]));
    for (index, song) in song_records.iter().enumerate() {
        let number = n(song, "number");
        let url = first_non_empty(&[s(song, "videoUrl"), s(song, "url")]);
        if number <= 0 || url.is_empty() {
            continue;
        }
        let occurrence = if song.get("occurrence").is_some() {
            n(song, "occurrence")
        } else {
            index as i64 + 1
        };
        let order = if song.get("sourceOrder").is_some() {
            n(song, "sourceOrder")
        } else {
            2_100_000_000 + occurrence
        };
        let song_title =
            crate::timeline::song_display_title(&profile.song_label, number, s(song, "title"));
        let mut item = LibraryItem::new(
            format!("song:{occurrence}:{number}"),
            song_title,
            url.into(),
            "video",
        );
        item.number = number;
        item.poster = first_non_empty(&[s(song, "videoPoster"), s(song, "poster")]).into();
        item.part_id = "songs".into();
        item.role = "song".into();
        item.source_url = s(song, "sourceUrl").into();
        item.canonical = s(song, "canonicalUrl").into();
        item.order = order;
        item.group_title = profile.song_group_label.clone();
        item.context = json!({
            "collectionTitle": collection_title, "meetingType": kind,
            "publicationTitle": publication_title, "groupId": "songs",
            "groupTitle": profile.song_group_label, "groupOrder": occurrence,
            "occurrence": occurrence, "sourcePosition": order,
        });
        item.occurrence = occurrence;
        item.duration = song["duration"].as_f64().unwrap_or(0.0);
        lib.add(item).await;
    }

    if watchtower.is_object() {
        let wt_title = s(watchtower, "title").to_string();
        let wt_context = |group_title: &str, group_order: i64| {
            json!({
                "collectionTitle": collection_title, "meetingType": kind,
                "sectionTitle": profile.watchtower_study_label, "partNumber": 2,
                "partTitle": wt_title, "publicationTitle": publication_title,
                "bookTitle": profile.watchtower_name, "materialTitle": wt_title,
                "materialKind": "article", "materialIndex": 1,
                "groupId": "watchtower-article", "groupTitle": group_title,
                "groupOrder": group_order,
            })
        };
        if !watchtower_media.is_empty() {
            for (index, media_item) in watchtower_media.iter().enumerate() {
                let m = index + 1;
                let is_video = s(media_item, "type") == "video";
                let url = first_non_empty(&[
                    s(media_item, "url"),
                    s(media_item, "path"),
                    s(media_item, "imagePath"),
                    s(media_item, "videoUrl"),
                ]);
                if url.is_empty() {
                    continue;
                }
                let item_title = first_non_empty(&[
                    s(media_item, "title"),
                    s(media_item, "description"),
                    &wt_title,
                ]);
                let mut item = LibraryItem::new(
                    format!(
                        "watchtower:article:{}:{m}",
                        if is_video { "video" } else { "image" }
                    ),
                    item_title.into(),
                    url.into(),
                    if is_video { "video" } else { "image" },
                );
                item.poster =
                    first_non_empty(&[s(media_item, "poster"), s(media_item, "videoPoster")])
                        .into();
                item.part_id = "weekend-study".into();
                item.document_id = s(watchtower, "docId").into();
                item.role = if is_video {
                    "watchtower-video".into()
                } else {
                    "watchtower-article".into()
                };
                item.source_url =
                    first_non_empty(&[s(media_item, "sourceUrl"), s(media_item, "source")]).into();
                item.canonical = s(media_item, "canonicalUrl").into();
                item.order = if media_item.get("sourceOrder").is_some() {
                    n(media_item, "sourceOrder")
                } else {
                    100_000 + m as i64
                };
                item.paragraph = s(media_item, "paragraph").into();
                item.description =
                    first_non_empty(&[s(media_item, "description"), s(media_item, "caption")])
                        .into();
                item.group_title = first_non_empty(&[
                    s(media_item, "groupTitle"),
                    s(media_item, "collectionTitle"),
                ])
                .into();
                item.reference = s(media_item, "referenceText").into();
                item.context = wt_context(&item.group_title.clone(), m as i64);
                item.occurrence = m as i64;
                item.warning = s(media_item, "warning").into();
                lib.add(item).await;
            }
        } else {
            let mut images = arr(&watchtower["images"]);
            if images.is_empty() && !s(watchtower, "imagePath").is_empty() {
                images = vec![json!({"path": s(watchtower, "imagePath"),
                    "sourceUrl": s(watchtower, "sourceUrl")})];
            }
            for (index, image) in images.iter().enumerate() {
                let m = index + 1;
                let url =
                    first_non_empty(&[s(image, "path"), s(image, "imagePath"), s(image, "url")]);
                if url.is_empty() {
                    continue;
                }
                let mut item = LibraryItem::new(
                    format!("watchtower:article:image:{m}"),
                    wt_title.clone(),
                    url.into(),
                    "image",
                );
                item.part_id = "weekend-study".into();
                item.document_id = s(watchtower, "docId").into();
                item.role = "watchtower-article".into();
                item.source_url =
                    first_non_empty(&[s(image, "sourceUrl"), s(image, "source")]).into();
                item.canonical = item.source_url.clone();
                item.order = m as i64;
                item.group_title = wt_title.clone();
                item.context = wt_context(&wt_title, m as i64);
                item.occurrence = m as i64;
                lib.add(item).await;
            }
        }
        let first_article = arr(&watchtower["images"])
            .first()
            .map(|image| {
                first_non_empty(&[s(image, "path"), s(image, "imagePath"), s(image, "url")])
                    .to_string()
            })
            .filter(|path| !path.is_empty())
            .or_else(|| {
                watchtower_media
                    .iter()
                    .find(|item| s(item, "type") == "image" && !s(item, "url").is_empty())
                    .map(|item| s(item, "url").to_string())
            })
            .unwrap_or_default();
        let cover = s(watchtower, "coverPath");
        if kind == "weekend" && !cover.is_empty() && cover != first_article {
            let mut item = LibraryItem::new(
                "watchtower:cover:image".into(),
                format!(
                    "{} {}",
                    if profile.code == "en" {
                        "Cover of"
                    } else {
                        "Capa de"
                    },
                    profile.watchtower_name
                ),
                cover.into(),
                "image",
            );
            item.part_id = "weekend-study".into();
            item.document_id = s(watchtower, "docId").into();
            item.role = "watchtower-cover".into();
            item.source_url = s(watchtower, "issueUrl").into();
            item.order = i64::MAX - 1;
            item.group_title = profile.study_edition_label.clone();
            item.context = json!({
                "collectionTitle": collection_title, "meetingType": kind,
                "sectionTitle": profile.watchtower_study_label, "partNumber": 2,
                "partTitle": wt_title, "publicationTitle": publication_title,
                "bookTitle": profile.watchtower_name, "materialTitle": profile.study_edition_label,
                "materialKind": "issue", "materialIndex": 1,
                "groupId": "watchtower-cover", "groupTitle": profile.study_edition_label,
                "groupOrder": 1, "sourcePosition": i64::MAX - 1,
            });
            item.occurrence = 1;
            lib.add(item).await;
        }
    }

    // Meio de semana: a capa da publicação é a da apostila — entra na
    // biblioteca com o nome certo ("Capa da apostila"), espelhando a
    // capa da Sentinela do fim de semana. Dedupe por URL no add()
    // evita repetir se já for imagem de alguma parte.
    if kind != "weekend" {
        let cover = first_non_empty(&[
            s(&meeting["publication"], "coverPath"),
            s(watchtower, "coverPath"),
        ]);
        if !cover.is_empty() {
            let mut item = LibraryItem::new(
                "workbook:cover:image".into(),
                if profile.code == "en" {
                    "Workbook cover".into()
                } else {
                    "Capa da apostila".into()
                },
                cover.into(),
                "image",
            );
            item.role = "workbook-cover".into();
            item.source_url = s(&meeting["publication"], "sourceUrl").into();
            item.order = i64::MAX - 1;
            item.group_title = publication_title.clone();
            item.context = json!({
                "collectionTitle": collection_title, "meetingType": kind,
                "publicationTitle": publication_title,
                "bookTitle": profile.workbook_title,
                "materialTitle": publication_title,
                "materialKind": "issue", "materialIndex": 1,
                "groupId": "workbook-cover", "groupTitle": publication_title,
                "groupOrder": 1, "sourcePosition": i64::MAX - 1,
            });
            item.occurrence = 1;
            lib.add(item).await;
        }
    }

    lib.items
        .sort_by_key(|item| (n(item, "editorialOrder"), n(item, "sortOrder")));
    for (index, item) in lib.items.iter_mut().enumerate() {
        item["sortOrder"] = json!(index);
        item["displayOrder"] = json!(index);
    }
    lib.items
}

async fn run(
    app: Arc<AppState>,
    year: i64,
    week: i64,
    weekend: bool,
    generation: u64,
    force: bool,
) {
    let kind = if weekend { "weekend" } else { "midweek" };
    let language = app.store.snapshot().await["settings"]["sourceLanguage"]
        .as_str()
        .unwrap_or("pt")
        .to_lowercase();
    let config = std::fs::read_to_string(app.root.join("config/source-languages.json"))
        .ok()
        .and_then(|text| serde_json::from_str::<Value>(text.trim_start_matches('\u{feff}')).ok());
    let mut profile = Profile::from_config(&language, config.as_ref());
    if let Some(quality) = app.store.snapshot().await["settings"]["videoQuality"].as_str() {
        profile.video_quality = quality.to_string();
    }
    // Offline parity (Refresh-Meeting/Ensure-CurrentMeeting): a fresh or
    // manually selected snapshot activates without network; any online
    // failure falls back to the snapshot, then to the bundled seed.
    // Explicit "load this week" (force) revalidates online instead: a
    // manual week otherwise kept its first snapshot forever, so fixed
    // media (missing part image, subtitled video) never arrived and
    // "Mostrar mídias" looked stuck on the old week. Offline failure
    // still falls back to that snapshot below.
    let cached = weekcache::load_cached(&app.root, year, week, &profile.code, kind);
    let snapshot = app.store.snapshot().await;
    let revalidate = snapshot["settings"]["sourceOptions"]["cacheRevalidateHours"]
        .as_i64()
        .unwrap_or(72);
    let today = crate::clock::now().date().iso_week_date();
    let manual_week = year != today.year() as i64 || week != today.week() as i64;
    if let Some(meeting) = &cached {
        if !force && (manual_week || weekcache::is_fresh(meeting, revalidate)) {
            let meeting = meeting.clone();
            app.store
                .update(|state| weekcache::activate(&app.root, state, meeting, "cached"))
                .await;
            return;
        }
    }
    let fail_language = profile.code.clone();
    let fail = move |app: Arc<AppState>, message: String| {
        let fail_language = fail_language.clone();
        async move {
            if GENERATION.load(Ordering::SeqCst) != generation {
                return;
            }
            let fallback = weekcache::load_cached(&app.root, year, week, &fail_language, kind)
                .map(|meeting| (meeting, "cached"))
                .or_else(|| {
                    weekcache::seed_meeting(&app.root, year, week, &fail_language, kind)
                        .map(|meeting| (meeting, "offline"))
                });
            match fallback {
                Some((meeting, source)) => {
                    app.store
                        .update(|state| {
                            weekcache::activate(&app.root, state, meeting, source);
                            state["startup"] = json!({"status": "ready", "progress": 100,
                        "message": "Sem conexão com as fontes oficiais. Usando a cópia local."});
                        })
                        .await;
                }
                None => {
                    app.store
                        .update(|state| {
                            state["startup"] =
                                json!({"status": "error", "progress": 100, "message": message});
                            state["activity"]["onlineStatus"] = json!("offline");
                            state["lastError"] = json!(message);
                        })
                        .await;
                }
            }
        }
    };
    let client = reqwest::Client::builder()
        .timeout(std::time::Duration::from_secs(20))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default();
    progress(&app, 18, "Buscando o programa da semana…").await;
    let listing_url = profile.listing_url(year, week);
    let (listing, ()) = tokio::join!(
        fetch(&client, &listing_url),
        ensure_official_visual_assets(&app, &client)
    );
    let Some(listing) = listing else {
        return fail(
            app,
            "Não foi possível carregar a semana. Tente novamente.".into(),
        )
        .await;
    };
    // Midweek: ranked candidates (workbook first); a special week can
    // list another article first, so try each until one parses as the
    // program instead of failing with a bogus format error. Weekend
    // has exactly one study article.
    let hrefs: Vec<String> = if weekend {
        meeting_data::watchtower_study_link(&listing, &profile)
            .map(|(href, _)| vec![href])
            .unwrap_or_default()
    } else {
        meeting_data::midweek_article_candidates(&listing, &profile)
    };
    if hrefs.is_empty() {
        return fail(app, "A reunião desta semana não foi encontrada.".into()).await;
    }
    let mut article_url = String::new();
    let mut article = String::new();
    let mut parsed: Result<Value, String> =
        Err("A reunião desta semana não foi encontrada.".into());
    for href in &hrefs {
        let url = if href.starts_with("https://wol.jw.org/") {
            href.clone()
        } else if href.starts_with(&format!("/{}/", profile.wol_path)) {
            format!("https://wol.jw.org{href}")
        } else {
            continue;
        };
        let Some(html) = fetch(&client, &url).await else {
            parsed = Err("Não foi possível carregar o artigo da reunião.".into());
            continue;
        };
        progress(&app, 42, "Lendo o artigo da reunião…").await;
        let candidate_doc = url.rsplit('/').next().unwrap_or("").to_string();
        let attempt = if weekend {
            meeting_data::parse_weekend(&html, year, week, &candidate_doc, &url, &profile)
        } else {
            meeting_data::parse_midweek(&html, &profile, &url)
        };
        article_url = url;
        article = html;
        let done = attempt.is_ok();
        parsed = attempt;
        if done {
            break;
        }
    }
    let doc_id = article_url.rsplit('/').next().unwrap_or("").to_string();
    if GENERATION.load(Ordering::SeqCst) != generation {
        return; // a newer refresh superseded this one
    }
    match parsed {
        Ok(mut meeting) => {
            meeting["year"] = json!(year);
            meeting["week"] = json!(week);
            meeting["language"] = json!(profile.code);
            meeting["type"] = json!(if weekend { "weekend" } else { "midweek" });
            meeting["fetchedAt"] = json!(crate::clock::now_iso_secs());
            // PS1 meeting.publication (Get-PublicationInfo / Get-WeekendMeeting):
            // without it the active-week summary and cover keep the previous
            // publication name ("Apostila") on the weekend.
            let months = &profile.month_names;
            let pairs = &profile.period_pairs;
            if weekend {
                // PS1 Get-WeekendMeeting dateRange: "14 dezembro a 20 dezembro 2026".
                if let Some(monday) = iso_weekday(year, week, jiff::civil::Weekday::Monday) {
                    let sunday =
                        iso_weekday(year, week, jiff::civil::Weekday::Sunday).unwrap_or(monday);
                    let joiner = if profile.code == "pt" { " a " } else { "–" };
                    meeting["dateRange"] = json!(format!(
                        "{} {}{joiner}{} {} {}",
                        monday.day(),
                        months[(monday.month() - 1) as usize],
                        sunday.day(),
                        months[(sunday.month() - 1) as usize],
                        sunday.year()
                    ));
                }
                meeting["publication"] = json!({
                    "symbol": "w", "period": profile.watchtower_study_label,
                    "title": profile.watchtower_name,
                    "issue": watchtower_issue(&article, &profile).unwrap_or_default(),
                    "coverPath": "", "editorialColor": meeting["watchtower"]["editorialColor"].clone(),
                    "sourceUrl": meeting["watchtower"]["issueUrl"].clone(),
                });
            } else if let Some(issue) = workbook_issue(year, week) {
                let issue_year: i64 = issue[..4].parse().unwrap_or(year);
                let month: usize = issue[4..].parse().unwrap_or(1);
                meeting["publication"] = json!({
                    "symbol": format!("mwb{:02} {}", issue_year % 100, months[month - 1]),
                    "issue": issue,
                    "period": format!("{} {}", pairs[(month - 1) / 2], issue_year),
                    "title": profile.workbook_title,
                    "coverPath": "",
                });
            }
            progress(&app, 82, "Preparando cânticos e imagens…").await;
            let kind = if weekend { "weekend" } else { "midweek" };
            let rel = format!("cache/weeks/week-{year}-{week:02}/{}/{kind}", profile.code);
            // Resolve each distinct song once; occurrences stay separate
            // records (openingSong + songs + watchtower.songs in the library).
            let mut resolved: HashMap<i64, ResolvedMedia> = HashMap::new();
            for source in [&meeting["songs"], &meeting["watchtower"]["songs"]] {
                for song in arr(source) {
                    let number = n(&song, "number");
                    if number > 0 && !resolved.contains_key(&number) {
                        if let Some(media) = resolve_song(&client, number, &profile).await {
                            resolved.insert(number, media);
                        }
                    }
                }
            }
            let song_label = profile.song_label.clone();
            let fill_songs = |songs: &mut Value, resolved: &HashMap<i64, ResolvedMedia>| {
                if let Some(list) = songs.as_array_mut() {
                    for song in list.iter_mut() {
                        if let Some(media) = resolved.get(&n(song, "number")) {
                            song["videoUrl"] = json!(media.url);
                            song["videoPoster"] = json!(media.poster);
                            song["duration"] = json!(media.duration);
                            // Standard name: "Cântico {n}. {nome}".
                            let raw = if media.title.is_empty() {
                                s(song, "title").to_string()
                            } else {
                                media.title.clone()
                            };
                            song["title"] = json!(crate::timeline::song_display_title(
                                &song_label,
                                n(song, "number"),
                                &raw
                            ));
                            song["canonicalUrl"] = json!(media.url);
                        }
                    }
                }
            };
            fill_songs(&mut meeting["songs"], &resolved);
            fill_songs(&mut meeting["watchtower"]["songs"], &resolved);
            if weekend {
                // PS1: weekend opening song is only the operator's saved choice;
                // the first Watchtower song is the middle song, not the opening.
                let key = format!("{year}-{week:02}-{}", profile.code);
                let selection =
                    app.store.snapshot().await["settings"]["weekendOpeningSongs"][&key].clone();
                let number = selection["number"].as_i64().unwrap_or(0);
                if number > 0 {
                    let media = match resolved.get(&number) {
                        Some(media) => Some(media.clone()),
                        None => resolve_song(&client, number, &profile).await,
                    };
                    meeting["openingSong"] = match media {
                        Some(media) => json!({
                            "number": number,
                            "title": crate::timeline::song_display_title(
                                &profile.song_label, number,
                                if media.title.is_empty() {
                                    s(&selection, "title")
                                } else {
                                    &media.title
                                }),
                            "duration": media.duration, "videoUrl": media.url,
                            "videoPoster": media.poster, "canonicalUrl": media.url,
                            "sourceOrder": -100, "occurrence": 0,
                        }),
                        None => selection,
                    };
                } else {
                    meeting["openingSong"] = Value::Null;
                }
            } else {
                // Opening song = first song occurrence of the article.
                let first = arr(&meeting["songs"])
                    .first()
                    .map(|song| n(song, "number"))
                    .filter(|number| *number > 0);
                meeting["openingSong"] = match first
                    .and_then(|number| resolved.get(&number).map(|media| (number, media)))
                {
                    Some((number, media)) => json!({
                        "number": number,
                        "title": crate::timeline::song_display_title(
                            &profile.song_label, number, &media.title),
                        "duration": media.duration, "videoUrl": media.url,
                        "videoPoster": media.poster, "canonicalUrl": media.url,
                        "sourceOrder": -100, "occurrence": 0,
                    }),
                    None => Value::Null,
                };
            }
            // Ordered media per part / Watchtower article, plus study details.
            // mediaCandidates/studyLinks are internal (PowerShell keeps them
            // out of the meeting) and are removed before saving state.
            if weekend {
                let candidates = arr(&meeting["watchtower"]["mediaCandidates"]);
                let mut media = save_ordered_media(
                    &app,
                    &client,
                    &candidates,
                    &format!("watchtower-{doc_id}"),
                    &rel,
                    &article_url,
                    &profile,
                )
                .await;
                for item in &mut media {
                    if s(item, "type") == "image" {
                        item["role"] = json!("watchtower-article");
                    }
                }
                let images = images_from_media(&media, "watchtower-article");
                let image_path = images
                    .first()
                    .map(|image| s(image, "path").to_string())
                    .unwrap_or_default();
                meeting["watchtower"]["media"] = Value::Array(media.clone());
                meeting["watchtower"]["images"] = Value::Array(images.clone());
                meeting["watchtower"]["imagePath"] = json!(image_path);
                if let Some(object) = meeting["watchtower"].as_object_mut() {
                    object.remove("mediaCandidates");
                }
                if let Some(parts) = meeting["program"].as_array_mut() {
                    // Public talk carries no image; the study part mirrors the
                    // Watchtower article (Get-WeekendMeeting).
                    if let Some(talk) = parts.first_mut() {
                        talk["imagePath"] = json!("");
                    }
                    if let Some(study_part) = parts.get_mut(1) {
                        study_part["imagePath"] = json!(image_path);
                        study_part["images"] = Value::Array(images.clone());
                        study_part["media"] = Value::Array(media.clone());
                        if let Some(video) = first_video(&media) {
                            study_part["videoUrl"] = json!(s(video, "url"));
                            study_part["videoPoster"] = json!(s(video, "poster"));
                        }
                        study_part["study"]["imagePath"] = json!(image_path);
                        study_part["study"]["images"] = Value::Array(images);
                        study_part["study"]["media"] = Value::Array(media);
                    }
                }
            } else if let Some(parts) = meeting["program"].as_array_mut() {
                for part in parts.iter_mut() {
                    let number = n(part, "number");
                    let candidates = arr(&part["mediaCandidates"]);
                    let links: Vec<String> = arr(&part["studyLinks"])
                        .iter()
                        .map(|link| link.as_str().unwrap_or("").to_string())
                        .filter(|link| !link.is_empty())
                        .collect();
                    if let Some(object) = part.as_object_mut() {
                        object.remove("mediaCandidates");
                        object.remove("studyLinks");
                    }
                    let study = if links.is_empty() {
                        None
                    } else {
                        Some(study_details(&app, &client, &links, number, &rel, &profile).await)
                    };
                    let part_media = save_ordered_media(
                        &app,
                        &client,
                        &candidates,
                        &format!("part-{number}"),
                        &rel,
                        &article_url,
                        &profile,
                    )
                    .await;
                    let mut combined: Vec<Value> = study
                        .as_ref()
                        .map(|study| arr(&study["media"]))
                        .unwrap_or_default();
                    combined.extend(part_media.iter().cloned());
                    let mut images: Vec<Value> = study
                        .as_ref()
                        .map(|study| arr(&study["images"]))
                        .unwrap_or_default();
                    images.extend(
                        part_media
                            .iter()
                            .filter(|item| s(item, "type") == "image")
                            .cloned(),
                    );
                    let image_path = study
                        .as_ref()
                        .map(|study| s(study, "imagePath"))
                        .filter(|path| !path.is_empty())
                        .map(str::to_string)
                        .or_else(|| {
                            part_media
                                .iter()
                                .find(|item| {
                                    s(item, "type") == "image" && !s(item, "url").is_empty()
                                })
                                .map(|item| s(item, "url").to_string())
                        })
                        .unwrap_or_default();
                    part["imagePath"] = json!(image_path);
                    part["images"] = Value::Array(images);
                    if let Some(video) = first_video(&combined) {
                        part["videoUrl"] = json!(s(video, "url"));
                        part["videoPoster"] = json!(s(video, "poster"));
                    }
                    part["media"] = Value::Array(combined);
                    part["study"] = study.unwrap_or(Value::Null);
                }
            }
            progress(&app, 96, "Baixando a capa da publicação…").await;
            let settings = app.store.snapshot().await["settings"].clone();
            let first_image = if weekend {
                s(&meeting["watchtower"], "imagePath").to_string()
            } else {
                arr(&meeting["program"])
                    .iter()
                    .map(|part| s(part, "imagePath").to_string())
                    .find(|path| !path.is_empty())
                    .unwrap_or_default()
            };
            let cover = download_cover(
                &app,
                &client,
                &article,
                &doc_id,
                kind,
                year,
                week,
                &first_image,
                &cover_source(&settings, kind),
                &profile,
            )
            .await;
            if !cover.is_empty() {
                // PowerShell fields the overlay reads, plus plain aliases.
                if !meeting["publication"].is_object() {
                    meeting["publication"] = json!({});
                }
                meeting["publication"]["coverPath"] = json!(cover);
                // Só fim de semana: no meio de semana a capa é a da
                // apostila, não a de A Sentinela.
                if weekend && meeting["watchtower"].is_object() {
                    meeting["watchtower"]["coverPath"] = json!(cover);
                }
                meeting["coverImage"] = json!(cover);
                meeting["poster"] = json!(cover);
            }
            // PS1 Get-PublicationTheme + editorial override (Set-ActiveMeeting).
            if meeting["publication"].is_object() {
                let cover_path = s(&meeting["publication"], "coverPath").to_string();
                let editorial = s(&meeting["publication"], "editorialColor").to_string();
                meeting["publication"]["theme"] =
                    crate::theme::publication_theme(&app.root, &cover_path, &editorial);
            }
            let library =
                official_media_library(&app, &client, &meeting, kind, year, week, &profile).await;
            meeting["mediaLibrary"] = Value::Array(library);
            if GENERATION.load(Ordering::SeqCst) != generation {
                return;
            }
            let download_items: Vec<Value> = meeting["mediaLibrary"]
                .as_array()
                .map(|items| {
                    items
                        .iter()
                        .filter(|item| item["type"] == "video")
                        .cloned()
                        .collect()
                })
                .unwrap_or_default();
            // Snapshot first (Save-MeetingCache + retention), then activate
            // clean: visible=false, no QR/video/selection/theme carried over.
            let _ = weekcache::save(&app.root, &meeting);
            let mut prune_state = app.store.snapshot().await;
            prune_state["meeting"] = meeting.clone();
            let prune_root = app.root.clone();
            let report = tokio::task::spawn_blocking(move || {
                weekcache::prune_for_state_report(&prune_root, &prune_state)
            })
            .await
            .unwrap_or_default();
            app.store
                .update(|state| {
                    weekcache::drop_media_items(state, &report.expired_ids);
                    // Automatic retention/quota deletion is never silent:
                    // record it in the notification history the panel shows.
                    if !report.is_empty() {
                        weekcache::push_notification(state, report.notification());
                    }
                    weekcache::activate(&app.root, state, meeting, "online");
                })
                .await;
            if !download_items.is_empty() {
                crate::download::enqueue(app.clone(), download_items).await;
            }
        }
        Err(message) => fail(app, message).await,
    }
}

/// Loading a DIFFERENT week while the meeting is actually under way
/// (timeline counting/media/waiting, or media playing) needs an
/// explicit confirmation: one accidental tap must not swap the
/// program mid-meeting. Same-week refresh, pre-meeting cover/timer
/// and the automatic rollover (already guarded client-side) pass.
fn week_load_needs_live_confirm(state: &Value, year: i64, week: i64, confirm_live: bool) -> bool {
    if confirm_live {
        return false;
    }
    let loaded_year = state["meeting"]["year"].as_i64().unwrap_or(0);
    let loaded_week = state["meeting"]["week"].as_i64().unwrap_or(0);
    if loaded_year == 0 || (loaded_year == year && loaded_week == week) {
        return false;
    }
    matches!(
        state["operation"]["timeline"]["phase"].as_str(),
        Some("running" | "media" | "waiting")
    ) || state["overlay"]["video"]["playing"].as_bool() == Some(true)
}

pub async fn refresh(State(app): State<Arc<AppState>>, raw: Bytes) -> Response {
    let body: Value = if raw.is_empty() {
        json!({})
    } else {
        match serde_json::from_slice(&raw) {
            Ok(value) => value,
            Err(_) => return (axum::http::StatusCode::BAD_REQUEST,
                Json(json!({"ok": false, "error": "Corpo da solicitação inválido.", "errorCode": crate::error_code("Corpo da solicitação inválido.")}))).into_response(),
        }
    };
    let today = crate::clock::now().date();
    let iso = today.iso_week_date();
    let year = body["year"].as_i64().unwrap_or(iso.year() as i64);
    let week = body["week"].as_i64().unwrap_or(iso.week() as i64);
    if !(2000..=2100).contains(&year) || !(1..=53).contains(&week) {
        return (
            axum::http::StatusCode::BAD_REQUEST,
            Json(json!({"ok": false, "error": "Semana inválida.", "errorCode": "invalidWeek"})),
        )
            .into_response();
    }
    let snapshot = app.store.snapshot().await;
    if week_load_needs_live_confirm(
        &snapshot,
        year,
        week,
        body["confirmLive"].as_bool().unwrap_or(false),
    ) {
        return (
            axum::http::StatusCode::CONFLICT,
            Json(json!({
                "ok": false, "code": "liveMeeting", "errorCode": "liveMeeting",
                "needsConfirm": true,
                "error": "Há uma reunião em andamento. Confirme para carregar outra semana mesmo assim.",
            })),
        )
            .into_response();
    }
    let mode = snapshot["settings"]["meetingMode"]
        .as_str()
        .unwrap_or("auto");
    let weekend = match mode {
        "weekend" => true,
        "midweek" => false,
        _ => matches!(
            today.weekday(),
            jiff::civil::Weekday::Saturday | jiff::civil::Weekday::Sunday
        ),
    };
    let state = start_forced(
        app.clone(),
        year,
        week,
        weekend,
        body["force"].as_bool().unwrap_or(false),
    )
    .await;
    Json(json!({"ok": true, "accepted": true, "state": state})).into_response()
}

/// Mark preparing and spawn the week preparation (also used by
/// /api/meeting-type, mirroring PS1 Start-ManualMeetingPreparation).
pub async fn start(app: Arc<AppState>, year: i64, week: i64, weekend: bool) -> Value {
    start_forced(app, year, week, weekend, false).await
}

async fn start_forced(
    app: Arc<AppState>,
    year: i64,
    week: i64,
    weekend: bool,
    force: bool,
) -> Value {
    let state = app
        .store
        .update(|state| {
            state["startup"] =
                json!({"status": "preparing", "progress": 5, "message": "Preparando a reunião…"});
        })
        .await;
    let generation = GENERATION.fetch_add(1, Ordering::SeqCst) + 1;
    tokio::spawn(run(app, year, week, weekend, generation, force));
    state
}

#[cfg(test)]
mod tests {
    use super::{
        cover_source, first_image_uri, html_candidates, image_signature, is_allowed_jw_url_str,
        official_media_library, parse_lank, parse_study_header, pick_variant, safe_id,
        url_extension, valid_official_asset, watchtower_issue, week_load_needs_live_confirm,
        workbook_issue, Profile,
    };

    #[test]
    fn other_week_during_meeting_needs_confirmation() {
        let mk = |phase: &str, playing: bool| {
            serde_json::json!({
                "meeting": {"year": 2026, "week": 36},
                "operation": {"timeline": {"phase": phase}},
                "overlay": {"video": {"playing": playing}},
            })
        };
        // Mid-meeting, different week: confirm.
        assert!(week_load_needs_live_confirm(
            &mk("running", false),
            2026,
            37,
            false
        ));
        assert!(week_load_needs_live_confirm(
            &mk("media", false),
            2026,
            37,
            false
        ));
        assert!(week_load_needs_live_confirm(
            &mk("idle", true),
            2026,
            37,
            false
        ));
        // Confirmed, same week, or nothing under way: pass.
        assert!(!week_load_needs_live_confirm(
            &mk("running", false),
            2026,
            37,
            true
        ));
        assert!(!week_load_needs_live_confirm(
            &mk("running", false),
            2026,
            36,
            false
        ));
        assert!(!week_load_needs_live_confirm(
            &mk("idle", false),
            2026,
            37,
            false
        ));
        assert!(!week_load_needs_live_confirm(
            &mk("complete", false),
            2026,
            37,
            false
        ));
        // No meeting loaded yet: pass.
        assert!(!week_load_needs_live_confirm(
            &serde_json::json!({}),
            2026,
            37,
            false
        ));
    }

    #[test]
    fn video_quality_picks_at_or_below_ceiling() {
        let v = |label: &str| {
            serde_json::json!(
            {"label": label, "file": {"url": format!("https://cdn.example/{label}.mp4")}})
        };
        let variants = serde_json::json!([v("240p"), v("360p"), v("480p"), v("720p"), v("1080p")]);
        let list = variants.as_array().unwrap();
        let label = |q: &str| {
            pick_variant(list, q).unwrap()["label"]
                .as_str()
                .unwrap()
                .to_string()
        };
        assert_eq!(label("1080p"), "1080p");
        assert_eq!(label("720p"), "720p");
        assert_eq!(label("480p"), "480p");
        assert_eq!(label("240p"), "240p");
        // Ceiling below everything: smallest available, never nothing.
        let big = serde_json::json!([v("720p"), v("1080p")]);
        assert_eq!(
            pick_variant(big.as_array().unwrap(), "240p").unwrap()["label"],
            "720p"
        );
        // Missing 720p falls to the next below, not above the ceiling.
        let sparse = serde_json::json!([v("480p"), v("1080p")]);
        assert_eq!(
            pick_variant(sparse.as_array().unwrap(), "720p").unwrap()["label"],
            "480p"
        );
        // A variant without file.url is skipped for the next usable
        // one instead of failing the whole resolve.
        let broken = serde_json::json!([v("480p"), {"label": "720p"}, v("1080p")]);
        assert_eq!(
            pick_variant(broken.as_array().unwrap(), "720p").unwrap()["label"],
            "480p"
        );
        let none_usable = serde_json::json!([{"label": "720p"}]);
        assert!(pick_variant(none_usable.as_array().unwrap(), "720p").is_none());
        // Regression 2026-12-14..20 part 7 (jwb/201903 track 3, T):
        // plain and burned-in subtitled renditions share labels and the
        // subtitled one is listed last; the workbook link is the plain
        // video, so plain must win at every ceiling.
        let sv = |label: &str, subtitled: bool| {
            serde_json::json!(
            {"label": label, "subtitled": subtitled,
             "file": {"url": format!("https://cdn.example/{label}-{subtitled}.mp4")}})
        };
        let mixed = serde_json::json!([
            sv("360p", false),
            sv("720p", false),
            sv("360p", true),
            sv("720p", true),
            sv("1080p", true)
        ]);
        for quality in ["360p", "720p", "1080p"] {
            let pick = pick_variant(mixed.as_array().unwrap(), quality).unwrap();
            assert_eq!(pick["subtitled"], false, "{quality}");
        }
        assert_eq!(
            pick_variant(mixed.as_array().unwrap(), "720p").unwrap()["label"],
            "720p"
        );
        // Subtitled-only tracks still resolve (never nothing).
        let only_sub = serde_json::json!([sv("360p", true), sv("720p", true)]);
        assert_eq!(
            pick_variant(only_sub.as_array().unwrap(), "720p").unwrap()["label"],
            "720p"
        );
    }

    #[test]
    fn lank_parsing() {
        assert_eq!(
            parse_lank("https://www.jw.org/pt/biblioteca/videos/?lank=pub-ebtv_7_VIDEO&wtlocale=T"),
            Some(("ebtv".into(), 7, "T".into()))
        );
        assert_eq!(
            parse_lank("https://www.jw.org/finder?lank=pub-sjjm_49"),
            Some(("sjjm".into(), 49, String::new()))
        );
        assert!(parse_lank("https://evil.com/?lank=pub-sjjm_49").is_none());
        assert!(parse_lank("https://www.jw.org/?lank=pub-sjjm_0").is_none());
        assert!(parse_lank("https://b.jw-cdn.org/x.mp4").is_none());
    }

    #[test]
    fn jw_url_guard_rejects_lookalikes() {
        assert!(is_allowed_jw_url_str("https://wol.jw.org/pt/wol/x.jpg"));
        assert!(is_allowed_jw_url_str(
            "https://cms-imgp.jw-cdn.org/img/p/1.jpg"
        ));
        assert!(is_allowed_jw_url_str("https://jw.org/x"));
        assert!(!is_allowed_jw_url_str("http://wol.jw.org/x.jpg"));
        assert!(!is_allowed_jw_url_str("https://evil.com/.jw-cdn.org/x.jpg"));
        assert!(!is_allowed_jw_url_str("https://jw-cdn.org.evil.com/x.jpg"));
        assert!(!is_allowed_jw_url_str("https://wol.jw.org@evil.com/x.jpg"));
        assert!(!is_allowed_jw_url_str("https://127.0.0.1/x.jpg"));
        assert!(!is_allowed_jw_url_str("not a url"));
    }

    #[test]
    fn workbook_issue_uses_monday_and_odd_month() {
        // 2026-W51 Monday is 14 Dec -> November/December workbook.
        assert_eq!(workbook_issue(2026, 51).as_deref(), Some("202611"));
        // 2026-W01 Monday is 29 Dec 2025 -> Nov/Dec 2025 workbook.
        assert_eq!(workbook_issue(2026, 1).as_deref(), Some("202511"));
        assert_eq!(workbook_issue(2026, 54), None);
        // Year boundary: 2026-W53 Monday is 28 Dec 2026; 2027-W01
        // Monday is 4 Jan 2027; 2027 has no W53.
        assert_eq!(workbook_issue(2026, 53).as_deref(), Some("202611"));
        assert_eq!(workbook_issue(2027, 1).as_deref(), Some("202701"));
        assert_eq!(workbook_issue(2027, 53), None);
    }

    #[test]
    fn english_profile_urls_and_issue() {
        let profile = Profile::from_config("en", None);
        assert_eq!(profile.written_language, "E");
        assert_eq!(
            profile.listing_url(2026, 51),
            "https://wol.jw.org/en/wol/meetings/r1/lp-e/2026/51"
        );
        assert_eq!(profile.article_prefix(), "/en/wol/d/r1/lp-e/");
        assert_eq!(profile.month_names[9], "October");
        let article = r#"<a href="/en/wol/library/r1/lp-e/the-watchtower/the-watchtower-2026/study-edition/october">x</a>"#;
        assert_eq!(
            watchtower_issue(article, &profile).as_deref(),
            Some("202610")
        );
        assert_eq!(watchtower_issue(article, &Profile::portuguese()), None);
    }

    #[test]
    fn watchtower_issue_reads_article_edition_link() {
        // Percent-encoded edição/março, first library href wins, and a
        // non-library a-sentinela link earlier in the page is ignored.
        let article = concat!(
            r#"<a href="/pt/wol/d/r5/lp-t/2026001000">a-sentinela-1999/x/janeiro</a>"#,
            r#"<a href="/pt/wol/library/r5/lp-t/a-sentinela/a-sentinela-2026/edi%C3%A7%C3%A3o-de-estudo/mar%C3%A7o">x</a>"#,
            r#"<a href="/pt/wol/library/r5/lp-t/a-sentinela/a-sentinela-2026/edição-de-estudo/outubro">y</a>"#
        );
        assert_eq!(
            watchtower_issue(article, &Profile::portuguese()).as_deref(),
            Some("202603")
        );
        // Anchored: trailing segment/query or no edition link means no issue.
        let extra =
            r#"<a href="/pt/wol/library/r5/lp-t/a-sentinela-2026/edição/outubro/artigo">x</a>"#;
        assert_eq!(watchtower_issue(extra, &Profile::portuguese()), None);
        assert_eq!(
            watchtower_issue("<p>sem link</p>", &Profile::portuguese()),
            None
        );
    }

    #[test]
    fn cover_source_falls_back_to_legacy_setting() {
        let legacy = serde_json::json!({"coverSource": "banner"});
        assert_eq!(cover_source(&legacy, "weekend"), "banner");
        let specific =
            serde_json::json!({"coverSource": "banner", "coverSourceWeekend": "publication"});
        assert_eq!(cover_source(&specific, "weekend"), "publication");
        assert_eq!(cover_source(&specific, "midweek"), "banner");
        assert_eq!(
            cover_source(&serde_json::json!({"coverSource": "x"}), "weekend"),
            "publication"
        );
    }

    #[test]
    fn first_image_uri_and_official_assets_validate() {
        let html = concat!(
            r#"<img src="/pt/wol/mp/logo.png"><img width="1200" height="600" "#,
            r#"data-img-large-src="https://cms-imgp.jw-cdn.org/img/p/1/univ/art/x.jpg" src="/small.jpg">"#
        );
        assert_eq!(
            first_image_uri(html).as_deref(),
            Some("https://cms-imgp.jw-cdn.org/img/p/1/univ/art/x.jpg")
        );
        assert!(valid_official_asset(
            "jw-icons-all-ad2eb6a.woff",
            b"wOFF...."
        ));
        assert!(!valid_official_asset(
            "jw-icons-all-ad2eb6a.woff",
            b"<html>"
        ));
        assert!(valid_official_asset(
            "jw-logo.svg",
            b"<?xml version=\"1.0\"?><svg></svg>"
        ));
        assert!(!valid_official_asset(
            "jw-logo.svg",
            b"<svg><script/></svg>"
        ));
    }
    #[test]
    fn signatures_and_safe_ids() {
        assert_eq!(image_signature(b"\xff\xd8\xff\xe0"), Some("jpg"));
        assert_eq!(image_signature(b"RIFF\0\0\0\0WEBP"), Some("webp"));
        assert_eq!(image_signature(b"GIF89a"), Some("gif"));
        assert_eq!(image_signature(b"<svg></svg>"), Some("svg"));
        assert_eq!(image_signature(b"<svg><script/></svg>"), None);
        assert_eq!(image_signature(b"<html>"), None);
        assert_eq!(url_extension("https://x/y/photo.WEBP?z=1"), "webp");
        assert_eq!(url_extension("https://x/y/photo"), "jpg");
        assert_eq!(safe_id("song:1:49-poster"), "song-1-49-poster");
        assert_eq!(safe_id("Part-3:Media:2"), "part-3-media-2");
    }

    #[test]
    fn study_header_and_candidates_parse() {
        let html = concat!(
            r#"<input id="documentDescription" value="Aprenda do Grande Mestre">"#,
            r#"<input id="chapNo" value="6">"#,
            r#"<p class="contextTtl">6 Rebeca 6</p>"#,
            r#"<article><h1>Rebeca era prestativa</h1>"#,
            r#"<a href="/pt/wol/d/r5/lp-t/1102016006#p1">x</a>"#,
            r#"<figure><img alt="Rebeca no poço" data-img-large-src="/pt/wol/mp/r5/lp-t/x/1.jpg" src="/small.jpg"></figure>"#,
            r#"<div data-video="webpubvid://?pub=ebtv&amp;issue=202401&amp;track=7&amp;langwritten=T"></div>"#,
            r#"</article>"#
        );
        let (book, doc, chapter, subject, title) = parse_study_header(html);
        assert_eq!(book, "Aprenda do Grande Mestre");
        assert_eq!(doc, "1102016006");
        assert_eq!(chapter, "6");
        assert_eq!(subject, "Rebeca");
        assert_eq!(title, "Rebeca era prestativa");
        let candidates = html_candidates(html, "https://wol.jw.org/pt/wol/pc/r5/lp-t/1");
        assert_eq!(candidates.len(), 2);
        assert_eq!(candidates[0]["kind"], "image");
        assert_eq!(
            candidates[0]["url"],
            "https://wol.jw.org/pt/wol/mp/r5/lp-t/x/1.jpg"
        );
        assert_eq!(candidates[0]["alt"], "Rebeca no poço");
        assert_eq!(candidates[1]["kind"], "video");
        assert_eq!(candidates[1]["pub"], "ebtv");
        assert_eq!(candidates[1]["track"], 7);
    }

    #[tokio::test]
    async fn media_library_ids_roles_and_song_occurrences() {
        let root = std::env::temp_dir().join(format!("mp-refresh-test-{}", std::process::id()));
        let app = std::sync::Arc::new(crate::AppState::new(
            root.clone(),
            0,
            false,
            false,
            crate::store::Store::load(&root).await,
        ));
        let meeting = serde_json::json!({
            "fetchedAt": "2026-12-14T00:00:00-03:00", "sourceUrl": "https://wol.jw.org/a",
            "publication": {"title": "APOSTILA"},
            "openingSong": {"number": 49, "occurrence": 0, "sourceOrder": -100,
                "videoUrl": "https://cdn/s49.mp4", "videoPoster": "/cache/p49.jpg",
                "duration": 100.0, "canonicalUrl": "https://cdn/s49.mp4"},
            "songs": [
                {"number": 49, "occurrence": 1, "sourceOrder": 10,
                 "videoUrl": "https://cdn/s49.mp4", "videoPoster": "/cache/p49.jpg",
                 "duration": 100.0, "canonicalUrl": "https://cdn/s49.mp4"},
                {"number": 49, "occurrence": 2, "sourceOrder": 9000,
                 "videoUrl": "https://cdn/s49.mp4", "videoPoster": "/cache/p49.jpg",
                 "duration": 100.0, "canonicalUrl": "https://cdn/s49.mp4"},
            ],
            "program": [{
                "id": "part-7", "number": 7, "editorialOrder": 5000,
                "section": "NOSSA VIDA CRISTÃ", "sectionKey": "life",
                "title": "7. Estudo bíblico de congregação", "imagePath": "/cache/study.jpg",
                "study": {"book": "Livro", "chapter": "6", "subject": "Rebeca",
                    "title": "Capítulo", "sourceUrl": "https://wol.jw.org/pc",
                    "documentId": "123", "imagePath": "/cache/study.jpg",
                    "images": [{"path": "/cache/study.jpg", "title": "Capítulo"}],
                    "media": [],
                    "materials": [{"book": "Livro", "chapter": "6", "subject": "Rebeca",
                        "title": "Capítulo", "sourceUrl": "https://wol.jw.org/pc",
                        "documentId": "123", "imagePath": "/cache/study.jpg",
                        "images": [{"path": "/cache/study.jpg", "title": "Capítulo",
                            "description": "legenda"}],
                        "media": [{"type": "video", "url": "https://cdn/v.mp4",
                            "poster": "/cache/v.jpg", "title": "Vídeo",
                            "canonicalUrl": "https://cdn/v.mp4"}]}]},
                "media": [
                    {"type": "image", "url": "/cache/study.jpg", "role": "study-image",
                     "sourceOrder": 100, "title": "dup"},
                    {"type": "image", "url": "/cache/weeks/x/part-7-1.jpg",
                     "role": "illustration", "sourceOrder": 5100, "title": "Foto",
                     "description": "desc", "caption": "leg",
                     "canonicalUrl": "https://wol.jw.org/img.jpg", "paragraph": "3"},
                ],
            }],
            "watchtower": null,
        });
        let library = official_media_library(
            &app,
            &reqwest::Client::new(),
            &meeting,
            "midweek",
            2026,
            51,
            &Profile::portuguese(),
        )
        .await;
        let ids: Vec<&str> = library
            .iter()
            .map(|item| item["id"].as_str().unwrap())
            .collect();
        // Opening song listed once (songs[0] is the same editorial slot);
        // the closing repeat (occurrence 2) stays.
        assert_eq!(
            ids,
            [
                "official-song:0:49",
                "official-part-7-material-1:image:1",
                "official-part-7:media:1",
                "official-song:2:49",
                "official-part-7-material-1:video:1"
            ]
        );
        assert_eq!(library[0]["number"], 49);
        let image = &library[1];
        assert_eq!(image["role"], "study-image");
        assert_eq!(image["sectionKey"], "life");
        assert_eq!(image["partNumber"], 7);
        assert_eq!(image["materialTitle"], "Livro - 6 - Rebeca - Capítulo");
        assert_eq!(image["groupId"], "part-7-material-1");
        assert_eq!(image["caption"], "");
        assert_eq!(image["description"], "legenda");
        assert_eq!(library[0]["title"], "Cântico 49");
        assert_eq!(library[2]["paragraph"], "3");
        assert_eq!(library[2]["caption"], "");
        assert_eq!(library[2]["description"], "desc");
        let _ = std::fs::remove_dir_all(&root);
    }

    #[tokio::test]
    async fn cover_item_name_matches_meeting_type() {
        // Meio de semana: capa é da apostila (nunca "Capa de A
        // Sentinela", mesmo com coverPath copiado p/ watchtower em
        // cache antigo); fim de semana: capa de A Sentinela.
        let root = std::env::temp_dir().join(format!("mp-refresh-cover-{}", std::process::id()));
        let app = std::sync::Arc::new(crate::AppState::new(
            root.clone(),
            0,
            false,
            false,
            crate::store::Store::load(&root).await,
        ));
        let midweek = serde_json::json!({
            "publication": {"title": "APOSTILA DA REUNIÃO", "coverPath": "/cache/apostila.jpg"},
            "program": [], "songs": [],
            "watchtower": {"title": "Tema", "coverPath": "/cache/apostila.jpg", "images": []},
        });
        let library = official_media_library(
            &app,
            &reqwest::Client::new(),
            &midweek,
            "midweek",
            2026,
            51,
            &Profile::portuguese(),
        )
        .await;
        let titles: Vec<&str> = library.iter().filter_map(|i| i["title"].as_str()).collect();
        assert!(
            titles.contains(&"Capa da apostila"),
            "meio de semana: {titles:?}"
        );
        assert!(
            !titles.iter().any(|t| t.contains("Sentinela")),
            "sem Sentinela: {titles:?}"
        );
        assert_eq!(library[0]["role"], "workbook-cover");
        assert_eq!(library[0]["meetingType"], "midweek");

        let weekend = serde_json::json!({
            "publication": {"title": "A Sentinela", "coverPath": "/cache/sentinela.jpg"},
            "program": [], "songs": [],
            "watchtower": {"title": "Tema", "coverPath": "/cache/sentinela.jpg", "images": []},
        });
        let library = official_media_library(
            &app,
            &reqwest::Client::new(),
            &weekend,
            "weekend",
            2026,
            51,
            &Profile::portuguese(),
        )
        .await;
        let titles: Vec<&str> = library.iter().filter_map(|i| i["title"].as_str()).collect();
        assert!(
            titles.contains(&"Capa de A Sentinela"),
            "fim de semana: {titles:?}"
        );
        assert!(
            !titles.contains(&"Capa da apostila"),
            "sem apostila: {titles:?}"
        );
        let _ = std::fs::remove_dir_all(&root);
    }

    #[tokio::test]
    async fn fetch_treats_upstream_500_as_offline() {
        // Fault injection (docs/FAULT-INJECTION.md): a WOL/CDN 500 must
        // read as "no content" so refresh falls back to cache/seed,
        // never as an empty-but-ok page. Local one-shot HTTP servers.
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        async fn serve_once(status: &str, body: &str) -> String {
            let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
            let addr = listener.local_addr().unwrap();
            let response = format!(
                "HTTP/1.1 {status}\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                body.len()
            );
            tokio::spawn(async move {
                if let Ok((mut socket, _)) = listener.accept().await {
                    let mut buf = [0u8; 1024];
                    let _ = socket.read(&mut buf).await;
                    let _ = socket.write_all(response.as_bytes()).await;
                }
            });
            format!("http://{addr}/wol")
        }
        let client = reqwest::Client::builder()
            .timeout(std::time::Duration::from_secs(5))
            .build()
            .unwrap();
        let url = serve_once("500 Internal Server Error", "boom").await;
        assert_eq!(super::fetch(&client, &url).await, None, "500 = offline");
        let url = serve_once("503 Service Unavailable", "").await;
        assert_eq!(super::fetch(&client, &url).await, None, "503 = offline");
        let url = serve_once("200 OK", "<html>semana</html>").await;
        assert_eq!(
            super::fetch(&client, &url).await.as_deref(),
            Some("<html>semana</html>")
        );
        // Connection refused (upstream down) is also just offline.
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        drop(listener);
        assert_eq!(
            super::fetch(&client, &format!("http://{addr}/wol")).await,
            None
        );
    }
}
