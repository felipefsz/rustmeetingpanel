//! Static web assets (embedded HTML/CSS/JS, plus the on-disk `src/web`
//! copy in dev checkouts): gzip + strong ETag + mandatory revalidation.
//!
//! Why `Cache-Control: no-cache` instead of a long `max-age`: asset URLs
//! carry no content hash (`/panel.js` is `/panel.js` in every release), so
//! a timed cache could serve the previous release's JS after a self-update
//! swaps the binary. `no-cache` lets the browser store the body but forces
//! revalidation on every load; the ETag is a strong SHA-256 of the exact
//! bytes (per content-encoding variant), so an unchanged asset answers a
//! tiny 304 and a changed one — including the first load after an update —
//! always answers 200 with the new bytes. Never stale, still ~free.
//!
//! gzip comes from flate2, already in Cargo.lock via zip/png (direct edge
//! only, no new package); brotli is not in the lockfile and was not added.
//! Compressed bodies are computed once per content hash and kept in memory
//! (the whole web tree gzips to a few hundred KB).

use axum::body::Body;
use axum::http::{header, HeaderMap, HeaderValue, StatusCode};
use axum::response::Response;
use sha2::{Digest, Sha256};
use std::borrow::Cow;
use std::collections::HashMap;
use std::io::Write;
use std::sync::{Arc, Mutex, OnceLock};

/// Below this, gzip framing + CPU cost more than the bytes saved.
const MIN_GZIP_BYTES: usize = 1024;
/// Bound the in-memory gzip cache (dev disk edits mint new hashes).
const MAX_CACHED: usize = 128;

pub fn mime_for(path: &str) -> &'static str {
    match path.rsplit('.').next().unwrap_or("") {
        "html" => "text/html; charset=utf-8",
        "css" => "text/css; charset=utf-8",
        "js" => "text/javascript; charset=utf-8",
        "json" => "application/json",
        "webmanifest" => "application/manifest+json",
        "svg" => "image/svg+xml",
        "txt" => "text/plain; charset=utf-8",
        "png" => "image/png",
        "jpg" | "jpeg" => "image/jpeg",
        "woff" => "font/woff",
        "woff2" => "font/woff2",
        "ico" => "image/x-icon",
        _ => "application/octet-stream",
    }
}

/// Text formats only: png/woff2/mp4 etc. are already compressed and
/// re-gzipping them wastes CPU for ~0 bytes (or grows them).
fn compressible(mime: &str) -> bool {
    mime.starts_with("text/")
        || matches!(
            mime,
            "application/json" | "application/manifest+json" | "image/svg+xml"
        )
}

/// Parse Accept-Encoding into (gzip acceptable, identity acceptable),
/// honoring q-values: an explicit `gzip;q=0` wins over `*`, and
/// `identity;q=0` / `*;q=0` (without an explicit identity) refuse plain.
fn accept_encoding(value: Option<&str>) -> (bool, bool) {
    let Some(value) = value else {
        return (false, true);
    };
    let mut gzip: Option<f32> = None;
    let mut identity: Option<f32> = None;
    let mut star: Option<f32> = None;
    for part in value.split(',') {
        let mut pieces = part.split(';');
        let token = pieces.next().unwrap_or("").trim().to_ascii_lowercase();
        let mut q = 1.0f32;
        for param in pieces {
            if let Some(raw) = param.trim().strip_prefix("q=") {
                q = raw.trim().parse().unwrap_or(0.0);
            }
        }
        match token.as_str() {
            "gzip" => gzip = Some(q),
            "identity" => identity = Some(q),
            "*" => star = Some(q),
            _ => {}
        }
    }
    let gzip_ok = gzip.or(star).is_some_and(|q| q > 0.0);
    let identity_ok = match identity {
        Some(q) => q > 0.0,
        // RFC 9110: identity is acceptable unless refused explicitly or
        // via `*;q=0` with no explicit identity entry.
        None => star.is_none_or(|q| q > 0.0),
    };
    (gzip_ok, identity_ok)
}

/// If-None-Match against our strong ETag: `*`, a comma list, and weak
/// `W/` prefixes all match per RFC 9110 weak comparison for GET/HEAD.
fn if_none_match_matches(value: Option<&str>, etag: &str) -> bool {
    let Some(value) = value else { return false };
    value.split(',').any(|candidate| {
        let candidate = candidate.trim();
        candidate == "*" || candidate.strip_prefix("W/").unwrap_or(candidate) == etag
    })
}

