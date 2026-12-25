package com.example

import com.example.core.MediaTitleToggleAction
import com.example.core.MonotonicAnchor
import com.example.core.RemoteMediaItem
import com.example.core.RemoteTimer
import com.example.core.RemoteVideo
import com.example.core.mediaItemMatchesOnAir
import com.example.core.mediaTitleToggleAction
import com.example.core.mediaTitleVisibleOnAir
import com.example.core.optimisticTimer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Bloco 25 (frente B): título da imagem pré-selecionada divergia
 * app x overlay (app dizia removido, overlay ficava) e zerar o
 * cronômetro demorava no APK (otimista sem limpar a âncora).
 */
@RunWith(RobolectricTestRunner::class)
class Bloco25TitleTimerTest {

  private fun item(id: String, sourceId: String) =
    RemoteMediaItem(
      id = id, sourceId = sourceId, title = "Imagem", name = "", partTitle = "",
      partId = "", sectionKey = "media", role = "", type = "image",
      url = "/cache/img.png", videoUrl = "", poster = "", durationSeconds = 0,
      number = 0, occurrence = 0, available = true, official = true,
      sortOrder = 0.0, sourceOrder = 0.0, scope = "", meetingType = "",
      profileId = "", raw = JSONObject(),
    )

  private fun video(sourceId: String, showTitle: Boolean, mediaType: String = "image") =
    RemoteVideo(
      url = "/cache/img.png", poster = "", sourceId = sourceId, sessionId = "sess-1",
      title = "Imagem", description = "", mediaType = mediaType, playing = false,
      desiredPlaying = false, showTitle = showTitle, currentTimeSeconds = 0.0,
      durationSeconds = 0.0, volume = 100, partId = "", sectionKey = "media",
      audioOwner = "", overlayClients = 1, status = "ready", raw = JSONObject(),
    )

  @Test
  fun titleTruthIsOnAirImageNotPreselected() {
    // Imagem A no ar com título; pré-selecionar B não apaga o título
    // da tela: selo/botão continuam "visível".
    assertTrue(mediaTitleVisibleOnAir(anyOnAir = true, video("a", showTitle = true)))
    assertFalse(mediaTitleVisibleOnAir(anyOnAir = false, video("a", showTitle = true)))
    assertFalse(mediaTitleVisibleOnAir(anyOnAir = true, video("a", showTitle = false)))
    // Vídeo nunca tem título, mesmo com showTitle residual.
    assertFalse(
      mediaTitleVisibleOnAir(anyOnAir = true, video("a", showTitle = true, mediaType = "video"))
    )
  }

  @Test
  fun emptyIdentityNeverMatchesOnAir() {
    // sourceId/id vazios dos dois lados casavam qualquer item.
    assertFalse(mediaItemMatchesOnAir("", item("", "")))
    assertFalse(mediaItemMatchesOnAir("a", item("", "")))
    assertTrue(mediaItemMatchesOnAir("a", item("a", "src")))
    assertTrue(mediaItemMatchesOnAir("src", item("a", "src")))
    assertFalse(mediaItemMatchesOnAir("b", item("a", "src")))
  }

  @Test
  fun toggleActionMatchesLabel() {
    // Título visível (de outra imagem) + pré-selecionada: oculta o da tela.
    assertEquals(
      MediaTitleToggleAction.HIDE_ON_AIR,
      mediaTitleToggleAction(itemOnAir = false, titleVisibleOnAir = true, sessionId = "sess-1"),
    )
    // Nada no ar: selecionada entra com título.
    assertEquals(
      MediaTitleToggleAction.PLAY_WITH_TITLE,
      mediaTitleToggleAction(itemOnAir = false, titleVisibleOnAir = false, sessionId = ""),
    )
    // Sessão otimista: desejo espera a real, sem POST preview-*.
    assertEquals(
      MediaTitleToggleAction.QUEUE_FOR_REAL_SESSION,
      mediaTitleToggleAction(
        itemOnAir = true, titleVisibleOnAir = true, sessionId = "preview-video-a"
      ),
    )
    assertEquals(
      MediaTitleToggleAction.QUEUE_FOR_REAL_SESSION,
      mediaTitleToggleAction(
        itemOnAir = true, titleVisibleOnAir = false, sessionId = "preview-video-a"
      ),
    )
    // No ar sem título, sessão real: setTitle direto.
    assertEquals(
      MediaTitleToggleAction.SET_TITLE,
      mediaTitleToggleAction(itemOnAir = true, titleVisibleOnAir = false, sessionId = "sess-1"),
    )
  }

