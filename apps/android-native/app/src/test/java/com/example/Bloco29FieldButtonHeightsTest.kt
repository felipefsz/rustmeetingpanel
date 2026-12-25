package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.example.core.RemoteState
import com.example.ui.MediaEditorSheet
import com.example.ui.WeekSheet
import com.example.ui.remote.LowerThirdEditSheet
import com.example.ui.remote.PartEditorSheet
import com.example.ui.theme.MeetingPanelTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 29 frente B: botão/pílula ao lado (ou logo acima/abaixo no
 * mesmo formulário) de campo de texto na MESMA caixa do campo —
 * piso da caixa medida do campo (65 dp com label;
 * PanelControl.fieldBoxHeight) via heightIn (cresce com a fonte, nunca height
 * fixo). Home/Mais fora desta frente; Minutos/Aplicar e busca de
 * Partes/Adicionar já eram intrínsecos (blocos 25/28).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29FieldButtonHeightsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun bounds(tag: String): Rect {
    // Botão no fim de sheet rolável nasce fora da dobra (bounds 0).
    runCatching { rule.onNodeWithTag(tag).performScrollTo() }
    rule.waitForIdle()
    return rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
  }

  private fun assertFieldBox(name: String, fieldTag: String, vararg tags: String) {
    val density = rule.activity.resources.displayMetrics.density
    val field = bounds(fieldTag)
    assertTrue("$name campo piso 65dp h=${field.height / density}", field.height / density >= 64.5f)
    for (tag in tags) {
      val b = bounds(tag)
      assertEquals("$name $tag mesma altura do campo campo=$field botao=$b", field.height, b.height, 1.5f)
    }
  }

  private fun content(fontScale: Float = 1f, body: @Composable () -> Unit) {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        MeetingPanelTheme { body() }
      }
    }
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
  }

  @Test
  fun semanaChipsEBotoesNaCaixaDosCampos() {
    content {
      WeekSheet(
        s = RemoteState.parse(RemoteScreenshotTest.STATE),
        canOperate = true,
        host = "192.168.0.10:9387",
        preview = true,
        post = { _, _, _ -> Result.failure(IllegalStateException("preview")) },
        onNotice = {},
        onDismiss = {},
      )
    }
    assertFieldBox(
      "semana",
      "week_year_field",
      "week_week_field",
      "week_mode_number",
      "week_mode_date",
      "week_prev_button",
      "week_this_button",
      "week_next_button",
      "week_load_button",
      "week_refresh_button",
    )
  }

  @Test
  fun semanaFonteGrandeNaoCortaBotao() {
    content(fontScale = 1.5f) {
      WeekSheet(
        s = RemoteState.parse(RemoteScreenshotTest.STATE),
        canOperate = true,
        host = "192.168.0.10:9387",
        preview = true,
        post = { _, _, _ -> Result.failure(IllegalStateException("preview")) },
        onNotice = {},
        onDismiss = {},
      )
    }
    val density = rule.activity.resources.displayMetrics.density
    // heightIn é piso: com fonte grande nada fica abaixo da caixa
    // do campo nem travado em 65 dp cortando o rótulo.
    for (tag in listOf("week_mode_number", "week_prev_button", "week_load_button")) {
      val h = bounds(tag).height / density
      assertTrue("$tag fs=1.5 h=$h", h >= 64.5f)
    }
  }

  @Test
  fun editorMidiaChipsESalvarNaCaixaDoCampo() {
    content {
      MediaEditorSheet(
        edited = null,
        post = { _, _, _ -> Result.failure(IllegalStateException("preview")) },
        onSaved = { _, _ -> },
        onDismiss = {},
      )
    }
    assertFieldBox(
      "midia",
      "media_editor_title_field",
      "media_type_video_chip",
      "media_type_image_chip",
      "media_editor_save_button",
    )
  }

  @Test
  fun editorParteSalvarEExcluirNaCaixaDoCampo() {
    content {
      PartEditorSheet(
        part = RemoteState.parse(RemoteScreenshotTest.STATE).meeting?.program?.firstOrNull(),
        canOperate = true,
        operatePost = { _, _, _ -> Result.failure(IllegalStateException("preview")) },
        onSaved = {},
        onDeleted = {},
        onDismiss = {},
      )
    }
    assertFieldBox("parte", "part_editor_title", "part_editor_save_button", "part_editor_delete_button")
  }

  @Test
  fun lowerPosicaoESalvarNaCaixaDoCampo() {
    content {
      LowerThirdEditSheet(
        s = RemoteState.parse(RemoteScreenshotTest.STATE),
        slotIndex = 0,
        post = { _, _, _ -> },
        onDismiss = {},
      )
    }
    assertFieldBox(
      "lower",
      "lt_edit_name",
      "lt_position_chip_left",
      "lt_position_chip_center",
      "lt_position_chip_right",
      "lt_edit_save_button",
    )
  }
}
