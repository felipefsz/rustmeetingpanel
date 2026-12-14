# Estado do porte Rust (atualizado 2026-12-14)

Validado pelo Andrey no Windows: janela do exe, bandeja, LAN + QR +
remote no celular funcionando. CI verde; cargo test 95/95; clippy limpo.

## Funcionando (paridade PS1 ou melhor)
- Todas as rotas /api/* + SSE, pareamento, self-update, app/status, OBS
- Refresh pt/en, capa JWPUB, cânticos, imagens/livros das partes
- Snapshot semanal em cache + fallback offline/seed; retenção cacheWeeks
- Timeline na regra do Andrey; timer/vídeo/preview sincronizado mudo
- Playlist .jwlplaylist com thumbs e resolução oficial GETPUBMEDIALINKS
- Downloads em segundo plano com cópia local no play
- Janela do app (wry), bandeja, /remote mobile, PWA (shell)
- Idioma en completo; tema da publicação; headers/ETag/404

## Restante antes do corte
- Validação longa em reunião real no Windows/OBS
- Pendências em docs/PENDING-FIXES.md (quota/.part, teto SSE, HTTPS LAN)
- Corte: Rust oficial, PS1 legado, primeira release (decisão do Andrey)


## Corte v2.0.0 (2026-12-14)

Rust oficial, Cargo na raiz, PS1 em `legacy/ps1/`, versão 2.0.0 em todo o código. Releases: `v2.0.0` (exe) e `v1.1.0-ps1` (legado sem Rust).
