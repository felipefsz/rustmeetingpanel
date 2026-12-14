# Claude Code Guide

Leia primeiro `AGENTS.md` e siga suas regras para este repositório. Consulte
`README.md` para operação, `docs/TECHNICAL-DOCUMENTATION.md` para contratos e
`docs/PROJECT.md` para decisões de arquitetura, `docs/DOMAIN-NOTES.md` para
regras de domínio, `docs/JW-LIBRARY-NOTES.md` para interoperabilidade e
`docs/RUST-MIGRATION.md` + `docs/APP-PLAN.md` para o backend Rust. Estado:
PowerShell é o oficial até o corte aprovado; o Rust (branch
`rust-migration`) já equivale com o mesmo frontend/contrato, exe único com
janela do app/bandeja, SSE, LAN opt-in com QR, remoto/PWA, obs-websocket
opcional e self-update GitHub. Faça alterações incrementais, preserve
`cache/`, `storage/`, backups e releases, e valide o fluxo real do servidor,
painel e overlay quando a mudança os afetar (Rust: `cargo test` na raiz).
