# Especificação do temporizador (porte fiel de `Timer.ps1`)

> **Histórico pré-corte (PowerShell).** Estado atual: Rust oficial na
> `main` (PS1 legado em `legacy/ps1/`), v2.7.0 pública;
> código em **2.8.0 (em desenvolvimento, ainda não publicada)**,
> camadas 0–5 fechadas no essencial e remote Android nativo
> Kotlin/Compose ativo (`/remote` web só como reserva).
> Onde este texto divergir do código, vale o código (`src/*.rs`) e
> `docs/ROADMAP.md` / `docs/API-INVENTORY.md`.


Fonte: `legacy/ps1/server/Timer.ps1` (186 linhas), `legacy/ps1/server/Timeline.ps1:440-575`,
`legacy/ps1/Start-Panel.ps1:318-333`, frontend `src/web/overlay.js:438-450` e
`src/web/panel.js:1810-1830`. Objetivo: portar sem mudar comportamento.

## Modelo

Campos em `state.timer`: `displayMode` (`timer|stopwatch|clock`),
`durationSeconds`, `remainingSeconds`, `elapsedSeconds`, `status`
(`idle|running|paused|waiting`), `autoCover` (bool), `startedAt` e `zeroAt`
(ISO 8601 formato `o` local, ou `""`).

**A fonte da verdade da contagem é `startedAt` retroativo**, não um contador:
ao iniciar/retomar, `startedAt = agora − jáDecorrido`. Todo o resto deriva:

- `elapsed = floor((agora − startedAt).TotalSeconds)`
- stopwatch: `elapsedSeconds = remainingSeconds = elapsed`
- timer: `remainingSeconds = max(0, durationSeconds − elapsed)`,
  `elapsedSeconds = elapsed` (pode passar da duração até o tick zerar)

## Tick (`Update-Timer`, a cada 250 ms no loop principal)

Roda mesmo sem navegador conectado. Também dispara, na mesma passada e sem
poder quebrar o timer: progresso de download de mídia (try/catch),
`Apply-AutomaticPreparationIfDue`, `Sync-SongTimelineWithVideo`,
`Apply-AutomaticSongPreparation`.

1. `running` + `startedAt` válido: recalcula como acima; só marca mudança se
   algum segundo mudou. Se `remaining ≤ 0` (só modo timer):
   `status=waiting`, `zeroAt=agora`, `startedAt=""` e
   `Complete-AutomaticTimelineSegment`.
2. `running` + `startedAt` inválido (parse falha): cai para `idle`,
   `elapsed=0`, `remaining=duration` (stopwatch: 0), limpa timestamps.
3. `waiting` + `zeroAt`: após `settings.autoCoverDelaySeconds` (clamp 0–120,
   padrão 5) segundos: se `timer.autoCover`, overlay vira capa
   (`visible=true`, `mode=cover`, `activeSpeakerIndices=[]`); timer volta a
   `idle` com `remaining=duration`, `elapsed=0`, `zeroAt=""`.
   Parse de `zeroAt` inválido: mesmo reset, sem capa.
4. Se algo mudou (timer ou timeline): `revision++` + `Save-State` — ou seja,
   **grava em disco a cada segundo enquanto roda**.

## Ações (`POST /api/timer`, `Invoke-TimerAction`)

Sem `action` = `reset`. Toda ação válida: `revision++` +
`Save-State("Temporizador: <action>")`, mesmo no-op. Inválida: erro
"Ação de temporizador inválida."

- `start`: em `clock`, só `status=idle` (sem timeline). Stopwatch:
  `startedAt = agora − elapsedSeconds`. Timer: se `waiting` ou
  `remaining ≤ 0`, `remaining = duration`; `startedAt = agora −
  (duration − remaining)`. Depois `zeroAt=""`, `status=running` e
  `Start-AutomaticTimelineForTimer`.
- `pause`: **chama `Update-Timer` antes** (consolida a contagem e pode até
  zerar/entrar em `waiting`); só se ainda `running`: `status=paused`,
  `startedAt=""`, `Pause-AutomaticTimeline`.
