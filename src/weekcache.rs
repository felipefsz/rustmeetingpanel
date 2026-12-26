//! Weekly meeting snapshot cache + activation, mirroring Cache.ps1 /
//! MeetingLifecycle.ps1 (Save-MeetingCache, Get-CachedMeeting,
//! Get-SeedMeeting, Remove-OldWeekCache, Set-ActiveMeeting).
//!
//! Layout: cache/weeks/week-AAAA-SS/{lang}/{midweek|weekend}.json
//! Legacy flat names are read as fallbacks only, never written.

use serde_json::{json, Value};
use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime};

const SEED_JSON: &str = include_str!("../seed/week-2026-36.json");

pub fn sanitize_language(language: &str) -> String {
    let safe: String = language
        .to_lowercase()
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
        .collect();
    if safe.is_empty() {
        "pt".into()
    } else {
        safe
    }
}

pub fn week_scope(year: i64, week: i64) -> String {
    format!("week-{year}-{week:02}")
}

/// Get-MeetingType: midweek sectionKeys win over a stale type label.
pub fn meeting_kind(meeting: &Value) -> &'static str {
    let midweek = meeting["program"].as_array().is_some_and(|parts| {
        parts.iter().any(|part| {
            matches!(
                part["sectionKey"].as_str(),
                Some("treasures" | "ministry" | "life")
            )
        })
    });
    if !midweek && meeting["type"].as_str() == Some("weekend") {
        "weekend"
    } else {
        "midweek"
    }
}

pub fn cache_path(root: &Path, year: i64, week: i64, language: &str, kind: &str) -> PathBuf {
    root.join("cache/weeks")
        .join(week_scope(year, week))
        .join(sanitize_language(language))
        .join(format!(
            "{}.json",
            if kind == "weekend" {
                "weekend"
            } else {
                "midweek"
            }
        ))
}

fn language_evidence(meeting: &Value, path: &Path) -> Option<String> {
    if let Some(language) = meeting["language"].as_str().filter(|v| !v.is_empty()) {
        return Some(sanitize_language(language));
    }
    // Legacy names carry the language: meeting-pt.json / week-pt-2026-36/…
    let stem = path.file_stem()?.to_str()?;
    for prefix in ["midweek-", "meeting-", "weekend-"] {
        if let Some(rest) = stem.strip_prefix(prefix) {
            return Some(sanitize_language(rest));
        }
    }
    for part in path.components() {
        let name = part.as_os_str().to_str()?;
        if let Some(rest) = name.strip_prefix("week-") {
            let bits: Vec<&str> = rest.split('-').collect();
            if bits.len() >= 3 && bits[0].chars().all(|c| c.is_ascii_alphabetic()) {
                return Some(sanitize_language(bits[0]));
            }
        }
    }
    // Canonical path …/week-AAAA-SS/{lang}/{kind}.json
    let parent = path.parent()?.file_name()?.to_str()?;
    if matches!(parent, "midweek" | "weekend") {
        let lang = path.parent()?.parent()?.file_name()?.to_str()?;
        if !lang.starts_with("week-") {
            return Some(sanitize_language(lang));
        }
    }
    None
}

fn read_meeting(path: &Path, year: i64, week: i64, language: &str, kind: &str) -> Option<Value> {
    let text = std::fs::read_to_string(path).ok()?;
    let mut meeting: Value = serde_json::from_str(&text).ok()?;
    if !meeting.is_object() || meeting_kind(&meeting) != kind {
        return None;
    }
    // Identity: a snapshot for another week must never activate here.
    if meeting["year"].as_i64().is_some_and(|y| y != year)
        || meeting["week"].as_i64().is_some_and(|w| w != week)
    {
        return None;
    }
    match language_evidence(&meeting, path) {
        Some(evidence) if evidence != language => return None,
        Some(evidence) => meeting["language"] = json!(evidence),
        None => meeting["language"] = json!(language),
    }
    meeting["year"] = json!(year);
    meeting["week"] = json!(week);
    meeting["type"] = json!(kind);
    Some(meeting)
}

/// Get-CachedMeeting: canonical path first, legacy flat names after.
pub fn load_cached(root: &Path, year: i64, week: i64, language: &str, kind: &str) -> Option<Value> {
    let language = sanitize_language(language);
    let weeks = root.join("cache/weeks");
    let scope = week_scope(year, week);
    let legacy_names: Vec<String> = if kind == "weekend" {
        vec!["weekend.json".into(), format!("weekend-{language}.json")]
    } else {
        vec!["meeting.json".into(), format!("meeting-{language}.json")]
    };
    let mut candidates = vec![cache_path(root, year, week, &language, kind)];
    for dir in [
        weeks.join(&scope).join(&language),
        weeks.join(&scope),
        weeks.join(format!("week-{language}-{year}-{week:02}")),
    ] {
        for name in &legacy_names {
            candidates.push(dir.join(name));
        }
    }
    candidates.push(root.join("storage").join(format!("{scope}.json")));
    candidates
        .iter()
        .find_map(|path| read_meeting(path, year, week, &language, kind))
}

