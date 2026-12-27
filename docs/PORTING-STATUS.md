# Estado do porte Rust (histórico; corte feito)

> **Histórico pré-corte (PowerShell).** Estado atual: Rust oficial na
> `main` (PS1 legado em `legacy/ps1/`), v2.7.0 pública;
> código em **2.8.0 (em desenvolvimento, ainda não publicada)**,
> camadas 0–5 fechadas no essencial e remote Android nativo
> Kotlin/Compose ativo (`/remote` web só como reserva).
> Onde este texto divergir do código, vale o código (`src/*.rs`) e
> `docs/ROADMAP.md` / `docs/API-INVENTORY.md`.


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

## Restante antes do corte (resolvido)
- [x] Corte: Rust oficial na `main`, PS1 legado em `legacy/ps1/`.
- [x] Quota/.part e teto SSE feitos (Camada 1); HTTPS LAN adiado.
- Pendências vivas: docs/PENDING-FIXES.md.


## Corte v2.0.0 (2026-12-14)

Rust oficial, Cargo na raiz, PS1 em `legacy/ps1/`. O corte foi a
**v2.0.0**; a v2.0.1 foi a Camada 0 (correções pós-corte). Releases no
GitHub (sem pasta `releases/` no repo): `v2.0.0`/`v2.0.1` (exe+Linux) e
`v1.1.0-ps1` (legado). Depois: 2.2.0, 2.3.0, 2.4.0, 2.5.0 e 2.6.0 e 2.7.0 publicadas;
desenvolvimento.
