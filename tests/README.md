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

- Unitários no próprio crate (`#[cfg(test)]` em `src/**/*.rs`, 217 testes
  anotados — 189 `#[test]` + 12 `#[tokio::test]` — contados em
  2026-12-17): `cargo test --locked` na raiz.
- `fault-injection.cjs` (falha induzida hermética: kill -9 no timer e
  no debounce, upstream 500 via proxy local, escrita falhando e disco
  cheio em tmpfs; precisa do binário, `cargo build && npm run
  test:fault`) e `perf-local.cjs` (latência comando→frame SSE do
  overlay + CPU/RSS em repouso, binário release; `npm run
  test:perf-local`). Casos, esperado e limites:
  `docs/FAULT-INJECTION.md`.
- `rust-parity.sh`: smoke de contrato contra o binário debug (health,
  state, timer, action, upload, calendar, sources/catalog status, 404/405).
- CI `.github/workflows/rust.yml`: jobs `build-test` (build release + test
  + clippy `-D warnings`, Windows/Ubuntu), `audit` (`cargo audit`),
  `frontend` e `deny` (`cargo-deny`); dispara em push/PR quando mudam
  `src/**`, `Cargo.*` ou o próprio workflow. Pendência manual: `build.rs`
  ainda está fora desses `paths` — mudança só nele não dispara o CI
  (a integração não edita o workflow; Andrey cola o ajuste).
- Fixtures: ver `tests/fixtures/README.md` e `tests/fixtures/wol/README.md`.
