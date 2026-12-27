# Plano — janela desktop nativa em Rust (sem WebView)

Pesquisa e plano em 2026-12-19, a pedido do Andrey (v2.7.0 publicada):
"o /app todo em Rust, esse webview consome muito RAM; opção de reiniciar
servidor e outras; tipo ArtCraft, Discord em Rust, renderizado na GPU/CPU".
**Estado 2026-12-26:** supervisor Slint (`--native`) implementado na
`main` como janela do servidor (status, atualização com progresso
real, reiniciar), atrás do mesmo contrato; painel segue principal e o
controle de reunião nativo desktop fica para depois. Este documento é
a decisão fundamentada e as fases. Escopo é **só a janela desktop**: o overlay continua web (OBS
precisa de browser source) e o remote continua web (celular sem instalar
nada). O frontend web não morre; ganha uma casca nativa ao lado.

> **Escopo definido por Andrey em 2026-12-19: somente Windows, Linux e
> APK Android por enquanto.** iOS fora do escopo atual (sem promessa nem
> trabalho direcionado); remote nativo futuro, se vier, é APK Android
> compartilhando o núcleo Rust. Loja Apple/custo anual não entram.

## O que as referências realmente são

- **ArtCraft** (storytold): o app distribuído é Tauri 2 + React; ao lado
  existe `artcraft-native` em **egui** puro reusando os crates de API. Os
  "Crafting Apps" (PhotoCraft etc.) são Rust puro egui/eframe sobre wgpu,
  engine-first: UI fina produzindo comandos sobre núcleo sem GUI — é esse
  desenho que copiamos, não o framework em si.
- **Discord em Rust**: o oficial anunciou reescrita em **Rust + GPUI**
  (framework da Zed, pré-1.0), "não Tauri"; Phoenix em early access
  dez/2026, demo com ~290 MB e 2 contas (demo, não benchmark). Terceiros
  nativos são de 2026 e imaturos: Serein (egui+wgpu, ~130 MB em call),
  RustCord (egui, ~50 MB idle alegado), yapfast (**iced**, 30 MB idle
  medido), clones GPUI em beta. Dorion é Tauri/webview.

## RAM — literatura, sem número nosso inventado

- WebView2/Tauri no Windows tem piso de Chromium: benchmark dez/2026 do
  mesmo app simples mediu **Tauri 141,6 MB** somando processos-filhos
  (Electron 143,3 MB) — no Windows ganha em download, não em RAM.
- GUI Rust nativa idle, app simples 800×600 (macOS, inclui GPU):
  iced/wgpu 44 MB, Slint software 52 MB, GPUI 52–53 MB, egui/wgpu 70 MB.
  Em memória privada no Windows, janela equivalente: Slint 7,3 MB,
  iced 17,2 MB, egui 126,7 MB (métrica diferente, não comparável direto).
- Caso real: monitor caiu de ~135 MB (egui) para ~30 MB (Slint software).
- Leitura honesta: trocar WebView2 por nativo tende a cortar a janela de
  ~140 MB para a faixa de **30–70 MB** idle; o renderer (GPU × software)
  importa tanto quanto "nativo × webview". Nosso número real só com
  medição no spike (Fase 0), no Windows e no Linux do Andrey.

## Comparação dos frameworks (dez/2026)

| Framework | ★ / estado | Render | A11y | i18n | Licença | Veredito |
|---|---|---|---|---|---|---|
| **Slint** | 25k, **1.19 estável** | femtovg GPU, Skia ou **software CPU** | AccessKit Win+Linux padrão | gettext embutido, `.po` no exe | GPLv3 **ou** royalty-free c/ atribuição **ou** comercial | **candidato principal** |
| **egui/eframe** | 33k, 0.38 pré-1.0, breaking por release | wgpu GPU ou OpenGL | AccessKit padrão (Linux/Orca a validar) | externo (Fluent) | MIT/Apache | plano B, tudo Rust puro |
| GPUI + Kit | 7,6k pré-1.0 + Kit 23k v1.0 | GPU direto (DX11/wgpu), sem CPU | AccessKit inicial (2026) | strings do app por nossa conta | Apache-2.0 | acompanhar; churn de API |
| iced | 32k, 0.14 experimental | wgpu ou tiny-skia CPU | **sem AccessKit na estável** | externo | MIT | descartado: leitor de tela é requisito |
| Dioxus Native/Blitz | 40k / Blitz beta | HTML/CSS sem webview, Vello GPU/CPU | AccessKit atrás de feature | comunitário | MIT/Apache (+MPL) | protótipo, não base única |
| Freya | 3,5k, 0.5, mantenedor único | Skia C++, fallback CPU | AccessKit | Fluent embutido | MIT | pacote completo, bus factor 1 |
| Xilem/Masonry | 5,6k, alpha declarado | Vello GPU/CPU | AccessKit de 1ª classe | por nossa conta | Apache-2.0 | futuro, não agora |

