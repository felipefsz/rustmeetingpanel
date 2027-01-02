# Pendências dos críticos (não ignorar)

Atualizado 2027-01-02 (v2.7.0 publicada; 2.8.0 em desenvolvimento, ainda não publicada; CI: run 229 é a do bloco 42, só baixar com verde conferido; camadas 0–5 fechadas no essencial, remote Android nativo entregue em blocos até o 42). Varredura original do port: 2026-12-14. Itens riscados
foram verificados no código/testes; o restante é o que falta de verdade.

## Engenharia
- [x] Timeline automática completa (regra do Andrey, relógio próprio)
- [x] ETag/304 state+vídeo; Host/Origin/CSRF; GUID CSPRNG (getrandom)
- [x] Upload em streaming .part com teto durante a leitura
- [x] Exclusão de mídia com contagem de referências
- [x] Calendário single-flight + teto de bytes (2 MiB)
- [x] catalog_refresh com worker real; sourceProfile filtrado
- [x] Download: cópia local no play, retry/backoff, progresso contínuo
- [x] state.rs morto removido
- [x] Download: quota de disco e varredura de .part órfãos no boot
- [x] SSE: teto de conexões por cliente
- [x] Playlist: leitura em streaming (hoje buffer até o teto)

## Design
- [x] Indicador "no ar" persistente; confirmação de descarte/destrutivo
- [x] Prontidão por item; idade do cache; toast de download unificado
- [x] Mobile /remote com hierarquia própria; QR com papéis ver/operar
- [x] Switch único; Esc/X/backdrop com política única
- [x] Selo único Celebração/assembleia/visita; status de fontes em uma linha
- [x] Teste visual de regressão do kit Astryx

## LAN/pareamento
- [x] Middleware auth, papéis por rota, localhost-only, TTL operate 12h,
      rate-limit no claim, CSPRNG, LAN opt-in desligada por padrão
- [ ] HTTPS na LAN (hoje HTTP com aviso; PWA instalável depende disso)

## Rodada v2.5.0 (2026-12-15)

- [x] CSRF nas mutações localhost-only: exigem header
      `X-MeetingPanel-Action` ou Origin/Referer loopback (POST cross-site
      vindo do navegador do operador não passa mais só por ser loopback);
      POSTs de operação (timer/action/video/speaker/notification) seguem
      isentos como superfície Stream Deck documentada. Helpers de POST
      dos testes Node diretos mandam o header.
- [x] Workflow rust.yml colado pelo Andrey com paths completos
      (build.rs/tests/package.json/config/seed/guide/deny.toml) e
      `npm run test:cfg` no job frontend; runs #100 e #104 verdes
      em 2026-12-16, guarda cfg rodando no CI.
- [ ] Workflow visual (colagem manual do Andrey): criar
      `.github/workflows/visual.yml` com o texto de
      docs/SOAK-AND-VISUAL-CI.md e disparar `update_baselines`
      uma vez; PNG de baseline não viaja no push da integração
      (só texto/UTF-8), baseline nasce no CI como artefato.
- [ ] Soak de 2h em release antes de publicar a 2.8.0 (2.7.0 já publicada sem ele):
      `cargo build --release --locked && npm run test:soak:long`
      (rodar no Linux; RSS/FD via /proc). Rodada de 20 min limpa
      em 2026-12-16: 30.204 ciclos, 0 falhas, sem vazamento.
- [ ] reqwest 0.13.5 (de 0.12.28): `rustls-tls` removida. Não usar
      feature `rustls` (provider aws-lc-rs: dep C pesada, cmake no
      build). Caminho: features ["rustls-no-provider","stream"] +
      dep direta rustls = { version="0.23", default-features=false,
      features=["ring","std","tls12"] } e helper único
      crate::http_client() que instala
      rustls::crypto::ring::default_provider().install_default()
      (Once) antes de reqwest::Client::builder(); substituir os 18
      sites Client::builder()/new() (calendar/download/media/
      playlist/refresh/selfupdate/sources/video). Sem isso: panic
      "No rustls crypto provider is configured" ao construir Client
      (2 testes quebram). Efeito colateral: webpki-roots →
      rustls-platform-verifier (certificados do SO; Windows via
      schannel). MSRV sobe 1.64→1.85. tower-http duplicado 0.6/0.7
      permanece (reqwest pinna 0.6).
