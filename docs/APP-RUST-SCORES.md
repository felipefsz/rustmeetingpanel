# GUI Rust nativa do Meeting Panel — placar do painel de críticos

Data: 2026-12-19. Escopo: só a janela desktop `/app` (Windows + Linux), sair do
WebView2, RAM leve, reiniciar o servidor, cards/listas/modais/configurações,
paleta própria + Astryx, animações suaves sem bounce, tema claro/escuro, fonte
configurável, i18n PT/EN, leitor de tela (NVDA no Windows, Orca no Linux)
**obrigatório**, licença custo zero. Overlay e remote continuam web — nenhum
candidato precisa reproduzi-los.

Perspectivas pontuadas separadamente: **Engenharia**, **Design**, **UI/UX** e
**Acessibilidade**. Depois, consolidado ponderado pelos critérios pedidos.

## Pesos do consolidado

| Critério | Peso |
|---|---:|
| RAM | 20% |
| Acessibilidade (NVDA + Orca) | 20% |
| Esforço de portar a UI atual | 20% |
| Design / animações | 15% |
| Windows + Linux | 10% |
| i18n PT/EN | 5% |
| Licença custo zero | 5% |
| Maturidade | 5% |

**Regra de veto (acessibilidade):** nota de acessibilidade < 4 elimina o
candidato, qualquer que seja o total. Leitor de tela é requisito, não bônus.

Notas de RAM são relativas (não há benchmark controlado da mesma UI em todos):
webview fica na casa das centenas de MB no Windows; toolkits nativos desenhados
por GPU/software ficam tipicamente em dezenas de MB. Reiniciar o servidor é
trivial em todos (processo Rust irmão/filho) e não diferencia ninguém.

## Fatos atuais que sustentam as notas (pesquisa web, dez/2026)

- **Slint** 1.17.x: DSL declarativa `.slint` compilada, AccessKit ligado por
  padrão no backend winit desktop, propriedades `accessible-*` (papel, rótulo,
  valor, ações), animações e temas nativos, i18n embutido, Win/Linux/macOS.
  Licença tripla: GPLv3 **ou** royalty-free 2.0 (grátis p/ desktop, exige
  atribuição visível tipo `AboutSlint`, exclui embedded) **ou** comercial paga.
- **egui/eframe** 0.35–0.38: immediate-mode, AccessKit virou dependência
  obrigatória do núcleo e o adaptador nativo vem ligado por padrão no eframe;
  porém a documentação ainda anuncia suporte nativo sobretudo Windows/macOS —
  Orca/AT-SPI no Linux precisa ser provado em spike. API ainda muda entre
  versões. MIT/Apache-2.0.
- **iced** 0.14 (dez/2025): Elm, bonito, usado (via fork) no COSMIC da System76,
  mas **sem AccessKit no upstream estável** — issue aberta desde 2020, PRs
  parados; só forks (libcosmic, toddy-iced) têm árvore acessível. MIT.
- **GPUI** (Zed): GPU, 120 fps, Win/Linux/macOS, Apache-2.0, RAM muito baixa
  (medições públicas ~57 MB numa tela pesada). AccessKit foi mergeado em
  2026-05 e o site já anuncia VoiceOver/Narrator/Orca, mas é recente, manual
  (papel/rótulo por elemento) e sem prova pública com NVDA/Orca; pré-1.0,
  acompanha o ritmo do Zed, componentes de produto você constrói.
- **Dioxus Native / Blitz** 0.7 / 0.3-beta: renderiza HTML/CSS (RSX) sem
  webview via stylo+taffy+parley+vello, AccessKit atrás de feature, ARIA
  parcial chegando nas betas de 2026. Declaradamente beta/"early adopter".
  MIT/Apache-2.0.
- **Freya** 0.5-beta: Skia, AccessKit ligado por padrão, `freya-i18` (Fluent),
  animações/springs, componentes prontos. Skia pesa (binário/RAM), projeto
  pequeno, reescrita recente (saiu do Dioxus na 0.4). MIT.
- **Makepad** 1.0: DSL live-editável, GPU/shaders, animações excelentes —
  e **sem suporte a leitor de tela** documentado. Vetado.
- **Floem** 0.2.0 (nov/2024): sinais finos, taffy, animações; árvore AccessKit
  só apareceu no `main` recente, sem release estável com ela. Vetado por ora.
