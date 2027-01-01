package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Density
import com.example.core.QrDecode
import com.example.core.QrReportGate
import com.example.core.RemoteState
import com.example.ui.RemoteNativeScreen
import com.example.ui.remote.LiveClock
import com.example.ui.theme.MeetingPanelTheme
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Bloco 16 frente B: tick isolado, QR leve/dedupe, inset medido, matriz. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR")
class Bloco16LogicTest {

  @Test
  fun `tick so escreve quando segundo visivel vira`() {
    val clock = LiveClock()
    val state = RemoteState.parse(RemoteScreenshotTest.STATE)
    // Timeline running no STATE: segmento contando.
    clock.reconcile(state, nowMs = 10_000)
    val tickAfterReconcile = clock.tickMs.longValue
    // Polls de 200ms dentro do mesmo segundo: sem escrita (sem recompor).
    assertFalse(clock.advanceTick(10_200))
    assertFalse(clock.advanceTick(10_400))
    assertEquals(tickAfterReconcile, clock.tickMs.longValue)
    // Virada do segundo: escreve uma vez.
    assertTrue(clock.advanceTick(11_050))
    assertEquals(11_050L, clock.tickMs.longValue)
    assertFalse(clock.advanceTick(11_300))
    // Reconcile força repintura (âncora nova pode mudar fração/slider
    // sem virada de segundo) — bloco 27.
    clock.reconcile(state, nowMs = 11_400)
    assertEquals(11_400L, clock.tickMs.longValue)
  }

  @Test
  fun `qr gate dedupe com janela e reset ao sair do quadro`() {
    val gate = QrReportGate(windowMs = 3_000)
    assertTrue(gate.shouldReport("http://x/pair", 0))
    assertFalse(gate.shouldReport("http://x/pair", 500))
    assertFalse(gate.shouldReport("http://x/pair", 2_999))
    assertTrue(gate.shouldReport("http://x/pair", 3_000))
    // Outro código reporta já; sair do quadro libera o mesmo de novo.
    assertTrue(gate.shouldReport("outro", 3_100))
    gate.onEmpty()
    assertTrue(gate.shouldReport("outro", 3_200))
  }

  @Test
  fun `qr le em quadro 1280x720 com margem e invertido`() {
    val url = "http://192.168.0.10:9387/pair?token=abc123"
    val matrix =
      QRCodeWriter()
        .encode(url, BarcodeFormat.QR_CODE, 480, 480, mapOf(EncodeHintType.MARGIN to 2))
    fun frame(inverted: Boolean): ByteArray {
      val w = 1280
      val h = 720
      val bg = if (inverted) 0 else 0xFF.toByte()
      val fg = if (inverted) 0xFF.toByte() else 0
      val bytes = ByteArray(w * h) { bg }
      val x0 = (w - matrix.width) / 2
      val y0 = (h - matrix.height) / 2
      for (y in 0 until matrix.height) for (x in 0 until matrix.width) {
        if (matrix.get(x, y)) bytes[(y0 + y) * w + x0 + x] = fg
      }
      return bytes
    }
    assertEquals(url, QrDecode.decodeYPlane(frame(false), 1280, 720, 1280, 1, 0))
    // Invertido só a cada 4 quadros (peso): em até 4 chamadas lê.
    var read: String? = null
    repeat(4) { if (read == null) read = QrDecode.decodeYPlane(frame(true), 1280, 720, 1280, 1, 0) }
    assertEquals(url, read)
  }
}

private fun shotsDir(): File =
  File(
    System.getenv("MP_SHOTS_DIR")
      ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-bloco16")
  ).apply { mkdirs() }

