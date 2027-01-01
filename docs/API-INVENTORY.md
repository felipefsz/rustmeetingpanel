# Inventário de rotas /api/*

Estado real (atualizado 2026-12-26; pública 2.7.0, código 2.8.0 em desenvolvimento):
backend Rust oficial na `main` (`src/main.rs`, axum) é a fonte das
rotas; a tabela abaixo registra a origem PowerShell legado
(`legacy/ps1/server/Routes.ps1`) e a fase do porte. Total no Rust:
**50 rotas `/api/*`, 55 pares método+rota** (`/api/state` tem
GET/HEAD/POST; health e video/state têm GET/HEAD; history GET/POST).
Contrato de métodos/405: `API_ROUTES` em `main.rs` (50 entradas,
inclui `DELETE /api/pair/devices/{id}`). Fora da API: URLs limpas `/` → `/panel`
(permanente), `/panel`, `/overlay`, `/app`, `/remote`, `/guide`
(guia embutido de `docs/guide.html`), `/pair` (as formas `.html`
seguem aceitas como estáticos), `/icons/{name}`, `/favicon.ico`
(204), `/cache/*` (`ServeDir` atrás de allowlist de extensões de
mídia/fonte — SEC-03; o resto da árvore de cache é 404) e estáticos de `src/web/` embutidos
(rust-embed, fallback disco) — páginas: `panel/overlay/app/remote/pair/
not-found.html`, `manifest.webmanifest`, `sw.js`.

## Rotas novas no Rust (sem equivalente PowerShell)

| Método | Rota | Handler | Acesso / contrato |
|---|---|---|---|
| GET | `/api/events` | `events::events` | SSE: snapshot `state` imediato, `video` p/ telemetria, `ping` a cada 15 s; polling `/api/state` é fallback |
| POST | `/api/app/focus` | `appstatus::focus` | só localhost + CSRF; traz a janela do app p/ frente |
| POST | `/api/profiles/switch` | `profiles::switch` | operate (trocar congregação p/ operar pode no celular) + CSRF; `confirmLive` com reunião ao vivo |
| GET | `/api/app/status` | `appstatus::status` | só localhost; versão/uptime/semana/download/OBS/log (50 linhas) p/ `/app`; `updateProgress {phase,percent,writtenBytes,totalBytes}` (percent null = indeterminado) p/ barra da janela nativa |
| POST | `/api/pair/token` | `pairing::pair_token` | só localhost; `{role?}` view/operate, token único 5 min, devolve URL `/pair?token=…`; 409 se LAN desligada |
| POST | `/api/pair/claim` | `pairing::pair_claim` | público no LAN; `{token,deviceName}`, papel vem do token; cookie `meetingpanel_session` HttpOnly SameSite=Lax (view 30 d, operate 12 h sem uso, renovação deslizante até teto absoluto de 30 d do pareamento) |
| GET | `/api/pair/devices` | `pairing::pair_devices` | só localhost; lista sem hashes |
| DELETE | `/api/pair/devices/{id}` | `pairing::pair_revoke` | só localhost; revoga sessão |
| POST | `/api/obs/password` | `obs::set_password` | só localhost + CSRF; vazio apaga; senha fora do state (`storage/runtime/obs-password.txt`) |
| GET | `/api/update/check` | `selfupdate::check` | só localhost; GitHub Releases, somente leitura |
| POST | `/api/update/apply` | `selfupdate::apply` | só localhost + CSRF; SHA-256 do asset + health-check do binário novo, troca com `.old.exe` e reinicia |
| GET | `/api/session` | `pairing::session_info` | papel/nome/expiração do aparelho chamador + reemite o cookie com a expiração renovada; sem sessão pareada responde local/operate (allowlist view) |
| GET | `/api/congregations` | `calendar::congregations` | só localhost; proxy hub.jw.org: `?q=<nome>` busca, `?guid=<uuid>` confere congregação salva, `?details=<uuid>&name=<nome>` circuito da congregação (donate API pública) + opções de assembleia/congresso ao redor |
| POST | `/api/profiles` | `profiles::profiles_post` | só localhost + CSRF; `{action: create\|update\|delete\|switch\|export\|import, id?, profile?, profileFile?, confirmLive?, confirmOverwrite?}`; troca/substituição com reunião ao vivo = 409 sem confirmação; import colidindo = 409 sem `confirmOverwrite` |
| GET/POST | `/api/history` | `history::history_get/history_post` | GET/HEAD pareado na LAN (view: só perfil ativo; operate/loopback: todos; resposta sanitizada e com teto; fora de `/api/state`/SSE); POST só localhost + CSRF `{action: delete\|clear, id?, profileId?}` |
| GET | `/api/backup` | `backup::export` | só localhost; exporta settings/perfis/mídias/oradores, nunca segredos (senha OBS/sessões fora) |
| POST | `/api/backup/restore` | `backup::restore` | só localhost + CSRF; sem `confirm` devolve resumo; guarda ponto de desfazer e exige `confirmLive` com reunião ao vivo |
| POST | `/api/backup/undo` | `backup::undo_restore` | só localhost + CSRF; desfaz a última restauração (consome o ponto) |
| GET | `/api/diagnostics` | `backup::diagnostics` | só localhost; texto de diagnóstico redigido (versão/sistema/semana/cache/LAN/OBS) |
| POST | `/api/rehearsal` | `action::rehearsal` | só localhost + CSRF; `{enabled}` legado oculto do modo ensaio removido da UI na 2.7.0 |
| POST | `/api/cache/prune` | `backup::cache_prune` | só localhost + CSRF; libera espaço agora (nunca a semana ativa), devolve removidos/bytes |
| POST | `/api/autostart` | `autostart::autostart_post` | só localhost + CSRF; `{enabled}` grava/remove a entrada de inicialização do sistema (efeito primeiro; `settings.autostartEnabled` só persiste em sucesso); status em `/api/app/status` bloco `autostart {supported,enabled,active}` |
| GET | `/api/obs/scenes` | `obs::scenes` | só localhost; nomes das cenas do OBS (desligado = lista vazia, sem rede) |

