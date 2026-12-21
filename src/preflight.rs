//! GET /api/preflight — mirrors Get-PreflightReport (Operation.ps1).
//! Read-only summary over the current state; no outbound network
//! probes. The network self-test (docs/PLANO-B.md) reasons from local
//! facts only — LAN bind, LAN address, paired devices last seen —
//! because client isolation on the router/AP is invisible from the PC
//! until a phone actually fails to arrive.

use crate::AppState;
use axum::{
    extract::State,
    response::{IntoResponse, Response},
    Json,
};
use serde_json::{json, Value};
use std::sync::Arc;

fn items(value: &Value) -> Vec<&Value> {
    value
        .as_array()
        .map(|array| array.iter().filter(|item| !item.is_null()).collect())
        .unwrap_or_default()
}

fn text(value: &Value) -> &str {
    value.as_str().unwrap_or("")
}

/// Local facts for the network self-test; injected so the report
/// logic stays unit-testable without sockets or devices.json.
#[derive(Default, Clone)]
struct NetworkFacts {
    lan_enabled_setting: bool,
    lan_bound: bool,
    lan_ip: Option<String>,
    paired_devices: usize,
    last_seen_unix: Option<u64>,
    now_unix: u64,
}

/// Live facts the checklist used to guess at: the real obs-websocket
/// status and whether an overlay client is actually connected (which
/// also decides who owns media audio). Injected like NetworkFacts.
#[derive(Default, Clone)]
struct LiveFacts {
    obs_enabled: bool,
    obs_connected: bool,
    obs_scene: String,
    obs_error: String,
    overlay_clients: usize,
    audio_owner: String,
}

const ISOLATION_ALTERNATIVES: &[&str] = &[
    "Hotspot do Windows: Configurações → Rede e internet → Hotspot móvel; conecte o celular nele e pareie de novo pelo QR.",
    "USB: conecte o celular por cabo e ative o compartilhamento de internet por USB (tethering); o remote abre pelo endereço novo.",
    "Roteador: desligue o isolamento de clientes/AP isolation (comum em rede de visitante) ou use a rede principal, não a de convidados.",
];

/// (status, detail, detail_key, minutes_ago, isolation_suspected).
/// The PT detail stays as the fallback; the panel renders detail_key
/// from its PT/EN catalogs so the checklist is complete in English.
fn network_check(facts: &NetworkFacts) -> (&'static str, String, &'static str, u64, bool) {
    if !facts.lan_enabled_setting && !facts.lan_bound {
        return (
            "unknown",
            "Rede local desligada — o remote só funciona neste PC. Ligue na tela do servidor se for usar o celular.".into(),
            "checkNetworkOff",
            0,
            false,
        );
    }
    if facts.lan_enabled_setting && !facts.lan_bound {
        return (
            "warning",
            "Rede local ligada nas configurações, mas só vale após reiniciar o Meeting Panel."
                .into(),
            "checkNetworkRestart",
            0,
            false,
        );
    }
    if facts.lan_ip.is_none() {
        return (
            "error",
            "Sem endereço de rede local (sem Wi-Fi/cabo, ou só VPN): o celular não alcança este PC. Conecte na mesma rede do celular.".into(),
            "checkNetworkNoAddress",
            0,
            false,
        );
    }
    if facts.paired_devices == 0 {
        return (
            "warning",
            "Nenhum celular pareado ainda. Pareie pelo QR antes da reunião; se a página não abrir no celular, pode ser isolamento de clientes do roteador — veja as alternativas no Plano B.".into(),
            "checkNetworkNoPhone",
            0,
            true,
        );
    }
    let seen_ago = facts
        .last_seen_unix
        .map(|seen| facts.now_unix.saturating_sub(seen));
    match seen_ago {
        Some(ago) if ago <= 15 * 60 => (
            "ok",
            format!(
                "Celular pareado visto há {} min — caminho PC ↔ celular aberto.",
                ago / 60
            ),
            "checkNetworkPhoneSeen",
            ago / 60,
            false,
        ),
        _ => (
            "warning",
            "Nenhum celular pareado foi visto nos últimos 15 min. Abra o remote no celular agora para testar; se não abrir mesmo na mesma rede, o roteador provavelmente isola os clientes (AP isolation/rede de visitante). Alternativas: hotspot do Windows, USB tethering ou desligar o isolamento no roteador (docs/PLANO-B.md).".into(),
            "checkNetworkPhoneAbsent",
            0,
            true,
        ),
    }
}

