//! Windows shell: tray icon + the exe's own window (wry/tao, the
//! ArtCraft model — Rust core, web UI in a thin shell). The window
//! shows /app (status, active week, pairing QR, devices, update);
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
    /// Stay in the app window (/app, about:blank).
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
    if url
        .chars()
        .any(|c| c.is_control() || c.is_whitespace() || c == '\\')
    {
        return Navigation::Block;
    }
    let Some((scheme, rest)) = url.split_once("://") else {
        return Navigation::Block;
    };
    if !scheme.eq_ignore_ascii_case("http") {
        return Navigation::Block;
    }
    let Some((authority, path)) = rest.split_once('/') else {
        return Navigation::Block;
    };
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
        "/app" | "/app.html" => Navigation::Internal,
        "/panel" | "/panel.html" => Navigation::Browser("/panel"),
        "/overlay" | "/overlay.html" => Navigation::Browser("/overlay"),
        _ => Navigation::Block,
    }
}

/// What the health watcher concluded this round. Slow is a warning,
/// never a death sentence: a loaded PC (antivirus scan, Windows
/// update) can take >15 s to answer, and killing the process then
/// turned a slow start into no start. Only the server's own
/// port-busy marker (written after the bind definitively failed,
/// cleared at every boot) is fatal.
#[cfg(any(windows, test))]
#[derive(Debug, PartialEq, Eq)]
enum Health {
    Ready,
    Waiting,
    Slow,
    Failed,
}

#[cfg(any(windows, test))]
fn health_decision(ready: bool, marker_is_new: bool, elapsed_secs: u64, warned: bool) -> Health {
    if ready {
        Health::Ready
    } else if marker_is_new {
        Health::Failed
    } else if elapsed_secs >= 15 && !warned {
        Health::Slow
    } else {
        Health::Waiting
    }
}

#[cfg(windows)]
fn health_ok(port: u16) -> bool {
    use std::io::{Read, Write};
    let addr = std::net::SocketAddr::from(([127, 0, 0, 1], port));
    if let Ok(mut stream) =
        std::net::TcpStream::connect_timeout(&addr, std::time::Duration::from_millis(300))
    {
        let _ = stream.set_read_timeout(Some(std::time::Duration::from_millis(500)));
        if stream
            .write_all(b"GET /api/health HTTP/1.0\r\nHost: 127.0.0.1\r\n\r\n")
            .is_ok()
        {
            let mut body = String::new();
            let _ = stream.read_to_string(&mut body);
            return body.contains("\"appId\":\"meetingpanel\"");
        }
    }
    false
}

/// (mtime, text) of the port-busy marker, wherever the root landed.
#[cfg(windows)]
fn port_busy_marker() -> Option<(std::time::SystemTime, String)> {
    let dirs = [
        std::env::current_exe()
            .ok()
            .and_then(|exe| exe.parent().map(|dir| dir.to_path_buf())),
        std::env::var_os("LOCALAPPDATA")
            .map(|base| std::path::PathBuf::from(base).join("meetingpanel")),
        std::env::var_os("MEETINGPANEL_ROOT").map(std::path::PathBuf::from),
    ];
    dirs.into_iter().flatten().find_map(|dir| {
        let path = dir.join("storage/port-busy.txt");
        let modified = std::fs::metadata(&path).ok()?.modified().ok()?;
        let text = std::fs::read_to_string(&path).ok()?;
        (!text.trim().is_empty()).then_some((modified, text))
    })
}

