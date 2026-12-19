//! Cliente HTTP cru da janela nativa contra o servidor real: sobe o
//! binário como `--server-child` numa raiz temporária e exercita as
//! rotas localhost-only que o /app nativo usa (status, settings,
//! aparelhos, shutdown), incluindo a prova CSRF do header.

#[path = "../src/native_client.rs"]
mod native_client;

use native_client::{health_version, request};
use serde_json::json;
use std::process::{Child, Command, Stdio};
use std::time::{Duration, Instant};

struct Server {
    child: Child,
    port: u16,
    root: std::path::PathBuf,
}

impl Drop for Server {
    fn drop(&mut self) {
        // Fechar o stdin encerra o filho (anti-órfão do supervisor).
        drop(self.child.stdin.take());
        let deadline = Instant::now() + Duration::from_secs(5);
        while Instant::now() < deadline {
            if matches!(self.child.try_wait(), Ok(Some(_))) {
                break;
            }
            std::thread::sleep(Duration::from_millis(50));
        }
        let _ = self.child.kill();
        let _ = self.child.wait();
        let _ = std::fs::remove_dir_all(&self.root);
    }
}

fn start_server() -> Server {
    let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
    let port = listener.local_addr().unwrap().port();
    drop(listener);
    let root = std::env::temp_dir().join(format!("mp-native-it-{}-{port}", std::process::id()));
    let _ = std::fs::remove_dir_all(&root);
    std::fs::create_dir_all(&root).unwrap();
    let child = Command::new(env!("CARGO_BIN_EXE_meetingpanel"))
        .arg("--server-child")
        .env("MEETINGPANEL_SUPERVISED", "1")
        .env("MEETINGPANEL_PORT", port.to_string())
        .env("MEETINGPANEL_ROOT", &root)
        .env("MEETINGPANEL_NO_TRAY", "1")
        .env("MEETINGPANEL_NO_BROWSER", "1")
        .env("MEETINGPANEL_LAN", "0")
        .stdin(Stdio::piped())
        .stdout(Stdio::null())
        .stderr(Stdio::null())
        .spawn()
        .expect("subir servidor filho");
    let server = Server { child, port, root };
    let deadline = Instant::now() + Duration::from_secs(20);
    while health_version(port).as_deref() != Some(env!("CARGO_PKG_VERSION")) {
        assert!(Instant::now() < deadline, "servidor não respondeu health");
        std::thread::sleep(Duration::from_millis(100));
    }
    server
}

#[test]
fn native_client_against_real_server() {
    let mut server = start_server();
    let port = server.port;
    let quick = Duration::from_secs(5);

    let status = request(port, "GET", "/api/app/status", None, quick).unwrap();
    assert!(status.ok(), "status: {}", status.json);
    assert_eq!(status.json["port"], port);
    assert_eq!(status.json["version"], env!("CARGO_PKG_VERSION"));
    assert!(status.json["logLines"].is_array());
    assert!(status.json["obsConfig"].is_object());

    // Mutação localhost-only com o header do cliente nativo.
    let saved = request(
        port,
        "POST",
        "/api/settings",
        Some(&json!({"settings": {"mdnsEnabled": true}})),
        quick,
    )
    .unwrap();
    assert!(saved.ok(), "settings: {}", saved.json);
    let status = request(port, "GET", "/api/app/status", None, quick).unwrap();
    assert_eq!(status.json["mdnsEnabled"], true);

    let devices = request(port, "GET", "/api/pair/devices", None, quick).unwrap();
    assert!(devices.ok());
    assert_eq!(devices.json["devices"].as_array().map(Vec::len), Some(0));

    // Sem rede local, gerar código é recusado com erro legível (409).
    let token = request(
        port,
        "POST",
        "/api/pair/token",
        Some(&json!({"role": "view"})),
        quick,
    )
    .unwrap();
    assert_eq!(token.status, 409);
    assert!(token.error_message().is_some());

    // Cenas do OBS desligado: lista vazia, sem rede.
    let scenes = request(port, "GET", "/api/obs/scenes", None, quick).unwrap();
    assert!(scenes.ok());
    assert_eq!(scenes.json["scenes"].as_array().map(Vec::len), Some(0));

    // Shutdown pelo mesmo caminho do supervisor encerra o filho.
    let shutdown = request(port, "POST", "/api/shutdown", None, quick).unwrap();
    assert!(shutdown.ok());
    let deadline = Instant::now() + Duration::from_secs(10);
    loop {
        if matches!(server.child.try_wait(), Ok(Some(_))) {
            break;
        }
        assert!(Instant::now() < deadline, "filho não encerrou no shutdown");
        std::thread::sleep(Duration::from_millis(50));
    }
}
