//! LAN access control (phase 2 of docs/APP-PLAN.md).
//!
//! The server binds loopback unless `settings.lanEnabled` is on. When it
//! does bind the LAN, this module decides every request:
//!
//! - Loopback clients keep today's behavior (Host must be loopback or an
//!   IP literal — a domain Host from loopback is DNS rebinding).
//! - Remote clients must use an IP-literal Host (rebinding domains are
//!   rejected) and, except for the pairing page/claim, present a paired
//!   device session (cookie or bearer, see pairing.rs).
//! - Role "view" is read-only on an allowlist; role "operate" adds the
//!   operation POSTs (timer/action/video/speaker/notification).
//! - Pairing admin, shutdown, self-update, uploads, refresh, the app
//!   status page and the OBS overlay are localhost-only even for
//!   "operate" devices. Settings/program/meeting-type are operate
//!   (Andrey, bloco 11), settings narrowed to a key allowlist in
//!   update.rs so system keys (LAN, OBS, autostart, update) stay PC.
//! - Remote POSTs also need a CSRF signal a cross-site form cannot send:
//!   JSON content type (preflighted, and we send no CORS headers), the
//!   X-MeetingPanel-Action header, and a same-host Origin when present.
//!   The session cookie is SameSite=Lax on top of that.
//! - Loopback alone is not CSRF proof either: a cross-site page in the
//!   operator's browser can POST to 127.0.0.1 (Host passes), so mutating
//!   localhost-only routes also require the X-MeetingPanel-Action header
//!   or a loopback Origin/Referer (selfupdate::csrf_ok). The panel/app
//!   always send one (same-origin fetch/XHR Origin, header on app calls).
//!   The operate POSTs stay exempt from the header proof: they are the
//!   documented Stream Deck surface (docs/STREAM-DECK.md) and only run
//!   the meeting. They are not exempt from a foreign Origin/Referer or
//!   `Sec-Fetch-Site: cross-site` (SEC-01): a browser page always sends
//!   one of those on a cross-site POST, a Stream Deck/local client
//!   sends neither (or a loopback Origin, like the panel/overlay).

use std::net::IpAddr;

#[derive(Debug, PartialEq, Eq)]
pub enum Access {
    Allow,
    Deny(u16, &'static str, &'static str),
    /// 302 to a path (never permanent: a device promoted to "operate"
    /// must not stay pinned by a cached redirect).
    Redirect(&'static str),
}

/// How much of the state snapshot a client may receive on `/api/state`,
/// the SSE stream and `/api/history` (history itself is never streamed). Loopback and the "operate" role get the full
/// snapshot the panel/remote render from; "view" — and, fail-closed,
/// any unknown or missing remote role — gets the reduced projection
/// (`store::view_projection`).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SnapshotAccess {
    Full,
    Reduced,
}

/// Paired-session token of a remote request, injected by the auth
/// middleware so long-lived handlers (SSE) can re-authenticate instead
/// of trusting the role frozen at connect time. Never logged/served.
#[derive(Debug, Clone)]
pub struct SessionToken(pub String);

/// True when the request came from a paired remote device (never
/// loopback). Handlers with a narrower remote scope (settings key
/// allowlist) read this; loopback keeps the full surface.
#[derive(Debug, Clone, Copy)]
pub struct RemoteClient(pub bool);

pub fn snapshot_access(client_is_loopback: bool, role: Option<&str>) -> SnapshotAccess {
    if client_is_loopback || role == Some("operate") {
        SnapshotAccess::Full
    } else {
        SnapshotAccess::Reduced
    }
}

const FORBIDDEN: Access = Access::Deny(403, "forbidden", "Acesso não permitido neste endereço.");
const UNAUTHORIZED: Access = Access::Deny(
    401,
    "pairingRequired",
    "Este aparelho não está pareado. Leia o QR code na tela do servidor.",
);
const VIEW_ONLY: Access = Access::Deny(
    403,
    "viewOnly",
    "Este aparelho está pareado só para ver. Peça o papel de operar no PC.",
);
const LOCAL_ONLY: Access = Access::Deny(
    403,
    "localhostOnly",
    "Esta ação só pode ser feita no computador do servidor.",
);

