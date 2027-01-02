# Plano de migração do backend para Rust

> **Histórico pré-corte (PowerShell).** Estado atual: Rust oficial na
> `main` (PS1 legado em `legacy/ps1/`), v2.7.0 pública;
> código em **2.8.0 (em desenvolvimento, ainda não publicada)**,
> camadas 0–5 fechadas no essencial e remote Android nativo
> Kotlin/Compose ativo (`/remote` web só como reserva).
> Onde este texto divergir do código, vale o código (`src/*.rs`) e
> `docs/ROADMAP.md` / `docs/API-INVENTORY.md`.


> **Estado (2026-12-14): fases 0–5 implementadas e a 6 quase** no branch
> `rust-migration` (95/95 testes, CI Windows+Ubuntu). Falta a validação
> do Andrey no Windows/OBS, o ZIP de distribuição e a aprovação do
> corte — até lá o PowerShell segue oficial em `main`. Estado vivo em
> docs/PORTING-STATUS.md; pendências em docs/PENDING-FIXES.md.
> **Hoje: corte feito, Rust oficial na `main` desde a v2.0.0**
> (pública 2.7.0); o bloco acima é registro datado. Além do
> plano original entraram: SSE, janela do exe + tray, LAN com
> pareamento QR/autenticação, remote mobile/PWA, self-update pelo
> GitHub e obs-websocket opcional desligado por padrão.

## Objetivo

Substituir o servidor PowerShell (~9.600 linhas, 270 funções em 25 arquivos) por um único
executável Rust, **sem mudar o frontend** (painel e overlay continuam HTML/CSS/JS com o kit
Astryx) e **sem quebrar o contrato atual**: mesmas rotas, mesmo JSON de estado
(`apiVersion 3`, `schemaVersion 9`), mesmo layout de `storage/` e `cache/`. O operador não
deve perceber a troca, exceto por não precisar mais de PowerShell nem de política de execução.

## Princípios

1. **Contrato congelado.** As rotas `/api/*` da época (24; hoje 50 rotas `/api/*`, 55 pares método+rota — ver docs/API-INVENTORY.md) e os formatos de resposta atuais são a
   especificação. Qualquer mudança de formato é decisão separada, fora da migração.
2. **Paridade antes de elegância.** Primeiro o Rust responde igual ao PowerShell (inclusive
   mensagens de erro e códigos); refatorar o desenho vem depois do corte.
3. **Incremental com saída.** Cada fase termina com algo executável e testável. O PowerShell
   continua sendo o servidor oficial até a fase final provar paridade.
4. **Frontend intocado.** Nenhuma fase exige mudança em `src/web/`, exceto correções que já
   seriam feitas de qualquer forma. A suíte Playwright atual roda contra o binário Rust como
   prova de paridade.
5. **Dados do operador são sagrados.** `storage/` e `cache/` existentes são lidos como estão;
   a migração nunca exige apagar estado, mídia manual ou cache de semanas.

## Arquitetura alvo

Um crate binário (`meetingpanel`), módulos espelhando os arquivos atuais para facilitar a
comparação durante a migração:

| Hoje (PowerShell) | Módulo Rust | Crates principais |
|---|---|---|
| `Start-Panel.ps1`, `Control-Panel.ps1`, `Console.ps1` | `main.rs`, `console.rs` | `tokio`, `tracing` |
| `Http.ps1`, `Routes.ps1`, `PanelFileServer.cs` | `http.rs`, `routes.rs` | `axum`, `tower-http` (arquivos + range) |
| `State.ps1`, `StateUpdates.ps1`, `RuntimeSettings.ps1` | `state.rs`, `settings.rs` | `serde`, `serde_json` |
| `Timer.ps1`, `Operation.ps1`, `MeetingLifecycle.ps1` | `timer.rs`, `operation.rs` | — |
| `Media.ps1`, `MediaDownload.ps1`, `Cache.ps1`, `FilePayload.ps1` | `media.rs`, `download.rs`, `cache.rs` | `reqwest` (rustls), `tokio::fs` |
| `MeetingData.ps1`, `Meetings.ps1`, `Covers.ps1` | `meeting_data.rs`, `covers.rs` | `reqwest`, `regex`, `scraper` |
| `SourceRegistry.ps1`, `WolCatalog.ps1`, `Net.ps1`, `JwLibrary.ps1` | `sources.rs`, `wol_catalog.rs`, `net.rs` | `reqwest`, `regex` |
| `Playlist.ps1` | `playlist.rs` | `zip`, `rusqlite` (bundled) |
| `Timeline.ps1`, `TimelineMedia.ps1` | `timeline.rs` | — |
| `Workers.ps1` | `workers.rs` | `tokio::task`, canais `mpsc`/`watch` |
| `Util.ps1` | `clock.rs` | `jiff` (chrono saiu: unmaintained, RUSTSEC-2026-0543) |

