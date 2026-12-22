//! Date/time via jiff, preserving the exact string formats the chrono
//! build wrote (frozen JSON contract): fractional seconds grouped in
//! 3/6/9 digits like chrono's `%.f` (jiff's own `%.f` trims every
//! trailing zero), `%:z` offsets, and `Z` only for the millis format
//! at a zero offset (chrono `to_rfc3339_opts(Millis, true)`).

pub use jiff::ZonedDateTime as Zoned;
use jiff::{
    civil::Weekday,
    tz::{Offset, TimeZone},
    Timestamp,
};

pub fn now() -> Zoned {
    Zoned::now()
}

/// Wall clock corrected by a monotonic clock, for elapsed-time counting
/// (card timer + meeting timeline) only. Anchors in state stay ISO wall
/// timestamps (frozen contract, survive restart), but within the process
/// a PC clock step (NTP sync, manual change) must not inflate or freeze
/// a running segment: successive samples compare wall advance against
/// monotonic advance and absorb the discontinuity into an offset.
/// Steps over 2 h are not absorbed — wall time (and stale-session
/// expiry) wins there. Real semantics, sleep included: the monotonic
/// clock pauses during suspend (Linux CLOCK_MONOTONIC; Windows QPC
/// behaviour varies), so waking from a sleep under 2 h looks exactly
/// like a wall step and IS absorbed — a running timer/timeline does
/// not count the slept time, it resumes where it froze. Only a sleep
/// (or deliberate date change) over 2 h jumps the count to wall time.
/// Gradual NTP slew passes through untouched.
pub struct SteadyClock {
    last_corrected_ms: i64,
    last_mono_ms: i64,
    offset_ms: i64,
}

const STEADY_STEP_THRESHOLD_MS: i64 = 100;
const STEADY_MAX_ABSORB_MS: i64 = 2 * 3600 * 1000;

impl SteadyClock {
    pub fn new(wall_ms: i64, mono_ms: i64) -> Self {
        Self {
            last_corrected_ms: wall_ms,
            last_mono_ms: mono_ms,
            offset_ms: 0,
        }
    }

    /// Observe one (wall, monotonic) sample; returns corrected wall ms.
    pub fn observe(&mut self, wall_ms: i64, mono_ms: i64) -> i64 {
        let mono_delta = (mono_ms - self.last_mono_ms).max(0);
        let expected = self.last_corrected_ms + mono_delta;
        let candidate = wall_ms + self.offset_ms;
        let step = candidate - expected;
        let corrected = if step.abs() <= STEADY_STEP_THRESHOLD_MS {
            candidate
        } else if step.abs() <= STEADY_MAX_ABSORB_MS {
            self.offset_ms -= step;
            expected
        } else {
            self.offset_ms = 0;
            wall_ms
        };
        self.last_corrected_ms = corrected;
        self.last_mono_ms = mono_ms;
        corrected
    }
}

/// `now()` in the steady frame. Sampled every 250 ms by the timer tick,
/// so a step is caught within one tick of happening.
pub fn steady_now() -> Zoned {
    use std::sync::Mutex;
    use std::time::Instant;
    static STEADY: Mutex<Option<(SteadyClock, Instant)>> = Mutex::new(None);
    let wall = Zoned::now();
    let wall_ms = wall.timestamp().as_millisecond();
    let mut guard = STEADY.lock().unwrap_or_else(|e| e.into_inner());
    let (clock, origin) =
        guard.get_or_insert_with(|| (SteadyClock::new(wall_ms, 0), Instant::now()));
    let mono_ms = origin.elapsed().as_millis() as i64;
    let corrected_ms = clock.observe(wall_ms, mono_ms);
    if corrected_ms == wall_ms {
        return wall;
    }
    Timestamp::from_millisecond(corrected_ms)
        .map(|ts| ts.to_zoned_datetime(TimeZone::system()))
        .unwrap_or(wall)
}

/// Epoch ms in the steady frame: the media position anchor
/// (`telemetryAt`) and every `serverNow`/`serverTime` handed to
/// clients live in this frame, so a PC clock step cannot make the
/// interpolated position jump (clients only learn the offset).
pub fn now_ms() -> i64 {
    steady_now().timestamp().as_millisecond()
}

pub fn steady_now_iso_frac() -> String {
    iso_frac(&steady_now())
}

/// Steady-frame UTC with fractional seconds and a literal `+00:00`.
pub fn steady_utc_iso_frac() -> String {
    let z = steady_now().timestamp().to_zoned_datetime(TimeZone::UTC);
    format!(
        "{}{}+00:00",
        z.strftime("%Y-%m-%dT%H:%M:%S"),
        frac(z.subsec_nanosecond())
    )
}