Por que Slint na frente: único com API estável 1.x, leitor de tela nos
dois sistemas, i18n PT/EN embutido, animações declarativas
(`animate { duration; easing }`), ListView/Popup/ComboBox prontos e
renderer software que dispensa GPU — encaixa em cards, timeline, modais e
configurações sem polimento todo manual. Preços: aprender a DSL `.slint`
(segunda linguagem, fronteira Rust↔DSL) e a licença — royalty-free exige
atribuição (tela Sobre com `AboutSlint` ou badge em página pública);
Como o repo é MIT, a via GPLv3 mudaria a licença da distribuição — na
prática resta **royalty-free com atribuição ou egui**. **Aceitação da
atribuição pelo Andrey (tela Sobre + THIRD-PARTY-NOTICES) é pré-requisito
antes do spike virar compromisso.**

egui fica de plano B se a DSL/atribuição vetarem: desenvolvimento mais
rápido e tudo em Rust (como ArtCraft-native/Serein), mas breaking changes
frequentes, animações e polimento manuais e Orca/Linux a provar.

O que não porta / não muda: overlay web pro OBS, remote web no celular,
painel web continua existindo (navegador de qualquer aparelho na LAN).
A janela nativa **não** precisa reproduzir 100% do painel no dia um.

## Arquitetura proposta

```
meetingpanel (exe único, como hoje)
├─ supervisor (processo pai leve)
│   ├─ servidor Rust (thread/processo filho) — API/SSE atuais intactos
│   └─ janela nativa Slint — fala com o servidor pela mesma API/SSE
│       local (127.0.0.1), como o painel web fala hoje
└─ bandeja: abrir janela, abrir painel no navegador, reiniciar servidor, sair
```

- **Supervisor separado do servidor** é o que torna "reiniciar servidor"
  de verdade: a janela/bandeja sobrevive, mata e sobe o filho, espera o
  health-check e mostra estado (iniciando/no ar/erro com log). Hoje o
  servidor é o próprio processo; separar é a mudança estrutural da Fase 1,
  sem tocar nas rotas.
- UI nativa consome a **mesma API/SSE** do painel web (contrato congelado
  serve os dois); nada de lógica duplicada — regra de reunião continua no
  servidor. Estado ao vivo (capa/parte/cronômetro) vem do SSE existente.
- Um exe só, como hoje: janela nativa é feature/módulo do binário atual;
  quem preferir continua abrindo o painel no navegador. WebView sai da
  janela padrão; wry/tao só ficam se a bandeja precisar (avaliar no spike
  — tray-icon atual já é nativo).
- Tema claro/escuro e paleta do projeto via tokens Slint espelhando o
  DESIGN.md; fonte configurável reaproveita a preferência existente.

## Fases

0. **Spike de decisão (descartável)**: mesma tela nos dois candidatos
   (Slint e egui) — status, lista longa de partes, lower third, modal,
   edição de texto, foco/teclado, resize/DPI, fonte configurável —
   provando janela+bandeja no mesmo event loop Win/Linux (ou declarando
   Linux sem bandeja). Limiares fixados antes: RAM total
   (supervisor+servidor+janela) em bandeja/idle/reunião menor que a do
   wry atual na mesma tela — lembrando que fechar a janela hoje já
   destrói o WebView, o ganho é com janela aberta —, CPU idle ~0,
   roteiro NVDA/Orca com controles e labels PT. O spike decide
   RAM/a11y/viabilidade básica, não paridade total. Sem spike, sem
   compromisso.
