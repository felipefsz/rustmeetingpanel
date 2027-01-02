# Repository Guidelines

## Visão geral

Este é um painel local para controlar reuniões JW no OBS Studio. O backend
**Rust é o oficial** (branch `main`, Cargo na raiz, exe único); o PowerShell
v1.1.0 é legado arquivado em `legacy/ps1/`, sem manutenção. O frontend é
HTML, CSS e JavaScript sem framework de runtime, embutido no exe; não quebre
o contrato de API. npm é usado apenas para validação e testes. O conteúdo
JW/WOL é obtido em fontes oficiais e mantido no cache local conforme a
configuração. Versão pública: v2.7.0; código em v2.8.0
(em desenvolvimento, ainda não publicada).

> **REGRA DE RELEASE (Andrey): antes de atualizar/publicar qualquer versão,
> conferir TODOS os `.md` do projeto e coisas do tipo — README, CHANGELOG,
> ROADMAP, demais docs, texto da release e toda versão citada — e deixar
> tudo coerente com a versão que vai sair. Nada de doc citando versão,
> backend ou recurso que já mudou.**

## Regras permanentes do Andrey

- **Paleta intocável**: as cores atuais são exatamente o que Andrey quer;
  melhore forma/comportamento, nunca a paleta. Referência visual: Astryx
  (design system da Meta) + `DESIGN.md`; AWESOME DESIGN.MD só como
  inspiração de padrões filtrada. Não é projeto oficial JW; mesma linha
  editorial, inspiração em jw.org/wol/hub.
- **Tudo sem custo**: nada de certificado/serviço pago; só alternativas
  gratuitas. Dependência nova só segura, enxuta e justificada; usuário
  comum não depende de rede além do necessário.
- **Versões**: SemVer sem pular número nas releases; minor só com conteúdo
  substancial (se estiver pouco, acumule na mesma versão). Release sempre
  Windows+Linux juntos, texto PT e EN separados por uma linha `---`;
  Andrey publica manualmente. Estado: pública **2.7.0**; código
  **2.8.0 em desenvolvimento** (próxima a publicar, sem pular número).
- **Modo de trabalho**: "continuar" = sequência com subagentes em paralelo
  + críticos de engenharia sênior e de design produto/UI/UX a cada fase,
  testes no terminal sempre, push por bloco, não ignorar erros, funcional
  primeiro. Respostas curtas (resultado, evidência, próximo passo);
  rodadas pesadas conforme necessidade/pedido, sem desperdício de tokens.
- **GitHub**: repo `felipefsz/rustmeetingpanel` (Andrey renomeia depois —
  não renomeie nem mude o destino). Push por snapshot com card de
  aprovação dele; a integração **não edita `.github/workflows/*` (403)** —
  workflow só Andrey cola manualmente na `main`. Se o card expirar, nada
  subiu: diga claramente e tente de novo com ele presente.
- **Android reaberto por Andrey (2026-12-20)**: remote nativo Kotlin/Compose
  em `apps/android-native/`, telas 100% nativas sem WebView (`/remote`
  web só como reserva), painel como referência-mãe, escopo
  Windows/Linux/APK (iOS fora por enquanto). Scaffold Tauri em
  `apps/android/` segue guardado. Plano/estado:
  `docs/REMOTE-ANDROID-NATIVO.md` + `apps/android-native/PARIDADE.md`.
- Não afirme verificação total sem ter feito: diga o que foi verificado,
  o que não foi e o que só o CI ou o teste dele no PC/OBS/celular prova.

## Ordem de leitura (agente novo)

1. Este `AGENTS.md` inteiro. 2. `docs/ROADMAP.md` + `docs/PENDING-FIXES.md`
(estado e pendências). 3. `docs/PROJECT.md` + `docs/DOMAIN-NOTES.md`
(decisões e regras de domínio). 4. `docs/TECHNICAL-DOCUMENTATION.md`
(contratos) antes de codar. 5. Visual: `DESIGN.md`, `PRODUCT.md`,
`docs/UI-KIT.md`, `docs/ASTRYX-ADOPTION.md`. 6. Antes de release: todos
os .md (regra no topo) + `CHANGELOG.md`. Legado PS1 e Android só se a
tarefa pedir.

## Índice de todos os .md

