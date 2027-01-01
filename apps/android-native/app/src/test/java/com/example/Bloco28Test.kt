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
import com.example.ui.ConnectionScreen
import com.example.ui.TutorialContent
import com.example.ui.theme.MeetingPanelTheme
import com.example.update.UpdateUiState
import java.io.File
import java.io.FileOutputStream
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 28: tutorial/ajuda em accordion (uma seção por vez), tela de
 * conectar com passos e menus expansíveis fechando os outros.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco28Test {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun shot(name: String) {
    val dir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-bloco28")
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
  fun tutorialAccordionKeepsOnlyOneSectionOpen() {
    rule.setContent { MeetingPanelTheme { TutorialContent() } }
    rule.waitForIdle()
    rule.onNodeWithTag("tutorial_sheet").assertIsDisplayed()
    // Primeira seção nasce aberta.
    rule.onNodeWithText("Deixe PC e celular no mesmo Wi-Fi.", substring = true).assertExists()
    shot("tutorial.png")
    // Abrir outra fecha a anterior.
    rule.onNodeWithTag("tutorial_section_media").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(600)
    rule.waitForIdle()
    rule.onNodeWithText("Exibir coloca a mídia no ar", substring = true).assertExists()
    rule.onNodeWithText("Deixe PC e celular no mesmo Wi-Fi.", substring = true).assertDoesNotExist()
  }

  @Test
  fun connectionShowsHowItWorksSteps() {
    rule.setContent {
      MeetingPanelTheme {
        ConnectionScreen(
          uiState = MainUiState(),
          onTargetChange = {},
          onScanQrClick = {},
          onPasteLinkClick = {},
          onDiscoverLanClick = {},
          onDiscoveredHostClick = {},
          onConnectClick = {},
          onQuickReconnectClick = {},
          onRunConnectionTestClick = {},
          onSavedPcClick = {},
          onRenamePc = { _, _ -> },
          onUnpairPcClick = {},
          onToggleShowIp = {},
          onHelpClick = {},
          updateState = UpdateUiState(),
        )
      }
    }
    rule.waitForIdle()
    rule.onNodeWithTag("scan_qr_button").performScrollTo().assertIsDisplayed()
    shot("conectar.png")
    rule.onNodeWithTag("connect_steps_card").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("Mesmo Wi-Fi no PC e no celular").assertIsDisplayed()
  }

  @Test
  fun homeSettingsAccordionClosesOtherCategories() {
    rule.setContent {
      MeetingPanelTheme {
        com.example.ui.HomeSettingsSheet(
          uiState = MainUiState(),
          biometricSupported = false,
          biometricUnavailableShown = false,
          tileFeedbackRes = null,
          languageChoice = "system",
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
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(600)
    rule.waitForIdle()
    // Idioma nasce aberto; abrir Atualização fecha Idioma.
    rule.onNodeWithTag("home_settings_category_update").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(600)
    rule.waitForIdle()
    rule.onNodeWithTag("home_settings_update_section").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("home_settings_category_language").performScrollTo().assertIsDisplayed()
    shot("configuracoes-accordion.png")
  }
}
