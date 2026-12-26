//! Publication theme sampled from the cover, mirroring PS1
//! `Get-PublicationTheme` (Covers.ps1) + the editorial-color override in
//! `Set-ActiveMeeting` (MeetingLifecycle.ps1). Each editorial color lives
//! in a stable cover region; keeping the regions separate prevents skin,
//! clothing and scenery from contaminating the theme.

use serde_json::{json, Value};
use std::collections::HashMap;
use std::path::Path;

fn hex(rgb: (u8, u8, u8)) -> String {
    format!("#{:02X}{:02X}{:02X}", rgb.0, rgb.1, rgb.2)
}

fn parse_hex(color: &str) -> Option<(u8, u8, u8)> {
    let digits = color.strip_prefix('#')?;
    if digits.len() != 6 {
        return None;
    }
    let channel = |range: std::ops::Range<usize>| u8::from_str_radix(&digits[range], 16).ok();
    Some((channel(0..2)?, channel(2..4)?, channel(4..6)?))
}

/// Blend-HexColor: source -> target by amount (0..=1), rounded per channel.
pub fn blend(color: &str, target: &str, amount: f64) -> String {
    let (Some(source), Some(destination)) = (parse_hex(color), parse_hex(target)) else {
        return color.to_string();
    };
    let amount = amount.clamp(0.0, 1.0);
    let mix = |from: u8, to: u8| (from as f64 + (to as f64 - from as f64) * amount).round() as u8;
    hex((
        mix(source.0, destination.0),
        mix(source.1, destination.1),
        mix(source.2, destination.2),
    ))
}

/// Dominant quantized color in a fractional region, like the PS1 sampler:
/// near-black/near-white pixels are skipped, channels bucket to 8s (+4).
/// `prefer_dark` picks the darkest bucket with at least 8% of the winner's
/// count (the thin rule line under the masthead).
fn sample_region(
    image: &image::RgbImage,
    region: (f64, f64, f64, f64),
    fallback: &str,
    prefer_dark: bool,
) -> String {
    let (width, height) = (image.width() as f64, image.height() as f64);
    let step = ((width.min(height) / 300.0).floor() as u32).max(1);
    let start_x = (width * region.0).floor().max(0.0) as u32;
    let end_x = ((width * region.2).ceil() as i64)
        .min(image.width() as i64 - 1)
        .max(0) as u32;
    let start_y = (height * region.1).floor().max(0.0) as u32;
    let end_y = ((height * region.3).ceil() as i64)
        .min(image.height() as i64 - 1)
        .max(0) as u32;
    let mut counts: HashMap<(u8, u8, u8), u32> = HashMap::new();
    let mut y = start_y;
    while y <= end_y {
        let mut x = start_x;
        while x <= end_x {
            let pixel = image.get_pixel(x, y).0;
            let maximum = pixel.iter().max().copied().unwrap_or(0);
            let minimum = pixel.iter().min().copied().unwrap_or(0);
            if maximum >= 24 && minimum <= 226 {
                let bucket = (
                    (pixel[0] / 8) * 8 + 4,
                    (pixel[1] / 8) * 8 + 4,
                    (pixel[2] / 8) * 8 + 4,
                );
                *counts.entry(bucket).or_default() += 1;
            }
            x += step;
        }
        y += step;
    }
    if counts.is_empty() {
        return fallback.to_string();
    }
    let winner = if prefer_dark {
        let maximum_count = counts.values().max().copied().unwrap_or(0) as f64;
        let threshold = (maximum_count * 0.08).max(2.0);
        counts
            .iter()
            .filter(|(_, count)| **count as f64 >= threshold)
            .min_by(|a, b| {
                let luminance = |rgb: &(u8, u8, u8)| {
                    rgb.0 as f64 * 0.299 + rgb.1 as f64 * 0.587 + rgb.2 as f64 * 0.114
                };
                luminance(a.0)
                    .partial_cmp(&luminance(b.0))
                    .unwrap_or(std::cmp::Ordering::Equal)
                    .then(b.1.cmp(a.1))
            })
            .map(|(rgb, _)| *rgb)
    } else {
        counts
            .iter()
            .max_by_key(|(_, count)| *count)
            .map(|(rgb, _)| *rgb)
    };
    winner.map(hex).unwrap_or_else(|| fallback.to_string())
}

