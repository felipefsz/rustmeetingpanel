//! Official media download queue (docs/DOWNLOAD-SPEC.md).
//! Sequential, no resume, .part + atomic rename, progress in state.

use crate::AppState;
use serde_json::{json, Value};
use std::{path::PathBuf, sync::{atomic::{AtomicBool, Ordering}, Arc}, time::{Duration, Instant}};
use tokio::io::AsyncWriteExt;

const MAX_BYTES: u64 = 1_610_612_736; // 1.5 GiB
static RUNNING: AtomicBool = AtomicBool::new(false);

/// SHA-1 (small self-contained implementation; avoids a new dependency).
fn sha1_hex(input: &[u8]) -> String {
    let mut h: [u32; 5] = [0x67452301, 0xEFCDAB89, 0x98BADCFE, 0x10325476, 0xC3D2E1F0];
    let bit_len = (input.len() as u64) * 8;
    let mut msg = input.to_vec();
    msg.push(0x80);
    while msg.len() % 64 != 56 { msg.push(0); }
    msg.extend_from_slice(&bit_len.to_be_bytes());
    for chunk in msg.chunks(64) {
        let mut w = [0u32; 80];
        for i in 0..16 {
            w[i] = u32::from_be_bytes([chunk[i * 4], chunk[i * 4 + 1], chunk[i * 4 + 2], chunk[i * 4 + 3]]);
        }
        for i in 16..80 { w[i] = (w[i - 3] ^ w[i - 8] ^ w[i - 14] ^ w[i - 16]).rotate_left(1); }
        let (mut a, mut b, mut c, mut d, mut e) = (h[0], h[1], h[2], h[3], h[4]);
        for (i, &wi) in w.iter().enumerate() {
            let (f, k) = match i {
                0..=19 => ((b & c) | ((!b) & d), 0x5A827999u32),
                20..=39 => (b ^ c ^ d, 0x6ED9EBA1),
                40..=59 => ((b & c) | (b & d) | (c & d), 0x8F1BBCDC),
                _ => (b ^ c ^ d, 0xCA62C1D6),
            };
            let tmp = a.rotate_left(5).wrapping_add(f).wrapping_add(e).wrapping_add(k).wrapping_add(wi);
            e = d; d = c; c = b.rotate_left(30); b = a; a = tmp;
        }
        h[0] = h[0].wrapping_add(a); h[1] = h[1].wrapping_add(b);
        h[2] = h[2].wrapping_add(c); h[3] = h[3].wrapping_add(d); h[4] = h[4].wrapping_add(e);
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
    if !matches!(ext.as_str(), "mp4" | "m4v" | "webm") { return None; }
    let safe: String = leaf.chars()
        .map(|c| if c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '-') { c } else { '_' })
        .collect();
    Some(format!("{}-{}", &sha1_hex(path.as_bytes())[..8], safe))
}

fn valid_url(url: &str) -> bool {
    reqwest::Url::parse(url).map(|u| {
        u.scheme() == "https"
            && u.host_str().map(|host| host == "jw-cdn.org" || host.ends_with(".jw-cdn.org")).unwrap_or(false)
    }).unwrap_or(false)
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
    if !valid_url(url) { return None; }
    let name = local_name(url)?;
    let path = root.join("cache/shared/media").join(&name);
    head_signature_ok(&path).then(|| format!("/cache/shared/media/{name}"))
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
    (head.len() > 8 && &head[4..8] == b"ftyp")
        || head.starts_with(&[0x1A, 0x45, 0xDF, 0xA3])
}

/// Point-in-time progress. `total`/`speed` are 0 when unknown; the extra
/// fields are additive, the original mediaDownload contract is unchanged.
#[derive(Clone, Copy, Default, PartialEq, Eq, Debug)]
struct Snapshot { percent: i64, eta: i64, bytes: u64, total: u64, speed: u64 }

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
    done_bytes: u64,         // actual bytes of finished files
    finished: usize,
    current: usize,
    current_done: bool,
    written: u64,            // bytes of the current file so far
    transferred: u64,        // cumulative bytes seen (speed sampling)
    peak: i64,               // monotonic percent floor
    ema_speed: Option<f64>,  // bytes/s
    last_sample: Option<(f64, u64)>, // (secs, transferred)
}

impl Progress {
    fn new(sizes: Vec<Option<u64>>) -> Self {
        let count = sizes.len();
        Self { sizes: sizes.into_iter().map(|s| s.filter(|&n| n > 0)).collect(),
               failed: vec![false; count], done_bytes: 0, finished: 0,
               current: 0, current_done: false, written: 0, transferred: 0, peak: 0,
               ema_speed: None, last_sample: None }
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

    fn advance(&mut self, written: u64, now_secs: f64) {
        self.transferred += written.saturating_sub(self.written);
        self.written = written;
        let Some((last_t, last_bytes)) = self.last_sample else {
            self.last_sample = Some((now_secs, self.transferred));
            return;
        };
        let dt = now_secs - last_t;
        if dt < 0.4 { return; } // sample window; bytes keep accumulating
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
        self.transferred += actual.saturating_sub(self.written);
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
            if !self.failed[i] { if let Some(size) = size { sum += size; n += 1; } }
        }
        let avg = (n > 0).then(|| sum / n);
        let mut total = self.done_bytes;
        let from = if self.current_done { self.current + 1 } else { self.current };
        for i in from..self.sizes.len() {
            if self.failed[i] { continue; }
            let size = match self.sizes[i] {
                Some(n) => n,
                None => avg?,
            };
            total += if i == self.current { size.max(self.written) } else { size };
        }
        Some(total)
    }

