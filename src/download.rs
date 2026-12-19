//! Official media download queue (docs/DOWNLOAD-SPEC.md).
//! Sequential, resumable .part (Range) + atomic rename, progress in state.

use crate::AppState;
use serde_json::{json, Value};
use std::{
    path::PathBuf,
    sync::{
        atomic::{AtomicBool, Ordering},
        Arc,
    },
    time::{Duration, Instant},
};
use tokio::io::AsyncWriteExt;

const MAX_BYTES: u64 = 1_610_612_736; // 1.5 GiB
static RUNNING: AtomicBool = AtomicBool::new(false);

/// SHA-1 (small self-contained implementation; avoids a new dependency).
fn sha1_hex(input: &[u8]) -> String {
    let mut h: [u32; 5] = [0x67452301, 0xEFCDAB89, 0x98BADCFE, 0x10325476, 0xC3D2E1F0];
    let bit_len = (input.len() as u64) * 8;
    let mut msg = input.to_vec();
    msg.push(0x80);
    while msg.len() % 64 != 56 {
        msg.push(0);
    }
    msg.extend_from_slice(&bit_len.to_be_bytes());
    for chunk in msg.chunks(64) {
        let mut w = [0u32; 80];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([
                chunk[i * 4],
                chunk[i * 4 + 1],
                chunk[i * 4 + 2],
                chunk[i * 4 + 3],
            ]);
        }
        for i in 16..80 {
            w[i] = (w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16]).rotate_left(1);
        }
        let (mut a, mut b, mut c, mut d, mut e) = (h[0], h[1], h[2], h[3], h[4]);
        for (i, &wi) in w.iter().enumerate() {
            let (f, k) = match i {
                0..=19 => ((b & c) | ((!b) & d), 0x5A827999u32),
                20..=39 => (b ^ c ^ d, 0x6ED9EBA1),
                40..=59 => ((b & c) | (b & d) | (c & d), 0x8F1BBCDC),
                _ => (b ^ c ^ d, 0xCA62C1D6),
            };
            let tmp = a
                .rotate_left(5)
                .wrapping_add(f)
                .wrapping_add(e)
                .wrapping_add(k)
                .wrapping_add(wi);
            e = d;
            d = c;
            c = b.rotate_left(30);
            b = a;
            a = tmp;
        }
        h[0] = h[0].wrapping_add(a);
        h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c);
        h[3] = h[3].wrapping_add(d);
        h[4] = h[4].wrapping_add(e);
    }
    h.iter().map(|x| format!("{x:08x}")).collect()
}

/// Local file name: first 4 bytes of SHA-1(URL path) in hex + sanitized leaf.
/// Query string does not enter the name (parity with PowerShell).
pub fn local_name(url: &str) -> Option<String> {
    let parsed = reqwest::Url::parse(url).ok()?;
    let path = parsed.path();
    let leaf = path.rsplit('/').next().unwrap_or("");
    let ext = leaf.rsplit('.').next().unwrap_or("").to_lowercase();
    if !matches!(ext.as_str(), "mp4" | "m4v" | "webm") {
        return None;
    }
    let safe: String = leaf
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-') {
                c
            } else {
                '_'
            }
        })
        .collect();
    Some(format!("{}-{}", &sha1_hex(path.as_bytes())[..8], safe))
}

fn valid_url(url: &str) -> bool {
    reqwest::Url::parse(url)
        .map(|u| {
            u.scheme() == "https"
                && u.host_str()
                    .map(|host| host == "jw-cdn.org" || host.ends_with(".jw-cdn.org"))
                    .unwrap_or(false)
        })
        .unwrap_or(false)
}

/// Redirect guard, checked right after `send()` before any body byte
/// is read: a download that started on the official CDN must also end
/// there. (Production URLs are pre-filtered by `valid_url` in
/// run_queue; the non-official branch only keeps local test fixtures
/// usable and never weakens the official path.)
fn final_host_ok(original: &str, final_url: &str) -> bool {
    !valid_url(original) || valid_url(final_url)
}

/// Sidecar path: dest + ".json" appended, extension kept
/// (MediaDownload.ps1:183 `"$destination.json"`, e.g. nome.mp4.json).
fn sidecar_path(dest: &std::path::Path) -> PathBuf {
    let mut path = dest.as_os_str().to_owned();
    path.push(".json");
    PathBuf::from(path)
}

/// Get-LocalMediaUrl: /cache URL of a valid local copy, if present.
pub fn local_media_url(root: &std::path::Path, url: &str) -> Option<String> {
    if !valid_url(url) {
        return None;
    }
    let name = local_name(url)?;
    let path = root.join("cache/shared/media").join(&name);
    head_signature_ok(&path).then(|| format!("/cache/shared/media/{name}"))
}

/// Leaf stem without the quality suffix, so a copy downloaded at 720p
/// still matches the same video resolved later at another quality.
/// Only known quality suffixes are stripped: a generic `_NNN` tail is
/// part of the name (`abc_1` and `abc_2` are different videos).
fn media_stem(leaf: &str) -> String {
    const QUALITIES: [&str; 6] = ["1080", "720", "480", "360", "240", "144"];
    let stem = leaf.rsplit_once('.').map(|(s, _)| s).unwrap_or(leaf);
    let stem = stem.strip_suffix('p').unwrap_or(stem);
    match stem.rsplit_once('_') {
        Some((base, tail)) if QUALITIES.contains(&tail) && !base.is_empty() => base.to_string(),
        _ => stem.to_string(),
    }
}

/// Sidecars indexed once (by item id and by source stem) so a refresh
/// with many items does not rescan/reparse the whole media dir per item.
pub struct LocalMediaIndex {
    by_id: std::collections::HashMap<String, String>,
    by_stem: std::collections::HashMap<String, String>,
}

impl LocalMediaIndex {
    pub fn build(root: &std::path::Path) -> Self {
        let dir = root.join("cache/shared/media");
        let mut index = Self {
            by_id: std::collections::HashMap::new(),
            by_stem: std::collections::HashMap::new(),
        };
        for entry in std::fs::read_dir(&dir).into_iter().flatten().flatten() {
            let name = entry.file_name().to_string_lossy().to_string();
            let Some(media_name) = name.strip_suffix(".json") else {
                continue;
            };
            let Ok(text) = std::fs::read_to_string(entry.path()) else {
                continue;
            };
            let Ok(sidecar) = serde_json::from_str::<Value>(&text) else {
                continue;
            };
            if !head_signature_ok(&dir.join(media_name)) {
                continue;
            }
            let local = format!("/cache/shared/media/{media_name}");
            if let Some(id) = sidecar["id"].as_str().filter(|id| !id.is_empty()) {
                index
                    .by_id
                    .entry(id.to_string())
                    .or_insert_with(|| local.clone());
            }
            let source = sidecar["sourceUrl"].as_str().unwrap_or("");
            if let Ok(parsed) = reqwest::Url::parse(source) {
                if let Some(leaf) = parsed.path().rsplit('/').next() {
                    index.by_stem.entry(media_stem(leaf)).or_insert(local);
                }
            }
        }
        index
    }

