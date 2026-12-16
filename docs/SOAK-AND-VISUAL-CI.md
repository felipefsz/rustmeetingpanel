# Soak longo e baselines visuais no CI

Nota operacional (v2.6.0): como rodar o soak de 2 h pré-release e como
ligar a regressão visual (`tests/visual-kit.cjs`) no GitHub Actions.
Nada aqui roda sozinho: o workflow abaixo é texto pronto para o Andrey
colar, porque a integração do GitHub da Muse não edita workflows.

## Soak de 2 h pré-release

Pré-requisito: binário **release** da versão candidata (soak em debug
não prova o que vai ser publicado).

```bash
cargo build --release --locked
npm run test:soak:long
# equivale a: node ./tests/soak.cjs --minutes=120 --bin=target/release/meetingpanel
# Windows: --bin=target/release/meetingpanel.exe
```

O que ele faz: sobe o servidor num root temporário (LAN desligada),
aquece 30 ciclos, fixa RSS/FD e então martela `/api/state`,
`/api/notification`, `/api/action` (cover/hide alternando) e reconexão
SSE a cada 10 ciclos até fechar 120 min. Imprime uma linha por minuto
(`t=…s cycles=… rss=… kB fd=… failures=…`) para acompanhar tendência,
não só o total. Falha (exit 1) se: qualquer resposta não-ok, frame SSE
inicial sem `revision`, RSS final > 1,5× o inicial + 32 MB, ou FD
final > inicial + 16. RSS/FD são lidos de `/proc` (Linux); no Windows
essas colunas vêm 0 e só as falhas de requisição contam — rode o soak
longo no Linux ou aceite essa limitação.

Critério de leitura: linha de RSS subindo monotonicamente por dezenas
de minutos é vazamento mesmo sem cruzar o teto; oscilação que volta é
alocador. Guarde a saída completa junto do checklist da release.
Versões curtas: `npm run test:soak` (300 ciclos) ou
`node tests/soak.cjs --minutes=20 --sample-sec=60`.

## Baselines visuais: a limitação do PNG

`tests/visual-baselines/*.png` (9 casos) já estão no repositório, mas a
integração do GitHub da Muse só faz push de texto/UTF-8: **PNG novo ou
atualizado não viaja num push da Muse**. Consequências práticas:

- Mudança de UI feita pela Muse deixa baseline defasada até alguém
  regenerar e commitar o PNG por fora (git do Andrey ou artefato do CI).
  Exemplo real em 2026-12-16: `remote` (1,13% de pixels) e `guide`
  (6,05%) já divergiam da UI 2.6.0 com os PNGs commitados.
- `tests/visual-baselines/manifest.json` é o contrapeso em texto:
  SHA-256, dimensões e bytes de cada PNG. Viaja em qualquer push e o
  `test:visual` confere o manifest antes de comparar pixels — upload
  parcial/corrompido ou PNG esquecido falha com mensagem clara em vez
  de virar diff misterioso. Hash **não** substitui comparação de
  pixels (não distingue fonte 0,05% de quebra real); é integridade.
- `UPDATE_BASELINE=1 npm run test:visual` regenera PNGs **e** manifest
  juntos. Quem regenerar localmente precisa commitar os dois.

## Alternativa adotada: baseline nasce no CI

Gerar baseline na máquina local e comparar no CI é frágil: fontes do
runner Ubuntu ≠ fontes locais, e o Chrome do sistema do runner muda
com a imagem. Por isso o caminho pronto é:

1. No CI, `test:visual` força o Chromium bundled do Playwright
   (versão pinada no `package-lock.json`; `CI=true` já ativa isso em
   `tests/visual-kit.cjs`), nunca o Chrome do sistema.
2. Regeneração é um disparo manual (`workflow_dispatch` com
   `update_baselines=true`) que roda `UPDATE_BASELINE=1` e sobe PNGs +
   manifest como **artefato**. O Andrey baixa, substitui
   `tests/visual-baselines/` e commita — único passo manual, sem
   afrouxar permissão do workflow (`contents: read`).
