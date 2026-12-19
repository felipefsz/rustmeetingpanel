# Dependências — auditoria e vereditos

Data: 2026-12-14 (revisado em 2026-12-16; pública 2.7.0
desenvolvimento). Escopo: `Cargo.toml` (15 deps diretas + 3 Windows +
`winresource` como build-dependency só Windows). `Cargo.lock` tem
**392 pacotes** (eram 431 antes do enxugamento; inclui
build/proc-macro e alvos Windows);
a árvore normal única é bem menor, mas ainda grande para um app local —
o peso vem de features default, não do número de deps diretas.

Critério do Andrey: poucas dependências, muito estreladas/consolidadas,
seguras (supply chain), usuário comum sem rede além do necessário.
Estrela não é auditoria: vale como sinal de manutenção/uso, junto com
RustSec, licenças e superfície de código.

## Veredito por dependência

| Dep | Uso real | Veredito |
|---|---|---|
| `tokio` 1 | runtime, fs, time, sync, net | **Manter** — features já enxutas: `rt-multi-thread, macros, net, fs, time, sync, io-util` (sem `full`). ~34k★, base do ecossistema. |
| `axum` 0.8 | servidor, rotas, SSE nativo | **Manter** — feature `multipart` já removida (upload é corpo cru + `X-Filename`). ~28k★, mesmo time do tokio; SSE já vem nele, sem crate extra. |
| `flate2` 1 | gzip dos assets estáticos (`static_assets.rs`) | **Manter**: já estava no lockfile via `zip`/`png`; virou dep direta sem pacote novo. Brotli não entrou (fora do lockfile). `tower` direto saiu junto: o fallback de assets não usa mais `ServiceExt` (segue transitivo via axum). |
| `tower-http` 0.7 (fs; 0.6 duplicado via reqwest, warn no deny) | `ServeDir` em `/cache` | **Manter por ora** (range/206 corretos são chatos de refazer); candidato a substituir por handler próprio pequeno se quiser cortar árvore. |
| `serde_json` | estado JSON inteiro | **Manter**: padrão do ecossistema. `serde` direto já saiu junto com o `state.rs` morto. |
| `jiff` 1 | datas/semana ISO (`clock.rs`) | **Feito**: substituiu o `chrono` (unmaintained, RUSTSEC-2026-0543) preservando os formatos de string, com teste de formato; migrado 0.2 → 1.x na v2.3.0. |
| `regex` 1 | parsers WOL (46 `Regex::new`) | **Manter**: crate oficial do time Rust, sem backtracking catastrófico (segurança em HTML externo). Std não tem regex. |
| `zip` 9 | JWPUB + `.jwlplaylist` | **Manter** — já `default-features=false, features=["deflate"]` (fora aes/bzip2/zstd/lzma da árvore). |
| `futures-util` | 1 uso (`stream::unfold` no SSE) | **Remover**: reescrever o stream do SSE com `tokio::sync::watch` + stream manual, ou aceitar — já é transitivo do axum/reqwest, custo real baixo. Remoção é limpeza, não ganho de tamanho. |
| `getrandom` 0.4 | token de pareamento | **Manter**: CSPRNG do SO, crate do ecossistema RustCrypto; std não expõe aleatoriedade segura. |
| `sha2` | digest do self-update, cache | **Manter**: RustCrypto, já transitivo (zip/rust-embed). Não implementar SHA-256 na mão. |
| `rust-embed` 8 | frontend embutido no exe | **Manter ou trocar por `include_dir`/`include_str!`**: rust-embed traz proc-macro + utils; `include_dir` é mais simples. Ganho pequeno; só trocar se a árvore incomodar. |
| `rusqlite` 0.44 (bundled, SQLite 3.55) | `userData.db` da playlist | **Manter**: é o binding consolidado; bundled evita depender de DLL do Windows. Custo: SQLite em C compilado no exe (parte do tamanho). Alternativa pura (`sqlite` crate) é menos consolidada — não vale o risco. |
| `image` 0.25 (jpeg/png) | tema da capa | **Manter enxuto** (já `default-features=false`): decodificar JPEG/PNG na mão é risco de segurança; crate é o padrão. |
| `reqwest` 0.12 (rustls, stream) | downloads JW/GitHub | **Manter**: ~12k★, async combina com tokio/axum, rustls puro (sem OpenSSL); feature `json` já removida (parse manual). `ureq` é mais leve mas bloqueante — com muitos call sites async e streaming, a troca piora o código. |
| `slint` 1.19 (opcional, feature `native`) | janela desktop nativa sem WebView (`--native`) | **Adotar atrás de flag** (2026-12-19): features mínimas (std, backend-winit, renderer-software, accessibility, system-tray), fora do build padrão — exe padrão não linka Slint. Licença tripla; via royalty-free 2.0 com atribuição (`AboutSlint` + THIRD-PARTY-NOTICES), exceção revisada no `deny.toml`. Custo: `Cargo.lock` cresce com a árvore opcional mesmo sem compilar. |
| `qrcode` 0.14 (opcional, feature `native`) | QR de pareamento na janela nativa | **Adotar atrás de flag** (2026-12-19): encoder pequeno e popular, MIT OR Apache-2.0 (já permitidas no `deny.toml`, sem exceção), `default-features=false` (sem image/svg; a matriz vira pixels no Slint). Alternativa era portar o gerador JS do vendor — mais código nosso para manter. |
| `keepawake` 0.6 (`default-features=false`, sem a CLI) | wake lock enquanto reunião/OBS ativos (`keepawake.rs`, opt-out `keepAwakeEnabled`) | **Adotar** (2026-12-19): wrapper seguro do SO (Windows `SetThreadExecutionState`, Linux inibidor logind via zbus — já na árvore; `windows` 0.62 já estava), MIT, sem `unsafe` nosso. Alternativa era FFI próprio (proibido) ou `systemd-inhibit`/`powercfg` na mão (frágil). |
| `tray-icon` 0.28/`tao` 0.38/`wry` 0.58 (Windows) | bandeja + janela do app | **Manter** (bump na v2.6.0): são as peças do Tauri (~114k★ o projeto; wry ~5k★, tao ~2,2k★, tray-icon ~0,4k★). Pouca estrela no tray-icon, mas é a implementação oficial do ecossistema Tauri — melhor que crate solta desconhecida. Se um dia for Tauri completo, essas três viram uma dep só. |

