package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.core.RemoteState
import com.example.ui.RemoteNativeScreen
import com.example.ui.remote.TimerCard
import com.example.ui.remote.landscapePartsFooterSplit
import com.example.ui.remote.noAirLiftedBottomPadding
import com.example.ui.theme.MeetingPanelTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 25 frente D (layout): Minutos/Aplicar e −1m/+1m/Zerar na
 * mesma altura topo/base em qualquer fonte; paisagem de Partes com
 * No ar à esquerda e botões à direita sem sobrepor e sem quebrar
 * Anterior/Próxima (salvo fonte enorme). Matriz fonte × exibição.
 */
class Bloco25SplitLogicTest {

  @Test
  fun `paisagem nunca sobrepoe na matriz largura x fonte`() {
    for (shell in listOf(600, 640, 700, 760, 800, 891, 1024)) {
      for (fs in listOf(0.85f, 1f, 1.15f, 1.3f, 1.5f, 2f)) {
        val split = landscapePartsFooterSplit(shell.dp, fs)
        if (!split.noAirLifted) {
          // Reservas do shell: rail 92 + respiros/vão/folga 64.
          val total = split.noAirMaxWidth + split.actionBarMaxWidth + 156.dp
          assertTrue(
            "shell=${shell}dp fs=$fs total=$total",
            total <= shell.dp + 0.5.dp,
          )
          assertTrue("No ar piso shell=$shell fs=$fs", split.noAirMaxWidth >= 200.dp)
        }
        // Botões nunca abaixo do piso que mantém Anterior/Próxima.
        val minAction = 340.dp * (1f + 0.5f * (fs - 1f).coerceIn(0f, 1f))
        assertTrue(
          "botões piso shell=$shell fs=$fs action=${split.actionBarMaxWidth}",
          split.actionBarMaxWidth >= minAction - 0.5.dp,
        )
      }
    }
  }

  @Test
  fun `celular deitado comum fica na mesma linha, estreito levanta o No ar`() {
    // 891/800 dp em fonte normal e grande: mesma linha.
    for (shell in listOf(800, 891)) {
      for (fs in listOf(1f, 1.3f)) {
        assertFalse(
          "shell=$shell fs=$fs",
          landscapePartsFooterSplit(shell.dp, fs).noAirLifted,
        )
      }
    }
    // 640 dp (pequeno/zoom): levanta em vez de cobrir os botões.
    assertTrue(landscapePartsFooterSplit(640.dp, 1f).noAirLifted)
    // Fonte enorme em 700 dp idem; em 891 dp ainda cabe na linha.
    assertTrue(landscapePartsFooterSplit(700.dp, 2f).noAirLifted)
    assertFalse(landscapePartsFooterSplit(891.dp, 2f).noAirLifted)
  }

  @Test
  fun `base do No ar levantado segue a altura medida da barra`() {
    // Barra padrão de 58 dp: os 82 dp de sempre (12 + 58 + 12).
    assertEquals(82.dp, noAirLiftedBottomPadding(58.dp))
    // Fonte grande cresce a barra: a base cresce junto, sem cobrir
    // Anterior/Exibir/Próxima (o fixo 82 sobrepunha).
    assertEquals(114.dp, noAirLiftedBottomPadding(90.dp))
    assertEquals(142.dp, noAirLiftedBottomPadding(118.dp))
    // Antes da 1ª medida / barra ausente: piso mantém 82 dp.
    assertEquals(82.dp, noAirLiftedBottomPadding(0.dp))
  }
}

private fun shotsDir25(): File =
  File(
    System.getenv("MP_SHOTS_DIR")
      ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-bloco25")
  ).apply { mkdirs() }