Fora da API: `GET /icons/icon-192.png|icon-512.png|icon-maskable-512.png`
(`icons::icon`, PNG gerado em runtime, cache 1 d; outro nome = 404) e
`/remote` (controle mobile/PWA, papel view/operate).

Acesso LAN (`auth.rs`, só com `settings.lanEnabled` no bind; senão
loopback): remoto exige Host IP privado/loopback e sessão pareada, exceto
`/pair`, claim e assets do pareamento. `view` lê allowlist
(health/state/events/video-state/calendar/languages/session/
song-catalog/preflight/history + estáticos/cache) e recebe **snapshot
reduzido** em `/api/state` e no SSE (`store::view_projection`;
loopback e `operate` recebem o completo); `operate` soma POST
timer/action/video/speaker/notification/media/refresh/
weekend-opening-song/profiles/switch/settings/program/meeting-type
com sinal CSRF (bloco 11: settings remoto só aceita allowlist de
chaves ao vivo em `update.rs` — LAN/OBS/autostart/update/cache/
idioma/reset seguem só no PC, corpo misto é recusado inteiro).
Localhost-only mesmo para operate (lista completa de `auth.rs`):
pair/token, pair/devices (GET e DELETE), update/*, import-playlist*,
shutdown, app/status, app/focus, autostart, POST history, profiles (exceto
profiles/switch), backup, backup/restore,
backup/undo, diagnostics, congregations, rehearsal, cache/prune,
obs/scenes, obs/password, media/upload, video/upload,
catalog/refresh,
POST `/api/state`, `/app` e `/overlay` (e formas `.html`).
Loopback com Host de domínio é recusado (DNS rebinding) e mutação
localhost-only vinda de loopback exige prova CSRF (header
`X-MeetingPanel-Action` ou Origin/Referer loopback); os POSTs de
operação (timer/action/video/speaker/notification) são isentos —
superfície documentada do Stream Deck.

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

> Ação `qr` aceita `resource` (+ `studyMaterialIndex`) no corpo e grava + exibe atomicamente — caminho do app remoto, que não pode `POST /api/state` (localhost-only). Resource presente exige URL http(s) válida.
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

Ack de comando (bloco 15, aditivo — contrato congelado intacto):
`POST /api/action|/api/timer|/api/speaker` aceitam `commandId` no
corpo ou header `Idempotency-Key` (token 8–64 `[A-Za-z0-9_-]`); cada
id aplica **uma vez** (registro em memória, TTL 10 min, teto 512,
checagem+registro sob o lock do estado — retry após timeout não
alterna/avança duas vezes; comando recusado por validação não queima
o id; registro escopado por rota — mesmo id em `/api/timer` e
`/api/action` são comandos distintos). Resposta ganha `revision`
(a do estado/projeção devolvido — num duplicado, a atual),
`appliedRevision` (a que o comando produziu), `commandId` e
`duplicate` no topo, mantendo `{ok,state}`.
Com `ack:"compact"` a resposta troca `state` por `applied`
(overlay/timeline/timer aplicados + revision, ~0,9 KB contra o estado
inteiro); o snapshot completo segue pelo SSE `/api/events` na mesma
revision — ack em 2 camadas HTTP+SSE, sem WebSocket (decisão bloco
15: WS traria dependência/superfície nova sem ganho local mensurável;
SSE já entrega revision monotônica com coalescência). Clientes devem
mandar set-state absoluto (ex.: speaker `set` com índices) em vez de
toggle relativo sempre que o alvo é conhecido. Speaker
`update|layout` responde sempre full (projeção não cobre
speakers/settings).
Bloco 16: `/api/video` entra na deduplicação para os comandos
operacionais (`play|stop|pause|resume|seek|volume|setTitle`) — retry
não reinicia a mídia com sessão nova, não sobe `commandRevision` de
novo (invalidaria a telemetria do dono) nem fecha o segmento duas
vezes; duplicado é reconhecido antes da guarda de sessão antiga e
antes de resolver link finder (rede). Mandar `commandId` (ou
`ack:"compact"`) opta pelo corpo de ack; sem id, a resposta legada
segue sendo o estado cru, sem wrapper. Telemetria
(`sync|ended|error`, guardada por sessão+`commandRevision`) e
`resolve` ficam fora da deduplicação. Toda resposta de ack e o
evento SSE `video` carregam `serverNow` (ms, frame steady do
servidor): a âncora de posição da mídia é o par
`overlay.video.currentTime` @ `telemetryAt` (carimbado pelo servidor
em play/seek/pause/resume/sync/troca de dono — pause congela na
posição interpolada), e os clientes interpolam em tempo do servidor
pelo offset aprendido de `serverNow`/`serverTime` (ping), nunca pelo
relógio de parede do aparelho.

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
