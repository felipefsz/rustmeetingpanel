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
    names.iter().find_map(|n| v.get(*n).filter(|x| !x.is_null()))
}
fn ps(v: &Value, names: &[&str]) -> String {
    prop(v, names).map(s).unwrap_or_default()
}
fn arr(v: &Value) -> Vec<Value> {
    v.as_array().cloned().unwrap_or_default().into_iter().filter(|x| !x.is_null()).collect()
}
fn iso(now: &Zoned) -> String {
    crate::clock::iso_millis(now)
}
fn parse_iso(text: &str) -> Option<Zoned> {
    crate::clock::parse_iso(text)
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
        if p.iter().all(|x| !x.is_empty() && x.chars().all(|c| c.is_ascii_digit())) {
            Some(p.iter().fold(0i64, |acc, x| acc * 60 + x.parse::<i64>().unwrap_or(0)))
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
    let Ok(mut seconds) = num.parse::<f64>() else { return 0 };
    let lower = text.to_lowercase();
    if lower.contains('h') {
        seconds *= 3600.0;
    } else if lower.contains('m') {
        seconds *= 60.0;
    }
    seconds.round().max(0.0) as i64
}

fn order_value(v: &Value, fallback: f64) -> f64 {
    match prop(v, &["sourceOrder", "editorialOrder", "displayOrder", "order"]) {
        Some(x) => s(x).trim().parse::<f64>().ok().filter(|n| n.is_finite()).unwrap_or(fallback),
        None => fallback,
    }
}
fn has_order(v: &Value) -> bool {
    prop(v, &["sourceOrder", "editorialOrder", "displayOrder", "order"])
        .map(|x| !s(x).trim().is_empty())
        .unwrap_or(false)
}
fn song_number(song: &Value) -> String {
    let n = ps(song, &["number", "Number", "track", "Track"]);
    if !n.is_empty() {
        return n;
    }
    if let Value::String(text) = song {
        // Get-SourceSongNumber equivalent: first integer in the label
        let digits: String = text.chars().skip_while(|c| !c.is_ascii_digit())
            .take_while(|c| c.is_ascii_digit()).collect();
        return digits;
    }
    String::new()
}
fn song_duration(song: &Value, catalog: &[Value]) -> i64 {
    let d = duration_seconds(prop(song, &["duration", "Duration"]).unwrap_or(&Value::Null));
    if d > 0 {
        return d;
    }
    let number = song_number(song);
    catalog.iter()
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
    let mut part_orders: Vec<f64> = Vec::new();
    let mut explicit_order = false;
    for (index, part) in parts.iter().enumerate() {
        explicit_order |= has_order(part);
        let order = order_value(part, 1_000_000_000.0 + index as f64);
        part_orders.push(order);
        let duration = duration_seconds(prop(part, &["duration", "time", "minutes"]).unwrap_or(&Value::Null));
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
    let first_part_order = if first_part_order.is_finite() { first_part_order } else { 1_000_000_000.0 };

    // Songs: openingSong, songs[], watchtower.songs[], then mediaLibrary songs.
    let mut records: Vec<(Value, &str)> = Vec::new();
    if !meeting["openingSong"].is_null() {
        records.push((meeting["openingSong"].clone(), "opening"));
    }
    records.extend(arr(&meeting["songs"]).into_iter().map(|v| (v, "program")));
    records.extend(arr(&meeting["watchtower"]["songs"]).into_iter().map(|v| (v, "watchtower")));
    records.extend(arr(&meeting["mediaLibrary"]).into_iter()
        .filter(|m| {
            let role = ps(m, &["role"]).to_lowercase();
            role.contains("song") || role.contains("cantico") || role.contains("cântico")
        })
        .map(|v| (v, "library")));

    let mut songs: Vec<Value> = Vec::new();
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
                .unwrap_or(songs.len() as i64 + 1)
        };
        let duration = song_duration(&song, catalog);
        let source_id = ps(&song, &["sourceId", "id", "videoId"]);
        if let Some(existing) = songs.iter_mut()
            .find(|e| ps(e, &["number"]) == number
                && (e["occurrence"].as_i64() == Some(occurrence)
                    || e["occurrence"].as_i64() == Some(0) || occurrence == 0))
        {
            if existing["durationSeconds"].as_i64().unwrap_or(0) <= 0 && duration > 0 {
                existing["durationSeconds"] = json!(duration);
                existing["durationKnown"] = json!(true);
            }
            if ps(existing, &["sourceId"]).is_empty() && !source_id.is_empty() {
                existing["sourceId"] = json!(source_id);
            }
            continue;
        }
        let mut title = ps(&song, &["title", "Title", "label", "Label"]);
        if title.is_empty() {
            title = format!("Cântico {number}");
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
    }

    // Opening song is always the first editorial block.
    let opening_idx = songs.iter().enumerate()
        .filter(|(_, e)| e["isOpening"] == true)
        .min_by(|a, b| cmp_event(a.1, b.1))
        .map(|(i, _)| i)
        .or_else(|| songs.iter().enumerate().min_by(|a, b| cmp_event(a.1, b.1)).map(|(i, _)| i));
    if let Some(opening_idx) = opening_idx {
        let opening_id = ps(&songs[opening_idx], &["id"]);
        for song in songs.iter_mut() {
            song["isOpening"] = json!(ps(song, &["id"]) == opening_id);
        }
        songs[opening_idx]["order"] = json!(-100_000.0);
        songs[opening_idx]["sourceOrder"] = json!(-100_000.0);
        if !explicit_order {
            let base = part_orders.iter().cloned().fold(f64::NEG_INFINITY, f64::max);
            let base = if base.is_finite() { base } else { -100_000.0 + 0.5 };
            let mut rest: Vec<usize> = songs.iter().enumerate()
                .filter(|(_, e)| e["isOpening"] != true).map(|(i, _)| i).collect();
            rest.sort_by(|a, b| cmp_event(&songs[*a], &songs[*b]));
            for (i, idx) in rest.into_iter().enumerate() {
                let order = base + 0.5 + i as f64;
                songs[idx]["order"] = json!(order);
                songs[idx]["sourceOrder"] = json!(order);
            }
        }
    }

    let is_weekend = ps(meeting, &["type"]) == "weekend";
    if is_weekend && !part_orders.is_empty() {
        // Fixed weekend order: opening, talk, middle song, study, closing song.
        let mut sorted = part_orders.clone();
        sorted.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
        let mut study: Vec<usize> = songs.iter().enumerate()
            .filter(|(_, e)| e["isOpening"] != true).map(|(i, _)| i).collect();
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
        // starts counting when the operator removes the cover.
        let comments_order = if opening_idx.is_some() { -100_000.0 + 0.5 } else { first_part_order - 0.5 };
        let official = meeting["openingCommentsSeconds"].as_i64().unwrap_or(0);
        let duration = if official > 0 { official } else { 60 };
        events.push(json!({
            "id": "opening-comments", "kind": "opening", "title": opening_label,
            "sectionKey": "opening", "partId": "", "sourceId": "", "occurrence": 0,
            "order": comments_order, "durationSeconds": duration, "durationKnown": true,
            "optional": false, "sourceOrder": comments_order,
        }));
    }
    events.extend(songs);
    events.retain(|e| !ps(e, &["id"]).is_empty());
    events.sort_by(cmp_event);
    events
}

fn cmp_event(a: &Value, b: &Value) -> std::cmp::Ordering {
    let rank = |e: &Value| match ps(e, &["kind"]).as_str() { "song" => 0, "opening" => 1, _ => 2 };
    a["order"].as_f64().unwrap_or(0.0)
        .partial_cmp(&b["order"].as_f64().unwrap_or(0.0))
        .unwrap_or(std::cmp::Ordering::Equal)
        .then(rank(a).cmp(&rank(b)))
        .then(a["occurrence"].as_i64().unwrap_or(0).cmp(&b["occurrence"].as_i64().unwrap_or(0)))
}

pub fn default_timeline() -> Value {
    json!({
        "startedAt": "", "anchorPartId": "", "sessionId": "", "phase": "idle",
        "activeItemId": "", "expectedItemId": "", "elapsedSeconds": 0,
        "completedSeconds": 0, "actualCompletedSeconds": 0,
        "unknownSegmentCount": 0, "schedule": [], "activeStartedAt": "",
        "segmentElapsedSeconds": 0, "lastCompletedItemId": "",
        "pendingPartId": "", "pendingPrepareAt": "", "pendingCoverAt": "",
        "lastTransitionAt": "",
        "lastCompletedPartId": "", "mediaSessionId": "", "completedItemIds": [],
        "actualSecondsByItemId": {},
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
    schedule(state).into_iter().find(|e| ps(e, &["id"]) == item_id)
}
/// Operational order: cover removal starts the opening comments, then the
/// opening song, then the editorial schedule order.
fn operational_schedule(state: &Value) -> Vec<Value> {
    let mut events = schedule(state);
    events.sort_by_key(|e| ps(e, &["id"]) != "opening-comments");
    events
}
pub fn next_event(state: &Value, item_id: &str) -> Option<Value> {
    let schedule = operational_schedule(state);
    if schedule.is_empty() {
        return None;
    }
    if item_id.trim().is_empty() {
        return schedule.into_iter().next();
    }
    let index = schedule.iter().position(|e| ps(e, &["id"]) == item_id)?;
    schedule.into_iter().nth(index + 1)
}
pub fn next_part_event(state: &Value, item_id: &str) -> Option<Value> {
    let schedule = schedule(state);
    let start = if item_id.trim().is_empty() {
        -1
    } else {
        schedule.iter().position(|e| ps(e, &["id"]) == item_id).map(|i| i as i64).unwrap_or(-1)
    };
    schedule.into_iter().skip((start + 1) as usize).find(|e| ps(e, &["kind"]) == "part")
}

/// Sync-TimelineSchedule: replace schedule when id/order/duration signature changes.
pub fn sync_schedule(state: &mut Value, catalog: &[Value], opening_label: &str) -> bool {
    ensure_timeline(state);
    let signature = |events: &[Value]| events.iter()
        .map(|e| format!("{}:{}:{}", ps(e, &["id"]), e["order"], e["durationSeconds"]))
        .collect::<Vec<_>>().join("|");
    let old = schedule(state);
    let new = build_schedule(state, catalog, opening_label);
    if signature(&old) == signature(&new) && old.len() == new.len() {
        return false;
    }
    ensure_timeline(state)["schedule"] = Value::Array(new);
    true
}

pub fn elapsed_seconds(state: &Value, now: &Zoned) -> i64 {
    let timeline = &state["operation"]["timeline"];
    let mut elapsed = timeline["segmentElapsedSeconds"].as_f64().unwrap_or(0.0).max(0.0);
    if matches!(ps(timeline, &["phase"]).as_str(), "running" | "media") {
        if let Some(started) = parse_iso(&ps(timeline, &["activeStartedAt"])) {
            elapsed += now.timestamp().duration_since(started.timestamp()).as_millis() as f64 / 1000.0;
            elapsed = elapsed.max(timeline["segmentElapsedSeconds"].as_f64().unwrap_or(0.0).max(0.0));
        }
    }
    elapsed.floor().max(0.0) as i64
}

/// Set-TimelineActiveEvent.
pub fn set_active_event(
    state: &mut Value, item_id: &str, requested_phase: Option<&str>,
    allow_before_start: bool, now: Zoned, new_session_id: &str,
) -> bool {
    ensure_timeline(state);
    let Some(event) = event(state, item_id) else { return false };
    // Switching away from a counting segment completes it with its real
    // elapsed time (comments -> song play, part -> next part/song). The
    // timeline clock is its own; the card timer never completes segments.
    let prev_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let prev_phase = ps(&state["operation"]["timeline"], &["phase"]);
    if !prev_id.is_empty() && prev_id != item_id
        && matches!(prev_phase.as_str(), "running" | "media")
    {
        complete_segment(state, now.clone());
    }
    if ps(&state["operation"]["timeline"], &["sessionId"]).trim().is_empty() {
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
    let next_id = next_event(state, item_id).map(|e| ps(&e, &["id"])).unwrap_or_default();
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
        if same && matches!(ps(timeline, &["phase"]).as_str(), "running" | "media")
            && !ps(timeline, &["activeStartedAt"]).trim().is_empty()
        {
            let now_ts = now.timestamp();
            let frozen = timeline["segmentElapsedSeconds"].as_f64().unwrap_or(0.0).max(0.0)
                + parse_iso(&ps(timeline, &["activeStartedAt"]))
                    .map(|started| now_ts.duration_since(started.timestamp()).as_millis() as f64 / 1000.0)
                    .unwrap_or(0.0).max(0.0);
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
    true
}

pub fn reset(state: &mut Value) {
    let schedule = ensure_timeline(state)["schedule"].clone();
    let timeline = ensure_timeline(state);
    *timeline = default_timeline();
    timeline["schedule"] = schedule;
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
    let expected = next_event(state, "opening-comments").map(|e| ps(&e, &["id"])).unwrap_or_default();
    let timeline = ensure_timeline(state);
    timeline["sessionId"] = json!(new_session_id);
    timeline["phase"] = json!("waiting");
    timeline["activeItemId"] = json!("opening-comments");
    timeline["expectedItemId"] = json!(expected);
    timeline["anchorPartId"] = json!("");
    timeline["completedSeconds"] = json!(0);
    timeline["actualCompletedSeconds"] = json!(0);
    timeline["actualSecondsByItemId"] = json!({});
    timeline["unknownSegmentCount"] = json!(0);
    timeline["completedItemIds"] = json!([]);
    timeline["elapsedSeconds"] = json!(0);
    timeline["segmentElapsedSeconds"] = json!(0);
    timeline["activeStartedAt"] = json!("");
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
        .as_i64().unwrap_or(5).clamp(0, 120);
    let auto_cover = state["timer"]["autoCover"].as_bool().unwrap_or(true);
    state["overlay"]["visible"] = json!(true);
    state["overlay"]["activeSpeakerIndices"] = json!([]);
    if auto_cover && delay > 0 {
        ensure_timeline(state)["pendingCoverAt"] =
            json!(iso(&(&now + SignedDuration::from_secs(delay))));
        state["overlay"]["mode"] = json!("timer");
    } else {
        ensure_timeline(state)["pendingCoverAt"] = json!("");
        state["overlay"]["mode"] = json!("cover");
    }
    true
}

/// Tick: show the armed cover once its delay elapses. If the operator
/// took the overlay elsewhere meanwhile (part, song, hide, manual cover),
/// the pending cover is cancelled instead of stealing the screen.
pub fn apply_pending_cover_if_due(state: &mut Value, now: Zoned) -> bool {
    ensure_timeline(state);
    let at = ps(&state["operation"]["timeline"], &["pendingCoverAt"]);
    if at.trim().is_empty() {
        return false;
    }
    let armed = ps(&state["operation"]["timeline"], &["phase"]) == "waiting"
        && ps(&state["operation"]["timeline"], &["activeItemId"]) == "opening-comments";
    let on_timer = state["overlay"]["visible"] == true
        && ps(&state["overlay"], &["mode"]) == "timer";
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
pub fn start_opening_comments(
    state: &mut Value, now: Zoned, new_session_id: &str,
) -> bool {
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
    let started = set_active_event(state, "opening-comments", Some("running"), true, now, new_session_id);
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

/// Complete-AutomaticTimelineSegment: bookkeeping + advance to next/ready/complete.
pub fn complete_segment(state: &mut Value, now: Zoned) -> bool {
    if !enabled(state) {
        return false;
    }
    ensure_timeline(state);
    let phase = ps(&state["operation"]["timeline"], &["phase"]);
    if phase != "running" && phase != "media" {
        return false;
    }
    let active_id = ps(&state["operation"]["timeline"], &["activeItemId"]);
    let Some(event) = event(state, &active_id) else { return false };
    let elapsed = elapsed_seconds(state, &now);
    // Next in operational order, skipping segments already completed
    // (e.g. comments counted before the opening song).
    let mut completed: Vec<String> = arr(&state["operation"]["timeline"]["completedItemIds"])
        .iter().map(s).collect();
    if !completed.contains(&active_id) {
        completed.push(active_id.clone());
    }
    let operational = operational_schedule(state);
    let position = operational.iter().position(|e| ps(e, &["id"]) == active_id).unwrap_or(0);
    // Opening song played before the comments (editorial order): comments next.
    let next = if event["isOpening"] == true && !completed.iter().any(|id| id == "opening-comments") {
        operational.iter().find(|e| ps(e, &["id"]) == "opening-comments").cloned()
    } else {
        operational.iter().skip(position + 1)
            .find(|e| !completed.contains(&ps(e, &["id"]))).cloned()
            .or_else(|| operational.iter().find(|e| !completed.contains(&ps(e, &["id"]))).cloned())
    };
    let next_part = next_part_event(state, &active_id);
    if let Some(part) = &next_part {
        state["overlay"]["selectedPartId"] = json!(ps(part, &["id"]));
    }
    let timeline = ensure_timeline(state);
    timeline["elapsedSeconds"] = json!(elapsed);
    timeline["completedSeconds"] = json!(
        timeline["completedSeconds"].as_i64().unwrap_or(0).max(0)
            + event["durationSeconds"].as_i64().unwrap_or(0).max(0));
    timeline["actualCompletedSeconds"] = json!(
        timeline["actualCompletedSeconds"].as_i64().unwrap_or(0).max(0) + elapsed);
    // Per-item actual for the post-meeting report; accumulates exactly like
    // the aggregate above so the parts always sum to the total.
    if !timeline["actualSecondsByItemId"].is_object() {
        timeline["actualSecondsByItemId"] = json!({});
    }
    let item_actual = timeline["actualSecondsByItemId"][&active_id]
        .as_i64().unwrap_or(0).max(0) + elapsed;
    timeline["actualSecondsByItemId"][&active_id] = json!(item_actual);
    if event["durationKnown"] != true {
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
                let pos = operational.iter().position(|e| ps(e, &["id"]) == ps(&next, &["id"])).unwrap_or(0);
                operational.iter().skip(pos + 1)
                    .find(|e| !completed.contains(&ps(e, &["id"])))
                    .map(|e| ps(e, &["id"])).unwrap_or_default()
            };
            let timeline = ensure_timeline(state);
            timeline["activeItemId"] = json!(ps(&next, &["id"]));
            timeline["expectedItemId"] = json!(following);
            timeline["anchorPartId"] = json!(if ps(&next, &["kind"]) == "part" {
                ps(&next, &["id"])
            } else {
                next_part.as_ref().map(|p| ps(p, &["id"])).unwrap_or_default()
            });
            timeline["phase"] = json!("ready");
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
    timeline["activeStartedAt"] = json!("");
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
    let Some(next) = next_part_event(state, &current) else { return false };
    let delay = state["settings"]["timelinePrepareAfterHideSeconds"].as_i64().unwrap_or(0).clamp(0, 3600);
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
    let exists = arr(&state["meeting"]["program"]).iter().any(|p| ps(p, &["id"]) == pending);
    let timeline = ensure_timeline(state);
    timeline["pendingPartId"] = json!("");
    timeline["pendingPrepareAt"] = json!("");
    if !exists {
        return true;
    }
    state["overlay"]["selectedPartId"] = json!(pending);
    if event(state, &pending).is_some() {
        set_active_event(state, &pending, Some("ready"), true, now.clone(), new_session_id);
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
fn find_song_event(state: &Value, source_id: &str, number: &str, occurrence: i64) -> Option<Value> {
    schedule(state).into_iter().find(|e| {
        (!ps(e, &["sourceId"]).is_empty() && ps(e, &["sourceId"]) == source_id)
            || (!number.is_empty() && ps(e, &["number"]) == number
                && e["occurrence"].as_i64() == Some(occurrence))
    })
}

/// Set-AutomaticTimelineMedia: a song video was selected for the overlay.
/// Clock starts only when the overlay reports `playing` (see sync_song).
pub fn set_automatic_media(
    state: &mut Value, media: &Value, now: Zoned, new_session_id: &str,
) -> bool {
    if !enabled(state) || !is_song_role(media) {
        return false;
    }
    ensure_timeline(state);
    let number = ps(media, &["number", "track"]);
    let occurrence = media["occurrence"].as_i64().unwrap_or(0);
    let source_id = ps(media, &["sourceId", "id"]);
    let event = find_song_event(state, &source_id, &number, occurrence).or_else(|| {
        schedule(state).into_iter().find(|e| {
            ps(e, &["kind"]) == "song" && e["isOpening"] == true
                && (occurrence == 0 || e["order"].as_f64().unwrap_or(0.0) < 0.0)
        })
    });
    let Some(event) = event else { return false };
    let changed = ps(&state["operation"]["timeline"], &["activeItemId"]) != ps(&event, &["id"])
        || ps(&state["operation"]["timeline"], &["phase"]) != "media";
    set_active_event(state, &ps(&event, &["id"]), Some("media"), true, now, new_session_id);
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
    let pool: Vec<Value> = arr(&state["mediaItems"]).into_iter()
        .chain(arr(&state["meeting"]["mediaLibrary"])).collect();
    let Some(media) = pool.iter().find(|m| {
        ps(m, &["sourceId"]) == ps(&video, &["sourceId"]) || ps(m, &["id"]) == ps(&video, &["sourceId"])
    }) else { return false };
    if !is_song_role(media) {
        return false;
    }
    let lead = state["settings"]["timelinePrepareLeadSeconds"].as_i64().unwrap_or(0).max(0) as f64;
    if video["currentTime"].as_f64().unwrap_or(0.0) < video["duration"].as_f64().unwrap_or(0.0) - lead {
        return false;
    }
    ensure_timeline(state);
    let number = ps(media, &["number", "track"]);
    let occurrence = media["occurrence"].as_i64().unwrap_or(0);
    let Some(event) = find_song_event(state, &ps(&video, &["sourceId"]), &number, occurrence) else {
        return false;
    };
    let Some(next) = next_part_event(state, &ps(&event, &["id"])) else { return false };
    if ps(&state["overlay"], &["selectedPartId"]) == ps(&next, &["id"]) {
        return false;
    }
    state["overlay"]["selectedPartId"] = json!(ps(&next, &["id"]));
    let following = next_event(state, &ps(&next, &["id"])).map(|e| ps(&e, &["id"])).unwrap_or_default();
    let timeline = ensure_timeline(state);
    timeline["activeItemId"] = json!(ps(&next, &["id"]));
    timeline["expectedItemId"] = json!(following);
    timeline["anchorPartId"] = json!(ps(&next, &["id"]));
    timeline["phase"] = json!("ready");
    timeline["activeStartedAt"] = json!("");
    timeline["segmentElapsedSeconds"] = json!(0);
    timeline["lastTransitionAt"] = json!(iso(&now));
    true
}

/// Start-PartTimerAfterHide: hiding the part scene starts its countdown.
pub fn start_part_timer_after_hide(
    state: &mut Value, now: Zoned, new_session_id: &str,
) -> bool {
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
    let Some(event) = event(state, &part_id) else { return false };
    if ps(&event, &["kind"]) != "part" || event["durationKnown"] != true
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

// ---- Song media coupling (TimelineMedia.ps1) ----

pub fn song_completion_ratio(state: &Value) -> f64 {
    let percent = state["settings"]["timelineSongCompletePercent"].as_f64().unwrap_or(90.0);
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
fn complete_song_media(state: &mut Value, played_seconds: f64, now: Zoned) -> bool {
    let timeline = ensure_timeline(state);
    timeline["segmentElapsedSeconds"] = json!(played_seconds.floor().max(0.0) as i64);
    timeline["activeStartedAt"] = json!("");
    timeline["mediaSessionId"] = json!("");
    if complete_segment(state, now.clone()) {
        return true;
    }
    stop_song_media(state, now)
}
/// Close-SongTimelineMedia: call right before overlay video state is cleared.
pub fn close_song_media(
    state: &mut Value, video: &Value, ended: bool, now: Zoned,
) -> bool {
    ensure_timeline(state);
    let session = ps(&state["operation"]["timeline"], &["mediaSessionId"]);
    if session.trim().is_empty() || ps(video, &["sessionId"]) != session {
        return false;
    }
    let duration = video["duration"].as_f64().unwrap_or(0.0).max(0.0);
    let current = video["currentTime"].as_f64().unwrap_or(0.0).max(0.0);
    if ended || (duration > 0.0 && current >= duration * song_completion_ratio(state)) {
        let played = if ended && duration > 0.0 { duration } else { current };
        return complete_song_media(state, played, now);
    }
    stop_song_media(state, now)
}
/// Sync-SongTimelineWithVideo: polled from the timer tick.
pub fn sync_song_with_video(state: &mut Value, now: Zoned) -> bool {
    ensure_timeline(state);
    if ps(&state["operation"]["timeline"], &["phase"]) != "media"
        || ps(&state["operation"]["timeline"], &["mediaSessionId"]).trim().is_empty()
    {
        return false;
    }
    if !song_presented(state) {
        return stop_song_media(state, now);
    }
    let video = state["overlay"]["video"].clone();
    let duration = video["duration"].as_f64().unwrap_or(0.0).max(0.0);
    let current = video["currentTime"].as_f64().unwrap_or(0.0).max(0.0);
    if duration > 0.0 && current >= duration * song_completion_ratio(state) {
        return complete_song_media(state, current, now);
    }
    let playing = video["playing"] == true
        && !matches!(ps(&video, &["status"]).as_str(), "paused" | "error" | "idle");
    if playing && ps(&video, &["status"]) == "playing" {
        let drift = (elapsed_seconds(state, &now) as f64 - current).abs();
        if ps(&state["operation"]["timeline"], &["activeStartedAt"]).trim().is_empty() || drift > 2.0 {
            let timeline = ensure_timeline(state);
            timeline["segmentElapsedSeconds"] = json!(0);
            timeline["activeStartedAt"] =
                json!(iso(&(&now - SignedDuration::from_millis((current * 1000.0) as i64))));
            return true;
        }
        return false;
    }
    if playing {
        // Play pressed, telemetry not reporting position yet: count from
        // the play moment on the wall clock instead of freezing at 0.
        if ps(&state["operation"]["timeline"], &["activeStartedAt"]).trim().is_empty() {
            let timeline = ensure_timeline(state);
            timeline["activeStartedAt"] = json!(iso(&now));
            return true;
        }
        return false;
    }
    // paused/autoplay-blocked: freeze at the video position
    let frozen = current.floor() as i64;
    if !ps(&state["operation"]["timeline"], &["activeStartedAt"]).trim().is_empty()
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
        assert_eq!(ids, ["official-song:0:49", "opening-comments", "p1", "p2", "p3",
                          "official-song:1:153", "official-song:2:133"]);
        assert_eq!(schedule[1]["durationSeconds"], 60); // official 1 min wins
        assert_eq!(schedule[3]["durationSeconds"], 600);
    }

    #[test]
    fn schedule_weekend_song_slots() {
        let mut st = state();
        st["meeting"]["type"] = json!("weekend");
        st["meeting"]["program"] = json!([
            {"id": "talk", "title": "Discurso", "duration": 1800, "order": 1},
            {"id": "study", "title": "Estudo", "duration": 3600, "order": 2}]);
        let ids: Vec<String> = build_schedule(&st, &[], "x").iter().map(|e| ps(e, &["id"])).collect();
        assert_eq!(ids, ["official-song:0:49", "opening-comments", "talk",
                          "official-song:1:153", "study", "official-song:2:133"]);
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
        assert_eq!(tl["activeItemId"], "opening-comments");
        assert_eq!(st["overlay"]["mode"], "timer");
        assert_eq!(st["overlay"]["visible"], true);
        assert!(!apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(4)));
        assert_eq!(st["overlay"]["mode"], "timer");
        assert!(apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(5)));
        assert_eq!(st["overlay"]["mode"], "cover");
        assert_eq!(elapsed_seconds(&st, &(now() + SignedDuration::from_secs(30))), 0);
        // Card-timer start again does nothing.
        assert!(!start_for_timer(&mut st, now(), "sessX"));
        // Removing the cover starts the 1-minute opening comments.
        assert!(start_opening_comments(&mut st, now(), "sess2"));
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        assert!(!start_opening_comments(&mut st, now(), "sess3")); // no restart
        // Song play completes the comments with real elapsed (70s, late)
        // and the song counts from the play press.
        st["overlay"]["visible"] = json!(true);
        st["overlay"]["video"] = json!({"url": "/cache/song.mp4", "mediaType": "video",
            "sessionId": "vid1", "duration": 200, "currentTime": 0,
            "playing": true, "status": "loading", "sourceId": "song-open"});
        let media = json!({"role": "song", "number": 49, "occurrence": 0, "sourceId": "song-open"});
        let play_at = now() + SignedDuration::from_secs(70);
        assert!(set_automatic_media(&mut st, &media, play_at.clone(), "sess4"));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["phase"], "media");
        assert_eq!(tl["activeItemId"], "official-song:0:49");
        assert_eq!(tl["completedSeconds"], 60);
        assert_eq!(tl["actualCompletedSeconds"], 70);
        assert_eq!(elapsed_seconds(&st, &(&play_at + SignedDuration::from_secs(5))), 5);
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
        assert!(!apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(1)));
        assert_eq!(st["overlay"]["mode"], "timer"); // not at 0:01
        assert!(apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(5)));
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
        assert!(apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(9)));
        assert_eq!(st["overlay"]["mode"], "part");
        assert_eq!(st["operation"]["timeline"]["pendingCoverAt"], "");
        // Stale pending cover (sleep/restart): expires, never applies late.
        let mut st = state();
        st["settings"]["autoCoverDelaySeconds"] = json!(5);
        assert!(start_for_timer(&mut st, now(), "s1"));
        assert!(apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(3600)));
        assert_eq!(st["overlay"]["mode"], "timer");
        assert_eq!(st["operation"]["timeline"]["pendingCoverAt"], "");
        // Unparseable timestamp expires too.
        let mut st = state();
        st["settings"]["autoCoverDelaySeconds"] = json!(5);
        assert!(start_for_timer(&mut st, now(), "s1"));
        st["operation"]["timeline"]["pendingCoverAt"] = json!("lixo");
        assert!(apply_pending_cover_if_due(&mut st, now() + SignedDuration::from_secs(9)));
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
        // Armed (waiting + opening-comments): hide starts the 1 minute.
        assert!(start_for_timer(&mut st, now(), "sess1"));
        assert!(start_opening_comments(&mut st, now(), "sess2"));
        assert_eq!(st["operation"]["timeline"]["phase"], "running");
        assert_eq!(elapsed_seconds(&st, &(now() + SignedDuration::from_secs(20))), 20);
        // Re-hiding while running does not restart the count.
        assert!(!start_opening_comments(&mut st, now() + SignedDuration::from_secs(20), "sess3"));
        assert_eq!(elapsed_seconds(&st, &(now() + SignedDuration::from_secs(20))), 20);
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
        assert_eq!(elapsed_seconds(&st, &(now() + SignedDuration::from_secs(3))), 3);
        // playing at 10s: clock anchors to video position
        st["overlay"]["video"]["playing"] = json!(true);
        st["overlay"]["video"]["status"] = json!("playing");
        st["overlay"]["video"]["currentTime"] = json!(10);
        assert!(sync_song_with_video(&mut st, now()));
        assert_eq!(elapsed_seconds(&st, &now()), 10);
        // 90% reached: segment completes, next is opening comments
        st["overlay"]["video"]["currentTime"] = json!(185);
        assert!(sync_song_with_video(&mut st, now()));
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["lastCompletedItemId"], "official-song:0:49");
        assert_eq!(tl["activeItemId"], "opening-comments");
        assert_eq!(tl["phase"], "ready");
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
        assert_eq!(st["operation"]["timeline"]["phase"], "ready");
        assert_eq!(st["operation"]["timeline"]["completedSeconds"], 0);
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
        assert_eq!(elapsed_seconds(&st, &(now() + SignedDuration::from_secs(42))), 42);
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
        // Operational order: comments, opening song, parts, closing songs.
        // (id, planned, actual)
        let plan = [
            ("opening-comments", 60, 70),       // +10 over
            ("official-song:0:49", 200, 195),   // -5 under
            ("p1", 600, 660),                   // +60 over
            ("p2", 600, 540),                   // -60 under
            ("p3", 1800, 1890),                 // +90 over
            ("official-song:1:153", 180, 180),  // on time
            ("official-song:2:133", 190, 200),  // +10 over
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
        assert_eq!(planned_total, 3630);
        assert_eq!(actual_total, 3735);
        assert_eq!(tl["completedSeconds"], planned_total);
        assert_eq!(tl["actualCompletedSeconds"], actual_total);
        // Per-item actuals sum to the aggregate; overruns are exact.
        let by_item = tl["actualSecondsByItemId"].as_object().unwrap();
        assert_eq!(by_item.len(), plan.len());
        assert_eq!(by_item.values().map(|v| v.as_i64().unwrap()).sum::<i64>(), actual_total);
        for (id, planned, actual) in plan {
            assert_eq!(by_item[id], actual, "{id}");
            let scheduled = tl["schedule"].as_array().unwrap().iter()
                .find(|e| e["id"] == id).unwrap();
            assert_eq!(scheduled["durationSeconds"], planned, "{id} planned");
            assert_eq!(actual - planned, by_item[id].as_i64().unwrap() - planned);
        }
        assert_eq!(actual_total - planned_total, 105); // 1:45 over overall
        // Reset (week rollover / explicit) clears the report numbers.
        reset(&mut st);
        let tl = &st["operation"]["timeline"];
        assert_eq!(tl["actualCompletedSeconds"], 0);
        assert_eq!(tl["completedSeconds"], 0);
        assert!(tl["actualSecondsByItemId"].as_object().unwrap().is_empty());
        assert!(tl["completedItemIds"].as_array().unwrap().is_empty());
        assert!(!tl["schedule"].as_array().unwrap().is_empty()); // schedule kept
    }
}
