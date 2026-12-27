# Claude Code Guide

Leia primeiro `AGENTS.md` (regras permanentes, ordem de leitura e índice de todos os .md) e siga suas regras para este repositório. Consulte
`README.md` para operação, `docs/TECHNICAL-DOCUMENTATION.md` para contratos e
`docs/PROJECT.md` para decisões de arquitetura, `docs/DOMAIN-NOTES.md` para
regras de domínio, `docs/JW-LIBRARY-NOTES.md` para interoperabilidade e
`docs/RUST-MIGRATION.md` (histórico) + `docs/APP-PLAN.md` para o backend.
Estado: **Rust é o oficial** (branch `main`, Cargo na raiz; v2.7.0 pública, código em 2.8.0 em desenvolvimento), exe único com janela do app/bandeja e supervisor Slint, SSE,
LAN opt-in com QR, remote Android nativo Kotlin/Compose (`/remote` web só como reserva), obs-websocket opcional e self-update GitHub;
PowerShell v1.1.0 é legado em `legacy/ps1/`, sem manutenção. Antes de
atualizar/publicar uma versão, confira todos os `.md` do projeto e o texto
da release e deixe tudo coerente com a versão que vai sair (regra em
`AGENTS.md`). Faça alterações incrementais, preserve `cache/`, `storage/` e
backups, e valide o fluxo real do servidor, painel e overlay quando a
mudança os afetar (`cargo test` na raiz).
