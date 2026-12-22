package com.example.ui.remote

import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import com.example.core.MonotonicAnchor
import com.example.core.RemoteState
import com.example.core.RemoteTimer
import com.example.core.ServerOffsetEstimator
import com.example.core.parseIsoEpochMs

/**
 * Relógio vivo ÚNICO da tela do remote: uma âncora monotônica por
 * domínio (timer da parte/comentários, segmento da timeline, posição
 * da mídia) reconciliada com o servidor em [reconcile]. Bloco 16: o
 * tick de exibição só é escrito quando algum segundo VISÍVEL vira
 * (timer/segmento/mídia/relógio) — antes cada folha que lia o tick
 * (resumo da Timeline, detalhe de mídia, guiado) recompunha 4×/s
 * mostrando o mesmo segundo. Handler de clique lê [freshNowMs]
 * (sem snapshot), então seek ±10/15 s continua preciso.
 * Antes cada componente (card, barra No ar, timeline) ancorava sozinho
 * e os segundos viravam fora de fase entre eles.
 */
class LiveClock {
  val tickMs = mutableLongStateOf(runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L))
  // Instante fresco p/ handlers (não é snapshot: não dispara recomposição).
  private var freshNowMs: Long = tickMs.longValue
  private var lastVisibleSignature: String = ""
  private val serverOffset = ServerOffsetEstimator()
  private val timerAnchor = MonotonicAnchor()
  private val segmentAnchor = MonotonicAnchor()
  private val mediaAnchor = MonotonicAnchor()

  /** Precisa de tick periódico? Snapshot: o loop da tela é chaveado
   * nisto, não no state inteiro (SSE/telemetria reiniciava o delay). */
  val needsTickState = mutableStateOf(false)
  val needsTick: Boolean get() = needsTickState.value

  fun reconcile(s: RemoteState?, nowMs: Long = SystemClock.elapsedRealtime()) {
    if (s == null) {
      needsTickState.value = false
      return
    }
    val t = s.timer
    // Bloco 18: offset servidor−aparelho dos serverNow; rodando, o
    // elapsed verdadeiro sai do startedAt (exato como no painel),
    // não da amostra elapsedMillis já velha do trânsito/render —
    // era o atraso de 1–2 s do cronômetro/temporizador no app.
    serverOffset.observe(s.serverNowMs, System.currentTimeMillis())
    val sampledMs =
      if (t.elapsedMillis > 0L) t.elapsedMillis else t.elapsedSeconds * 1000L
    val exactMs =
      if (t.isRunning) {
        parseIsoEpochMs(t.startedAt)?.let {
          serverOffset.elapsedMs(it, System.currentTimeMillis())
        }
      } else {
        null
      }
    // Sanidade: exato só vale perto da amostra (offset errado por
    // relógio torto não pode jogar o timer pra longe).
    val timerBaseMs =
      if (exactMs != null && kotlin.math.abs(exactMs - sampledMs) <= 5_000L) exactMs
      else sampledMs
    timerAnchor.reconcile(
      newKey = "${t.startedAt}|${t.durationSeconds}|${t.displayMode}",
      serverValueMs = timerBaseMs,
      isRunning = t.isRunning,
      nowMs = nowMs,
      // Com base exata, tolerância curta: corrige fase em ~0,25 s
      // em vez de aceitar até 1,5 s de divergência.
      toleranceMs = if (exactMs != null) 250L else 1_500L,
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
    needsTickState.value =
      t.isRunning || t.displayMode == "clock" ||
        tl.phase == "running" || tl.phase == "media" ||
        ((v.playing || v.desiredPlaying) && mediaOnAir(s))
    advanceTick(nowMs, force = true)
  }

  /**
   * Avança o relógio: [freshNowMs] sempre; o tick de exibição só
   * quando a assinatura dos segundos visíveis muda (ou [force] numa
   * reconciliação com âncora nova). Retorna se a UI precisa recompor.
   */
  fun advanceTick(nowMs: Long, force: Boolean = false): Boolean {
    freshNowMs = nowMs
    val sig =
      listOf(timerAnchor, segmentAnchor, mediaAnchor)
        .joinToString("|") { "${it.key}:${it.valueMs(nowMs) / 1000L}:${it.running}" } +
        "|wall:${nowMs / 1000L}"
    if (!force && sig == lastVisibleSignature) return false
    // force só escreve se algo visível mudou de fato (reconcile de
    // telemetria a cada ~1 s não pode recompor as folhas à toa).
    if (sig == lastVisibleSignature && tickMs.longValue != 0L) return false
    lastVisibleSignature = sig
    tickMs.longValue = nowMs
    return true
  }

  private fun nowForRead(): Long {
    // Subscreve o tick (recompõe na virada do segundo) mas calcula
    // com o instante fresco: handler e composição veem o mesmo valor.
    tickMs.longValue
    return maxOf(freshNowMs, tickMs.longValue)
  }

  /** Elapsed do timer em ms (lê o tick: recompõe só a folha). */
  fun timerElapsedMs(t: RemoteTimer): Long {
    val now = nowForRead()
    return if (timerAnchor.key.isEmpty()) {
      if (t.elapsedMillis > 0L) t.elapsedMillis else t.elapsedSeconds * 1000L
    } else {
      timerAnchor.valueMs(now)
    }
  }

  /** Segundos além da base do servidor p/ overtime/pacing. */
  fun timerExtraSeconds(t: RemoteTimer): Int {
    val now = nowForRead()
    return if (timerAnchor.key.isEmpty()) 0
    else timerAnchor.extraSeconds(t.elapsedSeconds, now)
  }

  fun segmentExtraSeconds(segmentElapsedSeconds: Int): Int {
    val now = nowForRead()
    return if (segmentAnchor.key.isEmpty()) 0
    else segmentAnchor.extraSeconds(segmentElapsedSeconds, now)
  }

  /** Posição da mídia interpolada entre telemetrias, sem voltar. */
  fun mediaPositionSeconds(serverSeconds: Double): Double {
    val now = nowForRead()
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