- [x] Assets estáticos sem compressão nem cache de navegador: abrir
      painel/remote/app pela LAN baixa ~1 MB de JS/CSS/HTML a cada vez
      (respostas `no-store`). Avaliar gzip/br pré-comprimido no build e
      ETag/Cache-Control nos assets versionados pelo binário.
- [x] `/api/calendar` sem cache negativo: falha/ausência no hub pode ser
      rebuscada a cada chamada (amplificação de requisições externas);
      guardar o resultado negativo por alguns minutos, como o positivo.
- [x] Papel "view" recebe o snapshot completo de `/api/state`/SSE
      (inclui settings e dados que a tela de só-ver não usa); avaliar
      projeção reduzida para esse papel, sem quebrar o remote.

- [x] SSE reautentica a cada ping/emissão: revogar aparelho ou expirar
      sessão encerra o stream; troca de papel reflete sem reconectar.
- [x] `/api/calendar` não serve mais `profileKey`/`fetchedOn` (guid).
- [x] Compressão no primeiro load: prewarm em background no boot,
      gzip nível 6 e 304 frio sem comprimir. View abrindo `/panel`
      direto é redirecionado (302) ao `/remote` com explicação.
- [x] Dependências: bump tray-icon 0.21→0.28, tao 0.34→0.38,
      wry 0.54→0.58 feito na v2.6.0 — glib 0.22 e proc-macro-error
      fora do lock (409 → 392 pacotes), advisories RUSTSEC-2024-0429/
      0370 resolvidos. Falta smoke manual no Windows real (menu da
      bandeja, restaurar, fechar destrói webview). rusqlite 0.44 e
      tower-http 0.7 entraram depois (ver item do reqwest acima);
      reqwest 0.13 segue fora.
- [x] Assembleia A/B sem grupo configurado: servidor marca
      `ambiguousGroup` (não marca data nenhuma) e o painel avisa pra
      escolher o grupo (`dateHubAmbiguousGroup`, PT/EN).
- [x] Labels/detalhes do checklist com `labelKey`/`detailKey`/
      `detailParams` em todos os checks/itens (EN completo, teste Rust
      confere as chaves nos dois catálogos); `copyDiagnostics` usa o
      mesmo `copyTextWithFallback` do relatório.
- [x] Renovação deslizante da sessão operar (bloco 36): uso
      autenticado renova a janela ociosa de 12 h até o teto absoluto
      de 30 dias do pareamento; `/api/session` reemite o cookie com o
      `Max-Age` renovado e o app grava. Banner de conexão sempre
      visível no app (mesmo sem state, pós-update) + aviso 15 min
      antes de expirar + Reconectar na tela de erro de sessão.

## Auditoria v2.5.0 — bloco 1 (pareamento/LAN/janela)

- [x] Iniciar com o sistema: opt-in desligado por padrão na tela do
      servidor (`/app` e janela nativa), sem admin — HKCU Run no
      Windows, `.desktop` de autostart no Linux, removível pela mesma
      tela; `--autostart` sobe só bandeja/servidor, sem janela.
- [x] Sem sessão, navegação HTML `/` e `/remote` redireciona para
      `/pair?notice=expired` (PT/EN por navigator.language, erro por
      errorCode); API segue 401 JSON.
- [x] mDNS responde PTR/SRV + A (IP atual) e consulta A de
      meetingpanel.local; falha de bind/multicast logada; `mdnsBound`
      no status e app.html mostra desejado × efetivo de LAN e mDNS
      nos dois sentidos.
- [x] `lan_ip` validado privado/link-local; sem endereço útil o QR
      não é gerado (erro `lanNoAddress` acionável).
- [x] Rate-limit de pareamento conta só falha, sucesso limpa, 429 com
      Retry-After; QR excedente despeja só o mais antigo; token só é
      gasto após salvar o aparelho.
- [x] Porta ocupada: sem panic, mensagem clara "Porta 9387 ocupada por
      outro programa" (log/console/marcador p/ bandeja), janela não
      espera health para sempre (15 s), segunda instância avisa e abre
      o painel. Bandeja: restore desminimiza/mostra/foca, clique
      simples restaura, sem bandeja fechar encerra.

## Auditoria v2.5.0 — bloco 2 (busca/atalhos/configurações)