    /// Local copy for a media item, in preference order: exact file for
    /// any candidate URL (url/canonicalUrl), then a downloaded sidecar
    /// with the same item id, then a sidecar whose source URL is the
    /// same video at another quality. Local always wins over streaming.
    pub fn local_media_for(
        &self,
        root: &std::path::Path,
        candidates: &[&str],
        item_id: &str,
    ) -> Option<String> {
        for url in candidates {
            if let Some(local) = local_media_url(root, url) {
                return Some(local);
            }
        }
        if !item_id.is_empty() {
            if let Some(local) = self.by_id.get(item_id) {
                return Some(local.clone());
            }
        }
        candidates
            .iter()
            .filter_map(|url| reqwest::Url::parse(url).ok())
            .filter_map(|parsed| parsed.path().rsplit('/').next().map(media_stem))
            .find_map(|stem| self.by_stem.get(&stem).cloned())
    }
}

/// One-shot wrapper for single lookups; bulk callers (refresh) build a
/// `LocalMediaIndex` once and reuse it for every item.
pub fn local_media_for(
    root: &std::path::Path,
    candidates: &[&str],
    item_id: &str,
) -> Option<String> {
    LocalMediaIndex::build(root).local_media_for(root, candidates, item_id)
}

fn head_signature_ok(path: &std::path::Path) -> bool {
    use std::io::Read;
    let mut head = [0u8; 16];
    std::fs::File::open(path)
        .and_then(|mut file| file.read(&mut head))
        .map(|read| signature_ok(&head[..read]))
        .unwrap_or(false)
}

fn signature_ok(head: &[u8]) -> bool {
    // MP4/M4V ftyp box or WebM EBML header.
    (head.len() > 8 && &head[4..8] == b"ftyp") || head.starts_with(&[0x1A, 0x45, 0xDF, 0xA3])
}

/// Point-in-time progress. `total`/`speed` are 0 when unknown; the extra
/// fields are additive, the original mediaDownload contract is unchanged.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug)]
struct Snapshot {
    percent: i64,
    eta: i64,
    bytes: u64,
    total: u64,
    speed: u64,
}

/// Continuous queue progress: percent never resets between files and never
/// regresses when the total estimate grows (HEAD missing/wrong, GET length
/// or the actual size on completion revises it). Unknown sizes are
/// estimated by the mean known size; with no known size at all, percent
/// falls back to the finished-file fraction and ETA stays unknown.
/// Speed is an EMA of recent throughput, not the since-start average, so
/// a slowdown/speedup shows in the ETA within seconds.
struct Progress {
    sizes: Vec<Option<u64>>, // HEAD, revised by GET length / actual size
    failed: Vec<bool>,
    done_bytes: u64, // actual bytes of finished files
    finished: usize,
    current: usize,
    current_done: bool,
    written: u64,                    // bytes of the current file so far
    transferred: u64,                // cumulative bytes seen (speed sampling)
    peak: i64,                       // monotonic percent floor
    ema_speed: Option<f64>,          // bytes/s
    last_sample: Option<(f64, u64)>, // (secs, transferred)
}

impl Progress {
    fn new(sizes: Vec<Option<u64>>) -> Self {
        let count = sizes.len();
        Self {
            sizes: sizes.into_iter().map(|s| s.filter(|&n| n > 0)).collect(),
            failed: vec![false; count],
            done_bytes: 0,
            finished: 0,
            current: 0,
            current_done: false,
            written: 0,
            transferred: 0,
            peak: 0,
            ema_speed: None,
            last_sample: None,
        }
    }

    fn begin(&mut self, index: usize, now_secs: f64) {
        self.current = index;
        self.current_done = false;
        self.written = 0;
        // Baseline only once: inter-file gaps then count against speed.
        self.last_sample.get_or_insert((now_secs, self.transferred));
    }

    /// GET Content-Length (or its absence) revises the HEAD estimate.
    fn set_current_len(&mut self, len: Option<u64>) {
        if let Some(len) = len.filter(|&n| n > 0) {
            self.sizes[self.current] = Some(len);
        }
    }

    /// GET latency is not transfer speed: re-baseline when streaming starts.
    fn restart_sampling(&mut self, now_secs: f64) {
        self.last_sample = Some((now_secs, self.transferred));
    }

    /// Bytes already on disk from a resumed .part count toward percent
    /// but were not transferred now: baseline them without feeding the
    /// speed sampler (advance(append_at) spiked speed/ETA on resume).
    fn resume_baseline(&mut self, written: u64) {
        self.written = written;
    }

    fn advance(&mut self, written: u64, now_secs: f64) {
        self.transferred += written.saturating_sub(self.written);
        self.written = written;
        let Some((last_t, last_bytes)) = self.last_sample else {
            self.last_sample = Some((now_secs, self.transferred));
            return;
        };
        let dt = now_secs - last_t;
        if dt < 0.4 {
            return;
        } // sample window; bytes keep accumulating
        let inst = (self.transferred - last_bytes) as f64 / dt;
        // Time-weighted EMA (tau ~2.5 s): one bad window only nudges it.
        let alpha = 1.0 - (-dt / 2.5).exp();
        self.ema_speed = Some(match self.ema_speed {
            Some(ema) => ema + alpha * (inst - ema),
            None => inst,
        });
        self.last_sample = Some((now_secs, self.transferred));
    }

    fn finish_current(&mut self, actual: u64) {
        // advance() is the only speed sampler: bytes never advanced
        // (416 already-complete, resumed prefix) were not transferred
        // in this run and must not spike the next file's speed.
        self.sizes[self.current] = Some(actual).filter(|&n| n > 0);
        self.done_bytes += actual;
        self.current_done = true;
        self.written = 0;
        self.finished += 1;
    }

    fn fail_current(&mut self) {
        // Drop its remaining bytes from the estimate; peak holds percent.
        self.failed[self.current] = true;
        self.current_done = true;
        self.written = 0;
        self.finished += 1;
    }

    /// Estimated queue total, or None when no size is known at all.
    fn total_estimate(&self) -> Option<u64> {
        let (mut sum, mut n) = (0u64, 0u64);
        for (i, size) in self.sizes.iter().enumerate() {
            if !self.failed[i] {
                if let Some(size) = size {
                    sum += size;
                    n += 1;
                }
            }
        }
        let avg = (n > 0).then(|| sum / n);
        let mut total = self.done_bytes;
        let from = if self.current_done {
            self.current + 1
        } else {
            self.current
        };
        for i in from..self.sizes.len() {
            if self.failed[i] {
                continue;
            }
            let size = match self.sizes[i] {
                Some(n) => n,
                None => avg?,
            };
            total += if i == self.current {
                size.max(self.written)
            } else {
                size
            };
        }
        Some(total)
    }

    fn snapshot(&mut self) -> Snapshot {
        let bytes = self.done_bytes + self.written;
        let total = self.total_estimate();
        let raw = match total {
            Some(total) if total > 0 => ((bytes as f64 / total as f64) * 100.0).floor() as i64,
            _ if !self.sizes.is_empty() => (self.finished * 100 / self.sizes.len()) as i64,
            _ => 0,
        };
        self.peak = self.peak.max(raw.min(99));
        let eta = match (total, self.ema_speed) {
            (Some(total), Some(speed)) if speed > 1024.0 && total > bytes => {
                ((total - bytes) as f64 / speed).ceil() as i64
            }
            _ => -1,
        };
        Snapshot {
            percent: self.peak,
            eta,
            bytes,
            total: total.unwrap_or(0),
            speed: self.ema_speed.map(|s| s.round() as u64).unwrap_or(0),
        }
    }
}