Frontend embutido no binário com `rust-embed` (pasta `src/web/` continua sendo a fonte;
em desenvolvimento, servir do disco para iterar sem recompilar). Estado compartilhado em
`Arc<RwLock<State>>`, com escrita atômica do JSON (arquivo temporário + rename), igual ao
comportamento esperado hoje.

## Fases

### Fase 0 — Contrato e fixtures (base de tudo) ✅

- Capturar respostas reais de todas as rotas GET e dos POST principais com o servidor atual,
  em cenários representativos: semana meio/fim, com/sem mídia, catálogo pronto/carregando,
  erros conhecidos. Salvar como fixtures normalizadas (datas/ids voláteis mascarados).
- Inventariar o JSON de estado campo a campo e gerar as structs serde a partir dele.
- **Saída:** `tests/fixtures/` + structs compilando; nenhum comportamento novo.

### Fase 1 — Esqueleto do servidor ✅

- Binário sobe em `127.0.0.1:9387`, serve `src/web/` (com range para vídeo, substituindo o
  `PanelFileServer.cs`), responde `/api/health` idêntico e `/api/state` a partir do
  `storage/` existente.
- **Saída:** painel abre e lê o estado servido pelo Rust; Playwright de navegação passa.

### Fase 2 — Núcleo de operação ✅

- `state`, `settings`, `timer`, `speaker`, `action`, `meeting-type`, `notification`,
  `video`/`video/state`, `program`, `shutdown`. É o coração ao vivo: tudo que o operador
  toca durante a reunião.
- **Saída:** reunião completa operável só com o Rust usando dados já em cache; testes de
  paridade das rotas da fase verdes.

### Fase 3 — Mídia, cache e downloads ✅

- `media`, `media/upload`, download em segundo plano com progresso, limpeza de cache por
  semanas, mídia manual e pôsteres, `weekend-opening-song`.
- **Saída:** baixar, enviar, reproduzir e excluir mídia sem o PowerShell; progresso do toast
  idêntico.

### Fase 4 — Dados da reunião e fontes (a fase de risco) ✅

- `refresh`, `languages`, `sources/status`, `catalog/status|refresh`, `song-catalog`,
  capas e o parsing das fontes JW/WOL. São as ~100 regex e as regras semânticas por idioma;
  portar com fixtures de HTML real por idioma (pt/en primeiro) e comparação campo a campo
  com a saída do PowerShell para a mesma semana.
- **Saída:** semana nova baixa e monta igual nos dois servidores, em pt e en.

### Fase 5 — Playlist JW Library ✅

- `import-playlist`, `upload` e `commit`: abrir o pacote, ler o SQLite, revisar e importar.
- **Saída:** importar uma playlist real de ponta a ponta só com o Rust.

### Fase 6 — Corte e empacotamento (em curso: falta validação + ZIP + aprovação)

- `preflight`, workers restantes, console/controle (iniciar/parar/status), ícone e atalhos
  se aplicável, build release para Windows x64, versionamento do exe junto ao `app.json`.
- Suíte completa: Playwright + paridade + uma reunião simulada de ponta a ponta.
- **Saída:** ZIP de distribuição com `meetingpanel.exe` + pastas de dados; PowerShell
  arquivado no histórico, não mais necessário para rodar.

## Estratégia de testes e paridade

- **Golden tests:** cada rota compara a resposta do Rust com a fixture capturada do
  PowerShell (JSON normalizado, ordem de chaves ignorada).
- **Playwright existente** rodando contra o binário Rust a cada fase — é a prova de que o
  frontend não percebeu a troca.
- **Testes PowerShell atuais** (13 arquivos) viram testes unitários Rust dos módulos
  equivalentes conforme cada fase avança; nenhum teste é descartado sem substituto.
