package com.example.ui.remote

import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import com.example.core.MonotonicAnchor
import com.example.core.RemoteState
import com.example.core.RemoteTimer

/**
 * Relógio vivo ÚNICO da tela do remote: uma âncora monotônica por
 * domínio (timer da parte/comentários, segmento da timeline, posição
 * da mídia) reconciliada com o servidor em [reconcile]. Só as folhas
 * que leem [tickMs] recompõem a cada 250 ms — a tela inteira não.
 * Antes cada componente (card, barra No ar, timeline) ancorava sozinho
 * e os segundos viravam fora de fase entre eles.
 */
class LiveClock {
  val tickMs = mutableLongStateOf(SystemClock.elapsedRealtime())
  private val timerAnchor = MonotonicAnchor()
  private val segmentAnchor = MonotonicAnchor()
  private val mediaAnchor = MonotonicAnchor()

  /** Precisa de tick periódico? (timer rodando ou mídia tocando) */
  var needsTick: Boolean = false
    private set

  fun reconcile(s: RemoteState?, nowMs: Long = SystemClock.elapsedRealtime()) {
    if (s == null) {
      needsTick = false
      return
    }
    val t = s.timer
    val timerBaseMs =
      if (t.elapsedMillis > 0L) t.elapsedMillis else t.elapsedSeconds * 1000L
    timerAnchor.reconcile(
      newKey = "${t.startedAt}|${t.durationSeconds}|${t.displayMode}",
      serverValueMs = timerBaseMs,
      isRunning = t.isRunning,
      nowMs = nowMs,
    )
    val tl = s.timeline
    segmentAnchor.reconcile(
      newKey = "${tl.sessionId}|${tl.activeItemId}|${tl.phase}",
      serverValueMs = tl.segmentElapsedSeconds * 1000L,
      isRunning = tl.phase == "running" || tl.phase == "media",
      nowMs = nowMs,
    )
    val v = s.overlay.video
    mediaAnchor.reconcile(
      newKey = v.sessionId,
      serverValueMs = (v.currentTimeSeconds * 1000.0).toLong(),
      // desiredPlaying: acabou de pôr a mídia e a telemetria ainda não
      // confirmou playing — o tempo já anda (nada de 0:00 travado).
      isRunning = (v.playing || v.desiredPlaying) && mediaOnAir(s),
      nowMs = nowMs,
      toleranceMs = 1_200L,
      neverBackwards = true,
    )
    needsTick =
      t.isRunning || t.displayMode == "clock" ||
        tl.phase == "running" || tl.phase == "media" ||
        ((v.playing || v.desiredPlaying) && mediaOnAir(s))
    tickMs.longValue = nowMs
  }

  /** Elapsed do timer em ms (lê o tick: recompõe só a folha). */
  fun timerElapsedMs(t: RemoteTimer): Long {
    val now = tickMs.longValue
    return if (timerAnchor.key.isEmpty()) {
      if (t.elapsedMillis > 0L) t.elapsedMillis else t.elapsedSeconds * 1000L
    } else {
      timerAnchor.valueMs(now)
    }
  }

  /** Segundos além da base do servidor p/ overtime/pacing. */
  fun timerExtraSeconds(t: RemoteTimer): Int {
    val now = tickMs.longValue
    return if (timerAnchor.key.isEmpty()) 0
    else timerAnchor.extraSeconds(t.elapsedSeconds, now)
  }

  fun segmentExtraSeconds(segmentElapsedSeconds: Int): Int {
    val now = tickMs.longValue
    return if (segmentAnchor.key.isEmpty()) 0
    else segmentAnchor.extraSeconds(segmentElapsedSeconds, now)
  }

  /** Posição da mídia interpolada entre telemetrias, sem voltar. */
  fun mediaPositionSeconds(serverSeconds: Double): Double {
    val now = tickMs.longValue
    return if (mediaAnchor.key.isEmpty()) serverSeconds
    else mediaAnchor.valueMs(now) / 1000.0
  }
}

/**
 * Duração efetiva da mídia no ar: a do servidor quando já veio; antes
 * da 1ª telemetria ela é 0 e o tempo ficava "0:00" — usa a duração
 * conhecida do item/cântico correspondente.
 */
internal fun effectiveMediaDurationSeconds(s: RemoteState): Double {
  val v = s.overlay.video
  if (v.durationSeconds > 0) return v.durationSeconds
  val item =
    s.mediaItems.firstOrNull { it.sourceId == v.sourceId || it.id == v.sourceId }
      ?: s.meeting?.mediaLibrary?.firstOrNull { it.sourceId == v.sourceId || it.id == v.sourceId }
  if (item != null && item.durationSeconds > 0) return item.durationSeconds.toDouble()
  val song =
    (s.meeting?.songs.orEmpty() + s.meeting?.watchtowerSongs.orEmpty())
      .firstOrNull { it.sourceId == v.sourceId || it.id == v.sourceId }
  return song?.durationSeconds?.toDouble() ?: 0.0
}
