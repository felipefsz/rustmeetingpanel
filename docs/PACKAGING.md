# Empacotamento (Fase 6)

> Estado (2026-12-14): exe, janela, tray, self-update e CI prontos
> (95/95 testes). Falta validação no Windows/OBS, ZIP de distribuição
> e a primeira GitHub Release com o asset `meetingpanel.exe`.

## Forma de distribuição
- **Exe único** `meetingpanel.exe` (Windows primeiro; Linux para testes),
  compilado em release pelo CI (`.github/workflows/rust.yml`).
- **ZIP de distribuição**: exe + pastas de dados vazias/seed. Sem instalador
  na primeira versão; atualizar = baixar ZIP novo e substituir o exe.
- **Frontend embutido** no binário (`rust-embed` sobre `src/web/`): o usuário
  não precisa da pasta de código; em desenvolvimento, servir do disco atrás
  de flag para iterar sem recompilar.
- **Dados ao lado do exe**: `storage/` (estado, runtime) e `cache/`
  (semanas, mídia, catálogo) ficam na mesma pasta do executável, como hoje.
  Atualizar o exe nunca apaga dados do operador.

## Regras
- `Cargo.lock` versionado; build com `--locked` no CI e no corte.
- Clippy `-D warnings` e `cargo audit` verdes antes de qualquer release.
- PowerShell continua sendo o servidor oficial até o corte provar paridade
  (ver `docs/PORTING-STATUS.md`); o ZIP Rust só vira oficial depois disso.
- Sem dependência de rede para operar: rede só nas fontes oficiais
  (WOL/hub/pub-media), com cache local e fallback offline.

## Janela e abertura (Windows)
- O exe usa `windows_subsystem = "windows"`: **sem janela de terminal**.
  No Windows abre a **janela do app** (wry, `/app.html`); painel e
  overlay abrem no navegador do operador. Fora do Windows (ou com
  `MEETINGPANEL_NO_TRAY=1`) o painel abre no navegador padrão;
  `MEETINGPANEL_NO_BROWSER=1` desliga isso (testes/CI/pós-update) e
  `MEETINGPANEL_NO_WINDOW=1` mantém a tray sem abrir a janela.
- Logs e panics vão para `storage/meetingpanel.log` ao lado do exe.

## Atualização pelo GitHub (botão nas Configurações)
- Configurações → Geral → **Atualização do programa**: "Verificar
  atualização" consulta `GET /api/update/check`, que lê a release mais
  recente de `felipefsz/rustmeetingpanel`; "Atualizar agora"
  (`POST /api/update/apply`) baixa o asset `meetingpanel.exe`, valida
  host (só GitHub), tamanho, assinatura `MZ` e o SHA-256 (`digest`)
  publicado pela API do GitHub — sem digest, recusa. Antes da troca, o
  binário novo roda numa porta temporária e precisa responder
  `/api/health` com a versão esperada; depois renomeia o exe atual para
  `meetingpanel.old.exe`, instala o novo e reinicia (se o novo fechar ao
  abrir, volta o `.old.exe` sozinho). Apply/shutdown exigem header
  customizado ou Origin/Referer loopback (CSRF). Nada atualiza sem o
  operador clicar.
- **Passo manual de publicação** (a integração não tem permissão para
  mexer em `.github/workflows/`): para o botão funcionar, cada versão
  precisa de uma **GitHub Release** com tag `vX.Y.Z` (maior que a versão
  do `Cargo.toml` instalado) e o asset **`meetingpanel.exe`** anexado
  (o artifact `meetingpanel-windows-latest` do CI). Sem release, o botão
  responde "Nenhuma versão publicada no GitHub ainda."
  Automatizar depois: job no workflow, em push de tag `v*`, que cria a
  release e anexa o exe — requer edição do workflow por quem tem acesso.

## Tamanho do binário
- Perfil release: `opt-level = "s"`, `lto = true`, `codegen-units = 1`,
  `strip = true`. O painel é limitado por rede/disco, não por CPU.
- Medição (Linux, mesmo código): antes 14.233.800 bytes
  (`opt-level = 3`, sem strip/LTO); depois **8.742.392 bytes** (−39%).
  O peso restante é majoritariamente SQLite embutido (rusqlite bundled),
  rustls, regex e o frontend embutido via rust-embed. O PS1 "pesava
  menos" porque o interpretador e as DLLs já estavam no Windows.

## Bandeja do Windows e página do servidor (/app.html)
- No Windows o exe fica na **bandeja do sistema** (perto do relógio),
  sem janela de terminal: clique duplo abre o painel; botão direito abre
  o menu **Abrir painel / Abrir overlay (OBS) / Status do servidor /
  Configurações / Verificar atualização / Sair**. Se o servidor cair, o
  processo inteiro sai (nada de ícone zumbi). `MEETINGPANEL_NO_TRAY=1`
  desliga a bandeja (CI e o teste de abertura da auto-atualização).
- **`/app.html`** é a página do próprio exe: versão, endereço, uptime,
  semana ativa, preparação, downloads, registro recente
  (`storage/meetingpanel.log`), botões para painel/overlay, verificar e
  aplicar atualização e encerrar o servidor. Dados de
  `GET /api/app/status` (somente leitura, a cada 5 s e só com a aba
  visível); ações reusam `/api/update/*` e `/api/shutdown` com a mesma
  proteção CSRF. Funciona em qualquer sistema, não só Windows.

## Atualizar na versão de desenvolvimento (Actions)
- O botão de atualizar lê **Releases**, não artifacts do Actions:
  artifact de workflow exige autenticação do GitHub para baixar (token
  com acesso ao repositório), então um exe sem credencial não consegue
  buscá-lo — e embutir token no exe seria vazar credencial.
- Alternativas para dev, sem token no exe:
  1. **Pre-release**: publicar uma Release marcada como *pre-release*
     (tag ex. `v1.2.0-dev.3`) com `meetingpanel.exe` anexado. Atenção:
     `/releases/latest` ignora pre-releases; para o botão enxergar dev,
     o check precisaria de um canal configurável (ex. listar releases e
     aceitar pre-release quando `MEETINGPANEL_UPDATE_CHANNEL=dev`) —
     ainda não implementado, fica como próximo passo se valer.
  2. **Manual (hoje)**: baixar o artifact `meetingpanel-windows-latest`
     do CI logado no GitHub e substituir o exe (dados ao lado ficam).
  3. **Automatizar a release**: job no workflow em push de tag `v*`
     criando a Release com o exe — requer editar `.github/workflows/`
     por quem tem acesso (a integração atual não tem essa permissão).