## Remoções feitas (2026-12-14)

Feature `multipart` do axum, `state.rs` morto + `serde` direto,
features do `zip` (só `deflate`), features do `tokio` (sem `full`),
feature `json` do reqwest e `chrono` → `jiff`: árvore 431 → 405
pacotes na época (hoje 392, após o bump tray-icon 0.28/tao 0.38/wry 0.58 na v2.6.0, que tirou glib/proc-macro-error antigos do lock). `tower` direto
saiu — segue **só transitivo** via axum. Resta como limpeza opcional
o `futures-util` direto (já transitivo; remoção é cosmética).

## Trocas planejadas
- QR de pareamento: hoje o QR é JS vendorizado no frontend (overlay).
  Para o QR gráfico na janela do app, preferir gerar no frontend com o
  mesmo JS já vendorizado a adicionar crate nova. Se precisar no Rust,
  `qrcode` (kennytm, ~560★, render SVG) é a consolidada; evitar crates
  novas/pouco usadas. QR não é segredo: o token é que precisa de CSPRNG
  + hash guardado (já feito com getrandom/sha2).
- Self-update: manter implementação própria (digest SHA-256 + health-check
  + rollback já feitos). Crate `self_update` adicionaria superfície e
  comportamento genérico; o nosso fluxo é mais restrito e auditável.

## Supply chain — estado e lacunas

- ✅ `Cargo.lock` versionado; CI roda `cargo audit` (RustSec) e clippy
  `-D warnings`; `deny(unsafe_code)` no crate (allow só no código
  gerado pela macro Slint, feature `native`). Atenção: o audit varre o
  lock inteiro, incl. a árvore opcional do Slint (392→728 pacotes)
  mesmo no build padrão, que não linka Slint.
- ✅ TLS só rustls (sem OpenSSL); downloads com allowlist de host.
- ✅ `deny.toml` criado: licenças permissivas, só crates.io
  (nada de git), duplicatas/unmaintained/yanked como warning.
  ⚠️ O job `cargo deny` **não existe no CI** (conferido 2026-12-19:
  `rust.yml` só tem build/test/clippy/audit, sem a feature `native` e
  sem disparar em `deny.toml`/`tests/**`). Workflow só o Andrey cola:
  falta job deny + `cargo check/clippy --features native` em
  Windows+Linux antes de o modo nativo virar padrão.
- ⚠️ `cargo audit` no CI sem `--deny warnings`: advisory
  "unmaintained" não quebra o build — decidir conscientemente.
- ⚠️ Duplicatas na árvore (ex.: `base64` 0.22/0.23, `getrandom` 0.2 via
  ring + 0.4 direto): normais, mas `cargo deny check bans` com
  `multiple-versions = "warn"` mantém visibilidade.
- Regras permanentes: nenhuma dep nova sem (a) uso real que std/código
  pequeno não resolve com segurança, (b) manutenção ativa, (c) licença
  permissiva registrada em `THIRD-PARTY-NOTICES.md`, (d) features mínimas
  (`default-features=false` quando aplicável). Nada de hook/proxy/telemetria
  (regra das referências externas).

`winresource` 0.1 (build-dependency só Windows, MIT, manutenção ativa):
embute VERSIONINFO + ícone no exe — pré-requisito do SignPath gratuito.
Não entra no binário entregue nem no build Linux; gerar `.rc` na mão foi
descartado (rc.exe fora do PATH do runner, frágil).

## Soluções estreladas já adotadas (não reinventar)

Servidor/SSE: axum+tokio. Janela/tray: wry/tao/tray-icon (Tauri).
HTTP client: reqwest+rustls. SQLite: rusqlite bundled. Zip: zip-rs.
JSON: serde_json. Regex: regex. Cripto: RustCrypto (sha2/getrandom).
O desenho atual já é o "modelo consolidado"; o trabalho é enxugar
features e fechar a política (deny), não trocar de stack.

## Fontes

- Estrelas/downloads: https://rust.dev/tools · https://countdeck.app/github/tauri-apps · https://www.libhunt.com/l/rust/topic/http
- Chrono unmaintained: https://github.com/chronotope/chrono (RUSTSEC-2026-0543)
- Features do zip: https://docs.rs/zip/9.5.1/zip/
- SSE no axum: https://docs.rs/axum/0.8.2/axum/response/sse/index.html
- QR Rust: https://github.com/kennytm/qrcode-rust
- audit × deny: https://microsoft.github.io/RustTraining/engineering-book/ch06-dependency-management-and-supply-chain-s.html
- reqwest × ureq: https://hn.jakechampion.name/reader/https://rustify.rs/articles/rust-reqwest-vs-ureq-vs-hyper-2026
