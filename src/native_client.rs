//! Cliente HTTP cru da janela nativa (feature `native`): o processo pai
//! (supervisor + Slint) consome as mesmas APIs localhost-only do /app
//! web sem reqwest/tokio — TCP std, HTTP/1.0, só 127.0.0.1 literal,
//! timeouts e teto de corpo, como `supervisor::http` já fazia para o
//! health/shutdown. Arquivo autossuficiente (std + serde_json) para o
//! teste de integração incluí-lo via `#[path]` e exercitar o cliente
//! contra o servidor real sem ligar a feature.
//!
//! Segurança: toda mutação leva `X-MeetingPanel-Action: native` (prova
//! CSRF local que auth.rs exige das rotas localhost-only); caminho e
//! método são validados antes de montar a requisição (nada de CRLF
//! injetado via id de aparelho etc.).

use serde_json::Value;
use std::io::{Read, Write};
use std::net::SocketAddr;
use std::time::{Duration, Instant};

/// Teto do corpo: status/aparelhos/cenas são pequenos, mas o
/// /api/state da reunião (programa, mídias, oradores) passa de 1 MiB
/// em congregação grande — 4 MiB, mesmo teto que o servidor aceita
/// de volta. Quem responde na porta pode ser outro programa: o
/// deadline total e a prova de identidade vêm antes de operar.
const MAX_BODY: usize = 4 * 1024 * 1024;
const CONNECT_TIMEOUT: Duration = Duration::from_millis(600);

#[derive(Debug)]
pub struct Response {
    pub status: u16,
    pub json: Value,
}

impl Response {
    pub fn ok(&self) -> bool {
        (200..300).contains(&self.status) && self.json["ok"] != false
    }
    /// Mensagem de erro do servidor, se houver (nunca ecoa segredo: as
    /// rotas usadas não devolvem senha/token além do QR pedido).
    pub fn error_message(&self) -> Option<String> {
        self.json["error"]
            .as_str()
            .map(str::trim)
            .filter(|text| !text.is_empty())
            .map(str::to_string)
    }
}

fn valid_path(path: &str) -> bool {
    // Sem travessia nem fragmento: os caminhos internos são fixos
    // (ids vão percent-encoded). Query só a segura que as rotas
    // internas usam (ex.: /api/update/check?force=1, bloco 19 —
    // antes o '?' era proibido e o check morria antes do TCP):
    // [A-Za-z0-9=&_-], sem '%', '/', '.', '?' repetido ou vazio.
    let (path, query) = match path.split_once('?') {
        Some((path, query)) => (path, Some(query)),
        None => (path, None),
    };
    path.starts_with("/api/")
        && !path.contains("..")
        && !path.contains([' ', '\r', '\n', '\t', '#', '\\'])
        && path.bytes().all(|b| (0x21..0x7f).contains(&b))
        && query.is_none_or(|query| {
            !query.is_empty()
                && query
                    .bytes()
                    .all(|b| b.is_ascii_alphanumeric() || matches!(b, b'=' | b'&' | b'_' | b'-'))
        })
}

/// Percent-encode de um segmento de caminho (id do aparelho).
pub fn encode_segment(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for byte in raw.bytes() {
        match byte {
            b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                out.push(byte as char)
            }
            _ => out.push_str(&format!("%{byte:02X}")),
        }
    }
    out
}

/// Uma requisição JSON ao servidor filho. `read_timeout` é por chamada:
/// status/pareamento são rápidos; check/apply de update consultam o
/// GitHub e baixam o exe, então pedem folga maior de quem chama.
pub fn request(
    port: u16,
    method: &str,
    path: &str,
    body: Option<&Value>,
    read_timeout: Duration,
) -> Result<Response, String> {
    if !matches!(method, "GET" | "POST" | "DELETE") || !valid_path(path) {
        return Err("requisição interna inválida".to_string());
    }
    // Deadline TOTAL (connect + escrita + leitura): timeout por read
    // deixava um servidor pingando 1 byte por vez travar o worker (e
    // com ele restart/shutdown) para sempre.
    let deadline = Instant::now() + read_timeout;
    let remaining = |deadline: Instant| deadline.saturating_duration_since(Instant::now());
    let addr = SocketAddr::from(([127, 0, 0, 1], port));
    let mut stream =
        std::net::TcpStream::connect_timeout(&addr, CONNECT_TIMEOUT.min(remaining(deadline)))
            .map_err(|e| format!("sem conexão com o servidor local: {e}"))?;
    let _ = stream.set_write_timeout(Some(Duration::from_secs(5).min(remaining(deadline))));
    let payload = body.map(|value| value.to_string()).unwrap_or_default();
    let mut head = format!(
        "{method} {path} HTTP/1.0\r\nHost: 127.0.0.1:{port}\r\n\
         X-MeetingPanel-Action: native\r\nAccept: application/json\r\n"
    );
    if body.is_some() {
        head.push_str("Content-Type: application/json\r\n");
    }
    head.push_str(&format!("Content-Length: {}\r\n\r\n", payload.len()));
    stream
        .write_all(head.as_bytes())
        .and_then(|()| stream.write_all(payload.as_bytes()))
        .map_err(|e| format!("falha ao falar com o servidor local: {e}"))?;
    let mut raw = Vec::new();
    let mut chunk = [0u8; 16 * 1024];
    loop {
        let left = remaining(deadline);
        if left.is_zero() {
            return Err("tempo esgotado lendo a resposta do servidor local".to_string());
        }
        // Recalcula a cada leitura: byte pingando não renova o prazo.
        let _ = stream.set_read_timeout(Some(left));
        match stream.read(&mut chunk) {
            Ok(0) => break,
            Ok(n) => {
                raw.extend_from_slice(&chunk[..n]);
                if raw.len() > MAX_BODY + 64 * 1024 {
                    return Err("resposta grande demais do servidor local".to_string());
                }
            }
            Err(e) => return Err(format!("falha ao ler a resposta do servidor local: {e}")),
        }
    }
    parse_response(&raw)
}

