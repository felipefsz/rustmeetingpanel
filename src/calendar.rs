//! GET /api/calendar — Memorial date, year text and daily text.
//! Port of src/server/Calendar.ps1: public official routes only, disk cache
//! in storage/runtime/calendar.json, offline fallback with last good data.
//! An incomplete round stamps a short negative entry (`negativeUntil`,
//! internal to the cache file) so failure/absence is not re-fetched on
//! every call; see NEGATIVE_TTL_SECS.
//!
//! Left out / notes for integration:
//! - Daily-text URL stays hardcoded to Portuguese, exactly like PowerShell.
//! - writtenLanguage maps pt->T / en->E inline (config/source-languages.json
//!   is not read yet; unknown languages fall back to T).
//! - Get-RemoteText host allowlist/fallback candidates are not ported; URLs
//!   here are fixed official hosts with a 10 s timeout.

use crate::AppState;
use axum::{
    extract::State,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::{path::PathBuf, sync::Arc, time::Duration};

fn cache_path(app: &AppState) -> PathBuf {
    app.root
        .join("storage")
        .join("runtime")
        .join("calendar.json")
}

/// Negative-cache TTL after an incomplete refresh round (a source failed
/// or was absent: hub down/off-season Memorial, daily/year text missing,
/// assembly search or congregation tiling failed). One round is up to
/// ~21 sequential requests (16 tiling searches alone), and the panel
/// calls this on every load, so without a negative entry an offline hub
/// is re-hammered on each reload and each caller waits out the timeouts.
/// The data is day-granular (daily text) or slower (Memorial, assembly),
/// so 10 minutes hides no meaningful recovery: a fixed network is picked
/// up on the first call after the TTL, while amplification is bounded to
/// at most 6 rounds/hour per profile regardless of caller count.
const NEGATIVE_TTL_SECS: i64 = 10 * 60;

/// Everything a round is supposed to deliver is present for today.
/// Assembly events / meeting times are excluded: legitimately empty when
/// no circuit/congregation is configured, so their failure is tracked
/// separately at the fetch site instead of inferred from absence here.
fn cache_complete(cache: &Value, today: &str) -> bool {
    let non_empty = |key: &str| cache[key].as_str().is_some_and(|v| !v.is_empty());
    non_empty("memorialDate")
        && cache["dailyDate"].as_str() == Some(today)
        && non_empty("dailyText")
        && non_empty("yearText")
}

/// A negative entry only ever suppresses refreshes for the exact profile
/// key it was stamped under: switching congregation (or editing its
/// manual dates/circuit/language, all part of the key) retries at once
/// and never serves the other profile's fallback. An until implausibly
/// far ahead (clock moved backwards, hand-edited file) fails open to a
/// refresh instead of hiding recovery.
fn negative_active(cache: &Value, profile_key: &str, now_unix: i64) -> bool {
    cache["profileKey"].as_str() == Some(profile_key)
        && cache["negativeUntil"]
            .as_i64()
            .is_some_and(|until| until > now_unix && until - now_unix <= NEGATIVE_TTL_SECS)
}

/// Refresh unless the cache is fresh-and-complete for this profile, or a
/// negative entry for this profile is still within its TTL (serve the
/// last good data meanwhile). A present-but-expired negative entry means
/// the last round was incomplete even if the visible fields look fresh
/// (e.g. only the assembly search failed), so it must retry, not be
/// masked by the fresh check until tomorrow.
fn should_refresh(cache: Option<&Value>, profile_key: &str, today: &str, now_unix: i64) -> bool {
    let Some(cache) = cache else { return true };
    if cache["profileKey"].as_str() != Some(profile_key) {
        return true;
    }
    if negative_active(cache, profile_key, now_unix) {
        return false;
    }
    !(cache["fetchedOn"].as_str() == Some(today)
        && cache_complete(cache, today)
        && cache.get("negativeUntil").is_none())
}

/// Stamp the round outcome: incomplete rounds get a negative entry
/// (TTL counted from the end of the round, which may itself have taken
/// minutes of timeouts); a complete round clears any previous entry.
fn stamp_outcome(info: &mut Value, incomplete: bool, now_unix: i64) {
    if incomplete {
        info["negativeUntil"] = json!(now_unix + NEGATIVE_TTL_SECS);
    } else if let Some(object) = info.as_object_mut() {
        object.remove("negativeUntil");
    }
}

/// Response copy of a cached calendar: the negative entry is internal
/// bookkeeping (kept on disk, never served), and the derived fields are
/// recomputed so a fallback served across midnight does not claim
/// yesterday's daily text is fresh or yesterday's Memorial countdown.
/// First non-empty text among candidate keys (hub payloads name the
/// theme/scripture differently per event type; absent stays empty,
/// never invented). Nested objects expose text/title/name.
fn hub_text(item: &Value, keys: &[&str]) -> String {
    for key in keys {
        match &item[key] {
            Value::String(text) if !text.trim().is_empty() => return text.trim().to_string(),
            Value::Object(_) => {
                for inner in ["text", "title", "name"] {
                    if let Some(text) = item[key][inner].as_str().filter(|t| !t.trim().is_empty()) {
                        return text.trim().to_string();
                    }
                }
            }
            _ => {}
        }
    }
    String::new()
}

/// Circuit name as the official sites write it → (section, group).
/// Brazil: "CE-015 A" → ("CE-015", "A"); a trailing space-separated A/B
/// is the assembly group. USA: "FL-27", "FL-62-S" (Spanish), "FL-26-A-CR",
/// "FL- 1" (space-padded number) — the suffix is language/section, part
/// of the circuit itself, never the A/B group, so it stays in the
/// section and the group is empty. Manual editing always wins over
/// whatever this parses (the fields stay free text + A/B buttons).
fn parse_circuit_name(name: &str) -> (String, String) {
    let normalized = name
        .trim()
        .to_uppercase()
        .split_whitespace()
        .collect::<Vec<_>>()
        .join(" ");
    if let Some((section, group)) = normalized.rsplit_once(' ') {
        if group == "A" || group == "B" {
            return (section.replace(' ', ""), group.to_string());
        }
    }
    (normalized.replace(' ', ""), String::new())
}

/// Does a hub `circuitSectionName` belong to the configured circuit?
/// Exact after normalization ("CE-015 A" = CE-015+A, "FL- 1" = FL-1,
/// "FL-62-S" = FL-62-S). Without a group, the A/B variants of the same
/// section also match (ambiguity between them is resolved by
/// confirmed_events), and a language suffix matches its base
/// (manual "FL-62" finds "FL-62-S") — but never a longer number
/// ("FL-1" must not match "FL-14").
fn circuit_matches(section_name: &str, circuit: &str, group: &str) -> bool {
    let (section, section_group) = parse_circuit_name(section_name);
    let circuit = circuit.trim().to_uppercase().replace(' ', "");
    if circuit.is_empty() || section.is_empty() {
        return false;
    }
    if !group.is_empty() {
        return section == circuit && section_group == group;
    }
    if section == circuit {
        return true;
    }
    section.strip_prefix(&circuit).is_some_and(|rest| {
        rest.starts_with('-') && !rest[1..].starts_with(|c: char| c.is_ascii_digit())
    })
}

/// Country code hinted by a hub congregation name: USA names end in
/// "(USA)" ("Miami Gardens - North Miami FL (USA)"), Brazilian names
/// carry only the UF ("Central - Pacajus CE"). Other countries may
/// carry their own "(XXX)"; absent a hint the caller tries BRA first.
fn country_hint(name: &str) -> String {
    let mut rest = name;
    while let Some(open) = rest.rfind('(') {
        let Some(close) = rest[open..].find(')') else {
            break;
        };
        let inside = &rest[open + 1..open + close];
        if inside.len() == 3 && inside.bytes().all(|b| b.is_ascii_alphabetic()) {
            return inside.to_uppercase();
        }
        rest = &rest[..open];
    }
    String::new()
}

/// The hub search is by UF bounds with no circuit filter, so it returns
/// every convention in the state (consecutive weekends, other circuits).
/// Marking them all put a row of wrong "Congresso" dots on the calendar.
/// A convention is only confirmed when the search yields ONE distinct
/// date range; several ranges are ambiguous (which circuit is ours?)
/// and none is marked — the manual profile date still wins and the
/// status reports notFound so Settings can say so. Same rule for
/// assemblies matched without a group: A and B on different dates is
/// ambiguous, one section (or one date) is confirmed. A generic label
/// shared by both groups (no A/B suffix) is no proof of one section:
/// 2+ distinct dates without a known group stay ambiguous. With the
/// group set, only the exact section matched, so its dates (circuit
/// overseer + branch representative) are both ours.
fn confirmed_events(events: Vec<Value>, group_known: bool) -> Vec<Value> {
    let mut conventions: Vec<Value> = Vec::new();
    let mut assemblies: Vec<Value> = Vec::new();
    let mut rest: Vec<Value> = Vec::new();
    for event in events {
        match event["kind"].as_str() {
            Some("convention") => conventions.push(event),
            Some("assembly") => assemblies.push(event),
            _ => rest.push(event),
        }
    }
    let distinct = |list: &[Value], key: fn(&Value) -> String| {
        let mut seen: Vec<String> = Vec::new();
        for event in list {
            let value = key(event);
            if !seen.contains(&value) {
                seen.push(value);
            }
        }
        seen
    };
    let convention_ranges = distinct(&conventions, |e| {
        format!(
            "{}|{}",
            e["date"].as_str().unwrap_or(""),
            e["endDate"].as_str().unwrap_or("")
        )
    });
    if convention_ranges.len() == 1 {
        conventions.truncate(1);
        rest.extend(conventions);
    }
    let assembly_dates = distinct(&assemblies, |e| {
        e["date"].as_str().unwrap_or("").to_string()
    });
    if group_known || assembly_dates.len() <= 1 {
        rest.extend(assemblies);
    }
    rest
}

fn hub_event(kind: &str, item: &Value, label: String) -> Value {
    let date = hub_text(item, &["date", "startDate"]);
    let end = hub_text(item, &["endDate"]);
    json!({
        "kind": kind,
        "date": date,
        "endDate": if end.is_empty() { date.clone() } else { end },
        "label": label,
        "venue": hub_text(item, &["venueName", "venue", "locationName", "location"]),
        // Theme/title and theme scripture only when the hub sends them.
        "theme": hub_text(item, &["theme", "eventTheme", "themeTitle", "title", "eventTitle", "name"]),
        "scripture": hub_text(item, &["themeScripture", "scripture", "themeText", "bibleText", "text"]),
        "source": "hub",
        "manual": false,
    })
}

/// Consumable atypical dates for week pickers (panel + mobile):
/// Memorial, convention, assembly and circuit-visit week, each with
/// ISO date/endDate, label, theme/scripture/venue when known and
/// origin (`hub` = official site, `manual` = typed in the profile).
/// Past dates are dropped: the indication disappears once it passes.
fn special_dates(info: &Value, visit_week: &str, today: &str) -> Vec<Value> {
    let mut out: Vec<Value> = Vec::new();
    let memorial = info["memorialDate"].as_str().unwrap_or("");
    if !memorial.is_empty() && memorial >= today {
        out.push(json!({
            "kind": "memorial", "date": memorial, "endDate": memorial,
            "label": "Celebração", "theme": "", "scripture": "", "venue": "",
            "source": info["memorialSource"].as_str().unwrap_or("hub"),
        }));
    }
    for event in info["events"].as_array().into_iter().flatten() {
        let end = event["endDate"]
            .as_str()
            .unwrap_or_else(|| event["date"].as_str().unwrap_or(""));
        if event["date"].as_str().is_some_and(|d| !d.is_empty()) && end >= today {
            out.push(json!({
                "kind": event["kind"].clone(),
                "date": event["date"].clone(),
                "endDate": if end.is_empty() { event["date"].clone() } else { json!(end) },
                "label": event["label"].clone(),
                "theme": event["theme"].as_str().unwrap_or(""),
                "scripture": event["scripture"].as_str().unwrap_or(""),
                "venue": event["venue"].as_str().unwrap_or(""),
                "source": event["source"].as_str()
                    .unwrap_or(if event["manual"] == json!(true) { "manual" } else { "hub" }),
            }));
        }
    }
    // Visit week is manual-only (the hub does not publish it): "2027-W03"
    // becomes that Monday..Sunday so pickers can mark the whole week.
    if let Some((year, week)) = visit_week
        .split_once("-W")
        .and_then(|(y, w)| Some((y.parse::<i64>().ok()?, w.parse::<i64>().ok()?)))
    {
        if let Ok(monday) =
            jiff::civil::ISOWeekDate::new(year as i16, week as i8, jiff::civil::Weekday::Monday)
        {
            let monday = monday.date();
            let sunday = monday
                .checked_add(jiff::Span::new().days(6))
                .unwrap_or(monday);
            if sunday.to_string().as_str() >= today {
                out.push(json!({
                    "kind": "visit", "date": monday.to_string(), "endDate": sunday.to_string(),
                    "label": "Visita do viajante", "theme": "", "scripture": "", "venue": "",
                    "source": "manual",
                }));
            }
        }
    }
    out.sort_by(|a, b| a["date"].as_str().cmp(&b["date"].as_str()));
    out
}

fn serve_cached(cache: &Value, today: &str, visit_week: &str) -> Value {
    let mut served = cache.clone();
    if let Some(object) = served.as_object_mut() {
        object.remove("negativeUntil");
        // profileKey embeds the congregation guid/circuit/manual dates
        // and fetchedOn is bookkeeping; the frontend reads neither, and
        // the view role may call this endpoint.
        object.remove("profileKey");
        object.remove("fetchedOn");
    }
    served["dailyStale"] = json!(served["dailyDate"].as_str() != Some(today));
    // A past Memorial/event no longer indicates anything.
    if served["memorialDate"]
        .as_str()
        .is_some_and(|d| !d.is_empty() && d < today)
    {
        served["memorialDate"] = json!("");
        served["memorialSource"] = json!("");
        if let Some(object) = served.as_object_mut() {
            object.remove("memorialManual");
        }
    }
    if let Some(events) = served["events"].as_array() {
        let kept: Vec<Value> = events
            .iter()
            .filter(|event| {
                let end = event["endDate"]
                    .as_str()
                    .unwrap_or_else(|| event["date"].as_str().unwrap_or(""));
                end >= today
            })
            .cloned()
            .collect();
        served["events"] = json!(kept);
    }
    served["specialDates"] = json!(special_dates(&served, visit_week, today));
    served["memorialDays"] = match served["memorialDate"]
        .as_str()
        .and_then(|d| d.parse::<jiff::civil::Date>().ok())
        .zip(today.parse::<jiff::civil::Date>().ok())
    {
        Some((memorial, today_date)) => {
            json!(memorial.duration_since(today_date).as_secs() / 86400)
        }
        None => Value::Null,
    };
    served
}

fn html_text(html: &str) -> String {
    // Strip script/style blocks, then tags; decode common entities; collapse space.
    let mut text = String::with_capacity(html.len());
    let lower = html.to_lowercase();
    let mut rest = html;
    let mut rest_lower = lower.as_str();
    loop {
        let script = rest_lower.find("<script");
        let style = rest_lower.find("<style");
        let (start, close) = match (script, style) {
            (Some(a), Some(b)) if a <= b => (a, "</script>"),
            (Some(a), None) => (a, "</script>"),
            (_, Some(b)) => (b, "</style>"),
            (None, None) => break,
        };
        text.push_str(&rest[..start]);
        text.push(' ');
        match rest_lower[start..].find(close) {
            Some(end) => {
                let cut = start + end + close.len();
                rest = &rest[cut..];
                rest_lower = &rest_lower[cut..];
            }
            None => {
                rest = "";
                break;
            }
        }
    }
    text.push_str(rest);

    let mut out = String::with_capacity(text.len());
    let mut in_tag = false;
    for ch in text.chars() {
        match ch {
            '<' => in_tag = true,
            '>' => {
                in_tag = false;
                out.push(' ');
            }
            _ if !in_tag => out.push(ch),
            _ => {}
        }
    }
    let decoded = out
        .replace("&nbsp;", " ")
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
        .replace("&mdash;", "—")
        .replace("&ndash;", "–")
        .replace("&hellip;", "…");
    decoded.split_whitespace().collect::<Vec<_>>().join(" ")
}

async fn fetch_text(client: &reqwest::Client, url: &str) -> Option<String> {
    // Byte cap: calendar pages are small; never buffer an unbounded body.
    let mut response = client
        .get(url)
        .timeout(Duration::from_secs(10))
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
    Some(String::from_utf8_lossy(&body).into_owned())
}

/// "Examine as Escrituras Diariamente … 2026 <texto>— <ref> N:N." → <texto…>
fn extract_daily_text(page_text: &str) -> Option<String> {
    let marker = "Examine as Escrituras Diariamente";
    let start = page_text.find(marker)? + marker.len();
    let tail = &page_text[start..];
    // Find a 4-digit year, then capture until "— … d:d." like the PS regex.
    let bytes = tail.as_bytes();
    let mut year_end = None;
    for i in 0..bytes.len().saturating_sub(4) {
        if bytes[i..i + 4].iter().all(u8::is_ascii_digit)
            && (i == 0 || !bytes[i - 1].is_ascii_digit())
            && !bytes[i + 4].is_ascii_digit()
        {
            year_end = Some(i + 4);
            break;
        }
    }
    let capture = tail[year_end?..].trim_start();
    let dash = capture.find('—')?;
    let after = &capture[dash..];
    // Reference tail: up to 24 chars, then digits:digits and a period.
    let colon = after.find(':')?;
    if colon > 24 + '—'.len_utf8() {
        return None;
    }
    let mut end = colon + 1;
    while end < after.len() && after.as_bytes()[end].is_ascii_digit() {
        end += 1;
    }
    // Optional spaces then '.'
    let mut dot = end;
    while dot < after.len() && after.as_bytes()[dot] == b' ' {
        dot += 1;
    }
    if after.as_bytes().get(dot) != Some(&b'.') {
        return None;
    }
    Some(capture[..dash + dot + 1].trim().to_string())
}

pub async fn calendar(State(app): State<Arc<AppState>>) -> Response {
    // Single-flight: concurrent callers share one refresh round; the rest
    // then read the fresh cache written by the first.
    static GATE: tokio::sync::Mutex<()> = tokio::sync::Mutex::const_new(());
    let _gate = GATE.lock().await;
    let path = cache_path(&app);
    let cache: Option<Value> = tokio::fs::read_to_string(&path)
        .await
        .ok()
        .and_then(|text| serde_json::from_str(text.trim_start_matches('\u{feff}')).ok());
    let today = crate::clock::now().strftime("%Y-%m-%d").to_string();
    // Calendar cache is per congregation profile: switching profiles must
    // never serve the other congregation's assembly/times.
    let (profile_key, manual) = {
        let state = app.store.snapshot().await;
        let active = state["activeProfileId"].as_str().unwrap_or("");
        let profile = state["profiles"]
            .as_array()
            .and_then(|list| list.iter().find(|p| p["id"].as_str() == Some(active)))
            .cloned()
            .unwrap_or(Value::Null);
        // sourceLanguage is part of the key: the year text is fetched in
        // that language, so a language change must not be served the old
        // text as fresh (or suppressed by a negative entry).
        let key = format!(
            "{}|{}|{}{}|{}|{}|{}|{}|{}",
            active,
            state["settings"]["congregation"]["guid"]
                .as_str()
                .unwrap_or(""),
            state["settings"]["circuitSection"].as_str().unwrap_or(""),
            state["settings"]["circuitGroup"].as_str().unwrap_or(""),
            profile["conventionDate"].as_str().unwrap_or(""),
            profile["assemblyDate"].as_str().unwrap_or(""),
            profile["memorialDate"].as_str().unwrap_or(""),
            profile["meetingTimes"],
            state["settings"]["sourceLanguage"].as_str().unwrap_or("")
        );
        (key, profile)
    };

    // Fresh-and-complete, or negative entry still in TTL: serve the last
    // good data for this profile without touching the network. The gate
    // above keeps this single-flight; sequential callers are bounded by
    // the negative TTL after a failed/incomplete round.
    let now_unix = crate::clock::now().timestamp().as_second();
    let visit_week = manual["circuitVisitWeek"]
        .as_str()
        .unwrap_or("")
        .to_string();
    if !should_refresh(cache.as_ref(), &profile_key, &today, now_unix) {
        if let Some(cache) = &cache {
            return Json(json!({"ok": true, "calendar": serve_cached(cache, &today, &visit_week)}))
                .into_response();
        }
    }

    let cached_str = |key: &str| {
        cache
            .as_ref()
            .and_then(|c| c[key].as_str())
            .unwrap_or("")
            .to_string()
    };
    // Cached values only carry over for the SAME profile: another
    // congregation's manual Memorial/assembly must never leak across.
    let same_profile = cache
        .as_ref()
        .is_some_and(|c| c["profileKey"].as_str() == Some(profile_key.as_str()));
    let mut fetched_ok = false;
    let mut info = json!({
        // Only stamped today after a successful fetch below; an offline
        // boot must not poison the cache as "fresh" for the whole day.
        "fetchedOn": cached_str("fetchedOn"),
        "profileKey": profile_key,
        "memorialDate": if same_profile && cache.as_ref().is_some_and(|c| c["memorialManual"] != json!(true)) {
            cached_str("memorialDate")
        } else { String::new() },
        "memorialDays": Value::Null,
        // Year text is language-specific and the language is in the
        // profile key: only carry it over for the same key.
        "yearText": if same_profile { cached_str("yearText") } else { String::new() },
        "dailyText": cached_str("dailyText"),
        "dailyDate": if cached_str("dailyDate").is_empty() { today.clone() } else { cached_str("dailyDate") },
        "source": "cache",
        "memorialSource": if same_profile { cached_str("memorialSource") } else { String::new() },
        "hubStatus": if same_profile {
            cache.as_ref().map(|c| c["hubStatus"].clone()).unwrap_or(json!({}))
        } else { json!({}) },
    });
    // What the hub did/didn't provide this round, so Settings can say
    // "veio do site oficial" or "não achei no site oficial" honestly:
    // found | notFound | unavailable (offline/error) | notConfigured.
    let mut hub_status = json!({
        "memorial": "unavailable", "assembly": "notConfigured",
        "convention": "notConfigured", "checkedOn": today,
    });

    let client = reqwest::Client::builder()
        .user_agent("MeetingPanel")
        .build()
        .unwrap_or_default();

    if let Some(text) = fetch_text(&client, "https://hub.jw.org/meetings/api/memorial").await {
        hub_status["memorial"] = json!("notFound");
        if let Ok(value) = serde_json::from_str::<Value>(&text) {
            if let Some(date) = value["memorialDate"].as_str().filter(|d| !d.is_empty()) {
                info["memorialDate"] = json!(date);
                info["memorialSource"] = json!("hub");
                if let Some(object) = info.as_object_mut() {
                    object.remove("memorialManual");
                }
                hub_status["memorial"] = json!("found");
                fetched_ok = true;
            }
        }
    }

    // Year text: availability -> finder page -> <title> minus library suffix.
    let language = {
        let state = app.store.snapshot().await;
        match state["settings"]["sourceLanguage"].as_str() {
            Some("en") => "E",
            _ => "T",
        }
    };
    if let Some(text) = fetch_text(
        &client,
        "https://wol.jw.org/wol/api/v1/availability/document/yeartext",
    )
    .await
    {
        if let Ok(value) = serde_json::from_str::<Value>(&text) {
            let finder = value["items"].as_array().and_then(|items| {
                items
                    .iter()
                    .find(|item| item["language"].as_str() == Some(language))
                    .and_then(|item| item["finderUrl"].as_str())
                    .map(str::to_string)
            });
            if let Some(finder) = finder.filter(|f| f.starts_with("/wol/") && !f.contains('@')) {
                if let Some(page) =
                    fetch_text(&client, &format!("https://wol.jw.org{finder}")).await
                {
                    let lower = page.to_lowercase();
                    if let (Some(a), Some(b)) = (lower.find("<title>"), lower.find("</title>")) {
                        if b > a {
                            let title = html_text(&page[a + 7..b]);
                            let cut = title
                                .find("— BIBLIOTECA")
                                .or_else(|| title.find("- BIBLIOTECA"))
                                .unwrap_or(title.len());
                            info["yearText"] = json!(title[..cut].trim());
                            fetched_ok = true;
                        }
                    }
                }
            }
        }
    }

    let now = crate::clock::now();
    let daily_url = format!(
        "https://wol.jw.org/pt/wol/dt/r5/lp-t/{}/{}/{}",
        now.year(),
        now.month(),
        now.day()
    );
    if let Some(page) = fetch_text(&client, &daily_url).await {
        if let Some(daily) = extract_daily_text(&html_text(&page)) {
            info["dailyText"] = json!(daily);
            info["dailyDate"] = json!(today);
            fetched_ok = true;
        }
    }

    // Manual Memorial date (profile) is the fallback when the hub has no
    // upcoming date (it only exposes it near the season); a future official
    // date always wins. Past manual dates never badge.
    {
        let today_date = today.parse::<jiff::civil::Date>().ok();
        let official_future = info["memorialDate"]
            .as_str()
            .and_then(|d| d.parse::<jiff::civil::Date>().ok())
            .is_some_and(|d| today_date.is_some_and(|t| d >= t));
        if !official_future {
            if let Ok(manual_date) = manual["memorialDate"]
                .as_str()
                .unwrap_or("")
                .parse::<jiff::civil::Date>()
            {
                if today_date.is_some_and(|t| manual_date >= t) {
                    info["memorialDate"] = json!(manual_date.to_string());
                    info["memorialManual"] = json!(true);
                    info["memorialSource"] = json!("manual");
                }
            }
        }
    }
    if let Some(date) = info["memorialDate"].as_str().filter(|d| !d.is_empty()) {
        if let Ok(memorial) = date.parse::<jiff::civil::Date>() {
            let days = memorial
                .duration_since(crate::clock::now().date())
                .as_secs()
                / 86400;
            info["memorialDays"] = json!(days);
            info["source"] = json!("official");
        }
    }

    // Assembly/convention for the configured circuit (hub meeting-search,
    // bounds from the circuit region prefix — BR UF or US state, decided
    // by the congregation country; cached with the calendar).
    let (circuit, congregation) = {
        let state = app.store.snapshot().await;
        (
            state["settings"]["circuitSection"]
                .as_str()
                .unwrap_or("")
                .trim()
                .to_uppercase(),
            state["settings"]["congregation"].clone(),
        )
    };
    let country = congregation["country"].as_str().unwrap_or("").to_string();
    info["events"] = if same_profile {
        cache
            .as_ref()
            .map(|c| c["events"].clone())
            .unwrap_or(json!([]))
    } else {
        json!([])
    };
    // get(..2), not [..2]: circuitSection is free text (truncated only),
    // a multibyte prefix would panic the handler on every calendar call.
    let mut events_failed = false;
    if let Some(uf) = circuit.get(..2) {
        if let Some((ne_lat, ne_lon, sw_lat, sw_lon)) = region_bounds(&country, uf) {
            events_failed = true;
            hub_status["assembly"] = json!("unavailable");
            hub_status["convention"] = json!("unavailable");
            let url = format!(
                "https://hub.jw.org/meetings/api/meeting-search?eventTypes=assemblyWithCircuitOverseer&eventTypes=assemblyWithBranchRepresentative&eventTypes=convention&northEastLatitude={ne_lat}&northEastLongitude={ne_lon}&southWestLatitude={sw_lat}&southWestLongitude={sw_lon}"
            );
            if let Some(text) = fetch_text(&client, &url).await {
                if let Ok(value) = serde_json::from_str::<Value>(&text) {
                    let mut events = Vec::new();
                    for item in value["items"].as_array().into_iter().flatten() {
                        for assembly in item["assemblies"].as_array().into_iter().flatten() {
                            let section = assembly["circuitSectionName"].as_str().unwrap_or("");
                            // Exact section+group when a group is set
                            // (CE-015 A ≠ CE-015 B); USA names carry the
                            // language in the section (FL-62-S, FL- 1).
                            let group = manual["circuitGroup"].as_str().unwrap_or("");
                            let matches = circuit_matches(section, &circuit, group);
                            if matches {
                                events.push(hub_event("assembly", assembly, section.to_string()));
                            }
                        }
                        for convention in item["conventions"].as_array().into_iter().flatten() {
                            let label = hub_text(convention, &["eventName", "name", "title"]);
                            events.push(hub_event(
                                "convention",
                                convention,
                                if label.is_empty() {
                                    "Congresso".into()
                                } else {
                                    label
                                },
                            ));
                        }
                    }
                    // Past hub dates indicate nothing; drop before status
                    // so "found" only ever means an upcoming date.
                    events.retain(|e| e["endDate"].as_str().is_some_and(|d| d >= today.as_str()));
                    events.sort_by(|a, b| a["date"].as_str().cmp(&b["date"].as_str()));
                    events.dedup_by(|a, b| {
                        a["kind"] == b["kind"] && a["date"] == b["date"] && a["label"] == b["label"]
                    });
                    // Only a confirmed date is marked (see confirmed_events):
                    // ambiguous hub results mark nothing.
                    let group_known = !manual["circuitGroup"].as_str().unwrap_or("").is_empty();
                    let assemblies_seen = events.iter().filter(|e| e["kind"] == "assembly").count();
                    let mut events = confirmed_events(events, group_known);
                    let assembly_ambiguous = !group_known
                        && assemblies_seen > 0
                        && !events.iter().any(|e| e["kind"] == "assembly");
                    events.sort_by(|a, b| a["date"].as_str().cmp(&b["date"].as_str()));
                    hub_status["assembly"] =
                        json!(if events.iter().any(|e| e["kind"] == "assembly") {
                            "found"
                        } else if assembly_ambiguous {
                            // A and B both exist: say so instead of a
                            // misleading "not found".
                            "ambiguousGroup"
                        } else {
                            "notFound"
                        });
                    hub_status["convention"] =
                        json!(if events.iter().any(|e| e["kind"] == "convention") {
                            "found"
                        } else {
                            "notFound"
                        });
                    events.truncate(6);
                    info["events"] = json!(events);
                    fetched_ok = true;
                    events_failed = false;
                }
            }
        }
    }
    // Official meeting times for the saved congregation: tile the UF
    // bounds until the guid appears (hub caps results per search).
    info["meetingTimes"] = cache
        .as_ref()
        .filter(|c| c["profileKey"].as_str() == Some(profile_key.as_str()))
        .map(|c| c["meetingTimes"].clone())
        .unwrap_or(Value::Null);
    let guid = congregation["guid"].as_str().unwrap_or("").to_string();
    let uf = circuit.get(..2).unwrap_or("").to_string();
    // Coordinates saved when the congregation was picked (donate
    // details) turn the 16-tile state search into one small search.
    let coords = congregation["latitude"]
        .as_f64()
        .zip(congregation["longitude"].as_f64())
        .filter(|(lat, lon)| lat.abs() <= 90.0 && lon.abs() <= 180.0);
    // Manual meeting times win over the hub below, so tiling the UF
    // bounds (up to 16 searches) for a result that will be discarded is
    // pure amplification; removing the manual times changes the profile
    // key and re-enables the search.
    let manual_times = manual["meetingTimes"]["midweekTime"].is_string()
        && manual["meetingTimes"]["weekendTime"].is_string()
        && manual["meetingTimes"]["midweekDay"].is_i64()
        && manual["meetingTimes"]["weekendDay"].is_i64();
    let mut times_failed = false;
    if !guid.is_empty() && !manual_times {
        let bounds = coords
            .map(|(lat, lon)| (lat + 0.7, lon + 0.7, lat - 0.7, lon - 0.7))
            .or_else(|| region_bounds(&country, &uf));
        if let Some((ne_lat, ne_lon, sw_lat, sw_lon)) = bounds {
            // Not found after tiling (hub down, or guid outside the
            // bounds) is an incomplete round: negative-cache it instead
            // of re-tiling on every call.
            times_failed = true;
            let tiles = if coords.is_some() { 1 } else { 4 };
            'tiles: for row in 0..tiles {
                for col in 0..tiles {
                    let n = tiles as f64;
                    let tile_ne_lat = ne_lat - (ne_lat - sw_lat) * row as f64 / n;
                    let tile_sw_lat = ne_lat - (ne_lat - sw_lat) * (row + 1) as f64 / n;
                    let tile_sw_lon = sw_lon + (ne_lon - sw_lon) * col as f64 / n;
                    let tile_ne_lon = sw_lon + (ne_lon - sw_lon) * (col + 1) as f64 / n;
                    let url = format!(
                        "https://hub.jw.org/meetings/api/meeting-search?eventTypes=congregation&northEastLatitude={tile_ne_lat}&northEastLongitude={tile_ne_lon}&southWestLatitude={tile_sw_lat}&southWestLongitude={tile_sw_lon}"
                    );
                    let Some(text) = fetch_text(&client, &url).await else {
                        continue;
                    };
                    let Ok(value) = serde_json::from_str::<Value>(&text) else {
                        continue;
                    };
                    for item in value["items"].as_array().into_iter().flatten() {
                        for meeting in item["congregationMeetings"]
                            .as_array()
                            .into_iter()
                            .flatten()
                        {
                            if meeting["id"].as_str() == Some(guid.as_str()) {
                                info["meetingTimes"] = json!({
                                    "midweekDay": meeting["midweekMeetingDay"].clone(),
                                    "midweekTime": meeting["midweekMeetingTime"].clone(),
                                    "weekendDay": meeting["weekendMeetingDay"].clone(),
                                    "weekendTime": meeting["weekendMeetingTime"].clone(),
                                    "futureMidweekDay": meeting["futureMidweekMeetingDay"].clone(),
                                    "futureMidweekTime": meeting["futureMidweekMeetingTime"].clone(),
                                    "futureWeekendDay": meeting["futureWeekendMeetingDay"].clone(),
                                    "futureWeekendTime": meeting["futureWeekendMeetingTime"].clone(),
                                    "futureFrom": meeting["futureMeetingTimesStartDate"].clone(),
                                });
                                times_failed = false;
                                break 'tiles;
                            }
                        }
                    }
                }
            }
        }
    }
    // Manual dates from the profile win over hub events of the same kind.
    {
        let mut events = info["events"].as_array().cloned().unwrap_or_default();
        let today_date = today.parse::<jiff::civil::Date>().ok();
        if let Ok(start) = manual["conventionDate"]
            .as_str()
            .unwrap_or("")
            .parse::<jiff::civil::Date>()
        {
            // checked_add: a valid-but-extreme manual date (9999-12-31)
            // must not panic on the +2 days.
            let end = start
                .checked_add(jiff::Span::new().days(2))
                .unwrap_or(start);
            if today_date.is_some_and(|t| end < t) {
                // Past convention: no badge.
            } else {
                events.retain(|e| e["kind"].as_str() != Some("convention"));
                events.push(json!({
                    "kind": "convention", "date": start.to_string(),
                    "endDate": end.to_string(),
                    "label": "Congresso", "venue": "", "theme": "", "scripture": "",
                    "source": "manual", "manual": true,
                }));
            }
        }
        if let Some(date) = manual["assemblyDate"]
            .as_str()
            .unwrap_or("")
            .parse::<jiff::civil::Date>()
            .ok()
            .filter(|d| today_date.is_none_or(|t| *d >= t))
        {
            events.retain(|e| e["kind"].as_str() != Some("assembly"));
            let group = manual["circuitGroup"].as_str().unwrap_or("");
            events.push(json!({
                "kind": "assembly", "date": date.to_string(), "endDate": date.to_string(),
                "label": format!("{}{}", manual["circuitSection"].as_str().unwrap_or(""), group),
                "venue": "", "theme": "", "scripture": "",
                "source": "manual", "manual": true,
            }));
        }
        events.sort_by(|a, b| a["date"].as_str().cmp(&b["date"].as_str()));
        info["events"] = json!(events);
        let times = &manual["meetingTimes"];
        if manual_times {
            info["meetingTimes"] = json!({
                "midweekDay": times["midweekDay"].clone(),
                "midweekTime": times["midweekTime"].clone(),
                "weekendDay": times["weekendDay"].clone(),
                "weekendTime": times["weekendTime"].clone(),
                "manual": true,
            });
        }
    }
    if fetched_ok {
        info["fetchedOn"] = json!(today);
    }
    info["dailyStale"] = json!(info["dailyDate"].as_str() != Some(today.as_str()));
    // Negative entry when anything this round owed is still missing or
    // a hub search failed: the merged last-good data above is what gets
    // served during the TTL, and the first call after it retries.
    info["hubStatus"] = hub_status;
    let incomplete = !cache_complete(&info, &today) || events_failed || times_failed;
    stamp_outcome(
        &mut info,
        incomplete,
        crate::clock::now().timestamp().as_second(),
    );
    if let Some(parent) = path.parent() {
        let _ = tokio::fs::create_dir_all(parent).await;
    }
    if let Ok(text) = serde_json::to_string_pretty(&info) {
        let _ = tokio::fs::write(&path, text).await;
    }
    Json(json!({"ok": true, "calendar": serve_cached(&info, &today, &visit_week)})).into_response()
}

