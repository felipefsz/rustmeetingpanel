package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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

/** Prints tablet/paisagem (rail + grade adaptativa) sem emulador. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemoteTabletScreenshotTest {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun captureTabletTabs() {
    val outDir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-android-native")
      )
    outDir.mkdirs()
    composeTestRule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = RemoteState.parse(RemoteScreenshotTest.STATE),
        )
      }
    }
    composeTestRule.waitForIdle()
    fun shot(name: String) {
      val view = composeTestRule.activity.window.decorView
      val bitmap =
        Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
      val canvas = Canvas(bitmap)
      view.draw(canvas)
      val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
      if (dialog != null && dialog.isShowing) dialog.window?.decorView?.draw(canvas)
      FileOutputStream(File(outDir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    shot("tablet-01-inicio.png")
    composeTestRule.onNodeWithText("Mídias").performClick()
    composeTestRule.waitForIdle()
    shot("tablet-02-midias.png")
    composeTestRule.onNodeWithText("Mais").performClick()
    composeTestRule.waitForIdle()
    shot("tablet-03-mais.png")
    composeTestRule.onNodeWithText("Início").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithText("14–20 de dezembro", substring = true)[1].performClick()
    composeTestRule.waitForIdle()
    shot("tablet-04-semana.png")
  }
}
