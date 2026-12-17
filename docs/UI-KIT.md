# UI Kit — biblioteca de interface do Meeting Panel

Guia para humanos e agentes de IA usarem a biblioteca sem ler o painel inteiro.
Implementação: `src/web/ui-kit.css` + `src/web/ui-kit.js` (sem framework, sem build).
Movimento de cenas/diálogos: `src/web/motion.js`. Mapa de origem (Astryx):
`docs/ASTRYX-ADOPTION.md`. Decisões visuais: `DESIGN.md`.

## Regras de ouro

1. **Melhoria progressiva.** O controle nativo é a fonte da verdade (`value`, opções,
   `disabled`, eventos `input`/`change`). O kit só muda apresentação e operação.
   Nunca duplique estado em variável paralela.
2. **Paleta do projeto.** Cores vêm das variáveis do painel (`--surface`, `--ink`,
   `--line`, `--month-line`, `--month-primary`…). Não introduza hex novo em componente.
3. **Tokens de interação vivem em `body`, nunca em `:root`.** Propriedade customizada
   resolve `var()` onde é declarada; declarar `--ui-hover` em `:root` congela `--ink`
   do tema claro e o hover some no tema escuro (foi o bug real corrigido nesta rodada).
   O mesmo vale para qualquer token derivado de variável que muda por tema.
4. **Um destaque só.** Mouse e teclado movem o mesmo item atual (`data-highlighted` +
   foco). Nunca dois itens acesos; Enter sempre abre o item que parece selecionado.
5. **Nada anima o fluxo ao vivo.** Reprodução, autoplay, seek, volume, polling,
   sincronização de vídeo e comandos do OBS nunca esperam transição. Vídeo entra já.
6. **Overlay não tem controles.** `overlay.html` usa tokens/molas, mas nenhum botão,
   menu ou navegação pode entrar na saída do OBS.

## Como carregar

```html
<link rel="stylesheet" href="/panel.css">   <!-- ou overlay.css -->
<link rel="stylesheet" href="/ui-kit.css">  <!-- sempre por último -->
<script src="/motion.js"></script>
<script src="/ui-kit.js"></script>          <!-- inicializa sozinho e observa o DOM -->
```

Linhas criadas depois do carregamento são melhoradas automaticamente
(`MutationObserver`). Para melhorar um fragmento manualmente: `UIKit.init(elemento)`.
Para não melhorar um controle: `data-ui-native`.

## Tokens

| Token | Valor | Uso |
|---|---|---|
| `--ui-space-0-5 … --ui-space-4` | 3/6/9/12/18/24px | espaçamento (unidade de 6px) |
| `--ui-radius-editorial` | 2px | cartões estruturais, cenas, linha do tempo, ribbon |
| `--ui-radius-inner` | 4px | botões, campos, itens de menu, abas, trilho |
| `--ui-radius-element` | 8px | superfícies flutuantes (menu, popover, toast, tooltip), cartões clicáveis |
| `--ui-radius-container` | 12px | diálogos e bottom sheet (só topo no celular) |
| `--ui-radius-full` | 999px | pílulas de estado, badge, switch, progresso |
| `--ui-hover` | véu de `--ink` 11% | hover (resolve no tema ativo) |
| `--ui-hover-strong` | véu de `--month-line` 22% | hover de item selecionado, cabeçalho |
| `--ui-pressed` | véu de `--ink` 18% | active/pressionado |
| `--ui-focus-ring` | `--month-line` 70% | anel de foco (2px; offset −2px dentro de menus, +1/+2px fora) |
| `--ui-shadow-popover` | sombra dupla curta | só o que flutua de verdade |
| `--ui-duration-press/fast` | 90/140ms | pressão e microfeedback |

Forma (mescla quadrado/redondo): **estrutura editorial quadrada (2px), controles com
raio moderado (4px), flutuação arredondada (8px), diálogo 12px, estado em pílula.**
Raio interno ≈ externo − respiro; nunca canto reto dentro de contêiner arredondado.

## Hierarquia de estados (todos os componentes)

`repouso < hover (véu, imediato ~60ms) < destacado/foco (véu + barra/anel) <
selecionado/marcado (tinta + ✓ ou preenchimento) < ativo/no ar (preenchido)`.

- Hover só atrás de `@media (hover: hover) and (pointer: fine)`; em toque, sem hover
  grudado (`@media (hover: none)` limpa o véu, mantém o selecionado).