/// Possible assembly/convention options for a congregation, from one
/// hub meeting-search payload around its meeting place. Assemblies of
/// the congregation's own circuit (from the donate details) are
/// certain; without a circuit name every nearby circuit is an option
/// the user can pick (which then fills the circuit fields). The
/// convention assignment itself is not published per congregation —
/// several weekends at the same venue are normal (BR numbered
/// "Fortaleza CE (T) 011", USA plain "West Palm Beach FL") — so
/// conventions come back as options sorted by language match, then
/// distance, then date; picking one saves it as the profile's
/// convention date (manual, editable/clearable like any manual date).
fn event_options(
    items: &[Value],
    circuit_name: &str,
    language_guid: &str,
    lat: f64,
    lon: f64,
    today: &str,
) -> (Vec<Value>, Vec<Value>) {
    let distance_km = |item: &Value| -> f64 {
        let (Some(ilat), Some(ilon)) = (item["latitude"].as_f64(), item["longitude"].as_f64())
        else {
            return f64::MAX;
        };
        let dlat = (ilat - lat) * 111.0;
        let dlon = (ilon - lon) * 111.0 * lat.to_radians().cos();
        (dlat * dlat + dlon * dlon).sqrt()
    };
    let (circuit_section, circuit_group) = parse_circuit_name(circuit_name);
    let mut assemblies: Vec<Value> = Vec::new();
    let mut conventions: Vec<Value> = Vec::new();
    for item in items {
        let dist = distance_km(item);
        for assembly in item["assemblies"].as_array().into_iter().flatten() {
            let label = assembly["circuitSectionName"].as_str().unwrap_or("");
            let date = hub_text(assembly, &["date", "startDate"]);
            if label.is_empty() || date.as_str() < today {
                continue;
            }
            if !circuit_section.is_empty()
                && !circuit_matches(label, &circuit_section, &circuit_group)
            {
                continue;
            }
            let (section, group) = parse_circuit_name(label);
            assemblies.push(json!({
                "kind": "assembly", "label": label, "date": date, "endDate": date,
                "venue": hub_text(assembly, &["venueName", "venue"]),
                "theme": hub_text(assembly, &["theme", "title"]),
                "section": section, "group": group,
                "distanceKm": if dist == f64::MAX { Value::Null } else { json!(dist.round()) },
            }));
        }
        for convention in item["conventions"].as_array().into_iter().flatten() {
            let date = hub_text(convention, &["startDate", "date"]);
            let end = hub_text(convention, &["endDate"]);
            if date.is_empty() || (!end.is_empty() && end.as_str() < today) {
                continue;
            }
            let language_match = !language_guid.is_empty()
                && (convention["languageGuid"].as_str() == Some(language_guid)
                    || convention["conventionPrograms"]
                        .as_array()
                        .into_iter()
                        .flatten()
                        .any(|p| p["languageGuid"].as_str() == Some(language_guid)));
            conventions.push(json!({
                "kind": "convention",
                "label": hub_text(convention, &["eventName", "name", "title"]),
                "date": date, "endDate": if end.is_empty() { date.clone() } else { end },
                "venue": hub_text(convention, &["venueName", "venue"]),
                "theme": hub_text(convention, &["theme", "title"]),
                "languageMatch": language_match,
                "distanceKm": if dist == f64::MAX { Value::Null } else { json!(dist.round()) },
            }));
        }
    }
    let dist_of = |v: &Value| v["distanceKm"].as_f64().unwrap_or(f64::MAX);
    assemblies.sort_by(|a, b| {
        if circuit_section.is_empty() {
            dist_of(a)
                .partial_cmp(&dist_of(b))
                .unwrap_or(std::cmp::Ordering::Equal)
                .then_with(|| a["date"].as_str().cmp(&b["date"].as_str()))
        } else {
            a["date"].as_str().cmp(&b["date"].as_str())
        }
    });
    assemblies.dedup_by(|a, b| a["label"] == b["label"] && a["date"] == b["date"]);
    if circuit_section.is_empty() {
        // One row per possible circuit (its next assembly).
        let mut seen: Vec<String> = Vec::new();
        assemblies.retain(|a| {
            let label = a["label"].as_str().unwrap_or("").to_string();
            if seen.contains(&label) {
                false
            } else {
                seen.push(label);
                true
            }
        });
    }
    assemblies.truncate(if circuit_section.is_empty() { 12 } else { 6 });
    conventions.sort_by(|a, b| {
        b["languageMatch"]
            .as_bool()
            .cmp(&a["languageMatch"].as_bool())
            .then_with(|| {
                dist_of(a)
                    .partial_cmp(&dist_of(b))
                    .unwrap_or(std::cmp::Ordering::Equal)
            })
            .then_with(|| a["date"].as_str().cmp(&b["date"].as_str()))
    });
    conventions.dedup_by(|a, b| {
        a["label"] == b["label"] && a["date"] == b["date"] && a["venue"] == b["venue"]
    });
    conventions.truncate(12);
    (assemblies, conventions)
}