fn parse_response(raw: &[u8]) -> Result<Response, String> {
    let split = raw
        .windows(4)
        .position(|w| w == b"\r\n\r\n")
        .ok_or_else(|| "resposta inválida do servidor local".to_string())?;
    let head = String::from_utf8_lossy(&raw[..split]).into_owned();
    let mut lines = head.lines();
    let status_line = lines.next().unwrap_or("");
    let status: u16 = status_line
        .split_whitespace()
        .nth(1)
        .and_then(|code| code.parse().ok())
        .ok_or_else(|| "resposta inválida do servidor local".to_string())?;
    let mut chunked = false;
    let mut content_length: Option<usize> = None;
    for line in lines {
        if let Some((name, value)) = line.split_once(':') {
            match name.trim().to_ascii_lowercase().as_str() {
                "transfer-encoding" => chunked = value.to_ascii_lowercase().contains("chunked"),
                "content-length" => content_length = value.trim().parse().ok(),
                _ => {}
            }
        }
    }
    let mut body = &raw[split + 4..];
    if let Some(len) = content_length {
        body = &body[..body.len().min(len)];
    }
    let decoded;
    if chunked {
        decoded = dechunk(body)?;
        body = &decoded;
    }
    if body.len() > MAX_BODY {
        return Err("resposta grande demais do servidor local".to_string());
    }
    let json: Value = if body.iter().all(|b| b.is_ascii_whitespace()) {
        Value::Null
    } else {
        serde_json::from_slice(body)
            .map_err(|_| "resposta não-JSON do servidor local".to_string())?
    };
    Ok(Response { status, json })
}

fn dechunk(body: &[u8]) -> Result<Vec<u8>, String> {
    let mut out = Vec::new();
    let mut rest = body;
    loop {
        let line_end = rest
            .windows(2)
            .position(|w| w == b"\r\n")
            .ok_or_else(|| "resposta chunked inválida".to_string())?;
        let size_text = String::from_utf8_lossy(&rest[..line_end]).into_owned();
        let size = usize::from_str_radix(size_text.trim().split(';').next().unwrap_or(""), 16)
            .map_err(|_| "resposta chunked inválida".to_string())?;
        rest = &rest[line_end + 2..];
        if size == 0 {
            return Ok(out);
        }
        if rest.len() < size + 2 || out.len() + size > MAX_BODY {
            return Err("resposta chunked inválida".to_string());
        }
        out.extend_from_slice(&rest[..size]);
        rest = &rest[size + 2..]; // dado + CRLF
    }
}

/// Handshake: é o Meeting Panel e na mesma versão do pai. Versão
/// diferente = servidor alheio/atualizado (handoff): não operar.
// Usado pelo teste de integração (#[path]) e como handshake simples;
// a janela usa supervisor::identity (filho vivo + prova).
#[allow(dead_code)]
pub fn health_version(port: u16) -> Option<String> {
    health_identity(port).map(|(version, _proof)| version)
}

