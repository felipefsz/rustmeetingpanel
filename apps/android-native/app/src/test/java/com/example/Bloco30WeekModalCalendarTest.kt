package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.example.core.RemoteState
import com.example.ui.WeekSheet
import com.example.ui.theme.MeetingPanelTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 30 frente C: (1) botões do modal de carregar semana no
 * padrão menor consistente do app (48 dp), não mais na caixa de
 * 65 dp do campo (bloco 29, só neste modal); (2) tocar no mês/ano
 * do calendário abre seleção de mês+ano tipo Android (grade de
 * meses, ano tocável abre grade de anos), e escolher volta pros dias.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco30WeekModalCalendarTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private fun content(fontScale: Float = 1f) {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        MeetingPanelTheme {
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
      }
    }
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
  }

  private fun heightDp(tag: String): Float {
    runCatching { rule.onNodeWithTag(tag).performScrollTo() }
    rule.waitForIdle()
    val density = rule.activity.resources.displayMetrics.density
    return rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.height / density
  }

  private fun shot(name: String) {
    val outDir =
      File(
        System.getenv("MP_SHOTS_DIR")
          ?: ((System.getProperty("user.home") ?: ".") + "/workspace/meetingpanel-work/shots-bloco30")
      )
    outDir.mkdirs()
    val view = rule.activity.window.decorView
    val bitmap =
      Bitmap.createBitmap(
        view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888
      )
    val canvas = Canvas(bitmap)
    view.draw(canvas)
    org.robolectric.shadows.ShadowDialog.getLatestDialog()?.window?.decorView?.draw(canvas)
    FileOutputStream(File(outDir, name)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }

  @Test
  fun botoesDoModalSemana48dpConsistentes() {
    content()
    for (
      tag in
        listOf(
          "week_mode_number",
          "week_mode_date",
          "week_prev_button",
          "week_this_button",
          "week_next_button",
          "week_load_button",
          "week_refresh_button",
        )
    ) {
      assertEquals("$tag altura", 48f, heightDp(tag), 1.5f)
    }
    // Campo de texto segue na caixa dele (não é botão).
    assertTrue("campo ano h=${heightDp("week_year_field")}", heightDp("week_year_field") >= 64.5f)
    shot("30-semana-botoes.png")
  }

  @Test
  fun botoesSemanaFonteGrandeNaoCortam() {
    content(fontScale = 1.5f)
    for (tag in listOf("week_mode_number", "week_prev_button", "week_load_button")) {
      assertTrue("$tag fs=1.5 h=${heightDp(tag)}", heightDp(tag) >= 47.5f)
    }
  }

  @Test
  fun tocarMesAnoAbreSelecaoMesEAnoTipoAndroid() {
    content()
    rule.onNodeWithTag("week_mode_date").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar").assertIsDisplayed()
    shot("30-calendario.png")

    // Tocar no mês/ano abre a grade de meses.
    rule.onNodeWithTag("week_calendar_title").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar_month_picker").assertIsDisplayed()
    rule.onNodeWithTag("week_calendar_month_3").assertIsDisplayed()
    shot("30-selecao-mes.png")

    // Tocar no ano abre a grade de anos; escolher volta pros meses.
    rule.onNodeWithTag("week_calendar_year_title").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar_year_picker").assertIsDisplayed()
    shot("30-selecao-ano.png")
    rule.onNodeWithTag("week_calendar_year_2027").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar_month_3").assertIsDisplayed()

    // Escolher o mês fecha o seletor e o calendário vai pra ele.
    rule.onNodeWithTag("week_calendar_month_3").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar_month_picker").assertDoesNotExist()
    rule.onNodeWithText("Março 2027").assertIsDisplayed()
    rule.onNodeWithTag("week_calendar_day_2027-03-15").assertIsDisplayed()
    shot("30-calendario-marco-2027.png")

    // Tocar de novo no título reabre; tocar outra vez fecha sem mudar.
    rule.onNodeWithTag("week_calendar_title").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar_month_picker").assertIsDisplayed()
    rule.onNodeWithTag("week_calendar_title").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("week_calendar_month_picker").assertDoesNotExist()
    rule.onNodeWithText("Março 2027").assertIsDisplayed()
  }
}
