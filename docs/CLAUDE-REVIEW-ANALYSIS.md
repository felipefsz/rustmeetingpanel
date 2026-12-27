# Análise da revisão do Claude (docs 00–10) — 2026-12-19

Pacote recebido em 3 zips (`files__3__0_67s9.zip`, `files__2__1_82zr.zip`,
`files__1__2_zn8p.zip`; o `muse-review.zip` interno é idêntico e traz o
`01-seguranca.md` que faltava solto). A revisão foi feita sobre a v2.7.0
publicada (`47547a3`, `main`), sem compilar nem rodar. Esta análise confere
cada item no código atual da branch local (supervisor, janela nativa Slint,
canais Estável/Teste/Alpha e logo novo já entraram depois da revisão) e
filtra pelas regras do projeto: custo zero, paleta preservada, sem reescrita
ampla, escopo Windows/Linux/APK Android (iOS fora), fluxo literal do Andrey
(modo ensaio removido, selecionar ≠ atualizar, vídeo prefere sem legenda).

Vereditos: **Válida** = fazer já no bloco pré-2.8.0 · **Já existe** = código
atual já cobre (evidência citada) · **Adiada 2.8** = entra no bloco 2.8 ·
**Adiada 3.0** = fundação/contrato · **Recusada** = conflita com regra/decisão.
Prioridade é nossa (P1 alto, P2 médio, P3 baixo), não a do Claude.

## Resumo executivo

A revisão é boa e os 3 achados centrais se confirmam no código: SEC-01
(CSRF nas rotas de operação), ENG-02/03 + NET-01/02 (persistência e tráfego
por segundo) e A11Y-01 (contraste do pair). Parte do pacote já estava
resolvida ou o Claude não leu o arquivo (SEC-07/08, ETag do `/api/state`,
instância única, backup pré-update não-estável, .deb/AppImage/NSIS,
diagnóstico redigido, semáforo de preflight, THIRD-PARTY-NOTICES). As
propostas de fundação (estado tipado, bundle, API v1, HTTPS LAN) são
coerentes mas são reescrita/contrato: ficam para 3.0, sem travar a 2.8.