/// Get-SeedMeeting: bundled contingency week, identity-checked. The file
/// next to the exe wins; the embedded copy keeps a lone exe usable offline.
pub fn seed_meeting(
    root: &Path,
    year: i64,
    week: i64,
    language: &str,
    kind: &str,
) -> Option<Value> {
    let language = sanitize_language(language);
    let path = root.join("seed/week-2026-36.json");
    let text = std::fs::read_to_string(&path).unwrap_or_else(|_| SEED_JSON.to_string());
    let meeting: Value = serde_json::from_str(&text).ok()?;
    if meeting["year"].as_i64() != Some(year)
        || meeting["week"].as_i64() != Some(week)
        || meeting_kind(&meeting) != kind
    {
        return None;
    }
    // Seed is pt-BR; only serve it for that language (identity check in PS1).
    if language != "pt" {
        return None;
    }
    let mut meeting = meeting;
    meeting["language"] = json!(language);
    Some(meeting)
}

/// Test-MeetingCacheFresh: fetchedAt within the revalidate window and a
/// cover present (a coverless snapshot is always revalidated online).
pub fn is_fresh(meeting: &Value, revalidate_hours: i64) -> bool {
    let Some(fetched) = meeting["fetchedAt"].as_str().filter(|v| !v.is_empty()) else {
        return false;
    };
    if meeting["publication"].is_object()
        && meeting["publication"]["coverPath"]
            .as_str()
            .unwrap_or("")
            .is_empty()
    {
        return false;
    }
    match crate::clock::parse_iso(fetched) {
        Some(at) => {
            let age_hours =
                (crate::clock::now().timestamp().as_second() - at.timestamp().as_second()) / 3600;
            age_hours >= 0 && age_hours < revalidate_hours.max(1)
        }
        None => false,
    }
}

/// Save-MeetingCache: atomic tmp+rename into the canonical layout.
pub fn save(root: &Path, meeting: &Value) -> std::io::Result<PathBuf> {
    let year = meeting["year"].as_i64().unwrap_or(0);
    let week = meeting["week"].as_i64().unwrap_or(0);
    let language = meeting["language"].as_str().unwrap_or("pt");
    let path = cache_path(root, year, week, language, meeting_kind(meeting));
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir)?;
    }
    let tmp = path.with_extension(format!("json.tmp-{}", std::process::id()));
    std::fs::write(&tmp, serde_json::to_string(meeting).unwrap_or_default())?;
    std::fs::rename(&tmp, &path)?;
    Ok(path)
}

/// Set-ActiveMeeting: activating a week never carries the previous week's
/// on-air state — overlay hidden on the cover, QR/video/selections/theme
/// cleared, timeline resynced and reset.
pub fn activate(root: &Path, state: &mut Value, mut meeting: Value, source: &str) {
    if meeting["publication"].is_object() {
        // Theme is derived from the current cover (Get-PublicationTheme);
        // recomputing here means a cached/previous theme never carries over.
        let cover = meeting["publication"]["coverPath"]
            .as_str()
            .unwrap_or("")
            .to_string();
        let editorial = meeting["publication"]["editorialColor"]
            .as_str()
            .unwrap_or("")
            .to_string();
        meeting["publication"]["theme"] = crate::theme::publication_theme(root, &cover, &editorial);
    }
    // Weekend part titles are the numbered defaults ("1. Discurso
    // Público" / "2. Estudo de A Sentinela"). Cached weeks from before
    // carry the bare talk name / article title; normalize only those
    // known defaults, never an operator-customized title.
    let profile = crate::meeting_data::SourceProfile::for_language(
        meeting["language"].as_str().unwrap_or("pt"),
    );
    if meeting["type"] == "weekend" {
        let watchtower_title = meeting["watchtower"]["title"]
            .as_str()
            .unwrap_or("")
            .to_string();
        if let Some(parts) = meeting["program"].as_array_mut() {
            for part in parts.iter_mut() {
                let title = part["title"].as_str().unwrap_or("").trim().to_string();
                let id = part["id"].as_str().unwrap_or("").to_string();
                if id.ends_with("-talk")
                    && (title.is_empty()
                        || title.eq_ignore_ascii_case(&profile.public_talk_title)
                        || title.eq_ignore_ascii_case(&profile.public_talk_label))
                {
                    part["title"] = json!(format!("1. {}", profile.public_talk_title));
                } else if id.ends_with("-study")
                    && (title.is_empty()
                        || title == part["study"]["title"].as_str().unwrap_or("\0")
                        || (!watchtower_title.is_empty() && title == watchtower_title)
                        || title.eq_ignore_ascii_case(&profile.watchtower_study_title)
                        || title.eq_ignore_ascii_case(&profile.watchtower_study_label))
                {
                    part["title"] = json!(format!("2. {}", profile.watchtower_study_title));
                }
            }
        }
    }
    let meeting_type = meeting["type"].as_str().unwrap_or("").to_string();
    let program = meeting["program"].as_array().cloned().unwrap_or_default();
    let ids_where = |keep: &dyn Fn(&Value) -> bool| -> Vec<Value> {
        program
            .iter()
            .filter(|part| keep(part))
            .filter_map(|part| part["id"].as_str().map(|id| json!(id)))
            .collect()
    };
    // QR inside a part is manual-only: seeded solely from an explicit
    // display.qr=true the operator saved in the part options, never
    // auto-enabled just because the study has a document/QR resource.
    let part_qr_ids = ids_where(&|part| part["display"]["qr"] == json!(true));
    // Image shows by default (incl. both study parts); only an explicit
    // display.image=false the operator saved hides it.
    let part_image_hidden_ids = ids_where(&|part| part["display"]["image"] == json!(false));
    // Optional study data on by default for the Watchtower study and
    // the congregation Bible study (explicit display.study=false wins);
    // any other part only when the operator explicitly turned it on.
    let study_detail_ids = ids_where(&|part| {
        let has_study_content = ["title", "book", "subject"].iter().any(|field| {
            !part["study"][field]
                .as_str()
                .unwrap_or("")
                .trim()
                .is_empty()
        });
        has_study_content
            && ((profile.is_default_study_part(&meeting_type, part)
                && part["display"]["study"] != json!(false))
                || part["display"]["study"] == json!(true))
    });
    let selected = state["overlay"]["selectedPartId"]
        .as_str()
        .unwrap_or("")
        .to_string();
    let selected = if program
        .iter()
        .any(|part| part["id"].as_str() == Some(&selected))
    {
        selected
    } else {
        program
            .first()
            .and_then(|part| part["id"].as_str())
            .unwrap_or("")
            .to_string()
    };
    state["meeting"] = meeting;
    state["overlay"]["visible"] = json!(false);
    state["overlay"]["mode"] = json!("cover");
    state["overlay"]["activeSpeakerIndices"] = json!([]);
    state["overlay"]["selectedPartId"] = json!(selected.clone());
    state["overlay"]["activePartId"] = json!(selected);
    state["overlay"]["resource"] = json!({
        "label": "", "title": "", "subtitle": "", "url": "",
        "caption": "Leia no site", "items": [],
    });
    state["overlay"]["studyMaterialIndex"] = json!(0);
    state["overlay"]["video"] = json!({
        "url": "", "poster": "", "sourceId": "", "duration": 0,
        "playing": false, "title": "", "description": "", "currentTime": 0,
        "volume": 100, "desiredPlaying": false, "observedStatus": "idle",
        "showTitle": false, "sectionKey": "neutral", "partId": "",
    });
    state["settings"]["partQrIds"] = Value::Array(part_qr_ids);
    state["settings"]["partImageHiddenIds"] = Value::Array(part_image_hidden_ids);
    state["settings"]["partStudyDetailsIds"] = Value::Array(study_detail_ids);
    crate::timeline::sync_schedule(
        state,
        &[],
        &crate::meeting_data::SourceProfile::for_language(
            state["meeting"]["language"].as_str().unwrap_or("pt"),
        )
        .opening_comments_label,
    );
    crate::timeline::reset(state);
    state["activity"]["onlineStatus"] = json!(source);
    state["lastError"] = json!("");
    state["startup"] = json!({"status": "ready", "progress": 100, "message": ""});
}