  @Test
  fun togglePreselectedOtherDuringPreviewQueuesHideOfOnAir() {
    // Grave do crítico: imagem A no ar em sessão otimista com
    // título, B pré-selecionada — o toque NÃO pode cair em
    // HIDE_ON_AIR (POST setTitle preview-* descartado em silêncio,
    // título ficava no overlay) nem pôr B no ar: fila p/ a sessão
    // real de A.
    assertEquals(
      MediaTitleToggleAction.QUEUE_FOR_REAL_SESSION,
      mediaTitleToggleAction(
        itemOnAir = false, titleVisibleOnAir = true, sessionId = "preview-video-a",
      ),
    )
    // 2º toque com o desejo já pendente (rótulo "oculto"): alterna
    // o desejo de A, nunca vira play de B.
    assertEquals(
      MediaTitleToggleAction.QUEUE_FOR_REAL_SESSION,
      mediaTitleToggleAction(
        itemOnAir = false,
        titleVisibleOnAir = false,
        sessionId = "preview-video-a",
        pendingTitleForOnAir = true,
      ),
    )
    // Sem título no ar e sem desejo pendente, B entra com título
    // (troca consciente), mesmo com A ainda em sessão otimista.
    assertEquals(
      MediaTitleToggleAction.PLAY_WITH_TITLE,
      mediaTitleToggleAction(
        itemOnAir = false, titleVisibleOnAir = false, sessionId = "preview-video-a",
      ),
    )
  }

  private fun timer() =
    RemoteTimer(
      displayMode = "stopwatch", status = "running", durationSeconds = 300,
      remainingSeconds = 125, elapsedSeconds = 125, elapsedMillis = 125_400L,
      startedAt = "2026-12-24T22:00:00Z", zeroAt = "", autoCover = false,
      preMeetingExplicit = false, raw = JSONObject(),
    )

  @Test
  fun resetOptimisticZeroesAnchorImmediately() {
    val reset = optimisticTimer(timer(), "reset")
    assertEquals("idle", reset.status)
    assertEquals(0, reset.elapsedSeconds)
    assertEquals(0L, reset.elapsedMillis)
    assertEquals("", reset.startedAt)
    assertEquals(300, reset.remainingSeconds)
    // Âncora do LiveClock: rodando em 125,4 s, o otimista zerado
    // reancora em 0 no toque (antes elapsedMillis velho segurava).
    val anchor = MonotonicAnchor()
    anchor.reconcile("k1", serverValueMs = 125_400L, isRunning = true, nowMs = 10_000L)
    anchor.reconcile(
      newKey = "${reset.startedAt}|${reset.durationSeconds}|${reset.displayMode}",
      serverValueMs = reset.elapsedMillis,
      isRunning = reset.isRunning,
      nowMs = 10_100L,
    )
    assertEquals(0L, anchor.valueMs(10_100L))
  }

  @Test
  fun adjustAndModeOptimisticMirrorServer() {
    val adjusted = optimisticTimer(timer(), "adjust", value = 60)
    assertEquals(185_400L, adjusted.elapsedMillis)
    assertEquals(185, adjusted.elapsedSeconds)
    assertEquals("", adjusted.startedAt)
    val countdown =
      optimisticTimer(timer().copy(displayMode = "timer"), "adjust", value = 60)
    assertEquals(65_400L, countdown.elapsedMillis)
    assertEquals(235, countdown.remainingSeconds)
    // Trocar modo reseta no servidor; otimista idem.
    val mode = optimisticTimer(timer(), "displayMode", mode = "timer")
    assertEquals("timer", mode.displayMode)
    assertEquals(0L, mode.elapsedMillis)
    assertEquals("idle", mode.status)
    val duration = optimisticTimer(timer(), "setDuration", value = 180)
    assertEquals(180, duration.durationSeconds)
    assertEquals(180, duration.remainingSeconds)
    assertEquals(0L, duration.elapsedMillis)
  }
}
