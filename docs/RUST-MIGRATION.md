# Plano de migração do backend para Rust

## Objetivo

Substituir o servidor PowerShell (~9.600 linhas, 270 funções em 25 arquivos) por um único
executável Rust, **sem mudar o frontend** (painel e overlay continuam HTML/CSS/JS com o kit
Astryx) e **sem quebrar o contrato atual**: mesmas rotas, mesmo JSON de estado
(`apiVersion 3`, `schemaVersion 9`), mesmo layout de `storage/` e `cache/`. O operador não
deve perceber a troca, exceto por não precisar mais de PowerShell nem de política de execução.

## Princípios

1. **Contrato congelado.** As 24 rotas `/api/*` e os formatos de resposta atuais são a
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

Um crate binário (`rustmeetingpanel`), módulos espelhando os arquivos atuais para facilitar a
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
| `Util.ps1` | `util.rs` | `chrono`/`time`, `anyhow`/`thiserror` |

Frontend embutido no binário com `rust-embed` (pasta `src/web/` continua sendo a fonte;
em desenvolvimento, servir do disco para iterar sem recompilar). Estado compartilhado em
`Arc<RwLock<State>>`, com escrita atômica do JSON (arquivo temporário + rename), igual ao
comportamento esperado hoje.

## Fases

### Fase 0 — Contrato e fixtures (base de tudo)

- Capturar respostas reais de todas as rotas GET e dos POST principais com o servidor atual,
  em cenários representativos: semana meio/fim, com/sem mídia, catálogo pronto/carregando,
  erros conhecidos. Salvar como fixtures normalizadas (datas/ids voláteis mascarados).
- Inventariar o JSON de estado campo a campo e gerar as structs serde a partir dele.
- **Saída:** `tests/fixtures/` + structs compilando; nenhum comportamento novo.

### Fase 1 — Esqueleto do servidor

- Binário sobe em `127.0.0.1:9387`, serve `src/web/` (com range para vídeo, substituindo o
  `PanelFileServer.cs`), responde `/api/health` idêntico e `/api/state` a partir do
  `storage/` existente.
- **Saída:** painel abre e lê o estado servido pelo Rust; Playwright de navegação passa.

### Fase 2 — Núcleo de operação

- `state`, `settings`, `timer`, `speaker`, `action`, `meeting-type`, `notification`,
  `video`/`video/state`, `program`, `shutdown`. É o coração ao vivo: tudo que o operador
  toca durante a reunião.
- **Saída:** reunião completa operável só com o Rust usando dados já em cache; testes de
  paridade das rotas da fase verdes.

### Fase 3 — Mídia, cache e downloads

- `media`, `media/upload`, download em segundo plano com progresso, limpeza de cache por
  semanas, mídia manual e pôsteres, `weekend-opening-song`.
- **Saída:** baixar, enviar, reproduzir e excluir mídia sem o PowerShell; progresso do toast
  idêntico.

### Fase 4 — Dados da reunião e fontes (a fase de risco)

- `refresh`, `languages`, `sources/status`, `catalog/status|refresh`, `song-catalog`,
  capas e o parsing das fontes JW/WOL. São as ~100 regex e as regras semânticas por idioma;
  portar com fixtures de HTML real por idioma (pt/en primeiro) e comparação campo a campo
  com a saída do PowerShell para a mesma semana.
- **Saída:** semana nova baixa e monta igual nos dois servidores, em pt e en.

### Fase 5 — Playlist JW Library

- `import-playlist`, `upload` e `commit`: abrir o pacote, ler o SQLite, revisar e importar.
- **Saída:** importar uma playlist real de ponta a ponta só com o Rust.

### Fase 6 — Corte e empacotamento

- `preflight`, workers restantes, console/controle (iniciar/parar/status), ícone e atalhos
  se aplicável, build release para Windows x64, versionamento do exe junto ao `app.json`.
- Suíte completa: Playwright + paridade + uma reunião simulada de ponta a ponta.
- **Saída:** ZIP de distribuição com `rustmeetingpanel.exe` + pastas de dados; PowerShell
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
- Nome e identidade do produto: o exe é o mesmo Painel OBS Reunião.

## Decisões em aberto

1. Distribuição: exe solto em ZIP ou instalador simples?
2. Atualização automática do exe ou manual, como hoje?
3. Suporte a outros sistemas (o Rust permitiria macOS/Linux; o OBS existe nos três) ou
   Windows primeiro e só?
4. Manter um modo de desenvolvimento servindo `src/web/` do disco atrás de flag.

## Estimativa de esforço

Em sessões de trabalho focado com IA assistindo: fase 0–1, uma sessão; fase 2, uma a duas;
fase 3, uma; fase 4, duas a três (é a maior); fase 5, uma; fase 6, uma. Total aproximado:
**7 a 10 sessões**, com algo demonstrável ao fim de cada uma.