1a. **Supervisor headless**: processo pai + servidor filho com
   reiniciar/parar/iniciar, health-check com handshake de versão,
   instância única, porta ocupada, autostart e self-update provados com
   o painel web atual. Reversível por flag.
1b. **Janela mínima nativa**: tela inicial (status, semana/congregação,
   abrir painel/overlay, reiniciar servidor, sobre/atribuição), bandeja.
   **Expandida em 2026-12-19 a pedido do Andrey: paridade total com o
   /app web** — 4 abas (Início/Parear/Servidor/Mais) consumindo as
   mesmas APIs localhost-only via cliente HTTP cru no pai
   (`src/native_client.rs`, thread de comandos serializada, handshake
   de versão, geração anti-evento-velho, handoff sem operar servidor
   alheio), QR com a crate `qrcode`, tema/idioma/fonte por aparelho,
   PT/EN. Continua atrás de `--native`/feature `native`; web intacto.
   Rodada de críticos (2026-12-19): deadline total de leitura no
   cliente/supervisor, identidade do filho por segredo supervisor→
   filho (health expõe só o SHA-256; senha OBS/token QR/shutdown só
   para o filho provado), single-flight por ação na entrada, geração
   em toda mensagem/status, erro de ação grudado contra o poll,
   QR limpo em toda transição ≠Running e tab bar flutuante estilo web.
   Configuração que precisa funcionar com servidor caído (porta/LAN) é
   do supervisor via IPC local autenticado, não da API; token CSRF do
   cliente nativo sem afrouxar o localhost-only. Fechar a janela destrói
   a UI (RAM zero, recria ao abrir), como hoje.
2. **Controle de reunião nativo** (parcial em 2026-12-19): aba
   **Reunião** na janela Slint — status ao vivo do overlay/timeline
   (parte atual, próxima, fase, progresso), exibir parte selecionada,
   preparar/pôr próxima parte (respeita `nextCueBehavior`), capa,
   ocultar e temporizador (iniciar/pausar/±1 min/zerar), consumindo
   a mesma API local (`GET /api/state` em poll de 1 s só com a aba
   visível, `POST /api/action` e `/api/timer`), com confirmação nas
   ações que mexem no ar, PT/EN, claro/escuro e labels de
   acessibilidade. **Limites registrados**: poll em vez de SSE (SSE
   entra com o núcleo comum do remote nativo), sem lower thirds,
   mídias, seleção de parte nem edição — isso continua no painel
   web; clique real/NVDA/Orca e Windows seguem sem prova nossa.
3. **Configurações e listas nativas**: tópicos essenciais, escolher
   semana/congregação, histórico; o resto continua no painel web sem
   vergonha (link "abrir no painel").
4. **Aposentar o WebView** quando a paridade bastar ao Andrey: remover
   wry da janela, medir RAM antes/depois e registrar; painel/overlay/
   remote web seguem como estão.

Cada fase: testes no terminal, críticos de engenharia e design, push por
bloco, sem quebrar o web — se uma fase atrasar, o produto atual continua
inteiro.

## Supervisor: update, restart e órfãos

- **Self-update**: com pai+filho do mesmo exe, no Windows os dois travam
  o arquivo. Desenhar antes da Fase 1a quem para quem, quem relança,
  rollback se o supervisor novo quebrar e interação com `--autostart` —
  critério de aceite das Fases 1a e 4, sem quebrar o canal que funciona.
- **Reiniciar no meio da reunião** perde timers/SSE/mídia em memória:
  confirmação com reunião ativa, shutdown gracioso com timeout antes do
  kill (nunca durante escrita de `state.json`/download), backoff
  anti-loop de crash e filho sem órfão se o pai morrer (Job Object no
  Windows, `PR_SET_PDEATHSIG` no Linux).
- **Duas UIs** duplicam i18n, tokens, labels de a11y e baselines: a lista
  do subconjunto nativo é fechada nas Fases 1b–3 e a Fase 4 exige critério
  objetivo de paridade, não só "bastar".