fn gzip_cache() -> &'static Mutex<HashMap<String, Arc<Vec<u8>>>> {
    static CACHE: OnceLock<Mutex<HashMap<String, Arc<Vec<u8>>>>> = OnceLock::new();
    CACHE.get_or_init(|| Mutex::new(HashMap::new()))
}

fn gzip_cached(hash: &str, bytes: &[u8]) -> Arc<Vec<u8>> {
    let cache = gzip_cache();
    if let Ok(map) = cache.lock() {
        if let Some(hit) = map.get(hash) {
            return Arc::clone(hit);
        }
    }
    // Static assets: compress once, serve many times. Level 6 is ~2.5x
    // cheaper than best for ~1% more bytes (measured on panel.js), which
    // matters on the weak PC that hosts the meeting.
    let mut encoder = flate2::write::GzEncoder::new(Vec::new(), flate2::Compression::new(6));
    let compressed = encoder
        .write_all(bytes)
        .and_then(|()| encoder.finish())
        .unwrap_or_else(|_| bytes.to_vec());
    let compressed = Arc::new(compressed);
    if let Ok(mut map) = cache.lock() {
        if map.len() >= MAX_CACHED {
            map.clear();
        }
        map.insert(hash.to_string(), Arc::clone(&compressed));
    }
    compressed
}

/// Pre-compress one embedded asset into the gzip cache (boot prewarm on
/// a blocking thread, so the first LAN load does not pay compression on
/// a tokio worker). Returns true when the asset was cacheable.
pub fn warm(bytes: &[u8], mime: &str) -> bool {
    if !compressible(mime) || bytes.len() < MIN_GZIP_BYTES {
        return false;
    }
    let hash: String = Sha256::digest(bytes)
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    gzip_cached(&hash, bytes).len() < bytes.len()
}

#[cfg(test)]
fn cache_contains(bytes: &[u8]) -> bool {
    let hash: String = Sha256::digest(bytes)
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    gzip_cache().lock().is_ok_and(|map| map.contains_key(&hash))
}

/// URL path -> safe relative asset path: percent-decoded, only normal
/// components (`..`, `.`, absolute and backslash forms are refused), so
/// the fallback can join it under `src/web` or look it up embedded.
pub fn rel_path(url_path: &str) -> Option<std::path::PathBuf> {
    let raw = url_path.trim_start_matches('/');
    let mut decoded = Vec::with_capacity(raw.len());
    let bytes = raw.as_bytes();
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' {
            let hex = raw.get(i + 1..i + 3)?;
            decoded.push(u8::from_str_radix(hex, 16).ok()?);
            i += 3;
        } else {
            decoded.push(bytes[i]);
            i += 1;
        }
    }
    let decoded = String::from_utf8(decoded).ok()?;
    if decoded.contains(['\\', '\0']) {
        return None;
    }
    let mut rel = std::path::PathBuf::new();
    for component in std::path::Path::new(&decoded).components() {
        match component {
            std::path::Component::Normal(part) => rel.push(part),
            _ => return None,
        }
    }
    (!rel.as_os_str().is_empty()).then_some(rel)
}

/// Dev-checkout copy of an asset, when it really is a file inside
/// `web_root` (canonical check keeps symlinks from escaping, the same
/// guarantee ServeDir gave before this module took over the fallback).
pub fn disk_file(web_root: &std::path::Path, rel: &std::path::Path) -> Option<std::path::PathBuf> {
    let root = web_root.canonicalize().ok()?;
    let file = root.join(rel).canonicalize().ok()?;
    (file.starts_with(&root) && file.is_file()).then_some(file)
}

