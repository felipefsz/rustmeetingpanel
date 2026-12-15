//! Date/time via jiff, preserving the exact string formats the chrono
//! build wrote (frozen JSON contract): fractional seconds grouped in
//! 3/6/9 digits like chrono's `%.f` (jiff's own `%.f` trims every
//! trailing zero), `%:z` offsets, and `Z` only for the millis format
//! at a zero offset (chrono `to_rfc3339_opts(Millis, true)`).

use jiff::{civil::Weekday, tz::{Offset, TimeZone}, Timestamp};
pub use jiff::ZonedDateTime as Zoned;

pub fn now() -> Zoned {
    Zoned::now()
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
    format!("{}{}{}", z.strftime("%Y-%m-%dT%H:%M:%S"), frac(z.subsec_nanosecond()), z.strftime("%:z"))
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

/// UTC with fractional seconds and a literal `+00:00` suffix.
pub fn utc_iso_frac() -> String {
    let z = Timestamp::now().to_zoned_datetime(TimeZone::UTC);
    format!("{}{}+00:00", z.strftime("%Y-%m-%dT%H:%M:%S"), frac(z.subsec_nanosecond()))
}

/// UTC with fixed micros and a `Z` suffix (`%.6fZ`).
pub fn utc_iso_micros_z() -> String {
    Timestamp::now().to_zoned_datetime(TimeZone::UTC).strftime("%Y-%m-%dT%H:%M:%S%.6fZ").to_string()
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
        assert_eq!(iso_frac(&z("2026-12-14T19:00:00-03:00")), "2026-12-14T19:00:00-03:00");
        assert_eq!(iso_frac(&z("2026-12-14T19:00:00.120-03:00")), "2026-12-14T19:00:00.120-03:00");
        assert_eq!(iso_frac(&z("2026-12-14T19:00:00.123400-03:00")), "2026-12-14T19:00:00.123400-03:00");
        assert_eq!(iso_frac(&z("2026-12-14T19:00:00.123456789+05:30")), "2026-12-14T19:00:00.123456789+05:30");
        assert_eq!(iso_secs(&z("2026-12-14T19:00:00.999-03:00")), "2026-12-14T19:00:00-03:00");
        // Millis: fixed 3 digits, Z only at zero offset.
        assert_eq!(iso_millis(&z("2026-12-14T19:00:00-03:00")), "2026-12-14T19:00:00.000-03:00");
        assert_eq!(iso_millis(&z("2026-12-14T19:00:00.123456Z")), "2026-12-14T19:00:00.123Z");
        assert_eq!(iso_frac(&z("2026-12-14T19:00:00Z")), "2026-12-14T19:00:00+00:00");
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
}