fn week_folders(dir: &Path) -> Vec<(String, PathBuf, SystemTime)> {
    let mut folders: Vec<(String, PathBuf, SystemTime)> = std::fs::read_dir(dir)
        .map(|entries| {
            entries
                .flatten()
                .filter(|entry| entry.path().is_dir())
                .filter_map(|entry| {
                    let name = entry.file_name().to_str()?.to_string();
                    let bits: Vec<&str> = name.split('-').collect();
                    let valid = bits.len() == 3
                        && bits[0] == "week"
                        && bits[1].len() == 4
                        && bits[1].chars().all(|c| c.is_ascii_digit())
                        && bits[2].len() == 2
                        && bits[2].chars().all(|c| c.is_ascii_digit());
                    if !valid {
                        return None;
                    }
                    let modified = entry
                        .metadata()
                        .and_then(|m| m.modified())
                        .unwrap_or(SystemTime::UNIX_EPOCH);
                    Some((name, entry.path(), modified))
                })
                .collect()
        })
        .unwrap_or_default();
    folders.sort_by_key(|a| std::cmp::Reverse(a.2));
    folders
}

fn walk_files(dir: &Path, out: &mut Vec<PathBuf>) {
    if let Ok(entries) = std::fs::read_dir(dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if path.is_dir() {
                walk_files(&path, out);
            } else {
                out.push(path);
            }
        }
    }
}

fn cached_meetings(root: &Path) -> Vec<Value> {
    let mut files = Vec::new();
    walk_files(&root.join("cache/weeks"), &mut files);
    files
        .iter()
        .filter(|path| {
            path.file_name()
                .and_then(|n| n.to_str())
                .is_some_and(|name| {
                    ["midweek", "meeting", "weekend"].iter().any(|prefix| {
                        name == format!("{prefix}.json")
                            || (name.starts_with(&format!("{prefix}-")) && name.ends_with(".json"))
                    })
                })
        })
        .filter_map(|path| {
            std::fs::read_to_string(path)
                .ok()
                .and_then(|text| serde_json::from_str(&text).ok())
        })
        .collect()
}

fn local_cache_file(root: &Path, url: &str) -> Option<PathBuf> {
    let clean = url.split('?').next()?.trim_start_matches('/');
    // Backslash is a separator on Windows: "cache/..\\..\\x" must not slip
    // past the ".." segment check and escape root/cache when deleted.
    if !clean.starts_with("cache/")
        || clean.contains('\\')
        || clean.split('/').any(|part| part == ".." || part.is_empty())
    {
        return None;
    }
    // Canonical prefix check (also defeats symlink escapes): only a real
    // file under root/cache is deletable; anything else is left alone.
    let base = root.join("cache").canonicalize().ok()?;
    let target = root.join(clean).canonicalize().ok()?;
    target.starts_with(&base).then_some(target)
}