/// Serve one static asset. `status` is 200 for real assets (ETag/304/
/// no-cache) and 404 for the not-found page (gzip still applies, but the
/// body is never stored or revalidated into a 304).
pub fn respond(
    bytes: Cow<'static, [u8]>,
    mime: &'static str,
    status: StatusCode,
    headers: &HeaderMap,
) -> Response {
    let header_str = |name: &str| headers.get(name).and_then(|v| v.to_str().ok());
    let (gzip_ok, identity_ok) = accept_encoding(header_str("accept-encoding"));
    let hash: String = Sha256::digest(&bytes)
        .iter()
        .map(|b| format!("{b:02x}"))
        .collect();
    // Revalidation shortcut: a client echoing the gzip ETag proves the
    // compressed variant existed and was smaller, so answer 304 without
    // paying compression on a cold cache (first load after a restart).
    let gzip_candidate = gzip_ok && compressible(mime) && bytes.len() >= MIN_GZIP_BYTES;
    if status == StatusCode::OK && gzip_candidate {
        let etag = format!("\"{hash}-gz\"");
        if if_none_match_matches(header_str("if-none-match"), &etag) {
            let mut response = Response::new(Body::empty());
            *response.status_mut() = StatusCode::NOT_MODIFIED;
            let out = response.headers_mut();
            out.insert(header::CONTENT_TYPE, HeaderValue::from_static(mime));
            out.insert(header::VARY, HeaderValue::from_static("Accept-Encoding"));
            out.insert(header::CACHE_CONTROL, HeaderValue::from_static("no-cache"));
            out.insert(
                header::ETAG,
                HeaderValue::from_str(&etag).expect("hex etag"),
            );
            out.insert(header::CONTENT_ENCODING, HeaderValue::from_static("gzip"));
            return response;
        }
    }
    // A pathological incompressible text file must not grow on the wire:
    // decide the final encoding before minting the variant ETag.
    let compressed = gzip_candidate
        .then(|| gzip_cached(&hash, &bytes))
        .filter(|body| body.len() < bytes.len());
    let use_gzip = compressed.is_some();
    if !use_gzip && !identity_ok {
        let mut response = Response::new(Body::empty());
        *response.status_mut() = StatusCode::NOT_ACCEPTABLE;
        return response;
    }
    // Strong validator per representation: gzip and identity bytes differ,
    // so their ETags must differ too.
    let etag = if use_gzip {
        format!("\"{hash}-gz\"")
    } else {
        format!("\"{hash}\"")
    };

    let mut response = Response::new(Body::empty());
    let out = response.headers_mut();
    out.insert(header::CONTENT_TYPE, HeaderValue::from_static(mime));
    // The representation depends on Accept-Encoding even when we end up
    // serving identity, so caches must key on it.
    out.insert(header::VARY, HeaderValue::from_static("Accept-Encoding"));
    if status == StatusCode::OK {
        out.insert(header::CACHE_CONTROL, HeaderValue::from_static("no-cache"));
        out.insert(
            header::ETAG,
            HeaderValue::from_str(&etag).expect("hex etag"),
        );
    } else {
        out.insert(header::CACHE_CONTROL, HeaderValue::from_static("no-store"));
    }
    if use_gzip {
        out.insert(header::CONTENT_ENCODING, HeaderValue::from_static("gzip"));
    }

    if status == StatusCode::OK && if_none_match_matches(header_str("if-none-match"), &etag) {
        *response.status_mut() = StatusCode::NOT_MODIFIED;
        return response;
    }

    *response.status_mut() = status;
    let body: Vec<u8> = match compressed {
        Some(compressed) => compressed.as_ref().clone(),
        None => bytes.into_owned(),
    };
    response
        .headers_mut()
        .insert(header::CONTENT_LENGTH, HeaderValue::from(body.len()));
    *response.body_mut() = Body::from(body);
    response
}

#[cfg(test)]
mod tests {
    use super::*;
    use axum::body::to_bytes;

    fn headers(pairs: &[(&str, &str)]) -> HeaderMap {
        let mut map = HeaderMap::new();
        for (name, value) in pairs {
            map.insert(
                axum::http::HeaderName::from_bytes(name.as_bytes()).unwrap(),
                HeaderValue::from_str(value).unwrap(),
            );
        }
        map
    }

