//! Phase 3 uploads: POST /api/media/upload and /api/video/upload.
//! Mirrors Receive-MediaUpload / Receive-VideoUpload (Media.ps1) and
//! Test-FilePayload (FilePayload.ps1): extension allowlist, 2 GiB cap,
//! GUID file name under cache/external/<scope>/manual, signature check,
//! response {ok,url,filename,size[,type]}, errors 400 {ok,error,errorCode}.
//!
//! Contract: RAW body + X-Filename header (not multipart). The body is
//! streamed chunk by chunk into a `<guid><ext>.part` file (never the final
//! name, so a partial/invalid upload is never served as media), the 2 GiB
//! limit is enforced while reading, the signature is checked from the
//! first bytes as soon as enough arrive, and publication is an atomic
//! rename within the same directory. Nothing is held in RAM beyond one
//! chunk plus a 512-byte head buffer. No new dependency: frames are polled
//! through the re-exported `axum::body::HttpBody` trait.

use crate::AppState;
use axum::{
    body::HttpBody,
    extract::{Request, State},
    http::StatusCode,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::json;
use std::{path::PathBuf, pin::Pin, sync::Arc};
use tokio::io::AsyncWriteExt;

const MAX_BYTES: u64 = 2_147_483_648; // 2 GiB (video)
/// Local upload is PC-only, so it keeps the roomier cap; images imported
/// by URL (reachable from an operate device) are capped far lower in
/// media::MAX_IMAGE_BYTES. Either way a multi-GB "image" only
/// freezes/OOMs the overlay decoder, it never displays.
const MAX_IMAGE_BYTES: u64 = 134_217_728; // 128 MiB

fn limit_for(is_image: bool) -> u64 {
    if is_image { MAX_IMAGE_BYTES } else { MAX_BYTES }
}
const VIDEO_EXTS: &[&str] = &[".mp4", ".m4v", ".webm", ".ogv", ".ogg"];
const IMAGE_EXTS: &[&str] = &[".jpg", ".jpeg", ".png", ".webp", ".gif"];
/// Bytes needed to decide every signature in `signature_kind`.
const SIGNATURE_BYTES: usize = 12;

fn error(message: &str) -> Response {
    (StatusCode::BAD_REQUEST, Json(json!({"ok": false, "error": message, "errorCode": crate::error_code(message)})))
        .into_response()
}

fn guid() -> String {
    // CSPRNG (getrandom): unpredictable names, no time/pid leakage.
    let mut bytes = [0u8; 16];
    if getrandom::fill(&mut bytes).is_err() {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        bytes = (nanos ^ (std::process::id() as u128) << 64).to_be_bytes();
    }
    bytes.iter().map(|b| format!("{b:02x}")).collect()
}

/// Signature kind from the first bytes, mirroring Get-FileSignatureKind.
fn signature_kind(head: &[u8]) -> &'static str {
    if head.starts_with(&[0xFF, 0xD8, 0xFF]) {
        return "image"; // JPEG
    }
    if head.starts_with(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]) {
        return "image"; // PNG
    }
    if head.starts_with(b"GIF8") {
        return "image";
    }
    if head.len() >= 12 && &head[0..4] == b"RIFF" && &head[8..12] == b"WEBP" {
        return "image";
    }
    if head.starts_with(&[0x1A, 0x45, 0xDF, 0xA3]) {
        return "video"; // WebM/Matroska
    }
    if head.starts_with(b"OggS") {
        return "audio"; // PS classifies Ogg container as audio (see note below)
    }
    if head.len() >= 12 && &head[4..8] == b"ftyp" {
        return "video"; // MP4/M4V
    }
    "unknown"
}

