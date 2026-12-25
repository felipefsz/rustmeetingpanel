package com.example

import com.example.core.MonotonicAnchor
import com.example.core.RemoteVideo
import com.example.ui.remote.LiveClock
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Frente A: seek em "loading" no servidor — âncora otimista do app
 * pousa no alvo exato (congelada) e snapshot pré-seek não puxa p/
 * trás; pause pousa na posição exata do servidor, sem congelar no
 * previsto local.
 */
@RunWith(RobolectricTestRunner::class)
class SeekLoadingTest {

  private fun video(
    posSeconds: Double,
    playing: Boolean = true,
    status: String = "playing",
    seekRevision: Long = 0L,
  ) = RemoteVideo(
    url = "/cache/song.mp4",
    poster = "",
    sourceId = "song:0:49",
    sessionId = "sess-1",
    title = "Cântico 49",
    description = "",
    mediaType = "video",
    playing = playing,
    desiredPlaying = playing,
    showTitle = false,
    currentTimeSeconds = posSeconds,
    durationSeconds = 217.0,
    volume = 80,
    partId = "",
    sectionKey = "",
    audioOwner = "overlay",
    overlayClients = 1,
    status = status,
    telemetryAtMs = 1_000_000L,
    seekRevision = seekRevision,
    raw = JSONObject(),
  )

  @Test
  fun optimisticSeekAnchorHoldsTargetAgainstStaleSnapshot() {
    val clock = LiveClock()
    clock.reconcileTelemetry(
      video = video(60.0),
      mediaRunning = true,
      serverNowMs = 1_000_000L,
      receiptWallMs = 1_000_000L,
      nowMs = 10_000L,
    )
    // +15 deste aparelho: âncora pousa já em 75, congelada.
    clock.notePendingSeek("sess-1", 75.0, playing = true, monotonicMs = 10_500L)
    clock.advanceTick(12_000L, force = true)
    assertEquals(75.0, clock.mediaPositionSeconds("sess-1", 60.0), 0.001)
    // Snapshot pré-seek (seekRevision velha, posição 60) não volta.
    clock.reconcileTelemetry(
      video = video(60.5),
      mediaRunning = true,
      serverNowMs = 1_000_500L,
      receiptWallMs = 1_000_500L,
      nowMs = 12_500L,
    )
    clock.advanceTick(13_000L, force = true)
    assertEquals(75.0, clock.mediaPositionSeconds("sess-1", 60.5), 0.001)
    // Confirmação do servidor (loading no alvo, seekRevision nova):
    // segue exato em 75 até o dono reportar playing.
    clock.reconcileTelemetry(
      video = video(75.0, status = "loading", seekRevision = 1L),
      mediaRunning = true,
      serverNowMs = 1_001_000L,
      receiptWallMs = 1_001_000L,
      nowMs = 13_500L,
    )
    clock.advanceTick(15_000L, force = true)
    assertEquals(75.0, clock.mediaPositionSeconds("sess-1", 75.0), 0.001)
  }

  @Test
  fun pauseLandsOnExactServerPosition() {
    val anchor = MonotonicAnchor()
    anchor.reconcile("sess-1", 60_000L, isRunning = true, nowMs = 10_000L)
    // Previsto local em 60,3; servidor pausou exato em 60,1.
    anchor.reconcile(
      "sess-1", 60_100L, isRunning = false, nowMs = 10_300L,
      toleranceMs = 400L, exactWhenStopped = true,
    )
    assertEquals(60_100L, anchor.valueMs(20_000L))
    // Timer (sem exactWhenStopped) segue congelando no previsto:
    // servidor trunca p/ segundos inteiros.
    val timer = MonotonicAnchor()
    timer.reconcile("t", 60_000L, isRunning = true, nowMs = 10_000L)
    timer.reconcile("t", 60_000L, isRunning = false, nowMs = 10_300L)
    assertEquals(60_300L, timer.valueMs(20_000L))
  }
}
