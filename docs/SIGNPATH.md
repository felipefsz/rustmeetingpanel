# SignPath — preparação (nada enviado)

Estado: **preparação apenas**. Nenhuma conta foi criada, nenhuma
candidatura foi enviada e o programa **não é assinado** hoje. Este
documento reúne o checklist conferido contra as condições públicas da
SignPath Foundation (signpath.org/terms.html, conferido em 2026-12-16),
um rascunho de candidatura em inglês e a política pública pronta para
publicar no momento certo. Contexto de custo/alternativas:
`docs/DISTRIBUTION.md`.

## Limitações (ler antes de candidatar)

- O certificado é emitido para a **SignPath Foundation**: é esse nome
  que o Windows mostra como editor (publisher), não "Meeting Panel".
- Assinatura **não garante** o fim do aviso do SmartScreen: a reputação
  continua sendo construída com downloads/execuções; o aviso pode
  persistir no início, só tende a sumir mais rápido e a não recomeçar
  do zero a cada release.
- A aceitação é **discricionária**: projeto executável baixado pelo
  público precisa de "reputação verificável"; não há direito à
  assinatura nem arbitragem, e a Foundation pode pausar/revogar.
- **Toda release** precisa de aprovação manual de um aprovador nomeado;
  o binário precisa sair de build automatizado verificável a partir do
  repositório público (GitHub Actions), com nome/versão do produto nos
  metadados do arquivo.
- MFA obrigatório para todos os membros da equipe, no SignPath e no
  GitHub, e papéis nomeados (autores, revisores, aprovadores).

## Checklist conferido

- [x] Licença OSI sem dual-licensing comercial: MIT (`LICENSE`).
- [x] Sem componente proprietário no pacote: código próprio + crates
  Rust com licenças permissivas auditadas (`deny.toml`, cargo-deny no
  CI) e JS vendorizado MIT catalogado em `THIRD-PARTY-NOTICES.md`
  (Plyr, qrcode-generator, Motion). Playwright é só teste (Apache-2.0,
  fora do runtime). Bibliotecas do sistema são permitidas.
- [x] Já lançado na forma a assinar: `meetingpanel.exe` publicado nas
  releases do GitHub (v2.5.0 pública); instalador NSIS por usuário em
  `packaging/meetingpanel.nsi`. Artefatos a assinar: o exe e o
  instalador.
- [x] Mantido ativamente e documentado: README, guia (`docs/guide.html`,
  embutido em `/guide`) e página de download (`docs/download.html`)
  descrevem a função e explicam o aviso do SmartScreen.
- [x] Metadados nome/versão: VERSIONINFO + ícone embutidos no exe
  (`build.rs` + `winresource`, `ProductName = "Meeting Panel"`, versão
  sincronizada com o Cargo; guarda em `tests/versioninfo-static.cjs`) e
  chaves `VI*` equivalentes no instalador NSIS.
- [x] Sem malware/ferramenta de hacking: painel local para OBS; escuta
  em loopback por padrão, rede local opt-in com pareamento, sem conta,
  sem nuvem, sem telemetria (`SECURITY.md`).
- [x] Mudanças no sistema só com aviso/opt-in: rede local, mDNS,
  obs-websocket e iniciar com o sistema são opt-in desligados por
  padrão; instalador não liga nada e o desinstalador remove o que foi
  ligado (inclusive a entrada de inicialização).
- [x] Conteúdo de terceiros não vai embutido: o conteúdo das reuniões é
  buscado em tempo de execução nas fontes oficiais (jw.org/wol/hub) a
  pedido do operador e fica no cache local dele; projeto independente,
  sem vínculo oficial (aviso no rodapé do guia).
  - Auditoria do seed (2026-12-16): `seed/week-2026-36.json` contém só
    estrutura da semana — ano/semana/tipo, faixa de datas, leitura,
    metadados da publicação (título/período/símbolo/URL oficial) e 8
    partes com seção, título curto (máx. 32 caracteres), duração e
    linha curta de designação/referência (máx. 180 caracteres, ex.:
    referência de lição/artigo). **Nenhum corpo de texto de artigo ou
    apostila** está no arquivo.
- [ ] Política de assinatura pública na home e na página de
  download/release (rascunho pronto abaixo; publicar só na
  candidatura/aprovação — a frase obrigatória só é verdade depois).