/// Everything the decision needs, extracted by the middleware in main.rs.
pub struct RequestInfo<'a> {
    pub method: &'a str,
    pub path: &'a str,
    pub client_is_loopback: bool,
    pub lan_bound: bool,
    pub host: &'a str,
    /// Paired role for remote clients: Some("view" | "operate").
    pub role: Option<&'a str>,
    /// JSON content type or X-MeetingPanel-Action header present.
    pub csrf_signal: bool,
    /// Origin/Referer absent or same host as the Host header.
    pub origin_ok: bool,
    /// X-MeetingPanel-Action header or loopback Origin/Referer present
    /// (selfupdate::csrf_ok); required for mutating localhost-only routes.
    pub local_csrf_ok: bool,
    /// Accept header asks for HTML (browser navigation, not fetch/API).
    pub accept_html: bool,
    /// `Sec-Fetch-Site: cross-site` present (browser cross-site fetch/
    /// form; local clients and same-origin pages never send it).
    pub sec_fetch_cross_site: bool,
}

const CSRF: Access = Access::Deny(403, "csrfRejected", "Solicitação recusada por segurança.");

/// Hostname part of a Host header (no port, brackets kept for IPv6).
fn hostname(host: &str) -> &str {
    let host = host.trim();
    if let Some(rest) = host.strip_prefix('[') {
        if let Some(end) = rest.find(']') {
            return &host[..end + 2];
        }
    }
    host.split(':').next().unwrap_or(host)
}

fn host_ip(host: &str) -> Option<IpAddr> {
    hostname(host)
        .trim_matches(|c| c == '[' || c == ']')
        .parse()
        .ok()
}

fn host_is_loopback(host: &str) -> bool {
    matches!(hostname(host), "127.0.0.1" | "localhost" | "[::1]" | "")
        || host_ip(host).is_some_and(|ip| ip.is_loopback())
}

/// Remote Host must be a private/loopback IP literal: the phone reaches
/// us by the PC's LAN address, never by a name an attacker controls.
fn host_is_lan_ip(host: &str) -> bool {
    match host_ip(host) {
        Some(IpAddr::V4(ip)) => ip.is_private() || ip.is_loopback() || ip.is_link_local(),
        Some(IpAddr::V6(ip)) => {
            ip.is_loopback() || (ip.segments()[0] & 0xfe00) == 0xfc00 // unique-local
        }
        None => false,
    }
}

/// Reachable remotely without a session: only the pairing flow itself.
fn is_public(method: &str, path: &str) -> bool {
    // The pair page's own assets (stylesheet/manifest/icon) carry no data.
    if matches!(method, "GET" | "HEAD")
        && (path.starts_with("/icons/")
            || matches!(
                path,
                "/ui-kit.css" | "/mobile-kit.css" | "/mobile-kit.js" | "/manifest.webmanifest"
            ))
    {
        return true;
    }
    matches!(
        (method, path),
        ("GET" | "HEAD", "/pair" | "/pair.html" | "/favicon.ico") | ("POST", "/api/pair/claim")
    )
}

/// Never reachable remotely, whatever the role.
fn is_localhost_only(method: &str, path: &str) -> bool {
    if path.starts_with("/api/pair/devices")
        || path.starts_with("/api/update/")
        || path.starts_with("/api/import-playlist")
    {
        return true;
    }
    match path {
        "/api/pair/token"
        | "/api/shutdown"
        | "/api/app/status"
        | "/api/app/focus"
        | "/api/autostart"
        | "/api/profiles"
        | "/api/backup"
        | "/api/backup/restore"
        | "/api/backup/undo"
        | "/api/diagnostics"
        | "/api/congregations"
        | "/api/rehearsal"
        | "/api/cache/prune"
        | "/api/obs/scenes"
        | "/api/media/upload"
        | "/api/video/upload"
        | "/api/catalog/refresh"
        | "/api/obs/password"
        | "/app.html"
        | "/overlay.html"
        | "/app"
        | "/overlay" => true,
        "/api/history" => method != "GET" && method != "HEAD",
        "/api/state" => method != "GET" && method != "HEAD",
        _ => false,
    }
}

/// Read-only API a paired "view" device may use.
fn is_view_api(path: &str) -> bool {
    matches!(
        path,
        "/api/health"
            | "/api/state"
            | "/api/events"
            | "/api/video/state"
            | "/api/calendar"
            | "/api/languages"
            | "/api/session"
            | "/api/song-catalog"
            | "/api/preflight"
            | "/api/history"
    )
}