/// GET /api/congregations?details=<guid>&name=<nome> — official
/// congregation details (donate API on hub.jw.org, public, no login):
/// the circuit the congregation belongs to ("CE-015 A", "FL-62-S"),
/// meeting place coordinates/language, plus assembly/convention
/// options around it. The hub meetings search alone never links a
/// congregation to its circuit; donate does, in every country where
/// it lists congregations. Failure leaves the manual fields alone.
async fn congregation_details(guid: &str, name: &str) -> Response {
    let client = reqwest::Client::builder()
        .user_agent("MeetingPanel")
        .build()
        .unwrap_or_default();
    let offline = || {
        Json(json!({"ok": false, "error": "Sem conexão com o site oficial. Confira a internet e tente de novo.", "errorCode": "hubOffline"}))
            .into_response()
    };
    let Some(text) = fetch_text(&client, "https://hub.jw.org/donate/api/countries").await else {
        return offline();
    };
    let countries: Value = serde_json::from_str(&text).unwrap_or(json!([]));
    let country_guid = |code: &str| {
        countries
            .as_array()
            .into_iter()
            .flatten()
            .find(|c| c["code"].as_str() == Some(code))
            .and_then(|c| c["countryGuid"].as_str().map(str::to_string))
    };
    let hint = country_hint(name);
    let candidates: Vec<&str> = if hint.is_empty() {
        vec!["BRA", "USA"]
    } else {
        vec![hint.as_str()]
    };
    let mut found: Option<(String, Value)> = None;
    for code in candidates {
        let Some(country) = country_guid(code) else {
            continue;
        };
        let url = format!("https://hub.jw.org/donate/api/congregations/{country}/details/{guid}");
        if let Some(text) = fetch_text(&client, &url).await {
            if let Ok(value) = serde_json::from_str::<Value>(&text) {
                if value["congregationGuid"].as_str() == Some(guid) {
                    found = Some((code.to_string(), value));
                    break;
                }
            }
        }
    }
    let Some((country, details)) = found else {
        return Json(json!({"ok": false, "errorCode": "circuitNotFound",
            "error": "Não achei o circuito desta congregação no site oficial. Você pode informar manualmente."}))
        .into_response();
    };
    let circuit_name = details["circuit"]["name"]
        .as_str()
        .unwrap_or("")
        .to_string();
    let (section, group) = parse_circuit_name(&circuit_name);
    let lat = details["meetingPlaceLatitude"].as_f64();
    let lon = details["meetingPlaceLongitude"].as_f64();
    // Options around the meeting place; language from the hub
    // congregation record so convention options sort same-language
    // first (a Spanish congregation in Florida, LSB in Ceará…).
    let (mut assemblies, mut conventions) = (Vec::new(), Vec::new());
    if let (Some(lat), Some(lon)) = (lat, lon) {
        let mut language_guid = String::new();
        let near = format!(
            "https://hub.jw.org/meetings/api/meeting-search?eventTypes=congregation&northEastLatitude={}&northEastLongitude={}&southWestLatitude={}&southWestLongitude={}",
            lat + 0.7, lon + 0.7, lat - 0.7, lon - 0.7
        );
        if let Some(text) = fetch_text(&client, &near).await {
            if let Ok(value) = serde_json::from_str::<Value>(&text) {
                for item in value["items"].as_array().into_iter().flatten() {
                    for meeting in item["congregationMeetings"]
                        .as_array()
                        .into_iter()
                        .flatten()
                    {
                        if meeting["id"].as_str() == Some(guid) {
                            language_guid =
                                meeting["languageGuid"].as_str().unwrap_or("").to_string();
                        }
                    }
                }
            }
        }
        let url = format!(
            "https://hub.jw.org/meetings/api/meeting-search?eventTypes=assemblyWithCircuitOverseer&eventTypes=assemblyWithBranchRepresentative&eventTypes=convention&northEastLatitude={}&northEastLongitude={}&southWestLatitude={}&southWestLongitude={}",
            lat + 3.0, lon + 3.5, lat - 3.0, lon - 3.5
        );
        if let Some(text) = fetch_text(&client, &url).await {
            if let Ok(value) = serde_json::from_str::<Value>(&text) {
                let today = crate::clock::now().strftime("%Y-%m-%d").to_string();
                let items = value["items"].as_array().cloned().unwrap_or_default();
                (assemblies, conventions) =
                    event_options(&items, &circuit_name, &language_guid, lat, lon, &today);
            }
        }
    }
    Json(json!({
        "ok": true,
        "congregation": {
            "guid": guid,
            "name": details["name"].clone(),
            "country": country,
            "language": details["language"].clone(),
            "address": details["formattedAddress"].clone(),
            "latitude": lat, "longitude": lon,
        },
        "circuit": {
            "name": circuit_name, "section": section, "group": group,
            "guid": details["circuit"]["guid"].clone(),
        },
        "options": { "assemblies": assemblies, "conventions": conventions },
    }))
    .into_response()
}

