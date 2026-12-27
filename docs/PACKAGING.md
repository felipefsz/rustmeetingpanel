# Empacotamento e distribuição

> Estado (2026-12-26): **Rust é o oficial na `main`** (PowerShell é
> legado em `legacy/ps1/`). Releases publicadas até a **2.7.0** (Windows + Linux juntos); código em **2.8.0 em desenvolvimento** (APK Android debug-signed via Alpha de teste enquanto não há keystore definitiva);
> Caminho gratuito completo em
> `docs/DISTRIBUTION.md` (Camada 5).

## Forma de distribuição
- **Binário único por sistema**: `meetingpanel.exe` (Windows) e
  `meetingpanel` (**Linux oficial**, não só teste), compilados em
  release pelo CI (`.github/workflows/rust.yml`) e publicados juntos
  na GitHub Release `vX.Y.Z` (texto PT, linha `---`, texto EN).
- **Formatos**: exe/binário portátil; instalador Windows **NSIS**
  por usuário, sem administrador (`packaging/meetingpanel.nsi`, em
  `%LOCALAPPDATA%\MeetingPanel`); **AppImage**
  (`scripts/package-appimage.sh`) e pacote **.deb**
  (`scripts/package-deb.sh`) no Linux; **`SHA256SUMS`** gerado por
  `scripts/checksums.sh`, anexado à release quando incluído. Página de download
  PT/EN em `docs/download.html`.
- **Frontend embutido** no binário (`rust-embed` sobre `src/web/`): o usuário
  não precisa da pasta de código; em checkout de desenvolvimento, a
  cópia em disco de `src/web/` tem precedência p/ iterar sem recompilar.
- **Dados**: `storage/` (estado, runtime) e `cache/` (semanas, mídia,
  catálogo) ficam ao lado do executável quando a pasta é gravável
  (portátil). Se não for — AppImage (mount somente leitura), .deb em
  `/usr/bin` — caem para `~/.local/share/meetingpanel`
  (`$XDG_DATA_HOME/meetingpanel` se definido). Atualizar o binário
  nunca apaga dados do operador.

## Regras
- `Cargo.lock` versionado; build com `--locked` no CI e no corte.
- Clippy `-D warnings`, `cargo audit` e `cargo deny` verdes antes de
  qualquer release.
- Rust é o servidor oficial desde a v2.0.0; o PowerShell em
  `legacy/ps1/` é legado (release `v1.1.0-ps1`), sem desenvolvimento.
- Sem dependência de rede para operar: rede só nas fontes oficiais
  (WOL/hub/pub-media), com cache local e fallback offline.

## Janela e abertura (Windows)
- O exe usa `windows_subsystem = "windows"`: **sem janela de terminal**.
  No Windows abre a **janela do app** (wry, `/app`); painel e
  overlay abrem no navegador do operador. Fora do Windows (ou com
  `MEETINGPANEL_NO_TRAY=1`) o painel abre no navegador padrão;
  `MEETINGPANEL_NO_BROWSER=1` desliga isso (testes/CI/pós-update) e
  `MEETINGPANEL_NO_WINDOW=1` mantém a tray sem abrir a janela.
- Logs e panics vão para `storage/meetingpanel.log` na pasta de dados
  (ao lado do exe ou em `~/.local/share/meetingpanel`, ver acima).

## Atualização pelo GitHub (botão nas Configurações)
- Configurações → Geral → **Atualização do programa**: três canais —
  **Estável (recomendado)** (`releases/latest`), **Teste (dev)**
  (pre-releases `vX.Y.Z-dev.N`) e **Alpha (Actions/main)** (artefato
  `meetingpanel-windows-latest` da run verde mais nova da `main`, via
  nightly.link com SHA-256 conferido contra o digest da API do
  GitHub). "Verificar atualização" consulta `GET /api/update/check` e
  mostra fonte/versão/data/tamanho (run/commit no Alpha) antes de
  instalar; "Atualizar agora" (`POST /api/update/apply`) baixa o
  `meetingpanel.exe` (no Alpha, extrai só ele do ZIP do artefato),
  valida host (allowlist GitHub/nightly.link), tamanho, assinatura
  `MZ` e o SHA-256 (`digest`) publicado pela API do GitHub — sem
  digest ou com digest diferente, recusa. Desenho completo em
  `docs/DISTRIBUTION.md`. Antes da troca, o
  binário novo roda numa porta temporária e precisa responder
  `/api/health` com a versão esperada; depois renomeia o exe atual para
  `meetingpanel.old.exe`, instala o novo e reinicia (se o novo fechar ao
  abrir, volta o `.old.exe` sozinho; o `.old.exe` é apagado depois que
  a nova versão prova que abre, ou no próximo boot). Apply/shutdown
  exigem header customizado ou Origin/Referer loopback (CSRF). Nada
  atualiza sem o operador clicar. O self-update troca o exe do
  Windows; no Linux a atualização é baixar o binário/AppImage/.deb
  novo da release (dados ficam).