/// Theme for `meeting.publication`: sampled from the cover file under
/// `root` when readable, PS1 defaults otherwise. A non-empty editorial
/// color (Watchtower study) overrides line/accent like Set-ActiveMeeting.
/// `meta` is NOT sampled: it is the canonical overlay-meta gray
/// (DESIGN.md #686868) in both meetings. Sampling the workbook's
/// period-text region on a Watchtower cover lands on photo/masthead
/// colors, which made the study book name ("A Sentinela", weekend)
/// darker/colored than the congregation Bible study book (midweek
/// part 8); the fixed gray keeps overlay, panel and app previews equal.
pub fn publication_theme(root: &Path, cover_path: &str, editorial_color: &str) -> Value {
    let mut title = "#4f2b0f".to_string();
    let mut line = "#577375".to_string();
    let mut accent = "#577375".to_string();
    let meta = "#686868".to_string();
    let relative = cover_path.trim_start_matches('/');
    if !relative.is_empty() {
        if let Ok(image) = image::open(root.join(relative)) {
            let rgb = image.to_rgb8();
            title = sample_region(&rgb, (0.05, 0.055, 0.80, 0.235), &title, false);
            line = sample_region(&rgb, (0.05, 0.235, 0.36, 0.258), &line, true);
            accent = sample_region(&rgb, (0.55, 0.91, 0.96, 0.985), &title.clone(), false);
        }
    }
    if parse_hex(editorial_color).is_some() {
        line = editorial_color.to_string();
        accent = editorial_color.to_string();
    }
    json!({
        "primary": title, "title": title, "line": line, "accent": accent,
        "meta": meta,
        "soft": blend(&title, "#ffffff", 0.87),
        "muted": blend(&title, "#ffffff", 0.64),
        "ink": title,
        "lineSoft": blend(&line, "#ffffff", 0.84),
        "accentSoft": blend(&accent, "#ffffff", 0.84),
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn blend_matches_ps1_rounding() {
        assert_eq!(blend("#4f2b0f", "#ffffff", 0.87), "#E8E3E0");
        assert_eq!(blend("#577375", "#ffffff", 0.84), "#E4E9E9");
        assert_eq!(blend("bogus", "#ffffff", 0.5), "bogus");
    }

    #[test]
    fn theme_defaults_without_cover_and_editorial_override() {
        let theme = publication_theme(Path::new("/nonexistent"), "", "");
        assert_eq!(theme["title"], "#4f2b0f");
        assert_eq!(theme["line"], "#577375");
        let theme = publication_theme(Path::new("/nonexistent"), "cache/x.jpg", "#123456");
        assert_eq!(theme["line"], "#123456");
        assert_eq!(theme["accent"], "#123456");
        assert_eq!(theme["lineSoft"], blend("#123456", "#ffffff", 0.84));
    }

    #[test]
    fn theme_samples_cover_regions() {
        let dir = std::env::temp_dir().join(format!("mp-theme-test-{}", std::process::id()));
        std::fs::create_dir_all(dir.join("cache")).unwrap();
        let mut image = image::RgbImage::from_pixel(400, 520, image::Rgb([255, 255, 255]));
        for y in 20..120 {
            for x in 20..330 {
                image.put_pixel(x, y, image::Rgb([160, 32, 32])); // title region
            }
        }
        for y in 125..140 {
            for x in 20..150 {
                image.put_pixel(x, y, image::Rgb([16, 96, 160])); // line region
            }
        }
        // Old meta region painted dark/saturated (Watchtower photo):
        // meta must stay the canonical gray, never the sampled color.
        for y in 140..170 {
            for x in 20..180 {
                image.put_pixel(x, y, image::Rgb([40, 40, 120]));
            }
        }
        image.save(dir.join("cache/cover.png")).unwrap();
        let theme = publication_theme(&dir, "/cache/cover.png", "");
        // Quantized to bucket +4, uppercase hex like ConvertTo-HexColor.
        assert_eq!(theme["title"], "#A42424");
        assert_eq!(theme["line"], "#1464A4");
        assert_eq!(theme["meta"], "#686868");
        // Same gray with an editorial color (weekend Watchtower study):
        // book name matches the midweek part-8 study book.
        let theme = publication_theme(&dir, "/cache/cover.png", "#3d617f");
        assert_eq!(theme["meta"], "#686868");
        let _ = std::fs::remove_dir_all(&dir);
    }
}
