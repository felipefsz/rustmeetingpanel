# Changelog — Meeting Panel

Versão: SemVer disciplinado (minor ao fechar camada, patch para correções, major só quebrando contrato; sem pular número nas releases).

## v2.8.0 (em desenvolvimento, ainda não publicada)

- **Modularização Android, arquivo 7 de 8**: preview maximizado de
  mídia (Dialog tela cheia com zoom, transporte e volume) movido de
  `RemoteMediaTab.kt` (1736 → 1432 linhas) para o novo
  `MediaPreviewOverlay.kt` (412 linhas), chamada no mesmo ponto.
  Corpo movido sem alteração e capturas viraram parâmetros;
  `remember` nos mesmos níveis (estado por abertura, seek/volume
  por sessão) e confirmações ao vivo por callback, sem alargar o
  tipo privado da aba. Sem mudança de comportamento.

- **Modularização Android, arquivo 6 de 8**: folhas da sessão
  (semana, cântico inicial, lower thirds, QR e
  configurações/informações) movidas de `RemoteNativeScreen.kt`
  (2920 → 2861 linhas) para o novo `RemoteSessionSheetsHost.kt`
  (170 linhas), chamada no mesmo ponto e na mesma ordem. O bloco
  não tinha `remember`/`LaunchedEffect`; o corpo foi movido sem
  alteração e as capturas viraram parâmetros (baixar as flags
  virou callbacks de dismiss), sem mudança de comportamento —
  configurações continua abrindo mesmo sem conexão.

- **Modularização Android, arquivo 5 de 8**: cards de mídia e de
  cântico movidos de `RemoteMediaTab.kt` (1913 → 1736 linhas) para
  o novo `RemoteMediaCards.kt` (265 linhas), mesmo pacote. Os dois
  eram lambdas locais da aba, então o corpo foi movido sem
  alteração e as capturas viraram parâmetros (as duas escritas de
  estado viraram callbacks); sem `remember`/`LaunchedEffect` nos
  cards, nenhum slot de composição muda de lugar e o comportamento
  é o mesmo.

- **Modularização Android, arquivo 4 de 8**: ação otimista local
  (`applyLocalPreviewAction`) movida byte-idêntica de
  `RemoteNativeScreen.kt` (3330 → 2920 linhas) para o novo
  `RemotePreviewActions.kt` (414 linhas), mesmo pacote e assinatura,
  sem mudança de comportamento.

- **Modularização Android, arquivo 3 de 8**: folhas de mídia
  (`MediaEditorSheet`, `MediaStatePill`, `MediaSceneButton`,
  `MediaOverviewSheet`) movidas byte-idênticas de
  `OperateSheets.kt` (1600 → 831 linhas) para o novo
  `MediaSheets.kt` (830 linhas), mesmo pacote e assinaturas, sem
  mudança de comportamento; `BusyButton`/`NoteCard` viraram
  `internal` por serem usados dos dois lados.

- **Modularização Android, arquivo 2 de 8**: zoom pinch e player
  Media3 sincronizado (`ZoomableMediaBox`, `onAirMediaItem`,
  `SyncedPlayerHolder`, `rememberSyncedMutedPlayer`,
  `SyncedMutedVideo`) movidos byte-idênticos de `MiniPlayer.kt`
  (1243 → 671 linhas) para o novo `SyncedMediaView.kt` (594
  linhas), mesmo pacote e assinaturas, sem mudança de
  comportamento; a barra/controles do miniplayer ficam onde
  estavam.

- **Modularização Android, arquivo 1 de 8**: helpers puros
  (`sectionColor`, `songLabel`, `phaseLabel`, `hexColor`, `blend`,
  `mediaOnAir`, `fmt`, `putAll`, `sceneBody`, `onAirSummary`) movidos
  de `RemoteHelpers.kt` (1288 → 1209 linhas) para o novo
  `RemoteLogicHelpers.kt` (92 linhas), mesmo pacote e assinaturas,
  sem mudança de comportamento; os demais arquivos seguem um por vez
  com CI verde entre eles.

- **Lacunas do ZIP do AI Studio no APK (bloco 42)**: idioma do app
  protegido em **todas** as 20 folhas modais (16 sem proteção +
  4 inline trocadas pelo helper `LocalizedSheetContent`, contexto
  capturado fora da folha) e nos slots dos AlertDialog/Dialog —
  folha/diálogo é janela nova e o `stringResource` voltava ao
  idioma do sistema. Cabeçalho padrão `SheetHeaderRow` (eyebrow em
  caixa alta no locale do app, título heading, saída 48 dp) em
  **todas** as 20 folhas, preservando voltar/fechar, testTags e
  ações (Histórico mantém o botão de atualizar como ação do
  cabeçalho; fonte grande empilha as ações abaixo do título). **Pull-to-refresh em
  Partes e Mídias**: só `GET /api/state` pelo ingest de sempre
  (nunca `forceReconnect` nem `POST /api/refresh`), single-flight
  no pai, espera POST otimista (teto ~10 s), descarta se o SSE
  adiantou a revisão, falha só avisa, sem gate de papel (só-ver
  atualiza a leitura), desabilitado na prévia, ação acessível
  "Atualizar" com liveRegion (atualizando/atualizado/falha),
  respiro p/ o indicador não tampar a busca, reduzir movimento
  respeitado e vazio rolável; no Histórico o gesto disputaria o
  arrastar-pra-fechar da folha, então lá continua o botão. Testes
  perdidos de volta: whitelist do filtro do histórico, histórico
  com fonte 200%, render do pull-to-refresh e idioma dentro da
  folha. Strings PT/EN 1100/1100. Resíduos da auditoria completa:
  2 testes Compose da paleta de busca (filtra/seleciona e estado
  vazio; Android 318 `@Test`), strings mortas removidas só com
  prova de não uso (Android 45; web 30 chaves PT/EN + 7 só do
  fallback embutido + 52 literais EN, com guarda nova em
  `tests/check-i18n.cjs`), rotas corrigidas nos docs (50 rotas
  `/api/*`, 55 pares método+rota) e contagem Rust recontada sem
  rodar (323 listados via `-- --list`; testes de socket abririam
  porta efêmera fora do pool aprovado).

- CI run 228: thumb da prévia aproximada com testTag antes do
  clear e relógio do teste ajustado (correção de teste do bloco
  41, sem mudança de comportamento).

- **Prévia aproximada do overlay no APK (bloco 41, AI Studio
  bloco 5 corrigido)**: miniatura 16:9 na barra "No ar" (split
  estreito fica só o botão expandir, sem espremer o resumo) +
  maximizada com pinça/zoom, também pela busca rápida. É
  reconstrução a partir do estado, rotulada **aproximada** — não é
  o overlay real do OBS. Lower third aparece como camada sobre
  qualquer cena (parte/vídeo/capa), capa/texto do ano segue a
  variante real incl. loop capa↔texto do ano e o desligado nas
  configurações, palco cabe em paisagem e ignora a fonte do
  sistema. Controles rápidos (capa/texto do ano/temporizador/
  próxima deixa) só p/ quem opera, em vinho com selo AO VIVO e
  confirmação de alvo congelado — nada de chip de filtro postando
  no toque; só-ver só acompanha. Strings PT/EN 1140/1140.

- **Widget e botões de volume no APK (bloco 40, AI Studio bloco 4
  corrigido)**: widget da tela inicial com status do PC salvo,
  última verificação e atalhos Partes/Temporizador ao expandir —
  **sem mostrar IP** (apelido que é IP vira genérico; tile QS idem),
  só abre telas, refresh com "Verificando…" e probe com throttle
  de 30 s/coalescência (broadcast externo não vira varredura na
  LAN; ação custom fora do intent-filter), expandido só a partir
  de 132 dp p/ não nascer cortado, tokens exatos do painel e
  prévia no seletor. Botões físicos de volume p/ partes, opt-in
  desligado por padrão e só p/ quem opera: prévia só prepara,
  modo ar pede confirmação com alvo congelado, sem alvo (primeira/
  última parte) a tecla volta ao volume do aparelho, segurar não
  repete e nenhuma folha/modal/modo só-temporizador deixa a tecla
  agir por trás (modalOpen completo). Strings PT/EN 1104/1104.

- CI run 225: removida redeclaração de `normalizeSearchText` na
  busca rápida (já existia no histórico, mesmo pacote) que derrubava
  a compilação Android; a busca reusa a função do histórico. E o
  `Bloco39Test` ganhou o runner Robolectric (usa `org.json`, que no
  android.jar de teste é stub).

- **Busca rápida, só-temporizador e atalhos no APK (bloco 39,
  AI Studio bloco 3 corrigido)**: busca local (partes, mídias,
  cânticos, QR e telas) com navegação e ação ao vivo em seções
  separadas — ação ao vivo (próxima deixa, ocultar, capa,
  iniciar/pausar) só p/ quem opera, desabilitada com explicação
  p/ só-ver, sempre com diálogo de confirmação (ocultar mídia usa
  o diálogo que já existia) e a tecla Search do teclado nunca
  dispara ação ao vivo. Modo só-temporizador em tela cheia p/
  acompanhar à distância (dígito dimensionado por largura, altura
  e escala de fonte; TalkBack anuncia só marcos — início, 1 min,
  fim e overtime a cada 30 s; sair por pílula visível ou Voltar),
  com vibração ao zerar opt-in e desligada por padrão (nunca na
  prévia; pulso de teste ao ligar). Atalhos do ícone do app: só
  2 estáticos (Partes e Tempo, PT/EN) p/ não expulsar os
  dinâmicos de PC/QR do orçamento do launcher — Histórico/Busca
  seguem dentro do app; sem vaga, dinâmicos existentes não são
  apagados. Só abrem telas, nunca disparam ação da reunião;
  atalho pendente avisa na conexão. Busca destaca o item na aba
  (sem selecionar no PC; cântico da Sentinela abre Mídias, não a
  folha do inicial), tecla Search só fecha o teclado e a
  confirmação ao vivo congela o alvo ao abrir. Só-temporizador:
  overtime +M:SS, marcos TalkBack por cruzamento e layout
  compacto/rolável em paisagem/fonte grande. Strings PT/EN
  1078/1078.

