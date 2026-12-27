# Timeline automática (porte de Timeline.ps1 + TimelineMedia.ps1)

> Estado 2026-12-26 (2.8.0 dev): a timeline inclui também o segmento
> `closing-comments` (comentários finais, manuais, só após o estudo) e
> o temporizador inicial; regras vigentes em `docs/DOMAIN-NOTES.md`.

Estado em `state.operation.timeline`: `phase`
(`idle|ready|waiting|running|paused|media|complete`), `sessionId`,
`activeItemId/expectedItemId/anchorPartId`, `schedule[]`,
`segmentElapsedSeconds` + `activeStartedAt` (relógio do segmento),
`completedSeconds` (planejado) × `actualCompletedSeconds` (real),
`unknownSegmentCount`, `pendingPartId/pendingPrepareAt` (preparação),
`mediaSessionId` (cântico no overlay), `lastCompleted*`.
Gate geral: `settings.timelineEnabled && timelineAutomatic`.

## Schedule (segmentos)
Partes do programa + cânticos (`openingSong`, `songs`, `watchtower.songs`,
`mediaLibrary` role song; dedupe por `number:occurrence` + abertura do
meio de semana duplicada em `songs[0]`, duração do catálogo local
quando ausente) + `opening-comments` nas **duas** reuniões
(duração oficial `openingCommentsSeconds`, ex. 60s; no Rust, sem oficial,
fallback fixo de 60 s — `timelineOpeningSeconds` não é lido aqui). Cântico de abertura é sempre o primeiro bloco (`order=-100000`),
comentários logo depois. Sem ordem explícita nas partes, demais cânticos
vão após as partes; fim de semana tem ordem fixa: abertura, discurso,
cântico do meio, estudo, cântico final. Ordenação: `order`, desempate
song < opening < part, depois `occurrence`. `sync_schedule` só troca a
lista se a assinatura `id:order:durationSeconds` mudar.

## Start / pause / reset / complete
- Timer start (`start_for_timer`, só o 1º start do cronômetro de cartão):
  arma a timeline em `waiting`/`opening-comments` e mostra a capa (com
  `pendingCoverAt` se `autoCover`+delay>0; pausar/zerar cancela a capa
  pendente). Nada conta até remover a capa (`start_opening_comments`, só
  da capa armada). Starts seguintes e pause/reset do cartão **não** mexem
  na timeline; após `complete`, rearmar exige reset explícito. A timeline
  tem relógio próprio e nunca usa o cronômetro dos cards.
- Pause: só de `running`; congela `segmentElapsedSeconds`, fase `paused`.
- Reset: volta ao padrão preservando o `schedule`.
- Complete (troca de segmento, próxima parte/cântico, esconder ou fim do cântico; **não** o zero do cartão): soma duração planejada e
  decorrido real, conta segmento sem duração conhecida, seleciona a
  próxima parte, avança para `ready` ou `complete`.

## Preparação automática
- Esconder a cena da parte agenda a próxima (`pendingPartId` +
  `timelinePrepareAfterHideSeconds`, clamp 0–3600, fase `waiting`);
  o tick aplica quando vence (`ready`, parte selecionada). Escolha manual
  do operador limpa o pendente.
- Perto do fim do cântico (`timelinePrepareLeadSeconds`), a próxima parte
  é pré-selecionada.
- Esconder a parte também pode iniciar o timer dela
  (`timelineAutoStartOnHide`) com a duração oficial; re-esconder a mesma
  parte já cronometrada não reinicia.
- Ocultar a parte **auto-seleciona a próxima etapa no backend**
  (`select_next_after_hide`, bloco 15 — painel/remote/app concordam):
  parte seguinte vira `selectedPartId` na hora; cântico/comentários
  seguintes não são pulados (pré-seleção tracejada no cliente).
  Mostrar a próxima parte com a atual ainda contando **avança sem
  esperar o tempo planejado**: o segmento atual conclui com o real
  decorrido (`set_active_event`) e a próxima entra `ready`.
- **Inserção via card de partes** (bloco 15): mostrar uma parte que
  não é a que está contando nem a próxima esperada pausa o segmento
  atual (relógio da timeline congela em `insertion.segmentElapsedSeconds`
  e o cronômetro do cartão pausa junto, se estava rodando) sem concluir
  nem contabilizar nada; ocultar a parte inserida **volta à mesma
  parte**, reselecionada, com os dois relógios retomando de onde
  pararam. Trocar a parte inserida (Atualizar/outra escolha) mantém o
  mesmo retorno. Cântico contando não pausa (conta pelo vídeo, acoplamento
  de mídia existente).
- **Parte custom entra no schedule/ritmo na hora** (bloco 16):
  adicionar/editar/excluir parte em `/api/program` sincroniza o
  schedule no mesmo lock — antes, parte custom criada durante a
  reunião ficava fora do schedule (mostrar não pausava/contava como
  parte oficial inserida e o tempo planejado não entrava no ritmo)
  até reiniciar/atualizar a semana, e duração editada/exclusão
  deixavam o schedule velho. Sem ordem editorial, a parte custom
  ocupa a posição do array do programa: interpolada entre vizinhos
  ordenados ou, anexada no fim, após o estudo e antes dos
  comentários finais e do cântico final (meio e fim de semana).
  Excluir a parte que está contando/esperada não deixa segmento
  órfão: o segmento excluído não contabiliza, a sessão e os totais
  concluídos sobrevivem e o esperado é recalculado.

## Cântico (mídia)
Segmento de cântico conta desde o play, dirigido pelo vídeo real do
overlay: o relógio ancora na posição do vídeo quando `playing` (segue
seek se drift > 2s), congela em loading/paused/autoplay, conclui em
`timelineSongCompletePercent` (padrão 90%, clamp 50–100%) ou no fim.
Sair do overlay antes (capa/ocultar/orador/parar) **conta o tempo
cantado**: conclui o segmento com o real decorrido e só a porção
planejada usada (play < 3 s é descartado como toque errado); ocultar
com o vídeo ainda carregado congela e retomar o mesmo cântico continua
a contagem. A preparação perto do fim só pré-seleciona a próxima parte
— nunca move a timeline nem descarta o tempo do cântico. Cântico
inserido manualmente (mídia personalizada com título/número de cântico)
ganha segmento próprio `inserted-song:…` após o ativo e conta igual;
rebuild do schedule preserva inseridos. Concluir o último segmento
encerra a reunião (`complete`) mesmo com segmentos anteriores pulados
(sem wrap). Sessão (`mediaSessionId` × `video.sessionId`) impede vídeo
antigo de mexer na timeline.

Nome padrão em todo lugar (cards, timeline, remote via dado do
servidor): `Cântico {n}. {nome}` (ex.: "Cântico 22. Que venha o reino
de Deus!"), normalizado na origem (`song_display_title`) e na exibição.
Cântico inicial aparece uma vez: no meio de semana `openingSong` repete
`songs[0]` e é deduplicado; no fim de semana o informado vence e o
primeiro cântico da Sentinela é o do meio (nunca promovido a inicial,
mesmo sem informado; mesmo número informado × Sentinela são duas
ocorrências). Informar/limpar o inicial ressincroniza o schedule na
hora.

## Porte Rust
`src/timeline.rs`: funções puras sobre o JSON do estado, `now` e id
de sessão passados pelo chamador; sem I/O. Catálogo de cânticos e rótulo
localizado entram como parâmetros.