async fn set_progress(
    app: &Arc<AppState>,
    status: &str,
    snap: Snapshot,
    index: usize,
    count: usize,
    title: &str,
    message: String,
) {
    let now = crate::clock::now_iso_frac();
    app.store
        .update_quiet(|state| {
            state["mediaDownload"] = json!({
                "status": status, "percent": snap.percent, "etaSeconds": snap.eta,
                "fileIndex": index, "fileCount": count, "title": title,
                "message": message, "updatedAt": now,
                "bytesDownloaded": snap.bytes, "totalBytes": snap.total,
                "bytesPerSecond": snap.speed,
            });
            // Visible change bumps revision (spec); persistence only on finish.
            let revision = state["revision"].as_i64().unwrap_or(0) + 1;
            state["revision"] = json!(revision);
        })
        .await;
}

/// What to do with an existing `.part` given the response to a (possibly
/// ranged) GET. Pure so the drop/resume table is unit-testable.
#[derive(Clone, Copy, PartialEq, Eq, Debug)]
enum ResumePlan {
    /// 206 starting exactly at the .part size: append.
    Append { offset: u64, total: Option<u64> },
    /// 200 (server ignored Range, or fresh download): start over.
    Restart { total: Option<u64> },
    /// 416 and the .part already holds the whole file: finalize as-is.
    AlreadyComplete { total: u64 },
    /// Anything else (4xx/5xx, mismatched Content-Range): fail the item.
    Fail,
}

fn parse_content_range(value: &str) -> Option<(u64, u64, Option<u64>)> {
    // "bytes <start>-<end>/<total|*>"
    let rest = value.trim().strip_prefix("bytes ")?;
    let (range, total) = rest.split_once('/')?;
    let (start, end) = range.split_once('-')?;
    Some((
        start.trim().parse().ok()?,
        end.trim().parse().ok()?,
        if total.trim() == "*" {
            None
        } else {
            Some(total.trim().parse().ok()?)
        },
    ))
}

fn resume_plan(
    status: u16,
    content_range: Option<&str>,
    content_length: Option<u64>,
    offset: u64,
) -> ResumePlan {
    match status {
        200 => ResumePlan::Restart {
            total: content_length,
        },
        206 => match content_range.and_then(parse_content_range) {
            Some((start, end, total))
                if start == offset && end >= start
                // Range must fit inside the announced total, and a
                // Content-Length must describe exactly this range —
                // otherwise the splice would corrupt the file.
                && total.map(|total| end < total).unwrap_or(true)
                && content_length
                    .map(|len| len == end - start + 1)
                    .unwrap_or(true) =>
            {
                let total = total.or_else(|| content_length.map(|len| offset + len));
                ResumePlan::Append { offset, total }
            }
            _ => ResumePlan::Fail,
        },
        416 if offset > 0 => {
            // "bytes */<total>": complete only when .part == total.
            let total = content_range
                .and_then(|v| v.trim().strip_prefix("bytes */"))
                .and_then(|v| v.trim().parse::<u64>().ok());
            match total {
                Some(total) if total == offset => ResumePlan::AlreadyComplete { total },
                _ => ResumePlan::Fail,
            }
        }
        _ => ResumePlan::Fail,
    }
}

/// Existing .part size usable for resume (0 = start fresh). Oversize or
/// unreadable partials are discarded by the caller via Restart.
async fn part_offset(part: &PathBuf) -> u64 {
    tokio::fs::metadata(part)
        .await
        .map(|m| {
            if m.is_file() && m.len() <= MAX_BYTES {
                m.len()
            } else {
                0
            }
        })
        .unwrap_or(0)
}

async fn read_head(path: &PathBuf) -> Vec<u8> {
    use tokio::io::AsyncReadExt;
    let mut head = vec![0u8; 16];
    match tokio::fs::File::open(path).await {
        Ok(mut file) => {
            let read = file.read(&mut head).await.unwrap_or(0);
            head.truncate(read);
            head
        }
        Err(_) => Vec::new(),
    }
}

/// Validator (ETag / Last-Modified) of the response that produced the
/// current `.part`, stored beside it (`<part>.validator`, two
/// `key: value` lines). Sent back as If-Range on resume so a file
/// replaced on the CDN restarts (200) instead of splicing two versions;
/// if the server ignores If-Range, a changed validator on the 206/416
/// still discards the `.part`. No validator from the server = resume
/// relies on the Content-Range checks alone (documented residual).
#[derive(Clone, Default, PartialEq, Eq, Debug)]
struct Validator {
    etag: Option<String>,
    last_modified: Option<String>,
}

fn validator_path(part: &std::path::Path) -> PathBuf {
    let mut path = part.as_os_str().to_owned();
    path.push(".validator");
    PathBuf::from(path)
}

impl Validator {
    fn from_headers(headers: &reqwest::header::HeaderMap) -> Self {
        let get = |name: reqwest::header::HeaderName| {
            headers
                .get(name)
                .and_then(|v| v.to_str().ok())
                .map(str::trim)
                .filter(|v| !v.is_empty())
                .map(str::to_string)
        };
        Self {
            etag: get(reqwest::header::ETAG),
            last_modified: get(reqwest::header::LAST_MODIFIED),
        }
    }
    fn is_empty(&self) -> bool {
        self.etag.is_none() && self.last_modified.is_none()
    }
    /// If-Range value: strong ETag preferred (weak `W/` is not a valid
    /// If-Range validator), else the Last-Modified date.
    fn if_range(&self) -> Option<String> {
        match &self.etag {
            Some(etag) if !etag.starts_with("W/") => Some(etag.clone()),
            _ => self.last_modified.clone(),
        }
    }
    /// True when both sides carry a validator and they disagree.
    fn changed(&self, other: &Validator) -> bool {
        let differs = |a: &Option<String>, b: &Option<String>| match (a, b) {
            (Some(a), Some(b)) => a != b,
            _ => false,
        };
        differs(&self.etag, &other.etag)
            || (self.etag.is_none()
                && other.etag.is_none()
                && differs(&self.last_modified, &other.last_modified))
    }
    fn serialize(&self) -> String {
        let mut out = String::new();
        if let Some(etag) = &self.etag {
            out.push_str(&format!("etag: {etag}\n"));
        }
        if let Some(lm) = &self.last_modified {
            out.push_str(&format!("last-modified: {lm}\n"));
        }
        out
    }
    fn parse(text: &str) -> Self {
        let mut validator = Self::default();
        for line in text.lines() {
            if let Some(v) = line.strip_prefix("etag: ") {
                validator.etag = Some(v.trim().to_string());
            } else if let Some(v) = line.strip_prefix("last-modified: ") {
                validator.last_modified = Some(v.trim().to_string());
            }
        }
        validator
    }
}

async fn read_validator(part: &std::path::Path) -> Validator {
    tokio::fs::read_to_string(validator_path(part))
        .await
        .map(|text| Validator::parse(&text))
        .unwrap_or_default()
}

/// Fetch `url` into `part`, resuming from its current size with Range when
/// possible. Transient failures (network drop, truncated body) KEEP the
/// .part so the queue retry continues where it stopped; only a bad
/// signature / oversize / final-host mismatch discards it (caller decides
/// via `keep_part` in the error). Returns (total bytes, head, final url).
#[derive(Debug)]
struct FetchError {
    message: String,
    keep_part: bool,
}

