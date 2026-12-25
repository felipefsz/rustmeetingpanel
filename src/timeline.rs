//! Automatic meeting timeline: pure state transitions ported from
//! `src/server/Timeline.ps1` + `TimelineMedia.ps1` (see docs/TIMELINE-SPEC.md).
//!
//! Pure: no I/O, no clock reads. Callers pass `now` and fresh session ids;
//! persistence/revision/save stay with the store. State is the same JSON
//! shape the PowerShell server keeps in `state.operation.timeline`.

use jiff::SignedDuration;
use jiff::ZonedDateTime as Zoned;
use serde_json::{json, Value};

fn s(v: &Value) -> String {
    match v {
        Value::String(x) => x.clone(),
        Value::Null => String::new(),
        other => other.to_string(),
    }
}
fn prop<'a>(v: &'a Value, names: &[&str]) -> Option<&'a Value> {
    names
        .iter()
        .find_map(|n| v.get(*n).filter(|x| !x.is_null()))
}
fn ps(v: &Value, names: &[&str]) -> String {
    prop(v, names).map(s).unwrap_or_default()
}
fn arr(v: &Value) -> Vec<Value> {
    v.as_array()
        .cloned()
        .unwrap_or_default()
        .into_iter()
        .filter(|x| !x.is_null())
        .collect()
}
fn iso(now: &Zoned) -> String {
    crate::clock::iso_millis(now)
}
fn parse_iso(text: &str) -> Option<Zoned> {
    crate::clock::parse_iso(text)
}

/// The media position anchor (bloco 16): `overlay.video.currentTime`
/// is the position that was true at `telemetryAt` (server epoch ms),
/// stamped by the server on every sample/transition that moves or
/// freezes it (owner sync, play, seek, pause, resume, owner change).
/// Consumers interpolate from that pair instead of trusting a stale
/// `currentTime` or their own skewed wall clock: position at server
/// time `now_ms`, advancing only while actually playing, capped at
/// 6 s of silence (NET-01 heartbeat 5 s + slack) so a dead owner
/// cannot run the position away, and never past the duration. This
/// is the one server-side copy of that rule (timeline, video
/// commands, audio-owner handoff); web clients mirror it with the
/// server-clock offset they learn from `serverNow`/`serverTime`.
pub fn anchored_video_position(video: &Value, now_ms: i64) -> f64 {
    let current = video["currentTime"].as_f64().unwrap_or(0.0).max(0.0);
    if video["playing"] != true || ps(video, &["status"]) != "playing" {
        return current;
    }
    let reported_at = video["telemetryAt"].as_i64().unwrap_or(0);
    if reported_at <= 0 {
        return current;
    }
    let age = ((now_ms - reported_at) as f64 / 1000.0).clamp(0.0, 6.0);
    let position = current + age;
    let duration = video["duration"].as_f64().unwrap_or(0.0);
    if duration > 0.0 {
        position.min(duration)
    } else {
        position
    }
}

fn effective_video_position(video: &Value, now: &Zoned) -> f64 {
    anchored_video_position(video, now.timestamp().as_millisecond())
}
fn enabled(state: &Value) -> bool {
    state["settings"]["timelineEnabled"] != false && state["settings"]["timelineAutomatic"] != false
}

/// Get-TimelineDurationSeconds: number, "mm:ss", "h:mm:ss", "5 min", "1,5 h".
pub fn duration_seconds(value: &Value) -> i64 {
    if let Some(n) = value.as_f64() {
        return n.round().max(0.0) as i64;
    }
    let text = s(value).trim().replace(',', ".");
    if text.is_empty() {
        return 0;
    }
    let parts: Vec<&str> = text.split(':').collect();
    let clock = |p: &[&str]| -> Option<i64> {
        if p.iter()
            .all(|x| !x.is_empty() && x.chars().all(|c| c.is_ascii_digit()))
        {
            Some(
                p.iter()
                    .fold(0i64, |acc, x| acc * 60 + x.parse::<i64>().unwrap_or(0)),
            )
        } else {
            None
        }
    };
    if (parts.len() == 2 && parts[0].len() <= 4) || (parts.len() == 3 && parts[0].len() <= 3) {
        if let Some(v) = clock(&parts) {
            return v;
        }
    }
    // first number in the text; unit letter anywhere after decides the scale
    let mut num = String::new();
    let mut seen_dot = false;
    for c in text.chars() {
        if c.is_ascii_digit() || (c == '.' && !num.is_empty() && !seen_dot) {
            seen_dot |= c == '.';
            num.push(c);
        } else if !num.is_empty() {
            break;
        }
    }
    let Ok(mut seconds) = num.parse::<f64>() else {
        return 0;
    };
    let lower = text.to_lowercase();
    if lower.contains('h') {
        seconds *= 3600.0;
    } else if lower.contains('m') {
        seconds *= 60.0;
    }
    seconds.round().max(0.0) as i64
}

fn order_value(v: &Value, fallback: f64) -> f64 {
    match prop(
        v,
        &["sourceOrder", "editorialOrder", "displayOrder", "order"],
    ) {
        Some(x) => s(x)
            .trim()
            .parse::<f64>()
            .ok()
            .filter(|n| n.is_finite())
            .unwrap_or(fallback),
        None => fallback,
    }
}
fn has_order(v: &Value) -> bool {
    prop(
        v,
        &["sourceOrder", "editorialOrder", "displayOrder", "order"],
    )
    .map(|x| !s(x).trim().is_empty())
    .unwrap_or(false)
}
/// "song:{occurrence}:{number}" / "official-song:{occurrence}:{number}".
fn parse_song_ref(text: &str) -> Option<(i64, i64)> {
    let mut parts = text.trim().split(':');
    let head = parts.next()?;
    if head != "song" && head != "official-song" {
        return None;
    }
    let occurrence: i64 = parts.next()?.parse().ok()?;
    let number: i64 = parts.next()?.parse().ok()?;
    (number > 0).then_some((occurrence, number))
}
fn song_number(song: &Value) -> String {
    let n = ps(song, &["number", "Number", "track", "Track"]);
    if !n.is_empty() && n != "0" {
        return n;
    }
    // Library items carry the number only inside id/sourceId.
    for field in ["sourceId", "id"] {
        if let Some((_, number)) = parse_song_ref(&ps(song, &[field])) {
            return number.to_string();
        }
    }
    // "Cântico 22. …" / "Song 22. …" / "22. …" titles.
    let title = ps(song, &["title", "Title", "label", "Label"]);
    let lower = title.trim().to_lowercase();
    for known in ["cântico", "cantico", "song"] {
        if let Some(rest) = lower.strip_prefix(known) {
            let digits: String = rest
                .trim_start()
                .chars()
                .take_while(|c| c.is_ascii_digit())
                .collect();
            if !digits.is_empty() {
                return digits;
            }
        }
    }
    if let Value::String(text) = song {
        // Get-SourceSongNumber equivalent: first integer in the label
        let digits: String = text
            .chars()
            .skip_while(|c| !c.is_ascii_digit())
            .take_while(|c| c.is_ascii_digit())
            .collect();
        return digits;
    }
    String::new()
}
/// Standard song name everywhere (Andrey): "Cântico 22. Que venha o reino
/// de Deus!" — label + number + ". " + song name. Accepts the raw shapes
/// the sources produce: "22. Que venha…", "Que venha…", "Cântico 22",
/// "Cântico 22. Que venha…" (and the English "Song" equivalents).
pub fn song_display_title(label: &str, number: i64, raw_title: &str) -> String {
    let raw = raw_title.trim();
    if number <= 0 {
        return raw.to_string();
    }
    let mut rest = raw;
    // Strip a leading label ("Cântico"/"Cantico"/"Song", any case).
    let lower = rest.to_lowercase();
    for known in ["cântico", "cantico", "song"] {
        if lower.starts_with(known) {
            rest = rest[known.len()..].trim_start();
            break;
        }
    }
    // Strip a leading number with its separator ("22.", "22 -", "22:").
    let digits: String = rest.chars().take_while(|c| c.is_ascii_digit()).collect();
    if !digits.is_empty() {
        rest = rest[digits.len()..].trim_start_matches(['.', '-', ':', ')', ' ']);
    }
    let name = rest.trim();
    if name.is_empty() || name.eq_ignore_ascii_case(label) {
        format!("{label} {number}")
    } else {
        format!("{label} {number}. {name}")
    }
}
fn song_label_for(state: &Value, raw_title: &str) -> &'static str {
    if state["meeting"]["language"] == "en" || raw_title.trim().to_lowercase().starts_with("song") {
        "Song"
    } else {
        "Cântico"
    }
}
fn song_duration(song: &Value, catalog: &[Value]) -> i64 {
    let d = duration_seconds(prop(song, &["duration", "Duration"]).unwrap_or(&Value::Null));
    if d > 0 {
        return d;
    }
    let number = song_number(song);
    catalog
        .iter()
        .find(|c| ps(c, &["number"]) == number)
        .map(|c| c["duration"].as_f64().unwrap_or(0.0).round().max(0.0) as i64)
        .unwrap_or(0)
}

/// Get-MeetingTimelineSchedule. `catalog` is the local song catalog (may be
/// empty); `opening_label` is the localized "initial comments" label.
pub fn build_schedule(state: &Value, catalog: &[Value], opening_label: &str) -> Vec<Value> {
    let meeting = &state["meeting"];
    if meeting.is_null() {
        return Vec::new();
    }
    let parts = arr(&meeting["program"]);
    let mut events: Vec<Value> = Vec::new();
    // A part without an editorial order (custom part added by the
    // operator, bloco 16) sits where the program array puts it:
    // interpolated between its ordered neighbours, or just after the
    // last ordered part (before the closing comments at study+0.25
    // and the closing song) when appended at the end. The old
    // 1e9+index fallback dropped it after the closing song, outside
    // the expected flow and the pacing account. With no ordered
    // part at all (weekend talk/study) the index fallback stands —
    // the weekend song slots are computed from it.
    let raw_orders: Vec<Option<f64>> = parts
        .iter()
        .map(|part| has_order(part).then(|| order_value(part, 0.0)))
        .collect();
    let resolved_orders: Vec<f64> = (0..parts.len())
        .map(|index| {
            if let Some(order) = raw_orders[index] {
                return order;
            }
            let prev = (0..index).rev().find_map(|i| raw_orders[i].map(|o| (i, o)));
            let next = (index + 1..parts.len()).find_map(|i| raw_orders[i].map(|o| (i, o)));
            match (prev, next) {
                (Some((pi, po)), Some((ni, no))) => {
                    po + (no - po) * (index - pi) as f64 / (ni - pi) as f64
                }
                (Some((pi, po)), None) => {
                    let run = parts.len() - pi - 1;
                    po + 0.25 * (index - pi) as f64 / (run + 1) as f64
                }
                (None, Some((ni, no))) => no - 0.25 * (ni - index) as f64 / (ni + 1) as f64,
                (None, None) => 1_000_000_000.0 + index as f64,
            }
        })
        .collect();
    let mut part_orders: Vec<f64> = Vec::new();
    let mut explicit_order = false;
    for (index, part) in parts.iter().enumerate() {
        explicit_order |= has_order(part);
        let order = resolved_orders[index];
        part_orders.push(order);
        let duration =
            duration_seconds(prop(part, &["duration", "time", "minutes"]).unwrap_or(&Value::Null));
        let mut title = ps(part, &["title", "description"]);
        if title.is_empty() {
            title = format!("Parte {}", index + 1);
        }
        let id = ps(part, &["id"]);
        events.push(json!({
            "id": id, "kind": "part", "title": title,
            "sectionKey": ps(part, &["sectionKey", "section"]),
            "partId": id, "sourceId": "", "occurrence": 0, "order": order,
            "durationSeconds": duration, "durationKnown": duration > 0,
            "optional": false, "sourceOrder": order, "index": index,
        }));
    }
    let first_part_order = part_orders.iter().cloned().fold(f64::INFINITY, f64::min);
    let first_part_order = if first_part_order.is_finite() {
        first_part_order
    } else {
        1_000_000_000.0
    };

    // Songs: openingSong, songs[], watchtower.songs[], then mediaLibrary songs.
    let mut records: Vec<(Value, &str)> = Vec::new();
    if !meeting["openingSong"].is_null() {
        records.push((meeting["openingSong"].clone(), "opening"));
    }
    records.extend(arr(&meeting["songs"]).into_iter().map(|v| (v, "program")));
    records.extend(
        arr(&meeting["watchtower"]["songs"])
            .into_iter()
            .map(|v| (v, "watchtower")),
    );
    records.extend(
        arr(&meeting["mediaLibrary"])
            .into_iter()
            .filter(|m| {
                let role = ps(m, &["role"]).to_lowercase();
                role.contains("song") || role.contains("cantico") || role.contains("cântico")
            })
            .map(|v| (v, "library")),
    );

    let mut songs: Vec<Value> = Vec::new();
    let mut song_sources: Vec<&str> = Vec::new();
    for (song, source) in records {
        let number = song_number(&song);
        if number.is_empty() {
            continue;
        }
        let occurrence = if source == "opening" {
            0
        } else {
            prop(&song, &["occurrence", "Occurrence"])
                .and_then(|v| v.as_i64().or_else(|| s(v).parse().ok()))
                .filter(|o| *o >= 0)
                .or_else(|| parse_song_ref(&ps(&song, &["sourceId", "id"])).map(|(o, _)| o))
                .unwrap_or(songs.len() as i64 + 1)
        };
        let duration = song_duration(&song, catalog);
        let source_id = ps(&song, &["sourceId", "id", "videoId"]);
        let raw_title = ps(&song, &["title", "Title", "label", "Label"]);
        let title = song_display_title(
            song_label_for(state, &raw_title),
            number.parse::<i64>().unwrap_or(0),
            &raw_title,
        );
        // Duplicates: the same occurrence seen again (mediaLibrary copy),
        // and the midweek opening song, which openingSong repeats as
        // songs[0] (occurrence 1). A Watchtower song with the informed
        // opening's number is a genuine second singing — never merged.
        let duplicate = songs
            .iter()
            .enumerate()
            .find(|(index, e)| {
                ps(e, &["number"]) == number
                    && (e["occurrence"].as_i64() == Some(occurrence)
                        || (song_sources[*index] == "opening"
                            && source == "program"
                            && occurrence == 1)
                        || (source == "library"
                            && occurrence == 0
                            && song_sources[*index] == "program"
                            && e["occurrence"].as_i64() == Some(1)))
            })
            .map(|(index, _)| index);
        if let Some(index) = duplicate {
            let existing = &mut songs[index];
            if existing["durationSeconds"].as_i64().unwrap_or(0) <= 0 && duration > 0 {
                existing["durationSeconds"] = json!(duration);
                existing["durationKnown"] = json!(true);
            }
            // Keep the fuller title (with the song name) when one copy has it.
            if title.len() > ps(existing, &["title"]).len() {
                existing["title"] = json!(title);
            }
            if source == "library" && occurrence == 0 && existing["isOpening"] != true {
                existing["isOpening"] = json!(true);
                existing["occurrence"] = json!(0);
                existing["id"] = json!(format!("official-song:0:{number}"));
                song_sources[index] = "opening";
            }
            continue;
        }
        let mut order = order_value(&song, 2_000_000_000.0 + songs.len() as f64);
        if source == "opening" && order >= 2_000_000_000.0 {
            order = -100_000.0 + occurrence as f64;
        }
        songs.push(json!({
            "id": format!("official-song:{occurrence}:{number}"), "kind": "song",
            "title": title, "sectionKey": "song", "partId": "songs",
            "sourceId": if source_id.is_empty() { format!("song:{occurrence}:{number}") } else { source_id.clone() },
            "number": number.parse::<i64>().unwrap_or(0), "occurrence": occurrence,
            "order": order, "durationSeconds": duration, "durationKnown": duration > 0,
            "optional": source == "opening" && source_id.is_empty(),
            "isOpening": source == "opening", "sourceOrder": order,
        }));
        song_sources.push(source);
    }

    // Opening song is always the first editorial block. Without an
    // openingSong, only the midweek program's first song is the opening;
    // on the weekend the first Watchtower song is the middle song and is
    // never promoted (the informed opening song wins, or there is none).
    let is_weekend = ps(meeting, &["type"]) == "weekend";
    let opening_idx = songs
        .iter()
        .enumerate()
        .filter(|(_, e)| e["isOpening"] == true)
        .min_by(|a, b| cmp_event(a.1, b.1))
        .map(|(i, _)| i)
        .or_else(|| {
            if is_weekend {
                None
            } else {
                songs
                    .iter()
                    .enumerate()
                    .filter(|(i, _)| song_sources[*i] == "program")
                    .min_by(|a, b| cmp_event(a.1, b.1))
                    .map(|(i, _)| i)
            }
        });
    if let Some(opening_idx) = opening_idx {
        let opening_id = ps(&songs[opening_idx], &["id"]);
        for song in songs.iter_mut() {
            song["isOpening"] = json!(ps(song, &["id"]) == opening_id);
        }
        songs[opening_idx]["order"] = json!(-100_000.0);
        songs[opening_idx]["sourceOrder"] = json!(-100_000.0);
        if !explicit_order {
            let base = part_orders
                .iter()
                .cloned()
                .fold(f64::NEG_INFINITY, f64::max);
            let base = if base.is_finite() {
                base
            } else {
                -100_000.0 + 0.5
            };
            let mut rest: Vec<usize> = songs
                .iter()
                .enumerate()
                .filter(|(_, e)| e["isOpening"] != true)
                .map(|(i, _)| i)
                .collect();
            rest.sort_by(|a, b| cmp_event(&songs[*a], &songs[*b]));
            for (i, idx) in rest.into_iter().enumerate() {
                let order = base + 0.5 + i as f64;
                songs[idx]["order"] = json!(order);
                songs[idx]["sourceOrder"] = json!(order);
            }
        }
    }

    if is_weekend && !part_orders.is_empty() {
        // Fixed weekend order: opening, talk, middle song, study, closing song.
        let mut sorted = part_orders.clone();
        sorted.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
        let mut study: Vec<usize> = songs
            .iter()
            .enumerate()
            .filter(|(_, e)| e["isOpening"] != true)
            .map(|(i, _)| i)
            .collect();
        study.sort_by_key(|i| songs[*i]["occurrence"].as_i64().unwrap_or(0));
        let count = study.len();
        for (pos, idx) in study.into_iter().enumerate() {
            let slot = if count >= 2 && pos == 0 && sorted.len() >= 2 {
                sorted[0] + 0.5
            } else {
                sorted[sorted.len() - 1] + 0.5 + (pos.saturating_sub(1) as f64) * 0.1
            };
            songs[idx]["order"] = json!(slot);
            songs[idx]["sourceOrder"] = json!(slot);
        }
    }

    {
        // Opening comments exist in both meetings (1 min); the segment only
        // starts counting when the operator removes the cover. A settings
        // override wins over the official program duration.
        let comments_order = if opening_idx.is_some() {
            -100_000.0 + 0.5
        } else {
            first_part_order - 0.5
        };
        let configured = state["settings"]["openingCommentsSeconds"]
            .as_i64()
            .unwrap_or(0);
        let official = meeting["openingCommentsSeconds"].as_i64().unwrap_or(0);
        let duration = if configured > 0 {
            configured
        } else if official > 0 {
            official
        } else {
            60
        };
        events.push(json!({
            "id": "opening-comments", "kind": "opening", "title": opening_label,
            "sectionKey": "opening", "partId": "", "sourceId": "", "occurrence": 0,
            "order": comments_order, "durationSeconds": duration, "durationKnown": true,
            "optional": false, "sourceOrder": comments_order,
        }));
    }
    {
        // Closing comments: 3 min after the Bible study in both meetings
        // (the workbook/Watchtower program includes them), configurable
        // like the opening comments; 0 in settings hides the block. It
        // sits between the study part and the closing song.
        let closing = state["settings"]["closingCommentsSeconds"]
            .as_i64()
            .unwrap_or(180);
        if !parts.is_empty() {
            let study_idx = parts
                .iter()
                .position(|part| {
                    let id = ps(part, &["id"]).to_lowercase();
                    let title = ps(part, &["title", "description"]).to_lowercase();
                    id.contains("study")
                        || title.contains("estudo bíblico")
                        || title.contains("estudo biblico")
                        || title.contains("bible study")
                })
                .unwrap_or(parts.len() - 1);
            // After the study AND after any part the operator appended
            // past it (custom part, bloco 16): closing comments close
            // the parts, the closing song still follows them.
            let order = part_orders[study_idx].max(part_orders[parts.len() - 1]) + 0.25;
            let label = if opening_label.to_lowercase().contains("opening") {
                "Closing comments"
            } else {
                "Comentários finais"
            };
            if closing > 0 {
                events.push(json!({
                    "id": "closing-comments", "kind": "closing", "title": label,
                    "sectionKey": "closing", "partId": "", "sourceId": "", "occurrence": 0,
                    "order": order, "durationSeconds": closing, "durationKnown": true,
                    "optional": true, "manualOnly": true, "sourceOrder": order,
                }));
            } else {
                // Configured off: still signalled on the timeline (muted
                // placeholder), never counted, never expected.
                events.push(json!({
                    "id": "closing-comments-disabled", "kind": "placeholder",
                    "title": label, "sectionKey": "closing", "partId": "",
                    "sourceId": "", "occurrence": 0, "order": order,
                    "durationSeconds": 0, "durationKnown": false,
                    "optional": true, "manualOnly": true,
                    "countsInPacing": false, "disabled": true,
                    "sourceOrder": order,
                }));
            }
        }
    }
    // Optional pre-meeting countdown (temporizador, default 5 min),
    // before the opening song: "Mostrar temporizador" puts it on the
    // overlay, "Iniciar temporizador"
    // starts counting (and the meeting session). It never counts toward
    // pacing/report totals. Absent setting = legacy schedule (the store
    // default turns it on for real states).
    let timer_step = state["settings"]["timelineTimerStepEnabled"] == true;
    // Planned = configured duration (default 5 min); the card only
    // overrides when the operator changed it explicitly. A stale card
    // value (old builds borrowed it for closing comments: 3:00) never
    // rewrites the plan. Once under way the planned value stands.
    let phase = ps(&state["operation"]["timeline"], &["phase"]);
    let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let planned_existing = schedule(state)
        .iter()
        .find(|e| ps(e, &["id"]) == "pre-meeting-timer")
        .and_then(|e| e["durationSeconds"].as_i64())
        .unwrap_or(0);
    let card_seconds = state["timer"]["durationSeconds"].as_i64().unwrap_or(0);
    let timer_seconds = if !matches!(phase.as_str(), "idle" | "")
        && active_id != "pre-meeting-timer"
        && planned_existing > 0
    {
        planned_existing.clamp(1, 3600)
    } else if state["timer"]["preMeetingExplicit"] == true && card_seconds > 0 {
        card_seconds.clamp(1, 3600)
    } else {
        state["settings"]["timelineOpeningSeconds"]
            .as_i64()
            .unwrap_or(300)
            .clamp(30, 3600)
    };
    if timer_step {
        let label = if opening_label.to_lowercase().contains("opening") {
            "Countdown"
        } else {
            "Temporizador"
        };
        events.push(json!({
            "id": "pre-meeting-timer", "kind": "timer", "title": label,
            "sectionKey": "timer", "partId": "", "sourceId": "", "occurrence": 0,
            "order": -100_001.0, "durationSeconds": timer_seconds,
            "durationKnown": true, "optional": true, "manualOnly": false,
            "countsInPacing": false, "defaultSelected": true,
            "sourceOrder": -100_001.0,
        }));
    }
    if !timer_step {
        let label = if opening_label.to_lowercase().contains("opening") {
            "Countdown"
        } else {
            "Temporizador"
        };
        events.push(json!({
            "id": "pre-meeting-timer-disabled", "kind": "placeholder",
            "title": label, "sectionKey": "timer", "partId": "",
            "sourceId": "", "occurrence": 0, "order": -100_001.0,
            "durationSeconds": 0, "durationKnown": false,
            "optional": true, "manualOnly": true,
            "countsInPacing": false, "disabled": true,
            "sourceOrder": -100_001.0,
        }));
    }
    if is_weekend && opening_idx.is_none() && !parts.is_empty() {
        // Weekend without an informed opening song: signal it on the
        // timeline instead of silently starting at the comments. The
        // Watchtower songs stay middle/closing, never promoted.
        let label = if opening_label.to_lowercase().contains("opening") {
            "No opening song selected"
        } else {
            "Sem cântico inicial selecionado"
        };
        events.push(json!({
            "id": "missing-opening-song", "kind": "placeholder",
            "title": label, "sectionKey": "song", "partId": "",
            "sourceId": "", "occurrence": 0, "order": -100_000.0,
            "durationSeconds": 0, "durationKnown": false,
            "optional": true, "manualOnly": true,
            "countsInPacing": false, "missing": true,
            "sourceOrder": -100_000.0,
        }));
    }
    // The opening song comes pre-selected when there is no timer step:
    // put its media on the overlay first, then start the countdown.
    if let Some(opening_idx) = opening_idx {
        if !timer_step {
            songs[opening_idx]["defaultSelected"] = json!(true);
        }
        songs[opening_idx]["preMeetingTimerSeconds"] = json!(timer_seconds);
    }
    events.extend(songs);
    events.retain(|e| !ps(e, &["id"]).is_empty());
    events.sort_by(cmp_event);
    events
}