- [ ] Papéis nomeados publicados (rascunho abaixo; confirmar nomes).
- [ ] MFA no GitHub e no SignPath para toda a equipe — só o dono faz.
- [ ] Reputação verificável demonstrável (downloads/estrelas/uso) — o
  ponto mais fraco hoje; só o dono tem esses números e decide a hora.
- [ ] Integração de assinatura no CI (ação/token do SignPath) — futura,
  exige editar o workflow, o que só o dono cola manualmente.

## O que só o dono faz

1. Ligar MFA no GitHub (e depois no SignPath) e confirmar os papéis.
2. Juntar os números de reputação (downloads por release, estrelas) e
   decidir se já vale candidatar ou esperar mais uso.
3. Criar a conta, enviar a candidatura (rascunho abaixo) e responder
   à verificação de controle do repositório.
4. Publicar a política abaixo na home (README) e na página de
   download/release no momento da candidatura/aprovação.
5. Colar a integração de assinatura no workflow e aprovar manualmente
   cada release assinada.

## Rascunho de candidatura (EN)

> Subject: Free code signing for Meeting Panel (open source, MIT)
>
> Hello SignPath Foundation team,
>
> I would like to apply for free code signing for **Meeting Panel**, an
> actively maintained open-source desktop app (MIT license):
> https://github.com/felipefsz/rustmeetingpanel
>
> Meeting Panel is a local panel that helps operators run congregation
> meetings in OBS Studio: it shows the weekly program cover, parts,
> timer, media and speaker lower-thirds through a local web UI and an
> OBS browser-source overlay. It runs on the operator's own computer
> (loopback by default; LAN remote control is opt-in with QR pairing),
> has no account, no cloud and no telemetry. Meeting content is
> fetched at runtime from the official public sources at the
> operator's request and cached locally; it is not bundled with the
> program. The project is independent and not affiliated with the
> content publisher.
>
> The project is already released in the form to be signed: the
> Windows executable `meetingpanel.exe` is published on GitHub
> Releases (current public release: v2.5.0), together with a per-user
> NSIS installer (`packaging/meetingpanel.nsi`). Both artifacts carry
> product name/version metadata (VERSIONINFO embedded at build time,
> version synced with the package version). Builds are automated and
> verifiable from the public repository via GitHub Actions; the
> codebase is Rust (`#![forbid(unsafe_code)]`) with dependency
> licenses audited in CI (cargo-deny) and third-party components
> catalogued in THIRD-PARTY-NOTICES.md.
>
> Team and roles: [owner to confirm names/handles]
> - Authors (committers): @felipefsz
> - Reviewers: @felipefsz (every external change is reviewed before
>   merge)
> - Approvers: @felipefsz (approves each signing request)
> MFA is enabled on GitHub for all team members [owner to confirm]
> and will be enabled on SignPath as well.
>
> Reputation: [owner to fill in — downloads per release, GitHub
> stars, how long the project has been released/used].
>
> A code signing policy with the required wording and our privacy
> statement is ready to publish on the project home page and download
> page [link once published].
>
> Thank you for considering the project.

## Política pública pronta para publicar (EN)

Publicar na home (README) e na página de download/release **só na
candidatura/aprovação**: a frase obrigatória abaixo afirma uma
assinatura que ainda não existe, então ela é **futura/pós-aprovação**
até lá.

> ## Code signing policy
>
> Free code signing provided by SignPath.io, certificate by SignPath Foundation.
>
> - Committers and reviewers: [@felipefsz](https://github.com/felipefsz)
> - Approvers: [@felipefsz](https://github.com/felipefsz)
>
> Privacy: This program will not transfer any information to other
> networked systems unless specifically requested by the user or the
> person installing or operating it. In practice: Meeting Panel has
> no account, no cloud and no telemetry, and everything it stores
> stays on the operator's computer. The network transfers it makes
> are the ones the operator asks for by using it: downloading the
> meeting program, media and catalog data from the official public
> sources (jw.org / wol.jw.org / hub.jw.org), checking GitHub
> Releases for updates when the operator presses the update button,
> and — only if the operator turns them on — local-network remote
> control by paired phones and the local obs-websocket connection to
> OBS. Content downloaded from official sources remains subject to
> those sources' terms.