3. Primeira vez: colar o workflow dispara o job de comparação no
   próprio push e ele falha por desenho (baselines `remote`/`guide`
   defasadas e fontes do runner diferentes) — esse primeiro X
   vermelho é esperado. Em seguida, rode o disparo de atualização
   (`update_baselines=true`) antes de confiar no job de comparação,
   para as baselines nascerem no ambiente do CI. Não dê push na
   mesma branch durante a regeneração: o `concurrency` pode
   cancelá-la.
4. Bump do Playwright = regenerar baselines pelo mesmo disparo.

Variante descartada por ora: job com `contents: write` commitando as
baselines sozinho. Funciona, mas dá escrita a um workflow que executa
código do repo; só vale se o passo manual virar atrito real.

## Workflow pronto para colar

Arquivo novo `.github/workflows/visual.yml` (separado do `rust.yml` de
propósito: o `rust.yml` só dispara em `src/**`/`Cargo.*`/ele mesmo,
então mudança só de baseline/teste nunca rodaria o job lá dentro sem
mexer nos `paths` dele).

```yaml
name: Visual regression

on:
  push:
    branches: [main]
    paths:
      - "src/**"
      - "docs/guide.html"
      - "tests/visual-kit.cjs"
      - "tests/visual-manifest.cjs"
      - "tests/visual-baselines/**"
      - "tests/browser-path.cjs"
      - "package.json"
      - "package-lock.json"
      - ".github/workflows/visual.yml"
  pull_request:
    paths:
      - "src/**"
      - "docs/guide.html"
      - "tests/visual-kit.cjs"
      - "tests/visual-manifest.cjs"
      - "tests/visual-baselines/**"
      - "tests/browser-path.cjs"
      - "package.json"
      - "package-lock.json"
      - ".github/workflows/visual.yml"
  workflow_dispatch:
    inputs:
      update_baselines:
        description: "Regenerate baselines and upload them as an artifact"
        type: boolean
        default: false

permissions:
  contents: read

concurrency:
  group: visual-${{ github.ref }}
  cancel-in-progress: true

jobs:
  visual:
    name: visual baselines
    runs-on: ubuntu-latest
    timeout-minutes: 20
    steps:
      - uses: actions/checkout@v5
      - uses: actions/setup-node@v4
        with:
          node-version: 22
          cache: npm
      - run: npm ci
      - run: npx playwright install --with-deps chromium
      - uses: dtolnay/rust-toolchain@stable
      - uses: Swatinem/rust-cache@v2
      - name: Build (debug, same binary the visual test spawns)
        run: cargo build --locked
      - name: Baseline manifest integrity
        if: ${{ !inputs.update_baselines }}
        run: npm run test:visual:manifest
      - name: Compare against baselines
        if: ${{ !inputs.update_baselines }}
        run: npm run test:visual
      - name: Regenerate baselines
        if: ${{ inputs.update_baselines }}
        run: UPDATE_BASELINE=1 npm run test:visual
      - name: Upload baselines / actuals
        if: ${{ always() }}
        uses: actions/upload-artifact@v5
        with:
          name: visual-baselines
          path: |
            tests/visual-baselines/*.png
            tests/visual-baselines/manifest.json
          if-no-files-found: ignore
          retention-days: 14
```

Notas do job: em falha de comparação, o artefato traz os
`*.actual.png` ao lado das baselines para inspeção; em
`update_baselines`, traz o conjunto novo completo (PNGs + manifest)
para baixar e commitar. O build é debug porque é o binário que
`visual-kit.cjs` sobe por padrão (`MEETINGPANEL_BIN` troca, se um dia
quiser release). Tempo esperado: build + 9 casos, poucos minutos com
cache quente.
