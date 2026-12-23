package com.example

import com.example.core.MonotonicAnchor
import com.example.core.PostCoalescing
import com.example.core.RemoteState
import com.example.core.ServerOffsetEstimator
import com.example.core.mediaAnchorBaseMs
import com.example.core.playbackSpeedForDrift
import com.example.core.stopwatchSeconds
import com.example.core.timerRemainingSeconds
import com.example.ui.remote.buildPreviewRemoteState
import com.example.ui.remote.onAirMediaItem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Bloco 19: sincronia exata com o servidor + performance sem capar. */
@RunWith(RobolectricTestRunner::class)
class Bloco19Test {

  @Test
  fun timerExactLikeServerAndPanel() {
    // Decorrido 10.200 ms de 300 s: restante 290 (não 289 da conta em ms).
    assertEquals(290, timerRemainingSeconds(300, 10_200L))
    assertEquals(300, timerRemainingSeconds(300, 0L))
    assertEquals(0, timerRemainingSeconds(300, 300_900L))
    assertEquals(-1, timerRemainingSeconds(300, 301_200L))
    // Cronômetro (comentários iniciais/finais): floor do decorrido.
    assertEquals(10, stopwatchSeconds(10_200L))
    assertEquals(0, stopwatchSeconds(999L))
  }

  @Test
  fun mediaAnchorAgesSampleToServerNowClamped() {
    // Amostra 30 s @ telemetryAt, serverNow 2 s depois, tocando: 32 s.
    assertEquals(32_000L, mediaAnchorBaseMs(30.0, 1_000L, 3_000L, playing = true))
    // Telemetria velha projeta no máximo 6 s.
    assertEquals(36_000L, mediaAnchorBaseMs(30.0, 1_000L, 60_000L, playing = true))
    // Pausado/desired e servidor antigo: posição da amostra.
    assertEquals(30_000L, mediaAnchorBaseMs(30.0, 1_000L, 3_000L, playing = false))
    assertEquals(30_000L, mediaAnchorBaseMs(30.0, 0L, 3_000L, playing = true))
    // serverNow antes da amostra (relógio torto): nunca volta.
    assertEquals(30_000L, mediaAnchorBaseMs(30.0, 3_000L, 1_000L, playing = true))
  }

  @Test
  fun sameTelemetrySampleNeverReanchorsBackwards() {
    val anchor = MonotonicAnchor()
    anchor.reconcile(
      "sessao", 30_000, true, nowMs = 0,
      toleranceMs = 300, neverBackwards = true, sampleKey = "1000|0",
    )
    // Evento de volume 3 s depois com a MESMA amostra velha: mantém.
    anchor.reconcile(
      "sessao", 30_000, true, nowMs = 3_000,
      toleranceMs = 300, neverBackwards = true, sampleKey = "1000|0",
    )
    assertEquals(33_000L, anchor.valueMs(3_000))
    // Seek otimista p/ frente com a mesma amostra: reancora.
    anchor.reconcile(
      "sessao", 40_000, true, nowMs = 3_000,
      toleranceMs = 300, neverBackwards = true, sampleKey = "1000|0",
    )
    assertEquals(40_000L, anchor.valueMs(3_000))
    // Seek de verdade (seekRevision sobe) reancora p/ trás.
    anchor.reconcile(
      "sessao", 10_000, true, nowMs = 3_000,
      toleranceMs = 300, neverBackwards = true, sampleKey = "4000|1",
    )
    assertEquals(10_000L, anchor.valueMs(3_000))
  }

  @Test
  fun playbackSpeedDeadbandAndClamp() {
    assertEquals(1.0f, playbackSpeedForDrift(0L))
    assertEquals(1.0f, playbackSpeedForDrift(100L))
    assertEquals(1.0f, playbackSpeedForDrift(-100L))
    // Player adiantado desacelera; atrasado acelera; teto 0,92–1,08
    // (bloco 20: deadband/teto antigos levavam ~20 s p/ convergir).
    assertTrue(playbackSpeedForDrift(400L) < 1.0f)
    assertTrue(playbackSpeedForDrift(-400L) > 1.0f)
    assertEquals(0.92f, playbackSpeedForDrift(5_000L))
    assertEquals(1.08f, playbackSpeedForDrift(-5_000L))
  }