#[allow(clippy::too_many_arguments)]
async fn fetch_to_part(
    client: &reqwest::Client,
    url: &str,
    part: &PathBuf,
    app: Option<&Arc<AppState>>,
    progress: &mut Progress,
    index: usize,
    count: usize,
    title: &str,
    started: Instant,
) -> Result<(u64, Vec<u8>, String), FetchError> {
    let fail = |message: String, keep_part: bool| FetchError { message, keep_part };
    let offset = part_offset(part).await;
    let stored = if offset > 0 {
        read_validator(part).await
    } else {
        Validator::default()
    };
    let mut request = client.get(url);
    if offset > 0 {
        request = request.header(reqwest::header::RANGE, format!("bytes={offset}-"));
        if let Some(if_range) = stored.if_range() {
            request = request.header(reqwest::header::IF_RANGE, if_range);
        }
    }
    let mut response = request
        .send()
        .await
        .map_err(|e| fail(e.to_string(), offset > 0))?;
    let final_url = response.url().to_string();
    // Redirect off the official CDN: refuse before reading the body.
    if !final_host_ok(url, &final_url) {
        return Err(fail("host final fora do padrão oficial".into(), false));
    }
    let served = Validator::from_headers(response.headers());
    let content_range = response
        .headers()
        .get(reqwest::header::CONTENT_RANGE)
        .and_then(|v| v.to_str().ok())
        .map(str::to_string);
    let plan = resume_plan(
        response.status().as_u16(),
        content_range.as_deref(),
        response.content_length(),
        offset,
    );
    // File replaced on the server and If-Range ignored: appending (or
    // finalizing) would splice two versions. Discard and retry fresh.
    if matches!(
        plan,
        ResumePlan::Append { .. } | ResumePlan::AlreadyComplete { .. }
    ) && stored.changed(&served)
    {
        return Err(fail("arquivo mudou no servidor".into(), false));
    }
    let (append_at, total) = match plan {
        ResumePlan::Append { offset, total } => (offset, total),
        ResumePlan::Restart { total } => (0, total),
        ResumePlan::AlreadyComplete { total } => {
            return Ok((total, read_head(part).await, final_url));
        }
        ResumePlan::Fail => {
            return Err(fail(
                format!("resposta inesperada do servidor ({})", response.status()),
                // A 5xx/429 may heal; a mismatched range or 4xx will not.
                matches!(response.status().as_u16(), 408 | 429)
                    || response.status().is_server_error(),
            ));
        }
    };
    if total.map(|len| len > MAX_BYTES).unwrap_or(false) {
        return Err(fail("arquivo acima do limite".into(), false));
    }
    // Remember this response's validator beside the .part (before
    // streaming, so a drop keeps it); none served = none stored.
    if served.is_empty() {
        let _ = tokio::fs::remove_file(validator_path(part)).await;
    } else {
        let _ = tokio::fs::write(validator_path(part), served.serialize()).await;
    }
    // GET length (when present) supersedes HEAD; absence keeps the estimate.
    progress.set_current_len(total);
    progress.resume_baseline(append_at);
    progress.restart_sampling(started.elapsed().as_secs_f64());
    if let Some(app) = app {
        set_progress(
            app,
            "running",
            progress.snapshot(),
            index,
            count,
            title,
            format!("Baixando mídias ({index} de {count})"),
        )
        .await;
    }
    let mut file = if append_at > 0 {
        tokio::fs::OpenOptions::new().append(true).open(part).await
    } else {
        tokio::fs::File::create(part).await
    }
    .map_err(|e| fail(e.to_string(), append_at > 0))?;
    let mut head = if append_at > 0 {
        read_head(part).await
    } else {
        Vec::new()
    };
    let mut written = append_at;
    let mut last_report = Instant::now();
    let mut last_snap = progress.snapshot();
    loop {
        let chunk = match response.chunk().await {
            Ok(Some(chunk)) => chunk,
            Ok(None) => break,
            // Network fell mid-file: keep .part, retry resumes from here.
            Err(e) => {
                let _ = file.flush().await;
                return Err(fail(e.to_string(), true));
            }
        };
        written += chunk.len() as u64;
        if written > MAX_BYTES {
            return Err(fail("arquivo acima do limite".into(), false));
        }
        // More bytes than the announced total: the .part can no longer
        // be trusted as a prefix of the file. Discard, retry fresh.
        if total.map(|total| written > total).unwrap_or(false) {
            return Err(fail("download maior que o anunciado".into(), false));
        }
        if head.len() < 16 {
            head.extend_from_slice(&chunk[..chunk.len().min(16 - head.len())]);
        }
        file.write_all(&chunk)
            .await
            .map_err(|e| fail(e.to_string(), true))?;
        progress.advance(written, started.elapsed().as_secs_f64());
        // At most every 400 ms, and only on a visible change (percent/ETA),
        // plus a 2 s heartbeat so bytes/speed stay fresh while percent
        // is held at its peak by a growing total estimate.
        if let Some(app) = app {
            let since = last_report.elapsed();
            if since >= Duration::from_millis(400) {
                let snap = progress.snapshot();
                if snap.percent != last_snap.percent
                    || snap.eta != last_snap.eta
                    || since >= Duration::from_secs(2)
                {
                    last_snap = snap;
                    last_report = Instant::now();
                    set_progress(
                        app,
                        "running",
                        snap,
                        index,
                        count,
                        title,
                        format!("Baixando mídias ({index} de {count})"),
                    )
                    .await;
                }
            }
        }
    }
    // tokio::fs::File buffers writes: without flush, drop+rename can
    // publish a file shorter than `written` (observed in resume test).
    file.flush().await.map_err(|e| fail(e.to_string(), true))?;
    drop(file);
    // A clean close short of the announced total is still a truncation:
    // never publish it, keep the .part for the resume retry.
    if let Some(total) = total {
        if written < total {
            return Err(fail("download interrompido antes do fim".into(), true));
        }
    }
    if written == 0 {
        return Err(fail("arquivo vazio".into(), false));
    }
    Ok((written, head, final_url))
}

#[allow(clippy::too_many_arguments)]
async fn download_one(
    client: &reqwest::Client,
    url: &str,
    dest: &PathBuf,
    app: &Arc<AppState>,
    progress: &mut Progress,
    index: usize,
    count: usize,
    title: &str,
    started: Instant,
) -> Result<u64, String> {
    let part = dest.with_extension(format!(
        "{}.part",
        dest.extension().and_then(|e| e.to_str()).unwrap_or("mp4")
    ));
    let (written, head, final_url) = match fetch_to_part(
        client,
        url,
        &part,
        Some(app),
        progress,
        index,
        count,
        title,
        started,
    )
    .await
    {
        Ok(done) => done,
        Err(error) => {
            if !error.keep_part {
                let _ = tokio::fs::remove_file(&part).await;
                let _ = tokio::fs::remove_file(validator_path(&part)).await;
            }
            return Err(error.message);
        }
    };
    if !valid_url(&final_url) {
        let _ = tokio::fs::remove_file(&part).await;
        let _ = tokio::fs::remove_file(validator_path(&part)).await;
        return Err("host final fora do padrão oficial".into());
    }
    if !signature_ok(&head) {
        let _ = tokio::fs::remove_file(&part).await;
        let _ = tokio::fs::remove_file(validator_path(&part)).await;
        return Err("assinatura inválida".into());
    }
    tokio::fs::rename(&part, dest)
        .await
        .map_err(|e| e.to_string())?;
    let _ = tokio::fs::remove_file(validator_path(&part)).await;
    Ok(written)
}