    fn big_js() -> Cow<'static, [u8]> {
        Cow::Owned(
            "function panel(){return 'meeting';}\n"
                .repeat(200)
                .into_bytes(),
        )
    }

    async fn body_of(response: Response) -> Vec<u8> {
        to_bytes(response.into_body(), usize::MAX)
            .await
            .unwrap()
            .to_vec()
    }

    #[tokio::test]
    async fn gzip_only_when_accepted_and_smaller() {
        let plain = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[]),
        );
        assert_eq!(plain.status(), StatusCode::OK);
        assert!(plain.headers().get(header::CONTENT_ENCODING).is_none());
        assert_eq!(plain.headers()[header::CACHE_CONTROL], "no-cache");
        assert_eq!(plain.headers()[header::VARY], "Accept-Encoding");
        let plain_len = body_of(plain).await.len();

        let gz = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[("accept-encoding", "gzip, deflate, br")]),
        );
        assert_eq!(gz.headers()[header::CONTENT_ENCODING], "gzip");
        let gz_body = body_of(gz).await;
        assert!(
            gz_body.len() < plain_len / 4,
            "{} vs {plain_len}",
            gz_body.len()
        );
        // Real gzip stream that round-trips to the asset.
        let mut decoder = flate2::read::GzDecoder::new(&gz_body[..]);
        let mut round_trip = Vec::new();
        std::io::Read::read_to_end(&mut decoder, &mut round_trip).unwrap();
        assert_eq!(round_trip, big_js().as_ref());
    }

    #[tokio::test]
    async fn cold_304_skips_compression_and_warm_populates() {
        let unique: Cow<'static, [u8]> = Cow::Owned("cold-304-probe ".repeat(300).into_bytes());
        assert!(!cache_contains(&unique));
        let hash: String = Sha256::digest(&unique)
            .iter()
            .map(|b| format!("{b:02x}"))
            .collect();
        let etag = format!("\"{hash}-gz\"");
        let hit = respond(
            unique.clone(),
            mime_for("probe.js"),
            StatusCode::OK,
            &headers(&[("accept-encoding", "gzip"), ("if-none-match", &etag)]),
        );
        assert_eq!(hit.status(), StatusCode::NOT_MODIFIED);
        assert!(!cache_contains(&unique), "304 frio nao pode comprimir");
        assert!(warm(&unique, mime_for("probe.js")));
        assert!(cache_contains(&unique));
        assert!(!warm(b"tiny", mime_for("probe.js")));
        assert!(!warm(&unique, mime_for("probe.png")));
    }

    #[test]
    fn accept_encoding_q_values() {
        assert_eq!(accept_encoding(None), (false, true));
        assert_eq!(accept_encoding(Some("gzip")), (true, true));
        assert_eq!(accept_encoding(Some("br, gzip;q=0")), (false, true));
        assert_eq!(accept_encoding(Some("*")), (true, true));
        assert_eq!(accept_encoding(Some("gzip;q=0, *;q=1")), (false, true));
        assert_eq!(accept_encoding(Some("identity;q=0, gzip")), (true, false));
        assert_eq!(accept_encoding(Some("*;q=0")), (false, false));
        assert_eq!(accept_encoding(Some("*;q=0, identity")), (false, true));
        assert_eq!(accept_encoding(Some("GZIP ; q=0.5")), (true, true));
    }

    #[tokio::test]
    async fn etag_304_and_variant_separation() {
        let first = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[("accept-encoding", "gzip")]),
        );
        let etag = first.headers()[header::ETAG].to_str().unwrap().to_string();
        assert!(etag.ends_with("-gz\""), "{etag}");

        // Revalidation with the same variant: 304, empty body, same headers.
        let revalidated = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[("accept-encoding", "gzip"), ("if-none-match", &etag)]),
        );
        assert_eq!(revalidated.status(), StatusCode::NOT_MODIFIED);
        assert_eq!(revalidated.headers()[header::ETAG], etag.as_str());
        assert_eq!(revalidated.headers()[header::CACHE_CONTROL], "no-cache");
        assert!(body_of(revalidated).await.is_empty());

        // Weak form and `*` also match; a stale (pre-update) ETag does not.
        for candidate in [
            format!("W/{etag}"),
            "*".to_string(),
            format!("\"other\", {etag}"),
        ] {
            let hit = respond(
                big_js(),
                mime_for("panel.js"),
                StatusCode::OK,
                &headers(&[("accept-encoding", "gzip"), ("if-none-match", &candidate)]),
            );
            assert_eq!(hit.status(), StatusCode::NOT_MODIFIED, "{candidate}");
        }
        let stale = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[
                ("accept-encoding", "gzip"),
                ("if-none-match", "\"0000-gz\""),
            ]),
        );
        assert_eq!(stale.status(), StatusCode::OK);

        // Identity variant has a different ETag and does not 304 on the
        // gzip validator (and vice versa).
        let identity = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[]),
        );
        let identity_etag = identity.headers()[header::ETAG]
            .to_str()
            .unwrap()
            .to_string();
        assert_ne!(identity_etag, etag);
        let crossed = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[("if-none-match", &etag)]),
        );
        assert_eq!(crossed.status(), StatusCode::OK);
    }

    #[tokio::test]
    async fn changed_bytes_change_etag() {
        // The self-update guarantee: new binary, new bytes, new ETag, so a
        // stored copy revalidates to 200 instead of serving stale JS.
        let before = respond(big_js(), mime_for("a.js"), StatusCode::OK, &headers(&[]));
        let old_etag = before.headers()[header::ETAG].to_str().unwrap().to_string();
        let mut changed = big_js().into_owned();
        changed.push(b'!');
        let after = respond(
            Cow::Owned(changed),
            mime_for("a.js"),
            StatusCode::OK,
            &headers(&[("if-none-match", &old_etag)]),
        );
        assert_eq!(after.status(), StatusCode::OK);
        assert_ne!(after.headers()[header::ETAG].to_str().unwrap(), old_etag);
    }

    #[tokio::test]
    async fn already_compressed_and_tiny_assets_stay_identity() {
        for name in ["icon.png", "font.woff2", "clip.mp4", "photo.jpg"] {
            let response = respond(
                Cow::Owned(vec![0x89u8; 8192]),
                mime_for(name),
                StatusCode::OK,
                &headers(&[("accept-encoding", "gzip")]),
            );
            assert!(
                response.headers().get(header::CONTENT_ENCODING).is_none(),
                "{name}"
            );
            // Still revalidatable via ETag.
            assert!(response.headers().contains_key(header::ETAG), "{name}");
        }
        let tiny = respond(
            Cow::Borrowed(b"body{color:red}"),
            mime_for("a.css"),
            StatusCode::OK,
            &headers(&[("accept-encoding", "gzip")]),
        );
        assert!(tiny.headers().get(header::CONTENT_ENCODING).is_none());
    }

    #[tokio::test]
    async fn not_found_page_never_304s_or_stores() {
        let page = Cow::Owned("<html>404</html>".repeat(200).into_bytes());
        let response = respond(
            page,
            mime_for("not-found.html"),
            StatusCode::NOT_FOUND,
            &headers(&[("accept-encoding", "gzip"), ("if-none-match", "*")]),
        );
        assert_eq!(response.status(), StatusCode::NOT_FOUND);
        assert_eq!(response.headers()[header::CACHE_CONTROL], "no-store");
        assert!(response.headers().get(header::ETAG).is_none());
        assert_eq!(response.headers()[header::CONTENT_ENCODING], "gzip");
    }

    #[test]
    fn rel_path_refuses_traversal() {
        assert_eq!(
            rel_path("/vendor/plyr/plyr.min.js").unwrap(),
            std::path::PathBuf::from("vendor/plyr/plyr.min.js")
        );
        assert_eq!(
            rel_path("/panel.js").unwrap(),
            std::path::PathBuf::from("panel.js")
        );
        for bad in [
            "/../storage/state.json",
            "/%2e%2e/storage/state.json",
            "/vendor/../../secret",
            "/..\\secret",
            "/",
            "/./panel.js",
            "/panel.js%00.png",
        ] {
            assert!(rel_path(bad).is_none(), "{bad}");
        }
    }

    #[test]
    fn disk_file_stays_inside_web_root() {
        let base = std::env::temp_dir().join(format!("mp-static-{}", std::process::id()));
        let web = base.join("web");
        std::fs::create_dir_all(&web).unwrap();
        std::fs::write(web.join("a.js"), "x").unwrap();
        std::fs::write(base.join("secret.txt"), "s").unwrap();
        assert!(disk_file(&web, std::path::Path::new("a.js")).is_some());
        assert!(disk_file(&web, std::path::Path::new("missing.js")).is_none());
        assert!(disk_file(&web, std::path::Path::new("../secret.txt")).is_none());
        #[cfg(unix)]
        {
            std::os::unix::fs::symlink(base.join("secret.txt"), web.join("link.txt")).unwrap();
            assert!(disk_file(&web, std::path::Path::new("link.txt")).is_none());
        }
        let _ = std::fs::remove_dir_all(&base);
    }

    #[tokio::test]
    async fn identity_refused_without_gzip_is_406() {
        let response = respond(
            big_js(),
            mime_for("panel.js"),
            StatusCode::OK,
            &headers(&[("accept-encoding", "identity;q=0")]),
        );
        assert_eq!(response.status(), StatusCode::NOT_ACCEPTABLE);
    }
}
