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

## Canal dev (pre-release) do self-update — ligado na v2.6.0

Hoje o canal estável lê só `releases/latest`, que o GitHub já filtra
para a release estável mais recente (pre-release nunca entra). O canal
dev, opt-in e desligado por padrão, funciona assim:

1. Preferência `settings.updateChannel: "stable"|"dev"`, padrão
   `"stable"`, só o PC muda (Configurações → Atualização do programa);
   o cliente nunca escolhe tag/canal no pedido — quem decide é o
   servidor, pela preferência salva.
2. Ligado, o check lê a lista de releases, ignora rascunhos e tags fora
   de `vX.Y.Z(-dev.N)?` (a legada `v1.1.0-ps1` fica fora), exige o
   `meetingpanel.exe` anexado e escolhe a maior por SemVer completo,
   nunca por data; desligado, comportamento estável intacto.
3. Comparação entende sufixo (`2.6.0-dev.3` < `2.6.0` e > `2.5.0`,
   dev.4 > dev.3) e o health-check exige a versão da tag — o binário
   de teste precisa nascer com `Cargo.toml` em `X.Y.Z-dev.N`.
4. Digest SHA-256, health-check, rollback e limpeza do `.old.exe`
   valem igual nos dois canais. Antes do primeiro apply dev (estável
   → dev) o programa grava `storage/runtime/pre-dev-backup.json` e
   recusa atualizar se não conseguir. Risco do canal dev é qualidade,
   não segurança: a tela avisa ao ligar. Voltar ao estável é sempre
   possível: desligar a opção faz o check oferecer a estável mais
   recente mesmo sendo número menor que o dev instalado.

Publicar uma versão de teste: criar Release marcada como pre-release
com tag `vX.Y.Z-dev.N` (Cargo.toml na mesma versão) e o
`meetingpanel.exe` do CI anexado. Automatizar isso por tag exige um
job novo no workflow — texto pronto para colar em
`.github/workflows/rust.yml` (a integração não edita workflow):

```yaml
  release:
    name: release from tag
    if: startsWith(github.ref, 'refs/tags/v')
    needs: [build-test]
    runs-on: ubuntu-latest
    permissions:
      contents: write
    steps:
      - uses: actions/download-artifact@v5
        with:
          path: artifacts
      - uses: softprops/action-gh-release@v2
        with:
          prerelease: ${{ contains(github.ref_name, '-dev.') }}
          files: |
            artifacts/meetingpanel-windows-latest/meetingpanel.exe
            artifacts/meetingpanel-ubuntu-latest/meetingpanel
```

E o gatilho no topo do workflow: `push: tags: ["v*"]` ao lado de
`branches: [main]`. Sem esse job, publicar a pre-release na mão
funciona igual — o canal não depende dele.

## Checklist de release (grátis, manual)

1. CI verde na `main`; baixar os artifacts Windows + Linux.
2. `scripts/checksums.sh` nos assets; gerar .deb/AppImage/instalador
   se forem anexados.
3. Criar a release `vX.Y.Z` com texto PT, linha `---`, texto EN;
   anexar exe, binário Linux e `SHA256SUMS`.
4. Conferir a página de download apontando para a release nova
   (os botões usam `releases/latest/download/...`, sem edição).