/// Operation POSTs an "operate" device may use. Beyond running the
/// meeting, "operate" is the modify permission (Andrey, v2.7.0): it may
/// edit meeting content from the phone — media library entries
/// (save/delete/restore), the weekend opening song and the loaded week
/// — almost 1:1 with the panel. Bloco 11 (Andrey): settings (key
/// allowlist in update.rs), program edits and meeting-type are
/// operate too. System surface stays localhost-only: profile
/// management (switching is operate, below), uploads, backup,
/// update, shutdown, rehearsal.
fn is_operate_api(path: &str) -> bool {
    matches!(
        path,
        "/api/timer"
            | "/api/action"
            | "/api/video"
            | "/api/speaker"
            | "/api/notification"
            | "/api/media"
            | "/api/weekend-opening-song"
            | "/api/refresh"
            // Andrey: quem opera pode trocar a congregação pelo celular.
            // Só a troca: criar/editar/excluir/exportar segue só no PC
            // (/api/profiles continua localhost-only).
            | "/api/profiles/switch"
            | "/api/settings"
            | "/api/program"
            | "/api/meeting-type"
    )
}

/// Loopback mutations that still need the local CSRF proof even though
/// an operate device may use them remotely: a cross-site page in the
/// operator's browser must not delete media or swap the week.
fn needs_local_csrf(method: &str, path: &str) -> bool {
    is_localhost_only(method, path)
        || matches!(
            path,
            "/api/media"
                | "/api/weekend-opening-song"
                | "/api/refresh"
                | "/api/settings"
                | "/api/program"
                | "/api/meeting-type"
        )
}

pub fn authorize(info: &RequestInfo) -> Access {
    if info.client_is_loopback {
        // Local operator: full access, but a domain Host means a web page
        // resolved its name to us (DNS rebinding) — keep rejecting it.
        if !host_is_loopback(info.host) && host_ip(info.host).is_none() {
            return FORBIDDEN;
        }
        // Cross-site CSRF from the operator's browser arrives from
        // loopback with a loopback Host; only the header/Origin proof
        // separates it from the panel. Operate POSTs (Stream Deck) and
        // reads stay exempt from the proof, but no loopback mutation
        // may carry a foreign Origin/Referer or Sec-Fetch-Site:
        // cross-site (SEC-01) — a browser always sends one of those,
        // a local automation sends neither.
        if !matches!(info.method, "GET" | "HEAD") {
            if needs_local_csrf(info.method, info.path) && !info.local_csrf_ok {
                return CSRF;
            }
            if !info.origin_ok || info.sec_fetch_cross_site {
                return CSRF;
            }
        }
        return Access::Allow;
    }
    // Remote client: only possible when LAN bind was opted into.
    if !info.lan_bound || !host_is_lan_ip(info.host) {
        return FORBIDDEN;
    }
    if is_public(info.method, info.path) {
        return Access::Allow;
    }
    let Some(role) = info.role else {
        // Browser navigation without a session (expired/revoked cookie,
        // bookmarked /remote): land on the pairing page with a plain
        // explanation instead of a raw 401 JSON in the address bar.
        // API/fetch callers keep the 401 JSON with errorCode.
        if info.accept_html
            && matches!(info.method, "GET" | "HEAD")
            && matches!(
                info.path,
                "/" | "/remote" | "/remote.html" | "/panel" | "/panel.html" | "/app" | "/app.html"
            )
        {
            return Access::Redirect("/pair?notice=expired");
        }
        return UNAUTHORIZED;
    };
    // The panel is the operator surface; a view-only device landing on
    // it got a broken half-panel (reduced snapshot, 403s). Send it to
    // its real surface with an explanation. Operate keeps today's
    // behavior; loopback returned above and never reaches this.
    if role != "operate"
        && matches!(info.method, "GET" | "HEAD")
        && matches!(info.path, "/" | "/panel" | "/panel.html")
    {
        return Access::Redirect("/remote?notice=view-only");
    }
    if info.path == "/api/history" && !matches!(role, "view" | "operate") {
        return FORBIDDEN;
    }
    if is_localhost_only(info.method, info.path) {
        return LOCAL_ONLY;
    }
    let read = matches!(info.method, "GET" | "HEAD");
    if read {
        // Static panel assets and cached media, plus the view API.
        // Unknown /api/* routes stay closed.
        if info.path.starts_with("/api/") && !is_view_api(info.path) {
            return FORBIDDEN;
        }
        return Access::Allow;
    }
    if role != "operate" {
        return VIEW_ONLY;
    }
    if !is_operate_api(info.path) {
        return LOCAL_ONLY;
    }
    if !info.csrf_signal || !info.origin_ok {
        return CSRF;
    }
    Access::Allow
}

