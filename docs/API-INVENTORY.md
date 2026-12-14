# Inventário de rotas /api/*

Estado real (2026-12-14): backend Rust em `src/main.rs` (axum) é a
fonte das rotas; a tabela abaixo registra a origem PowerShell
(`src/server/Routes.ps1`) e a fase do porte. Total no Rust: **36 rotas
`/api/*`, 40 pares método+rota** (27 herdadas + 9 novas; `/api/state` tem
GET/HEAD/POST). Contrato de métodos/405: `API_ROUTES` em `main.rs`
(inclui `/api/calendar`; `DELETE /api/pair/devices/{id}` existe no router
mas fora de `API_ROUTES`). Fora da API: `/` → `/panel.html` (permanente),
`/remote` → `/remote.html`, `/pair`, `/icons/{name}`, `/favicon.ico`
(204), `/cache/*` (`ServeDir`) e estáticos de `src/web/` embutidos
(rust-embed, fallback disco) — páginas: `panel/overlay/app/remote/pair/
not-found.html`, `manifest.webmanifest`, `sw.js`.

## Rotas novas no Rust (sem equivalente PowerShell)

| Método | Rota | Handler | Acesso / contrato |
|---|---|---|---|
| GET | `/api/events` | `events::events` | SSE: snapshot `state` imediato, `video` p/ telemetria, `ping` a cada 15 s; polling `/api/state` é fallback |
| GET | `/api/app/status` | `appstatus::status` | só localhost; versão/uptime/semana/download/OBS/log (50 linhas) p/ `/app.html` |
| POST | `/api/pair/token` | `pairing::pair_token` | só localhost; `{role?}` view/operate, token único 5 min, devolve URL `/pair?token=…`; 409 se LAN desligada |
| POST | `/api/pair/claim` | `pairing::pair_claim` | público no LAN; `{token,deviceName}`, papel vem do token; cookie `meetingpanel_session` HttpOnly SameSite=Lax (view 30 d, operate 12 h) |
| GET | `/api/pair/devices` | `pairing::pair_devices` | só localhost; lista sem hashes |
| DELETE | `/api/pair/devices/{id}` | `pairing::pair_revoke` | só localhost; revoga sessão |
| POST | `/api/obs/password` | `obs::set_password` | só localhost + CSRF; vazio apaga; senha fora do state (`storage/runtime/obs-password.txt`) |
| GET | `/api/update/check` | `selfupdate::check` | só localhost; GitHub Releases, somente leitura |
| POST | `/api/update/apply` | `selfupdate::apply` | só localhost + CSRF; SHA-256 do asset + health-check do binário novo, troca com `.old.exe` e reinicia |

Fora da API: `GET /icons/icon-192.png|icon-512.png|icon-maskable-512.png`
(`icons::icon`, PNG gerado em runtime, cache 1 d; outro nome = 404) e
`/remote` (controle mobile/PWA, papel view/operate).

Acesso LAN (`auth.rs`, só com `settings.lanEnabled` no bind; senão
loopback): remoto exige Host IP privado/loopback e sessão pareada, exceto
`/pair`, claim e assets do pareamento. `view` lê allowlist
(health/state/events/video-state/calendar/languages/song-catalog/
preflight + estáticos/cache); `operate` soma POST timer/action/video/
speaker/notification com sinal CSRF. Pair-admin, update, shutdown,
settings, upload, refresh, program, meeting-type, weekend-opening-song,
obs/password, import-playlist, `/app.html` e `/overlay.html` são
localhost-only mesmo para operate. Loopback com Host de domínio é
recusado (DNS rebinding).