- **Comparação lado a lado** nas fases 4–5: mesma entrada (semana/playlist), diff das saídas
  dos dois servidores antes de considerar a fase pronta.

## Riscos e mitigações

| Risco | Mitigação |
|---|---|
| Parsing JW divergir em silêncio | Fixtures de HTML real + diff lado a lado por semana/idioma (fase 4) |
| Estado corrompido na troca | Mesmo layout/schema; escrita atômica; leitura tolerante igual à atual |
| Concorrência diferente (workers) | Canais explícitos e testes de download durante operação ao vivo |
| Escopo crescer no meio | Contrato congelado; recurso novo só depois do corte |
| Compilação/atualização mais lenta que script | Build release único; frontend servido do disco em dev |

## O que não migra

- Frontend (`src/web/`), kit Astryx, overlay e testes Playwright: ficam como estão.
- Formato de `storage/`/`cache/` e das configurações: compatibilidade total.
- Nome e identidade do produto: o exe é o mesmo Meeting Panel.

## Decisões (resolvidas em 2026-12-14)

1. Distribuição: exe único (ZIP com pastas de dados), sem instalador.
2. Atualização: botão no painel via GitHub Releases, com digest,
   health-check e rollback; nada atualiza sem o operador clicar.
3. Windows primeiro; Linux compila/testa no CI. macOS não é alvo.
4. Frontend embutido via rust-embed; em dev o disco pode servir.

## Estimativa de esforço

Em sessões de trabalho focado com IA assistindo: fase 0–1, uma sessão; fase 2, uma a duas;
fase 3, uma; fase 4, duas a três (é a maior); fase 5, uma; fase 6, uma. Total aproximado:
**7 a 10 sessões**, com algo demonstrável ao fim de cada uma.

## Revisão das pesquisas externas (2026-12-14)

ChatGPT/Perplexity analisados sem tomar como verdade. Erros encontrados:
projeto descrito como Node/Electron (não é; Node é só teste), Go "sem generics"
(desatualizado), foco em WMI/registro/Tauri/mobile que o painel não usa.

**Adotado:**
- Golden files como critério de aceitação (já era a Fase 0).
- `#![forbid(unsafe_code)]`, `cargo clippy -D warnings`, `cargo audit`/`deny`,
  `Cargo.lock` versionado, CI com runner Windows na fase de corte.
- Tipos do contrato gerados para o frontend (`ts-rs`/`specta`) a partir das
  structs serde, para painel/overlay não divergirem do backend.
- Nomenclatura normalizada: um nome por conceito em todo o código (estado,
  eventos, rotas), sem sinônimos; funções puras separadas de I/O.
- **Eventos em tempo real:** SSE (`GET /api/events`) empurrando mudanças de
  estado para painel/overlay, substituindo o polling de 260-650ms; polling
  fica como fallback. SSE em vez de WebSocket: fluxo é servidor->cliente,
  reconecta sozinho e atravessa o Browser Source do OBS sem cerimônia.
  Eventos tipados (enum serde): `state`, `timer`, `video`, `notification`,
  `calendar`. Entra na Fase 2, atrás do mesmo contrato.

**Descartado por ora:** Tauri/app mobile (painel web + OBS browser source já
resolvem; celular acessa pela rede local), Actix/Warp (axum/tokio do plano),
ponte chamando PowerShell filho (migração é por rota, não por processo),
workspace multi-crate (um crate com módulos basta neste tamanho).

## Controle remoto e app mobile (decisão 2026-12-14)

- **Transporte: SSE + REST.** Estado desce por SSE (`/api/events`); comandos
  sobem por POST nas rotas atuais. WebSocket só se surgir necessidade real de
  canal bidirecional de baixa latência — controle de reunião é
  pedido/resposta, não stream. Menos estado de conexão, reconexão automática,
  funciona igual em navegador, OBS e app.
- **Sem servidor externo:** tudo na rede local. Servidor escuta em localhost
  por padrão; acesso LAN é opt-in nas configurações.
- **Pareamento por QR (tipo WhatsApp):** painel do PC mostra QR com
  `http://<ip-lan>:9387/pair?token=<token-de-uso-unico>`; celular abre,
  servidor troca o token por sessão de dispositivo (cookie/token guardado),
  lista de dispositivos pareados com revogação individual. Token do QR expira
  em minutos e só serve uma vez. Overlay continua só localhost.