Raiz: `AGENTS.md` (este mapa/regras) · `CLAUDE.md` (entrada Claude, aponta
pra cá) · `README.md` (operar/instalar, estado) · `CHANGELOG.md` (por
versão) · `DESIGN.md` (sistema visual/paleta) · `PRODUCT.md` (produto) ·
`SECURITY.md` (segurança/LAN) · `PRIVACY.md` (dados locais/rede, PT/EN) · `docs/TERMS.md` (termos de uso versionados, PT/EN) ·
`THIRD-PARTY-NOTICES.md` (licenças).

Docs: `docs/ROADMAP.md` (camadas/blocos por versão) ·
`docs/PENDING-FIXES.md` (pendências dos críticos) · `docs/PROJECT.md`
(decisões/documentação completa) · `docs/DOMAIN-NOTES.md` (regras de
domínio JW/reunião) · `docs/TECHNICAL-DOCUMENTATION.md` (contratos) ·
`docs/API-INVENTORY.md` (rotas /api/*) · `docs/UI-KIT.md` (componentes) ·
`docs/ASTRYX-ADOPTION.md` (mapa Astryx) · `docs/APP-PLAN.md` (apps
desktop/celular, decisão Tauri) · `docs/REMOTE-ANDROID-NATIVO.md`
(remote Android nativo Kotlin/Compose: padrões Meta/Google/Discord/
Play Store, telas, animação, self-update; telas nativas entregues) ·
`docs/APP-RUST-PLAN.md` (janela
desktop nativa Rust sem WebView: pesquisa, Slint×egui, fases) · `docs/DISTRIBUTION.md` (distribuição
grátis, canais, workflow por tag) · `docs/PACKAGING.md` (empacotamento) ·
`docs/SIGNPATH.md` (assinatura gratuita, candidatura dele) ·
`docs/DEPENDENCIES.md` (auditoria de dependências) ·
`docs/EXTERNAL-REFERENCES.md` (repos/skills avaliados) ·
`docs/JW-LIBRARY-NOTES.md` (interoperabilidade JW Library) ·
`docs/DOWNLOAD-SPEC.md` (download de mídia) · `docs/REFRESH-SPEC.md`
(pipeline /api/refresh) · `docs/TIMELINE-SPEC.md` (timeline automática) ·
`docs/TIMER-SPEC.md` (temporizador) · `docs/REGEX-INVENTORY.md` (regex do
porte) · `docs/PLAYLIST-FIXTURES.md` (fixtures .jwlplaylist) ·
`docs/RUST-MIGRATION.md` (histórico da migração) ·
`docs/PORTING-STATUS.md` (estado do porte, histórico) ·
`docs/SOAK-AND-VISUAL-CI.md` (soak/baselines, visual.yml) ·
`docs/FAULT-INJECTION.md` (falha induzida + desempenho local) ·
`docs/STREAM-DECK.md` (automações locais) ·
`docs/CLAUDE-REVIEW-ANALYSIS.md` (veredito item a item da revisão externa
00–10 de 2026-12-19: válidas/já existe/adiadas 2.8/3.0) ·
`docs/PLANO-B.md` (falhas ao vivo: overlay, suspensão, isolamento de rede, backup) ·
`docs/RELEASE-CHECKLIST.md` (checklist de publicação, regra dos .md) ·
`docs/ANDROID-COMPOSE-CLI.md` (Android CLI/Compose atuais e prioridade) ·
`docs/APP-RUST-SCORES.md`/`APP-RUST-SPIKE.md`/`APP-RUST-TOP20.md`
(pesquisa GUI Rust) · `brand/README.md` (identidade visual).

Outros: `legacy/ps1/README.md` (legado v1.1.0, sem manutenção) ·
`packages/releases/README.md` (assets de release) · `tests/README.md`
(testes por categoria) · `tests/fixtures/README.md` (fixtures de
contrato) · `tests/fixtures/wol/README.md` (corpus WOL) ·
`skills-muse/lean-panel-work/SKILL.md` (trabalho enxuto) ·
`skills-muse/panel-design-critique/SKILL.md` (crítica de design) ·
`apps/android/README.md` (scaffold Tauri guardado) ·
`apps/android/HANDOFF-GOOGLE-AI.md` (dossiê Android) ·
`apps/android-native/README.md` (Kotlin/Compose que funcionou) ·
`apps/android-native/NOTICE.md` (avisos do nativo) ·
`apps/android-native/KEYSTORE.md` (assinatura/secrets/job Android) ·
`apps/android-native/PARIDADE.md` (inventário painel×Android) ·
`apps/android-native/public/assets/aistudio/HANDOFF-GOOGLE-AI_b88cd39e.md`
(cópia do dossiê no app nativo).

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
  etc.). `#![deny(unsafe_code)]` (allow só no código gerado pela macro Slint em
  `native_ui.rs`, feature `native`); `Cargo.toml`/`Cargo.lock` na raiz.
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
- `apps/android-native/`: APK Android nativo Kotlin/Compose; `apps/android/`: scaffold Tauri guardado; `brand/`: logo/identidade.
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
  reiniciar) com pareamento por QR e papéis só-ver (30 d)/operar
  (janela ociosa de 12 h com renovação deslizante pelo uso, teto
  absoluto de 30 d do pareamento). Quem opera pode usar no celular
  `settings`/`program`/`meeting-type` só com a allowlist mínima de
  chaves ao vivo; LAN/OBS/autostart/cache/reset, criar/editar/excluir
  perfis, upload, backup, atualização do servidor, shutdown e overlay
  seguem só no PC (`auth.rs`/`pairing.rs`). Nunca afrouxe isso sem
  atualizar `SECURITY.md`.
- obs-websocket é opcional e desligado por padrão (`settings.obsEnabled`);
  a senha nunca entra no `state.json` nem vai para host público.
- Self-update em 3 canais (Estável/Teste/Alpha-Actions) só aceita build
  do GitHub do projeto com digest SHA-256 da API, health-check e
  rollback (`.old.exe`); sem digest, falha fechado; nenhum token
  embutido (Alpha baixa o ZIP via nightly.link).
- Valide com `cargo test` na raiz (323 testes listados em 2027-01-02 (`cargo test --locked --offline -- --list`: 317 unitários + 6 de integração; não rodados localmente porque testes de socket abrem porta efêmera fora do pool aprovado — último verde completo: 321 em 2026-12-26, 315+6; verde atual é o do CI); CI: run 229 é a do bloco 42 (só baixar com verde conferido)) e clippy `-D warnings`;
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

### Portas locais de teste — pool fixo (Andrey, 2026-12-25)

No ambiente do agente, cada `127.0.0.1:<porta>` novo pede um card de
aprovação ao Andrey; porta já aprovada fica salva e não pede de novo.
Ele fixou o teto em ~20 portas. **Nunca** usar `listen(0)`, porta
aleatória, porta por PID ou "porta livre" em teste ou servidor local
ad-hoc — reusar só este pool de 20 portas já aprovadas, cada uma com
dono (teste simultâneo não compartilha porta):

| Porta | Dono |
|---|---|
| 33099 / 34827 / 38833 / 46839 | slots ad-hoc de agente (1 por agente) e ciclo do `fault-injection` |
| 33571 | `remote-presentation` |
| 33587 | `command-ack` |
| 36441 | `mobile-responsive` |
| 36493 | `media-group-collapse` |
| 36557 / 40529 | `perf-local` (proxy / servidor) |
| 36721 | `media-hard` e `media-download.ps1` |
| 37087 / 44739 | `supervisor-headless` (servidor / porta ocupada) |
| 38107 | `panel-narrow` |
| 38763 | `mobile-editors` |
| 39659 | `overlay-resolutions` |
| 41439 | `kit-browser` |
| 41887 | `sync-measure` |
| 45693 | `video-command-telemetry` |
| 45721 | `fault-injection` (proxy) |

Servidor ad-hoc neste ambiente sobe num slot livre
(33099/34827/38833/46839), não em 9387 nem em porta nova; teste UI
aponta `PANEL_TEST_URL` para esse slot. Teste novo pega porta do pool
sem colidir com simultâneo e registra o dono aqui — sem passar de ~20.
Portas fixas antigas dos testes (19401, 19487–19492, 19587, 9499)
seguem como estão: já são fixas, não geram card novo a cada rodada.
Push/aprovação de rede: agrupar num card só sempre que der.

## Segurança e mudanças

Não versionar `.env`, estado, cache, logs ou artefatos Playwright. Não executar
HTML recebido, não aceitar URLs arbitrárias e manter uploads e proxy restritos.
Dependências vendorizadas devem manter sua licença em `THIRD-PARTY-NOTICES.md`.
`PRODUCT.md` e `DESIGN.md` existem e são mantidos: atualize-os quando
produto ou sistema visual mudarem (e confira todos os `.md` antes de
publicar uma versão — regra no topo deste arquivo).
Use Conventional Commits, por exemplo
`fix: preserve playlist images`, e descreva testes e impacto visual no PR.