- Item selecionado **reage** ao hover com `--ui-hover-strong` — nunca parece morto,
  e o hover nunca supera visualmente o ativo (no escuro, preenchido claro usa texto
  escuro `#241a10`).
- `disabled`: opacidade reduzida, sem hover/pressão, `cursor: not-allowed`.
  Item de menu indisponível: `aria-disabled="true"` (fora do teclado e do clique).
- Foco sempre visível no teclado (`:focus-visible`), inclusive switch/checkbox/radio.

## Catálogo

### Seletor / Typeahead / MultiSelector — qualquer `<select>`

Não escreva markup: o kit substitui todo `<select>` (exceto `data-ui-native` e
ocultos). Listas com mais de 8 opções ganham busca sem acento; `multiple` mantém o
menu aberto e resume a seleção; rótulos longos quebram em 2 linhas; o menu tem no
mínimo a largura do gatilho (até 480px). Teclado: setas/Home/End/digitação, Esc
devolve o foco ao gatilho, Tab fecha. Leia/escreva sempre no `<select>` nativo.

```html
<label>Exibição
  <select id="timerMode"><option value="timer">Temporizador</option>…</select>
</label>
```

### Switch — `<select>` verdadeiro/falso

Select com opções exatamente `false,true` vira interruptor; a lógica não muda.

### Menu / MoreMenu (⋯) / Popover

```html
<div data-ui-menu>
  <button type="button" class="ui-more-menu-trigger" data-ui-trigger aria-label="Mais ações">⋯</button>
  <div data-ui-panel hidden>
    <button type="button" class="ui-menu-item" role="menuitem">Editar</button>
    <div class="ui-menu-separator" role="separator"></div>
    <button type="button" class="ui-menu-item" role="menuitem" data-tone="danger">Apagar</button>
  </div>
</div>
```

- `data-ui-menu`: menu de ação (abre por clique/tecla, nunca por hover).
  Itens: `menuitem`, `menuitemcheckbox`, `menuitemradio`; atalho opcional em
  `.ui-menu-item-shortcut`; grupo em `.ui-menu-label`; manter aberto:
  `data-ui-keep-open` no item.
- Sem `data-ui-menu` (só `data-ui-popover`): popover informativo/formulário
  (conexão, histórico, semana). Painel posicionado por CSS: `data-ui-position="css"`;
  padrão `auto` = top layer (Popover API), com flip e clamp na viewport, crescendo
  a partir do gatilho (`transform-origin` no ponto de contato, inclusive invertido).
- Eventos: `ui-popover-open` / `ui-popover-close` no elemento raiz.
- Ação primária fica visível no cartão; o MoreMenu guarda só ações secundárias.

### Collapsible / grupo (accordion)

```html
<div data-ui-collapsible-group>
  <button type="button" data-ui-collapsible aria-controls="detalhes1" aria-expanded="false">
    Detalhes <span class="ui-collapsible-chevron" aria-hidden="true">▾</span>
  </button>
  <div id="detalhes1" hidden>…</div>
</div>
```

Sem o grupo, cada um abre/fecha sozinho. Entrada 180ms, saída 140ms; `aria-expanded`
muda na hora, `hidden` entra ao fim da saída. API: `UIKit.enhanceCollapsible(botão)`.

### Toolbar

```html
<div data-ui-toolbar aria-label="Ações da lista">
  <button type="button">Editar</button><button type="button">Duplicar</button>
</div>
```

Um ponto de Tab; setas/Home/End movem entre botões. Não use em utilidades globais
do cabeçalho (cada uma merece seu Tab) nem dentro de segmentado.

### Segmented / ToggleGroup

```html
<div data-ui-segmented role="group" aria-label="Tipo de reunião">
  <button type="button" class="is-active" aria-pressed="true">Auto</button>
  <button type="button" aria-pressed="false">Meio de semana</button>
</div>
```

Setas/Home/End **movem o foco**; Enter/Espaço confirma (trocar de reunião recarrega
o programa — nada confirma só ao navegar). O código da tela mantém `is-active`/
`aria-pressed`; o kit sincroniza tabindex e o indicador.

### Linha de configuração (padrão único)

