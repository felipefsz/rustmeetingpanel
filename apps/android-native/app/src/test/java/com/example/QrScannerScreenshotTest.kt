package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.example.ui.QrScannerScreen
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
 * Regressão do crash do QR (2026-12-20): sem permissão/módulo ML Kit a
 * tela abre, não fecha, e o plano B "Colar link do QR" está visível.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QrScannerScreenshotTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun qrScreenOpensWithPasteFallback() {
    val outDir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-android-native")
      )
    outDir.mkdirs()
    composeTestRule.setContent {
      MeetingPanelTheme {
        QrScannerScreen(onQrScanned = {}, onClose = {})
      }
    }
    composeTestRule.waitForIdle()
    // Sem câmera no Robolectric: cai no card de permissão COM colar link.
    composeTestRule.onNodeWithTag("qr_paste_link_button_denied").assertIsDisplayed()
    val view = composeTestRule.activity.window.decorView
    val bitmap =
      Bitmap.createBitmap(
        view.width.coerceAtLeast(1),
        view.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888,
      )
    view.draw(Canvas(bitmap))
    FileOutputStream(File(outDir, "15-qr-fallback.png")).use {
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }
}