/// cache/external/<week-year-week/language/type>/manual when a meeting is
/// loaded, else cache/external/manual (Resolve-ImageTargetLocation).
async fn target_location(app: &AppState) -> (PathBuf, String) {
    let external = app.root.join("cache").join("external");
    let state = app.store.snapshot().await;
    let year = state["meeting"]["year"].as_i64().unwrap_or(0);
    let week = state["meeting"]["week"].as_i64().unwrap_or(0);
    if year > 0 && week > 0 {
        let language: String = state["settings"]["sourceLanguage"]
            .as_str()
            .unwrap_or("pt")
            .to_lowercase()
            .chars()
            .filter(|c| c.is_ascii_alphanumeric() || *c == '-')
            .collect();
        let language = if language.is_empty() { "pt".to_string() } else { language };
        let mode = state["settings"]["meetingMode"].as_str().unwrap_or("auto");
        let kind = match mode {
            "weekend" => "weekend",
            "midweek" => "midweek",
            _ => {
                if crate::clock::is_weekend_now() { "weekend" } else { "midweek" }
            }
        };
        let scope = format!("week-{year}-{week:02}/{language}/{kind}/manual");
        (external.join(&scope), scope)
    } else {
        (external.join("manual"), "manual".to_string())
    }
}

async fn receive(app: Arc<AppState>, request: Request, media: bool) -> Response {
    // Frozen contract: raw body + X-Filename header (not multipart).
    let filename = request
        .headers()
        .get("x-filename")
        .and_then(|v| v.to_str().ok())
        .unwrap_or("")
        .to_string();
    let extension = std::path::Path::new(&filename)
        .extension()
        .map(|ext| format!(".{}", ext.to_string_lossy().to_lowercase()))
        .unwrap_or_default();
    let is_image = IMAGE_EXTS.contains(&extension.as_str());
    let allowed = if media {
        VIDEO_EXTS.contains(&extension.as_str()) || is_image
    } else {
        VIDEO_EXTS.contains(&extension.as_str())
    };
    if !allowed {
        return error(if media {
            "Use vídeo MP4, M4V, WebM, Ogg ou imagem JPG, PNG, WebP."
        } else {
            "Use um arquivo MP4, M4V, WebM ou Ogg."
        });
    }
    let kind = if is_image { "image" } else { "video" };
    let limit = limit_for(is_image);
    let too_big = if is_image {
        "A imagem deve ter até 128 MB. Escolha uma imagem menor."
    } else if media {
        "O arquivo deve ter até 2 GB."
    } else {
        "O vídeo deve ter até 2 GB."
    };
    // Fail fast on a declared oversize body, before reading anything.
    if let Some(declared) = request
        .headers()
        .get(axum::http::header::CONTENT_LENGTH)
        .and_then(|v| v.to_str().ok())
        .and_then(|v| v.parse::<u64>().ok())
    {
        if declared > limit {
            return error(too_big);
        }
    }
    let bad_signature = if media {
        "O arquivo enviado não corresponde ao tipo selecionado."
    } else {
        "O arquivo enviado não corresponde a um vídeo válido."
    };

    let (folder, scope) = target_location(&app).await;
    if tokio::fs::create_dir_all(&folder).await.is_err() {
        return error("Não foi possível gravar o arquivo enviado.");
    }
    // Stream into a .part sibling; publish by atomic rename only after the
    // whole body arrived within the limit and the signature matched.
    // create_new so a GUID collision can never overwrite an existing file.
    let (safe_name, part_path, mut output) = loop {
        let safe_name = format!("{}{}", guid(), extension);
        let part_path = folder.join(format!("{safe_name}.part"));
        match tokio::fs::OpenOptions::new().write(true).create_new(true).open(&part_path).await {
            Ok(file) => break (safe_name, part_path, file),
            Err(e) if e.kind() == std::io::ErrorKind::AlreadyExists => continue,
            Err(_) => return error("Não foi possível gravar o arquivo enviado."),
        }
    };
    let discard = |part_path: PathBuf| async move {
        let _ = tokio::fs::remove_file(&part_path).await;
    };

    let mut body = request.into_body();
    let mut size: u64 = 0;
    let mut head: Vec<u8> = Vec::with_capacity(512);
    let mut signature_checked = false;
    loop {
        let frame = std::future::poll_fn(|cx| Pin::new(&mut body).poll_frame(cx)).await;
        let data = match frame {
            None => break,
            Some(Err(_)) => {
                drop(output);
                discard(part_path).await;
                return error("Não foi possível gravar o arquivo enviado.");
            }
            Some(Ok(frame)) => match frame.into_data() {
                Ok(data) => data,
                Err(_) => continue, // trailers etc.: not file content
            },
        };
        size += data.len() as u64;
        if size > limit {
            drop(output);
            discard(part_path).await;
            return error(too_big);
        }
        if head.len() < 512 {
            let take = (512 - head.len()).min(data.len());
            head.extend_from_slice(&data[..take]);
        }
        // Test-FilePayload, as soon as the signature is decidable: reject a
        // wrong-type upload without streaming the rest of it to disk.
        // PowerShell quirk kept: .ogg/.ogv signature reads as "audio" while
        // the extension kind is video, so Ogg uploads fail there too.
        if !signature_checked && head.len() >= SIGNATURE_BYTES {
            signature_checked = true;
            if signature_kind(&head) != kind {
                drop(output);
                discard(part_path).await;
                return error(bad_signature);
            }
        }
        if output.write_all(&data).await.is_err() {
            drop(output);
            discard(part_path).await;
            return error("Não foi possível gravar o arquivo enviado.");
        }
    }
    if size == 0 {
        drop(output);
        discard(part_path).await;
        return error("O arquivo enviado está vazio. Escolha outro arquivo.");
    }
    if !signature_checked && signature_kind(&head) != kind {
        drop(output);
        discard(part_path).await;
        return error(bad_signature);
    }
    if output.flush().await.is_err() || output.sync_all().await.is_err() {
        drop(output);
        discard(part_path).await;
        return error("Não foi possível gravar o arquivo enviado.");
    }
    drop(output);
    let target = folder.join(&safe_name);
    if tokio::fs::rename(&part_path, &target).await.is_err() {
        discard(part_path).await;
        return error("Não foi possível gravar o arquivo enviado.");
    }
    let url = format!("/cache/external/{scope}/{safe_name}");
    if media {
        Json(json!({"ok": true, "url": url, "filename": filename, "size": size, "type": kind}))
            .into_response()
    } else {
        Json(json!({"ok": true, "url": url, "filename": filename, "size": size})).into_response()
    }
}