/// settings.mediaDownloadEnabled != false (Update-MediaDownload gate).
fn download_enabled(state: &Value) -> bool {
    state["settings"]["mediaDownloadEnabled"] != json!(false)
}

async fn current_library_items(app: &Arc<AppState>) -> Vec<Value> {
    let snapshot = app.store.snapshot().await;
    if snapshot["meeting"].is_null() || !download_enabled(&snapshot) {
        return Vec::new();
    }
    snapshot["meeting"]["mediaLibrary"]
        .as_array()
        .map(|items| {
            items
                .iter()
                .filter(|item| item["type"] == "video")
                .cloned()
                .collect()
        })
        .unwrap_or_default()
}

/// Enqueue official media items ({id,title,url}); sequential background task.
/// Caller decides when (spec trigger rules live with the tick/integration).
/// Disabled in settings = no-op; a failed queue retries after the spec
/// backoff (120s check + 8min) with the then-current library, like the
/// PowerShell tick re-planning on every pass.
pub async fn enqueue(app: Arc<AppState>, items: Vec<Value>) {
    if RUNNING.swap(true, Ordering::SeqCst) {
        return;
    }
    tokio::spawn(async move {
        let mut items = items;
        loop {
            if !download_enabled(&app.store.snapshot().await) {
                break;
            }
            match run_queue(&app, items).await {
                Ok(()) => break,
                Err(()) => {
                    tokio::time::sleep(Duration::from_secs(120 + 480)).await;
                    items = current_library_items(&app).await;
                    if items.is_empty() {
                        break;
                    }
                }
            }
        }
        RUNNING.store(false, Ordering::SeqCst);
    });
}

async fn run_queue(app: &Arc<AppState>, items: Vec<Value>) -> Result<(), ()> {
    // No total timeout: a large video on a slow link must finish. Only
    // connect and per-read inactivity are bounded (MediaDownload.ps1
    // Timeout/ReadWriteTimeout = 30s each).
    let client = reqwest::Client::builder()
        .connect_timeout(Duration::from_secs(30))
        .read_timeout(Duration::from_secs(30))
        .redirect(reqwest::redirect::Policy::limited(5))
        .user_agent(concat!("MeetingPanel/", env!("CARGO_PKG_VERSION")))
        .build()
        .unwrap_or_default();
    // Plan: valid official video URLs, deduped, skipping valid local copies.
    let dir = app.root.join("cache/shared/media");
    let _ = tokio::fs::create_dir_all(&dir).await;
    let mut seen = std::collections::HashSet::new();
    let mut plan: Vec<(Value, String, PathBuf)> = Vec::new();
    for item in items {
        let url = item["url"].as_str().unwrap_or("").to_string();
        if !valid_url(&url) || !seen.insert(url.to_lowercase()) {
            continue;
        }
        let Some(name) = local_name(&url) else {
            continue;
        };
        let dest = dir.join(&name);
        if head_signature_ok(&dest) {
            continue;
        }
        plan.push((item, url, dest));
    }
    if plan.is_empty() {
        return Ok(());
    }
    // Per-file HEAD sizes for percent/eta; missing/failed HEAD stays
    // unknown and is revised by the GET length or the actual size.
    // Parallel with a small cap so a slow CDN cannot delay the first
    // download by 15 s per file.
    let sizes = head_sizes(&client, &plan).await;
    let count = plan.len();
    let started = Instant::now();
    let mut progress = Progress::new(sizes);
    let mut failed: Vec<String> = Vec::new();
    for (i, (item, url, dest)) in plan.iter().enumerate() {
        let title = item["title"].as_str().unwrap_or("").to_string();
        progress.begin(i, started.elapsed().as_secs_f64());
        set_progress(
            app,
            "running",
            progress.snapshot(),
            i + 1,
            count,
            &title,
            format!("Baixando mídias ({} de {count})", i + 1),
        )
        .await;
        match download_one(
            &client,
            url,
            dest,
            app,
            &mut progress,
            i + 1,
            count,
            &title,
            started,
        )
        .await
        {
            Ok(bytes) => {
                progress.finish_current(bytes);
                let sidecar = json!({
                    "id": item["id"], "title": title, "sourceUrl": url, "bytes": bytes,
                    "downloadedAt": crate::clock::now_iso_frac(),
                });
                let _ = tokio::fs::write(sidecar_path(dest), sidecar.to_string()).await;
            }
            Err(_) => {
                progress.fail_current();
                failed.push(title);
            }
        }
    }
    let snap = Snapshot {
        percent: 100,
        eta: -1,
        speed: 0,
        ..progress.snapshot()
    };
    if failed.is_empty() {
        set_progress(
            app,
            "done",
            snap,
            count,
            count,
            "",
            "Mídias salvas neste computador.".into(),
        )
        .await;
        schedule_idle(app.clone());
        Ok(())
    } else {
        set_progress(
            app,
            "error",
            snap,
            count,
            count,
            "",
            format!("Não foi possível baixar: {}", failed.join(", ")),
        )
        .await;
        schedule_idle(app.clone());
        Err(())
    }
}

const HEAD_CONCURRENCY: usize = 4;

async fn head_sizes(
    client: &reqwest::Client,
    plan: &[(Value, String, PathBuf)],
) -> Vec<Option<u64>> {
    use futures_util::{stream, StreamExt};
    let urls: Vec<String> = plan.iter().map(|(_, url, _)| url.clone()).collect();
    let mut indexed: Vec<(usize, Option<u64>)> = stream::iter(urls.into_iter().enumerate())
        .map(|(i, url)| async move {
            let size = match client
                .head(&url)
                .timeout(Duration::from_secs(5))
                .send()
                .await
            {
                Ok(response)
                    if response.status().is_success() && valid_url(response.url().as_str()) =>
                {
                    response.content_length()
                }
                _ => None,
            };
            (i, size)
        })
        .buffer_unordered(HEAD_CONCURRENCY)
        .collect()
        .await;
    indexed.sort_by_key(|(i, _)| *i);
    indexed.into_iter().map(|(_, size)| size).collect()
}