- **Build/dependências**: registrar feature do Slint (software × femtovg
  × Skia), impacto no CI Win/Linux, `cargo audit` e DEPENDENCIES.md.

## Riscos e critérios

- **Licença Slint** (atribuição × GPL × comercial): decidir antes da
  Fase 1; se vetada, egui vira principal sem refazer o plano.
- **Acessibilidade real** (NVDA/Orca) não tem fonte verificada em nenhum
  candidato: é item eliminatório do spike, não promessa.
- **Duas UIs pra manter** (web + nativa): mitigado por API única e por a
  nativa ser subconjunto (controle + essencial), não clone do painel.
- **Breaking changes** (egui/GPUI) ou **bus factor** (Freya): pin de
  versão e orçamento de upgrade; Slint 1.x minimiza isso.
- **RAM prometida**: só afirmar ganho com medição nossa na mesma máquina;
  literatura indica faixa, não garantia.
- Decisão registrada que muda: ROADMAP dizia "não reescrever UI em Rust";
  este plano substitui por "janela desktop nativa gradual, web intacto" —
  vale após o Andrey aprovar o plano/spike.

Fontes principais: github.com/emilk/egui · iced-rs/iced · slint-ui/slint ·
zed-industries/gpui · longbridge/gpui-kit · DioxusLabs/dioxus (Blitz) ·
marc2332/freya · linebender/xilem · storytold/artcraft e photocraft ·
benchmarks dawloom.com (Tauri×Electron), cpui.io/guides/performance,
dvow.github.io/taut — acessados em 2026-12-19.

## Pesquisa profunda top 20 + scores + spike (2026-12-19)

Detalhes: `docs/APP-RUST-TOP20.md` (estrelas conferidas), `docs/APP-RUST-SCORES.md` (engenharia/design/UI-UX/acessibilidade), `docs/APP-RUST-SPIKE.md` (medições).

- Scores ponderados: **Slint 8,05** > Tauri (referência atual) 8,00 > Dioxus Native/Blitz 7,15 > egui 7,00 = GPUI 7,00 > Freya 6,95 > Relm4/GTK 6,15. Vetados por acessibilidade: iced, Makepad, Floem (sem leitor de tela estável).
- Spike mesma telinha (Linux/Xvfb, VM fraca): egui venceu build (7m38), binário stripped (11,1 MiB), RAM idle (~108 MiB) e LOC (56); Slint ~2× nesses números (13m20, 23,2 MiB, ~143 MiB, 74 LOC); iced não subiu headless (wgpu sem adaptador). RAM em Xvfb/GL software infla — número decisivo exige Windows real.
- Recomendação mantida com ressalva: **Slint** pelo conjunto (acessibilidade, i18n, animações declarativas, visual de produto), condicionado a aceite da licença royalty-free com atribuição e a medição de RAM no Windows; **egui** é plano B forte e mais leve no spike, perdendo em visual/animações manuais. Decisão final após spike no PC do Andrey com NVDA/Orca.

## Implementado em 2026-12-19 (Fases 1a + 1b mínimas, atrás de flag)

Autorização do Andrey: fazer o melhor pro projeto. Entrou **sem mudar o
comportamento padrão**: sem flag, o exe é o de sempre (painel web +
bandeja/WebView no Windows). Trabalho novo mirando a **v2.8.0 em
desenvolvimento**, mas **sem bump no Cargo ainda**: a versão só sobe
quando o bloco fechar substancial e o Andrey for publicar (regra de
não pular número e de conferir todos os .md antes de publicar).

- **Supervisor headless** (`--supervisor`, `src/supervisor.rs`): pai
  sobe o servidor filho do mesmo exe (`--server-child`), health-check
  com handshake de versão, `restart` gracioso via `/api/shutdown`
  (flush) com timeout→kill, instância única por lock de arquivo do SO
  (`File::try_lock`), porta ocupada por outro programa detectada antes
  de subir (mensagem clara, sem loop), crash do filho relança com
  backoff (teto 5/60 s), comandos `restart|status|quit` no stdin.
  Filho sem órfão sem `unsafe`: o filho encerra no EOF do pipe de
  stdin do pai (vale Windows e Linux; provado no Linux com `kill -9`
  no pai, `tests/supervisor-headless.sh`).