private fun shot25(rule: AndroidComposeTestRule<*, *>, name: String) {
  val view = rule.activity.window.decorView
  val bmp =
    Bitmap.createBitmap(
      view.width.coerceAtLeast(1),
      view.height.coerceAtLeast(1),
      Bitmap.Config.ARGB_8888,
    )
  view.draw(Canvas(bmp))
  FileOutputStream(File(shotsDir25(), name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

private fun bounds(rule: AndroidComposeTestRule<*, *>, tag: String): Rect =
  rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

private fun assertSameTopBottom(name: String, a: Rect, b: Rect) {
  assertEquals("$name topo a=$a b=$b", a.top, b.top, 1f)
  assertEquals("$name base a=$a b=$b", a.bottom, b.bottom, 1f)
}

/** Timer: alturas iguais na matriz de fonte (retrato comum). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco25TimerHeightsTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val fontScaleState = mutableFloatStateOf(1f)
  private var contentSet = false

  private fun content(fontScale: Float) {
    fontScaleState.floatValue = fontScale
    if (contentSet) {
      rule.waitForIdle()
      return
    }
    contentSet = true
    rule.setContent {
      val density = LocalDensity.current
      val fs by fontScaleState
      CompositionLocalProvider(LocalDensity provides Density(density.density, fs)) {
        MeetingPanelTheme {
          Box(Modifier.fillMaxSize().padding(16.dp)) {
            TimerCard(
              s = RemoteState.parse(RemoteScreenshotTest.STATE),
              canOperate = true,
              post = { _, _, _ -> },
            )
          }
        }
      }
    }
    rule.waitForIdle()
  }

  @Test
  fun minutosAplicarEMenosMaisZerarMesmaAlturaNaMatrizDeFonte() {
    val density = rule.activity.resources.displayMetrics.density
    for (fs in listOf(0.85f, 1f, 1.3f, 1.5f, 2f)) {
      content(fs)
      val minus = bounds(rule, "timer_minus_button")
      val plus = bounds(rule, "timer_plus_button")
      val reset = bounds(rule, "timer_reset_button")
      assertSameTopBottom("−1m/+1m fs=$fs", minus, plus)
      assertSameTopBottom("−1m/Zerar fs=$fs", minus, reset)
      assertTrue("alvo −1m fs=$fs", minus.height / density >= 48f)

      val field = bounds(rule, "timer_custom_field")
      val apply = bounds(rule, "timer_custom_apply_button")
      assertSameTopBottom("Minutos/Aplicar fs=$fs", field, apply)
      assertTrue("piso Minutos fs=$fs h=${field.height / density}", field.height / density >= 56f)
      if (fs >= 1.5f) {
        // Sem o height(56.dp) fixo: a linha CRESCE com a fonte em
        // vez de cortar rótulo/texto dentro de 56 dp.
        assertTrue(
          "linha cresce fs=$fs h=${field.height / density}",
          field.height / density > 57f,
        )
      }
      if (fs == 1.3f) shot25(rule, "timer-fonte1.3-retrato.png")
      if (fs == 2f) shot25(rule, "timer-fonte2-retrato.png")
    }
  }
}

/** Paisagem de Partes: No ar esquerda, botões direita, sem sobrepor. */
abstract class Bloco25PartsLandscapeBase(
  private val fontScale: Float,
  private val shotName: String,
  private val expectLifted: Boolean,
) {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun partesPaisagemSemSobreporSemQuebrarAnteriorProxima() {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        MeetingPanelTheme {
          RemoteNativeScreen(
            targetUrl = "http://192.168.0.10:9387/remote",
            host = "192.168.0.10:9387",
            isPairing = false,
            onChangePc = {},
            onScanNewQr = {},
            previewState = RemoteState.parse(RemoteScreenshotTest.STATE),
          )
        }
      }
    }
    rule.waitForIdle()
    rule.onNodeWithText("Partes").performClick()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()

    val noAir = bounds(rule, "persistent_no_air_bar")
    val action = bounds(rule, "parts_action_bar")
    val prev = bounds(rule, "parts_prev_button")
    val show = bounds(rule, "parts_show_button")
    val next = bounds(rule, "parts_next_button")
    // Mesma altura topo/base dos três botões.
    assertSameTopBottom("Anterior/Exibir", prev, show)
    assertSameTopBottom("Anterior/Próxima", prev, next)
    if (expectLifted) {
      assertTrue("No ar acima dos botões noAir=$noAir action=$action", noAir.bottom <= action.top + 1f)
    } else {
      assertTrue(
        "No ar à esquerda sem sobrepor noAir=$noAir action=$action",
        noAir.right <= action.left + 1f,
      )
      assertEquals("mesma linha (base) noAir=$noAir action=$action", noAir.bottom, action.bottom, 24f)
    }
    // Anterior/Próxima inteiros (sem ellipsis) fora da fonte enorme.
    if (fontScale <= 1.3f) {
      for (label in listOf("Anterior", "Próxima")) {
        val layouts = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(label).fetchSemanticsNode()
          .config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        assertTrue("$label layouts", layouts.isNotEmpty())
        // Corte de verdade = ellipsis na linha (hasVisualOverflow
        // dispara por padding de fonte mesmo com texto inteiro).
        assertFalse(
          "$label cortado fs=$fontScale layout=${layouts.first().size} prev=$prev next=$next action=$action",
          layouts.first().isLineEllipsized(0),
        )
        assertEquals("$label 1 linha", 1, layouts.first().lineCount)
      }
    }
    rule.onNodeWithTag("parts_prev_button").assertIsDisplayed()
    shot25(rule, shotName)
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w891dp-h411dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco25PartsLandscape891Test :
  Bloco25PartsLandscapeBase(1f, "partes-paisagem-891-fonte1.png", expectLifted = false)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h360dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco25PartsLandscape800Font13Test :
  Bloco25PartsLandscapeBase(1.3f, "partes-paisagem-800-fonte1.3-xhdpi.png", expectLifted = false)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w700dp-h360dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco25PartsLandscape700Test :
  Bloco25PartsLandscapeBase(1f, "partes-paisagem-700-fonte1.png", expectLifted = false)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w640dp-h360dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco25PartsLandscape640LiftedTest :
  Bloco25PartsLandscapeBase(1f, "partes-paisagem-640-levantado.png", expectLifted = true)

// Fonte enorme (acessibilidade/OEM): a barra Anterior/Exibir/
// Próxima passa dos 58 dp e o No ar levantado tem de subir junto
// (base medida) — com o fixo 82 dp ele cobria os botões.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w700dp-h411dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco25PartsLandscape700HugeFontLiftedTest :
  Bloco25PartsLandscapeBase(4f, "partes-paisagem-700-fonte4-levantado.png", expectLifted = true)
