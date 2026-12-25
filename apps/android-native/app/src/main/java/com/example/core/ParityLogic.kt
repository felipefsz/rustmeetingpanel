package com.example.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Bloco 7 — lógica pura de paridade com o /remote web (src/web/remote.html):
 * selo de ritmo (pacingInfo), lote/layout de lower thirds, temporizador
 * programado/custom/overtime e desfazer (undoSteps). Sem UI/rede: testável.
 */

// ---- Ritmo (pacing) -------------------------------------------------------

enum class PacingKind { UNKNOWN, NOT_STARTED, ON_TIME, EARLY, ATTENTION, CRITICAL, DISABLED }

data class PacingInfo(val text: String, val kind: PacingKind)

/** Textos do selo de ritmo/automação: UI injeta os do strings.xml (PT/EN);
 *  default PT mantém a lógica pura testável em JVM sem Android. */
data class PacingTexts(
  val disabled: String = "Desativada",
  val autoDisabled: String = "Ritmo automático desativado",
  val notStarted: String = "Não iniciada",
  val unknown: String = "Ritmo indeterminado",
  val late: (String) -> String = { "Atrasada $it" },
  val early: (String) -> String = { "Adiantada $it" },
  val onTime: String = "No ritmo",
  val pendingCover: String = "A seguir automático: capa",
  val pendingPrepare: (String) -> String = { "A seguir automático: preparar $it" },
)

private fun pacingOffset(seconds: Int): String {
  val amount = kotlin.math.abs(seconds)
  val value = if (amount >= 60) "%d:%02d".format(amount / 60, amount % 60) else "${amount}s"
  return (if (seconds >= 0) "+" else "-") + value
}

/**
 * Mesmo cálculo do remote web. [segmentExtraSeconds] = tempo decorrido
 * localmente desde o último state (relógio monotônico na UI), p/ o selo
 * andar entre SSEs sem depender do relógio do celular.
 */
fun pacingInfo(s: RemoteState, segmentExtraSeconds: Int = 0, texts: PacingTexts = PacingTexts()): PacingInfo? {
  val tl = s.timeline
  if (tl.phase.isEmpty() && tl.schedule.isEmpty()) return null // só-ver: sem timeline
  if (!s.settings.timelineEnabled) return PacingInfo(texts.disabled, PacingKind.DISABLED)
  if (!s.settings.timelineAutomatic)
    return PacingInfo(texts.autoDisabled, PacingKind.DISABLED)
  val hasSession = tl.sessionId.isNotBlank() && tl.phase.isNotEmpty() && tl.phase != "idle"
  if (!hasSession) return PacingInfo(texts.notStarted, PacingKind.NOT_STARTED)
  fun durationOf(seg: RemoteTimelineSegment?): Int =
    when (seg?.id) {
      "pre-meeting-timer" -> s.settings.timelineOpeningSeconds.takeIf { it > 0 } ?: 300
      "opening-comments" -> s.settings.openingCommentsSeconds.takeIf { it > 0 } ?: 60
      else -> (seg?.durationSeconds ?: 0).coerceAtLeast(0)
    }
  val active = tl.schedule.firstOrNull { it.id == tl.activeItemId }
  val activeDuration = durationOf(active)
  val known = active != null && (active.durationKnown || activeDuration > 0)
  val running = tl.phase == "running" || tl.phase == "media"
  val segment =
    (tl.segmentElapsedSeconds + if (running) segmentExtraSeconds.coerceAtLeast(0) else 0)
      .coerceAtLeast(0)
  val actual = tl.actualCompletedSeconds.coerceAtLeast(0) + segment
  val planned = tl.completedSeconds.coerceAtLeast(0) + if (known) minOf(segment, activeDuration) else 0
  var delta = actual - planned
  val closingIdx = tl.schedule.indexOfFirst { it.id == "closing-comments" }
  val activeIdx = if (active != null) tl.schedule.indexOf(active) else -1
  val closingUsed =
    "closing-comments" in tl.completedItemIds || tl.activeItemId == "closing-comments"
  // Excesso do estudo pode ser absorvido pelos comentários finais.
  if (closingIdx > 0 && !closingUsed && delta > 0 && activeIdx == closingIdx - 1) {
    delta = maxOf(0, delta - durationOf(tl.schedule[closingIdx]))
  }
  val tolerance = s.settings.timelinePacingToleranceSeconds.takeIf { it > 0 } ?: 30
  val warning = maxOf(tolerance, s.settings.timelinePacingWarningSeconds.takeIf { it > 0 } ?: 120)
  val canPace =
    (known || (tl.phase == "ready" && planned > 0)) &&
      s.settings.timelineUnknownPolicy == "exclude" && tl.unknownSegmentCount == 0
  if (!canPace) return PacingInfo(texts.unknown, PacingKind.UNKNOWN)
  return when {
    delta > tolerance ->
      PacingInfo(
        texts.late(pacingOffset(delta)),
        if (delta > warning) PacingKind.CRITICAL else PacingKind.ATTENTION,
      )
    delta < -tolerance -> PacingInfo(texts.early(pacingOffset(delta)), PacingKind.EARLY)
    else -> PacingInfo(texts.onTime, PacingKind.ON_TIME)
  }
}

