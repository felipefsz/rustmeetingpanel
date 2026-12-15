# Testes por categoria

Suíte permanente (não há testes temporários versionados; rascunho de teste vai
para `tests/scratch/` e não é commitado). Scripts em `package.json`.

## Estáticos (sem servidor)
- `check-encoding.cjs`, `check-i18n.cjs`, `check-motion.cjs`,
  `repository-layout.cjs`, `ui-kit-static.cjs`, `media-order.cjs`
- PowerShell: `check-docs.ps1`, `check-licenses.ps1`, `check-powershell.ps1`

## Servidor/fontes (PowerShell)
- `source-registry.ps1`, `wol-catalog.ps1`, `song-catalog.ps1`,
  `cover-cache.ps1`, `publication-issue.ps1`, `media-download.ps1`,
  `media-scope.ps1`, `playback-state.ps1`, `timeline-schedule.ps1`,
  `import-server-functions.ps1`

## UI no navegador (Playwright, servidor iniciado)
- `ui-kit.cjs`, `kit-browser.cjs`, `media-group-collapse.cjs` (servidor
  estático próprio + API mockada), `design-ui.cjs`, `media-ui.cjs`,
  `media-audit.cjs`, `editor-ux.cjs`, `panel-navigation.cjs`, `route-ux.cjs`,
  `operations.cjs`, `performance.cjs`
- Linha do tempo/movimento: `timeline-media.cjs`, `timeline-parts.cjs`,
  `motion-runtime.cjs`, `motion-exits.cjs`
- Apoio: `browser-path.cjs`
- Sem script em `package.json`: `media-scope.ps1`, `import-server-functions.ps1` (acima) e `rust-parity.sh`

## Rust

- Unitários no próprio crate (`#[cfg(test)]` em `src/*.rs`, 93 testes
  contados em 2026-12-14): `cargo test --locked` na raiz.
- `rust-parity.sh`: smoke de contrato contra o binário debug (health,
  state, timer, action, upload, calendar, sources/catalog status, 404/405).
- CI `.github/workflows/rust.yml`: build release + test + clippy
  `-D warnings` (Windows/Ubuntu) e `cargo audit`, só quando `rust/**` muda.
- Fixtures: ver `tests/fixtures/README.md` e `tests/fixtures/wol/README.md`.