/// GET /api/congregations?q=<nome> — hub search proxy (fixed host,
/// localhost-only via auth.rs). ID-only search has no hub API; results
/// carry the ID so the UI can filter.
pub async fn congregations(
    axum::extract::Query(params): axum::extract::Query<std::collections::HashMap<String, String>>,
) -> Response {
    // ?details=<uuid>&name=<nome> — circuit + assembly/convention
    // options for the picked congregation (see congregation_details).
    if let Some(guid) = params
        .get("details")
        .map(|g| g.trim().to_string())
        .filter(|g| g.len() == 36 && g.chars().all(|c| c.is_ascii_hexdigit() || c == '-'))
    {
        let name: String = params
            .get("name")
            .map(|n| n.chars().take(160).collect())
            .unwrap_or_default();
        return congregation_details(&guid, &name).await;
    }
    // ?guid=<uuid> verifies the saved congregation still exists on hub.
    if let Some(guid) = params
        .get("guid")
        .map(|g| g.trim().to_string())
        .filter(|g| g.len() == 36 && g.chars().all(|c| c.is_ascii_hexdigit() || c == '-'))
    {
        let client = reqwest::Client::builder()
            .user_agent("MeetingPanel")
            .build()
            .unwrap_or_default();
        let url = format!("https://hub.jw.org/meetings/api/congregations/{guid}");
        return match fetch_text(&client, &url).await {
            Some(text) => {
                let value: Value = serde_json::from_str(&text).unwrap_or(json!({}));
                Json(json!({
                    "ok": true,
                    "exists": value["congregationGuid"].as_str() == Some(guid.as_str()),
                    "name": value["name"].clone(),
                    "formattedName": value["formattedName"].clone(),
                }))
                .into_response()
            }
            None => Json(json!({"ok": false, "error": "Sem conexão com o site oficial. Confira a internet e tente de novo.", "errorCode": "hubOffline"})).into_response(),
        };
    }
    let query = params
        .get("q")
        .map(|q| q.trim().to_string())
        .unwrap_or_default();
    // Cap before forwarding: a congregation name never needs 100+ chars,
    // and an unbounded query is free outbound amplification to the hub.
    if !(3..=100).contains(&query.chars().count()) {
        return Json(json!({"ok": true, "congregations": []})).into_response();
    }
    let client = reqwest::Client::builder()
        .user_agent("MeetingPanel")
        .build()
        .unwrap_or_default();
    let url = format!(
        "https://hub.jw.org/meetings/api/congregations?congregationName={}",
        urlencoding(&query)
    );
    let Some(text) = fetch_text(&client, &url).await else {
        return Json(json!({"ok": false, "error": "Sem conexão com o site oficial. Confira a internet e tente de novo.", "errorCode": "hubOffline", "congregations": []}))
            .into_response();
    };
    let value: Value = serde_json::from_str(&text).unwrap_or(json!([]));
    let list = value.as_array().cloned().unwrap_or_default();
    let congregations: Vec<Value> = list
        .iter()
        .take(20)
        .map(|item| {
            let formatted = item["formattedName"].as_str().unwrap_or("");
            let id = formatted
                .rsplit('(')
                .next()
                .and_then(|tail| tail.strip_suffix(')'))
                .and_then(|digits| digits.parse::<i64>().ok());
            json!({
                "guid": item["congregationGuid"].clone(),
                "id": id,
                "name": item["name"].clone(),
                "formattedName": formatted,
            })
        })
        .collect();
    Json(json!({"ok": true, "congregations": congregations})).into_response()
}

