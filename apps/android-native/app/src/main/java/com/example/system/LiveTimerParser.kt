package com.example.system

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class RawStatePayload(
  val timer: RawTimer? = null,
  val overlay: RawOverlay? = null,
  val meeting: RawMeeting? = null,
  val operation: RawOperation? = null,
)

@Serializable
private data class RawOperation(val timeline: RawTimeline? = null)

@Serializable
private data class RawTimeline(
  val phase: String = "",
  val activeItemId: String = "",
  val expectedItemId: String = "",
  val selectedItemId: String = "",
  val schedule: List<RawSegment> = emptyList(),
)

@Serializable
private data class RawSegment(
  val id: String = "",
  val kind: String = "",
  val title: String = "",
)

@Serializable
private data class RawTimer(
  val status: String = "idle",
  val displayMode: String = "timer",
  val durationSeconds: Long = 0L,
  val remainingSeconds: Long = 0L,
  val elapsedSeconds: Long = 0L,
  val startedAt: String = "",
)

@Serializable
private data class RawOverlay(
  val visible: Boolean = false,
  val mode: String = "",
  val activePartId: String = "",
)

@Serializable
private data class RawMeeting(
  val program: List<RawProgramItem> = emptyList(),
)

@Serializable
private data class RawProgramItem(
  val id: String = "",
  val title: String = "",
)

data class LiveTimerSnapshot(
  val status: String = "idle",
  val displayMode: String = "timer",
  val durationSeconds: Long = 0L,
  val remainingSeconds: Long = 0L,
  val elapsedSeconds: Long = 0L,
  val startedAtEpochMs: Long? = null,
  val activeOverlayLabel: String = "",
  val overlayVisible: Boolean = false,
  /** Parte no ar (`overlay.activePartId`), mesmo com overlay oculto. */
  val activePartId: String = "",
  /** Etapa da timeline (ativa, ou pré-selecionada/esperada ociosa). */
  val stageLabel: String = "",
  val stageKind: String = "",
  val timelinePhase: String = "",
) {
  /** Sentido do relógio: temporizador regressivo × cronômetro. */
  val isCountdown: Boolean get() = displayMode == "timer"
  val isClock: Boolean get() = displayMode == "clock"
  /**
   * Reunião em andamento p/ gate de update: timer rodando, PAUSADO ou
   * esperando (pausa no meio da parte continua sendo reunião), algo no ar
   * no overlay, ou parte ativa. Status desconhecido ≠ idle também conta
   * (fail-closed).
   */
  val meetingActive: Boolean
    get() =
      status in setOf("running", "paused", "waiting") ||
        (status.isNotBlank() && status != "idle") ||
        overlayVisible ||
        activePartId.isNotBlank()
  val isRunning: Boolean
    get() = status == "running"

  fun currentSeconds(nowEpochMs: Long = System.currentTimeMillis()): Long {
    if (!isRunning || startedAtEpochMs == null) {
      return if (displayMode == "stopwatch") elapsedSeconds.coerceAtLeast(0L)
      else remainingSeconds.coerceAtLeast(0L)
    }
    val elapsedSinceStart = max(0L, (nowEpochMs - startedAtEpochMs) / 1000L)
    return if (displayMode == "stopwatch") {
      elapsedSinceStart
    } else {
      durationSeconds - elapsedSinceStart
    }
  }
}

object LiveTimerParser {
  private val json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
  }

  fun parseStateJson(rawJson: String, coverLabel: String = "Capa"): LiveTimerSnapshot? =
    runCatching {
      val parsed = json.decodeFromString<RawStatePayload>(rawJson)
      val timer = parsed.timer ?: return@runCatching null
      val overlay = parsed.overlay
      val partTitle =
        if (overlay != null && overlay.visible) {
          when {
            overlay.activePartId.isNotBlank() ->
              parsed.meeting?.program?.firstOrNull { it.id == overlay.activePartId }?.title.orEmpty()
                .ifBlank { overlay.mode }
            overlay.mode == "cover" -> coverLabel
            overlay.mode.isNotBlank() -> overlay.mode
            else -> ""
          }
        } else {
          ""
        }

      // Etapa no sentido da timeline: ativa vence; ociosa, a
      // pré-selecionada (temporizador/cântico) ou a esperada.
      val tl = parsed.operation?.timeline
      val stageId =
        listOf(tl?.activeItemId, tl?.selectedItemId, tl?.expectedItemId)
          .firstOrNull { !it.isNullOrBlank() }.orEmpty()
      val stage = tl?.schedule?.firstOrNull { it.id == stageId }

      LiveTimerSnapshot(
        status = timer.status,
        displayMode = timer.displayMode,
        durationSeconds = timer.durationSeconds,
        remainingSeconds = timer.remainingSeconds,
        elapsedSeconds = timer.elapsedSeconds,
        startedAtEpochMs = parseIsoTimestampMs(timer.startedAt),
        activeOverlayLabel = partTitle,
        overlayVisible = overlay?.visible == true,
        activePartId = overlay?.activePartId.orEmpty(),
        stageLabel = stage?.title.orEmpty(),
        stageKind = stage?.kind.orEmpty(),
        timelinePhase = tl?.phase.orEmpty(),
      )
    }.getOrNull()

  fun formatSeconds(seconds: Long): String {
    val neg = seconds < 0L
    val total = abs(seconds)
    val mins = total / 60L
    val secs = total % 60L
    val formatted = String.format(Locale.US, "%02d:%02d", mins, secs)
    return if (neg) "-$formatted" else formatted
  }

  fun parseIsoTimestampMs(raw: String?): Long? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty()) return null
    val normalized =
      text
        .replace(Regex("\\.\\d+"), "")
        .replace(Regex("([+-]\\d{2}):(\\d{2})$"), "$1$2")
    val patterns =
      listOf(
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ssZ",
        "yyyy-MM-dd'T'HH:mm:ss",
      )
    for (pattern in patterns) {
      val fmt = SimpleDateFormat(pattern, Locale.US)
      if (pattern.endsWith("'Z'") || !normalized.contains('+') && !normalized.drop(10).contains('-')) {
        fmt.timeZone = TimeZone.getTimeZone("UTC")
      }
      val parsed = runCatching { fmt.parse(normalized)?.time }.getOrNull()
      if (parsed != null) return parsed
    }
    return null
  }
}