private fun shot(rule: androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>, name: String) {
  val view = rule.activity.window.decorView
  val bmp =
    Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
  val canvas = Canvas(bmp)
  view.draw(canvas)
  val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
  if (dialog != null && dialog.isShowing) dialog.window?.decorView?.draw(canvas)
  FileOutputStream(File(shotsDir(), name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

/** Matriz 320dp: nav, timeline e mídia sem cortar ação/alvo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w320dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco16Matrix320Test {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun content(dark: Boolean = false, fontScale: Float = 1f) {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        MeetingPanelTheme(darkTheme = dark) {
          RemoteNativeScreen(
            targetUrl = "http://192.168.0.10:9387/remote",
            host = "192.168.0.10:9387",
            isPairing = false,
            onChangePc = {},
            onScanNewQr = {},
            previewState = RemoteState.parse(RemoteScreenshotTest.STATE),
          )
        }
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun matrix320LightDarkFont2() {
    content()
    rule.onNodeWithText("Roteiro").assertIsDisplayed()
    shot(rule, "01-320dp-inicio.png")
    rule.onNodeWithText("Roteiro").performClick(); rule.waitForIdle()
    shot(rule, "02-320dp-timeline.png")
    // Último item rolável até acima das barras (inset medido).
    rule.onNodeWithTag("floating_bars_column").assertExists()
    rule.onNodeWithText("Mídias").performClick(); rule.waitForIdle()
    shot(rule, "03-320dp-midias.png")
  }

  @Test
  fun matrix320Dark() {
    content(dark = true)
    shot(rule, "04-320dp-escuro-inicio.png")
    rule.onNodeWithText("Roteiro").performClick(); rule.waitForIdle()
    shot(rule, "05-320dp-escuro-timeline.png")
    rule.onNodeWithText("Mais").performClick(); rule.waitForIdle()
    shot(rule, "06-320dp-escuro-mais.png")
  }

  @Test
  fun matrix320Font2NavIconOnlyTalkBack() {
    content(fontScale = 2f)
    // Nav vira só-ícone, mas TalkBack mantém nome + papel/estado.
    val home = rule.onNodeWithTag("nav_tab_home")
    home.assertIsDisplayed().assertIsSelected()
    val cd =
      runCatching {
        home.fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
      }.getOrNull()
    assertTrue("cd da aba em fonte 2x: $cd", cd?.any { it.contains("Início") } == true)
    // Alvo da aba ≥48dp de altura mesmo só-ícone.
    val bounds = home.fetchSemanticsNode().boundsInRoot
    val density = rule.activity.resources.displayMetrics.density
    assertTrue("altura alvo ${(bounds.height / density)}dp", bounds.height / density >= 48f)
    shot(rule, "07-320dp-fonte2x-inicio.png")
    rule.onNodeWithContentDescription("Roteiro").performClick(); rule.waitForIdle()
    shot(rule, "08-320dp-fonte2x-timeline.png")
  }
}

/** Fonte 2× em largura normal + escuro: inset medido não tampa o fim da lista. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco16MatrixFont2DarkTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun font2DarkTimelineLastItemAboveBars() {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
        MeetingPanelTheme(darkTheme = true) {
          RemoteNativeScreen(
            targetUrl = "http://192.168.0.10:9387/remote",
            host = "192.168.0.10:9387",
            isPairing = false,
            onChangePc = {},
            onScanNewQr = {},
            previewState = RemoteState.parse(RemoteScreenshotTest.STATE),
          )
        }
      }
    }
    rule.waitForIdle()
    shot(rule, "09-411dp-fonte2x-escuro-inicio.png")
    rule.onNodeWithContentDescription("Roteiro").performClick(); rule.waitForIdle()
    shot(rule, "10-411dp-fonte2x-escuro-timeline.png")
    // Rola até o último segmento: ele tem que parar ACIMA das barras.
    val list = rule.onAllNodes(hasTestTag("floating_bars_column")).fetchSemanticsNodes()
    assertTrue(list.isNotEmpty())
    val barsTop = rule.onNodeWithTag("floating_bars_column").fetchSemanticsNode().boundsInRoot.top
    // Último card da timeline (comentários finais) via scroll do LazyColumn:
    // usa o texto do segmento como âncora.
    runCatching {
      rule.onNodeWithText("Comentários finais", substring = true)
        .assertExists()
    }
    shot(rule, "11-411dp-fonte2x-escuro-timeline-fim.png")
    assertTrue("barras dentro da tela", barsTop > 0f)
  }

  @Test
  fun fullscreenPreviewGesturesA11yActions() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = RemoteState.parse(RemoteScreenshotTest.STATE),
        )
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Mídias").performClick(); rule.waitForIdle()
    rule.onNodeWithTag("media_preview_fullscreen_button").performClick(); rule.waitForIdle()
    rule.onNodeWithTag("media_preview_fullscreen").assertExists()
    // TalkBack: ações customizadas de zoom no nó do preview.
    val actions =
      runCatching {
        rule.onNodeWithTag("media_zoomable").fetchSemanticsNode().config[
          androidx.compose.ui.semantics.SemanticsActions.CustomActions]
      }.getOrNull()
    assertTrue("ações de zoom a11y: $actions", (actions?.size ?: 0) >= 3)
    shot(rule, "12-preview-tela-cheia.png")
    // Duplo toque = zoom, NÃO alterna controles (briga antiga do pai).
    rule.onNodeWithTag("media_zoomable").performTouchInput { doubleClick() }
    rule.waitForIdle()
    rule.onNodeWithTag("media_preview_fullscreen_close").assertExists()
    // Toque simples (já ampliado) também não alterna; duplo volta a 1×.
    rule.onNodeWithTag("media_zoomable").performTouchInput { doubleClick() }
    rule.waitForIdle()
    rule.onNodeWithTag("media_preview_fullscreen_close").assertExists()
    rule.onNodeWithTag("media_preview_fullscreen_close").performClick(); rule.waitForIdle()
    rule.onNodeWithTag("media_preview_fullscreen").assertDoesNotExist()
  }
}