pub async fn preflight(State(app): State<Arc<AppState>>) -> Response {
    let state = app.store.snapshot().await;
    let (paired_devices, last_seen_unix) = crate::pairing::device_seen_summary(&app);
    let facts = NetworkFacts {
        lan_enabled_setting: state["settings"]["lanEnabled"].as_bool().unwrap_or(false),
        lan_bound: app.lan_bound,
        lan_ip: if app.lan_bound {
            crate::pairing::lan_ip()
        } else {
            None
        },
        paired_devices,
        last_seen_unix,
        now_unix: std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0),
    };
    let obs = app.obs.status();
    let live = LiveFacts {
        obs_enabled: obs["enabled"] == json!(true),
        obs_connected: obs["connected"] == json!(true),
        obs_scene: text(&obs["scene"]).to_string(),
        obs_error: text(&obs["error"]).to_string(),
        overlay_clients: crate::events::overlay_clients(),
        audio_owner: crate::events::audio_owner().to_string(),
    };
    Json(build_report(&state, &app.root, &facts, &live)).into_response()
}

/// A `/cache/...` URL only counts as a local copy when the file really
/// exists under root/cache (no traversal, no symlink escape) — a stale
/// downloaded flag or a pruned file must not report "ready offline".
fn cache_file_exists(root: &std::path::Path, url: &str) -> bool {
    let Some(rest) = url.trim().strip_prefix("/cache/") else {
        return false;
    };
    if rest.is_empty()
        || !rest
            .chars()
            .all(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '_' | '/' | '-'))
        || rest.split('/').any(|part| part == ".." || part.is_empty())
    {
        return false;
    }
    let cache_root = root.join("cache");
    let target = cache_root.join(rest);
    match (cache_root.canonicalize(), target.canonicalize()) {
        (Ok(base), Ok(real)) => real.starts_with(&base) && real.is_file(),
        _ => false,
    }
}