#[cfg(windows)]
pub fn run(port: u16, autostart_launch: bool) {
    use tao::dpi::LogicalSize;
    use tao::event::{Event, WindowEvent};
    use tao::event_loop::{ControlFlow, EventLoopBuilder, EventLoopWindowTarget};
    use tao::window::{Window, WindowBuilder};
    use tray_icon::menu::{Menu, MenuEvent, MenuItem, PredefinedMenuItem};
    use tray_icon::{Icon, MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
    use wry::WebView;

    /// `path` is always one of our own constants (menu items or the
    /// navigation allowlist), never a URL from the webview.
    fn open_browser(port: u16, path: &'static str) {
        debug_assert!(matches!(path, "/panel" | "/overlay"));
        let url = format!("http://127.0.0.1:{port}{path}");
        let _ = std::process::Command::new("cmd")
            .args(["/C", "start", "", &url])
            .spawn();
    }

    /// Create the app window + webview. Only /app stays inside;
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
        let app_url = format!("http://127.0.0.1:{port}/app");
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
        Restore,
        ServerReady,
        ServerSlow,
        ServerFailed(String),
    }

    /// Bring the app window back: un-minimize, show, focus. A bare
    /// set_focus() on a minimized window looked like a dead tray icon.
    fn restore(window: &Window) {
        if window.is_minimized() {
            window.set_minimized(false);
        }
        window.set_visible(true);
        window.set_focus();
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

    // 32x32 logo B (brand/app-icon.svg) drawn in code so the exe needs
    // no icon asset: dark ground, paper screen, section stripes.
    let mut rgba = vec![0u8; 32 * 32 * 4];
    for y in 0..32u32 {
        for x in 0..32u32 {
            let mut acc = [0u32; 4];
            for dy in 0..2 {
                for dx in 0..2 {
                    let u = (2 * x + dx) as f32 / 64.0;
                    let v = (2 * y + dy) as f32 / 64.0;
                    let cx = u.clamp(0.20, 0.80);
                    let cy = v.clamp(0.20, 0.80);
                    let mut px = if (u - cx).hypot(v - cy) <= 0.20 {
                        [0x17, 0x15, 0x12, 255]
                    } else {
                        [0, 0, 0, 0]
                    };
                    let (gx, gy) = ((u - 0.08) / (0.84 / 64.0), (v - 0.08) / (0.84 / 64.0));
                    let rr = |rx: f32, ry: f32, w: f32, h: f32, rad: f32| {
                        let cx = gx.clamp(rx + rad, rx + w - rad);
                        let cy = gy.clamp(ry + rad, ry + h - rad);
                        (gx - cx).hypot(gy - cy) <= rad
                    };
                    if rr(7.0, 10.0, 50.0, 36.0, 7.0) || rr(25.0, 50.0, 14.0, 4.0, 2.0) {
                        px = [0xf6, 0xf5, 0xf2, 255];
                    }
                    for (i, (sy, w)) in [(17.0, 34.0), (27.0, 24.0), (37.0, 29.0)]
                        .iter()
                        .enumerate()
                    {
                        if rr(15.0, *sy, *w, 6.0, 3.0) {
                            px = [
                                [0x2a, 0x6b, 0x77, 255],
                                [0xab, 0x78, 0x00, 255],
                                [0x94, 0x29, 0x24, 255],
                            ][i];
                        }
                    }
                    for (a, c) in acc.iter_mut().zip(px) {
                        *a += c as u32;
                    }
                }
            }
            let at = ((y * 32 + x) * 4) as usize;
            rgba[at..at + 4].copy_from_slice(&acc.map(|c| (c / 4) as u8));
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
    // Without a tray there is no way back to a hidden server, so
    // closing the window then quits the whole app (see CloseRequested).
    let tray = builder.build().ok();
    let has_tray = tray.is_some();
    let _tray = tray;

    // Event-driven loop: menu/tray handlers wake tao through a proxy,
    // so the process sleeps in ControlFlow::Wait instead of polling.
    let event_loop = EventLoopBuilder::<TrayMsg>::with_user_event().build();
    let proxy = event_loop.create_proxy();
    // muda 0.22: the menu handler is an Arc<dyn Fn>, not a closure.
    MenuEvent::set_event_handler(Some(std::sync::Arc::new(move |event: MenuEvent| {
        let _ = proxy.send_event(TrayMsg::Menu(event.id.as_ref().to_string()));
    })));
    let proxy = event_loop.create_proxy();
    TrayIconEvent::set_event_handler(Some(move |event: TrayIconEvent| {
        // Single left click restores (menu is on right click); double
        // click kept for muscle memory.
        let restore = matches!(event, TrayIconEvent::DoubleClick { .. })
            || matches!(
                event,
                TrayIconEvent::Click {
                    button: MouseButton::Left,
                    button_state: MouseButtonState::Up,
                    ..
                }
            );
        if restore {
            let _ = proxy.send_event(TrayMsg::Restore);
        }
    }));

    // The app window: created on startup (unless opted out), destroyed
    // on close, recreated from the tray. `None` = no webview resident.
    let mut app_window: Option<(Window, WebView)> = None;
    // The window waits for /api/health: opening earlier races the
    // server thread and lands on a connection error page. Requests
    // before ready are queued, not dropped.
    let mut server_ready = false;
    // --autostart: tray only at logon; the window opens from the tray.
    let mut want_window = !autostart_launch && std::env::var_os("MEETINGPANEL_NO_WINDOW").is_none();
    {
        let proxy = event_loop.create_proxy();
        std::thread::spawn(move || {
            // Baseline: a marker left by a previous boot (the server
            // clears it at startup) is not this boot's failure.
            let baseline = port_busy_marker().map(|(mtime, _)| mtime);
            let started = std::time::Instant::now();
            let mut warned = false;
            loop {
                let marker = port_busy_marker();
                let marker_is_new = marker
                    .as_ref()
                    .is_some_and(|(mtime, _)| Some(*mtime) != baseline);
                match health_decision(
                    health_ok(port),
                    marker_is_new,
                    started.elapsed().as_secs(),
                    warned,
                ) {
                    Health::Ready => {
                        let _ = proxy.send_event(TrayMsg::ServerReady);
                        return;
                    }
                    Health::Failed => {
                        let reason = marker.map(|(_, text)| text).unwrap_or_else(|| {
                            format!("Porta {port} ocupada por outro programa ou o servidor não iniciou. Veja storage/meetingpanel.log.")
                        });
                        let _ = proxy.send_event(TrayMsg::ServerFailed(reason));
                        return;
                    }
                    Health::Slow => {
                        warned = true;
                        let _ = proxy.send_event(TrayMsg::ServerSlow);
                    }
                    Health::Waiting => {}
                }
                std::thread::sleep(std::time::Duration::from_millis(250));
            }
        });
    }

    // Definitive failure (port busy): reason shown in a real window,
    // not a tooltip nobody hovers before the process vanishes.
    let mut fatal_reason: Option<String> = None;
    fn open_error_window(
        target: &EventLoopWindowTarget<TrayMsg>,
        reason: &str,
    ) -> Option<(Window, WebView)> {
        let window = WindowBuilder::new()
            .with_title("Meeting Panel")
            .with_inner_size(LogicalSize::new(520.0, 320.0))
            .build(target)
            .ok()?;
        let escaped = reason.replace('&', "&amp;").replace('<', "&lt;");
        let html = format!(
            "<!doctype html><html lang=\"pt-BR\"><head><meta charset=\"utf-8\">\
             <style>body{{font:16px/1.55 system-ui,sans-serif;margin:32px;color:#292929;background:#f6f5f2}}             @media(prefers-color-scheme:dark){{body{{color:#f0efe9;background:#171a1b}}}}             h1{{font-size:20px}}p{{color:inherit;opacity:.85}}</style></head><body>             <h1>O Meeting Panel não conseguiu iniciar</h1><p>{escaped}</p>             <p>Feche esta janela para sair. O registro fica em storage/meetingpanel.log.</p>             </body></html>");
        let webview = wry::WebViewBuilder::new()
            .with_html(html)
            .build(&window)
            .ok()?;
        window.set_focus();
        Some((window, webview))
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
            Event::UserEvent(TrayMsg::ServerSlow) => {
                // Warn and keep waiting/retrying — never kill a slow
                // start. The window opens when health answers.
                eprintln!("meetingpanel: servidor demorando para responder; continuando a tentar…");
                if let Some(tray) = &_tray {
                    let _ = tray.set_tooltip(Some(
                        "Meeting Panel — iniciando, demorando mais que o normal…",
                    ));
                }
            }
            Event::UserEvent(TrayMsg::ServerFailed(reason)) => {
                eprintln!("meetingpanel: {reason}");
                if let Some(tray) = &_tray {
                    let _ = tray.set_tooltip(Some(reason.as_str()));
                }
                fatal_reason = Some(reason.clone());
                if app_window.is_none() {
                    app_window = open_error_window(target, &reason);
                }
                if app_window.is_none() {
                    // No window could be created: the reason is in
                    // stderr, the tooltip and the marker/log.
                    std::process::exit(2);
                }
            }
            Event::UserEvent(TrayMsg::Restore) => match &app_window {
                Some((window, _)) => restore(window),
                None if fatal_reason.is_some() => {
                    app_window = open_error_window(target, fatal_reason.as_deref().unwrap_or(""));
                }
                None if server_ready => app_window = open_window(target, port),
                None => want_window = true,
            },
            Event::UserEvent(TrayMsg::Menu(id)) => match id.as_str() {
                "app" => match &app_window {
                    Some((window, _)) => restore(window),
                    None if fatal_reason.is_some() => {
                        app_window =
                            open_error_window(target, fatal_reason.as_deref().unwrap_or(""));
                    }
                    None if server_ready => app_window = open_window(target, port),
                    None => want_window = true,
                },
                "panel" => open_browser(port, "/panel"),
                "overlay" => open_browser(port, "/overlay"),
                // Clean exit: ask the server to flush state, then leave
                // even if it does not answer.
                "quit" => {
                    request_shutdown(port);
                    std::process::exit(0);
                }
                _ => {}
            },
            // Destroy window + webview; the server keeps running in
            // the tray. No tray = no way back, so closing quits.
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                window_id,
                ..
            } if app_window
                .as_ref()
                .is_some_and(|(w, _)| w.id() == window_id) =>
            {
                app_window = None;
                if fatal_reason.is_some() {
                    std::process::exit(2);
                }
                if !has_tray {
                    request_shutdown(port);
                    std::process::exit(0);
                }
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
    if let Ok(mut stream) =
        std::net::TcpStream::connect_timeout(&addr, std::time::Duration::from_millis(500))
    {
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
    use super::{health_decision, parse_navigation, Health, Navigation};

    #[test]
    fn slow_health_warns_and_keeps_waiting_never_kills() {
        assert_eq!(health_decision(true, false, 99, true), Health::Ready);
        assert_eq!(health_decision(false, true, 1, false), Health::Failed);
        assert_eq!(health_decision(false, false, 14, false), Health::Waiting);
        assert_eq!(health_decision(false, false, 15, false), Health::Slow);
        // After the warning it just keeps retrying, however long.
        assert_eq!(health_decision(false, false, 3600, true), Health::Waiting);
    }

    #[test]
    fn navigation_allowlist_is_strict() {
        let port = 9387;
        assert_eq!(parse_navigation("about:blank", port), Navigation::Internal);
        assert_eq!(
            parse_navigation("http://127.0.0.1:9387/app", port),
            Navigation::Internal
        );
        assert_eq!(
            parse_navigation("http://localhost:9387/panel", port),
            Navigation::Browser("/panel")
        );
        assert_eq!(
            parse_navigation("http://[::1]:9387/overlay", port),
            Navigation::Browser("/overlay")
        );
        for blocked in [
            "https://127.0.0.1:9387/panel",
            "http://127.0.0.1:9999/panel",
            "http://192.168.0.10:9387/panel",
            "http://127.0.0.1.evil.com:9387/panel",
            "http://user@127.0.0.1:9387/panel",
            "http://127.0.0.1:9387/panel?x=1",
            "http://127.0.0.1:9387/%70anel.html",
            "http://127.0.0.1:9387/app/../panel",
            "file:///C:/Windows/System32/calc.exe",
            "ms-msdt:/id PCWDiagnostic",
            "http://127.0.0.1:9387\\@evil.com/panel",
        ] {
            assert_eq!(
                parse_navigation(blocked, port),
                Navigation::Block,
                "{blocked}"
            );
        }
    }
}
