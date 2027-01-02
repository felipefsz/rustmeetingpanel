# Testes por categoria

Nota: testes Rust que mexem em estado global compartilhado rodam
serializados (trava própria), p/ não flakarem em paralelo no CI.

Suíte permanente (não há testes temporários versionados; rascunho de teste vai
para `tests/scratch/` e não é commitado). Scripts em `package.json`.

## Estáticos (sem servidor)
- `check-encoding.cjs`, `check-i18n.cjs`, `check-motion.cjs`,
  `repository-layout.cjs`, `ui-kit-static.cjs`, `media-order.cjs`,
  `profiles-static.cjs`, `versioninfo-static.cjs`, `report-checklist.cjs`,
  `v260-flows.cjs` (simulação ponta a ponta da 2.6.0: autostart,
  canal dev, histórico, import de perfil; precisa do binário
  compilado, `cargo build && npm run test:v260-flows`; o caso de
  import concorrente prova o comportamento 1 ok + 1×409, não isola
  a revalidação dentro do lock)
  `cfg-static.cjs` (auditoria cfg Windows/Linux sem MSVC: item morto ou
  pendurado por SO e literal de caminho absoluto em teste; `--self-test`
  prova que rejeita os padrões que quebraram o CI Windows)
- PowerShell: `check-docs.ps1`, `check-licenses.ps1`, `check-powershell.ps1`

## Servidor/fontes (PowerShell)
- `source-registry.ps1`, `wol-catalog.ps1`, `song-catalog.ps1`,
  `cover-cache.ps1`, `publication-issue.ps1`, `media-download.ps1`,
  `media-scope.ps1`, `playback-state.ps1`, `timeline-schedule.ps1`,
  `import-server-functions.ps1`

## UI no navegador (Playwright, servidor iniciado)
- `ui-kit.cjs`, `kit-browser.cjs`, `media-group-collapse.cjs` (servidor
  estático próprio + API mockada), `design-ui.cjs`, `media-ui.cjs`,
  `media-audit.cjs`, `media-hard.cjs`, `editor-ux.cjs`,
  `panel-navigation.cjs`, `route-ux.cjs`, `operations.cjs`,
  `performance.cjs`, `a11y-audit.cjs`, `mobile-responsive.cjs`,
  `overlay-resolutions.cjs`, `palette-settings.cjs`, `seek-timer.cjs`,
  `visual-kit.cjs`, `week-calendar.cjs`, `soak.cjs` (soak acelerado),
  `backup-drill.cjs`
- Linha do tempo/movimento: `timeline-media.cjs`, `timeline-parts.cjs`,
  `motion-runtime.cjs`, `motion-exits.cjs`
- Apoio: `browser-path.cjs`
- Sem script em `package.json`: `media-scope.ps1`, `import-server-functions.ps1` (acima) e `rust-parity.sh`

## Rust

- Rust: `cargo test --locked` na raiz — 323 testes listados em
  2027-01-02 (`--offline -- --list`, sem rodar: testes de socket
  abrem porta efêmera fora do pool aprovado; 317 unitários no crate
  + 6 de integração em `tests/native_client_integration.rs`).
  Último verde completo local: 321 em 2026-12-26 (315+6); o verde
  atual é o do CI.
- `fault-injection.cjs` (falha induzida hermética: kill -9 no timer e
  no debounce, upstream 500 via proxy local, escrita falhando e disco
  cheio em tmpfs; precisa do binário, `cargo build && npm run
  test:fault`) e `perf-local.cjs` (latência comando→frame SSE do
  overlay + CPU/RSS em repouso, binário release; `npm run
  test:perf-local`). Casos, esperado e limites:
  `docs/FAULT-INJECTION.md`.
- `rust-parity.sh`: smoke de contrato contra o binário debug (health,
  state, timer, action, upload, calendar, sources/catalog status, 404/405).
- CI `.github/workflows/rust.yml` (versão vigente é a colada no
  GitHub; a cópia local pode defasar, pois a integração não edita
  workflows): 6 jobs — `build-test` Windows/Ubuntu (build release +
  test + clippy `-D warnings`), `audit`, `frontend checks`, `deny` e
  `android (APK)`; CI: run 229 é a do bloco 42 (só baixar com
  verde conferido). Android: 318 testes `@Test` em
  `apps/android-native/app/src/test` (bloco 42 incluiu whitelist
  do filtro do histórico, histórico fonte 200%, pull-to-refresh
  Partes/Mídias, idioma dentro da folha e os 2 da paleta de busca
  — filtra/seleciona e estado vazio).
  Atenção: `CHANGELOG.md` sozinho não dispara o CI (filtro de paths);
  mudança só em doc pode precisar de um arquivo que dispare junto.
- Fixtures: ver `tests/fixtures/README.md` e `tests/fixtures/wol/README.md`.

## Também na suíte (inventário 2027-01-02)
- Estáticos/contrato: `a11y-static.cjs`, `autostart-static.cjs`,
  `closing-gate.cjs`, `favicon-cache.cjs`, `legal-onboarding.cjs`
  (onboarding/termos), `live-protections-static.cjs`,
  `media-preview-cache.cjs`, `media-progress-bar.cjs`,
  `panel-presentation-static.cjs`, `settings-organization.cjs`,
  `song-names-static.cjs`, `update-auto-check-static.cjs`,
  `visual-manifest.cjs`, `week-skeleton.cjs`.
- Servidor/sync (portas só do pool fixo do `AGENTS.md`):
  `command-ack.cjs`, `media-show-sync.cjs`, `mobile-editors.cjs`,
  `net-budget.cjs`, `panel-narrow.cjs`, `remote-presentation.cjs`,
  `supervisor-headless.sh`, `sync-measure.cjs`,
  `video-command-telemetry.cjs`, `video-ended-replay.cjs`.
- `native_client_integration.rs`: integração do cliente nativo (Rust).
