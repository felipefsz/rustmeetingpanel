package com.example.ui.remote

import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import com.example.core.MonotonicAnchor
import com.example.core.RemoteState
import com.example.core.displaySongs
import com.example.core.RemoteTimer
import com.example.core.RemoteVideo
import com.example.core.ServerOffsetEstimator
import com.example.core.mediaAnchorBaseMs
import com.example.core.mediaExtrapolates
import com.example.core.parseIsoEpochMs
import com.example.core.pendingSeekBaseSeconds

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
  // Bloco 27: tick POR DOMÍNIO. Antes um tick único: a virada do
  // segundo da mídia recompunha as folhas do timer/segmento (e a do
  // timer, as da mídia), e o segundo de parede entrava sempre na
  // assinatura — até 2 escritas/s mostrando o mesmo segundo quando a
  // fase da âncora não coincidia com a do relógio monotônico.
  // tickMs segue como espelho (teste/compat), sem leitor em produção.
  private val timerTickMs = mutableLongStateOf(tickMs.longValue)
  private val segmentTickMs = mutableLongStateOf(tickMs.longValue)
  private val mediaTickMs = mutableLongStateOf(tickMs.longValue)
  // Instante fresco p/ handlers (não é snapshot: não dispara recomposição).
  private var freshNowMs: Long = tickMs.longValue
  private var lastTimerKey: String? = null
  private var lastSegmentKey: String? = null
  private var lastMediaKey: String? = null
  private var lastTimerSec = Long.MIN_VALUE
  private var lastSegmentSec = Long.MIN_VALUE
  private var lastMediaSec = Long.MIN_VALUE
  private var lastTimerRunning: Boolean? = null
  private var lastSegmentRunning: Boolean? = null
  private var lastMediaRunning: Boolean? = null
  private val serverOffset = ServerOffsetEstimator()
  private val timerAnchor = MonotonicAnchor()
  private val segmentAnchor = MonotonicAnchor()
  private val mediaAnchor = MonotonicAnchor()
  // Trava do DOWN (crítico bloco 22): state/telemetria em voo que
  // pousa depois do freeze não reancora running até LIVE/POLLING.
  private var frozen = false
  // Seek pedido por este aparelho, ainda não confirmado (seekRevision
  // não subiu): a posição exibida e a base do próximo ±10/15 usam o
  // alvo pendente extrapolado por até 3 s — sem isto o 2º toque
  // rápido repetia o mesmo alvo absoluto (sem efeito) e o slider
  // ficava na posição velha até o state voltar.
  private var pendingSeekSession: String = ""
  private var pendingSeekPositionSeconds: Double? = null
  private var pendingSeekAtMs: Long = 0L
  private var pendingSeekPlaying: Boolean = false
  private var lastSeekRevision: Long? = null

  fun notePendingSeek(
    sessionId: String,
    positionSeconds: Double,
    playing: Boolean,
    nowMs: Long = System.currentTimeMillis(),
    monotonicMs: Long = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L),
  ) {
    pendingSeekSession = sessionId
    pendingSeekPositionSeconds = positionSeconds
    pendingSeekAtMs = nowMs
    pendingSeekPlaying = playing
    // Âncora otimista: pousa JÁ no alvo, congelada (dono ainda
    // buscando; servidor confirma em "loading" no mesmo alvo e só
    // anda no report "playing" do dono). Sem isto a âncora seguia
    // na posição velha e o player perseguia o lugar errado até a
    // confirmação; extrapolar adiantava e voltava no pouso.
    if (sessionId.isNotEmpty()) {
      mediaAnchor.reconcile(
        newKey = sessionId,
        serverValueMs = (positionSeconds * 1000.0).toLong().coerceAtLeast(0L),
        isRunning = false,
        nowMs = monotonicMs,
        exactWhenStopped = true,
      )
    }
  }

  private fun clearPendingSeek() {
    pendingSeekSession = ""
    pendingSeekPositionSeconds = null
    pendingSeekPlaying = false
  }

  /** Precisa de tick periódico? Snapshot: o loop da tela é chaveado
   * nisto, não no state inteiro (SSE/telemetria reiniciava o delay). */
  val needsTickState = mutableStateOf(false)
  val needsTick: Boolean get() = needsTickState.value

  /** Offset aprendido na RECEPÇÃO do SSE (antes do parse/render). */
  fun observeServerNow(serverNowMs: Long, receiptWallMs: Long) {
    serverOffset.observe(serverNowMs, receiptWallMs)
  }

  /** Relógio do servidor estimado agora (offset do serverNow), ou
   *  o do aparelho sem amostra — p/ o aviso de expiração da sessão,
   *  cuja expiração é timestamp do PC (bloco 36). */
  fun serverNowMs(wallMs: Long = System.currentTimeMillis()): Long =
    serverOffset.serverNowMs(wallMs) ?: wallMs

  fun reconcile(
    s: RemoteState?,
    nowMs: Long = SystemClock.elapsedRealtime(),
    receiptWallMs: Long? = null,
  ) {
    if (s == null) {
      needsTickState.value = false
      return
    }
    if (receiptWallMs != null) observeServerNow(s.serverNowMs, receiptWallMs)
    val tl = s.timeline
    reconcileClocks(
      timer = s.timer,
      segmentKey = "${tl.sessionId}|${tl.activeItemId}|${tl.phase}",
      segmentElapsedSeconds = tl.segmentElapsedSeconds,
      segmentRunning = tl.phase == "running" || tl.phase == "media",
      video = s.overlay.video,
      mediaRunning =
        (s.overlay.video.playing || s.overlay.video.desiredPlaying) && mediaOnAir(s),
      serverNowMs = s.serverNowMs,
      nowMs = nowMs,
      receiptWallMs = receiptWallMs,
    )
  }

  /**
   * Tick de 1 s (fingerprint igual): reconcilia só os relógios a
   * partir dos campos crus, sem parsear o state inteiro.
   */
  fun reconcileTick(
    timer: RemoteTimer,
    segmentKey: String,
    segmentElapsedSeconds: Int,
    segmentRunning: Boolean,
    video: RemoteVideo,
    mediaRunning: Boolean,
    serverNowMs: Long,
    nowMs: Long = SystemClock.elapsedRealtime(),
  ) = reconcileClocks(
    timer, segmentKey, segmentElapsedSeconds, segmentRunning,
    video, mediaRunning, serverNowMs, nowMs,
  )

  /**
   * Conexão caiu (DOWN): congela a âncora de mídia no valor atual —
   * sem isto a minutagem extrapolava p/ sempre com o servidor
   * desligado (bloco 22). Ao voltar, a telemetria/state fresco
   * reancora e o player faz join-seek único.
   */
  fun freezeMedia(nowMs: Long = SystemClock.elapsedRealtime()) {
    frozen = true
    clearPendingSeek()
    for (anchor in listOf(mediaAnchor, timerAnchor, segmentAnchor)) {
      if (anchor.key.isEmpty() || !anchor.running) continue
      anchor.reconcile(
        newKey = anchor.key,
        serverValueMs = anchor.valueMs(nowMs),
        isRunning = false,
        nowMs = nowMs,
      )
    }
    needsTickState.value = false
    advanceTick(nowMs, force = true)
  }

  /** LIVE/POLLING de novo: libera a trava; state fresco reancora. */
  fun unfreeze() {
    frozen = false
  }

  /** Telemetria SSE `video`: só a âncora de mídia (+ offset). */
  fun reconcileTelemetry(
    video: RemoteVideo,
    mediaRunning: Boolean,
    serverNowMs: Long,
    receiptWallMs: Long,
    nowMs: Long = SystemClock.elapsedRealtime(),
  ) {
    observeServerNow(serverNowMs, receiptWallMs)
    reconcileMedia(video, serverNowMs, mediaRunning, nowMs, receiptWallMs)
    if (mediaRunning && !frozen) needsTickState.value = true
    advanceTick(nowMs, force = true)
  }

  private fun reconcileClocks(
    timer: RemoteTimer,
    segmentKey: String,
    segmentElapsedSeconds: Int,
    segmentRunning: Boolean,
    video: RemoteVideo,
    mediaRunning: Boolean,
    serverNowMs: Long,
    nowMs: Long,
    receiptWallMs: Long? = null,
  ) {
    if (frozen) return
    val t = timer
    // Bloco 18: offset servidor−aparelho dos serverNow (observado na
    // recepção); rodando, o elapsed verdadeiro sai do startedAt
    // (exato como no painel), não da amostra elapsedMillis já velha
    // do trânsito/render — era o atraso de 1–2 s no app.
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
    segmentAnchor.reconcile(
      newKey = segmentKey,
      serverValueMs = segmentElapsedSeconds * 1000L,
      isRunning = segmentRunning,
      nowMs = nowMs,
    )
    reconcileMedia(video, serverNowMs, mediaRunning, nowMs, receiptWallMs)
    needsTickState.value =
      t.isRunning || t.displayMode == "clock" || segmentRunning || mediaRunning
    advanceTick(nowMs, force = true)
  }

  private fun reconcileMedia(
    v: RemoteVideo,
    serverNowMs: Long,
    mediaRunning: Boolean,
    nowMs: Long,
    receiptWallMs: Long? = null,
  ) {
    if (frozen) return
    // Seek confirmado (seekRevision subiu) ou pausa depois do seek:
    // a âncora do servidor volta a mandar, pendente sai.
    if (lastSeekRevision != null && v.seekRevision != lastSeekRevision) {
      clearPendingSeek()
    }
    lastSeekRevision = v.seekRevision
    if (pendingSeekPositionSeconds != null && v.playing != pendingSeekPlaying) {
      clearPendingSeek()
    }
    // Seek otimista ainda não confirmado: snapshot/telemetria com a
    // posição PRÉ-seek não pode reancorar p/ trás (a âncora já está
    // no alvo). Expira em 3 s (comando falhou: servidor volta a
    // mandar); seekRevision nova limpa acima e confirma de verdade.
    if (pendingSeekPositionSeconds != null && pendingSeekSession == v.sessionId) {
      if (System.currentTimeMillis() - pendingSeekAtMs > 3_000L) {
        clearPendingSeek()
      } else {
        return
      }
    }
    // Só extrapola com reprodução confirmada (playing + status
    // "playing"), igual ao painel: no comando o servidor já marca
    // playing com status "loading" e extrapolar daí adiantava a
    // âncora pelo tempo de carga do overlay (bloco 20, medido).
    val confirmed = mediaExtrapolates(v.playing, v.status)
    // Amostra envelhecida até o relógio do servidor NA RECEPÇÃO
    // (offset aprendido), não só até o serverNow do snapshot:
    // ancorar a base do serverNow no instante da recepção deixava
    // o app atrás pelo trânsito SSE+parse. Clamp: nunca antes do
    // serverNow nem mais de 5 s além dele (offset torto).
    val anchorServerNowMs =
      receiptWallMs?.let { serverOffset.serverNowMs(it) }
        ?.coerceIn(serverNowMs, serverNowMs + 5_000L)
        ?: serverNowMs
    mediaAnchor.reconcile(
      newKey = v.sessionId,
      serverValueMs =
        mediaAnchorBaseMs(
          v.currentTimeSeconds, v.telemetryAtMs, anchorServerNowMs, confirmed,
        ),
      isRunning = mediaRunning && confirmed,
      nowMs = nowMs,
      toleranceMs = 400L,
      neverBackwards = true,
      // Mesma amostra nunca reancora p/ trás (slider de volume);
      // seek sobe seekRevision/telemetryAt e reancora de verdade.
      sampleKey =
        if (v.telemetryAtMs > 0L) "${v.telemetryAtMs}|${v.seekRevision}" else "",
      // Pause/loading: posição do servidor é exata (ms), sem
      // congelar no previsto local.
      exactWhenStopped = true,
    )
  }

  /**
   * Avança o relógio: [freshNowMs] sempre; cada tick de domínio só
   * quando o segundo VISÍVEL dele vira (chave/running também contam).
   * Segundo de parede só no modo relógio (displayMode=clock), único
   * que o mostra. Sem alocação: comparação em primitivos, sem a
   * string de assinatura montada a cada poll de 200 ms.
   * Retorna se alguma folha precisa recompor.
   */
  fun advanceTick(
    nowMs: Long,
    force: Boolean = false,
    wallNowMs: Long = System.currentTimeMillis(),
  ): Boolean {
    freshNowMs = nowMs
    // Modo relógio mostra hora de PAREDE: a virada é a do relógio
    // real, não a do monotônico (fases diferentes = segundo fora
    // de fase com o relógio do aparelho/painel).
    val timerSec =
      if (timerAnchor.key.endsWith("|clock")) wallNowMs / 1000L
      else timerAnchor.valueMs(nowMs) / 1000L
    val segmentSec = segmentAnchor.valueMs(nowMs) / 1000L
    val mediaSec = mediaAnchor.valueMs(nowMs) / 1000L
    var wrote = false
    if (
      force || timerSec != lastTimerSec || timerAnchor.key != lastTimerKey ||
        timerAnchor.running != lastTimerRunning
    ) {
      lastTimerSec = timerSec
      lastTimerKey = timerAnchor.key
      lastTimerRunning = timerAnchor.running
      timerTickMs.longValue = nowMs
      wrote = true
    }
    if (
      force || segmentSec != lastSegmentSec || segmentAnchor.key != lastSegmentKey ||
        segmentAnchor.running != lastSegmentRunning
    ) {
      lastSegmentSec = segmentSec
      lastSegmentKey = segmentAnchor.key
      lastSegmentRunning = segmentAnchor.running
      segmentTickMs.longValue = nowMs
      wrote = true
    }
    if (
      force || mediaSec != lastMediaSec || mediaAnchor.key != lastMediaKey ||
        mediaAnchor.running != lastMediaRunning
    ) {
      lastMediaSec = mediaSec
      lastMediaKey = mediaAnchor.key
      lastMediaRunning = mediaAnchor.running
      mediaTickMs.longValue = nowMs
      wrote = true
    }
    if (wrote) tickMs.longValue = nowMs
    return wrote
  }

  private fun nowForRead(tick: androidx.compose.runtime.MutableLongState): Long {
    // Subscreve só o tick do domínio (recompõe na virada do segundo
    // dele) mas calcula com o instante fresco: handler e composição
    // veem o mesmo valor.
    tick.longValue
    return maxOf(freshNowMs, tick.longValue)
  }

  /** Elapsed do timer em ms (lê o tick: recompõe só a folha). */
  fun timerElapsedMs(t: RemoteTimer): Long {
    val now = nowForRead(timerTickMs)
    return if (timerAnchor.key.isEmpty()) {
      if (t.elapsedMillis > 0L) t.elapsedMillis else t.elapsedSeconds * 1000L
    } else {
      timerAnchor.valueMs(now)
    }
  }

  /** Segundos além da base do servidor p/ overtime/pacing. */
  fun timerExtraSeconds(t: RemoteTimer): Int {
    val now = nowForRead(timerTickMs)
    return if (timerAnchor.key.isEmpty()) 0
    else timerAnchor.extraSeconds(t.elapsedSeconds, now)
  }

  fun segmentExtraSeconds(segmentElapsedSeconds: Int): Int {
    val now = nowForRead(segmentTickMs)
    return if (segmentAnchor.key.isEmpty()) 0
    else segmentAnchor.extraSeconds(segmentElapsedSeconds, now)
  }

  /**
   * Posição da mídia interpolada entre telemetrias, sem voltar.
   * Âncora de OUTRA sessão (troca de mídia ainda sem reconciliar)
   * nunca vaza: vale a posição do servidor da sessão pedida.
   */
  fun mediaPositionSeconds(sessionId: String, serverSeconds: Double): Double {
    val now = nowForRead(mediaTickMs)
    val anchored =
      if (mediaAnchor.key.isEmpty() || mediaAnchor.key != sessionId) serverSeconds
      else mediaAnchor.valueMs(now) / 1000.0
    if (pendingSeekSession != sessionId) return anchored
    return pendingSeekBaseSeconds(
      pendingSeekPositionSeconds, pendingSeekAtMs,
      System.currentTimeMillis(), pendingSeekPlaying, anchored,
    )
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
    displaySongs(s).firstOrNull { it.sourceId == v.sourceId || it.id == v.sourceId }
  return song?.durationSeconds?.toDouble() ?: 0.0
}
