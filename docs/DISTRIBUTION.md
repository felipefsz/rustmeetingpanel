# Distribuição — caminho gratuito (Camada 5)

Decisão do Andrey (2026-12-15): **tudo sem custo**. Nada de certificado
pago nem serviço pago. Este documento é o caminho só com alternativas
gratuitas — e o que não dá para resolver grátis, dito sem rodeio.

## O que já existe, grátis

- **GitHub Releases** (Windows `meetingpanel.exe` + Linux `meetingpanel`):
  hospedagem e download grátis; o self-update do painel confere o
  SHA-256 publicado pela API antes de trocar o exe e volta sozinho se a
  versão nova não abrir.
- **Página de download** PT/EN (`docs/download.html`): botões diretos
  para o asset mais recente, requisitos, aviso não-oficial e explicação
  do aviso do Windows. Publicável via GitHub Pages (grátis) servindo
  `/docs`.
- **Pacote Linux .deb**: `scripts/package-deb.sh` (dpkg-deb, grátis).
- **AppImage**: `scripts/package-appimage.sh` com o appimagetool
  gratuito (github.com/AppImage/appimagetool). O script não baixa nada
  sozinho e o app não ganha dependência. Como o mount do AppImage é
  somente leitura (e o .deb instala em `/usr/bin`), os dados caem para
  `~/.local/share/meetingpanel` quando a pasta do executável não é
  gravável; cópia portátil continua guardando ao lado do exe. Avisos:
  AppImage pede libfuse2 (Ubuntu 22.04+: `libfuse2t64`, ou rode com
  `--appimage-extract-and-run`) e o binário herda a glibc do build —
  gerar no ambiente mais antigo suportado.
- **Instalador Windows NSIS**: `packaging/meetingpanel.nsi` (NSIS é
  open source). Instala por usuário em `%LOCALAPPDATA%\MeetingPanel`,
  sem pedir administrador, para o self-update continuar podendo trocar
  o exe ao lado dele mesmo. Gerar: `makensis -DVERSION=X.Y.Z
  -DEXE=caminho\meetingpanel.exe packaging\meetingpanel.nsi`.
- **Checksums**: `scripts/checksums.sh meetingpanel.exe meetingpanel`
  gera o `SHA256SUMS` para anexar na release.
- **Atestação de proveniência do GitHub** (grátis em repo público):
  **ainda não existe no workflow** — é futuro/manual.
  `actions/attest-build-provenance` provaria que o binário saiu
  daquele commit/CI, mas a integração não edita
  `.github/workflows/rust.yml`; o trecho teria de ser colado
  manualmente por quem tem acesso, junto de um job de release.

## Assinatura de código: o que dá e o que não dá grátis

- **Não dá grátis:** sumir com o aviso do SmartScreen de imediato.
  Certificado OV/EV e Azure Trusted Signing são pagos. Certificado
  autoassinado não vale nada para o SmartScreen — não usar.
- **Dá grátis, com paciência:** reputação. O SmartScreen aprende com
  downloads/execuções do mesmo arquivo; cada versão nova recomeça quase
  do zero sem assinatura, então o aviso tende a voltar a cada release.
  Mitigação honesta: a página de download explica o aviso antes
  (“Mais informações → Executar assim mesmo”, só vindo da página/GitHub
  oficial) e o código é aberto para qualquer um conferir.
- **SignPath** assina grátis projetos open source aprovados (o projeto
  se enquadra: MIT, já lançado, mantido), mas exige candidatura, MFA,
  papéis nomeados, aprovação manual por release e página de política
  de assinatura — caminho possível, sem garantia e sem custo; não é
  pré-requisito para publicar. Pré-requisito técnico nosso: embutir
  VERSIONINFO + ícone no exe (feito na v2.5.0: `build.rs` +
  `winresource`, versão sincronizada com o Cargo, ícone gerado das
  barras do projeto; instalador NSIS idem via `scripts/make-icon.py`),
  pois é essa identidade que
  o SmartScreen e o SignPath usam. Assinar exe e instalador. Azure
  Trusted Signing não serve hoje (indivíduo só EUA/Canadá) e EV não
  pula mais o SmartScreen desde 2024 — não comprar nenhum dos dois.
  Preparação (checklist, rascunho de candidatura e política pronta,
  nada enviado): `docs/SIGNPATH.md`.