/** Automação pendente (pendingAutomation do web): capa ou preparar parte. */
data class PendingAutomation(val kind: String, val label: String)

fun pendingAutomation(s: RemoteState, texts: PacingTexts = PacingTexts()): PendingAutomation? {
  if (s.timeline.pendingCoverAt.isNotBlank())
    return PendingAutomation("cover", texts.pendingCover)
  val prepareId = s.timeline.pendingPartId.trim()
  if (prepareId.isEmpty()) return null
  val title = s.meeting?.program?.firstOrNull { it.id == prepareId }?.title ?: prepareId
  return PendingAutomation("prepare", texts.pendingPrepare(title))
}

// ---- Lower thirds: lote + layout ------------------------------------------

/** Slots visíveis igual speakerSlots() do web: configurado × nomeados, 2–4. */
fun speakerSlotIndices(s: RemoteState): List<Int> {
  val configured = if (s.settings.speakerSlotCount == 4) 4 else 2
  val named =
    s.overlay.speakers.withIndex().lastOrNull {
      it.value.name.isNotBlank() || it.value.description.isNotBlank()
    }?.index?.plus(1) ?: 0
  return (0 until minOf(4, maxOf(configured, named, 2))).toList()
}

fun speakerHasContent(s: RemoteState, index: Int): Boolean {
  val sp = s.overlay.speakers.getOrNull(index) ?: return false
  return sp.name.isNotBlank() || sp.description.isNotBlank()
}

/**
 * Exibir conjunto (ltBatchShow/ltVisibilityBtn): filtra vazias; se o
 * conjunto já está no ar, oculta (toggle). null = nada p/ exibir.
 */
fun lowerBatchSetBody(s: RemoteState, selection: Set<Int>): JSONObject? {
  val named = speakerSlotIndices(s).filter { speakerHasContent(s, it) }
  val indices =
    (if (selection.isEmpty()) named.take(1) else selection.filter { it in named }).sorted()
  if (indices.isEmpty()) return null
  val cur = s.overlay.activeSpeakerIndices.sorted()
  val same = cur == indices
  return JSONObject()
    .put("action", "set")
    .put("indices", JSONArray(if (same) emptyList<Int>() else indices))
}

fun lowerLayoutBody(slotCount: Int, layout: String, longName: String): JSONObject =
  JSONObject()
    .put("action", "layout")
    .put("speakerSlotCount", if (slotCount == 4) 4 else 2)
    .put("lowerThirdLayout", if (layout == "manual") "manual" else "split")
    .put("lowerThirdLongName", if (longName == "grow") "grow" else "shrink")