/// Remove-OldWeekCache and friends: keeps the active week plus the newest
/// folders up to `keep_weeks`, and returns ids of expired scoped
/// mediaItems for the caller to drop from state.
pub fn prune(
    root: &Path,
    keep_weeks: i64,
    active_meeting: Option<&Value>,
    media_items: &[Value],
) -> Vec<String> {
    let keep_weeks = keep_weeks.clamp(1, 52) as usize;
    let weeks_root = root.join("cache/weeks");
    let folders = week_folders(&weeks_root);
    let mut keep: HashSet<String> = HashSet::new();
    if let Some(meeting) = active_meeting {
        if let (Some(year), Some(week)) = (meeting["year"].as_i64(), meeting["week"].as_i64()) {
            keep.insert(week_scope(year, week));
        }
    }
    for (name, _, _) in &folders {
        if keep.len() >= keep_weeks {
            break;
        }
        keep.insert(name.clone());
    }
    for (name, path, _) in &folders {
        if !keep.contains(name) {
            let _ = std::fs::remove_dir_all(path);
        }
    }
    for (name, path, _) in week_folders(&root.join("cache/external")) {
        if !keep.contains(&name) {
            let _ = std::fs::remove_dir_all(path);
        }
    }

    // Scoped custom media expires with its week (files + state entries).
    let mut expired_ids = Vec::new();
    for item in media_items {
        let scope = item["scope"].as_str().unwrap_or("");
        if scope.is_empty() || keep.contains(&format!("week-{scope}")) {
            continue;
        }
        for field in ["url", "poster"] {
            if let Some(file) = item[field]
                .as_str()
                .and_then(|url| local_cache_file(root, url))
            {
                let _ = std::fs::remove_file(file);
            }
        }
        if let Some(id) = item["id"].as_str() {
            expired_ids.push(id.to_string());
        }
    }

    let meetings = cached_meetings(root);

    // Generated part images no kept snapshot references anymore.
    for (name, folder, _) in week_folders(&weeks_root) {
        if !keep.contains(&name) {
            continue;
        }
        let mut referenced: HashSet<String> = HashSet::new();
        let mut files = Vec::new();
        walk_files(&folder, &mut files);
        let snapshots: Vec<Value> = files
            .iter()
            .filter(|path| path.extension().is_some_and(|ext| ext == "json"))
            .filter_map(|path| {
                std::fs::read_to_string(path)
                    .ok()
                    .and_then(|text| serde_json::from_str(&text).ok())
            })
            .collect();
        if snapshots.is_empty() {
            continue;
        }
        for meeting in &snapshots {
            if let Some(parts) = meeting["program"].as_array() {
                for part in parts {
                    for value in [&part["imagePath"], &part["study"]["imagePath"]] {
                        if let Some(file) = value.as_str().and_then(|url| {
                            url.split('?')
                                .next()?
                                .rsplit('/')
                                .next()
                                .map(str::to_string)
                        }) {
                            referenced.insert(file);
                        }
                    }
                }
            }
        }
        for file in files {
            let Some(name) = file.file_name().and_then(|n| n.to_str()) else {
                continue;
            };
            let generated = name.starts_with("week-")
                && name.contains("-part-")
                && [".jpg", ".jpeg", ".png"]
                    .iter()
                    .any(|ext| name.ends_with(ext));
            if generated && !referenced.contains(name) {
                let _ = std::fs::remove_file(&file);
            }
        }
    }

    // Shared covers referenced by a kept week (or the active meeting).
    let mut keep_covers: HashSet<String> = HashSet::new();
    for meeting in meetings.iter().chain(active_meeting) {
        if let Some(name) = meeting["publication"]["coverPath"]
            .as_str()
            .and_then(|url| url.split('?').next()?.rsplit('/').next())
            .filter(|name| !name.is_empty())
        {
            keep_covers.insert(name.to_string());
        }
    }
    if let Ok(entries) = std::fs::read_dir(root.join("cache/shared/covers")) {
        for entry in entries.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            let generated = (name.starts_with("cover-") || name.starts_with("study-cover-"))
                && [".jpg", ".jpeg", ".png"]
                    .iter()
                    .any(|ext| name.ends_with(ext));
            if generated && !keep_covers.contains(&name) {
                let _ = std::fs::remove_file(entry.path());
            }
        }
    }

    // Shared downloaded media: referenced by a kept week, or fetched in the
    // last two weeks (Remove-UnusedSharedMedia).
    let mut referenced: HashSet<String> = HashSet::new();
    for meeting in meetings.iter().chain(active_meeting) {
        if let Some(items) = meeting["mediaLibrary"].as_array() {
            collect_referenced(items, &mut referenced);
        }
    }
    let cutoff = SystemTime::now() - Duration::from_secs(14 * 24 * 3600);
    if let Ok(entries) = std::fs::read_dir(root.join("cache/shared/media")) {
        for entry in entries.flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            let base = name
                .strip_suffix(".json")
                .or_else(|| name.strip_suffix(".part"))
                .unwrap_or(&name);
            let recent = entry
                .metadata()
                .and_then(|m| m.modified())
                .is_ok_and(|modified| modified >= cutoff);
            if !referenced.contains(base) && !recent {
                let _ = std::fs::remove_file(entry.path());
            }
        }
    }
    expired_ids
}