fn cmp_event(a: &Value, b: &Value) -> std::cmp::Ordering {
    let rank = |e: &Value| match ps(e, &["kind"]).as_str() {
        "song" => 0,
        "opening" => 1,
        _ => 2,
    };
    a["order"]
        .as_f64()
        .unwrap_or(0.0)
        .partial_cmp(&b["order"].as_f64().unwrap_or(0.0))
        .unwrap_or(std::cmp::Ordering::Equal)
        .then(rank(a).cmp(&rank(b)))
        .then(
            a["occurrence"]
                .as_i64()
                .unwrap_or(0)
                .cmp(&b["occurrence"].as_i64().unwrap_or(0)),
        )
}

pub fn default_timeline() -> Value {
    json!({
        "startedAt": "", "anchorPartId": "", "sessionId": "", "phase": "idle",
        "activeItemId": "", "expectedItemId": "", "selectedItemId": "",
        "elapsedSeconds": 0,
        "completedSeconds": 0, "actualCompletedSeconds": 0,
        "unknownSegmentCount": 0, "schedule": [], "activeStartedAt": "",
        "segmentElapsedSeconds": 0, "lastCompletedItemId": "",
        "pendingPartId": "", "pendingPrepareAt": "", "pendingCoverAt": "",
        "lastTransitionAt": "",
        "lastCompletedPartId": "", "mediaSessionId": "", "completedItemIds": [],
        "actualSecondsByItemId": {},
        // Part inserted over a counting segment (bloco 15): null, or
        // {returnItemId, insertedItemId, expectedItemId, anchorPartId,
        //  segmentElapsedSeconds, cardTimerPaused}. Hiding the inserted
        // part resumes the return segment where it froze.
        "insertion": null,
    })
}

/// Get-TimelineState: fill missing fields with defaults, in place.
pub fn ensure_timeline(state: &mut Value) -> &mut Value {
    if !state["operation"].is_object() {
        state["operation"] = json!({});
    }
    if !state["operation"]["timeline"].is_object() {
        state["operation"]["timeline"] = default_timeline();
    }
    let defaults = default_timeline();
    let timeline = state["operation"]["timeline"].as_object_mut().unwrap();
    for (key, value) in defaults.as_object().unwrap() {
        timeline.entry(key.clone()).or_insert_with(|| value.clone());
    }
    if !timeline["schedule"].is_array() {
        timeline["schedule"] = json!([]);
    }
    &mut state["operation"]["timeline"]
}

fn schedule(state: &Value) -> Vec<Value> {
    arr(&state["operation"]["timeline"]["schedule"])
}
pub fn event(state: &Value, item_id: &str) -> Option<Value> {
    if item_id.trim().is_empty() {
        return None;
    }
    schedule(state)
        .into_iter()
        .find(|e| ps(e, &["id"]) == item_id)
}
/// Operational order: optional countdown, opening song, opening
/// comments, then the editorial schedule order. (Cover-first flow still
/// works: completing the comments before the song jumps back to it —
/// see complete_segment.)
fn operational_schedule(state: &Value) -> Vec<Value> {
    let rank = |e: &Value| match ps(e, &["id"]).as_str() {
        "pre-meeting-timer" => 0,
        "opening-comments" => 2,
        _ if e["isOpening"] == true => 1,
        _ => 3,
    };
    let mut events = schedule(state);
    events.sort_by_key(rank);
    events
}
pub fn next_event(state: &Value, item_id: &str) -> Option<Value> {
    let schedule = operational_schedule(state);
    if schedule.is_empty() {
        return None;
    }
    if item_id.trim().is_empty() {
        return schedule
            .into_iter()
            .find(|e| ps(e, &["kind"]) != "placeholder");
    }
    let index = schedule.iter().position(|e| ps(e, &["id"]) == item_id)?;
    schedule
        .into_iter()
        .skip(index + 1)
        .find(|e| ps(e, &["kind"]) != "placeholder")
}
fn opening_song_id(state: &Value) -> String {
    schedule(state)
        .into_iter()
        .find(|e| ps(e, &["kind"]) == "song" && e["isOpening"] == true)
        .map(|e| ps(&e, &["id"]))
        .unwrap_or_default()
}
/// Cover is on screen: the operator presses "Iniciar mídia" next, so
/// the armed segment is the opening song (expected: opening comments,
/// which auto-start when the song ends). Without an opening song the
/// cover arms the comments directly (legacy cover-hide start).
fn arm_cover_segment(state: &mut Value) {
    let song = opening_song_id(state);
    let (active, expected) = if song.is_empty() {
        (
            "opening-comments".to_string(),
            next_event(state, "opening-comments")
                .map(|e| ps(&e, &["id"]))
                .unwrap_or_default(),
        )
    } else {
        (song, "opening-comments".to_string())
    };
    let timeline = ensure_timeline(state);
    timeline["activeItemId"] = json!(active);
    timeline["expectedItemId"] = json!(expected);
    timeline["phase"] = json!("waiting");
    timeline["segmentElapsedSeconds"] = json!(0);
    timeline["activeStartedAt"] = json!("");
}
pub fn next_part_event(state: &Value, item_id: &str) -> Option<Value> {
    let schedule = schedule(state);
    let start = if item_id.trim().is_empty() {
        -1
    } else {
        schedule
            .iter()
            .position(|e| ps(e, &["id"]) == item_id)
            .map(|i| i as i64)
            .unwrap_or(-1)
    };
    schedule
        .into_iter()
        .skip((start + 1) as usize)
        .find(|e| ps(e, &["kind"]) == "part")
}

/// Identity of the loaded meeting for inserted-song ownership: an
/// inserted song belongs to this week/type/language/congregation only.
fn meeting_key(state: &Value) -> String {
    if !state["meeting"].is_object() {
        return String::new();
    }
    format!(
        "{}|{}|{}|{}|{}",
        ps(&state["meeting"], &["year"]),
        ps(&state["meeting"], &["week"]),
        ps(&state["meeting"], &["type"]),
        ps(&state["meeting"], &["language"]),
        ps(state, &["activeProfileId"]),
    )
}

/// Sync-TimelineSchedule: replace schedule when id/order/duration signature changes.
pub fn sync_schedule(state: &mut Value, catalog: &[Value], opening_label: &str) -> bool {
    ensure_timeline(state);
    let signature = |events: &[Value]| {
        events
            .iter()
            .map(|e| {
                format!(
                    "{}:{}:{}:{}:{}",
                    ps(e, &["id"]),
                    e["order"],
                    e["durationSeconds"],
                    ps(e, &["title"]),
                    e["isOpening"]
                )
            })
            .collect::<Vec<_>>()
            .join("|")
    };
    let old = schedule(state);
    let mut new = build_schedule(state, catalog, opening_label);
    // Songs inserted manually during the meeting live only in the
    // schedule; a rebuild from the program must not drop them (their
    // counted time and report rows belong to the session) — but only
    // within the same meeting: an inserted song never crosses a week,
    // meeting-type or congregation change. Legacy unstamped segments
    // survive only inside a live session (pre-stamp state).
    let key = meeting_key(state);
    let live_session = !ps(&state["operation"]["timeline"], &["sessionId"])
        .trim()
        .is_empty()
        && !matches!(
            ps(&state["operation"]["timeline"], &["phase"]).as_str(),
            "idle" | "complete" | ""
        );
    let inserted: Vec<Value> = old
        .iter()
        .filter(|e| ps(e, &["id"]).starts_with("inserted-song:"))
        .filter(|e| {
            let stamp = ps(e, &["meetingKey"]);
            if stamp.is_empty() {
                live_session
            } else {
                !key.is_empty() && stamp == key
            }
        })
        .cloned()
        .collect();
    if !inserted.is_empty() {
        new.extend(inserted);
        new.sort_by(cmp_event);
    }
    let changed = !(signature(&old) == signature(&new) && old.len() == new.len());
    if changed {
        ensure_timeline(state)["schedule"] = Value::Array(new.clone());
        // Week/type/congregation change: an insertion pointing at
        // segments that no longer exist must not survive as a zombie
        // (hide would yank the timeline back to a vanished part).
        if let Some(record) = insertion(state) {
            let alive = |id: &str| new.iter().any(|e| ps(e, &["id"]) == id);
            if !alive(&ps(&record, &["returnItemId"])) || !alive(&ps(&record, &["insertedItemId"]))
            {
                ensure_timeline(state)["insertion"] = Value::Null;
                resume_insertion_card_timer(state, &record, &crate::clock::steady_now());
            }
        }
        // Bloco 16: program edits sync immediately, so deleting the
        // counting/expected part must not leave dangling ids — a
        // running segment whose event vanished could never complete
        // (complete_segment needs the event) and froze the ritmo.
        // The deleted segment books nothing (operator removed it);
        // the session and its completed totals survive, and the
        // operator picks the next step. A vanished expected/anchor
        // is recomputed from the surviving active segment.
        let alive = |id: &str| !id.is_empty() && new.iter().any(|e| ps(e, &["id"]) == id);
        let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
        if !active_id.is_empty() && !alive(&active_id) {
            let timeline = ensure_timeline(state);
            timeline["activeItemId"] = json!("");
            timeline["expectedItemId"] = json!("");
            timeline["anchorPartId"] = json!("");
            timeline["segmentElapsedSeconds"] = json!(0);
            timeline["activeStartedAt"] = json!("");
            timeline["pendingPartId"] = json!("");
            timeline["pendingPrepareAt"] = json!("");
            if !matches!(ps(timeline, &["phase"]).as_str(), "idle" | "complete" | "") {
                timeline["phase"] = json!("ready");
            }
        } else if !active_id.is_empty() {
            let expected_id = ps(&state["operation"]["timeline"], &["expectedItemId"]);
            if !expected_id.is_empty() && !alive(&expected_id) {
                let next = next_event(state, &active_id)
                    .map(|e| ps(&e, &["id"]))
                    .unwrap_or_default();
                ensure_timeline(state)["expectedItemId"] = json!(next);
            }
            let anchor_id = ps(&state["operation"]["timeline"], &["anchorPartId"]);
            if !anchor_id.is_empty() && !alive(&anchor_id) {
                ensure_timeline(state)["anchorPartId"] = json!("");
            }
        }
    }
    // Idle timeline: the opening song is the pre-selected item (media
    // shortcut + pre-meeting countdown flow starts from it).
    let timeline = &state["operation"]["timeline"];
    let idle = matches!(ps(timeline, &["phase"]).as_str(), "idle" | "");
    let selected = ps(timeline, &["selectedItemId"]);
    let selected_valid = new.iter().any(|e| ps(e, &["id"]) == selected);
    if idle && !selected_valid {
        if let Some(opening) = new.iter().find(|e| e["defaultSelected"] == true) {
            let id = ps(opening, &["id"]);
            ensure_timeline(state)["selectedItemId"] = json!(id);
            return true;
        }
    }
    changed
}

