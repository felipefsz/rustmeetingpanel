# Third-Party Notices

Este catálogo separa o código original dos componentes e conteúdos de
terceiros. A licença MIT em `LICENSE` cobre somente código, testes,
configurações e documentação originais deste projeto.

## Slint

Usado só na janela nativa opcional (feature `native`, flag `--native`),
sob a licença royalty-free do Slint 2.0, que pede atribuição: a tela
Sobre da janela mostra o widget `AboutSlint` e este aviso fica no
repositório. As outras vias (GPLv3/comercial) não são usadas.
Upstream: https://github.com/slint-ui/slint

Transitivas do Slint com licença própria a citar: `arrayref`
(BSD-2-Clause, via tiny-skia/resvg) e `ksni` (Unlicense, bandeja
Linux). As demais transitivas são MIT/Apache-2.0 e afins, conferidas
no CI pelo `cargo deny`.

## Plyr

Path: `src/web/vendor/plyr/`. Player de vídeo selecionável no painel e no
overlay, distribuído sob MIT. A licença acompanha
`src/web/vendor/plyr/LICENSE.txt`.
Upstream: https://github.com/sampotts/plyr

## keepawake (crate Rust)

Mantém o PC acordado durante a reunião (Windows/Linux), só a
biblioteca, sem a CLI. MIT.
Upstream: https://github.com/segevfiner/keepawake-rs

## qrcode (crate Rust)

Usado só na janela nativa opcional (feature `native`) para desenhar o
QR de pareamento, sem as features de imagem/svg. MIT OR Apache-2.0.
Upstream: https://github.com/kennytm/qrcode-rust

## qrcode-generator

Path: `src/web/vendor/qrcode/`. Gerador local de QR, distribuído sob MIT. A
licença acompanha `src/web/vendor/qrcode/LICENSE.txt`.
Upstream: https://github.com/kazuhikoarase/qrcode-generator

## Motion

Path: `src/web/vendor/motion/`. O bundle local usa somente o núcleo mini do
Motion `13.2.0` para transições visuais do painel e do overlay. A licença MIT
acompanha `src/web/vendor/motion/LICENSE.txt`.
Upstream: https://motion.dev/ e https://github.com/motiondivision/motion

O projeto não usa Motion+ nem recursos premium. O bundle é gerado em
desenvolvimento com `esbuild`; essa ferramenta não é distribuída no runtime.

## GSAP

GSAP não é dependência nem runtime desta versão. Nenhum arquivo GSAP é
carregado pelo painel ou pelo overlay. Projetos externos que ainda distribuam
GSAP devem seguir a licença correspondente à versão usada.

## Playwright

Playwright é dependência de desenvolvimento em `package.json`, usada somente
pelos testes, sob Apache-2.0. Não é parte do runtime. A licença e os termos
devem ser revalidados antes de empacotar uma distribuição diferente.
Upstream: https://github.com/microsoft/playwright

## Ferramentas locais

`.agents/` (e `.codex/`) contém tooling local opcional de desenvolvimento:
é ignorado pelo Git, não versionado, não é runtime nem parte da licença do
painel. As skills do projeto versionadas ficam em `skills-muse/`
(`lean-panel-work`, `panel-design-critique`).

## Impeccable

Impeccable é tooling opcional para auditoria e refinamento visual durante o
desenvolvimento. É instalado fora do runtime, não entra no `package.json`, nos
releases nem no bundle do painel. O repositório upstream é distribuído sob
Apache-2.0; consulte a licença e os termos da versão instalada antes de
redistribuir o tooling.
Upstream: https://github.com/pbakaus/impeccable

## Conteúdo JW

Textos, publicações, marcas, imagens, vídeos, capas, fontes e ícones obtidos
de JW.org, WOL ou JW CDN pertencem aos respectivos titulares. Mídia importada
pelo usuário é responsabilidade do operador. Este projeto não é afiliado,
endossado ou distribuído pela Watch Tower Bible and Tract Society. A MIT não
concede direitos sobre conteúdo JW ou marcas de terceiros.