## 01 — Segurança

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| SEC-01 | Válida | P1 | Confirmado: `needs_local_csrf()` (`src/auth.rs`) isenta timer/action/speaker/video/notification no loopback e `csrf_signal` usa `contains("application/json")` (`src/main.rs`). Exigir JSON de verdade/header + recusar `Origin` externo; atualizar `SECURITY.md` e `docs/STREAM-DECK.md`. |
| SEC-02 | Válida | P2 | `DefaultBodyLimit` global de 2 GiB confirmado. Limite pequeno padrão, grande só nos 3 uploads (que já são streaming com teto). |
| SEC-03 | Válida | P2 | `/cache` via `ServeDir` cru confirmado. Allowlist de extensões de mídia já; escopo por perfil fica para 2.8. |
| SEC-04 | Válida (parcial) | P2 | Sem CSP/frame-ancestors confirmado. `frame-ancestors 'none'` + CSP report-only já; CSP estrita depende de tirar inline (FE-04) → 3.0. Validar dock OBS. |
| SEC-05 | Válida (parcial) | P1 | Sem workflow de release: verdade, mas a integração não edita `.github/workflows/*` (403) — texto pronto para o Andrey colar já existe em `docs/DISTRIBUTION.md`. Attestations/SHA256SUMS → 2.8 (colagem manual). Assinatura offline minisign → 3.0 (gestão de chave; digest fail-closed + attestation primeiro). Hosts: `*.blob.core.windows.net` é necessário ao redirect do Alpha; estreitar só se o redirect real permitir, documentar. SignPath já preparado (`docs/SIGNPATH.md`). |
| SEC-06a | Válida | P3 | SHA-256 caseiro em `pairing.rs` com `sha2` já dependência. Troca trivial. |
| SEC-06b | Válida | P3 | `devices.json` sem poda/teto confirmado. Podar expirados + teto. |
| SEC-06c | Válida | P3 | `history.replaceState` tirando o token da URL do pair. |
| SEC-06d | Adiada 2.8 | P2 | TTL operate fixo de 12 h confirmado. Janela deslizante + aviso 15 min (junto A11Y-15). |
| SEC-06e | Já existe (decisão) | P3 | HTTP LAN e HTTPS adiado por fricção já registrados no ROADMAP/PENDING-FIXES; HTTPS → 3.0 (PROD-05). Documentar risco no `PRIVACY.md` (LEG-04). |
| SEC-06f | Adiada 2.8 | P2 | Aprovação no PC + código de 4 dígitos (junto UX-06). |
| SEC-06g | Adiada 2.8 | P3 | `lan_ip()` via UDP 8.8.8.8; enumerar interfaces exige dep nova (`if-addrs`) — avaliar segurança/tamanho antes, escolha na janela nativa. |
| SEC-06h | Válida | P3 | `guid()` previsível repetido em 4 módulos; unificar com `getrandom` (já dependência). |
| SEC-07 | Já existe | — | `public_ip()` em `src/media.rs` cobre IPv4-mapeado, CGNAT, link-local, documentação, reservado; nome bloqueado cobre `localhost.`/sufixos internos; DNS resolvido e fixado por hop, redirect manual revalidado, HTTPS/443 sem credenciais. Resta só teste de dimensões de imagem. |
| SEC-08 | Já existe | — | Upload streaming `.part` com nome `guid+ext` e allowlist; playlist com teto de entradas; backup sem segredos/sessões e com undo; senha OBS fora do state, `0600` no Linux e ACL `icacls` no Windows (melhor que o sugerido; DPAPI desnecessário). |
| SEC-09 | Adiada 2.8 | P2 | Loopback = confiança total é verdade para o navegador; o supervisor já tem prova por segredo para o filho, mas não cobre outro usuário do PC. Documentar já no SECURITY; PIN/token de API → 2.8, decisão do Andrey. |
| SEC-10a | Válida | P3 | Confirmado: `DELETE /api/pair/devices/{id}` fora de `API_ROUTES`. Teste de paridade rota↔tabela↔auth. |
| SEC-10b/c/d/e | Válida | P3 | Parser de Origin à mão, 429 SSE em texto, cache do `/cache` (junto SEC-03), canal privado de relato (Andrey habilita no GitHub). |
| SEC-11 | Adiada 2.8 | P2 | Matriz HTTP com `oneshot` sobre o Router real. Fuzz/scanner agendado → 3.0 (ruído/custo de CI). |

## 02 — Engenharia backend

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| ENG-01 | Adiada 3.0 | P2 | Estado `Value` é verdade, mas tipar é a reescrita ampla proibida agora. Fixtures de migração/upgrade entram em 2.8 (ENG-11); structs por ramo + ts-rs só em 3.0. |
| ENG-02 | Válida | P1 | Confirmado em `store.rs`: `update_if` persiste pretty-print dentro da requisição, erro ignorado, sem `.bak`/`fsync`. Write-behind coalescido + efêmero sem persistir + `state.json.bak` + log de falha. Cuidado: flush no shutdown/tray/supervisor. |
| ENG-03 | Válida | P1 | Tick de 250 ms clona o estado inteiro mesmo ocioso (`ops.rs::timer_tick`); 4 serializações por update. Probe sem clone + sem revision por segundo (junto NET-02). Resposta `{ok,revision}` muda contrato do front → 2.8. |
| ENG-04 | Adiada 2.8 | P3 | I/O síncrono em `pairing.rs`; impacto pequeno, refactor contido. |
| ENG-05 | Adiada 3.0 | P3 | Tirar `static` globais é refactor amplo sem ganho de usuário. |
| ENG-06 | Adiada 2.8 | P2 | Dono do áudio = primeiro conectado confirmado (`events.rs`). `?output=obs` + mostrar dono no painel, junto PROD-01. |
| ENG-07 | Adiada 2.8 | P2 | `errorCode` por substring confirmado (`src/main.rs`). Enum `AppError` incremental, mantendo `error` PT por uma versão. |
| ENG-08 | Adiada 2.8 (parcial) | P3 | Sem graceful shutdown é verdade. Porta ocupada já tem mensagem clara + marcador para a bandeja; escolher porta alternativa é recusado (quebra URL do OBS/QR). |
| ENG-09 | Adiada 3.0 | P3 | `tracing` é dep nova para ganho interno; diagnóstico redigido já existe (`/api/diagnostics`). |
| ENG-10 | Adiada 3.0 | P3 | Dividir módulos gigantes só com testes de caracterização. Checklists: UA identificável, retomada e ETag de download já existem; conferir `Retry-After` do refresh em 2.8. |
| ENG-11 | Adiada 2.8 | P2 | Integração HTTP + fixtures WOL + upgrade/downgrade. Cobertura/MSRV → 3.0. |
| ENG-12 | Adiada 2.8 | P3 | Miudezas agrupadas (mojibake uma vez, defaults divergentes documentar, fingerprint tipado). Política de tema única esbarra em tema por aparelho (decisão do Andrey): não unificar. |

