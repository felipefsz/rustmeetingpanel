//! Windows shell: tray icon + the exe's own window (wry/tao, the
//! ArtCraft model — Rust core, web UI in a thin shell). The window
//! shows /app.html (status, active week, pairing QR, devices, update);
//! closing it destroys the webview so no Chromium stays resident next
//! to OBS, and the tray recreates it on demand. The panel/overlay open
//! in the operator's browser. Opt out with MEETINGPANEL_NO_TRAY=1
//! (CI, self-update health check); MEETINGPANEL_NO_WINDOW=1 keeps the
//! tray without opening the window at startup.

/// Where a webview navigation may go. Parsed strictly: only this
/// server's own pages on loopback, never an arbitrary URL handed to
/// the OS shell.
#[cfg(any(windows, test))]
#[derive(Debug, PartialEq, Eq)]
enum Navigation {
    /// Stay in the app window (/app.html, about:blank).
    Internal,
    /// Open in the operator's browser (panel/overlay), canonical path.
    Browser(&'static str),
    Block,
}

#[cfg(any(windows, test))]
fn parse_navigation(url: &str, port: u16) -> Navigation {
    if url == "about:blank" {
        return Navigation::Internal;
    }
    if url.chars().any(|c| c.is_control() || c.is_whitespace() || c == '\\') {
        return Navigation::Block;
    }
    let Some((scheme, rest)) = url.split_once("://") else { return Navigation::Block };
    if !scheme.eq_ignore_ascii_case("http") {
        return Navigation::Block;
    }
    let Some((authority, path)) = rest.split_once('/') else { return Navigation::Block };
    if authority.contains('@') {
        return Navigation::Block;
    }
    let authority_bytes = authority.as_bytes();
    let host_ok = ["127.0.0.1", "localhost", "[::1]"].iter().any(|host| {
        authority_bytes.len() > host.len() + 1
            && authority_bytes[..host.len()].eq_ignore_ascii_case(host.as_bytes())
            && authority_bytes[host.len()] == b':'
            && authority[host.len() + 1..].parse::<u16>().ok() == Some(port)
    });
    if !host_ok {
        return Navigation::Block;
    }
    match format!("/{path}").as_str() {
        "/app.html" => Navigation::Internal,
        "/panel.html" => Navigation::Browser("/panel.html"),
        "/overlay.html" => Navigation::Browser("/overlay.html"),
        _ => Navigation::Block,
    }
}

/// Poll /api/health until this server answers; the app window only
/// opens after that, so it never shows a connection error page.
#[cfg(windows)]
fn wait_for_health(port: u16) {
    use std::io::{Read, Write};
    let addr = std::net::SocketAddr::from(([127, 0, 0, 1], port));
    loop {
        if let Ok(mut stream) = std::net::TcpStream::connect_timeout(
            &addr, std::time::Duration::from_millis(300),
        ) {
            let _ = stream.set_read_timeout(Some(std::time::Duration::from_millis(500)));
            if stream.write_all(b"GET /api/health HTTP/1.0\r\nHost: 127.0.0.1\r\n\r\n").is_ok() {
                let mut body = String::new();
                let _ = stream.read_to_string(&mut body);
                if body.contains("\"appId\":\"meetingpanel\"") {
                    return;
                }
            }
        }
        std::thread::sleep(std::time::Duration::from_millis(100));
    }
}

#[cfg(windows)]
pub fn run(port: u16) {
    use tao::dpi::LogicalSize;
    use tao::event::{Event, WindowEvent};
    use tao::event_loop::{ControlFlow, EventLoopBuilder, EventLoopWindowTarget};
    use tao::window::{Window, WindowBuilder};
    use tray_icon::menu::{Menu, MenuEvent, MenuItem, PredefinedMenuItem};
    use tray_icon::{Icon, TrayIconBuilder, TrayIconEvent};
    use wry::WebView;

    /// `path` is always one of our own constants (menu items or the
    /// navigation allowlist), never a URL from the webview.
    fn open_browser(port: u16, path: &'static str) {
        debug_assert!(matches!(path, "/panel.html" | "/overlay.html"));
        let url = format!("http://127.0.0.1:{port}{path}");
        let _ = std::process::Command::new("cmd")
            .args(["/C", "start", "", &url])
            .spawn();
    }

    /// Create the app window + webview. Only /app.html stays inside;
    /// panel/overlay links go to the operator's browser, where the
    /// meeting operation lives.
    fn open_window(
        target: &EventLoopWindowTarget<TrayMsg>,
        port: u16,
    ) -> Option<(Window, WebView)> {
        let window = WindowBuilder::new()
            .with_title("Meeting Panel")
            .with_inner_size(LogicalSize::new(920.0, 760.0))
            .with_min_inner_size(LogicalSize::new(560.0, 520.0))
            .build(target)
            .ok()?;
        let app_url = format!("http://127.0.0.1:{port}/app.html");
        let webview = wry::WebViewBuilder::new()
            .with_url(&app_url)
            .with_navigation_handler(move |url: String| {
                match crate::tray::parse_navigation(&url, port) {
                    crate::tray::Navigation::Internal => true,
                    crate::tray::Navigation::Browser(path) => {
                        open_browser(port, path);
                        false
                    }
                    crate::tray::Navigation::Block => false,
                }
            })
            .build(&window)
            .ok()?;
        window.set_focus();
        Some((window, webview))
    }

    enum TrayMsg {
        Menu(String),
        DoubleClick,
        ServerReady,
    }

    let menu = Menu::new();
    let items = [
        MenuItem::with_id("app", "Abrir Meeting Panel", true, None),
        MenuItem::with_id("panel", "Abrir painel", true, None),
        MenuItem::with_id("overlay", "Abrir overlay (OBS)", true, None),
    ];
    for item in &items {
        let _ = menu.append(item);
    }
    let _ = menu.append(&PredefinedMenuItem::separator());
    let quit = MenuItem::with_id("quit", "Sair", true, None);
    let _ = menu.append(&quit);

    // 32x32 teal rounded square with a white inner square, drawn in code
    // so the exe needs no icon asset.
    let mut rgba = vec![0u8; 32 * 32 * 4];
    for y in 0..32i32 {
        for x in 0..32i32 {
            let corner = !(6..=25).contains(&x) && !(6..=25).contains(&y)
                && (x - 16).abs() + (y - 16).abs() > 26;
            if corner {
                continue;
            }
            let inner = (10..22).contains(&x) && (10..22).contains(&y);
            let px = if inner { [255, 255, 255, 255] } else { [0, 105, 110, 255] };
            let at = ((y * 32 + x) * 4) as usize;
            rgba[at..at + 4].copy_from_slice(&px);
        }
    }
    let icon = Icon::from_rgba(rgba, 32, 32).ok();

    let mut builder = TrayIconBuilder::new()
        .with_menu(Box::new(menu))
        .with_tooltip(format!("Meeting Panel — http://127.0.0.1:{port}"))
        .with_menu_on_left_click(false);
    if let Some(icon) = icon {
        builder = builder.with_icon(icon);
    }
    // Keep the icon alive for the whole loop; dropping it removes it.
    let _tray = builder.build().ok();

    // Event-driven loop: menu/tray handlers wake tao through a proxy,
    // so the process sleeps in ControlFlow::Wait instead of polling.
    let event_loop = EventLoopBuilder::<TrayMsg>::with_user_event().build();
    let proxy = event_loop.create_proxy();
    MenuEvent::set_event_handler(Some(move |event: MenuEvent| {
        let _ = proxy.send_event(TrayMsg::Menu(event.id.as_ref().to_string()));
    }));
    let proxy = event_loop.create_proxy();
    TrayIconEvent::set_event_handler(Some(move |event: TrayIconEvent| {
        if matches!(event, TrayIconEvent::DoubleClick { .. }) {
            let _ = proxy.send_event(TrayMsg::DoubleClick);
        }
    }));

    // The app window: created on startup (unless opted out), destroyed
    // on close, recreated from the tray. `None` = no webview resident.
    let mut app_window: Option<(Window, WebView)> = None;
    // The window waits for /api/health: opening earlier races the
    // server thread and lands on a connection error page. Requests
    // before ready are queued, not dropped.
    let mut server_ready = false;
    let mut want_window = std::env::var_os("MEETINGPANEL_NO_WINDOW").is_none();
    {
        let proxy = event_loop.create_proxy();
        std::thread::spawn(move || {
            crate::tray::wait_for_health(port);
            let _ = proxy.send_event(TrayMsg::ServerReady);
        });
    }

    event_loop.run(move |event, target, control_flow| {
        *control_flow = ControlFlow::Wait;
        match event {
            Event::UserEvent(TrayMsg::ServerReady) => {
                server_ready = true;
                if want_window && app_window.is_none() {
                    want_window = false;
                    app_window = open_window(target, port);
                }
            }
            Event::UserEvent(TrayMsg::DoubleClick) => {
                match &app_window {
                    Some((window, _)) => window.set_focus(),
                    None if server_ready => app_window = open_window(target, port),
                    None => want_window = true,
                }
            }
            Event::UserEvent(TrayMsg::Menu(id)) => match id.as_str() {
                "app" => match &app_window {
                    Some((window, _)) => window.set_focus(),
                    None if server_ready => app_window = open_window(target, port),
                    None => want_window = true,
                },
                "panel" => open_browser(port, "/panel.html"),
                "overlay" => open_browser(port, "/overlay.html"),
                // Clean exit: ask the server to flush state, then leave
                // even if it does not answer.
                "quit" => {
                    request_shutdown(port);
                    std::process::exit(0);
                }
                _ => {}
            },
            // Destroy window + webview; the server keeps running in
            // the tray.
            Event::WindowEvent { event: WindowEvent::CloseRequested, window_id, .. }
                if app_window.as_ref().is_some_and(|(w, _)| w.id() == window_id) =>
            {
                app_window = None;
            }
            _ => {}
        }
    });
}

/// POST /api/shutdown with the CSRF header; the server flushes state and
/// exits itself, this just waits briefly for the acknowledgement.
#[cfg(windows)]
fn request_shutdown(port: u16) {
    use std::io::{Read, Write};
    let addr = std::net::SocketAddr::from(([127, 0, 0, 1], port));
    if let Ok(mut stream) = std::net::TcpStream::connect_timeout(
        &addr, std::time::Duration::from_millis(500),
    ) {
        let _ = stream.set_read_timeout(Some(std::time::Duration::from_secs(2)));
        let _ = stream.write_all(
            b"POST /api/shutdown HTTP/1.0\r\nHost: 127.0.0.1\r\n\
              X-MeetingPanel-Action: tray\r\nContent-Length: 0\r\n\r\n",
        );
        let mut ack = [0u8; 64];
        let _ = stream.read(&mut ack);
    }
}

#[cfg(test)]
mod tests {
    use super::{parse_navigation, Navigation};