/// Handshake + prova de identidade do filho: `supervisorProof` é o
/// SHA-256 do segredo que só o supervisor e o filho dele conhecem
/// (env na subida). Outro Meeting Panel na porta — mesma versão ou
/// não — não apresenta a prova certa e nunca recebe ação/senha/QR.
#[allow(dead_code)]
pub fn health_identity(port: u16) -> Option<(String, Option<String>)> {
    let response = request(port, "GET", "/api/health", None, Duration::from_millis(800)).ok()?;
    if response.json["appId"] != "meetingpanel" {
        return None;
    }
    let version = response.json["releaseVersion"].as_str()?.to_string();
    let proof = response.json["supervisorProof"]
        .as_str()
        .filter(|proof| !proof.is_empty())
        .map(str::to_string);
    Some((version, proof))
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    fn fake_server(response: &'static [u8]) -> (u16, std::sync::mpsc::Receiver<String>) {
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let (tx, rx) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                // Lê a requisição inteira (head + corpo): fechar com
                // dado não lido gera RST e o cliente perde a resposta.
                let mut buf = Vec::new();
                let mut chunk = [0u8; 4096];
                loop {
                    match stream.read(&mut chunk) {
                        Ok(0) | Err(_) => break,
                        Ok(n) => {
                            buf.extend_from_slice(&chunk[..n]);
                            let text = String::from_utf8_lossy(&buf).into_owned();
                            if let Some(split) = text.find("\r\n\r\n") {
                                let length = text[..split]
                                    .lines()
                                    .find_map(|line| {
                                        line.to_ascii_lowercase()
                                            .strip_prefix("content-length:")
                                            .and_then(|v| v.trim().parse::<usize>().ok())
                                    })
                                    .unwrap_or(0);
                                if text.len() >= split + 4 + length {
                                    break;
                                }
                            }
                        }
                    }
                }
                let _ = tx.send(String::from_utf8_lossy(&buf).into_owned());
                let _ = stream.write_all(response);
            }
        });
        (port, rx)
    }

    #[test]
    fn request_sends_action_header_and_json_body() {
        let (port, rx) = fake_server(
            b"HTTP/1.0 200 OK\r\nContent-Type: application/json\r\nContent-Length: 11\r\n\r\n{\"ok\":true}",
        );
        let response = request(
            port,
            "POST",
            "/api/settings",
            Some(&json!({"settings": {"lanEnabled": true}})),
            Duration::from_secs(2),
        )
        .unwrap();
        assert!(response.ok());
        let sent = rx.recv().unwrap();
        assert!(
            sent.starts_with("POST /api/settings HTTP/1.0\r\n"),
            "{sent}"
        );
        assert!(sent.contains("X-MeetingPanel-Action: native\r\n"), "{sent}");
        assert!(sent.contains("Host: 127.0.0.1:"), "{sent}");
        assert!(
            sent.ends_with("{\"settings\":{\"lanEnabled\":true}}"),
            "{sent}"
        );
    }

    #[test]
    fn rejects_crlf_injection_and_foreign_paths() {
        assert!(request(
            9,
            "GET",
            "/api/x\r\nInjected: 1",
            None,
            Duration::from_millis(10)
        )
        .is_err());
        assert!(request(
            9,
            "GET",
            "http://evil/api/x",
            None,
            Duration::from_millis(10)
        )
        .is_err());
        assert!(request(9, "PUT", "/api/x", None, Duration::from_millis(10)).is_err());
        assert_eq!(encode_segment("a/b c?d"), "a%2Fb%20c%3Fd");
        // Query segura é legítima (update check); o resto, não.
        assert!(valid_path("/api/update/check?force=1"));
        assert!(valid_path("/api/x?a=1&b-c_d=E2"));
        assert!(valid_path("/api/settings"));
        for path in [
            "/api/x?",
            "/api/x?a?b=1",
            "/api/x?a b",
            "/api/x?a%20b",
            "/api/x?a/b",
            "/api/x?a.b",
            "/api/x?force=1#frag",
            "/api/../x?force=1",
            "/api/x?a=1\r\nInjected: 1",
        ] {
            assert!(!valid_path(path), "{path}");
        }
        for path in ["/api/../settings", "/api/x#frag", "/api/x\\y"] {
            assert!(
                request(9, "GET", path, None, Duration::from_millis(10)).is_err(),
                "{path}"
            );
        }
    }

    #[test]
    fn parses_chunked_and_error_bodies() {
        let raw = b"HTTP/1.1 409 Conflict\r\nTransfer-Encoding: chunked\r\n\r\n\
                    1f\r\n{\"ok\":false,\"error\":\"sem rede\"}\r\n0\r\n\r\n";
        // 0x1f = 31 bytes de corpo.
        let response = parse_response(raw).unwrap();
        assert_eq!(response.status, 409);
        assert!(!response.ok());
        assert_eq!(response.error_message().as_deref(), Some("sem rede"));
        assert!(parse_response(b"lixo").is_err());
        assert!(parse_response(b"HTTP/1.0 200 OK\r\n\r\nnao-json").is_err());
    }

    #[test]
    fn trickling_server_hits_total_deadline() {
        // 1 byte a cada 80 ms: com timeout por read, nunca expiraria.
        let listener = std::net::TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        std::thread::spawn(move || {
            if let Ok((mut stream, _)) = listener.accept() {
                let mut buf = [0u8; 1024];
                let _ = stream.read(&mut buf);
                for _ in 0..50 {
                    if stream.write_all(b"x").is_err() {
                        break;
                    }
                    std::thread::sleep(Duration::from_millis(80));
                }
            }
        });
        let started = Instant::now();
        let result = request(port, "GET", "/api/health", None, Duration::from_millis(400));
        assert!(result.is_err());
        assert!(
            started.elapsed() < Duration::from_secs(2),
            "deadline total não segurou: {:?}",
            started.elapsed()
        );
    }

    #[test]
    fn health_requires_meetingpanel_app_id() {
        let (port, _rx) = fake_server(
            b"HTTP/1.0 200 OK\r\n\r\n{\"appId\":\"outro\",\"releaseVersion\":\"9.9.9\"}",
        );
        assert_eq!(health_version(port), None);
    }
}