- **Relm4/GTK4**: widgets reais, Orca excelente no Linux, gettext/i18n forte;
  no Windows o empacotamento GTK é pesado/dolorido e a acessibilidade via
  NVDA é o elo fraco (sem AccessKit); visual Adwaita briga com paleta/Astryx.
  Relm4 MIT, GTK LGPL.
- **Tauri (atual, referência)**: reusa 100% da UI e herda a árvore de
  acessibilidade do navegador (melhor NVDA/Orca do grupo), mas é exatamente o
  que se quer sair: WebView2 no Windows põe a RAM na casa das centenas de MB
  e o Linux depende de WebKitGTK da distro. MIT/Apache-2.0.

Fontes: https://github.com/goldstrikearch/rust-gui-desktop-ecosystem-state/blob/HEAD/report/06-slint.md ·
https://github.com/goldstrikearch/rust-gui-desktop-ecosystem-state/blob/HEAD/report/02-egui.md ·
https://github.com/goldstrikearch/rust-gui-desktop-ecosystem-state/blob/HEAD/report/01-iced.md ·
https://github.com/goldstrikearch/rust-gui-desktop-ecosystem-state/blob/HEAD/report/03-gpui.md ·
https://blitz.is/roadmap · https://freyaui.dev/posts/0.5 ·
https://finds.dev/repo/makepad/makepad ·
https://github.com/lapce/floem/issues/8 ·
https://relm4.org/book/stable/introduction.html ·
https://www.pkgpulse.com/guides/electron-vs-tauri-2026 ·
https://blog.mgechev.com/2026/12/09/gpui-vs-egui/

## Tabela por perspectiva (0–10, lente de cada crítico)

| Candidato | Engenharia | Design | UI/UX | Acessibilidade |
|---|---:|---:|---:|---:|
| **Slint** | 8,2 | 9,0 | 8,5 | 8,0 |
| egui | 7,8 | 5,5 | 6,0 | 7,0 |
| iced | 6,8 | 8,0 | 7,5 | **1,0 ⛔** |
| GPUI | 7,0 | 9,0 | 7,0 | 5,0 |
| Dioxus Native/Blitz | 6,2 | 8,0 | 8,0 | 6,0 |
| Freya | 6,5 | 8,0 | 7,5 | 7,0 |
| Makepad | 5,8 | 9,0 | 6,5 | **1,0 ⛔** |
| Floem | 5,5 | 7,0 | 6,0 | **3,0 ⛔** |
| Relm4/GTK | 6,0 | 5,5 | 6,5 | 6,0 |
| Tauri (ref.) | 7,5 | 10,0 | 9,5 | 9,5 |

## Consolidado ponderado (notas por critério)

| Candidato | RAM 20% | A11y 20% | Portar 20% | Design/anim 15% | Win+Linux 10% | i18n 5% | Licença 5% | Matur. 5% | **Total** |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| **Slint** | 9 | 8 | 6 | 9 | 9 | 9 | 6 | 9 | **8,05** |
| Tauri (ref., fora do objetivo) | 3 | 9 | 10 | 10 | 7 | 9 | 10 | 9 | 8,00 |
| Dioxus Native/Blitz | 7 | 6 | 8 | 8 | 7 | 7 | 10 | 4 | 7,15 |
| egui | 8 | 7 | 5 | 6 | 9 | 6 | 10 | 8 | 7,00 |
| GPUI | 9 | 5 | 5 | 9 | 8 | 5 | 10 | 6 | 7,00 |
| Freya | 6 | 7 | 6 | 8 | 8 | 8 | 10 | 5 | 6,95 |
| iced ⛔ | 8 | 1 | 7 | 8 | 8 | 6 | 10 | 7 | 6,35 |
| Relm4/GTK | 6 | 6 | 6 | 6 | 5 | 9 | 7 | 7 | 6,15 |
| Floem ⛔ | 8 | 3 | 6 | 7 | 7 | 5 | 10 | 4 | 6,10 |
| Makepad ⛔ | 8 | 1 | 5 | 9 | 8 | 5 | 9 | 5 | 5,90 |

Leitura das notas-chave:

- **Portar**: ninguém reusa o HTML/CSS/JS como está, exceto Tauri. Dioxus
  pontua mais porque RSX+CSS é o dialeto mais próximo do atual (mas é
  reescrever JS→Rust e viver num subconjunto de CSS beta). Slint/Freya/Relm4
  são reescrita declarativa limpa de cards/listas/modais; egui/GPUI exigem
  construir e animar componentes na mão (immediate-mode / primitivas).