    #[test]
    fn navigation_allowlist_is_strict() {
        let port = 9387;
        assert_eq!(parse_navigation("about:blank", port), Navigation::Internal);
        assert_eq!(parse_navigation("http://127.0.0.1:9387/app.html", port), Navigation::Internal);
        assert_eq!(parse_navigation("http://localhost:9387/panel.html", port),
                   Navigation::Browser("/panel.html"));
        assert_eq!(parse_navigation("http://[::1]:9387/overlay.html", port),
                   Navigation::Browser("/overlay.html"));
        for blocked in [
            "https://127.0.0.1:9387/panel.html",
            "http://127.0.0.1:9999/panel.html",
            "http://192.168.0.10:9387/panel.html",
            "http://127.0.0.1.evil.com:9387/panel.html",
            "http://user@127.0.0.1:9387/panel.html",
            "http://127.0.0.1:9387/panel.html?x=1",
            "http://127.0.0.1:9387/%70anel.html",
            "http://127.0.0.1:9387/app.html/../panel.html",
            "file:///C:/Windows/System32/calc.exe",
            "ms-msdt:/id PCWDiagnostic",
            "http://127.0.0.1:9387\\@evil.com/panel.html",
        ] {
            assert_eq!(parse_navigation(blocked, port), Navigation::Block, "{blocked}");
        }
    }
}