fun lowerPositionsBody(positions: List<String>): JSONObject =
  JSONObject()
    .put("action", "layout")
    .put(
      "speakerPositions",
      JSONArray((0 until 4).map { positions.getOrNull(it)?.takeIf { p -> p in setOf("left", "center", "right") } ?: "center" }),
    )

// ---- Temporizador: custom, overtime, programado ---------------------------

/** Minutos digitados (timerMinutes do web: 1–180) -> segundos, ou null. */
fun customTimerSeconds(minutesText: String): Int? {
  val min = minutesText.trim().toIntOrNull() ?: return null
  return if (min in 1..180) min * 60 else null
}

/**
 * Overtime: regressivo que passou do zero continua contando p/ cima
 * (elapsed além da duração) — selo "+m:ss" em vez de travar em 0:00.
 * Retorna segundos excedentes ou 0.
 */
fun timerOvertimeSeconds(t: RemoteTimer, extraElapsedSeconds: Int = 0): Int {
  if (t.displayMode != "timer" || t.durationSeconds <= 0) return 0
  val elapsed = t.elapsedSeconds + if (t.isRunning) extraElapsedSeconds.coerceAtLeast(0) else 0
  return (elapsed - t.durationSeconds).coerceAtLeast(0)
}

/**
 * Otimista do timer espelhando o servidor (ops.rs timer_reset/
 * adjust/start/pause). Bloco 25: zerar demorava no APK porque o
 * otimista zerava só `elapsedSeconds` — `elapsedMillis`/`startedAt`
 * velhos reancoravam o LiveClock no valor antigo até o SSE voltar.
 * Aqui toda ação limpa/atualiza a âncora junto: a UI zera no toque.
 */
fun optimisticTimer(t: RemoteTimer, action: String, value: Int = 0, mode: String = ""): RemoteTimer {
  fun reset(timer: RemoteTimer) =
    timer.copy(
      status = "idle",
      remainingSeconds = timer.durationSeconds,
      elapsedSeconds = 0,
      elapsedMillis = 0L,
      startedAt = "",
      zeroAt = "",
    )
  return when (action) {
    // startedAt velho faria o exato contar o tempo pausado; sem ele a
    // âncora nasce do elapsedMillis pausado e o SSE confirma a fase.
    "start" -> t.copy(status = "running", startedAt = "", zeroAt = "")
    "pause" -> t.copy(status = "paused", startedAt = "")
    "reset" -> reset(t)
    "setDuration" -> reset(t.copy(durationSeconds = value.coerceAtLeast(1)))
    // Servidor também reseta ao trocar o modo.
    "displayMode" -> reset(t.copy(displayMode = mode.ifBlank { t.displayMode }))
    "adjust" -> {
      val baseMs = if (t.elapsedMillis != 0L) t.elapsedMillis else t.elapsedSeconds * 1000L
      if (t.displayMode == "stopwatch") {
        val elapsedMs = (baseMs + value * 1000L).coerceAtLeast(0L)
        t.copy(
          elapsedMillis = elapsedMs,
          elapsedSeconds = (elapsedMs / 1000L).toInt(),
          remainingSeconds = (elapsedMs / 1000L).toInt(),
          startedAt = "",
        )
      } else {
        val remainingMs = (t.durationSeconds * 1000L - baseMs + value * 1000L).coerceAtLeast(0L)
        val elapsedMs = t.durationSeconds * 1000L - remainingMs
        t.copy(
          elapsedMillis = elapsedMs,
          elapsedSeconds = Math.floorDiv(elapsedMs, 1000L).toInt(),
          remainingSeconds = ((remainingMs + 999L) / 1000L).toInt(),
          startedAt = "",
        )
      }
    }
    else -> t
  }
}

/**
 * Horário da reunião de hoje (meetingStartTodayRemote): manual das
 * settings ou hub (/api/calendar meetingTimes). Retorna "HH:mm" ou null
 * se hoje não é dia de reunião / sem horário.
 */