- **Histórico e ritmo no APK (bloco 38, AI Studio bloco 2 corrigido)**:
  aba Mais abre folha nativa com reuniões passadas, busca/filtros,
  resumo, gráfico de desvio, top atrasos e exportar texto/PDF A4/CSV.
  `GET /api/history` vira leitura pareada na LAN (só-ver vê só a
  congregação ativa; quem opera vê todas; resposta sanitizada/com teto
  e fora do SSE; excluir/limpar continua só no PC com CSRF). Cópia
  local offline no aparelho com desfazer — prévia nunca grava e cópia
  removida não ressuscita na mesma reunião; tolerância usa a chave
  real do ritmo, exportação abre o seletor na thread certa e delta
  negativo do CSV continua número. Strings PT/EN 997/997.

- CI run 222: `zbus`/`zvariant` atualizados no lock (advisories
  RUSTSEC-2026-0724/0740/0741/0752 publicados depois do lock) e
  jar do Robolectric baixado pelo Gradle com leitura offline nos
  testes, sem depender do Maven Central no meio da suíte.

- Bloco 37 (AI Studio, bloco 1 — só higiene, sem função nova):
  dependências Android atualizadas (OkHttp 5.3.2, Lifecycle 2.10,
  Activity Compose 1.13.1, DataStore 1.3), as 24 chaves ao vivo de
  configurações agora atualizam otimisticamente no APK sem esperar
  o eco, clipboard sem API depreciada, backup/transferência do
  Android fechados em todos os domínios, idioma fora do Compose
  lido de espelho síncrono semeado do DataStore (sem bloquear a
  thread principal), atualização revalidando reunião ativa pela
  rede antes de instalar, tile cancelando sonda pendente, `!!`
  zerado no código principal e avisos de compilação/testes limpos.
  Trocar de aparelho não leva PCs salvos/tema/idioma pelo backup
  do Android — é de propósito, pra sessão não sair do aparelho;
  parear de novo pelo QR.