## 03 — Frontend

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| FE-01 | Adiada 3.0 | P3 | Monólitos confirmados (panel.js 566 KB), mas bundle/modules é reescrita ampla. Gzip + ETag já existem (`static_assets.rs`), o que o Claude não viu. Medir remote em celular de entrada em 2.8. |
| FE-02 | Adiada 2.8 | P3 | Pergunta aberta; medir antes. Framework (lit/Preact) recusado por ora: dependência sem medição. |
| FE-03 | Válida (doc) | P2 | README promete "PWA instalável" e SW não registra em HTTP LAN: corrigir texto já. HTTPS → 3.0; Wake Lock no APK Android nativo resolve no escopo; NoSleep avaliar em 2.8. |
| FE-04 | Adiada 3.0 | P2 | Tirar inline de todas as superfícies junto da CSP estrita. |
| FE-05 | Válida | P3 | Chave do SW fixa (`meetingpanel-shell-v2`); amarrar à versão e garantir que `/pair?token=` nunca cacheia. |
| FE-06 | Adiada 3.0 | P3 | Catálogos por superfície/RTL: escopo hoje é PT/EN. `Intl.*` pontual pode entrar em 2.8. |
| FE-07 | Válida | P2 | `e.message` cru no pair confirmado ("Failed to fetch"). Mapear erro de rede já; `api()` único → 2.8. |
| FE-08 | Adiada 2.8 | P2 | Remover `aria-live` do overlay já (trivial). Auditoria de animação/FPS do OBS e URL do QR em texto → 2.8. |
| FE-09 | Adiada 2.8 | P1 | CI sem e2e Playwright é verdade; workflow novo depende de colagem do Andrey (visual.yml já pronto em PENDING-FIXES). Separar scripts legados PS1 do `package.json` já. |
| FE-10 | Adiada 2.8 | P3 | CSS morto/tokens/manifest: auditoria com coverage, sem mudar paleta. |

## 04 — UX/UI

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| UX-01 | Adiada 2.8 | P2 | Modos Operar/Preparar mexem no fluxo que o Andrey definiu; só com decisão dele. Seções já são configuráveis/reordenáveis. |
| UX-02 | Já existe | — | Prévia/No ar e selecionar ≠ atualizar já são regra implementada. Cores: paleta preservada, não trocar por convenção broadcast. |
| UX-03 | Adiada 2.8 | P2 | Faixa "próxima ação automática + cancelar" e pausar automação: valor real, entra em 2.8. |
| UX-04 | Já existe (parcial) | P3 | Undo de restore/import e desfazer no remote existem; generalizar toast → 2.8. |
| UX-05 | Já existe (parcial) | P2 | Busca Ctrl+K e configurações reorganizadas na 2.7 existem. Simples/Avançado + presets → 2.8, decisão do Andrey. |
| UX-06 | Adiada 2.8 | P2 | Papel antes de confirmar (`pair/info`), aprovação no PC, revogar todos. Erros humanos já (FE-07). |
| UX-07 | Já existe (parcial) | P2 | Alvos ≥44 px, vibração, safe-area existem. Tela acesa depende de HTTPS/APK. Modo canhoto → 3.0. |
| UX-08 | Já existe (essencial) | P2 | Legibilidade TV 50–70" a 10–20 m já é regra do projeto. Medir contraste do tema extraído da capa → 2.8. Padrão "AO VIVO" texto vs ponto: decisão do Andrey (opção já existe). |
| UX-09 | Adiada 2.8 | P2 | Unificar fonte de tokens do pair sem mudar a paleta; o bug concreto é A11Y-01 (já). |
| UX-10 | Adiada 2.8 | P3 | Glossário PT/EN e microcopy sem jargão, contínuo. |
| UX-11 | Adiada 2.8 | P2 | Assistente de primeira execução junto PROD-01. Semáforo já existe (preflight "Tudo pronto"). |
| UX-12 | Já existe (parcial) | P3 | Atalhos editáveis existem; testar Space/Esc em diálogo já. |
| UX-12b | Adiada 2.8 | P2 | Quem agiu por último + trilha (junto PROD-06). Lease do timer só se houver demanda real. |
| UX-13/14 | Já existe (parcial) | P3 | Skeletons/estados e `panelScale` existem; testar zoom 125/150% do Windows em 2.8. |
| UX-15 | Adiada 2.8 | P2 | Teste com operadores reais: processo, não código; registrar em docs. |