- [x] Paleta: comandos de perfis, Fontes (congregação/visita/congresso/
      assembleia/Celebração/circuito com foco no campo), guia, relatório,
      tema, ensaio, backup, LAN/OBS, atualizar semana e todos os campos
      de configurações por label; keywords PT/EN, tokens AND, ranking
      título > keyword, títulos de página i18n. Checklist/multiview
      desligados não listam comando. Ctrl+K (ou tecla remapeada) alterna
      e não descarta rascunho sujo; Home/End não roubam o caret.
- [x] Atalhos: abrir-busca remapeado vale; captura recusa Tab/F5/Esc/
      Ctrl+W/T/N com aviso; setas no seletor aprimorado não trocam de
      parte; Shift+letra não dispara atalho de tecla única; atalho
      excluído não ressuscita no boot; linhas de mídia sempre visíveis.
- [x] `videoQuality` implementado de verdade (teto nos downloads via
      pick_variant; padrão 720p = tamanho que já baixava; 1080p salvo
      passa a valer). `studyMaterialRotationMode/Seconds` implementado:
      no modo automático, materiais do estudo da parte no ar alternam
      no overlay a cada N segundos; manual preserva a escolha.
- [x] Reset "Tudo" um caminho só (UI e servidor com a mesma semântica):
      apaga preferências, preserva identidade/datas/perfis/QR custom/
      LAN/OBS/semana/cache, rótulo honesto. Padrão por página
      (Geral/Operação/QR) como rascunho pendente. Enter em Buscar
      congregação/Circuito não aplica/fecha. Aplicar envia só o diff;
      restore/undo resincroniza o rascunho. Grade inclui Mídia
      (largura/altura); reset de layout restaura altura/visibilidade.
      Controle QR duplicado removido (mesmo bit da visibilidade em
      Painéis; as duas chaves seguem sincronizadas).

## Auditoria v2.5.0 — bloco 3 (textos/i18n/visual)

- [x] remote/app/pair/404 PT/EN por navigator.language (dicionário no
      mobile-kit), erro do servidor mapeado por errorCode, nunca PT cru
      no EN. Painel EN sem PT estático: data-i18n nos nós apontados
      (guia, Visão geral, atualização, modais de mídia, alça) + strings
      faltantes; check-i18n varre texto/atributos do panel.html e
      detecta chave duplicada (provado reprovando duplicata temporária).
- [x] mediaDownloadFailed duplicada corrigida: lote virou
      mediaDownloadBatchFailed acionável; mídia única mantém a sua.
- [x] setConnection passa por friendlyError; códigos novos
      hubOffline/obsUnreachable/obsAuthFailed/obsPasswordSaveFailed/
      profileLimit/profileNotFound/backupInvalid/backupUndoEmpty com
      próximo passo; {e} cru saiu das mensagens (fica no log/detalhe).
- [x] Jargão suavizado: hub→site oficial, fallback→reserva,
      dock→tela inicial; guia com bullet do relatório e
      quota/SHA-256/chmod explicados em linguagem simples.
- [x] Regressão visual: matriz painel claro/escuro + remote/app/pair/
      guide (estado semeado, reducedMotion), diff de pixel com
      tolerância por canal e orçamento de 0,1% (`npm run test:visual`,
      baselines em tests/visual-baselines/). Provado: quebrar o token
      --paper reprova (34,4% dos pixels); revertido, volta a passar.
- [x] Iniciar com o Windows: implementado depois (ver bloco 1).

## Críticos v2.5.0 — rodada final (eng 7,0 / design 7,8)

- [x] Pareamento: token reservado atomicamente (`claimed` sob lock;
  paralelo com o mesmo QR pareia 1 aparelho; falha de save/RNG libera
  para o mesmo QR tentar de novo) e rate-limit conta tentativas em voo
  (slot RAII; sucesso decrementa e limpa falhas, falha do servidor não
  penaliza). Teste concorrente com 8 threads.
- [x] Configurações: Aplicar diffa rascunho × base (snapshot ao abrir),
  nunca rascunho × vivo; mudança concorrente não é revertida (teste
  palette com cacheMaxGb mudando com a janela aberta).
- [x] Bandeja: health >15 s avisa (tooltip/log) e continua tentando,
  nunca mata o processo; marcador port-busy apagado no boot antes do
  bind e só marcador novo é fatal, com motivo em janela visível
  (claro/escuro), não tooltip+exit. Conferir no Windows real/CI: o
  check cross não roda aqui (sem lib.exe).
- [x] `videoQuality`: migração one-shot do 1080p semeado pelo PS1 para
  720p (`videoQualityChosen` marca escolha explícita, que fica);
  `pick_variant` pula variante sem `file.url` para a próxima usável.