Toda linha de Configurações usa o mesmo desenho, qualquer que seja o controle
(switch, seletor, número, data, segmentado, valor somente leitura ou botão):
caixa hairline (`--ui-hairline`, raio element), título + descrição à esquerda,
controle na coluna direita da **mesma** caixa, altura mínima consistente e uma
única coluna de linhas (`.settings-dialog-grid`). Em largura estreita o
controle desce para baixo do título em largura total, sem sair da caixa.
A linha inteira é o alvo: clicar no título alterna o switch ou abre o seletor.
Dependentes ficam indentados sob o pai (`.settings-dependents` /
`.settings-dependent`), esmaecidos quando desabilitados, com expand/collapse
animado onde já existe `PanelMotion`. Tópicos por frequência — Congregação,
Geral, Operação, Tela inicial (uma linha por seção: mostrar + largura +
altura), Saída OBS, Mídia e fontes, Atalhos, Backup e restaurar — com grupos
internos titulados, pai antes dos dependentes e ordem da navegação igual à do
DOM. Navegação com indicador deslizante, slide na direção do índice e stagger
curto das linhas; segmentado de largura igual tem thumb deslizante
(`--ui-segment-count/index`). `reduced` = fade curto; `off` = nada.

### Tabs

`data-ui-tabs` num contêiner com `[role=tablist]`, `[role=tab]`, `[role=tabpanel]`:
setas/Home/End, um ponto de Tab, `aria-selected`. Em Configurações, a altura do
modal é fixa para a troca de aba não deslocar o rodapé.

### Campos

`input`/`textarea` ganham anel de foco do kit; busca ganha botão limpar; número ganha
passos que respeitam `min/max/step` e disparam `input`/`change`; validação nativa
aparece sob o campo só depois de tocar nele (`aria-invalid` + `.ui-field-status`).
Checkbox/radio usam a cor do tema; arquivo tem botão estilizado; volume é slider.

### Calendário

```html
<div id="weekCalendar" data-ui-calendar="weekDate"></div>
<input id="weekDate" type="date" class="ui-switch-source" tabindex="-1" aria-hidden="true">
```

Grade do mês com números de semana ISO e semana inteira realçada; escreve
`yyyy-mm-dd` no input fonte. Teclado: setas/Home/End/PageUp/PageDown.

Semanas atípicas: `UIKit.setCalendarMarks(host, [{kind, date, endDate?,
label, kindLabel}])` com `kind` em `memorial|convention|assembly|visit|
circuit` tinta a semana inteira na cor do tipo (paleta do projeto, mesmo
peso da semana selecionada), põe ponto nos dias exatos, legenda sob a
grade e, ao tocar na semana, nota nomeando o que é (painel e mobile
alimentam com hub + datas manuais + semana da visita).

### Tooltip / Kbd

Todo `button[title]`/`a[title]` ganha tooltip do kit (o `title` nativo é suprimido).
Some em mouseleave, Esc, clique, rolagem, abertura de popover/diálogo e troca de
foco; inverte perto do topo. Atalho: `<kbd class="ui-kbd">Ctrl K</kbd>`.
API: `UIKit.enhanceTooltip(el)`, `UIKit.hideTooltip()`.

### Toast / Banner / Badge / StatusDot / Progresso / Esqueleto / Vazio

Toast é do painel (`notify` em `panel.js`): ícone por tom, fechar, contagem
regressiva com pausa no hover, entrada com a mola `settle`, `role=alert` em erro.
Ação opcional (retry/desfazer): `notify(msg, "error", { duration: 12000, action: { label, onClick } })` — botão `.toast-action`, clicar fecha e executa. Erro de abertura também vira banner persistente com retry (`#startupRetry`).
Anatomia/tons em `ui-kit.css` (`.toast-region .toast`, `toast-error/success/warning`).
Banner: `.form-feedback[data-tone]`. Badge: `.history-count`. Ponto de status:
`.connection-dot`, `.live-indicator-dot`, `.preflight-status-dot`. Progresso:
`role=progressbar` + valor anunciado. Esqueleto: `.ui-skeleton`. Vazio:
`.ui-empty-state`. Linhas rótulo/valor: `.sync-status p`, `.preview-detail-row`.

### Cartões

Estruturais quadrados (`.control-block`, `.operation-panel`, `.meeting-summary`,
`.speaker-slot`); clicáveis/selecionáveis com raio de elemento e hover
(`.media-overview-item`, `.qr-part-option`, `.song-picker-row`), selecionado com anel
(`:has(input:checked)`), foco com `:focus-within`.

### Diálogos / AlertDialog / BottomSheet