/// done|error returns to idle after 30s (spec).
fn schedule_idle(app: Arc<AppState>) {
    tokio::spawn(async move {
        tokio::time::sleep(Duration::from_secs(30)).await;
        let snapshot = app.store.snapshot().await;
        if matches!(
            snapshot["mediaDownload"]["status"].as_str(),
            Some("done" | "error")
        ) {
            set_progress(
                &app,
                "idle",
                Snapshot {
                    eta: -1,
                    ..Default::default()
                },
                0,
                0,
                "",
                String::new(),
            )
            .await;
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn local_name_matches_spec() {
        // SHA-1("/path/file.mp4") first 4 bytes in hex + leaf; query ignored.
        let name = local_name("https://b.jw-cdn.org/path/file.mp4?x=1").unwrap();
        assert_eq!(
            name,
            format!("{}-file.mp4", &sha1_hex(b"/path/file.mp4")[..8])
        );
        assert_eq!(name.len(), 8 + 1 + "file.mp4".len());
        assert!(local_name("https://b.jw-cdn.org/a/b.png").is_none());
    }

    #[test]
    fn sidecar_appends_json() {
        assert_eq!(
            sidecar_path(std::path::Path::new("/cache/ab-file.mp4")),
            PathBuf::from("/cache/ab-file.mp4.json")
        );
    }

    #[test]
    fn sha1_known_vector() {
        assert_eq!(sha1_hex(b"abc"), "a9993e364706816aba3e25717850c26c9cd0d89d");
    }

    #[test]
    fn local_copy_and_enabled_gate() {
        let root = std::env::temp_dir().join(format!("mp-dl-{}", std::process::id()));
        let dir = root.join("cache/shared/media");
        std::fs::create_dir_all(&dir).unwrap();
        let url = "https://b.jw-cdn.org/path/file.mp4";
        assert!(local_media_url(&root, url).is_none());
        let name = local_name(url).unwrap();
        std::fs::write(dir.join(&name), b"\0\0\0\x18ftypmp42rest").unwrap();
        assert_eq!(
            local_media_url(&root, url).as_deref(),
            Some(format!("/cache/shared/media/{name}").as_str())
        );
        std::fs::write(dir.join(&name), b"not a video at all").unwrap();
        assert!(local_media_url(&root, url).is_none());
        let _ = std::fs::remove_dir_all(&root);
        assert!(download_enabled(&json!({})));
        assert!(!download_enabled(
            &json!({"settings": {"mediaDownloadEnabled": false}})
        ));
    }

    #[test]
    fn local_copy_wins_across_quality_and_by_id() {
        let root = std::env::temp_dir().join(format!("mp-dl2-{}", std::process::id()));
        let dir = root.join("cache/shared/media");
        std::fs::create_dir_all(&dir).unwrap();
        // Downloaded at 720p; later resolved at 480p (different path).
        let downloaded = "https://b.jw-cdn.org/path/song_49_720p.mp4";
        let name = local_name(downloaded).unwrap();
        std::fs::write(dir.join(&name), b"\0\0\0\x18ftypmp42rest").unwrap();
        std::fs::write(
            dir.join(format!("{name}.json")),
            json!({
                "id": "official-song:0:49", "title": "Cântico 49",
                "sourceUrl": downloaded,
            })
            .to_string(),
        )
        .unwrap();
        let resolved_480 = "https://b.jw-cdn.org/path/song_49_480p.mp4";
        assert_eq!(
            local_media_for(&root, &[resolved_480], "").as_deref(),
            Some(format!("/cache/shared/media/{name}").as_str())
        );
        assert_eq!(
            local_media_for(
                &root,
                &["https://b.jw-cdn.org/other/x.mp4"],
                "official-song:0:49"
            )
            .as_deref(),
            Some(format!("/cache/shared/media/{name}").as_str())
        );
        assert!(
            local_media_for(&root, &["https://b.jw-cdn.org/path/song_50_480p.mp4"], "").is_none()
        );
        let _ = std::fs::remove_dir_all(&root);
    }

    #[test]
    fn media_stem_only_strips_known_qualities() {
        assert_eq!(media_stem("song_49_720p.mp4"), "song_49");
        assert_eq!(media_stem("song_49_480.mp4"), "song_49");
        // Generic numeric tails are part of the name: no collision.
        assert_eq!(media_stem("abc_1.mp4"), "abc_1");
        assert_eq!(media_stem("abc_2.mp4"), "abc_2");
        assert_ne!(media_stem("abc_1.mp4"), media_stem("abc_2.mp4"));
    }

    #[test]
    fn host_validation() {
        assert!(valid_url("https://b.jw-cdn.org/x.mp4"));
        assert!(!valid_url("https://eviljw-cdn.org/x.mp4"));
        assert!(!valid_url("http://b.jw-cdn.org/x.mp4"));
    }

    #[test]
    fn percent_continuous_between_files() {
        let mut p = Progress::new(vec![Some(100), Some(100)]);
        p.begin(0, 0.0);
        p.advance(50, 1.0);
        assert_eq!(p.snapshot().percent, 25);
        p.advance(100, 2.0);
        p.finish_current(100);
        p.begin(1, 2.0);
        let snap = p.snapshot(); // start of file 2: not reset to 0
        assert_eq!((snap.percent, snap.bytes, snap.total), (50, 100, 200));
        p.advance(50, 3.0);
        assert_eq!(p.snapshot().percent, 75);
        p.advance(100, 4.0);
        assert_eq!(p.snapshot().percent, 99); // capped while running
        p.finish_current(100);
        assert_eq!(p.snapshot().total, 200); // no double-count of last file
    }

    #[test]
    fn unknown_head_revised_by_get_and_completion() {
        let mut p = Progress::new(vec![None, None]);
        p.begin(0, 0.0);
        let snap = p.snapshot();
        assert_eq!((snap.percent, snap.total, snap.eta), (0, 0, -1));
        p.set_current_len(Some(100)); // GET reveals file 1; file 2 estimated
        assert_eq!(p.snapshot().total, 200);
        p.advance(50, 1.0);
        assert_eq!(p.snapshot().percent, 25);
        p.advance(100, 2.0);
        p.finish_current(100);
        p.begin(1, 2.0);
        assert_eq!(p.snapshot().percent, 50);
        p.set_current_len(Some(300)); // total grows 200 -> 400: no regression
        let snap = p.snapshot();
        assert_eq!((snap.percent, snap.total), (50, 400));
        p.advance(150, 3.0); // raw 62 now passes the held peak
        assert_eq!(p.snapshot().percent, 62);
    }

    #[test]
    fn no_lengths_at_all_uses_file_fraction_then_actual() {
        let mut p = Progress::new(vec![None, None]);
        p.begin(0, 0.0);
        p.set_current_len(None);
        p.advance(500, 1.0);
        let snap = p.snapshot();
        assert_eq!(
            (snap.percent, snap.bytes, snap.total, snap.eta),
            (0, 500, 0, -1)
        );
        p.finish_current(500); // actual size seeds the estimate for file 2
        p.begin(1, 1.0);
        let snap = p.snapshot();
        assert_eq!((snap.percent, snap.total), (50, 1000));
        p.advance(250, 2.0);
        assert_eq!(p.snapshot().percent, 75);
    }

    #[test]
    fn head_mismatch_and_overrun_adjust_total() {
        let mut p = Progress::new(vec![Some(100), Some(100)]);
        p.begin(0, 0.0);
        p.set_current_len(Some(300)); // GET supersedes HEAD
        assert_eq!(p.snapshot().total, 400);
        p.advance(300, 1.0);
        p.finish_current(320); // actual supersedes GET
        p.begin(1, 1.0);
        assert_eq!(p.snapshot().total, 420);

        let mut p = Progress::new(vec![Some(100)]);
        p.begin(0, 0.0);
        p.advance(150, 1.0); // more bytes than announced
        let snap = p.snapshot();
        assert_eq!((snap.percent, snap.total, snap.eta), (99, 150, -1));
    }

    #[test]
    fn failure_drops_remaining_without_regressing() {
        let mut p = Progress::new(vec![Some(100), Some(100)]);
        p.begin(0, 0.0);
        p.advance(90, 1.0);
        assert_eq!(p.snapshot().percent, 45);
        p.fail_current();
        p.begin(1, 1.0);
        let snap = p.snapshot();
        assert_eq!((snap.percent, snap.bytes, snap.total), (45, 0, 100));
        p.advance(60, 2.0);
        assert_eq!(p.snapshot().percent, 60);
    }

    #[test]
    fn eta_from_recent_ema_not_since_start_average() {
        let mut p = Progress::new(vec![Some(10_000_000)]);
        p.begin(0, 0.0);
        p.advance(500_000, 1.0); // first sample: 500 kB/s
        let snap = p.snapshot();
        assert_eq!(snap.speed, 500_000);
        assert_eq!(snap.eta, 19); // ceil(9.5 MB / 500 kB/s)
                                  // Link collapses to 10 kB/s: EMA follows recent throughput down,
                                  // smoothly (one window does not crash it to the instant rate).
        p.advance(510_000, 2.0);
        let speed = p.snapshot().speed;
        assert!(speed < 500_000 && speed > 10_000, "speed={speed}");
        for t in 3..=8 {
            p.advance(500_000 + (t as u64 - 1) * 10_000, t as f64);
        }
        let snap = p.snapshot();
        let since_start = snap.bytes / 8; // distorted average: ~71 kB/s
        assert!(
            snap.speed < since_start,
            "ema={} avg={since_start}",
            snap.speed
        );
        assert!(snap.eta > ((snap.total - snap.bytes) / since_start) as i64);
    }

    #[test]
    fn resume_plan_table() {
        // Fresh / server ignores Range: restart, never append duplicates.
        assert_eq!(
            resume_plan(200, None, Some(100), 0),
            ResumePlan::Restart { total: Some(100) }
        );
        assert_eq!(
            resume_plan(200, None, Some(100), 40),
            ResumePlan::Restart { total: Some(100) }
        );
        // Proper 206 at the .part size appends; total from Content-Range.
        assert_eq!(
            resume_plan(206, Some("bytes 40-99/100"), Some(60), 40),
            ResumePlan::Append {
                offset: 40,
                total: Some(100)
            }
        );
        assert_eq!(
            resume_plan(206, Some("bytes 40-99/*"), Some(60), 40),
            ResumePlan::Append {
                offset: 40,
                total: Some(100)
            }
        );
        // Mismatched/garbled range must not splice two files together.
        assert_eq!(
            resume_plan(206, Some("bytes 0-99/100"), Some(100), 40),
            ResumePlan::Fail
        );
        assert_eq!(resume_plan(206, None, Some(60), 40), ResumePlan::Fail);
        assert_eq!(
            resume_plan(206, Some("bytes x-y/z"), None, 40),
            ResumePlan::Fail
        );
        // 416 only finalizes when .part already holds every byte.
        assert_eq!(
            resume_plan(416, Some("bytes */100"), None, 100),
            ResumePlan::AlreadyComplete { total: 100 }
        );
        assert_eq!(
            resume_plan(416, Some("bytes */100"), None, 40),
            ResumePlan::Fail
        );
        assert_eq!(resume_plan(404, None, None, 0), ResumePlan::Fail);
        assert_eq!(resume_plan(503, None, None, 40), ResumePlan::Fail);
        // Content-Range past the total, or Content-Length describing a
        // different span than the range: never splice.
        assert_eq!(
            resume_plan(206, Some("bytes 40-120/100"), Some(81), 40),
            ResumePlan::Fail
        );
        assert_eq!(
            resume_plan(206, Some("bytes 40-99/100"), Some(80), 40),
            ResumePlan::Fail
        );
        assert_eq!(
            resume_plan(206, Some("bytes 100-100/100"), Some(1), 100),
            ResumePlan::Fail
        );
        // No Content-Length (chunked): range alone still appends; the
        // streaming written>total guard bounds the body.
        assert_eq!(
            resume_plan(206, Some("bytes 40-99/100"), None, 40),
            ResumePlan::Append {
                offset: 40,
                total: Some(100)
            }
        );
    }

    #[test]
    fn final_host_and_validator_rules() {
        // Official start must end official; redirect off-CDN refused.
        assert!(final_host_ok(
            "https://b.jw-cdn.org/x.mp4",
            "https://cdn.jw-cdn.org/x.mp4"
        ));
        assert!(!final_host_ok(
            "https://b.jw-cdn.org/x.mp4",
            "https://evil.example/x.mp4"
        ));
        assert!(!final_host_ok(
            "https://b.jw-cdn.org/x.mp4",
            "http://b.jw-cdn.org/x.mp4"
        ));
        // If-Range: strong ETag wins, weak falls back to the date.
        let strong = Validator {
            etag: Some("\"v1\"".into()),
            last_modified: Some("Wed, 01 Jan 2025 00:00:00 GMT".into()),
        };
        assert_eq!(strong.if_range().as_deref(), Some("\"v1\""));
        let weak = Validator {
            etag: Some("W/\"v1\"".into()),
            last_modified: strong.last_modified.clone(),
        };
        assert_eq!(weak.if_range(), strong.last_modified);
        // Changed detection only when both sides carry a validator.
        let v2 = Validator {
            etag: Some("\"v2\"".into()),
            last_modified: None,
        };
        assert!(strong.changed(&v2));
        assert!(!strong.changed(&strong.clone()));
        assert!(!strong.changed(&Validator::default()));
        assert!(!Validator::default().changed(&v2));
        // Sidecar round-trip.
        assert_eq!(Validator::parse(&strong.serialize()), strong);
        assert_eq!(
            validator_path(std::path::Path::new("a.mp4.part")),
            PathBuf::from("a.mp4.part.validator")
        );
    }

    #[test]
    fn resume_baseline_does_not_spike_speed() {
        let mut p = Progress::new(vec![Some(1_000_000)]);
        p.begin(0, 0.0);
        p.resume_baseline(900_000); // .part from a previous run
        p.restart_sampling(0.0);
        p.advance(910_000, 1.0); // 10 kB actually transferred in 1 s
        let snap = p.snapshot();
        assert_eq!(snap.bytes, 910_000);
        assert!(
            snap.speed < 50_000,
            "speed={} (resumed bytes leaked in)",
            snap.speed
        );
        // 416 already-complete finish must not spike the next file.
        let mut p = Progress::new(vec![Some(500_000), Some(500_000)]);
        p.begin(0, 0.0);
        p.finish_current(500_000);
        p.begin(1, 0.0);
        p.restart_sampling(0.0);
        p.advance(10_000, 1.0);
        assert!(p.snapshot().speed < 50_000, "speed={}", p.snapshot().speed);
    }

    /// Local HTTP fixture: first GET drops mid-body, retry must send
    /// Range and append; a Range-ignoring 200 restarts instead of
    /// duplicating; 416 with a complete .part finalizes without a body.
    #[tokio::test]
    async fn download_resumes_after_drop() {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        let mut fixture = b"\0\0\0\x18ftypmp42".to_vec();
        fixture.extend((0..100_000u32).map(|i| (i % 251) as u8));
        let total = fixture.len();
        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let served = fixture.clone();
        let server = tokio::spawn(async move {
            let mut ranges: Vec<String> = Vec::new();
            let mut if_ranges: Vec<String> = Vec::new();
            for attempt in 0..6 {
                let (mut socket, _) = listener.accept().await.unwrap();
                let mut request = Vec::new();
                let mut buf = [0u8; 1024];
                while !request.windows(4).any(|w| w == b"\r\n\r\n") {
                    let read = socket.read(&mut buf).await.unwrap();
                    if read == 0 {
                        break;
                    }
                    request.extend_from_slice(&buf[..read]);
                }
                let text = String::from_utf8_lossy(&request).to_lowercase();
                let range = text
                    .lines()
                    .find(|l| l.starts_with("range:"))
                    .map(|l| l.trim().to_string())
                    .unwrap_or_default();
                ranges.push(range.clone());
                if_ranges.push(
                    text.lines()
                        .find(|l| l.starts_with("if-range:"))
                        .map(|l| l.trim().to_string())
                        .unwrap_or_default(),
                );
                match attempt {
                    // Drop after 40% despite the full Content-Length.
                    0 => {
                        let head = format!("HTTP/1.1 200 OK\r\nContent-Length: {total}\r\nETag: \"v1\"\r\nConnection: close\r\n\r\n");
                        socket.write_all(head.as_bytes()).await.unwrap();
                        socket.write_all(&served[..total * 2 / 5]).await.unwrap();
                    }
                    // Honor Range with the remainder.
                    1 => {
                        let offset: usize = range
                            .trim_start_matches("range: bytes=")
                            .trim_end_matches('-')
                            .parse()
                            .unwrap();
                        let head = format!("HTTP/1.1 206 Partial Content\r\nContent-Length: {}\r\nContent-Range: bytes {offset}-{}/{total}\r\nETag: \"v1\"\r\nConnection: close\r\n\r\n",
                            total - offset, total - 1);
                        socket.write_all(head.as_bytes()).await.unwrap();
                        socket.write_all(&served[offset..]).await.unwrap();
                    }
                    // Ignore Range: full 200 again.
                    2 => {
                        let head = format!("HTTP/1.1 200 OK\r\nContent-Length: {total}\r\nConnection: close\r\n\r\n");
                        socket.write_all(head.as_bytes()).await.unwrap();
                        socket.write_all(&served).await.unwrap();
                    }
                    // Already complete.
                    3 => {
                        let head = format!("HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{total}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n");
                        socket.write_all(head.as_bytes()).await.unwrap();
                    }
                    // File replaced, If-Range ignored: 206 with a new ETag.
                    4 => {
                        let offset: usize = range
                            .trim_start_matches("range: bytes=")
                            .trim_end_matches('-')
                            .parse()
                            .unwrap();
                        let head = format!("HTTP/1.1 206 Partial Content\r\nContent-Length: {}\r\nContent-Range: bytes {offset}-{}/{total}\r\nETag: \"v2\"\r\nConnection: close\r\n\r\n",
                            total - offset, total - 1);
                        socket.write_all(head.as_bytes()).await.unwrap();
                        socket.write_all(&served[offset..]).await.unwrap();
                    }
                    // Chunked body longer than the Content-Range total.
                    _ => {
                        let offset: usize = range
                            .trim_start_matches("range: bytes=")
                            .trim_end_matches('-')
                            .parse()
                            .unwrap();
                        let head = format!("HTTP/1.1 206 Partial Content\r\nContent-Range: bytes {offset}-{}/{total}\r\nTransfer-Encoding: chunked\r\nConnection: close\r\n\r\n",
                            total - 1);
                        socket.write_all(head.as_bytes()).await.unwrap();
                        let body = &served[offset..];
                        let chunk = format!("{:x}\r\n", body.len() + 10);
                        socket.write_all(chunk.as_bytes()).await.unwrap();
                        socket.write_all(body).await.unwrap();
                        socket.write_all(b"0123456789\r\n0\r\n\r\n").await.unwrap();
                    }
                }
                let _ = socket.shutdown().await;
            }
            (ranges, if_ranges)
        });
        let dir = std::env::temp_dir().join(format!("mp-resume-{}", std::process::id()));
        std::fs::create_dir_all(&dir).unwrap();
        let part = dir.join("video.mp4.part");
        let _ = std::fs::remove_file(&part);
        let client = reqwest::Client::builder().build().unwrap();
        let url = format!("http://{addr}/video.mp4");
        let mut progress = Progress::new(vec![None]);
        progress.begin(0, 0.0);
        async fn fetch(
            client: &reqwest::Client,
            url: &str,
            part: &PathBuf,
            progress: &mut Progress,
        ) -> Result<(u64, Vec<u8>, String), FetchError> {
            fetch_to_part(client, url, part, None, progress, 1, 1, "t", Instant::now()).await
        }
        // 1) Connection drops: error, .part kept at the dropped size.
        let error = fetch(&client, &url, &part, &mut progress)
            .await
            .expect_err("drop must fail");
        assert!(error.keep_part, "{}", error.message);
        // RST may discard in-flight bytes: resume from whatever landed.
        let landed = std::fs::metadata(&part).unwrap().len() as usize;
        assert!(landed > 0 && landed < total, "landed={landed}");
        // 2) Retry resumes and completes byte-identical.
        let (written, head, _) = fetch(&client, &url, &part, &mut progress)
            .await
            .expect("resume");
        assert_eq!(written as usize, total);
        assert!(signature_ok(&head));
        let got = std::fs::read(&part).unwrap();
        assert!(
            got == fixture,
            "len {} vs {}, first diff {:?}",
            got.len(),
            fixture.len(),
            got.iter().zip(&fixture).position(|(a, b)| a != b)
        );
        // 3) Range ignored (200): truncate+restart, no duplicated prefix.
        std::fs::write(&part, &fixture[..1000]).unwrap();
        let (written, _, _) = fetch(&client, &url, &part, &mut progress)
            .await
            .expect("restart");
        assert_eq!(written as usize, total);
        let got = std::fs::read(&part).unwrap();
        assert!(
            got == fixture,
            "len {} vs {}, first diff {:?}",
            got.len(),
            fixture.len(),
            got.iter().zip(&fixture).position(|(a, b)| a != b)
        );
        // 4) Complete .part + 416: finalize as-is.
        let (written, head, _) = fetch(&client, &url, &part, &mut progress)
            .await
            .expect("416 complete");
        assert_eq!(written as usize, total);
        assert!(signature_ok(&head));
        // 5) Validator changed under an ignored If-Range: discard .part.
        std::fs::write(&part, &fixture[..1000]).unwrap();
        std::fs::write(validator_path(&part), "etag: \"v1\"\n").unwrap();
        let error = fetch(&client, &url, &part, &mut progress)
            .await
            .expect_err("changed etag must fail");
        assert!(!error.keep_part, "{}", error.message);
        // 6) Body longer than the announced total: discard, never publish.
        std::fs::write(&part, &fixture[..1000]).unwrap();
        let _ = std::fs::remove_file(validator_path(&part));
        let error = fetch(&client, &url, &part, &mut progress)
            .await
            .expect_err("overrun must fail");
        assert!(!error.keep_part, "{}", error.message);
        let (ranges, if_ranges) = server.await.unwrap();
        assert_eq!(ranges[0], "");
        assert_eq!(ranges[1], format!("range: bytes={landed}-"));
        assert_eq!(if_ranges[1], "if-range: \"v1\"");
        assert_eq!(ranges[2], "range: bytes=1000-");
        assert_eq!(ranges[3], format!("range: bytes={total}-"));
        assert_eq!(if_ranges[4], "if-range: \"v1\"");
        let _ = std::fs::remove_dir_all(&dir);
    }
}
