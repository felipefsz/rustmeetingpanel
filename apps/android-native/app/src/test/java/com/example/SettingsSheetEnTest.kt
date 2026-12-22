package com.example

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.ProvideAppLanguage
import com.example.ui.remote.RemoteSettingsInfoSheet
import com.example.ui.remote.buildPreviewRemoteState
import com.example.ui.theme.MeetingPanelTheme
import com.example.update.UpdateUiState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 14: o sheet de configurações INTEIRO em inglês (aparelho em PT,
 * idioma do app EN) — preferências, atualização do app, ajustes do painel
 * e a seção só-PC, sem título em português vazando.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsSheetEnTest {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun settingsSheetIsFullyEnglish() {
    rule.setContent {
      ProvideAppLanguage("en") {
        MeetingPanelTheme {
          RemoteSettingsInfoSheet(
            host = "192.168.0.10:9387",
            state = buildPreviewRemoteState(english = true),
            session = null,
            connectionLabel = "Live",
            isPreview = true,
            canOperate = true,
            themeChoice = "system",
            onSelectTheme = {},
            languageChoice = "en",
            onSelectLanguage = {},
            liveNotifEnabled = false,
            onToggleLiveNotif = {},
            reduceTransparency = false,
            onToggleReduceTransparency = {},
            onScanNewQr = {},
            onChangePc = {},
            onDismiss = {},
            updateState = UpdateUiState(),
          )
        }
      }
    }
    rule.waitForIdle()
    // Sheet entra animando: avança o relógio até assentar.
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    // Topo: preferências + atualização do app (canal/manual).
    rule.onNodeWithText("Settings & info").performScrollTo().assertIsDisplayed()
    // Categorias recolhíveis: expandir atualização/painel/só-PC.
    rule.onNodeWithTag("settings_category_update").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
    rule.onAllNodesWithText("App update")[0].performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("update_channel_stable").assertIsDisplayed()
    rule.onNodeWithTag("update_channel_dev").assertIsDisplayed()
    rule.onNodeWithTag("update_channel_alpha").assertIsDisplayed()
    rule.onNodeWithTag("update_check_now").performScrollTo().assertIsDisplayed()
    // Ajustes do painel ao vivo, incluindo capa/texto do ano.
    rule.onNodeWithTag("settings_category_panel").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
    rule.onNodeWithText("LIVE PANEL SETTINGS").performScrollTo().assertIsDisplayed()
    rule.onNodeWithText("Default cover display").performScrollTo().assertIsDisplayed()
    rule.onAllNodesWithText("Year text")[0].performScrollTo().assertIsDisplayed()
    // Só-PC explicado, em inglês.
    rule.onNodeWithTag("settings_category_pc_only").performScrollTo().performClick()
    rule.mainClock.advanceTimeBy(500); rule.waitForIdle()
    rule.onNodeWithText("COMPUTER ONLY").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("settings_pc_only_section").performScrollTo().assertIsDisplayed()
    // Nada de título em PT vazando no sheet.
    rule.onNodeWithText("Configurações e informações").assertDoesNotExist()
    rule.onNodeWithText("ATUALIZAÇÃO DO APP").assertDoesNotExist()
    rule.onNodeWithText("Só no computador").assertDoesNotExist()
  }
}