## 05 — Acessibilidade

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| A11Y-01 | Válida | P2 | Confirmado: `--wine:#942924` não muda no escuro do pair (~2:1). Ajuste só do erro do pair, não é troca de paleta do painel. |
| A11Y-02/03/04/05 | Válida | P3 | Pacote pair: `role=alert`, idioma sem reload, `:focus-visible`/alvos, autocomplete. |
| A11Y-06 | Válida (parcial) | P3 | Tirar `aria-live` e traduzir `alt` já; URL curta do QR em texto → 2.8. |
| A11Y-07 | Adiada 2.8 | P2 | axe em todas as superfícies no CI (dep de dev, custo zero; workflow via colagem). |
| A11Y-08 | Adiada 2.8 | P2 | Checklist WCAG 2.2 a verificar item a item. |
| A11Y-09 | Adiada 2.8 | P2 | `prefers-reduced-motion`/`forced-colors` no painel e remote (não no overlay). |
| A11Y-10 | Adiada 2.8 | P2 | Padrão do indicador ao vivo é decisão do Andrey; opção com texto já existe. |
| A11Y-11 | Adiada 2.8 | P2 | Atalho de leitura sob demanda (Alt+T) sem anunciar por segundo. |
| A11Y-12/13/16 | Adiada 2.8 | P3 | Landmarks/lang por trecho/exportação. Legendas: regra do Andrey prefere vídeo sem legenda; botão de legendas só com decisão dele. |
| A11Y-14 | Adiada 2.8 | P3 | Código digitável alternativo ao QR, junto UX-06. |
| A11Y-15 | Adiada 2.8 | P2 | Aviso de expiração + renovar, junto SEC-06d. |