  @Test
  fun offsetBestSampleExpiresAfterWindow() {
    val est = ServerOffsetEstimator()
    // Servidor 10 s à frente, trânsito ~0: offset 10.000.
    est.observe(serverNowMs = 1_010_000L, wallReceiptMs = 1_000_000L)
    assertEquals(10_000L, est.offsetMs)
    // 61 s depois a amostra boa expirou da janela de ~60 s: vale a
    // nova (trânsito de 400 ms), não o offset velho p/ sempre.
    est.observe(serverNowMs = 1_071_000L, wallReceiptMs = 1_061_400L)
    assertEquals(9_600L, est.offsetMs)
  }

  @Test
  fun offsetBackwardJumpNeedsTwoConsistentSamples() {
    val est = ServerOffsetEstimator()
    est.observe(serverNowMs = 1_010_000L, wallReceiptMs = 1_000_000L)
    assertEquals(10_000L, est.offsetMs)
    // 1 amostra lenta (candidato 20 s atrás): não derruba o offset.
    est.observe(serverNowMs = 1_001_000L, wallReceiptMs = 1_011_000L)
    assertEquals(10_000L, est.offsetMs)
    // 2ª consistente com a 1ª: relógio voltou de verdade, reaprende.
    est.observe(serverNowMs = 1_002_100L, wallReceiptMs = 1_012_000L)
    assertEquals(-9_900L, est.offsetMs)
  }

  @Test
  fun fingerprintIgnoresServerNowAndTelemetryTick() {
    fun state(rev: Int, serverNow: Long, currentTime: Double, telemetryAt: Long, volume: Int) =
      JSONObject(
        """{"revision":$rev,"serverNow":$serverNow,
        "timer":{"status":"running","elapsedSeconds":10,"elapsedMillis":10200,"remainingSeconds":290},
        "overlay":{"visible":true,"mode":"video","video":{"playing":true,
        "currentTime":$currentTime,"telemetryAt":$telemetryAt,"volume":$volume}}}"""
      )
    // Tick/telemetria tocando: mesmo fingerprint (sem parse completo).
    assertEquals(
      PostCoalescing.volatileFingerprint(state(1, 1_000L, 30.0, 900L, 80)),
      PostCoalescing.volatileFingerprint(state(2, 2_000L, 31.0, 1_900L, 80)),
    )
    // Volume mudou: fingerprint muda (state troca).
    assertTrue(
      PostCoalescing.volatileFingerprint(state(2, 2_000L, 31.0, 1_900L, 80)) !=
        PostCoalescing.volatileFingerprint(state(3, 3_000L, 32.0, 2_900L, 50))
    )
  }

  @Test
  fun remoteVideoParsesTelemetryAndSeekRevision() {
    val state =
      RemoteState.parse(
        JSONObject(
          """{"revision":7,"serverNow":5000,"overlay":{"visible":true,"mode":"video",
          "video":{"url":"/cache/v.mp4","sessionId":"s1","playing":true,
          "currentTime":30.5,"telemetryAt":4000,"seekRevision":3,"showTitle":true}}}"""
        )
      )
    val v = state.overlay.video
    assertEquals(4_000L, v.telemetryAtMs)
    assertEquals(3L, v.seekRevision)
    assertEquals(5_000L, state.serverNowMs)
    assertTrue(v.showTitle)
  }

  @Test
  fun onAirPosterFallsBackToServerPoster() {
    val base = buildPreviewRemoteState(english = false)
    val item = base.mergedMediaItems().firstOrNull()
    assertTrue("preview precisa de mídia", item != null)
    item!!
    val onAir =
      base.copy(
        overlay =
          base.overlay.copy(
            visible = true,
            mode = "video",
            video =
              base.overlay.video.copy(
                sourceId = item.sourceId.ifBlank { item.id },
                poster = "https://cdn.example/poster.jpg",
              ),
          )
      )
    // Item sem pôster + pôster JW resolvido pelo servidor: usa o dele.
    val blankPoster =
      onAir.copy(
        mediaItems = onAir.mediaItems.map { if (it.key == item.key) it.copy(poster = "") else it },
        meeting =
          onAir.meeting?.copy(
            mediaLibrary =
              onAir.meeting.mediaLibrary.map {
                if (it.key == item.key) it.copy(poster = "") else it
              }
          ),
      )
    assertEquals("https://cdn.example/poster.jpg", onAirMediaItem(blankPoster).poster)
  }
}