pub fn elapsed_seconds(state: &Value, now: &Zoned) -> i64 {
    let timeline = &state["operation"]["timeline"];
    let mut elapsed = timeline["segmentElapsedSeconds"]
        .as_f64()
        .unwrap_or(0.0)
        .max(0.0);
    if matches!(ps(timeline, &["phase"]).as_str(), "running" | "media") {
        if let Some(started) = parse_iso(&ps(timeline, &["activeStartedAt"])) {
            elapsed += now
                .timestamp()
                .duration_since(started.timestamp())
                .as_millis() as f64
                / 1000.0;
            elapsed = elapsed.max(
                timeline["segmentElapsedSeconds"]
                    .as_f64()
                    .unwrap_or(0.0)
                    .max(0.0),
            );
        }
    }
    elapsed.floor().max(0.0) as i64
}

/// Set-TimelineActiveEvent.
pub fn set_active_event(
    state: &mut Value,
    item_id: &str,
    requested_phase: Option<&str>,
    allow_before_start: bool,
    now: Zoned,
    new_session_id: &str,
) -> bool {
    ensure_timeline(state);
    let Some(event) = event(state, item_id) else {
        return false;
    };
    // Live insertion (bloco 15) must never become a zombie: moving
    // the timeline anywhere other than the inserted part resolves it
    // here, whoever the caller is (part show, nextCue-air, song
    // media, closing/opening start, preparation).
    let mut restore_insertion: Option<Value> = None;
    if let Some(record) = insertion(state) {
        let return_id = ps(&record, &["returnItemId"]);
        let inserted_id = ps(&record, &["insertedItemId"]);
        if item_id == return_id {
            // Operator went back to the paused part itself: it airs /
            // counts again with its frozen elapsed (applied below,
            // after the normal segment reset), nothing is booked.
            ensure_timeline(state)["insertion"] = Value::Null;
            resume_insertion_card_timer(state, &record, &now);
            restore_insertion = Some(record);
        } else if item_id != inserted_id {
            // Operator moved on (next step, song, comments): book the
            // paused segment with its frozen elapsed instead of
            // losing it, then proceed to the requested item.
            ensure_timeline(state)["insertion"] = Value::Null;
            let timeline = ensure_timeline(state);
            timeline["activeItemId"] = json!(return_id);
            timeline["phase"] = json!("running");
            timeline["segmentElapsedSeconds"] = record["segmentElapsedSeconds"].clone();
            timeline["activeStartedAt"] = json!(iso(&now));
            complete_segment(state, now.clone());
            resume_insertion_card_timer(state, &record, &now);
        }
    }
    // Switching away from a counting segment completes it with its real
    // elapsed time (comments -> song play, part -> next part/song). The
    // timeline clock is its own; the card timer never completes segments.
    let prev_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let prev_phase = ps(&state["operation"]["timeline"], &["phase"]);
    if !prev_id.is_empty() && prev_id != item_id {
        if matches!(prev_phase.as_str(), "running" | "media") {
            complete_segment(state, now.clone());
        } else {
            // Frozen segment (song hidden, part back on the overlay):
            // switching away books its counted time instead of
            // discarding it with the segment clock reset below.
            book_frozen_segment(state, now.clone(), false);
        }
    }
    if ps(&state["operation"]["timeline"], &["sessionId"])
        .trim()
        .is_empty()
    {
        if !allow_before_start {
            return false;
        }
        let timeline = ensure_timeline(state);
        timeline["sessionId"] = json!(new_session_id);
        timeline["startedAt"] = json!("");
        timeline["completedSeconds"] = json!(0);
        timeline["actualCompletedSeconds"] = json!(0);
        timeline["actualSecondsByItemId"] = json!({});
        timeline["unknownSegmentCount"] = json!(0);
    }
    let same = ps(&state["operation"]["timeline"], &["activeItemId"]) == ps(&event, &["id"]);
    let next_id = next_event(state, item_id)
        .map(|e| ps(&e, &["id"]))
        .unwrap_or_default();
    let timer_running = ps(&state["timer"], &["status"]) == "running";
    let timeline = ensure_timeline(state);
    timeline["activeItemId"] = json!(ps(&event, &["id"]));
    timeline["expectedItemId"] = json!(next_id);
    if ps(&event, &["kind"]) == "part" {
        timeline["anchorPartId"] = json!(ps(&event, &["id"]));
    }
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    if !same {
        timeline["segmentElapsedSeconds"] = json!(0);
    }
    let phase = match requested_phase {
        Some(p) => p.to_string(),
        None if ps(&event, &["kind"]) == "song" => "media".into(),
        None if timer_running => "running".into(),
        None => "ready".into(),
    };
    if phase == "running" || phase == "media" {
        if !same || ps(timeline, &["activeStartedAt"]).trim().is_empty() {
            timeline["activeStartedAt"] = json!(iso(&now));
        }
    } else {
        // Back on the overlay: freeze the segment clock where it was.
        if same
            && matches!(ps(timeline, &["phase"]).as_str(), "running" | "media")
            && !ps(timeline, &["activeStartedAt"]).trim().is_empty()
        {
            let now_ts = now.timestamp();
            let frozen = timeline["segmentElapsedSeconds"]
                .as_f64()
                .unwrap_or(0.0)
                .max(0.0)
                + parse_iso(&ps(timeline, &["activeStartedAt"]))
                    .map(|started| {
                        now_ts.duration_since(started.timestamp()).as_millis() as f64 / 1000.0
                    })
                    .unwrap_or(0.0)
                    .max(0.0);
            // Round, not floor: repeated overlay show/hide cycles must
            // not hand back up to 1 s each (long-meeting drift).
            timeline["segmentElapsedSeconds"] = json!(frozen.round() as i64);
        }
        timeline["activeStartedAt"] = json!("");
    }
    if phase != "media" {
        timeline["mediaSessionId"] = json!("");
    }
    timeline["phase"] = json!(phase);
    timeline["lastTransitionAt"] = json!(iso(&now));
    if let Some(record) = restore_insertion {
        let timeline = ensure_timeline(state);
        timeline["segmentElapsedSeconds"] = record["segmentElapsedSeconds"].clone();
        timeline["expectedItemId"] = record["expectedItemId"].clone();
        timeline["anchorPartId"] = record["anchorPartId"].clone();
    }
    true
}

pub fn reset(state: &mut Value) {
    // The program schedule survives a reset; inserted songs do not —
    // they belonged to the meeting session that just ended.
    let schedule: Vec<Value> = schedule(state)
        .into_iter()
        .filter(|e| !ps(e, &["id"]).starts_with("inserted-song:"))
        .collect();
    // Reiniciar já deixa a próxima etapa selecionada (temporizador
    // pré-reunião, ou cântico inicial sem a etapa): o reset limpa a
    // seleção e o sync seguinte só re-seleciona quando a agenda
    // muda — sem isto o painel/app ficava sem nada tracejado.
    let default_selected = schedule
        .iter()
        .find(|e| e["defaultSelected"] == true)
        .map(|e| ps(e, &["id"]))
        .unwrap_or_default();
    let timeline = ensure_timeline(state);
    *timeline = default_timeline();
    timeline["schedule"] = Value::Array(schedule);
    timeline["selectedItemId"] = json!(default_selected);
    // Next meeting's countdown is the configured duration again: an
    // explicit card choice belonged to the meeting that just ended.
    state["timer"]["preMeetingExplicit"] = json!(false);
}

/// Operator starts the stopwatch: arm the timeline and show the cover
/// after the configured auto-cover delay (the timer stays on the overlay
/// meanwhile, exactly like the zero path — the first start must not jump
/// straight to the cover while later starts wait). Nothing counts yet —
/// the opening comments start when the cover is removed
/// (`start_opening_comments`). Later card-timer starts are ignored:
/// the timeline has its own clock and its own triggers.
pub fn start_for_timer(state: &mut Value, now: Zoned, new_session_id: &str) -> bool {
    if !enabled(state) {
        return false;
    }
    // Clock mode is just a wall clock on the card; it never arms anything.
    if ps(&state["timer"], &["displayMode"]) == "clock" {
        return false;
    }
    ensure_timeline(state);
    // Manual-only segment (closing comments): the operator pressing the
    // card timer starts it counting — but only through the same gate as
    // the explicit click (study running/completed). A closing segment
    // left `ready`/`paused` without the study never starts from here.
    if ps(&state["operation"]["timeline"], &["activeItemId"]) == "closing-comments"
        && matches!(
            ps(&state["operation"]["timeline"], &["phase"]).as_str(),
            "ready" | "paused"
        )
    {
        if !closing_comments_unlocked(state) {
            return false;
        }
        return set_active_event(
            state,
            "closing-comments",
            Some("running"),
            true,
            now,
            new_session_id,
        );
    }
    // Only the first general start arms: no session yet, no active item,
    // still idle. After `complete` the card start must not silently re-arm
    // a new meeting — that takes an explicit timeline reset first.
    let timeline = &state["operation"]["timeline"];
    if ps(timeline, &["phase"]) != "idle"
        || !ps(timeline, &["sessionId"]).trim().is_empty()
        || !ps(timeline, &["activeItemId"]).trim().is_empty()
    {
        return false;
    }
    sync_schedule(state, &[], "Comentários iniciais");
    // With the countdown step on, starting the card timer counts that
    // segment on the overlay; the cover follows at zero (auto-cover),
    // then the operator starts the opening song media.
    let timer_step =
        event(state, "pre-meeting-timer").is_some() && state["timer"]["displayMode"] != "stopwatch";
    let cover_active = {
        let song = opening_song_id(state);
        if song.is_empty() {
            "opening-comments".to_string()
        } else {
            song
        }
    };
    let expected = next_event(
        state,
        if timer_step {
            "pre-meeting-timer"
        } else {
            &cover_active
        },
    )
    .map(|e| ps(&e, &["id"]))
    .unwrap_or_default();
    let timeline = ensure_timeline(state);
    timeline["sessionId"] = json!(new_session_id);
    timeline["phase"] = json!(if timer_step { "running" } else { "waiting" });
    timeline["activeItemId"] = json!(if timer_step {
        "pre-meeting-timer".to_string()
    } else {
        cover_active
    });
    if timer_step {
        timeline["activeStartedAt"] = json!(iso(&now));
    }
    timeline["expectedItemId"] = json!(expected);
    timeline["anchorPartId"] = json!("");
    timeline["completedSeconds"] = json!(0);
    timeline["actualCompletedSeconds"] = json!(0);
    timeline["actualSecondsByItemId"] = json!({});
    timeline["unknownSegmentCount"] = json!(0);
    timeline["completedItemIds"] = json!([]);
    timeline["elapsedSeconds"] = json!(0);
    timeline["segmentElapsedSeconds"] = json!(0);
    if !timer_step {
        timeline["activeStartedAt"] = json!("");
    }
    timeline["startedAt"] = json!("");
    timeline["lastCompletedItemId"] = json!("");
    timeline["lastCompletedPartId"] = json!("");
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    timeline["mediaSessionId"] = json!("");
    timeline["lastTransitionAt"] = json!(iso(&now));
    // Same delay as the timer-zero auto-cover: with the checkbox on and a
    // delay configured, the cover waits; delay 0 (or checkbox off, where
    // the armed cover is the timeline's own start signal) shows it now.
    let delay = state["settings"]["autoCoverDelaySeconds"]
        .as_i64()
        .unwrap_or(5)
        .clamp(0, 120);
    let auto_cover = state["timer"]["autoCover"].as_bool().unwrap_or(true);
    state["overlay"]["visible"] = json!(true);
    state["overlay"]["activeSpeakerIndices"] = json!([]);
    if timer_step {
        // Countdown on the overlay; cover comes at zero via auto-cover.
        ensure_timeline(state)["pendingCoverAt"] = json!("");
        state["overlay"]["mode"] = json!("timer");
    } else if auto_cover && delay > 0 {
        ensure_timeline(state)["pendingCoverAt"] =
            json!(iso(&(&now + SignedDuration::from_secs(delay))));
        state["overlay"]["mode"] = json!("timer");
    } else {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
        state["overlay"]["mode"] = json!("cover");
        if let Some(overlay) = state["overlay"].as_object_mut() {
            overlay.remove("coverDisplay");
        }
    }
    true
}

/// The one closing-comments gate, mirrored exactly by panel, /remote
/// and the Android app: unlocked only while the Bible study segment
/// (the segment right before closing comments) is `running` — manual
/// advance before its clock ends, booked as it stands — or once that
/// study segment is completed. Nothing else unlocks: a skipped study
/// (final song active/completed, expected past closing, last-completed
/// past the study), the study merely prepared/paused/waiting, or the
/// closing segment itself sitting `ready`/`paused` all stay locked.
/// Closing comments already counting report unlocked (idempotent).
pub fn closing_comments_unlocked(state: &Value) -> bool {
    let timeline = &state["operation"]["timeline"];
    if ps(timeline, &["activeItemId"]) == "closing-comments"
        && ps(timeline, &["phase"]) == "running"
    {
        return true;
    }
    let events = schedule(state);
    let Some(closing_index) = events
        .iter()
        .position(|e| ps(e, &["id"]) == "closing-comments")
    else {
        return false;
    };
    let Some(predecessor) = closing_index.checked_sub(1).map(|i| &events[i]) else {
        return false;
    };
    let predecessor_id = ps(predecessor, &["id"]);
    if predecessor_id.is_empty() {
        return false;
    }
    (ps(timeline, &["activeItemId"]) == predecessor_id && ps(timeline, &["phase"]) == "running")
        || arr(&timeline["completedItemIds"])
            .iter()
            .any(|id| s(id) == predecessor_id)
}

/// Operator explicitly clicked closing comments: activate that segment
/// (booking/completing whatever was counting) so the card timer's time
/// lands on the closing row. Manual-only is preserved — nothing calls
/// this automatically. Refuses when disabled, absent (0 s), the
/// meeting is already complete, or the study gate above is locked.
pub fn start_closing_comments(state: &mut Value, now: Zoned, new_session_id: &str) -> bool {
    if !enabled(state) {
        return false;
    }
    sync_schedule(state, &[], "Comentários iniciais");
    if event(state, "closing-comments").is_none() {
        return false;
    }
    if ps(&state["operation"]["timeline"], &["phase"]) == "complete" {
        return false;
    }
    // Already counting: idempotent, never resets the segment clock.
    if ps(&state["operation"]["timeline"], &["activeItemId"]) == "closing-comments"
        && ps(&state["operation"]["timeline"], &["phase"]) == "running"
    {
        return true;
    }
    // Study running/completed only (see closing_comments_unlocked).
    // Clicking again after they ran restarts them: the study stays
    // completed, so the gate stays open.
    if !closing_comments_unlocked(state) {
        return false;
    }
    set_active_event(
        state,
        "closing-comments",
        Some("running"),
        true,
        now,
        new_session_id,
    )
}

/// Tick: show the armed cover once its delay elapses. If the operator
/// took the overlay elsewhere meanwhile (part, song, hide, manual cover),
/// the pending cover is cancelled instead of stealing the screen.
pub fn apply_pending_cover_if_due(state: &mut Value, now: Zoned) -> bool {
    ensure_timeline(state);
    // Countdown finished and the auto-cover took the screen (or the
    // operator showed the cover): book the timer segment (0 pacing
    // seconds) and arm the opening song behind the cover.
    if ps(&state["operation"]["timeline"], &["activeItemId"]) == "pre-meeting-timer"
        && ps(&state["operation"]["timeline"], &["phase"]) == "running"
        && state["overlay"]["visible"] == true
        && ps(&state["overlay"], &["mode"]) == "cover"
    {
        complete_segment(state, now.clone());
        arm_cover_segment(state);
        return true;
    }
    let at = ps(&state["operation"]["timeline"], &["pendingCoverAt"]);
    if at.trim().is_empty() {
        return false;
    }
    let armed_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let armed = ps(&state["operation"]["timeline"], &["phase"]) == "waiting"
        && (armed_id == "opening-comments" || armed_id == opening_song_id(state));
    let on_timer =
        state["overlay"]["visible"] == true && ps(&state["overlay"], &["mode"]) == "timer";
    if !armed || !on_timer {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
        return true;
    }
    // Unparseable or stale timestamp (PC slept, server restarted with an
    // old armed cover): expire it instead of stealing the screen late.
    // The tick runs every 250 ms, so anything well past due is stale.
    let Some(due) = parse_iso(&at) else {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
        return true;
    };
    if now > &due + SignedDuration::from_secs(30) {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
        return true;
    }
    if now < due {
        return false;
    }
    ensure_timeline(state)["pendingCoverAt"] = json!("");
    state["overlay"]["visible"] = json!(true);
    state["overlay"]["mode"] = json!("cover");
    state["overlay"]["activeSpeakerIndices"] = json!([]);
    if let Some(overlay) = state["overlay"].as_object_mut() {
        overlay.remove("coverDisplay");
    }
    true
}

