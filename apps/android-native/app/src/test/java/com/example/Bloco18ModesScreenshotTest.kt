package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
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

/** Bloco 18: prints nos 4 modos (celular/tablet × retrato/paisagem). */
abstract class Bloco18ModesBase(private val prefix: String) {
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun captureModes() {
    val outDir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-bloco18")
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
        Bitmap.createBitmap(
          view.width.coerceAtLeast(1),
          view.height.coerceAtLeast(1),
          Bitmap.Config.ARGB_8888,
        )
      view.draw(Canvas(bitmap))
      FileOutputStream(File(outDir, "$prefix-$name.png")).use {
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
      }
    }
    shot("inicio")
    composeTestRule.onNodeWithText("Mídias").performClick()
    composeTestRule.waitForIdle()
    shot("midias")
    composeTestRule.onNodeWithText("Partes").performClick()
    composeTestRule.waitForIdle()
    shot("partes")
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco18PhonePortraitTest : Bloco18ModesBase("celular-retrato")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w891dp-h411dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco18PhoneLandscapeTest : Bloco18ModesBase("celular-paisagem")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco18TabletPortraitTest : Bloco18ModesBase("tablet-retrato")

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco18TabletLandscapeTest : Bloco18ModesBase("tablet-paisagem")