/// Chrono `%.f`: empty at zero, else `.` + 3, 6 or 9 digits.
fn frac(subsec_nano: i32) -> String {
    let nano = subsec_nano.unsigned_abs();
    if nano == 0 {
        String::new()
    } else if nano == nano / 1_000_000 * 1_000_000 {
        format!(".{:03}", nano / 1_000_000)
    } else if nano == nano / 1_000 * 1_000 {
        format!(".{:06}", nano / 1_000)
    } else {
        format!(".{nano:09}")
    }
}

/// `%Y-%m-%dT%H:%M:%S%.f%:z`
pub fn iso_frac(z: &Zoned) -> String {
    format!(
        "{}{}{}",
        z.strftime("%Y-%m-%dT%H:%M:%S"),
        frac(z.subsec_nanosecond()),
        z.strftime("%:z")
    )
}

/// `%Y-%m-%dT%H:%M:%S%:z`
pub fn iso_secs(z: &Zoned) -> String {
    z.strftime("%Y-%m-%dT%H:%M:%S%:z").to_string()
}

/// RFC 3339 with fixed millis; `Z` at zero offset, else `%:z`.
pub fn iso_millis(z: &Zoned) -> String {
    let base = z.strftime("%Y-%m-%dT%H:%M:%S%.3f");
    if z.offset().is_zero() {
        format!("{base}Z")
    } else {
        format!("{base}{}", z.strftime("%:z"))
    }
}

pub fn now_iso_frac() -> String {
    iso_frac(&now())
}

pub fn now_iso_secs() -> String {
    iso_secs(&now())
}

/// UTC with fixed micros and a `Z` suffix (`%.6fZ`).
pub fn utc_iso_micros_z() -> String {
    Timestamp::now()
        .to_zoned_datetime(TimeZone::UTC)
        .strftime("%Y-%m-%dT%H:%M:%S%.6fZ")
        .to_string()
}

/// Parse an offset date-time (RFC 3339, incl. legacy 7-digit fractions
/// from PowerShell ISO 'o'). The stored offset is preserved as a fixed
/// offset, like chrono's `DateTime<FixedOffset>` (jiff's `Zoned` parser
/// alone would require a `[tz]` annotation).
pub fn parse_iso(text: &str) -> Option<Zoned> {
    if text.contains('[') {
        return text.parse::<Zoned>().ok();
    }
    let ts = text.parse::<Timestamp>().ok()?;
    Some(ts.to_zoned_datetime(TimeZone::fixed(parse_offset(text)?)))
}

fn parse_offset(text: &str) -> Option<Offset> {
    let text = text.trim();
    if text.ends_with(['Z', 'z']) {
        return Some(Offset::UTC);
    }
    // The offset sign is the last '+'/'-' after the time separator.
    let sep = text.find(['T', 't', ' '])?;
    let sign_at = text[sep..].rfind(['+', '-'])? + sep;
    let (sign, digits) = text[sign_at..].split_at(1);
    let parts: Vec<&str> = digits.split(':').collect();
    let num = |s: &str| s.parse::<i32>().ok();
    let seconds = match parts.as_slice() {
        [h] if h.len() <= 2 => num(h)? * 3600,
        [h] if h.len() == 4 => num(&h[..2])? * 3600 + num(&h[2..])? * 60,
        [h] if h.len() == 6 => num(&h[..2])? * 3600 + num(&h[2..4])? * 60 + num(&h[4..])?,
        [h, m] => num(h)? * 3600 + num(m)? * 60,
        [h, m, s] => num(h)? * 3600 + num(m)? * 60 + num(s)?,
        _ => return None,
    };
    Offset::from_seconds(if sign == "-" { -seconds } else { seconds }).ok()
}