pub async fn media_upload(State(app): State<Arc<AppState>>, request: Request) -> Response {
    receive(app, request, true).await
}

pub async fn video_upload(State(app): State<Arc<AppState>>, request: Request) -> Response {
    receive(app, request, false).await
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn image_upload_cap_is_roomier_than_remote_url_cap() {
        assert_eq!(limit_for(true), 134_217_728);
        assert!(crate::media::MAX_IMAGE_BYTES < limit_for(true));
        assert_eq!(limit_for(false), MAX_BYTES);
    }

    #[test]
    fn corrupt_and_truncated_signatures_rejected() {
        assert_eq!(signature_kind(b""), "unknown");
        assert_eq!(signature_kind(b"\x89PNG"), "unknown"); // truncated PNG
        assert_eq!(signature_kind(b"not media at all"), "unknown");
        assert_eq!(signature_kind(&[0xFF, 0xD8, 0xFF, 0xE0]), "image");
        assert_eq!(signature_kind(b"\0\0\0\x18ftypmp42"), "video");
        // A video renamed .jpg (or image renamed .mp4) mismatches kind.
        assert_ne!(signature_kind(b"\0\0\0\x18ftypmp42"), "image");
        assert_ne!(signature_kind(&[0x89, b'P', b'N', b'G', 0x0D, 0x0A, 0x1A, 0x0A]), "video");
    }
}