## Astryx Design System

Path: `src/web/ui-kit.js` e `src/web/ui-kit.css`. Primitivas de popover e menu
adaptadas para JavaScript puro a partir do comportamento e dos valores de
movimento (molas, escalas e raios) do Astryx, da Meta Platforms, distribuído
sob MIT. O código React não é copiado: o kit usa as cores e o tema deste
projeto. O aviso de licença do Astryx segue abaixo, como exigido.
Upstream: https://github.com/meta/astryx e https://astryx.atmeta.com/

```text
MIT License

Copyright (c) 2026 Meta Platforms, Inc.

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Crates Rust do backend (Cargo na raiz)

O `meetingpanel.exe` embute as crates abaixo (versões exatas no
`Cargo.lock` versionado; licenças conferidas nos metadados de cada
crate). Dependências transitivas seguem as licenças dos respectivos
upstreams, auditadas no CI (`cargo audit` e `cargo deny`).

Diretas, todos os alvos:

| Crate | Uso | Licença |
|---|---|---|
| `axum`, `tower-http` | servidor HTTP/SSE e arquivos | MIT |
| `flate2` | gzip dos assets estáticos | MIT OR Apache-2.0 |
| `tokio` | runtime assíncrono | MIT |
| `serde_json` | estado/JSON | MIT OR Apache-2.0 |
| `jiff` | datas e semana ISO | Unlicense OR MIT |
| `regex` | parsers WOL | MIT OR Apache-2.0 |
| `zip` (só deflate) | JWPUB e `.jwlplaylist` | MIT |
| `futures-util` | stream do SSE | MIT OR Apache-2.0 |
| `getrandom` | tokens de pareamento (CSPRNG do SO) | MIT OR Apache-2.0 |
| `sha2` | digest do self-update, hashes, auth OBS | MIT OR Apache-2.0 |
| `rust-embed` | frontend embutido no exe | MIT |
| `rusqlite` (bundled) | `userData.db` da playlist (SQLite embutido) | MIT |
| `image` (só jpeg/png) | tema/paleta da capa | MIT OR Apache-2.0 |
| `reqwest` (rustls) | downloads JW/GitHub | MIT OR Apache-2.0 |

Só no build Windows (`target.'cfg(windows)'.dependencies`; não entram no
build Linux). `winresource` é `build-dependencies` (só em tempo de build,
não é linkado no exe):

| Crate | Uso | Licença |
|---|---|---|
| `wry` | janela do app via WebView2 do sistema | Apache-2.0 OR MIT |
| `tao` | laço de eventos Win32 | Apache-2.0 |
| `tray-icon` | ícone da bandeja | MIT OR Apache-2.0 |
| `muda` (via `tray-icon`) | menu da bandeja | Apache-2.0 OR MIT |
| `winresource` (build-dependencies, só Windows) | VERSIONINFO + ícone no exe | MIT |

Upstreams: https://github.com/tokio-rs/axum, https://github.com/tokio-rs/tokio,
https://github.com/BurntSushi/jiff, https://github.com/image-rs/image,
https://github.com/tauri-apps/wry, https://github.com/tauri-apps/tao,
https://github.com/tauri-apps/tray-icon, https://github.com/tauri-apps/muda.
O WebView2 é componente do sistema Windows (Microsoft), não redistribuído
pelo projeto.

## Android (apps/android-native)

Bibliotecas oficiais Google/AndroidX: Jetpack Compose/Material3, CameraX,
Biometric, DataStore, Splashscreen, coroutines e kotlinx-serialization
(todas Apache-2.0), ML Kit Barcode Scanning via Play Services (modelo
fora do APK, pedido na abertura com plano B colar link), ZXing core
(Apache-2.0, gera o gráfico do QR), OkHttp (Apache-2.0), Jetpack Media3
ExoPlayer/UI (Apache-2.0), fontes Noto Sans/Serif subset (SIL OFL 1.1).
ML Kit: termos do Google ML Kit; demais AndroidX: Apache-2.0.