## 06 — Release/CI/docs/legal

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| REL-01 | Adiada 2.8 | P1 | Workflow de release + attestations: texto pronto para o Andrey colar (integração não edita workflows). Fixar toolchain e actions por SHA no mesmo texto. |
| REL-02 | Adiada 2.8 | P1 | E2E/visual/soak no CI: visual.yml e soak 2 h já são pendências conhecidas (PENDING-FIXES). Cobertura/MSRV → 3.0. |
| REL-03 | Válida | P2 | Checklist de release em doc, incorporando a regra do Andrey de conferir todos os .md antes de publicar. |
| REL-04 | Recusada (parcial) | — | Congelar e lançar 2.7.1 conflita com a 2.8 nativa já autorizada e substancial. A estabilização entra no bloco pré-2.8; canal Teste já faz papel de RC; não pular versão segue valendo. |
| REL-05 | Já existe (parcial) | P2 | CHANGELOG existe; notas PT/EN separadas por `---` é regra do Andrey e prevalece sobre o formato sugerido. Sem jargão de rodadas: já corrigido. |
| REL-06 | Adiada 3.0 | P3 | Mover AGENTS/skills/legacy quebra o fluxo de agentes e a referência PS1. Separar scripts legados no package.json já (FE-09). |
| REL-07 | Válida (parcial) | P2 | Corrigir SECURITY (SEC-01/Alpha) e README PWA já. Guias separados/ADR → 2.8; OpenAPI → 3.0. |
| REL-08 | Já existe (parcial) | P3 | Diagnóstico redigido existe; pacote zip de suporte → 2.8. |
| REL-09 | Adiada 2.8 | P3 | Segundo mantenedor é decisão do Andrey; ADRs ajudam. |
| REL-10 | Já existe | — | .deb, AppImage e instalador NSIS já existem (Claude desatualizado). Auto-update Linux → avaliar com supervisor em 2.8; matriz de suporte documentar. |
| LEG-01 | Já existe (parcial) | P2 | UA com versão, cache agressivo, aviso não-oficial e THIRD-PARTY-NOTICES existem. Conferir ETag/Retry-After no WOL em 2.8. |
| LEG-02 | Já existe (parcial) | P3 | Logo próprio novo (monograma M) e project-notice existem; revisar ícones de seção em 2.8. |
| LEG-03 | Adiada 2.8 | P2 | Fontes Noto do CDN JW em runtime (`jw-remote.css`, `onlineFonts`): empacotar woff2 OFL local, medindo tamanho do binário. Offline-first e custo zero. |
| LEG-04 | Válida | P3 | `PRIVACY.md` não existe; criar (o que guarda, onde, como apagar, HTTP LAN). |
| LEG-05 | Já existe | — | `cargo deny` de licenças + THIRD-PARTY-NOTICES. |

## 07 — Produto

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| PROD-01 | Adiada 2.8 | P2 | Configurar OBS automaticamente: maior valor da lista. Hoje `obs.rs` só troca cena/lista cenas; criar cena/fonte com plano + confirmação, nunca alterar cena existente sem confirmar. Resolve ENG-06 junto. |
| PROD-02 | Recusada | — | Modo ensaio foi removido da UI por decisão do Andrey ("não é necessário"). Escala de tempo só como harness interno de teste, não produto. |
| PROD-03 | Adiada 3.0 | P3 | OpenAPI/Companion junto API v1. Stream Deck já documentado. OSC/MIDI fora de escopo. |
| PROD-04 | Já existe (parcial) | P2 | Preflight com "Tudo pronto" existe; unificar OBS/LAN/disco no semáforo → 2.8. |
| PROD-05 | Adiada 3.0 | P2 | HTTPS LAN: fricção de CA em celular já avaliada e adiada; APK Android mitiga Wake Lock/PWA. |
| PROD-06 | Adiada 2.8 | P2 | Igual UX-12b. |
| PROD-07 | Adiada 3.0 | P3 | Idiomas além de PT/EN fora do escopo atual. |
| PROD-08 | Adiada 2.8 | P2 | Backup pré-dev e rollback de update já existem; falta `state.json.bak` geral + botão recuperar (junto ENG-02). Reiniciar servidor mantendo reunião: supervisor já faz. |
| PROD-09 | Já existe (parcial) | P3 | Relatório planejado × real e histórico existem; métricas extras → 2.8. |
| PROD-10 | Adiada 2.8 | P3 | WOL já atualiza ao iniciar e cache guarda semanas; agendamento com resumo → 2.8. |
| Menores | Misto | P3 | Temas por congregação: recusado (paleta). Imprimir checklist e mover de PC (backup/perfis): já existem. Toast Windows → 3.0. Guia Zoom híbrido → 2.8 (doc). |

## 08 — Patches sugeridos (P1–P10)

Nenhum foi compilado pelo Claude; servem de rascunho, adaptar ao código.
P1 (SEC-01) válida P1 · P2 (SEC-02) válida · P3 (sha2) válida ·
P4 (pair) válida · P5 (persistência) válida P1, com flush no
shutdown/supervisor · P6 (tick sem clone) válida P1 · P7 (release.yml)
adiada 2.8 e só o Andrey cola · P8 (/cache) válida · P9 (dono do áudio)
adiada 2.8 · P10 (sessão deslizante) adiada 2.8. A ordem de PRs sugerida
é compatível com o bloco pré-2.8 abaixo.

