package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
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

/** Uso simulado da reunião + fonte grande (bloco 9), sem emulador. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiUseTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun content(fontScale: Float = 1f) {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(
        LocalDensity provides Density(density.density, fontScale)
      ) {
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
    }
    rule.waitForIdle()
  }

  private fun shot(name: String) {
    val dir = File(
      System.getenv("MP_SHOTS_DIR")
        ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-android-native")
    )
    dir.mkdirs()
    val view = rule.activity.window.decorView
    val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bmp))
    FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun meetingFlowTabsSearchAndBack() {
    content()
    // Início: ação principal e acionamento visíveis, voltar acessível.
    rule.onNodeWithText("Atualizar parte", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithContentDescription("Voltar").assertExists()
    // Roteiro → Mídias (busca) → Partes → Mais → volta ao Início.
    rule.onNodeWithText("Roteiro").performClick(); rule.waitForIdle()
    rule.onNodeWithText("Mídias").performClick(); rule.waitForIdle()
    rule.onNodeWithText("Buscar mídia").performTextInput("Israelitas"); rule.waitForIdle()
    assert(rule.onAllNodesWithText("Israelitas", substring = true).fetchSemanticsNodes().isNotEmpty())
    rule.onNodeWithText("Partes").performClick(); rule.waitForIdle()
    rule.onNodeWithText("Mais").performClick(); rule.waitForIdle()
    rule.onNodeWithText("Início").performClick(); rule.waitForIdle()
    rule.onNodeWithText("Atualizar parte", substring = true, useUnmergedTree = true).assertExists()
  }

  @Test
  fun largeFontHomeStillUsable() {
    content(fontScale = 1.3f)
    rule.onNodeWithText("Atualizar parte", substring = true, useUnmergedTree = true).assertExists()
    rule.onNodeWithText("Roteiro").assertIsDisplayed()
    shot("17-fonte-grande.png")
  }
}

/** Paisagem de celular: compacto, sem virar tablet nem esconder a ação. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w891dp-h411dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiLandscapeTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun landscapePhoneKeepsPrimaryAction() {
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
    rule.onNodeWithText("Atualizar parte", substring = true, useUnmergedTree = true).assertExists()
    val dir = File(
      System.getenv("MP_SHOTS_DIR")
        ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-android-native")
    )
    dir.mkdirs()
    val view = rule.activity.window.decorView
    val bmp = Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bmp))
    FileOutputStream(File(dir, "18-paisagem.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }
}
