package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.example.core.RemoteState
import com.example.ui.RemoteNativeScreen
import com.example.ui.theme.MeetingPanelTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 17: barras sem fundo sólido atrás (topo overlay + ações de
 * Mídias/Partes flutuando) e troca de seção em UM toque, sem defer
 * de frame (delay fazia o 1º toque parecer perdido na prévia).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco17Test {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun mount(dark: Boolean = false) {
    rule.setContent {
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
    rule.waitForIdle()
  }

  private fun shot(name: String) {
    val dir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-bloco17")
      ).apply { mkdirs() }
    val view = rule.activity.window.decorView
    val bmp =
      Bitmap.createBitmap(
        view.width.coerceAtLeast(1),
        view.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
      )
    view.draw(Canvas(bmp))
    FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun oneTapSwitchesSectionImmediatelyWithoutFrameDefer() {
    mount()
    rule.onNodeWithTag("floating_top_column").assertIsDisplayed()
    // Relógio pausado: se houver delay/defer, o conteúdo NÃO troca
    // com avanço menor que o defer; um toque tem que bastar.
    rule.mainClock.autoAdvance = false
    rule.onNodeWithTag("nav_tab_media").performClick()
    rule.mainClock.advanceTimeBy(8)
    rule.onNodeWithTag("media_filter_all").assertExists()
    rule.onNodeWithTag("media_show_bar").assertExists()
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    rule.onNodeWithTag("media_show_button").assertIsDisplayed()
    rule.onNodeWithTag("media_title_button").assertIsDisplayed()

    rule.mainClock.autoAdvance = false
    rule.onNodeWithTag("nav_tab_parts").performClick()
    rule.mainClock.advanceTimeBy(8)
    rule.onNodeWithTag("parts_action_bar").assertExists()
    rule.mainClock.autoAdvance = true
    rule.waitForIdle()
    rule.onNodeWithTag("parts_prev_button").assertIsDisplayed()
    rule.onNodeWithTag("parts_show_button").assertIsDisplayed()
    rule.onNodeWithTag("parts_next_button").assertIsDisplayed()
  }

  @Test
  fun allTabsLightScrolledShots() = allTabsShots(dark = false)

  @Test
  fun allTabsDarkScrolledShots() = allTabsShots(dark = true)

  private fun allTabsShots(dark: Boolean) {
      mount(dark)
      val theme = if (dark) "escuro" else "claro"
      for ((tab, name) in
        listOf(
          "home" to "inicio",
          "timeline" to "roteiro",
          "media" to "midias",
          "parts" to "partes",
          "more" to "mais",
        )) {
        rule.onNodeWithTag("nav_tab_$tab").performClick()
        rule.waitForIdle()
        // Rola p/ conteúdo aparecer atrás das pílulas (print parado
        // no topo com fundo vazio não prova flutuação).
        runCatching {
          rule.onRoot().performTouchInput { swipeUp(startY = centerY + 200f, endY = centerY - 200f) }
        }
        rule.waitForIdle()
        shot("$theme-$name.png")
      }
  }
}