- Antivírus: falso positivo se combate com o mesmo pacote — código
  aberto, checksum publicado, atestação de proveniência (quando
existir, ver acima) e, se um antivírus bloquear, enviar o arquivo para análise no portal gratuito
  do fabricante.

## Três canais de atualização (self-update)

Configurações → Geral → Atualização do programa, preferência
`settings.updateChannel: "stable"|"dev"|"alpha"` (padrão `"stable"`;
valor desconhecido volta para estável; só o PC muda; o cliente nunca
escolhe tag/canal no pedido — quem decide é o servidor). O check mostra
fonte, versão, data, tamanho (e run/commit no Alpha) antes de instalar,
e cada canal tem sua mensagem de "nada aqui ainda". Saída manual sempre
existe: baixar o exe das Releases e substituir o arquivo.

1. **Estável (recomendado)** — lê só `releases/latest`, que o GitHub já
   filtra para a release estável mais recente (pre-release nunca entra).
2. **Teste (dev)** — lê a lista de releases, ignora rascunhos e tags
   fora de `vX.Y.Z(-dev.N)?` (a legada `v1.1.0-ps1` fica fora), exige o
   `meetingpanel.exe` anexado e escolhe a maior por SemVer completo
   (`2.6.0-dev.3` < `2.6.0` e > `2.5.0`), nunca por data. Sem nenhuma
   pre-release publicada, a tela diz isso, nomeia a estável mais
   recente e aponta os builds do código para o Alpha (se a estável for
   mais nova que a instalação, ela é oferecida mesmo assim). O binário
   de teste precisa nascer com `Cargo.toml` em `X.Y.Z-dev.N` (o
   health-check exige a versão da tag). Publicar: Release marcada como
   pre-release, tag `vX.Y.Z-dev.N`, exe do CI anexado.
3. **Alpha (Actions/main)** — o artefato `meetingpanel-windows-latest`
   da execução verde mais nova do workflow `rust.yml` na `main`
   (evento `push`, conclusão `success`, artefato não expirado; se o
   mais novo expirou, tenta os anteriores). É o código mais novo, sem
   revisão de versão: a tela avisa mais forte. Metadados vêm da API
   pública do GitHub (`api.github.com`, repositório público, **sem
   token** — nenhum token é embutido no exe, nunca). O download do ZIP
   vai pelo proxy público **nightly.link** (baixar artefato direto da
   API exige autenticação), mas a confiança não vem dele: o SHA-256 do
   ZIP é conferido contra o `digest` que a API do GitHub publica para
   o artefato — sem digest, ou com digest diferente, a instalação é
   recusada (fail-closed), e os hosts de redirecionamento têm allowlist
   (github.com, nightly.link, `*.githubusercontent.com`, blob do Azure
   para onde o GitHub redireciona). Do ZIP sai **só**
   `meetingpanel.exe` (o nome da entrada nunca vira caminho: zip-slip
   impossível), com teto de tamanho e conferência `MZ`. A oferta é
   "run mais nova que a instalada": o binário carrega a identidade do
   build (`GITHUB_SHA`/`GITHUB_RUN_ID` via `option_env!`, exposta em
   `/api/health` como `buildSha`/`buildRunId`) e, antes da troca do
   exe, o programa grava `storage/runtime/installed-build.json`
   (`installedSource`/`runId`/`sha`/`version`) — falha nessa gravação
   recusa a atualização antes de qualquer mudança. Na leitura, o
   marcador só vale se versão (e sha/run, quando os dois lados sabem)
   conferem com o binário em execução: marcador divergente (troca
   manual do exe, rollback) é ignorado. Artefatos expiram (~90 dias):
   sem run verde com artefato vivo, o canal mostra o vazio dele.

