//! Windows VERSIONINFO + icon (SignPath prerequisite, free path).
//! Binary .ico cannot travel in the snapshot push, so the icon is drawn
//! here (same bars/palette as packaging/meetingpanel.svg and src/icons.rs)
//! and handed to winresource, which fills FileVersion/ProductVersion from
//! the Cargo package version. Native Windows CI (host == target) embeds
//! it; Linux builds never see the build-dependency.

#[cfg(windows)]
fn pixel(u: f32, v: f32) -> [u8; 4] {
    const BG: [u8; 4] = [0x17, 0x15, 0x12, 255];
    const BARS: [[u8; 4]; 3] = [
        [0x2a, 0x6b, 0x77, 255],
        [0xab, 0x78, 0x00, 255],
        [0x94, 0x29, 0x24, 255],
    ];
    let (inset, radius, bar_w) = (0.22f32, 0.20f32, 0.13f32);
    let gap = (1.0 - 2.0 * inset - 3.0 * bar_w) / 2.0;
    let (top, bottom) = (inset, 1.0 - inset);
    let cx = u.clamp(radius, 1.0 - radius);
    let cy = v.clamp(radius, 1.0 - radius);
    let mut px = if (u - cx).hypot(v - cy) <= radius {
        BG
    } else {
        [0, 0, 0, 0]
    };
    if (top..bottom).contains(&v) {
        for (i, color) in BARS.iter().enumerate() {
            let left = inset + i as f32 * (bar_w + gap);
            let cx = left + bar_w / 2.0;
            let cy = v.clamp(top + bar_w / 2.0, bottom - bar_w / 2.0);
            if (left..left + bar_w).contains(&u) && (u - cx).hypot(v - cy) <= bar_w / 2.0 {
                px = *color;
            }
        }
    }
    px
}

/// Multi-size .ico with 32bpp DIB entries (no PNG encoder needed).
#[cfg(windows)]
fn ico_bytes() -> Vec<u8> {
    let sizes = [16u32, 24, 32, 48, 64, 128, 256];
    let mut images: Vec<Vec<u8>> = Vec::new();
    for size in sizes {
        let mask_row = size.div_ceil(32) * 4;
        let image_size = size * size * 4 + mask_row * size;
        let mut dib = Vec::with_capacity(40 + image_size as usize);
        dib.extend_from_slice(&40u32.to_le_bytes());
        dib.extend_from_slice(&(size as i32).to_le_bytes());
        dib.extend_from_slice(&((2 * size) as i32).to_le_bytes());
        dib.extend_from_slice(&1u16.to_le_bytes());
        dib.extend_from_slice(&32u16.to_le_bytes());
        dib.extend_from_slice(&0u32.to_le_bytes());
        dib.extend_from_slice(&image_size.to_le_bytes());
        dib.extend_from_slice(&[0u8; 16]);
        for y in (0..size).rev() {
            for x in 0..size {
                // 2x2 supersample for antialiased edges.
                let mut acc = [0u32; 4];
                for dy in 0..2 {
                    for dx in 0..2 {
                        let u = (2 * x + dx) as f32 / (2 * size) as f32;
                        let v = (2 * y + dy) as f32 / (2 * size) as f32;
                        let px = pixel(u, v);
                        for (a, c) in acc.iter_mut().zip(px) {
                            *a += c as u32;
                        }
                    }
                }
                let [r, g, b, a] = acc.map(|c| (c / 4) as u8);
                dib.extend_from_slice(&[b, g, r, a]);
            }
        }
        dib.resize(dib.len() + (mask_row * size) as usize, 0);
        images.push(dib);
    }
    let mut ico = Vec::new();
    ico.extend_from_slice(&0u16.to_le_bytes());
    ico.extend_from_slice(&1u16.to_le_bytes());
    ico.extend_from_slice(&(sizes.len() as u16).to_le_bytes());
    let mut offset = 6 + 16 * sizes.len() as u32;
    for (size, image) in sizes.iter().zip(&images) {
        let dim = if *size == 256 { 0 } else { *size as u8 };
        ico.extend_from_slice(&[dim, dim, 0, 0]);
        ico.extend_from_slice(&1u16.to_le_bytes());
        ico.extend_from_slice(&32u16.to_le_bytes());
        ico.extend_from_slice(&(image.len() as u32).to_le_bytes());
        ico.extend_from_slice(&offset.to_le_bytes());
        offset += image.len() as u32;
    }
    for image in images {
        ico.extend_from_slice(&image);
    }
    ico
}

fn main() {
    // Build identity (self-update alpha channel): option_env! in
    // selfupdate.rs must see each Actions run's sha/run id, never a
    // cached binary stamped with the previous run.
    println!("cargo:rerun-if-env-changed=GITHUB_SHA");
    println!("cargo:rerun-if-env-changed=GITHUB_RUN_ID");
    #[cfg(windows)]
    {
        let out = std::path::PathBuf::from(std::env::var("OUT_DIR").expect("OUT_DIR"));
        let icon = out.join("meetingpanel.ico");
        std::fs::write(&icon, ico_bytes()).expect("write icon");
        let mut res = winresource::WindowsResource::new();
        res.set_icon(icon.to_str().expect("icon path"));
        res.compile().expect("embed VERSIONINFO/icon");
    }
}
