# Adoção do Astryx no painel

O [Astryx](https://astryx.atmeta.com/) (Meta, MIT) é uma biblioteca React. O painel é JavaScript puro, então a adoção
copia o **comportamento e os valores** (molas, escalas, raios, teclado, foco), não o código React, e usa sempre a paleta
do projeto. A atribuição de licença está em `THIRD-PARTY-NOTICES.md`.

Regra de ouro da adoção: **melhoria progressiva**. O controle nativo continua sendo a fonte da verdade
(`value`, opções, `disabled`, eventos `input`/`change`); o kit só muda como ele é mostrado e operado.
É assim com o interruptor (select verdadeiro/falso), com o seletor (demais selects) e com o calendário
(`#weekDate`). Linhas criadas depois do carregamento (atalhos, mídia por parte, cartões) são melhoradas
por um observador do kit, sem o código do painel precisar chamar nada.

## O que existe

| Peça | Arquivo | Origem no Astryx |
|---|---|---|
| Tokens de espaçamento (escala de 6 px), raios (inner/element/container) e camadas de hover/pressionado | `src/web/ui-kit.css` | tema neutro |
| Molas `menuOpen` (resposta 0,32 s, amortecimento 0,8), `menuClose`, `alert`, `settle`, convertidas em `linear()` | `src/web/ui-kit.js` (`UIKit.spring`) | `motion/uikit/springs` |
| Popover que cresce a partir do gatilho, posicionado com inversão e limite de tela | `UIKit.Popover` | `Popover`, `menu-grow-cases` |
| Menu com setas, Home/End, digitação, Esc, Tab, itens `menuitem`/`menuitemcheckbox`/`menuitemradio` e feedback de pressão | `UIKit.Popover` (`data-ui-menu`) | `DropdownMenu`, `menu-press-cases` |
| Menus do cabeçalho (status da conexão, histórico) e seletor de semana como popovers | `panel.html` | `Popover` |
| Toast: ícone por tom, mensagem, fechar, contagem regressiva, pausa ao passar o mouse, entrada com a mola `settle`, `role=alert` nos erros | `panel.js` (`notify`), `ui-kit.css` | `Toast` |
| Aviso de download de mídias como toast com progresso, spinner e entrada com mola (resultado continua aparecendo uma vez só) | `panel.js` (`renderMediaDownload`) | `Toast`, `ProgressBar`, `Spinner` |
| Confirmações como `alertdialog`: surgem de 1,2x com a mola do alerta e saem só com fade | `motion.js`, `panel.html` | `AlertDialog`, `alert-dialog-cases` |
| Diálogos do painel: entrada crescendo do gatilho com a mola `menuOpen`, foco devolvido a quem abriu, clique fora e Esc fecham; no celular viram **bottom sheet** (largura toda, sobem com a mola `settle`) | `motion.js`, `panel.js`, `ui-kit.css` | `Dialog`, `BottomSheet` |
| Feedback de pressão (`scale`) em todos os botões, somado ao `transform` que o elemento já tenha | `ui-kit.css` | `Button`, `IconButton`, `menu-press-cases` |
| Segmentado Meio/Fim/Auto, modos do seletor de semana e Lista/Grade da visão geral: setas/Home/End movem o foco e Enter/Espaço confirma (trocar de reunião recarrega o programa, então nada é confirmado só ao navegar) | `data-ui-segmented`, `data-ui-toggle-group` | `SegmentedControl`, `ToggleButton`, `ButtonGroup` |
| Selects "Ativado/Desativado" como interruptores, sem mudar a lógica | `UIKit.enhanceSwitch` | `Switch` |
| **Todos os demais selects** como seletor do kit: gatilho com valor e chevron, menu com item marcado, setas/Home/End/digitação, Esc devolve o foco; listas com mais de 8 opções ganham busca (sem acento); `multiple` mantém o menu aberto e resume a seleção | `UIKit.enhanceSelector` | `Selector`, `Typeahead`, `MultiSelector` |
| Calendário do seletor de semana: grade do mês, números de semana ISO, semana inteira realçada, setas/Home/End/PageUp/PageDown, alimentando o mesmo `#weekDate` | `UIKit.Calendar` | `Calendar`, `DateInput` |
| Campos de texto/busca/URL/data: foco com anel do kit, botão de limpar na busca, validação do navegador mostrada sob o campo só depois de tocar nele (`aria-invalid` + mensagem) | `UIKit.enhanceField` | `TextInput`, `Field`, `FieldStatus`, `InputGroup` |
| Campos numéricos com botões de passo (respeitam `min`/`max`/`step`, disparam `input`/`change`) | `UIKit.enhanceField` | `NumberInput` |
| Caixas de seleção e radios com a cor do tema e anel de foco; arquivo com botão estilizado; volume como slider | `ui-kit.css` | `Checkbox`, `Radio`, `Slider` |
| Dicas dos ícones substituindo o `title` nativo: aparecem no hover/foco, somem no Esc/clique/rolagem, viram para baixo perto do topo e mostram a tecla quando há atalho | `UIKit.enhanceTooltip` | `Tooltip`, `InfoTip`, `Kbd` |
| Configurações como lista de abas de verdade (`tablist`/`tab`/`tabpanel`, `aria-selected`, setas/Home/End, um ponto de Tab); trilho de seções como navegação lateral com item atual destacado | `data-ui-tabs`, `ui-kit.css` | `TabList`, `SideNav`, `TopNav` |
| Busca global: `combobox` + `listbox`, `aria-activedescendant`, setas/Home/End/PageUp/PageDown, categoria como selo, teclas `Enter`/`Esc` como `kbd`, estado vazio | `panel.js`, `panel.html` | `CommandPalette`, `PowerSearch` |
| Cartões das seções, operação, pré-voo, mídia, cânticos e QR: raio de contêiner, hover, selecionado com anel, foco visível | `ui-kit.css` | `Card`, `ClickableCard`, `SelectableCard` |
| Barras de progresso com `role=progressbar` e valor anunciado (preparação, carregamento, download, envio de arquivo) | `panel.html`, `panel.js` | `ProgressBar` |
| Esqueletos enquanto o catálogo de cânticos carrega; estados vazios com moldura tracejada (histórico, cânticos, busca, pré-voo, QR, restauração) | `panel.js`, `ui-kit.css` | `Skeleton`, `EmptyState` |
| Avisos de formulário e notas como banner por tom; selo de contagem do histórico; pontos de status (conexão, vivo, pré-voo); linhas rótulo/valor do status de sincronização | `ui-kit.css` | `Banner`, `Badge`, `StatusDot`, `MetadataList` |
| Áreas roláveis com barra fina do tema e sombra de transbordo (linha do tempo, busca, cânticos, mídia, playlist, pré-voo, histórico, abas) | `data-ui-scrollable` | `ScrollableArea`, `OverflowList` |
| Reordenar seções: arrastar com elevação e espaço tracejado, setas/Home/End pelo teclado, Esc cancela o arrasto | `panel.js`, `ui-kit.css` | `Reorderable` (list-reorder-cases) |
| Overlay do OBS com os mesmos tokens, raios e sombras nos cartões (orador, QR, parte, título) e entradas de cena/lower third com a mola `settle` — sem nenhum controle interativo na saída | `overlay.html`, `motion.js` | tema + molas |
| Página de recurso não encontrado com raios, pressão e foco do kit | `not-found.html` | `Button`, `Card` |
| Recolhível com `aria-expanded/controls`, entrada/saída curtas e grupo um-aberto-por-vez | `data-ui-collapsible`, `data-ui-collapsible-group` | `Collapsible`, `CollapsibleGroup` |
| Barra de ações com um ponto de Tab e setas/Home/End | `data-ui-toolbar` | `Toolbar` |
| Menu de ações secundárias (⋯) por cartão, ação primária continua visível | `.ui-more-menu-trigger` + `data-ui-menu` | `MoreMenu` |
| Destaque único mouse+teclado nos menus e na busca; hover imediato atrás de `@media (hover:hover)`; selecionado reage ao hover sem superar o ativo | `ui-kit.js` (`highlight`), `ui-kit.css` | `DropdownMenu`, movimento/estados |
| Overlay com crossfade entre cenas editoriais, dip na troca de parte e saída no token real | `overlay.js`, `motion.js` | tema + molas |

Uso do menu: `<div data-ui-menu><button data-ui-trigger>…</button><div data-ui-panel hidden>…itens com role="menuitem"…</div></div>`.
Para manter um controle nativo sem melhoria, use `data-ui-native` (é o caso do `#meetingMode`, que já é o segmentado).
Respeita `data-motion="off"` e a preferência do sistema (somente no painel; o overlay segue o nível escolhido pelo operador).
Reprodução, seek, volume, polling e sincronização de vídeo nunca são animados.

## O que ficou de fora de propósito

- **Ordem das partes e das mídias** não é reordenável pelo operador: a sequência é editorial (programa oficial)
  e a ordem das mídias vem do servidor. O `Reorderable` vale para as seções do painel, que são do operador.
- **Drawer lateral** não entrou: no celular o padrão é o bottom sheet, que combina com os diálogos existentes.
- Não há select `multiple` no painel hoje; a primitiva existe e é testada, e a seleção múltipla real
  (partes com QR, exclusão de mídias) usa cartões com caixa de seleção.
- **TopNav de links/MegaMenu** não entraram: cabeçalho fixo (utilidades globais) + trilho lateral
  (seções) já cobrem os papéis; barra superior de destinos duplicaria o trilho num dock estreito
  (ver `../DESIGN.md`). O que entrou do padrão `TopNav`/`TopNavMenu` (adaptado, sem React) é a
  **barra superior agrupada** no modelo TopNav/TopNavHeading: altura única
  (56px/52px), marca + nome do produto sempre visíveis em tamanho de barra
  (1rem/650, cor principal), grupos com divisor (perfil | conexão+VIVO |
  busca/configurações/Mais), controles ghost da mesma altura (40px; 44px em
  toque) e o secundário (histórico, tema, guia) num menu rico "Mais"
  (ícone+rótulo+descrição, um nível, abre por clique/tecla); em largura
  reduzida (≤599px) perfil/busca/configurações entram no Mais e ficam
  marca+nome, conexão só ponto com estado no nome acessível, VIVO e Mais.
  Tamanho da fonte configurável (Pequena/Padrão/Grande) como escala
  tipográfica na raiz — painel nas configurações do programa, remote/app por
  aparelho — com densidade mobile própria, sem `zoom`.
- **Hover-to-open** não vale para menu de ação/seletor operacional (abre por clique/tecla);
  `ContextMenu`/`HoverCard`/`Carousel` ficam fora da operação ao vivo — no máximo complemento.
- A biblioteca pronta para outra IA usar está em `docs/UI-KIT.md` (catálogo, exemplos, estados,
  movimento, o que não fazer); este arquivo é só o mapa de origem.
- O arquivo da biblioteca no Figma da comunidade não é acessível daqui; a referência são o site, o sandbox e o repositório.

## Correções de base feitas no caminho

- `motion.js` passava `easing` ao Motion, que espera `ease`: todas as animações do painel usavam o
  `ease-out` padrão em vez da curva desenhada. Agora a curva (e as molas do kit) são aplicadas.
- O aviso de download concluído reaparecia a cada atualização do painel; cada resultado aparece uma vez.
- Hover dos menus "não funcionava" no tema escuro: `--ui-hover/--ui-pressed/--ui-focus-ring`
  estavam em `:root`, onde `var(--ink)` resolve no tema claro e congela — véu escuro sobre menu
  escuro. Tokens de interação agora vivem em `body` e resolvem no tema ativo (regressão em
  `tests/kit-browser.cjs`). O mesmo defeito de foco (busca oculta de seletor curto recebendo
  foco) fazia as setas rolarem a página; só busca visível recebe foco.

## Mobile (`remote.html` e `app.html`)

O Astryx não tem um "kit mobile" separado: os componentes de telefone são os
mesmos, com apresentação adaptativa (sandbox de protótipos mobile e catálogo
em astryx.atmeta.com — `Tab Bar`/`Tab Bar Item` ainda em Lab, `List`,
`SegmentedControl`, `BottomSheet`, `Toast`, `Skeleton`, `MetadataList`,
`Banner`, `EmptyState`). A anatomia foi aplicada em HTML/CSS/JS puro, sem
framework nem dependência nova, sempre na paleta do projeto
(teal `#2a6b77`, wine `#942924`, gold `#ab7800`, papel `#f6f5f2`,
escuro `#171a1b`/`#222627`):

| Peça | Onde | Origem no Astryx | Decisão |
|---|---|---|---|
| Tab Bar inferior (Início/Partes/Mídias/Mais, ícone + rótulo, item atual preenchido, setas/Home/End) | `remote.html` | `Tab Bar` (Lab) / `TabList` | **Adotado**: navegação de página é papel de aba, não de segmentado (o próprio Astryx separa os dois). Troca de vista é local, sem rede; a barra de polegar de ações rápidas fica **acima** dela, sem duplicar destinos |
| List rows (ícone/índice, título, meta, chevron; ativo com ✓, barra e `aria-pressed`) | partes, cânticos, mídias, lower thirds, dispositivos | `List`/`ListItem` | **Adotado** sem swipe/reordenar: ordem é editorial e swipe esconderia ação operacional |
| Segmentado (Capa/Cronômetro/QR/Ocultar; Só ver/Operar) | `remote.html`, `app.html` | `SegmentedControl` | **Adaptado**: trilho + segmento selecionado; no app o `<select id="pairRole">` continua a fonte da verdade (melhoria progressiva). Sem arrastar o indicador — toque/tecla bastam e nada confirma por acidente ao vivo |
| Bottom sheet de confirmação (encerrar servidor) | `app.html` | `BottomSheet`/`Dialog` | **Adaptado**: `<dialog>` nativo vira sheet no celular e diálogo centrado no desktop, com fallback para `confirm()` |
| Toast (ícone por tom, fechar 44 px, contagem regressiva) | `remote.html` | `Toast` | **Adotado** na mesma anatomia do painel |
| Skeleton + estado vazio | listas do remote, semana do app | `Skeleton`, `EmptyState` | **Adotado**: esqueleto até o primeiro estado chegar; vazio explica, não some |
| Linhas rótulo/valor (Estado), banner de aviso (HTTP na LAN), selos de status/perfil | `remote.html`, `app.html` | `MetadataList`, `Banner`, `Badge`/`StatusDot` | **Adotado**; perfil de congregação ativo é só exibido no remote, nunca trocado por ele |
| Busca com um único X (SVG próprio, `::-webkit-search-cancel-button` oculto) | mídias do remote | `TextInput`/`InputClearButton` | **Adotado**: filtro local sobre a lista já carregada, sem rede |
| Indicador deslizante da Tab Bar + badge (no ar/ensaio), top app bar com menu (tema/perfil/papel/reconectar), dock de ações contextual (fora do Início ou com algo vivo), busca em Partes com estado atual/próxima/concluída, histórico da sessão | `remote.html`, `app.html`, `mobile-kit.css/js` | `Tab Bar`+`Badge`, `TopBar`/`Menu`, `List`, `MetadataList` | **Adotado**: shell compartilhado das duas telas; movimento único (`--motion-*` = `motion.js`) também no painel via `ui-kit.css` |
| Rail lateral 72px (≥768px) → SideNav rotulado 208px (≥1024px), 2 colunas ≥600px, paisagem de celular com rail | `mobile-kit.css` | `NavigationRail`/`SideNav` | **Adotado**: tablet não é celular esticado; testado 320→1280px + paisagem em `tests/mobile-responsive.cjs` |
| Drawer lateral, swipe em linha, sheet empilhável/arrastável, seletor em sheet | — | `Drawer`, `List` swipe, `BottomSheet` | **Ignorado**: drawer duplica a Tab Bar; gesto escondido é risco em operação ao vivo; não há seletor longo nem fluxo em etapas nessas telas |
| Alvos ≥44 px sob o dedo, entrada escalonada curta, `prefers-reduced-motion` sem deslocamento | ambas | movimento/touch do Astryx | **Adotado**: só `opacity`/`translate`/`scale`; polling/SSE e comandos nunca esperam animação |

Tema nas duas: **por aparelho** — Sistema/Claro/Escuro no menu superior e em
"Mais", persistido em `localStorage` (`mp-device-theme`, `mobile-kit.js`
aplicado no `<head>`, sem flash) e independente do `panelTheme` do PC.
Contraste AA nos dois temas com os tokens do painel
(`--ink-soft`/`--accent-text`/`--danger-text` derivados da paleta, sem hex novo
de acento).

## Superfícies novas

`app.html`, `remote.html` e `pair.html` reusam tokens/raios/sombras do kit
(paleta do projeto), sem React e sem `ui-kit.js`; remote/app compartilham o
shell em `mobile-kit.css/js` (tema por aparelho, Tab Bar/rail, top menu,
movimento). O remote é o painel otimizado para o celular (seção Mobile
acima), o app é a janela completa (Início/Parear/Servidor/Mais) e o pair é
o formulário mínimo. Ícones PWA são
desenhados pelo backend (`src/icons.rs`) nas cores das seções.

## Janela nativa (Slint, `src/native_ui.rs`)

A janela nativa copia os mesmos tokens (véu de hover 11%/pressionado 18%, duração
rápida 140 ms, press 90 ms sem bounce, raio interno 4 px) sem dependência nova.
A barra de título é própria e transparente sobre o papel do app: logo + nome à
esquerda, captions estilo Microsoft (46 px, glifo 16 px/traço 1,3, fechar no
wine da paleta) rentes ao canto, com tooltip igual ao rótulo acessível. Os
captions ficam fora da ordem de Tab e do foco por clique, como os do sistema
(Alt+F4/Alt+Espaço seguem do SO; leitor de tela alcança por role+label+ação).
Arrastar vale na barra e no hero fora dos controles, clique duplo
maximiza/restaura, e o resize pelas bordas é suspenso sobre os captions e
maximizado para o canto do fechar ser do fechar. Sem foco da janela,
logo/nome/captions esmaecem. Com bandeja, o fechar se chama "Fechar (continua
na bandeja)" e a primeira vez mostra um aviso único persistido; sem bandeja,
"Fechar" encerra. O hook de print por env (`MEETINGPANEL_NATIVE_SNAPSHOT`) só
existe em build debug.
