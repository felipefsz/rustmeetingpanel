package com.example

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.core.RemoteState
import com.example.network.RemoteApi
import com.example.system.LiveTimerService
import com.example.ui.RemoteNativeScreen
import com.example.ui.remote.MediaPreviewCache
import com.example.ui.theme.MeetingPanelTheme
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EnhancementsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Before
  fun clearCache() {
    MediaPreviewCache.clear()
  }

  private fun emptyState(): RemoteState =
    RemoteState.parse(
      JSONObject(
        """
        {
          "revision": 1,
          "meeting": { "label": "Reunião Vazia", "program": [], "media": [], "songs": [] },
          "timeline": { "phase": "idle", "schedule": [] },
          "overlay": { "visible": false, "mode": "cover", "video": { "status": "idle" } },
          "timer": { "status": "idle", "durationSeconds": 60, "remainingSeconds": 60 }
        }
        """.trimIndent()
      )
    )

  private fun richState(): RemoteState = RemoteState.parse(RemoteScreenshotTest.STATE)

  @Test
  fun mediaPreviewCacheStoresRetrievesAndClears() {
    val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
    MediaPreviewCache.put("http://192.168.0.10:9387/cache/a.png", bmp)
    assertNotNull(MediaPreviewCache.get("http://192.168.0.10:9387/cache/a.png"))
    assertNull(MediaPreviewCache.get(""))
    assertNull(MediaPreviewCache.get("http://192.168.0.10:9387/cache/missing.png"))
    assertTrue(MediaPreviewCache.size() > 0)
    MediaPreviewCache.clear()
    assertEquals(0, MediaPreviewCache.size())
  }

  @Test
  fun forceReconnectDoesNotThrowWhenIdle() {
    val api = RemoteApi()
    api.forceReconnect()
    assertNotNull(api.connection.value)
  }

  @Test
  fun liveTimerServiceDefinesHideOverlayActionAndString() {
    assertEquals("com.example.action.LIVE_TIMER_HIDE_OVERLAY", LiveTimerService.ACTION_HIDE_OVERLAY)
    assertTrue(rule.activity.getString(R.string.notif_action_hide).isNotBlank())
  }

  @Test
  fun phoneEmptyStatesShowActionableCards() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = emptyState(),
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("nav_tab_timeline").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("empty_timeline_card").assertIsDisplayed()

    rule.onNodeWithTag("nav_tab_media").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("empty_media_card").assertIsDisplayed()

    rule.onNodeWithTag("nav_tab_parts").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("empty_parts_card").assertIsDisplayed()
    rule.onNodeWithText("Escolher semana").assertIsDisplayed()
  }

  @Test
  fun phoneHidesNoAirBarOnMediaAndPartsAndKeepsMediaButtonsPinned() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = richState(),
        )
      }
    }
    rule.waitForIdle()

    // On HOME, persistent no-air bar is visible
    rule.onNodeWithTag("persistent_no_air_bar").assertIsDisplayed()

    // On MEDIA, persistent no-air bar yields to pinned show/title bar
    rule.onNodeWithTag("nav_tab_media").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("persistent_no_air_bar").assertDoesNotExist()
    rule.onNodeWithTag("media_show_button").assertIsDisplayed()
    rule.onNodeWithTag("media_title_button").assertIsDisplayed()

    // On PARTS, persistent no-air bar yields to pinned prev/show/next bar
    rule.onNodeWithTag("nav_tab_parts").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("persistent_no_air_bar").assertDoesNotExist()
    rule.onNodeWithTag("parts_show_button").assertIsDisplayed()

    // On MORE, settings shortcut and keep-screen-on switch exist alongside preserved tags
    rule.onNodeWithTag("nav_tab_more").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("persistent_no_air_bar").assertIsDisplayed()
    rule.onNodeWithTag("more_open_settings_button").assertExists()
  }

  @Test
  @Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp")
  fun tabletShowsSplitPanesOnTimelineAndParts() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = richState(),
        )
      }
    }
    rule.waitForIdle()

    rule.onNodeWithTag("nav_tab_timeline").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("timeline_summary_pane").assertIsDisplayed()

    rule.onNodeWithTag("nav_tab_parts").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("parts_detail_pane").assertIsDisplayed()
    rule.onNodeWithTag("persistent_no_air_bar").assertIsDisplayed()
  }
}