/// Checklist over a state snapshot; the only I/O is stat-ing the cache
/// files the items claim to have downloaded.
fn build_report(
    state: &Value,
    root: &std::path::Path,
    network: &NetworkFacts,
    live: &LiveFacts,
) -> Value {
    let meeting = &state["meeting"];
    let has_meeting = meeting.is_object();
    let program = items(&meeting["program"]);
    let official_media = items(&meeting["mediaLibrary"]);
    let missing_media = official_media
        .iter()
        .filter(|item| item["available"] == json!(false) || text(&item["url"]).trim().is_empty())
        .count();
    let speakers = items(&state["overlay"]["speakers"]);
    let named_speakers = speakers
        .iter()
        .filter(|speaker| !text(&speaker["name"]).trim().is_empty())
        .count();
    let online = {
        let status = text(&state["activity"]["onlineStatus"]);
        if status.is_empty() {
            "unknown"
        } else {
            status
        }
    };
    let source_status = match online {
        "online" => "ok",
        "cached" => "ok",
        "offline" => "error",
        _ => "unknown",
    };

    let (network_status, network_detail, network_detail_key, network_minutes, isolation_suspected) =
        network_check(network);
    // OBS: disabled is a choice (unknown, never pending); enabled but
    // not connected is the operator's problem to fix before air.
    let (obs_status, obs_detail, obs_detail_key) = if !live.obs_enabled {
        ("unknown", "Controle do OBS desligado (opcional) — ligue nas configurações se for trocar cenas pelo painel.".to_string(), "checkObsDisabled")
    } else if live.obs_connected {
        (
            "ok",
            if live.obs_scene.trim().is_empty() {
                "OBS conectado pelo WebSocket.".to_string()
            } else {
                format!(
                    "OBS conectado pelo WebSocket — cena atual: {}.",
                    live.obs_scene.trim()
                )
            },
            if live.obs_scene.trim().is_empty() {
                "checkObsConnectedNoScene"
            } else {
                "checkObsConnected"
            },
        )
    } else {
        (
            "warning",
            if live.obs_error.trim().is_empty() {
                "Controle do OBS ligado, mas não conectado — abra o OBS e confira o servidor WebSocket.".to_string()
            } else {
                format!(
                    "Controle do OBS ligado, mas não conectado: {}",
                    live.obs_error.trim()
                )
            },
            if live.obs_error.trim().is_empty() {
                "checkObsDisconnectedNoError"
            } else {
                "checkObsDisconnected"
            },
        )
    };
    // >1 overlay (OBS + browser tab, say): audio still has ONE owner
    // (first elected, events.rs) — the extra is silent, not doubled,
    // but it usually means a stray tab to close before the meeting.
    let (overlay_status, overlay_detail, overlay_detail_key) = if live.overlay_clients > 1 {
        ("warning", format!("{} overlays conectados — o som sai só pelo primeiro; feche o overlay aberto no navegador.", live.overlay_clients), "checkOverlayDuplicate")
    } else if live.overlay_clients == 1 {
        (
            "ok",
            "Overlay conectado (1 cliente) — o som da mídia sai pelo overlay.".to_string(),
            "checkOverlayConnected",
        )
    } else {
        (
            "warning",
            "Overlay não conectado — abra a fonte do OBS; sem ele, o som da mídia sai pelo painel."
                .to_string(),
            "checkOverlayAbsent",
        )
    };
    let checks = json!([
        {
            "id": "meeting",
            "status": if has_meeting && !program.is_empty() { "ok" } else { "error" },
            "label": "Dados da reunião",
            "labelKey": "checkMeeting",
            "detail": if has_meeting && !program.is_empty() {
                format!("Semana {}/{} pronta", meeting["week"], meeting["year"])
                    .replace('"', "")
            } else if has_meeting {
                "Semana sem partes carregadas".to_string()
            } else {
                "Nenhuma semana carregada".to_string()
            },
            "detailKey": if has_meeting && !program.is_empty() {
                "checkMeetingReady"
            } else if has_meeting {
                "checkMeetingNoParts"
            } else {
                "checkMeetingNone"
            },
            "detailParams": {
                "week": meeting["week"].as_i64().map(|v| v.to_string())
                    .unwrap_or_else(|| text(&meeting["week"]).to_string()),
                "year": meeting["year"].as_i64().map(|v| v.to_string())
                    .unwrap_or_else(|| text(&meeting["year"]).to_string()),
            },
        },
        {
            "id": "cache",
            "status": if official_media.is_empty() {
                "unknown"
            } else if missing_media > 0 {
                "warning"
            } else {
                "ok"
            },
            "label": "Mídias oficiais",
            "labelKey": "checkMedia",
            "detail": if official_media.is_empty() {
                "Nenhuma mídia oficial nesta semana".to_string()
            } else if missing_media > 0 {
                format!("{missing_media} mídia(s) ainda indisponível(is)")
            } else {
                format!("{} mídia(s) disponível(is)", official_media.len())
            },
            "detailKey": if official_media.is_empty() {
                "checkMediaNone"
            } else if missing_media > 0 {
                "checkMediaMissing"
            } else {
                "checkMediaAvailable"
            },
            "detailParams": {"count": if missing_media > 0 { missing_media } else { official_media.len() }},
        },
        {
            "id": "source",
            "status": source_status,
            "label": "Fonte e cache",
            "labelKey": "checkSource",
            "detail": match online {
                "cached" => "Usando cópia local validada",
                "online" => "Fonte online confirmada",
                "offline" => "Sem conexão com a fonte; vale o que já está no aparelho",
                _ => "Estado da fonte ainda não confirmado",
            },
            "detailKey": match online {
                "cached" => "checkSourceCached",
                "online" => "checkSourceOnline",
                "offline" => "checkSourceOffline",
                _ => "checkSourceUnknown",
            },
        },
        {
            "id": "speakers",
            "status": if named_speakers > 0 { "ok" } else { "warning" },
            "label": "Oradores",
            "labelKey": "checkSpeakers",
            "detail": if named_speakers > 0 {
                format!("{named_speakers} pessoa(s) cadastrada(s)")
            } else {
                "Nenhuma pessoa cadastrada".to_string()
            },
            "detailKey": if named_speakers > 0 { "checkSpeakersCount" } else { "checkSpeakersNone" },
            "detailParams": {"count": named_speakers},
        },
        {
            "id": "server",
            "status": "ok",
            "label": "Servidor local",
            "labelKey": "checkServer",
            "detail": "Painel e API disponíveis",
            "detailKey": "checkServerDetail",
        },
        {
            "id": "obs",
            "status": obs_status,
            "label": "OBS Studio",
            "labelKey": "checkObs",
            "detail": obs_detail,
            "detailKey": obs_detail_key,
            "detailParams": {"scene": live.obs_scene.trim(), "error": live.obs_error.trim()},
        },
        {
            "id": "overlay",
            "status": overlay_status,
            "label": "Overlay (saída no OBS)",
            "labelKey": "checkOverlay",
            "detail": overlay_detail,
            "detailKey": overlay_detail_key,
            "detailParams": {"count": live.overlay_clients},
        },
        {
            "id": "network",
            "status": network_status,
            "label": "Rede e celular (remote)",
            "labelKey": "checkNetwork",
            "detail": network_detail,
            "detailKey": network_detail_key,
            "detailParams": {"minutes": network_minutes},
        },
    ]);

    // Per-item readiness at opening: local copy = ready offline, online-only
    // = warning, unavailable = error. Songs and part media alike.
    // Live lookup, not just the fields frozen at refresh time: downloads
    // finish AFTER the library was built, so localUrl in the persisted
    // state is stale (empty) while the file already plays locally.
    let local_index = crate::download::LocalMediaIndex::build(root);
    let items: Vec<Value> = official_media
        .iter()
        .map(|item| {
            let url = text(&item["url"]).trim();
            // Downloaded at the best quality that exists counts as local
            // even when the operator ceiling is higher (song max 720p,
            // chosen 1080p): refresh exposes that copy as
            // localUrl/playbackUrl/downloaded while url stays online.
            let local = [text(&item["localUrl"]), text(&item["playbackUrl"]), url]
                .iter()
                .any(|u| cache_file_exists(root, u))
                || local_index
                    .local_media_for(
                        root,
                        &[url, text(&item["canonicalUrl"]), text(&item["sourceUrl"])],
                        text(&item["id"]),
                    )
                    .is_some();
            let (status, detail, detail_key) =
                if item["available"] == json!(false) || (url.is_empty() && !local) {
                    ("error", "Indisponível", "checkItemUnavailable")
                } else if local {
                    ("ok", "Cópia local pronta", "checkItemLocal")
                } else {
                    (
                        "warning",
                        "Só online — sem cópia local",
                        "checkItemOnlineOnly",
                    )
                };
            json!({
                "id": text(&item["id"]),
                "title": text(&item["title"]),
                "status": status,
                "detail": detail,
                "detailKey": detail_key,
            })
        })
        .collect();

    json!({
        "ok": true,
        "items": items,
        "checkedAt": crate::clock::utc_iso_micros_z(),
        "checks": checks,
        "live": {
            "obsEnabled": live.obs_enabled,
            "obsConnected": live.obs_connected,
            "overlayClients": live.overlay_clients,
            "audioOwner": if live.audio_owner.is_empty() { "panel" } else { &live.audio_owner },
        },
        "network": {
            "lanEnabled": network.lan_enabled_setting,
            "lanBound": network.lan_bound,
            "lanIp": network.lan_ip,
            "pairedDevices": network.paired_devices,
            "lastSeenUnix": network.last_seen_unix,
            "isolationSuspected": isolation_suspected,
            "alternatives": if isolation_suspected {
                json!(ISOLATION_ALTERNATIVES)
            } else {
                json!([])
            },
            // Same alternatives as catalog keys, in the same order, so
            // an English panel never has to show the PT sentences.
            "alternativeKeys": if isolation_suspected {
                json!(["checkNetworkAltHotspot", "checkNetworkAltUsb", "checkNetworkAltRouter"])
            } else {
                json!([])
            },
        },
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn check<'a>(report: &'a Value, id: &str) -> &'a Value {
        report["checks"]
            .as_array()
            .unwrap()
            .iter()
            .find(|c| c["id"] == id)
            .unwrap()
    }
    fn temp_root(files: &[&str]) -> std::path::PathBuf {
        let root = std::env::temp_dir().join(format!(
            "mp-preflight-{}-{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        for file in files {
            let path = root.join("cache").join(file);
            std::fs::create_dir_all(path.parent().unwrap()).unwrap();
            std::fs::write(path, b"x").unwrap();
        }
        root
    }
    fn pending(report: &Value) -> usize {
        // Same rule as the panel badge: warning + error, checks and items.
        ["checks", "items"]
            .iter()
            .flat_map(|k| report[k].as_array().unwrap())
            .filter(|e| matches!(e["status"].as_str(), Some("warning" | "error")))
            .count()
    }

    #[test]
    fn empty_state_is_honest() {
        // No meeting at all, and a hollow meeting object: neither may claim
        // a ready week, and the badge must show the pending problems.
        for state in [
            json!({}),
            json!({"meeting": {}}),
            json!({"meeting": {"week": 51, "year": 2026, "program": []}}),
        ] {
            let report = build_report(
                &state,
                &temp_root(&[]),
                &NetworkFacts::default(),
                &LiveFacts::default(),
            );
            assert_eq!(check(&report, "meeting")["status"], "error");
            let detail = check(&report, "meeting")["detail"].as_str().unwrap();
            assert!(
                !detail.contains("pronta") && !detail.contains("null"),
                "{detail}"
            );
            assert_eq!(check(&report, "cache")["status"], "unknown");
            assert!(check(&report, "cache")["detail"]
                .as_str()
                .unwrap()
                .contains("Nenhuma mídia"));
            assert!(report["items"].as_array().unwrap().is_empty());
            assert!(pending(&report) >= 2); // meeting error + speakers warning
        }
    }

    #[test]
    fn all_ready_and_offline_detail() {
        let state = json!({
            "meeting": {"week": 51, "year": 2026,
                "program": [{"id": "p1"}],
                "mediaLibrary": [
                    {"id": "m1", "title": "Vídeo", "available": true, "url": "/cache/m1.mp4"},
                    {"id": "m2", "title": "Imagem", "available": true, "url": "https://x/y.jpg"},
                    {"id": "m3", "title": "Sumiu", "available": false, "url": ""}]},
            "overlay": {"speakers": [{"name": "Ana"}, {"name": " "}]},
            "activity": {"onlineStatus": "online"}});
        // Overlay connected: the only pendings are media ones below.
        let live = LiveFacts {
            overlay_clients: 1,
            audio_owner: "overlay".into(),
            ..Default::default()
        };
        let report = build_report(
            &state,
            &temp_root(&["m1.mp4"]),
            &NetworkFacts::default(),
            &live,
        );
        assert_eq!(check(&report, "meeting")["detail"], "Semana 51/2026 pronta");
        assert_eq!(check(&report, "cache")["status"], "warning"); // 1 missing
        let statuses: Vec<&str> = report["items"]
            .as_array()
            .unwrap()
            .iter()
            .map(|i| i["status"].as_str().unwrap())
            .collect();
        assert_eq!(statuses, ["ok", "warning", "error"]);
        assert_eq!(pending(&report), 3); // cache + online-only + missing

        // Everything local + online + named: nothing pending (all marked).
        let mut ready = state.clone();
        ready["meeting"]["mediaLibrary"] =
            json!([{"id": "m1", "title": "Vídeo", "available": true, "url": "/cache/m1.mp4"}]);
        assert_eq!(
            pending(&build_report(
                &ready,
                &temp_root(&["m1.mp4"]),
                &NetworkFacts::default(),
                &live
            )),
            0
        );

        // Downloaded at the max quality that exists (720p song, 1080p
        // chosen): url stays online but the local copy is ready.
        let mut capped = ready.clone();
        capped["meeting"]["mediaLibrary"] = json!([
            {"id": "s1", "title": "Cântico", "available": true,
             "url": "https://cdn/song_720p.mp4", "downloaded": true,
             "localUrl": "/cache/shared/media/song_720p.mp4",
             "playbackUrl": "/cache/shared/media/song_720p.mp4"}]);
        let report = build_report(
            &capped,
            &temp_root(&["shared/media/song_720p.mp4"]),
            &NetworkFacts::default(),
            &live,
        );
        assert_eq!(report["items"][0]["status"], "ok");
        assert_eq!(pending(&report), 0);

        // Downloaded after refresh: state has no localUrl at all (stale),
        // but the 720p file + sidecar are on disk and play locally.
        let mut stale = ready.clone();
        stale["meeting"]["mediaLibrary"] = json!([
            {"id": "official-song49", "title": "Cântico 49", "available": true,
             "url": "https://cdn/song_49_1080p.mp4",
             "canonicalUrl": "https://cdn/song_49_1080p.mp4"}]);
        let root = temp_root(&[]);
        let media_dir = root.join("cache/shared/media");
        std::fs::create_dir_all(&media_dir).unwrap();
        let mut mp4 = vec![0u8; 16];
        mp4[4..8].copy_from_slice(b"ftyp");
        std::fs::write(media_dir.join("song_49_720p.mp4"), &mp4).unwrap();
        std::fs::write(
            media_dir.join("song_49_720p.mp4.json"),
            r#"{"id":"official-song49","sourceUrl":"https://cdn/song_49_720p.mp4"}"#,
        )
        .unwrap();
        let report = build_report(&stale, &root, &NetworkFacts::default(), &live);
        assert_eq!(report["items"][0]["status"], "ok", "{}", report["items"][0]);
        assert_eq!(pending(&report), 0);

        // Stale downloaded flag with the file pruned: not local anymore.
        let report = build_report(&capped, &temp_root(&[]), &NetworkFacts::default(), &live);
        assert_eq!(report["items"][0]["status"], "warning");

        // Validated local copy is ready, never "attention".
        let mut cached = ready.clone();
        cached["activity"]["onlineStatus"] = json!("cached");
        let report = build_report(
            &cached,
            &temp_root(&["m1.mp4"]),
            &NetworkFacts::default(),
            &live,
        );
        assert_eq!(check(&report, "source")["status"], "ok");
        assert_eq!(pending(&report), 0);

        // Offline is an error with an offline explanation, not "unconfirmed".
        let mut offline = ready.clone();
        offline["activity"]["onlineStatus"] = json!("offline");
        let report = build_report(&offline, &temp_root(&[]), &NetworkFacts::default(), &live);
        assert_eq!(check(&report, "source")["status"], "error");
        assert!(check(&report, "source")["detail"]
            .as_str()
            .unwrap()
            .contains("Sem conexão"));
    }
    #[test]
    fn network_selftest_detects_isolation_by_absence() {
        let base = NetworkFacts {
            lan_enabled_setting: true,
            lan_bound: true,
            lan_ip: Some("192.168.0.10".into()),
            paired_devices: 1,
            last_seen_unix: Some(1_000_000),
            now_unix: 1_000_000,
        };
        // Phone seen just now: path PC <-> phone is proven open.
        let (status, _, _, _, suspected) = network_check(&base);
        assert_eq!(status, "ok");
        assert!(!suspected);
        // Paired but absent for an hour on a bound LAN: isolation is
        // the likely cause, with hotspot/USB alternatives spelled out.
        let absent = NetworkFacts {
            now_unix: 1_000_000 + 3600,
            ..base.clone()
        };
        let (status, detail, _, _, suspected) = network_check(&absent);
        assert_eq!(status, "warning");
        assert!(suspected);
        assert!(detail.contains("hotspot do Windows"), "{detail}");
        assert!(detail.contains("USB"), "{detail}");
        // No paired phone at all: warn before the meeting, not during.
        let none = NetworkFacts {
            paired_devices: 0,
            last_seen_unix: None,
            ..absent.clone()
        };
        let (status, _, _, _, suspected) = network_check(&none);
        assert_eq!(status, "warning");
        assert!(suspected);
        // LAN on in settings but not bound yet: restart, not isolation.
        let pending = NetworkFacts {
            lan_bound: false,
            lan_ip: None,
            ..none.clone()
        };
        let (status, detail, _, _, suspected) = network_check(&pending);
        assert_eq!(status, "warning");
        assert!(!suspected);
        assert!(detail.contains("reiniciar"), "{detail}");
        // Bound but no LAN address: hard error, plain cause.
        let no_ip = NetworkFacts {
            lan_ip: None,
            ..base.clone()
        };
        let (status, _, _, _, _) = network_check(&no_ip);
        assert_eq!(status, "error");
        // LAN off entirely: unknown, never pending for PC-only use.
        let (status, _, _, _, suspected) = network_check(&NetworkFacts::default());
        assert_eq!(status, "unknown");
        assert!(!suspected);
        // Report carries the structured facts + alternatives.
        let report = build_report(&json!({}), &temp_root(&[]), &absent, &LiveFacts::default());
        assert_eq!(check(&report, "network")["status"], "warning");
        assert_eq!(report["network"]["isolationSuspected"], true);
        assert_eq!(
            report["network"]["alternatives"].as_array().unwrap().len(),
            3
        );
    }

    #[test]
    fn every_check_and_item_carries_catalog_keys() {
        // EN completeness: no check/item may rely on the PT label/detail
        // alone, and every emitted key must exist in BOTH catalogs —
        // a missing key silently renders Portuguese in the English UI.
        let ready = json!({
            "meeting": {"week": 51, "year": 2026, "program": [{"id": "p1"}],
                "mediaLibrary": [
                    {"id": "m1", "title": "Vídeo", "available": true, "url": "/cache/m1.mp4"},
                    {"id": "m2", "title": "Imagem", "available": true, "url": "https://x/y.jpg"},
                    {"id": "m3", "title": "Sumiu", "available": false, "url": ""}]},
            "overlay": {"speakers": [{"name": "Ana"}]},
            "activity": {"onlineStatus": "cached"}});
        let network_variants = [
            NetworkFacts::default(),
            NetworkFacts {
                lan_enabled_setting: true,
                ..Default::default()
            },
            NetworkFacts {
                lan_enabled_setting: true,
                lan_bound: true,
                ..Default::default()
            },
            NetworkFacts {
                lan_enabled_setting: true,
                lan_bound: true,
                lan_ip: Some("192.168.0.10".into()),
                ..Default::default()
            },
            NetworkFacts {
                lan_enabled_setting: true,
                lan_bound: true,
                lan_ip: Some("192.168.0.10".into()),
                paired_devices: 1,
                last_seen_unix: Some(1_000_000),
                now_unix: 1_000_300,
            },
            NetworkFacts {
                lan_enabled_setting: true,
                lan_bound: true,
                lan_ip: Some("192.168.0.10".into()),
                paired_devices: 1,
                last_seen_unix: Some(1_000_000),
                now_unix: 1_003_600,
            },
        ];
        let live_variants = [
            LiveFacts::default(),
            LiveFacts {
                obs_enabled: true,
                ..Default::default()
            },
            LiveFacts {
                obs_enabled: true,
                obs_connected: true,
                overlay_clients: 1,
                ..Default::default()
            },
            LiveFacts {
                overlay_clients: 2,
                ..Default::default()
            },
        ];
        let mut keys = std::collections::BTreeSet::new();
        for state in [json!({}), json!({"meeting": {"program": []}}), ready] {
            for network in &network_variants {
                for live in &live_variants {
                    let report = build_report(&state, &temp_root(&["m1.mp4"]), network, live);
                    for check in report["checks"].as_array().unwrap() {
                        for field in ["labelKey", "detailKey"] {
                            let key = check[field].as_str().unwrap_or("");
                            assert!(!key.is_empty(), "check {} sem {field}", check["id"]);
                            keys.insert(key.to_string());
                        }
                    }
                    for item in report["items"].as_array().unwrap() {
                        let key = item["detailKey"].as_str().unwrap_or("");
                        assert!(!key.is_empty(), "item {} sem detailKey", item["id"]);
                        keys.insert(key.to_string());
                    }
                    for key in report["network"]["alternativeKeys"].as_array().unwrap() {
                        keys.insert(key.as_str().unwrap().to_string());
                    }
                }
            }
        }
        // Params the catalog strings interpolate.
        let report = build_report(
            &json!({
            "meeting": {"week": 51, "year": 2026, "program": [{"id": "p1"}]}}),
            &temp_root(&[]),
            &network_variants[4],
            &LiveFacts::default(),
        );
        assert_eq!(check(&report, "meeting")["detailParams"]["week"], "51");
        assert_eq!(check(&report, "meeting")["detailParams"]["year"], "2026");
        assert_eq!(
            check(&report, "network")["detailKey"],
            "checkNetworkPhoneSeen"
        );
        assert_eq!(check(&report, "network")["detailParams"]["minutes"], 5);

        for catalog in [
            include_str!("web/i18n/pt-BR.json"),
            include_str!("web/i18n/en-US.json"),
        ] {
            let catalog: Value = serde_json::from_str(catalog).unwrap();
            for key in &keys {
                assert!(
                    catalog["keys"][key]
                        .as_str()
                        .is_some_and(|v| !v.trim().is_empty()),
                    "chave {key} ausente/vazia em {}",
                    catalog["code"]
                );
            }
        }
    }

    #[test]
    fn obs_and_overlay_checks_tell_the_truth() {
        let state = json!({});
        let root = temp_root(&[]);
        // OBS control off: a choice, never pending. Overlay absent: warn,
        // and the audio owner is the panel until an overlay connects.
        let report = build_report(
            &state,
            &root,
            &NetworkFacts::default(),
            &LiveFacts::default(),
        );
        assert_eq!(check(&report, "obs")["status"], "unknown");
        assert_eq!(check(&report, "obs")["detailKey"], "checkObsDisabled");
        assert_eq!(check(&report, "overlay")["status"], "warning");
        assert_eq!(check(&report, "overlay")["detailKey"], "checkOverlayAbsent");
        assert_eq!(report["live"]["audioOwner"], "panel");
        // Enabled but disconnected: warning with the real error.
        let live = LiveFacts {
            obs_enabled: true,
            obs_connected: false,
            obs_error: "conexão recusada".into(),
            ..Default::default()
        };
        let report = build_report(&state, &root, &NetworkFacts::default(), &live);
        assert_eq!(check(&report, "obs")["status"], "warning");
        assert!(check(&report, "obs")["detail"]
            .as_str()
            .unwrap()
            .contains("conexão recusada"));
        // Connected OBS + one overlay: both ok, sound owned by the overlay.
        let live = LiveFacts {
            obs_enabled: true,
            obs_connected: true,
            obs_scene: "Reunião".into(),
            overlay_clients: 1,
            audio_owner: "overlay".into(),
            ..Default::default()
        };
        let report = build_report(&state, &root, &NetworkFacts::default(), &live);
        assert_eq!(check(&report, "obs")["status"], "ok");
        assert!(check(&report, "obs")["detail"]
            .as_str()
            .unwrap()
            .contains("Reunião"));
        assert_eq!(check(&report, "overlay")["status"], "ok");
        assert_eq!(
            check(&report, "overlay")["detailKey"],
            "checkOverlayConnected"
        );
        assert_eq!(report["live"]["audioOwner"], "overlay");
        // Duplicate overlay (OBS + browser tab): warning, sound still
        // only from the first — election itself is untouched.
        let live = LiveFacts {
            overlay_clients: 2,
            ..live
        };
        let report = build_report(&state, &root, &NetworkFacts::default(), &live);
        assert_eq!(check(&report, "overlay")["status"], "warning");
        assert_eq!(
            check(&report, "overlay")["detailKey"],
            "checkOverlayDuplicate"
        );
        assert_eq!(check(&report, "overlay")["detailParams"]["count"], 2);
        assert!(check(&report, "overlay")["detail"]
            .as_str()
            .unwrap()
            .contains("feche o overlay"));
        assert_eq!(report["live"]["audioOwner"], "overlay");
    }
}
