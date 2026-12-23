package com.example

import com.example.core.MEDIA_SEEK_DRIFT_MS
import com.example.core.MonotonicAnchor
import com.example.core.mediaAnchorBaseMs
import com.example.core.mediaExtrapolates
import com.example.core.RemoteState
import com.example.core.playbackSpeedForDrift
import com.example.core.timelinePreselectedId
import com.example.system.LiveTimerParser
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Bloco 20: player dessincronizado — âncora extrapolava durante o
 * loading do overlay e o ExoPlayer convergia devagar demais.
 * Simulação medida antes: âncora +400 ms permanente, player até
 * 1,4 s fora por ~20 s.
 */
@RunWith(RobolectricTestRunner::class)
class Bloco20Test {

  @Test
  fun extrapolatesOnlyWhenPlaybackConfirmedLikePanel() {
    assertTrue(mediaExtrapolates(playing = true, status = "playing"))
    // Comando já marca playing com status loading: não extrapola.
    assertFalse(mediaExtrapolates(playing = true, status = "loading"))
    assertFalse(mediaExtrapolates(playing = true, status = "paused"))
    assertFalse(mediaExtrapolates(playing = false, status = "playing"))
    assertFalse(mediaExtrapolates(playing = true, status = ""))
  }

  @Test
  fun anchorDoesNotRunAheadDuringOverlayLoading() {
    // t=0 comando (playing, loading, pos 0); overlay carrega em
    // 400 ms e reporta pos 0,05 @ 450 ms. Âncora congelada no
    // loading pousa na amostra, sem os +400 ms de antes.
    val anchor = MonotonicAnchor()
    anchor.reconcile(
      "sess", serverValueMs = 0, isRunning = false, nowMs = 0,
      toleranceMs = 150, neverBackwards = true, sampleKey = "0|0",
    )
    assertEquals(0L, anchor.valueMs(400))
    val base = mediaAnchorBaseMs(0.05, telemetryAtMs = 450, serverNowMs = 480, playing = true)
    anchor.reconcile(
      "sess", serverValueMs = base, isRunning = true, nowMs = 480,
      toleranceMs = 150, neverBackwards = true, sampleKey = "450|0",
    )
    // Overlay real em t=10 s está em 9,6 s; âncora dentro de 50 ms.
    assertTrue(abs(anchor.valueMs(10_000) - 9_600L) <= 50L)
  }

  @Test
  fun driftCorrectionConvergesInSecondsNotHalfMinute() {
    // Player 1 s atrás (buffer inicial): seek imediato pelo limiar
    // de 600 ms; deriva de 500 ms converge na velocidade em < 10 s
    // até o deadband de 250 ms do bloco 23 (anti-judder; antes:
    // teto 5% + seek só > 1,5 s = ~20 s).
    assertTrue(1_000L > MEDIA_SEEK_DRIFT_MS)
    var driftMs = -500L
    var elapsedMs = 0L
    while (abs(driftMs) > 250L && elapsedMs < 30_000L) {
      val speed = playbackSpeedForDrift(driftMs)
      driftMs += ((speed - 1.0f) * 250f).toLong()
      elapsedMs += 250L
    }
    assertTrue("convergiu em ${elapsedMs}ms", elapsedMs <= 10_000L)
    assertTrue(abs(driftMs) <= 250L)
    // Dentro do deadband não mexe na velocidade; acima, nudge
    // quantizado em 1%.
    assertEquals(1.0f, playbackSpeedForDrift(-250L))
    assertEquals(1.05f, playbackSpeedForDrift(-300L))
    assertEquals(0.95f, playbackSpeedForDrift(300L))
  }

  @Test
  fun idleTimelinePreselectsServerTimerOnWeekLoadAndReset() {
    // Servidor pré-seleciona o temporizador (selectedItemId) ao
    // carregar a semana/reiniciar; o app não lia o campo.
    val idle = RemoteState.parse(
      """{"operation":{"timeline":{"phase":"idle","selectedItemId":"pre-meeting-timer",
        "schedule":[{"id":"pre-meeting-timer","kind":"timer","title":"Temporizador"},
                    {"id":"p1","kind":"part","partId":"p1"}]}}}"""
    )
    assertEquals("pre-meeting-timer", timelinePreselectedId(idle))
    // Rodando, selectedItemId ocioso não compete com o esperado.
    val running = RemoteState.parse(
      """{"operation":{"timeline":{"phase":"running","activeItemId":"pre-meeting-timer",
        "expectedItemId":"p1","selectedItemId":"pre-meeting-timer",
        "schedule":[{"id":"pre-meeting-timer","kind":"timer"},
                    {"id":"p1","kind":"part","partId":"p1"}]}}}"""
    )
    assertEquals("p1", timelinePreselectedId(running))
  }

  @Test
  fun notificationSnapshotKnowsStageAndClockSense() {
    val snap = LiveTimerParser.parseStateJson(
      """{"timer":{"status":"running","displayMode":"timer","durationSeconds":300,
                  "remainingSeconds":240,"startedAt":"2026-12-22T22:00:00Z"},
          "overlay":{"visible":true,"mode":"timer"},
          "operation":{"timeline":{"phase":"running","activeItemId":"pre-meeting-timer",
            "schedule":[{"id":"pre-meeting-timer","kind":"timer","title":"Temporizador"}]}}}"""
    )!!
    assertEquals("Temporizador", snap.stageLabel)
    assertEquals("timer", snap.stageKind)
    assertTrue(snap.isCountdown)
    assertFalse(snap.isClock)

    val stopwatch = LiveTimerParser.parseStateJson(
      """{"timer":{"status":"paused","displayMode":"stopwatch","elapsedSeconds":95},
          "operation":{"timeline":{"phase":"paused","activeItemId":"opening-comments",
            "schedule":[{"id":"opening-comments","kind":"opening",
                         "title":"Comentários iniciais"}]}}}"""
    )!!
    assertEquals("Comentários iniciais", stopwatch.stageLabel)
    assertFalse(stopwatch.isCountdown)
  }
}