- **Publicação** (manual; a integração não tem permissão para mexer em
  `.github/workflows/`): cada versão vira uma **GitHub Release** com
  tag `vX.Y.Z` (maior que a do `Cargo.toml` instalado, sem pular
  número), assets `meetingpanel.exe` + `meetingpanel` (artifacts do
  CI); `SHA256SUMS`, .deb, AppImage e instalador NSIS quando anexados.
  Publicadas até a 2.7.0.
  Automatizar depois: job no workflow, em push de tag `v*`, que cria a
  release e anexa os assets — requer edição do workflow por quem tem
  acesso.

## Tamanho do binário
- Perfil release: `opt-level = "s"`, `lto = true`, `codegen-units = 1`,
  `strip = true`. O painel é limitado por rede/disco, não por CPU.
- Medição (Linux, mesmo código): antes 14.233.800 bytes
  (`opt-level = 3`, sem strip/LTO); depois **8.742.392 bytes** (−39%).
  O peso restante é majoritariamente SQLite embutido (rusqlite bundled),
  rustls, regex e o frontend embutido via rust-embed. O PS1 "pesava
  menos" porque o interpretador e as DLLs já estavam no Windows.

## Bandeja do Windows e página do servidor (/app)
- No Windows o exe fica na **bandeja do sistema** (perto do relógio),
  sem janela de terminal: clique duplo abre o painel; botão direito abre
  o menu **Abrir painel / Abrir overlay (OBS) / Status do servidor /
  Configurações / Verificar atualização / Sair**. Se o servidor cair, o
  processo inteiro sai (nada de ícone zumbi). `MEETINGPANEL_NO_TRAY=1`
  desliga a bandeja (CI e o teste de abertura da auto-atualização).
- **`/app`** é a página do próprio exe (a forma `/app.html` segue aceita): versão, endereço, uptime,
  semana ativa, preparação, downloads, registro recente
  (`storage/meetingpanel.log`), botões para painel/overlay, verificar e
  aplicar atualização e encerrar o servidor. Dados de
  `GET /api/app/status` (somente leitura, a cada 5 s e só com a aba
  visível); ações reusam `/api/update/*` e `/api/shutdown` com a mesma
  proteção CSRF. Funciona em qualquer sistema, não só Windows.

## Atualizar na versão de desenvolvimento (Actions)
- **Canal Alpha** (Configurações → Geral → Atualização do programa →
  Alpha): o botão busca o artefato `meetingpanel-windows-latest` da
  run verde mais nova da `main` sem token embutido — metadados pela API
  pública do GitHub, ZIP pelo proxy público nightly.link, SHA-256 do
  ZIP conferido contra o digest da API (sem digest, recusa). Backup
  antes do primeiro apply não-estável; voltar é escolher Estável e
  instalar a estável oferecida. Detalhes e o passo opcional de
  instalar o GitHub App do nightly.link (leitura, grátis, só para
  rate limit) em `docs/DISTRIBUTION.md`.
- **Canal Teste (dev)**: pre-release `vX.Y.Z-dev.N` com o exe anexado;
  `/releases/latest` ignora pre-releases, então o Estável não enxerga.
- **Manual**: baixar o artifact `meetingpanel-windows-latest` do CI
  logado no GitHub (ou o exe das Releases) e substituir o exe (dados
  ao lado ficam).
- **Automatizar a release**: job no workflow (release por tag `v*` ou
  release rolante `alpha`) — requer editar `.github/workflows/` por
  quem tem acesso (a integração atual não tem essa permissão); textos
  prontos em `docs/DISTRIBUTION.md`.