/// Operator paused/reset the card timer before the cover appeared:
/// the pending cover goes with it.
pub fn cancel_pending_cover(state: &mut Value) {
    if state["operation"]["timeline"].is_object() {
        state["operation"]["timeline"]["pendingCoverAt"] = json!("");
    }
}

/// Cover removed: the 1-minute opening comments start counting now.
pub fn start_opening_comments(state: &mut Value, now: Zoned, new_session_id: &str) -> bool {
    if !enabled(state) {
        return false;
    }
    ensure_timeline(state);
    sync_schedule(state, &[], "Comentários iniciais");
    if event(state, "opening-comments").is_none() {
        return false;
    }
    // Only the armed cover counts: phase `waiting` on the opening comments.
    // Hiding a cover shown later (or again mid-meeting) must not restart
    // the 1 minute or steal the active segment.
    let timeline = &state["operation"]["timeline"];
    if ps(timeline, &["phase"]) != "waiting"
        || ps(timeline, &["activeItemId"]) != "opening-comments"
    {
        return false;
    }
    let started = set_active_event(
        state,
        "opening-comments",
        Some("running"),
        true,
        now,
        new_session_id,
    );
    if started {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
    }
    started
}

/// Operator explicitly double-clicked opening comments: start their
/// timer now (never the cover), from any phase except complete.
/// Already counting is idempotent.
pub fn start_opening_comments_manual(state: &mut Value, now: Zoned, new_session_id: &str) -> bool {
    if !enabled(state) {
        return false;
    }
    ensure_timeline(state);
    sync_schedule(state, &[], "Comentários iniciais");
    if event(state, "opening-comments").is_none() {
        return false;
    }
    let timeline = &state["operation"]["timeline"];
    if ps(timeline, &["phase"]) == "complete" {
        return false;
    }
    if ps(timeline, &["activeItemId"]) == "opening-comments"
        && ps(timeline, &["phase"]) == "running"
    {
        return true;
    }
    let started = set_active_event(
        state,
        "opening-comments",
        Some("running"),
        true,
        now,
        new_session_id,
    );
    if started {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
    }
    started
}

/// Pause-AutomaticTimeline: only from `running`; freezes segment elapsed.
/// Kept for parity; card-timer pause no longer calls it.
#[allow(dead_code)]
pub fn pause(state: &mut Value, now: Zoned) -> bool {
    ensure_timeline(state);
    if ps(&state["operation"]["timeline"], &["phase"]) != "running" {
        return false;
    }
    let elapsed = elapsed_seconds(state, &now);
    let timeline = ensure_timeline(state);
    timeline["segmentElapsedSeconds"] = json!(elapsed);
    timeline["elapsedSeconds"] = json!(elapsed.max(0));
    timeline["startedAt"] = json!("");
    timeline["activeStartedAt"] = json!("");
    timeline["phase"] = json!("paused");
    timeline["lastTransitionAt"] = json!(iso(&now));
    true
}

/// Book a frozen segment's counted time: a song hidden mid-play (phase
/// `ready`, clock frozen in `segmentElapsedSeconds`) or a part put back
/// on the overlay after counting. Without this, switching to the next
/// part/speaker silently discarded that time. A misclick-length song
/// (< 3 s, same rule as `close_song_media`) is not booked.
/// `only_song` is for the speaker path, where a frozen part must stay.
pub fn book_frozen_segment(state: &mut Value, now: Zoned, only_song: bool) -> bool {
    if !enabled(state) {
        return false;
    }
    ensure_timeline(state);
    let phase = ps(&state["operation"]["timeline"], &["phase"]);
    if phase != "ready" && phase != "paused" {
        return false;
    }
    let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let Some(event) = event(state, &active_id) else {
        return false;
    };
    let is_song = ps(&event, &["kind"]) == "song";
    if only_song && !is_song {
        return false;
    }
    let frozen = state["operation"]["timeline"]["segmentElapsedSeconds"]
        .as_f64()
        .unwrap_or(0.0)
        .floor()
        .max(0.0) as i64;
    if frozen < if is_song { 3 } else { 1 } {
        return false;
    }
    let timeline = ensure_timeline(state);
    timeline["segmentElapsedSeconds"] = json!(frozen);
    timeline["activeStartedAt"] = json!("");
    timeline["mediaSessionId"] = json!("");
    timeline["phase"] = json!(if is_song { "media" } else { "running" });
    complete_segment(state, now)
}

/// Complete-AutomaticTimelineSegment: bookkeeping + advance to next/ready/complete.
pub fn complete_segment(state: &mut Value, now: Zoned) -> bool {
    complete_segment_inner(state, now, false)
}

fn complete_segment_inner(state: &mut Value, now: Zoned, song_ended_naturally: bool) -> bool {
    if !enabled(state) {
        return false;
    }
    ensure_timeline(state);
    let phase = ps(&state["operation"]["timeline"], &["phase"]);
    if phase != "running" && phase != "media" {
        return false;
    }
    let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let Some(event) = event(state, &active_id) else {
        return false;
    };
    let elapsed = elapsed_seconds(state, &now);
    // Next in operational order, skipping segments already completed
    // (e.g. comments counted before the opening song).
    let mut completed: Vec<String> = arr(&state["operation"]["timeline"]["completedItemIds"])
        .iter()
        .map(s)
        .collect();
    // Repeating an already-completed segment (e.g. replaying the
    // final song after the meeting ended) must not book planned or
    // actual seconds a second time into pacing/report/history.
    let already_completed = completed.contains(&active_id);
    if !already_completed {
        completed.push(active_id.clone());
    }
    let operational = operational_schedule(state);
    let position = operational
        .iter()
        .position(|e| ps(e, &["id"]) == active_id)
        .unwrap_or(0);
    // Opening song played before the comments (editorial order): comments next.
    let next = if event["isOpening"] == true && !completed.iter().any(|id| id == "opening-comments")
    {
        operational
            .iter()
            .find(|e| ps(e, &["id"]) == "opening-comments")
            .cloned()
    } else if active_id == "opening-comments"
        && operational
            .iter()
            .any(|e| e["isOpening"] == true && !completed.contains(&ps(e, &["id"])))
    {
        // Cover-first flow: comments counted before the song was played.
        operational.iter().find(|e| e["isOpening"] == true).cloned()
    } else {
        // Never wrap back to a skipped earlier segment: completing the
        // last song ends the meeting even if something was skipped.
        operational
            .iter()
            .skip(position + 1)
            .find(|e| ps(e, &["kind"]) != "placeholder" && !completed.contains(&ps(e, &["id"])))
            .cloned()
    };
    let next_part = next_part_event(state, &active_id);
    if let Some(part) = &next_part {
        state["overlay"]["selectedPartId"] = json!(ps(part, &["id"]));
    }
    // A song stopped before the completion point books only the planned
    // portion actually used, so pacing neither gains nor loses the rest.
    // The pre-meeting countdown is not meeting time: it books neither
    // planned nor actual seconds into pacing/report totals.
    let counts = event["countsInPacing"] != false && !already_completed;
    let planned = if !counts {
        0
    } else {
        let duration = event["durationSeconds"].as_i64().unwrap_or(0).max(0);
        if ps(&event, &["kind"]) == "song"
            && (duration <= 0 || (elapsed as f64) < duration as f64 * song_completion_ratio(state))
        {
            elapsed.min(if duration > 0 { duration } else { elapsed })
        } else {
            duration
        }
    };
    let timeline = ensure_timeline(state);
    timeline["elapsedSeconds"] = json!(elapsed);
    timeline["completedSeconds"] =
        json!(timeline["completedSeconds"].as_i64().unwrap_or(0).max(0) + planned);
    timeline["actualCompletedSeconds"] = json!(
        timeline["actualCompletedSeconds"]
            .as_i64()
            .unwrap_or(0)
            .max(0)
            + if counts { elapsed } else { 0 }
    );
    // Per-item actual for the post-meeting report; accumulates exactly like
    // the aggregate above so the parts always sum to the total.
    if !timeline["actualSecondsByItemId"].is_object() {
        timeline["actualSecondsByItemId"] = json!({});
    }
    let item_actual = timeline["actualSecondsByItemId"][&active_id]
        .as_i64()
        .unwrap_or(0)
        .max(0)
        + if already_completed { 0 } else { elapsed };
    timeline["actualSecondsByItemId"][&active_id] = json!(item_actual);
    if event["durationKnown"] != true && !already_completed {
        timeline["unknownSegmentCount"] =
            json!(timeline["unknownSegmentCount"].as_i64().unwrap_or(0).max(0) + 1);
    }
    timeline["lastCompletedItemId"] = json!(active_id);
    timeline["completedItemIds"] = json!(completed);
    if ps(&event, &["kind"]) == "part" {
        timeline["lastCompletedPartId"] = json!(active_id);
    }
    match next {
        Some(next) => {
            let following = {
                let operational = operational_schedule(state);
                let pos = operational
                    .iter()
                    .position(|e| ps(e, &["id"]) == ps(&next, &["id"]))
                    .unwrap_or(0);
                operational
                    .iter()
                    .skip(pos + 1)
                    .find(|e| {
                        ps(e, &["kind"]) != "placeholder" && !completed.contains(&ps(e, &["id"]))
                    })
                    .map(|e| ps(e, &["id"]))
                    .unwrap_or_default()
            };
            let timeline = ensure_timeline(state);
            timeline["activeItemId"] = json!(ps(&next, &["id"]));
            timeline["expectedItemId"] = json!(following);
            timeline["anchorPartId"] = json!(if ps(&next, &["kind"]) == "part" {
                ps(&next, &["id"])
            } else {
                next_part
                    .as_ref()
                    .map(|p| ps(p, &["id"]))
                    .unwrap_or_default()
            });
            // Opening song REALLY ended: opening comments start
            // counting on their own (next part already preselected).
            // A song stopped/skipped early only prepares them.
            if ps(&next, &["id"]) == "opening-comments"
                && event["isOpening"] == true
                && song_ended_naturally
            {
                timeline["phase"] = json!("running");
                timeline["activeStartedAt"] = json!(iso(&now));
            } else {
                timeline["phase"] = json!("ready");
            }
        }
        None => {
            let timeline = ensure_timeline(state);
            timeline["activeItemId"] = json!("");
            timeline["expectedItemId"] = json!("");
            timeline["anchorPartId"] = json!("");
            timeline["phase"] = json!("complete");
        }
    }
    let timeline = ensure_timeline(state);
    timeline["startedAt"] = json!("");
    if !(ps(timeline, &["activeItemId"]) == "opening-comments"
        && ps(timeline, &["phase"]) == "running"
        && song_ended_naturally)
    {
        timeline["activeStartedAt"] = json!("");
    }
    timeline["segmentElapsedSeconds"] = json!(0);
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    timeline["lastTransitionAt"] = json!(iso(&now));
    // Meeting finished: archive the report into the active profile's
    // history (idempotent per session; rehearsal never archives).
    if state["operation"]["rehearsal"] != true {
        let today = now.date().to_string();
        crate::history::archive_if_complete(state, &today);
    }
    true
}

/// Schedule-AutomaticPreparationAfterHide.
pub fn schedule_preparation_after_hide(state: &mut Value, now: Zoned) -> bool {
    if !enabled(state) || state["settings"]["timelineAutoPrepare"] == false {
        return false;
    }
    if ps(&state["overlay"], &["mode"]) != "part" {
        return false;
    }
    ensure_timeline(state);
    let current = ps(&state["overlay"], &["selectedPartId"]);
    let Some(next) = next_part_event(state, &current) else {
        return false;
    };
    let delay = state["settings"]["timelinePrepareAfterHideSeconds"]
        .as_i64()
        .unwrap_or(0)
        .clamp(0, 3600);
    let timeline = ensure_timeline(state);
    timeline["pendingPartId"] = json!(ps(&next, &["id"]));
    timeline["pendingPrepareAt"] = json!(iso(&(&now + SignedDuration::from_secs(delay))));
    timeline["phase"] = json!("waiting");
    timeline["lastTransitionAt"] = json!(iso(&now));
    true
}

/// Apply-AutomaticPreparationIfDue (polled from the timer tick).
pub fn apply_preparation_if_due(state: &mut Value, now: Zoned, new_session_id: &str) -> bool {
    ensure_timeline(state);
    let pending = ps(&state["operation"]["timeline"], &["pendingPartId"]);
    let at = ps(&state["operation"]["timeline"], &["pendingPrepareAt"]);
    if pending.trim().is_empty() || at.trim().is_empty() {
        return false;
    }
    let Some(due) = parse_iso(&at) else {
        let timeline = ensure_timeline(state);
        timeline["pendingPartId"] = json!("");
        timeline["pendingPrepareAt"] = json!("");
        return true;
    };
    if now < due {
        return false;
    }
    let exists = arr(&state["meeting"]["program"])
        .iter()
        .any(|p| ps(p, &["id"]) == pending);
    let timeline = ensure_timeline(state);
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    if !exists {
        return true;
    }
    state["overlay"]["selectedPartId"] = json!(pending);
    if event(state, &pending).is_some() {
        set_active_event(
            state,
            &pending,
            Some("ready"),
            true,
            now.clone(),
            new_session_id,
        );
    } else {
        ensure_timeline(state)["activeItemId"] = json!(pending);
    }
    let timeline = ensure_timeline(state);
    timeline["activeStartedAt"] = json!("");
    timeline["segmentElapsedSeconds"] = json!(0);
    timeline["phase"] = json!("ready");
    timeline["lastTransitionAt"] = json!(iso(&now));
    true
}

fn is_song_role(media: &Value) -> bool {
    let role = ps(media, &["role"]).to_lowercase();
    role.contains("song") || role.contains("cantico") || role.contains("cântico")
}
/// A song however it arrived: official role, song id/sourceId, or a
/// "Cântico {n}…" title / number on manually inserted media.
fn is_song_media(media: &Value) -> bool {
    is_song_role(media)
        || parse_song_ref(&ps(media, &["sourceId", "id"])).is_some()
        || !song_number(media).is_empty()
}
fn find_song_event(state: &Value, source_id: &str, number: &str, occurrence: i64) -> Option<Value> {
    schedule(state).into_iter().find(|e| {
        ps(e, &["kind"]) == "song"
            && ((!source_id.is_empty()
                && (ps(e, &["sourceId"]) == source_id || ps(e, &["id"]) == source_id))
                || (!number.is_empty()
                    && ps(e, &["number"]) == number
                    && e["occurrence"].as_i64() == Some(occurrence)))
    })
}

/// A song inserted manually (custom media / not in the program) gets its
/// own segment right after the active one, so it counts from the play
/// press like any program song. Replaying it reuses the segment.
fn insert_song_segment(
    state: &mut Value,
    media: &Value,
    number: &str,
    occurrence: i64,
) -> Option<Value> {
    let source_id = ps(media, &["sourceId", "id"]);
    let key = if !source_id.is_empty() {
        source_id.clone()
    } else if !number.is_empty() {
        format!("{occurrence}:{number}")
    } else {
        return None;
    };
    let id = format!("inserted-song:{key}");
    if let Some(existing) = event(state, &id) {
        return Some(existing);
    }
    let duration = song_duration(media, &[]);
    let raw_title = ps(media, &["title", "Title", "label", "Label"]);
    let title = song_display_title(
        song_label_for(state, &raw_title),
        number.parse::<i64>().unwrap_or(0),
        &raw_title,
    );
    let mut events = schedule(state);
    let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let position = events
        .iter()
        .position(|e| ps(e, &["id"]) == active_id)
        .map(|index| index + 1)
        .unwrap_or_else(|| {
            events
                .iter()
                .position(|e| ps(e, &["id"]) == "opening-comments")
                .map(|index| index + 1)
                .unwrap_or(events.len())
        });
    let order_of = |e: &Value| e["order"].as_f64().unwrap_or(0.0);
    let order = match (
        position.checked_sub(1).and_then(|i| events.get(i)),
        events.get(position),
    ) {
        (Some(prev), Some(next)) => (order_of(prev) + order_of(next)) / 2.0,
        (Some(prev), None) => order_of(prev) + 1.0,
        (None, Some(next)) => order_of(next) - 1.0,
        (None, None) => 0.0,
    };
    let segment = json!({
        "id": id, "kind": "song", "title": title, "sectionKey": "song",
        "partId": "songs", "sourceId": source_id,
        "number": number.parse::<i64>().unwrap_or(0), "occurrence": occurrence,
        "order": order, "durationSeconds": duration,
        "durationKnown": duration > 0, "optional": false,
        "isOpening": false, "sourceOrder": order,
        "meetingKey": meeting_key(state),
    });
    events.insert(position, segment.clone());
    ensure_timeline(state)["schedule"] = Value::Array(events);
    Some(segment)
}