`<dialog class="modal">` nativo; abertura pelo `showDialog` do painel (origem no
gatilho, foco devolvido, Esc/clique fora fecham, rolagem da página preservada —
foco inicial sempre com `preventScroll: true`). Confirmações: `data-ui-role="alert"`
(mola de alerta, saída só fade). No celular, diálogo vira bottom sheet; confirmação
continua centrada. Altura de modal com abas é fixa (ver Configurações).

### Busca global (CommandPalette)

`#openSearch`/`#openSearchRail` + `commandPaletteDialog`: `combobox` + `listbox`,
`aria-activedescendant`, mouse e teclado no mesmo item ativo, categoria como selo.
É busca local; nunca envie o texto para a rede.

### Área rolável

`data-ui-scrollable`: barra fina do tema, sombra de transbordo, `overscroll-behavior:
contain`. Scrollbars de modal/configurações seguem o mesmo desenho.

### Reordenável

Seções do painel arrastam com elevação e espaço tracejado; teclado com
setas/Home/End, Esc cancela. **Ordem de partes/mídias nunca é reordenável** — é a
sequência editorial oficial.

### Navegação: cabeçalho agrupado + trilho (sem top nav de links)

Não existe uma segunda barra superior de links: o **cabeçalho fixo** é a barra global
no padrão `TopNav`/`TopNavMenu` do Astryx adaptado: altura única 56px (52px
reduzida), marca + nome do produto à esquerda (1rem/650, cor principal, nunca
some nem vira headline; quem trunca é perfil/conexão), grupos com divisor
(perfil | conexão+VIVO | busca/configurações/Mais), controles ghost da mesma
altura (40px; 44px em toque), secundário (histórico com badge no gatilho, tema,
guia) no menu rico **Mais** (`data-ui-menu`, item com rótulo+descrição, abre por
clique/tecla, nunca hover; itens-proxy clicam nos botões originais, IDs/listeners
intactos). A faixa de reunião abaixo é contextual (tipo, atualizar, cântico,
semana) e o **trilho lateral** é a navegação de seções. Em largura reduzida
(≤599px, dock/zoom) perfil, busca e configurações entram no **Mais** e ficam
marca+nome, conexão só ponto com o estado no `aria-label`, VIVO e Mais em uma
linha — nada ao vivo (VIVO/ENSAIO/ribbon) entra no menu. Tamanho da fonte
(Pequena/Padrão/Grande) é escala tipográfica na raiz (`--mp-font-scale`
0,9/1/1,125 × densidade 0,9375 ≤760px no painel; por aparelho no remote/app via
`mp-device-font-scale`), nunca `zoom`; alvo de toque nunca abaixo de 44px. Regressão: `npm run test:panel-narrow`
(320/390/600/768/1024 × claro/escuro). Detalhe em `DESIGN.md` (Navigation).

### Overlay (OBS)

Mesmos tokens/molas; cenas editoriais (capa/parte/timer/QR) entram com a mola
`settle` e **saem em crossfade** de 300ms (150ms reduzido); troca de parte é um dip,
não reentrada; lower thirds entram/saem com token próprio; imagem/vídeo imediatos.
Margens proporcionais à viewport (área segura em 720p/1080p/4K) e ajuste de fonte
para QR/timer/orador. Erro transitório de polling mantém o último quadro (só falha
sustentada limpa a saída). Sem nenhum controle interativo.

## Movimento

- Molas Astryx via `UIKit.spring(nome)` → `{duration, easing}` (`linear()`):
  `menuOpen`, `menuClose`, `alert`, `settle`. Menu: cresce do gatilho
  (`scale .94` + 4px, ≤320ms), itens com stagger curto (12 itens, 16ms), saída
  ≤150ms encolhendo para o gatilho. Diálogo: do gatilho; alerta: de 1,2×; toast:
  sobe com `settle`; aba: fade+deslize curto; collapsible: 180/140ms.
- Hover de item é imediato; nada de duração perceptível perseguindo o cursor.
- Só `opacity`/`transform` (pressão usa `scale`, que compõe com o `transform`).
- `prefers-reduced-motion` e `data-motion="reduced"`: sem deslocamento/escala, fade
  curto. `data-motion="off"`: imediato. **No overlay quem manda é o nível do
  operador** (`data-motion`), porque o OBS herda o "efeitos de animação" do Windows.
- `UIKit.motionAllowed()` e `window.PanelMotion` (`openDialog`, `closeDialog`,
  `expandCard`, `collapseCard`, `sceneEnter`, `sceneExit`, `partChange`,
  `lowerThirdEnter/Exit`, `speakerEnter/Update`, `revealList`, `layoutShift`)
  são os únicos adaptadores; não crie animação solta fora deles/CSS do kit.