/// Names in cache/shared/media that items still point at. Official
/// library URLs are remote (https://…jw-cdn.org/…/file.mp4) and the
/// file on disk carries a hash prefix (download::local_name), so the
/// basename alone never matches — collecting only it deleted videos
/// of the active meeting under quota pressure.
fn collect_referenced(items: &[Value], referenced: &mut HashSet<String>) {
    for item in items {
        for key in ["url", "canonicalUrl"] {
            let Some(url) = item[key].as_str() else {
                continue;
            };
            if let Some(name) = crate::download::local_name(url) {
                referenced.insert(name);
            } else if let Some(name) = url
                .split('?')
                .next()
                .and_then(|u| u.rsplit('/').next())
                .filter(|name| !name.is_empty())
            {
                referenced.insert(name.to_string());
            }
        }
    }
}

/// Bytes under one directory, without following symlinks.
fn dir_bytes(dir: &Path) -> u64 {
    fn walk(dir: &Path) -> u64 {
        let mut total = 0u64;
        if let Ok(entries) = std::fs::read_dir(dir) {
            for entry in entries.flatten() {
                let Ok(kind) = entry.file_type() else {
                    continue;
                };
                if kind.is_symlink() {
                    continue;
                }
                if kind.is_dir() {
                    total = total.saturating_add(walk(&entry.path()));
                } else if let Ok(meta) = entry.metadata() {
                    total = total.saturating_add(meta.len());
                }
            }
        }
        total
    }
    walk(dir)
}

/// Total bytes under root/cache, without following symlinks.
pub fn cache_bytes(root: &Path) -> u64 {
    dir_bytes(&root.join("cache"))
}

/// Byte quota: drop oldest non-active weeks until the cache fits.
/// Never touches the active week, manual media or shared files.
fn enforce_quota(root: &Path, state: &Value, items: &[Value]) -> Vec<String> {
    let quota = state["settings"]["cacheMaxGb"]
        .as_i64()
        .unwrap_or(8)
        .clamp(2, 64) as u64
        * 1024
        * 1024
        * 1024;
    enforce_quota_bytes(root, quota, state, items)
}

fn enforce_quota_bytes(root: &Path, quota: u64, state: &Value, items: &[Value]) -> Vec<String> {
    // One full walk, then subtract what each deletion frees: re-walking
    // the whole cache per folder was O(weeks x files).
    let mut total = cache_bytes(root);
    if total <= quota {
        return Vec::new();
    }
    let active_name = if state["meeting"].is_object() {
        match (
            state["meeting"]["year"].as_i64(),
            state["meeting"]["week"].as_i64(),
        ) {
            (Some(year), Some(week)) => Some(week_scope(year, week)),
            _ => None,
        }
    } else {
        None
    };
    let mut folders = week_folders(&root.join("cache/weeks"));
    folders.reverse(); // oldest first
    let mut expired = Vec::new();
    for (name, path, _) in folders {
        if total <= quota {
            break;
        }
        if Some(&name) == active_name.as_ref() {
            continue;
        }
        let external = root.join("cache/external").join(&name);
        let freed = dir_bytes(&path) + dir_bytes(&external);
        let _ = std::fs::remove_dir_all(&path);
        let _ = std::fs::remove_dir_all(&external);
        total = total.saturating_sub(freed);
        let scope = name.strip_prefix("week-").unwrap_or(&name);
        for item in items {
            if item["scope"].as_str() == Some(scope) {
                if let Some(id) = item["id"].as_str() {
                    expired.push(id.to_string());
                }
            }
        }
    }
    // Still over: the big files live in cache/shared/media (downloaded
    // videos), which the week pass never touched — the meter stayed
    // above quota forever. Drop oldest unreferenced shared files;
    // anything the active meeting or a media item points at is kept.
    if total > quota {
        let mut referenced: HashSet<String> = HashSet::new();
        if let Some(library) = state["meeting"]["mediaLibrary"].as_array() {
            collect_referenced(library, &mut referenced);
        }
        collect_referenced(items, &mut referenced);
        let mut shared: Vec<(SystemTime, PathBuf, u64)> = Vec::new();
        if let Ok(entries) = std::fs::read_dir(root.join("cache/shared/media")) {
            for entry in entries.flatten() {
                let name = entry.file_name().to_string_lossy().to_string();
                if name.ends_with(".part") {
                    continue; // download in flight: never quota fodder
                }
                let base = name.strip_suffix(".json").unwrap_or(&name);
                if referenced.contains(base) {
                    continue;
                }
                if let Ok(meta) = entry.metadata() {
                    if meta.is_file() {
                        shared.push((
                            meta.modified().unwrap_or(SystemTime::UNIX_EPOCH),
                            entry.path(),
                            meta.len(),
                        ));
                    }
                }
            }
        }
        shared.sort_by_key(|(modified, _, _)| *modified);
        for (_, path, len) in shared {
            if total <= quota {
                break;
            }
            if std::fs::remove_file(&path).is_ok() {
                total = total.saturating_sub(len);
            }
        }
    }
    expired
}