- **Design/animações**: Slint, GPUI e Makepad fazem a animação suave aprovada
  (crescer sem bounce, sincronizada) com menos código; egui e GTK são os que
  mais lutam contra a paleta/Astryx e contra animações finas. Fonte
  configurável e tema claro/escuro são viáveis em todos os finalistas não
  vetados; em egui/GTK custam mais polimento.
- **Licença**: só o Slint não é 10 — custo zero existe (royalty-free desktop
  ou GPLv3), mas cobra atribuição visível ou copyleft. É decisão do Andrey,
  não impeditivo técnico.

## Divergências entre os críticos

1. **Design × Acessibilidade**: Design coloca Makepad e GPUI no topo (9,0);
   Acessibilidade veta o Makepad e segura o GPUI em 5,0 até haver prova com
   NVDA+Orca. Sem o veto, o consolidado premiaria exatamente o que o requisito
   proíbe.
2. **Engenharia × Design no egui**: Engenharia gosta (7,8 — simples, leve,
   AccessKit maduro no Windows); Design/UI-UX rebaixam (5,5/6,0 — visual de
   ferramenta, animação e cards ricos viram código manual). É o plano B seguro,
   não o bonito.
3. **UI/UX × Engenharia no Dioxus/Blitz**: UI/UX gosta da proximidade com a UI
   atual (8,0); Engenharia penaliza beta, ARIA parcial e risco de regressão a
   cada release. Se o Blitz sair de beta com AccessKit completo, ele vira o
   desafiante natural do Slint.
4. **Tauri empata no total (8,00 × 8,05)** porque portar=10 e acessibilidade=9
   compensam RAM=3. O empate é o retrato do trade-off: ficar é grátis e
   acessível, mas não cumpre o objetivo (sair do WebView2/RAM leve). Por isso
   ele é referência, não candidato.
5. **Relm4/GTK** divide Acessibilidade: 9 no Linux/Orca, ~3 no Windows/NVDA —
   a média 6 esconde que ele falha justamente num dos dois sistemas exigidos.

## Recomendação

**Slint**, condicionado a um spike curto antes de comprometer a migração:

1. **Licença**: Andrey aceita a atribuição da royalty-free (ex.: item
   "Sobre"/`AboutSlint` nas configurações) ou prefere GPLv3? Se nenhuma das
   duas servir, o vencedor vira **egui** (plano B) — não o Dioxus beta.
2. **Spike de acessibilidade real**: protótipo com 1 card, 1 lista, 1 modal e
   configurações, testado com **NVDA no Windows e Orca no Linux** (foco,
   ordem de leitura, ações, anúncio de mudança de estado). AccessKit ligado
   ≠ utilizável; só o teste decide.
3. **Spike de RAM/animação**: mesmo protótipo medindo RAM ociosa nos dois
   sistemas e reproduzindo a animação aprovada (lower/título sem bounce) e o
   tema claro/escuro com a paleta atual + fonte configurável.

Se o spike passar, Slint entrega o pacote completo: RAM de dezenas de MB,
declarativo (cards/listas/modais/configurações são o caso de uso dele),
animações e temas nativos, i18n embutido, Win+Linux de primeira classe e
empresa por trás. **Vetados até prova em contrário:** iced, Makepad e Floem
(sem leitor de tela em release estável). **Observar:** Dioxus Native/Blitz
(saída do beta) e GPUI (AccessKit amadurecendo no Zed) para uma reavaliação
futura; nenhum dos dois justifica esperar agora.

## Critério extra (2026-12-19): remote nativo Android+iOS sem WebKit

Pedido do Andrey depois do placar desktop: o remote também nativo no
futuro, compartilhando arquitetura com o app, podendo ir para iOS.
Notas 0–10 só desse critério (maturidade, loja, acessibilidade
mobile); detalhe e fontes em `docs/APP-RUST-PLAN.md`.

| Candidato | Nota mobile sem WebKit |
|---|---:|
| Slint | 7,5 |
| Dioxus Native/Blitz | 5,5 |
| Makepad | 5,0 (veto a11y) |
| egui/eframe | 5,0 |
| Freya | 4,0 |
| GPUI | 3,0 |
| iced | 2,0 (veto a11y) |
| Tauri mobile / Capacitor / Expo (referências WebView/JS) | 8,0 / 8,5 / 9,0 de maturidade, fora do critério |

Não muda a recomendação: reforça o Slint (único sem WebView com
Android+iOS oficiais + caminho de acessibilidade); egui segue plano B
desktop, fraco no iOS.
