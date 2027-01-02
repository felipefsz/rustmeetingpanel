package com.example

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.example.core.RemoteState
import com.example.ui.LegalSheet
import com.example.ui.LocalizedSheetContent
import com.example.ui.ProvideAppLanguage
import com.example.ui.RemoteNativeScreen
import com.example.ui.remote.HistoryStatusFilter
import com.example.ui.remote.LocalCommandPaletteSheet
import com.example.ui.remote.LocalSearchItem
import com.example.ui.remote.LocalSearchTarget
import com.example.ui.remote.MeetingHistorySheet
import com.example.ui.remote.PullRefreshGate
import com.example.ui.remote.pullRefreshGate
import com.example.ui.remote.pullRefreshOwnsIndicator
import com.example.ui.remote.buildPreviewRemoteState
import com.example.ui.remote.historyStatusFilterFromSaved
import com.example.ui.theme.MeetingPanelTheme
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Bloco 42: lacunas do ZIP do AI Studio — idioma dentro da folha
 * (janela nova), pull-to-refresh em Partes/Mídias e testes perdidos
 * do histórico (whitelist do filtro salvo + fonte 200%).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "pt-rBR-w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Bloco42Test {

  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun historyFilterWhitelistOnlyAcceptsEnumNames() {
    assertEquals(HistoryStatusFilter.ALL, historyStatusFilterFromSaved("ALL"))
    assertEquals(HistoryStatusFilter.AHEAD, historyStatusFilterFromSaved("AHEAD"))
    assertEquals(HistoryStatusFilter.ON_TRACK, historyStatusFilterFromSaved("ON_TRACK"))
    assertEquals(HistoryStatusFilter.BEHIND, historyStatusFilterFromSaved("BEHIND"))
    // Fora da whitelist: versão antiga, caixa errada, lixo, nulo.
    assertEquals(HistoryStatusFilter.ALL, historyStatusFilterFromSaved("ahead"))
    assertEquals(HistoryStatusFilter.ALL, historyStatusFilterFromSaved("LATE"))
    assertEquals(HistoryStatusFilter.ALL, historyStatusFilterFromSaved(""))
    assertEquals(HistoryStatusFilter.ALL, historyStatusFilterFromSaved(null))
    assertEquals(HistoryStatusFilter.ALL, historyStatusFilterFromSaved("ALL; DROP"))
  }

  @Test
  fun legalSheetKeepsAppLanguageInsideSheetWindow() {
    // Aparelho em PT, idioma do app EN: a folha é outra janela e sem
    // o LocalizedSheetContent o stringResource voltava ao PT.
    rule.setContent {
      ProvideAppLanguage("en") {
        MeetingPanelTheme { LegalSheet(onDismiss = {}) }
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    rule.onNodeWithText("About and licenses").assertIsDisplayed()
    rule.onNodeWithTag("legal_close_button").assertIsDisplayed()
  }

  @Test
  fun historySheetAtFont200KeepsHeaderActionsReachable() {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
        MeetingPanelTheme {
          MeetingHistorySheet(
            s = RemoteState.parse(JSONObject().put("activeProfileId", "p1")),
            host = "",
            onDismiss = {},
            isPreview = true,
            canOperate = true,
          )
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    // Cabeçalho padrão com fonte 200%: título, atualizar e fechar
    // continuam na tela (sem corte do X nem do refresh).
    rule.onNodeWithTag("meeting_history_sheet").assertExists()
    rule.onNodeWithTag("history_refresh_button").assertIsDisplayed()
    rule.onNodeWithTag("history_close_button").assertIsDisplayed()
  }

  @Test
  fun pullToRefreshRendersInPartsAndMediaTabs() {
    rule.setContent {
      MeetingPanelTheme {
        RemoteNativeScreen(
          targetUrl = "http://192.168.0.10:9387/remote",
          host = "192.168.0.10:9387",
          isPairing = false,
          onChangePc = {},
          onScanNewQr = {},
          previewState = buildPreviewRemoteState(english = false),
        )
      }
    }
    rule.waitForIdle()
    // Prévia: gesto desabilitado, mas a aba renderiza com a tag.
    rule.onNodeWithText("Partes").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("parts_pull_refresh").assertExists()
    rule.onNodeWithText("Mídias").performClick()
    rule.waitForIdle()
    rule.onNodeWithTag("media_pull_refresh").assertExists()
  }

  @Test
  fun pullToRefreshExposesRefreshCustomActionWhenEnabled() {
    var refreshed = 0
    rule.setContent {
      MeetingPanelTheme {
        com.example.ui.remote.PartsTab(
          s = buildPreviewRemoteState(english = false),
          canOperate = true,
          isRefreshing = false,
          onPullRefresh = { refreshed++ },
          pullRefreshEnabled = true,
          post = { _, _, _ -> },
        )
      }
    }
    rule.waitForIdle()
    val node = rule.onNodeWithTag("parts_pull_refresh").assertExists()
    val actions =
      node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
    assertTrue(
      "customActions=$actions",
      actions.any { it.label == "Atualizar" },
    )
    assertTrue(actions.first { it.label == "Atualizar" }.action())
    assertEquals(1, refreshed)
  }

  @Test
  fun pullRefreshGateRecheckedAfterFetch() {
    // Limpo: ingere (inclusive revisão igual sem POST em voo).
    assertEquals(
      PullRefreshGate.INGEST,
      pullRefreshGate("pc1", "pc1", 0, fetchedRevision = 10, revisionAtStart = 9, currentRevision = 9),
    )
    assertEquals(
      PullRefreshGate.INGEST,
      pullRefreshGate("pc1", "pc1", 0, fetchedRevision = 9, revisionAtStart = 9, currentRevision = 9),
    )
    // POST iniciado DEPOIS da busca (pending na re-checagem): descarta.
    assertEquals(
      PullRefreshGate.DISCARD_BUSY,
      pullRefreshGate("pc1", "pc1", 1, fetchedRevision = 10, revisionAtStart = 9, currentRevision = 9),
    )
    // SSE adiantou durante a busca / revisão buscada atrás da aplicada.
    assertEquals(
      PullRefreshGate.DISCARD_STALE,
      pullRefreshGate("pc1", "pc1", 0, fetchedRevision = 9, revisionAtStart = 9, currentRevision = 11),
    )
    assertEquals(
      PullRefreshGate.DISCARD_STALE,
      pullRefreshGate("pc1", "pc1", 0, fetchedRevision = 0, revisionAtStart = 9, currentRevision = 9),
    )
    // Trocou de PC durante a busca: host velho nunca entra (vence o resto).
    assertEquals(
      PullRefreshGate.DISCARD_HOST_CHANGED,
      pullRefreshGate("pc1", "pc2", 1, fetchedRevision = 10, revisionAtStart = 9, currentRevision = 9),
    )
    // Finally só desliga o indicador da própria geração.
    assertTrue(pullRefreshOwnsIndicator(3, 3))
    assertEquals(false, pullRefreshOwnsIndicator(2, 3))
  }

  @Test
  fun alertDialogKeepsAppLanguageInsideDialogWindow() {
    // Mesmo padrão dos AlertDialog de produção: contexto capturado
    // fora, LocalizedSheetContent em cada slot da janela nova.
    rule.setContent {
      ProvideAppLanguage("en") {
        MeetingPanelTheme {
          val context = LocalContext.current
          AlertDialog(
            onDismissRequest = {},
            title = {
              LocalizedSheetContent(context) { Text(stringResource(R.string.common_cancel)) }
            },
            confirmButton = {
              LocalizedSheetContent(context) {
                TextButton(onClick = {}) { Text(stringResource(R.string.common_cancel)) }
              }
            },
          )
        }
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    // Aparelho PT + app EN: sem o helper voltaria "Cancelar".
    rule.onNodeWithText("Cancelar").assertDoesNotExist()
    assertTrue(rule.onAllNodesWithText("Cancel").fetchSemanticsNodes().isNotEmpty())
  }

  @Test
  fun pullToRefreshExposesRefreshCustomActionInMediaTab() {
    var refreshed = 0
    rule.setContent {
      MeetingPanelTheme {
        com.example.ui.remote.MediaTab(
          s = buildPreviewRemoteState(english = false),
          canOperate = true,
          host = "192.168.0.10:9387",
          post = { _, _, _ -> },
          operatePost = { _, _, _ -> Result.failure(Exception("preview")) },
          onNotice = {},
          onOpenSong = {},
          isRefreshing = false,
          onPullRefresh = { refreshed++ },
          pullRefreshEnabled = true,
          pullRefreshStatus = "Atualizado",
        )
      }
    }
    rule.waitForIdle()
    val node = rule.onNodeWithTag("media_pull_refresh").assertExists()
    val config = node.fetchSemanticsNode().config
    assertEquals(listOf("Atualizar"), config[SemanticsProperties.ContentDescription])
    val actions = config[SemanticsActions.CustomActions]
    assertTrue("customActions=$actions", actions.any { it.label == "Atualizar" })
    assertTrue(actions.first { it.label == "Atualizar" }.action())
    assertEquals(1, refreshed)
    // Status anunciado em nó liveRegion próprio.
    val status = rule.onNodeWithTag("media_pull_refresh_status").assertExists()
    val statusConfig = status.fetchSemanticsNode().config
    assertEquals(listOf("Atualizado"), statusConfig[SemanticsProperties.ContentDescription])
    assertEquals(LiveRegionMode.Polite, statusConfig[SemanticsProperties.LiveRegion])
  }

  // Paleta de busca (resíduo da auditoria do bloco 42): os testes de
  // lógica do bloco 39 cobrem índice/ranking; faltava a folha em si —
  // digitar filtra (sem acento) e tocar seleciona o item certo.
  private fun paletteState(): RemoteState =
    RemoteState.parse(
      JSONObject().put(
        "meeting",
        JSONObject()
          .put("type", "midweek")
          .put(
            "program",
            JSONArray()
              .put(
                JSONObject()
                  .put("id", "p1")
                  .put("title", "Joias espirituais")
                  .put("section", "TESOUROS")
                  .put("duration", "10 min")
              )
              .put(
                JSONObject()
                  .put("id", "p2")
                  .put("title", "Leitura da Bíblia")
                  .put("section", "TESOUROS")
                  .put("duration", "4 min")
              ),
          ),
      )
    )

  @Test
  fun commandPaletteFiltersByQueryAndSelectsItem() {
    var selected: LocalSearchItem? = null
    rule.setContent {
      MeetingPanelTheme {
        LocalCommandPaletteSheet(
          state = paletteState(),
          canOperate = true,
          recentIds = emptyList(),
          onSelect = { selected = it },
          onDismiss = {},
        )
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    rule.onNodeWithTag("local_search_input").performTextInput("joias")
    rule.waitForIdle()
    // Filtrou: a parte casada fica, a outra parte e as ações somem.
    rule.onNodeWithTag("local_search_item_part:p1").assertIsDisplayed()
    rule.onNodeWithTag("local_search_item_part:p2").assertDoesNotExist()
    rule.onNodeWithTag("local_search_item_act:settings").assertDoesNotExist()
    rule.onNodeWithTag("local_search_item_part:p1").performClick()
    rule.waitForIdle()
    assertEquals(LocalSearchTarget.OpenPart("p1"), selected?.target)
  }

  @Test
  fun commandPaletteShowsEmptyStateWhenNothingMatches() {
    rule.setContent {
      MeetingPanelTheme {
        LocalCommandPaletteSheet(
          state = paletteState(),
          canOperate = true,
          recentIds = emptyList(),
          onSelect = {},
          onDismiss = {},
        )
      }
    }
    rule.waitForIdle()
    rule.mainClock.advanceTimeBy(1_000)
    rule.waitForIdle()
    rule.onNodeWithTag("local_search_input").performTextInput("xyzzy inexistente")
    rule.waitForIdle()
    rule.onNodeWithTag("local_search_empty_state").assertIsDisplayed()
    rule.onNodeWithTag("local_search_item_part:p1").assertDoesNotExist()
    rule.onNodeWithTag("local_search_nav_header").assertDoesNotExist()
    rule.onNodeWithTag("local_search_live_header").assertDoesNotExist()
  }
}