## 09 — Rotas, fluxos e papéis

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| ROT-A | Adiada 3.0 | P2 | Envelope com `commandId`/`expectedRevision` muda contrato; idempotência só faz sentido junto. |
| ROT-B | Adiada 3.0 | P3 | Prefixo `/api/v1` + capabilities junto da API nova. |
| ROT-C | Adiada 2.8 | P2 | Erro único via enum (ENG-07), sem RFC 9457 completo por ora. |
| ROT-D | Adiada 3.0 | P3 | Jobs uniformes: refactor amplo das tarefas longas. |
| ROT-E | Adiada 3.0 | P3 | Comandos tipados substituindo `/api/action`: contrato novo. |
| ROT-F | Adiada 3.0 | P3 | OpenAPI gerado junto ROT-B/E. |
| ROT-G | Adiada 2.8 (parcial) | P2 | Tick leve e `serverTime` no ping entram com NET-02; Last-Event-ID/deltas → 3.0. |
| ROT-H | Válida | P2 | Limites por rota = SEC-02; rate-limit de comando remoto avaliar em 2.8. |
| Rotas pair/session | Adiada 2.8 | P2 | `pair/info`, `pair/approve`, revogar todos, `session/renew` (UX-06/SEC-06d/f). |
| Rotas OBS | Adiada 2.8 | P2 | `obs/status`, `setup/plan|apply`, test-pattern (PROD-01). |
| Rotas automação | Adiada 2.8 | P2 | `automation` + pause/resume/cancel (UX-03). |
| Rotas operação | Adiada 2.8 | P2 | `undo`, `commands/recent`, `state/recover`, `audio/owner`. `rehearsal/scale|script`: recusadas (PROD-02). |
| Rotas rede/diag. | Adiada 2.8 | P3 | `network/interfaces|select|selftest`, `metrics`, bundle. `health` e `diagnostics` já existem. |
| Rotas integração | Adiada 3.0 | P3 | OpenAPI, capabilities, macros, jobs, batch. |
| Papéis timer/speakers | Adiada 2.8 | P3 | Escopos finos podem confundir; operate quase 1:1 é regra do Andrey. Só com decisão dele. |
| Fluxos Mermaid | Válida (referência) | — | Pareamento com aprovação, OBS automático e recuperação valem como desenho das rotas 2.8; timeline segue TIMELINE-SPEC, não o diagrama. |
| Adições rápidas | Adiada 2.8 | P3 | Cue do presidente, presença por aparelho, relógio do celular via `serverTime`, catálogo de erros. TV/kiosk e .ics → 3.0. |

Observações da Parte 2: multiplexador `/api/action`, sem idempotência e sem
versão de API são verdade (3.0); `DELETE pair/devices` fora da tabela é
verdade (SEC-10a, já); `/api/rehearsal` oculto continua exposto — remover
ou manter só para teste interno é decisão do Andrey, registrar em 2.8.

## 10 — Rede, resiliência e roadmap