Regras comuns aos três: digest SHA-256 obrigatório, health-check do
binário novo numa porta descartável (no Alpha, versão do `Cargo.toml`
daquele commit quando legível + sha do build quando o binário o
reporta), rollback `.old.exe` e limpeza depois que a versão nova abre.
Antes do **primeiro** apply não-estável (Teste ou Alpha) vindo de uma
instalação estável, o programa grava
`storage/runtime/pre-dev-backup.json` e recusa atualizar se não
conseguir; applies seguintes nunca sobrescrevem um backup válido
(conteúdo corrompido é rotacionado para `pre-dev-backup.invalid.json`
e substituído por snapshot novo). Ao concluir a volta ao estável, o
backup é arquivado (`pre-dev-backup.returned.json`) para a próxima
viagem a Teste/Alpha fotografar o estado da época. Voltar
ao estável é sempre possível: quem está em Teste/Alpha e escolhe
Estável recebe a estável mais recente mesmo sendo número igual ou
menor. Risco dos canais de teste é qualidade, não segurança.

Download da atualização (desktop e Android): falha transitória — em
especial o salto do nightly.link morrendo antes de qualquer resposta
HTTP — repete até 3 tentativas com backoff (1 s, 3 s), com espera
maior pelo 1º byte/redirect (90 s) e erro final classificado pela
causa (DNS/conexão/timeout/TLS/HTTP/corpo cortado), nunca genérico
sem motivo. HTTP 404/403, redirect fora da allowlist, certificado
inválido e arquivo grande demais não repetem. No Android, até o 1º
chunk a tela mostra "conectando" indeterminado, não 0% parado.

**Passo opcional do Andrey (rate limit do Alpha):** o nightly.link
funciona sem conta, mas com limite de uso compartilhado. Para folga,
instalar o GitHub App do nightly.link no repositório (grátis,
somente leitura): abrir nightly.link, seguir o link de instalação do
app, escolher só `felipefsz/rustmeetingpanel` e confirmar as permissões
de leitura. Nada no programa muda — é só o proxy ganhando cota própria.
Sem o app, o Alpha continua funcionando; se o limite apertar, o check
mostra o erro e a saída manual (Releases) continua lá.

**Alternativa futura (release rolante, sem nightly.link):** um job no
workflow que, a cada push verde na `main`, atualiza uma pre-release
fixa `alpha` com o exe — aí o canal Alpha leria
`releases/tags/alpha` direto do GitHub (digest do asset, sem proxy).
Exige editar `.github/workflows/rust.yml`, que a integração não faz:
texto pronto para o Andrey colar (job novo + `permissions:
contents: write` no job; o gatilho `push: branches: [main]` já existe):

```yaml
  alpha-release:
    name: rolling alpha release
    if: github.event_name == 'push' && github.ref == 'refs/heads/main'
    needs: [build-test]
    runs-on: ubuntu-latest
    permissions:
      contents: write
    steps:
      - uses: actions/download-artifact@v5
        with:
          name: meetingpanel-windows-latest
          path: artifacts
      - uses: softprops/action-gh-release@v2
        with:
          tag_name: alpha
          name: Alpha (main)
          prerelease: true
          files: artifacts/meetingpanel.exe
```

Enquanto esse job não existir, o Alpha usa o nightly.link como acima.
Automatizar a release por tag `v*` (estável/teste) é o mesmo desenho:
job em `push: tags: ["v*"]` com `prerelease: ${{ contains(github.ref_name, '-dev.') }}`.

## Checklist de release (grátis, manual)

1. CI verde na `main`; baixar os artifacts Windows + Linux + Android.
2. `scripts/checksums.sh` nos assets; gerar .deb/AppImage/instalador
   se forem anexados.
3. Criar a release `vX.Y.Z` com texto PT, linha `---`, texto EN;
   anexar exe, binário Linux, `meetingpanel-android.apk` (asset que o
   self-update do app espera; versionCode monotônico; sem secrets é
   debug-signed de teste, declarar no texto) e `SHA256SUMS`.
4. Conferir a página de download apontando para a release nova
   (os botões usam `releases/latest/download/...`, sem edição).