- `reset` / `displayMode` / `setDuration`: `idle`, `remaining=duration`,
  `elapsed=0`, timestamps limpos, `Reset-AutomaticTimeline`.
  `displayMode` exige `value ∈ {timer,stopwatch,clock}` ("Modo de relógio
  inválido."). `setDuration` exige `value` ("A duração não foi informada."),
  int 1–86400 ("A duração deve estar entre 1 segundo e 24 horas.").
- `adjust`: exige `value` ("O ajuste não foi informado."), int −86400–86400
  ("Ajuste de tempo inválido."). Stopwatch: `elapsed=max(0,elapsed+delta)`,
  `remaining=elapsed`. Timer: `remaining=max(0,remaining+delta)` — **sem
  teto**, pode passar da duração. Se `running`, recalcula `startedAt`
  retroativo (timer: `agora − max(0, duration − remaining)`). Em `clock`:
  no-op (mas ainda revision/save). Não mexe na timeline.
- `autoCover`: se `value` presente, `autoCover=[bool]value`; sem `value`,
  no-op.

## Timeline automática (efeitos colaterais)

Desligada se `settings.timelineEnabled=false` ou `timelineAutomatic=false`
(exceto `Reset`/`Pause`, que não checam as flags).

- `Start-AutomaticTimelineForTimer`: conforme a fase — `idle|complete` ou sem
  sessão: nova sessão, fase `running`, item ativo `opening-comments`
  (comentários iniciais), zera contadores; `waiting|ready|media`: ativa a
  parte selecionada (ou a próxima após a última concluída), fase `running`;
  `paused`: retoma com `activeStartedAt` retroativo pelo
  `segmentElapsedSeconds`. Sempre sincroniza `timeline.startedAt =
  timer.startedAt` e `lastTransitionAt=agora`.
- `Pause-AutomaticTimeline`: só se fase `running`: congela
  `segmentElapsedSeconds`, limpa `startedAt/activeStartedAt`, fase `paused`.
- `Complete-AutomaticTimelineSegment` (timer zerou): só fases
  `running|media`; soma duração planejada em `completedSeconds` e real em
  `actualCompletedSeconds` (item sem duração conhecida incrementa
  `unknownSegmentCount`); seleciona a próxima parte no overlay
  (`selectedPartId`), avança `activeItemId/expectedItemId/anchorPartId`,
  fase `ready` — ou `complete` se não há próximo.
- `Reset-AutomaticTimeline`: limpa sessão/fase/contadores/pendências,
  fase `idle`, preserva `schedule`.

## O que o frontend espera

- **Overlay** (`overlay.js`): se `running` + `startedAt`, calcula sozinho a
  partir de `startedAt`/`durationSeconds` (suave, sem depender do polling);
  senão usa `remainingSeconds`/`elapsedSeconds` do estado. `clock` mostra a
  hora local. Logo: `startedAt` precisa ser ISO parseável por `new Date()`
  e coerente com `durationSeconds`.
- **Painel** (`panel.js`): mostra só os segundos do estado (sem extrapolar),
  então depende do tick de 250 ms + polling para andar; botões Start/Pause/
  Reset habilitados por `status`/`displayMode`; `autoCover` exibido como
  ligado salvo se `=== false`; atraso da capa clamp 0–120, padrão 5.

## Pontos traiçoeiros para o porte

1. **`pause` consolida antes** via `Update-Timer`: pausar no instante do
   zero pode cair em `waiting` + completar segmento da timeline, e o pause
   vira no-op. Não portar como "só mudar status".
2. **`adjust` em timer rodando com `remaining > duration`** gera
   `elapsedBase` negativo, clampado a 0 no `startedAt` — o próximo tick
   recalcula `remaining = duration − elapsed` e **apaga o excedente**.
   Comportamento atual, não corrigir na migração.
3. **Tick grava a cada segundo** (`revision++` + save) e carrega downloads/
   timeline de cântico/preparação automática: no Rust isso é uma tarefa de
   fundo de 250 ms com persistência debounced — mas a `revision` visível ao
   frontend precisa continuar subindo a cada segundo, senão o painel congela.

## Estado no Rust (`src/ops.rs`)

Tick tokio de 250 ms (`timer_tick`/`tick_once`), sem download no tick
(download é task própria; ver DOWNLOAD-SPEC). Zero do cartão **não**
completa segmento da timeline. Só o 1º `start` arma a timeline/capa;
`pause`/`reset`/`displayMode`/`setDuration` cancelam capa pendente, mas
não pausam/resetam a timeline. `pause` consolida de `startedAt` sem
passar pelo tick (não cai em `waiting` ao pausar no zero). Auto-cover só
substitui overlay oculto/`timer`/`cover` (não rouba imagem/vídeo/parte/QR
no ar); `zeroAt` ausente/inválido reinicia a espera. Mensagens de erro
curtas próprias (`Duração inválida.`/`Ajuste inválido.`). Persistência
pelo store (revision a cada segundo visível; escrita atômica fora do lock).