/// What a prune actually deleted, so callers can warn/record instead
/// of deleting in silence (operator rule: no silent exclusion).
#[derive(Debug, Default, Clone)]
pub struct PruneReport {
    pub expired_ids: Vec<String>,
    pub removed_weeks: Vec<String>,
    pub freed_bytes: u64,
}

impl PruneReport {
    pub fn is_empty(&self) -> bool {
        self.expired_ids.is_empty() && self.removed_weeks.is_empty() && self.freed_bytes == 0
    }
    /// Notification-history entry describing the automatic cleanup.
    pub fn notification(&self) -> Value {
        json!({
            "id": format!("cache-prune-{}", crate::clock::now_iso_secs()),
            "message": format!(
                "Limpeza automática do cache: {} semana(s) antiga(s) e {} mídia(s) expirada(s) removidas, {} MB liberados.",
                self.removed_weeks.len(), self.expired_ids.len(),
                self.freed_bytes / 1_048_576),
            "tone": "info",
            "code": "cachePruned",
            "params": {"weeks": self.removed_weeks.len(),
                       "items": self.expired_ids.len(),
                       "mb": self.freed_bytes / 1_048_576},
            "timestamp": crate::clock::now_iso_secs(),
        })
    }
}

/// Append a notification entry (history capped at 100, as /api/notification).
pub fn push_notification(state: &mut Value, entry: Value) {
    let mut list = state["notifications"]
        .as_array()
        .cloned()
        .unwrap_or_default();
    list.retain(|n| n["id"] != entry["id"]);
    list.push(entry);
    let start = list.len().saturating_sub(100);
    state["notifications"] = Value::Array(list[start..].to_vec());
}

/// Retention from a state snapshot (settings.cacheWeeks + active meeting).
pub fn prune_for_state_report(root: &Path, state: &Value) -> PruneReport {
    let keep = state["settings"]["cacheWeeks"].as_i64().unwrap_or(3);
    let items = state["mediaItems"].as_array().cloned().unwrap_or_default();
    let active = if state["meeting"].is_object() {
        Some(&state["meeting"])
    } else {
        None
    };
    let weeks_before: HashSet<String> = week_folders(&root.join("cache/weeks"))
        .into_iter()
        .map(|(name, _, _)| name)
        .collect();
    let bytes_before = cache_bytes(root);
    let mut expired = prune(root, keep, active, &items);
    expired.extend(enforce_quota(root, state, &items));
    expired.sort();
    expired.dedup();
    let mut removed_weeks: Vec<String> = weeks_before
        .into_iter()
        .filter(|name| !root.join("cache/weeks").join(name).is_dir())
        .collect();
    removed_weeks.sort();
    PruneReport {
        expired_ids: expired,
        removed_weeks,
        freed_bytes: bytes_before.saturating_sub(cache_bytes(root)),
    }
}