fn urlencoding(value: &str) -> String {
    value
        .bytes()
        .map(|byte| match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                (byte as char).to_string()
            }
            _ => format!("%{byte:02X}"),
        })
        .collect()
}

/// Search bounds for a circuit region code. BR UF and US state codes
/// collide (AL/MA/PA/SC/PR), so the congregation's country decides;
/// without a country, a Brazilian UF wins (the panel's home turf) and
/// a US-only code (FL/TX/NY…) still resolves. Unknown code → None:
/// no search, manual dates keep working.
fn region_bounds(country: &str, code: &str) -> Option<(f64, f64, f64, f64)> {
    match country {
        "USA" => us_bounds(code).or_else(|| uf_bounds(code)),
        "BRA" => uf_bounds(code),
        _ => uf_bounds(code).or_else(|| us_bounds(code)),
    }
}

/// Approximate US state bounding boxes (NE lat/lon, SW lat/lon).
fn us_bounds(state: &str) -> Option<(f64, f64, f64, f64)> {
    Some(match state {
        "AL" => (35.0, -85.0, 30.2, -88.5),
        "AK" => (71.4, -129.9, 51.2, -179.9),
        "AZ" => (37.0, -109.0, 31.3, -114.8),
        "AR" => (36.5, -89.6, 33.0, -94.6),
        "CA" => (42.0, -114.1, 32.5, -124.4),
        "CO" => (41.0, -102.0, 37.0, -109.1),
        "CT" => (42.1, -71.8, 41.0, -73.7),
        "DE" => (39.8, -75.0, 38.4, -75.8),
        "DC" => (39.0, -76.9, 38.8, -77.1),
        "FL" => (31.0, -80.0, 24.5, -87.6),
        "GA" => (35.0, -80.8, 30.4, -85.6),
        "HI" => (22.3, -154.8, 18.9, -161.0),
        "ID" => (49.0, -111.0, 42.0, -117.2),
        "IL" => (42.5, -87.5, 37.0, -91.5),
        "IN" => (41.8, -84.8, 37.8, -88.1),
        "IA" => (43.5, -90.2, 40.4, -96.6),
        "KS" => (40.0, -94.6, 37.0, -102.1),
        "KY" => (39.1, -82.0, 36.5, -89.4),
        "LA" => (33.0, -89.0, 28.9, -94.0),
        "ME" => (47.5, -66.9, 43.1, -71.1),
        "MD" => (39.7, -75.0, 38.0, -79.5),
        "MA" => (42.7, -69.9, 41.2, -73.5),
        "MI" => (47.5, -82.4, 41.7, -90.4),
        "MN" => (49.4, -89.5, 43.5, -97.2),
        "MS" => (35.0, -88.1, 30.2, -91.7),
        "MO" => (40.6, -89.1, 36.0, -95.8),
        "MT" => (49.0, -104.0, 44.4, -116.1),
        "NE" => (43.0, -95.3, 40.0, -104.1),
        "NV" => (42.0, -114.0, 35.0, -120.0),
        "NH" => (45.3, -70.7, 42.7, -72.6),
        "NJ" => (41.4, -73.9, 38.9, -75.6),
        "NM" => (37.0, -103.0, 31.3, -109.1),
        "NY" => (45.0, -71.9, 40.5, -79.8),
        "NC" => (36.6, -75.4, 33.8, -84.3),
        "ND" => (49.0, -97.0, 45.9, -104.1),
        "OH" => (42.3, -80.5, 38.4, -84.8),
        "OK" => (37.0, -94.4, 33.6, -103.0),
        "OR" => (46.3, -116.5, 42.0, -124.6),
        "PA" => (42.3, -74.7, 39.7, -80.5),
        "PR" => (18.5, -65.2, 17.9, -67.3),
        "RI" => (42.0, -71.1, 41.3, -71.9),
        "SC" => (35.2, -78.5, 32.0, -83.4),
        "SD" => (45.9, -96.4, 42.5, -104.1),
        "TN" => (36.6, -81.6, 35.0, -90.3),
        "TX" => (36.5, -93.5, 25.8, -106.6),
        "UT" => (42.0, -109.0, 37.0, -114.1),
        "VT" => (45.0, -71.5, 42.7, -73.4),
        "VA" => (39.5, -75.2, 36.5, -83.7),
        "WA" => (49.0, -117.0, 45.5, -124.8),
        "WV" => (40.6, -77.7, 37.2, -82.6),
        "WI" => (47.1, -86.8, 42.5, -92.9),
        "WY" => (45.0, -104.1, 41.0, -111.1),
        _ => return None,
    })
}