- [x] Reset "Tudo" chama `reset:"all"` do servidor na hora (sem simular
  no rascunho), fold do perfil coerente (capa/cântico do perfil
  preservados), rótulo/confirm honestos com escopo curto.
- [x] mDNS só resolve IP depois de `parse_query` aceitar a consulta.
- [x] Sem sessão, navegação HTML `/panel` e `/app` (e `.html`) também
  redireciona ao parear; API/fetch segue 401 JSON.
- [x] Rotação de materiais: aba líder por lease (visível rouba de
  oculta/estrangulada) + guarda no servidor
  (`expectedStudyMaterialIndex`): sem avanço duplo com 2 abas.
  Só aba oculta aberta continua degradada pelo estrangulamento do
  navegador (avança no tick que conseguir rodar).
- [x] Visual: baseline ausente reprova fora de `UPDATE_BASELINE=1`;
  versão/porta/relógio mascarados; matriz enxuta ganhou remote
  escuro, remote EN e app EN escuro.
- [x] Design: paleta pré-seleciona o cântico no seletor (meta diz
  selecionar/abrir), título de imagem só com imagem ativa, resultados
  `tabindex=-1` + `aria-expanded` dinâmico, sem eco chip/meta,
  tooltip da busca cita a tecla (remapeável), rodapé ↑↓.
- [x] Reset por página em todas as páginas aplicáveis (Fontes com nota
  do que é do perfil); idioma mobile segue o servidor sem escolha e
  tem seletor PT/EN persistente no aparelho (remote/app/parear);
  EN sem "hub"/jargão mDNS, app EN preserva meio/fim de semana e
  papel, status/erros por código; pair é form (Enter confirma) com
  texto pré-renderizado; 404 escuro.
- [ ] mDNS unicast/2 PCs: respostas vão só para o grupo multicast e o
  nome genérico `meetingpanel.local` colide com 2 PCs na mesma rede
  (sem cache-flush de propósito). Responder unicast ao consultante e
  nome por instância ficam para rodada própria com teste em rede real.
- [ ] Atalhos novos em update: lista salva do operador é autoritativa
  (excluído não ressuscita), então atalho novo de versão futura não
  aparece sozinho para quem já tem lista salva; falta migração que
  adicione só ações novas sem ressuscitar excluídas.
- [ ] Modularização Android (dívida registrada na auditoria do bloco
  42, 2027-01-02): arquivos grandes seguem como estão —
  `RemoteNativeScreen.kt` (~2,9 mil linhas), `RemoteMediaTab.kt`
  (~1,9 mil). Passos 1–6 de 8
  feitos (`RemoteLogicHelpers.kt`, `SyncedMediaView.kt`,
  `MediaSheets.kt`, `RemotePreviewActions.kt`,
  `RemoteMediaCards.kt`, `RemoteSessionSheetsHost.kt`;
  `MiniPlayer.kt`
  caiu p/ 671 linhas, `OperateSheets.kt` p/ 831 e
  `RemoteNativeScreen.kt` p/ 2861 e
  `RemoteMediaTab.kt` p/ 1736). Restam mídia
  (`MediaPreviewOverlay`, 7/8) e utilitário
  (`RemoteOverlayHost`, 8/8, avaliar separar o confirm-hide). Mover composables entre
  arquivos do mesmo pacote só com prova de multiset de linhas
  **e** compilação/teste na mesma rodada; sem Gradle local neste
  ambiente (porta fora do pool), mover às cegas arrisca
  import/visibilidade `private` quebrados só descobertos no CI.
  Fazer em bloco próprio, um arquivo por vez, com CI verde entre
  eles — não junto de mudança de comportamento.

- [ ] Registro da auditoria ZIP AI Studio (2027-01-02): inventário por
  hash ZIP 531 × repo 514 tracked — 419 idênticos, 85 diferentes
  (integração corrigida, não cópia), 27 só no ZIP, 10 só no repo.
  `docs/PROJECT-AUDIT.md` do ZIP não entra como backlog aprovado
  (recomenda modo ensaio, removido por decisão do Andrey); itens
  úteis já absorvidos nesta lista. Lacunas só de teste, sem função
  faltando: cenários de render do widget e asserção AND+ranking da
  busca rápida do ZIP não têm equivalente 1:1 nos testes atuais.
