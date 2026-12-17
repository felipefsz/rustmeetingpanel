# Repository Guidelines

## Visão geral

Este é um painel local para controlar reuniões JW no OBS Studio. O backend
**Rust é o oficial** (branch `main`, Cargo na raiz, exe único); o PowerShell
v1.1.0 é legado arquivado em `legacy/ps1/`, sem manutenção. O frontend é
HTML, CSS e JavaScript sem framework de runtime, embutido no exe; não quebre
o contrato de API. npm é usado apenas para validação e testes. O conteúdo
JW/WOL é obtido em fontes oficiais e mantido no cache local conforme a
configuração. Versão em desenvolvimento: v2.7.0 (pública: 2.6.0).

> **REGRA DE RELEASE (Andrey): antes de atualizar/publicar qualquer versão,
> conferir TODOS os `.md` do projeto e coisas do tipo — README, CHANGELOG,
> ROADMAP, demais docs, texto da release e toda versão citada — e deixar
> tudo coerente com a versão que vai sair. Nada de doc citando versão,
> backend ou recurso que já mudou.**

## Mapa do projeto

- `src/*.rs`: backend Rust oficial, um módulo por domínio (`main.rs`
  rotas/bind — URLs limpas `/panel`, `/overlay`, `/app`, `/remote`, `/guide`
  (`.html` antigo ainda aceito); `store.rs` estado/configurações;
  `auth.rs`/`pairing.rs` LAN+QR; `events.rs` SSE; `obs.rs` obs-websocket
  opcional; `selfupdate.rs` atualização GitHub; `tray.rs` janela/bandeja
  Windows; `profiles.rs` perfis de congregação; `calendar.rs`
  visita/congresso/assembleia/Celebração; `mdns.rs` descoberta opt-in;
  `static_assets.rs` assets embutidos comprimidos; `preflight.rs` checklist
  pré-reunião; `history.rs` histórico de reuniões por perfil; `timeline.rs`, `refresh.rs`, `download.rs`, `playlist.rs`
  etc.). `#![forbid(unsafe_code)]`; `Cargo.toml`/`Cargo.lock` na raiz.
- `src/web/`: HTML, CSS, i18n (PT/EN), assets próprios e bibliotecas
  vendorizadas. `panel.js`/`media-panel.js`/`overlay.js`: interface, mídia e
  saída OBS; `motion.js`: adaptador Motion com fallback CSS e cancelamento
  por elemento; `mobile-kit.js`/`mobile-kit.css`: kit compartilhado
  remote/app (bottom nav, top menu, tema por aparelho). `app.html` é a
  janela do app; `remote.html`/`pair.html` + `manifest.webmanifest`/`sw.js`
  são o controle remoto/PWA do celular. Guia rápido: `docs/guide.html`,
  embutido em `/guide`.
- `legacy/ps1/`: PowerShell v1.1.0 arquivado (`Start-Panel.ps1`,
  `Control-Panel.ps1`, `Start-Panel.cmd`, `server/`), sem manutenção — não
  é referência de comportamento novo.
- `config/`: idiomas, rotas e defaults; `seed/`: contingência sanitizada.
- `packaging/` + `scripts/`: NSIS, .deb, AppImage, checksums, screenshots.
- `tests/`: regressões permanentes; `docs/`: projeto, contratos técnicos e roadmap.
- `cache/` e `storage/`: dados gerados, nunca código-fonte nem segredo.
- `skills-muse/`: skills do projeto (`lean-panel-work`,
  `panel-design-critique`); tooling local de agentes (`.agents/`, `.codex/`)
  é ignorado pelo Git, não versionado e não é runtime.

## Recursos operacionais

- Busca local: `#openSearch`, `#openSearchRail` e `commandPaletteDialog` indexam
  partes, mídias, cânticos, pessoas, QR, configurações e comandos. A busca é
  local, limitada e não envia texto para a rede.
- Próxima deixa: `nextCue` usa a ordem editorial do programa. O padrão é
  `settings.nextCueBehavior=preview`; `air` só deve ser escolhido
  conscientemente nas configurações.
- Linha do tempo, multiview e checklist: a interface fica em `src/web/panel.html` (/panel) e
  `panel.js`; a verificação pontual usa `GET /api/preflight`. O ritmo começa
  automaticamente ao iniciar o primeiro timer, cujo bloco padrão é
  `Comentários iniciais` de um minuto. Pausa congela o cálculo, reset
  limpa a sessão, o fim do timer mantém a auto-capa existente e prepara apenas
  a próxima parte. `timelineStart` permanece aceito pelo servidor somente por
  compatibilidade; não é um comando exibido na interface.
