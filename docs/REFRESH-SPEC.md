# Especificação do pipeline POST /api/refresh (porte fiel)

> **Histórico pré-corte (PowerShell).** Estado atual: Rust oficial na
> `main` (PS1 legado em `legacy/ps1/`), v2.7.0 pública;
> código em **2.8.0 (em desenvolvimento, ainda não publicada)**,
> camadas 0–5 fechadas no essencial e remote Android nativo
> Kotlin/Compose ativo (`/remote` web só como reserva).
> Onde este texto divergir do código, vale o código (`src/*.rs`) e
> `docs/ROADMAP.md` / `docs/API-INVENTORY.md`.


Fontes: `legacy/ps1/server/Routes.ps1:155`, `Workers.ps1`, `Meetings.ps1`,
`MeetingData.ps1`, `Covers.ps1`, `Cache.ps1`, `MeetingLifecycle.ps1`,
`SourceRegistry.ps1`, worker `-PrepareOnly` em `legacy/ps1/Start-Panel.ps1:232`.
Objetivo: portar sem mudar comportamento. É assíncrono: a rota aceita, um
worker monta a semana e o loop principal aplica o resultado quando chega.

## Entrada e aceite

- `POST /api/refresh`, corpo opcional `{year, week}`. Sem corpo = semana ISO
  atual e seleção automática; **com corpo (mesmo vazio de campos) =
  `ManualWeekSelection=true`** (desliga o rollover automático).
- `year` só vale 2000–2100, `week` 1–53; fora disso mantém o atual (sem erro).
  JSON inválido lança e vira o 400 padrão da rota.
- Resposta imediata: `{ok:true, accepted:true, state}` — ainda com a reunião
  antiga; o progresso vem por polling de `state.startup`.
- Tipo da reunião não vem no corpo: `Get-EffectiveMeetingType`
  (`settings.meetingMode`: auto = sáb/dom weekend, senão midweek).

## Worker (processo filho)

1. `Start-ManualMeetingPreparation` mata o worker anterior e apaga seus
   arquivos: a escolha mais nova sempre vence; resultado velho não sobrescreve.
2. Job novo: `storage/runtime/refresh-result-<guid>.json` e
   `refresh-progress-<guid>.json`; guarda ano/semana/tipo/início.
   `startup = {status:'preparing', progress:5, message:'Iniciando…'}`.
3. Sobe o próprio executável com `-PrepareOnly -PrepareYear/-Week
   -PrepareMeetingType -PrepareSourceLanguage <settings.sourceLanguage>`
   (janela oculta no Windows). Falha ao subir: `startup=error/100` e a rota
   relança (400).
4. O worker **não lê nem grava o estado do operador**: só baixa a semana e
   devolve `{ok:true, meeting}` ou `{ok:false, error}` no arquivo de
   resultado (escrita atômica tmp+rename, profundidade JSON 20). Progresso
   idem em arquivo próprio; falha de progresso nunca interrompe o download.
5. Antes de buscar: progresso 8, `Ensure-OfficialVisualAssets` (fonte de
   ícones e logo JW em `cache/shared/runtime` + capas compartilhadas),
   progresso 12.

## Busca da semana (URLs oficiais)

Hosts só do registro (`SourceRegistry.ps1`): `wol.jw.org` (fallback
`www.jw.org`), `www.jw.org`/`hub.jw.org`, CDN `b.jw-cdn.org` /
`cms-imgp.jw-cdn.org`. Idioma vem do perfil em `config/source-languages.json`
(`wolPath`, `wolLibrary`, padrões semânticos, rótulos).

- **Listagem da semana** (midweek e weekend): candidatos
  `https://wol.jw.org/{wolPath}/meetings/{library}/{year}/{week}` (+ variante
  com `/` e `?output=1`), via `Get-RemoteText` com validador: precisa conter
  link de documento e, se houver marcador "semana/week N" (e ano), tem de
  bater com o pedido — candidato reprovado tenta o próximo.
