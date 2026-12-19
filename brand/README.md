# Meeting Panel — logo

Vetor geométrico desenhado por código, grade 64×64, cores planas da paleta
do `DESIGN.md`: teal `#2a6b77` (Tesouros), gold `#ab7800` (Ministério),
wine `#942924` (Vida Cristã), ink `#292929`, paper `#f6f5f2`.
Sem gradiente, brilho ou enfeite.

**Direção escolhida (Andrey, 2026-12-19): B · Painel com faixas** —
a tela do overlay com as três faixas das seções empilhadas, como lower
thirds, e a base do monitor embaixo. Aplicada em tudo: janela nativa
Slint, painel, `/app`, remote, pair, 404, guia, favicon/PWA
(`src/icons.rs`), ícone do exe/instalador (`build.rs`,
`scripts/make-icon.py`, `packaging/meetingpanel.svg`), bandejas, README
e Android (adaptive/monochrome/tile/Compose + `apps/android/app-icon.svg`).
No overlay a logo não aparece na cena (regra do projeto); só o favicon
da aba.

## Direções (histórico)

### A · Monograma M — `a-monograma-m.svg`
Três peças formam o M de Meeting nas cores das seções. Foi a recomendada
e chegou a ser aplicada, mas Andrey preferiu a B.

### B · Painel — `b-painel-faixas.svg` ★ escolhida
Descritiva e amigável: é a própria tela da reunião.

### C · Anel do tempo — `c-anel-tempo.svg`
O temporizador em três arcos com o ponto do "no ar" no centro.

## Versões da direção B

| Arquivo | Uso |
| --- | --- |
| `logo-cor.svg` | principal clara: tela/base ink, fundo transparente |
| `logo-cor-escuro.svg` | principal escura: tela/base paper, fundo transparente |
| `logo-mono.svg` | monocromático ink, faixas vazadas em paper |
| `logo-mono-invertido.svg` | monocromático paper, faixas vazadas em ink |
| `logo-fundo-claro.svg` | cor (tela ink) sobre paper `#f6f5f2` |
| `logo-fundo-escuro.svg` | cor (tela paper) sobre ink `#292929` |
| `app-icon.svg` | quadrado arredondado `#171512` (raio 14/64), logo a 88% |
| `favicon.svg` | idem, logo a 94% para ler a 16 px |

Nas telas do app a tela/base seguem o tema (ink no claro, paper no
escuro) e as faixas mantêm as cores das seções nos dois temas.

## Regras rápidas

- Área de respiro: metade da altura de uma faixa (3u) em volta do símbolo.
- Tamanho mínimo: 16 px (favicon, na versão `favicon.svg`); abaixo disso,
  usar `logo-mono.svg`.
- Não recolorir fora da paleta, não girar, não aplicar sombra/gradiente.
- Wordmark ao lado: "Meeting" em negrito + "Panel" regular, mesma família
  do painel (Segoe UI / Helvetica Neue / Arial).

- Favicon/PWA: a URL do ícone é versionada (`/icons/icon-192.png?v=logo-b`,
  token `ICON_CACHE_VERSION` em `src/icons.rs`) porque o navegador guarda o
  ícone da aba por URL além do `max-age`; trocar a logo sem trocar o token
  mantém o ícone antigo na aba. Ao mudar a logo desenhada, bumpar o token
  (HTML, manifest e `sw.js` juntos; `tests/favicon-cache.cjs` confere).
