package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.core.RemoteState
import com.example.core.createQrBitmap
import com.example.ui.RemoteNativeScreen
import com.example.ui.theme.MeetingPanelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Testes de paridade 1:1 com painel/remote, relógio, QR, editor de partes, filtros de mídia e modo escuro. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ParityUiTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun mount(stateJson: String = RemoteScreenshotTest.STATE, darkTheme: Boolean = false) {
    rule.setContent {
      MeetingPanelTheme(darkTheme = darkTheme) {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = RemoteState.parse(stateJson),
        )
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun qrBitmapGeneratesValidMatrixAndRejectsBlank() {
    assertNull(createQrBitmap("   "))
    val bmp = createQrBitmap("https://www.jw.org/finder?docid=123", sizePx = 160)
    assertNotNull(bmp)
    assertEquals(160, bmp!!.width)
    assertEquals(160, bmp.height)
  }

  @Test
  fun clockModeHidesPresetsManualAndAutoCover() {
    val clockState = RemoteScreenshotTest.STATE.replace(
      """"displayMode":"timer"""",
      """"displayMode":"clock"""",
    )
    mount(clockState)
    rule.onNodeWithTag("timer_card").assertIsDisplayed()
    rule.onNodeWithText("RELÓGIO ATUAL", substring = true).performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("1 min").assertDoesNotExist()
    rule.onNodeWithText("Minutos").assertDoesNotExist()
    rule.onNodeWithTag("timer_toggle_button").assertDoesNotExist()
    rule.onNodeWithTag("timer_reset_button").assertDoesNotExist()
    rule.onNodeWithTag("timer_auto_cover_switch").assertDoesNotExist()
  }

  @Test
  fun stopwatchModeShowsPresetsAndManualDuration() {
    val stopwatchState = RemoteScreenshotTest.STATE.replace(
      """"displayMode":"timer"""",
      """"displayMode":"stopwatch"""",
    )
    mount(stopwatchState, darkTheme = true)
    rule.onNodeWithTag("timer_card").assertIsDisplayed()
    rule.onNodeWithText("CRONÔMETRO", substring = true).performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("stopwatch_target_label").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("1 min").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("Minutos").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("timer_auto_cover_switch").assertDoesNotExist()
  }

  @Test
  fun timerModeShowsAutoCoverToggleAndHomeLowerThirdsOpenEditorAndSheet() {
    mount(darkTheme = true)
    rule.onNodeWithTag("timer_auto_cover_switch").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("home_list").performScrollToNode(hasTestTag("lt_quick_strip"))
    rule.waitForIdle()
    rule.onNodeWithTag("lt_quick_strip").assertIsDisplayed()
    rule.onNodeWithTag("lt_slot_card_0").assertIsDisplayed()
    // Bloco 13: alternar LT é só pelo botão explícito; próxima deixa existe.
    rule.onNodeWithTag("lt_slot_toggle_0").assertIsDisplayed()
    rule.onNodeWithTag("home_list").performScrollToNode(hasTestTag("next_cue_button"))
    rule.onNodeWithTag("next_cue_button").assertIsDisplayed()
    rule.onNodeWithTag("home_list").performScrollToNode(hasTestTag("lt_quick_strip"))
    rule.onNodeWithTag("lt_slot_edit_0").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("lt_edit_sheet").assertIsDisplayed()
    rule.onNodeWithTag("lt_edit_preview").assertIsDisplayed()
    rule.onNodeWithTag("lt_edit_save_button").performScrollTo().performClick()
    rule.waitForIdle()

    rule.onNodeWithTag("lt_quick_configure_button").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("Slots no painel").assertIsDisplayed()
  }

  @Test
  fun singleQrButtonOpensManagerAndCustomQrUsesBottomSheetWithPreview() {
    val withQr = RemoteScreenshotTest.STATE.replace(
      """"editorialOrder":100""",
      """"editorialOrder":100,"study":{"book":"Apostila","documentId":"123456"}""",
    )
    mount(withQr, darkTheme = true)
    rule.onNodeWithTag("home_qr_manage_button").assertDoesNotExist()
    rule.onNodeWithTag("home_qr_button").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("qr_preview_image").assertIsDisplayed()
    rule.onNodeWithTag("qr_toggle_air_button").assertIsDisplayed()
    rule.onNodeWithTag("qr_custom_add_button").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("qr_custom_sheet").assertIsDisplayed()
    rule.onNodeWithTag("qr_custom_preview").assertIsDisplayed()
    rule.onNodeWithTag("qr_custom_save_button").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun partsTabSupportsAddEditAndLivePreviewInDarkMode() {
    mount(darkTheme = true)
    rule.onNodeWithTag("nav_tab_parts").performClick()
    rule.waitForIdle()
    rule.onAllNodesWithText("Detalhes")[0].performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("part_quick_image_switch").assertIsDisplayed()
    rule.onNodeWithTag("part_quick_qr_switch").assertIsDisplayed()
    rule.onNodeWithTag("part_edit_button").performScrollTo().performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("part_editor_preview").assertIsDisplayed()
    rule.onNodeWithTag("part_editor_title").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("part_editor_save_button").performScrollTo().assertIsDisplayed()
  }

  @Test
  fun mediaTabAndOverviewExposeTypeFiltersAndLiveEditorPreview() {
    mount(darkTheme = true)
    rule.onNodeWithTag("nav_tab_media").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("media_filter_all").assertIsDisplayed()
    rule.onNodeWithTag("media_filter_videos").assertIsDisplayed()
    rule.onNodeWithTag("media_filter_images").assertIsDisplayed()
    rule.onNodeWithTag("media_show_button").assertIsDisplayed()
    rule.onNodeWithTag("media_title_button").assertIsDisplayed()

    rule.onNodeWithTag("media_filter_images").performClick()
    rule.waitForIdle()
    rule.onNodeWithText("1 itens", substring = true).assertIsDisplayed()
    rule.onNodeWithText("Seja neutro", substring = true).assertDoesNotExist()

    rule.onNodeWithText("Adicionar").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("media_editor_preview").assertIsDisplayed()
    rule.onNodeWithTag("media_editor_title_field").performScrollTo().assertIsDisplayed()
    val backNodes = rule.onAllNodesWithTag("floating_back")
    backNodes[backNodes.fetchSemanticsNodes().lastIndex].performClick()
    rule.waitForIdle()

    rule.onNodeWithText("Visão geral").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("overview_filter_all").assertIsDisplayed()
    rule.onNodeWithTag("overview_filter_videos").assertIsDisplayed()
    rule.onNodeWithTag("overview_filter_images").assertIsDisplayed()
    rule.onNodeWithTag("overview_show_button").assertIsDisplayed()
    rule.onNodeWithTag("overview_title_button").assertIsDisplayed()
  }

  @Test
  fun moreTabStreamlinedAndSettingsSheetUnifiesLivePanelSettings() {
    mount()
    rule.onNodeWithTag("nav_tab_more").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("more_open_settings_button").assertIsDisplayed()
    rule.onNodeWithTag("more_meeting_mode_auto").assertIsDisplayed()
    rule.onNodeWithTag("more_lower_shortcut").assertIsDisplayed()
    rule.onNodeWithTag("more_qr_shortcut").assertIsDisplayed()

    rule.onNodeWithTag("more_open_settings_button").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("remote_settings_theme_dark").assertIsDisplayed()
    rule.onNodeWithTag("settings_category_panel").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
    rule.onNodeWithTag("settings_panel_live_section").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("settings_auto_cover_minus").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("settings_qr_panel_switch").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("settings_timeline_enabled_switch").performScrollTo().assertIsDisplayed()
  }
}
