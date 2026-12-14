//! PWA icons generated at runtime: binary PNGs do not travel in the
//! snapshot push, so the exe draws them itself (image crate, project
//! palette: dark ground, treasures/ministry/life section bars).

use axum::{extract::Path, http::StatusCode, response::IntoResponse};
use std::sync::OnceLock;

const BG: [u8; 4] = [0x17, 0x15, 0x12, 255]; // manifest background_color
const BARS: [[u8; 4]; 3] = [
    [0x2a, 0x6b, 0x77, 255], // --treasures
    [0xab, 0x78, 0x00, 255], // --ministry / --gold
    [0x94, 0x29, 0x24, 255], // --life / --wine
];

/// Draw at 4x and box-downsample for antialiased edges.
fn render(size: u32, maskable: bool) -> Vec<u8> {
    let ss = 4u32;
    let n = size * ss;
    // Maskable icons get cropped to a circle/squircle: full-bleed ground
    // and the bars inside the central safe zone. "Any" icons get rounded
    // corners with transparency outside.
    let (inset, radius) = if maskable { (0.30, 0.0) } else { (0.22, 0.20) };
    let bar_w = 0.13;
    let gap = (1.0 - 2.0 * inset - 3.0 * bar_w) / 2.0;
    let top = inset;
    let bottom = 1.0 - inset;
    let mut big = image::RgbaImage::new(n, n);
    for y in 0..n {
        for x in 0..n {
            let (u, v) = (x as f32 / n as f32, y as f32 / n as f32);
            let mut px = if maskable { BG } else { [0, 0, 0, 0] };
            if !maskable {
                // Rounded-square ground.
                let cx = u.clamp(radius, 1.0 - radius);
                let cy = v.clamp(radius, 1.0 - radius);
                if (u - cx).hypot(v - cy) <= radius {
                    px = BG;
                }
            }
            if (top..bottom).contains(&v) {
                for (i, color) in BARS.iter().enumerate() {
                    let left = inset + i as f32 * (bar_w + gap);
                    // Rounded bar ends.
                    let cx = u.clamp(left + bar_w / 2.0, left + bar_w / 2.0);
                    let cy = v.clamp(top + bar_w / 2.0, bottom - bar_w / 2.0);
                    if (left..left + bar_w).contains(&u)
                        && (u - cx).hypot(v - cy) <= bar_w / 2.0
                    {
                        px = *color;
                    }
                }
            }
            big.put_pixel(x, y, image::Rgba(px));
        }
    }
    let mut img = image::RgbaImage::new(size, size);
    for y in 0..size {
        for x in 0..size {
            let mut acc = [0u32; 4];
            for dy in 0..ss {
                for dx in 0..ss {
                    let p = big.get_pixel(x * ss + dx, y * ss + dy).0;
                    for c in 0..4 {
                        acc[c] += p[c] as u32;
                    }
                }
            }
            let d = ss * ss;
            img.put_pixel(x, y, image::Rgba(acc.map(|a| (a / d) as u8)));
        }
    }
    let mut png = Vec::new();
    let encoder = image::codecs::png::PngEncoder::new(&mut png);
    use image::ImageEncoder;
    let _ = encoder.write_image(
        img.as_raw(),
        size,
        size,
        image::ExtendedColorType::Rgba8,
    );
    png
}

fn cached(slot: &'static OnceLock<Vec<u8>>, size: u32, maskable: bool) -> &'static [u8] {
    slot.get_or_init(|| render(size, maskable))
}

pub async fn icon(Path(name): Path<String>) -> axum::response::Response {
    static ICON_192: OnceLock<Vec<u8>> = OnceLock::new();
    static ICON_512: OnceLock<Vec<u8>> = OnceLock::new();
    static ICON_MASKABLE: OnceLock<Vec<u8>> = OnceLock::new();
    let bytes: &'static [u8] = match name.as_str() {
        "icon-192.png" => cached(&ICON_192, 192, false),
        "icon-512.png" => cached(&ICON_512, 512, false),
        "icon-maskable-512.png" => cached(&ICON_MASKABLE, 512, true),
        _ => return StatusCode::NOT_FOUND.into_response(),
    };
    (
        [(axum::http::header::CONTENT_TYPE, "image/png"),
         (axum::http::header::CACHE_CONTROL, "public, max-age=86400")],
        bytes,
    )
        .into_response()
}

#[cfg(test)]
mod tests {
    use super::render;

    #[test]
    fn icons_are_valid_pngs_at_size() {
        for (size, maskable) in [(192, false), (512, false), (512, true)] {
            let png = render(size, maskable);
            assert_eq!(&png[..8], b"\x89PNG\r\n\x1a\n");
            let img = image::load_from_memory(&png).expect("decode");
            assert_eq!((img.width(), img.height()), (size, size));
        }
    }
}