fun meetingTimeToday(
  settings: RemoteSettings,
  calendar: JSONObject?,
  todayDayOfWeek: Int, // JS getDay(): 0=domingo … 6=sábado
): String? {
  val mt = calendar?.optJSONObject("meetingTimes")
  val midweekDay = mt?.optInt("midweekDay", -1) ?: -1
  val weekendDay = mt?.optInt("weekendDay", -1) ?: -1
  val isMeetingDay = mt != null && (midweekDay == todayDayOfWeek || weekendDay == todayDayOfWeek)
  val time =
    if (settings.meetingTimeSource == "manual") {
      if (!isMeetingDay) return null
      settings.meetingTimeManual
    } else {
      if (!isMeetingDay) return null
      (if (weekendDay == todayDayOfWeek) mt?.optString("weekendTime") else mt?.optString("midweekTime"))
        .orEmpty()
        .take(5)
    }
  return time.takeIf { Regex("""\d{2}:\d{2}""").matches(it.trim()) }?.trim()
}

/** Segundos até zerar no horário-alvo; null se já passou (iniciar agora). */
fun scheduledCountdownSeconds(nowEpochMs: Long, targetEpochMs: Long): Int? {
  val diff = targetEpochMs - nowEpochMs
  return if (diff <= 0) null else maxOf(1, (diff / 1000).toInt())
}

/** Controles válidos para cada displayMode (timer | stopwatch | clock), espelho do painel. */
data class TimerModeCapabilities(
  val isClock: Boolean,
  val isStopwatch: Boolean,
  val isCountdown: Boolean,
  val showTransport: Boolean,
  val showPresetsAndManual: Boolean,
  val showScheduleButton: Boolean,
  val showAutoCoverToggle: Boolean,
  val showProgress: Boolean,
)

fun timerModeCapabilities(displayMode: String): TimerModeCapabilities =
  when (displayMode) {
    "clock" ->
      TimerModeCapabilities(
        isClock = true,
        isStopwatch = false,
        isCountdown = false,
        showTransport = false,
        showPresetsAndManual = false,
        showScheduleButton = false,
        showAutoCoverToggle = false,
        showProgress = false,
      )
    "stopwatch" ->
      TimerModeCapabilities(
        isClock = false,
        isStopwatch = true,
        isCountdown = false,
        showTransport = true,
        showPresetsAndManual = true,
        showScheduleButton = false,
        showAutoCoverToggle = false,
        showProgress = false,
      )
    else ->
      TimerModeCapabilities(
        isClock = false,
        isStopwatch = false,
        isCountdown = true,
        showTransport = true,
        showPresetsAndManual = true,
        showScheduleButton = true,
        showAutoCoverToggle = true,
        showProgress = true,
      )
  }

// ---- Desfazer (undo) --------------------------------------------------------

data class OverlaySnapshot(
  val visible: Boolean,
  val mode: String,
  val selectedPartId: String,
  val activePartId: String,
  val activeSpeakerIndices: List<Int>,
  val videoUrl: String,
)

fun overlaySnapshot(s: RemoteState): OverlaySnapshot =
  OverlaySnapshot(
    visible = s.overlay.visible,
    mode = s.overlay.mode,
    selectedPartId = s.overlay.selectedPartId,
    activePartId = s.overlay.activePartId,
    activeSpeakerIndices = s.overlay.activeSpeakerIndices,
    videoUrl = s.overlay.video.url,
  )

data class UndoStep(val path: String, val body: JSONObject)