/// Set-AutomaticTimelineMedia: a song video was selected for the overlay.
/// Clock starts only when the overlay reports `playing` (see sync_song).
pub fn set_automatic_media(
    state: &mut Value,
    media: &Value,
    now: Zoned,
    new_session_id: &str,
) -> bool {
    if !enabled(state) || !is_song_media(media) {
        return false;
    }
    ensure_timeline(state);
    // The schedule must reflect the current meeting (e.g. a weekend
    // opening song informed after the last sync) before matching.
    if state["meeting"].is_object() {
        let label = schedule(state)
            .iter()
            .find(|e| ps(e, &["id"]) == "opening-comments")
            .map(|e| ps(e, &["title"]))
            .filter(|t| !t.is_empty())
            .unwrap_or_else(|| "Comentários iniciais".to_string());
        sync_schedule(state, &[], &label);
    }
    let number = song_number(media);
    let source_id = ps(media, &["sourceId", "id"]);
    let occurrence = media["occurrence"]
        .as_i64()
        .or_else(|| parse_song_ref(&source_id).map(|(o, _)| o))
        .unwrap_or(0);
    let event = find_song_event(state, &source_id, &number, occurrence)
        .or_else(|| {
            // Unique number match (occurrence unknown on inserted media).
            let mut matches = schedule(state).into_iter().filter(|e| {
                ps(e, &["kind"]) == "song" && !number.is_empty() && ps(e, &["number"]) == number
            });
            match (matches.next(), matches.next()) {
                (Some(only), None) => Some(only),
                _ => None,
            }
        })
        .or_else(|| {
            // Opening fallback only for the opening slot itself — never
            // map a different song onto the opening segment.
            schedule(state).into_iter().find(|e| {
                ps(e, &["kind"]) == "song"
                    && e["isOpening"] == true
                    && occurrence == 0
                    && (number.is_empty() || ps(e, &["number"]) == number)
            })
        })
        .or_else(|| insert_song_segment(state, media, &number, occurrence));
    let Some(event) = event else { return false };
    let changed = ps(&state["operation"]["timeline"], &["activeItemId"]) != ps(&event, &["id"])
        || ps(&state["operation"]["timeline"], &["phase"]) != "media";
    set_active_event(
        state,
        &ps(&event, &["id"]),
        Some("media"),
        true,
        now,
        new_session_id,
    );
    let session = ps(&state["overlay"]["video"], &["sessionId"]);
    let timeline = ensure_timeline(state);
    timeline["mediaSessionId"] = json!(session);
    // Song counts from the play press; sync_song_with_video re-anchors to
    // the real video position once telemetry reports `playing`.
    changed
}

/// Apply-AutomaticSongPreparation: near song end, preselect the next part.
/// Pool note: PowerShell filters mediaItems to the active week first; the
/// caller should pass state already scoped, or accept the wider pool here.
pub fn apply_song_preparation(state: &mut Value, now: Zoned) -> bool {
    if !enabled(state) || state["settings"]["timelineAutoPrepare"] == false {
        return false;
    }
    let video = state["overlay"]["video"].clone();
    if ps(&video, &["mediaType"]) != "video" || video["duration"].as_f64().unwrap_or(0.0) <= 0.0 {
        return false;
    }
    // Non-song media on the overlay never prepares/moves the timeline:
    // only the timeline's own song session may trigger preparation.
    if ps(&video, &["sessionId"]) != ps(&state["operation"]["timeline"], &["mediaSessionId"]) {
        return false;
    }
    let lead = state["settings"]["timelinePrepareLeadSeconds"]
        .as_i64()
        .unwrap_or(0)
        .max(0) as f64;
    if effective_video_position(&video, &now) < video["duration"].as_f64().unwrap_or(0.0) - lead {
        return false;
    }
    ensure_timeline(state);
    // The active timeline segment is the authority (covers inserted
    // songs); fall back to matching the media pool for older states.
    let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let event = event(state, &active_id)
        .filter(|e| ps(e, &["kind"]) == "song")
        .or_else(|| {
            let pool: Vec<Value> = arr(&state["mediaItems"])
                .into_iter()
                .chain(arr(&state["meeting"]["mediaLibrary"]))
                .collect();
            let media = pool.iter().find(|m| {
                ps(m, &["sourceId"]) == ps(&video, &["sourceId"])
                    || ps(m, &["id"]) == ps(&video, &["sourceId"])
            })?;
            if !is_song_media(media) {
                return None;
            }
            let number = song_number(media);
            let occurrence = media["occurrence"].as_i64().unwrap_or(0);
            find_song_event(state, &ps(&video, &["sourceId"]), &number, occurrence)
        });
    let Some(event) = event else { return false };
    let Some(next) = next_part_event(state, &ps(&event, &["id"])) else {
        return false;
    };
    if ps(&state["overlay"], &["selectedPartId"]) == ps(&next, &["id"]) {
        return false;
    }
    // Preselect only: the song segment keeps counting until it actually
    // ends. Moving the timeline here discarded the song's time whenever
    // the lead fired before the completion point.
    let _ = now;
    state["overlay"]["selectedPartId"] = json!(ps(&next, &["id"]));
    true
}

/// Start-PartTimerAfterHide: hiding the part scene starts its countdown.
pub fn start_part_timer_after_hide(state: &mut Value, now: Zoned, new_session_id: &str) -> bool {
    if !enabled(state) || state["settings"]["timelineAutoStartOnHide"] == false {
        return false;
    }
    if ps(&state["overlay"], &["mode"]) != "part" {
        return false;
    }
    let part_id = ps(&state["overlay"], &["selectedPartId"]);
    if part_id.trim().is_empty() {
        return false;
    }
    ensure_timeline(state);
    let Some(event) = event(state, &part_id) else {
        return false;
    };
    // manualOnly segments (closing comments) never auto-start.
    if ps(&event, &["kind"]) != "part"
        || event["manualOnly"] == true
        || event["durationKnown"] != true
        || event["durationSeconds"].as_i64().unwrap_or(0) < 1
    {
        return false;
    }
    if ps(&state["operation"]["timeline"], &["phase"]) == "running"
        && ps(&state["operation"]["timeline"], &["activeItemId"]) == part_id
    {
        return false; // already counting this part; re-hide must not restart it
    }
    // The part counts on the timeline's own clock from the moment it leaves
    // the overlay. The card timer (state.timer) is never touched here.
    if ps(&state["operation"]["timeline"], &["phase"]) == "complete" {
        ensure_timeline(state)["sessionId"] = json!("");
    }
    set_active_event(state, &part_id, Some("running"), true, now, new_session_id)
}

/// The live insertion record, if a part is showing over a paused
/// counting segment.
pub fn insertion(state: &Value) -> Option<Value> {
    let record = &state["operation"]["timeline"]["insertion"];
    if record.is_object() && !ps(record, &["returnItemId"]).is_empty() {
        Some(record.clone())
    } else {
        None
    }
}

/// Showing a part that is neither the counting segment nor the
/// expected next step is an INSERTION (operator pulled another part
/// from the Parts card mid-segment): freeze the counting segment
/// (its clock pauses, nothing is completed/booked) and remember
/// where to return. Showing the expected next part is an advance
/// instead — `set_active_event` completes the current segment with
/// its real elapsed, so the next part can air without waiting for
/// the planned time to end. Returns true when an insertion began
/// (or was retargeted to another inserted part, keeping the
/// original return segment).
pub fn begin_part_insertion(state: &mut Value, inserted_id: &str, now: Zoned) -> bool {
    if !enabled(state) || inserted_id.trim().is_empty() {
        return false;
    }
    ensure_timeline(state);
    if let Some(mut record) = insertion(state) {
        // Already inserted: swapping the inserted part (Atualizar /
        // another pick) keeps the same paused return segment.
        if ps(&record, &["returnItemId"]) == inserted_id {
            return false; // return part itself: caller ends it via set_active_event
        }
        record["insertedItemId"] = json!(inserted_id);
        let expected = next_event(state, inserted_id)
            .map(|e| ps(&e, &["id"]))
            .unwrap_or_default();
        let timeline = ensure_timeline(state);
        timeline["insertion"] = record;
        timeline["activeItemId"] = json!(inserted_id);
        timeline["expectedItemId"] = json!(expected);
        timeline["phase"] = json!("ready");
        timeline["activeStartedAt"] = json!("");
        timeline["segmentElapsedSeconds"] = json!(0);
        timeline["pendingPartId"] = json!("");
        timeline["pendingPrepareAt"] = json!("");
        timeline["lastTransitionAt"] = json!(iso(&now));
        return true;
    }
    let timeline = &state["operation"]["timeline"];
    if ps(timeline, &["phase"]) != "running" {
        return false;
    }
    let active_id = ps(timeline, &["activeItemId"]);
    let expected_id = ps(timeline, &["expectedItemId"]);
    if active_id.is_empty() || active_id == inserted_id || expected_id == inserted_id {
        return false;
    }
    // Only a counting part/comments segment pauses; a song counts
    // from its video and keeps the existing media coupling.
    let Some(active) = event(state, &active_id) else {
        return false;
    };
    if !matches!(
        ps(&active, &["kind"]).as_str(),
        "part" | "opening" | "closing"
    ) {
        return false;
    }
    if event(state, inserted_id).is_none() {
        return false;
    }
    let frozen = elapsed_seconds(state, &now);
    let anchor = ps(&state["operation"]["timeline"], &["anchorPartId"]);
    let inserted_expected = next_event(state, inserted_id)
        .map(|e| ps(&e, &["id"]))
        .unwrap_or_default();
    let timeline = ensure_timeline(state);
    timeline["insertion"] = json!({
        "returnItemId": active_id,
        "insertedItemId": inserted_id,
        "expectedItemId": expected_id,
        "anchorPartId": anchor,
        "segmentElapsedSeconds": frozen,
        "cardTimerPaused": false,
    });
    timeline["activeItemId"] = json!(inserted_id);
    timeline["expectedItemId"] = json!(inserted_expected);
    timeline["phase"] = json!("ready");
    timeline["activeStartedAt"] = json!("");
    timeline["segmentElapsedSeconds"] = json!(0);
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    timeline["lastTransitionAt"] = json!(iso(&now));
    true
}

/// Resume the card stopwatch an insertion paused (only if it is
/// still paused — an operator pause in between wins).
pub fn resume_insertion_card_timer(state: &mut Value, record: &Value, now: &Zoned) {
    if record["cardTimerPaused"] == true && state["timer"]["status"] == "paused" {
        let mode = state["timer"]["displayMode"]
            .as_str()
            .unwrap_or("timer")
            .to_string();
        if mode != "clock" {
            crate::ops::timer_start(&mut state["timer"], &mode, now);
        }
    }
}

/// Hiding the inserted part returns to the paused segment: same
/// part selected again, its clock resumes from the frozen elapsed
/// (the insertion time never counted for it, and the inserted part
/// books nothing). Returns the insertion record when it applied.
pub fn finish_part_insertion(state: &mut Value, now: Zoned) -> Option<Value> {
    // Any hide while an insertion is live returns to the paused
    // segment — including after cover/timer/QR/lower/media was shown
    // over the inserted part. Guarding on mode/activePartId left the
    // insertion as a zombie in exactly those escapes (the return
    // segment and its card timer stayed frozen forever). Moving the
    // timeline on instead resolves the insertion in set_active_event.
    let record = insertion(state)?;
    let return_id = ps(&record, &["returnItemId"]);
    let timeline = ensure_timeline(state);
    timeline["insertion"] = Value::Null;
    timeline["activeItemId"] = json!(return_id);
    timeline["expectedItemId"] = record["expectedItemId"].clone();
    timeline["anchorPartId"] = record["anchorPartId"].clone();
    timeline["segmentElapsedSeconds"] = record["segmentElapsedSeconds"].clone();
    timeline["phase"] = json!("running");
    timeline["activeStartedAt"] = json!(iso(&now));
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    timeline["lastTransitionAt"] = json!(iso(&now));
    // Back to the same part: it is the selected one again (never
    // auto-advance past it on this hide).
    if event(state, &return_id).is_some_and(|e| ps(&e, &["kind"]) == "part") {
        state["overlay"]["selectedPartId"] = json!(return_id);
        state["overlay"]["activePartId"] = json!(return_id);
    }
    Some(record)
}

/// After hiding a part scene, the next timeline step is already
/// selected (backend, so panel/remote/Android agree): a following
/// part becomes `selectedPartId` at once — showing it next never
/// waits for the hidden part's planned time. A following song or
/// comments step is NOT jumped over; selection stays put and the
/// clients pre-select that step dashed.
pub fn select_next_after_hide(state: &mut Value, hidden_part_id: &str) -> bool {
    if hidden_part_id.trim().is_empty() || insertion(state).is_some() {
        return false;
    }
    ensure_timeline(state);
    let Some(next) = next_event(state, hidden_part_id) else {
        return false;
    };
    if ps(&next, &["kind"]) != "part" {
        return false;
    }
    state["overlay"]["selectedPartId"] = json!(ps(&next, &["id"]));
    state["overlay"]["studyMaterialIndex"] = json!(0);
    true
}

// ---- Song media coupling (TimelineMedia.ps1) ----

pub fn song_completion_ratio(state: &Value) -> f64 {
    let percent = state["settings"]["timelineSongCompletePercent"]
        .as_f64()
        .unwrap_or(90.0);
    (percent / 100.0).clamp(0.5, 1.0)
}
fn song_presented(state: &Value) -> bool {
    let video = &state["overlay"]["video"];
    state["overlay"]["visible"] == true
        && !ps(video, &["url"]).is_empty()
        && ps(video, &["mediaType"]) == "video"
        && ps(video, &["sessionId"]) == ps(&state["operation"]["timeline"], &["mediaSessionId"])
}
pub fn stop_song_media(state: &mut Value, now: Zoned) -> bool {
    let timeline = ensure_timeline(state);
    timeline["mediaSessionId"] = json!("");
    timeline["activeStartedAt"] = json!("");
    timeline["segmentElapsedSeconds"] = json!(0);
    if ps(timeline, &["phase"]) == "media" {
        timeline["phase"] = json!("ready");
    }
    timeline["lastTransitionAt"] = json!(iso(&now));
    true
}
fn complete_song_media(
    state: &mut Value,
    played_seconds: f64,
    now: Zoned,
    ended_naturally: bool,
) -> bool {
    let timeline = ensure_timeline(state);
    timeline["segmentElapsedSeconds"] = json!(played_seconds.floor().max(0.0) as i64);
    timeline["activeStartedAt"] = json!("");
    timeline["mediaSessionId"] = json!("");
    if complete_segment_inner(state, now.clone(), ended_naturally) {
        return true;
    }
    stop_song_media(state, now)
}
/// Close-SongTimelineMedia: call right before overlay video state is cleared.
pub fn close_song_media(state: &mut Value, video: &Value, ended: bool, now: Zoned) -> bool {
    ensure_timeline(state);
    let session = ps(&state["operation"]["timeline"], &["mediaSessionId"]);
    if session.trim().is_empty() || ps(video, &["sessionId"]) != session {
        return false;
    }
    let duration = video["duration"].as_f64().unwrap_or(0.0).max(0.0);
    let current = effective_video_position(video, &now);
    let active = event(
        state,
        &ps(&state["operation"]["timeline"], &["activeItemId"]),
    );
    let opening = active.as_ref().is_some_and(|e| e["isOpening"] == true);
    // The opening song only completes at its real end, so the opening
    // comments never start counting before the song truly finishes
    // (the configurable completion percent applies to other songs).
    let natural = ended || (duration > 0.0 && current >= duration - 0.5);
    if natural || (!opening && duration > 0.0 && current >= duration * song_completion_ratio(state))
    {
        let played = if ended && duration > 0.0 {
            duration
        } else {
            current
        };
        return complete_song_media(state, played, now, natural);
    }
    // Stopped early: the time sung still counts (partial planned portion
    // in complete_segment). Only a misclick-length play is discarded.
    if current >= 3.0 {
        return complete_song_media(state, current, now, false);
    }
    stop_song_media(state, now)
}
/// Sync-SongTimelineWithVideo: polled from the timer tick.
pub fn sync_song_with_video(state: &mut Value, now: Zoned) -> bool {
    ensure_timeline(state);
    if ps(&state["operation"]["timeline"], &["phase"]) != "media"
        || ps(&state["operation"]["timeline"], &["mediaSessionId"])
            .trim()
            .is_empty()
    {
        return false;
    }
    if !song_presented(state) {
        let video = &state["overlay"]["video"];
        let intact = !ps(video, &["url"]).is_empty()
            && ps(video, &["sessionId"])
                == ps(&state["operation"]["timeline"], &["mediaSessionId"]);
        if intact {
            // Merely hidden, video still loaded: freeze the segment where
            // it was so resuming the same song continues its count.
            let frozen = elapsed_seconds(state, &now);
            let timeline = ensure_timeline(state);
            timeline["segmentElapsedSeconds"] = json!(frozen);
            timeline["activeStartedAt"] = json!("");
            timeline["phase"] = json!("ready");
            timeline["lastTransitionAt"] = json!(iso(&now));
            return true;
        }
        // Another (non-song) media took the overlay: freeze the song
        // segment where it was; it must not complete or advance the
        // timeline (opening comments included).
        if !ps(video, &["url"]).is_empty() {
            let frozen = elapsed_seconds(state, &now);
            let timeline = ensure_timeline(state);
            timeline["segmentElapsedSeconds"] = json!(frozen);
            timeline["activeStartedAt"] = json!("");
            timeline["mediaSessionId"] = json!("");
            timeline["phase"] = json!("ready");
            timeline["lastTransitionAt"] = json!(iso(&now));
            return true;
        }
        // Video wiped (cover/hide/speaker/part switch): book the counted
        // song time instead of discarding it.
        let elapsed = elapsed_seconds(state, &now);
        if elapsed >= 3 {
            return complete_song_media(state, elapsed as f64, now, false);
        }
        return stop_song_media(state, now);
    }
    let video = state["overlay"]["video"].clone();
    let duration = video["duration"].as_f64().unwrap_or(0.0).max(0.0);
    let current = effective_video_position(&video, &now);
    let active = event(
        state,
        &ps(&state["operation"]["timeline"], &["activeItemId"]),
    );
    let opening = active.as_ref().is_some_and(|e| e["isOpening"] == true);
    let natural = duration > 0.0 && current >= duration - 0.5;
    if natural || (!opening && duration > 0.0 && current >= duration * song_completion_ratio(state))
    {
        return complete_song_media(state, current, now, natural);
    }
    let playing = video["playing"] == true
        && !matches!(
            ps(&video, &["status"]).as_str(),
            "paused" | "error" | "idle"
        );
    if playing && ps(&video, &["status"]) == "playing" {
        let drift = (elapsed_seconds(state, &now) as f64 - current).abs();
        if ps(&state["operation"]["timeline"], &["activeStartedAt"])
            .trim()
            .is_empty()
            || drift > 2.0
        {
            let timeline = ensure_timeline(state);
            timeline["segmentElapsedSeconds"] = json!(0);
            timeline["activeStartedAt"] = json!(iso(
                &(&now - SignedDuration::from_millis((current * 1000.0) as i64))
            ));
            return true;
        }
        return false;
    }
    if playing {
        // Play pressed, telemetry not reporting position yet: count from
        // the play moment on the wall clock instead of freezing at 0.
        if ps(&state["operation"]["timeline"], &["activeStartedAt"])
            .trim()
            .is_empty()
        {
            let timeline = ensure_timeline(state);
            timeline["activeStartedAt"] = json!(iso(&now));
            return true;
        }
        return false;
    }
    // paused/autoplay-blocked: freeze at the video position
    let frozen = current.floor() as i64;
    if !ps(&state["operation"]["timeline"], &["activeStartedAt"])
        .trim()
        .is_empty()
        || state["operation"]["timeline"]["segmentElapsedSeconds"].as_i64() != Some(frozen)
    {
        let timeline = ensure_timeline(state);
        timeline["segmentElapsedSeconds"] = json!(frozen);
        timeline["activeStartedAt"] = json!("");
        return true;
    }
    false
}

