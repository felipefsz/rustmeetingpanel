package com.example

import android.content.ContentValues
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Teste instrumentado do CI (emulador no GitHub Actions, que tem KVM):
 * abre o app de verdade, passa pela conexão, entra na prévia da reunião
 * e navega pelas abas, salvando um print de cada tela em
 * Download/MeetingPanelCI pro workflow publicar como artifact.
 */
@RunWith(AndroidJUnit4::class)
class EmulatorFlowTest {
  @get:Rule val compose = createAndroidComposeRule<MainActivity>()

  private fun waitTag(tag: String, timeoutMs: Long = 15_000) {
    compose.waitUntil(timeoutMs) {
      compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun screenshot(name: String) {
    compose.waitForIdle()
    // Sheet/dialog cria uma segunda raiz; captura a última (a da frente).
    val roots = compose.onAllNodes(isRoot())
    val bitmap = roots[roots.fetchSemanticsNodes().lastIndex].captureToImage().asAndroidBitmap()
    val context = InstrumentationRegistry.getInstrumentation().targetContext
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values =
        ContentValues().apply {
          put(MediaStore.Downloads.DISPLAY_NAME, "$name.png")
          put(MediaStore.Downloads.MIME_TYPE, "image/png")
          put(
            MediaStore.Downloads.RELATIVE_PATH,
            Environment.DIRECTORY_DOWNLOADS + "/MeetingPanelCI",
          )
          put(MediaStore.Downloads.IS_PENDING, 1)
        }
      val uri =
        context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
          ?: error("MediaStore recusou o print $name")
      context.contentResolver.openOutputStream(uri)?.use { out ->
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) { "PNG $name" }
      } ?: error("Sem stream pro print $name")
      values.clear()
      values.put(MediaStore.Downloads.IS_PENDING, 0)
      context.contentResolver.update(uri, values, null, null)
    }
  }

  @Test
  fun appAbreConectaPreviewENavegaAbas() {
    // Primeira abertura pode cair no onboarding; pula se aparecer.
    compose.waitUntil(15_000) {
      compose.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty() ||
        compose.onAllNodesWithTag("scan_qr_button").fetchSemanticsNodes().isNotEmpty()
    }
    if (compose.onAllNodesWithTag("onboarding_skip_button").fetchSemanticsNodes().isNotEmpty()) {
      screenshot("01-onboarding")
      compose.onNodeWithTag("onboarding_skip_button").performClick()
    }

    // Tela de conexão: QR, colar link e endereço manual presentes.
    waitTag("scan_qr_button")
    compose.onNodeWithTag("scan_qr_button").assertIsDisplayed()
    compose.onNodeWithTag("paste_link_button").assertIsDisplayed()
    screenshot("02-conexao")

    compose.onNodeWithTag("manual_address_toggle").performScrollTo().performClick()
    waitTag("target_input")
    compose.onNodeWithTag("target_input").assertIsDisplayed()
    screenshot("03-conexao-manual")

    // Prévia da reunião (sem PC): o botão fica dentro da sheet de
    // configurações (engrenagem no topo), não na tela de conexão.
    compose.onNodeWithTag("home_settings_button").performClick()
    waitTag("open_preview_button")
    screenshot("03b-configuracoes")
    compose.onNodeWithTag("open_preview_button").performScrollTo().performClick()
    waitTag("nav_tab_home")
    compose.onNodeWithTag("home_list").assertIsDisplayed()
    screenshot("04-inicio")

    for ((tab, shot) in
      listOf(
        "timeline" to "05-timeline",
        "media" to "06-midias",
        "parts" to "07-partes",
        "more" to "08-mais",
        "home" to "09-inicio-volta",
      )) {
      compose.onNodeWithTag("nav_tab_$tab").performClick()
      compose.waitForIdle()
      screenshot(shot)
    }
  }
}