| ID | Veredito | Pri | Motivo / evidência |
|---|---|---|---|
| NET-01 | Válida | P1 | Telemetria 250 ms mesmo pausado confirmada (`overlay.js:1551`, `media-panel.js:1554`). Âncora + eventos + heartbeat 5 s só tocando; pausado = zero. |
| NET-02 | Válida | P1 | SSE `state` completo por segundo com timer: corrigir junto ENG-02/03, clientes já extrapolam das âncoras. |
| NET-03 | Válida (parcial) | P2 | Polling 260 ms confirmado, mas ETag/304 em `/api/state` **já existe** (Claude errou). Backoff com jitter + motivo do fallback já. |
| NET-04 | Adiada 2.8 | P3 | Poll do `/app` confirmado; janela nativa já substitui o `/app` no desktop. SSE de presença depois. |
| NET-05 | Adiada 3.0 | P3 | Limite HTTP/1.1: SharedWorker/HTTPS são fundação. Orientar no guia a não abrir overlay no navegador comum já. |
| Orçamento de rede | Válida | P1 | Teste `net-budget` com as metas da tabela entra junto NET-01/02. |
| Corte 2.7.1 | Recusada | — | Ver REL-04: estabilização vira bloco pré-2.8, sem versão extra. |
| RES-01 | Adiada 2.8 | P2 | Política de falha do overlay (manter quadro ≤8 s, ocultar suave, reconectar). |
| RES-02 | Adiada 2.8 | P2 | Manter PC acordado com timeline/OBS ativos; avaliar crate que encapsule sem quebrar `forbid(unsafe)`. |
| RES-03 | Já existe | — | Instância única (`already_running` abre o painel e sai) + supervisor com prova de identidade e anti-órfão. |
| RES-04 | Já existe | — | OBS reconecta com backoff 5→60 s e cena por papel reaplicada. |
| RES-05 | Já existe | — | Semana em cache rotulada cópia local. Parser como dados atualizável: recusado (superfície nova). |
| RES-06 | Válida | P2 | Disco cheio/arquivo bloqueado: junto ENG-02 (aviso, memória preservada). |
| RES-07 | Já existe | — | Relógio monotônico `SteadyClock` + teste de saltos. |
| RES-08 | Adiada 2.8 | P3 | `network/selftest` para AP isolation, junto SEC-06g. |
| RES-09 | Já existe (parcial) | P2 | Rollback `.old.exe`, health-check e backup pré-dev existem; `state.json.vN.bak` geral entra com ENG-02. |
| RES-10 | Adiada 2.8 | P3 | Plano B documentado para o operador. |
| Testes de falha/replay | Adiada 2.8 | P2 | Chaos + fixtures WOL + upgrade/downgrade; replay de reunião real se o diário de comandos (UX-12b) entrar. |
| Guarda-corpos | Válida | — | Caracterização antes de refatorar, um item por bloco, orçamentos como teste: já é o modo de trabalho; congelar feature e RC de 1 semana não se aplicam ao ritmo/canais atuais. |
| Treinamento | Adiada 2.8 | P3 | Quickstart imprimível + checklist de 5 itens (doc). Semana de exemplo já existe (`seed/`). |

## Ordem sugerida

1. **Bloco pré-2.8 (válidas P1/P2):** SEC-01, ENG-02/03 + NET-01/02/03
   (+ teste net-budget), SEC-02/03, A11Y-01 + pacote pair (FE-07),
   FE-03/REL-07 docs, LEG-04, REL-03, miudezas SEC-06a/b/c/h e SEC-10.
   Feito em 2026-12-19 (commits locais, sem push): SEC-01/02/03,
   ENG-02, ENG-03 + NET-01/02/03 + net-budget, A11Y-01 + pacote pair
   (A11Y-02–05, FE-07, SEC-06c), A11Y-06/FE-08 (overlay sem
   `aria-live`, `alt` PT/EN), FE-03/REL-07 docs (README PWA honesto,
   SECURITY), LEG-04 (`PRIVACY.md` PT/EN), REL-03
   (`docs/RELEASE-CHECKLIST.md`), SEC-04 parcial (frame-ancestors
   fora de painel/overlay), FE-05 (SW versionado, pair/token fora do
   cache), FE-09 (check legado PS1 separado), miudezas
   SEC-06a/b/h e SEC-10a/b/c (+ relato privado no SECURITY).
   **Bloco pré-2.8 fechado localmente**; resta só push/CI e o teste
   do Andrey.
2. **2.8:** PROD-01 + ENG-06, pareamento com aprovação e sessão deslizante,
   automação visível, fontes locais, CI e2e/visual/soak (colagem do
   Andrey), release via CI com attestations, axe, RES-01/02, UX-12b.
3. **3.0:** estado tipado, bundle ES modules, API v1/OpenAPI/jobs,
   HTTPS LAN/PWA real, CSP estrita, assinatura offline.

> **Feitos depois desta análise (2026-12-19):** sessão deslizante de
> operar (bloco 36), keepawake, PLANO-B, idempotência `commandId`
> (bloco 15) e `DELETE /api/pair/devices/{id}` no contrato
> `API_ROUTES`. Itens acima que os citam como futuros estão superados.