- Varredura de todos os `.md` (regra de release): estado coerente em
  todo o projeto — pública 2.7.0 × código 2.8.0 em desenvolvimento,
  remote Android nativo ativo sem WebView (nada de "Android pausado"
  ou "fase 2"), contagens e CI atualizadas (321 testes Rust verdes, run
  #217 verde) e `config/app.json` sincronizado em 2.8.0
  (`test:appinfo` verde; rodapé do painel não mostra mais 2.6.0).

- Bloco 36: relatório do APK com o mesmo layout bonito do PC —
  prévia em folha-papel com resumo e tabelas, compartilhar/salvar
  em PDF A4 e imprimir a folha (copiar continua texto, secundário).
  Pílula inferior mais perto da borda como o Instagram (gesto logo
  acima da barrinha, botões logo acima dos botões do sistema, sem
  sobrepor) e barra de status transparente com véu glass tipo
  YouTube, conteúdo rolando atrás sem fundo fixo por tela. Sessão
  de operar com renovação deslizante (uso conectado empurra as 12 h,
  teto absoluto de 30 dias do pareamento; ocioso continua pedindo
  QR novo) e aviso claro no app quando a conexão cai ou a sessão
  vai expirar, com Reconectar/Ler novo QR/Trocar PC — atualizar os
  dois não derruba mais o pareamento em silêncio.

- Bloco 35: vídeo que terminava tocava de novo uma vez — "ended"
  agora é terminal na sessão no overlay, no preview do painel e no
  miniplayer do APK (só seek explícito do operador ou sessão nova
  sai do fim; o report "ended" perdido é reenviado com throttle até
  o servidor fechar a sessão, e ended/stop de sessão já substituída
  não fecha a nova). Atualização com progresso real: o servidor
  expõe `updateProgress` (fase + bytes/total, percentual só com
  total conhecido) e a janela nativa (Slint) e a barra "instalando"
  do painel mostram a porcentagem de verdade, indeterminado honesto
  nas fases sem bytes. Android edge-to-edge premium: barras do
  sistema transparentes sem scrim de contraste, ícones seguindo o
  tema do app (1º frame já no tema persistido; API 24–26 com scrim
  escuro translúcido na navegação; leitor QR com ícones claros sem
  a restauração sobrescrever o tema), conteúdo rolando atrás das
  barras e pílulas/rodapés acima da navegação do sistema (gesto ou
  botões). Atualizar/trocar semana no APK: indicador global
  "Atualizando semana e baixando mídias…" em qualquer aba, a folha
  da semana fecha durante a carga sem cancelar (a pílula assume),
  refresh da Home trava a folha e nunca há um segundo
  `/api/refresh` em voo. Relatório do APK: compartilhar/imprimir
  voltaram a funcionar com idioma forçado (Activity real, mesma
  correção nos botões de atualização) e o retorno de
  copiar/salvar/compartilhar/imprimir aparece dentro da folha, no
  rodapé com ícone. Nome do livro no estudo de A Sentinela no
  mesmo cinza canônico do estudo bíblico (meta não é mais amostrado
  da capa).

- Bloco 34: onboarding de primeira vez (painel e APK) com escolha da
  congregação, termos de uso/privacidade próprios (PT/EN, projeto não
  oficial) aceitos na primeira inicialização e de novo quando a versão
  dos termos mudar após atualização, e tela de licenças de código
  aberto no painel (Configurações › Geral) e no APK (aba Mais);
  circuito automático ao escolher a congregação (API pública do
  donate: circuito+grupo, país/coordenadas no perfil, opções tocáveis
  de assembleia do circuito e congressos ao redor, manual sempre
  vence, lógica USA incluída); estudo de A Sentinela/estudo bíblico
  com imagem e dados opcionais ligados por padrão e QR só manual,
  títulos padrão numerados do fim de semana normalizados sem tocar
  título personalizado, capa da apostila no meio de semana (nunca
  "Capa de A Sentinela"); entrada/saída de título e lower thirds na
  mesma velocidade rápida (380 ms, sem bounce); imagem no ar sem
  pausa/posição/volume no painel, /remote e APK (só tirar do ar);
  Android sem avisos de API depreciada (USE_FINGERPRINT até API 27,
  getParcelableExtra tipado na API 33+).

- Bloco 33: seek/slider/±15 sem atraso no overlay (seek tocando
  congela âncora em loading até dono confirmar; app pousa no alvo
  exato e pause confirmado exato); título de mídia e lower thirds
  com altura padrão igual à grade cheia e entrada/saída na mesma
  velocidade rápida (340 ms; substituído pelos 380 ms do bloco 34); capa da Sentinela encolhe só a
  citação, preservando fonte de data/rótulos/publicação, com ícone
  watchtower na cena do estudo; comentários finais só liberam com
  estudo contando ou concluído (ocultar cântico não pula a
  Sentinela); relatório da reunião no Android com prévia,
  compartilhar, copiar, salvar .txt e imprimir, em paridade com o PC.

- Bloco 32: "somente leitura" mesmo com permissão de operador +
  animação de instalando. Aparelho já pareado só-ver que
  re-pareava com QR de operador podia ficar com o cookie velho
  (escrita no CookieManager perdida/atrasada): o app mostrava UI
  de operador e o PC listava o aparelho como operador, mas a
  credencial enviada era a de só-ver e a revalidação derrubava
  a sessão — cena/LT/mídia recusadas. Agora o claim só declara
  pareado com o token novo como único cookie de sessão no store
  (limpa e regrava se divergir; divergência corpo×Set-Cookie ou
  token fora do charset falha fechado sem tocar na sessão atual)
  e o gate de ação lê a sessão fresca. Instalação já no estado
  ruim se cura re-pareando com QR de operador. Atualização:
  depois do download, APK e painel mostram estado animado
  "Instalando…" (barra indeterminada, sem % inventado) até o
  resultado real — no APK, sucesso/falha/cancelamento da tela
  do Android encerram o estado (guarda contra toque duplo e
  sessão duplicada sobrevive a teto de animação e morte do
  processo); no painel, toast + barra nas Configurações até
  recarregar ou dar erro. Reduced motion e leitor de tela
  respeitados nos dois.

- Bloco 31: "sem conexão" na ação mesmo com o estado chegando.
  O flag DOWN do stream podia ficar velho (coletor morto por
  exceção num evento, janela de backoff) e a ação era recusada
  sem nem tentar o POST — o slider do vídeo parecia funcionar
  pelo otimista local. Agora ação tenta sempre (quem decide é a
  resposta do PC), só state de verdade levanta o flag p/
  "PC responde" (visível na barra; POST ok não mascara SSE morto)
  e o coletor de eventos reinicia sozinho após exceção, com
  backoff que só reseta após parse. Fila de toques: queda de rede
  descarta o enfileirado com rollback do otimista, aviso que não
  expira atrás de folha e undo só do dono; timeout decidido na
  execução e total de verdade (DOWN = 3 s; rota lenta só encurta
  o connect, sem "sem conexão" falso). Todas as folhas modais com
  teto de 92% da tela sem forçar altura (arrastar p/ cima enchia
  a tela quicando; lista cortava em paisagem). Testes locais com
  porta fixa (pool de 20 aprovadas, sem porta aleatória) p/ não
  pedir aprovação toda hora.

- Bloco 30: conexão do app, update do servidor e calendário.
  O SSE do app ia sem cookie de sessão (401 sempre; estado só
  pelo polling e ação recusada como "sem conexão") — agora toda
  chamada autenticada leva o cookie e falha de polling não abre
  janela longa recusando ação. Update supervisionado não deixa
  mais servidor órfão nem .old travado: marcador de handoff, o
  processo antigo relança o novo no mesmo modo e encerra sozinho
  (sem fechar manual/gerenciador de tarefas; servidor alheio
  nunca é adotado). Botões do modal de carregar semana no padrão
  compacto (app 48 dp, painel 34 px) e calendário com seleção de
  mês/ano tocando no título, no app e no painel.

- Bloco 29: aba Mais redesenhada no app (hero da sessão com
  PC/reunião/papel/perfil, configurações em linha destacada,
  reunião agrupada, grade 2×2 Lower/QR/Checklist/Ajuda,
  congregação com avatar e ativa destacada, ações de PC
  agrupadas; Mais desconectado no mesmo padrão) — mesmas
  funções/rotas, paleta intocada. Botões/pílulas ao lado de
  campo de texto na mesma caixa do campo (65 dp medidos, piso
  que cresce com a fonte) em semana, cântico, editor de mídia/
  parte/lower, QR e Mídias. Início no tablet em master-detail
  como Mídias (fluxo da reunião à esquerda, temporizador +
  lower thirds à direita, rolagem por painel; tablet estreito/
  janela dividida volta à lista única). Menus expansíveis sem
  flicker (abrir/fechar na mesma duração/curva, chevron girando
  em vez de trocar de ícone) e círculo voltar na mesma altura
  da pílula vizinha, inclusive em fonte grande.

- Bloco 28: UI/UX do app + QR pelo celular corrigido. Tela de
  conectar com card "Como funciona" (3 passos); ajuda/tutorial
  novo em accordion (conectar, operar, mídias/título/QR, partes/
  lower, temporizador, problemas), acessível da guia Mais e das
  configurações da tela inicial; menus expansíveis em accordion
  (abrir um fecha os outros) nas configurações inicial e do
  controle. QR acionado pelo app não ia ao overlay (nem o
  pré-definido): o app gravava o resource via POST /api/state,
  rota localhost-only — agora a ação "qr" carrega o resource no
  corpo e o servidor grava + exibe atomicamente, sem afrouxar
  a segurança da LAN.

- Bloco 27: fluidez do app (scroll/navegação sem engasgo):
  tick de relógio por domínio (timer/segmento/mídia) sem
  recompor folha vizinha nem duplicar escrita no mesmo segundo;
  callbacks das abas estáveis e paleta memoizada (aba não
  recompõe inteira por notice/SSE com estado igual); pôsteres
  com buckets de decode mais finos, cache síncrono sem flash
  de shimmer e reuso de bucket maior; preferência por maior
  taxa de atualização da tela (até 120 Hz) e sombra das
  superfícies glass mais leve, transparência mantida.

- Bloco 26: ícone do APK sem corte na máscara (arte adaptive de
  1,16× estourava a janela visível de 72dp/safe zone de 66dp;
  agora 0,80× = 52,8dp, canto dentro do raio da máscara
  redonda, foreground e monochrome);
  listas lazy com `contentType` (reuso de slots, dica atual de
  performance do Compose) e preview só-debug do ícone p/
  renderizar com a Android CLI (`android preview`) sem emulador.

- Bloco 25: seek ±10/15 s e slider sem dessincronizar (painel,
  overlay e app partem da posição viva/seek pendente extrapolado,
  nunca da amostra velha do heartbeat — o 2º toque rápido repetia
  o mesmo alvo absoluto e o +15 netava ~+10); título de mídia com
  a verdade do overlay (pré-selecionar outra mídia não apaga o
  título da imagem no ar no app, identidade do play é o item
  tocado, fonte que carrega depois refaz o fit sem cancelar a
  animação de entrada; com a imagem no ar ainda em sessão
  otimista e outra pré-selecionada, ocultar o título entra na
  fila p/ a sessão real em vez de postar sessão `preview-*`
  descartada em silêncio); cronômetro do app zera/ajusta no toque
  (otimista espelha o servidor, âncora junto); layouts com fonte
  grande (Minutos/Aplicar, −1m/+1m/Zerar e busca/Adicionar na
  mesma altura topo/base crescendo com a fonte; paisagem de
  Partes divide a largura real entre No ar e Anterior/Exibir/
  Próxima sem sobrepor nem quebrar os rótulos, e o No ar levantado
  sobe pela altura medida da barra de ação, não por offset fixo);
  download de atualização (desktop e Android) repete falha
  transitória até 3 tentativas com backoff, espera maior pelo
  1º byte/redirect do nightly.link e erro final classificado pela
  causa (DNS/conexão/timeout/TLS/HTTP/corpo cortado), com
  "conectando" indeterminado no app até o 1º chunk.

- Bloco 24: play só pelo app, sem painel/overlay abertos, não
  trava mais em "carregando": sem dono vivo/elegível (ou dono
  incapaz — autoplay bloqueado, elemento parado/morto) o
  servidor vira o relógio virtual da mídia, confirma a
  reprodução, mantém a âncora andando p/ app/painel/overlay
  seguirem e encerra na duração fechando a linha do tempo.
  Painel/overlay abrindo no meio assume da âncora congelada no
  handoff, sem reiniciar nem adiantar.

- Bloco 23: update do servidor Windows não faz mais rollback com
  "erro 0" (relançamento pós-update agora é `--server`, sem disputar
  o lock do supervisor antigo); título de mídia com comprimento
  como antes (segue o texto/grade até a margem direita) e só a
  altura limitada a metade da tela (sem parede); vídeo sem
  engasgo por flap de status/conexão (hold só antes da 1ª
  confirmação, seek com margem/cooldown, deadband maior), vídeo do
  celular nasce já na sessão otimista com URL direta; reiniciar
  reunião otimista no app; alinhamentos Adicionar/busca,
  Minutos/Aplicar e Anterior/Próxima sem quebra na paisagem.

- CI: testes de eleição de áudio serializados (flake de
  paralelismo nas listas globais derrubava o job Ubuntu).

- Título de mídia no overlay: comprimento como antes estava
  certo (seguir o texto ou grade cheia até a margem direita);
  metade da tela é só o teto de altura — descrição longa
  encolhe a fonte (legível em TV) p/ caber, sem cortar letras.

- Bloco 22: vídeo do app sincronizado com painel/overlay e
  parado sem servidor. Causas: a projeção só-ver apagava a
  âncora (`currentTime`/`duration`/`status`/`desiredPlaying`
  não iam no snapshot/SSE — miniplayer nascia em 0:00 e nunca
  confirmava reprodução), o player nascia na amostra crua do
  heartbeat (até ~5 s atrás + carga) e o join-seek do listener
  disparava em todo READY (seek fora do buffer = rebuffer =
  deriva de novo, recarregando só no celular). Agora a âncora
  vai completa p/ só-ver, o player nasce na posição
  extrapolada (`currentTime @ telemetryAt` até o `serverNow`),
  join-seek é único no loop de sync (histerese/cooldown/gate
  de buffer) e, com a conexão DOWN, o player pausa e a
  minutagem congela em vez de tocar até o fim sem servidor;
  ao voltar, re-sincroniza com join-seek único. Anterior/
  Próxima de Partes na mesma distância do No ar que Atualizar
  mídia/título, e campo Minutos + botão Aplicar na mesma
  altura.

- Cântico inicial do fim de semana no app: catálogo sem teto
  fixo de 160 (o oficial já passou disso) e o cântico escolhido
  aparece e toca na aba Mídias (antes só vivia em
  `openingSong`, sem id de biblioteca, e sumia da lista).

- Performance do app (lag das animações): inset medido das barras
  glass só publica quando a altura assenta (cada frame do
  `animateContentSize` do No ar/miniplayer recompunha a tela
  inteira via padding das listas), largura animada do No ar lida
  só na fase de layout, shimmer de pôster só na fase de desenho e
  pôster decodificado p/ o tamanho exibido (thumb a 1920 px
  ocupava o LRU inteiro e a grade rebaixava sem parar; tela cheia
  segue 1920). Zoom de mídia só na camada, sem recompor
  vídeo/controles por frame da pinça. Nenhuma animação ou
  qualidade removida.

- Bloco 20: sincronia do player de vídeo do app com painel/overlay.
  Causa medida: a âncora do app extrapolava a posição durante o
  loading do overlay (servidor marca playing já no comando; o
  painel só extrapola com status "playing") e nascia adiantada
  pelo tempo de carga (+400 ms permanentes na simulação), e o
  ExoPlayer só buscava com deriva > 1,5 s e corrigia no máximo
  5% na velocidade (~20 s p/ convergir o buffer inicial, até
  1,4 s fora). Agora: âncora igual ao painel (só com reprodução
  confirmada, tolerância 150 ms, amostra envelhecida até o
  relógio do servidor na recepção), telemetria do dono carrega o
  instante de amostragem (`sampledAt`, clamp de relógio torto no
  servidor) em vez de carimbar a recepção do POST, e o player
  busca com deriva > 600 ms (limiar do seguidor no painel, com
  histerese/cooldown anti-loop), join-seek ao ficar pronto e ao
  confirmar a reprodução, velocidade 3–8% quantizada e posição
  exata pausado. Capa acompanha o preset de fonte como as outras
  cenas: o layout cede espaço conforme a escala cresce (coluna de
  texto maior, arte/padding/gap menores) em vez de o fit encolher
  o texto de volta — mudar o preset mudava tudo menos a capa;
  medido nos 5 presets, data 70→122 px sem shrink, overlay e
  prévia do painel. Player segura na posição durante o loading do
  overlay (não toca adiantado p/ voltar no join-seek; solta após
  6 s sem dono confirmar), painel dono reporta "loading" igual ao
  overlay e o clamp do `sampledAt` ficou estreito (relógio torto
  não desloca os seguidores). Timeline: reiniciar ou carregar
  semana pré-seleciona o temporizador (servidor já mandava
  `selectedItemId`, o app não lia; reset re-seleciona no
  servidor). Notificação segue a etapa da timeline e o sentido
  (temporizador regressivo × cronômetro, relógio sem ação de
  timer), com Pausar/Retomar/Iniciar temporizador coerentes.
  Switch único no app todo (texto centrado na vertical com o
  switch, TalkBack mesclado). Botões lado a lado simétricos
  (transporte, CRUD de mídias, salvar cântico). Calendário de
  semana nativo igual ao painel/remote no lugar do DatePicker do
  Android: mês, número da semana, semana escolhida tingida, hoje
  em anel, Celebração/assembleia/congresso/visita com ponto no
  dia, tinta na semana e legenda. Pílulas sem caixa sólida atrás
  do texto: nav/rail selecionado é cor forte + negrito + traço
  (padrão Instagram/YouTube), topo rente ao texto e No ar sempre
  pílula arredondada. "Sessão ativa neste aparelho" não espreme
  mais na vertical na tela inicial (FlowRow: desce inteiro p/
  linha de baixo sem espaço, retrato/paisagem). Título da imagem
  no overlay nasce já no tamanho final da fonte escolhida: fit
  antes do 1º frame (pré-clipado) e estável por assinatura, sem
  nascer grande e encolher durante a animação.

- Bloco 19: pílulas glass com alpha único 0,88 (fonte grande 0,93,
  reduzir transparência = opaco) em nav/No ar/ações/tela cheia;
  tablet com No ar e ações na mesma linha inferior (celular retrato
  simples: ações acima do No ar, acima da nav), No ar expandido só
  com algo no ar e bolha/pílula animada sem nada. Vídeo do app:
  pôster do servidor (inclusive JW/lank) até o 1º frame, carga e
  sincronia pela âncora do servidor (amostra envelhecida p/ o
  serverNow, sem reancorar p/ trás, velocidade com deadband),
  tela cheia com controles, título já na 1ª exibição da imagem,
  slider de volume; bateria/RAM sem capar qualidade. Tempos exatos
  iguais ao servidor/painel com ressync de offset a cada 30 s
  (melhor amostra expira, salto p/ trás exige 2 amostras).
  Update conferido no painel e no app Rust (force na checagem
  interna); barra do Slint com restart do servidor. Fonte:
  presets deslocados um degrau (grande de ontem = normal de hoje,
  migração v9→v10 preservando o tamanho absoluto salvo) no painel,
  overlay e capa/texto do ano com escala própria.

- Bloco 18: miniplayer Android migrado p/ Media3 ExoPlayer (padrão
  Google/YouTube/Samsung: uma instância por sessão, poster até o 1º
  frame, cookie de sessão no /cache, erro cai no poster sem fechar
  o app, pausa fora de tela, release no dispose) — vídeo local sem
  cookie tomava 401 no VideoView legado. Watchdog no servidor:
  playing órfão sem telemetria expira e destrava trocar de semana
  sem reiniciar. Cronômetro/temporizador sincronizados pelo
  relógio do servidor (serverNow no snapshot + offset aprendido +
  startedAt exato; fim do atraso de 1–2 s), zerar nos dois modos.
  Desativar trava biométrica exige digital/PIN. No ar retraído em
  pílula sem nada no ar, expande animado; Exibir/Exibir título
  colados no No ar e, deitado, cantos esquerdo/direito com rail.
  Paridade: ritmo/comentários e partes do QR nas configurações do
  app, recuperar mídia oficial indisponível.

- Nav Android sem fundo sólido atrás em nenhuma aba, superior e
  inferior: topo virou overlay (só voltar redondo + pílula flutuando,
  conteúdo rola atrás, inset medido nas listas), Exibir/Exibir
  título (Mídias) e Anterior/Atualizar/Próxima (Partes) perderam o
  container/faixa e flutuam sobre a lista, banner offline virou
  pílula com margem e controles de tela cheia (mídia/miniplayer)
  viraram pílulas. Selos Prévia/conexão/somente leitura dentro da
  nav superior, sem fileira extra nem selo Enviando.
- Troca de seção em um toque: removido o defer de frame
  (delay 16 ms fazia o 1º toque parecer perdido na prévia, o 2º
  "funcionava") e o consumeTouches do pai das barras (consumia
  down/move e podia cancelar o toque filho); conteúdo troca no
  mesmo toque, com teste de relógio pausado.
- Alpha Android sem secrets: o app aceita o artifact
  `meetingpanel-android-debug-signed` da run verde da main como
  Alpha **de teste** (chave pública, rotulado não oficial; oficial
  `meetingpanel-android-latest` continua vencendo quando existe),
  com digest SHA-256 e mesma assinatura conferidos. App Windows do
  servidor: trocar de canal já verifica nele, igual ao painel.

- Bloco 16 (backend/web): parte custom criada/editada/excluída
  durante a reunião entra no schedule/ritmo da timeline na hora
  (inserção sobre segmento contando igual parte oficial, tempo
  planejado na conta, posição após o estudo e antes dos comentários
  finais/cântico final; excluir a parte contando não deixa segmento
  órfão). `/api/video` ganha a deduplicação `commandId`/
  `Idempotency-Key` + ack compacto das outras rotas operacionais
  (retry não reinicia a mídia nem sobe `commandRevision` de novo;
  sem id, resposta legada crua intacta; telemetria fora, como
  antes). Âncora de posição da mídia como fonte de verdade do
  servidor: `currentTime` @ `telemetryAt` carimbado em
  play/seek/pause/resume/sync (pause congela na posição
  interpolada, seek não pula +idade da amostra), `serverNow` no ack
  e no evento SSE `video`, e painel/remote/overlay interpolando em
  tempo do servidor pelo offset aprendido — remote web passou a
  aplicar o evento `video` (posição congelava no teto de 6 s).
- Bloco 16 (Android): tick isolado sem recompor a tela (folhas 1×/s),
  QR mais leve (recorte central + amostragem, QR invertido) com
  dedupe por janela/reset ao sair do quadro, inset medido das barras
  glass, miniplayer com zoom no ponto tocado e gestos num dono só, e
  matriz 320dp/fonte grande (ações em 2 colunas, nav só ícone com
  TalkBack, barras quase sólidas em fonte ≥1,5×).

- Bloco 15 (backend/web/Android): ack de comando em 2 camadas
  HTTP+SSE — `commandId`/`Idempotency-Key` aplica uma vez (TTL 10 min),
  resposta com `revision` monotônica e ack compacto opcional
  (`applied`, sem o estado inteiro; snapshot completo segue pelo SSE
  na mesma revision), sem migrar para WebSocket; painel/remote mandam
  set-state absoluto (lower third `set`, sem toggle) e o painel não
  faz mais o round trip separado de parar o vídeo antes da ação.
  Timeline: ocultar parte auto-seleciona a próxima no backend e
  mostrar a próxima avança sem esperar o tempo acabar; parte inserida
  pelo card de partes pausa o segmento + cronômetro do cartão e, ao
  ocultar, volta à mesma parte retomando a contagem. Android:
  otimista + coalescência só de ações absolutas, tick sem recompor a
  tela, miniplayer mudo sincronizado em todas as abas.

- Bloco 14 (reunião + app, teste real do Andrey): timeline auto
  seleciona a próxima parte ao mostrar/ocultar, com confirmação ao
  passar para a próxima (estudo bíblico igual às outras partes);
  título de mídia com descrição mais legível que o rótulo "em
  exibição"; 5 tamanhos de fonte no painel e no overlay. Android:
  leitura de QR corrigida e rótulo ao abrir pela câmera; canais de
  atualização Estável/Teste/Alpha no app e aviso automático (toast)
  no app e no painel, verificação ao abrir, periódica e manual;
  configurações distribuídas (painel + app) e em inglês no idioma do
  app; transparência das barras superior/inferior corrigida e sem
  gradiente preto no modo claro; lag de navegação/ações reduzido;
  timers, tempo e volume de mídia sincronizados (card, barra, linha
  do tempo e partes, com tempo decorrido); preview de mídia em tela
  cheia igual ao painel; computadores salvos legível.
- Overlay: sem semana carregada (`meeting=null`) a saída não apaga mais
  — capa, lower thirds, temporizador, QR e mídia continuam no ar
  (antes `render()` retornava antes de `renderSpeakers` e escondia
  tudo); capa/parte da semana anterior são limpas, nunca ficam stale.
- Android bloco 13 (gaps do bloco 12): botão Próxima deixa no Início e
  na Timeline (preparar × pôr no ar, alvo nomeado, última parte
  desabilita); seleção da timeline com um só pré-selecionado (toque só
  seleciona, segurar confirma; comentários iniciam só o timer, cântico
  não vira capa); temporizador guiado oferece agora × programado para
  zerar no horário da reunião e mostra o agendamento no rótulo; toque
  no card de lower third não alterna mais (só o botão Exibir/Ocultar,
  segurar edita); descrições das configurações ao vivo corrigidas
  (antes reusavam textos errados); fases ready/paused com rótulo
  PT/EN no guiado e na timeline (preparado/pausado, não "contando").

- Android bloco 12 (auditoria 1:1): acionamento rápido todo com
  ícone e estado acessível; lower thirds com seleção LT 1–4 fora dos
  cards + Exibir selecionadas e largura seguir tamanho × grade cheia
  (tela cheia) no app, liberada p/ quem opera; botão avançar cobre
  temporizador/comentários iniciais/finais com tempo e alvo igual ao
  rótulo; temporizador rápido mostra o modo selecionado e o card
  ganhou Exibir/Ocultar; sequência do exemplo corrigida (estudo →
  comentários finais → cântico final); configurações em inglês no
  idioma do app; apertar e segurar mídia abre preview maior.

- Correção CI #163: barra "No ar" some nas abas Mídias/Partes no
  celular (evita 3 barras empilhadas; tablet mantém) e teste de
  endereço inválido abre a revelação progressiva do endereço manual.

- Bloco 11: quem opera pelo celular pode usar `/api/settings`
  (só allowlist de chaves ao vivo: QR personalizado, capa, próxima
  deixa, timeline), `/api/program` (editar partes) e
  `/api/meeting-type`; só-ver continua barrado, CSRF/auth mantidos e
  chaves de sistema (LAN, OBS, autostart, update, cache, idioma,
  reset) seguem só no PC.

- Android bloco 10: porte das melhorias do Google AI Studio sobre a
  nossa base (modularização das telas, contraste WCAG automático da
  paleta viva, timer fiel por modo com numerais tabulares, lower no
  Início com prévia, gerenciador de QR com prévia gráfica, filtros de
  mídia, 705 textos PT/EN, fontes Noto do sistema), corrigindo os erros
  dele: assinatura estável mantida, ML Kit via Play Services (APK
  ~3,2 MB, não 24 MB), Rust atual intacto, exclusão de QR com
  confirmação e barra "No ar" persistente em todas as abas.

- Android bloco 9: UI/UX mais painel/Android (botões, animações,
  espaçamento, nada tampando conteúdo), ícone adaptativo maior na
  safe zone (Samsung/One UI) e assinatura de teste estável: build
  novo atualiza por cima sem desinstalar (transição: desinstala uma
  última vez; chave definitiva segue a do Andrey).

- Android bloco 8: app nativo todo em português e inglês (strings
  completas PT/EN, seletor de idioma no app seguindo o painel).
  Correção: leitor de QR não fecha mais o app ao abrir.
- Android bloco 7: inglês completo nas strings nativas, lower thirds
  em lote 1-4 com layout, QR com zoom e colar link, selo de ritmo e
  reiniciar, temporizador custom/programado/overtime, Desfazer e
  barras flutuantes glass (topo transparente, voltar redondo estilo
  Instagram, bottom pílula Astryx/Muse, rail tablet flutuante).
- Android: APK instalável sem secrets (assinado com a chave debug
  padrão, artifact `meetingpanel-android-debug-signed`; com secrets,
  a chave definitiva e o Alpha não mudam) e enxuto de 24,7 MB pra
  ~3,5 MB: ML Kit de QR via Play Services (modelo baixado pelo
  sistema, fora do APK) em vez de embutido.
- Janela nativa com barra de título própria e transparente estilo
  apps modernos/Microsoft: logo + nome, minimizar/maximizar/fechar
  rentes ao canto (fechar no vinho da paleta), arrastar, duplo clique
  maximiza, aviso único de fechar-para-bandeja, tokens Astryx.
- Remote web em paridade com o painel: toque só seleciona (Exibir/
  Atualizar/Ocultar contextuais, segurar abre ações), visão geral e
  Detalhes em modal com busca, material de leitura, temporizador
  programado, selo de ritmo, checklist de prontidão.
- Remote Android 100% nativo (Kotlin/Compose): telas Início guiado/
  Timeline/Mídias/Partes/Mais sem WebView (`/remote` só reserva),
  visual do painel/remote, Atualizar sempre visível, preview de
  mídia 16:9 fiel ao remote, apertar e segurar com folha de ações,
  animações sem bounce, tablet com rail lateral, timer na
  notificação, sessão/papel revalidados e QR/deep link de
  pareamento. Quem opera troca de congregação pelo celular
  (`POST /api/profiles/switch` só-trocar; criar/editar/excluir
  seguem só no PC). Self-update Estável/Teste/Alpha com SHA-256.
  Compilado e testado local (55 testes); prova final é o CI do
  commit e o teste no celular.
- Android operar 1:1 com o /remote: escolher semana/data com
  semanas atípicas marcadas e confirmações, cântico inicial do fim
  de semana, mídia adicionar/editar/excluir (oficial vira cópia,
  excluir a cópia volta o original), visão geral agrupada com busca,
  selos no cabeçalho, nav glass e tablet master-detail em Mídias.
- Paleta viva da publicação/semana também no /remote e no app
  Android nativo (mesmas cores que atualizam no painel, claro e
  escuro), busca em mídias/partes no app e checklist pré-reunião
  nativo (`/api/preflight`).
- Android enxuto sem quebrar função: ML Kit de QR volta via Play
  Services (modelo fora do APK, módulo pedido na tela do QR com
  aviso se indisponível — nunca quebra em silêncio), recursos só
  PT/EN, ABIs arm64/armv7 e PNG otimizado. Contraste do tema
  escuro e timeline proporcional ajustados.

- Barra de mídia: o laranja agora começa e termina exatamente nos
  mesmos pontos da trilha cinza (reduzida e maximizada). A trilha
  nativa do slider pintava de ponta a ponta porque a regra que a
  desligava juntava pseudos -webkit-/-moz- na mesma lista e era
  inválida; regras separadas, provado pixel a pixel.
- Troca de semana/reunião e abertura do painel ganham skeleton no
  padrão Astryx só no conteúdo que muda (resumo, timeline, programa
  e mídias, com formas de texto e botão); nav/topbar e barra da
  semana ficam reais e funcionais. Um anúncio educado no leitor de
  tela, claro/escuro/mobile, sem bounce.

- Overlay duplicado deixa de passar como pronto: com 2+ overlays
  conectados (OBS + aba do navegador, por exemplo) o checklist marca
  atenção — o som sai só pelo primeiro, feche o do navegador — e o
  chip do painel nomeia "Som: overlay (N conectados)". A eleição do
  dono do áudio não muda. PT/EN.
- Remote avisa 15 min antes de a permissão de operar expirar (uma
  vez, toast educado PT/EN, com o caminho: parear de novo pelo QR) —
  antes expirava em silêncio no meio da reunião; o horário "até" da
  permissão também estava errado (segundos lidos como ms) e foi
  corrigido. (Na época sem renovação deslizante; ela entrou no
  bloco 36 com teto absoluto de 30 dias do pareamento.) Tela do celular fica acesa com Wake Lock
  opcional/silencioso (primeiro toque + voltar à aba; indisponível no
  HTTP de alguns navegadores, sem quebrar nada) e o mini-stage não
  anuncia mais o temporizador a cada segundo no leitor de tela.

- Checklist pré-reunião completo em inglês: todos os checks (dados
  da reunião, mídias oficiais, fonte/cache, oradores, servidor,
  rede/celular com alternativas do Plano B) e os itens por mídia
  agora carregam `labelKey`/`detailKey`/`detailParams` do servidor,
  como OBS/overlay já faziam — o PT segue só como fallback. Diálogo,
  folha de impressão e export .txt usam os mesmos helpers, então
  nenhum caminho vaza português na interface EN; o "Fechar
  checklist" do diálogo também ganhou tradução. Teste Rust garante
  que toda chave emitida existe nos catálogos PT e EN.

- Remote ganha transporte da mídia no ar (1:1 com o mini-player do
  painel): retroceder 10 s, avançar 15 s, slider de posição com
  tempo e slider de volume, com o dono do áudio nomeado ("Som pelo
  overlay (OBS)"/"Som pelo painel"). Só aparece com vídeo no ar
  para quem pode operar — imagem não mostra, e somente-leitura não
  controla nem vê posição/volume inventados (a projeção só-ver nem
  traz esses dados). Seek/volume levam o `sessionId` do toque: se a
  mídia trocar na fila, o servidor ignora em vez de mexer na nova.
  Alvos de 44 px, teclado (setas = 5 s) e `aria-valuetext` sem
  tagarelar a cada telemetria; PT/EN. Teste em
  `remote-presentation`.

- Acessibilidade do toast/foco: toast do painel não pula mais de
  canto com diálogo aberto (mesmo canto, acima da barra de mídia);
  o `blur()` pós-clique foi adiado pra não quebrar o retorno de foco
  dos modais; detalhe de progresso (%/ETA) não tagarela no leitor de
  tela; no remote, sucesso/info usa `role=status` (só erro
  interrompe) e modal abre focando o primeiro campo/título (nunca o
  X), devolvendo o foco a quem abriu. Teste `media-show-sync`
  alinhado à geometria real do toast, ao heartbeat de telemetria de
  5 s (NET-01) e ao seek do dono do áudio.

- Checklist pré-reunião diz a verdade: item do OBS usa o estado real
  do obs-websocket (desligado = opcional, ligado sem conectar =
  atenção com o erro, conectado = pronto com a cena) e novo item do
  overlay (conectado = pronto, som pelo overlay; ausente = atenção,
  som pelo painel), com labels PT/EN. Chip discreto "Som:
  overlay/painel" na barra de mídia do painel. Automação armada
  (capa pendente / preparar próxima parte) agora aparece em faixa
  discreta no painel e no remote — "A seguir automático: … ·
  Cancelar" — e cancelar não toca o segmento em andamento nem o
  que está no ar. Testes defasados alinhados ao modal de Detalhes,
  às cenas do remote em 3 linhas e ao passo guiado (design-ui,
  editor-ux, remote-presentation), com tradução EN das cenas de
  capa/texto do ano no remote.

- Varredura do painel (foco principal; app nativo só manutenção):
  exclusão automática ao salvar configurações agora avisa no
  histórico de notificações como nos outros caminhos; áudio com dono
  único também entre dois painéis (eleição por página, igual ao
  overlay); rotação automática de material age na parte no ar, nunca
  na só selecionada; repetir segmento já concluído não infla
  planejado/real do relatório; histórico pede confirmação pra
  excluir e não arquiva temporizador/placeholder; semana atípica
  avisa ao selecionar por ano/semana e no remote; temporizador do
  remote sempre parte do valor configurado; lower thirds adaptam
  tamanho com escala suave e pisos de leitura pra TV; contraste
  dourado/timeline AA, toast legível sempre no mesmo canto,
  forced-colors, alvos de toque 44px, inputs do remote sem zoom no
  iOS; tick de ritmo adaptativo (ocioso/oculto quase zero), aviso de
  assembleia A/B ambígua e copiar diagnóstico com fallback.
  Temporizador: card só vira plano pré-reunião antes da reunião
  (uso no meio não contamina a próxima; remote marca explicit como
  o painel e o segmento sincroniza na hora); lower third vazia
  nunca vai ao ar e ocultar LT não para a mídia; comentários
  finais no remote destravam do estudo como no painel; carregar
  outra semana no meio da reunião pede confirmação (painel/remote).

- Falha induzida + desempenho local (`tests/fault-injection.cjs`,
  `tests/perf-local.cjs`, `docs/FAULT-INJECTION.md`): kill -9 no meio
  do timer e dentro do debounce, upstream 500 (proxy local), escrita
  falhando e disco cheio em tmpfs, salto de relógio por unit test.
  A primeira rodada pegou bug real: com o disco cheio, o `state.json`
  era truncado silenciosamente (escrita buffered do tokio sem
  `flush` antes do rename) — corrigido com flush, conferência de
  tamanho do tmp e remoção do parcial em erro.

- Bloco pré-2.8 da revisão externa (docs/CLAUDE-REVIEW-ANALYSIS.md):
  CSRF nas rotas de operação, persistência write-behind com `.bak`,
  tick/telemetria sem tráfego por segundo ocioso, limite de corpo por
  rota, `/cache` só mídia, contraste do erro do pareamento no escuro
  (2,0:1 → 7,8:1) com pacote de acessibilidade do pair (alerta,
  idioma sem recarregar, foco visível, alvos ≥44 px, erro de rede
  traduzido, token fora da URL), overlay sem `aria-live` e `alt`
  PT/EN, `PRIVACY.md`, checklist de release, README honesto sobre
  PWA na LAN HTTP e miudezas de segurança (sha2, poda/teto de
  aparelhos, guid único CSPRNG, rota DELETE na tabela, Origin
  estrito, 429 JSON, frame-ancestors fora de painel/overlay).

- **Janela nativa Slint é o padrão do exe** (feature `native` no
  build padrão/CI/release): abrir o exe mostra a janela nativa, sem
  WebView2 (~150 MB medidos no PC do operador viram só servidor +
  janela software). WebView antiga só com `--webview` explícito;
  `--server`/`--supervisor` e Linux sem display seguem headless;
  autostart nasce na bandeja. Supervisor headless atrás de
  `--supervisor` e janela nativa (também `--native`):
  status, abrir painel/overlay, reiniciar servidor, bandeja, Sobre com
  atribuição Slint. Visual no padrão do ui-kit web `/app` (mesma
  paleta, cards, raios, ícones e estados), tema claro/escuro por
  aparelho (sistema/claro/escuro, persistido). Paridade total do
  `/app` (Início/Parear/Servidor/Mais) e rodada de UX: responsivo de
  verdade (rail lateral no largo/maximizado, largura máxima legível,
  tab bar no estreito), cache/clientes no Início, card Espaço e
  Backup (liberar espaço, backup rápido, copiar diagnósticos, abrir
  pastas), testar OBS, confirmações bonitas pra reiniciar/encerrar/
  revogar/liberar, toast de feedback e atalhos Ctrl+1-4/Ctrl+R/F5/Esc.
  Painel/overlay/remote web intactos. Detalhe e limites em
  `docs/APP-RUST-PLAN.md`.
- Alpha não prende mais em build velho: "Verificar atualização"
  revalida no GitHub na hora (antes o cache de 5 min/limite de
  consultas servia a lista antiga em silêncio e dizia "já está no
  mais recente" mesmo com run nova verde); resposta guardada agora
  avisa que não conseguiu confirmar, e a identidade do Alpha é
  run+commit, nunca a versão (2.8.0 igual em vários builds).
- Janela nativa ganha a aba **Reunião** (Fase 2 parcial): status ao
  vivo da timeline/parte atual e da próxima, exibir parte
  selecionada, preparar/pôr próxima parte, capa/ocultar e
  temporizador, pela mesma API local, com confirmações; lower
  thirds/mídias/configurações seguem no painel web.

## v2.7.0 (publicada)

- Rodada 7: capa↔texto suave sem bounce, lower da barra até a direita
  sem cortar letras, título de imagem em destaque, barra de mídia baixa,
  progresso alinhado, scroll preservado, notificação consistente,
  timeline adaptativa.
- Rodada 6: lower crescendo esquerda→direita sincronizada e adaptativa,
  texto do ano branco em loop com a capa sem logo, transições de
  cena/mídia esmaecendo, painel harmônico (notificação, botões,
  timeline baixa), temporizador 5 min, sem sliders/ensaio.
- Rodada 5: temporizador inicial 5 min, estados reais na timeline,
  comentários no ritmo com absorção dos finais, cena Texto do Ano
  (capa ~10s → texto, configurável, ações rápidas painel/remote),
  animação sem camada branca, checklist coerente, Discurso Público,
  revisão UI/UX aplicada (toast, alvos, raio, skeleton).
- Rodada 4 do teste real: áudio com dono único eleito (painel só sem
  overlay, overlay entra na mesma minutagem), setas só selecionam e
  Exibir vira Atualizar em mídia/parte, comentários iniciais automáticos
  ao fim do cântico, finais só após o estudo, pontilhado de
  pré-selecionado, detalhes em modal, lower com descrição mais baixa e
  sombra crescendo, remote com fluxo guiado.
- Rodada 3 do teste real: régua na cor da apostila/seção sem passar
  dos textos, lower em CSS puro (sem branca intermitente), grade cheia
  em qualquer resolução sem cortar letras, ícones de seção com
  fallback verificado, linha do cabeçalho até a margem; cronômetro
  sincronizado card×timeline, clique duplo põe no ar com confirmação,
  próxima parte automática, comentários finais clicáveis, multiview
  desligado em largura toda, setinha troca exibição sem contabilizar;
  relatório com busca ao vivo da cópia local, visão geral em modal.
- Rodada 2 do teste real: dock na ordem visual dos cards, setinha sem
  cobrir conteúdo, botões Reunião/Relatório agrupados, detalhes no
  estilo Mostrar mídias em todos os cards; lower sem piscar no fim da
  animação, largura content/grade cheia p/ 1–4 lower thirds e título
  de mídia (configurável), régua proporcional ao texto; etapa
  cronômetro opcional antes do cântico com auto no horário do hub ou
  manual, comentários finais só manuais, botão genérico do fluxo;
  relatório conta baixado na qualidade máxima real como local; remote
  com long-press, linha do tempo e cronômetro editável.
- Rodada de correções do teste real: atualização automática com cache
  ETag/backoff (fim do 403 rate limit em todos os canais) e confirmação
  do Alpha no modal padrão; lower thirds não ficam mais brancas vazias
  ao fim da animação e textos do overlay maiores p/ TV 50–70" a
  10–20 m; barra Exibir/Exibir título dentro do card em qualquer
  descrição/largura, Detalhes em modal, atalhos laterais colorem o card
  na tela; congresso/assembleia só marcam data confirmada (sem varrer o
  estado); vídeo baixado vence o online também na prévia; timeline
  começa no cântico (overlay → cronômetro de 5 min) e comentários
  finais de 3 min após o estudo bíblico, configuráveis como os iniciais.
- Overlay: lower thirds e título de mídia com nova coreografia — barra
  colorida surge do meio para as pontas, card revela da esquerda para a
  direita a partir da barra, texto em cascata e saída pelo caminho
  contrário. Largura conforme o conteúdo: uma ativa (ou o título de
  foto/vídeo) estende até a margem direita se o texto for grande; com
  duas ou mais, cada uma respeita sua coluna. Réguas das cenas (capa,
  parte, QR, timer) crescem do meio para as pontas.

- Correções dos críticos (engenharia + design): marcador de build
  validado contra o binário e gravado antes da troca (falha recusa),
  backup pré-teste validado/rotacionado e arquivado ao voltar ao
  estável, verificar atualização salva o canal do rascunho antes,
  warm de link JW com TTL/chave idioma+qualidade/cooldown, âncoras de
  relógio só em loopback, prévia pausada busca o frame, editor de
  perfil sem corrida de fechamento; Mostrar mídias com ação primária
  única (barra flutuante; toggles viram indicadores) no painel e no
  remote sem empilhar 3 barras, toast de semana atípica único
  (aviso só na Celebração) sem cobrir o calendário, modelo de
  controle único painel/remote, calendário com um destaque e legenda,
  confirmação ao escolher Alpha e settings estreita com fade nas
  abas e affordance de rolagem no rodapé.

- Três canais de atualização (Configurações → Geral): Estável
  (recomendado), Teste (dev, pre-releases) e Alpha (mais novo, instável —
  artefato da run verde mais nova da main via nightly.link, SHA-256
  conferido contra o digest da API do GitHub, sem token embutido).
  Check mostra fonte/versão/data/run/commit/tamanho antes de instalar,
  vazios distintos por canal (sem pre-release, diz a estável atual e
  aponta o Alpha), backup antes do primeiro apply não-estável sem
  sobrescrever depois, e volta ao estável sempre oferecida a quem está
  em Teste/Alpha. Identidade do build (`buildSha`/`buildRunId`) no
  `/api/health`.

- Cânticos: tempo conta na linha do tempo desde o play (inclusive
  inserido manualmente), último cântico encerra a reunião, inicial
  não duplica, nomenclatura padrão "Cântico N. Nome" e, no fim de
  semana, o cântico inicial informado vence o primeiro da Sentinela.
- Mídias: prévia sincronizada com o overlay, imagem da primeira
  parte aparece, trocar de semana atualiza Mostrar mídias, vídeo
  resolve a versão sem legenda (a da apostila), mídia oficial
  compartilhada entre congregações e playlist/modificada só da dona,
  aviso antes de exclusões (inclusive cache/limpeza).
- Mobile/app quase 1:1 pra quem pode operar: Mostrar mídias igual ao
  painel (título visível/oculto), lower thirds editáveis, escolher
  cântico inicial e semana; modais com hierarquia tipográfica única;
  semanas atípicas marcadas no calendário (assembleia, congresso,
  Celebração, visita do viajante) com legenda.
- Mostrar mídias com barra flutuante (Exibir / Exibir título, título
  só para imagens) e prévia visual da mídia selecionada no painel e
  no remote; clique duplo na prévia exibe no OBS e na visão geral não
  pisca o card. Sincronização: painel, overlay e remote viram o
  segundo juntos (tick alinhado à virada, inclusive modo relógio),
  telemetria do vídeo a 250 ms com prévia corrigindo o desvio sem
  seek, link de vídeo JW (lank) resolve já na seleção e o overlay
  não reconstrói QR/i18n a cada revisão.
- Datas automáticas via hub (assembleia/Celebração/congresso) com
  origem nas configurações, edição com confirmação, aviso quando não
  acha no site, atualização periódica e indicação some após passar;
  catálogo WOL atualiza na inicialização; erro de formato ao pôr
  data do hub corrigido, com tela de confirmação visível.

## v2.6.0 (publicada)

- Barra superior no modelo TopNav/TopNavMenu do Astryx (adaptado):
  altura única, marca + nome do produto sempre visíveis em tamanho
  de barra (antes o nome era título gigante no desktop e sumia no
  celular), grupos com divisor (perfil | conexão+VIVO |
  busca/configurações/Mais), controles ghost da mesma altura e
  histórico (com o contador no botão), tema e guia no menu **Mais**.
  Em janela estreita/dock/zoom (≤599px) perfil, busca e
  configurações entram no Mais e ficam nome, conexão só ponto com
  o estado no nome acessível, VIVO e Mais em uma linha; alvos de
  44px no toque e nada ao vivo escondido. No remote, os selos do
  topo cabem numa linha no celular com reticências de verdade; no
  app, o botão de menu não sai mais da tela em 320px e os selos de
  perfil e ENSAIO/no ar aparecem de verdade.
- Tamanho da fonte configurável e escala de celular de verdade:
  Pequena/Padrão/Grande no painel (Configurações › Geral, aplicada
  na hora, vale também para os diálogos — substitui a antiga
  "escala do painel" em zoom) e por aparelho no remote/app (menu
  superior e aba Mais, independente do PC). No celular, letras e
  cards encolhem proporcionalmente (corpo 15px, padding e gaps
  menores, cabeçalho compacto) em vez de desktop espremido; alvos
  de toque continuam ≥44px em qualquer tamanho de fonte.

- Remote praticamente 1:1 com o painel: cenas Capa/Parte/Ocultar
  (+ Cronômetro/QR) com estado ativo preenchido e mini-prévia do que
  está no ar (ensaio rotulado como ensaio, nunca "no ar"), dock de
  uma mão com ícones, estado e próxima parte nomeada, selecionada
  diferente de no ar nas Partes, Anterior só prepara (nova ação
  `select` no servidor), fila de toques sem descarte silencioso
  (timeout, pendente no botão, ±1 min agrupado) e Desfazer por 6 s
  nas ações de cena. Erro de apresentação não para mais o
  cântico/vídeo (validação antes de qualquer mutação; parte
  inexistente é recusada) e o painel não ressuscita capa/lower
  third ocultado pelo celular (patch-only, fila única, sem toast
  de sucesso falso).

- Canal de teste (dev) do self-update, desligado por padrão:
  Configurações → Atualização do programa → Canal de atualização.
  Ligado, o programa enxerga pre-releases `vX.Y.Z-dev.N` do GitHub e
  escolhe a maior por SemVer completo (2.5.0 < 2.6.0-dev.1 < 2.6.0);
  desligado, comportamento estável de sempre. Antes da primeira
  versão de teste ele guarda um backup
  (`storage/runtime/pre-dev-backup.json`) e recusa atualizar se não
  conseguir; digest SHA-256, health-check e rollback valem igual.
  Voltar ao estável é sempre possível: escolher Estável oferece a
  versão estável mais recente mesmo sendo número menor.
- Histórico de reuniões por perfil: ao terminar uma reunião, o
  relatório (data, planejado × real, parte a parte) é arquivado
  sozinho no perfil ativo — guardado só neste computador, nunca
  aparece para aparelho só-ver. Botão "Histórico de reuniões" na
  linha do tempo (também no Ctrl+K): ver, exportar .txt, excluir um
  registro ou apagar o histórico do perfil. Retenção: até 104
  reuniões por perfil. Ensaio não arquiva. O backup leva o histórico.
- Exportar/importar perfil de congregação: no seletor de perfis,
  "Exportar perfil" baixa um arquivo com identidade e datas (sem
  senhas nem sessões) para levar a outro PC; "Importar perfil"
  valida o arquivo e, se já houver perfil da mesma congregação, só
  substitui com confirmação (com reunião ao vivo no perfil ativo,
  confirmação extra).
- Stack da janela/bandeja atualizada (tray-icon 0.28, tao 0.38,
  wry 0.58): saíram os avisos antigos de glib/proc-macro-error do
  lock (409 → 392 pacotes). Só afeta o Windows; conferir menu da
  bandeja/restaurar no primeiro uso.

- Leitor de tela: o ritmo da reunião anuncia só a mudança de faixa
  (no ritmo/atenção/crítico), sem falar a cada segundo; o cronômetro
  não interrompe; todos os diálogos têm nome (e descrição nas
  confirmações) e abrem focados no primeiro campo, não no X; cânticos
  funcionam como grupo de opções com setas; “no ar” é anunciado uma
  vez; toasts não repetem progresso; busca (Ctrl+K) e busca de
  congregação anunciam quantos resultados há; alças de arrastar/
  redimensionar dizem o nome da seção; link “Ir para o ritmo da reunião” no
  primeiro Tab e a barra de seções foca o título ao navegar por
  teclado.
- Imprimir e exportar: botões “Imprimir relatório e checklist” e “Exportar .txt”
  na linha do tempo e no rodapé do checklist (também no Ctrl+K). A
  folha impressa (A4, sempre clara, mesmo no tema escuro) traz a
  tabela do relatório — parte, planejado, real, diferença com sinal e
  estado — e o checklist conferido na hora; o .txt junta relatório e
  checklist. Se a impressão não abrir na janela do programa, o .txt é
  a alternativa.

- Iniciar com o sistema (opt-in, desligado por padrão): botão na tela do
  servidor (Servidor → Iniciar com o sistema) grava a entrada de
  inicialização do Windows/Linux: no Windows abre só na bandeja, sem
  janela nem navegador; no Linux o servidor abre em segundo plano, sem
  janela (reabra executando o programa de novo ou em
  http://127.0.0.1:9387/app neste computador). Instalador e restauração de backup nunca ligam;
  entrada removida/desligada fora do programa não é recriada sozinha — a
  tela mostra a divergência entre o desejado e o real. Desinstalar pelo
  instalador remove a entrada.
- Preparação SignPath (assinatura gratuita p/ open source): checklist
  conferido, rascunho de candidatura e política pública prontos em
  `docs/SIGNPATH.md` — nenhuma conta criada, nada enviado, o programa
  ainda não é assinado.

- Dependências: tower-http 0.7 e rusqlite 0.44 (SQLite 3.55);
  reqwest 0.13 fica para depois (exige helper único de cliente HTTP
  por causa do provider TLS; nota em docs/PENDING-FIXES.md).
- Guarda local de cfg (`npm run test:cfg`, no `npm run check`):
  avalia os `#[cfg]` nos ambientes Windows/Linux/macOS/outro e
  reprova item morto/pendurado e literal de caminho de um SO usado
  no outro — os dois padrões que quebraram o CI do Windows.
- Correções da simulação ponta a ponta: importar perfil vazio é
  recusado, colisão surgida durante a importação não sobrescreve
  em silêncio, apagar perfil apaga o histórico dele, backup
  pré-teste não religa o canal de teste ao restaurar, canal
  estável recusa tag de teste publicada como latest por engano.
- Soak: `npm run test:soak:long` roda 2h em release (comando e
  critérios em docs/SOAK-AND-VISUAL-CI.md); baselines visuais têm
  manifest de integridade e workflow próprio pronto para colar.

## v2.5.0 (publicada em 2026-12-16)

- Perfis de congregação: 2 ou mais no mesmo PC, tela de escolha estilo
  Netflix, troca pelo cabeçalho, circuito com grupo A/B; cadastro atual
  migra sozinho para o primeiro perfil; trocar com reunião ao vivo pede
  confirmação.
- Calendário do kit para visita do viajante, congresso (3 dias) e
  assembleia, igual ao seletor de semana da reunião.
- Modo escuro legível em todas as telas, corrigido na raiz dos tokens.
- Um único X nas buscas (saiu o × nativo duplicado do navegador).
- Remote como painel mobile completo: nav inferior animada com indicador
  deslizante, menu superior, tema próprio do aparelho; app no mesmo
  padrão, layout por tamanho (celular pequeno/grande, tablet, paisagem).
- Atualização limpa o exe antigo: depois que a versão nova abre e serve,
  o `meetingpanel.old.exe` de rollback é removido sozinho.
- Idioma do conteúdo conferido na lista oficial do hub (aviso discreto
  se divergir, sem bloquear) e data manual da Celebração por perfil como
  reserva quando o hub ainda não expõe a próxima data.
- Exe Windows com identidade embutida (nome, versão e ícone do projeto),
  pré-requisito da assinatura gratuita via SignPath.
- Endurecimento: cache do calendário não envenena offline nem vaza entre
  perfis, restaurar backup com reunião ao vivo pede confirmação, desfazer
  restauração não vira vai-e-volta, selo do calendário mostra o evento
  mais próximo e dados migram sozinhos se a pasta portátil virar
  somente leitura.
- Distribuição sem custo: página de download PT/EN refeita (botões
  diretos, requisitos, aviso do Windows explicado), AppImage, pacote
  `.deb` e instalador Windows NSIS por usuário (sem admin), checksums
  para a release e caminho gratuito documentado em
  `docs/DISTRIBUTION.md`. O aviso do SmartScreen não some grátis de
  imediato (reputação/assinatura); canal dev (pre-release) do
  self-update documentado, ainda não ligado.
- Overlay sem erro 404 em instalação limpa: a fonte de ícones opcional
  ausente/corrompida responde vazia e o fallback SVG assume, sem ruído
  no console do OBS.
- Foco de teclado consistente (anel único) em painel, kit e mobile, e
  recolher grupo de mídias confiável mesmo com render concorrente.
- Segurança: mutações só-locais exigem header próprio ou origem local
  (CSRF de site aberto no navegador do operador não passa); panics
  removidos de caminhos de calendário/atualização/perfis.
- Performance do tick do cronômetro/timeline mais leve e soak test
  acelerado limpo (sem crescimento de memória/FDs nem respostas falhas).
- Assets comprimidos (gzip) com revalidação por ETag: abrir painel/
  remote/app pela LAN cai de ~1,19 MB para ~265 KB na primeira vez e
  reaberturas respondem 304 vazio, sem risco de JS velho pós-update.
- Calendário com cache negativo de 10 min: hub fora não é martelado a
  cada chamada, último dado bom continua servido e a recuperação
  aparece na primeira chamada após o TTL.
- Papel só-ver recebe projeção reduzida do estado (sem settings,
  perfis alheios, guid da congregação ou diagnósticos) em `/api/state`,
  SSE e `/api/calendar`; revogar o aparelho ou expirar a sessão
  encerra o stream ao vivo em até um ping.
- Varredura de qualidade: calendário navegável por teclado de verdade,
  picker de perfis sempre abre em modo escolha, 41 textos PT/EN que
  faltavam nas telas novas e calendário trocando de idioma junto.
- Primeiro load sem compressão síncrona: assets pré-comprimidos em
  segundo plano no boot, nível gzip mais barato e 304 frio sem
  comprimir; aparelho só-ver abrindo o painel é levado ao controle
  com explicação (302, nunca permanente).
- Backup/restore à prova de arquivo forjado: `reset` nunca viaja no
  backup, idioma inválido recusa sem mutar nada, tetos de tamanho,
  ponto de desfazer atômico e consumido só após aplicar; resumo avisa
  que arquivos de mídia não vão no backup. Drill completo em
  `tests/backup-drill.cjs`.
- Atualização: rollback não sobe processo duplicado, download sem
  timeout total em conexão lenta e tamanho conferido.
- OBS: ensaio segura a troca de cena de verdade, cena renomeada/apagada
  não derruba a conexão nem entra em loop, senha errada diagnosticada
  pelo código de fechamento, status não mente cena velha e página do
  app não sonda OBS desligado. Mock obs-websocket nos testes.
- Biblioteca grande: quota alcança `cache/shared/media` (órfãos mais
  antigos, referenciados nunca), varreduras de cache fora das workers
  async e busca de mídias com acento/debounce.
- Guia rápido PT/EN em `docs/guide.html`, embutido no exe em `/guide`
  (offline) e ligado da página de download e do cabeçalho do painel.
- Operação real ponta a ponta: cronômetro/timeline por relógio
  monotônico (salto de relógio do PC no meio da reunião não quebra a
  contagem; pausa/±1min sem perder fração), virada de semana em data
  local sem rolar no meio da reunião de domingo e selo do evento mais
  próximo com prioridade certa na mesma semana.
- Overlay escala de verdade por resolução (720p a 4K, ultrawide e
  retrato; 1080p idêntico): nada cortado com nomes/títulos longos.
- Mídias difíceis: download retoma de onde parou (Range/If-Range,
  inclusive entre sessões), imagem corrompida mostra erro traduzido
  sem tela morta nem loop, duração desconhecida vira `--:--` e erros
  ganham código estável PT/EN.
- Relatório pós-reunião por parte (planejado × real × estouro, PT/EN,
  copiar com fallback) e checklist pré-reunião com resumo honesto do
  que não dá para verificar (semana, cache, fontes, mídias, oradores,
  servidor, OBS).
- Dependências: 6 updates seguros no lock; advisories restantes são
  só da stack GTK que não compila no binário (decisão futura registrada
  em `docs/PENDING-FIXES.md`).
- Pareamento/LAN mais honestos: celular sem sessão abrindo o painel/
  remote cai na tela de parear (PT/EN, aviso de sessão expirada) em vez
  de erro cru; mDNS responde com o IP atual (registro A) e o app mostra
  desejado × efetivo de LAN/mDNS; sem endereço de rede útil, erro claro
  em vez de QR inútil; limite de tentativas conta só falhas e o QR não
  é gasto se salvar o aparelho falhar. Porta ocupada por outro programa
  avisa em linguagem simples (sem travar janela nem fechar mudo) e a
  bandeja restaura a janela minimizada com um clique.
- Busca (Ctrl+K) completa: perfis, visita/congresso/assembleia/
  Celebração/circuito com foco no campo, guia, relatório, tema, ensaio,
  backup, LAN/OBS, atualizar semana e cada campo das configurações pelo
  nome; busca por palavras com ranking, tecla remapeável, alterna
  abrindo/fechando e nunca descarta rascunho de configurações.
  Checklist/multiview desligados não aparecem como comando morto.
- Opções que não faziam nada agora fazem: qualidade de vídeo é o teto
  dos próximos downloads (padrão 720p, como já baixava) e a rotação
  automática alterna os materiais do estudo no overlay. Reset "Tudo"
  com rótulo honesto do que apaga/preserva, padrão por página
  (Geral/Operação/QR) como rascunho e Aplicar enviando só o que mudou.
- Textos PT/EN completos em remote/app/parear/404 e painel sem PT
  vazando no inglês; erros frequentes (site oficial, OBS, perfis,
  backup) com código estável e próximo passo, sem jargão
  (hub/fallback/dock viraram site oficial/reserva/tela inicial).
- Regressão visual de verdade: matriz painel claro/escuro + remote/
  app/parear/guia com diff de pixel (`npm run test:visual`), e o
  check de i18n varre o HTML do painel e detecta chave duplicada.
- Rodada dos críticos: QR de pareamento vale para um aparelho mesmo
  em paralelo e o limite conta tentativas em voo; Aplicar das
  configurações não reverte mudança concorrente; bandeja não mata
  início lento e mostra o motivo quando a porta está ocupada;
  1080p semeado pelo antigo PS1 vira 720p uma vez (escolha explícita
  fica); Reset "Tudo" é o do servidor, na hora; rotação de materiais
  sem avanço duplo com duas abas; idioma do celular segue o PC ou a
  escolha do aparelho (PT/EN); baseline visual ausente reprova.

## v2.4.0

- URLs limpas: /panel, /overlay, /app e /remote (o .html antigo continua).
- Atualização tenta de novo quando o Windows bloqueia o exe novo (erro 4551).
- Conferência da congregação salva pelo guid no hub.
- Página de download PT/EN.
- Remoto com mais controle: papel/expiração da sessão, selo de ensaio, ±1 min, cronômetro/QR na TV, mídias e próxima parte nomeada; app no mesmo kit visual do painel.

## v2.3.0
- Modo ensaio: nada vai ao ar (overlay e OBS bloqueados no servidor).
- Descoberta automática na rede local (mDNS), opt-in.
- Pacote Linux .deb via script.
- Liberar espaço do cache agora, nas configurações.
- Log de arranque estruturado; Dependabot semanal.
- Regressão visual do painel e auditoria de acessibilidade nos testes.
- Desfazer restauração de backup pelo aviso; cenas do OBS listadas na configuração.

## v2.2.0 — Camadas 2–4: domínio, interface, integrações
- Congregação do hub nas configurações, horários oficiais e aviso de mudança.
- Selo único: Celebração, assembleia do circuito, congresso, visita do viajante.
- Texto diário velho marcado como offline; semana automática segura.
- Status único Pronto/Atualizando/Cache/Falhou; alvos ao vivo ≥44px.
- Relatório da reunião copiável; dica de primeira execução.
- API de sessão (papel/expiração); OBS com backoff e status no painel.
- Auditoria de acessibilidade (contraste, zoom 200%, alvos).

## v2.1.0 — Camada 1: confiabilidade (incluída na v2.2.0)
- Playlist em streaming via disco com progresso; quota de cache com medidor.
- Backup/restore com resumo e undo; diagnóstico copiável redigido.
- Teto de conexões SSE; varredura de arquivos temporários no boot.
- CI de frontend e cargo-deny; soak test acelerado.

## v2.0.1
- Token de pareamento e sessão falham fechado sem CSPRNG.
- README oficial Rust.

## v2.0.0
- Corte para Rust: exe único Windows/Linux, janela própria, bandeja.
- LAN opt-in com pareamento QR, controle remoto mobile/PWA.
- obs-websocket opcional; self-update pelo GitHub Releases.

## v1.1.0-ps1 (legado)
- Última versão PowerShell, arquivada em `legacy/ps1/`.