pub fn drop_media_items(state: &mut Value, expired_ids: &[String]) {
    if expired_ids.is_empty() {
        return;
    }
    if let Some(items) = state["mediaItems"].as_array_mut() {
        items.retain(|item| {
            !item["id"]
                .as_str()
                .is_some_and(|id| expired_ids.iter().any(|e| e == id))
        });
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_root(tag: &str) -> PathBuf {
        let root = std::env::temp_dir().join(format!(
            "meetingpanel-weekcache-{tag}-{}",
            std::process::id()
        ));
        let _ = std::fs::remove_dir_all(&root);
        std::fs::create_dir_all(&root).unwrap();
        root
    }

    fn meeting(year: i64, week: i64, kind: &str) -> Value {
        json!({
            "year": year, "week": week, "type": kind, "language": "pt",
            "fetchedAt": crate::clock::now_iso_secs(),
            "publication": {"coverPath": "/cache/shared/covers/cover-x.jpg",
                            "theme": {"line": "#123456"}},
            "program": [{"id": "part-1", "sectionKey": if kind == "weekend" { "neutral" } else { "treasures" },
                         "study": {"documentId": "1102016001"}}],
            "mediaLibrary": [],
        })
    }

    #[test]
    fn snapshot_round_trip_and_legacy_fallback() {
        let root = temp_root("roundtrip");
        let saved = meeting(2026, 51, "midweek");
        let path = save(&root, &saved).unwrap();
        assert!(path.ends_with("cache/weeks/week-2026-51/pt/midweek.json"));
        let loaded = load_cached(&root, 2026, 51, "pt", "midweek").unwrap();
        assert_eq!(loaded["week"], 51);
        // Wrong type/language/week never loads.
        assert!(load_cached(&root, 2026, 51, "pt", "weekend").is_none());
        assert!(load_cached(&root, 2026, 51, "en", "midweek").is_none());
        assert!(load_cached(&root, 2026, 52, "pt", "midweek").is_none());
        // Legacy flat name still readable.
        let legacy_dir = root.join("cache/weeks/week-2026-50");
        std::fs::create_dir_all(&legacy_dir).unwrap();
        std::fs::write(
            legacy_dir.join("meeting-pt.json"),
            serde_json::to_string(&meeting(2026, 50, "midweek")).unwrap(),
        )
        .unwrap();
        assert!(load_cached(&root, 2026, 50, "pt", "midweek").is_some());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn seed_only_for_its_identity() {
        let root = temp_root("seed");
        assert!(seed_meeting(&root, 2026, 36, "pt", "midweek").is_some());
        assert!(seed_meeting(&root, 2026, 37, "pt", "midweek").is_none());
        assert!(seed_meeting(&root, 2026, 36, "en", "midweek").is_none());
        assert!(seed_meeting(&root, 2026, 36, "pt", "weekend").is_none());
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn activation_clears_previous_on_air_state() {
        let mut state = json!({
            "meeting": {"year": 2026, "week": 50},
            "overlay": {"visible": true, "mode": "video", "selectedPartId": "gone",
                        "activePartId": "gone", "activeSpeakerIndices": [0],
                        "studyMaterialIndex": 3,
                        "resource": {"url": "https://example.org/qr"},
                        "video": {"url": "/cache/x.mp4", "playing": true}},
            "settings": {"partQrIds": ["old"], "partImageHiddenIds": ["old"],
                         "partStudyDetailsIds": ["old"]},
            "activity": {}, "operation": {},
        });
        activate(
            Path::new("."),
            &mut state,
            meeting(2026, 51, "midweek"),
            "cached",
        );
        assert_eq!(state["overlay"]["visible"], false);
        assert_eq!(state["overlay"]["mode"], "cover");
        assert_eq!(state["overlay"]["resource"]["url"], "");
        assert_eq!(state["overlay"]["video"]["url"], "");
        assert_eq!(state["overlay"]["selectedPartId"], "part-1");
        // QR é só manual: documentId do estudo não liga sozinho.
        assert_eq!(state["settings"]["partQrIds"], json!([]));
        assert_eq!(state["settings"]["partImageHiddenIds"], json!([]));
        // Theme recomputed from this cover, not the cached #123456.
        assert_ne!(state["meeting"]["publication"]["theme"]["line"], "#123456");
        assert_eq!(state["activity"]["onlineStatus"], "cached");
    }

    #[test]
    fn activation_defaults_study_image_data_on_qr_manual_only() {
        let base = || {
            json!({
                "meeting": {}, "overlay": {}, "settings": {},
                "activity": {}, "operation": {},
            })
        };
        // Fim de semana (cache antigo: títulos sem número, discurso
        // editado com study vazio): títulos padrão numerados, imagem+
        // dados do estudo ligados, QR desligado nos dois.
        let mut state = base();
        activate(
            Path::new("."),
            &mut state,
            json!({
                "year": 2026, "week": 51, "type": "weekend", "language": "pt",
                "publication": {"coverPath": "", "theme": {}},
                "watchtower": {"title": "Título do artigo"},
                "program": [
                    {"id": "weekend-2026-51-talk", "number": 1,
                     "section": "Discurso Público", "sectionKey": "neutral",
                     "title": "Discurso Público", "study": {},
                     "display": {"image": true, "study": true, "qr": false}},
                    {"id": "weekend-2026-51-study", "number": 2,
                     "section": "ESTUDO DE A SENTINELA", "sectionKey": "neutral",
                     "title": "Título do artigo", "imagePath": "/cache/w.jpg",
                     "study": {"book": "A Sentinela", "title": "Título do artigo",
                               "documentId": "2026602", "imagePath": "/cache/w.jpg"},
                     "display": {"image": true, "study": true, "qr": false}},
                ],
                "mediaLibrary": [],
            }),
            "cached",
        );
        let program = state["meeting"]["program"].as_array().unwrap();
        assert_eq!(program[0]["title"], "1. Discurso Público");
        assert_eq!(program[1]["title"], "2. Estudo de A Sentinela");
        assert_eq!(state["settings"]["partQrIds"], json!([]));
        assert_eq!(state["settings"]["partImageHiddenIds"], json!([]));
        assert_eq!(
            state["settings"]["partStudyDetailsIds"],
            json!(["weekend-2026-51-study"])
        );

        // Meio de semana: estudo bíblico de congregação com imagem+
        // dados padrão, QR só se o operador salvou display.qr=true;
        // desligar imagem/dados no editor (display false) é respeitado.
        let mut state = base();
        activate(
            Path::new("."),
            &mut state,
            json!({
                "year": 2026, "week": 51, "type": "midweek", "language": "pt",
                "publication": {"coverPath": "", "theme": {}},
                "program": [
                    {"id": "part-1", "number": 1, "sectionKey": "treasures",
                     "title": "1. Tesouros", "study": null},
                    {"id": "part-8", "number": 8, "sectionKey": "life",
                     "title": "8. Estudo bíblico de congregação",
                     "imagePath": "/cache/s.jpg",
                     "study": {"book": "Livro", "title": "Capítulo 1",
                               "documentId": "1102016001", "imagePath": "/cache/s.jpg"}},
                    {"id": "part-9", "number": 9, "sectionKey": "life",
                     "title": "9. Estudo bíblico de congregação",
                     "study": {"book": "Livro", "title": "Capítulo 2"},
                     "display": {"image": false, "study": false, "qr": true}},
                ],
                "mediaLibrary": [],
            }),
            "cached",
        );
        assert_eq!(state["settings"]["partQrIds"], json!(["part-9"]));
        assert_eq!(state["settings"]["partImageHiddenIds"], json!(["part-9"]));
        assert_eq!(state["settings"]["partStudyDetailsIds"], json!(["part-8"]));
    }

    #[test]
    fn local_cache_file_rejects_traversal() {
        let root = temp_root("traversal");
        let inside = root.join("cache/external/week-2026-49/custom.jpg");
        std::fs::create_dir_all(inside.parent().unwrap()).unwrap();
        std::fs::write(&inside, b"x").unwrap();
        std::fs::write(root.join("secret.txt"), b"x").unwrap();
        assert!(local_cache_file(&root, "/cache/external/week-2026-49/custom.jpg").is_some());
        for evil in [
            "/cache/../secret.txt",
            "/cache/..\\secret.txt",
            "/cache/external/..\\..\\secret.txt",
            "cache\\..\\secret.txt",
            "/cache//../secret.txt",
            "/storage/state.json",
        ] {
            assert!(local_cache_file(&root, evil).is_none(), "{evil}");
        }
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn prune_keeps_active_and_newest_weeks() {
        let root = temp_root("prune");
        for week in [48, 49, 50, 51] {
            save(&root, &meeting(2026, week, "midweek")).unwrap();
            let external = root.join(format!("cache/external/week-2026-{week}/pt/midweek/manual"));
            std::fs::create_dir_all(&external).unwrap();
            std::fs::write(external.join("custom.jpg"), b"x").unwrap();
            std::thread::sleep(Duration::from_millis(15));
        }
        let active = meeting(2026, 48, "midweek");
        let items = vec![
            json!({"id": "old", "scope": "2026-49",
                   "url": "/cache/external/week-2026-49/pt/midweek/manual/custom.jpg"}),
            json!({"id": "kept", "scope": "2026-51", "url": ""}),
        ];
        let expired = prune(&root, 2, Some(&active), &items);
        assert_eq!(expired, vec!["old".to_string()]);
        // Active (48) + newest (51) survive; 49/50 gone in both trees.
        for week in [48, 51] {
            assert!(root.join(format!("cache/weeks/week-2026-{week}")).is_dir());
        }
        for week in [49, 50] {
            assert!(!root.join(format!("cache/weeks/week-2026-{week}")).exists());
            assert!(!root
                .join(format!("cache/external/week-2026-{week}"))
                .exists());
        }
        let _ = std::fs::remove_dir_all(&root);
    }
    #[test]
    fn prune_report_names_removed_weeks_and_items() {
        // Automatic deletion must be reportable, never silent.
        let root = temp_root("prune-report");
        for week in [48, 49, 50, 51] {
            save(&root, &meeting(2026, week, "midweek")).unwrap();
            std::thread::sleep(Duration::from_millis(15));
        }
        let state = json!({
            "meeting": meeting(2026, 51, "midweek"),
            "settings": {"cacheWeeks": 2, "cacheMaxGb": 8},
            "mediaItems": [{"id": "old", "scope": "2026-48", "url": ""}],
            "notifications": [],
        });
        let report = prune_for_state_report(&root, &state);
        assert_eq!(report.removed_weeks, ["week-2026-48", "week-2026-49"]);
        assert_eq!(report.expired_ids, ["old"]);
        assert!(!report.is_empty());
        let mut state = state;
        push_notification(&mut state, report.notification());
        assert_eq!(state["notifications"][0]["code"], "cachePruned");
        assert_eq!(state["notifications"][0]["params"]["weeks"], 2);
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn quota_drops_oldest_never_active() {
        let root = temp_root("quota");
        for week in [48, 49, 50] {
            let dir = root.join(format!("cache/weeks/week-2026-{week}"));
            std::fs::create_dir_all(&dir).unwrap();
            std::fs::write(dir.join("media.bin"), vec![0u8; 1000]).unwrap();
            std::thread::sleep(Duration::from_millis(15));
        }
        let state = json!({"meeting": {"year": 2026, "week": 48}, "settings": {"cacheMaxGb": 8}});
        enforce_quota_bytes(&root, 1500, &state, &[]);
        assert!(root.join("cache/weeks/week-2026-48").is_dir());
        assert!(!root.join("cache/weeks/week-2026-49").exists());
        assert!(cache_bytes(&root) <= 1500);
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn quota_reaches_shared_media_but_keeps_referenced() {
        let root = temp_root("quota-shared");
        let shared = root.join("cache/shared/media");
        std::fs::create_dir_all(&shared).unwrap();
        std::fs::write(shared.join("orphan.mp4"), vec![0u8; 2000]).unwrap();
        std::fs::write(shared.join("downloading.mp4.part"), vec![0u8; 2000]).unwrap();
        std::thread::sleep(Duration::from_millis(15));
        // Real shape: remote CDN URL, hash-prefixed file on disk.
        let url = "https://b.jw-cdn.org/path/kept.mp4?x=1";
        let kept_name = crate::download::local_name(url).unwrap();
        std::fs::write(shared.join(&kept_name), vec![0u8; 1000]).unwrap();
        let state = json!({"meeting": {"year": 2026, "week": 48,
            "mediaLibrary": [{"url": url}]},
            "settings": {"cacheMaxGb": 8}});
        enforce_quota_bytes(&root, 1500, &state, &[]);
        assert!(
            !shared.join("orphan.mp4").exists(),
            "orfao sai p/ caber na quota"
        );
        assert!(shared.join(&kept_name).exists(), "referenciado nunca sai");
        assert!(
            shared.join("downloading.mp4.part").exists(),
            ".part em andamento fica"
        );
        let _ = std::fs::remove_dir_all(&root);
    }
}