- **Janela mínima Slint** (`--native`, feature `native`,
  `src/native_ui.rs`): status do servidor, abrir painel/overlay no
  navegador, reiniciar servidor, Sobre com `AboutSlint` (atribuição da
  licença royalty-free), paleta do DESIGN.md, labels PT com
  `accessible-role/label`, renderer **software** (sem GPU), bandeja
  pelo `SystemTrayIcon` do Slint no mesmo event loop (menu Mostrar
  janela/Abrir painel/Reiniciar/Sair). Com bandeja, fechar a janela
  só esconde (servidor segue; sair é pelo menu/botão); no Linux a
  bandeja depende de StatusNotifier/D-Bus: sem ele, a janela segue e
  fechar encerra — provado na VM (erro ksni registrado, app vivo).
  `--autostart` combinado não abre janela no logon (volta pelo
  "Mostrar janela" da bandeja). Crítica design/a11y 2026-12-19:
  status com semântica de cor da paleta (teal no ar, wine erro,
  ink-soft iniciando/parado; gold reprovado p/ texto, 3,56:1),
  abrir painel/overlay só com servidor no ar, reinício com
  confirmação em 2 toques e guarda anti-duplo janela×bandeja,
  Sobre expande a janela sem clipar. Pendente de prova real:
  NVDA/Orca (anúncio de mudança de status), foco inicial/teclado e
  visual dos botões std-widgets × paleta no Windows do Andrey;
  labels ainda só PT (EN entra com o i18n do núcleo comum).
- **Feature-gate**: Slint é dependência opcional (`--features native`,
  features mínimas: std, backend-winit, renderer-software,
  accessibility, system-tray). Build padrão **não linka Slint**; o
  custo honesto é o `Cargo.lock` maior (a árvore opcional entra no
  lock/deny/audit mesmo sem compilar) e a exceção de licença no
  `deny.toml` (royalty-free, só crates do Slint).
- **Custo de lint**: a macro `slint!` gera `allow(unsafe_code)`, que o
  `forbid(unsafe_code)` do crate rejeita. Virou `deny(unsafe_code)`
  com `allow` só no módulo `native_ui` (feature-gated); no resto,
  unsafe continua erro de compilação.
- **Self-update/autostart**: o filho é o servidor de sempre. Ao
  aplicar update, o `spawn_panel` relança o exe novo **sem**
  `--native/--supervisor` e sem herdar env/pipe do supervisor; o
  supervisor vê o filho sair com a porta respondendo e entra em
  handoff (`Status::HandedOff`): não relança por cima, não manda
  shutdown no servidor novo, headless encerra deixando ele no ar
  (crítico de engenharia 2026-12-19; antes, o loop de crash derrubava
  o servidor atualizado). A entrada de autostart do SO também ainda
  lança sem `--native/--supervisor`. Antes de o modo nativo virar
  padrão, o relançamento precisa preservar o modo e quem para quem
  no Windows (pai+filho travam o exe) precisa de prova no PC do
  Andrey. **Não provado no Windows**: bandeja, anti-órfão, update com
  supervisor, NVDA. No Linux/Xvfb: janela abriu, health ok, bandeja
  degradou sem D-Bus (stub de `libxkbcommon-x11` só para a medição,
  como no spike).
- Medições (Linux, VM fraca, release, 2026-12-19): binário padrão
  10,7 MiB; com `--features native` 23,4 MiB (+12,7 MiB do Slint —
  por isso feature-gate). RAM idle no Xvfb (renderer software, stub
  xkb só da VM): janela/supervisor ~22,5 MiB RSS + servidor filho
  ~33,9 MiB = ~56 MiB no total. Número decisivo continua sendo o
  Windows real do Andrey (WebView2 × nativo na mesma tela). WebView
  **não** foi removido; painel/overlay/remote web intactos.

## Remote nativo sem WebKit no futuro (pedido do Andrey, 2026-12-19)