pub fn is_weekend_now() -> bool {
    matches!(now().weekday(), Weekday::Saturday | Weekday::Sunday)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn z(text: &str) -> Zoned {
        parse_iso(text).unwrap()
    }

    #[test]
    fn formats_preserve_chrono_shapes() {
        // %.f grouping: 3/6/9 digits, omitted at zero.
        assert_eq!(
            iso_frac(&z("2026-12-14T19:00:00-03:00")),
            "2026-12-14T19:00:00-03:00"
        );
        assert_eq!(
            iso_frac(&z("2026-12-14T19:00:00.120-03:00")),
            "2026-12-14T19:00:00.120-03:00"
        );
        assert_eq!(
            iso_frac(&z("2026-12-14T19:00:00.123400-03:00")),
            "2026-12-14T19:00:00.123400-03:00"
        );
        assert_eq!(
            iso_frac(&z("2026-12-14T19:00:00.123456789+05:30")),
            "2026-12-14T19:00:00.123456789+05:30"
        );
        assert_eq!(
            iso_secs(&z("2026-12-14T19:00:00.999-03:00")),
            "2026-12-14T19:00:00-03:00"
        );
        // Millis: fixed 3 digits, Z only at zero offset.
        assert_eq!(
            iso_millis(&z("2026-12-14T19:00:00-03:00")),
            "2026-12-14T19:00:00.000-03:00"
        );
        assert_eq!(
            iso_millis(&z("2026-12-14T19:00:00.123456Z")),
            "2026-12-14T19:00:00.123Z"
        );
        assert_eq!(
            iso_frac(&z("2026-12-14T19:00:00Z")),
            "2026-12-14T19:00:00+00:00"
        );
    }

    #[test]
    fn steady_clock_absorbs_pc_clock_steps() {
        let t0 = 1_700_000_000_000i64;
        let mut c = SteadyClock::new(t0, 0);
        assert_eq!(c.observe(t0 + 250, 250), t0 + 250);
        // NTP/manual step +1 h mid-meeting: counting continues untouched.
        assert_eq!(c.observe(t0 + 500 + 3_600_000, 500), t0 + 500);
        assert_eq!(c.observe(t0 + 750 + 3_600_000, 750), t0 + 750);
        // Step back -10 min: still monotonic, no freeze/replay.
        assert_eq!(c.observe(t0 + 1000 + 3_600_000 - 600_000, 1000), t0 + 1000);
        // Gradual slew (10 ms extra per 250 ms sample) passes through.
        let mut wall = t0 + 1000 + 3_000_000;
        let mut mono = 1000;
        for _ in 0..40 {
            wall += 260;
            mono += 250;
            c.observe(wall, mono);
        }
        assert_eq!(
            c.observe(wall + 250, mono + 250),
            t0 + 1000 + 40 * 260 + 250
        );
        // Short sleep (45 min wall, ~0 monotonic): absorbed like a clock
        // step — counting resumes frozen, slept time is not counted.
        let mut c2 = SteadyClock::new(t0, 0);
        assert_eq!(c2.observe(t0 + 250, 250), t0 + 250);
        assert_eq!(c2.observe(t0 + 250 + 45 * 60 * 1000, 500), t0 + 500);
        assert_eq!(c2.observe(t0 + 500 + 45 * 60 * 1000, 750), t0 + 750);
        // Long sleep/hibernation (+8 h): wall wins, stale expiry works.
        let slept_wall = wall + 250 + 8 * 3600 * 1000;
        assert_eq!(c.observe(slept_wall, mono + 500), slept_wall);
        assert_eq!(c.observe(slept_wall + 250, mono + 750), slept_wall + 250);
    }

    #[test]
    fn parses_stored_shapes_and_rejects_garbage() {
        // PowerShell ISO 'o' (7 fractional digits) and no-fraction forms.
        assert!(parse_iso("2026-12-14T19:00:00.0000000-03:00").is_some());
        assert!(parse_iso("2026-12-14T19:00:00-03:00").is_some());
        assert!(parse_iso("2026-12-14T19:00:00.123Z").is_some());
        assert!(parse_iso("").is_none());
        assert!(parse_iso("not-a-date").is_none());
        assert!(parse_iso("2026-12-14").is_none());
    }

    #[test]
    fn steady_clock_boundaries_and_repeated_steps() {
        // Fault-injection boundaries (docs/FAULT-INJECTION.md): the
        // absorb/wall-wins edge is exactly 2 h, inclusive.
        let t0 = 1_700_000_000_000i64;
        let two_hours = 2 * 3600 * 1000;
        let mut c = SteadyClock::new(t0, 0);
        assert_eq!(c.observe(t0 + 250, 250), t0 + 250);
        // Step of exactly +2 h: still absorbed, counting untouched.
        assert_eq!(c.observe(t0 + 500 + two_hours, 500), t0 + 500);
        assert_eq!(c.observe(t0 + 750 + two_hours, 750), t0 + 750);
        // One more millisecond of step: wall time wins from here.
        let wall = t0 + 1000 + two_hours + two_hours + 1;
        assert_eq!(c.observe(wall, 1000), wall);
        assert_eq!(c.observe(wall + 250, 1250), wall + 250);
        // Repeated steps accumulate in the offset (NTP stepping twice,
        // manual change forth and back): corrected time never jumps.
        let mut c = SteadyClock::new(t0, 0);
        assert_eq!(c.observe(t0 + 250 + 600_000, 250), t0 + 250);
        assert_eq!(c.observe(t0 + 500 + 1_200_000, 500), t0 + 500);
        assert_eq!(c.observe(t0 + 750, 750), t0 + 750);
        assert_eq!(c.observe(t0 + 1000 + 3_600_000, 1000), t0 + 1000);
        assert_eq!(c.observe(t0 + 1250, 1250), t0 + 1250);
        // Sub-threshold jitter (<=100 ms) passes through unabsorbed.
        let mut c = SteadyClock::new(t0, 0);
        assert_eq!(c.observe(t0 + 350, 250), t0 + 350);
        assert_eq!(c.observe(t0 + 600, 500), t0 + 600);
    }
}