/// Approximate UF bounding boxes (NE lat/lon, SW lat/lon) for hub search.
fn uf_bounds(uf: &str) -> Option<(f64, f64, f64, f64)> {
    Some(match uf {
        "AC" => (-7.0, -66.5, -11.2, -74.0),
        "AL" => (-8.8, -35.0, -10.6, -38.3),
        "AP" => (4.5, -49.8, -1.3, -54.9),
        "AM" => (2.3, -56.0, -9.9, -73.9),
        "BA" => (-8.5, -37.3, -18.4, -46.7),
        "CE" => (-2.7, -37.2, -7.9, -41.5),
        "DF" => (-15.5, -47.3, -16.1, -48.3),
        "ES" => (-17.9, -39.6, -21.3, -41.9),
        "GO" => (-12.4, -45.9, -19.5, -53.3),
        "MA" => (-1.0, -41.8, -10.3, -48.8),
        "MT" => (-7.3, -50.2, -18.1, -61.7),
        "MS" => (-17.2, -51.0, -24.1, -58.2),
        "MG" => (-14.2, -39.8, -22.9, -51.1),
        "PA" => (2.6, -46.0, -9.9, -58.9),
        "PB" => (-6.0, -34.8, -8.3, -38.8),
        "PR" => (-22.5, -48.0, -26.8, -54.7),
        "PE" => (-7.3, -34.8, -9.5, -41.4),
        "PI" => (-2.7, -40.4, -10.9, -45.9),
        "RJ" => (-20.8, -40.9, -23.4, -44.9),
        "RN" => (-4.8, -34.9, -6.9, -38.6),
        "RS" => (-27.0, -49.7, -33.8, -57.7),
        "RO" => (-7.9, -59.8, -13.7, -66.9),
        "RR" => (5.3, -59.0, -1.6, -64.8),
        "SC" => (-25.9, -48.3, -29.4, -53.9),
        "SP" => (-19.8, -44.2, -25.3, -53.2),
        "SE" => (-9.5, -36.4, -11.6, -38.3),
        "TO" => (-5.2, -45.7, -13.5, -50.8),
        _ => return None,
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    const TODAY: &str = "2026-12-15";
    const KEY_A: &str = "profile-a|guid-a|CE-021A||||null|pt";
    const KEY_B: &str = "profile-b|guid-b|CE-021B||||null|pt";
    const NOW: i64 = 1_800_000_000;

    fn complete_cache() -> Value {
        json!({
            "fetchedOn": TODAY,
            "profileKey": KEY_A,
            "memorialDate": "2027-03-22",
            "memorialDays": 97,
            "yearText": "Texto do ano",
            "dailyText": "Texto diário",
            "dailyDate": TODAY,
            "dailyStale": false,
            "source": "official",
            "events": [{"kind": "assembly", "date": "2027-01-10", "label": "CE-021A", "venue": "Local"}],
            "meetingTimes": {"midweekDay": 3, "midweekTime": "19:30:00"},
        })
    }

    #[test]
    fn repeated_failure_does_not_hammer() {
        // Round failed offline: last-good fields merged, negative stamped.
        let mut cache = complete_cache();
        cache["fetchedOn"] = json!("2026-12-14");
        cache["dailyDate"] = json!("2026-12-14");
        stamp_outcome(&mut cache, true, NOW);
        assert_eq!(cache["negativeUntil"], json!(NOW + NEGATIVE_TTL_SECS));
        // Every call inside the TTL serves the fallback, no refetch.
        for at in [NOW, NOW + 1, NOW + NEGATIVE_TTL_SECS - 1] {
            assert!(!should_refresh(Some(&cache), KEY_A, TODAY, at), "at {at}");
        }
    }

    #[test]
    fn expiration_retries() {
        let mut cache = complete_cache();
        stamp_outcome(&mut cache, true, NOW);
        // Boundary: at the until instant the next call retries.
        assert!(should_refresh(
            Some(&cache),
            KEY_A,
            TODAY,
            NOW + NEGATIVE_TTL_SECS
        ));
        assert!(should_refresh(
            Some(&cache),
            KEY_A,
            TODAY,
            NOW + NEGATIVE_TTL_SECS + 3600
        ));
    }

    #[test]
    fn expired_negative_retries_even_when_fields_look_fresh() {
        // Only the assembly search failed: visible fields are complete
        // and fetchedOn is today, but recovery must not wait until
        // tomorrow once the negative entry expires.
        let mut cache = complete_cache();
        stamp_outcome(&mut cache, true, NOW);
        assert!(!should_refresh(Some(&cache), KEY_A, TODAY, NOW + 60));
        assert!(should_refresh(
            Some(&cache),
            KEY_A,
            TODAY,
            NOW + NEGATIVE_TTL_SECS
        ));
    }

    #[test]
    fn success_after_failure_clears_negative() {
        let mut info = complete_cache();
        stamp_outcome(&mut info, true, NOW);
        // Next round (after TTL) succeeds completely.
        stamp_outcome(&mut info, false, NOW + NEGATIVE_TTL_SECS);
        assert!(info.get("negativeUntil").is_none());
        // And is then served fresh without another round.
        assert!(!should_refresh(
            Some(&info),
            KEY_A,
            TODAY,
            NOW + NEGATIVE_TTL_SECS + 60
        ));
    }

    #[test]
    fn fallback_serves_last_good_without_internal_fields() {
        let mut cache = complete_cache();
        stamp_outcome(&mut cache, true, NOW);
        // Served the next day, still inside the TTL (failure at 23:55).
        let served = serve_cached(&cache, "2026-12-16", "");
        assert_eq!(served["memorialDate"], json!("2027-03-22"));
        assert_eq!(served["events"][0]["label"], json!("CE-021A"));
        assert_eq!(served["meetingTimes"]["midweekTime"], json!("19:30:00"));
        assert_eq!(served["dailyText"], json!("Texto diário"));
        assert!(
            served.get("negativeUntil").is_none(),
            "internal field must not leak"
        );
        assert!(
            served.get("profileKey").is_none(),
            "guid-bearing key must not leak to view"
        );
        assert!(
            served.get("fetchedOn").is_none(),
            "bookkeeping must not leak"
        );
        // Derived fields recomputed across midnight.
        assert_eq!(served["dailyStale"], json!(true));
        assert_eq!(served["memorialDays"], json!(96));
    }

    #[test]
    fn memorial_countdown_crosses_year_and_goes_negative() {
        let mut cache = complete_cache();
        cache["memorialDate"] = json!("2027-01-01");
        assert_eq!(
            serve_cached(&cache, "2026-12-31", "")["memorialDays"],
            json!(1)
        );
        assert_eq!(
            serve_cached(&cache, "2027-01-01", "")["memorialDays"],
            json!(0)
        );
        // Past Memorial: indication disappears entirely.
        let past = serve_cached(&cache, "2027-01-02", "");
        assert_eq!(past["memorialDate"], json!(""));
        assert_eq!(past["memorialDays"], Value::Null);
        assert!(past["specialDates"]
            .as_array()
            .unwrap()
            .iter()
            .all(|d| d["kind"] != "memorial"));
        cache["memorialDate"] = json!("lixo");
        assert_eq!(
            serve_cached(&cache, "2027-01-01", "")["memorialDays"],
            Value::Null
        );
    }

    #[test]
    fn negative_never_crosses_profiles() {
        let mut cache = complete_cache();
        stamp_outcome(&mut cache, true, NOW);
        // Same instant, other congregation: refresh immediately, its
        // fallback is never profile A's data.
        assert!(should_refresh(Some(&cache), KEY_B, TODAY, NOW + 60));
        // A fresh complete cache for A is likewise not fresh for B.
        let fresh = complete_cache();
        assert!(should_refresh(Some(&fresh), KEY_B, TODAY, NOW));
        assert!(!should_refresh(Some(&fresh), KEY_A, TODAY, NOW));
    }

    #[test]
    fn absence_is_incomplete_and_legacy_cache_still_works() {
        // Off-season: no Memorial date anywhere -> never "fresh", so the
        // negative entry is what bounds the refetch cadence.
        let mut absent = complete_cache();
        absent["memorialDate"] = json!("");
        assert!(!cache_complete(&absent, TODAY));
        assert!(should_refresh(Some(&absent), KEY_A, TODAY, NOW));
        let incomplete = !cache_complete(&absent, TODAY);
        stamp_outcome(&mut absent, incomplete, NOW);
        assert!(!should_refresh(Some(&absent), KEY_A, TODAY, NOW + 60));
        // Empty daily/year text is absence too, even with today's date.
        let mut empty_daily = complete_cache();
        empty_daily["dailyText"] = json!("");
        assert!(!cache_complete(&empty_daily, TODAY));
        // Legacy cache (written before negative entries existed):
        // complete -> fresh; incomplete -> one refresh, then stamped.
        assert!(!should_refresh(Some(&complete_cache()), KEY_A, TODAY, NOW));
        let mut legacy = complete_cache();
        legacy["dailyDate"] = json!("2026-12-14");
        assert!(should_refresh(Some(&legacy), KEY_A, TODAY, NOW));
        // No cache at all -> refresh.
        assert!(should_refresh(None, KEY_A, TODAY, NOW));
    }

    #[test]
    fn hub_event_carries_theme_scripture_and_origin() {
        // Fixture shaped like the mapped meeting-search payload; theme
        // fields are read when present and stay empty when absent.
        let assembly = hub_event(
            "assembly",
            &json!({
                "circuitSectionName": "CE-021 A", "date": "2027-02-06",
                "venueName": "Salão de Assembleias",
                "theme": "Tema da assembleia", "themeScripture": "Sal. 1:1",
            }),
            "CE-021 A".into(),
        );
        assert_eq!(assembly["source"], "hub");
        assert_eq!(assembly["theme"], "Tema da assembleia");
        assert_eq!(assembly["scripture"], "Sal. 1:1");
        assert_eq!(assembly["endDate"], "2027-02-06");
        let bare = hub_event(
            "convention",
            &json!({
                "eventName": "Congresso 2027", "startDate": "2027-07-16", "endDate": "2027-07-18",
            }),
            "Congresso 2027".into(),
        );
        assert_eq!(bare["theme"], "");
        assert_eq!(bare["scripture"], "");
        assert_eq!(bare["venue"], "");
    }

    #[test]
    fn ambiguous_hub_conventions_mark_nothing() {
        // UF-wide search: four consecutive convention weekends (other
        // circuits) must not become four "Congresso" marks.
        let many: Vec<Value> = ["2027-06-11", "2027-06-18", "2027-06-25", "2027-07-02"]
            .iter()
            .map(|date| {
                json!({"kind": "convention", "date": date,
                "endDate": date, "label": "Congresso"})
            })
            .collect();
        assert!(confirmed_events(many, false).is_empty());
        // One distinct range (even listed twice) is confirmed.
        let one = vec![
            json!({"kind": "convention", "date": "2027-06-18",
                   "endDate": "2027-06-20", "label": "Congresso"}),
            json!({"kind": "convention", "date": "2027-06-18",
                   "endDate": "2027-06-20", "label": "Congresso 2027"}),
        ];
        assert_eq!(confirmed_events(one, false).len(), 1);
        // Assembly A+B on different dates without a group: ambiguous.
        let ab = vec![
            json!({"kind": "assembly", "date": "2027-02-06", "label": "CE-021 A"}),
            json!({"kind": "assembly", "date": "2027-02-13", "label": "CE-021 B"}),
        ];
        assert!(confirmed_events(ab, false).is_empty());
        let a_only = vec![json!({"kind": "assembly", "date": "2027-02-06", "label": "CE-021 A"})];
        assert_eq!(confirmed_events(a_only, false).len(), 1);
        // Generic label (no A/B) on two dates: still ambiguous without
        // a group; with the group set the exact section is ours.
        let generic = vec![
            json!({"kind": "assembly", "date": "2027-02-06", "label": "CE-021"}),
            json!({"kind": "assembly", "date": "2027-02-13", "label": "CE-021"}),
        ];
        assert!(confirmed_events(generic.clone(), false).is_empty());
        assert_eq!(confirmed_events(generic, true).len(), 2);
    }

    #[test]
    fn special_dates_cover_all_kinds_and_drop_past() {
        let info = json!({
            "memorialDate": "2027-03-22", "memorialSource": "hub",
            "events": [
                {"kind": "assembly", "date": "2026-12-01", "endDate": "2026-12-01",
                 "label": "CE-021A", "source": "hub"},
                {"kind": "convention", "date": "2027-07-16", "endDate": "2027-07-18",
                 "label": "Congresso", "theme": "Tema", "source": "manual", "manual": true},
            ],
        });
        let dates = special_dates(&info, "2027-W03", TODAY);
        let kinds: Vec<&str> = dates.iter().map(|d| d["kind"].as_str().unwrap()).collect();
        assert_eq!(kinds, ["visit", "memorial", "convention"]);
        assert_eq!(dates[0]["date"], "2027-01-18");
        assert_eq!(dates[0]["endDate"], "2027-01-24");
        assert_eq!(dates[0]["source"], "manual");
        assert_eq!(dates[1]["source"], "hub");
        assert_eq!(dates[2]["theme"], "Tema");
        // Invalid visit week never panics or invents a date.
        assert!(special_dates(&info, "lixo", TODAY)
            .iter()
            .all(|d| d["kind"] != "visit"));
    }

    #[test]
    fn circuit_names_parse_br_and_usa() {
        // Verified live on the donate details API (2026-12-25):
        // Pacajus CE congregations → "CE-015 A"; Miami FL → "FL-27"
        // (English) and "FL-62-S" (Spanish).
        assert_eq!(
            parse_circuit_name("CE-015 A"),
            ("CE-015".into(), "A".into())
        );
        assert_eq!(
            parse_circuit_name("CE-021 B"),
            ("CE-021".into(), "B".into())
        );
        assert_eq!(parse_circuit_name("FL-27"), ("FL-27".into(), "".into()));
        assert_eq!(parse_circuit_name("FL-62-S"), ("FL-62-S".into(), "".into()));
        assert_eq!(
            parse_circuit_name("FL-26-A-CR"),
            ("FL-26-A-CR".into(), "".into())
        );
        assert_eq!(parse_circuit_name("FL- 1"), ("FL-1".into(), "".into()));
        assert_eq!(parse_circuit_name(""), ("".into(), "".into()));
    }

    #[test]
    fn circuit_matching_is_exact_but_usa_aware() {
        assert!(circuit_matches("CE-015 A", "CE-015", "A"));
        assert!(!circuit_matches("CE-015 B", "CE-015", "A"));
        // No group: both variants match (ambiguity handled later).
        assert!(circuit_matches("CE-015 A", "CE-015", ""));
        assert!(circuit_matches("CE-015 B", "CE-015", ""));
        assert!(circuit_matches("FL- 1", "FL-1", ""));
        assert!(!circuit_matches("FL-14-S", "FL-1", ""));
        assert!(circuit_matches("FL-62-S", "FL-62-S", ""));
        // Manual base without the language suffix still finds it.
        assert!(circuit_matches("FL-62-S", "FL-62", ""));
        assert!(!circuit_matches("FL-62-S", "FL-62", "A"));
        assert!(!circuit_matches("", "CE-015", "A"));
        assert!(!circuit_matches("CE-015 A", "", ""));
    }

    #[test]
    fn region_bounds_disambiguate_br_usa_codes() {
        // AL exists in both countries; the congregation country decides.
        let br_al = region_bounds("BRA", "AL").unwrap();
        let us_al = region_bounds("USA", "AL").unwrap();
        assert!(br_al.0 < 0.0 && us_al.0 > 0.0);
        assert!(region_bounds("", "FL").is_some());
        assert!(region_bounds("", "CE").is_some());
        assert!(region_bounds("BRA", "FL").is_none());
        assert!(region_bounds("", "XX").is_none());
        assert_eq!(country_hint("Miami Gardens - North Miami FL (USA)"), "USA");
        assert_eq!(country_hint("Central - Pacajus CE"), "");
        assert_eq!(country_hint("Central - Pacajus CE (10132)"), "");
    }

    #[test]
    fn event_options_offer_circuit_assembly_and_convention_choices() {
        // Shape of a real meeting-search payload around Pacajus/Miami.
        let items = vec![json!({
            "latitude": -3.88, "longitude": -38.47,
            "assemblies": [
                {"circuitSectionName": "CE-015 A", "date": "2027-02-28", "venueName": "Fortaleza, CE"},
                {"circuitSectionName": "CE-015 B", "date": "2027-03-01", "venueName": "Fortaleza, CE"},
                {"circuitSectionName": "CE-016 A", "date": "2027-02-07", "venueName": "Fortaleza, CE"},
                {"circuitSectionName": "CE-015 A", "date": "2026-01-01", "venueName": "Passada"}
            ],
            "conventions": [
                {"eventName": "Fortaleza CE (LSB) 001", "startDate": "2027-09-17", "endDate": "2027-09-19",
                 "venueName": "Salão de Assembleias", "languageGuid": "lsb-guid"},
                {"eventName": "Fortaleza CE (T) 011", "startDate": "2027-08-20", "endDate": "2027-08-22",
                 "venueName": "Salão de Assembleias", "languageGuid": "pt-guid"},
                {"eventName": "Fortaleza CE (T) 012", "startDate": "2027-08-27", "endDate": "2027-08-29",
                 "venueName": "Salão de Assembleias", "languageGuid": "pt-guid"}
            ]
        })];
        let (assemblies, conventions) =
            event_options(&items, "CE-015 A", "pt-guid", -4.17, -38.46, TODAY);
        // Only the congregation's own circuit+group, future only.
        assert_eq!(assemblies.len(), 1);
        assert_eq!(assemblies[0]["date"], "2027-02-28");
        assert_eq!(assemblies[0]["section"], "CE-015");
        assert_eq!(assemblies[0]["group"], "A");
        // Convention weekends are options; same language first.
        assert_eq!(conventions.len(), 3);
        assert_eq!(conventions[0]["label"], "Fortaleza CE (T) 011");
        assert_eq!(conventions[2]["languageMatch"], false);
        // Without a circuit name, nearby circuits become pickable
        // options (one row per circuit) that fill the circuit fields.
        let (possible, _) = event_options(&items, "", "", -4.17, -38.46, TODAY);
        let labels: Vec<&str> = possible
            .iter()
            .map(|a| a["label"].as_str().unwrap())
            .collect();
        assert_eq!(labels, ["CE-016 A", "CE-015 A", "CE-015 B"]);
    }

    #[test]
    fn implausible_negative_fails_open() {
        // Clock moved backwards / hand-edited file: an until far beyond
        // one TTL must not hide recovery.
        let mut cache = complete_cache();
        cache["negativeUntil"] = json!(NOW + NEGATIVE_TTL_SECS + 3600);
        assert!(should_refresh(Some(&cache), KEY_A, TODAY, NOW));
        // Garbage type self-heals via a refresh too.
        cache["negativeUntil"] = json!("soon");
        assert!(should_refresh(Some(&cache), KEY_A, TODAY, NOW));
    }
}