    fn snapshot(&mut self) -> Snapshot {
        let bytes = self.done_bytes + self.written;
        let total = self.total_estimate();
        let raw = match total {
            Some(total) if total > 0 =>
                ((bytes as f64 / total as f64) * 100.0).floor() as i64,
            _ if !self.sizes.is_empty() =>
                (self.finished * 100 / self.sizes.len()) as i64,
            _ => 0,
        };
        self.peak = self.peak.max(raw.min(99));
        let eta = match (total, self.ema_speed) {
            (Some(total), Some(speed)) if speed > 1024.0 && total > bytes =>
                ((total - bytes) as f64 / speed).ceil() as i64,
            _ => -1,
        };
        Snapshot { percent: self.peak, eta, bytes,
                   total: total.unwrap_or(0),
                   speed: self.ema_speed.map(|s| s.round() as u64).unwrap_or(0) }
    }
}

async fn set_progress(app: &Arc<AppState>, status: &str, snap: Snapshot,
                      index: usize, count: usize, title: &str, message: String) {
    let now = crate::clock::now_iso_frac();
    app.store.update_quiet(|state| {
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
    }).await;
}

#[allow(clippy::too_many_arguments)]
async fn download_one(client: &reqwest::Client, url: &str, dest: &PathBuf,
                      app: &Arc<AppState>, progress: &mut Progress,
                      index: usize, count: usize, title: &str, started: Instant) -> Result<u64, String> {
    let mut response = client.get(url).send().await.map_err(|e| e.to_string())?;
    if !valid_url(response.url().as_str()) {
        return Err("host final fora do padrão oficial".into());
    }
    if response.content_length().map(|len| len > MAX_BYTES).unwrap_or(false) {
        return Err("arquivo acima do limite".into());
    }
    // GET length (when present) supersedes HEAD; absence keeps the estimate.
    progress.set_current_len(response.content_length());
    progress.restart_sampling(started.elapsed().as_secs_f64());
    set_progress(app, "running", progress.snapshot(), index, count, title,
        format!("Baixando mídias ({index} de {count})")).await;
    let part = dest.with_extension(format!("{}.part",
        dest.extension().and_then(|e| e.to_str()).unwrap_or("mp4")));
    let streamed = stream_to_part(&mut response, &part, app, progress,
        index, count, title, started).await;
    let (written, head) = match streamed {
        Ok(done) => done,
        Err(message) => {
            let _ = tokio::fs::remove_file(&part).await;
            return Err(message);
        }
    };
    if !signature_ok(&head) {
        let _ = tokio::fs::remove_file(&part).await;
        return Err("assinatura inválida".into());
    }
    tokio::fs::rename(&part, dest).await.map_err(|e| e.to_string())?;
    Ok(written)
}

#[allow(clippy::too_many_arguments)]
async fn stream_to_part(response: &mut reqwest::Response, part: &PathBuf,
                        app: &Arc<AppState>, progress: &mut Progress,
                        index: usize, count: usize, title: &str,
                        started: Instant) -> Result<(u64, Vec<u8>), String> {
    let mut file = tokio::fs::File::create(part).await.map_err(|e| e.to_string())?;
    let mut written: u64 = 0;
    let mut head: Vec<u8> = Vec::new();
    let mut last_report = Instant::now();
    let mut last_snap = progress.snapshot();
    loop {
        let chunk = response.chunk().await.map_err(|e| e.to_string())?;
        let Some(chunk) = chunk else { break };
        written += chunk.len() as u64;
        if written > MAX_BYTES {
            return Err("arquivo acima do limite".into());
        }
        if head.len() < 16 { head.extend_from_slice(&chunk[..chunk.len().min(16 - head.len())]); }
        file.write_all(&chunk).await.map_err(|e| e.to_string())?;
        progress.advance(written, started.elapsed().as_secs_f64());
        // At most every 400 ms, and only on a visible change (percent/ETA),
        // plus a 2 s heartbeat so bytes/speed stay fresh while percent
        // is held at its peak by a growing total estimate.
        let since = last_report.elapsed();
        if since >= Duration::from_millis(400) {
            let snap = progress.snapshot();
            if snap.percent != last_snap.percent || snap.eta != last_snap.eta
                || since >= Duration::from_secs(2) {
                last_snap = snap;
                last_report = Instant::now();
                set_progress(app, "running", snap, index, count, title,
                    format!("Baixando mídias ({index} de {count})")).await;
            }
        }
    }
    drop(file);
    Ok((written, head))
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
    snapshot["meeting"]["mediaLibrary"].as_array()
        .map(|items| items.iter().filter(|item| item["type"] == "video").cloned().collect())
        .unwrap_or_default()
}

