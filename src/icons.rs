//! PWA icons generated at runtime: binary PNGs do not travel in the
//! snapshot push, so the exe draws them itself (image crate, project
//! palette: dark ground, logo B — panel with the section stripes,
//! brand/app-icon.svg).

use axum::{extract::Path, http::StatusCode, response::IntoResponse};
use std::sync::OnceLock;

const BG: [u8; 4] = [0x17, 0x15, 0x12, 255]; // manifest background_color
const PAPER: [u8; 4] = [0xf6, 0xf5, 0xf2, 255]; // screen/stand on dark
const BARS: [[u8; 4]; 3] = [
    [0x2a, 0x6b, 0x77, 255], // --treasures
    [0xab, 0x78, 0x00, 255], // --ministry / --gold
    [0x94, 0x29, 0x24, 255], // --life / --wine
];

/// Rounded rect on the brand 64-grid (x, y, w, h, radius).
fn in_rr(gx: f32, gy: f32, r: (f32, f32, f32, f32, f32)) -> bool {
    let (x, y, w, h, rad) = r;
    let cx = gx.clamp(x + rad, x + w - rad);
    let cy = gy.clamp(y + rad, y + h - rad);
    (gx - cx).hypot(gy - cy) <= rad
}

/// Logo B shapes in draw order: paper screen, section stripes, stand.
fn logo_pixel(gx: f32, gy: f32) -> Option<[u8; 4]> {
    if in_rr(gx, gy, (25.0, 50.0, 14.0, 4.0, 2.0)) {
        return Some(PAPER);
    }
    for (i, (y, w)) in [(17.0, 34.0), (27.0, 24.0), (37.0, 29.0)].iter().enumerate() {
        if in_rr(gx, gy, (15.0, *y, *w, 6.0, 3.0)) {
            return Some(BARS[i]);
        }
    }
    if in_rr(gx, gy, (7.0, 10.0, 50.0, 36.0, 7.0)) {
        return Some(PAPER);
    }
    None
}

/// Draw at 4x and box-downsample for antialiased edges.
fn render(size: u32, maskable: bool) -> Vec<u8> {
    let ss = 4u32;
    let n = size * ss;
    // Maskable icons get cropped to a circle/squircle: full-bleed ground
    // and the logo inside the central safe zone. "Any" icons get rounded
    // corners with transparency outside.
    let (inset, radius) = if maskable { (0.20, 0.0) } else { (0.08, 0.20) };
    let scale = (1.0 - 2.0 * inset) / 64.0;
    let mut big = image::RgbaImage::new(n, n);
    for y in 0..n {
        for x in 0..n {
            let (u, v) = (x as f32 / n as f32, y as f32 / n as f32);
            let mut px = if maskable { BG } else { [0, 0, 0, 0] };
            if !maskable {
                let cx = u.clamp(radius, 1.0 - radius);
                let cy = v.clamp(radius, 1.0 - radius);
                if (u - cx).hypot(v - cy) <= radius {
                    px = BG;
                }
            }
            let (gx, gy) = ((u - inset) / scale, (v - inset) / scale);
            if let Some(c) = logo_pixel(gx, gy) {
                px = c;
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

/// /favicon.ico: same logo B as PNG (browsers accept it; no binary .ico
/// travels in the snapshot push).
pub async fn favicon() -> axum::response::Response {
    static FAVICON: OnceLock<Vec<u8>> = OnceLock::new();
    (
        [(axum::http::header::CONTENT_TYPE, "image/png"),
         (axum::http::header::CACHE_CONTROL, "public, max-age=86400")],
        cached(&FAVICON, 64, false),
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

    #[test]
    fn logo_b_pixels_land_where_the_svg_puts_them() {
        // 192 "any": inset .08, grid scale .84/64. Stripe 1 center is
        // grid (32, 20) -> px (96, 65); screen-only grid (10, 13) is
        // paper; the corner stays transparent, maskable corner is BG.
        let img = image::load_from_memory(&render(192, false)).expect("decode").to_rgba8();
        assert_eq!(img.get_pixel(96, 65).0, [0x2a, 0x6b, 0x77, 255]);
        assert_eq!(img.get_pixel(40, 48).0, [0xf6, 0xf5, 0xf2, 255]);
        assert_eq!(img.get_pixel(0, 0).0[3], 0);
        let mask = image::load_from_memory(&render(512, true)).expect("decode").to_rgba8();
        assert_eq!(mask.get_pixel(0, 0).0, [0x17, 0x15, 0x12, 255]);
        assert_eq!(mask.get_pixel(256, 256).0[3], 255);
    }
}
