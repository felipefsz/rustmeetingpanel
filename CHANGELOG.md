# Changelog — Meeting Panel

Versão: SemVer disciplinado (minor ao fechar camada, patch para correções, major só quebrando contrato; sem pular número nas releases).

## v2.7.0 (em desenvolvimento; versão pública: 2.6.0)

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