- **Midweek** (`Get-MeetingData`, progresso 18→30→42): acha o artigo
  `/{wolPath}/d/{library}/<docid>` (preferindo `class="today"`), baixa,
  `dateRange` = `<h1>`, primeira `h2` não-seção = leitura bíblica; seções por
  padrão semântico (`treasures|ministry|life`); partes = `h3` numeradas
  `N. título`, detalhe/duração do 1º parágrafo `(duração) detalhe`.
  Parte de estudo ganha `Get-StudyDetails` (documento do estudo, imagens e
  mídias); sem parte de estudo reconhecida, `Add-LegacyMeetingParts` completa.
  Progresso por parte: 44–82.
- **Weekend** (`Get-WeekendMeeting` → `Get-WeekendWatchtower`, 18→40→96):
  valida semana ISO real; na listagem localiza o `h2` do estudo de
  *A Sentinela* e o link `/d/.../<docid>`; baixa o artigo (título `h1`,
  objetivo, texto bíblico, cânticos citados, cor editorial
  `du-bgColor--*`). Programa sintético: parte 1 discurso público 30 min,
  parte 2 estudo 60 min. Cântico de abertura salvo pelo operador
  (`settings.weekendOpeningSongs[ano-semana-idioma]`) é resolvido e anexado
  como `meeting.openingSong`.
- **Mídias das partes/estudo**: candidatos ordenados do HTML
  (`Get-OrderedHtmlMediaCandidates`: imagens, vídeos, posters, posição
  editorial/parágrafo) → `Save-OrderedMeetingMedia`: imagem e poster HTTPS
  baixam já no worker para o cache da semana; vídeo fica como URL oficial
  (download em segundo plano é outro pipeline, ver `DOWNLOAD-SPEC.md`).
  Falha de imagem não derruba a semana: `url=''`, `warning='Arquivo oficial
  ausente no cache.'`.
- **Cânticos** (número citado no texto): resolvidos via
  `GET https://b.jw-cdn.org/apis/pub-media/GETPUBMEDIALINKS?langwritten=<L>&txtCMSLang=<L>&alllangs=0&output=json&fileformat=MP4&pub=sjjm&track=<n>`
  (mesma rota para qualquer mídia por pub/track/docid/`lank=`); escolhe
  variante pela qualidade configurada; falha = cântico sem vídeo, sem erro.
- **Capa/publicação** (86→96): midweek identifica a apostila (mês/edição pelo
  link da listagem, senão pelo ponto médio da semana) e baixa a capa
  (`Save-PublicationCover`, JWPUB/asset oficial) + tema de cores derivado;
  weekend usa a edição de *A Sentinela* linkada no artigo, com fallback para
  a ilustração do estudo — nunca infere edição de referência solta.
- Fecha com `Update-OfficialMediaLibrary` (reconstrói `meeting.mediaLibrary`
  só da reunião; itens manuais/playlist vivem em `state.mediaItems`) e
  `Complete-MeetingWithWolCatalog` (metadados bibliográficos complementam,
  conteúdo semanal continua autoritativo).

## O que grava

- **Cache da semana** (só no processo principal, ao aplicar):
  `cache/weeks/week-<ano>-<semana:00>/<idioma>/<midweek|weekend>.json`
  (tmp+rename, profundidade 20), depois `Remove-OldWeekCache` conforme
  `settings.cacheWeeks`. Assets no caminho:
  `cache/weeks/week-…/<idioma>/<tipo>/part-N…` (imagens/posters),
  `cache/shared/covers/…`, `cache/shared/runtime/…`; servidos como
  `/cache/weeks/…`, `/cache/shared/…`.
- **`state.meeting`**: `{year, week, type, dateRange, bibleReading,
  publication{symbol, issue/period, coverPath, theme, sourceUrl}, sourceUrl,
  program[], songs[], mediaLibrary[], fetchedAt, language}` (+ `watchtower`
  e `openingSong` no weekend; `openingCommentsSeconds` no midweek — regra
  atual: comentários iniciais de 1 min).
