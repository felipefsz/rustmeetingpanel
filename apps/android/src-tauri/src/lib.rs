//! Casca Android do Meeting Panel.
//!
//! Sem logica de negocio: a tela de conexao (dist/index.html) valida o
//! endereco do PC na rede local e navega a webview para a origem do
//! servidor (/pair ou /remote). API, SSE e cookie de sessao sao os mesmos
//! do navegador. Plugins nativos: leitor de QR (barcode-scanner, mobile)
//! e deep link `meetingpanel://pair?...` / `meetingpanel://remote?...`.
//!
//! IPC so na tela local: `withGlobalTauri=false` (nada de `window.__TAURI__`
//! exposto a pagina remota do PC) e a capability nao tem campo `remote`,
//! entao a ACL do Tauri nega invoke vindo da origem do servidor. A tela
//! local chama os plugins via `window.__TAURI_INTERNALS__.invoke`.

use std::net::Ipv4Addr;

const SERVER_PORT: u16 = 9387;

/// Navegacao permitida na webview:
/// - tela local empacotada (`tauri://localhost`, `http(s)://tauri.localhost`);
/// - servidor do PC: `http://<ip-privado/loopback/link-local>:9387/...`.
///
/// Qualquer outra coisa e bloqueada: dominio, IP publico, outra porta,
/// https para fora, esquema arbitrario e redirect da pagina remota para
/// fora da LAN. E a barreira real do cleartext (o Android nao restringe
/// cleartext por faixa de IP; ver android-overrides/).
fn navigation_allowed(url: &tauri::Url) -> bool {
    match url.scheme() {
        "about" => url.as_str() == "about:blank",
        "tauri" => url.host_str() == Some("localhost"),
        "http" | "https" => {
            let Some(host) = url.host_str() else {
                return false;
            };
            if host == "tauri.localhost" {
                return true;
            }
            if url.scheme() != "http" || url.port() != Some(SERVER_PORT) {
                return false;
            }
            if !url.username().is_empty() || url.password().is_some() {
                return false;
            }
            host.parse::<Ipv4Addr>()
                .map(|ip| ip.is_private() || ip.is_loopback() || ip.is_link_local())
                .unwrap_or(false)
        }
        _ => false,
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let builder = tauri::Builder::default()
        .plugin(tauri_plugin_deep_link::init())
        .on_navigation(|url| navigation_allowed(url));
    #[cfg(any(target_os = "android", target_os = "ios"))]
    let builder = builder.plugin(tauri_plugin_barcode_scanner::init());
    builder
        .run(tauri::generate_context!())
        .expect("erro ao iniciar o Meeting Panel");
}

#[cfg(test)]
mod tests {
    use super::navigation_allowed;

    fn allowed(raw: &str) -> bool {
        navigation_allowed(&tauri::Url::parse(raw).unwrap())
    }

    #[test]
    fn local_screen_and_lan_server_only() {
        assert!(allowed("http://tauri.localhost/index.html"));
        assert!(allowed("tauri://localhost/index.html"));
        assert!(allowed("about:blank"));
        assert!(allowed("http://192.168.0.10:9387/pair?token=x"));
        assert!(allowed("http://10.0.2.2:9387/remote"));
        assert!(allowed("http://172.16.0.5:9387/remote"));
        assert!(allowed("http://127.0.0.1:9387/remote"));
        assert!(allowed("http://169.254.1.2:9387/remote"));
    }

    #[test]
    fn redirects_and_deep_links_outside_lan_blocked() {
        // Redirect/deep link para fora da LAN ou outra porta/esquema.
        assert!(!allowed("http://8.8.8.8:9387/remote"));
        assert!(!allowed("http://192.168.0.10:80/remote"));
        assert!(!allowed("http://192.168.0.10/remote"));
        assert!(!allowed("https://192.168.0.10:9387/remote"));
        assert!(!allowed("http://example.com:9387/remote"));
        assert!(!allowed("http://172.32.0.1:9387/remote"));
        assert!(!allowed("http://user@192.168.0.10:9387/remote"));
        assert!(!allowed("meetingpanel://pair?host=192.168.0.10&token=x"));
        assert!(!allowed("file:///etc/passwd"));
        assert!(!allowed("javascript:alert(1)"));
    }
}