/** undoSteps() do web: volta cena/lower/seleção anteriores (vídeo não volta). */
fun undoSteps(prev: OverlaySnapshot, cur: OverlaySnapshot): List<UndoStep> {
  val steps = mutableListOf<UndoStep>()
  fun sceneKey(x: OverlaySnapshot) =
    listOf(x.visible, x.mode, x.activePartId, x.activeSpeakerIndices, x.videoUrl).toString()
  if (sceneKey(prev) != sceneKey(cur)) {
    when {
      prev.visible && prev.mode in setOf("cover", "timer", "qr") ->
        steps += UndoStep("/api/action", JSONObject().put("action", prev.mode))
      prev.visible && prev.mode == "part" ->
        steps +=
          UndoStep(
            "/api/action",
            JSONObject()
              .put("action", "part")
              .put("partId", prev.activePartId.ifBlank { prev.selectedPartId }),
          )
      !prev.visible && prev.activeSpeakerIndices.isNotEmpty() -> {
        steps += UndoStep("/api/action", JSONObject().put("action", "hide"))
        // Set absoluto único (igual remote web): toggles em fila se
        // coalesciam e o undo restaurava só o último lower.
        steps +=
          UndoStep(
            "/api/speaker",
            JSONObject()
              .put("action", "set")
              .put("indices", JSONArray(prev.activeSpeakerIndices)),
          )
      }
      else -> steps += UndoStep("/api/action", JSONObject().put("action", "hide"))
    }
  }
  val sceneSetsSelected =
    if (prev.visible && prev.mode == "part") prev.activePartId.ifBlank { prev.selectedPartId }
    else cur.selectedPartId
  if (prev.selectedPartId.isNotEmpty() && prev.selectedPartId != sceneSetsSelected) {
    steps +=
      UndoStep(
        "/api/action",
        JSONObject().put("action", "select").put("partId", prev.selectedPartId),
      )
  }
  return steps
}

// ---- Bloco 13: próxima deixa, seleção da timeline, timer guiado -----------

/**
 * Alvo do botão Próxima deixa (nextCue do servidor / nextPart do /remote):
 * parte seguinte à selecionada; sem seleção, a primeira. null = última/sem
 * programa (botão desabilitado, igual ao remote web).
 */
fun nextCueTarget(s: RemoteState): RemotePart? {
  val program = s.meeting?.program.orEmpty()
  if (program.isEmpty()) return null
  val idx = program.indexOfFirst { it.id == s.overlay.selectedPartId }
  return program.getOrNull(idx + 1)
}

/**
 * Segmento pré-selecionado (tracejado do painel): no máximo um. A escolha
 * explícita do operador (toque) vence; depois o esperado do servidor;
 * ocioso, a pré-seleção do servidor (selectedItemId: temporizador
 * pré-reunião ou cântico inicial — ao reiniciar a timeline e ao
 * carregar a semana ela já vem selecionada, igual ao painel; o app
 * não lia esse campo e nada aparecia selecionado); sem bloco ativo,
 * a parte selecionada. Nunca o próprio bloco ativo (dois coloridos
 * = bug, regra do painel).
 */
fun timelinePreselectedId(s: RemoteState, localPickId: String = ""): String {
  val tl = s.timeline
  val ids = tl.schedule.map { it.id }.toSet()
  val selectedSegId =
    tl.schedule.firstOrNull { it.kind == "part" && it.partId == s.overlay.selectedPartId }?.id
      .orEmpty()
  val candidates =
    listOf(
      localPickId,
      tl.expectedItemId,
      if (tl.phase == "idle" || tl.phase.isEmpty()) tl.selectedItemId else "",
      if (tl.activeItemId.isEmpty()) selectedSegId else "",
    )
  return candidates.firstOrNull { it.isNotEmpty() && it != tl.activeItemId && it in ids }.orEmpty()
}

enum class GuidedTimerStart { SHOW_ONLY, START_NOW, ASK_SCHEDULE }

/**
 * Iniciar temporizador guiado igual painel/remote: relógio só mostra;
 * com horário de reunião futuro, oferece agora × programado (zerar no
 * horário); sem horário ou já passou, inicia agora (manual).
 */
fun guidedTimerStart(
  displayMode: String,
  meetingTargetMs: Long,
  nowMs: Long,
  alreadyScheduled: Boolean = false,
): GuidedTimerStart =
  when {
    displayMode == "clock" -> GuidedTimerStart.SHOW_ONLY
    alreadyScheduled -> GuidedTimerStart.ASK_SCHEDULE
    meetingTargetMs > nowMs -> GuidedTimerStart.ASK_SCHEDULE
    else -> GuidedTimerStart.START_NOW
  }