- **`program[]`**: `{id:'part-N'|'weekend-<ano>-<semana>-talk/study', number,
  section, sectionKey, title, duration, detail, imagePath, study, images[],
  media[], videoUrl, videoPoster}`.
- **`Set-ActiveMeeting`** ao aplicar: overlay oculto em modo `cover`,
  `selectedPartId/activePartId` válidos (senão 1ª parte), QR/recurso limpos,
  vídeo zerado, `settings.partQrIds` = partes de estudo com docid,
  `partImageHiddenIds/partStudyDetailsIds=[]`, timeline ressincronizada e
  resetada, `lastError=''`, `revision++` + `Save-State`.

## Aplicação do resultado e progresso (loop principal)

`Receive-BackgroundMeetingPreparation` roda no loop do servidor:

1. Lê o arquivo de progresso (clamp 0–99) e só atualiza `startup` se
   `progress|message` mudou (`Set-StartupState` = `revision++` + save).
2. Sem resultado **e** sem arquivo de progresso após 30 s: `startup=error/100`
   "A preparação terminou sem retornar resultado…", mata o worker, limpa job.
3. Com resultado: valida identidade (`Test-ResolvedMeetingIdentity`: ano,
   semana, idioma) **e** tipo. Batendo: `Save-MeetingCache` +
   `Set-ActiveMeeting -Source online` + `startup=ready/100`
   "Semana atualizada e pronta para uso.".
4. Resultado de outra semana/tipo: descartado, `startup=error/100`, reunião
   ativa intacta. `{ok:false}`: `startup=error/100` com a mensagem tratada +
   "Use Atualizar agora para tentar novamente." — **nunca apaga a semana
   atual em caso de falha**.
5. Arquivo parcial/ilegível: tenta de novo no próximo loop; se já carregou e
   falhou ao aplicar, diagnóstico em `sourceDiagnostics`, `startup=error`,
   limpa job e mata o worker. Sucesso também limpa arquivos e job.

## Erros que abortam a preparação (worker devolve `ok:false`)

- Listagem sem programa ("A página da semana não trouxe o programa de Vida e
  Ministério."), estudo não encontrado/título ilegível (weekend), semana ISO
  inválida, formato mudou (`dateRange`/leitura/partes vazios: "O formato da
  página do programa mudou e não pôde ser interpretado."), rede/host fora da
  allowlist em `Get-RemoteText`.
- Erros **não** fatais: imagem/poster/capa indisponível, cântico sem variante
  MP4, metadado de catálogo ausente — semana entra com `warning`/fallback.

## Estado no Rust (`src/refresh.rs` + `meeting_data.rs`/`weekcache.rs`)

Sem processo filho nem arquivos de resultado/progresso: `POST /api/refresh`
valida ano 2000–2100/semana 1–53 com **400 `invalidWeek`** (não mantém o
atual), marca `startup=preparing/5`, dispara task tokio e responde
`{ok,accepted,state}`; geração monotônica descarta resultado superado
(mais nova vence). Corpo ausente/vazio = semana ISO atual; não há flag
`ManualWeekSelection` — semana diferente da atual conta como manual só
para ativar snapshot em cache sem rede. Snapshot fresco
(`cacheRevalidateHours`, padrão 72) ou de semana manual ativa sem rede;
falha online cai para snapshot, depois seed embutido, com
`startup=ready/100` e aviso de cópia local (sem fallback = `error/100`,
reunião ativa intacta). Progresso direto no estado (5→18→42→82→96).
Sucesso: `weekcache::save` + prune + `activate` e enfileira download dos
vídeos. Capa por `settings.coverSourceMidweek/Weekend` (fallback legado
`coverSource`, padrão `publication`; alternativa `banner`).