## Acessibilidade

- Alvos de 44px em ponteiro grosseiro; menu com teclado completo e foco visível;
  Esc fecha só a camada de cima e devolve o foco; Tab fecha menu e segue o fluxo.
- Rótulos em `src/web/i18n/`; identificadores/IDs em inglês; texto de interface nunca
  hardcoded em JS sem passar por `uiText`.
- Estado nunca é só cor: selecionado tem ✓/preenchimento, ativo tem texto/aria,
  erro tem mensagem. Contraste nos dois temas é requisito, não polimento.

## O que NÃO fazer

- Não declarar token derivado de tema em `:root` (ver regra 3).
- Não animar reprodução/polling/seek/volume nem atrasar vídeo/imagem no ar.
- Não colocar controle, navegação ou diagnóstico no overlay.
- Não reordenar partes/mídias; não esconder ação operacional atrás de hover.
- Não abrir menu de ação por hover (hover-intent é só para navegação/submenu).
- Não usar `innerHTML` com dado externo; prefira `textContent`.
- Não instalar dependência/framework de runtime; npm é só teste/validação.
- Não copiar ícones/fontes/imagens proprietárias JW; referência editorial apenas.

## Testes da biblioteca

```powershell
npm run test:kit-browser   # Playwright autocontido: serve src/web e mocka /api/**
npm run test:uikit-static  # famílias Astryx presentes, overlay sem controles
npm run test:uikit         # suíte do kit contra o painel real (servidor ligado)
npm run check:motion       # política de movimento
```

`test:kit-browser` cobre hover nos dois temas, destaque único, teclado de menu,
seletor longo com busca, collapsible/toolbar, tooltip, busca global, altura de
Configurações, mobile 390px e overlay (crossfade, dip, QR/timer, graça de polling).

## Páginas além do painel (estado real)

- `app.html` (janela do exe/status, só localhost) e `remote.html`
  (`/remote`, PWA): shell compartilhado em `mobile-kit.css/js` (tema por
  aparelho Sistema/Claro/Escuro em `localStorage`, Tab Bar com indicador
  deslizante → rail/SideNav em tablet, top menu, dock contextual no remote,
  movimento `--motion-*` igual ao do painel) + `ui-kit.css`, sem
  `ui-kit.js`. App: Início/Parear/Servidor/Mais via `/api/app/status`;
  remote: controle view/operate com selos de conexão/no-ar/ensaio.
- `pair.html` (`/pair`): idem, formulário mínimo de pareamento.
- `sw.js`: cache só do shell (remote/pair/ui-kit.css/mobile-kit/manifest/ícones);
  `/api/*` e `/cache/*` sempre rede. Em LAN HTTP não é secure context e
  o registro simplesmente não acontece.
- Painel/overlay ao vivo por SSE (`/api/events`, watchdog de 35 s sobre o
  `ping` de 15 s) com fallback para polling de `/api/state`; rascunho
  sujo em diálogo pede confirmação antes de descartar (backdrop/Esc/X).

## Perfis e datas do perfil (v2.5.0)
- Seletor de perfil tipo Netflix: `.profile-trigger` no cabeçalho
  (avatar com inicial/cor + nome) abre `#profilesDialog` com
  `.profile-card` (avatar 72px, nome, circuito/grupo, selo "Em uso",
  entrada escalonada, reduced-motion respeitado). Com 2+ perfis, abre
  uma vez por sessão. Gerenciar = renomear/cor/excluir no mesmo diálogo.
- Datas do perfil (visita do viajante, congresso, assembleia) reusam o
  calendário do kit (`data-ui-calendar`) em popover, igual ao seletor
  de semana da reunião — nada de `input[type=week]` nativo. O gatilho
  mostra o intervalo/efeito, não só a data.
- Busca tem UM X: o SVG do kit (`.ui-search-clear`, alvo 34px); o
  cancel nativo do `input[type=search]` é escondido no `ui-kit.css`.
- Escuro: `color-scheme` segue `data-panel-theme`; superfícies
  preenchidas usam `--teal-strong/--wine-strong/--gold-strong`
  (paleta aprovada) nos dois temas, enquanto `--teal` de texto clareia
  no escuro. Botão `.button` puro tem fundo — texto branco nunca fica
  sobre fundo claro. Cobertura: `tests/profiles-static.cjs`.