/// Session token from the pairing cookie or an Authorization bearer.
pub fn session_token(cookie: Option<&str>, authorization: Option<&str>) -> Option<String> {
    if let Some(value) = authorization {
        if let Some(token) = value.strip_prefix("Bearer ").map(str::trim) {
            if !token.is_empty() {
                return Some(token.to_string());
            }
        }
    }
    cookie?.split(';').find_map(|part| {
        part.trim()
            .strip_prefix("meetingpanel_session=")
            .map(str::trim)
            .filter(|token| !token.is_empty())
            .map(str::to_string)
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn remote<'a>(method: &'a str, path: &'a str, role: Option<&'a str>) -> RequestInfo<'a> {
        RequestInfo {
            method,
            path,
            client_is_loopback: false,
            lan_bound: true,
            host: "192.168.0.10:9387",
            role,
            csrf_signal: true,
            origin_ok: true,
            local_csrf_ok: true,
            accept_html: true,
            sec_fetch_cross_site: false,
        }
    }

    fn loopback<'a>(method: &'a str, path: &'a str) -> RequestInfo<'a> {
        let mut info = remote(method, path, None);
        info.client_is_loopback = true;
        info.lan_bound = false;
        info.host = "127.0.0.1:9387";
        info
    }

    #[test]
    fn loopback_keeps_full_access_but_rejects_rebinding() {
        let mut info = remote("POST", "/api/shutdown", None);
        info.client_is_loopback = true;
        info.lan_bound = false;
        info.host = "127.0.0.1:9387";
        assert_eq!(authorize(&info), Access::Allow);
        info.host = "evil.example:9387";
        assert_eq!(authorize(&info), FORBIDDEN);
    }

    #[test]
    fn remote_needs_lan_bind_and_ip_host() {
        let mut info = remote("GET", "/api/state", Some("view"));
        info.lan_bound = false;
        assert_eq!(authorize(&info), FORBIDDEN);
        info.lan_bound = true;
        info.host = "evil.example:9387";
        assert_eq!(authorize(&info), FORBIDDEN);
        info.host = "8.8.8.8:9387";
        assert_eq!(authorize(&info), FORBIDDEN);
    }

    #[test]
    fn pairing_flow_is_the_only_public_surface() {
        assert_eq!(authorize(&remote("GET", "/pair", None)), Access::Allow);
        assert_eq!(
            authorize(&remote("POST", "/api/pair/claim", None)),
            Access::Allow
        );
        // /panel and /app navigations redirect too (accept_html in
        // this helper); without the HTML accept they stay 401 below.
        assert_eq!(authorize(&remote("GET", "/api/state", None)), UNAUTHORIZED);
        // session_info's local/operate fallback is loopback-only: a
        // remote caller without a paired session never reaches it.
        assert_eq!(
            authorize(&remote("GET", "/api/session", None)),
            UNAUTHORIZED
        );
        assert_eq!(
            authorize(&remote("GET", "/cache/x.jpg", None)),
            UNAUTHORIZED
        );
        // Unauthenticated HTML navigation (/, /remote, /panel, /app) redirects to
        // pairing; the API (and non-HTML fetch) keeps 401 JSON.
        for path in [
            "/",
            "/remote",
            "/remote.html",
            "/panel",
            "/panel.html",
            "/app",
            "/app.html",
        ] {
            assert_eq!(
                authorize(&remote("GET", path, None)),
                Access::Redirect("/pair?notice=expired"),
                "{path}"
            );
            let mut fetch = remote("GET", path, None);
            fetch.accept_html = false;
            assert_eq!(authorize(&fetch), UNAUTHORIZED, "fetch {path}");
        }
        assert_eq!(authorize(&remote("GET", "/api/state", None)), UNAUTHORIZED);
        assert_eq!(authorize(&remote("POST", "/remote", None)), UNAUTHORIZED);
    }

    #[test]
    fn view_is_read_only_allowlist() {
        assert_eq!(
            authorize(&remote("GET", "/api/state", Some("view"))),
            Access::Allow
        );
        assert_eq!(
            authorize(&remote("GET", "/api/events", Some("view"))),
            Access::Allow
        );
        assert_eq!(
            authorize(&remote("GET", "/panel.html", Some("view"))),
            Access::Redirect("/remote?notice=view-only")
        );
        for path in ["/", "/panel"] {
            assert_eq!(
                authorize(&remote("GET", path, Some("view"))),
                Access::Redirect("/remote?notice=view-only"),
                "{path}"
            );
            assert_eq!(
                authorize(&remote("GET", path, Some("operate"))),
                Access::Allow,
                "{path}"
            );
        }
        assert_eq!(
            authorize(&remote("HEAD", "/panel", Some("view"))),
            Access::Redirect("/remote?notice=view-only")
        );
        assert_eq!(
            authorize(&remote("GET", "/remote", Some("view"))),
            Access::Allow
        );
        assert_eq!(
            authorize(&remote("POST", "/panel", Some("view"))),
            VIEW_ONLY
        );
        assert_eq!(
            authorize(&remote("GET", "/api/sources/status", Some("view"))),
            FORBIDDEN
        );
        assert_eq!(
            authorize(&remote("POST", "/api/timer", Some("view"))),
            VIEW_ONLY
        );
    }

    #[test]
    fn operate_runs_the_meeting_but_not_the_server() {
        for path in [
            "/api/timer",
            "/api/action",
            "/api/video",
            "/api/speaker",
            "/api/media",
            "/api/weekend-opening-song",
            "/api/refresh",
            "/api/profiles/switch",
            "/api/settings",
            "/api/program",
            "/api/meeting-type",
        ] {
            assert_eq!(
                authorize(&remote("POST", path, Some("operate"))),
                Access::Allow,
                "{path}"
            );
        }
        // Real methods from the route table in main.rs.
        for (method, path) in [
            ("POST", "/api/pair/token"),
            ("GET", "/api/pair/devices"),
            ("POST", "/api/shutdown"),
            ("POST", "/api/update/apply"),
            ("GET", "/api/update/check"),
            ("POST", "/api/media/upload"),
            ("POST", "/api/video/upload"),
            ("POST", "/api/import-playlist/commit"),
            ("POST", "/api/profiles"),
            ("GET", "/api/congregations"),
            ("GET", "/api/backup"),
            ("POST", "/api/backup/restore"),
            ("POST", "/api/backup/undo"),
            ("POST", "/api/cache/prune"),
            ("GET", "/api/diagnostics"),
            ("POST", "/api/rehearsal"),
            ("GET", "/api/obs/scenes"),
            ("POST", "/api/obs/password"),
            ("POST", "/api/autostart"),
        ] {
            assert_eq!(
                authorize(&remote(method, path, Some("operate"))),
                LOCAL_ONLY,
                "{method} {path}"
            );
        }
        assert_eq!(
            authorize(&remote("DELETE", "/api/pair/devices/abc", Some("operate"))),
            LOCAL_ONLY
        );
        assert_eq!(
            authorize(&remote("GET", "/app.html", Some("operate"))),
            LOCAL_ONLY
        );
        assert_eq!(
            authorize(&remote("GET", "/overlay.html", Some("operate"))),
            LOCAL_ONLY
        );
        assert_eq!(
            authorize(&remote("POST", "/api/state", Some("operate"))),
            LOCAL_ONLY
        );
        // View-only never edits, not even the new content routes.
        for path in [
            "/api/media",
            "/api/weekend-opening-song",
            "/api/refresh",
            "/api/speaker",
            "/api/settings",
            "/api/program",
            "/api/meeting-type",
        ] {
            assert_eq!(
                authorize(&remote("POST", path, Some("view"))),
                VIEW_ONLY,
                "view {path}"
            );
        }
    }

    #[test]
    fn operate_post_needs_csrf_signal() {
        let mut info = remote("POST", "/api/action", Some("operate"));
        info.csrf_signal = false;
        assert!(matches!(
            authorize(&info),
            Access::Deny(403, "csrfRejected", _)
        ));
        info.csrf_signal = true;
        info.origin_ok = false;
        assert!(matches!(
            authorize(&info),
            Access::Deny(403, "csrfRejected", _)
        ));
    }

    #[test]
    fn loopback_mutating_local_only_needs_csrf_proof() {
        // Without header/loopback Origin (cross-site browser POST, or a
        // bare local client): destructive/localhost-only mutations refuse.
        for (method, path) in [
            ("POST", "/api/settings"),
            ("POST", "/api/profiles"),
            ("POST", "/api/backup/restore"),
            ("POST", "/api/backup/undo"),
            ("POST", "/api/cache/prune"),
            ("POST", "/api/media"),
            ("POST", "/api/media/upload"),
            ("POST", "/api/video/upload"),
            ("POST", "/api/import-playlist/upload"),
            ("POST", "/api/program"),
            ("POST", "/api/meeting-type"),
            ("POST", "/api/refresh"),
            ("POST", "/api/shutdown"),
            ("POST", "/api/update/apply"),
            ("POST", "/api/pair/token"),
            ("DELETE", "/api/pair/devices/abc"),
            ("POST", "/api/state"),
            ("POST", "/api/obs/password"),
            ("POST", "/api/rehearsal"),
            ("POST", "/api/autostart"),
        ] {
            let mut info = loopback(method, path);
            info.local_csrf_ok = false;
            assert_eq!(authorize(&info), CSRF, "{method} {path} sem prova");
            info.local_csrf_ok = true;
            assert_eq!(
                authorize(&info),
                Access::Allow,
                "{method} {path} com Origin loopback/header"
            );
        }
        // Documented Stream Deck surface stays header-free (no Origin,
        // no Sec-Fetch-Site: origin_ok defaults true in the helper).
        for path in [
            "/api/action",
            "/api/timer",
            "/api/speaker",
            "/api/video",
            "/api/notification",
        ] {
            let mut info = loopback("POST", path);
            info.local_csrf_ok = false;
            assert_eq!(authorize(&info), Access::Allow, "Stream Deck {path}");
            // SEC-01: the same POST from a cross-site browser page
            // (foreign Origin, or Sec-Fetch-Site: cross-site with the
            // Origin stripped) is refused even on the operate surface.
            info.origin_ok = false;
            assert_eq!(authorize(&info), CSRF, "Origin externo {path}");
            info.origin_ok = true;
            info.sec_fetch_cross_site = true;
            assert_eq!(authorize(&info), CSRF, "sec-fetch cross-site {path}");
        }
        // Reads are not mutations.
        for path in [
            "/api/backup",
            "/api/congregations",
            "/api/diagnostics",
            "/api/state",
        ] {
            let mut info = loopback("GET", path);
            info.local_csrf_ok = false;
            assert_eq!(authorize(&info), Access::Allow, "GET {path}");
        }
    }

    #[test]
    fn snapshot_access_full_only_for_loopback_and_operate() {
        assert_eq!(snapshot_access(true, None), SnapshotAccess::Full);
        assert_eq!(
            snapshot_access(false, Some("operate")),
            SnapshotAccess::Full
        );
        assert_eq!(
            snapshot_access(false, Some("view")),
            SnapshotAccess::Reduced
        );
        // Fail-closed: unknown or missing remote role = minimal projection.
        assert_eq!(
            snapshot_access(false, Some("admin")),
            SnapshotAccess::Reduced
        );
        assert_eq!(snapshot_access(false, Some("")), SnapshotAccess::Reduced);
        assert_eq!(snapshot_access(false, None), SnapshotAccess::Reduced);
    }

    #[test]
    fn session_token_from_cookie_or_bearer() {
        assert_eq!(
            session_token(Some("a=1; meetingpanel_session=tok; b=2"), None).as_deref(),
            Some("tok")
        );
        assert_eq!(
            session_token(None, Some("Bearer tok2")).as_deref(),
            Some("tok2")
        );
        assert_eq!(session_token(Some("meetingpanel_session="), None), None);
        assert_eq!(session_token(None, None), None);
    }
    #[test]
    fn history_is_read_only_on_lan() {
        assert_eq!(
            authorize(&remote("GET", "/api/history", None)),
            UNAUTHORIZED
        );
        assert_eq!(
            authorize(&remote("GET", "/api/history", Some("view"))),
            Access::Allow
        );
        assert_eq!(
            authorize(&remote("GET", "/api/history", Some("operate"))),
            Access::Allow
        );
        assert_eq!(
            authorize(&remote("HEAD", "/api/history", Some("view"))),
            Access::Allow
        );
        assert_eq!(
            authorize(&remote("GET", "/api/history", Some("admin"))),
            FORBIDDEN
        );
        assert_eq!(
            authorize(&remote("POST", "/api/history", Some("view"))),
            LOCAL_ONLY
        );
        assert_eq!(
            authorize(&remote("POST", "/api/history", Some("operate"))),
            LOCAL_ONLY
        );
        assert_eq!(
            authorize(&remote("DELETE", "/api/history", Some("operate"))),
            LOCAL_ONLY
        );
        let mut local_post = loopback("POST", "/api/history");
        local_post.local_csrf_ok = false;
        assert_eq!(authorize(&local_post), CSRF);
        local_post.local_csrf_ok = true;
        assert_eq!(authorize(&local_post), Access::Allow);
    }
}