/// Enqueue official media items ({id,title,url}); sequential background task.
/// Caller decides when (spec trigger rules live with the tick/integration).
/// Disabled in settings = no-op; a failed queue retries after the spec
/// backoff (120s check + 8min) with the then-current library, like the
/// PowerShell tick re-planning on every pass.
pub async fn enqueue(app: Arc<AppState>, items: Vec<Value>) {
    if RUNNING.swap(true, Ordering::SeqCst) { return; }
    tokio::spawn(async move {
        let mut items = items;
        loop {
            if !download_enabled(&app.store.snapshot().await) { break; }
            match run_queue(&app, items).await {
                Ok(()) => break,
                Err(()) => {
                    tokio::time::sleep(Duration::from_secs(120 + 480)).await;
                    items = current_library_items(&app).await;
                    if items.is_empty() { break; }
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
        if !valid_url(&url) || !seen.insert(url.to_lowercase()) { continue; }
        let Some(name) = local_name(&url) else { continue };
        let dest = dir.join(&name);
        if head_signature_ok(&dest) { continue; }
        plan.push((item, url, dest));
    }
    if plan.is_empty() { return Ok(()); }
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
        set_progress(app, "running", progress.snapshot(), i + 1, count, &title,
            format!("Baixando mídias ({} de {count})", i + 1)).await;
        match download_one(&client, url, dest, app, &mut progress, i + 1, count, &title, started).await {
            Ok(bytes) => {
                progress.finish_current(bytes);
                let sidecar = json!({
                    "id": item["id"], "title": title, "sourceUrl": url, "bytes": bytes,
                    "downloadedAt": crate::clock::now_iso_frac(),
                });
                let _ = tokio::fs::write(sidecar_path(dest), sidecar.to_string()).await;
            }
            Err(_) => { progress.fail_current(); failed.push(title); }
        }
    }
    let snap = Snapshot { percent: 100, eta: -1, speed: 0, ..progress.snapshot() };
    if failed.is_empty() {
        set_progress(app, "done", snap, count, count, "",
            "Mídias salvas neste computador.".into()).await;
        schedule_idle(app.clone());
        Ok(())
    } else {
        set_progress(app, "error", snap, count, count, "",
            format!("Não foi possível baixar: {}", failed.join(", "))).await;
        schedule_idle(app.clone());
        Err(())
    }
}

const HEAD_CONCURRENCY: usize = 4;

async fn head_sizes(client: &reqwest::Client, plan: &[(Value, String, PathBuf)]) -> Vec<Option<u64>> {
    use futures_util::{stream, StreamExt};
    let urls: Vec<String> = plan.iter().map(|(_, url, _)| url.clone()).collect();
    let mut indexed: Vec<(usize, Option<u64>)> = stream::iter(urls.into_iter().enumerate())
        .map(|(i, url)| async move {
            let size = match client.head(&url).timeout(Duration::from_secs(5)).send().await {
                Ok(response) if response.status().is_success()
                    && valid_url(response.url().as_str()) => response.content_length(),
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
        if matches!(snapshot["mediaDownload"]["status"].as_str(), Some("done" | "error")) {
            set_progress(&app, "idle", Snapshot { eta: -1, ..Default::default() },
                0, 0, "", String::new()).await;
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
        assert_eq!(name, format!("{}-file.mp4", &sha1_hex(b"/path/file.mp4")[..8]));
        assert_eq!(name.len(), 8 + 1 + "file.mp4".len());
        assert!(local_name("https://b.jw-cdn.org/a/b.png").is_none());
    }

    #[test]
    fn sidecar_appends_json() {
        assert_eq!(sidecar_path(std::path::Path::new("/cache/ab-file.mp4")),
                   PathBuf::from("/cache/ab-file.mp4.json"));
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
        assert_eq!(local_media_url(&root, url).as_deref(),
                   Some(format!("/cache/shared/media/{name}").as_str()));
        std::fs::write(dir.join(&name), b"not a video at all").unwrap();
        assert!(local_media_url(&root, url).is_none());
        let _ = std::fs::remove_dir_all(&root);
        assert!(download_enabled(&json!({})));
        assert!(!download_enabled(&json!({"settings": {"mediaDownloadEnabled": false}})));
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
        assert_eq!((snap.percent, snap.bytes, snap.total, snap.eta), (0, 500, 0, -1));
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
        assert!(snap.speed < since_start, "ema={} avg={since_start}", snap.speed);
        assert!(snap.eta > ((snap.total - snap.bytes) / since_start) as i64);
    }
}