- **Navegador:** a própria página do painel, responsiva, sem instalar nada.
- **App:** primeiro PWA instalável (mesma página, ícone, tela cheia); depois,
  se valer, Tauri mobile embrulhando a mesma UI com extras nativos (manter
  tela acesa, vibração em alerta, configurações do aparelho). Um código só:
  app e navegador compartilham HTML/CSS/JS e a mesma API.

- **OBS WebSocket (obs-websocket):** integração opcional, desligada por padrão.
  O painel já controla o overlay; o protocolo adicionaria trocar cena, mostrar/
  ocultar fontes e iniciar/parar transmissão/gravação pelo painel/celular.
  Configuração manual (porta/senha do OBS) é o atrito: mitigar com padrão
  4455, teste de conexão com um clique e senha guardada localmente. Nunca
  requisito para operar.

## Crítica sênior incorporada (2026-12-14)

- SSE é fase aditiva pós-paridade: `event id`, snapshot inicial, polling mantido
  até prova em reunião simulada.
- Estado com escritor único (canal/ator), revisão monotônica, snapshot clonado,
  persistência debounced fora do caminho crítico — nada de gravar sob lock.
- Serde tolerante: preservar campos desconhecidos, round-trip sem perda.
- Range/streaming exige matriz HTTP própria (seek, HEAD, arquivo baixando,
  exclusão no Windows, Browser Source).
- Spike de parsing WOL + inventário de regex (lookahead/backreference do .NET
  não existem no crate `regex`) na Fase 0/1, com corpus HTML real pt/en.
- QR/LAN: token com hash, papéis por dispositivo, Host/Origin, sem shutdown/
  upload remotos; senha do OBS via DPAPI/keyring, nunca texto puro.
- Achado da Fase 0: `/api/sources/status` dá 400 fora do Windows
  (`Get-AppxPackage`); no Rust responde 200.

## Referências de organização (pesquisa 2026-12-14)

- **ArtCraft (storytold):** monorepo gigante — `crates/` (api_clients, desktop,
  lib, schema, testing), `frontend/` Nx, `_docs/`, `packaging/`, AGENTS.md.
  Referência de produto grande; exagero para o Meeting Panel hoje.
- **Vaultwarden:** servidor Rust único, `src/` por domínio (api/, db/, auth/),
  `migrations/`, `playwright/`, `rust-toolchain.toml`, THREAT_MODEL.md.
  **Modelo mais próximo do nosso.**
- **axum/helix:** workspace multi-crate porque são biblioteca/editor grandes.
- **Nosso desenho:** crate único na raiz durante a migração; no corte,
  Cargo.toml sobe para a raiz, módulos por domínio em `src/`, `tests/` com
  fixtures, CI com clippy/audit/deny. Workspace só se o app mobile virar
  crate separado de verdade.

## Críticas de 2026-12-14 (engenharia + design)

Registro histórico das críticas; o que restou aberto está em
docs/PENDING-FIXES.md (revisado em 2026-12-14). Resolvidos desde então:
timeline integral, 405 JSON, ETag/304, Host/Origin/CSRF, CSPRNG,
upload em streaming p/ .part, single-flight e teto de bytes do
calendário, indicador "no ar", mobile `/remote` com hierarquia própria,
pareamento QR com papéis operar/ver, prontidão por item e progresso de
upload. DESIGN.md corrigido: comentários iniciais = 1 min.


## Corte v2.0.0 (2026-12-14)

Rust oficial na `main`, Cargo na raiz, PS1 em `legacy/ps1/`. O corte foi
a **v2.0.0**; a v2.0.1 foi a Camada 0. Releases no GitHub (sem pasta
`releases/`): 2.0.0, 2.0.1, 2.2.0, 2.3.0, 2.4.0, 2.5.0 e 2.6.0 publicadas (Windows +
Linux); 2.7.0 publicada. Notas do plano que **não** se
confirmaram: `ts-rs`/`specta` não foram adotados (tipos seguem manuais
dos dois lados) e há instalador (NSIS por usuário, Camada 5, além de
.deb/AppImage) — a decisão original era exe único sem instalador.
