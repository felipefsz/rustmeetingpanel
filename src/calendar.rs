//! GET /api/calendar — Memorial date, year text and daily text.
//! Port of src/server/Calendar.ps1: public official routes only, disk cache
//! in storage/runtime/calendar.json, offline fallback with last good data.
//!
//! Left out / notes for integration:
//! - Daily-text URL stays hardcoded to Portuguese, exactly like PowerShell.
//! - writtenLanguage maps pt->T / en->E inline (config/source-languages.json
//!   is not read yet; unknown languages fall back to T).
//! - Get-RemoteText host allowlist/fallback candidates are not ported; URLs
//!   here are fixed official hosts with a 10 s timeout.

use crate::AppState;
use axum::{extract::State, response::{IntoResponse, Response}, Json};
use serde_json::{json, Value};
use std::{path::PathBuf, sync::Arc, time::Duration};

fn cache_path(app: &AppState) -> PathBuf {
    app.root.join("storage").join("runtime").join("calendar.json")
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
        let profile = state["profiles"].as_array()
            .and_then(|list| list.iter().find(|p| p["id"].as_str() == Some(active)))
            .cloned().unwrap_or(Value::Null);
        let key = format!("{}|{}|{}{}|{}|{}|{}|{}",
            active,
            state["settings"]["congregation"]["guid"].as_str().unwrap_or(""),
            state["settings"]["circuitSection"].as_str().unwrap_or(""),
            state["settings"]["circuitGroup"].as_str().unwrap_or(""),
            profile["conventionDate"].as_str().unwrap_or(""),
            profile["assemblyDate"].as_str().unwrap_or(""),
            profile["memorialDate"].as_str().unwrap_or(""),
            profile["meetingTimes"]);
        (key, profile)
    };

    if let Some(cache) = &cache {
        let fresh = cache["fetchedOn"].as_str() == Some(today.as_str())
            && cache["profileKey"].as_str() == Some(profile_key.as_str())
            && cache["dailyDate"].as_str() == Some(today.as_str())
            && cache["memorialDate"].as_str().is_some_and(|d| !d.is_empty());
        if fresh {
            return Json(json!({"ok": true, "calendar": cache})).into_response();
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
    let same_profile = cache.as_ref()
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
        "yearText": cached_str("yearText"),
        "dailyText": cached_str("dailyText"),
        "dailyDate": if cached_str("dailyDate").is_empty() { today.clone() } else { cached_str("dailyDate") },
        "source": "cache",
    });

    let client = reqwest::Client::builder()
        .user_agent("MeetingPanel")
        .build()
        .unwrap_or_default();

    if let Some(text) = fetch_text(&client, "https://hub.jw.org/meetings/api/memorial").await {
        if let Ok(value) = serde_json::from_str::<Value>(&text) {
            if let Some(date) = value["memorialDate"].as_str().filter(|d| !d.is_empty()) {
                info["memorialDate"] = json!(date);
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
                if let Some(page) = fetch_text(&client, &format!("https://wol.jw.org{finder}")).await {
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
        let official_future = info["memorialDate"].as_str()
            .and_then(|d| d.parse::<jiff::civil::Date>().ok())
            .is_some_and(|d| today_date.is_some_and(|t| d >= t));
        if !official_future {
            if let Ok(manual_date) = manual["memorialDate"].as_str().unwrap_or("").parse::<jiff::civil::Date>() {
                if today_date.is_some_and(|t| manual_date >= t) {
                    info["memorialDate"] = json!(manual_date.to_string());
                    info["memorialManual"] = json!(true);
                }
            }
        }
    }
    if let Some(date) = info["memorialDate"].as_str().filter(|d| !d.is_empty()) {
        if let Ok(memorial) = date.parse::<jiff::civil::Date>() {
            let days = memorial.duration_since(crate::clock::now().date()).as_secs() / 86400;
            info["memorialDays"] = json!(days);
            info["source"] = json!("official");
        }
    }

    // Assembly/convention for the configured circuit (hub meeting-search,
    // bounds from the circuit UF prefix; cached with the calendar).
    let circuit = {
        let state = app.store.snapshot().await;
        state["settings"]["circuitSection"]
            .as_str()
            .unwrap_or("")
            .trim()
            .to_uppercase()
    };
    info["events"] = if same_profile {
        cache.as_ref().map(|c| c["events"].clone()).unwrap_or(json!([]))
    } else { json!([]) };
    // get(..2), not [..2]: circuitSection is free text (truncated only),
    // a multibyte prefix would panic the handler on every calendar call.
    if let Some(uf) = circuit.get(..2) {
        if let Some((ne_lat, ne_lon, sw_lat, sw_lon)) = uf_bounds(uf) {
            let url = format!(
                "https://hub.jw.org/meetings/api/meeting-search?eventTypes=assemblyWithCircuitOverseer&eventTypes=assemblyWithBranchRepresentative&eventTypes=convention&northEastLatitude={ne_lat}&northEastLongitude={ne_lon}&southWestLatitude={sw_lat}&southWestLongitude={sw_lon}"
            );
            if let Some(text) = fetch_text(&client, &url).await {
                if let Ok(value) = serde_json::from_str::<Value>(&text) {
                    let mut events = Vec::new();
                    for item in value["items"].as_array().into_iter().flatten() {
                        for assembly in item["assemblies"].as_array().into_iter().flatten() {
                            let section = assembly["circuitSectionName"].as_str().unwrap_or("");
                            // Exact section when a group is set (CE-021A must
                            // not match CE-021B); prefix only without group.
                            let group = manual["circuitGroup"].as_str().unwrap_or("");
                            let full_circuit = circuit.len() == 6
                                && circuit.as_bytes()[2] == b'-'
                                && circuit[3..].chars().all(|c| c.is_ascii_digit());
                            let matches = if group.is_empty() {
                                full_circuit && section.starts_with(&circuit)
                            } else {
                                section.replace(' ', "") == format!("{circuit}{group}")
                            };
                            if matches {
                                events.push(json!({
                                    "kind": "assembly",
                                    "date": assembly["date"].clone(),
                                    "label": section,
                                    "venue": assembly["venueName"].clone(),
                                }));
                            }
                        }
                        for convention in item["conventions"].as_array().into_iter().flatten() {
                            events.push(json!({
                                "kind": "convention",
                                "date": convention["startDate"].clone(),
                                "endDate": convention["endDate"].clone(),
                                "label": convention["eventName"].clone(),
                                "venue": convention["venueName"].clone(),
                            }));
                        }
                    }
                    events.sort_by(|a, b| a["date"].as_str().cmp(&b["date"].as_str()));
                    events.truncate(6);
                    info["events"] = json!(events);
                    fetched_ok = true;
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
    let congregation = {
        let state = app.store.snapshot().await;
        state["settings"]["congregation"].clone()
    };
    let guid = congregation["guid"].as_str().unwrap_or("").to_string();
    let uf = circuit.get(..2).unwrap_or("").to_string();
    if !guid.is_empty() {
        if let Some((ne_lat, ne_lon, sw_lat, sw_lon)) = uf_bounds(&uf) {
            'tiles: for row in 0..4 {
                for col in 0..4 {
                    let tile_ne_lat = ne_lat - (ne_lat - sw_lat) * row as f64 / 4.0;
                    let tile_sw_lat = ne_lat - (ne_lat - sw_lat) * (row + 1) as f64 / 4.0;
                    let tile_sw_lon = sw_lon + (ne_lon - sw_lon) * col as f64 / 4.0;
                    let tile_ne_lon = sw_lon + (ne_lon - sw_lon) * (col + 1) as f64 / 4.0;
                    let url = format!(
                        "https://hub.jw.org/meetings/api/meeting-search?eventTypes=congregation&northEastLatitude={tile_ne_lat}&northEastLongitude={tile_ne_lon}&southWestLatitude={tile_sw_lat}&southWestLongitude={tile_sw_lon}"
                    );
                    let Some(text) = fetch_text(&client, &url).await else { continue };
                    let Ok(value) = serde_json::from_str::<Value>(&text) else { continue };
                    for item in value["items"].as_array().into_iter().flatten() {
                        for meeting in item["congregationMeetings"].as_array().into_iter().flatten() {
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
        if let Ok(start) = manual["conventionDate"].as_str().unwrap_or("").parse::<jiff::civil::Date>() {
            // checked_add: a valid-but-extreme manual date (9999-12-31)
            // must not panic on the +2 days.
            let end = start.checked_add(jiff::Span::new().days(2)).unwrap_or(start);
            if today_date.is_some_and(|t| end < t) {
                // Past convention: no badge.
            } else {
            events.retain(|e| e["kind"].as_str() != Some("convention"));
            events.push(json!({
                "kind": "convention", "date": start.to_string(),
                "endDate": end.to_string(),
                "label": "Congresso", "venue": "", "manual": true,
            }));
            }
        }
        if let Some(date) = manual["assemblyDate"].as_str().unwrap_or("").parse::<jiff::civil::Date>()
            .ok().filter(|d| today_date.is_none_or(|t| *d >= t)) {
            events.retain(|e| e["kind"].as_str() != Some("assembly"));
            let group = manual["circuitGroup"].as_str().unwrap_or("");
            events.push(json!({
                "kind": "assembly", "date": date.to_string(),
                "label": format!("{}{}", manual["circuitSection"].as_str().unwrap_or(""), group),
                "venue": "", "manual": true,
            }));
        }
        events.sort_by(|a, b| a["date"].as_str().cmp(&b["date"].as_str()));
        info["events"] = json!(events);
        let times = &manual["meetingTimes"];
        if times["midweekTime"].is_string() && times["weekendTime"].is_string()
            && times["midweekDay"].is_i64() && times["weekendDay"].is_i64() {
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
    if let Some(parent) = path.parent() {
        let _ = tokio::fs::create_dir_all(parent).await;
    }
    if let Ok(text) = serde_json::to_string_pretty(&info) {
        let _ = tokio::fs::write(&path, text).await;
    }
    Json(json!({"ok": true, "calendar": info})).into_response()
}

/// GET /api/congregations?q=<nome> — hub search proxy (fixed host,
/// localhost-only via auth.rs). ID-only search has no hub API; results
/// carry the ID so the UI can filter.
pub async fn congregations(
    axum::extract::Query(params): axum::extract::Query<std::collections::HashMap<String, String>>,
) -> Response {
    // ?guid=<uuid> verifies the saved congregation still exists on hub.
    if let Some(guid) = params.get("guid").map(|g| g.trim().to_string()).filter(|g| {
        g.len() == 36 && g.chars().all(|c| c.is_ascii_hexdigit() || c == '-')
    }) {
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
            None => Json(json!({"ok": false, "error": "Sem conexão com o hub."})).into_response(),
        };
    }
    let query = params.get("q").map(|q| q.trim().to_string()).unwrap_or_default();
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
        return Json(json!({"ok": false, "error": "Sem conexão com o hub. Tente de novo.", "congregations": []}))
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