| Método | Rota | Handler (arquivo) | Fase |
|---|---|---|---|
| GET/HEAD | `/api/health` | inline em Routes.ps1 | 1 |
| GET/HEAD | `/api/state` | `Send-StateResponse` (Http.ps1) | 1 |
| GET | `/api/calendar` | `Get-CalendarInfo` (Calendar.ps1) | 4* |
| POST | `/api/state` | `Update-StateFromRequest` (StateUpdates.ps1) | 2 |
| POST | `/api/settings` | `Update-SettingsFromRequest` (StateUpdates.ps1) | 2 |
| POST | `/api/timer` | `Invoke-TimerAction` (Timer.ps1) | 2 |
| POST | `/api/speaker` | `Invoke-SpeakerToggle` (StateUpdates.ps1) | 2 |
| POST | `/api/program` | `Update-ProgramFromRequest` (StateUpdates.ps1) | 2 |
| POST | `/api/action` | despacho: speaker/nextCue/timeline/timer/apresentação (Operation.ps1, StateUpdates.ps1, Timer.ps1) | 2 |
| POST | `/api/notification` | `Add-NotificationFromRequest` (StateUpdates.ps1) | 2 |
| POST | `/api/meeting-type` | `Switch-MeetingType` (Meetings.ps1) | 2 |
| POST | `/api/video` | `Invoke-VideoCommand` (Media.ps1) | 2 |
| GET/HEAD | `/api/video/state` | `Send-VideoStateResponse` (Http.ps1) | 2 |
| POST | `/api/shutdown` | inline em Routes.ps1 (`StopRequested`) | 2 |
| POST | `/api/media` | `Update-MediaLibrary` + `Reconcile-MediaLibrary` (Media.ps1) | 3 |
| POST | `/api/media/upload` | `Receive-MediaUpload` (Media.ps1) | 3 |
| POST | `/api/video/upload` | `Receive-VideoUpload` (Media.ps1) | 3 |
| POST | `/api/weekend-opening-song` | `Set-WeekendOpeningSong` (Meetings.ps1) | 3 |
| POST | `/api/refresh` | `Start-ManualMeetingPreparation` (Workers.ps1) | 4 |
| GET | `/api/languages` | inline + `Get-ConfiguredSourceLanguages`/`Get-SourceProfile` (SourceRegistry.ps1) | 4 |
| GET | `/api/sources/status` | `Get-JwLibraryStatus` (JwLibrary.ps1) + `Get-WolCatalogStatus` (WolCatalog.ps1) | 4 |
| GET | `/api/catalog/status` | `Get-WolCatalogStatus` (WolCatalog.ps1) | 4 |
| POST | `/api/catalog/refresh` | `Start-BackgroundWolCatalogRefresh` (Workers.ps1) | 4 |
| GET | `/api/song-catalog` | `Get-MeetingSongCatalog` (Meetings.ps1) | 4 |
| POST | `/api/import-playlist` | `Import-JwlPlaylist` (Playlist.ps1) | 5 |
| POST | `/api/import-playlist/upload` | `Receive-JwlPlaylistUpload` (Playlist.ps1) | 5 |
| POST | `/api/import-playlist/commit` | `Commit-JwlPlaylistImport` (Playlist.ps1) + `Update-MediaLibrary` | 5 |
| GET | `/api/preflight` | `Get-PreflightReport` (Operation.ps1) | 6 |

Erros: exceção vira 400 `{ok,error,errorCode}` (em `/api/video` ganha
`code`/`field`/`sourceId`); rota conhecida com método errado = 405
`methodNotAllowed` + `allowedMethods`; `/api/*` desconhecida = 404 JSON.

\* `/api/calendar` não constava das fases nem do contrato PowerShell;
no Rust está em `API_ROUTES` (método errado = 405) e responde
Celebração/texto do ano/diário com cache em `storage/runtime/calendar.json`.

## Mais complexas

1. `POST /api/refresh` — dispara worker que baixa e monta a semana inteira
   (parsing JW/WOL, capas, mídia); maior superfície de regras.
2. `POST /api/import-playlist/commit` — staging com token, validação,
   gravação na biblioteca e reconciliação; depende do SQLite da playlist.
3. `POST /api/action` — multiplexa 5 famílias de ação sobre o estado ao vivo.
4. `POST /api/media` — CRUD + reconciliação com disco/cache a cada chamada.
5. `GET /api/sources/status` — agrega JW Library local, catálogo WOL e
   diagnósticos; no Rust responde 200 fora do Windows (indisponível).
