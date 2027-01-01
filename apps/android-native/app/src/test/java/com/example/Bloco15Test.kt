package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.core.MonotonicAnchor
import com.example.core.PendingAckTracker
import com.example.core.PostCoalescing
import com.example.core.RemoteState
import com.example.ui.HomeSettingsSheet
import com.example.ui.ProvideAppLanguage
import com.example.ui.RemoteNativeScreen
import com.example.ui.remote.buildPreviewRemoteState
import com.example.ui.remote.guidedStep
import com.example.ui.theme.MeetingPanelTheme
import com.example.update.UpdateUiState
import java.io.File
import java.io.FileOutputStream
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 15: lag/coalescência, cronômetro parar sincronizado, timeline
 * mostrar>ocultar>próxima, miniplayer em todas as abas, selos removidos,
 * settings inicial EN + categorias, cards do Início recolhíveis.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco15Test {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun coalescingAndDuplicateRules() {
    fun body(action: String) = JSONObject().put("action", action)
    // Só absoluto sem efeito de sequência coalesce; cena/start/pause/
    // adjust/nextCue/toggle/settings nunca (descartar o do meio
    // mudava timeline, perdia ajuste/campo ou o undo de 2 lowers).
    assertNull(PostCoalescing.coalesceKey("/api/action", body("hide")))
    assertNull(PostCoalescing.coalesceKey("/api/action", body("part")))
    assertNull(PostCoalescing.coalesceKey("/api/action", body("nextCue")))
    assertEquals("scene-select", PostCoalescing.coalesceKey("/api/action", body("select")))
    assertNull(PostCoalescing.coalesceKey("/api/timer", body("pause")))
    assertNull(PostCoalescing.coalesceKey("/api/timer", body("start")))
    assertNull(PostCoalescing.coalesceKey("/api/timer", body("adjust")))
    assertEquals("timer-setDuration", PostCoalescing.coalesceKey("/api/timer", body("setDuration")))
    assertEquals("video-run", PostCoalescing.coalesceKey("/api/video", body("resume")))
    assertNull(PostCoalescing.coalesceKey("/api/video", body("play")))
    assertNull(PostCoalescing.coalesceKey("/api/action", body("timelineOpeningStart")))
    assertEquals("speaker-set", PostCoalescing.coalesceKey("/api/speaker", body("set")))
    assertNull(PostCoalescing.coalesceKey("/api/speaker", body("toggle")))
    assertNull(PostCoalescing.coalesceKey("/api/settings", body("")))
    // Relativas repetidas são intenção, não duplicata.
    assertTrue(PostCoalescing.isRelativeAction("/api/action", body("nextCue")))
    assertTrue(PostCoalescing.isRelativeAction("/api/timer", body("adjust")))
    assertTrue(PostCoalescing.isRelativeAction("/api/speaker", body("toggle")))
    assertFalse(PostCoalescing.isRelativeAction("/api/action", body("hide")))
    assertTrue(PostCoalescing.isDuplicate("a", 1_000, "a", 1_200))
    assertFalse(PostCoalescing.isDuplicate("a", 1_000, "a", 1_500))
    assertFalse(PostCoalescing.isDuplicate("a", 1_000, "b", 1_100))
  }

  @Test
  fun pendingAckClearsWhenSseReachesAckRevision() {
    val tracker = PendingAckTracker()
    // Ack rev 10, SSE ainda na 9: continua pendente.
    assertTrue(tracker.onAck("c1", ackRevision = 10, sseRevision = 9))
    assertEquals(0, tracker.onSseRevision(9))
    assertEquals(1, tracker.onSseRevision(10))
    assertEquals(0, tracker.size)
    // SSE já adiantado: limpa na hora.
    assertFalse(tracker.onAck("c2", ackRevision = 10, sseRevision = 12))
    // Sem revisão no ack (servidor antigo): não pendura.
    assertFalse(tracker.onAck("c3", ackRevision = 0, sseRevision = 1))
    // Timeout expira.
    assertTrue(tracker.onAck("c4", ackRevision = 20, sseRevision = 1))
    assertTrue(tracker.expire("c4"))
    assertFalse(tracker.expire("c4"))
  }

  @Test
  fun volatileFingerprintIgnoresTickButNotStop() {
    fun state(rev: Int, status: String, elapsed: Int) =
      JSONObject(
        """{"revision":$rev,"timer":{"status":"$status","elapsedSeconds":$elapsed,
        "remainingSeconds":${600 - elapsed}},"overlay":{"visible":true,"mode":"timer"}}"""
      )
    assertEquals(
      PostCoalescing.volatileFingerprint(state(1, "running", 10)),
      PostCoalescing.volatileFingerprint(state(2, "running", 11)),
    )
    // Parar o cronômetro no painel NÃO é volátil: tem que passar.
    assertTrue(
      PostCoalescing.volatileFingerprint(state(2, "running", 11)) !=
        PostCoalescing.volatileFingerprint(state(3, "paused", 11))
    )
  }

  @Test
  fun stopwatchFreezeOnStopDoesNotJumpBack() {
    val anchor = MonotonicAnchor()
    anchor.reconcile("k", serverValueMs = 10_000, isRunning = true, nowMs = 0)
    // Servidor manda segundo truncado ao parar (10 s) 900 ms depois:
    // congela no interpolado (~10,9 s), igual ao painel.
    anchor.reconcile("k", serverValueMs = 10_000, isRunning = false, nowMs = 900)
    assertEquals(10_900L, anchor.valueMs(5_000))
    // Divergência grande (reset/seek) o servidor manda.
    anchor.reconcile("k", serverValueMs = 0, isRunning = true, nowMs = 6_000)
    anchor.reconcile("k", serverValueMs = 0, isRunning = false, nowMs = 6_500)
    assertEquals(500L, anchor.valueMs(9_000))
  }

  @Test
  fun timelineShowHideThenNextPart() {
    val base = buildPreviewRemoteState(english = false)
    // Parte 1 no ar -> guiado oferece ocultar.
    val onAir = base.copy(
      overlay = base.overlay.copy(visible = true, mode = "part", activePartId = "p1", selectedPartId = "p1")
    )
    assertEquals("hidePart", guidedStep(rule.activity, onAir).kind)
    // Ocultou (fase running, ativa seg-p1): próximo é a parte 2, não a 1.
    val hidden = base.copy(
      overlay = base.overlay.copy(visible = false, mode = "part", activePartId = "p1", selectedPartId = "p1")
    )
    val step = guidedStep(rule.activity, hidden)
    assertEquals("part", step.kind)
    assertEquals("p2", step.targetPartId)
  }

  private fun previewWithVideoOnAir(): RemoteState {
    val base = buildPreviewRemoteState(english = false)
    return base.copy(
      overlay = base.overlay.copy(
        visible = true,
        mode = "video",
        video = base.overlay.video.copy(
          url = "preview://video-1",
          poster = "preview://video-1",
          sourceId = "m2",
          sessionId = "sess-1",
          title = "Vídeo · Iniciando conversas",
          mediaType = "video",
          playing = true,
          desiredPlaying = true,
          currentTimeSeconds = 42.0,
          durationSeconds = 142.0,
          status = "playing",
        ),
      )
    )
  }

  @Test
  fun miniPlayerInAllTabsAndNoSeals() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = previewWithVideoOnAir(),
        )
      }
    }
    rule.waitForIdle()
    // Selos removidos.
    rule.onNodeWithText("Atualizando").assertDoesNotExist()
    rule.onNodeWithText("Operação").assertDoesNotExist()
    rule.onNodeWithText("Enviando…").assertDoesNotExist()
    for (tab in listOf("home", "timeline", "media", "parts", "more")) {
      rule.onNodeWithTag("nav_tab_$tab").performClick()
      rule.waitForIdle()
      rule.onNodeWithTag("miniplayer_bar").assertIsDisplayed()
      rule.onNodeWithTag("miniplayer_time").assertIsDisplayed()
    }
    // Maximizar abre tela cheia com zoom e minutagem.
    rule.onNodeWithTag("miniplayer_expand_button").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("miniplayer_fullscreen").assertIsDisplayed()
    rule.onNodeWithTag("media_zoomable").assertIsDisplayed()
    rule.onNodeWithTag("miniplayer_fullscreen_time").assertIsDisplayed()
    shot("bloco15-miniplayer-fullscreen.png")
    rule.onNodeWithTag("miniplayer_fullscreen_close").performClick()
    rule.waitForIdle()
    shot("bloco15-miniplayer-mais.png")
  }

  @Test
  fun homeCardsCollapsible() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = buildPreviewRemoteState(english = false),
        )
      }
    }
    rule.waitForIdle()
    rule.onNodeWithTag("home_quick_actions_category").assertIsDisplayed()
    rule.onNodeWithTag("home_timer_category").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("timer_card").assertIsDisplayed()
    rule.onNodeWithTag("home_timer_category").performClick()
    rule.mainClock.advanceTimeBy(500)
    rule.waitForIdle()
    rule.onNodeWithTag("timer_card").assertDoesNotExist()
    shot("bloco15-inicio-recolhido.png")
  }

  @Test
  fun homeSettingsFullyEnglishWithCategories() {
    rule.setContent {
      ProvideAppLanguage("en") {
        MeetingPanelTheme {
          HomeSettingsSheet(
            uiState = MainUiState(),
            biometricSupported = false,
            biometricUnavailableShown = false,
            tileFeedbackRes = null,
            languageChoice = "en",
            onSelectLanguage = {},
            onToggleBiometricLock = {},
            onPinQuickTileClick = {},
            onRunConnectionTestClick = {},
            onScanQrClick = {},
            onHelpClick = {},
            onPreviewClick = {},
            updateState = UpdateUiState(),
            onDismiss = {},
          )
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    rule.onNodeWithText("Settings").assertIsDisplayed()
    rule.onNodeWithTag("home_settings_category_language").assertIsDisplayed()
    rule.onNodeWithTag("home_settings_category_update").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("home_settings_category_security").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("home_settings_category_diagnostics").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("Configurações").assertDoesNotExist()
    rule.onNodeWithText("Idioma do app").assertDoesNotExist()
    // Expandir categoria mostra o conteúdo em EN.
    rule.onNodeWithTag("home_settings_category_update").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(500)
    rule.waitForIdle()
    rule.onNodeWithTag("home_settings_update_section").performScrollTo().assertIsDisplayed()
    shot("bloco15-settings-inicial-en.png")
  }

  private fun shot(name: String) {
    val outDir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-android-native")
      )
    outDir.mkdirs()
    val view = rule.activity.window.decorView
    val bitmap =
      Bitmap.createBitmap(
        view.width.coerceAtLeast(1),
        view.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
      )
    view.draw(Canvas(bitmap))
    FileOutputStream(File(outDir, name)).use {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }
}