Em linguagem simples: sim, dá para compartilhar a arquitetura — o
**cérebro** é um só e a **tela** muda por aparelho. O servidor continua
no PC, igual a hoje; o celular vira só controle remoto nativo (sem
WebView/WebKit), falando com o PC pela mesma API/SSE e pareamento QR
de hoje. Isso é desenho futuro, **não implementado agora**; o remote
web continua existindo como caminho universal (qualquer aparelho, sem
instalar nada).

```
núcleo Rust comum (sem UI): cliente API/SSE, pareamento/sessão,
  estado da reunião, comandos, reconexão, textos PT/EN, tokens/paleta
├─ desktop Windows/Linux: janela Slint (esta fase)
├─ Android/iOS: app Slint (mesma DSL, layout de celular)
└─ remote web atual: continua, sem instalar nada
cola fina por plataforma: token no Keychain/Keystore, escanear QR,
  descoberta na rede, notificações, safe-area/teclado, ciclo de vida
  (SSE reconecta ao reacender a tela — lição do Android atual)
```

O que **não** se promete: a mesma tela 1:1 no PC e no celular (layout
de celular é outro), leitor de tela mobile provado (TalkBack/VoiceOver
precisam de teste real em aparelho) e loja grátis — publicar na App
Store exige conta Apple paga anual e na Play taxa única, o que bate na
regra "tudo sem custo"; Android dá para instalar por fora da loja,
iOS praticamente não. Decisão de loja/conta é do Andrey, depois.

### Comparação mobile de todos os candidatos (dez/2026)

Nota 0–10 só do critério "remote nativo Android+iOS sem WebKit"
(maturidade, loja, acessibilidade mobile). Referências WebView/JS
entram para comparar, marcadas como fora do critério.

| Candidato | Mobile sem WebKit | Nota |
|---|---|---:|
| **Slint** | Android oficial desde a 1.5 (2024); iOS tech preview na 1.12 (2025), safe-area/teclado na 1.15 (2026), app Viewer nas lojas; AccessKit tem adaptadores Android/iOS, mas TalkBack/VoiceOver sem prova nossa | **7,5** |
| Dioxus Native/Blitz | Mobile via WebView funciona; o renderer sem WebView (Blitz) é beta/experimental, CSS parcial, a11y parcial — potencial alto, hoje aposta | 5,5 |
| Makepad | Android+iOS+WASM reais e rápidos, mas **sem AccessKit/leitor de tela** (veto), DSL própria, time pequeno | 5,0 |
| egui/eframe | Android oficial via eframe; iOS pouco documentado, sem caminho oficial de loja; AccessKit nativo é Windows/macOS, mobile sem prova | 5,0 |
| Freya | Android experimental, iOS não listado; Skia pesado p/ cross-compile, mantenedor único | 4,0 |
| GPUI | Desktop; iOS experimental (dez/2026), Android só por fork comunitário; a11y recente | 3,0 |
| iced | Sem mobile oficial e sem AccessKit estável (veto mantido) | 2,0 |
| Tauri 2 mobile (referência) | Android+iOS maduros e lojas, mas é **WebView** — fora do critério; reaproveitaria o remote web | 8,0* |
| Capacitor (referência descartada) | Maduro nas lojas, mas **WebView** + JS | 8,5* |
| Expo/React Native (referência descartada) | O mais maduro no mobile, widgets e a11y bons, mas JS/TS: não compartilha o núcleo Rust (só via ponte) | 9,0* |

\* nota de maturidade mobile, mas não atende "sem WebKit/núcleo Rust".

**Muda a recomendação? Não — reforça.** Entre os sem WebView, o Slint
é o único com Android **e** iOS oficiais, API estável 1.x e caminho de
acessibilidade; o egui (plano B) perde justamente no iOS. Se um dia o
mobile virar prioridade antes do desktop, reavaliar: Dioxus Native
quando sair do beta, ou Tauri mobile se o Andrey aceitar WebView no
celular. Fontes: changelog/blog do Slint (1.12 iOS preview, 1.15
safe-area/teclado, 1.19), docs/README de egui/eframe, Dioxus 0.7/Blitz,
GPUI (iOS experimental) e gpui-mobile comunitário, Freya, Makepad —
acessados em 2026-12-19.