#[cfg(test)]
mod tests {
    use super::*;

    fn now() -> Zoned {
        crate::clock::parse_iso("2026-12-14T19:00:00-03:00").unwrap()
    }
    fn state() -> Value {
        json!({
            "settings": {"timelineEnabled": true, "timelineAutomatic": true,
                "timelineOpeningSeconds": 300, "timelineAutoPrepare": true,
                "timelineAutoStartOnHide": true, "timelinePrepareLeadSeconds": 15,
                "timelineSongCompletePercent": 90, "timelinePrepareAfterHideSeconds": 300},
            "timer": {"status": "idle", "startedAt": ""},
            "overlay": {"visible": false, "mode": "cover", "selectedPartId": "",
                "video": {"url": "", "mediaType": "video", "sessionId": "",
                    "duration": 0, "currentTime": 0, "playing": false, "status": "idle"}},
            "meeting": {"type": "midweek", "openingCommentsSeconds": 60,
                "openingSong": {"number": 49, "duration": 200, "sourceId": "song-open"},
                "songs": [{"number": 153, "occurrence": 1, "duration": 180},
                          {"number": 133, "occurrence": 2, "duration": 190}],
                "program": [
                    {"id": "p1", "title": "1. Tesouros", "sectionKey": "treasures", "duration": 600},
                    {"id": "p2", "title": "2. Joias", "sectionKey": "treasures", "duration": "10 min"},
                    {"id": "p3", "title": "Estudo", "sectionKey": "life", "duration": 1800}]},
            "mediaItems": []
        })
    }

    #[test]
    fn effective_position_extrapolates_heartbeat_sample() {
        // NET-01: 5 s heartbeat — position judges from telemetryAt.
        let now = now();
        let reported = now.timestamp().as_millisecond() - 4000;
        let video = json!({"currentTime": 100, "duration": 200,
            "playing": true, "status": "playing", "telemetryAt": reported});
        assert!((effective_video_position(&video, &now) - 104.0).abs() < 0.01);
        // Paused: silence is exact, no extrapolation.
        let mut paused = video.clone();
        paused["status"] = json!("paused");
        assert_eq!(effective_video_position(&paused, &now), 100.0);
        // Dead owner: extrapolation caps at 6 s, never past duration.
        let mut stale = video.clone();
        stale["telemetryAt"] = json!(now.timestamp().as_millisecond() - 60_000);
        assert_eq!(effective_video_position(&stale, &now), 106.0);
        stale["currentTime"] = json!(198);
        assert_eq!(effective_video_position(&stale, &now), 200.0);
        // No telemetry timestamp: raw position.
        let mut legacy = video.clone();
        legacy["telemetryAt"] = json!(0);
        assert_eq!(effective_video_position(&legacy, &now), 100.0);
    }

    #[test]
    fn durations() {
        assert_eq!(duration_seconds(&json!(90)), 90);
        assert_eq!(duration_seconds(&json!("5:30")), 330);
        assert_eq!(duration_seconds(&json!("1:02:03")), 3723);
        assert_eq!(duration_seconds(&json!("10 min")), 600);
        assert_eq!(duration_seconds(&json!("1,5 h")), 5400);
        assert_eq!(duration_seconds(&json!("")), 0);
        assert_eq!(duration_seconds(&Value::Null), 0);
    }

    #[test]
    fn schedule_order_midweek() {
        let schedule = build_schedule(&state(), &[], "Comentários iniciais");
        let ids: Vec<String> = schedule.iter().map(|e| ps(e, &["id"])).collect();
        assert_eq!(
            ids,
            [
                "pre-meeting-timer-disabled",
                "official-song:0:49",
                "opening-comments",
                "p1",
                "p2",
                "p3",
                "closing-comments",
                "official-song:1:153",
                "official-song:2:133"
            ]
        );
        assert_eq!(schedule[2]["durationSeconds"], 60); // official 1 min wins
        assert_eq!(schedule[6]["durationSeconds"], 180); // closing comments 3 min
        assert_eq!(schedule[1]["defaultSelected"], true); // opening song pre-selected
        assert_eq!(schedule[1]["preMeetingTimerSeconds"], 300); // temporizador padrão 5 min
        assert_eq!(schedule[4]["durationSeconds"], 600);
    }

