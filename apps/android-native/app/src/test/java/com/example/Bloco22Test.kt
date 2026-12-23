package com.example

import com.example.core.RemoteVideo
import com.example.core.mediaAnchorBaseMs
import com.example.core.mediaExtrapolates
import com.example.ui.remote.LiveClock
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Bloco 22: vídeo do app carregava depois e reiniciava só no celular
 * (projeção só-ver sem âncora, start cru atrasado, join-seek em loop)
 * e continuava tocando com o servidor desligado.
 */
@RunWith(RobolectricTestRunner::class)
class Bloco22Test {

  private fun video(posSeconds: Double, telemetryAtMs: Long) =
    RemoteVideo(
      url = "/cache/song.mp4",
      poster = "",
      sourceId = "song:0:49",
      sessionId = "sess-1",
      title = "Cântico 49",
      description = "",
      mediaType = "video",
      playing = true,
      desiredPlaying = true,
      showTitle = false,
      currentTimeSeconds = posSeconds,
      durationSeconds = 217.0,
      volume = 80,
      partId = "",
      sectionKey = "",
      audioOwner = "overlay",
      overlayClients = 1,
      status = "playing",
      telemetryAtMs = telemetryAtMs,
      seekRevision = 0L,
      raw = JSONObject(),
    )

  @Test
  fun startPositionExtrapolatesSampleToServerNow() {
    // Amostra do heartbeat de 5 s: pos 60 @ t-4 s. Nascer no cru
    // (60) deixava o player 4 s atrás do painel; extrapolado = 64.
    val startMs =
      mediaAnchorBaseMs(
        currentTimeSeconds = 60.0,
        telemetryAtMs = 1_000_000L,
        serverNowMs = 1_004_000L,
        playing = mediaExtrapolates(playing = true, status = "playing"),
      )
    assertEquals(64_000L, startMs)
  }

  @Test
  fun freezeMediaStopsMinutagemWhenServerGoesDown() {
    val clock = LiveClock()
    clock.reconcileTelemetry(
      video = video(posSeconds = 60.0, telemetryAtMs = 1_000_000L),
      mediaRunning = true,
      serverNowMs = 1_000_000L,
      receiptWallMs = 1_000_000L,
      nowMs = 10_000L,
    )
    // Tocando: minutagem anda com o relógio monotônico.
    val before = clock.mediaPositionSeconds("sess-1", 60.0)
    clock.advanceTick(15_000L, force = true)
    val running = clock.mediaPositionSeconds("sess-1", 60.0)
    assertTrue("minutagem anda tocando ($before -> $running)", running > before)
    // Servidor desligado (DOWN): congela e não extrapola mais.
    clock.freezeMedia(nowMs = 15_000L)
    val frozen = clock.mediaPositionSeconds("sess-1", 60.0)
    clock.advanceTick(75_000L, force = true)
    assertEquals(frozen, clock.mediaPositionSeconds("sess-1", 60.0), 0.001)
  }
}
