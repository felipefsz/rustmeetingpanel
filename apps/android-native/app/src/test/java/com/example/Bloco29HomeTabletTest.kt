package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasTestTag
import com.example.core.RemoteState
import com.example.ui.RemoteNativeScreen
import com.example.ui.theme.MeetingPanelTheme
import java.io.File
import java.io.FileOutputStream
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 29 frente C: Início no tablet em master-detail como Mídias —
 * fluxo da reunião à esquerda, temporizador + lower thirds à direita,
 * rolagem própria por painel. Celular segue lista única.
 */
private typealias HomeRule =
  androidx.compose.ui.test.junit4.AndroidComposeTestRule<
    androidx.test.ext.junit.rules.ActivityScenarioRule<ComponentActivity>,
    ComponentActivity,
  >

private fun shotHome(rule: HomeRule, name: String) {
  val dir =
    File(
      System.getenv("MP_SHOTS_DIR")
        ?: (System.getProperty("user.home").orEmpty() + "/workspace/meetingpanel-work/shots-bloco29")
    ).apply { mkdirs() }
  val view = rule.activity.window.decorView
  val bmp =
    Bitmap.createBitmap(view.width.coerceAtLeast(1), view.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
  view.draw(Canvas(bmp))
  FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

private fun setHome(rule: HomeRule) {
  rule.setContent {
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
  rule.waitForIdle()
}

private fun bounds(rule: HomeRule, tag: String): Rect =
  rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29HomeTabletLandscapeTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun homeIsMasterDetail() {
    setHome(rule)
    rule.onNodeWithTag("home_master_pane").assertIsDisplayed()
    rule.onNodeWithTag("home_detail_pane").assertIsDisplayed()
    rule.onNodeWithTag("home_list").assertDoesNotExist()
    val master = bounds(rule, "home_master_pane")
    val detail = bounds(rule, "home_detail_pane")
    assertTrue("detalhe à direita do master", detail.left >= master.right - 1f)
    // Detalhe 400dp em tablet largo (mesmo valor de Mídias), com folga p/ densidade.
    val density = rule.activity.resources.displayMetrics.density
    assertTrue("detalhe ~400dp: ${detail.width / density}", detail.width / density in 390f..410f)
    // Semana/cenas no master, temporizador no detalhe.
    assertTrue(bounds(rule, "home_week_button").right <= master.right + 1f)
    assertTrue(bounds(rule, "home_quick_actions_category").right <= master.right + 1f)
    val timer = bounds(rule, "timer_card")
    assertTrue("timer dentro do detalhe", timer.left >= detail.left - 1f && timer.right <= detail.right + 1f)
    assertBackMatchesPill(rule)
    shotHome(rule, "tablet-inicio-master-detail.png")
    // Lower thirds alcançável rolando só o detalhe.
    rule.onNodeWithTag("home_detail_pane").performScrollToNode(hasTestTag("lt_quick_strip"))
    rule.waitForIdle()
    rule.onNodeWithTag("lt_quick_strip").assertIsDisplayed()
    shotHome(rule, "tablet-inicio-detalhe-lower.png")
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w800dp-h1280dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29HomeTabletPortraitTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun homeIsMasterDetailNarrowDetail() {
    setHome(rule)
    rule.onNodeWithTag("home_master_pane").assertIsDisplayed()
    rule.onNodeWithTag("home_detail_pane").assertIsDisplayed()
    val master = bounds(rule, "home_master_pane")
    val detail = bounds(rule, "home_detail_pane")
    assertTrue("detalhe à direita do master", detail.left >= master.right - 1f)
    val density = rule.activity.resources.displayMetrics.density
    assertTrue("detalhe ~340dp no retrato: ${detail.width / density}", detail.width / density in 330f..350f)
    assertTrue("master utilizável: ${master.width / density}dp", master.width / density >= 260f)
    rule.onNodeWithTag("timer_card").assertIsDisplayed()
    assertBackMatchesPill(rule)
    shotHome(rule, "tablet-retrato-inicio-master-detail.png")
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29HomePhoneTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun homeStaysSingleList() {
    setHome(rule)
    rule.onNodeWithTag("home_list").assertIsDisplayed()
    rule.onNodeWithTag("home_master_pane").assertDoesNotExist()
    rule.onNodeWithTag("home_detail_pane").assertDoesNotExist()
    shotHome(rule, "celular-inicio-lista.png")
  }
}

/** Círculo voltar e pílula semana/IP: mesma altura, topo e base (bloco 29). */
private fun assertBackMatchesPill(rule: HomeRule) {
  val back = bounds(rule, "floating_back")
  val pill = bounds(rule, "floating_top_pill")
  assertTrue("alturas iguais: voltar=${back.height} pílula=${pill.height}", kotlin.math.abs(back.height - pill.height) <= 1f)
  assertTrue("topo alinhado: ${back.top} x ${pill.top}", kotlin.math.abs(back.top - pill.top) <= 1f)
  assertTrue("base alinhada: ${back.bottom} x ${pill.bottom}", kotlin.math.abs(back.bottom - pill.bottom) <= 1f)
  assertTrue("círculo de verdade (largura=altura)", kotlin.math.abs(back.width - back.height) <= 1f)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29BackPillHeightTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun backCircleMatchesPillPhone() {
    setHome(rule)
    assertBackMatchesPill(rule)
    shotHome(rule, "celular-voltar-pilula.png")
  }

  @Test
  fun backCircleMatchesPillLargeFont() {
    rule.setContent {
      val density = androidx.compose.ui.platform.LocalDensity.current
      androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalDensity provides
          androidx.compose.ui.unit.Density(density.density, fontScale = 1.3f)
      ) {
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
    }
    rule.waitForIdle()
    assertBackMatchesPill(rule)
    shotHome(rule, "celular-fonte-grande-voltar-pilula.png")
  }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w700dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29HomeNarrowTabletTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun narrowTabletFallsBackToSingleList() {
    // 700dp de janela - rail = ~608dp de conteúdo: detalhe fixo de
    // 340 espremeria o master; lista única (crítico bloco 29).
    setHome(rule)
    rule.onNodeWithTag("home_list").assertIsDisplayed()
    rule.onNodeWithTag("home_master_pane").assertDoesNotExist()
    rule.onNodeWithTag("home_detail_pane").assertDoesNotExist()
    shotHome(rule, "tablet-estreito-inicio-lista.png")
  }
}


/** Prints da aba Mais redesenhada (bloco 29): celular e tablet. */
private fun shotMore(rule: HomeRule, name: String) {
  setHome(rule)
  rule.onNodeWithText("Mais").performClick()
  rule.waitForIdle()
  rule.onNodeWithTag("more_open_settings_button").assertIsDisplayed()
  rule.onNodeWithTag("more_lower_shortcut").assertIsDisplayed()
  shotHome(rule, name)
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29MorePhoneTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun morePhoneShot() = shotMore(rule, "celular-mais.png")
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w1280dp-h800dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco29MoreTabletTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test fun moreTabletShot() = shotMore(rule, "tablet-mais.png")
}