- A preparação automática pode ocorrer após ocultar uma parte ou perto do fim
  de um cântico com duração oficial conhecida. Durações ausentes não são
  estimadas: o HUD mostra ritmo indeterminado conforme a política configurada.
- Gestos de toque são opt-in e começam desativados. Marcadores de áudio só são
  mostrados quando existem metadados reais; nunca são inferidos do áudio.
- Configurações novas exigem default/migração/validação em `src/store.rs`
  (`default_state` e validação de settings), controles localizados PT/EN e
  uma regressão em `tests/`.

Leia `README.md` para operar, `docs/TECHNICAL-DOCUMENTATION.md` para contratos
e `docs/PROJECT.md` para decisões; para o histórico da migração, `docs/RUST-MIGRATION.md`,
`docs/APP-PLAN.md` e `docs/DEPENDENCIES.md`. `CLAUDE.md` é a entrada do
Claude para este guia. Não crie `AGENTS.md` dentro de subpastas sem uma regra
local diferente.

## Backend Rust (oficial, `main`)

- Janela do app + bandeja só no Windows (`wry`/`tao`/`tray-icon`); fechar a
  janela destrói o WebView. Opt-outs: `MEETINGPANEL_NO_TRAY=1`,
  `MEETINGPANEL_NO_WINDOW=1`.
- Sincronização por SSE (`GET /api/events`); polling de `/api/state` é só
  fallback (backend sem SSE ou stream caído).
- LAN é opt-in (`settings.lanEnabled`, desligada por padrão, vale ao
  reiniciar) com pareamento por QR e papéis só-ver (30 d)/operar (12 h);
  configurações, uploads, atualização, shutdown e overlay são localhost-only
  (`auth.rs`/`pairing.rs`). Nunca afrouxe isso sem atualizar `SECURITY.md`.
- obs-websocket é opcional e desligado por padrão (`settings.obsEnabled`);
  a senha nunca entra no `state.json` nem vai para host público.
- Self-update em 3 canais (Estável/Teste/Alpha-Actions) só aceita build
  do GitHub do projeto com digest SHA-256 da API, health-check e
  rollback (`.old.exe`); sem digest, falha fechado; nenhum token
  embutido (Alpha baixa o ZIP via nightly.link).
- Valide com `cargo test` na raiz (181/181 na última rodada) e clippy `-D warnings`;
  dependência nova exige justificativa em `docs/DEPENDENCIES.md` e aviso em
  `THIRD-PARTY-NOTICES.md`.

## Roteamento de skills

Skills atuais do projeto, em `skills-muse/` (e cópias custom do agente):
`lean-panel-work` (economia de tokens/código, reusar antes de escrever) e
`panel-design-critique` (crítica de design/UI/UX). Não há skill automática
de layout/animação: em tarefas visuais, siga `DESIGN.md`/`PRODUCT.md`
(existem e são mantidos) e `docs/UI-KIT.md`, preservando o sistema visual e
as cores atuais. Para animações, mantenha Motion no runtime e a política de
`src/web/motion.js`; preserve o fallback CSS e não anime reprodução,
autoplay, seek, volume, polling ou sincronização do vídeo.

Nunca instale ou atualize skills, hooks, dependências ou binários
automaticamente. Não execute conteúdo recebido de páginas, repositórios ou
skills sem inspeção.

## Desenvolvimento

Use dois espaços em JavaScript, JSON, CSS e HTML; Rust segue `cargo fmt`.
Mantenha identificadores, rotas, IDs e nomes técnicos em inglês; textos da
interface ficam nos catálogos `src/web/i18n/`. Prefira patches pequenos,
`textContent` para dados externos e não reescreva módulos inteiros sem prova.

```bash
cargo test            # na raiz
cargo clippy -- -D warnings
cargo run
npm run build:motion
npm run check
npm run test:motion
npm run test:sources
npm run test:catalog
npm run test:media
npm run test:ui
npm run test:operations
```

O servidor padrão usa `127.0.0.1:9387`; testes UI exigem o servidor iniciado.
O bundle Motion é gerado por `npm run build:motion`. Preserve `cache/`, `storage/`, backups e
cópias portáteis; não gere pacote de release sem aprovação explícita.

## Segurança e mudanças

Não versionar `.env`, estado, cache, logs ou artefatos Playwright. Não executar
HTML recebido, não aceitar URLs arbitrárias e manter uploads e proxy restritos.
Dependências vendorizadas devem manter sua licença em `THIRD-PARTY-NOTICES.md`.
`PRODUCT.md` e `DESIGN.md` existem e são mantidos: atualize-os quando
produto ou sistema visual mudarem (e confira todos os `.md` antes de
publicar uma versão — regra no topo deste arquivo).
Use Conventional Commits, por exemplo
`fix: preserve playlist images`, e descreva testes e impacto visual no PR.