    #[test]
    fn closing_comments_configurable_and_song_preselected() {
        let mut st = state();
        st["settings"]["closingCommentsSeconds"] = json!(240);
        st["settings"]["openingCommentsSeconds"] = json!(90);
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        let closing = schedule
            .iter()
            .find(|e| e["id"] == "closing-comments")
            .unwrap();
        assert_eq!(closing["durationSeconds"], 240);
        assert_eq!(closing["title"], "Comentários finais");
        let opening = schedule
            .iter()
            .find(|e| e["id"] == "opening-comments")
            .unwrap();
        assert_eq!(opening["durationSeconds"], 90); // settings override official
        st["settings"]["closingCommentsSeconds"] = json!(0);
        let schedule = build_schedule(&st, &[], "x");
        assert!(schedule.iter().all(|e| e["id"] != "closing-comments"));
        // Disabled closing comments are signalled as a placeholder.
        assert!(schedule
            .iter()
            .any(|e| e["id"] == "closing-comments-disabled"
                && e["kind"] == "placeholder"
                && e["countsInPacing"] == false));
        // Idle sync pre-selects the opening song.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert_eq!(
            st["operation"]["timeline"]["selectedItemId"],
            "official-song:0:49"
        );
    }

    #[test]
    fn timer_step_before_song_and_closing_manual_only() {
        let mut st = state();
        st["settings"]["timelineTimerStepEnabled"] = json!(true);
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        let ids: Vec<String> = schedule.iter().map(|e| ps(e, &["id"])).collect();
        assert_eq!(ids[0], "pre-meeting-timer");
        assert_eq!(ids[1], "official-song:0:49");
        assert_eq!(schedule[0]["optional"], true);
        assert_eq!(schedule[0]["countsInPacing"], false);
        assert_eq!(schedule[0]["defaultSelected"], true);
        let closing = schedule
            .iter()
            .find(|e| e["id"] == "closing-comments")
            .unwrap();
        assert_eq!(closing["optional"], true);
        assert_eq!(closing["manualOnly"], true);
        // Stale card (old closing-comments borrow, no explicit flag)
        // never rewrites the configured 5 min plan.
        st["timer"]["durationSeconds"] = json!(180);
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        assert_eq!(schedule[0]["durationSeconds"], 300);
        // Explicit card choice before the meeting wins, and is
        // preserved once the meeting is under way.
        st["timer"]["durationSeconds"] = json!(420);
        st["timer"]["preMeetingExplicit"] = json!(true);
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        assert_eq!(schedule[0]["durationSeconds"], 420);
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["operation"]["timeline"]["phase"] = json!("running");
        st["operation"]["timeline"]["activeItemId"] = json!("p1");
        st["timer"]["durationSeconds"] = json!(180); // closing comments card
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        assert_eq!(schedule[0]["durationSeconds"], 420);
        st["operation"]["timeline"]["phase"] = json!("idle");
        st["operation"]["timeline"]["activeItemId"] = json!("");
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert_eq!(
            st["operation"]["timeline"]["selectedItemId"],
            "pre-meeting-timer"
        );
        assert_eq!(
            next_event(&st, "pre-meeting-timer").unwrap()["id"],
            "official-song:0:49"
        );
        // Starting the card timer counts the countdown segment on the
        // overlay (no cover jump); the auto-cover then arms the song.
        st["timer"]["displayMode"] = json!("timer");
        assert!(start_for_timer(&mut st, now(), "sess-timer"));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "pre-meeting-timer"
        );
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        assert_eq!(st["overlay"]["mode"], "timer");
        st["overlay"]["mode"] = json!("cover");
        assert!(apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(300)
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "official-song:0:49");
        assert_eq!(tl["expectedItemId"], "opening-comments");
        assert_eq!(tl["phase"], "waiting");
        assert_eq!(tl["completedSeconds"], 0); // countdown is not meeting time
        assert_eq!(tl["actualCompletedSeconds"], 0);
        // Hiding the cover does not start comments; double-click does.
        assert!(!start_opening_comments(&mut st, now(), "sess2"));
        assert!(start_opening_comments_manual(&mut st, now(), "sess2"));
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        // Restarting the timeline re-selects the countdown step
        // (week load selects it via sync_schedule; reset must too).
        reset(&mut st);
        assert_eq!(st["operation"]["timeline"]["phase"], "idle");
        assert_eq!(
            st["operation"]["timeline"]["selectedItemId"],
            "pre-meeting-timer"
        );
    }

    #[test]
    fn closing_comments_only_after_study_and_restartable() {
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        // Before the study (p3) the click is refused; from the study
        // itself the operator may advance manually before it ends.
        assert!(!start_closing_comments(&mut st, now(), "sess0"));
        assert!(set_active_event(
            &mut st,
            "p3",
            Some("running"),
            true,
            now(),
            "sess1"
        ));
        assert!(start_closing_comments(
            &mut st,
            now() + SignedDuration::from_secs(600),
            "sess2"
        ));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "closing-comments"
        );
        // Restart the scenario for the natural study-end path.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(set_active_event(
            &mut st,
            "p3",
            Some("running"),
            true,
            now(),
            "sess1"
        ));
        // Study completes -> closing expected and clickable.
        assert!(complete_segment(
            &mut st,
            now() + SignedDuration::from_secs(1800)
        ));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "closing-comments"
        );
        assert_eq!(st["operation"]["timeline"]["phase"], "ready");
        assert!(start_closing_comments(
            &mut st,
            now() + SignedDuration::from_secs(1800),
            "sess2"
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "closing-comments");
        assert_eq!(tl["phase"], "running");
        assert_eq!(tl["expectedItemId"], "official-song:1:153");
        // Already counting: idempotent. After they finish, clicking
        // again restarts them (study stays completed).
        assert!(start_closing_comments(
            &mut st,
            now() + SignedDuration::from_secs(1900),
            "sess3"
        ));
        assert!(complete_segment(
            &mut st,
            now() + SignedDuration::from_secs(1980)
        ));
        assert!(start_closing_comments(
            &mut st,
            now() + SignedDuration::from_secs(1980),
            "sess4"
        ));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "closing-comments"
        );
        st["operation"]["timeline"]["phase"] = json!("complete");
        assert!(!start_closing_comments(&mut st, now(), "sess5"));
        // Study skipped, meeting already past it (final song active):
        // still locked — only the study running/completed unlocks.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(set_active_event(
            &mut st,
            "official-song:1:153",
            Some("media"),
            true,
            now(),
            "sess6"
        ));
        assert!(!closing_comments_unlocked(&st));
        assert!(!start_closing_comments(
            &mut st,
            now() + SignedDuration::from_secs(60),
            "sess7"
        ));
        // Final song completed / expected past closing / last-completed
        // past the study: none of these unlock either.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["operation"]["timeline"]["completedItemIds"] =
            json!(["official-song:1:153", "closing-comments"]);
        st["operation"]["timeline"]["lastCompletedItemId"] = json!("official-song:1:153");
        st["operation"]["timeline"]["expectedItemId"] = json!("official-song:1:153");
        assert!(!closing_comments_unlocked(&st));
        assert!(!start_closing_comments(&mut st, now(), "sess8"));
        // Study merely prepared/paused/waiting (not running): locked.
        for phase in ["ready", "paused", "waiting"] {
            let mut st = state();
            sync_schedule(&mut st, &[], "Comentários iniciais");
            assert!(set_active_event(
                &mut st,
                "p3",
                Some(phase),
                true,
                now(),
                "sess9"
            ));
            assert!(!closing_comments_unlocked(&st), "phase {phase}");
            assert!(
                !start_closing_comments(&mut st, now(), "sess10"),
                "phase {phase}"
            );
        }
        // Closing segment itself ready/paused without the study: the
        // explicit click and the card timer both stay locked.
        for phase in ["ready", "paused"] {
            let mut st = state();
            sync_schedule(&mut st, &[], "Comentários iniciais");
            st["operation"]["timeline"]["activeItemId"] = json!("closing-comments");
            st["operation"]["timeline"]["phase"] = json!(phase);
            assert!(!closing_comments_unlocked(&st), "phase {phase}");
            assert!(
                !start_closing_comments(&mut st, now(), "sess11"),
                "phase {phase}"
            );
            assert!(!start_for_timer(&mut st, now(), "sess12"), "phase {phase}");
            // With the study completed the same ready segment starts.
            st["operation"]["timeline"]["completedItemIds"] = json!(["p3"]);
            assert!(closing_comments_unlocked(&st), "phase {phase}");
            assert!(start_for_timer(&mut st, now(), "sess13"), "phase {phase}");
            assert_eq!(st["operation"]["timeline"]["phase"], "running");
        }
    }

    #[test]
    fn schedule_weekend_song_slots() {
        let mut st = state();
        st["meeting"]["type"] = json!("weekend");
        st["meeting"]["program"] = json!([
            {"id": "talk", "title": "Discurso", "duration": 1800, "order": 1},
            {"id": "study", "title": "Estudo", "duration": 3600, "order": 2}]);
        let ids: Vec<String> = build_schedule(&st, &[], "x")
            .iter()
            .map(|e| ps(e, &["id"]))
            .collect();
        assert_eq!(
            ids,
            [
                "pre-meeting-timer-disabled",
                "official-song:0:49",
                "opening-comments",
                "talk",
                "official-song:1:153",
                "study",
                "closing-comments",
                "official-song:2:133"
            ]
        );
    }

    #[test]
    fn start_pause_complete_flow() {
        let mut st = state();
        assert!(sync_schedule(&mut st, &[], "Comentários iniciais"));
        assert!(!sync_schedule(&mut st, &[], "Comentários iniciais")); // unchanged
                                                                       // Stopwatch start only arms the timeline; the cover waits the
                                                                       // configured auto-cover delay (default 5s) with the timer on air.
        assert!(start_for_timer(&mut st, now(), "sess1"));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "waiting");
        assert_eq!(tl["activeItemId"], "official-song:0:49");
        assert_eq!(tl["expectedItemId"], "opening-comments");
        assert_eq!(st["overlay"]["mode"], "timer");
        assert_eq!(st["overlay"]["visible"], true);
        assert!(!apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(4)
        ));
        assert_eq!(st["overlay"]["mode"], "timer");
        assert!(apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(5)
        ));
        assert_eq!(st["overlay"]["mode"], "cover");
        assert_eq!(
            elapsed_seconds(&st, &(now() + SignedDuration::from_secs(30))),
            0
        );
        // Card-timer start again does nothing.
        assert!(!start_for_timer(&mut st, now(), "sessX"));
        // Removing the cover starts nothing: operator starts the media.
        assert!(!start_opening_comments(&mut st, now(), "sess2"));
        assert_eq!(st["operation"]["timeline"]["phase"], "waiting");
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["video"] = json!({"url": "/cache/song.mp4", "mediaType": "video",
            "sessionId": "vid1", "duration": 200, "currentTime": 0,
            "playing": true, "status": "loading", "sourceId": "song-open"});
        let media = json!({"role": "song", "number": 49, "occurrence": 0, "sourceId": "song-open"});
        let play_at = now() + SignedDuration::from_secs(70);
        assert!(set_automatic_media(
            &mut st,
            &media,
            play_at.clone(),
            "sess4"
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "media");
        assert_eq!(tl["activeItemId"], "official-song:0:49");
        assert_eq!(
            elapsed_seconds(&st, &(&play_at + SignedDuration::from_secs(5))),
            5
        );
        // Song ends: opening comments auto-start, first part prepared.
        st["overlay"]["video"]["currentTime"] = json!(200);
        let video = st["overlay"]["video"].clone();
        assert!(close_song_media(
            &mut st,
            &video,
            true,
            play_at.clone() + SignedDuration::from_secs(200)
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "opening-comments");
        assert_eq!(tl["phase"], "running");
        assert_eq!(st["overlay"]["selectedPartId"], "p1");
        assert_eq!(
            elapsed_seconds(&st, &(play_at + SignedDuration::from_secs(230))),
            30
        );
    }

    #[test]
    fn card_start_arms_only_first_general_start() {
        // Clock mode never arms, and leaves the overlay alone.
        let mut st = state();
        st["timer"]["displayMode"] = json!("clock");
        assert!(!start_for_timer(&mut st, now(), "sess-clock"));
        assert!(st["operation"]["timeline"].is_null()); // untouched
        assert_eq!(st["overlay"]["visible"], false);
        // First general start arms; later card starts do not re-arm.
        st["timer"]["displayMode"] = json!("stopwatch");
        assert!(start_for_timer(&mut st, now(), "sess1"));
        assert!(!start_for_timer(&mut st, now(), "sess2"));
        assert_eq!(st["operation"]["timeline"]["sessionId"], "sess1");
        // After complete, card start does not silently start a new meeting…
        st["operation"]["timeline"]["phase"] = json!("complete");
        st["operation"]["timeline"]["sessionId"] = json!("");
        st["operation"]["timeline"]["activeItemId"] = json!("");
        assert!(!start_for_timer(&mut st, now(), "sess3"));
        assert_eq!(st["operation"]["timeline"]["phase"], "complete");
        // …until an explicit timeline reset.
        reset(&mut st);
        assert!(start_for_timer(&mut st, now(), "sess4"));
        assert_eq!(st["operation"]["timeline"]["phase"], "waiting");
        // A session or an active part already present blocks arming,
        // even while the phase still reads idle.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["operation"]["timeline"]["sessionId"] = json!("other");
        assert!(!start_for_timer(&mut st, now(), "sess5"));
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["operation"]["timeline"]["activeItemId"] = json!("p1");
        assert!(!start_for_timer(&mut st, now(), "sess6"));
        assert_eq!(st["operation"]["timeline"]["activeItemId"], "p1");
    }

    #[test]
    fn first_start_waits_the_configured_cover_delay() {
        // Configured delay is honoured on the very first start.
        let mut st = state();
        st["settings"]["autoCoverDelaySeconds"] = json!(5);
        st["timer"]["autoCover"] = json!(true);
        assert!(start_for_timer(&mut st, now(), "s1"));
        assert_eq!(st["overlay"]["mode"], "timer");
        assert!(!apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(1)
        ));
        assert_eq!(st["overlay"]["mode"], "timer"); // not at 0:01
        assert!(apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(5)
        ));
        assert_eq!(st["overlay"]["mode"], "cover");
        // Delay 0 or checkbox off: cover immediately (armed signal).
        for (delay, auto) in [(0, true), (5, false)] {
            let mut st = state();
            st["settings"]["autoCoverDelaySeconds"] = json!(delay);
            st["timer"]["autoCover"] = json!(auto);
            assert!(start_for_timer(&mut st, now(), "s1"));
            assert_eq!(st["overlay"]["mode"], "cover");
            assert_eq!(st["operation"]["timeline"]["pendingCoverAt"], "");
        }
        // Operator takes the overlay elsewhere: pending cover cancels.
        let mut st = state();
        st["settings"]["autoCoverDelaySeconds"] = json!(5);
        assert!(start_for_timer(&mut st, now(), "s1"));
        st["overlay"]["mode"] = json!("part");
        assert!(apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(9)
        ));
        assert_eq!(st["overlay"]["mode"], "part");
        assert_eq!(st["operation"]["timeline"]["pendingCoverAt"], "");
        // Stale pending cover (sleep/restart): expires, never applies late.
        let mut st = state();
        st["settings"]["autoCoverDelaySeconds"] = json!(5);
        assert!(start_for_timer(&mut st, now(), "s1"));
        assert!(apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(3600)
        ));
        assert_eq!(st["overlay"]["mode"], "timer");
        assert_eq!(st["operation"]["timeline"]["pendingCoverAt"], "");
        // Unparseable timestamp expires too.
        let mut st = state();
        st["settings"]["autoCoverDelaySeconds"] = json!(5);
        assert!(start_for_timer(&mut st, now(), "s1"));
        st["operation"]["timeline"]["pendingCoverAt"] = json!("lixo");
        assert!(apply_pending_cover_if_due(
            &mut st,
            now() + SignedDuration::from_secs(9)
        ));
        assert_eq!(st["overlay"]["mode"], "timer");
        assert_eq!(st["operation"]["timeline"]["pendingCoverAt"], "");
    }

    #[test]
    fn cover_hide_starts_comments_only_when_waiting_on_them() {
        // Not armed yet: hiding the cover starts nothing.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(!start_opening_comments(&mut st, now(), "sess"));
        assert_eq!(st["operation"]["timeline"]["phase"], "idle");
        // Armed cover waits on the opening song: hide starts nothing,
        // the manual double-click starts the 1 minute.
        assert!(start_for_timer(&mut st, now(), "sess1"));
        assert!(!start_opening_comments(&mut st, now(), "sess2"));
        assert!(start_opening_comments_manual(&mut st, now(), "sess2"));
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        assert_eq!(
            elapsed_seconds(&st, &(now() + SignedDuration::from_secs(20))),
            20
        );
        // Re-hiding while running does not restart the count.
        assert!(!start_opening_comments(
            &mut st,
            now() + SignedDuration::from_secs(20),
            "sess3"
        ));
        assert!(start_opening_comments_manual(
            &mut st,
            now() + SignedDuration::from_secs(20),
            "sess3"
        ));
        assert_eq!(
            elapsed_seconds(&st, &(now() + SignedDuration::from_secs(20))),
            20
        );
        // Waiting on something else (e.g. preparation) is not the cover.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["operation"]["timeline"]["phase"] = json!("waiting");
        st["operation"]["timeline"]["activeItemId"] = json!("p1");
        assert!(!start_opening_comments(&mut st, now(), "sess"));
        assert_eq!(st["operation"]["timeline"]["activeItemId"], "p1");
        // Ready on the comments (song played first) is not waiting either.
        st["operation"]["timeline"]["phase"] = json!("ready");
        st["operation"]["timeline"]["activeItemId"] = json!("opening-comments");
        assert!(!start_opening_comments(&mut st, now(), "sess"));
        assert_eq!(st["operation"]["timeline"]["phase"], "ready");
    }

    #[test]
    fn preparation_after_hide() {
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["overlay"]["mode"] = json!("part");
        st["overlay"]["selectedPartId"] = json!("p1");
        assert!(schedule_preparation_after_hide(&mut st, now()));
        assert_eq!(st["operation"]["timeline"]["pendingPartId"], "p2");
        assert!(!apply_preparation_if_due(&mut st, now(), "s")); // not due yet
        let due = now() + SignedDuration::from_secs(301);
        assert!(apply_preparation_if_due(&mut st, due, "s"));
        assert_eq!(st["overlay"]["selectedPartId"], "p2");
        assert_eq!(st["operation"]["timeline"]["phase"], "ready");
    }

    #[test]
    fn song_media_lifecycle() {
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["video"] = json!({"url": "/cache/song.mp4", "mediaType": "video",
            "sessionId": "vid1", "duration": 200, "currentTime": 0,
            "playing": false, "status": "loading", "sourceId": "song-open"});
        let media = json!({"role": "song", "number": 49, "occurrence": 0, "sourceId": "song-open"});
        assert!(set_automatic_media(&mut st, &media, now(), "sess"));
        assert_eq!(st["operation"]["timeline"]["phase"], "media");
        // counts from the play press even before telemetry reports playing
        assert_eq!(
            elapsed_seconds(&st, &(now() + SignedDuration::from_secs(3))),
            3
        );
        // playing at 10s: clock anchors to video position
        st["overlay"]["video"]["playing"] = json!(true);
        st["overlay"]["video"]["status"] = json!("playing");
        st["overlay"]["video"]["currentTime"] = json!(10);
        assert!(sync_song_with_video(&mut st, now()));
        assert_eq!(elapsed_seconds(&st, &now()), 10);
        // 90% reached: opening song does NOT complete yet (comments
        // only count after it really ends).
        st["overlay"]["video"]["currentTime"] = json!(185);
        sync_song_with_video(&mut st, now());
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "official-song:0:49"
        );
        st["overlay"]["video"]["currentTime"] = json!(200);
        assert!(sync_song_with_video(&mut st, now()));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["lastCompletedItemId"], "official-song:0:49");
        assert_eq!(tl["activeItemId"], "opening-comments");
        assert_eq!(tl["phase"], "running");
    }

    #[test]
    fn song_left_early_returns_to_ready() {
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["video"] = json!({"url": "/cache/song.mp4", "mediaType": "video",
            "sessionId": "vid1", "duration": 200, "currentTime": 30,
            "playing": true, "status": "playing", "sourceId": "song-open"});
        let media = json!({"role": "song", "number": 49, "occurrence": 0, "sourceId": "song-open"});
        set_automatic_media(&mut st, &media, now(), "sess");
        let video = st["overlay"]["video"].clone();
        assert!(close_song_media(&mut st, &video, false, now()));
        // Time sung counts: 30 s actual, 30 s of the planned portion,
        // and the sequence advances to the opening comments (prepared,
        // not counting: the song did not really end).
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "ready");
        assert_eq!(tl["actualCompletedSeconds"], 30);
        assert_eq!(tl["completedSeconds"], 30);
        assert_eq!(tl["activeItemId"], "opening-comments");
    }

    #[test]
    fn part_timer_after_hide() {
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["overlay"]["mode"] = json!("part");
        st["overlay"]["selectedPartId"] = json!("p2");
        assert!(start_part_timer_after_hide(&mut st, now(), "sess"));
        // Card timer is never touched by the timeline.
        assert_eq!(st["timer"]["status"], "idle");
        assert!(st["timer"]["durationSeconds"].is_null());
        assert_eq!(st["operation"]["timeline"]["activeItemId"], "p2");
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        assert_eq!(
            elapsed_seconds(&st, &(now() + SignedDuration::from_secs(42))),
            42
        );
        // re-hide while timing: no restart
        assert!(!start_part_timer_after_hide(&mut st, now(), "sess"));
    }

    #[test]
    fn simulated_meeting_report_numbers() {
        // Whole meeting with known actual times: per-item actual, planned
        // vs actual totals and overruns must agree (post-meeting report).
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(start_for_timer(&mut st, now(), "sess-report"));
        // Operational order: opening song, comments, parts, closing.
        // (id, planned, actual)
        let plan = [
            ("official-song:0:49", 200, 195),  // -5 under
            ("opening-comments", 60, 70),      // +10 over
            ("p1", 600, 660),                  // +60 over
            ("p2", 600, 540),                  // -60 under
            ("p3", 1800, 1890),                // +90 over
            ("closing-comments", 180, 200),    // +20 over
            ("official-song:1:153", 180, 180), // on time
            ("official-song:2:133", 190, 200), // +10 over
        ];
        for (id, _planned, actual) in plan {
            let tl = ensure_timeline(&mut st);
            assert_eq!(tl["activeItemId"], id, "operational order");
            tl["phase"] = json!("running");
            tl["activeStartedAt"] = json!("");
            tl["segmentElapsedSeconds"] = json!(actual);
            assert!(complete_segment(&mut st, now()), "complete {id}");
        }
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "complete");
        assert_eq!(tl["completedItemIds"].as_array().unwrap().len(), plan.len());
        let planned_total: i64 = plan.iter().map(|(_, p, _)| p).sum();
        let actual_total: i64 = plan.iter().map(|(_, _, a)| a).sum();
        assert_eq!(planned_total, 3810);
        assert_eq!(actual_total, 3935);
        assert_eq!(tl["completedSeconds"], planned_total);
        assert_eq!(tl["actualCompletedSeconds"], actual_total);
        // Per-item actuals sum to the aggregate; overruns are exact.
        let by_item = tl["actualSecondsByItemId"].as_object().unwrap();
        assert_eq!(by_item.len(), plan.len());
        assert_eq!(
            by_item.values().map(|v| v.as_i64().unwrap()).sum::<i64>(),
            actual_total
        );
        for (id, planned, actual) in plan {
            assert_eq!(by_item[id], actual, "{id}");
            let scheduled = tl["schedule"]
                .as_array()
                .unwrap()
                .iter()
                .find(|e| e["id"] == id)
                .unwrap();
            assert_eq!(scheduled["durationSeconds"], planned, "{id} planned");
            assert_eq!(actual - planned, by_item[id].as_i64().unwrap() - planned);
        }
        assert_eq!(actual_total - planned_total, 125); // 2:05 over overall
                                                       // Reset (week rollover / explicit) clears the report numbers.
        reset(&mut st);
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["actualCompletedSeconds"], 0);
        assert_eq!(tl["completedSeconds"], 0);
        assert!(tl["actualSecondsByItemId"].as_object().unwrap().is_empty());
        assert!(tl["completedItemIds"].as_array().unwrap().is_empty());
        assert!(!tl["schedule"].as_array().unwrap().is_empty()); // schedule kept
    }

    fn play_song(st: &mut Value, media: Value, session: &str, duration: i64) {
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["mode"] = json!("video");
        st["overlay"]["video"] = json!({"url": "/cache/song.mp4", "mediaType": "video",
            "sessionId": session, "duration": duration, "currentTime": 0,
            "playing": true, "status": "playing",
            "sourceId": media["sourceId"].clone()});
        assert!(
            set_automatic_media(st, &media, now(), "sess"),
            "play {media}"
        );
        assert_eq!(st["operation"]["timeline"]["phase"], "media");
    }

    #[test]
    fn song_preparation_does_not_steal_the_segment() {
        // (a) Short song: preparation lead (15 s) fires before the 90%
        // completion point; it may preselect the next part but the song
        // segment must keep counting and book its time at the end.
        let mut st = state();
        st["meeting"]["songs"] = json!([{"number": 153, "occurrence": 1, "duration": 100,
            "sourceOrder": 1500}]);
        for (index, part) in st["meeting"]["program"]
            .as_array_mut()
            .unwrap()
            .iter_mut()
            .enumerate()
        {
            part["sourceOrder"] = json!((index as i64 + 1) * 1000);
        }
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["mediaItems"] = json!([{"id": "official-song:1:153", "sourceId": "song:1:153",
            "role": "song", "number": 153, "occurrence": 1}]);
        play_song(
            &mut st,
            json!({"role": "song", "number": 153, "occurrence": 1,
            "sourceId": "song:1:153"}),
            "vid1",
            100,
        );
        st["overlay"]["video"]["currentTime"] = json!(86); // inside lead, before 90%
        st["overlay"]["video"]["sourceId"] = json!("song:1:153");
        apply_song_preparation(&mut st, now());
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "media", "preparation stole the song segment");
        assert_eq!(tl["activeItemId"], "official-song:1:153");
        st["overlay"]["video"]["currentTime"] = json!(95);
        assert!(sync_song_with_video(&mut st, now()));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["lastCompletedItemId"], "official-song:1:153");
        assert_eq!(tl["actualCompletedSeconds"], 95);
        assert_eq!(tl["completedSeconds"], 100);
    }

    #[test]
    fn song_hidden_from_overlay_books_its_time() {
        // (a) Cover/hide/speaker wipe the video without close_song_media;
        // the tick must book the counted song time, not discard it.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        play_song(
            &mut st,
            json!({"role": "song", "number": 49, "occurrence": 0,
            "sourceId": "song-open"}),
            "vid1",
            200,
        );
        // Operator shows the cover at 0:40 (stop_video wipes the video).
        st["overlay"]["video"] = json!({"url": "", "mediaType": "video", "sessionId": "",
            "duration": 0, "currentTime": 0, "playing": false, "status": "idle"});
        st["overlay"]["mode"] = json!("cover");
        assert!(sync_song_with_video(
            &mut st,
            now() + SignedDuration::from_secs(40)
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["actualCompletedSeconds"], 40);
        assert_eq!(tl["completedSeconds"], 40); // planned portion actually used
        assert_eq!(tl["lastCompletedItemId"], "official-song:0:49");
        assert_eq!(tl["activeItemId"], "opening-comments");
        // Song did not really end: comments are prepared, not counting.
        assert_eq!(tl["phase"], "ready");
    }

    #[test]
    fn inserted_song_counts_on_the_timeline() {
        // (a) A song inserted manually (custom media, not in the program)
        // still counts from the play press and books its time.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        play_song(
            &mut st,
            json!({"id": "custom-1", "sourceId": "custom-1",
            "title": "Cântico 22. Que venha o reino de Deus!", "duration": 180}),
            "vid9",
            180,
        );
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "inserted-song:custom-1");
        assert_eq!(
            elapsed_seconds(&st, &(now() + SignedDuration::from_secs(7))),
            7
        );
        st["overlay"]["video"]["currentTime"] = json!(180);
        let video = st["overlay"]["video"].clone();
        assert!(close_song_media(&mut st, &video, true, now()));
        assert_eq!(st["operation"]["timeline"]["actualCompletedSeconds"], 180);
    }

    #[test]
    fn last_song_completes_the_meeting() {
        // (b) Final song ending (or being hidden near the end) marks the
        // meeting complete even if an earlier segment was skipped.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        play_song(
            &mut st,
            json!({"role": "song", "number": 133, "occurrence": 2,
            "sourceId": "song:2:133"}),
            "vid2",
            190,
        );
        st["overlay"]["video"]["currentTime"] = json!(190);
        let video = st["overlay"]["video"].clone();
        assert!(close_song_media(&mut st, &video, true, now()));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "complete");
        assert_eq!(tl["activeItemId"], "");
        assert_eq!(tl["actualCompletedSeconds"], 190);
    }

    #[test]
    fn opening_song_appears_once_and_titles_are_standard() {
        // (c)+(d) Midweek: openingSong duplicates songs[0]; one segment,
        // titled "Cântico {n}. {nome}".
        let mut st = state();
        st["meeting"]["openingSong"] = json!({"number": 22, "occurrence": 0,
            "title": "22. Que venha o reino de Deus!", "duration": 200});
        st["meeting"]["songs"] = json!([
            {"number": 22, "occurrence": 1, "title": "Cântico 22", "duration": 200},
            {"number": 153, "occurrence": 2, "title": "153. Eu me dedico a Jeová", "duration": 180}]);
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        let songs: Vec<&Value> = schedule.iter().filter(|e| e["kind"] == "song").collect();
        assert_eq!(songs.len(), 2, "opening song duplicated: {songs:?}");
        assert_eq!(songs[0]["title"], "Cântico 22. Que venha o reino de Deus!");
        assert_eq!(songs[1]["title"], "Cântico 153. Eu me dedico a Jeová");
    }

    #[test]
    fn weekend_informed_opening_song_wins_over_watchtower() {
        // (e) Informed opening song is the opening segment; the first
        // Watchtower song stays the middle song. Without an informed
        // song, no Watchtower song is promoted to opening.
        let mut st = state();
        st["meeting"]["type"] = json!("weekend");
        st["meeting"]["program"] = json!([
            {"id": "talk", "title": "Discurso", "duration": 1800, "order": 1},
            {"id": "study", "title": "Estudo", "duration": 3600, "order": 2}]);
        st["meeting"]["songs"] = json!([]);
        st["meeting"]["watchtower"] = json!({"songs": [
            {"number": 10, "occurrence": 1, "duration": 180},
            {"number": 20, "occurrence": 2, "duration": 190}]});
        st["meeting"]["openingSong"] = json!({"number": 22, "occurrence": 0,
            "title": "22. Que venha o reino de Deus!", "duration": 200});
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        let ids: Vec<String> = schedule.iter().map(|e| ps(e, &["id"])).collect();
        assert_eq!(
            ids,
            [
                "pre-meeting-timer-disabled",
                "official-song:0:22",
                "opening-comments",
                "talk",
                "official-song:1:10",
                "study",
                "closing-comments",
                "official-song:2:20"
            ]
        );
        assert_eq!(schedule[1]["isOpening"], true);
        assert_eq!(schedule[4]["isOpening"], false);
        // Same number informed as the middle song: both occurrences stay.
        st["meeting"]["openingSong"]["number"] = json!(10);
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        let tens: Vec<&Value> = schedule
            .iter()
            .filter(|e| e["kind"] == "song" && e["number"] == 10)
            .collect();
        assert_eq!(tens.len(), 2, "informed opening merged with middle song");
        // Nothing informed: first Watchtower song is the middle song.
        st["meeting"]["openingSong"] = Value::Null;
        let schedule = build_schedule(&st, &[], "Comentários iniciais");
        let ids: Vec<String> = schedule.iter().map(|e| ps(e, &["id"])).collect();
        assert_eq!(
            ids,
            [
                "pre-meeting-timer-disabled",
                "missing-opening-song",
                "opening-comments",
                "talk",
                "official-song:1:10",
                "study",
                "closing-comments",
                "official-song:2:20"
            ]
        );
        assert!(schedule.iter().all(|e| e["isOpening"] != true));
    }
    fn inserted_song_state() -> Value {
        let mut st = state();
        st["meeting"]["year"] = json!(2026);
        st["meeting"]["week"] = json!(51);
        st["activeProfileId"] = json!("cong-a");
        sync_schedule(&mut st, &[], "Comentários iniciais");
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["video"] = json!({"url": "/cache/x.mp4", "mediaType": "video",
            "sessionId": "vid-x", "duration": 120, "currentTime": 0,
            "playing": true, "status": "playing", "sourceId": "custom-1"});
        let media = json!({"role": "song", "number": 999, "occurrence": 5,
            "sourceId": "custom-1", "duration": 120, "title": "Cântico 999"});
        assert!(set_automatic_media(&mut st, &media, now(), "sess-x"));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "inserted-song:custom-1"
        );
        st
    }

    #[test]
    fn inserted_song_never_crosses_week_or_reset() {
        let mut st = inserted_song_state();
        // Same meeting rebuild keeps it (counted time/report belong here).
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(event(&st, "inserted-song:custom-1").is_some());
        // Week change drops it.
        st["meeting"]["week"] = json!(52);
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(event(&st, "inserted-song:custom-1").is_none());
        // Congregation change drops it too.
        let mut st = inserted_song_state();
        st["activeProfileId"] = json!("cong-b");
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(event(&st, "inserted-song:custom-1").is_none());
        // Meeting reset drops it; the program schedule survives.
        let mut st = inserted_song_state();
        reset(&mut st);
        assert!(event(&st, "inserted-song:custom-1").is_none());
        assert!(event(&st, "p1").is_some());
        assert_eq!(st["operation"]["timeline"]["phase"], "idle");
    }

    #[test]
    fn frozen_hidden_song_time_is_booked_on_switch() {
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        // Opening song played 42 s, then hidden: clock frozen in ready.
        assert!(set_active_event(
            &mut st,
            "official-song:0:49",
            Some("media"),
            true,
            now(),
            "sess"
        ));
        let tl = ensure_timeline(&mut st);
        tl["phase"] = json!("ready");
        tl["segmentElapsedSeconds"] = json!(42);
        tl["activeStartedAt"] = json!("");
        // Switching to the part books the 42 s instead of discarding them.
        assert!(set_active_event(
            &mut st,
            "p1",
            Some("ready"),
            true,
            now(),
            "sess"
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["actualSecondsByItemId"]["official-song:0:49"], 42);
        assert_eq!(tl["actualCompletedSeconds"], 42);
        assert!(arr(&tl["completedItemIds"])
            .iter()
            .any(|id| s(id) == "official-song:0:49"));
        assert_eq!(tl["activeItemId"], "p1");
        assert_eq!(tl["segmentElapsedSeconds"], 0);
        // Speaker path books a frozen song the same way.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(set_active_event(
            &mut st,
            "official-song:0:49",
            Some("media"),
            true,
            now(),
            "sess"
        ));
        let tl = ensure_timeline(&mut st);
        tl["phase"] = json!("ready");
        tl["segmentElapsedSeconds"] = json!(42);
        tl["activeStartedAt"] = json!("");
        assert!(book_frozen_segment(&mut st, now(), true));
        assert_eq!(
            st["operation"]["timeline"]["actualSecondsByItemId"]["official-song:0:49"],
            42
        );
        // Misclick-length frozen song (< 3 s) is not booked.
        let mut st = state();
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(set_active_event(
            &mut st,
            "official-song:0:49",
            Some("media"),
            true,
            now(),
            "sess"
        ));
        let tl = ensure_timeline(&mut st);
        tl["phase"] = json!("ready");
        tl["segmentElapsedSeconds"] = json!(2);
        tl["activeStartedAt"] = json!("");
        assert!(!book_frozen_segment(&mut st, now(), true));
        assert_eq!(st["operation"]["timeline"]["actualCompletedSeconds"], 0);
    }

    #[test]
    fn simulate_midweek_and_weekend_flow() {
        // Midweek: temporizador 5 min -> song -> comments only at real
        // end -> parts -> study overrun counts like any other part.
        let mut st = state();
        st["settings"]["timelineTimerStepEnabled"] = json!(true);
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert_eq!(
            event(&st, "pre-meeting-timer").unwrap()["title"],
            "Temporizador"
        );
        assert_eq!(
            event(&st, "pre-meeting-timer").unwrap()["durationSeconds"],
            300
        );
        play_song(
            &mut st,
            json!({"role": "song", "number": 49, "occurrence": 0,
            "sourceId": "song-open"}),
            "vid1",
            200,
        );
        // 95% (past the 90% completion percent): still the song.
        st["overlay"]["video"]["currentTime"] = json!(190);
        sync_song_with_video(&mut st, now() + SignedDuration::from_secs(190));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "official-song:0:49"
        );
        // Non-song media takes the overlay: timeline freezes, no advance.
        st["overlay"]["video"] = json!({"url": "/cache/clip.mp4", "mediaType": "video",
            "sessionId": "clip1", "duration": 60, "currentTime": 55,
            "playing": true, "status": "playing", "sourceId": "clip"});
        assert!(sync_song_with_video(
            &mut st,
            now() + SignedDuration::from_secs(195)
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "official-song:0:49");
        assert_eq!(tl["phase"], "ready");
        assert_eq!(tl["actualCompletedSeconds"], 0);
        // Song really ends: opening comments count and enter pacing.
        play_song(
            &mut st,
            json!({"role": "song", "number": 49, "occurrence": 0,
            "sourceId": "song-open"}),
            "vid2",
            200,
        );
        st["overlay"]["video"]["currentTime"] = json!(200);
        let video = st["overlay"]["video"].clone();
        assert!(close_song_media(
            &mut st,
            &video,
            true,
            now() + SignedDuration::from_secs(200)
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "opening-comments");
        assert_eq!(tl["phase"], "running");
        assert!(complete_segment(
            &mut st,
            now() + SignedDuration::from_secs(260)
        ));
        // Study runs 60 s over; closing unused; final song completes.
        assert!(set_active_event(
            &mut st,
            "p3",
            Some("running"),
            true,
            now() + SignedDuration::from_secs(260),
            "sess-study"
        ));
        assert!(complete_segment(
            &mut st,
            now() + SignedDuration::from_secs(260 + 1860)
        ));
        assert_eq!(
            st["operation"]["timeline"]["activeItemId"],
            "closing-comments"
        );
        play_song(
            &mut st,
            json!({"role": "song", "number": 153, "occurrence": 1,
            "sourceId": "song:1:153"}),
            "vid3",
            180,
        );
        st["overlay"]["video"]["currentTime"] = json!(180);
        let video = st["overlay"]["video"].clone();
        assert!(close_song_media(
            &mut st,
            &video,
            true,
            now() + SignedDuration::from_secs(260 + 1860 + 180)
        ));
        let tl = &st["operation"]["timeline"];
        // Study overrun counts: actual exceeds planned by the 60 s
        // past its end (unused closing comments absorb nothing).
        assert_eq!(
            tl["actualCompletedSeconds"].as_i64().unwrap()
                - tl["completedSeconds"].as_i64().unwrap(),
            60
        );
        assert!(!arr(&tl["completedItemIds"])
            .iter()
            .any(|id| s(id) == "closing-comments"));

        // Weekend without opening song: placeholder signalled, middle
        // song stays middle, next after it is the study.
        let mut st = state();
        st["meeting"]["type"] = json!("weekend");
        st["meeting"]["openingSong"] = Value::Null;
        st["meeting"]["songs"] = json!([]);
        st["meeting"]["watchtower"] = json!({"songs": [
            {"number": 10, "occurrence": 1, "duration": 180},
            {"number": 20, "occurrence": 2, "duration": 190}]});
        st["meeting"]["program"] = json!([
            {"id": "talk", "title": "Discurso", "duration": 1800, "order": 1},
            {"id": "study", "title": "Estudo", "duration": 3600, "order": 2}]);
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(event(&st, "missing-opening-song").is_some());
        assert_eq!(next_event(&st, "talk").unwrap()["id"], "official-song:1:10");
        assert_eq!(
            next_event(&st, "official-song:1:10").unwrap()["id"],
            "study"
        );
        assert_eq!(
            next_part_event(&st, "official-song:1:10").unwrap()["id"],
            "study"
        );
    }

    #[test]
    fn custom_part_enters_schedule_and_pacing_like_official() {
        // Bloco 16: custom part appended mid-meeting (no editorial
        // order, official parts ordered by document position) lands
        // after the study, before closing comments/song, with its
        // planned time in the pacing account — not after the
        // closing song at 1e9+index.
        let mut st = state();
        for (i, part) in st["meeting"]["program"]
            .as_array_mut()
            .unwrap()
            .iter_mut()
            .enumerate()
        {
            part["editorialOrder"] = json!(1000 * (i + 1));
        }
        st["meeting"]["songs"] = json!([
            {"number": 153, "occurrence": 1, "duration": 180, "sourceOrder": 9000},
            {"number": 133, "occurrence": 2, "duration": 190, "sourceOrder": 9500}]);
        sync_schedule(&mut st, &[], "Comentários iniciais");
        assert!(set_active_event(
            &mut st,
            "p1",
            Some("running"),
            true,
            now(),
            "sess"
        ));
        // Operator adds the custom part while p1 counts, then the
        // program route syncs the schedule (program.rs).
        st["meeting"]["program"]
            .as_array_mut()
            .unwrap()
            .push(json!({
            "id": "custom-abc", "title": "Anúncio local", "duration": "5 min"}));
        sync_schedule(&mut st, &[], "Comentários iniciais");
        let ids: Vec<String> = schedule(&st).iter().map(|e| ps(e, &["id"])).collect();
        let pos = |id: &str| ids.iter().position(|x| x == id).unwrap();
        assert!(pos("p3") < pos("custom-abc"), "{ids:?}");
        assert!(pos("custom-abc") < pos("closing-comments"), "{ids:?}");
        assert!(
            pos("closing-comments") < pos("official-song:2:133"),
            "{ids:?}"
        );
        let custom = event(&st, "custom-abc").unwrap();
        assert_eq!(custom["durationSeconds"], 300);
        assert_eq!(custom["durationKnown"], true);
        assert_ne!(custom["countsInPacing"], false);
        // Inserted over counting p1 exactly like an official part:
        // pauses, hide returns to p1.
        assert!(begin_part_insertion(
            &mut st,
            "custom-abc",
            now() + SignedDuration::from_secs(120)
        ));
        assert_eq!(
            st["operation"]["timeline"]["insertion"]["returnItemId"],
            "p1"
        );
        assert!(finish_part_insertion(&mut st, now() + SignedDuration::from_secs(420)).is_some());
        assert_eq!(st["operation"]["timeline"]["activeItemId"], "p1");
        // Advancing to it in flow books planned+actual like official.
        assert!(set_active_event(
            &mut st,
            "custom-abc",
            Some("running"),
            true,
            now() + SignedDuration::from_secs(420),
            "sess"
        ));
        let planned_before = st["operation"]["timeline"]["completedSeconds"]
            .as_i64()
            .unwrap();
        assert!(complete_segment(
            &mut st,
            now() + SignedDuration::from_secs(420 + 330)
        ));
        let tl = &st["operation"]["timeline"];
        assert_eq!(
            tl["completedSeconds"].as_i64().unwrap() - planned_before,
            300
        );
        assert_eq!(tl["actualSecondsByItemId"]["custom-abc"], 330);
        // Deleting the counting part leaves no dangling segment.
        let active = ps(tl, &["activeItemId"]);
        st["meeting"]["program"]
            .as_array_mut()
            .unwrap()
            .retain(|part| ps(part, &["id"]) != active);
        // (active here is closing-comments, not a program part; use p2)
        assert!(set_active_event(
            &mut st,
            "p2",
            Some("running"),
            true,
            now() + SignedDuration::from_secs(900),
            "sess"
        ));
        st["meeting"]["program"]
            .as_array_mut()
            .unwrap()
            .retain(|part| ps(part, &["id"]) != "p2");
        sync_schedule(&mut st, &[], "Comentários iniciais");
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["activeItemId"], "");
        assert_eq!(tl["phase"], "ready");
        assert!(event(&st, "p2").is_none());
    }

    #[test]
    fn custom_part_weekend_before_closing_comments_and_song() {
        // Weekend parts carry no editorial order; a custom part
        // appended after the study still closes before the closing
        // comments and the closing song.
        let mut st = state();
        st["meeting"]["type"] = json!("weekend");
        st["meeting"]["openingSong"] = Value::Null;
        st["meeting"]["songs"] = json!([]);
        st["meeting"]["watchtower"] = json!({"songs": [
            {"number": 10, "occurrence": 1, "duration": 180},
            {"number": 20, "occurrence": 2, "duration": 190}]});
        st["meeting"]["program"] = json!([
            {"id": "talk", "title": "Discurso", "duration": 1800},
            {"id": "study", "title": "Estudo da Sentinela", "duration": 3600},
            {"id": "custom-xyz", "title": "Anúncio", "duration": "3 min"}]);
        let ids: Vec<String> = build_schedule(&st, &[], "Comentários iniciais")
            .iter()
            .map(|e| ps(e, &["id"]))
            .collect();
        let pos = |id: &str| ids.iter().position(|x| x == id).unwrap();
        assert!(pos("study") < pos("custom-xyz"), "{ids:?}");
        assert!(pos("custom-xyz") < pos("closing-comments"), "{ids:?}");
        assert!(
            pos("closing-comments") < pos("official-song:2:20"),
            "{ids:?}"
        );
    }
}
